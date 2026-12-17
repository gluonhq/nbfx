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
import java.nio.file.Path;
import java.util.List;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import org.netbeans.api.nbfx.actions.FileContextMenuContributor;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * The version control submenu on the files, folders and projects of the Projects and Files views, as
 * in NetBeans. In a Git working tree it is Git &#9656; Show Changes, which opens the Git status
 * window, for a file Git &#9656; Diff, which shows what changed in it since the last commit,
 * Show History, which opens the history of the node in a tab of its own, and the other entries
 * of {@link GitMenuEntries}; a file has History &#9656; Show History too, which opens its history
 * in its editor tab. Outside a working tree it is Versioning &#9656; Initialize Git
 * Repository..., which creates one. Several folders selected together have one Git menu, when
 * they are in one working tree: what it changes is of each of them, and what it shows of the
 * folder they share ({@link GitActions}); folders of several repositories have none.
 *
 * @since 1.2
 */
@ServiceProvider(service = FileContextMenuContributor.class)
public final class GitMenuContributor implements FileContextMenuContributor {

    @Override
    public List<MenuItem> itemsFor(FileObject file) {
        if (file == null) {
            return List.of();
        }
        if (!GitMenus.inWorkingTree(file)) {
            return List.of(versioningMenu(file));
        }
        // A file has a History among the views of its editor tab; a folder has no editor.
        return file.isData() ? List.of(historyMenu(file), gitMenu(List.of(file))) : List.of(gitMenu(List.of(file)));
    }

    @Override
    public List<MenuItem> itemsForFolders(List<FileObject> folders) {
        if (folders == null || folders.isEmpty()) {
            return List.of();
        }
        if (shared(folders) != null) {
            return List.of(gitMenu(folders));
        }
        // One repository is made at a time, so it is offered for one folder only.
        return folders.size() == 1 ? List.of(versioningMenu(folders.getFirst())) : List.of();
    }

    /**
     * What Show Changes, Diff and Show History of {@code folders} - files as well - are of: the
     * folder itself when it is one, else the nearest folder that holds them all, so that all that
     * is selected is shown, and not the first of it. Not for what changes something, which would
     * change the rest of that folder too. {@code null} for none, when one is in no working tree,
     * and when they are in more than one: there is no repository for Commit All, Fetch or Push to
     * be of.
     */
    static FileObject shared(List<FileObject> folders) {
        if (folders.isEmpty()) {
            return null;
        }
        Path tree = null;
        Path common = null;
        for (FileObject folder : folders) {
            File onDisk = FileUtil.toFile(folder);
            Path own = onDisk == null ? null : GitMenus.workingTreeOf(onDisk);
            if (own == null || tree != null && !tree.equals(own)) {
                return null;
            }
            tree = own;
            Path path = onDisk.toPath();
            // In one working tree, so no higher than its folder.
            for (common = common == null ? path : common; !path.startsWith(common); common = common.getParent()) {
            }
        }
        // Up from one of them, which is in it: the folder as the view that asks has it.
        FileObject shared = folders.getFirst();
        while (shared != null && !common.equals(pathOf(shared))) {
            shared = shared.getParent();
        }
        return shared;
    }

    private static Path pathOf(FileObject folder) {
        File onDisk = FileUtil.toFile(folder);
        return onDisk == null ? null : onDisk.toPath();
    }

    /** The entries of the Git submenu of {@code file}; for tests. */
    static GitMenuEntries entries(FileObject file) {
        return entries(List.of(file));
    }

    /** The entries of the Git submenu of {@code files}, selected together in one working tree; for tests. */
    static GitMenuEntries entries(List<FileObject> files) {
        FileObject shared = shared(files);
        // One in no working tree has only what is shown of it.
        FileObject file = shared == null ? files.getFirst() : shared;
        GitMenuEntries entries = new GitMenuEntries(false, new GitActions(
                () -> {
                    File onDisk = FileUtil.toFile(file);
                    return onDisk == null ? null : GitMenus.workingTreeOf(onDisk);
                },
                () -> {
                    GitStatusViewProvider view = GitStatusViewProvider.instance();
                    if (view != null) {
                        // The changes of the project the clicked node belongs to, or of its working tree.
                        view.show(file);
                    }
                },
                () -> files,
                // The history of the clicked node, in a tab of its own: of the file, or of all in
                // the folder or the project.
                () -> GitHistoryView.show(file),
                () -> {
                    GitRepositoryBrowserProvider view = GitRepositoryBrowserProvider.instance();
                    if (view != null) {
                        view.show(ProjectContext.projectOf(file));
                    }
                }));
        entries.setOfFilesVisible(shared != null);
        // The browser has the repositories of the open projects: no other to show for this one.
        entries.browser.setVisible(ProjectContext.projectOf(file) != null);
        return entries;
    }

    private static Menu gitMenu(List<FileObject> files) {
        Menu menu = new Menu(message("Git.menu"));
        GitMenuEntries entries = entries(files);
        menu.getItems().setAll(entries.all());
        // Read as the menu opens, and not as it is built: no git is run for a menu nobody opens.
        menu.setOnShowing(event -> entries.lookAtTheRepository());
        return menu;
    }

    /**
     * History &#9656; Show History, as in NetBeans: the history of the file in its editor tab,
     * where Git &#9656; Show History has it in a tab of its own.
     */
    static Menu historyMenu(FileObject file) {
        MenuItem showHistory = new MenuItem(message("Git.history.menu"));
        showHistory.setOnAction(event -> GitHistoryView.showInEditor(file));
        return new Menu(message("Git.menu.history"), null, showHistory);
    }

    private static Menu versioningMenu(FileObject file) {
        MenuItem initialize = new MenuItem(message("Git.init.contextMenu"));
        initialize.setOnAction(event ->
                GitInitDialog.show(GitMenus.proposedRoot(file,
                        GitMenus.folderOf(ProjectContext.projectOf(file))), null));
        return new Menu(message("Git.versioning.menu"), null, initialize);
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitMenuContributor.class, key);
    }
}
