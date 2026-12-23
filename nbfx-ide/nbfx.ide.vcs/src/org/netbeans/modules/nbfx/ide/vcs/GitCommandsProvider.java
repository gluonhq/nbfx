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

import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.CommandsProvider;
import java.util.Collection;
import java.util.List;
import javafx.beans.value.ObservableValue;
import org.openide.util.lookup.ServiceProvider;

/**
 * Contributes the Show Changes command, for the key bindings and whatever runs a command by its id,
 * the commands of the Git tool bar ({@link GitCommand}, {@link GitToolbarRegistrations}), and those
 * that are in the menus only, which the user can put on a tool bar;
 * the Team menu has its own entries ({@link GitTeamMenuFactory}), which come and go with the repository.
 *
 * @since 1.0
 */
@ServiceProvider(service = CommandsProvider.class)
public final class GitCommandsProvider implements CommandsProvider {

    @Override
    public Collection<Command> createCommands() {
        return commands(GitActions.ofTheSelectedProject(), GitSelection.getDefault());
    }

    /** Those that do {@code actions}, each enabled by what {@code selection} tells. */
    static List<Command> commands(GitActions actions, GitSelection selection) {
        ObservableValue<Boolean> unversioned = selection.unversionedProperty();
        // As in the menus: of a branch that is checked out, from or to a remote.
        ObservableValue<Boolean> noBranchOrRemote = selection.noRemoteProperty().or(selection.noBranchProperty());
        return List.of(new SelectGitCommand(),
                // Of one file: who changed each of its lines, beside their numbers, until chosen again.
                new GitCommand(GitCommand.SHOW_ANNOTATIONS, "Git.annotations.menu", GitIcons.ANNOTATE,
                        actions::showAnnotations, selection.nothingToAnnotateProperty(), selection.annotatedProperty()),
                new GitCommand(GitCommand.SHOW_HISTORY, "Git.history.menu", GitIcons.SHOW_HISTORY,
                        actions::showHistory, unversioned),
                // These, Add and Diff are of what Diff compares, and there while there is that: the
                // file or the folder selected, also one of no open project.
                new GitCommand(GitCommand.REVERT, "Git.revert", GitIcons.REVERT, actions::revert,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.COMMIT, "Git.commit.selection", GitIcons.COMMIT, actions::commit,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.ADD, "Git.add", GitIcons.ADD, actions::add,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.SHOW_CHANGES, "CTL_SelectGitCommand", GitIcons.SHOW_CHANGES,
                        actions::showChanges, unversioned),
                new GitCommand(GitCommand.DIFF, "Git.diff.toHead", GitIcons.DIFF, actions::diff,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.CREATE_BRANCH, "Git.branch.create", GitIcons.CREATE_BRANCH,
                        actions::createBranch, selection.noBranchProperty()),
                // With no other branch it says so: what the repository has of them is not followed.
                new GitCommand(GitCommand.SWITCH_BRANCH, "Git.branch.switch", GitIcons.SWITCH_BRANCH,
                        actions::switchBranch, unversioned),
                new GitCommand(GitCommand.FETCH, "Git.remote.fetch.all", GitIcons.FETCH, actions::fetch,
                        selection.noRemoteProperty()),
                new GitCommand(GitCommand.PULL, "Git.remote.pull.upstream", GitIcons.PULL, actions::pull,
                        selection.notTrackingProperty()),
                new GitCommand(GitCommand.PUSH, "Git.remote.push.upstream", GitIcons.PUSH, actions::push,
                        selection.notTrackingProperty()),
                // The rest of the menus, for the bars the user puts them on. Ignore and Unignore
                // are there while something is selected, as their entries are until git is asked:
                // no git is run for a button nobody presses, and each says so when it has nothing to do.
                new GitCommand(GitCommand.CHECKOUT_REVISION, "Git.branch.checkout", GitIcons.CHECKOUT,
                        actions::checkoutRevision, unversioned),
                new GitCommand(GitCommand.CHECKOUT_FILES, "Git.checkout.files", GitIcons.CHECKOUT_FILES,
                        actions::checkoutFiles, selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.DIFF_TO_TRACKED, "Git.diff.toTracked", GitIcons.DIFF_TO_TRACKED,
                        actions::diffToTracked, selection.notTrackingProperty()),
                new GitCommand(GitCommand.DIFF_TO, "Git.diff.to", GitIcons.DIFF_TO, actions::diffTo,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.REVERT_COMMIT, "Git.commit.revert", GitIcons.REVERT_COMMIT,
                        actions::revertCommit, unversioned),
                new GitCommand(GitCommand.RESET, "Git.reset", GitIcons.RESET, actions::reset,
                        unversioned),
                new GitCommand(GitCommand.IGNORE, "Git.ignore", GitIcons.IGNORE, actions::ignore,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.UNIGNORE, "Git.unignore", GitIcons.UNIGNORE, actions::unignore,
                        selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.EXPORT_COMMIT, "Git.commit.export", GitIcons.EXPORT_COMMIT,
                        actions::exportCommit, unversioned),
                new GitCommand(GitCommand.EXPORT_CHANGES, "Git.patch.export", GitIcons.EXPORT_CHANGES,
                        actions::exportChanges, selection.nothingToDiffProperty()),
                new GitCommand(GitCommand.APPLY_PATCH, "Git.patch.apply", GitIcons.APPLY_PATCH, actions::applyPatch,
                        unversioned),
                new GitCommand(GitCommand.CREATE_TAG, "Git.branch.tag", GitIcons.CREATE_TAG, actions::createTag,
                        selection.noBranchProperty()),
                new GitCommand(GitCommand.FETCH_FROM, "Git.remote.fetch.from", GitIcons.FETCH_FROM, actions::fetchFrom,
                        selection.noRemoteProperty()),
                new GitCommand(GitCommand.PULL_FROM, "Git.remote.pull", GitIcons.PULL_FROM, actions::pullFrom,
                        noBranchOrRemote),
                new GitCommand(GitCommand.PUSH_TO, "Git.remote.push", GitIcons.PUSH_TO, actions::pushTo,
                        noBranchOrRemote),
                new GitCommand(GitCommand.BROWSER, "Git.browser.menu", GitIcons.BROWSER, actions::showBrowser,
                        unversioned),
                new GitCommand(GitCommand.CONFIGURATION, "Git.config.open", GitIcons.CONFIGURATION,
                        actions::openConfiguration, unversioned),
                new GitCommand(GitCommand.STASH, "Git.stash.save", GitIcons.STASH, actions::stash,
                        unversioned),
                // Of one file in conflict, as its repository was last read.
                new GitCommand(GitCommand.RESOLVE_CONFLICTS, "Git.resolve.menu", GitIcons.RESOLVE_CONFLICTS,
                        actions::resolveConflicts, selection.nothingToResolveProperty()));
    }
}
