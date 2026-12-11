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

import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import org.netbeans.api.nbfx.actions.AbstractCommand;
import org.openide.util.NbBundle;

/**
 * A command of the Git tool bar: one of {@link GitActions} for the selected project, with the
 * icon of its entry in the menus at the size of a tool bar. Enabled while the selected project is
 * in a working tree ({@link GitSelection}); one that is not done yet is there with its icon and
 * is never enabled. The menus have entries of their own, which come and go with the repository:
 * these are for the tool bar, and for what runs a command by its id.
 *
 * @since 1.2
 */
final class GitCommand extends AbstractCommand {

    /** The ids, as the tool bar refers to them ({@link GitToolbarRegistrations}). */
    static final String ANNOTATIONS = "gitShowAnnotations";
    static final String SHOW_HISTORY = "gitShowHistory";
    static final String REVERT = "gitRevertModifications";
    static final String COMMIT = "gitCommit";
    static final String SHOW_CHANGES = "gitShowChanges";
    static final String DIFF = "gitDiff";
    static final String CREATE_BRANCH = "gitCreateBranch";
    static final String SWITCH_BRANCH = "gitSwitchBranch";
    static final String FETCH = "gitFetch";
    static final String PULL = "gitPull";
    static final String PUSH = "gitPush";

    private final String icon;
    private final Runnable action;

    /**
     * @param action what it does; {@code null} for one that is not done yet
     * @param disabled what disables it; not asked of one that is not done yet
     */
    GitCommand(String id, String textKey, String icon, Runnable action, ObservableValue<Boolean> disabled) {
        super(id, NbBundle.getMessage(GitCommand.class, textKey), null, true);
        this.icon = icon;
        this.action = action;
        if (action != null) {
            bindDisabled(disabled);
        }
    }

    /** Whether it is one that is not done yet. */
    boolean notYet() {
        return action == null;
    }

    @Override
    public Node getIcon() {
        return GitIcons.toolBarView(icon);
    }

    @Override
    public void run() {
        if (action != null && !isDisabled()) {
            action.run();
        }
    }
}
