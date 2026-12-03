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

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

/**
 * What a History or a diff is of, for who asks what is selected and what to close with a project:
 * the file or folder in a working tree it was opened for, and whether an open project has it. A
 * tab of what is in a project is closed with that project, as the editors of its files are, and
 * is not opened again with the session while the project is not; one of what is in no project - a
 * file opened from the disk, a repository above the projects - is left, there being no project to
 * close it with.
 *
 * @since 1.7
 */
final class VcsSubjects {

    /** What starts the saved state of a tab that was of a project: one not opened again is not restored. */
    static final String OF_PROJECT = "project\n";

    private VcsSubjects() {
    }

    /**
     * The file or folder at {@code path} in the working tree at {@code root}, or, once it is
     * deleted, the nearest folder above it that is still there, up to the root: the project it
     * was of is still the one the tab is about. {@code null} when not even the root is there.
     *
     * @param path the path in the working tree, with {@code /} between its folders; empty for the root
     */
    static FileObject nearest(Path root, String path) {
        File top = FileUtil.normalizeFile(root.toFile());
        File start = path.isEmpty() ? top : FileUtil.normalizeFile(root.resolve(path).toFile());
        for (File at = start; at != null; at = at.getParentFile()) {
            FileObject found = at.exists() ? FileUtil.toFileObject(at) : null;
            if (found != null) {
                return found;
            }
            if (at.equals(top)) {
                break;
            }
        }
        return null;
    }

    /**
     * Whether an open project has {@code file}; not for {@code null}. A project opened through a
     * link to its folder knows its files by the link's path; what a tab is of, read back from a
     * saved state, is where the disk has it. Both are the same place, and the project has it.
     */
    static boolean inOpenProject(FileObject file) {
        if (file == null) {
            return false;
        }
        if (ProjectContext.projectOf(file) != null) {
            return true;
        }
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        Path real = registry == null ? null : realPath(FileUtil.toFile(file));
        if (real == null) {
            return false;
        }
        for (OpenProject project : registry.getOpenProjects()) {
            Path root = project.getPath() == null ? null : realPath(new File(project.getPath()));
            if (root != null && real.startsWith(root)) {
                return true;
            }
        }
        return false;
    }

    private static Path realPath(File file) {
        try {
            return file == null ? null : file.toPath().toRealPath();
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /**
     * {@code state} as it is saved for a tab that is of a project when {@code ofProject}, else as
     * it is: what {@link #restored} reads.
     */
    static String saved(String state, boolean ofProject) {
        return ofProject ? OF_PROJECT + state : state;
    }

    /**
     * What {@link #saved} wrote: the state, and whether the tab was of a project. A state of
     * before the marker was written is of no project, and is restored as it was.
     */
    static Restored restored(String state) {
        if (state != null && state.startsWith(OF_PROJECT)) {
            return new Restored(state.substring(OF_PROJECT.length()), true);
        }
        return new Restored(state, false);
    }

    /** A saved state read: what it says, and whether the tab was of a project. */
    record Restored(String state, boolean ofProject) {

        /**
         * Whether the tab is to be opened again: always for one of no project; for one of a
         * project, while an open project has {@code subject}, what it is of as the disk has it
         * by now.
         */
        boolean opens(FileObject subject) {
            return !ofProject || inOpenProject(subject);
        }
    }
}
