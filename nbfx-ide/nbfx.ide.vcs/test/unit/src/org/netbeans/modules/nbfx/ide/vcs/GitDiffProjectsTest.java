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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A diff and the project it is of: it says what it is of, for the project to close it with its
 * editors; saved, it says whether it was of a project, and is opened again with the session only
 * while a project of it is open - one of no project, as it was.
 */
public class GitDiffProjectsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private Path ui;
    private Path source;

    @Before
    public void createWorkingTree() throws Exception {
        root = temp.newFolder("repo").toPath().toRealPath();
        // Told from its .git entry, as the menus do: git is not run to find it.
        Files.createDirectories(root.resolve(".git"));
        ui = Files.createDirectories(root.resolve("ui"));
        source = Files.createDirectories(ui.resolve("src")).resolve("App.java");
        Files.writeString(source, "class App {}");
        MockServices.setServices(GitHistoryViewTest.Content.class, OpenProjectsStub.class);
        GitHistoryViewTest.Content.OPENED.clear();
        OpenProjectsStub.reset();
    }

    @After
    public void closeTabs() throws Exception {
        JavaFxTestSupport.onFx(() -> List.copyOf(GitHistoryViewTest.Content.OPENED).forEach(EditorDocument::dispose));
        GitHistoryViewTest.Content.OPENED.clear();
        OpenProjectsStub.reset();
        MockServices.setServices();
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void aDiffIsOfItsFileOrOnceThatIsGoneOfTheNearestFolderStillThere() {
        assertEquals(file(source), new GitDiff.Provider(root, "ui/src/App.java", true).subject());
        assertEquals(file(ui), new GitDiff.Provider(root, "ui/gone/Old.java", true).subject());
        assertEquals(file(root), new GitDiff.Provider(root, "", false).subject());
    }

    @Test
    public void aDiffOfAProjectIsSavedAsSuchAndOpenedAgainOnlyWhileAProjectOfItIsOpen() throws Exception {
        String plain = GitDiff.state(VcsCompareMode.HEAD_VS_WORKING_TREE, true, source);
        GitDiff.Provider provider = new GitDiff.Provider(root, "ui/src/App.java", true);

        // Of a project while an open one has what it is of: said so in what it is saved as.
        assertEquals(new SavedDocument("git-diff", plain), provider.savedState(provider.modes().get(0)));
        JavaFxTestSupport.onFx(() -> OpenProjectsStub.open(ui));
        assertEquals(new SavedDocument("git-diff", "project\n" + plain), provider.savedState(provider.modes().get(0)));

        // With its project open: opened again, saying what it is of, and saved as it was, for the
        // session to find its tab.
        assertTrue(JavaFxTestSupport.onFx(() -> GitDiff.restore("project\n" + plain)));
        assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
        EditorDocument restored = GitHistoryViewTest.Content.OPENED.get(0);
        assertEquals(file(source), restored.getLookup().lookup(FileObject.class));
        assertNull(restored.getFileObject());
        assertEquals(new SavedDocument("git-diff", "project\n" + plain),
                JavaFxTestSupport.onFx(restored::getSavedState));
        JavaFxTestSupport.onFx(restored::dispose);
        GitHistoryViewTest.Content.OPENED.clear();

        // Its project not open again - another of the repository is - it is not; one of no project is.
        Path core = Files.createDirectories(root.resolve("core"));
        JavaFxTestSupport.onFx(() -> {
            OpenProjectsStub.reset();
            OpenProjectsStub.open(core);
        });
        assertFalse(JavaFxTestSupport.onFx(() -> GitDiff.restore("project\n" + plain)));
        assertTrue(GitHistoryViewTest.Content.OPENED.isEmpty());
        assertTrue(JavaFxTestSupport.onFx(() -> GitDiff.restore(plain)));
        assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
    }

    private static FileObject file(Path path) {
        return FileUtil.toFileObject(FileUtil.normalizeFile(path.toFile()));
    }
}
