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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.modules.nbfx.ide.vcs.GitBrowserActions.Form;
import org.netbeans.modules.nbfx.ide.vcs.GitCommits.Unfinished;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Commit;
import org.netbeans.modules.nbfx.ide.vcs.GitHistoryPane.CommitAction;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The actions of a commit in the History view, as the links NetBeans has under one: Checkout, Tag
 * Commit, Cherry Pick, Export Commit and Revert Commit. Each asks what it needs in a dialog, runs
 * git off the FX thread and says what git refused. One that changed what is checked out has the
 * files looked at again, and the view search again when it did what it was asked to: a tag, a
 * patch, or a command that failed leave the history as it is shown.
 * <p>
 * One at a time: asked for while another is still running, an action is refused, and says so.
 * What applies a commit or undoes one may stop half way, at a conflict: that is told, with the
 * choice to give it up at once, and to whoever {@linkplain #setOnUnfinished listens} for as long
 * as it is so, with what goes on with it or gives it up. Closed with its view, it gives up the
 * patch it is writing; what changes the working tree is left to end, as git stopped in the middle
 * of that would leave it half written.
 *
 * @since 1.8
 */
final class GitCommitActions {

    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-commit-actions", 1);

    private final Path root;
    private final Runnable filesChanged;
    private final Runnable historyChanged;
    /** Says on the FX thread what failed: given the title, and what git said. */
    private final BiConsumer<String, String> failed;
    /** Asks on the FX thread, under the title of a key, a question to agree to or not. */
    private final BiPredicate<String, String> asks;
    /** Told on the FX thread what the repository is in the middle of, or {@code null} for nothing. */
    private Consumer<Unfinished> onUnfinished = unfinished -> { };
    /**
     * The repositories an action is running in, by the root of their working tree: another one
     * is refused there until it is back, from whichever History it is asked. Two tabs may be of
     * one repository - of two of its files - and git takes one command that writes at a time.
     */
    private static final Set<Path> RUNNING = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    /**
     * @param root the root of the working tree of the commits
     * @param filesChanged run on the FX thread after an action that may have changed the working
     *        tree, also one that stopped half way: a cherry-pick at a conflict
     * @param historyChanged run on the FX thread after an action that changed what is checked
     *        out, and so the history: not after one that failed, nor after a tag or a patch
     */
    GitCommitActions(Path root, Runnable filesChanged, Runnable historyChanged) {
        this(root, filesChanged, historyChanged,
                (title, said) -> ErrorReporter.report(title, message("Git.error"), said, null));
    }

    /** As the other, with what a failure is told to; for tests. */
    GitCommitActions(Path root, Runnable filesChanged, Runnable historyChanged, BiConsumer<String, String> failed) {
        this(root, filesChanged, historyChanged, failed, GitBrowserActions::confirmed);
    }

    /** As the other, with who is asked whether to give up what stopped half way; for tests. */
    GitCommitActions(Path root, Runnable filesChanged, Runnable historyChanged, BiConsumer<String, String> failed,
            BiPredicate<String, String> asks) {
        this.root = Objects.requireNonNull(root);
        this.filesChanged = Objects.requireNonNull(filesChanged);
        this.historyChanged = Objects.requireNonNull(historyChanged);
        this.failed = Objects.requireNonNull(failed);
        this.asks = Objects.requireNonNull(asks);
        this.repository = root.toAbsolutePath().normalize();
    }

    /** The root, as the repositories an action is running in are told apart by. */
    private final Path repository;

    /**
     * Takes the repository for an action, from when it is asked for - its dialog, what is read
     * for it - to when it is back: another one asked for meanwhile, here or in another History
     * of the repository, is refused, and the status line says so.
     *
     * @return whether it was taken: {@code false} while another has it
     */
    private boolean reserve() {
        if (!RUNNING.add(repository)) {
            // Not behind the one that is running, without a word: it would run on a repository
            // the user has not seen the other leave.
            say(message("Git.commit.busy"));
            return false;
        }
        return true;
    }

    private void release() {
        RUNNING.remove(repository);
    }

    /**
     * Takes the repository, asks {@code agreed} - a dialog, a question - and has {@code begin}
     * start the action if it is: that one gives the repository back when it ends. Not agreed
     * to, or failing to start, it is given back here.
     */
    private void whileReserved(BooleanSupplier agreed, Runnable begin) {
        if (!reserve()) {
            return;
        }
        boolean begun = false;
        try {
            if (agreed.getAsBoolean()) {
                begin.run();
                begun = true;
            }
        } finally {
            if (!begun) {
                release();
            }
        }
    }

    /**
     * Has {@code listener} told, on the FX thread, what the repository is in the middle of after
     * each action that changes the working tree, and when {@link #refreshUnfinished() asked}:
     * {@code null} for nothing.
     */
    void setOnUnfinished(Consumer<Unfinished> listener) {
        onUnfinished = Objects.requireNonNull(listener);
    }

    /** Looks, off the FX thread, at what the repository is in the middle of, and tells who listens. */
    void refreshUnfinished() {
        if (closed) {
            return;
        }
        RP.post(() -> {
            Unfinished[] found = new Unfinished[1];
            GitBrowserActions.attempt(() -> {
                found[0] = GitCommits.unfinished(root);
                return new GitClient.Result(0, "");
            });
            Platform.runLater(() -> {
                if (!closed) {
                    onUnfinished.accept(found[0]);
                }
            });
        });
    }

    /** What can be done with {@code unfinished}: go on with it, or give it up. */
    List<CommitAction> actions(Unfinished unfinished) {
        return List.of(
                new CommitAction(message("Git.commit.unfinished.continue"), () -> run("Git.commit.unfinished.continue",
                        true, true, () -> GitCommits.proceed(root, unfinished))),
                // Asked first, as when it stopped: what was solved of its conflicts since then
                // is lost with it. Given up, the branch is as it was: nothing to search again for.
                new CommitAction(message("Git.commit.unfinished.abort"), () -> whileReserved(
                        () -> asks.test("Git.commit.unfinished.abort", NbBundle.getMessage(GitCommitActions.class,
                                "Git.commit.unfinished.abort.question",
                                message("Git.commit.unfinished." + unfinished.name()))),
                        () -> execute("Git.commit.unfinished.abort", message("Git.commit.unfinished.abort"), true,
                                false, () -> GitCommits.abort(root, unfinished)))));
    }

    /** What is said of {@code unfinished} for as long as it is so. */
    static String notice(Unfinished unfinished) {
        return NbBundle.getMessage(GitCommitActions.class, "Git.commit.unfinished.notice",
                message("Git.commit.unfinished." + unfinished.name()));
    }

    /**
     * Closes the actions with their view: the patch being written is given up, and nothing more
     * is told. A command that changes the working tree is left to end.
     */
    void dispose() {
        closed = true;
    }

    /**
     * The actions of {@code commit}, in the order of their links. A commit that merges others has
     * no changes of its own to write as a patch: Export Commit is not offered for it.
     */
    List<CommitAction> actions(Commit commit) {
        List<CommitAction> actions = new ArrayList<>();
        actions.add(new CommitAction(NbBundle.getMessage(GitCommitActions.class, "Git.commit.checkout",
                commit.shortId()), () -> checkout(commit)));
        actions.add(new CommitAction(message("Git.commit.tag"), () -> tag(commit)));
        actions.add(new CommitAction(message("Git.commit.cherryPick"), () -> cherryPick(commit)));
        if (!commit.isMerge()) {
            actions.add(new CommitAction(message("Git.commit.export"), () -> export(commit)));
        }
        actions.add(new CommitAction(message("Git.commit.revert"), () -> revert(commit)));
        return List.copyOf(actions);
    }

    /**
     * Checkout: checks the commit out on no branch, or as a new branch if asked to. The working
     * tree is looked at first, off the FX thread: the dialog says when it has changes that are
     * not committed.
     */
    void checkout(Commit commit) {
        // Taken from here on, not from when the dialog is agreed to: the working tree is read
        // first, off this thread, and another action asked for meanwhile would have its dialog
        // over this one's.
        if (!reserve()) {
            return;
        }
        RP.post(() -> {
            boolean[] changes = new boolean[1];
            GitBrowserActions.attempt(() -> {
                changes[0] = GitCommits.hasChanges(root, () -> closed);
                return new GitClient.Result(0, "");
            });
            Platform.runLater(() -> {
                if (closed) {
                    release();
                } else {
                    checkout(commit, changes[0]);
                }
            });
        });
    }

    /** Asks how to check {@code commit} out, and does: with the repository taken, and given back if not. */
    private void checkout(Commit commit, boolean changes) {
        boolean begun = false;
        try {
            begun = checkoutAsked(commit, changes);
        } finally {
            if (!begun) {
                release();
            }
        }
    }

    /** @return whether the checkout was begun */
    private boolean checkoutAsked(Commit commit, boolean changes) {
        CheckBox asNew = new CheckBox(message("Git.branch.checkout.asNew"));
        TextField name = GitBrowserActions.nameField("");
        name.disableProperty().bind(asNew.selectedProperty().not());
        Form form = new Form("Git.branch.checkout.title", null, null, null);
        // Called as its link, less the dots: the dialog of the Repository Browser is of a
        // revision chosen there.
        String title = NbBundle.getMessage(GitCommitActions.class, "Git.commit.checkout.title", commit.shortId());
        form.title(title);
        form.add("Git.revision.id", Form.shown(new TextField(told(commit))));
        form.add(asNew);
        form.add("Git.branch.name", name);
        // What it leaves the repository in, while no branch is made for it.
        Label detached = note("Git.commit.checkout.detached");
        detached.visibleProperty().bind(asNew.selectedProperty().not());
        detached.managedProperty().bind(detached.visibleProperty());
        form.add(detached);
        if (changes) {
            Label warning = note("Git.commit.checkout.changes");
            warning.getStyleClass().add("git-dialog-warning");
            form.add(warning);
        }
        // A new branch needs a name.
        form.invalidWhen(Bindings.createBooleanBinding(() -> asNew.isSelected() && name.getText().isBlank(),
                asNew.selectedProperty(), name.textProperty()));
        if (form.confirmed(asNew)) {
            String branch = asNew.isSelected() ? name.getText().strip() : null;
            execute("Git.commit.checkout.title", title, true, true, () -> branch == null
                    ? GitCommits.checkout(root, commit) : GitCommits.branch(root, branch, commit, true));
            return true;
        }
        return false;
    }

    /** A line that says something of what a dialog is about to do, over as many lines as it takes. */
    private static Label note(String key) {
        Label note = new Label(message(key));
        note.setWrapText(true);
        note.setMaxWidth(420);
        note.getStyleClass().add("git-dialog-note");
        return note;
    }

    /** Tag Commit: gives the commit a name, with a message if one is typed. */
    void tag(Commit commit) {
        TextField name = GitBrowserActions.nameField("");
        TextArea text = new TextArea();
        text.setPrefRowCount(4);
        text.setPrefColumnCount(28);
        text.setWrapText(true);
        Form form = new Form("Git.branch.tag.title", null, null, null);
        form.title(message("Git.commit.tag.title"));
        form.add("Git.revision.id", Form.shown(new TextField(told(commit))));
        form.add("Git.tag.name", name);
        form.add("Git.tag.message", text);
        form.invalidWhen(name.textProperty().map(String::isBlank));
        whileReserved(() -> form.confirmed(name), () -> {
            String created = name.getText().strip();
            String said = text.getText();
            execute("Git.commit.tag.title", message("Git.commit.tag.title"), false, false,
                    () -> GitCommits.tag(root, created, commit, said));
        });
    }

    /** Cherry Pick: applies the changes of the commit where the repository is now, once agreed to. */
    void cherryPick(Commit commit) {
        whileReserved(() -> GitBrowserActions.confirmed("Git.commit.cherryPick.title", NbBundle.getMessage(
                GitCommitActions.class, "Git.commit.cherryPick.question", commit.shortId(), commit.summary())),
                () -> execute("Git.commit.cherryPick.title", message("Git.commit.cherryPick.title"), true, true,
                        () -> GitCommits.cherryPick(root, commit)));
    }

    /** Revert Commit: undoes the changes of the commit with a new one, once agreed to. */
    void revert(Commit commit) {
        whileReserved(() -> GitBrowserActions.confirmed("Git.commit.revert.title", NbBundle.getMessage(
                GitCommitActions.class, "Git.commit.revert.question", commit.shortId(), commit.summary())),
                () -> execute("Git.commit.revert.title", message("Git.commit.revert.title"), true, true,
                        () -> GitCommits.revert(root, commit)));
    }

    /** Export Commit: writes the commit as a patch to the file chosen. */
    void export(Commit commit) {
        File[] chosen = new File[1];
        whileReserved(() -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle(message("Git.commit.export.title"));
            chooser.setInitialFileName(commit.shortId() + ".patch");
            Window owner = Window.getWindows().stream().filter(Window::isFocused).findFirst().orElse(null);
            chosen[0] = chooser.showSaveDialog(owner);
            return chosen[0] != null;
        }, () -> write(commit, chosen[0].toPath()));
    }

    /**
     * Writes {@code commit} as a patch to {@code file}, off the FX thread, and says so. One
     * action as the others: refused while another has the repository.
     */
    void export(Commit commit, Path file) {
        if (reserve()) {
            write(commit, file);
        }
    }

    /** Writes the patch with the repository taken, and gives it back once it is written or not. */
    private void write(Commit commit, Path file) {
        RP.post(() -> {
            // What could not be run, or written, is a failure like what git refuses: said.
            if (closed) {
                release();
                return;
            }
            GitClient.Result written = GitBrowserActions.attempt(() -> {
                GitClient.Result patch;
                try {
                    // Given up with the view: nothing is changed by it, so that it can be.
                    patch = GitCommits.patch(root, commit, () -> closed);
                } catch (CancellationException ex) {
                    // With the view closed, nothing more is said. Interrupted otherwise, the
                    // patch was not written: a failure, not one to be told as exported.
                    return new GitClient.Result(1, message("Git.commit.export.interrupted"));
                }
                if (closed) {
                    return new GitClient.Result(1, "");
                }
                if (patch.exitCode() != 0) {
                    return patch;
                }
                try {
                    Files.writeString(file, patch.output(), StandardCharsets.UTF_8);
                    FileUtil.refreshFor(file.toFile());
                    return new GitClient.Result(0, "");
                } catch (IOException ex) {
                    return new GitClient.Result(1, ex.getMessage() == null ? ex.toString() : ex.getMessage());
                }
            });
            // Written, or not: the repository is free for the next action.
            release();
            Platform.runLater(() -> {
                if (closed) {
                    return;
                }
                if (written.exitCode() != 0) {
                    failed.accept(message("Git.commit.export.title"),
                            GitBrowserActions.withoutCredentials(written.output().strip()));
                    return;
                }
                StatusMessageService status = Lookup.getDefault().lookup(StatusMessageService.class);
                if (status != null) {
                    status.setMessage(NbBundle.getMessage(GitCommitActions.class, "Git.commit.exported", file));
                }
            });
        });
    }

    /**
     * Runs {@code command} off the FX thread, then says what failed, if it did.
     *
     * @param changesFiles whether the command changes what is checked out: its files are then
     *        looked at again, done or not, and the view searches again when it was done
     * @return whether it was begun: not while another action is running
     */
    boolean run(String titleKey, boolean changesFiles, Supplier<GitClient.Result> command) {
        return run(titleKey, changesFiles, changesFiles, command);
    }

    /**
     * As {@link #run(String, boolean, Supplier)}, with the two told apart.
     *
     * @param changesFiles whether the command changes the working tree: its files are then looked
     *        at again, done or not, and so is what the repository is in the middle of
     * @param changesHistory whether, done, it leaves another commit checked out, or one more: the
     *        view then searches again
     */
    boolean run(String titleKey, boolean changesFiles, boolean changesHistory, Supplier<GitClient.Result> command) {
        return run(titleKey, message(titleKey), changesFiles, changesHistory, command);
    }

    /**
     * As {@link #run(String, boolean, boolean, Supplier)}, with the title a failure is said
     * under where it is not the text of {@code titleKey} as it stands: one with the commit in it.
     */
    boolean run(String titleKey, String title, boolean changesFiles, boolean changesHistory,
            Supplier<GitClient.Result> command) {
        if (!reserve()) {
            return false;
        }
        execute(titleKey, title, changesFiles, changesHistory, command);
        return true;
    }

    /**
     * Runs {@code command} as {@link #run(String, String, boolean, boolean, Supplier)} does, with
     * the repository taken already by who calls this: given back when the command is back.
     */
    private void execute(String titleKey, String title, boolean changesFiles, boolean changesHistory,
            Supplier<GitClient.Result> command) {
        RP.post(() -> {
            // One that could not be run to its end is a failure like any other: said.
            Unfinished[] left = new Unfinished[1];
            GitClient.Result result = GitBrowserActions.attempt(() -> {
                try {
                    return command.get();
                } finally {
                    if (changesFiles) {
                        // Changed behind the filesystem's back, also by a cherry-pick that stopped at a conflict.
                        FileUtil.refreshFor(root.toFile());
                        left[0] = GitCommits.unfinished(root);
                    }
                }
            });
            Platform.runLater(() -> {
                // Back: another one may be asked for, also by what is told below.
                release();
                if (closed) {
                    // The view is gone with its tab: nothing is said or asked over whatever the
                    // user is at by now, and there is no view to tell. The files were changed
                    // all the same, and who marks them is told.
                    if (changesFiles) {
                        filesChanged.run();
                    }
                    return;
                }
                try {
                    if (result.exitCode() != 0) {
                        // In git's words, but for what its addresses sign in with.
                        String said = GitBrowserActions.withoutCredentials(result.output().strip());
                        if (left[0] != null && !titleKey.startsWith("Git.commit.unfinished.") && asks.test(titleKey,
                                NbBundle.getMessage(GitCommitActions.class, "Git.commit.unfinished.question", said,
                                        message("Git.commit.unfinished." + left[0].name())))) {
                            // Stopped half way, and not wanted so: as it was before. Said as
                            // unfinished until the abort is taken: refused, for another action
                            // that took the repository meanwhile, it still is.
                            Unfinished given = left[0];
                            if (run("Git.commit.unfinished.abort", true, false, () -> GitCommits.abort(root, given))) {
                                left[0] = null;
                            }
                        } else if (left[0] == null || titleKey.startsWith("Git.commit.unfinished.")) {
                            failed.accept(title, said);
                        }
                    }
                } finally {
                    if (changesFiles) {
                        filesChanged.run();
                        if (result.exitCode() == 0 && changesHistory) {
                            // What is checked out is another commit, or has one more: the commits
                            // shown are no longer those of it. Not so after a tag, nor after what
                            // failed, which leave the view as the user has it.
                            historyChanged.run();
                        }
                        if (!closed) {
                            onUnfinished.accept(left[0]);
                        }
                    }
                }
            });
        });
    }

    private static void say(String text) {
        StatusMessageService status = Lookup.getDefault().lookup(StatusMessageService.class);
        if (status != null) {
            status.setMessage(text);
        }
    }

    /** {@code commit} as a dialog names it: the start of its id and the first line of its message. */
    private static String told(Commit commit) {
        return NbBundle.getMessage(GitCommitActions.class, "Git.commit.told", commit.shortId(), commit.summary());
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitCommitActions.class, key);
    }
}
