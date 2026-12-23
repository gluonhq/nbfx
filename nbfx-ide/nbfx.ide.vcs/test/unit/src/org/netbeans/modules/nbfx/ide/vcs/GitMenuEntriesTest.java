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

        JavaFxTestSupport.onFx(entries.diffToHead::fire);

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

        // Without what is not done yet, which comes back where NetBeans has it.
        assertEquals(java.util.Arrays.asList("Show Changes", "Diff", "Add", "Commit...", "Checkout", "Revert/Recover",
                "Show Annotations", "Show History",
                "Resolve Conflicts", "Ignore", "Patches", null,
                "Branch/Tag", "Remote", null, "Repository", null, "Shelve Changes"),
                entries.all().stream().map(item -> item instanceof SeparatorMenuItem ? null : item.getText()).toList());
        for (MenuItem command : entries.all().subList(0, 9)) {
            assertNotNull(command.getText() + " has an icon", command.getGraphic());
        }
        assertEquals(List.of("Diff To HEAD", "Diff To Tracked", "Diff To..."), texts(entries.diff));
        assertEquals(List.of("Revert Modifications...", "Checkout Files...", "Revert Commit...", "Reset..."),
                texts(entries.recover));
        assertEquals(List.of("Export Commit...", "Export Uncommitted Changes...", "Apply Patch..."), texts(entries.patches));
        assertEquals(List.of("Create Branch...", "Switch To Branch...", "Create Tag..."), texts(entries.branches));
        // Those that ask from where or to where first, each before the one that does not.
        assertEquals(List.of("Fetch...", "Fetch from All Remotes", "Pull...", "Pull from Upstream", "Push...",
                "Push to Upstream"), texts(entries.remote));
        assertEquals(List.of("Repository Browser", "Open Configuration"), texts(entries.repository));
        assertEquals(List.of("Stash Changes"), texts(entries.shelve));
    }

    @Test
    public void noEntryIsThereThatCannotBeChosenInAnyRepository() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));

        // What is not done yet is not in the menu: disabled, it has nowhere to say why.
        for (MenuItem entry : entries.all()) {
            assertFalse(entry.getText(), entry.isDisable());
            if (entry instanceof Menu menu) {
                menu.getItems().forEach(item -> assertFalse(item.getText(), item.isDisable()));
            }
        }
    }

    @Test
    public void anEntryThatNeedsWhatTheRepositoryHasNotIsDisabledAsInTheRepositoryBrowser() throws Exception {
        Path root = source.toPath().getParent().getParent().getParent();
        List<Path> read = new java.util.concurrent.CopyOnWriteArrayList<>();
        GitRepositoryInfo[] info = {GitToolBarTest.info(root, null, null, false)};
        GitRepositoryReads reads = new GitRepositoryReads(asked -> {
            read.add(asked);
            if (info[0] == null) {
                throw new java.io.IOException("not a git repository");
            }
            return info[0];
        });
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> new GitMenuEntries(false,
                new GitActions(reads, () -> root, () -> { }, List::of, () -> { }, () -> { })));
        List<MenuItem> ofARepository = List.of(entries.createBranch, entries.createTag, entries.fetch, entries.pull,
                entries.push);
        // Not read: all can be chosen, and say what is missing when they are.
        assertTrue(ofARepository.stream().noneMatch(MenuItem::isDisable));

        // The menu opens: on no branch, and with no remote.
        JavaFxTestSupport.onFx(entries::lookAtTheRepository);
        GitToolBarTest.await("read", () -> ofARepository.stream().allMatch(MenuItem::isDisable));
        // Nor is there a branch tracked to compare with, a remote to ask for, or a branch to pull into or to push.
        for (MenuItem entry : List.of(entries.diffToTracked, entries.fetchFrom, entries.pullFrom, entries.pushTo)) {
            assertTrue(entry.getText(), entry.isDisable());
        }
        assertFalse("there may be another branch", entries.switchBranch.isDisable());
        assertEquals("one read for all the entries", List.of(root), read);
        // As the Repository Browser has them, which is asked for the same repository.
        List<MenuItem> browser = new java.util.ArrayList<>();
        for (MenuItem item : JavaFxTestSupport.onFx(() -> new GitBrowserActions(() -> { }).items(info[0]))) {
            browser.add(item);
            if (item instanceof Menu menu) {
                browser.addAll(menu.getItems());
            }
        }
        for (MenuItem entry : ofARepository) {
            assertTrue(entry.getText(), browser.stream()
                    .filter(item -> entry.getText().equals(item.getText())).findFirst().orElseThrow().isDisable());
        }

        // A branch that tracks none, and a remote: what was last read shows until it is read again.
        info[0] = GitToolBarTest.info(root, "main", null, true);
        // Looked at as the menu opens, in the same step: the read is told on this thread, after it,
        // and may be told before another thread looks.
        JavaFxTestSupport.onFx(() -> {
            entries.lookAtTheRepository();
            assertTrue("as last read", entries.createBranch.isDisable());
        });
        GitToolBarTest.await("read again", () -> !entries.createBranch.isDisable());
        assertFalse(entries.createTag.isDisable());
        assertFalse(entries.fetch.isDisable());
        assertTrue(entries.pull.isDisable());
        assertTrue(entries.push.isDisable());
        // Where to and from where can be asked, with a remote and a branch checked out.
        assertFalse(entries.fetchFrom.isDisable());
        assertFalse(entries.pullFrom.isDisable());
        assertFalse(entries.pushTo.isDisable());
        assertTrue(entries.diffToTracked.isDisable());

        info[0] = GitToolBarTest.info(root, "main", "origin/main", true);
        JavaFxTestSupport.onFx(entries::lookAtTheRepository);
        GitToolBarTest.await("tracking", () -> !entries.pull.isDisable() && !entries.push.isDisable());

        // On no branch and with no remote; and then it cannot be read any more: nothing is known to be missing.
        info[0] = GitToolBarTest.info(root, null, null, false);
        JavaFxTestSupport.onFx(entries::lookAtTheRepository);
        GitToolBarTest.await("read", () -> ofARepository.stream().allMatch(MenuItem::isDisable));
        info[0] = null;
        JavaFxTestSupport.onFx(entries::lookAtTheRepository);
        GitToolBarTest.await("as in any repository", () -> ofARepository.stream().noneMatch(MenuItem::isDisable));
    }

    @Test
    public void theGitMenuOfAFileReadsItsRepositoryAsItOpensAndNotAsItIsBuilt() throws Exception {
        FileObject file = FileUtil.toFileObject(source);
        Menu git = JavaFxTestSupport.onFx(() -> (Menu) new GitMenuContributor().itemsFor(file).get(1));
        assertNotNull("looked at when it shows", git.getOnShowing());
    }

    @Test
    public void repositoryBrowserIsThereForAFileOfAProjectAndNotForOneOfNone() throws Exception {
        MockServices.setServices(Elements.class, OpenProjectsStub.class);
        OpenProjectsStub.reset();
        try {
            FileObject file = FileUtil.toFileObject(source);
            // Of no project: the browser has the repositories of the open projects, and no other.
            GitMenuEntries ofNone = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));
            assertFalse(ofNone.browser.isVisible());
            assertTrue("what is of the repository all the same", ofNone.repository.getItems().get(1).isVisible());

            JavaFxTestSupport.onFx(() -> OpenProjectsStub.open(source.toPath().getParent().getParent().getParent()));
            GitMenuEntries ofAProject = JavaFxTestSupport.onFx(() -> GitMenuContributor.entries(file));
            assertTrue(ofAProject.browser.isVisible());
        } finally {
            JavaFxTestSupport.onFx(OpenProjectsStub::reset);
        }
    }

    @Test
    public void aTeamMenuThatIsDisposedLooksAtNothingAgainAndFollowsNoMenu() throws Exception {
        MockServices.setServices(Elements.class, GitToolBarTest.Selected.class, OpenProjectsStub.class);
        OpenProjectsStub.reset();
        try {
            Path root = source.toPath().getParent().getParent().getParent();
            JavaFxTestSupport.onFx(() -> OpenProjectsStub.open(root));
            GitToolBarTest.Selected.CONTENT.set(List.of(FileUtil.toFileObject(source)), null);
            GitTeamMenuFactory.TeamMenu menu = JavaFxTestSupport.onFx(GitTeamMenuFactory.TeamMenu::new);
            GitMenuEntries entries = menu.entries();
            assertTrue("of a repository", entries.showHistory.isVisible());

            // A change of the selection queues a look for later, and the menu is disposed before.
            JavaFxTestSupport.onFx(() -> {
                GitToolBarTest.Selected.CONTENT.set(List.of(), null);
                menu.dispose();
            });
            JavaFxTestSupport.onFx(() -> { });
            assertTrue("not looked at again", entries.showHistory.isVisible());
            JavaFxTestSupport.onFx(menu::refresh);
            assertTrue(entries.showHistory.isVisible());

            // Nor is a menu its entries are put in later followed for when it opens.
            JavaFxTestSupport.onFx(() -> {
                Menu team = new Menu("Team");
                team.getItems().setAll(entries.all());
                javafx.event.Event.fireEvent(team, new javafx.event.Event(Menu.ON_SHOWING));
            });
            assertTrue(entries.showHistory.isVisible());
        } finally {
            GitToolBarTest.Selected.CONTENT.set(List.of(), null);
            JavaFxTestSupport.onFx(OpenProjectsStub::reset);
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
            assertIcons(entries.all());
            // No project is selected: the entries of a repository are not shown.
            assertFalse(entries.showHistory.isVisible());
            assertTrue(JavaFxTestSupport.onFx(menu::items).containsAll(entries.all()));
        } finally {
            JavaFxTestSupport.onFx(menu::dispose);
        }
    }

    /** Each command has one, and of the size it is drawn at, also in the menus in the menu. */
    private static void assertIcons(List<MenuItem> items) {
        for (MenuItem item : items) {
            if (item instanceof Menu menu) {
                assertIcons(menu.getItems());
            } else if (!(item instanceof javafx.scene.control.SeparatorMenuItem)) {
                ImageView icon = (ImageView) item.getGraphic();
                assertNotNull(item.getText(), icon);
                assertEquals(item.getText(), 16, icon.getImage().getWidth(), 0);
                assertEquals(item.getText(), 0, icon.getFitWidth(), 0);
            }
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
