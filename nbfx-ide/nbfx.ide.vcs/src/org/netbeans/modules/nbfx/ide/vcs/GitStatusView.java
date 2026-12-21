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

import org.openide.util.Lookup;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import java.util.stream.Collectors;
import java.util.ArrayList;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsStatus;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.layout.BorderPane;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.LookupListener;
import org.openide.util.NbBundle;
import org.openide.util.NbPreferences;
import org.openide.util.RequestProcessor;

/**
 * The Git view: the branch of the project it was opened for and the files changed in its folder -
 * not those of the other projects of its repository - in a {@link GitStatusPane}, with Refresh and
 * Commit, which takes those changes. It runs the {@code git} command line off the FX thread and hands
 * the result to the pane; the compare mode and the tree or list view are remembered between sessions.
 * It follows the open projects: when the project shown is closed, it moves to the one selected, or
 * shows none; a folder of a repository that is no project stays.
 *
 * @since 1.0
 */
final class GitStatusView extends BorderPane {

    private static final RequestProcessor RP = new RequestProcessor("nbfx-git", 1);

    private static final String KEY_MODE = "status.mode";
    private static final String KEY_FLAVOUR = "status.flavour";
    private static final String KEY_COLUMNS = "status.columns";
    /** The folder of the project shown, so that the view restored at start-up shows it again. */
    private static final String KEY_PROJECT = "status.project";
    /**
     * What the tab calls the folder kept, while that is of no project - a repository above the
     * projects: such a folder is shown again as it is, and waits for no project to open.
     */
    private static final String KEY_FOLDER_NAME = "status.folder.name";
    /** How long a read waits for another to be asked for, in milliseconds: one read serves them all. */
    private static final int READ_DELAY = 100;

    /** A folder whose changes the view shows, what its tab calls it, and the project it is, or {@code null} for none. */
    private record Target(Path folder, String name, OpenProject project) {
    }

    /** A read asked for: of what, and which one of {@link #reads}. */
    private record Request(Target target, long read) {
    }

    private final Preferences preferences = NbPreferences.forModule(GitStatusView.class);
    /** Kept, as a lookup result is only weakly held by the context and would lose its listener. */
    private final List<Lookup.Result<?>> contextResults = new ArrayList<>();
    /** The open projects, or {@code null} without a registry of them; kept with its listener. */
    private final ObservableList<OpenProject> projects;
    private final ListChangeListener<OpenProject> projectsListener = change -> projectsChanged();
    /** Told when what is selected changes; kept to be taken back from {@link #contextResults}. */
    private LookupListener contextListener;
    /** The folder whose changes are shown, on the FX thread; {@code null} until one is known. */
    private Target target;
    /**
     * Whether what is shown stands in for the project of the last session, which was not open
     * again when something had to be shown: the view moves to that project once it is.
     */
    private boolean standIn;
    private final ReadOnlyStringWrapper title = new ReadOnlyStringWrapper(message("Git.title"));
    private final GitStatusPane pane = new GitStatusPane(
            stored(KEY_MODE, VcsCompareMode.HEAD_VS_WORKING_TREE), stored(KEY_FLAVOUR, GitStatusPane.Flavour.TREE));
    /** Counts the reads asked for: what an earlier one found is not shown over a later one. */
    private final AtomicLong reads = new AtomicLong();
    /** The folder the rows are of, which is what Commit commits; {@code null} without rows read. */
    private Path shown;
    /** The working tree {@link #shown} is in. */
    private Path shownRoot;
    /** The last read asked for; the reader takes it when it runs. */
    private volatile Request request;
    /** Reads the status; asked again before it ran, it runs once, for the last request. */
    private final RequestProcessor.Task reader = RP.create(this::read);

    GitStatusView() {
        this(openProjects());
    }

    /** The open projects there are, or {@code null} without a registry of them. */
    private static ObservableList<OpenProject> openProjects() {
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        return registry == null ? null : registry.getOpenProjects();
    }

    /** A view that follows {@code projects} as the open ones, or none for {@code null}; for tests. */
    GitStatusView(ObservableList<OpenProject> projects) {
        this.projects = projects;
        pane.modeProperty().subscribe(mode -> preferences.put(KEY_MODE, mode.name()));
        pane.flavourProperty().subscribe(flavour -> preferences.put(KEY_FLAVOUR, flavour.name()));
        pane.restoreColumns(storedColumns());
        pane.setOnColumnsChanged(this::storeColumns);
        pane.setOnRefresh(this::reload);
        pane.setOnCommit(this::commitDialog);
        setCenter(pane);

        // The view shows the project it was opened for, as NetBeans' Git window, not the selection:
        // moving its tab or clicking elsewhere changes the selection, and must not change the view.
        // Only a view that has no project yet - restored with the layout at start-up - takes the
        // first one selected.
        ActionContext context = ActionContext.getDefault();
        if (context != null) {
            contextListener = event -> {
                Platform.runLater(() -> {
                    if (target == null && !disposed) {
                        reload();
                    }
                });
            };
            for (Class<?> type : List.of(FileObject.class, EditorDocument.class, OpenProject.class)) {
                Lookup.Result<?> result = context.lookupResult(type);
                result.addLookupListener(contextListener);
                contextResults.add(result);
            }
        }
        // Coming back to the view shows what changed on disk meanwhile.
        focusWithinProperty().subscribe(focused -> {
            if (focused) {
                reload();
            }
        });
        // The project shown is closed: the view follows the open projects, as the Repository
        // Browser does. And one restored at start-up shows the project of the last session once
        // that is open again, whichever of the projects opens first.
        if (projects != null) {
            projects.addListener(projectsListener);
        }
        // What the trees mark is found changed - a file saved, an action of the Git menus or of
        // the tool bar done (Add, Commit, Ignore), the IDE come back to: the rows are of then too.
        GitStatusCache.getDefault().addRepositoryListener(statusListener);
        reload();
    }

    /**
     * Takes back what the view listens to - the open projects, what is selected, the state of the files - and reads no
     * more: for a view that is let go of, which the list of the open projects would keep
     * otherwise. Must run on the JavaFX Application Thread.
     */
    void dispose() {
        disposed = true;
        if (projects != null) {
            projects.removeListener(projectsListener);
        }
        for (Lookup.Result<?> result : contextResults) {
            result.removeLookupListener(contextListener);
        }
        contextResults.clear();
        GitStatusCache.getDefault().removeRepositoryListener(statusListener);
        request = null;
        reads.incrementAndGet();
        reader.cancel();
    }

    private volatile boolean disposed;
    /** Told off the FX thread, when the state of the files of a repository is read and has changed. */
    private final Consumer<Path> statusListener = root -> {
        if (disposed) {
            return;
        }
        if (Platform.isFxApplicationThread()) {
            // Told there after all: the disk is asked elsewhere.
            RP.post(() -> repositoryChanged(root));
        } else {
            repositoryChanged(root);
        }
    };
    /** What is told of a repository whose files changed, for a test to tell it. */
    Consumer<Path> statusListenerForTests() {
        return statusListener;
    }

    /** Asks the disk where a path leads: {@link #realPath}, or what a test counts them with. */
    java.util.function.Function<Path, Path> real = path -> realPath(path.toFile());
    /** The folder last read, and where it leads: asked of the disk as it is read, off the FX thread. */
    private volatile Led led;

    /** Where {@code folder} leads; {@code real} is {@code null} when the disk could not tell. */
    private record Led(Path folder, Path real) {
    }

    /**
     * The files of the repository at {@code root} changed: read again if it may be the one
     * shown. Not on the FX thread, where only what is known already is compared: the disk is
     * asked here where {@code root} leads, when that is needed at all, and where the folder
     * shown leads was asked as it was read.
     */
    private void repositoryChanged(Path root) {
        if (disposed) {
            // Let go of since this was asked for.
            return;
        }
        Led known = led;
        // Nothing to ask where the paths say it by themselves, nor of a folder not read yet.
        boolean plain = root == null || known == null || known.folder().startsWith(root) || root.startsWith(known.folder());
        Path realRoot = plain ? null : real.apply(root);
        Platform.runLater(() -> {
            if (disposed) {
                return;
            }
            if (target == null) {
                reload();
                return;
            }
            Path folder = target.folder();
            // Of another folder by now than the one that was asked of the disk: it may be.
            Path realFolder = known != null && known.folder().equals(folder) ? known.real() : null;
            if (concerns(root, realRoot, folder, realFolder)) {
                reload();
            }
        });
    }

    /**
     * Whether a change of the repository at {@code root} may be one of {@code folder}: it is in
     * that repository, or has it in it, as a submodule; wherever a link to either leads. Of a
     * repository that is not told, {@code null}, it may be.
     */
    static boolean concerns(Path root, Path folder) {
        if (root == null || folder.startsWith(root) || root.startsWith(folder)) {
            return true;
        }
        return concerns(root, realPath(root.toFile()), folder, realPath(folder.toFile()));
    }

    /**
     * As {@link #concerns(Path, Path)}, of where they lead as it was asked of the disk before:
     * nothing is asked here. Not known, {@code null}, it may be.
     */
    static boolean concerns(Path root, Path realRoot, Path folder, Path realFolder) {
        return root == null || folder.startsWith(root) || root.startsWith(folder)
                || realRoot == null || realFolder == null
                || realFolder.startsWith(realRoot) || realRoot.startsWith(realFolder);
    }

    /**
     * The open projects changed. With the project shown among them no more, the view moves to the
     * project that is selected by now, or shows none; a folder shown that is of no project - a
     * repository above the projects - is left. Without a target yet, one of the projects opened
     * may be the one to show.
     */
    private void projectsChanged() {
        if (target != null && target.project() != null && !projects.contains(target.project())) {
            if (!standIn) {
                // Not the one to come back to either: what is shown next, if anything, is.
                preferences.remove(KEY_PROJECT);
                preferences.remove(KEY_FOLDER_NAME);
            }
            target = null;
        }
        if (standIn && storedProject() != null) {
            // The project of the last session is open again: it is the one to show.
            target = null;
        }
        if (target == null) {
            reload();
        }
    }

    /** What the tab of the view reads: "Git", or with the project, the repository and the branch shown. */
    ReadOnlyStringProperty titleProperty() {
        return title.getReadOnlyProperty();
    }

    /** Shows the changes of {@code project} from now on; {@code null} keeps what is shown and refreshes. */
    void show(OpenProject project) {
        Path folder = GitMenus.folderOf(project);
        show(folder, folder == null ? null : project.getDisplayName(), project);
    }

    /**
     * Shows the changes in {@code folder} from now on, a project folder or one of a repository without
     * a project; {@code null} keeps what is shown and refreshes. Shown so, the folder is of no
     * project for the view, and stays when the projects close: {@link #show(OpenProject)} shows one.
     *
     * @param name what the tab calls the folder
     */
    void show(Path folder, String name) {
        show(folder, name, null);
    }

    private void show(Path folder, String name, OpenProject project) {
        if (folder != null) {
            target = new Target(folder, name == null ? String.valueOf(folder.getFileName()) : name, project);
            standIn = false;
            // Kept, so that the view restored at start-up shows it again: as the project it is,
            // or, of no project, as the folder it is, under the name it has here.
            preferences.put(KEY_PROJECT, folder.toString());
            if (project == null) {
                preferences.put(KEY_FOLDER_NAME, target.name());
            } else {
                preferences.remove(KEY_FOLDER_NAME);
            }
        }
        reload();
    }

    /**
     * Reads the git status of the folder off the FX thread and fills the table: the changes in that
     * folder, not those of the other projects of its repository. Asked several times in a row, as
     * when the focus comes and goes, it reads once. Must run on the JavaFX Application Thread.
     */
    void reload() {
        if (disposed) {
            return;
        }
        java.io.File kept = target == null ? storedFolder() : null;
        String keptName = kept == null ? null : preferences.get(KEY_FOLDER_NAME, null);
        if (keptName != null && storedProject() != null) {
            // A project has that folder since: it is the folder of a project, shown as one, and
            // its name as a folder of none has outlived what it meant.
            preferences.remove(KEY_FOLDER_NAME);
            keptName = null;
        }
        if (keptName != null) {
            // The folder of no project shown in the last session: there is no project to wait
            // for, and the one selected does not stand in for it.
            target = new Target(kept.toPath(), keptName, null);
            standIn = false;
        }
        if (target == null) {
            // The project shown in the last session, if it is open - it may not be yet at start-up,
            // and is asked for again when the selection changes or a project opens - else the one selected.
            OpenProject stored = storedProject();
            OpenProject shown = stored != null ? stored : selectedProject();
            Path folder = GitMenus.folderOf(shown);
            target = folder == null ? null : new Target(folder, shown.getDisplayName(), shown);
            // The one selected stands in while the folder kept is still there to come back to: the
            // session may open its project yet, after this one.
            standIn = target != null && stored == null && storedFolder() != null;
            if (target != null && stored == null && !standIn) {
                preferences.put(KEY_PROJECT, folder.toString());
                preferences.remove(KEY_FOLDER_NAME);
            }
        }
        long read = reads.incrementAndGet();
        // Nothing to commit until it is read again: the rows may be out of date.
        pane.setCommitDisabled(true);
        if (target == null) {
            request = null;
            show("", message("Git.noProject"));
            return;
        }
        if (shown != null && !target.folder().equals(shown)) {
            // Another folder: the rows of the last one are not its changes.
            show("", "");
        }
        request = new Request(target, read);
        reader.schedule(READ_DELAY);
    }

    private void read() {
        Request asked = request;
        if (asked == null || disposed || asked.read() != reads.get()) {
            // Asked again meanwhile: that read follows.
            return;
        }
        long read = asked.read();
        Path dir = asked.target().folder();
        Led known = led;
        if (known == null || !known.folder().equals(dir)) {
            led = new Led(dir, real.apply(dir));
        }
        try {
            if (!GitClient.isRepository(dir)) {
                Platform.runLater(() -> {
                    if (read == reads.get()) {
                        show("", message("Git.notRepository"));
                    }
                });
                return;
            }
            Path root = GitClient.rootOf(dir);
            String branchName = GitClient.branch(root);
            VcsStatus status = GitClient.status(dir);
            // Commit takes every change, staged or not, whatever the table compares.
            int changes = status.files(VcsCompareMode.HEAD_VS_WORKING_TREE).size();
            // Staging a conflicted file would call its conflict resolved, markers and all.
            boolean conflicts = status.hasConflicts();
            String repositoryName = root.getFileName() == null ? root.toString() : root.getFileName().toString();
            Platform.runLater(() -> {
                if (read != reads.get()) {
                    // Asked again while this was read: that read follows.
                    return;
                }
                shown = dir;
                shownRoot = root;
                title.set(NbBundle.getMessage(GitStatusView.class, "Git.title.repository",
                        asked.target().name(), repositoryName, branchName));
                pane.setBranch(message("Git.branch") + ": " + branchName);
                pane.setStatus(root, status);
                pane.setCommitDisabled(changes == 0 || conflicts, conflicts ? message("Git.commit.conflicts") : null);
            });
        } catch (RuntimeException | java.io.IOException ex) {
            Platform.runLater(() -> {
                if (read == reads.get()) {
                    // What was shown is not known to hold any more.
                    show("", message("Git.error"));
                    ErrorReporter.report(message("Git.title"), message("Git.error"), ex.getMessage(), ex);
                }
            });
        }
    }

    /** No changes to show, and so none to commit: the reason in place of the table. */
    private void show(String branch, String text) {
        shown = null;
        title.set(message("Git.title"));
        pane.setBranch(branch);
        pane.setMessage(text);
        pane.setCommitDisabled(true, null);
    }

    /** The folder kept in the preferences, while it is still a folder on disk; else {@code null}. */
    private java.io.File storedFolder() {
        String path = preferences.get(KEY_PROJECT, null);
        java.io.File folder = path == null ? null : new java.io.File(path);
        return folder != null && folder.isDirectory() ? folder : null;
    }

    /**
     * The open project of the folder kept in the preferences, or {@code null}. Of that very
     * folder - a file of a project that was closed may be in another that is open - wherever
     * the disk has it: a project opened through a link to its folder is known by the path of
     * the link, and the folder may have been kept by the other. And one of the projects the view
     * follows: not one closed since, asked before the list says so.
     */
    private OpenProject storedProject() {
        java.io.File folder = storedFolder();
        if (folder == null) {
            return null;
        }
        Path real = realPath(folder);
        if (projects == null) {
            // No list of the projects that are open to go through: the one that has the folder,
            // if it is its own folder.
            FileObject asFile = FileUtil.toFileObject(FileUtil.normalizeFile(folder));
            OpenProject owner = asFile == null ? null : ProjectContext.projectOf(asFile);
            String path = owner == null ? null : owner.getPath();
            boolean itsFolder = path != null && (folder.getPath().equals(path)
                    || real != null && real.equals(realPath(new java.io.File(path))));
            return itsFolder ? owner : null;
        }
        List<OpenProject> open = projects;
        OpenProject sameFolder = null;
        for (OpenProject project : open) {
            String path = project.getPath();
            if (path == null) {
                continue;
            }
            if (folder.getPath().equals(path)) {
                // As it was kept: before one that is merely at the same place.
                return project;
            }
            if (sameFolder == null && real != null && real.equals(realPath(new java.io.File(path)))) {
                sameFolder = project;
            }
        }
        return sameFolder;
    }

    private static Path realPath(java.io.File file) {
        try {
            return file.toPath().toRealPath();
        } catch (java.io.IOException | RuntimeException ex) {
            return null;
        }
    }

    /**
     * The project that is selected: that of what is selected on screen, else the one the registry
     * has as selected - the Projects tree may still stand on a file of a project just closed.
     */
    private OpenProject selectedProject() {
        OpenProject selected = ProjectContext.selectedProject();
        if (selected != null && (projects == null || projects.contains(selected))) {
            return selected;
        }
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        return registry == null ? null : registry.getSelected();
    }

    private <E extends Enum<E>> E stored(String key, E fallback) {
        try {
            return Enum.valueOf(fallback.getDeclaringClass(), preferences.get(key, fallback.name()));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    /** The columns as "id=width:visible", separated by commas; anything else is ignored. */
    private List<GitStatusPane.ColumnState> storedColumns() {
        List<GitStatusPane.ColumnState> columns = new ArrayList<>();
        for (String entry : preferences.get(KEY_COLUMNS, "").split(",")) {
            int equals = entry.indexOf('=');
            int colon = entry.indexOf(':', equals + 1);
            if (equals <= 0 || colon < 0) {
                continue;
            }
            try {
                columns.add(new GitStatusPane.ColumnState(entry.substring(0, equals),
                        Double.parseDouble(entry.substring(equals + 1, colon)),
                        Boolean.parseBoolean(entry.substring(colon + 1))));
            } catch (NumberFormatException corrupt) {
                return List.of();
            }
        }
        return columns;
    }

    private void storeColumns() {
        preferences.put(KEY_COLUMNS, pane.columns().stream()
                .map(column -> column.id() + "=" + column.width() + ":" + column.visible())
                .collect(Collectors.joining(",")));
    }

    /** Commits with the dialog of the Git menus: of the repository, or of the folder of it that is shown. */
    private void commitDialog() {
        // What is committed is what the rows show, whatever is selected by now.
        Path dir = shown;
        Path root = shownRoot;
        if (dir == null) {
            return;
        }
        GitRepositoryReads.getDefault().read(root,
                read -> {
                    // Read by now, and the window closed meanwhile: no dialog of it comes then.
                    if (disposed) {
                        return;
                    }
                    new GitBrowserActions(() -> {
                        // The trees mark the changed files from the cache: the commit left none, or fewer.
                        GitStatusCache.getDefault().refresh(dir);
                        reload();
                    }).commitFolder(read, dir);
                },
                failure -> {
                    // Nor is a window that is closed told why there is none.
                    if (!disposed) {
                        ErrorReporter.report(message("Git.title"), message("Git.error"), failure.getMessage(), failure);
                    }
                });
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitStatusView.class, key);
    }
}
