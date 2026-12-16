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

import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.event.Event;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.views.DynamicMenu;
import org.netbeans.api.nbfx.views.DynamicMenuRegistration;
import org.netbeans.modules.nbfx.project.context.ProjectContext;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.LookupListener;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * The Git entries of the Team menu, as in NetBeans: Show Changes, Diff, Show History and the
 * others of {@link GitMenuEntries} while the selected project is in a Git working tree, and
 * Git &#9656; Initialize Repository... while it is not.
 *
 * @since 1.2
 */
@ServiceProvider(service = DynamicMenu.Factory.class)
@DynamicMenuRegistration(path = "Menus/Team", id = "git", position = 10)
public final class GitTeamMenuFactory implements DynamicMenu.Factory {

    @Override
    public DynamicMenu create(Lookup context) {
        return new TeamMenu();
    }

    /**
     * All the entries, those of a repository or the one without visible. They are told apart again
     * when the selection changes and when the menu opens, as a repository can be made or removed
     * outside the IDE; the entries that need what a repository may not have are, from a read of
     * it as the menu opens.
     */
    static final class TeamMenu implements DynamicMenu {

        /** Of the selected project, and of the repository it is in. */
        private final GitMenuEntries entries = new GitMenuEntries(true, GitActions.ofTheSelectedProject());
        private final MenuItem initialize = new MenuItem(message("Git.init.menu"));
        private final Menu git = new Menu(message("Git.menu"), null, initialize);
        private final ObservableList<MenuItem> items = FXCollections.observableArrayList();
        private final List<Lookup.Result<?>> contextResults = new ArrayList<>();
        private final LookupListener contextListener = event -> Platform.runLater(this::refresh);
        /** Nothing is looked at again once it is: a look queued before may still come. */
        private boolean disposed;
        private final EventHandler<Event> showing = event -> {
            refresh();
            if (!disposed && entries.showChanges.isVisible()) {
                entries.lookAtTheRepository();
            }
        };
        /** Of the menu the entries are put in; taken back with the rest. */
        private final Subscription parentMenu;
        private Menu parent;

        TeamMenu() {
            items.addAll(entries.all());
            items.add(git);
            initialize.setOnAction(event -> GitInitDialog.show(GitMenus.folderOf(ProjectContext.selectedProject()),
                    this::refresh));
            ActionContext context = ActionContext.getDefault();
            if (context != null) {
                for (Class<?> type : List.of(FileObject.class, EditorDocument.class)) {
                    Lookup.Result<?> result = context.lookupResult(type);
                    result.addLookupListener(contextListener);
                    contextResults.add(result);
                }
            }
            parentMenu = entries.showChanges.parentMenuProperty().subscribe(this::follow);
            refresh();
        }

        @Override
        public ObservableList<MenuItem> items() {
            // Whoever takes the items sees them as they are now, whether or not the menu it puts
            // them in tells when it opens.
            refresh();
            return items;
        }

        /** The entries of a repository; for tests. */
        GitMenuEntries entries() {
            return entries;
        }

        @Override
        public void dispose() {
            contextResults.forEach(result -> result.removeLookupListener(contextListener));
            contextResults.clear();
            parentMenu.unsubscribe();
            follow(null);
            disposed = true;
        }

        /** Shows the entries that fit the selected project. */
        void refresh() {
            if (disposed) {
                return;
            }
            boolean versioned = GitActions.selectedIsVersioned();
            // By what was last read of the repository now selected, until the menu opens.
            entries.tell(entries.able());
            entries.setVisible(versioned);
            // Shown for what choosing it would compare: the file in the context, or the project.
            entries.diff.setVisible(GitActions.diffTarget() != null);
            entries.add.setVisible(GitActions.diffTarget() != null);
            entries.ignore.setVisible(GitActions.diffTarget() != null);
            entries.checkoutFiles.setVisible(GitActions.diffTarget() != null);
            entries.revert.setVisible(GitActions.diffTarget() != null);
            git.setVisible(!versioned);
        }

        private void follow(Menu menu) {
            if (parent != null) {
                parent.removeEventHandler(Menu.ON_SHOWING, showing);
            }
            parent = menu;
            if (parent != null) {
                parent.addEventHandler(Menu.ON_SHOWING, showing);
            }
        }
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitTeamMenuFactory.class, key);
    }
}
