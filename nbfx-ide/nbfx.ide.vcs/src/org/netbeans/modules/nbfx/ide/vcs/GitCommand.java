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

import java.util.Objects;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import org.netbeans.api.nbfx.actions.AbstractCommand;
import org.openide.util.NbBundle;

/**
 * A command of the Git tool bar: one of {@link GitActions} for the selected project, with the
 * icon of its entry in the menus at the size of a tool bar. Enabled while the selected project is
 * in a working tree that has what the command needs ({@link GitSelection}). One that toggles -
 * Show Annotations - says whether it is on. The menus have entries
 * of their own, which come and go with the repository:
 * these are for the tool bar, and for what runs a command by its id.
 *
 * @since 1.2
 */
final class GitCommand extends AbstractCommand {

    /** The ids, as the tool bar refers to them ({@link GitToolbarRegistrations}). */
    static final String SHOW_ANNOTATIONS = "gitShowAnnotations";
    static final String SHOW_HISTORY = "gitShowHistory";
    static final String COMMIT = "gitCommit";
    static final String ADD = "gitAdd";
    static final String REVERT = "gitRevert";
    static final String SHOW_CHANGES = "gitShowChanges";
    static final String DIFF = "gitDiff";
    static final String CREATE_BRANCH = "gitCreateBranch";
    static final String SWITCH_BRANCH = "gitSwitchBranch";
    static final String FETCH = "gitFetch";
    static final String PULL = "gitPull";
    static final String PUSH = "gitPush";
    /** Those that are not on the bar until the user puts them there. */
    static final String CHECKOUT_REVISION = "gitCheckoutRevision";
    static final String CHECKOUT_FILES = "gitCheckoutFiles";
    static final String DIFF_TO_TRACKED = "gitDiffToTracked";
    static final String DIFF_TO = "gitDiffTo";
    static final String REVERT_COMMIT = "gitRevertCommit";
    static final String RESET = "gitReset";
    static final String IGNORE = "gitIgnore";
    static final String UNIGNORE = "gitUnignore";
    static final String EXPORT_COMMIT = "gitExportCommit";
    static final String EXPORT_CHANGES = "gitExportChanges";
    static final String APPLY_PATCH = "gitApplyPatch";
    static final String CREATE_TAG = "gitCreateTag";
    static final String FETCH_FROM = "gitFetchFrom";
    static final String PULL_FROM = "gitPullFrom";
    static final String PUSH_TO = "gitPushTo";
    static final String BROWSER = "gitBrowser";
    static final String CONFIGURATION = "gitConfiguration";
    static final String STASH = "gitStash";
    static final String RESOLVE_CONFLICTS = "gitResolveConflicts";

    private final String icon;
    private final Runnable action;
    private final ObservableValue<Boolean> selected;

    /**
     * @param action what it does
     * @param disabled what disables it
     */
    GitCommand(String id, String textKey, String icon, Runnable action, ObservableValue<Boolean> disabled) {
        this(id, textKey, icon, action, disabled, null);
    }

    /**
     * One that toggles.
     *
     * @param action what it does: turns it on, or off when it is on
     * @param disabled what disables it
     * @param selected what tells whether it is on, or {@code null} for one that does not toggle
     */
    GitCommand(String id, String textKey, String icon, Runnable action, ObservableValue<Boolean> disabled,
            ObservableValue<Boolean> selected) {
        super(id, NbBundle.getMessage(GitCommand.class, textKey), null, true);
        this.icon = icon;
        this.action = Objects.requireNonNull(action);
        this.selected = selected;
        bindDisabled(disabled);
    }

    @Override
    public ObservableValue<Boolean> selectedProperty() {
        return selected;
    }

    @Override
    public String getCategory() {
        return NbBundle.getMessage(GitCommand.class, "Git.menu");
    }

    @Override
    public Node getIcon() {
        return GitIcons.toolBarView(icon);
    }

    @Override
    public void run() {
        if (!isDisabled()) {
            action.run();
        }
    }
}
