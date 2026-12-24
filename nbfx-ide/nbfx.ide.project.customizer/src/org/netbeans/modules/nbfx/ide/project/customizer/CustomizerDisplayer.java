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
package org.netbeans.modules.nbfx.ide.project.customizer;

import java.nio.file.Path;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectManager;
import org.netbeans.modules.nbfx.project.ui.api.ProjectPropertiesDisplayer;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.lookup.ServiceProvider;

/**
 * Shows the {@linkplain CustomizerDialog properties dialog} of the project in a folder, for the
 * modules that do not depend on this one: the build runner, for the settings of a build's tool.
 */
@ServiceProvider(service = ProjectPropertiesDisplayer.class)
public final class CustomizerDisplayer implements ProjectPropertiesDisplayer {

    @Override
    public void show(Path dir) {
        Project project = projectAt(dir);
        if (project != null) {
            CustomizerDialog.show(project);
        }
    }

    /** Whether there is a project at {@code dir} with a category of properties to show. */
    @Override
    public boolean canShow(Path dir) {
        Project project = projectAt(dir);
        return project != null && !Customizers.panelsFor(project).isEmpty();
    }

    static Project projectAt(Path dir) {
        FileObject folder = dir == null ? null : FileUtil.toFileObject(dir.toFile());
        if (folder == null || !folder.isFolder()) {
            return null;
        }
        try {
            return ProjectManager.getDefault().findProject(folder);
        } catch (Exception ex) {
            return null;
        }
    }
}
