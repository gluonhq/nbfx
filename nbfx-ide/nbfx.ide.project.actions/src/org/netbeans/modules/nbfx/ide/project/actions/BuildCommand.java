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
package org.netbeans.modules.nbfx.ide.project.actions;

import org.openide.util.NbBundle;
import java.nio.file.Path;
import org.netbeans.api.nbfx.actions.ContextSensitiveCommand;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.netbeans.modules.nbfx.ide.build.BuildActions;
import org.netbeans.modules.nbfx.ide.build.BuildRunner;
import java.nio.file.Paths;
import org.openide.filesystems.FileObject;

/**
 * A build command (Build / Clean / Rebuild / Test / Run / Javadoc) acting on the project in the global
 * action context.
 * <p>
 * Enablement is derived from the context through {@link ProjectContext} (the project owning the
 * selected file or active editor document) and the project's own {@code BuildActionProvider}, so the
 * command is disabled when there is no project or the project type does not support the command -
 * instead of the previous always-on behaviour.
 *
 * @since 1.0
 */
final class BuildCommand extends ContextSensitiveCommand {

    private final String command;
    /** Where the command runs: in a terminal, in the Output window, or with {@code null} where the user has their programs. */
    private final Boolean terminal;

    BuildCommand(String id, String text, String command) {
        this(id, text, command, null);
    }

    /**
     * A command that runs in the place told, whatever the user has their programs in: with
     * {@code terminal} in a terminal of the application, enabled only for a project that can
     * run there, and without in the Output window.
     */
    BuildCommand(String id, String text, String command, Boolean terminal) {
        super(id, text, FileObject.class, EditorDocument.class);
        this.command = command;
        this.terminal = terminal;
    }

    @Override
    protected boolean isEnabled(ActionContext context) {
        OpenProject project = project(context);
        if (project == null || !BuildActions.isEnabled(Paths.get(project.getPath()), command)) {
            return false;
        }
        return !Boolean.TRUE.equals(terminal) || BuildRunner.canRunInTerminal(Paths.get(project.getPath()));
    }

    @Override
    public void run() {
        run(context());
    }

    @Override
    protected void run(ActionContext context) {
        OpenProject project = project(context);
        if (project == null) {
            return;
        }
        Path dir = Paths.get(project.getPath());
        // The console and the terminal of a run are named alike wherever it was asked for.
        String name = NbBundle.getMessage(BuildCommand.class, "BuildCommand." + command) + " " + project.getDisplayName();
        if (terminal == null) {
            BuildRunner.run(dir, command, getText() + " " + project.getDisplayName());
        } else {
            BuildRunner.run(dir, command, name, terminal);
        }
    }

    private static OpenProject project(ActionContext context) {
        if (context == null) {
            return null;
        }
        FileObject file = context.lookup(FileObject.class);
        EditorDocument document = context.lookup(EditorDocument.class);
        if (file == null && document != null) {
            file = document.getFileObject();
        }
        return ProjectContext.projectOf(file);
    }
}
