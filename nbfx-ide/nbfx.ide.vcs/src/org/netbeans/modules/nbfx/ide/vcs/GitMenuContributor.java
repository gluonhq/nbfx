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
 * Repository..., which creates one.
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
        return file.isData() ? List.of(historyMenu(file), gitMenu(file)) : List.of(gitMenu(file));
    }

    @Override
    public List<MenuItem> itemsForFolders(List<FileObject> folders) {
        if (folders == null || folders.isEmpty()) {
            return List.of();
        }
        if (folders.stream().allMatch(GitMenus::inWorkingTree)) {
            return List.of(gitMenu(folders.getFirst()));
        }
        // One repository is made at a time, so it is offered for one folder only.
        return folders.size() == 1 ? List.of(versioningMenu(folders.getFirst())) : List.of();
    }

    /** The entries of the Git submenu of {@code file}; for tests. */
    static GitMenuEntries entries(FileObject file) {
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
                () -> file,
                // The history of the clicked node, in a tab of its own: of the file, or of all in
                // the folder or the project.
                () -> GitHistoryView.show(file),
                () -> {
                    GitRepositoryBrowserProvider view = GitRepositoryBrowserProvider.instance();
                    if (view != null) {
                        view.show(ProjectContext.projectOf(file));
                    }
                }));
        entries.diff.setVisible(GitDiff.canDiff(file));
        return entries;
    }

    private static Menu gitMenu(FileObject file) {
        Menu menu = new Menu(message("Git.menu"));
        menu.getItems().setAll(entries(file).all());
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
