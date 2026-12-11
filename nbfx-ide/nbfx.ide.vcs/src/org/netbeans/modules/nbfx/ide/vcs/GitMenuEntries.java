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

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Branch;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The entries of a Git menu, in the order NetBeans has them: those of the Team menu and of the
 * Git submenu of a file, a folder or a project, which differ in what they are of and in nothing
 * else. Show Changes, Diff and Show History act on what the menu is of; Commit All, Branch/Tag,
 * Remote, Shelve Changes and Repository on the repository it is in, read when one is chosen and
 * done as the Repository Browser does them ({@link GitBrowserActions}). What NetBeans has and is
 * not done yet is there with its icon, and cannot be chosen: Add, Checkout, Revert Modifications,
 * Show Annotations and Resolve Conflicts.
 *
 * @since 1.2
 */
final class GitMenuEntries {

    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-menu", 1);

    /** What is of the file, the folder or the project the menu is of. */
    final MenuItem showChanges;
    final MenuItem diff;
    final MenuItem showHistory;
    /** Not done yet: there with their icon, and not to be chosen. */
    final MenuItem add;
    final MenuItem checkout;
    final MenuItem revert;
    final MenuItem annotations;
    final MenuItem resolve;
    /** What is of the repository. */
    final MenuItem commit;
    final Menu branches;
    final Menu remote;
    final Menu repository;
    final Menu shelve;
    private final List<MenuItem> all;

    /**
     * @param menuBar whether the entries are for the menu bar, where an icon is drawn at its own
     *        size and has to be the small drawing
     * @param root gives the working tree the entries of the repository act on, when one is chosen
     * @param showChanges what Show Changes does
     * @param diffed gives what Diff compares, when it is chosen
     * @param showHistory what Show History does
     * @param showBrowser what Repository Browser does
     */
    GitMenuEntries(boolean menuBar, Supplier<Path> root, Runnable showChanges, Supplier<FileObject> diffed,
            Runnable showHistory, Runnable showBrowser) {
        Function<String, Node> icon = menuBar ? GitIcons::menuView : GitIcons::view;
        this.showChanges = item("CTL_SelectGitCommand", icon.apply(GitIcons.SHOW_CHANGES), showChanges);
        this.diff = item("Git.diff", icon.apply(GitIcons.DIFF), () -> GitDiff.open(diffed.get()));
        // TODO(#231): Add - stage the files of the selection.
        this.add = notYet("Git.menu.add", icon.apply(GitIcons.ADD));
        this.commit = item("Git.commit.menu", icon.apply(GitIcons.COMMIT),
                () -> of(root, (actions, read) -> actions.commitAll(read)));
        // TODO(#231): Checkout - Checkout Revision... and Checkout Files..., as a submenu.
        this.checkout = notYet("Git.menu.checkout", icon.apply(GitIcons.CHECKOUT));
        // TODO(#231): Revert Modifications... - of the selection, to the index or to HEAD.
        this.revert = notYet("Git.menu.revert", icon.apply(GitIcons.REVERT));
        // TODO(#231): Show Annotations - a toggle: who changed each line and in which commit,
        // beside the line numbers of the Source. A feature of its own.
        this.annotations = notYet("Git.menu.annotations", icon.apply(GitIcons.ANNOTATE));
        this.showHistory = item("Git.history.menu", icon.apply(GitIcons.SHOW_HISTORY), showHistory);
        // TODO(#231): Resolve Conflicts - the merge editor on a file in conflict.
        this.resolve = notYet("Git.menu.resolve", icon.apply(GitIcons.RESOLVE_CONFLICTS));
        this.branches = new Menu(message("Git.menu.branches"), null,
                item("Git.branch.create", null, () -> of(root, (actions, read) -> {
                    if (onABranch(read)) {
                        actions.create(read, GitBrowserActions.current(read));
                    }
                })),
                item("Git.branch.tag", null, () -> of(root, (actions, read) -> {
                    if (onABranch(read)) {
                        actions.tag(read, GitBrowserActions.current(read));
                    }
                })));
        this.remote = new Menu(message("Git.remote.menu"), null,
                item("Git.remote.fetch", null, () -> of(root, (actions, read) -> {
                    if (read.remotes().isEmpty()) {
                        GitBrowserActions.inform("Git.remote.fetch", message("Git.menu.noRemote"));
                    } else {
                        actions.fetch(read);
                    }
                })),
                item("Git.remote.pull", null, () -> of(root, (actions, read) -> {
                    if (tracking(read, "Git.remote.pull.title")) {
                        actions.pull(read);
                    }
                })),
                item("Git.remote.push", null, () -> of(root, (actions, read) -> {
                    if (tracking(read, "Git.remote.push.title")) {
                        actions.push(read);
                    }
                })));
        this.repository = new Menu(message("Git.repository.menu"), null,
                item("Git.browser.menu", null, showBrowser),
                item("Git.config.open", null, () -> of(root, (actions, read) -> actions.openConfiguration(read))));
        this.shelve = new Menu(message("Git.menu.shelve"), null,
                item("Git.stash.save", null, () -> of(root, (actions, read) -> actions.stash(read))));
        this.all = List.of(this.showChanges, diff, add, commit, checkout, revert, annotations, this.showHistory,
                resolve, new SeparatorMenuItem(), branches, remote, new SeparatorMenuItem(), repository,
                new SeparatorMenuItem(), shelve);
    }

    /** All the entries, with what parts them, in the order of the menu. */
    List<MenuItem> all() {
        return all;
    }

    /** Shown or not, all of them: a menu that has other entries for where there is no repository. */
    void setVisible(boolean visible) {
        all.forEach(entry -> entry.setVisible(visible));
    }

    /** The entries that are not done yet, for tests. */
    List<MenuItem> notYet() {
        return List.of(add, checkout, revert, annotations, resolve);
    }

    /**
     * Reads the repository of the working tree, off the FX thread, and does {@code action} with it
     * on that thread: what the Repository Browser does with a repository it has read. What the
     * action changed is looked at again by whoever shows the state of the files.
     */
    private static void of(Supplier<Path> root, BiConsumer<GitBrowserActions, GitRepositoryInfo> action) {
        Path tree = root.get();
        if (tree == null) {
            return;
        }
        RP.post(() -> {
            GitRepositoryInfo read;
            try {
                read = GitRefs.read(tree);
            } catch (IOException | RuntimeException ex) {
                String said = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> ErrorReporter.report(message("Git.menu"), message("Git.error"), said, null));
                return;
            }
            Platform.runLater(() -> action.accept(
                    new GitBrowserActions(() -> GitStatusCache.getDefault().refresh(tree)), read));
        });
    }

    /** Whether a branch is checked out, to start a branch or a tag from by its name: said when not. */
    private static boolean onABranch(GitRepositoryInfo read) {
        if (GitBrowserActions.current(read) == null) {
            GitBrowserActions.inform("Git.menu.branches", message("Git.menu.noBranch"));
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

    private static MenuItem item(String key, Node icon, Runnable action) {
        MenuItem item = new MenuItem(message(key), icon);
        item.setOnAction(event -> action.run());
        return item;
    }

    private static MenuItem notYet(String key, Node icon) {
        MenuItem item = new MenuItem(message(key), icon);
        item.setDisable(true);
        return item;
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitMenuEntries.class, key);
    }
}
