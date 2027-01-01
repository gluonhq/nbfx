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
package org.netbeans.modules.nbfx.project.templates;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.scene.control.TreeItem;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.modules.nbfx.project.templates.TemplateManagerPane.Key;
import org.netbeans.modules.nbfx.project.templates.TemplateStore.Entry;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The Template Manager: what its buttons do to what is selected, and when they can be pressed. */
public class TemplateManagerPaneTest {

    private FileObject templates;
    private FileObject java;
    private FileObject javaClass;
    private FileObject javaInterface;
    private FileObject settings;
    private FileObject onDisk;
    private final List<FileObject> opened = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final List<String> failed = new ArrayList<>();
    private String name = "Mine";
    private boolean agree = true;
    private final TemplateManagerPane.Prompts prompts = new TemplateManagerPane.Prompts() {
        @Override
        public Optional<String> name(String title, String initial) {
            asked.add(title + ": " + initial);
            return Optional.ofNullable(name);
        }

        @Override
        public boolean confirm(String question) {
            asked.add(question);
            return agree;
        }

        @Override
        public Optional<FileObject> file() {
            return Optional.ofNullable(onDisk);
        }

        @Override
        public void failed(String what, IOException why) {
            failed.add(what);
        }
    };

    @Before
    public void setUp() throws Exception {
        templates = FileUtil.createMemoryFileSystem().getRoot().createFolder("Templates");
        java = templates.createFolder("Classes");
        java.setAttribute("displayName", "Java");
        java.setAttribute("position", 100);
        javaClass = template("Class.java", "Java Class", 100);
        javaInterface = template("Interface.java", "Java Interface", 200);
        FileObject properties = templates.createFolder("Properties");
        properties.setAttribute("position", 200);
        settings = properties.createData("User.properties");
        onDisk = FileUtil.createMemoryFileSystem().getRoot().createData("Presenter.java");
    }

    private FileObject template(String file, String shown, int position) throws IOException {
        FileObject template = java.createData(file);
        template.setAttribute("template", Boolean.TRUE);
        template.setAttribute("displayName", shown);
        template.setAttribute("position", position);
        template.setAttribute(TemplateStore.LAYERS, new URL[] {new URL("file:/modules/layer.xml")});
        return template;
    }

    private TemplateManagerPane pane() {
        return new TemplateManagerPane(new TemplateStore(() -> templates), prompts, opened::add);
    }

    private static List<String> names(TreeItem<Entry> item) {
        return item.getChildren().stream().map(child -> child.getValue().name()).toList();
    }

    private static Entry selected(TemplateManagerPane pane) {
        TreeItem<Entry> item = pane.tree().getSelectionModel().getSelectedItem();
        return item == null ? null : item.getValue();
    }

    @Test
    public void theButtonsFollowWhatIsSelected() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateManagerPane pane = pane();

            assertEquals(List.of("Java", "Properties"), names(pane.tree().getRoot()));
            assertNull(selected(pane));
            for (Key key : List.of(Key.DUPLICATE, Key.RENAME, Key.MOVE_UP, Key.MOVE_DOWN, Key.REVERT, Key.DELETE,
                    Key.OPEN)) {
                assertTrue(key + " needs something selected", pane.button(key).isDisable());
            }
            for (Key key : List.of(Key.ADD, Key.NEW_FOLDER, Key.SETTINGS)) {
                assertFalse(key.toString(), pane.button(key).isDisable());
            }

            pane.select(javaClass);
            assertEquals("Java Class", selected(pane).name());
            assertFalse(pane.button(Key.DUPLICATE).isDisable());
            assertFalse(pane.button(Key.OPEN).isDisable());
            assertTrue("it is the first", pane.button(Key.MOVE_UP).isDisable());
            assertFalse(pane.button(Key.MOVE_DOWN).isDisable());
            assertTrue("nothing of it was changed", pane.button(Key.REVERT).isDisable());

            pane.select(java);
            assertTrue("a folder is not copied", pane.button(Key.DUPLICATE).isDisable());
            assertTrue("nor opened", pane.button(Key.OPEN).isDisable());
            assertFalse(pane.button(Key.RENAME).isDisable());
        });
    }

    @Test
    public void aTemplateIsCopiedRenamedMovedAndGoesBack() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateManagerPane pane = pane();
            pane.select(javaClass);

            pane.button(Key.DUPLICATE).fire();
            assertEquals("the copy is selected, in its folder, which is open", "Copy of Java Class",
                    selected(pane).name());
            TreeItem<Entry> folder = pane.tree().getRoot().getChildren().get(0);
            assertTrue(folder.isExpanded());
            assertEquals(List.of("Java Class", "Copy of Java Class", "Java Interface"), names(folder));

            name = "Presenter";
            pane.button(Key.RENAME).fire();
            assertEquals("Rename: Copy of Java Class", asked.get(0));
            assertEquals("Presenter", selected(pane).name());

            pane.button(Key.MOVE_DOWN).fire();
            folder = pane.tree().getRoot().getChildren().get(0);
            assertEquals(List.of("Java Class", "Java Interface", "Presenter"), names(folder));
            assertTrue("still open", folder.isExpanded());
            assertTrue("it is the last", pane.button(Key.MOVE_DOWN).isDisable());

            pane.select(javaInterface);
            name = "Contract";
            pane.button(Key.RENAME).fire();
            assertFalse(pane.button(Key.REVERT).isDisable());
            pane.button(Key.REVERT).fire();
            assertEquals("Java Interface", selected(pane).name());
            assertTrue(pane.button(Key.REVERT).isDisable());
            assertTrue(failed.toString(), failed.isEmpty());
        });
    }

    @Test
    public void whatIsAddedGoesInTheFolderSelectedOrInTheOneOfTheTemplateSelected() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateManagerPane pane = pane();

            pane.select(javaClass);
            pane.button(Key.ADD).fire();
            assertEquals("Templates/Classes/Presenter.java", selected(pane).file().getPath());

            pane.select(java);
            name = "Views";
            pane.button(Key.NEW_FOLDER).fire();
            assertEquals("Templates/Classes/Views", selected(pane).file().getPath());
            assertTrue(selected(pane).category());

            pane.tree().getSelectionModel().clearSelection();
            name = "Mine";
            pane.button(Key.NEW_FOLDER).fire();
            assertEquals("with nothing selected, among the folders", "Templates/Mine", selected(pane).file().getPath());

            // A name that is taken: said, and nothing is made.
            pane.tree().getSelectionModel().clearSelection();
            pane.button(Key.NEW_FOLDER).fire();
            assertEquals(List.of("New Folder"), failed);

            name = null;
            pane.button(Key.NEW_FOLDER).fire();
            assertEquals("no name, nothing done", 1, failed.size());
        });
    }

    @Test
    public void nothingIsDeletedUnlessTheUserAgrees() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateManagerPane pane = pane();
            pane.select(javaClass);

            agree = false;
            pane.button(Key.DELETE).fire();
            assertTrue(javaClass.isValid());
            assertTrue(asked.get(0), asked.get(0).contains("Java Class"));

            agree = true;
            pane.button(Key.DELETE).fire();
            assertFalse(javaClass.isValid());
            assertEquals("its folder is selected in its place", "Java", selected(pane).name());

            pane.button(Key.DELETE).fire();
            assertTrue(asked.get(2), asked.get(2).contains("all its templates"));
            assertFalse(java.isValid());
            assertNull(selected(pane));
        });
    }

    @Test
    public void aTemplateAndTheSettingsAreOpenedInTheEditor() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateManagerPane pane = pane();

            pane.button(Key.SETTINGS).fire();
            pane.select(javaInterface);
            pane.button(Key.OPEN).fire();

            assertEquals(List.of(settings, javaInterface), opened);
        });
    }
}
