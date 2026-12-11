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
 * else: what they do is of {@link GitActions}. What NetBeans has and is
 * not done yet is there with its icon, and cannot be chosen: Add, Checkout, Revert Modifications,
 * Show Annotations and Resolve Conflicts.
 *
 * @since 1.2
 */
final class GitMenuEntries {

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
     * @param actions what the entries do, for what the menu is of
     */
    GitMenuEntries(boolean menuBar, GitActions actions) {
        Function<String, Node> icon = menuBar ? GitIcons::menuView : GitIcons::view;
        this.showChanges = item("CTL_SelectGitCommand", icon.apply(GitIcons.SHOW_CHANGES), actions::showChanges);
        this.diff = item("Git.diff", icon.apply(GitIcons.DIFF), actions::diff);
        // TODO(#231): Add - stage the files of the selection.
        this.add = notYet("Git.menu.add", icon.apply(GitIcons.ADD));
        this.commit = item("Git.commit.menu", icon.apply(GitIcons.COMMIT), actions::commitAll);
        // TODO(#231): Checkout - Checkout Revision... and Checkout Files..., as a submenu.
        this.checkout = notYet("Git.menu.checkout", icon.apply(GitIcons.CHECKOUT));
        // TODO(#231): Revert Modifications... - of the selection, to the index or to HEAD.
        this.revert = notYet("Git.menu.revert", icon.apply(GitIcons.REVERT));
        // TODO(#231): Show Annotations - a toggle: who changed each line and in which commit,
        // beside the line numbers of the Source. A feature of its own.
        this.annotations = notYet("Git.menu.annotations", icon.apply(GitIcons.ANNOTATE));
        this.showHistory = item("Git.history.menu", icon.apply(GitIcons.SHOW_HISTORY), actions::showHistory);
        // TODO(#231): Resolve Conflicts - the merge editor on a file in conflict.
        this.resolve = notYet("Git.menu.resolve", icon.apply(GitIcons.RESOLVE_CONFLICTS));
        this.branches = new Menu(message("Git.menu.branches"), null,
                item("Git.branch.create", null, actions::createBranch),
                item("Git.branch.tag", null, actions::createTag));
        this.remote = new Menu(message("Git.remote.menu"), null,
                item("Git.remote.fetch", null, actions::fetch),
                item("Git.remote.pull", null, actions::pull),
                item("Git.remote.push", null, actions::push));
        this.repository = new Menu(message("Git.repository.menu"), null,
                item("Git.browser.menu", null, actions::showBrowser),
                item("Git.config.open", null, actions::openConfiguration));
        this.shelve = new Menu(message("Git.menu.shelve"), null,
                item("Git.stash.save", null, actions::stash));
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
