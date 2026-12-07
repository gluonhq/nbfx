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

import java.nio.file.Path;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * The open projects of a test, as the registry: set through {@link org.netbeans.junit.MockServices}
 * and filled through its static state. A file is owned by the project whose folder is the nearest
 * above it.
 */
public final class OpenProjectsStub implements ProjectRegistry {

    static final ObservableList<OpenProject> PROJECTS = FXCollections.observableArrayList();
    static final ReadOnlyObjectWrapper<OpenProject> SELECTED = new ReadOnlyObjectWrapper<>();

    /** As at the start of a test: none open, none selected. */
    static void reset() {
        PROJECTS.clear();
        SELECTED.set(null);
    }

    /** A project in {@code folder}, as the IDE opens one: of the file system of the disk. */
    static OpenProject project(Path folder) {
        java.io.File file = FileUtil.normalizeFile(folder.toFile());
        FileObject root = FileUtil.toFileObject(file);
        if (root == null) {
            // Made after its parent was last listed: tell the file system to look again.
            FileUtil.refreshFor(file.getParentFile());
            root = FileUtil.toFileObject(file);
        }
        if (root == null) {
            throw new IllegalArgumentException("Not on disk: " + folder);
        }
        return new OpenProject(root);
    }

    /** Opens {@code folder} as a project, selected. */
    static OpenProject open(Path folder) {
        OpenProject project = project(folder);
        PROJECTS.add(project);
        SELECTED.set(project);
        return project;
    }

    @Override
    public ObservableList<OpenProject> getOpenProjects() {
        return PROJECTS;
    }

    @Override
    public ReadOnlyObjectProperty<OpenProject> selectedProjectProperty() {
        return SELECTED.getReadOnlyProperty();
    }

    @Override
    public OpenProject getSelected() {
        return SELECTED.get();
    }

    @Override
    public void select(OpenProject project) {
        SELECTED.set(project);
    }

    @Override
    public OpenProject find(String path) {
        return PROJECTS.stream().filter(project -> project.getPath().equals(path)).findFirst().orElse(null);
    }

    @Override
    public OpenProject ownerOf(FileObject file) {
        OpenProject owner = null;
        for (OpenProject project : PROJECTS) {
            if (file != null && (file.equals(project.getRoot()) || FileUtil.isParentOf(project.getRoot(), file))
                    && (owner == null || FileUtil.isParentOf(owner.getRoot(), project.getRoot()))) {
                owner = project;
            }
        }
        return owner;
    }

    @Override
    public OpenProject open(FileObject root) {
        OpenProject project = new OpenProject(root);
        PROJECTS.add(project);
        return project;
    }

    /** As the IDE's registry: the selection leaves the project before the list does. */
    @Override
    public void close(OpenProject project) {
        if (project.equals(SELECTED.get())) {
            SELECTED.set(PROJECTS.stream().filter(other -> !other.equals(project)).reduce((a, b) -> b).orElse(null));
        }
        PROJECTS.remove(project);
    }

    @Override
    public void closeAll() {
        SELECTED.set(null);
        PROJECTS.clear();
    }
}
