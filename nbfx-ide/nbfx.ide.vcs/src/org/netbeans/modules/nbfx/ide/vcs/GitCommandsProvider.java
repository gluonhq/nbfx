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
 * and the commands of the Git tool bar ({@link GitCommand}, {@link GitToolbarRegistrations});
 * the Team menu has its own entries ({@link GitTeamMenuFactory}), which come and go with the repository.
 *
 * @since 1.0
 */
@ServiceProvider(service = CommandsProvider.class)
public final class GitCommandsProvider implements CommandsProvider {

    @Override
    public Collection<Command> createCommands() {
        GitActions actions = GitActions.ofTheSelectedProject();
        GitSelection selection = GitSelection.getDefault();
        ObservableValue<Boolean> unversioned = selection.unversionedProperty();
        return List.of(new SelectGitCommand(),
                // TODO(#275): Show Annotations before Show History, as NetBeans has it, once it
                // is done: not on the bar until then.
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
                        selection.notTrackingProperty()));
    }
}
