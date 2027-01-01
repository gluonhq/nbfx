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
package org.netbeans.modules.nbfx.java.navigation;

import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TreeItem;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.FileContextMenuContributor;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.java.navigation.ProjectEntry.Type;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What creates in a folder, the New menu, in the menus of the trees: it is asked of the
 * contributors, shown first, for the folder of the node or the one a file is in, and not on the
 * nodes that only group others.
 */
public class NavigatorCreateItemsTest {

    /** The folders the contributor was asked to create in. */
    private static final List<FileObject> ASKED = new ArrayList<>();

    private FileObject project;
    private FileObject src;
    private FileObject file;

    @Before
    public void setUp() throws Exception {
        MockServices.setServices(Creator.class);
        ASKED.clear();
        FileObject root = FileUtil.createMemoryFileSystem().getRoot();
        project = root.createFolder("app");
        src = project.createFolder("src");
        file = src.createData("notes.txt");
    }

    @Test
    public void aFolderAFileAndAProjectOfTheFilesTreeOfferIt() throws Exception {
        TreeItem<FileObject> top = new TreeItem<>(null);
        TreeItem<FileObject> projectItem = new TreeItem<>(project);
        TreeItem<FileObject> srcItem = new TreeItem<>(src);
        TreeItem<FileObject> fileItem = new TreeItem<>(file);
        top.getChildren().add(projectItem);
        projectItem.getChildren().add(srcItem);
        srcItem.getChildren().add(fileItem);
        NavigatorContextMenuFactory<FileObject> factory = new NavigatorContextMenuFactory<>(NavigatorHosts.files());

        JavaFxTestSupport.onFx(() -> {
            assertNewIsFirst(factory.create(srcItem, List.of(srcItem)), 0);
            assertNewIsFirst(factory.create(projectItem, List.of(projectItem)), 0);
            // A file opens first; then what is created beside it.
            ContextMenu ofFile = factory.create(fileItem, List.of(fileItem));
            assertEquals(1, ofFile.getItems().stream().filter(item -> "New".equals(item.getText())).count());
        });

        assertEquals("on a file, in the folder it is in", List.of(src, project, src), ASKED);
    }

    @Test
    public void theGroupsOfAProjectAreNoPlaceToCreate() {
        NavigatorContextMenuFactory.Host<ProjectEntry> host = NavigatorHosts.project();
        TreeItem<ProjectEntry> name = item(project, Type.NAME);
        TreeItem<ProjectEntry> sources = item(src, Type.GROUP);
        TreeItem<ProjectEntry> inPackage = item(file, Type.FILE);
        TreeItem<ProjectEntry> projectFiles = item(project, Type.FILES);
        TreeItem<ProjectEntry> pom = item(file, Type.FILE);
        name.getChildren().addAll(List.of(sources, projectFiles));
        sources.getChildren().add(inPackage);
        projectFiles.getChildren().add(pom);

        assertTrue(host.isPlaceToCreate(name));
        assertTrue(host.isPlaceToCreate(sources));
        assertTrue(host.isPlaceToCreate(item(src, Type.PACKAGE)));
        assertTrue(host.isPlaceToCreate(item(src, Type.DIRECTORY)));
        assertTrue(host.isPlaceToCreate(inPackage));
        assertFalse(host.isPlaceToCreate(projectFiles));
        assertFalse("a project file is listed, not in a folder of the tree", host.isPlaceToCreate(pom));
        assertFalse(host.isPlaceToCreate(item(project, Type.MODULES)));
        assertFalse(host.isPlaceToCreate(item(project, Type.LIBRARIES)));
        assertFalse(host.isPlaceToCreate(item(project, Type.LIBRARY)));
    }

    private static void assertNewIsFirst(ContextMenu menu, int at) {
        assertEquals("New", menu.getItems().get(at).getText());
        assertTrue("in a section of its own", menu.getItems().get(at + 1) instanceof SeparatorMenuItem);
    }

    private static TreeItem<ProjectEntry> item(FileObject file, Type type) {
        return new TreeItem<>(new ProjectEntry(file, file.getNameExt(), type));
    }

    /** A contributor that creates: it gives one item, New. */
    public static final class Creator implements FileContextMenuContributor {
        @Override
        public List<MenuItem> itemsFor(FileObject file) {
            return List.of();
        }

        @Override
        public List<MenuItem> itemsToCreateIn(FileObject folder) {
            ASKED.add(folder);
            return List.of(new MenuItem("New"));
        }
    }
}
