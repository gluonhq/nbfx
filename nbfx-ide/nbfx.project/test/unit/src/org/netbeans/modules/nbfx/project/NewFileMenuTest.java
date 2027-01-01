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
package org.netbeans.modules.nbfx.project;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.modules.nbfx.project.newfile.NewFileFixtures;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The New menu of a folder: which templates it lists, in which order, and what an entry opens. */
public class NewFileMenuTest {

    private final Template folder = NewFileFixtures.folder();
    private final Template javaClass = NewFileFixtures.file("Templates/Classes/Class.java", "Java Class", "java-classes");
    private final Template javaPackage = NewFileFixtures.file("Templates/Classes/Package", "Java Package", "java-classes");
    private final Template css = NewFileFixtures.file("Templates/Other/CascadeStyleSheet.css",
            "Cascading Style Sheet", "simple-files");
    private final Template sql = NewFileFixtures.file("Templates/Other/SQLTemplate.sql", "SQL file", "sql");
    private final List<Template> registered = new ArrayList<>(List.of(folder, javaClass, javaPackage, css, sql));
    private final TemplateRegistry registry = new TemplateRegistry() {
        @Override
        public List<TemplateCategory> categories() {
            return List.of(new TemplateCategory("Templates/All", "All", List.of(), registered));
        }

        @Override
        public Optional<Template> find(String id) {
            return registered.stream().filter(template -> template.id().equals(id)).findFirst();
        }
    };

    @Test
    public void theFolderThenWhatWasUsedLastThenWhatTheProjectPutsForward() {
        List<Template> entries = NewFileMenu.entries(registry, List.of(), template -> !template.equals(sql),
                List.of(css.id(), "Templates/Other/gone.txt", sql.id()),
                List.of(javaClass.id(), javaPackage.id(), css.id(), folder.id()));

        // What is not registered and what the project has no use for are left out; none is twice.
        assertEquals(List.of(folder, css, javaClass, javaPackage), entries);
    }

    @Test
    public void theFolderIsListedWhereNothingElseApplies() {
        assertEquals(List.of(folder), NewFileMenu.entries(registry, List.of(), template -> false,
                List.of(css.id()), List.of(javaClass.id())));
    }

    @Test
    public void noMoreAreListedThanTheLimit() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            Template template = NewFileFixtures.file("Templates/Other/t" + i + ".txt", "T" + i);
            registered.add(template);
            many.add(template.id());
        }

        List<Template> entries = NewFileMenu.entries(registry, List.of(), template -> true, many, List.of());

        assertEquals(NewFileMenu.LIMIT, entries.size());
        assertEquals(folder, entries.getFirst());
    }

    @Test
    public void anEntryOpensItsTemplateAndOtherOpensTheChooser() throws Exception {
        List<Template> opened = new ArrayList<>();
        int[] asked = {0};
        JavaFxTestSupport.onFx(() -> {
            Menu menu = NewFileMenu.create(new NewFilePlace(null, null), () -> {
                asked[0]++;
                return List.of(folder, javaClass);
            }, opened::add);

            assertEquals("New", menu.getText());
            assertEquals("not looked for until the menu is shown", 0, asked[0]);
            assertEquals("an item is there for the menu to open", 1, menu.getItems().size());

            menu.getOnShowing().handle(null);
            List<MenuItem> items = menu.getItems();
            assertEquals(4, items.size());
            assertEquals("Folder...", items.get(0).getText());
            assertNotNull("each with its icon", items.get(0).getGraphic());
            assertEquals("Java Class...", items.get(1).getText());
            assertTrue(items.get(2) instanceof SeparatorMenuItem);
            assertEquals("Other...", items.get(3).getText());

            items.get(1).fire();
            items.get(3).fire();
        });

        assertEquals(2, opened.size());
        assertEquals(javaClass, opened.get(0));
        assertNull("Other is the chooser", opened.get(1));
    }
}
