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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.image.ImageView;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.ide.vcs.GitHistoryElementTest.Elements;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The Git menus of a file and of the Team menu: their entries, their icons, and the two histories. */
public class GitMenuEntriesTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private File source;

    @Before
    public void createWorkingTree() throws Exception {
        Path root = temp.newFolder("repo").toPath().toRealPath();
        // Told from its .git entry, as the menus do: git is not run to find it.
        Files.createDirectories(root.resolve(".git"));
        source = Files.createDirectories(root.resolve("ui/src")).resolve("App.java").toFile();
        Files.writeString(source.toPath(), "class App {}");
        MockServices.setServices(Elements.class);
        Elements.ASKED.clear();
        Elements.has = true;
        GitHistoryViewTest.Content.OPENED.clear();
        GitHistoryViewTest.Content.GRAPHICS.clear();
    }

    @After
    public void cleanUp() throws Exception {
        JavaFxTestSupport.onFx(() -> List.copyOf(GitHistoryViewTest.Content.OPENED).forEach(EditorDocument::dispose));
        GitHistoryViewTest.Content.OPENED.clear();
        JavaFxTestSupport.onFx(() -> { });
        MockServices.setServices();
    }

    @Test
    public void ofAFileHistoryShowHistoryIsInItsEditorTabAndGitShowHistoryInATabOfItsOwn() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        List<MenuItem> menus = JavaFxTestSupport.onFx(() -> new GitMenuContributor().itemsFor(file));
        assertEquals(List.of("History", "Git"), menus.stream().map(MenuItem::getText).toList());

        MenuItem ofTheEditor = ((Menu) menus.get(0)).getItems().get(0);
        assertEquals("Show History", ofTheEditor.getText());
        JavaFxTestSupport.onFx(ofTheEditor::fire);

        assertEquals(List.of(file.getPath() + " " + GitHistoryElement.ID), Elements.ASKED);
        assertTrue("no tab of its own", GitHistoryViewTest.Content.OPENED.isEmpty());

        MenuItem ofGit = ((Menu) menus.get(1)).getItems().stream()
                .filter(item -> "Show History".equals(item.getText())).findFirst().orElseThrow();
        JavaFxTestSupport.onFx(ofGit::fire);

        assertEquals("the editor tab is not asked again", 1, Elements.ASKED.size());
        assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
        assertEquals("Show History - App.java", GitHistoryViewTest.Content.OPENED.get(0).getTitle());
        assertSame("its tab has the icon of Show History", GitIcons.view(GitIcons.SHOW_HISTORY).getImage(),
                ((ImageView) GitHistoryViewTest.Content.GRAPHICS.get(0)).getImage());
    }

    @Test
    public void theTabOfADiffHasTheIconOfDiffAndNotThatOfTheFile() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));

        JavaFxTestSupport.onFx(entries.diff::fire);

        assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
        assertSame(GitIcons.view(GitIcons.DIFF).getImage(),
                ((ImageView) GitHistoryViewTest.Content.GRAPHICS.get(0)).getImage());
    }

    @Test
    public void aFolderHasNoEditorAndNoHistoryMenu() throws Exception {
        FileObject folder = FileUtil.toFileObject(source.getParentFile());
        List<MenuItem> menus = JavaFxTestSupport.onFx(() -> new GitMenuContributor().itemsFor(folder));
        assertEquals(List.of("Git"), menus.stream().map(MenuItem::getText).toList());
    }

    @Test
    public void theEntriesAreInTheOrderOfNetBeansEachCommandWithItsIcon() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));

        assertEquals(java.util.Arrays.asList("Show Changes", "Diff", "Add", "Commit All...", "Checkout",
                "Revert Modifications...", "Show Annotations", "Show History", "Resolve Conflicts", null,
                "Branch/Tag", "Remote", null, "Repository", null, "Shelve Changes"),
                entries.all().stream().map(item -> item instanceof SeparatorMenuItem ? null : item.getText()).toList());
        for (MenuItem command : entries.all().subList(0, 9)) {
            assertNotNull(command.getText() + " has an icon", command.getGraphic());
        }
        assertEquals(List.of("Create Branch...", "Create Tag..."), texts(entries.branches));
        assertEquals(List.of("Fetch", "Pull...", "Push..."), texts(entries.remote));
        assertEquals(List.of("Repository Browser", "Open Configuration"), texts(entries.repository));
        assertEquals(List.of("Stash Changes"), texts(entries.shelve));
    }

    @Test
    public void whatIsNotDoneYetIsThereAndCannotBeChosen() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));

        assertEquals(List.of("Add", "Checkout", "Revert Modifications...", "Show Annotations", "Resolve Conflicts"),
                entries.notYet().stream().map(MenuItem::getText).toList());
        for (MenuItem entry : entries.all()) {
            if (!(entry instanceof SeparatorMenuItem)) {
                assertEquals(entry.getText(), entries.notYet().contains(entry), entry.isDisable());
            }
        }
    }

    @Test
    public void inTheMenuBarAnIconIsTheSmallDrawing() throws Exception {
        GitTeamMenuFactory.TeamMenu menu = JavaFxTestSupport.onFx(GitTeamMenuFactory.TeamMenu::new);
        try {
            GitMenuEntries entries = menu.entries();
            for (MenuItem command : entries.all().subList(0, 9)) {
                ImageView icon = (ImageView) command.getGraphic();
                // Not scaled there: the image is as large as it is drawn.
                assertEquals(command.getText(), 16, icon.getImage().getWidth(), 0);
                assertEquals(command.getText(), 16, icon.getImage().getHeight(), 0);
                assertEquals(0, icon.getFitWidth(), 0);
            }
            // No project is selected: the entries of a repository are not shown.
            assertFalse(entries.showHistory.isVisible());
            assertTrue(JavaFxTestSupport.onFx(menu::items).containsAll(entries.all()));
        } finally {
            JavaFxTestSupport.onFx(menu::dispose);
        }
    }

    @Test
    public void everyCommandHasItsDrawingAsSvgAndAtBothSizes() {
        for (String command : GitIcons.COMMANDS) {
            for (String form : List.of(".svg", ".png", "-16.png")) {
                assertNotNull(command + form, GitIcons.class.getResource("icons/" + command + form));
            }
        }
    }

    private static List<String> texts(Menu menu) {
        return menu.getItems().stream().map(MenuItem::getText).toList();
    }
}
