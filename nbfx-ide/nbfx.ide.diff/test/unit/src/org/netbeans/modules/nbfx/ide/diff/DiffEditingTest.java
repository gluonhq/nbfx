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
package org.netbeans.modules.nbfx.ide.diff;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javafx.scene.layout.Region;
import org.netbeans.junit.MockServices;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.EditorService;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.filesystems.LocalFileSystem;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verifies, with the editors of the editor module on the headless JavaFX toolkit, that the right
 * side of a diff is edited when it is a file on disk: that the texts are compared again as it is
 * changed, that a block and all of them are reverted as edits that are saved with the tab, and
 * that a diff of several files keeps the edits of a file left without saving.
 */
public class DiffEditingTest {

    private static final DiffMode ALL = new DiffMode("all", "Everything", Region::new);

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    /** With the editors of the editor module, and no stand-in another test left in their place. */
    @Before
    public void realEditors() {
        MockServices.setServices();
        // The user says yes to what is asked, and what was asked is kept.
        ASKED.clear();
        answer = true;
        DiffPane.confirmation = text -> {
            ASKED.add(text);
            return answer;
        };
    }

    @After
    public void askTheUserAgain() {
        DiffPane.confirmation = WAS_ASKED;
    }

    private static final java.util.function.Predicate<String> WAS_ASKED = DiffPane.confirmation;
    private static final List<String> ASKED = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile boolean answer = true;

    @Test
    public void aFileOnDiskIsEditedAndComparedAgainAsItChanges() throws Exception {
        File file = onDisk("App.txt", "a\nb\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> "No differences".equals(pane.summary()));

        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.isEditable());
            assertTrue(pane.editor().editableProperty().get());
            assertTrue(pane.revertAllButton().isDisable());
            assertTrue(pane.editor().replaceRange(2, 3, "x"));
        });
        until(() -> pane.differences().size() == 1);

        JavaFxTestSupport.onFx(() -> {
            assertEquals("1 difference", pane.summary());
            assertTrue(pane.editor().isModified());
            assertFalse(pane.revertAllButton().isDisable());
            assertEquals(1, pane.revertButtons().size());
            // Not saved: the file is as it was.
            assertEquals("a\nb\nc\n", read(file));
            pane.dispose();
        });
    }

    @Test
    public void aTextInMemoryIsNotEdited() throws Exception {
        // A text that is only shown; and a file on disk whose source does not say it is edited.
        File file = onDisk("Shown.txt", "b\n");
        for (DiffSource right : List.of(DiffSource.of("Index", "App.txt", "b\n"),
                DiffSource.of("Working Tree", "Shown.txt", "b\n"))) {
            DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "App.txt", "a\n"), right));
            until(() -> pane.differences().size() == 1);
            assertNotEdited(pane);
        }
        assertEquals("b\n", read(file));
    }

    private static void assertNotEdited(DiffPane pane) throws Exception {

        JavaFxTestSupport.onFx(() -> {
            assertFalse(pane.isEditable());
            assertNull(pane.editor());
            assertTrue(pane.revertAllButton().isDisable());
            assertTrue(pane.revertButtons().stream().noneMatch(javafx.scene.Node::isVisible));
            pane.revert(0);
            pane.revertAll();
            assertEquals(1, pane.differences().size());
            pane.dispose();
        });
    }

    @Test
    public void aBlockIsRevertedAsAnEditThatSavingWrites() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\nd\nnew\n");
        DiffPane pane = pane("a\nb\nc\nd\n", file);
        until(() -> pane.differences().size() == 2);

        JavaFxTestSupport.onFx(() -> pane.revertButtons().get(1).fire());
        until(() -> pane.differences().size() == 1);
        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.editor().isModified());
            assertEquals("a\nx\nc\nd\n", read(file).replace("new\n", ""));
            DiffDocument document = new DiffDocument("key", "App.txt [ Diff ]", pane);
            assertTrue(document.isModified());
            assertTrue(document.canUndoProperty().get());
            assertTrue(document.editableProperty().get());
            save(document);
            assertFalse(document.isModified());
            assertEquals("a\nx\nc\nd\n", read(file));
        });

        JavaFxTestSupport.onFx(() -> pane.revertAllButton().fire());
        until(() -> pane.differences().isEmpty());
        JavaFxTestSupport.onFx(() -> {
            save(pane);
            assertEquals("a\nb\nc\nd\n", read(file));
            pane.dispose();
        });
    }

    @Test
    public void theEditsOfAFileLeftAreKeptUntilSaved() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return List.of(ALL);
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                asked.incrementAndGet();
                return List.of(entry(first, "old a\n"), entry(second, "old b\n"));
            }
        };
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && browser.pane().differences().size() == 1);
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "Diff", browser));

        JavaFxTestSupport.onFx(() -> {
            assertFalse(document.isModified());
            assertFalse(browser.revertAllButton().isDisable());
            browser.revertAllButton().fire();
            assertTrue(document.isModified());
            browser.select(1);
        });
        until(() -> browser.pane() != null && !browser.isBusy()
                && "Second.txt".equals(browser.selected().name()) && browser.pane().differences().size() == 1);

        JavaFxTestSupport.onFx(() -> {
            // The first file is not shown, its edits are not lost - and the table says whose they are.
            assertEquals(1, browser.unsaved().size());
            assertEquals(java.util.Set.of("First.txt"), browser.unsavedLocations());
            assertTrue(document.isModified());
            assertEquals("a\n", read(first));
            EditorDocument shown = browser.pane().editor();
            assertNotNull(shown);
            assertFalse(shown.isModified());

            save(document);
            assertEquals("old a\n", read(first));
            assertEquals("b\n", read(second));
            assertFalse(document.isModified());
            assertTrue(browser.unsaved().isEmpty());
            assertTrue(browser.unsavedLocations().isEmpty());
        });
        // Saved: the files are listed again - they may be changed otherwise now - and the diff
        // shown stays, as its texts are the same.
        DiffPane shown = JavaFxTestSupport.onFx(browser::pane);
        until(() -> asked.get() == 2 && !browser.isBusy());
        JavaFxTestSupport.onFx(() -> {
            assertSame(shown, browser.pane());
            assertEquals("Second.txt", browser.selected().name());
            browser.dispose();
        });
    }

    private static final DiffMode INDEX = new DiffMode("index", "Index", Region::new);

    /**
     * Files compared with the last commit as they are on disk, where they are edited, or as they
     * were staged, where they are only shown. Each file is the same one every time it is read.
     */
    private final class TwoWays implements DiffProvider {
        private final Map<File, FileObject> files = new HashMap<>();
        private final List<File> listed;
        final java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();

        TwoWays(File... listed) {
            this.listed = List.of(listed);
            this.listed.forEach(file -> files.put(file, onDisk(file)));
        }

        FileObject file(File file) {
            return files.get(file);
        }

        @Override
        public List<DiffMode> modes() {
            return List.of(ALL, INDEX);
        }

        @Override
        public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
            asked.incrementAndGet();
            return listed.stream().map(file -> new DiffEntry(file.getName(), file.getName(), "Modified",
                    DiffEntry.Kind.MODIFIED, null, stop -> new DiffPair(
                            DiffSource.of("HEAD", file.getName(), "old " + read(file)),
                            mode.equals(INDEX) ? DiffSource.of("Index", file.getName(), read(file))
                                    : DiffSource.editable("Working Tree", files.get(file), read(file))))).toList();
        }
    }

    @Test
    public void theEditsOfASideThatGivesWayToOneOnlyShownAreKeptAndAreThereWhenItIsBack() throws Exception {
        File file = onDisk("First.txt", "a\n");
        TwoWays provider = new TwoWays(file);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && !browser.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "Diff", browser));
        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.pane().editor().replaceRange(0, 1, "typed"));
            assertTrue(document.isModified());
            // The same file, as it was staged: shown in place, in a text that is not edited.
            browser.show(INDEX);
        });
        until(() -> !browser.isBusy() && browser.pane() != null && browser.pane().editor() == null);
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> {
            // No other editor of the file is open: the one that was edited is kept, with its edits.
            assertEquals(1, browser.unsaved().size());
            assertTrue(browser.unsaved().get(0).isModified());
            assertTrue(document.isModified());
            assertEquals("a\n", read(file));
            // Said of its file in the table still, by the editor kept.
            assertEquals(java.util.Set.of("First.txt"), browser.unsavedLocations());
            assertEquals(java.util.Set.of("First.txt"), browser.editorLocations());
            // It gave way, and was not saved: the files are not listed again for it - once when
            // the diff was opened, once for the way to compare.
            assertFalse(browser.isBusy());
            assertEquals(2, provider.asked.get());
            browser.show(ALL);
        });
        until(() -> !browser.isBusy() && browser.pane() != null && browser.pane().editor() != null);
        JavaFxTestSupport.onFx(() -> {
            // Back, in an editor of the same text: what was typed is there, held once.
            assertTrue(browser.pane().editor().isModified());
            assertTrue(browser.unsaved().isEmpty());
            assertTrue(document.isModified());
            save(document);
            assertEquals("typed\n", read(file));
            assertFalse(document.isModified());
            browser.dispose();
        });
    }

    /** One file listed, that is another text on disk in each way to compare, edited in both. */
    private final class TwoTexts implements DiffProvider {
        private final Map<DiffMode, File> texts;

        TwoTexts(File all, File index) {
            texts = Map.of(ALL, all, INDEX, index);
        }

        @Override
        public List<DiffMode> modes() {
            return List.of(ALL, INDEX);
        }

        @Override
        public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
            File text = texts.get(mode);
            FileObject file = onDisk(text);
            return List.of(new DiffEntry("File.txt", "File.txt", "Modified", DiffEntry.Kind.MODIFIED, null,
                    stop -> new DiffPair(DiffSource.of("HEAD", "File.txt", "old " + read(text)),
                            DiffSource.editable("Working Tree", file, read(text)))));
        }
    }

    @Test
    public void theEditsOfTheTextShownAreStillToldOfOnceThoseOfAnotherTextOfItsFileAreSaved() throws Exception {
        File all = onDisk("First.txt", "a\n");
        File index = onDisk("Second.txt", "b\n");
        TwoTexts provider = new TwoTexts(all, index);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && browser.pane().editor() != null);
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "Diff", browser));
        EditorDocument first = JavaFxTestSupport.onFx(() -> {
            EditorDocument edited = browser.pane().editor();
            assertTrue(edited.replaceRange(0, 1, "typed"));
            // The same file of the list, in another text: the one edited is kept with its edits.
            browser.show(INDEX);
            return edited;
        });
        until(() -> !browser.isBusy() && browser.pane() != null && browser.pane().editor() != null
                && browser.pane().editor() != first);
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> {
            assertEquals(List.of(first), browser.unsaved());
            assertTrue(browser.pane().editor().replaceRange(0, 1, "other"));
            assertEquals(java.util.Set.of("File.txt"), browser.unsavedLocations());
            // The one kept is saved, and let go of: the one shown has edits of its own still.
            save(first);
            assertEquals("typed\n", read(all));
            assertTrue(browser.unsaved().isEmpty());
            assertEquals(java.util.Set.of("File.txt"), browser.editorLocations());
            assertEquals(java.util.Set.of("File.txt"), browser.unsavedLocations());
            assertTrue(document.isModified());
        });
        // Listed again for what was saved: the text shown keeps what was typed in it.
        until(() -> !browser.isBusy() && browser.pane() != null && browser.pane().editor() != null);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(java.util.Set.of("File.txt"), browser.unsavedLocations());
            assertTrue(document.isModified());
            save(document);
            assertEquals("other\n", read(index));
            assertFalse(document.isModified());
            assertTrue(browser.unsavedLocations().isEmpty());
            browser.dispose();
        });
    }

    @Test
    public void noEditorIsHeldOnToOfASideThatGaveWayWithoutEdits() throws Exception {
        File file = onDisk("First.txt", "a\n");
        TwoWays provider = new TwoWays(file);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && browser.pane().editor() != null);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(java.util.Set.of("First.txt"), browser.editorLocations());
            browser.show(INDEX);
        });
        until(() -> !browser.isBusy() && browser.pane() != null && browser.pane().editor() == null);
        JavaFxTestSupport.onFx(() -> {
            // The same diff, of a side that is only shown: the editor it had is gone from here too.
            assertTrue(browser.editorLocations().isEmpty());
            assertTrue(browser.unsaved().isEmpty());
            browser.dispose();
        });
    }

    @Test
    public void closingADiffLosesNothingOnlyWhileEveryFileEditedInItIsOpenElsewhere() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        TwoWays provider = new TwoWays(first, second);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && !browser.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "Diff", browser));
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        EditorDocument ofFirst = JavaFxTestSupport.onFx(() -> editors.createDocument(provider.file(first)));
        EditorDocument ofSecond = JavaFxTestSupport.onFx(() -> editors.createDocument(provider.file(second)));
        JavaFxTestSupport.onFx(() -> {
            // Edited, and shown: an editor of that file keeps what this tab would lose.
            assertTrue(browser.pane().editor().replaceRange(0, 1, "typed"));
            assertTrue(document.sharesContentWith(ofFirst));
            assertFalse(document.sharesContentWith(ofSecond));
            browser.select(1);
        });
        until(() -> browser.pane() != null && !browser.isBusy() && "Second.txt".equals(browser.selected().name())
                && browser.pane().editor() != null);
        JavaFxTestSupport.onFx(() -> {
            // The file edited is not the one shown now: an editor of the one shown keeps nothing
            // of it, and the one of the file edited still does.
            assertEquals(1, browser.unsaved().size());
            assertFalse(document.sharesContentWith(ofSecond));
            assertTrue(document.sharesContentWith(ofFirst));
            // Both edited: no one editor keeps the two.
            assertTrue(browser.pane().editor().replaceRange(0, 1, "more"));
            assertFalse(document.sharesContentWith(ofSecond));
            assertFalse(document.sharesContentWith(ofFirst));
            assertFalse(document.sharesContentWith(null));
            assertTrue(document.sharesContentWith(document));
            browser.dispose();
            ofFirst.dispose();
            ofSecond.dispose();
        });
        assertEquals("a\n", read(first));
        assertEquals("b\n", read(second));
    }

    @Test
    public void whatChangedWhileTheUserWasAskedIsNotReverted() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        // While the question is open the text is edited and compared again: only then is it answered.
        DiffPane.confirmation = text -> {
            ASKED.add(text);
            assertTrue(pane.editor().replaceRange(0, 1, "typed meanwhile"));
            Object loop = new Object();
            javafx.animation.Timeline poll = new javafx.animation.Timeline();
            int[] ticks = {0};
            poll.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(50), event -> {
                if (!pane.revertAllButton().isDisable() || ++ticks[0] > 100) {
                    poll.stop();
                    javafx.application.Platform.exitNestedEventLoop(loop, null);
                }
            }));
            poll.setCycleCount(javafx.animation.Animation.INDEFINITE);
            poll.play();
            javafx.application.Platform.enterNestedEventLoop(loop);
            return true;
        };
        JavaFxTestSupport.onFx(() -> pane.revertAllButton().fire());
        assertEquals(1, ASKED.size());
        JavaFxTestSupport.onFx(() -> {
            // Compared again, and it could be reverted: but that is not what was asked about.
            assertFalse(pane.revertAllButton().isDisable());
            assertEquals(1, pane.differences().size());
            assertTrue(pane.unified(), pane.unified().contains("+typed meanwhile"));
            pane.dispose();
        });
    }

    /** Knows of no file open in an editor, as when the text of an editor cannot be told. */
    public static final class NoOpenSources implements OpenSources {
        @Override
        public java.util.Set<FileObject> modifiedFiles() {
            return java.util.Set.of();
        }

        @Override
        public String textOf(FileObject file) {
            return null;
        }
    }

    @Test
    public void aDiffShownAloneKeepsTheEditsOfASideThatGivesWay() throws Exception {
        File file = onDisk("App.txt", "a\n");
        FileObject onDisk = onDisk(file);
        DiffSource head = DiffSource.of("HEAD", "App.txt", "old a\n");
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(head, DiffSource.editable("Working Tree", onDisk, "a\n")));
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));
        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.editor().replaceRange(0, 1, "typed"));
            // Asked for again, as it was staged: a text only shown, and no other editor of the file.
            pane.setSources(head, DiffSource.of("Index", "App.txt", "a\n"));
            assertNull(pane.editor());
            assertEquals(1, pane.held().size());
            assertTrue(pane.held().get(0).isModified());
            assertTrue(document.isModified());
            // Saving the tab writes them: it takes edits, and who closes it is offered to save.
            assertTrue(document.editableProperty().get());
            assertFalse(document.sharesContentWith(null));
            // And again as it is on disk: edited where it was, in an editor of the same text.
            pane.setSources(head, DiffSource.editable("Working Tree", onDisk, "a\n"));
            assertTrue(pane.held().isEmpty());
            assertTrue(pane.editor().isModified());
            pane.setSources(head, DiffSource.of("Index", "App.txt", "a\n"));
            assertEquals(1, pane.held().size());
            // Saved from the tab though it is not shown.
            save(document);
            assertEquals("typed\n", read(file));
            assertTrue(pane.held().isEmpty());
            assertFalse(document.isModified());
            // Nothing more to save, and the side shown is not edited.
            assertFalse(document.editableProperty().get());
            document.dispose();
        });
    }

    @Test
    public void anEditorKeptForItsEditsIsLetGoOfOnceTheyAreSavedElsewhere() throws Exception {
        File file = onDisk("App.txt", "a\n");
        FileObject onDisk = onDisk(file);
        DiffSource head = DiffSource.of("HEAD", "App.txt", "old a\n");
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(head, DiffSource.editable("Working Tree", onDisk, "a\n")));
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        EditorDocument outside = JavaFxTestSupport.onFx(() -> editors.createDocument(onDisk));
        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.editor().replaceRange(0, 1, "typed"));
            pane.setSources(head, DiffSource.of("Index", "App.txt", "a\n"));
            assertEquals(1, pane.held().size());
            assertTrue(document.isModified());
            // Saved in the editor of the file: the diff has nothing more to keep, or to save.
            save(outside);
            assertEquals("typed\n", read(file));
            assertTrue(pane.held().isEmpty());
            assertFalse(document.isModified());
            assertFalse(document.editableProperty().get());
            // What is typed there afterwards is that editor's, not the diff's.
            assertTrue(outside.replaceRange(0, 5, "later"));
            assertTrue(outside.isModified());
            assertFalse(document.isModified());
            save(document);
            assertEquals("typed\n", read(file));
            document.dispose();
            outside.dispose();
        });
    }

    /** Lists the files that are not as they were committed, as a provider that reads the disk does. */
    private final class Changed implements DiffProvider {
        private final Map<File, FileObject> files = new HashMap<>();
        private final List<File> all;
        final java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        /** While set, the texts of a file are not read. */
        volatile java.util.concurrent.CountDownLatch held;

        Changed(File... all) {
            this.all = List.of(all);
            this.all.forEach(file -> files.put(file, onDisk(file)));
        }

        @Override
        public List<DiffMode> modes() {
            return List.of(ALL);
        }

        @Override
        public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
            asked.incrementAndGet();
            return all.stream().filter(file -> !read(file).startsWith("old ")).map(file -> new DiffEntry(
                    file.getName(), file.getName(), "Modified", DiffEntry.Kind.MODIFIED, null, stop -> {
                        java.util.concurrent.CountDownLatch wait = held;
                        try {
                            if (wait != null && !wait.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                                throw new IllegalStateException("never let go");
                            }
                        } catch (InterruptedException ex) {
                            throw new IllegalStateException(ex);
                        }
                        return new DiffPair(DiffSource.of("HEAD", file.getName(), "old " + read(file)),
                                DiffSource.editable("Working Tree", files.get(file), read(file)));
                    })).toList();
        }
    }

    @Test
    public void aFileSavedWhileNoDiffIsShownIsListedAgainAllTheSame() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        Changed provider = new Changed(first, second);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && !browser.revertAllButton().isDisable());
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        EditorDocument ofFirst = JavaFxTestSupport.onFx(() -> editors.createDocument(provider.files.get(first)));
        provider.held = new java.util.concurrent.CountDownLatch(1);
        int asked = provider.asked.get();
        try {
            JavaFxTestSupport.onFx(() -> {
                browser.revertAllButton().fire();
                // The second file is on its way, and not read yet: no diff is shown.
                browser.select(1);
                assertNull(browser.pane());
                assertEquals(1, browser.unsaved().size());
                save(ofFirst);
                assertTrue(browser.unsaved().isEmpty());
            });
        } finally {
            provider.held.countDown();
        }
        until(() -> provider.asked.get() > asked && !browser.isBusy() && browser.pane() != null);
        JavaFxTestSupport.onFx(() -> {
            // Listed again: the file saved is as it was committed, and gone from the table.
            assertEquals(List.of("Second.txt"), browser.entries().stream().map(DiffEntry::name).toList());
            assertEquals("Second.txt", browser.selected().name());
            browser.dispose();
            ofFirst.dispose();
        });
    }

    @Test
    public void aFileSavedWhileAnotherKeepsItsEditsIsListedAgainAndGoneWhenItIsAsCommitted() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        Changed provider = new Changed(first, second);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && !browser.revertAllButton().isDisable());
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        EditorDocument ofFirst = JavaFxTestSupport.onFx(() -> editors.createDocument(provider.files.get(first)));
        JavaFxTestSupport.onFx(() -> {
            // All of the first file put back as it was committed, and left without saving.
            browser.revertAllButton().fire();
            browser.select(1);
        });
        until(() -> browser.pane() != null && !browser.isBusy() && "Second.txt".equals(browser.selected().name())
                && browser.pane().editor() != null);
        DiffPane shown = JavaFxTestSupport.onFx(browser::pane);
        int asked = provider.asked.get();
        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.pane().editor().replaceRange(0, 1, "typed"));
            assertEquals(java.util.Set.of("First.txt", "Second.txt"), browser.unsavedLocations());
            // The first one saved, in the editor of the file: the second still has its edits.
            save(ofFirst);
            assertEquals("old a\n", read(first));
            assertTrue(browser.modifiedProperty().getValue());
            assertEquals(java.util.Set.of("Second.txt"), browser.unsavedLocations());
        });
        // Listed again all the same, once: the file saved is as it was committed, and is gone.
        until(() -> provider.asked.get() > asked && !browser.isBusy());
        JavaFxTestSupport.onFx(() -> {
            assertEquals(asked + 1, provider.asked.get());
            assertEquals(List.of("Second.txt"), browser.entries().stream().map(DiffEntry::name).toList());
            // The one shown stays, with its editor and what was typed in it.
            assertSame(shown, browser.pane());
            assertTrue(browser.pane().editor().isModified());
            assertTrue(browser.modifiedProperty().getValue());
            assertEquals(java.util.Set.of("Second.txt"), browser.editorLocations());
            browser.dispose();
            ofFirst.dispose();
        });
    }

    @Test
    public void noEditorIsHeldOnToOfAFileLeftWithoutEdits() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        File third = onDisk("Third.txt", "c\n");
        TwoWays provider = new TwoWays(first, second, third);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        for (int i = 0; i < 3; i++) {
            int index = i;
            until(() -> browser.pane() != null && !browser.isBusy() && browser.selected() == browser.entries().get(index)
                    && browser.pane().editor() != null);
            JavaFxTestSupport.onFx(() -> {
                // Of the file shown, and of no file left as it was: the first is gone from here.
                assertEquals(index < 2 ? java.util.Set.of(browser.selected().location())
                        : java.util.Set.of("Second.txt", "Third.txt"), browser.editorLocations());
                if (index == 1) {
                    assertTrue(browser.pane().editor().replaceRange(0, 1, "typed"));
                }
                if (index < 2) {
                    browser.select(index + 1);
                }
            });
        }
        JavaFxTestSupport.onFx(() -> {
            // And of the one left with edits, for as long as it has them.
            assertEquals(java.util.Set.of("Second.txt", "Third.txt"), browser.editorLocations());
            save((DiffContent) browser);
            assertEquals(java.util.Set.of("Third.txt"), browser.editorLocations());
            browser.dispose();
        });
    }

    @Test
    public void aDiffShownAgainIsAtTheBlockItWasLeftAtThoughAnotherCameBeforeIt() throws Exception {
        File first = onDisk("First.txt", "a\nb\nc\nd\ne\n");
        File second = onDisk("Second.txt", "b\n");
        String[] committed = {"A\nb\nc\nd\nE\n"};
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return List.of(ALL);
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                return List.of(entry(first, committed[0]), entry(second, "old b\n"));
            }
        };
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && browser.pane().differences().size() == 2);
        JavaFxTestSupport.onFx(() -> {
            browser.pane().select(1);
            browser.select(1);
        });
        until(() -> browser.pane() != null && !browser.isBusy() && "Second.txt".equals(browser.selected().name())
                && browser.pane().differences().size() == 1);
        JavaFxTestSupport.onFx(() -> {
            // Committed otherwise meanwhile: a block more, above the one the view was at.
            committed[0] = "A\nb\nC\nd\nE\n";
            browser.refresh();
        });
        until(() -> !browser.isBusy());
        JavaFxTestSupport.onFx(() -> browser.select(0));
        until(() -> browser.pane() != null && !browser.isBusy() && "First.txt".equals(browser.selected().name())
                && browser.pane().differences().size() == 3);
        JavaFxTestSupport.onFx(() -> {
            // The same block, the third by now: found by its line, not by its number.
            assertEquals(2, browser.pane().current());
            browser.dispose();
        });
    }

    @Test
    public void aDiffShownAgainIsAtTheBlockItWasLeftAt() throws Exception {
        File first = onDisk("First.txt", "a\nb\nc\nd\ne\n");
        File second = onDisk("Second.txt", "b\n");
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return List.of(ALL);
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                return List.of(entry(first, "A\nb\nc\nd\nE\n"), entry(second, "old b\n"));
            }
        };
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        until(() -> browser.pane() != null && !browser.isBusy() && browser.pane().differences().size() == 2);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(0, browser.pane().current());
            browser.pane().select(1);
            browser.select(1);
        });
        until(() -> browser.pane() != null && !browser.isBusy() && "Second.txt".equals(browser.selected().name())
                && browser.pane().differences().size() == 1);
        JavaFxTestSupport.onFx(() -> browser.select(0));
        until(() -> browser.pane() != null && !browser.isBusy() && "First.txt".equals(browser.selected().name())
                && browser.pane().differences().size() == 2);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(1, browser.pane().current());
            browser.dispose();
        });
    }

    @Test
    public void noBlockIsRevertedFromTheMomentWhatTheEditorHoldsCannotBeToldAnyMore() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        MockServices.setServices(NoOpenSources.class);
        JavaFxTestSupport.onFx(() -> {
            pane.refresh();
            // At once, not when the comparison is back.
            assertTrue(pane.revertAllButton().isDisable());
            pane.revertAll();
            assertTrue(ASKED.isEmpty());
            pane.dispose();
        });
    }

    @Test
    public void noBlockIsRevertedWhenWhatTheEditorHoldsCannotBeTold() throws Exception {
        MockServices.setServices(NoOpenSources.class);
        File file = onDisk("App.txt", "a\nx\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> pane.differences().size() == 1);
        JavaFxTestSupport.onFx(() -> {
            // The file as it was read is compared, and shown: its blocks are not known to be
            // where the editor has them, and none is put back.
            assertTrue(pane.isEditable());
            assertTrue(pane.revertAllButton().isDisable());
            assertTrue(pane.revertButtons().stream().allMatch(javafx.scene.Node::isDisable));
            pane.revert(0);
            pane.revertAll();
            assertFalse(pane.editor().isModified());
            assertTrue(ASKED.isEmpty());
            pane.dispose();
        });
    }

    @Test
    public void aFileThatIsAllNewIsNotRevertedToAnEmptyOne() throws Exception {
        File file = onDisk("New.txt", "a\nb\n");
        FileObject onDisk = onDisk(file);
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.missing("HEAD", "New.txt"),
                DiffSource.editable("Working Tree", onDisk, "a\nb\n")));
        until(() -> pane.differences().size() == 1);
        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.isEditable());
            assertTrue(pane.revertAllButton().isDisable());
            pane.revert(0);
            pane.revertAll();
            assertFalse(pane.editor().isModified());
            assertTrue(ASKED.isEmpty());
            pane.dispose();
        });
    }

    @Test
    public void linesThatEndInDifferentWaysOnDifferentLinesAreNotSaidToEndTheSame() throws Exception {
        // Both end their lines in two ways, and not the same lines the same way.
        File file = onDisk("App.txt", "a\nb\r\nc\n");
        FileObject onDisk = onDisk(file);
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "App.txt", "a\r\nb\nc\n"),
                DiffSource.editable("Working Tree", onDisk, read(file))));
        until(() -> pane.summary().startsWith("Only line endings differ"));
        File same = onDisk("Same.txt", "a\r\nb\nc\n");
        FileObject sameOnDisk = onDisk(same);
        DiffPane other = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "Same.txt", "a\r\nb\nc\n"),
                DiffSource.editable("Working Tree", sameOnDisk, read(same))));
        until(() -> "No differences".equals(other.summary()));
        JavaFxTestSupport.onFx(() -> {
            pane.dispose();
            other.dispose();
        });
    }

    @Test
    public void theCaretAfterLinesPutBackMovesDownWithItsLineAndWhatIsCutGoesOnlyWhereTheKeyboardIs() throws Exception {
        // A line of the left side is missing on the right: it is put back above the caret's.
        File file = onDisk("App.txt", "a\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));
        javafx.stage.Stage[] stage = new javafx.stage.Stage[1];
        JavaFxTestSupport.onFx(() -> {
            stage[0] = new javafx.stage.Stage();
            stage[0].setScene(new javafx.scene.Scene(pane, 800, 400));
            stage[0].show();
            pane.focusEditor();
        });
        try {
            // The keyboard is in the text edited; then in a button, where it is not.
            until(pane::isEditing);
            JavaFxTestSupport.onFx(() -> {
                pane.revertAllButton().requestFocus();
                assertFalse(pane.isEditing());
                String before = pane.unified();
                pane.editor().selectRange(0, 1);
                document.cut();
                document.paste();
                document.showReplace();
                assertFalse(pane.editor().isModified());
                assertEquals(before, pane.unified());
            });
            // The caret in "c", the line the one put back comes before: it stays in "c".
            JavaFxTestSupport.onFx(() -> pane.editor().restoreView(0, 1, 1));
            until(() -> pane.editor().getCaretParagraph() == 1 && pane.editor().getCaretColumn() == 1);
            JavaFxTestSupport.onFx(() -> pane.revertButtons().get(0).fire());
            until(() -> pane.differences().isEmpty());
            until(() -> pane.editor().getCaretParagraph() == 2 && pane.editor().getCaretColumn() == 1);
        } finally {
            JavaFxTestSupport.onFx(() -> {
                stage[0].hide();
                document.dispose();
            });
        }
    }

    private DiffEntry entry(File file, String committed) {
        return new DiffEntry(file.getName(), file.getName(), "Modified", DiffEntry.Kind.MODIFIED, null,
                cancelled -> new DiffPair(DiffSource.of("HEAD", file.getName(), committed),
                        DiffSource.editable("Working Tree", onDisk(file), read(file))));
    }

    private DiffPane pane(String left, File right) throws Exception {
        FileObject to = onDisk(right);
        String onDisk = read(right);
        return JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", right.getName(), left),
                DiffSource.editable("Working Tree", to, onDisk)));
    }

    private File onDisk(String name, String text) throws IOException {
        File file = folder.newFile(name);
        Files.writeString(file.toPath(), text);
        return file;
    }

    private static void save(EditorDocument document) {
        try {
            document.save();
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void save(DiffContent content) {
        try {
            content.save();
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    /** The file as one of a file system of the disk, as those the IDE has. */
    private FileObject onDisk(File file) {
        try {
            LocalFileSystem disk = new LocalFileSystem();
            disk.setRootDirectory(folder.getRoot());
            return disk.findResource(file.getName());
        } catch (IOException | java.beans.PropertyVetoException ex) {
            throw new AssertionError(ex);
        }
    }

    private static String read(File file) {
        try {
            return Files.readString(file.toPath());
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void until(BooleanSupplier settled) throws Exception {
        for (int i = 0; i < 100; i++) {
            if (JavaFxTestSupport.onFx(() -> settled.getAsBoolean())) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("the diff did not get there");
    }

    @Test
    public void theFileEditedKeepsItsEditorWhenTheDiffIsAskedForAgainAndIsComparedAsItsEditorHasIt() throws Exception {
        File file = onDisk("App.txt", "a\nb\nc\n");
        FileObject onDisk = onDisk(file);
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "App.txt", "a\nb\nc\n"),
                DiffSource.editable("Working Tree", onDisk, "a\nb\nc\n")));
        until(() -> "No differences".equals(pane.summary()));
        EditorDocument editor = JavaFxTestSupport.onFx(pane::editor);
        assertNotNull(editor);

        // Typed, and not saved: what is compared is what the editor holds, not what was read.
        JavaFxTestSupport.onFx(() -> assertTrue(editor.replaceRange(2, 3, "x")));
        until(() -> pane.differences().size() == 1);
        JavaFxTestSupport.onFx(() -> assertTrue(pane.unified(), pane.unified().contains("-b\n+x\n")));

        // Asked for again, the file read as it is on disk - without the edit - and the commit
        // another one: the editor stays, with the edit, and that is what is compared.
        JavaFxTestSupport.onFx(() -> pane.setSources(DiffSource.of("HEAD", "App.txt", "a\nx\nc\n"),
                DiffSource.editable("Working Tree", onDisk, read(file))));
        until(() -> "No differences".equals(pane.summary()));
        JavaFxTestSupport.onFx(() -> {
            assertSame(editor, pane.editor());
            assertTrue(editor.isModified());
            assertTrue(pane.isEditable());
        });

        // Another file in its place is another editor, and the side of a text only shown is none.
        File other = onDisk("Other.txt", "o\n");
        FileObject otherOnDisk = onDisk(other);
        JavaFxTestSupport.onFx(() -> pane.setSources(DiffSource.of("HEAD", "Other.txt", "o\n"),
                DiffSource.editable("Working Tree", otherOnDisk, "o\n")));
        until(() -> "No differences".equals(pane.summary()));
        JavaFxTestSupport.onFx(() -> {
            assertNotNull(pane.editor());
            assertTrue(pane.editor() != editor);
            pane.setSources(DiffSource.of("HEAD", "Other.txt", "o\n"), DiffSource.of("Index", "Other.txt", "o\n"));
            assertNull(pane.editor());
            assertFalse(pane.isEditable());
            pane.dispose();
        });
        // Nothing was saved.
        assertEquals("a\nb\nc\n", read(file));
    }

    @Test
    public void howTheLinesOfAFileEditedEndIsToldByTheFileNotByItsEditor() throws Exception {
        // The same lines, ended as Windows ends them, on both sides: nothing differs.
        File same = onDisk("Same.txt", "a\r\nb\r\n");
        FileObject sameOnDisk = onDisk(same);
        DiffPane pane = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "Same.txt", "a\r\nb\r\n"),
                DiffSource.editable("Working Tree", sameOnDisk, "a\r\nb\r\n")));
        until(() -> !"Comparing...".equals(pane.summary()));
        JavaFxTestSupport.onFx(() -> {
            assertEquals("No differences", pane.summary());
            pane.dispose();
        });

        // Committed with one ending, on disk with the other: said, though no line differs.
        DiffPane ends = JavaFxTestSupport.onFx(() -> new DiffPane(DiffSource.of("HEAD", "Same.txt", "a\nb\n"),
                DiffSource.editable("Working Tree", sameOnDisk, "a\r\nb\r\n")));
        until(() -> !"Comparing...".equals(ends.summary()));
        JavaFxTestSupport.onFx(() -> {
            assertEquals("Only line endings differ: LF in HEAD, CRLF in Working Tree", ends.summary());
            ends.dispose();
        });
    }

    @Test
    public void theTabOfADiffHandsWhatChangesATextToTheSideEditedAndCopyToTheSideTheKeyboardIsIn() throws Exception {
        File file = onDisk("App.txt", "a\nx\n");
        DiffPane pane = pane("a\nb\n", file);
        until(() -> pane.differences().size() == 1);
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));

        JavaFxTestSupport.onFx(() -> {
            assertTrue(document.editableProperty().get());
            assertFalse(document.isModified());
            assertSame(pane.editor(), pane.editorProperty().getValue());
            // The editors of the file show the same text: this tab is one of them.
            assertTrue(document.sharesContentWith(pane.editor()));
            pane.revertAllButton().fire();
            assertTrue(document.isModified());
            save(document);
            assertFalse(document.isModified());
            assertEquals("a\nb\n", read(file));
            document.dispose();
            // Closed: no side is edited, and nothing is left to save.
            assertNull(pane.editorProperty().getValue());
            assertFalse(document.isModified());
        });
    }

    @Test
    public void noBlockIsRevertedWhileTheBlocksAreNotThoseOfTheTextAndEachClickAfterwardsIsTaken() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\ny\ne\nz\n");
        DiffPane pane = pane("a\nb\nc\nd\ne\nf\n", file);
        until(() -> pane.differences().size() == 3 && !pane.revertAllButton().isDisable());

        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.revertButtons().stream().noneMatch(javafx.scene.Node::isDisable));
            // Typed: the blocks are those of the text before, and say so at once.
            assertTrue(pane.editor().replaceRange(0, 1, "A"));
            assertEquals("Comparing...", pane.summary());
            assertTrue(pane.revertAllButton().isDisable());
            assertTrue(pane.revertButtons().stream().allMatch(javafx.scene.Node::isDisable));
            // Nothing is done by what cannot be clicked, nor asked.
            pane.revertButtons().get(1).fire();
            pane.revert(1);
            pane.revertAll();
        });
        assertTrue(ASKED.isEmpty());
        // The line typed in is beside one that differed: the same three blocks, the first a line longer.
        until(() -> !pane.revertAllButton().isDisable());
        JavaFxTestSupport.onFx(() -> {
            assertEquals("3 differences", pane.summary());
            assertEquals(2, pane.differences().get(0).rightCount());
            assertTrue(pane.revertButtons().stream().noneMatch(javafx.scene.Node::isDisable));
        });

        // One after the other, each once the blocks are found again: none of the clicks is lost.
        for (int left = 2; left >= 0; left--) {
            int blocks = left;
            JavaFxTestSupport.onFx(() -> pane.revertButtons().get(0).fire());
            until(() -> pane.differences().size() == blocks
                    && (blocks == 0 || !pane.revertButtons().get(0).isDisable()));
        }
        JavaFxTestSupport.onFx(() -> {
            assertEquals("No differences", pane.summary());
            save(pane);
            pane.dispose();
        });
        assertEquals("a\nb\nc\nd\ne\nf\n", read(file));
    }

    @Test
    public void allOfAFileIsRevertedOnlyOnceTheUserSaidSo() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\ny\n");
        DiffPane pane = pane("a\nb\nc\nd\n", file);
        until(() -> pane.differences().size() == 2 && !pane.revertAllButton().isDisable());

        answer = false;
        JavaFxTestSupport.onFx(() -> pane.revertAllButton().fire());
        assertEquals(1, ASKED.size());
        // Which file, with the text of what, and how much of it.
        assertTrue(ASKED.get(0), ASKED.get(0).startsWith("Replace the text of App.txt with that of HEAD?"));
        assertTrue(ASKED.get(0), ASKED.get(0).contains("2 blocks of this file"));
        JavaFxTestSupport.onFx(() -> {
            assertFalse(pane.editor().isModified());
            assertEquals(2, pane.differences().size());
        });

        answer = true;
        JavaFxTestSupport.onFx(() -> pane.revertAllButton().fire());
        until(() -> pane.differences().isEmpty());
        assertEquals(2, ASKED.size());
        JavaFxTestSupport.onFx(() -> {
            assertTrue(pane.editor().isModified());
            pane.dispose();
        });
    }

    @Test
    public void eachBlockIsRevertedByAButtonThatSaysWhichAndTheCaretStaysOnItsLine() throws Exception {
        File file = onDisk("App.txt", "a\nnew\nb\nc\nx\ne\n");
        DiffPane pane = pane("a\nb\nc\nd\ne\n", file);
        until(() -> pane.differences().size() == 2 && !pane.revertAllButton().isDisable());

        JavaFxTestSupport.onFx(() -> {
            assertEquals("Revert block 1 of 2: Line 2 added", pane.revertButtons().get(0).getAccessibleText());
            assertEquals("Revert block 2 of 2: Line 5 changed", pane.revertButtons().get(1).getAccessibleText());
            assertTrue(pane.revertButtons().get(0).isFocusTraversable());
            assertTrue(pane.revertAllButton().isFocusTraversable());
        });

        // In a window, where an editor has a caret to place.
        javafx.stage.Stage[] stage = new javafx.stage.Stage[1];
        JavaFxTestSupport.onFx(() -> {
            stage[0] = new javafx.stage.Stage();
            stage[0].setScene(new javafx.scene.Scene(pane, 800, 400));
            stage[0].show();
        });
        try {
            // The caret on the last line, "e": the line added above it is taken out.
            JavaFxTestSupport.onFx(() -> pane.editor().restoreView(0, 5, 1));
            until(() -> pane.editor().getCaretParagraph() == 5);
            JavaFxTestSupport.onFx(() -> pane.revertButtons().get(0).fire());
            until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
            until(() -> pane.editor().getCaretParagraph() == 4 && pane.editor().getCaretColumn() == 1);

            // The caret in the line that is put back: at its start.
            JavaFxTestSupport.onFx(() -> pane.editor().restoreView(0, 3, 1));
            until(() -> pane.editor().getCaretParagraph() == 3 && pane.editor().getCaretColumn() == 1);
            JavaFxTestSupport.onFx(() -> pane.revertButtons().get(0).fire());
            until(() -> pane.differences().isEmpty());
            until(() -> pane.editor().getCaretParagraph() == 3 && pane.editor().getCaretColumn() == 0);
        } finally {
            JavaFxTestSupport.onFx(() -> {
                stage[0].hide();
                pane.dispose();
            });
        }
    }

    @Test
    public void aRevertMadeOnTheTextualTabIsUndoneThereAndShowsInTheUnifiedDiff() throws Exception {
        File file = onDisk("App.txt", "a\nx\n");
        DiffPane pane = pane("a\nb\n", file);
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));
        javafx.stage.Stage[] stage = new javafx.stage.Stage[1];
        JavaFxTestSupport.onFx(() -> {
            stage[0] = new javafx.stage.Stage();
            stage[0].setScene(new javafx.scene.Scene(pane, 800, 400));
            stage[0].show();
            pane.setTextual(true);
        });
        try {
            until(() -> !pane.isWritingUnified() && pane.textualEditor() != null);
            JavaFxTestSupport.onFx(() -> {
                assertFalse(document.canUndoProperty().get());
                // Revert All is offered on this tab too.
                pane.revertAllButton().fire();
            });
            until(() -> pane.differences().isEmpty());
            // And what it did can be undone from here, as from the two sides; the Textual tab says
            // "No differences" once the unified diff is written again, not while it is.
            until(() -> document.canUndoProperty().get() && !pane.isWritingUnified());
            JavaFxTestSupport.onFx(() -> {
                assertSame(pane.editor(), pane.editorProperty().getValue());
                assertTrue(document.isModified());
                assertTrue(document.editableProperty().get());
                assertEquals("No differences", pane.textualNote());
                document.undo();
            });
            until(() -> pane.differences().size() == 1 && !pane.isWritingUnified() && pane.textualEditor() != null);
            JavaFxTestSupport.onFx(() -> {
                assertTrue(pane.unified(), pane.unified().contains("-b\n+x\n"));
                assertTrue(document.canRedoProperty().get());
                // Nothing is cut from or pasted into the text edited while the keyboard is not in it.
                document.cut();
                document.paste();
                document.showReplace();
            });
            until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        } finally {
            JavaFxTestSupport.onFx(() -> {
                stage[0].hide();
                document.dispose();
            });
        }
        assertEquals("a\nx\n", read(file));
    }

    @Test
    public void everyFileThatCouldNotBeSavedIsNamedAndTheOthersAreSaved() throws Exception {
        File first = onDisk("First.txt", "a\n");
        File second = onDisk("Second.txt", "b\n");
        File third = onDisk("Third.txt", "c\n");
        java.util.concurrent.atomic.AtomicInteger listed = new java.util.concurrent.atomic.AtomicInteger();
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return List.of(ALL);
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                listed.incrementAndGet();
                return List.of(entry(first, "old a\n"), entry(second, "old b\n"), entry(third, "old c\n"));
            }
        };
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        for (int i = 0; i < 3; i++) {
            int index = i;
            until(() -> browser.pane() != null && !browser.isBusy() && browser.selected() == browser.entries().get(index)
                    && !browser.revertAllButton().isDisable());
            JavaFxTestSupport.onFx(() -> {
                browser.revertAllButton().fire();
                if (index < 2) {
                    browser.select(index + 1);
                }
            });
        }
        until(() -> browser.unsaved().size() == 2);
        org.junit.Assume.assumeTrue("files cannot be made read-only here",
                first.setWritable(false) && second.setWritable(false) && !first.canWrite());
        try {
            IOException failure = JavaFxTestSupport.onFx(() -> {
                try {
                    browser.save();
                    return null;
                } catch (IOException ex) {
                    return ex;
                }
            });
            org.junit.Assume.assumeNotNull("a read-only file is written all the same here", failure);
            // Both that failed are named, and the one that could be written was.
            assertTrue(failure.getMessage(), failure.getMessage().contains("First.txt"));
            assertTrue(failure.getMessage(), failure.getMessage().contains("Second.txt"));
            assertEquals(1, failure.getSuppressed().length);
            assertEquals("old c\n", read(third));
            assertEquals("a\n", read(first));
            // What could not be written is still there to save.
            JavaFxTestSupport.onFx(() -> {
                assertEquals(2, browser.unsaved().size());
                assertTrue(browser.modifiedProperty().getValue());
            });
            // And the one that was written is listed again - with the others, once - as it is now.
            until(() -> listed.get() == 2 && !browser.isBusy());
        } finally {
            first.setWritable(true);
            second.setWritable(true);
            JavaFxTestSupport.onFx(browser::dispose);
        }
    }

    @Test
    public void aRevertIsAnEditThatUndoTakesBackAndRedoMakesAgain() throws Exception {
        File file = onDisk("App.txt", "a\nx\nc\n");
        DiffPane pane = pane("a\nb\nc\n", file);
        until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
        DiffDocument document = JavaFxTestSupport.onFx(() -> new DiffDocument("key", "App.txt [ Diff ]", pane));
        // In a window: an editor undoes there.
        javafx.stage.Stage[] stage = new javafx.stage.Stage[1];
        JavaFxTestSupport.onFx(() -> {
            stage[0] = new javafx.stage.Stage();
            stage[0].setScene(new javafx.scene.Scene(pane, 800, 400));
            stage[0].show();
        });
        try {
            JavaFxTestSupport.onFx(() -> pane.revertButtons().get(0).fire());
            until(() -> pane.differences().isEmpty());
            until(() -> document.canUndoProperty().get());

            JavaFxTestSupport.onFx(document::undo);
            until(() -> pane.differences().size() == 1 && !pane.revertAllButton().isDisable());
            until(() -> document.canRedoProperty().get());

            JavaFxTestSupport.onFx(document::redo);
            until(() -> pane.differences().isEmpty());
            // Nothing of it was written.
            assertEquals("a\nx\nc\n", read(file));
        } finally {
            JavaFxTestSupport.onFx(() -> {
                stage[0].hide();
                document.dispose();
            });
        }
    }
}
