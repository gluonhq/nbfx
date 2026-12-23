/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.ide.vcs;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableValue;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Modality;
import javafx.stage.Window;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Branch;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsStatus;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Remote;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Revision;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Stash;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Tag;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The actions of the rows of the Repository Browser, as NetBeans has them. For a repository: Show
 * Changes, Commit All, Stash Changes, Create Branch and Create Tag of what is checked out, Remote &#9656; Fetch,
 * Pull and Push, and Open Configuration (Close Repository is the browser's own). For the rows below it: Checkout Revision, Create
 * Branch, Create Tag, Merge Revision, Rename Branch and Delete Branch for a branch; Show Details,
 * Checkout Revision, Create Branch, Merge Revision and Delete Tag for a tag; Stash Changes for the
 * stashes, and Apply Stash and Drop Stash for one of them; Add Remote for the remotes, and Fetch,
 * Pull, Push and Remove Remote for one of them. Each asks what it needs to
 * know, runs git off the FX thread ({@link GitBranches}, {@link GitStashes}, {@link GitRemotes}), says what git said when it failed, and has
 * the browser read the repository again.
 *
 * @since 1.6
 */
final class GitBrowserActions {

    /**
     * What the dialogs show is read apart from the actions: a long fetch or push keeps none of it
     * waiting. Two at a time, as one that is no longer wanted may take a moment to be given up.
     */
    private static final RequestProcessor READS = new RequestProcessor("nbfx-git-dialog-reads", 2);
    /** How much of the id of a commit is shown, as in NetBeans. */
    private static final int ID_LENGTH = 10;
    /** The date of a commit, as the user's locale writes one, in the user's time. */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault());

    private static final Logger LOG = Logger.getLogger(GitBrowserActions.class.getName());
    /** The name, the password or the token an address has before its host. */
    private static final Pattern PASSWORD = Pattern.compile("\\b([a-z][a-z0-9+.-]*://[^/@\\s:]*):[^/@\\s]*@",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WEB_USER = Pattern.compile("\\b(https?://)[^/@\\s]+@", Pattern.CASE_INSENSITIVE);

    /** Run on the FX thread after a command, whether or not it failed: something may have changed. */
    private final Runnable done;
    /** Says on the FX thread what failed: given the title, and what git said. */
    private final BiConsumer<String, String> failed;
    private final Differ differ;

    /** What tells the files a checkout would change: {@link #differing}, or a test. */
    @FunctionalInterface
    interface Differ {

        Differing differing(Path root, List<Path> selection, String revision, BooleanSupplier cancelled);
    }

    GitBrowserActions(Runnable done) {
        this(done, (title, said) -> ErrorReporter.report(title, message("Git.error"), said, null));
    }

    /** As {@link #GitBrowserActions(Runnable)}, with what a failure is told to; for tests. */
    GitBrowserActions(Runnable done, BiConsumer<String, String> failed) {
        this(done, failed, GitBrowserActions::differing);
    }

    /** As the other, with what tells the files a checkout would change; for tests. */
    GitBrowserActions(Runnable done, BiConsumer<String, String> failed, Differ differ) {
        this.done = Objects.requireNonNull(done);
        this.failed = Objects.requireNonNull(failed);
        this.differ = Objects.requireNonNull(differ);
    }

    /** Runs {@code action} off the FX thread, after those of {@code repository} asked for before, and beside those of others. */
    private static void act(GitRepositoryInfo repository, String titleKey, Runnable action) {
        // In the queue of the repository, which the actions of the History are in too; and in
        // the progress bar of the status bar, by its name.
        GitTurns.post(repository.root(), message(titleKey), action);
    }

    /**
     * {@code text} without what an address in it has to sign in with: a password, and whatever
     * comes before the host of a web address, which is often a token. What git says of a remote
     * names its address as it is configured.
     */
    static String withoutCredentials(String text) {
        return WEB_USER.matcher(PASSWORD.matcher(text).replaceAll("$1:***@")).replaceAll("$1***@");
    }

    /** What {@code command} answers, or the failure of one that could not be run to its end. */
    static GitClient.Result attempt(Supplier<GitClient.Result> command) {
        try {
            return command.get();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "A git command could not be run", ex);
            return new GitClient.Result(1, ex.getMessage() == null ? ex.toString() : ex.getMessage());
        }
    }

    /**
     * The entries of the context menu of {@code branch}, a branch of {@code repository}. The branch
     * that is checked out is neither merged into itself nor deleted, and only a local branch is renamed.
     */
    List<MenuItem> items(GitRepositoryInfo repository, Branch branch) {
        MenuItem merge = item("Git.branch.merge", () -> merge(repository, branch));
        merge.setDisable(branch.active());
        MenuItem rename = item("Git.branch.rename", () -> rename(repository, branch));
        rename.setDisable(branch.remote());
        MenuItem delete = item("Git.branch.delete", () -> delete(repository, branch));
        delete.setDisable(branch.active());
        return List.of(item("Git.branch.checkout", () -> checkout(repository, branch)),
                item("Git.branch.create", () -> create(repository, branch)),
                item("Git.branch.tag", () -> tag(repository, branch)),
                merge, rename, delete, new SeparatorMenuItem(),
                item("Git.branch.history", () -> history(repository, branch.name())));
    }

    /**
     * Show History: the history of {@code repository} as {@code revision} has it - a branch, a
     * remote branch, a tag - in its tab, with nothing checked out.
     */
    void history(GitRepositoryInfo repository, String revision) {
        GitHistoryView.openOf(repository.root(), revision);
    }

    /** The entries of the context menu of {@code tag}, a tag of {@code repository}. */
    List<MenuItem> items(GitRepositoryInfo repository, Tag tag) {
        return List.of(item("Git.tag.details", () -> details(repository, tag)),
                item("Git.branch.checkout", () -> checkout(repository, tag)),
                item("Git.branch.create", () -> create(repository, tag)),
                item("Git.branch.merge", () -> merge(repository, tag)),
                item("Git.tag.delete", () -> delete(repository, tag)), new SeparatorMenuItem(),
                item("Git.branch.history", () -> history(repository, tag.name())));
    }

    /** The entries of the context menu of the stashes of {@code repository}. */
    List<MenuItem> stashItems(GitRepositoryInfo repository) {
        return List.of(item("Git.stash.save", () -> stash(repository)));
    }

    /** The entries of the context menu of {@code stash}, a stash of {@code repository}. */
    List<MenuItem> items(GitRepositoryInfo repository, Stash stash) {
        return List.of(item("Git.stash.apply", () -> apply(repository, stash)), new SeparatorMenuItem(),
                item("Git.stash.drop", () -> drop(repository, stash)));
    }

    /**
     * Stash Changes: saves the changes of the working tree as a stash and takes them out of it,
     * with the files git does not track yet if asked to; says so when there was nothing to save.
     */
    void stash(GitRepositoryInfo repository) {
        TextField text = nameField("");
        CheckBox untracked = new CheckBox(message("Git.stash.untracked"));
        Form form = new Form("Git.stash.save.title", null, null, null);
        form.title(NbBundle.getMessage(GitBrowserActions.class, "Git.stash.save.titleOf", repository.name()));
        form.add("Git.stash.message", text);
        form.add(untracked);
        if (form.confirmed(text)) {
            String said = text.getText();
            boolean all = untracked.isSelected();
            Path root = repository.root();
            // Stashed is what is on disk.
            if (!GitUnsaved.saved(message("Git.stash.save.title"), root, List.of(root), failed)) {
                return;
            }
            act(repository, "Git.stash.save.title", () -> {
                GitClient.Result result = attempt(() -> {
                    GitClient.Result saved = GitStashes.save(root, said, all);
                    FileUtil.refreshFor(root.toFile());
                    return saved;
                });
                Platform.runLater(() -> {
                    if (GitStashes.nothingSaved(result)) {
                        inform("Git.stash.save.title", message("Git.stash.nothing"));
                    }
                    finish("Git.stash.save.title", result);
                });
            });
        }
    }

    /** Apply Stash: puts the changes of the stash back in the working tree, and keeps the stash. */
    void apply(GitRepositoryInfo repository, Stash stash) {
        run("Git.stash.apply", repository, true, () -> GitStashes.apply(repository.root(), stash));
    }

    /** Drop Stash: drops the stash, whose changes are then lost. */
    void drop(GitRepositoryInfo repository, Stash stash) {
        if (confirmed("Git.stash.drop.title", NbBundle.getMessage(GitBrowserActions.class, "Git.stash.drop.question", stash.name()))) {
            run("Git.stash.drop.title", repository, false, () -> GitStashes.drop(repository.root(), stash));
        }
    }

    /**
     * The entries of the context menu of {@code repository}: what is done with it as a whole, and
     * with what is checked out. On no branch there is none to start a branch or a tag from by its
     * name, and without a branch tracked there is none to pull from or push to.
     */
    List<MenuItem> items(GitRepositoryInfo repository) {
        Branch branch = current(repository);
        boolean tracking = branch != null && branch.upstream() != null;
        MenuItem create = item("Git.branch.create", () -> create(repository, branch));
        create.setDisable(branch == null);
        MenuItem tag = item("Git.branch.tag", () -> tag(repository, branch));
        tag.setDisable(branch == null);
        // Named as in the Git menus, which have beside them those that ask from where or to where.
        MenuItem fetch = item("Git.remote.fetch.all", () -> fetch(repository));
        fetch.setDisable(repository.remotes().isEmpty());
        MenuItem pull = item("Git.remote.pull.upstream", () -> pull(repository));
        pull.setDisable(!tracking);
        MenuItem push = item("Git.remote.push.upstream", () -> push(repository));
        push.setDisable(!tracking);
        MenuItem showChanges = item("CTL_SelectGitCommand", () -> showChanges(repository));
        showChanges.setGraphic(GitIcons.view(GitIcons.SHOW_CHANGES));
        return List.of(showChanges, item("Git.commit.menu", () -> commitAll(repository)), new SeparatorMenuItem(),
                item("Git.stash.save", () -> stash(repository)), create, tag, new SeparatorMenuItem(),
                new Menu(message("Git.remote.menu"), null, fetch, pull, push), new SeparatorMenuItem(),
                item("Git.config.open", () -> openConfiguration(repository)));
    }

    /** Show Changes: opens the Git status window on the repository, or on the project in its folder. */
    void showChanges(GitRepositoryInfo repository) {
        GitStatusViewProvider view = GitStatusViewProvider.instance();
        FileObject folder = FileUtil.toFileObject(repository.root().toFile());
        if (view != null && folder != null) {
            view.show(folder);
        }
    }

    /**
     * Commit All: commits every change of the working tree, as the Git status window does for a
     * project, with the message asked for. It reads the changes first, off the FX thread: with none
     * there is nothing to commit, and with a conflicted file nothing is, as staging it would call
     * the conflict resolved.
     */
    void commitAll(GitRepositoryInfo repository) {
        commitAll(repository, GitCommitDraft.of(""));
    }

    /** As {@link #commitAll(GitRepositoryInfo)}, with what {@code draft} tells at first. */
    private void commitAll(GitRepositoryInfo repository, GitCommitDraft draft) {
        Path root = repository.root();
        READS.post(() -> {
            VcsStatus status;
            String problem = null;
            try {
                status = GitClient.status(root);
            } catch (IOException | RuntimeException ex) {
                status = null;
                problem = ex.getMessage();
            }
            VcsStatus read = status;
            String said = problem;
            GitCommitDraft.Known known = GitCommitDraft.known(root);
            Platform.runLater(() -> {
                if (read == null) {
                    ErrorReporter.report(message("Git.commit.title"), message("Git.error"), said, null);
                } else if (read.hasConflicts()) {
                    inform("Git.commit.title", message("Git.commit.conflicts"));
                } else if (read.files(VcsCompareMode.HEAD_VS_WORKING_TREE).isEmpty() && known.last() == null) {
                    inform("Git.commit.title", message("Git.status.clean.HEAD_VS_WORKING_TREE"));
                } else {
                    askAndCommit(repository, repository.name(), read.files(VcsCompareMode.HEAD_VS_WORKING_TREE),
                            "Git.commit.all", draft, known, drafted -> GitClient.commitAll(root, drafted));
                }
            });
        });
    }

    /**
     * What an action that changes something is of: the files and the folders selected, each by
     * itself, and never the folder that holds them all. One that is in another of them is of
     * that one.
     *
     * @param paths those selected, without what is in another of them
     * @param named each as git names it from the working tree
     * @param name what they are called in a dialog: the name of one; the paths of several
     * @param listed whether the files that changed in them are listed to choose from: not for one file
     * @param outside one that is not in the working tree, or {@code null}: nothing is done then
     */
    record Chosen(List<Path> paths, List<String> named, String name, boolean listed, Path outside) {

        /** How many of several are named before the rest is counted. */
        private static final int NAMED = 3;

        static Chosen of(Path root, List<Path> selection) {
            if (selection.isEmpty()) {
                // Of nothing: none to act on, and none outside.
                return new Chosen(List.of(), List.of(), "", false, null);
            }
            Map<String, Path> all = new java.util.LinkedHashMap<>();
            for (Path path : selection) {
                String named = GitClient.named(root, path);
                if (named == null) {
                    return new Chosen(List.of(), List.of(), String.valueOf(path.getFileName()), false, path);
                }
                all.putIfAbsent(named, path);
            }
            List<String> named = all.keySet().stream().filter(path -> all.keySet().stream()
                    .noneMatch(other -> !other.equals(path) && GitClient.within(other, path))).toList();
            List<Path> paths = named.stream().map(all::get).toList();
            return new Chosen(paths, named, name(paths, named),
                    paths.size() > 1 || GitClient.isFolder(root, paths.getFirst()), null);
        }

        private static String name(List<Path> paths, List<String> named) {
            if (paths.size() == 1) {
                return String.valueOf(paths.getFirst().getFileName());
            }
            // By their paths: two folders of one name are told apart.
            return listed(named);
        }

        /** {@code paths} in one line: the first of them, and how many more there are. */
        static String listed(List<String> paths) {
            return paths.size() <= NAMED ? String.join(", ", paths)
                    : NbBundle.getMessage(GitBrowserActions.class, "Git.selection.more",
                            String.join(", ", paths.subList(0, NAMED)), paths.size() - NAMED);
        }

        /** Whether it is of the whole working tree. */
        boolean all() {
            return named.contains(".");
        }

        boolean several() {
            return paths.size() > 1;
        }

        /** Whether {@code file}, as git names it, is one of them or in one. */
        boolean has(String file) {
            return named.stream().anyMatch(one -> GitClient.within(one, file));
        }

        /** That one of them is outside the working tree. */
        String saysOutside() {
            return NbBundle.getMessage(GitBrowserActions.class, "Git.selection.outside", outside);
        }
    }

    /**
     * Add: stages {@code selection}, files and folders of the working tree, as they are on disk.
     * Nothing is said where nothing changed in them. With files in conflict among them it is
     * asked first: to git, adding one is saying that its conflict is resolved.
     */
    void add(GitRepositoryInfo repository, List<Path> selection) {
        Path root = repository.root();
        Supplier<GitClient.Result> add = () -> {
            Chosen chosen = Chosen.of(root, selection);
            return chosen.outside() != null ? new GitClient.Result(1, chosen.saysOutside())
                    : chosen.several() ? GitClient.withPaths(root, chosen.named(), "add", "-A")
                    : GitClient.add(root, chosen.paths().getFirst());
        };
        act(repository, "Git.add", () -> {
            List<String> conflicts = conflicts(root, selection);
            if (conflicts.isEmpty()) {
                GitClient.Result result = attempt(add);
                Platform.runLater(() -> finish("Git.add", result));
                return;
            }
            Platform.runLater(() -> {
                if (confirmed("Git.add", NbBundle.getMessage(GitBrowserActions.class, "Git.add.conflict",
                        Chosen.listed(conflicts)))) {
                    run("Git.add", repository, false, add);
                }
            });
        });
    }

    /** The files in conflict among {@code selection}, as git names them; none where git cannot tell. Runs git. */
    private static List<String> conflicts(Path root, List<Path> selection) {
        try {
            Chosen chosen = Chosen.of(root, selection);
            if (chosen.outside() != null) {
                return List.of();
            }
            List<String> args = new java.util.ArrayList<>(List.of("--literal-pathspecs", "diff", "--name-only", "-z",
                    "--diff-filter=U", "--"));
            args.addAll(chosen.named());
            GitClient.Result told = GitClient.result(root, Map.of("GIT_OPTIONAL_LOCKS", "0"), args.toArray(String[]::new));
            return told.exitCode() != 0 ? List.of()
                    : java.util.Arrays.stream(told.output().split("\0")).filter(path -> !path.isEmpty()).distinct().toList();
        } catch (RuntimeException ex) {
            // Add says what is wrong.
            return List.of();
        }
    }

    /** Ignore: writes each of {@code selection} to the {@code .gitignore} of the working tree ({@link GitIgnore}). */
    void ignore(GitRepositoryInfo repository, List<Path> selection) {
        run("Git.ignore", repository, true, List.of(repository.root().resolve(GitIgnore.FILE)),
                () -> each(repository.root(), selection, GitIgnore::ignore));
    }

    /** Unignore: takes each of {@code selection} out of the {@code .gitignore} of the working tree. */
    void unignore(GitRepositoryInfo repository, List<Path> selection) {
        run("Git.unignore", repository, true, List.of(repository.root().resolve(GitIgnore.FILE)),
                () -> each(repository.root(), selection, GitIgnore::unignore));
    }

    /**
     * Does {@code action} with each of {@code selection}, also after one that failed: what is
     * said is of all that did. Given the working tree, and one of them.
     */
    private static GitClient.Result each(Path root, List<Path> selection,
            java.util.function.BiFunction<Path, Path, GitClient.Result> action) {
        Chosen chosen = Chosen.of(root, selection);
        if (chosen.outside() != null) {
            return new GitClient.Result(1, chosen.saysOutside());
        }
        List<String> failed = new java.util.ArrayList<>();
        for (Path path : chosen.paths()) {
            GitClient.Result result = action.apply(root, path);
            if (result.exitCode() != 0) {
                failed.add(result.output().strip());
            }
        }
        return new GitClient.Result(failed.isEmpty() ? 0 : 1, String.join("\n", failed));
    }

    /**
     * Commit: commits the changes of {@code selection}, files and folders of the working tree,
     * and no other, with the message asked for; of the tree itself it is
     * {@link #commitAll(GitRepositoryInfo)}. It reads the changes first, off the FX thread, as
     * that does: with none in the selection there is nothing to commit, and with a conflicted
     * file there nothing is.
     */
    void commit(GitRepositoryInfo repository, List<Path> selection) {
        commit(repository, selection, null);
    }

    /**
     * Commits the changes of {@code folder}, which the Git window shows, as {@link #commit} does,
     * but that a merge that is not finished is concluded by it, as a whole, as git wants it.
     */
    void commitFolder(GitRepositoryInfo repository, Path folder) {
        commit(repository, List.of(folder), drafted -> GitClient.commitAll(folder, drafted));
    }

    /** @param every commits all of one file or folder; {@code null} for {@link GitClient#commitOf} */
    private void commit(GitRepositoryInfo repository, List<Path> selection,
            java.util.function.Function<GitCommitDraft, GitClient.Result> every) {
        Path root = repository.root();
        READS.post(() -> {
            Chosen chosen = Chosen.of(root, selection);
            VcsStatus status = null;
            String problem = null;
            try {
                if (chosen.outside() == null && !chosen.all()) {
                    status = GitClient.status(root);
                }
            } catch (IOException | RuntimeException ex) {
                problem = ex.getMessage();
            }
            VcsStatus read = status;
            String said = problem;
            GitCommitDraft.Known known = GitCommitDraft.known(root);
            Platform.runLater(() -> {
                String name = chosen.name();
                if (chosen.outside() != null) {
                    inform("Git.commit.title", chosen.saysOutside());
                } else if (chosen.all()) {
                    commitAll(repository);
                } else if (read == null) {
                    ErrorReporter.report(message("Git.commit.title"), message("Git.error"), said, null);
                } else {
                    List<VcsFileStatus> changes = read.files(VcsCompareMode.HEAD_VS_WORKING_TREE).stream()
                            .filter(file -> chosen.has(file.path(VcsCompareMode.HEAD_VS_WORKING_TREE)))
                            .toList();
                    if (changes.stream().anyMatch(VcsFileStatus::conflicted)) {
                        inform("Git.commit.title", message("Git.commit.conflicts"));
                    } else if (changes.isEmpty() && known.last() == null) {
                        inform("Git.commit.title", NbBundle.getMessage(GitBrowserActions.class, "Git.commit.nothing", name));
                    } else {
                        // Of several, the files that are listed, also with every one of them ticked.
                        askAndCommit(repository, name, chosen.listed() || changes.isEmpty() ? changes : null,
                                "Git.commit.title", null, known, every != null ? every : chosen.several() ? null
                                        : drafted -> GitClient.commitOf(root, chosen.paths().getFirst(), drafted));
                    }
                }
            });
        });
    }

    /**
     * Asks for the message of a commit, and commits with it. Of a folder, its files that
     * changed are listed to choose from, all of them at first: with some left out, those chosen
     * are committed and no other. From a commit of what is selected, Commit All... goes on to
     * that of the repository, with the message as it is by then: what the tool bar has selected
     * is first seen here.
     *
     * @param name the file or the folder that is committed, as it is said over the message
     * @param changes the files of a folder that changed, or {@code null} for a commit of one file;
     *        empty when nothing changed: the last commit can be amended then, and no other made
     * @param okKey what the button that commits says
     * @param all what a commit of every change of the repository has at first, or {@code null}
     *        for one of what is selected
     * @param known what git knows: who commits, and the last commit, which can be amended
     * @param commit commits all of it; {@code null} to commit the files ticked, also when all are
     */
    private void askAndCommit(GitRepositoryInfo repository, String name, List<VcsFileStatus> changes, String okKey,
            GitCommitDraft all, GitCommitDraft.Known known,
            java.util.function.Function<GitCommitDraft, GitClient.Result> commit) {
        boolean none = changes != null && changes.isEmpty();
        FileList files = changes == null || none ? null : new FileList(changes);
        Label scope = new Label(NbBundle.getMessage(GitBrowserActions.class,
                none ? "Git.commit.scope.none" : "Git.commit.scope.file", name));
        if (files != null) {
            scope.textProperty().bind(files.chosen().map(chosen -> NbBundle.getMessage(GitBrowserActions.class,
                    files.all() ? "Git.commit.scope" : "Git.commit.scope.some", chosen.intValue(), name, changes.size())));
        }
        scope.setWrapText(true);
        scope.getStyleClass().add("git-commit-scope");
        TextArea text = new TextArea(all == null ? "" : all.message());
        text.setPromptText(message("Git.commit.message"));
        text.setPrefRowCount(5);
        text.setPrefColumnCount(36);
        text.setWrapText(true);
        GridPane.setVgrow(text, Priority.ALWAYS);
        TextField author = new TextField(known.author());
        TextField committer = new TextField(known.committer());
        // How one is written, where nothing is, and said when one is not: OK is disabled then.
        author.setPromptText(message("Git.commit.person"));
        committer.setPromptText(message("Git.commit.person"));
        Label person = new Label(message("Git.commit.person.how"));
        person.getStyleClass().addAll("git-dialog-note", "git-dialog-warning", "git-commit-person");
        person.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> !GitCommitDraft.isPerson(author.getText()) || !GitCommitDraft.isPerson(committer.getText()),
                author.textProperty(), committer.textProperty()));
        person.managedProperty().bind(person.visibleProperty());
        CheckBox amend = new CheckBox(message("Git.commit.amend"));
        amend.setDisable(known.last() == null);
        Label pushed = new Label(message("Git.commit.amend.pushed"));
        pushed.getStyleClass().addAll("git-dialog-note", "git-dialog-warning");
        pushed.visibleProperty().bind(amend.selectedProperty().map(amends -> amends && known.pushed()));
        pushed.managedProperty().bind(pushed.visibleProperty());
        // The message and the author of the commit that is amended, not over what was typed.
        amend.selectedProperty().addListener((observable, was, amends) -> {
            if (author.getText().equals(amends ? known.author() : known.lastAuthor())) {
                author.setText(amends ? known.lastAuthor() : known.author());
            }
            if (amends && text.getText().isBlank()) {
                text.setText(known.lastMessage());
            } else if (!amends && text.getText().equals(known.lastMessage())) {
                text.clear();
            }
        });
        if (all != null) {
            amend.setSelected(all.amended() != null && known.last() != null);
            if (all.author() != null) {
                author.setText(all.author());
            }
            if (all.committer() != null) {
                committer.setText(all.committer());
            }
        }
        // Only what differs from what git takes by itself is told to it.
        Supplier<GitCommitDraft> draft = () -> new GitCommitDraft(text.getText().strip(),
                amend.isSelected() ? known.last() : null,
                author.getText().equals(amend.isSelected() ? known.lastAuthor() : known.author()) ? null : author.getText(),
                committer.getText().equals(known.committer()) ? null : committer.getText());
        Form form = new Form("Git.commit.title", null, null, null);
        form.add(scope);
        if (files != null) {
            form.add(files.view());
        }
        form.add(text);
        form.add(amend);
        form.add(pushed);
        form.add("Git.commit.author", author);
        form.add("Git.commit.committer", committer);
        form.add(person);
        form.okText(message(okKey));
        if (all == null) {
            form.instead(message("Git.commit.menu"), message("Git.commit.menu.tip"),
                    () -> commitAll(repository, draft.get()));
        }
        // Nothing to commit without a message, nor with no file chosen, but to amend what is told
        // of the last commit; nor by someone git cannot be told.
        java.util.function.BooleanSupplier invalid = () -> {
            GitCommitDraft drafted = draft.get();
            return drafted.message().isBlank()
                    || (none || files != null && files.chosen().getValue().intValue() == 0) && drafted.amended() == null
                    || drafted.author() != null && !GitCommitDraft.isPerson(drafted.author())
                    || drafted.committer() != null && !GitCommitDraft.isPerson(drafted.committer());
        };
        List<javafx.beans.Observable> typed = new java.util.ArrayList<>(List.of(text.textProperty(),
                amend.selectedProperty(), author.textProperty(), committer.textProperty()));
        if (files != null) {
            typed.add(files.chosen());
        }
        form.invalidWhen(Bindings.createBooleanBinding(invalid::getAsBoolean,
                typed.toArray(javafx.beans.Observable[]::new)));
        if (form.confirmed(text)) {
            GitCommitDraft said = draft.get();
            List<String> some = none ? List.of() : files == null || files.all() && commit != null ? null : files.paths();
            // Read again by the commit: the changes may hold a conflict by now.
            run("Git.commit.title", repository, false, () -> some == null ? commit.apply(said)
                    : GitClient.commitOf(repository.root(), some, said));
        }
    }

    /** Fetch: fetches from every remote of the repository. */
    void fetch(GitRepositoryInfo repository) {
        runRemote("Git.remote.fetch", "Git.remote.fetchingAll", "Git.remote.fetchedAll", repository, repository.name(), false,
                () -> GitRemotes.fetchAll(repository.root()));
    }

    /**
     * Pull: merges into the branch that is checked out the one it tracks, once that is agreed to.
     * What is agreed to is what the browser last read: the command reads again, and does nothing
     * when another branch is checked out by then, or another one tracked.
     */
    void pull(GitRepositoryInfo repository) {
        Branch branch = current(repository);
        if (branch != null && branch.upstream() != null && confirmed("Git.remote.pull.title", NbBundle.getMessage(
                GitBrowserActions.class, "Git.remote.pull.question", branch.upstream(), branch.name())
                + "\n\n" + message("Git.remote.pull.how"))) {
            runRemote("Git.remote.pull.title", "Git.remote.pulling", "Git.remote.pulled", repository, branch.upstream(), true,
                    () -> GitRemotes.pull(repository.root(), branch));
        }
    }

    /**
     * Push: pushes the branch that is checked out to the one it tracks, once that is agreed to; as
     * {@link #pull(GitRepositoryInfo)}, nothing of a repository that changed since.
     */
    void push(GitRepositoryInfo repository) {
        Branch branch = current(repository);
        if (branch != null && branch.upstream() != null && confirmed("Git.remote.push.title", NbBundle.getMessage(
                GitBrowserActions.class, "Git.remote.push.question", branch.name(), branch.upstream()))) {
            runRemote("Git.remote.push.title", "Git.remote.pushing", "Git.remote.pushed", repository, branch.upstream(), false,
                    () -> GitRemotes.push(repository.root(), branch));
        }
    }

    /**
     * Fetch, of a remote that is asked for: the one the branch checked out tracks a branch of at
     * first, or the first of the repository.
     */
    void fetchFrom(GitRepositoryInfo repository) {
        ComboBox<String> from = remotes(repository);
        Form form = new Form("Git.remote.fetch.title", null, null, null);
        form.add("Git.remote.name", from);
        form.okText(message("Git.remote.fetch"));
        if (form.confirmed(from)) {
            Remote remote = remote(repository, from.getValue());
            if (remote != null) {
                fetch(repository, remote);
            }
        }
    }

    /**
     * Pull, from a branch of a remote that is asked for, into the branch that is checked out: the
     * branch it tracks at first, or the one of its name. The branches the repository knows of
     * the remote are there to choose from, and another can be typed.
     */
    void pullFrom(GitRepositoryInfo repository) {
        Branch branch = current(repository);
        if (branch == null || repository.remotes().isEmpty()) {
            return;
        }
        ComboBox<String> from = remotes(repository);
        ComboBox<String> name = new ComboBox<>();
        name.setEditable(true);
        name.setMaxWidth(Double.MAX_VALUE);
        Runnable propose = () -> {
            Remote remote = remote(repository, from.getValue());
            List<String> known = remote == null ? List.of() : repository.remoteBranches().stream()
                    .filter(theirs -> theirs.name().startsWith(remote.name() + "/")).map(Branch::localName)
                    .filter(theirs -> !"HEAD".equals(theirs)).toList();
            name.getItems().setAll(known);
            String tracked = GitRemotes.trackedIn(branch, remote);
            name.getEditor().setText(tracked != null ? tracked : known.contains(branch.name()) || known.isEmpty()
                    ? branch.name() : known.get(0));
        };
        from(from, propose);
        Label into = new Label(NbBundle.getMessage(GitBrowserActions.class, "Git.remote.pull.into", branch.name())
                + "\n" + message("Git.remote.pull.how"));
        into.setWrapText(true);
        into.getStyleClass().add("git-commit-scope");
        Form form = new Form("Git.remote.pull.title", null, null, null);
        form.add("Git.remote.name", from);
        form.add("Git.remote.branch", name);
        form.add(into);
        form.okText(message("Git.remote.pull.ok"));
        ObservableValue<String> typed = name.getEditor().textProperty().map(String::strip);
        form.invalidWhen(typed.map(text -> !GitRemotes.validBranch(text)));
        if (form.confirmed(name)) {
            Remote remote = remote(repository, from.getValue());
            String pulled = typed.getValue();
            if (remote != null) {
                runRemote("Git.remote.pull.title", "Git.remote.pulling", "Git.remote.pulled", repository,
                        remote.name() + "/" + pulled, true, () -> GitRemotes.pull(repository.root(), remote, pulled, branch));
            }
        }
    }

    /**
     * Push, of the branch that is checked out, to a branch of a remote that is asked for: the
     * branch it tracks at first, or one of its name, which the remote is given when it has none.
     * It tracks that one from then on when asked to, which is proposed for a branch that tracks none.
     */
    void pushTo(GitRepositoryInfo repository) {
        Branch branch = current(repository);
        if (branch == null || repository.remotes().isEmpty()) {
            return;
        }
        ComboBox<String> to = remotes(repository);
        TextField name = nameField("");
        from(to, () -> {
            String tracked = GitRemotes.trackedIn(branch, remote(repository, to.getValue()));
            name.setText(tracked != null ? tracked : branch.name());
        });
        CheckBox track = new CheckBox(message("Git.remote.push.track"));
        track.setSelected(branch.upstream() == null);
        Label pushed = new Label(NbBundle.getMessage(GitBrowserActions.class, "Git.remote.push.of", branch.name()));
        pushed.setWrapText(true);
        pushed.getStyleClass().add("git-commit-scope");
        Form form = new Form("Git.remote.push.title", null, null, null);
        form.add(pushed);
        form.add("Git.remote.name", to);
        form.add("Git.remote.branch", name);
        form.add(track);
        form.okText(message("Git.remote.push.ok"));
        form.invalidWhen(name.textProperty().map(text -> !GitRemotes.validBranch(text.strip())));
        if (form.confirmed(name)) {
            Remote remote = remote(repository, to.getValue());
            String given = name.getText().strip();
            boolean tracked = track.isSelected();
            if (remote != null) {
                runRemote("Git.remote.push.title", "Git.remote.pushing", "Git.remote.pushed", repository,
                        remote.name() + "/" + given, false,
                        () -> GitRemotes.push(repository.root(), remote, branch, given, tracked));
            }
        }
    }

    /** Does {@code propose} now and whenever another remote is chosen. */
    private static void from(ComboBox<String> remotes, Runnable propose) {
        remotes.valueProperty().subscribe(chosen -> propose.run());
    }

    /**
     * The remotes of {@code repository} to choose one from: at first the one the branch checked
     * out tracks a branch of, or the first.
     */
    private static ComboBox<String> remotes(GitRepositoryInfo repository) {
        ComboBox<String> remotes = new ComboBox<>();
        repository.remotes().forEach(remote -> remotes.getItems().add(remote.name()));
        Branch branch = current(repository);
        remotes.setValue(repository.remotes().stream().filter(remote -> GitRemotes.trackedIn(branch, remote) != null)
                .map(Remote::name).findFirst()
                .orElse(remotes.getItems().isEmpty() ? null : remotes.getItems().get(0)));
        remotes.setMaxWidth(Double.MAX_VALUE);
        return remotes;
    }

    private static Remote remote(GitRepositoryInfo repository, String name) {
        return repository.remotes().stream().filter(remote -> remote.name().equals(name)).findFirst().orElse(null);
    }

    /**
     * Switch To Branch: checks out another branch of the repository, chosen among them. A branch
     * of a remote that the repository has none of the name of is there too: a branch of its name
     * is started from it and checked out, which tracks it, and that is said before it is done.
     * With no other branch that is said, and nothing asked.
     */
    void switchBranch(GitRepositoryInfo repository) {
        List<Branch> others = new java.util.ArrayList<>(repository.localBranches().stream()
                .filter(branch -> !branch.active()).toList());
        repository.remoteBranches().stream()
                .filter(branch -> !"HEAD".equals(branch.localName()) && !hasLocal(repository, branch.localName()))
                .forEach(others::add);
        if (others.isEmpty()) {
            inform("Git.branch.switch.title", message("Git.branch.switch.none"));
            return;
        }
        ComboBox<String> to = new ComboBox<>();
        others.forEach(branch -> to.getItems().add(branch.name()));
        to.setValue(others.get(0).name());
        to.setMaxWidth(Double.MAX_VALUE);
        ObservableValue<Branch> chosen = to.valueProperty().map(name -> others.stream()
                .filter(branch -> branch.name().equals(name)).findFirst().orElse(null));
        Label started = new Label();
        started.setWrapText(true);
        started.getStyleClass().add("git-commit-scope");
        started.textProperty().bind(chosen.map(branch -> branch.remote() ? NbBundle.getMessage(
                GitBrowserActions.class, "Git.branch.switch.started", branch.localName(), branch.name()) : ""));
        started.visibleProperty().bind(started.textProperty().isNotEmpty());
        started.managedProperty().bind(started.visibleProperty());
        Form form = new Form("Git.branch.switch.title", null, null, null);
        form.add("Git.branch.switch.to", to);
        form.add(started);
        form.okText(message("Git.branch.switch.ok"));
        if (form.confirmed(to)) {
            Branch branch = chosen.getValue();
            if (branch != null) {
                run("Git.branch.switch.title", repository, true, () -> branch.remote()
                        ? GitBranches.create(repository.root(), branch.localName(), branch, true)
                        : GitBranches.checkout(repository.root(), branch));
            }
        }
    }

    /**
     * Diff To Tracked: what differs in {@code file}, a file or a folder of the working tree,
     * between the branch that the one checked out tracks and the working tree.
     */
    void diffToTracked(GitRepositoryInfo repository, FileObject file) {
        Branch branch = current(repository);
        if (branch != null && branch.upstream() != null) {
            diffTo(repository, file, branch.upstream(), tracked(branch));
        }
    }

    /** What names the branch that {@code branch} tracks to git, be it one of a remote or of the repository itself. */
    static String tracked(Branch branch) {
        return branch.name() + "@{upstream}";
    }

    /**
     * Diff To...: what differs in {@code file} between a revision that is asked for - a branch, a
     * tag, or whatever names a commit - and the working tree.
     */
    void diffTo(GitRepositoryInfo repository, FileObject file) {
        ComboBox<String> revision = revisions(repository, true);
        Form form = new Form("Git.diff.to.title", null, null, "Git.diff.to.prompt");
        form.add("Git.branch.revision", revision);
        form.okText(message("Git.diff"));
        ObservableValue<String> typed = revision.getEditor().textProperty().map(String::strip);
        form.invalidWhen(typed.map(text -> !GitRevert.valid(text)));
        if (form.confirmed(revision)) {
            diffTo(repository, file, typed.getValue(), typed.getValue());
        }
    }

    /**
     * Opens the diff of {@code file} between {@code revision} and the working tree, once the
     * commit it names is known; what names none is said, as a failure.
     *
     * @param shown the revision as the diff names it
     * @param revision the revision as git is asked for it
     */
    private void diffTo(GitRepositoryInfo repository, FileObject file, String shown, String revision) {
        GitDiff.Target target = GitDiff.target(file);
        if (target == null) {
            return;
        }
        READS.post(() -> {
            GitClient.Result id = attempt(() -> GitRevisionDiff.resolve(target.root(), revision));
            Platform.runLater(() -> {
                if (id.exitCode() != 0) {
                    failed.accept(message("Git.diff.to.title"), id.output().strip());
                } else {
                    GitRevisionDiff.open(target.root(), target.path(), target.single(), target.name(), shown, id.output());
                }
            });
        });
    }

    /** Open Configuration: opens the configuration file of the repository in the editor. */
    void openConfiguration(GitRepositoryInfo repository) {
        Path root = repository.root();
        READS.post(() -> {
            FileObject file;
            String problem = null;
            try {
                file = FileUtil.toFileObject(GitRefs.configFile(root).toFile());
            } catch (IOException | RuntimeException ex) {
                file = null;
                problem = ex.getMessage();
            }
            FileObject config = file;
            String said = problem;
            Platform.runLater(() -> {
                ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
                if (config != null && config.isData() && content != null) {
                    content.openFile(config, null);
                } else if (said != null) {
                    ErrorReporter.report(message("Git.config.open"), message("Git.error"), said.strip(), null);
                }
            });
        });
    }

    /** The entries of the context menu of the remotes of {@code repository}. */
    List<MenuItem> remoteItems(GitRepositoryInfo repository) {
        return List.of(item("Git.remote.add", () -> addRemote(repository)));
    }

    /**
     * The entries of the context menu of {@code remote}, a remote of {@code repository}, or of an
     * address of it: of the one it is fetched from those that fetch, of the one it is pushed to the
     * one that pushes. There is nothing to pull into or to push while no branch is checked out.
     *
     * @param kind what the row is of: the remote, or one of its addresses
     */
    List<MenuItem> items(GitRepositoryInfo repository, Remote remote, RepositoryTree.Kind kind) {
        boolean detached = current(repository) == null;
        MenuItem fetch = item("Git.remote.fetch", () -> fetch(repository, remote));
        MenuItem pull = item("Git.remote.pull", () -> pull(repository, remote));
        pull.setDisable(detached);
        MenuItem push = item("Git.remote.push", () -> push(repository, remote));
        push.setDisable(detached);
        return switch (kind) {
            case FETCH_URL -> List.of(fetch, pull);
            case PUSH_URL -> List.of(push);
            default -> List.of(fetch, pull, push, new SeparatorMenuItem(),
                    item("Git.remote.remove", () -> remove(repository, remote)));
        };
    }

    /** Add Remote: names an address the repository is fetched from and pushed to. */
    void addRemote(GitRepositoryInfo repository) {
        // The first remote of a repository is called origin, by everyone.
        TextField name = nameField(repository.remotes().isEmpty() ? "origin" : "");
        TextField url = nameField("");
        url.setPrefColumnCount(36);
        Form form = new Form("Git.remote.add.title", null, null, null);
        form.add("Git.remote.name", name);
        form.add("Git.remote.url", url);
        form.invalidWhen(Bindings.createBooleanBinding(() -> name.getText().isBlank() || url.getText().isBlank(),
                name.textProperty(), url.textProperty()));
        if (form.confirmed(name.getText().isEmpty() ? name : url)) {
            String added = name.getText().strip();
            String address = url.getText().strip();
            run("Git.remote.add.title", repository, false, () -> GitRemotes.add(repository.root(), added, address));
        }
    }

    /** Fetch: fetches from the remote. */
    void fetch(GitRepositoryInfo repository, Remote remote) {
        runRemote("Git.remote.fetch", "Git.remote.fetching", "Git.remote.fetched", repository, remote.name(), false,
                () -> GitRemotes.fetch(repository.root(), remote));
    }

    /** Pull: fetches from the remote and merges into the branch that is checked out, once that is agreed to. */
    void pull(GitRepositoryInfo repository, Remote remote) {
        Branch branch = current(repository);
        if (branch != null && confirmed("Git.remote.pull.title", NbBundle.getMessage(GitBrowserActions.class,
                "Git.remote.pull.question", remote.name(), branch.name())
                + "\n\n" + message("Git.remote.pull.how"))) {
            runRemote("Git.remote.pull.title", "Git.remote.pulling", "Git.remote.pulled", repository, remote.name(), true,
                    () -> GitRemotes.pull(repository.root(), remote, branch));
        }
    }

    /** Push: pushes the branch that is checked out to the remote, once that is agreed to. */
    void push(GitRepositoryInfo repository, Remote remote) {
        Branch branch = current(repository);
        if (branch != null && confirmed("Git.remote.push.title", NbBundle.getMessage(GitBrowserActions.class,
                "Git.remote.push.question", branch.name(), remote.name()))) {
            runRemote("Git.remote.push.title", "Git.remote.pushing", "Git.remote.pushed", repository, remote.name(), false,
                    () -> GitRemotes.push(repository.root(), remote, branch));
        }
    }

    /** Remove Remote: forgets the remote, and what the repository knows of its branches. */
    void remove(GitRepositoryInfo repository, Remote remote) {
        if (confirmed("Git.remote.remove.title", NbBundle.getMessage(GitBrowserActions.class,
                "Git.remote.remove.question", remote.name()))) {
            run("Git.remote.remove.title", repository, false, () -> GitRemotes.remove(repository.root(), remote));
        }
    }

    /** The branch that is checked out in {@code repository}, or {@code null} on none. */
    static Branch current(GitRepositoryInfo repository) {
        return repository.localBranches().stream().filter(Branch::active).findFirst().orElse(null);
    }

    /**
     * Runs {@code command}, which talks to a remote and takes its time, as {@link #run} does, with
     * the status bar telling that it runs and that it is done.
     *
     * @param runningKey what the status bar says meanwhile, of {@code from}
     * @param doneKey what it says once the command succeeded, of {@code from}
     * @param from what is fetched from or pushed to, as the status bar names it
     */
    private void runRemote(String titleKey, String runningKey, String doneKey, GitRepositoryInfo repository, String from,
            boolean changesFiles, Supplier<GitClient.Result> command) {
        // Before it is said to run.
        if (changesFiles && !GitUnsaved.saved(message(titleKey), repository.root(), List.of(repository.root()), failed)) {
            return;
        }
        StatusMessageService status = Lookup.getDefault().lookup(StatusMessageService.class);
        if (status != null) {
            status.setMessage(NbBundle.getMessage(GitBrowserActions.class, runningKey, from));
        }
        run(titleKey, repository, changesFiles, () -> {
            GitClient.Result result = null;
            try {
                result = command.get();
                return result;
            } finally {
                // Also of a command that could not be run: the status bar does not go on saying it runs.
                if (status != null) {
                    String said = result != null && result.exitCode() == 0
                            ? NbBundle.getMessage(GitBrowserActions.class, doneKey, from) : null;
                    Platform.runLater(() -> status.setMessage(said));
                }
            }
        });
    }

    /**
     * Checkout Revision: checks the branch or the tag out, or a new branch started from it - which
     * is what is proposed for a remote branch that has no local one of its name yet.
     */
    void checkout(GitRepositoryInfo repository, Revision revision) {
        // A branch of a remote proposes a local one of its name, while there is none.
        String proposed = proposedName(repository, revision);
        boolean active = revision instanceof Branch branch && branch.active();
        CheckBox asNew = new CheckBox(message("Git.branch.checkout.asNew"));
        TextField name = nameField(revision instanceof Branch branch && branch.remote() ? branch.localName() : "");
        // So is the branch that is checked out, which is only checked out as another one.
        asNew.setSelected(!proposed.isEmpty() || active);
        name.disableProperty().bind(asNew.selectedProperty().not());
        Form form = new Form("Git.branch.checkout.title", repository, revision, "Git.branch.checkout.prompt");
        form.add(asNew);
        form.add("Git.branch.name", name);
        // The branch that is checked out is only checked out as another one.
        form.invalidWhen(Bindings.createBooleanBinding(
                () -> asNew.isSelected() ? name.getText().isBlank() : active,
                asNew.selectedProperty(), name.textProperty()));
        if (form.confirmed(asNew.isSelected() ? name : asNew)) {
            boolean create = asNew.isSelected();
            String created = name.getText().strip();
            run("Git.branch.checkout.title", repository, true, () -> create
                    ? GitBranches.create(repository.root(), created, revision, true)
                    : GitBranches.checkout(repository.root(), revision));
        }
    }

    /**
     * Checkout Revision, of the repository and of no revision yet: asks for one - a branch, a
     * tag, or whatever names a commit - and checks it out, or a new branch started from it. What
     * is no branch of the repository is checked out on no branch, which is said before it is done.
     */
    void checkoutRevision(GitRepositoryInfo repository) {
        Branch current = current(repository);
        List<String> local = repository.localBranches().stream().map(Branch::name).toList();
        ComboBox<String> revision = revisions(repository, false);
        CheckBox asNew = new CheckBox(message("Git.branch.checkout.asNew"));
        TextField name = nameField("");
        name.disableProperty().bind(asNew.selectedProperty().not());
        Label detached = new Label(message("Git.commit.checkout.detached"));
        detached.setWrapText(true);
        detached.getStyleClass().add("git-commit-scope");
        ObservableValue<String> typed = revision.getEditor().textProperty().map(String::strip);
        detached.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> !asNew.isSelected() && GitRevert.valid(typed.getValue()) && !local.contains(typed.getValue()),
                asNew.selectedProperty(), typed));
        detached.managedProperty().bind(detached.visibleProperty());
        // Of a branch of a remote a new one of its name is proposed, as by the menu of that branch
        // in the Repository Browser; not over a name that was typed.
        String[] proposed = {""};
        // Once the user ticks it or not, it is theirs: left as it is from then on.
        boolean[] touched = {false};
        asNew.setOnAction(event -> touched[0] = true);
        typed.subscribe(text -> {
            if (name.getText().equals(proposed[0])) {
                String before = proposed[0];
                proposed[0] = repository.remoteBranches().stream().filter(branch -> branch.name().equals(text))
                        .findFirst().map(branch -> proposedName(repository, branch)).orElse("");
                name.setText(proposed[0]);
                if (touched[0]) {
                    return;
                }
                if (!proposed[0].isEmpty()) {
                    asNew.setSelected(true);
                } else if (!before.isEmpty()) {
                    asNew.setSelected(false);
                }
            }
        });
        Form form = new Form("Git.branch.checkout.title", null, null, "Git.branch.checkout.prompt");
        form.add("Git.branch.revision", revision);
        form.add(asNew);
        form.add("Git.branch.name", name);
        form.add(detached);
        form.okText(message("Git.checkout"));
        // The branch that is checked out is only checked out as another one.
        form.invalidWhen(Bindings.createBooleanBinding(
                () -> !GitRevert.valid(typed.getValue())
                        || (asNew.isSelected() ? !GitRemotes.validBranch(name.getText())
                                : current != null && current.name().equals(typed.getValue())),
                asNew.selectedProperty(), name.textProperty(), typed));
        if (form.confirmed(revision)) {
            String chosen = typed.getValue();
            String created = asNew.isSelected() ? name.getText().strip() : null;
            run("Git.branch.checkout.title", repository, true,
                    () -> GitRevert.checkoutRevision(repository.root(), chosen, created));
        }
    }

    /**
     * Checkout Files: takes {@code selection}, files and folders of the working tree, back to
     * what they are in a revision that is asked for, or in the index. Their changes since are
     * lost, which is said before it is done. But for one file, the files that differ from what is
     * chosen are in a table to choose from, all of them at first, and read again when another
     * revision is typed or the index chosen: with some left out, those ticked are taken back and
     * no other.
     * <p>
     * What differs is what is on disk. A change that is only staged, of a file that is on disk as
     * in the revision, is not listed and stays staged: nothing of the file would change, and
     * Revert Modifications is what takes back what is staged.
     */
    void checkoutFiles(GitRepositoryInfo repository, List<Path> selection) {
        Path root = repository.root();
        Chosen selected = Chosen.of(root, selection);
        if (selected.outside() != null) {
            inform("Git.checkout.files.title", selected.saysOutside());
            return;
        }
        String name = selected.name();
        boolean folder = selected.listed();
        ToggleGroup from = new ToggleGroup();
        RadioButton fromRevision = new RadioButton(message("Git.checkout.files.revision"));
        RadioButton fromIndex = new RadioButton(message("Git.checkout.files.index"));
        fromRevision.setToggleGroup(from);
        fromIndex.setToggleGroup(from);
        fromRevision.setSelected(true);
        ComboBox<String> revision = revisions(repository, true);
        revision.getEditor().setText("HEAD");
        revision.setAccessibleText(message("Git.checkout.files.revision"));
        revision.disableProperty().bind(fromRevision.selectedProperty().not());
        Label lost = new Label(NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.files.lost", name));
        lost.setWrapText(true);
        lost.getStyleClass().add("git-commit-scope");
        Form form = new Form("Git.checkout.files.title", null, null, null);
        form.add(new Label(NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.files.prompt", name)));
        form.add(fromRevision);
        // The two choices are in from what asks for one of them; the revision, of the first of
        // the two, is under it and further in.
        GridPane.setMargin(fromRevision, new javafx.geometry.Insets(0, 0, 0, 16));
        GridPane.setMargin(fromIndex, new javafx.geometry.Insets(0, 0, 0, 16));
        GridPane.setMargin(revision, new javafx.geometry.Insets(0, 0, 0, 40));
        form.add(revision);
        form.add(fromIndex);
        ObservableValue<String> typed = revision.getEditor().textProperty().map(String::strip);
        // Of a folder, its files that differ from what is chosen, to choose from: read again as that changes.
        FileList files = folder ? new FileList(4) : null;
        javafx.beans.property.BooleanProperty reading = new javafx.beans.property.SimpleBooleanProperty();
        // Counts the reads asked for: one that is not the last is given up, and shows nothing.
        AtomicInteger asked = new AtomicInteger();
        // Not at every letter: once what is typed has stood for a moment.
        javafx.animation.PauseTransition typing = new javafx.animation.PauseTransition(javafx.util.Duration.millis(300));
        if (files != null) {
            // Headed, and set apart from the choice over it: the table is of either, not of the last one.
            Label heading = new Label();
            heading.setWrapText(true);
            heading.getStyleClass().add("git-file-list-heading");
            heading.textProperty().bind(Bindings.createStringBinding(() -> reading.get() || files.view().getItems().isEmpty()
                    ? NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.files.heading", name)
                    : NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.files.heading.some",
                            files.chosen().getValue().intValue(), files.view().getItems().size(), name),
                    reading, files.chosen(), files.view().getItems()));
            heading.setLabelFor(files.view());
            GridPane.setMargin(heading, new javafx.geometry.Insets(10, 0, 0, 0));
            form.add(heading);
            form.add(files.view());
            Runnable read = () -> {
                int mine = asked.incrementAndGet();
                String chosen = fromRevision.isSelected() ? typed.getValue() : null;
                files.set(List.of(), file -> "");
                if (chosen != null && !GitRevert.valid(chosen)) {
                    reading.set(false);
                    files.say(NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.invalid", chosen));
                    return;
                }
                reading.set(true);
                files.say(message("Git.revision.loading"));
                READS.post(() -> {
                    Differing differing;
                    try {
                        differing = differ.differing(root, selected.paths(), chosen, () -> mine != asked.get());
                    } catch (CancellationException ex) {
                        // Another is asked for by now, or the dialog is closed.
                        return;
                    }
                    Platform.runLater(() -> {
                        // Not what is asked for by now: another revision is typed, or the index chosen.
                        if (mine == asked.get()) {
                            reading.set(false);
                            files.say(differing.problem() != null ? differing.problem()
                                    : NbBundle.getMessage(GitBrowserActions.class, "Git.checkout.files.same", name));
                            files.set(differing.files(), file -> GitStatusPane.label(
                                    file.conflicted() ? VcsChangeKind.CONFLICTED : file.unstaged()));
                            // Its conflict would be gone, and what was done of it: only when it is asked for.
                            files.view().getItems().stream().filter(row -> row.file().conflicted())
                                    .forEach(row -> row.chosen().set(false));
                        }
                    });
                });
            };
            typing.setOnFinished(event -> read.run());
            typed.subscribe((before, now) -> {
                // The files listed are of another revision from now on, and not of the one typed:
                // not shown as if they were of it.
                asked.incrementAndGet();
                files.set(List.of(), file -> "");
                files.say(message("Git.revision.loading"));
                reading.set(true);
                typing.playFromStart();
            });
            fromRevision.selectedProperty().subscribe((before, now) -> {
                typing.stop();
                read.run();
            });
            read.run();
        }
        form.add(lost);
        form.okText(message("Git.checkout"));
        form.invalidWhen(files == null
                ? Bindings.createBooleanBinding(() -> fromRevision.isSelected() && !GitRevert.valid(typed.getValue()),
                        fromRevision.selectedProperty(), typed)
                // Nothing to check out while they are read, nor with none that differs or none chosen.
                : Bindings.createBooleanBinding(() -> reading.get() || files.chosen().getValue().intValue() == 0
                        || fromRevision.isSelected() && !GitRevert.valid(typed.getValue()),
                        reading, files.chosen(), fromRevision.selectedProperty(), typed));
        boolean confirmed = form.confirmed(revision);
        // Nothing is read for a dialog that is closed.
        typing.stop();
        asked.incrementAndGet();
        if (confirmed) {
            String chosen = fromRevision.isSelected() ? typed.getValue() : null;
            // Those ticked and no other, also with every one ticked: of the folder, git would take back
            // what is not listed too - a change that is only staged, what was changed meanwhile.
            List<String> listed = files == null ? null : files.paths();
            run("Git.checkout.files.title", repository, true,
                    listed == null ? selected.paths() : listed.stream().map(root::resolve).toList(),
                    () -> listed == null ? GitRevert.checkoutFiles(root, selected.paths().getFirst(), chosen)
                            : GitRevert.checkoutFiles(root, listed, chosen));
        }
    }

    /**
     * What a checkout of files would change.
     *
     * @param files the files that differ, each with how the working tree has it changed
     * @param problem why they could not be told, or {@code null}
     */
    record Differing(List<VcsFileStatus> files, String problem) {
    }

    /**
     * The files of {@code selection}, in the working tree at {@code root}, that a
     * checkout from {@code revision} - from the index, for {@code null} - would change: those
     * that differ from it and that it has. A file that is new since then is not among them: it
     * stays. One in conflict is told as such from a revision, which would end its conflict, and
     * left out from the index, which has no one state of it to give. Runs git: not for the FX thread.
     *
     * @param cancelled whether they are no longer wanted: git is ended then
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static Differing differing(Path root, List<Path> selection, String revision, BooleanSupplier cancelled) {
        Chosen chosen = Chosen.of(root, selection);
        if (chosen.outside() != null) {
            return new Differing(List.of(), chosen.saysOutside());
        }
        try {
            String id = null;
            if (revision != null) {
                GitClient.Result resolved = GitRevisionDiff.resolve(root, revision, cancelled);
                if (resolved.exitCode() != 0) {
                    return new Differing(List.of(), resolved.output().strip());
                }
                id = resolved.output();
            }
            List<VcsFileStatus> files = new java.util.ArrayList<>();
            for (String named : chosen.named()) {
                // Asked for by itself: compared with a revision, git tells one in conflict as modified.
                GitClient.Result unmerged = GitClient.result(root, java.util.Map.of(), cancelled, "--literal-pathspecs",
                        "diff", "--name-only", "-z", "--diff-filter=U", "--", named);
                if (unmerged.exitCode() != 0) {
                    return new Differing(List.of(), unmerged.output().strip());
                }
                java.util.Set<String> conflicts = new java.util.HashSet<>(List.of(unmerged.output().split("\0")));
                for (GitRevisionDiff.Change change : GitRevisionDiff.changes(root, id, ".".equals(named) ? "" : named,
                        cancelled)) {
                    // Not in what is checked out from: nothing of it is taken back.
                    boolean conflict = change.kind() == VcsChangeKind.CONFLICTED || conflicts.contains(change.path());
                    if (change.kind() != VcsChangeKind.ADDED && !(conflict && id == null)) {
                        files.add(new VcsFileStatus(change.path(), null, null,
                                conflict ? null : change.kind(), conflict));
                    }
                }
            }
            files.sort(java.util.Comparator.comparing(VcsFileStatus::path));
            return new Differing(files, null);
        } catch (CancellationException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            return new Differing(List.of(), ex.getMessage() == null ? ex.toString() : ex.getMessage());
        }
    }

    /**
     * Revert Modifications: undoes the changes of {@code selection}, files and folders of the
     * working tree, that are not committed - all of them, those of the working tree, or those of
     * the index, as is chosen - and deletes its new files as well when asked to. It reads the
     * changes first, off the FX thread: with none there, that is said and nothing asked.
     */
    void revert(GitRepositoryInfo repository, List<Path> selection) {
        Path root = repository.root();
        READS.post(() -> {
            Chosen chosen = Chosen.of(root, selection);
            VcsStatus status = null;
            String problem = null;
            try {
                if (chosen.outside() == null) {
                    status = GitClient.status(root);
                }
            } catch (IOException | RuntimeException ex) {
                problem = ex.getMessage();
            }
            VcsStatus read = status;
            String said = problem;
            Platform.runLater(() -> {
                String name = chosen.all() ? repository.name() : chosen.name();
                if (chosen.outside() != null) {
                    inform("Git.revert.title", chosen.saysOutside());
                } else if (read == null) {
                    ErrorReporter.report(message("Git.revert.title"), message("Git.error"), said, null);
                } else {
                    List<VcsFileStatus> changes = read.files().stream()
                            .filter(file -> chosen.has(file.path())).toList();
                    if (changes.isEmpty()) {
                        inform("Git.revert.title", NbBundle.getMessage(GitBrowserActions.class, "Git.revert.nothing", name));
                    } else {
                        askAndRevert(repository, chosen, name, changes);
                    }
                }
            });
        });
    }

    /**
     * Asks what to revert of {@code changes}, and reverts it. Of a folder, they are listed to
     * choose from, all of them at first: with some left out, those chosen are reverted and no other.
     */
    private void askAndRevert(GitRepositoryInfo repository, Chosen selected, String name, List<VcsFileStatus> changes) {
        FileList files = selected.listed() ? new FileList(changes) : null;
        ToggleGroup kinds = new ToggleGroup();
        RadioButton all = new RadioButton(message("Git.revert.all"));
        RadioButton workingTree = new RadioButton(message("Git.revert.workingTree"));
        RadioButton index = new RadioButton(message("Git.revert.index"));
        for (RadioButton kind : List.of(all, workingTree, index)) {
            kind.setToggleGroup(kinds);
        }
        all.setSelected(true);
        CheckBox removeNew = new CheckBox(message("Git.revert.removeNew"));
        // Nothing on disk is changed by what only takes back what is staged.
        removeNew.disableProperty().bind(index.selectedProperty());
        Label scope = new Label(NbBundle.getMessage(GitBrowserActions.class, "Git.revert.scope", changes.size(), name));
        if (files != null) {
            scope.textProperty().bind(files.chosen().map(chosen -> NbBundle.getMessage(GitBrowserActions.class,
                    files.all() ? "Git.revert.scope" : "Git.revert.scope.some", chosen.intValue(), name, changes.size())));
        }
        scope.setWrapText(true);
        scope.getStyleClass().add("git-commit-scope");
        Form form = new Form("Git.revert.title", null, null, null);
        form.add(scope);
        if (files != null) {
            form.add(files.view());
            form.invalidWhen(files.chosen().map(chosen -> chosen.intValue() == 0));
        }
        form.add(all);
        form.add(workingTree);
        form.add(index);
        form.add(removeNew);
        form.okText(message("Git.revert.ok"));
        if (form.confirmed(all)) {
            // With all of them ticked, of what is selected itself: a folder that is new goes with its files.
            List<String> some = files != null && !files.all() ? files.paths()
                    : selected.several() ? selected.named() : null;
            GitRevert.Kind kind = index.isSelected() ? GitRevert.Kind.INDEX
                    : workingTree.isSelected() ? GitRevert.Kind.WORKING_TREE : GitRevert.Kind.ALL;
            boolean remove = removeNew.isSelected() && kind != GitRevert.Kind.INDEX;
            run("Git.revert.title", repository, true,
                    // The index alone is no file on disk.
                    kind == GitRevert.Kind.INDEX ? List.of() : some == null ? selected.paths() : some.stream().map(repository.root()::resolve).toList(),
                    () -> some == null ? GitRevert.revert(repository.root(), selected.paths().getFirst(), kind, remove)
                            : GitRevert.revert(repository.root(), some, kind, remove));
        }
    }

    /**
     * Reset: takes the branch checked out to a commit that is asked for. What changed since is
     * kept, staged or not, or lost, as is chosen; that it is lost is said before it is done.
     */
    void reset(GitRepositoryInfo repository) {
        ComboBox<String> revision = revisions(repository, true);
        ObservableValue<String> typed = revision.getEditor().textProperty().map(String::strip);
        ToggleGroup kinds = new ToggleGroup();
        RadioButton soft = new RadioButton(message("Git.reset.soft"));
        RadioButton mixed = new RadioButton(message("Git.reset.mixed"));
        RadioButton hard = new RadioButton(message("Git.reset.hard"));
        kinds.getToggles().addAll(soft, mixed, hard);
        mixed.setSelected(true);
        Label lost = new Label(message("Git.reset.lost"));
        lost.getStyleClass().addAll("git-dialog-note", "git-dialog-warning");
        lost.visibleProperty().bind(hard.selectedProperty());
        Form form = new Form("Git.reset.title", null, null, null);
        form.add("Git.branch.revision", revision);
        form.add(soft);
        form.add(mixed);
        form.add(hard);
        form.add(lost);
        form.okText(message("Git.reset.title"));
        form.invalidWhen(typed.map(text -> !GitRevert.valid(text)));
        if (form.confirmed(revision)) {
            String chosen = typed.getValue();
            GitRevert.Reset kind = soft.isSelected() ? GitRevert.Reset.SOFT
                    : hard.isSelected() ? GitRevert.Reset.HARD : GitRevert.Reset.MIXED;
            // What is typed and not saved is saved first, or the editors would keep it over what
            // the reset writes: asked before the last word, and said that it is discarded too.
            if (kind == GitRevert.Reset.HARD && !GitUnsaved.saved(message("Git.reset.title"), "Git.unsaved.reset",
                    repository.root(), List.of(repository.root()), failed)) {
                return;
            }
            // What it discards is not had back: asked once more, as Revert Commit is.
            if (kind == GitRevert.Reset.HARD && !confirmed("Git.reset.title",
                    NbBundle.getMessage(GitBrowserActions.class, "Git.reset.hard.question", chosen))) {
                return;
            }
            // The others change no file on disk.
            run("Git.reset.title", repository, kind == GitRevert.Reset.HARD,
                    () -> GitRevert.reset(repository.root(), chosen, kind));
        }
    }

    /** Revert Commit: of a commit that is asked for, what the History does with one of its own. */
    void revertCommit(GitRepositoryInfo repository) {
        withCommit(repository, "Git.commit.revert.title", GitCommitActions::revert);
    }

    /** Export Commit: of a commit that is asked for, what the History does with one of its own. */
    void exportCommit(GitRepositoryInfo repository) {
        withCommit(repository, "Git.commit.export.title", GitCommitActions::export);
    }

    /** Asks for a commit, reads it, and does {@code action} with it. */
    private void withCommit(GitRepositoryInfo repository, String titleKey,
            BiConsumer<GitCommitActions, GitHistory.Commit> action) {
        ComboBox<String> revision = revisions(repository, true);
        ObservableValue<String> typed = revision.getEditor().textProperty().map(String::strip);
        Form form = new Form(titleKey, null, null, null);
        form.add("Git.branch.revision", revision);
        form.invalidWhen(typed.map(text -> !GitRevert.valid(text)));
        if (!form.confirmed(revision)) {
            return;
        }
        Path root = repository.root();
        String chosen = typed.getValue();
        READS.post(() -> {
            GitHistory.Commit[] read = new GitHistory.Commit[1];
            GitClient.Result result = attempt(() -> {
                GitClient.Result id = GitRevisionDiff.resolve(root, chosen);
                if (id.exitCode() == 0) {
                    try {
                        read[0] = GitLog.read(root, new GitHistory.Criteria(id.output(), null, null, null, null, 1, true,
                                List.of())).commits().getFirst();
                    } catch (IOException ex) {
                        return new GitClient.Result(1, String.valueOf(ex.getMessage()));
                    }
                }
                return id;
            });
            Platform.runLater(() -> {
                if (read[0] == null) {
                    failed.accept(message(titleKey), result.output().strip());
                    return;
                }
                GitCommitActions actions = new GitCommitActions(root, done, () -> { }, failed);
                actions.setChooser(commit -> files.choose(message(titleKey), commit.shortId() + ".patch"));
                action.accept(actions, read[0]);
            });
        });
    }

    /** Chooses the file of a patch; a dialog, but in tests. */
    @FunctionalInterface
    interface PatchFiles {

        /**
         * @param title the title of the dialog
         * @param name the name proposed for a file that is written, or {@code null} for one that is read
         * @return the file, or {@code null} for none
         */
        Path choose(String title, String name);
    }

    private PatchFiles files = GitBrowserActions::chosenFile;

    /** Has {@code files} asked for the files of patches instead of the dialogs; for tests. */
    void setFiles(PatchFiles files) {
        this.files = Objects.requireNonNull(files);
    }

    private static Path chosenFile(String title, String name) {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle(title);
        javafx.stage.Window owner = javafx.stage.Window.getWindows().stream()
                .filter(javafx.stage.Window::isFocused).findFirst().orElse(null);
        File chosen;
        if (name == null) {
            chosen = chooser.showOpenDialog(owner);
        } else {
            chooser.setInitialFileName(name);
            chosen = chooser.showSaveDialog(owner);
        }
        return chosen == null ? null : chosen.toPath();
    }

    /** Apply Patch: changes the files as a patch that is asked for tells, and stages nothing. */
    void applyPatch(GitRepositoryInfo repository) {
        Path file = files.choose(message("Git.patch.apply.title"), null);
        if (file != null) {
            runRemote("Git.patch.apply.title", "Git.patch.applying", "Git.patch.applied", repository,
                    String.valueOf(file.getFileName()), true, () -> GitPatches.apply(repository.root(), file));
        }
    }

    /**
     * Export Uncommitted Changes: writes those of {@code selection}, files and folders of the
     * working tree, the new ones as well, as a patch to a file that is asked for.
     */
    void exportChanges(GitRepositoryInfo repository, List<Path> selection) {
        Path root = repository.root();
        String titleKey = "Git.patch.export.title";
        // What is typed and not saved is not in the working tree, nor in a patch of it.
        if (!GitUnsaved.saved(message(titleKey), "Git.unsaved.export", root, selection, failed)) {
            return;
        }
        READS.post(() -> {
            Chosen chosen = Chosen.of(root, selection);
            VcsStatus status = null;
            String problem = null;
            try {
                if (chosen.outside() == null) {
                    status = GitClient.status(root);
                }
            } catch (IOException | RuntimeException ex) {
                problem = ex.getMessage();
            }
            VcsStatus read = status;
            String said = problem;
            Platform.runLater(() -> {
                if (chosen.outside() != null) {
                    inform(titleKey, chosen.saysOutside());
                    return;
                }
                if (read == null) {
                    failed.accept(message(titleKey), String.valueOf(said));
                    return;
                }
                String name = chosen.all() ? repository.name() : chosen.name();
                List<String> changed = read.files(VcsCompareMode.HEAD_VS_WORKING_TREE).stream()
                        .map(file -> file.path(VcsCompareMode.HEAD_VS_WORKING_TREE)).filter(chosen::has).toList();
                if (changed.isEmpty()) {
                    inform(titleKey, NbBundle.getMessage(GitBrowserActions.class, "Git.patch.nothing", name));
                    return;
                }
                Path file = files.choose(message(titleKey), (chosen.several() ? repository.name() : name) + ".patch");
                if (file != null) {
                    runRemote(titleKey, "Git.patch.exporting", "Git.patch.exported", repository,
                            String.valueOf(file.getFileName()), false, () -> {
                                GitClient.Result written = GitPatches.export(root, chosen.named(), changed, file);
                                FileUtil.refreshFor(file.toFile());
                                return written;
                            });
                }
            });
        });
    }

    /**
     * A field for a revision, with those the repository names to choose from - its branches,
     * those of its remotes, its tags - and whatever else is typed: a commit, {@code HEAD~2}.
     *
     * @param withCurrent whether the branch checked out is among them: files can be taken from
     *        it, and it cannot be checked out again
     */
    private static ComboBox<String> revisions(GitRepositoryInfo repository, boolean withCurrent) {
        ComboBox<String> revision = new ComboBox<>();
        revision.setEditable(true);
        for (Branch branch : repository.localBranches()) {
            if (withCurrent || !branch.active()) {
                revision.getItems().add(branch.name());
            }
        }
        repository.remoteBranches().forEach(branch -> revision.getItems().add(branch.name()));
        repository.tags().forEach(tag -> revision.getItems().add(tag.name()));
        revision.setMaxWidth(Double.MAX_VALUE);
        return revision;
    }

    /** Create Branch: starts a branch where the branch or the tag is, and checks it out if asked to. */
    void create(GitRepositoryInfo repository, Revision revision) {
        TextField name = nameField(proposedName(repository, revision));
        CheckBox checkout = new CheckBox(message("Git.branch.create.checkout"));
        Form form = new Form("Git.branch.create.title", repository, revision, null);
        form.add("Git.branch.name", name);
        form.add(checkout);
        form.invalidWhen(name.textProperty().map(String::isBlank));
        if (form.confirmed(name)) {
            boolean switched = checkout.isSelected();
            String created = name.getText().strip();
            run("Git.branch.create.title", repository, switched,
                    () -> GitBranches.create(repository.root(), created, revision, switched));
        }
    }

    /** Create Tag: names the commit of the branch, with a message or without. */
    void tag(GitRepositoryInfo repository, Branch branch) {
        TextField name = nameField("");
        TextArea text = new TextArea();
        text.setPrefRowCount(4);
        text.setPrefColumnCount(28);
        text.setWrapText(true);
        Form form = new Form("Git.branch.tag.title", repository, branch, null);
        form.add("Git.tag.name", name);
        form.add("Git.tag.message", text);
        form.invalidWhen(name.textProperty().map(String::isBlank));
        if (form.confirmed(name)) {
            String created = name.getText().strip();
            String said = text.getText();
            run("Git.branch.tag.title", repository, false, () -> GitBranches.tag(repository.root(), created, branch, said));
        }
    }

    /** Merge Revision: says what the branch or the tag is, and merges it into what is checked out. */
    void merge(GitRepositoryInfo repository, Revision revision) {
        boolean active = revision instanceof Branch branch && branch.active();
        if (!active && new Form("Git.branch.merge.title", repository, revision, "Git.branch.merge.prompt")
                .confirmed(null)) {
            run("Git.branch.merge.title", repository, true, () -> GitBranches.merge(repository.root(), revision));
        }
    }

    /** Rename Branch: gives a local branch another name. */
    void rename(GitRepositoryInfo repository, Branch branch) {
        if (branch.remote()) {
            return;
        }
        TextField name = nameField(branch.name());
        Form form = new Form("Git.branch.rename.title", null, branch, null);
        form.add("Git.branch.rename.newName", name);
        form.invalidWhen(name.textProperty().map(text -> text.isBlank() || text.strip().equals(branch.name())));
        if (form.confirmed(name)) {
            String renamed = name.getText().strip();
            run("Git.branch.rename.title", repository, false, () -> GitBranches.rename(repository.root(), branch, renamed));
        }
    }

    /**
     * Delete Branch: deletes the branch, and asks again before it deletes one whose commits are in
     * no other branch.
     */
    void delete(GitRepositoryInfo repository, Branch branch) {
        // Of a branch of a remote only what the repository knows of it goes: said, before it is agreed to.
        if (branch.active() || !confirmed("Git.branch.delete.title", NbBundle.getMessage(GitBrowserActions.class,
                branch.remote() ? "Git.branch.delete.remoteQuestion" : "Git.branch.delete.question", branch.name()))) {
            return;
        }
        Path root = repository.root();
        act(repository, "Git.branch.delete.title", () -> {
            GitClient.Result result = attempt(() -> GitBranches.delete(root, branch, false));
            if (!GitBranches.notMerged(result)) {
                Platform.runLater(() -> finish("Git.branch.delete.title", result));
                return;
            }
            Platform.runLater(() -> {
                if (confirmed("Git.branch.delete.title", NbBundle.getMessage(GitBrowserActions.class,
                        "Git.branch.delete.notMerged", branch.name()))) {
                    run("Git.branch.delete.title", repository, false, () -> GitBranches.delete(root, branch, true));
                }
            });
        });
    }

    /** Delete Tag: deletes the tag, in this repository. */
    void delete(GitRepositoryInfo repository, Tag tag) {
        if (confirmed("Git.tag.delete.title", NbBundle.getMessage(GitBrowserActions.class, "Git.tag.delete.question", tag.name()))) {
            run("Git.tag.delete.title", repository, false, () -> GitBranches.deleteTag(repository.root(), tag));
        }
    }

    /**
     * Show Details: what the tag says of itself, if it was made with a message - who made it, when
     * and the message - and the commit it names.
     */
    void details(GitRepositoryInfo repository, Tag tag) {
        TextField id = Form.shown(new TextField(message("Git.revision.loading")));
        TextField tagger = Form.shown(new TextField(message("Git.revision.loading")));
        TextField date = Form.shown(new TextField(message("Git.revision.loading")));
        TextArea text = Form.shown(new TextArea(message("Git.revision.loading")));
        text.setPrefRowCount(3);
        text.setWrapText(true);
        Form form = new Form("Git.tag.details.title", repository, tag, null);
        form.add("Git.tag.id", id);
        form.add("Git.tag.tagger", tagger);
        form.add("Git.revision.date", date);
        form.add("Git.revision.message", text);
        form.closeOnly();
        Path root = repository.root();
        READS.post(() -> {
            GitRepositoryInfo.TagDetails details;
            String missing = message("Git.tag.plain");
            try {
                details = GitRefs.tagDetails(root, tag);
            } catch (IOException | RuntimeException ex) {
                details = null;
                missing = message("Git.revision.unknown");
            }
            GitRepositoryInfo.TagDetails read = details;
            String none = missing;
            Platform.runLater(() -> {
                // A tag without any of it says so once, where its message would be.
                id.setText(read == null ? "-" : read.id());
                tagger.setText(read == null ? "-" : read.tagger());
                date.setText(read == null ? "-" : DATE.format(read.date()));
                text.setText(read == null ? none : read.message());
            });
        });
        form.confirmed(null);
    }

    /**
     * Runs {@code command} off the FX thread, then says what failed, if it did, and has the browser
     * read again.
     *
     * @param changesFiles whether the command changes the working tree, whose files are then looked at again
     */
    void run(String titleKey, GitRepositoryInfo repository, boolean changesFiles, Supplier<GitClient.Result> command) {
        run(titleKey, repository, changesFiles, List.of(repository.root()), command);
    }

    /**
     * As {@link #run(String, GitRepositoryInfo, boolean, Supplier)}. The files that {@code command}
     * may change and that have changes in an editor are saved first, if the user says so; nothing
     * is run otherwise ({@link GitUnsaved}).
     *
     * @param concerned the files, or the folders of those, that it may change
     */
    private void run(String titleKey, GitRepositoryInfo repository, boolean changesFiles, List<Path> concerned,
            Supplier<GitClient.Result> command) {
        if (changesFiles && !GitUnsaved.saved(message(titleKey), repository.root(), concerned, failed)) {
            return;
        }
        act(repository, titleKey, () -> {
            // One that could not be run to its end is a failure like any other: said, and followed
            // by the browser reading again.
            GitClient.Result result = attempt(() -> {
                try {
                    return command.get();
                } finally {
                    if (changesFiles) {
                        // Changed behind the filesystem's back, also by a merge that stopped at a conflict.
                        FileUtil.refreshFor(repository.root().toFile());
                    }
                }
            });
            Platform.runLater(() -> finish(titleKey, result));
        });
    }

    private void finish(String titleKey, GitClient.Result result) {
        try {
            if (result.exitCode() != 0) {
                // In git's words, but for what its addresses sign in with.
                failed.accept(message(titleKey), withoutCredentials(result.output().strip()));
            }
        } finally {
            done.run();
        }
    }

    /**
     * The name proposed for a branch started from {@code revision}: that of a branch of a remote,
     * while the repository has no branch of that name; else none.
     */
    private static String proposedName(GitRepositoryInfo repository, Revision revision) {
        return revision instanceof Branch branch && branch.remote() && !hasLocal(repository, branch.localName())
                ? branch.localName() : "";
    }

    private static boolean hasLocal(GitRepositoryInfo repository, String name) {
        return repository.localBranches().stream().anyMatch(local -> local.name().equals(name));
    }

    private static MenuItem item(String key, Runnable action) {
        MenuItem item = new MenuItem(message(key));
        item.setOnAction(event -> action.run());
        return item;
    }

    static TextField nameField(String text) {
        TextField field = new TextField(text);
        field.setPrefColumnCount(28);
        return field;
    }

    static boolean confirmed(String titleKey, String question) {
        return confirmed(message(titleKey), question, ButtonType.OK);
    }

    /** As the other, under {@code title}, with {@code yes} for the button that agrees. */
    static boolean confirmed(String title, String question, ButtonType yes) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, question, yes, ButtonType.CANCEL);
        alert.setTitle(title);
        alert.setHeaderText(null);
        own(alert);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == yes;
    }

    /** Says {@code text}, which is no failure, and waits for it to be read. */
    static void inform(String titleKey, String text) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK);
        alert.setTitle(message(titleKey));
        alert.setHeaderText(null);
        own(alert);
        alert.showAndWait();
    }

    private static void own(Dialog<?> dialog) {
        Window owner = Window.getWindows().stream().filter(Window::isFocused).findFirst().orElse(null);
        if (owner != null) {
            dialog.initOwner(owner);
            dialog.initModality(Modality.WINDOW_MODAL);
        }
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitBrowserActions.class, key);
    }

    /**
     * The files of a folder that changed, in a dialog, to choose from, in a table as NetBeans has
     * them: a box that is ticked at first, the name of the file, how it changed, and its path in
     * the repository. The columns share the width there is, so that nothing scrolls sideways: a
     * path that has no room is cut at its start, where it says least.
     */
    static final class FileList {

        /** A file, and whether it is chosen. */
        record Row(VcsFileStatus file, String status, javafx.beans.property.BooleanProperty chosen) {

            /** The name of the file, without its folders. */
            String name() {
                String path = file.path().endsWith("/") ? file.path().substring(0, file.path().length() - 1) : file.path();
                return path.substring(path.lastIndexOf('/') + 1);
            }

            /** How it changed, as its name is coloured by. */
            VcsChangeKind kind() {
                return file.conflicted() ? VcsChangeKind.CONFLICTED : file.unstaged() != null ? file.unstaged() : file.staged();
            }
        }

        /** How many rows show before the table scrolls. */
        private static final int ROWS = 8;
        private static final javafx.css.PseudoClass LEFT_OUT = javafx.css.PseudoClass.getPseudoClass("left-out");

        private final javafx.scene.control.TableView<Row> view = new javafx.scene.control.TableView<>();
        private final javafx.beans.property.ReadOnlyIntegerWrapper chosen = new javafx.beans.property.ReadOnlyIntegerWrapper();
        /** Ticks all of them, or none: in the heading of the boxes. */
        private final CheckBox every = new CheckBox();
        /** How many rows it has room for: those it was made for, or more once it had more. */
        private int room;

        /**
         * Of {@code files}, each said to have changed as the Git window says it: in the index and
         * in the working tree.
         */
        FileList(List<VcsFileStatus> files) {
            this(files.size());
            set(files, file -> GitDiff.statusText(file, VcsCompareMode.HEAD_VS_WORKING_TREE));
        }

        /**
         * Shows {@code files} in the place of those it had, all ticked.
         *
         * @param status says how a file changed
         */
        void set(List<VcsFileStatus> files, java.util.function.Function<VcsFileStatus, String> status) {
            List<Row> rows = new java.util.ArrayList<>();
            for (VcsFileStatus file : files) {
                Row row = new Row(file, status.apply(file), new javafx.beans.property.SimpleBooleanProperty(true));
                row.chosen().subscribe(this::count);
                rows.add(row);
            }
            view.getItems().setAll(rows);
            count();
            // As high as the rows it has, up to those that show before it scrolls: not lower
            // again with fewer, which would have the dialog jump as a revision is typed.
            if (files.size() > room) {
                room = files.size();
                size();
                if (view.getScene() != null && view.getScene().getWindow() != null) {
                    view.getScene().getWindow().sizeToScene();
                }
            }
        }

        /** Has the table as high as {@link #room} rows, the heading of the columns and the border. */
        private void size() {
            double height = view.getFixedCellSize();
            if (height > 0) {
                view.setPrefHeight((Math.min(room, ROWS) + 1) * height + 6);
                view.setMinHeight((Math.min(room, 3) + 1) * height + 6);
            }
        }

        /** Says {@code text} where the files are, while there is none: that they are read, or why there is none. */
        void say(String text) {
            Label said = new Label(text);
            said.setWrapText(true);
            view.setPlaceholder(said);
        }

        /**
         * With no files yet: {@link #set} gives them.
         *
         * @param rows how many it has room for at first, of no more than {@link #ROWS}
         */
        FileList(int rows) {
            room = rows;
            every.setAccessibleText(message("Git.files.all"));
            every.setOnAction(event -> {
                boolean all = every.isSelected();
                view.getItems().forEach(row -> row.chosen().set(all));
            });

            javafx.scene.control.TableColumn<Row, Boolean> ticked = new javafx.scene.control.TableColumn<>();
            ticked.setGraphic(every);
            ticked.setText(message("Git.files.chosen"));
            ticked.getStyleClass().add("git-file-chosen");
            ticked.setCellValueFactory(cell -> cell.getValue().chosen());
            ticked.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(ticked));
            ticked.setSortable(false);
            ticked.setReorderable(false);
            ticked.setResizable(false);

            javafx.scene.control.TableColumn<Row, Row> name = column("Git.files.file", 150);
            name.setCellFactory(column -> new NameCell());
            name.setComparator(java.util.Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
            javafx.scene.control.TableColumn<Row, Row> status = column("Git.files.status", 100);
            status.setCellFactory(column -> new TextCell(Row::status, false));
            status.setComparator(java.util.Comparator.comparing(Row::status));
            javafx.scene.control.TableColumn<Row, Row> path = column("Git.files.path", 220);
            path.setCellFactory(column -> new TextCell(row -> row.file().path(), true));
            path.setComparator(java.util.Comparator.comparing(row -> row.file().path()));

            view.getColumns().add(ticked);
            view.getColumns().add(name);
            view.getColumns().add(status);
            view.getColumns().add(path);
            // The widths of the columns are shared out: nothing to scroll sideways.
            view.setColumnResizePolicy(javafx.scene.control.TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            view.setEditable(true);
            view.getStyleClass().add("git-file-list");
            view.setAccessibleText(message("Git.files.list"));
            // The height of a row goes by the font, in the style sheet: known once that is applied.
            view.fixedCellSizeProperty().subscribe(size -> {
                double height = size.doubleValue();
                size();
                if (height > 0) {
                    // A box grows with the font as well.
                    double width = Math.ceil(height * 4 / 3);
                    ticked.setMinWidth(width);
                    ticked.setMaxWidth(width);
                    ticked.setPrefWidth(width);
                }
            });
            view.setPrefWidth(520);
            GridPane.setVgrow(view, Priority.SOMETIMES);
            // Space ticks the row with the focus, or takes its tick away, as a click on its box does.
            view.setOnKeyPressed(event -> {
                Row row = view.getSelectionModel().getSelectedItem();
                if (event.getCode() == javafx.scene.input.KeyCode.SPACE && row != null) {
                    row.chosen().set(!row.chosen().get());
                    event.consume();
                }
            });
        }

        private static javafx.scene.control.TableColumn<Row, Row> column(String key, double width) {
            javafx.scene.control.TableColumn<Row, Row> column = new javafx.scene.control.TableColumn<>(message(key));
            column.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyObjectWrapper<>(cell.getValue()));
            column.setReorderable(false);
            column.setPrefWidth(width);
            return column;
        }

        /** A row as it reads to who does not see the table: the path, and how the file changed. */
        static String text(VcsFileStatus file) {
            VcsChangeKind kind = file.conflicted() ? VcsChangeKind.CONFLICTED
                    : file.unstaged() != null ? file.unstaged() : file.staged();
            return kind == null ? file.path()
                    : NbBundle.getMessage(GitBrowserActions.class, "Git.files.row", file.path(), GitStatusPane.label(kind));
        }

        /** The name of the file, coloured by its change as in the Git window; struck out when left out. */
        private static final class NameCell extends javafx.scene.control.TableCell<Row, Row> {

            private javafx.util.Subscription follows = javafx.util.Subscription.EMPTY;
            private final javafx.scene.control.Tooltip tooltip = new javafx.scene.control.Tooltip();

            NameCell() {
                getStyleClass().add("git-file-cell");
            }

            @Override
            protected void updateItem(Row row, boolean empty) {
                super.updateItem(row, empty);
                follows.unsubscribe();
                follows = javafx.util.Subscription.EMPTY;
                String state = empty || row == null || row.kind() == null ? null : GitStatusPane.state(row.kind());
                for (javafx.css.PseudoClass kind : GitStatusPane.KIND_STATES) {
                    pseudoClassStateChanged(kind, kind.getPseudoClassName().equals(state));
                }
                if (empty || row == null) {
                    setText(null);
                    setTooltip(null);
                    pseudoClassStateChanged(LEFT_OUT, false);
                } else {
                    setText(row.name());
                    tooltip.setText(text(row.file()));
                    setTooltip(tooltip);
                    setAccessibleText(text(row.file()));
                    follows = row.chosen().subscribe(ticked -> pseudoClassStateChanged(LEFT_OUT, !ticked));
                }
            }
        }

        /** A text of the row; a path is cut at its start when it has no room, and told whole in a tooltip. */
        private static final class TextCell extends javafx.scene.control.TableCell<Row, Row> {

            private final java.util.function.Function<Row, String> text;
            /** Of a path, or {@code null}. */
            private final javafx.scene.control.Tooltip tooltip;

            TextCell(java.util.function.Function<Row, String> text, boolean path) {
                this.text = text;
                this.tooltip = path ? new javafx.scene.control.Tooltip() : null;
                if (path) {
                    setTextOverrun(javafx.scene.control.OverrunStyle.LEADING_ELLIPSIS);
                }
            }

            @Override
            protected void updateItem(Row row, boolean empty) {
                super.updateItem(row, empty);
                setText(empty || row == null ? null : text.apply(row));
                if (tooltip != null) {
                    tooltip.setText(empty || row == null ? null : row.file().path());
                    setTooltip(empty || row == null ? null : tooltip);
                }
            }
        }

        private void count() {
            chosen.set((int) view.getItems().stream().filter(row -> row.chosen().get()).count());
            every.setSelected(chosen.get() > 0 && chosen.get() == view.getItems().size());
            every.setDisable(view.getItems().isEmpty());
            every.setIndeterminate(chosen.get() > 0 && chosen.get() < view.getItems().size());
        }

        javafx.scene.control.TableView<Row> view() {
            return view;
        }

        /** How many of the files are chosen. */
        ObservableValue<Number> chosen() {
            return chosen.getReadOnlyProperty();
        }

        /** Whether every file is chosen: the action is then of the folder, as without a list. */
        boolean all() {
            return chosen.get() == view.getItems().size();
        }

        /**
         * The files chosen, as git names them; with where it was, for one that was moved: that
         * it is gone from there is of the same change.
         */
        List<String> paths() {
            List<String> paths = new java.util.ArrayList<>();
            for (Row row : view.getItems()) {
                if (row.chosen().get()) {
                    VcsFileStatus file = row.file();
                    paths.add(file.path());
                    boolean renamed = file.staged() == VcsChangeKind.RENAMED || file.unstaged() == VcsChangeKind.RENAMED;
                    if (renamed && file.originalPath() != null) {
                        paths.add(file.originalPath());
                    }
                }
            }
            return paths;
        }
    }

    /**
     * A dialog that asks for what an action needs: the revision it is of, with the commit that is,
     * and the rows added below.
     */
    static final class Form {

        private final Dialog<ButtonType> dialog = new Dialog<>();
        private final GridPane grid = new GridPane();
        private int rows;
        /** What else can be chosen, and what it does; {@code null} without. */
        private ButtonType other;
        private Runnable instead;

        /**
         * @param repository the repository of {@code revision}, to tell its commit; {@code null} tells none
         * @param revision what the action is of, told first; {@code null} for an action of no revision
         * @param promptKey what the dialog says first, or {@code null}
         */
        Form(String titleKey, GitRepositoryInfo repository, Revision revision, String promptKey) {
            dialog.setTitle(message(titleKey));
            dialog.setResizable(true);
            own(dialog);
            DialogPane pane = dialog.getDialogPane();
            // The text areas and the padding are those of the Commit dialog.
            for (String sheet : List.of("vcs.css", "repository-browser.css")) {
                pane.getStylesheets().add(Objects.requireNonNull(GitBrowserActions.class.getResource(sheet)).toExternalForm());
            }
            pane.getStyleClass().addAll("git-commit", "git-branch-dialog");
            pane.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
            grid.setHgap(8);
            grid.setVgap(8);
            ColumnConstraints labels = new ColumnConstraints();
            labels.setMinWidth(Region.USE_PREF_SIZE);
            ColumnConstraints fields = new ColumnConstraints();
            fields.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().addAll(labels, fields);
            pane.setContent(grid);
            if (promptKey != null) {
                grid.add(new Label(message(promptKey)), 0, rows++, 2, 1);
            }
            if (revision != null) {
                add("Git.branch.revision", shown(new TextField(revision.name())));
            }
            if (repository != null && revision != null) {
                grid.add(commit(repository.root(), revision), 0, rows++, 2, 1);
            }
        }

        /** The commit of {@code revision}, read off the FX thread: its id, author, date and message. */
        private static Node commit(Path root, Revision revision) {
            TextField id = shown(new TextField(message("Git.revision.loading")));
            TextField author = shown(new TextField(message("Git.revision.loading")));
            TextField date = shown(new TextField(message("Git.revision.loading")));
            TextArea text = shown(new TextArea(message("Git.revision.loading")));
            text.setPrefRowCount(4);
            text.setPrefColumnCount(36);
            text.setWrapText(true);
            GridPane box = new GridPane();
            box.getStyleClass().add("git-revision-box");
            box.setHgap(8);
            box.setVgap(6);
            ColumnConstraints labels = new ColumnConstraints();
            labels.setMinWidth(Region.USE_PREF_SIZE);
            ColumnConstraints fields = new ColumnConstraints();
            fields.setHgrow(Priority.ALWAYS);
            box.getColumnConstraints().addAll(labels, fields);
            int row = 0;
            for (Map.Entry<String, Control> field : List.of(Map.entry("Git.revision.id", (Control) id),
                    Map.entry("Git.revision.author", (Control) author), Map.entry("Git.revision.date", (Control) date),
                    Map.entry("Git.revision.message", (Control) text))) {
                Label label = new Label(message(field.getKey()));
                label.setLabelFor(field.getValue());
                GridPane.setValignment(label, field.getValue() == text ? VPos.TOP : VPos.CENTER);
                box.addRow(row++, label, field.getValue());
            }
            GridPane.setVgrow(text, Priority.ALWAYS);
            GridPane.setVgrow(box, Priority.ALWAYS);
            READS.post(() -> {
                GitRepositoryInfo.Commit commit;
                try {
                    commit = GitRefs.commit(root, revision.ref());
                } catch (IOException | RuntimeException ex) {
                    commit = null;
                }
                GitRepositoryInfo.Commit read = commit;
                Platform.runLater(() -> {
                    String unknown = message("Git.revision.unknown");
                    id.setText(read == null ? unknown : NbBundle.getMessage(GitBrowserActions.class, "Git.revision.id.value",
                            revision.name(), read.id().substring(0, Math.min(ID_LENGTH, read.id().length()))));
                    author.setText(read == null ? unknown : read.author());
                    date.setText(read == null ? unknown : DATE.format(read.date()));
                    text.setText(read == null ? unknown : read.message());
                });
            });
            return box;
        }

        /** A field that shows what is, and takes nothing: read, selected and copied, not changed. */
        static <C extends TextInputControl> C shown(C field) {
            field.setEditable(false);
            field.getStyleClass().add("git-revision-info");
            return field;
        }

        /** Adds {@code field} with the label of {@code labelKey} before it. */
        void add(String labelKey, Node field) {
            Label label = new Label(message(labelKey));
            label.setLabelFor(field);
            if (field instanceof TextArea) {
                GridPane.setValignment(label, VPos.TOP);
            }
            grid.addRow(rows++, label, field);
        }

        /** Adds {@code field}, which says itself what it is, below the fields. */
        void add(Node field) {
            grid.add(field, 0, rows++, 2, 1);
        }

        /** Calls the dialog {@code title}, where its name alone does not say what it is of. */
        void title(String title) {
            dialog.setTitle(title);
        }

        /** Calls OK {@code text}, where that says better what choosing it does. */
        void okText(String text) {
            ((Button) dialog.getDialogPane().lookupButton(ButtonType.OK)).setText(text);
        }

        /** Has a button that says {@code text}, and does {@code action} once the dialog is closed by it: nothing is confirmed. */
        void instead(String text, Runnable action) {
            other = new ButtonType(text, javafx.scene.control.ButtonBar.ButtonData.LEFT);
            instead = action;
            dialog.getDialogPane().getButtonTypes().add(other);
        }

        /** As the other, with {@code tip} to say what the button is of: shown over it, and for a screen reader. */
        void instead(String text, String tip, Runnable action) {
            instead(text, action);
            if (dialog.getDialogPane().lookupButton(other) instanceof javafx.scene.control.Control button) {
                button.setTooltip(new javafx.scene.control.Tooltip(tip));
                button.setAccessibleHelp(tip);
            }
        }

        /** There is nothing to choose: the dialog tells, and is closed. */
        void closeOnly() {
            dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        }

        /** Nothing is done while {@code invalid} holds: OK is not to be chosen. */
        void invalidWhen(ObservableValue<Boolean> invalid) {
            dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(invalid);
        }

        /**
         * Shows the dialog and tells whether OK was chosen.
         *
         * @param first what has the focus at first, or {@code null} for OK
         */
        boolean confirmed(Node first) {
            Node button = dialog.getDialogPane().lookupButton(
                    dialog.getDialogPane().getButtonTypes().contains(ButtonType.OK) ? ButtonType.OK : ButtonType.CLOSE);
            Node focused = first == null ? button : first;
            dialog.setOnShown(event -> {
                focused.requestFocus();
                if (focused instanceof TextField text) {
                    text.selectAll();
                }
            });
            Optional<ButtonType> chosen = dialog.showAndWait();
            if (other != null && chosen.orElse(null) == other) {
                instead.run();
            }
            return chosen.isPresent() && chosen.get() == ButtonType.OK;
        }
    }
}
