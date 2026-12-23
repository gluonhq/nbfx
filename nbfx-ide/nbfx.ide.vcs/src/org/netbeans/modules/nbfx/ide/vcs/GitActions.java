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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Branch;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;

/**
 * What the Git commands do, for what they are of: the files, the folders or the project of a
 * menu, or those selected of the Team menu and of the Git tool bar. Show Changes, the Diffs, Add,
 * Commit, Checkout Files, Revert Modifications, Show History, Ignore and Unignore act on that;
 * the others on the repository it is in, read when one is chosen and done as the Repository
 * Browser does them ({@link GitBrowserActions}).
 * <p>
 * Of several selected together, what changes something - Add, Commit, Checkout Files, Revert
 * Modifications, Ignore and Unignore - is of each of them, and of nothing else; what only shows -
 * Show Changes, the Diffs and Show History - is of the nearest folder that holds them all.
 * <p>
 * With no branch checked out, no branch tracked or no remote, they say so - which is for a
 * repository that changed since its entries were told apart ({@link Able}), where they are
 * disabled as in that browser. The reads are those all the menus and the tool bar share
 * ({@link GitRepositoryReads}). All on the JavaFX Application Thread.
 *
 * @since 1.2
 */
final class GitActions {

    /**
     * What a repository has for its entries: a branch checked out, to start a branch or a tag
     * from; a branch that one tracks, to pull from and push to; a remote, to fetch from. Each is
     * what enables the entries that need it, here as in the Repository Browser.
     */
    record Able(boolean branch, boolean tracking, boolean remote) {

        /** Of a repository that is not read: nothing is known to be missing. */
        static final Able UNKNOWN = new Able(true, true, true);

        /** Of {@code read}; of {@code null}, {@link #UNKNOWN}. */
        static Able of(GitRepositoryInfo read) {
            if (read == null) {
                return UNKNOWN;
            }
            Branch current = GitBrowserActions.current(read);
            return new Able(current != null, current != null && current.upstream() != null,
                    !read.remotes().isEmpty());
        }
    }

    private final GitRepositoryReads reads;
    private final Supplier<Path> root;
    private final Runnable showChanges;
    private final Supplier<List<FileObject>> chosen;
    private final Runnable showHistory;
    private final Runnable showBrowser;
    /** Counts what is asked of {@link #readIgnore}: only the last is told. */
    private int ignoreReads;

    /**
     * @param root gives the working tree the actions of the repository are done in, when one is chosen;
     *        those of a file or a folder are done in the one it is in
     * @param showChanges what Show Changes does
     * @param chosen gives the files and the folders the actions are of, when one is chosen: all in
     *        one working tree, or none
     * @param showHistory what Show History does
     * @param showBrowser what Repository Browser does
     */
    GitActions(Supplier<Path> root, Runnable showChanges, Supplier<List<FileObject>> chosen, Runnable showHistory,
            Runnable showBrowser) {
        this(GitRepositoryReads.getDefault(), root, showChanges, chosen, showHistory, showBrowser);
    }

    /** As the other, with what reads the repository; for tests. */
    GitActions(GitRepositoryReads reads, Supplier<Path> root, Runnable showChanges, Supplier<List<FileObject>> chosen,
            Runnable showHistory, Runnable showBrowser) {
        this.reads = reads;
        this.root = root;
        this.showChanges = showChanges;
        this.chosen = chosen;
        this.showHistory = showHistory;
        this.showBrowser = showBrowser;
    }

    /** Of the selected project, as it is when an action is chosen: the Team menu and the tool bar. */
    static GitActions ofTheSelectedProject() {
        return new GitActions(
                GitActions::selectedTree,
                () -> {
                    GitStatusViewProvider view = GitStatusViewProvider.instance();
                    if (view != null) {
                        view.show(ProjectContext.selectedProject());
                    }
                },
                GitActions::targets,
                () -> GitHistoryView.show(ProjectContext.selectedProject()),
                () -> {
                    GitRepositoryBrowserProvider view = GitRepositoryBrowserProvider.instance();
                    if (view != null) {
                        view.show(ProjectContext.selectedProject());
                    }
                });
    }

    /** Whether the selected project is in a working tree. */
    static boolean selectedIsVersioned() {
        return selectedTree() != null;
    }

    /** The working tree the selected project is in, or {@code null}: no project, or in none. */
    static Path selectedTree() {
        Path folder = GitMenus.folderOf(ProjectContext.selectedProject());
        return folder == null ? null : GitMenus.workingTreeOf(folder.toFile());
    }

    /** What the repository of these actions was last read to have; {@link Able#UNKNOWN} when not read. */
    Able able() {
        return Able.of(reads.last(root.get()));
    }

    /**
     * Reads the repository of these actions, and tells {@code then} what it has, unless they are
     * of another repository by then; of one that cannot be read, that nothing is known.
     */
    void read(Consumer<Able> then) {
        Path tree = root.get();
        if (tree != null) {
            reads.read(tree, read -> {
                if (tree.equals(root.get())) {
                    then.accept(Able.of(read));
                }
            }, failure -> {
                if (tree.equals(root.get())) {
                    then.accept(Able.UNKNOWN);
                }
            });
        }
    }

    /**
     * What the Team menu and the tool bar are of: the files and the folders selected - a project
     * by its folder - or the file of the editor, when it has the focus. Empty with none, when one
     * of them is in no working tree or not on disk, and when they are in more than one: what is
     * selected is never taken for more than it is, its project or the rest of it.
     */
    static List<FileObject> targets() {
        ActionContext context = ActionContext.getDefault();
        List<FileObject> selected = new ArrayList<>();
        if (context != null) {
            selected.addAll(context.lookupAll(FileObject.class));
            EditorDocument document = selected.isEmpty() ? context.lookup(EditorDocument.class) : null;
            if (document != null && document.getFileObject() != null) {
                selected.add(document.getFileObject());
            }
        }
        return GitMenuContributor.shared(selected) == null ? List.of() : List.copyOf(selected);
    }

    /** Whether there is anything for the Diffs and for what changes the files to be of: see {@link #targets()}. */
    static boolean hasTargets() {
        return !targets().isEmpty();
    }

    void showChanges() {
        showChanges.run();
    }

    void diff() {
        GitDiff.open(shown());
    }

    void showHistory() {
        showHistory.run();
    }

    /**
     * The file Show Annotations is of, among {@code files}: the only one, when it is a file on
     * disk; {@code null} for a folder, for more than one and for none.
     */
    static FileObject annotatable(List<FileObject> files) {
        return files.size() == 1 && GitAnnotations.canShow(files.getFirst()) ? files.getFirst() : null;
    }

    /** Whether there is a file for Show Annotations to be of. */
    boolean canAnnotate() {
        return annotatable(chosen.get()) != null;
    }

    /** Whether the editor of the file the actions are of shows who changed its lines. */
    boolean annotationsShown() {
        FileObject file = annotatable(chosen.get());
        return file != null && GitAnnotations.isShown(file);
    }

    /** Show Annotations, which toggles: who changed each line of the file, beside its line numbers. */
    void showAnnotations() {
        FileObject file = annotatable(chosen.get());
        if (file != null) {
            GitAnnotations.toggle(file);
        }
    }

    void showBrowser() {
        showBrowser.run();
    }

    /**
     * The file Resolve Conflicts is of, among {@code files}: the only one, when it is a file in
     * conflict as its repository was last read; {@code null} else.
     */
    static FileObject resolvable(List<FileObject> files) {
        return files.size() == 1 && GitResolveConflicts.inConflict(files.getFirst()) ? files.getFirst() : null;
    }

    /** Whether there is a file in conflict for Resolve Conflicts to be of. */
    boolean canResolveConflicts() {
        return resolvable(chosen.get()) != null;
    }

    /** Resolve Conflicts: the merge editor on the file in conflict the actions are of. */
    void resolveConflicts() {
        FileObject file = resolvable(chosen.get());
        if (file != null) {
            GitResolveConflicts.open(file, root.get());
        }
    }

    /** Add: stages the files and the folders the actions are of, as they are on disk. */
    void add() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.add(read, selected));
        }
    }

    /**
     * Commit: the changes of the files and the folders the actions are of, and no other, with the
     * message asked for; every change of the repository where they are of all of it.
     */
    void commit() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.commit(read, selected));
        }
    }

    /** Checkout Revision: a branch, a tag or a commit that is asked for, of the repository. */
    void checkoutRevision() {
        of((actions, read) -> actions.checkoutRevision(read));
    }

    /** Checkout Files: the files and the folders the actions are of, as they are in a revision that is asked for. */
    void checkoutFiles() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.checkoutFiles(read, selected));
        }
    }

    /** Revert Modifications: the changes of the files and the folders the actions are of, as is asked. */
    void revert() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.revert(read, selected));
        }
    }

    /** Revert Commit: a commit of the repository that is asked for is undone with a new one. */
    void revertCommit() {
        of((actions, read) -> actions.revertCommit(read));
    }

    /** Reset: the branch checked out goes to a commit that is asked for. */
    void reset() {
        of((actions, read) -> actions.reset(read));
    }

    /** Export Commit: a commit of the repository that is asked for, as a patch. */
    void exportCommit() {
        of((actions, read) -> actions.exportCommit(read));
    }

    /** Export Uncommitted Changes: those of the files and the folders the actions are of, as a patch. */
    void exportChanges() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.exportChanges(read, selected));
        }
    }

    /** Apply Patch: a patch that is asked for, to the files of the repository. */
    void applyPatch() {
        of((actions, read) -> actions.applyPatch(read));
    }

    /** Ignore: the files and the folders the actions are of are written to the {@code .gitignore} of their working tree. */
    void ignore() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.ignore(read, selected));
        }
    }

    /** Unignore: the files and the folders the actions are of are taken out of that {@code .gitignore}. */
    void unignore() {
        List<Path> selected = selected();
        if (!selected.isEmpty()) {
            of(treeOf(selected), (actions, read) -> actions.unignore(read, selected));
        }
    }

    /**
     * Reads whether what the actions are of can be ignored or unignored, off the FX thread, and
     * tells {@code then}, unless they are of something else by then, or it is asked for again.
     */
    void readIgnore(Consumer<GitIgnore.State> then) {
        List<Path> selected = selected();
        Path tree = selected.isEmpty() ? null : treeOf(selected);
        int mine = ++ignoreReads;
        if (tree != null) {
            GitIgnore.read(tree, selected, state -> {
                if (mine == ignoreReads && selected.equals(selected())) {
                    then.accept(state);
                }
            });
        }
    }

    /**
     * What Add, Commit and the others that change something are of, as it is when one is chosen:
     * the files and the folders of a menu, or those selected of the Team menu and of the tool
     * bar. Empty with one that is not on disk: none is left out unsaid.
     */
    private List<Path> selected() {
        List<Path> selected = new ArrayList<>();
        for (FileObject file : chosen.get()) {
            java.io.File onDisk = org.openide.filesystems.FileUtil.toFile(file);
            if (onDisk == null) {
                return List.of();
            }
            selected.add(onDisk.toPath());
        }
        return selected;
    }

    /** What a Diff is of: what is selected, or of several the folder that holds them all; {@code null} for none. */
    private FileObject shown() {
        return GitMenuContributor.shared(chosen.get());
    }

    /**
     * The working tree {@code selected} is in, which is where what is done to it is done: not
     * always that of the selected project - the file of an editor may be of no open project, or
     * in a repository of its own within one. Those selected together are all in one.
     */
    private Path treeOf(List<Path> selected) {
        Path own = GitMenus.workingTreeOf(selected.getFirst().toFile());
        return own != null ? own : root.get();
    }

    /** Commit All: every change of the repository, with the message asked for. */
    void commitAll() {
        of((actions, read) -> actions.commitAll(read));
    }

    void createBranch() {
        of((actions, read) -> {
            if (onABranch(read)) {
                actions.create(read, GitBrowserActions.current(read));
            }
        });
    }

    void createTag() {
        of((actions, read) -> {
            if (onABranch(read)) {
                actions.tag(read, GitBrowserActions.current(read));
            }
        });
    }

    /** Fetch: from every remote of the repository. */
    void fetch() {
        of((actions, read) -> {
            if (read.remotes().isEmpty()) {
                GitBrowserActions.inform("Git.remote.fetch", message("Git.menu.noRemote"));
            } else {
                actions.fetch(read);
            }
        });
    }

    /** Pull: from the branch that the one checked out tracks. */
    void pull() {
        of((actions, read) -> {
            if (tracking(read, "Git.remote.pull.title")) {
                actions.pull(read);
            }
        });
    }

    /** Push: to the branch that the one checked out tracks. */
    void push() {
        of((actions, read) -> {
            if (tracking(read, "Git.remote.push.title")) {
                actions.push(read);
            }
        });
    }

    /** Fetch, of a remote that is asked for. */
    void fetchFrom() {
        of((actions, read) -> {
            if (read.remotes().isEmpty()) {
                GitBrowserActions.inform("Git.remote.fetch.title", message("Git.menu.noRemote"));
            } else {
                actions.fetchFrom(read);
            }
        });
    }

    /** Pull, from a branch of a remote that is asked for, into the branch checked out. */
    void pullFrom() {
        of((actions, read) -> {
            if (toOrFrom(read, "Git.remote.pull.title")) {
                actions.pullFrom(read);
            }
        });
    }

    /** Push, of the branch checked out, to a branch of a remote that is asked for. */
    void pushTo() {
        of((actions, read) -> {
            if (toOrFrom(read, "Git.remote.push.title")) {
                actions.pushTo(read);
            }
        });
    }

    /** Switch To Branch: another branch of the repository, chosen among them, is checked out. */
    void switchBranch() {
        of((actions, read) -> actions.switchBranch(read));
    }

    /** Diff To Tracked: what the actions are of, as the branch that the one checked out tracks has it. */
    void diffToTracked() {
        FileObject file = shown();
        if (file != null) {
            of((actions, read) -> {
                if (tracking(read, "Git.diff.to.title")) {
                    actions.diffToTracked(read, file);
                }
            });
        }
    }

    /** Diff To...: what the actions are of, as a revision that is asked for has it. */
    void diffTo() {
        FileObject file = shown();
        if (file != null) {
            of((actions, read) -> actions.diffTo(read, file));
        }
    }

    void openConfiguration() {
        of((actions, read) -> actions.openConfiguration(read));
    }

    void stash() {
        of((actions, read) -> actions.stash(read));
    }

    /**
     * Reads the repository of the working tree, off the FX thread, and does {@code action} with it
     * on that thread: what the Repository Browser does with a repository it has read. Several
     * chosen in a row do not wait for each other more than the reads they share do. What the
     * action changed is looked at again by whoever shows the state of the files.
     */
    private void of(BiConsumer<GitBrowserActions, GitRepositoryInfo> action) {
        of(root.get(), action);
    }

    /** As the other, with the repository of {@code tree}; nothing is done without one. */
    private void of(Path tree, BiConsumer<GitBrowserActions, GitRepositoryInfo> action) {
        if (tree == null) {
            return;
        }
        reads.read(tree,
                read -> action.accept(new GitBrowserActions(() -> {
                    GitStatusCache.getDefault().refresh(tree);
                    // A branch made, checked out or tracked: what the bar enables may differ.
                    GitSelection.getDefault().reread();
                }), read),
                failure -> ErrorReporter.report(message("Git.menu"), message("Git.error"),
                        failure.getMessage() == null ? failure.toString() : failure.getMessage(), null));
    }

    /** Whether a branch is checked out, to start a branch or a tag from by its name: said when not. */
    private static boolean onABranch(GitRepositoryInfo read) {
        if (GitBrowserActions.current(read) == null) {
            GitBrowserActions.inform("Git.menu.branches", message("Git.menu.noBranch"));
            return false;
        }
        return true;
    }

    /** Whether there is a remote, and a branch checked out to pull into or to push: said when not. */
    private static boolean toOrFrom(GitRepositoryInfo read, String titleKey) {
        if (read.remotes().isEmpty()) {
            GitBrowserActions.inform(titleKey, message("Git.menu.noRemote.any"));
            return false;
        }
        if (GitBrowserActions.current(read) == null) {
            GitBrowserActions.inform(titleKey, message("Git.menu.noBranch.remote"));
            return false;
        }
        return true;
    }

    /** Whether the branch checked out tracks one, to pull from or to push to: said when not. */
    private static boolean tracking(GitRepositoryInfo read, String titleKey) {
        Branch branch = GitBrowserActions.current(read);
        if (branch == null || branch.upstream() == null) {
            GitBrowserActions.inform(titleKey, message("Git.menu.noUpstream"));
            return false;
        }
        return true;
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitActions.class, key);
    }
}
