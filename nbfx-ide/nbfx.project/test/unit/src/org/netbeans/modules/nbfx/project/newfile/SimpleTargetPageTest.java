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

import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The page that asks for a name and a folder: what it proposes, what it refuses and what it creates. */
public class SimpleTargetPageTest {

    private FileObject project;
    private FileObject styles;
    private NewFileFixtures.Creator creator;
    private final Template css = NewFileFixtures.file("Templates/Other/CascadeStyleSheet.css", "Cascading Style Sheet");

    @Before
    public void setUp() throws Exception {
        project = FileUtil.createMemoryFileSystem().getRoot().createFolder("app");
        styles = FileUtil.createFolder(project, "src/styles");
        creator = new NewFileFixtures.Creator();
    }

    @Test
    public void itProposesAFreeNameInTheFolderNewWasAskedOn() throws Exception {
        styles.createData("newCascadeStyleSheet.css");
        JavaFxTestSupport.onFx(() -> {
            SimpleTargetPage page = new SimpleTargetPage(css, new NewFilePlace(project, styles), creator);

            assertEquals("newCascadeStyleSheet1", page.nameField().getText());
            assertEquals("src/styles", page.folderField().getText());
            assertTrue(page.createdField().getText(),
                    page.createdField().getText().replace('\\', '/').endsWith("src/styles/newCascadeStyleSheet1.css"));
            assertTrue(page.isValid());
            assertNull(page.getMessage());
            assertEquals(page.nameField(), page.getInitialFocus());
        });
    }

    @Test
    public void itSaysWhyANameOrAFolderWillNotDo() throws Exception {
        styles.createData("taken.css");
        project.createData("README");
        JavaFxTestSupport.onFx(() -> {
            SimpleTargetPage page = new SimpleTargetPage(css, new NewFilePlace(project, styles), creator);
            int[] changes = {0};
            page.setChangeListener(() -> changes[0]++);

            page.nameField().setText("");
            assertFalse(page.isValid());
            assertEquals(WizardMessage.Kind.INFO, page.getMessage().kind());
            assertEquals(1, changes[0]);

            page.nameField().setText("taken");
            assertFalse(page.isValid());
            assertEquals(WizardMessage.Kind.ERROR, page.getMessage().kind());
            assertTrue(page.getMessage().text(), page.getMessage().text().contains("taken.css"));

            page.nameField().setText("sub/main");
            assertFalse("a file is named in its folder", page.isValid());

            page.nameField().setText("main");
            assertTrue(page.isValid());
            page.folderField().setText("../elsewhere");
            assertFalse("not above the project", page.isValid());
            page.folderField().setText("README/styles");
            assertFalse(page.isValid());
            assertTrue(page.getMessage().text(), page.getMessage().text().contains("README"));
            // A folder that is not there yet is created with the file.
            page.folderField().setText("src/styles/dark/");
            assertTrue(page.isValid());
            assertNull(page.getMessage());
        });
    }

    @Test
    public void theTaskCreatesInTheFolderWithTheFoldersOnItsWay() throws Exception {
        SimpleTargetPage page = JavaFxTestSupport.onFx(() -> {
            SimpleTargetPage created = new SimpleTargetPage(css, new NewFilePlace(project, styles), creator);
            created.nameField().setText(" main ");
            created.folderField().setText("src/styles/dark");
            return created;
        });
        var task = JavaFxTestSupport.onFx(page::createTask);
        // What is typed after Finish does not reach the task.
        JavaFxTestSupport.onFx(() -> page.nameField().setText("other"));

        List<FileObject> files = task.create();

        assertEquals("app/src/styles/dark/main.css", files.get(0).getPath());
        assertEquals(css, creator.requests.get(0).template());
        assertEquals("main", creator.requests.get(0).name());
    }

    @Test
    public void aFolderIsNamedWithTheFoldersOnItsWay() throws Exception {
        SimpleTargetPage page = JavaFxTestSupport.onFx(() -> {
            SimpleTargetPage created = new SimpleTargetPage(NewFileFixtures.folder(),
                    new NewFilePlace(project, null), creator);
            assertEquals("newfolder", created.nameField().getText());
            assertEquals("with no folder asked, the project's", "", created.folderField().getText());
            created.nameField().setText("docs/images");
            assertTrue(created.isValid());
            created.nameField().setText("src/styles");
            assertFalse("it is there", created.isValid());
            created.nameField().setText("docs/../images");
            assertFalse(created.isValid());
            created.nameField().setText("docs/images");
            return created;
        });

        FileObject created = JavaFxTestSupport.onFx(page::createTask).create().get(0);

        assertTrue(created.isFolder());
        assertEquals("app/docs/images", created.getPath());
    }

    @Test
    public void withoutAProjectTheFolderIsTheOneAskedAndIsNotTyped() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            SimpleTargetPage page = new SimpleTargetPage(css, new NewFilePlace(null, styles), creator);

            assertFalse(page.folderField().isEditable());
            assertNotNull(page.folderField().getText());
            assertTrue(page.isValid());
            assertTrue(page.createdField().getText().endsWith("newCascadeStyleSheet.css"));
        });
        FileObject created = JavaFxTestSupport.onFx(
                () -> new SimpleTargetPage(css, new NewFilePlace(null, styles), creator).createTask()).create().get(0);
        assertEquals(styles, created.getParent());
    }
}
