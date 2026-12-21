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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.EditorService;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.platform.editor.EditorServiceImpl;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

/**
 * An edit made in the History of a tab, from end to end: with a repository of git, the editors
 * of the editor module, and the Source of the file beside its History as a tab has them. What is
 * typed in the diff of the History is typed in the Source, which shares what it holds with it:
 * the file is dirty in both, saved from either, and put back as the commit has it by Revert All,
 * once the user says so.
 */
public class GitHistoryEditTest {

    private static final String COMMITTED = "one\ntwo\nthree\n";

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private File onDisk;
    private java.util.prefs.Preferences preferences;

    /** The editors of the editor module, and those they made: the Source, and the one of the diff. */
    public static final class Editors implements EditorService {

        static final List<EditorDocument> MADE = new CopyOnWriteArrayList<>();
        private final EditorService real = new EditorServiceImpl();

        @Override
        public EditorDocument createDocument(FileObject file) {
            EditorDocument document = real.createDocument(file);
            MADE.add(document);
            return document;
        }

        @Override
        public EditorDocument createPreviewDocument(FileObject file) {
            return real.createPreviewDocument(file);
        }
    }

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        root = temp.newFolder("repo").toPath().toRealPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        // The test must not depend on the machine's configuration.
        GitRefsTest.git(root, "config", "user.name", "nbfx test");
        GitRefsTest.git(root, "config", "user.email", "test@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        GitRefsTest.git(root, "config", "core.autocrlf", "false");
        onDisk = Files.createDirectories(root.resolve("src")).resolve("App.txt").toFile();
        Files.writeString(onDisk.toPath(), COMMITTED, StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", ".");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "first");
        MockServices.setServices(Editors.class);
        Editors.MADE.clear();
        preferences = java.util.prefs.Preferences.userRoot().node("nbfx-test-history-edit-" + System.nanoTime());
        GitHistorySettings.keepIn(preferences);
    }

    @After
    public void cleanUp() throws Exception {
        JavaFxTestSupport.onFx(() -> List.copyOf(Editors.MADE).forEach(EditorDocument::dispose));
        Editors.MADE.clear();
        JavaFxTestSupport.hideWindows();
        JavaFxTestSupport.onFx(() -> { });
        MockServices.setServices();
        GitHistorySettings.keepIn(null);
        if (preferences != null) {
            preferences.removeNode();
        }
    }

    @Test
    public void whatIsTypedInTheHistoryIsTypedInTheSourceSavedWithTheTabAndPutBackByRevertAll() throws Exception {
        FileObject file = FileUtil.toFileObject(onDisk);
        assertNotNull(file);
        OpenSources open = Lookup.getDefault().lookup(OpenSources.class);
        assertNotNull("the editors of the editor module", open);

        // The tab of the file: its Source, and its History beside it.
        EditorDocument source = JavaFxTestSupport.onFx(
                () -> Lookup.getDefault().lookup(EditorService.class).createDocument(file));
        GitHistoryElement element = JavaFxTestSupport.onFx(() -> new GitHistoryElement(Lookups.fixed(file)));
        JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new VBox(source.getNode(), element.getNode()), 900, 700));
            stage.show();
            element.componentOpened();
            element.componentShowing();
        });
        GitHistoryPane pane = JavaFxTestSupport.onFx(element::pane);
        assertNotNull("the file is in a working tree", pane);

        // Its one commit, selected, with the file as it is now beside it: in an editor of the
        // file, made for the diff.
        until(() -> pane.table().selected() instanceof HistoryRows.CommitRow && editorOfTheDiff(source) != null
                && pane.diffNote() == null);
        EditorDocument inTheDiff = JavaFxTestSupport.onFx(() -> editorOfTheDiff(source));
        JavaFxTestSupport.onFx(() -> {
            assertNotSame(source, inTheDiff);
            assertTrue("the two hold the same text", source.sharesContentWith(inTheDiff));
            assertTrue(inTheDiff.editableProperty().get());
            assertFalse(source.isModified());
            assertTrue("nothing differs, and nothing to put back", pane.revertAllButton().isDisabled());
        });

        // Typed in the diff: seen in the Source, and the file is dirty in both.
        long before = JavaFxTestSupport.onFx(() -> source.textVersionProperty().getValue().longValue());
        JavaFxTestSupport.onFx(() -> assertTrue(inTheDiff.replaceRange(4, 7, "TWO")));
        JavaFxTestSupport.onFx(() -> {
            assertEquals("one\nTWO\nthree\n", open.textOf(file));
            assertTrue("the Source was told of the edit",
                    source.textVersionProperty().getValue().longValue() != before);
            assertTrue("the tab is dirty", source.isModified());
            assertTrue(inTheDiff.isModified());
            assertTrue("among the files not saved: what Git asks about", open.modifiedFiles().contains(file));
            assertEquals(COMMITTED, read());
        });
        // Compared again as it is typed: there is something to put back now.
        until(() -> !pane.revertAllButton().isDisabled());

        // Undone in the Source, it is undone in the diff; and done again.
        JavaFxTestSupport.onFx(() -> {
            assertTrue(source.canUndoProperty().get());
            source.undo();
            assertEquals(COMMITTED, open.textOf(file));
            source.redo();
            assertEquals("one\nTWO\nthree\n", open.textOf(file));
        });

        // Saved, as the tab is: from its Source. Written, and dirty in neither.
        JavaFxTestSupport.onFx(() -> save(source));
        JavaFxTestSupport.onFx(() -> {
            assertEquals("one\nTWO\nthree\n", read());
            assertFalse(source.isModified());
            assertFalse(inTheDiff.isModified());
            assertFalse(open.modifiedFiles().contains(file));
        });
        // Saved or not, the file differs from the commit still.
        until(() -> !pane.revertAllButton().isDisabled());

        // Revert All asks first. Answered no, nothing is done.
        List<String> asked = new CopyOnWriteArrayList<>();
        JavaFxTestSupport.onFx(() -> {
            answerTheQuestion(ButtonType.CANCEL, asked);
            pane.revertAllButton().fire();
        });
        JavaFxTestSupport.onFx(() -> {
            assertEquals(1, asked.size());
            assertTrue(asked.get(0), asked.get(0).contains("App.txt"));
            assertEquals("one\nTWO\nthree\n", open.textOf(file));
            assertFalse(source.isModified());
        });

        // Answered yes, the file is as the commit has it: an edit as any other, in the Source
        // too, not saved until the tab is.
        JavaFxTestSupport.onFx(() -> {
            answerTheQuestion(ButtonType.OK, asked);
            pane.revertAllButton().fire();
        });
        JavaFxTestSupport.onFx(() -> {
            assertEquals(2, asked.size());
            assertEquals(COMMITTED, open.textOf(file));
            assertTrue("the tab is dirty again", source.isModified());
            assertEquals("not written yet", "one\nTWO\nthree\n", read());
        });
        until(() -> pane.revertAllButton().isDisabled());
        JavaFxTestSupport.onFx(() -> save(inTheDiff));
        JavaFxTestSupport.onFx(() -> {
            assertEquals(COMMITTED, read());
            assertFalse(source.isModified());
            element.componentClosed();
        });
    }

    /** The editor of the file that is not its Source: the one the diff of the History made. */
    private static EditorDocument editorOfTheDiff(EditorDocument source) {
        return Editors.MADE.stream()
                .filter(made -> made != source && source.getFileObject().equals(made.getFileObject()))
                .reduce((first, last) -> last).orElse(null);
    }

    /**
     * Answers the question of Revert All that is asked next as the user would, with
     * {@code button}, and keeps what was asked: it is asked in a loop of its own, in which this
     * runs, again until it is there. One that is not asked is missed by who reads {@code asked}.
     */
    private static void answerTheQuestion(ButtonType button, List<String> asked) {
        long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        Platform.runLater(new Runnable() {
            @Override
            public void run() {
                for (Window window : List.copyOf(Window.getWindows())) {
                    if (window.isShowing() && window.getScene() != null
                            && window.getScene().getRoot() instanceof DialogPane dialog
                            && dialog.getContentText() != null && dialog.getContentText().contains("App.txt")
                            && dialog.lookupButton(button) instanceof javafx.scene.control.Button answer) {
                        asked.add(dialog.getContentText());
                        answer.fire();
                        return;
                    }
                }
                if (System.nanoTime() < until) {
                    Platform.runLater(this);
                }
            }
        });
    }

    private static void save(EditorDocument document) {
        try {
            document.save();
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private String read() {
        try {
            return Files.readString(onDisk.toPath(), StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static void until(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 200; i++) {
            if (JavaFxTestSupport.onFx(condition::getAsBoolean)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("timed out");
    }
}
