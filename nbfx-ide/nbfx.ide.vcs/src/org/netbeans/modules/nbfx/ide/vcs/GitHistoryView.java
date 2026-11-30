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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.netbeans.spi.nbfx.editor.DocumentRestorer;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * Show History: opens the history of a project, a folder or a file in a tab of the editor area,
 * titled "Show History - name", as in NetBeans. The history of the same is opened once: asked for
 * again, its tab is brought to the front. The tab is opened again with the session.
 * <p>
 * A history is of a working tree, not of a project: its tab stays when the project it was asked
 * for is closed, and is opened again with the session while the working tree is still one.
 *
 * @since 1.7
 */
final class GitHistoryView {

    /** The id the saved History tabs are told by. */
    static final String RESTORER_ID = "git-history";

    /**
     * What a history is of.
     *
     * @param root the root of the working tree
     * @param path the file or folder in it whose changes are searched, relative to the root with
     *        {@code /} between its folders; empty for the whole repository
     * @param name what it is called in the title of the tab
     */
    record Scope(Path root, String path, String name) {

        Scope {
            Objects.requireNonNull(root);
            Objects.requireNonNull(path);
            Objects.requireNonNull(name);
        }

        /** The paths a search is for: the one of this scope, or none for the whole repository. */
        List<String> paths() {
            return path.isEmpty() ? List.of() : List.of(path);
        }

        /**
         * This scope as the text a later session opens it again from: its three parts, a line
         * each. A line end in one of them - a folder may have one in its name - is written as
         * {@code \n}, and a backslash twice, so that the lines stay three.
         */
        String saved() {
            return escaped(root.toString()) + "\n" + escaped(path) + "\n" + escaped(name);
        }

        /** The scope {@link #saved()} wrote, or {@code null} when {@code state} is not one. */
        static Scope ofSaved(String state) {
            String[] parts = state == null ? new String[0] : state.split("\n", -1);
            if (parts.length != 3 || parts[0].isBlank() || parts[2].isEmpty()) {
                return null;
            }
            try {
                return new Scope(Path.of(unescaped(parts[0])), unescaped(parts[1]), unescaped(parts[2]));
            } catch (RuntimeException ex) {
                return null;
            }
        }

        private static String escaped(String text) {
            return text.replace("\\", "\\\\").replace("\n", "\\n");
        }

        private static String unescaped(String text) {
            StringBuilder plain = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\\' && i + 1 < text.length() && (text.charAt(i + 1) == '\\' || text.charAt(i + 1) == 'n')) {
                    plain.append(text.charAt(++i) == 'n' ? '\n' : '\\');
                } else {
                    plain.append(c);
                }
            }
            return plain.toString();
        }

        /** The same history whatever it is called. */
        boolean sameAs(Scope other) {
            return root.equals(other.root) && path.equals(other.path);
        }
    }

    /**
     * The histories that are open, or on their way to their tab, by what they are of: the editor
     * area shows a tab in a later step, so one asked for twice in a row is known here before it
     * is known there. On the FX thread.
     */
    private static final Map<List<Object>, GitHistoryDocument> OPEN = new HashMap<>();

    private GitHistoryView() {
    }

    private static List<Object> key(Scope scope) {
        return List.of(scope.root(), scope.path());
    }

    /** The history open for {@code scope}, or {@code null}; for tests. */
    static GitHistoryDocument openFor(Scope scope) {
        return OPEN.get(key(scope));
    }

    /**
     * Opens the history of {@code file}: of the file, or of all in the folder. Does nothing for a
     * file in no working tree. Must run on the JavaFX Application Thread.
     */
    static void show(FileObject file) {
        File onDisk = file == null ? null : FileUtil.toFile(file);
        OpenProject project = file == null ? null : ProjectContext.projectOf(file);
        // A project is called as the IDE calls it, not as its folder.
        boolean isProject = project != null && onDisk != null && onDisk.toPath().equals(GitMenus.folderOf(project));
        open(scopeOf(onDisk, isProject ? project.getDisplayName() : null));
    }

    /** Opens the history of {@code project}. Must run on the JavaFX Application Thread. */
    static void show(OpenProject project) {
        Path folder = GitMenus.folderOf(project);
        open(scopeOf(folder == null ? null : folder.toFile(), project == null ? null : project.getDisplayName()));
    }

    /**
     * What the history of {@code file} is of: its working tree and where it is in it, called
     * {@code name}, or as the file when that is {@code null}. {@code null} for a file in no working
     * tree.
     */
    static Scope scopeOf(File file, String name) {
        // As the disk has it: reached through a link, or written in another case where that is
        // the same, a folder is the same working tree, and has the same history.
        File real = file == null ? null : real(file);
        Path root = real == null ? null : GitMenus.workingTreeOf(real);
        if (root == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        root.relativize(real.toPath()).forEach(part -> names.add(part.toString()));
        String path = String.join("/", names);
        return new Scope(root, path, name != null ? name : file.getName());
    }

    /** {@code file} as the disk has it, or as it is given where the disk cannot tell. */
    private static File real(File file) {
        try {
            return file.toPath().toRealPath().toFile();
        } catch (IOException | RuntimeException ex) {
            return file.getAbsoluteFile();
        }
    }

    /**
     * Opens the history of {@code scope}, or brings its tab to the front. Does nothing for
     * {@code null}, nor where there is no editor area to open it in: no history is then read.
     * Must run on the JavaFX Application Thread.
     *
     * @return whether the history was handed to the editor area, which shows it in a later step
     */
    static boolean open(Scope scope) {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        if (scope == null || content == null) {
            return false;
        }
        GitHistoryDocument open = OPEN.get(key(scope));
        if (open != null) {
            content.openDocument(open, null);
            return true;
        }
        List<Object> key = key(scope);
        GitHistoryDocument[] made = new GitHistoryDocument[1];
        made[0] = document(scope, () -> OPEN.remove(key, made[0]));
        // Known here from now on, not from when its tab is there: asked for twice in a row, or
        // again while the session opens it, it is still opened once.
        OPEN.put(key, made[0]);
        try {
            content.openDocument(made[0], null);
        } catch (RuntimeException ex) {
            // No tab for it: not the one to bring to the front when asked for again.
            made[0].dispose();
            throw ex;
        }
        return true;
    }

    /** A document for the history of {@code scope}, which searches it at once. */
    static GitHistoryDocument document(Scope scope) {
        return document(scope, () -> { });
    }

    /** As {@link #document(Scope)}, with what to run when its tab is closed. */
    private static GitHistoryDocument document(Scope scope, Runnable onClose) {
        GitHistoryPane pane = new GitHistoryPane(scope.root(), scope.paths());
        // What an action did is shown: the history is searched again, and the Projects and Files
        // trees mark their files anew - a checkout or a cherry-pick leaves other files changed.
        GitCommitActions actions = new GitCommitActions(scope.root(), () -> {
            GitStatusCache.getDefault().refresh(scope.root());
            pane.search();
        });
        pane.setCommitActions(actions::actions);
        // As the last history was left: the summary or the diff, and how the diff is laid out.
        GitHistorySettings.attach(pane);
        return new GitHistoryDocument(scope, title(scope), pane, onClose);
    }

    /**
     * The title of the tab of {@code scope}: "Show History - name", and the folder it is in while
     * another history that is open is called the same - a file of that name in another folder,
     * or another repository - so that the two are told apart. The folder by its name, not by the
     * way to it: a title is read at a glance.
     */
    static String title(Scope scope) {
        String plain = NbBundle.getMessage(GitHistoryView.class, "Git.history.title", scope.name());
        boolean taken = OPEN.values().stream().anyMatch(other -> other.scope().name().equals(scope.name())
                && !other.scope().sameAs(scope));
        if (!taken) {
            return plain;
        }
        int end = scope.path().lastIndexOf('/');
        Path folder = scope.root().getFileName();
        // In the repository itself, that one; else the folder it is in.
        String where = end >= 0 ? scope.path().substring(scope.path().lastIndexOf('/', end - 1) + 1, end)
                : folder == null ? scope.root().toString() : folder.toString();
        return NbBundle.getMessage(GitHistoryView.class, "Git.history.title.where", scope.name(), where);
    }

    /** Opens the History tabs of the last session again, while what they were of is still a working tree. */
    @ServiceProvider(service = DocumentRestorer.class)
    public static final class Restorer implements DocumentRestorer {

        @Override
        public String id() {
            return RESTORER_ID;
        }

        @Override
        public void restore(String state) {
            Scope scope = Scope.ofSaved(state);
            if (scope != null && scope.root().equals(GitMenus.workingTreeOf(scope.root().toFile()))) {
                open(scope);
            }
        }
    }
}
