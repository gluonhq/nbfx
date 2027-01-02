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
package org.netbeans.modules.nbfx.project.newfile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Choose File Type: what it lists for a project, what the filter leaves, and what it chooses. */
public class TemplateChooserPageTest {

    private final Template javaClass = NewFileFixtures.file("Templates/Classes/Class.java", "Java Class");
    private final Template javaEnum = NewFileFixtures.file("Templates/Classes/Enum.java", "Java Enum");
    private final Template css = NewFileFixtures.file("Templates/Other/CascadeStyleSheet.css", "Cascading Style Sheet");
    private final TemplateCategory java = new TemplateCategory("Templates/Classes", "Java", List.of(),
            List.of(javaClass, javaEnum));
    private final TemplateCategory other = new TemplateCategory("Templates/Other", "Other", List.of(), List.of(css));
    private FileObject app;
    private FileObject site;
    private FileObject styles;

    @Before
    public void setUp() throws Exception {
        FileObject root = FileUtil.createMemoryFileSystem().getRoot();
        app = root.createFolder("app");
        site = root.createFolder("site");
        styles = site.createFolder("styles");
    }

    @Test
    public void itListsWhatTheProjectIsOfferedAndChoosesTheFirst() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<FileObject> askedFor = new ArrayList<>();
            TemplateChooserPage page = new TemplateChooserPage(List.of(app, site), site, project -> {
                askedFor.add(project);
                return project.equals(app) ? List.of(java, other) : List.of(other);
            }, Runnable::run);
            int[] changes = {0};
            page.setChangeListener(() -> changes[0]++);

            assertEquals(site, page.getProject());
            assertEquals(List.of(css), page.templateList().getItems());
            assertEquals(css, page.getTemplate());
            assertTrue(page.isValid());
            assertFalse("it only chooses", page.isFinishable());

            page.projectBox().setValue(app);
            assertEquals(List.of(site, app), askedFor);
            assertTrue(changes[0] > 0);
            assertEquals(2, page.categoryTree().getRoot().getChildren().size());
            // The category that was selected still is, and its template.
            assertEquals("Other", page.categoryTree().getSelectionModel().getSelectedItem().getValue().displayName());
            assertEquals(css, page.getTemplate());

            page.categoryTree().getSelectionModel().select(page.categoryTree().getRoot().getChildren().getFirst());
            assertEquals(List.of(javaClass, javaEnum), page.templateList().getItems());
            assertEquals(javaClass, page.getTemplate());
            page.templateList().getSelectionModel().select(javaEnum);
            assertEquals(javaEnum, page.getTemplate());
        });
    }

    @Test
    public void theFilterListsTheTemplatesOfEveryCategoryThatHaveItsText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateChooserPage page = new TemplateChooserPage(List.of(app), app,
                    project -> List.of(java, other), Runnable::run);

            page.filterField().setText("  SHEET ");
            assertEquals(List.of(css), page.templateList().getItems());
            assertEquals(css, page.getTemplate());
            assertTrue(page.categoryTree().isDisable());

            page.filterField().setText("java");
            assertEquals(List.of(javaClass, javaEnum), page.templateList().getItems());

            page.filterField().setText("nothing such");
            assertTrue(page.templateList().getItems().isEmpty());
            assertNull(page.getTemplate());
            assertFalse(page.isValid());

            page.filterField().setText("");
            assertFalse(page.categoryTree().isDisable());
            assertEquals(List.of(javaClass, javaEnum), page.templateList().getItems());
        });
    }

    @Test
    public void listingTheProjectsAnewKeepsTheOneChosenAndItsTemplates() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<FileObject> askedFor = new ArrayList<>();
            TemplateChooserPage page = new TemplateChooserPage(List.of(site, app), site, project -> {
                askedFor.add(project);
                return List.of(other);
            }, Runnable::run);
            Map<FileObject, Integer> withModules = new LinkedHashMap<>();
            withModules.put(app, 0);
            withModules.put(site, 1);

            page.setProjects(withModules);

            assertEquals(List.of(app, site), page.projectBox().getItems());
            assertEquals(site, page.getProject());
            // The row selected is its row, now another: the box shows the row, not the value.
            assertEquals(site, page.projectBox().getSelectionModel().getSelectedItem());
            assertEquals(1, page.projectBox().getSelectionModel().getSelectedIndex());
            assertEquals("not listed again for the same project", List.of(site), askedFor);

            // The one chosen is gone: the first is, and its templates are listed.
            page.setProjects(Map.of(app, 0));
            assertEquals(app, page.getProject());
            assertEquals(app, page.projectBox().getSelectionModel().getSelectedItem());
            assertEquals(List.of(site, app), askedFor);
        });
    }

    @Test
    public void theBoxShowsTheProjectChosenAfterTheProjectsAreListedAnewWhileItIsShown() throws Exception {
        TemplateChooserPage page = JavaFxTestSupport.onFx(() -> {
            TemplateChooserPage created = new TemplateChooserPage(List.of(site, app), app,
                    project -> List.of(other), Runnable::run);
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(new javafx.scene.Scene((javafx.scene.Parent) created.getComponent(), 500, 400));
            stage.show();
            return created;
        });
        JavaFxTestSupport.flush();
        JavaFxTestSupport.onFx(() -> {
            assertEquals("app", page.projectBox().getButtonCell().getText());
            // As the modules arrive: the project chosen is at another row, where a module was put.
            Map<FileObject, Integer> withModules = new LinkedHashMap<>();
            withModules.put(site, 0);
            withModules.put(styles, 1);
            withModules.put(app, 0);
            page.setProjects(withModules);
        });
        JavaFxTestSupport.flush();
        JavaFxTestSupport.onFx(() -> {
            assertEquals(app, page.getProject());
            assertEquals("app", page.projectBox().getButtonCell().getText());
            page.getComponent().getScene().getWindow().hide();
        });
    }

    @Test
    public void whereThereIsNoProjectItAsksForNone() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<FileObject> askedFor = new ArrayList<>();
            TemplateChooserPage page = new TemplateChooserPage(List.of(), null, project -> {
                askedFor.add(project);
                return List.of(other);
            }, Runnable::run);

            assertNull(page.getProject());
            assertEquals(1, askedFor.size());
            assertNull(askedFor.getFirst());
            assertEquals(css, page.getTemplate());
        });
    }

    @Test
    public void everyRowHasItsIconAndATemplateWithNoDescriptionSaysWhatItCreates() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            TemplateChooserPage page = new TemplateChooserPage(List.of(app), app,
                    project -> List.of(java, other), Runnable::run);
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(new javafx.scene.Scene((javafx.scene.Parent) page.getComponent(), 500, 400));
            stage.show();
            page.getComponent().applyCss();
            ((javafx.scene.Parent) page.getComponent()).layout();

            assertTrue(page.getComponent().getStyleClass().contains("new-file-chooser"));
            for (javafx.scene.Node cell : page.templateList().lookupAll(".list-cell")) {
                javafx.scene.control.ListCell<?> row = (javafx.scene.control.ListCell<?>) cell;
                assertEquals(row.getText(), row.isEmpty(), row.getGraphic() == null);
            }
            for (javafx.scene.Node cell : page.categoryTree().lookupAll(".tree-cell")) {
                javafx.scene.control.TreeCell<?> row = (javafx.scene.control.TreeCell<?>) cell;
                assertEquals(row.getText(), row.isEmpty(), row.getGraphic() == null);
            }
            // The fixtures come with no page that describes them.
            assertEquals("Creates a new .java file.", page.descriptionLabel().getText());
            stage.hide();
        });
        assertEquals("Creates Folder.", TemplateChooserPage.noDescription(NewFileFixtures.folder()));
    }

    @Test
    public void aDescriptionIsTheTextOfItsPage() {
        assertEquals("Creates a new plain Java class. This template is useful for creating new \"non-visual\" classes.",
                TemplateChooserPage.plainText("""
                        <!-- Licensed -->
                        <html><head><title>Class</title><style>p { x: y }</style></head>
                        <BODY>Creates a new plain <b>Java</b>&nbsp;class.
                        This template is useful for creating new &quot;non-visual&quot; classes.
                        </BODY></html>
                        """));
    }
}
