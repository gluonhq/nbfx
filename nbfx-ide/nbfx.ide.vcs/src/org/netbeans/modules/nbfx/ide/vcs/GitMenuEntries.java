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
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import org.openide.util.NbBundle;

/**
 * The entries of a Git menu, in the order NetBeans has them: those of the Team menu and of the
 * Git submenu of a file, a folder or a project, which differ in what they are of and in nothing
 * else - Add stages that, and Commit commits its changes and no other: what they do is of {@link GitActions}. Resolve
 * Conflicts, after Show History, is of a file in conflict, and disabled for any other. Those that need what a repository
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
    /** Checked while the editor of the file shows them: told as the menu opens, see {@link #lookAtTheRepository()}. */
    final CheckMenuItem showAnnotations;
    final MenuItem showHistory;
    /** Of a file in conflict: told as the menu opens, see {@link #lookAtTheRepository()}. */
    final MenuItem resolveConflicts;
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
        this.diffToHead = item("Git.diff.toHead", icon.apply(GitIcons.DIFF), actions::diff);
        this.diffToTracked = item("Git.diff.toTracked", icon.apply(GitIcons.DIFF_TO_TRACKED), actions::diffToTracked);
        this.diffTo = item("Git.diff.to", icon.apply(GitIcons.DIFF_TO), actions::diffTo);
        this.diff = new Menu(message("Git.diff"), icon.apply(GitIcons.DIFF), diffToHead, diffToTracked, diffTo);
        this.add = item("Git.add", icon.apply(GitIcons.ADD), actions::add);
        this.commit = item("Git.commit.selection", icon.apply(GitIcons.COMMIT), actions::commit);
        this.checkoutRevision = item("Git.branch.checkout", icon.apply(GitIcons.CHECKOUT), actions::checkoutRevision);
        this.checkoutFiles = item("Git.checkout.files", icon.apply(GitIcons.CHECKOUT_FILES), actions::checkoutFiles);
        this.checkout = new Menu(message("Git.checkout.menu"), icon.apply(GitIcons.CHECKOUT), checkoutRevision,
                checkoutFiles);
        this.revert = item("Git.revert", icon.apply(GitIcons.REVERT), actions::revert);
        this.recoverFiles = item("Git.checkout.files", icon.apply(GitIcons.CHECKOUT_FILES), actions::checkoutFiles);
        this.revertCommit = item("Git.commit.revert", icon.apply(GitIcons.REVERT_COMMIT), actions::revertCommit);
        this.reset = item("Git.reset", icon.apply(GitIcons.RESET), actions::reset);
        this.recover = new Menu(message("Git.recover.menu"), icon.apply(GitIcons.REVERT), revert, recoverFiles,
                revertCommit, reset);
        // A toggle: who changed each line and in which commit, beside the line numbers of the Source.
        this.showAnnotations = new CheckMenuItem(message("Git.annotations.menu"), icon.apply(GitIcons.ANNOTATE));
        this.showAnnotations.setOnAction(event -> actions.showAnnotations());
        this.showHistory = item("Git.history.menu", icon.apply(GitIcons.SHOW_HISTORY), actions::showHistory);
        // The merge editor, on a file in conflict only.
        this.resolveConflicts = item("Git.resolve.menu", icon.apply(GitIcons.RESOLVE_CONFLICTS),
                actions::resolveConflicts);
        this.ignoreIt = item("Git.ignore", icon.apply(GitIcons.IGNORE), actions::ignore);
        this.unignoreIt = item("Git.unignore", icon.apply(GitIcons.UNIGNORE), actions::unignore);
        this.ignore = new Menu(message("Git.ignore.menu"), null, ignoreIt, unignoreIt);
        this.exportCommit = item("Git.commit.export", icon.apply(GitIcons.EXPORT_COMMIT), actions::exportCommit);
        this.exportChanges = item("Git.patch.export", icon.apply(GitIcons.EXPORT_CHANGES), actions::exportChanges);
        this.applyPatch = item("Git.patch.apply", icon.apply(GitIcons.APPLY_PATCH), actions::applyPatch);
        this.patches = new Menu(message("Git.patches.menu"), null, exportCommit, exportChanges, applyPatch);
        this.createBranch = item("Git.branch.create", icon.apply(GitIcons.CREATE_BRANCH), actions::createBranch);
        this.createTag = item("Git.branch.tag", icon.apply(GitIcons.CREATE_TAG), actions::createTag);
        this.switchBranch = item("Git.branch.switch", icon.apply(GitIcons.SWITCH_BRANCH), actions::switchBranch);
        this.branches = new Menu(message("Git.menu.branches"), null, createBranch, switchBranch, createTag);
        this.fetchFrom = item("Git.remote.fetch.from", icon.apply(GitIcons.FETCH_FROM), actions::fetchFrom);
        this.fetch = item("Git.remote.fetch.all", icon.apply(GitIcons.FETCH), actions::fetch);
        this.pullFrom = item("Git.remote.pull", icon.apply(GitIcons.PULL_FROM), actions::pullFrom);
        this.pull = item("Git.remote.pull.upstream", icon.apply(GitIcons.PULL), actions::pull);
        this.pushTo = item("Git.remote.push", icon.apply(GitIcons.PUSH_TO), actions::pushTo);
        this.push = item("Git.remote.push.upstream", icon.apply(GitIcons.PUSH), actions::push);
        this.remote = new Menu(message("Git.remote.menu"), null, fetchFrom, fetch, pullFrom, pull, pushTo, push);
        this.browser = item("Git.browser.menu", icon.apply(GitIcons.BROWSER), actions::showBrowser);
        this.repository = new Menu(message("Git.repository.menu"), null, browser,
                item("Git.config.open", icon.apply(GitIcons.CONFIGURATION), actions::openConfiguration));
        this.shelve = new Menu(message("Git.menu.shelve"), null,
                item("Git.stash.save", icon.apply(GitIcons.STASH), actions::stash));
        this.all = List.of(this.showChanges, diff, add, commit, checkout, recover, this.showAnnotations,
                this.showHistory, this.resolveConflicts, ignore, patches,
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
        for (MenuItem entry : List.of(diff, add, commit, checkoutFiles, revert, recoverFiles, showAnnotations, ignore,
                exportChanges, resolveConflicts)) {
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
        // Of one file, and as its editor is by now: the entry checks itself when chosen.
        showAnnotations.setDisable(!actions.canAnnotate());
        showAnnotations.setSelected(actions.annotationsShown());
        tell(actions.able());
        actions.read(this::tell);
        // As the files of the repository were last read to be.
        resolveConflicts.setDisable(!actions.canResolveConflicts());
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
