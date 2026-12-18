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

import java.util.List;
import java.util.function.Function;
import javafx.scene.Node;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import org.openide.util.NbBundle;

/**
 * The entries of a Git menu, in the order NetBeans has them: those of the Team menu and of the
 * Git submenu of a file, a folder or a project, which differ in what they are of and in nothing
 * else - Add stages that, and Commit commits its changes and no other: what they do is of {@link GitActions}. What NetBeans has and is
 * not done yet is not in the menu until it is, as it is not on the Git tool bar: an entry that
 * cannot be chosen has nowhere to say why, and reads as what does not apply to the file. Each
 * comes back where NetBeans has it: Show Annotations after Revert Modifications; Resolve Conflicts after Show History, before Ignore. Those that need what a repository
 * may not have - a branch checked out, a branch it tracks, a remote - are disabled in one that
 * has not, as in the Repository Browser, from one read of the repository for all of them
 * ({@link #lookAtTheRepository()}).
 *
 * @since 1.2
 */
final class GitMenuEntries {

    /** What is of the file, the folder or the project the menu is of. */
    final MenuItem showChanges;
    /** Diff To HEAD, Diff To Tracked and Diff To... */
    final Menu diff;
    final MenuItem diffToHead;
    final MenuItem diffToTracked;
    final MenuItem diffTo;
    final MenuItem add;
    final MenuItem commit;
    /** Checkout Revision, of the repository, and Checkout Files, of what the menu is of. */
    final Menu checkout;
    final MenuItem checkoutRevision;
    final MenuItem checkoutFiles;
    /**
     * Revert Modifications and Checkout Files, of what the menu is of - the latter in Checkout
     * too - and Revert Commit and Reset, of the repository.
     */
    final Menu recover;
    final MenuItem revert;
    final MenuItem recoverFiles;
    final MenuItem revertCommit;
    final MenuItem reset;
    final MenuItem showHistory;
    /** Ignore and Unignore, told apart by what git does with the file as the menu opens. */
    final Menu ignore;
    final MenuItem ignoreIt;
    final MenuItem unignoreIt;
    /** Export Commit and Apply Patch, of the repository, and Export Uncommitted Changes, of what the menu is of. */
    final Menu patches;
    final MenuItem exportCommit;
    final MenuItem exportChanges;
    final MenuItem applyPatch;
    /** What is of the repository. */
    final Menu branches;
    final Menu remote;
    final Menu repository;
    final Menu shelve;
    /** Of the repository, and not in every one: see {@link #tell(GitActions.Able)}. */
    final MenuItem createBranch;
    final MenuItem switchBranch;
    final MenuItem createTag;
    /** Fetch, Pull and Push that ask from where or to where first, and the three that do not. */
    final MenuItem fetchFrom;
    final MenuItem fetch;
    final MenuItem pullFrom;
    final MenuItem pull;
    final MenuItem pushTo;
    final MenuItem push;
    final MenuItem browser;
    private final GitActions actions;
    private final List<MenuItem> all;

    /**
     * @param menuBar whether the entries are for the menu bar, where an icon is drawn at its own
     *        size and has to be the small drawing
     * @param actions what the entries do, for what the menu is of
     */
    GitMenuEntries(boolean menuBar, GitActions actions) {
        this.actions = actions;
        Function<String, Node> icon = menuBar ? GitIcons::menuView : GitIcons::view;
        this.showChanges = item("CTL_SelectGitCommand", icon.apply(GitIcons.SHOW_CHANGES), actions::showChanges);
        this.diffToHead = item("Git.diff.toHead", null, actions::diff);
        this.diffToTracked = item("Git.diff.toTracked", null, actions::diffToTracked);
        this.diffTo = item("Git.diff.to", null, actions::diffTo);
        this.diff = new Menu(message("Git.diff"), icon.apply(GitIcons.DIFF), diffToHead, diffToTracked, diffTo);
        this.add = item("Git.add", icon.apply(GitIcons.ADD), actions::add);
        this.commit = item("Git.commit.selection", icon.apply(GitIcons.COMMIT), actions::commit);
        this.checkoutRevision = item("Git.branch.checkout", null, actions::checkoutRevision);
        this.checkoutFiles = item("Git.checkout.files", null, actions::checkoutFiles);
        this.checkout = new Menu(message("Git.checkout.menu"), icon.apply(GitIcons.CHECKOUT), checkoutRevision,
                checkoutFiles);
        this.revert = item("Git.revert", null, actions::revert);
        this.recoverFiles = item("Git.checkout.files", null, actions::checkoutFiles);
        this.revertCommit = item("Git.commit.revert", null, actions::revertCommit);
        this.reset = item("Git.reset", null, actions::reset);
        this.recover = new Menu(message("Git.recover.menu"), icon.apply(GitIcons.REVERT), revert, recoverFiles,
                revertCommit, reset);
        // TODO(#275): Show Annotations, next - a toggle: who changed each line and in which
        // commit, beside the line numbers of the Source. Icon: GitIcons.ANNOTATE.
        this.showHistory = item("Git.history.menu", icon.apply(GitIcons.SHOW_HISTORY), actions::showHistory);
        // TODO(#276): Resolve Conflicts, here - the merge editor on a file in conflict.
        // Icon: GitIcons.RESOLVE_CONFLICTS.
        this.ignoreIt = item("Git.ignore", null, actions::ignore);
        this.unignoreIt = item("Git.unignore", null, actions::unignore);
        this.ignore = new Menu(message("Git.ignore.menu"), null, ignoreIt, unignoreIt);
        this.exportCommit = item("Git.commit.export", null, actions::exportCommit);
        this.exportChanges = item("Git.patch.export", null, actions::exportChanges);
        this.applyPatch = item("Git.patch.apply", null, actions::applyPatch);
        this.patches = new Menu(message("Git.patches.menu"), null, exportCommit, exportChanges, applyPatch);
        this.createBranch = item("Git.branch.create", null, actions::createBranch);
        this.createTag = item("Git.branch.tag", null, actions::createTag);
        this.switchBranch = item("Git.branch.switch", null, actions::switchBranch);
        this.branches = new Menu(message("Git.menu.branches"), null, createBranch, switchBranch, createTag);
        this.fetchFrom = item("Git.remote.fetch.from", null, actions::fetchFrom);
        this.fetch = item("Git.remote.fetch.all", null, actions::fetch);
        this.pullFrom = item("Git.remote.pull", null, actions::pullFrom);
        this.pull = item("Git.remote.pull.upstream", null, actions::pull);
        this.pushTo = item("Git.remote.push", null, actions::pushTo);
        this.push = item("Git.remote.push.upstream", null, actions::push);
        this.remote = new Menu(message("Git.remote.menu"), null, fetchFrom, fetch, pullFrom, pull, pushTo, push);
        this.browser = item("Git.browser.menu", null, actions::showBrowser);
        this.repository = new Menu(message("Git.repository.menu"), null, browser,
                item("Git.config.open", null, actions::openConfiguration));
        this.shelve = new Menu(message("Git.menu.shelve"), null,
                item("Git.stash.save", null, actions::stash));
        this.all = List.of(this.showChanges, diff, add, commit, checkout, recover, this.showHistory, ignore, patches,
                new SeparatorMenuItem(), branches, remote, new SeparatorMenuItem(), repository,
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

    /**
     * Shown or not, those of the files and the folders the menu is of: the Diffs, and what
     * changes them or what git has of them. Without any there is nothing for them to be of.
     */
    void setOfFilesVisible(boolean visible) {
        for (MenuItem entry : List.of(diff, add, commit, checkoutFiles, revert, recoverFiles, ignore, exportChanges)) {
            entry.setVisible(visible);
        }
    }

    /**
     * Tells the entries of the repository apart by what it has: without a branch checked out
     * there is none to start a branch or a tag from, nor to pull into or to push; without one it
     * tracks none to compare with, to pull from or to push to unasked; without a remote none to
     * fetch from.
     */
    void tell(GitActions.Able able) {
        createBranch.setDisable(!able.branch());
        createTag.setDisable(!able.branch());
        diffToTracked.setDisable(!able.tracking());
        fetchFrom.setDisable(!able.remote());
        fetch.setDisable(!able.remote());
        pullFrom.setDisable(!able.remote() || !able.branch());
        pull.setDisable(!able.tracking());
        pushTo.setDisable(!able.remote() || !able.branch());
        push.setDisable(!able.tracking());
    }

    /** What the repository of the entries was last read to have. */
    GitActions.Able able() {
        return actions.able();
    }

    /**
     * Tells the entries apart by what the repository was last read to have, and reads it again,
     * once for all of them: for a menu that is about to show. Until a repository is read its
     * entries can all be chosen, and say what is missing when they are.
     */
    void lookAtTheRepository() {
        tell(actions.able());
        actions.read(this::tell);
        // Until it is read both can be chosen, and say why not when they cannot be done.
        ignoreIt.setDisable(false);
        unignoreIt.setDisable(false);
        actions.readIgnore(state -> {
            ignoreIt.setDisable(!state.ignorable());
            unignoreIt.setDisable(!state.unignorable());
        });
    }

    private static MenuItem item(String key, Node icon, Runnable action) {
        MenuItem item = new MenuItem(message(key), icon);
        item.setOnAction(event -> action.run());
        return item;
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitMenuEntries.class, key);
    }
}
