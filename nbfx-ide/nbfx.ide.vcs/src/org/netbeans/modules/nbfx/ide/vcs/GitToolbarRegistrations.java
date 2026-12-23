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

import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.views.ToolbarRegistration;

/**
 * The Git tool bar, in the order of NetBeans: Show Annotations, Show History, Revert Modifications, Commit, Add,
 * Show Changes and Diff To HEAD; Create Branch and Switch To Branch; Fetch, Pull and Push, from
 * and to what the branch checked out tracks. Declared in the layer, so that the
 * bar is assembled from registrations and is there only while this module is.
 * <p>
 * This class carries metadata only; it is never instantiated.
 *
 * @since 1.2
 */
@ToolbarRegistration(id = "git", displayName = "Git", position = 60)
@ActionReference(id = GitCommand.SHOW_ANNOTATIONS, path = "Toolbars/git", position = 10)
@ActionReference(id = GitCommand.SHOW_HISTORY, path = "Toolbars/git", position = 20)
@ActionReference(id = GitCommand.REVERT, path = "Toolbars/git", position = 30)
@ActionReference(id = GitCommand.COMMIT, path = "Toolbars/git", position = 40)
@ActionReference(id = GitCommand.ADD, path = "Toolbars/git", position = 45)
@ActionReference(id = GitCommand.SHOW_CHANGES, path = "Toolbars/git", position = 50)
@ActionReference(id = GitCommand.DIFF, path = "Toolbars/git", position = 60)
@ActionReference(id = GitCommand.CREATE_BRANCH, path = "Toolbars/git", position = 70, separatorBefore = true)
@ActionReference(id = GitCommand.SWITCH_BRANCH, path = "Toolbars/git", position = 80)
@ActionReference(id = GitCommand.FETCH, path = "Toolbars/git", position = 90, separatorBefore = true)
@ActionReference(id = GitCommand.PULL, path = "Toolbars/git", position = 100)
@ActionReference(id = GitCommand.PUSH, path = "Toolbars/git", position = 110)
final class GitToolbarRegistrations {

    private GitToolbarRegistrations() {
    }
}
