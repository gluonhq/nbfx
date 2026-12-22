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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.LineBand;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Verifies, on the headless JavaFX toolkit and with the editors of the editor module, the merge
 * of a file in conflict: its two sides and the result, the conflicts gone through and taken
 * from one side, the other or both, what is marked of them, and what is written when it is saved.
 */
public class MergePaneTest {

    /** A file of two conflicts between lines both sides have; keeps what it was asked to write. */
    static final class Source implements MergeSource {

        /** What both have, and each conflict as the left and the right have it. */
        private final List<String[]> parts = List.of(new String[] {"one\n"}, new String[] {"left 2\n", "right 2\nright 2b\n"},
                new String[] {"three\n"}, new String[] {"", "right 4\n"}, new String[] {"five\n"});
        final List<String> saved = new CopyOnWriteArrayList<>();
        volatile IOException failure;

        @Override
        public String fileName() {
            return "App.txt";
        }

        @Override
        public String leftTitle() {
            return "HEAD";
        }

        @Override
        public String rightTitle() {
            return "feature";
        }

        @Override
        public String left() {
            return text(List.of(MergeChoice.LEFT, MergeChoice.LEFT));
        }

        @Override
        public String right() {
            return text(List.of(MergeChoice.RIGHT, MergeChoice.RIGHT));
        }

        @Override
        public List<MergeRange> leftRanges() {
            return ranges(List.of(MergeChoice.LEFT, MergeChoice.LEFT));
        }

        @Override
        public List<MergeRange> rightRanges() {
            return ranges(List.of(MergeChoice.RIGHT, MergeChoice.RIGHT));
        }

        @Override
        public String result(List<MergeChoice> choices) {
            return text(choices);
        }

        @Override
        public List<MergeRange> resultRanges(List<MergeChoice> choices) {
            return ranges(choices);
        }

        @Override
        public void save(String result, boolean resolved) throws IOException {
            if (failure != null) {
                throw failure;
            }
            saved.add(resolved + " " + result);
        }

        private String of(String[] conflict, MergeChoice choice) {
            return switch (choice) {
                case NONE -> "<<<\n" + conflict[0] + "===\n" + conflict[1] + ">>>\n";
                case LEFT -> conflict[0];
                case RIGHT -> conflict[1];
                case BOTH -> conflict[0] + conflict[1];
                case BOTH_RIGHT_FIRST -> conflict[1] + conflict[0];
            };
        }

        private String text(List<MergeChoice> choices) {
            StringBuilder text = new StringBuilder();
            int conflict = 0;
            for (String[] part : parts) {
                text.append(part.length == 1 ? part[0] : of(part, choices.get(conflict++)));
            }
            return text.toString();
        }

        private List<MergeRange> ranges(List<MergeChoice> choices) {
            List<MergeRange> ranges = new ArrayList<>();
            int line = 0;
            int conflict = 0;
            for (String[] part : parts) {
                String text = part.length == 1 ? part[0] : of(part, choices.get(conflict++));
                int lines = (int) text.chars().filter(letter -> letter == '\n').count();
                if (part.length == 2) {
                    ranges.add(new MergeRange(line, lines));
                }
                line += lines;
            }
            return ranges;
        }
    }

    private final List<MergePane> panes = new ArrayList<>();

    /** With the editors of the editor module, and no stand-in another test left in their place. */
    @Before
    public void realEditors() {
        MockServices.setServices();
    }

    @After
    public void closed() throws Exception {
        JavaFxTestSupport.onFx(() -> panes.forEach(MergePane::dispose));
        JavaFxTestSupport.hideWindows();
        MockServices.setServices();
    }

    @Test
    public void theTwoSidesAndTheResultAreShownWithTheirConflictsMarkedAndGoneThrough() throws Exception {
        Source source = new Source();
        MergePane pane = pane(source);

        JavaFxTestSupport.onFx(() -> {
            assertEquals(source.left(), text(pane.leftEditor()));
            assertEquals(source.right(), text(pane.rightEditor()));
            // Nothing taken: the file as it is, with its marks.
            assertEquals("one\n<<<\nleft 2\n===\nright 2\nright 2b\n>>>\nthree\n<<<\n===\nright 4\n>>>\nfive\n",
                    text(pane.resultEditor()));
            assertFalse(pane.modifiedProperty().getValue());
            assertEquals("0 of 2 conflicts resolved", pane.summary());
            // Each where it is in its text; one of no lines is a rule before the line it would be at.
            assertEquals(List.of(new LineBand(1, 1, "diff-changed"), new LineBand(3, 0, "diff-changed")), pane.leftBands());
            assertEquals(List.of(new LineBand(1, 2, "diff-changed"), new LineBand(4, 1, "diff-changed")), pane.rightBands());
            assertEquals(List.of(new LineBand(1, 6, "diff-changed"), new LineBand(8, 4, "diff-changed")), pane.resultBands());

            // At the first, and on with the buttons and with the keys of the diff.
            assertEquals(0, pane.current());
            assertEquals("1/2", pane.counter());
            assertTrue(pane.previousButton().isDisable());
            assertEquals("Take conflict 1 of 2 as HEAD has it", pane.acceptLeftButton().getTooltip().getText());
            assertEquals("Take conflict 1 of 2 as feature has it", pane.acceptRightButton().getAccessibleText());
            pane.nextButton().fire();
            assertEquals("2/2", pane.counter());
            assertTrue(pane.nextButton().isDisable());
            assertEquals("Take conflict 2 of 2 as both have it: HEAD, then feature",
                    pane.acceptBothButton().getTooltip().getText());
            pane.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.COMMA, false, true, false, false));
            assertEquals(0, pane.current());
            pane.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.PERIOD, false, true, false, false));
            assertEquals(1, pane.current());
        });
    }

    @Test
    public void aConflictIsTakenFromASideOrFromBothAndTheResultHasItAtOnce() throws Exception {
        Source source = new Source();
        MergePane pane = pane(source);

        JavaFxTestSupport.onFx(() -> {
            EditorDocument before = pane.resultEditor();
            pane.acceptRightButton().fire();

            assertEquals(List.of(MergeChoice.RIGHT, MergeChoice.NONE), pane.choices());
            assertEquals("one\nright 2\nright 2b\nthree\n<<<\n===\nright 4\n>>>\nfive\n", text(pane.resultEditor()));
            assertNotSame(before, pane.resultEditor());
            assertTrue(pane.modifiedProperty().getValue());
            assertEquals("1 of 2 conflicts resolved", pane.summary());
            // Taken from the right: there as added, in the left as what was not taken.
            assertEquals("diff-deleted", pane.leftBands().get(0).styleClass());
            assertEquals("diff-added", pane.rightBands().get(0).styleClass());
            assertEquals(new LineBand(1, 2, "diff-added"), pane.resultBands().get(0));
            assertEquals("diff-changed", pane.resultBands().get(1).styleClass());
            // And on to the one that waits.
            assertEquals(1, pane.current());

            pane.acceptBothButton().fire();
            assertEquals(List.of(MergeChoice.RIGHT, MergeChoice.BOTH), pane.choices());
            assertEquals("one\nright 2\nright 2b\nthree\nright 4\nfive\n", text(pane.resultEditor()));
            assertEquals("diff-added", pane.leftBands().get(1).styleClass());
            assertEquals("2 of 2 conflicts resolved", pane.summary());
            // None waits: it stays at the one taken.
            assertEquals(1, pane.current());

            // Taken another way, after all.
            pane.previousButton().fire();
            pane.acceptLeftButton().fire();
            assertEquals(List.of(MergeChoice.LEFT, MergeChoice.BOTH), pane.choices());
            assertEquals("one\nleft 2\nthree\nright 4\nfive\n", text(pane.resultEditor()));
            assertEquals("diff-added", pane.leftBands().get(0).styleClass());
            assertEquals("diff-deleted", pane.rightBands().get(0).styleClass());
            assertEquals(0, pane.current());
            // The same again changes nothing.
            EditorDocument same = pane.resultEditor();
            pane.acceptLeftButton().fire();
            assertSame(same, pane.resultEditor());
        });
    }

    @Test
    public void savingWritesTheResultAndSaysWhetherAConflictIsLeft() throws Exception {
        Source source = new Source();
        MergePane pane = pane(source);

        JavaFxTestSupport.onFx(() -> {
            pane.take(1, MergeChoice.RIGHT);
            // The one before it waits still: the view goes round to it.
            assertEquals(0, pane.current());
            save(pane);
            assertEquals(List.of("false one\n<<<\nleft 2\n===\nright 2\nright 2b\n>>>\nthree\nright 4\nfive\n"), source.saved);
            assertFalse(pane.modifiedProperty().getValue());

            pane.take(0, MergeChoice.BOTH_RIGHT_FIRST);
            // What cannot be written is told, and what was chosen is kept to save again.
            source.failure = new IOException("read-only");
            assertThrows(IOException.class, pane::save);
            assertTrue(pane.modifiedProperty().getValue());
            source.failure = null;
            save(pane);
            assertEquals("true one\nright 2\nright 2b\nleft 2\nthree\nright 4\nfive\n", source.saved.get(1));
            assertFalse(pane.modifiedProperty().getValue());
        });
    }

    @Test
    public void aMergeOpensInATabOfItsOwnOnceAndKeepsWhatWasChosenWhenAskedForAgain() throws Exception {
        MockServices.setServices(Tabs.class);
        Tabs.OPENED.clear();
        Source source = new Source();
        try {
            JavaFxTestSupport.onFx(() -> {
                assertTrue(MergeView.open("App.txt", "App.txt", null, source));
                assertEquals(1, Tabs.OPENED.size());
                EditorDocument tab = Tabs.OPENED.get(0);
                assertEquals("App.txt [ Merge ]", tab.getTitle());
                MergePane pane = (MergePane) tab.getNode();
                panes.add(pane);
                // Not the diff of the same file, which has the same key.
                assertNotNull(DiffView.openFor(List.of(MergeView.class, "App.txt")));
                assertFalse(tab.isModified());

                pane.take(0, MergeChoice.LEFT);
                assertTrue(tab.isModified());
                // Asked for again with something chosen and not saved: the same tab, as it is.
                assertTrue(MergeView.open("App.txt", "App.txt", null, new Source()));
                assertEquals(2, Tabs.OPENED.size());
                assertSame(tab, Tabs.OPENED.get(1));
                assertEquals(List.of(MergeChoice.LEFT, MergeChoice.NONE), pane.choices());

                // Saved through the tab; asked for again then, it shows the file as it is by now.
                try {
                    tab.save();
                } catch (IOException ex) {
                    throw new AssertionError(ex);
                }
                assertEquals(1, source.saved.size());
                assertFalse(tab.isModified());
                Source other = new Source();
                MergeView.open("App.txt", "App.txt", null, other);
                assertEquals(List.of(MergeChoice.NONE, MergeChoice.NONE), pane.choices());
                pane.take(0, MergeChoice.LEFT);
                save(pane);
                assertEquals(1, other.saved.size());

                tab.dispose();
                assertEquals(null, DiffView.openFor(List.of(MergeView.class, "App.txt")));
            });
        } finally {
            Tabs.OPENED.clear();
        }
    }

    /** The editor area: keeps what it was asked to open. */
    public static final class Tabs implements ContentManager {

        static final List<EditorDocument> OPENED = new CopyOnWriteArrayList<>();

        @Override
        public void openDocument(EditorDocument document, Node graphic) {
            OPENED.add(document);
        }

        @Override
        public boolean opensDocuments() {
            return true;
        }

        @Override
        public void openFile(org.openide.filesystems.FileObject file, Node graphic) {
        }

        @Override
        public void openFile(org.openide.filesystems.FileObject file, int start, int end) {
        }

        @Override
        public void closeAll() {
        }

        @Override
        public List<EditorDocument> getMainPaneDocuments() {
            return List.of();
        }

        @Override
        public javafx.beans.value.ObservableValue<EditorDocument> mainPaneActiveDocument() {
            return new javafx.beans.property.SimpleObjectProperty<>();
        }

        @Override
        public org.openide.filesystems.FileObject getActiveFile() {
            return null;
        }

        @Override
        public void selectFile(org.openide.filesystems.FileObject file) {
        }

        @Override
        public void focusActiveEditor() {
        }

        @Override
        public void closeFile(org.openide.filesystems.FileObject file) {
        }

        @Override
        public void closeDocument(EditorDocument document) {
        }

        @Override
        public EditorDocument cloneDocument(EditorDocument document) {
            return null;
        }

        @Override
        public EditorDocument documentForFile(org.openide.filesystems.FileObject file) {
            return null;
        }

        @Override
        public void deleteFile(org.openide.filesystems.FileObject file) {
        }

        @Override
        public void deleteFolder(org.openide.filesystems.FileObject folder) {
        }
    }

    private MergePane pane(Source source) throws Exception {
        MergePane pane = JavaFxTestSupport.onFx(() -> {
            MergePane made = new MergePane(source);
            Stage stage = new Stage();
            stage.setScene(new Scene(made, 900, 600));
            stage.show();
            return made;
        });
        panes.add(pane);
        return pane;
    }

    /** What {@code editor} shows: the text of the file in memory it was made for. */
    private static String text(EditorDocument editor) {
        try {
            return editor.getFileObject().asText("UTF-8");
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void save(MergePane pane) {
        try {
            pane.save();
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }
}
