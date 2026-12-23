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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.LineNote;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.platform.editor.EditorServiceImpl;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verifies, on the headless JavaFX toolkit and with the editors of the editor module, the
 * annotations of a file beside its line numbers: who changed each line and in which commit, read
 * again as the text is typed in, taken away when asked, and not shown for a file git does not keep.
 */
public class GitAnnotationsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private String first;
    private String second;
    private final List<EditorDocument> made = new CopyOnWriteArrayList<>();

    /** The status line, as a list of what it was told. */
    public static final class Said implements StatusMessageService {

        static final List<String> TEXTS = new CopyOnWriteArrayList<>();

        @Override
        public void setMessage(String message) {
            TEXTS.add(String.valueOf(message));
        }

        @Override
        public String getMessage() {
            return TEXTS.isEmpty() ? null : TEXTS.get(TEXTS.size() - 1);
        }

        @Override
        public void addListener(Consumer<String> listener) {
        }

        @Override
        public void removeListener(Consumer<String> listener) {
        }
    }

    /** The editor area: the tabs of the files a test says are open, and what was asked of them. */
    public static final class Tabs extends GitHistoryViewTest.Content {

        static final Map<FileObject, EditorDocument> OPEN = new ConcurrentHashMap<>();
        /** The elements asked for, as the name of the file and the id of the element. */
        static final List<String> ELEMENTS = new CopyOnWriteArrayList<>();
        /** The files asked for with no element. */
        static final List<String> FILES = new CopyOnWriteArrayList<>();
        /** Whether the tabs have elements. */
        static volatile boolean elements = true;
        /** What a tab does as it comes to show an element; nothing by default. */
        static volatile Consumer<String> showing = id -> { };
        /** While set, a tab that answers before its element is told that it is shown. */
        static volatile boolean answersFirst;
        /** The editor of the tab a file asked for with no element is opened in, a step later; or {@code null}. */
        static volatile EditorDocument arriving;

        @Override
        public EditorDocument documentForFile(FileObject file) {
            return OPEN.get(file);
        }

        @Override
        public void openElement(FileObject file, String elementId, Consumer<Boolean> shown) {
            ELEMENTS.add(file.getNameExt() + " " + elementId);
            if (elements && answersFirst) {
                shown.accept(true);
                showing.accept(elementId);
                return;
            }
            if (elements) {
                showing.accept(elementId);
            }
            shown.accept(elements);
        }

        @Override
        public void openFile(FileObject file, Node graphic) {
            FILES.add(file.getNameExt());
            EditorDocument editor = arriving;
            if (editor != null) {
                // As the editor area does: the tab is there in a later step, and told of then.
                javafx.application.Platform.runLater(() -> {
                    OPEN.put(file, editor);
                    Open.DOCUMENTS.add(editor);
                });
            }
        }
    }

    /** The documents of the tabs of the editor area, as a test has them. */
    public static final class Open implements org.netbeans.api.nbfx.editor.EditorContext {

        static final javafx.collections.ObservableList<EditorDocument> DOCUMENTS =
                javafx.collections.FXCollections.observableArrayList();
        private final javafx.beans.property.ObjectProperty<EditorDocument> active =
                new javafx.beans.property.SimpleObjectProperty<>();

        @Override
        public javafx.collections.ObservableList<EditorDocument> getDocuments() {
            return DOCUMENTS;
        }

        @Override
        public javafx.beans.property.ReadOnlyObjectProperty<EditorDocument> activeDocumentProperty() {
            return active;
        }

        @Override
        public EditorDocument getActiveDocument() {
            return active.get();
        }

        @Override
        public void setActiveDocument(EditorDocument document) {
            active.set(document);
        }

        @Override
        public void register(EditorDocument document) {
            DOCUMENTS.add(document);
        }

        @Override
        public void unregister(EditorDocument document) {
            DOCUMENTS.remove(document);
        }
    }

    @Test
    public void theEditorOfATabThatIsClosedShowsThemNoLongerAndNothingIsFollowedForIt() throws Exception {
        EditorDocument editor = show("a.txt");
        JavaFxTestSupport.onFx(() -> {
            assertFalse(GitAnnotations.following());
            Open.DOCUMENTS.add(editor);
            GitAnnotations.setShown(editor, true);
            assertTrue(GitAnnotations.following());
            assertTrue(GitStatusCache.getDefault().tellsOfRepositories(GitAnnotations.CHANGED));
        });
        until(() -> notes(editor).size() == 4 && !notes(editor).get(0).isEmpty());

        // Another tab closed: nothing to it.
        EditorDocument other = show("a.txt");
        JavaFxTestSupport.onFx(() -> {
            Open.DOCUMENTS.add(other);
            Open.DOCUMENTS.remove(other);
            assertTrue(GitAnnotations.isShown(editor));
            assertTrue(GitAnnotations.following());
        });

        // Its own, with the annotations still on: they are off, and neither the repositories
        // nor the tabs are listened to for it.
        JavaFxTestSupport.onFx(() -> {
            Open.DOCUMENTS.remove(editor);
            assertFalse(GitAnnotations.isShown(editor));
            assertFalse(GitAnnotations.following());
            assertFalse(GitStatusCache.getDefault().tellsOfRepositories(GitAnnotations.CHANGED));
        });
        until(() -> labels(editor).isEmpty());
        // And is not read for what is typed in it afterwards.
        JavaFxTestSupport.onFx(() -> editor.replaceRange(0, 0, "typed\n"));
        Thread.sleep(GitAnnotations.DELAY_MILLIS + 300);
        assertTrue(JavaFxTestSupport.onFx(() -> labels(editor).isEmpty()));

        // Asked for again, they are followed again.
        JavaFxTestSupport.onFx(() -> {
            GitAnnotations.setShown(editor, true);
            assertTrue(GitStatusCache.getDefault().tellsOfRepositories(GitAnnotations.CHANGED));
            GitAnnotations.setShown(editor, false);
            assertFalse(GitStatusCache.getDefault().tellsOfRepositories(GitAnnotations.CHANGED));
        });
    }

    /** How many times the notes of an editor that is none of the editor module were set. */
    private static final java.util.concurrent.atomic.AtomicInteger NOTED = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * An editor of {@code file} that is in no window, with the annotations asked for: what keeps
     * it is its own, as an editor's is - the count of its text has it for its bean.
     */
    private static java.lang.ref.WeakReference<EditorDocument> annotatedAndLetGoOf(FileObject file) throws Exception {
        return JavaFxTestSupport.onFx(() -> {
            EditorDocument[] self = new EditorDocument[1];
            Object[] version = new Object[1];
            javafx.beans.property.SimpleStringProperty separator = new javafx.beans.property.SimpleStringProperty("\n");
            EditorDocument editor = (EditorDocument) java.lang.reflect.Proxy.newProxyInstance(
                    EditorDocument.class.getClassLoader(), new Class<?>[] {EditorDocument.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getFileObject": return file;
                            case "textVersionProperty": return version[0];
                            case "lineSeparatorProperty": return separator;
                            case "isModified": return false;
                            case "setLineNotes": NOTED.incrementAndGet(); return null;
                            case "hashCode": return System.identityHashCode(proxy);
                            case "equals": return proxy == args[0];
                            case "toString": return "an editor";
                            default: return method.isDefault()
                                    ? java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args) : null;
                        }
                    });
            self[0] = editor;
            version[0] = new javafx.beans.property.SimpleLongProperty(self[0], "textVersion", 0);
            GitAnnotations.setShown(editor, true);
            assertTrue(GitAnnotations.isShown(editor));
            return new java.lang.ref.WeakReference<>(editor);
        });
    }

    @Test
    public void anEditorThatIsLetGoOfWithItsAnnotationsOnIsNotKeptForThem() throws Exception {
        // Of no editor area: no tab is closed for it, and nobody takes the annotations away.
        MockServices.setServices(Said.class, Tabs.class, GitToolBarTest.Selected.class);
        NOTED.set(0);
        java.lang.ref.WeakReference<EditorDocument> editor =
                annotatedAndLetGoOf(FileUtil.toFileObject(root.resolve("a.txt").toFile()));
        long end = System.currentTimeMillis() + 10_000;
        while (NOTED.get() == 0 && System.currentTimeMillis() < end) {
            Thread.sleep(30);
        }
        assertEquals(1, NOTED.get());
        settle();
        end = System.currentTimeMillis() + 20_000;
        while (editor.get() != null && System.currentTimeMillis() < end) {
            System.gc();
            Thread.sleep(50);
        }
        assertNull("kept by its annotations", editor.get());
        // Found gone when the repositories are next told of: they are listened to no longer.
        GitAnnotations.CHANGED.accept(root);
        settle();
        assertFalse(JavaFxTestSupport.onFx(GitAnnotations::following));
    }

    @Test
    public void aFileThatIsOpenedAsItIsShowsThemOnceItsTabIsThereUnlessAskedNotToMeanwhile() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        EditorDocument editor = show("a.txt");
        // An editor area whose tabs have no elements, and makes the tab of a file in a later step.
        Tabs.elements = false;
        Tabs.arriving = editor;
        List<String> told = new CopyOnWriteArrayList<>();
        Runnable listener = () -> told.add(String.valueOf(GitAnnotations.isShown(file)));
        GitAnnotations.addListener(listener);
        try {
            JavaFxTestSupport.onFx(() -> {
                GitAnnotations.toggle(file);
                assertEquals(List.of("a.txt"), Tabs.FILES);
                // Not there yet, and about to show them: the entry of the menu is checked.
                assertNull(Tabs.OPEN.get(file));
                assertTrue(GitAnnotations.isShown(file));
                assertFalse(GitAnnotations.isShown(editor));
                assertTrue(GitAnnotations.following());
                assertEquals(List.of("true"), told);
            });
            until(() -> notes(editor).size() == 4 && !notes(editor).get(0).isEmpty());
            assertTrue(JavaFxTestSupport.onFx(() -> GitAnnotations.isShown(editor)));

            // Asked for and asked not to before the tab is there: it comes without them.
            JavaFxTestSupport.onFx(() -> {
                GitAnnotations.setShown(editor, false);
                Open.DOCUMENTS.clear();
                Tabs.OPEN.clear();
                told.clear();
                GitAnnotations.toggle(file);
                GitAnnotations.toggle(file);
                assertFalse(GitAnnotations.isShown(file));
                assertFalse(GitAnnotations.following());
                assertEquals(List.of("true", "false"), told);
            });
            until(() -> Open.DOCUMENTS.contains(editor));
            settle();
            Thread.sleep(300);
            JavaFxTestSupport.onFx(() -> {
                assertFalse(GitAnnotations.isShown(editor));
                assertTrue(labels(editor).isEmpty());
            });
        } finally {
            GitAnnotations.removeListener(listener);
        }
        assertEquals(List.of(), List.copyOf(Said.TEXTS));
    }

    @Test
    public void whatGitDidNotReadAllOfIsNotTakenForItsAnswer() throws Exception {
        // Much more than is kept for a command that does not read: it ends well, and was not given it.
        byte[] much = new byte[8 * 1024 * 1024];
        assertNotEquals(0, GitClient.run(root, Map.of(), () -> false, much, "--version").exitCode());
        // One that reads it all is answered as it was.
        assertEquals(0, GitClient.run(root, Map.of(), () -> false, "one\n2\nthree\n".getBytes(StandardCharsets.UTF_8),
                "blame", "--porcelain", "--contents", "-", "--", "a.txt").exitCode());
    }

    private final BiConsumer<FileObject, String> showsCommits = GitAnnotations.onCommit;

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        MockServices.setServices(Said.class, Tabs.class, GitToolBarTest.Selected.class, Open.class);
        JavaFxTestSupport.onFx(Open.DOCUMENTS::clear);
        Tabs.answersFirst = false;
        Tabs.arriving = null;
        GitToolBarTest.Selected.CONTENT.set(List.of(), null);
        Said.TEXTS.clear();
        Tabs.OPEN.clear();
        Tabs.ELEMENTS.clear();
        Tabs.FILES.clear();
        Tabs.elements = true;
        Tabs.showing = id -> { };
        root = temp.newFolder("repo").toPath().toRealPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(root, "config", "user.name", "Ada Lovelace");
        GitRefsTest.git(root, "config", "user.email", "ada@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        GitRefsTest.git(root, "config", "core.autocrlf", "false");
        Files.writeString(root.resolve("a.txt"), "one\ntwo\nthree\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "first");
        first = GitRefsTest.git(root, "rev-parse", "HEAD").strip();
        GitRefsTest.git(root, "config", "user.name", "Grace Hopper");
        Files.writeString(root.resolve("a.txt"), "one\n2\nthree\n");
        GitRefsTest.git(root, "commit", "--quiet", "-am", "the second line");
        second = GitRefsTest.git(root, "rev-parse", "HEAD").strip();
    }

    @After
    public void closed() throws Exception {
        GitAnnotations.onCommit = showsCommits;
        GitToolBarTest.Selected.CONTENT.set(List.of(), null);
        JavaFxTestSupport.onFx(() -> made.forEach(document -> {
            GitAnnotations.setShown(document, false);
            document.dispose();
        }));
        JavaFxTestSupport.hideWindows();
        MockServices.setServices();
    }

    @Test
    public void theLinesOfAFileSayTheirCommitAndAuthorAndThoseTypedSinceSayNothing() throws Exception {
        List<String> opened = new CopyOnWriteArrayList<>();
        GitAnnotations.onCommit = (file, commit) -> opened.add(file.getNameExt() + " " + commit);
        EditorDocument editor = show("a.txt");
        JavaFxTestSupport.onFx(() -> {
            assertTrue(GitAnnotations.canShow(editor));
            assertFalse(GitAnnotations.isShown(editor));
            GitAnnotations.setShown(editor, true);
            // From when it is asked for, before git has answered.
            assertTrue(GitAnnotations.isShown(editor));
        });
        String ada = first.substring(0, 7) + " Ada Lovelace";
        String grace = second.substring(0, 7) + " Grace Hopper";
        // Each on its line; the last line of the text, after its last line break, is empty and says nothing.
        until(() -> notes(editor).equals(List.of(ada, grace, ada, "")));

        // Typed in, and not saved: read again, and the line that is in no commit says nothing.
        JavaFxTestSupport.onFx(() -> assertTrue(editor.replaceRange(0, 3, "ONE")));
        until(() -> notes(editor).equals(List.of("", grace, ada, "")));
        assertEquals("one\n2\nthree\n", Files.readString(root.resolve("a.txt")));
        // A line added above the others: they keep what they said, each on its line.
        JavaFxTestSupport.onFx(() -> assertTrue(editor.replaceRange(0, 0, "zero\n")));
        until(() -> notes(editor).equals(List.of("", "", grace, ada, "")));

        // A click on one tells its commit, whole, to who shows it.
        JavaFxTestSupport.onFx(() -> click(editor, grace));
        assertEquals(List.of("a.txt " + second), opened);

        // Taken away: no column, and nothing read for what is typed from then on.
        JavaFxTestSupport.onFx(() -> {
            GitAnnotations.setShown(editor, false);
            assertFalse(GitAnnotations.isShown(editor));
            editor.replaceRange(0, 0, "more\n");
        });
        Thread.sleep(GitAnnotations.DELAY_MILLIS + 300);
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of(), JavaFxTestSupport.onFx(() -> labels(editor)));
        assertEquals(List.of(), List.copyOf(Said.TEXTS));
    }

    @Test
    public void theyAreReadAgainWhenTheRepositoryIsFoundChanged() throws Exception {
        EditorDocument editor = show("a.txt");
        JavaFxTestSupport.onFx(() -> GitAnnotations.setShown(editor, true));
        until(() -> notes(editor).size() == 4 && notes(editor).get(1).startsWith(second.substring(0, 7)));
        // The last commit made again, as another: told of its repository, the lines say the new one.
        GitRefsTest.git(root, "commit", "--amend", "--quiet", "-m", "said otherwise");
        String amended = GitRefsTest.git(root, "rev-parse", "HEAD").strip();
        GitAnnotations.CHANGED.accept(temp.newFolder("another").toPath());
        Thread.sleep(GitAnnotations.DELAY_MILLIS + 300);
        assertTrue(JavaFxTestSupport.onFx(() -> notes(editor).get(1).startsWith(second.substring(0, 7))));
        GitAnnotations.CHANGED.accept(root);
        until(() -> notes(editor).get(1).equals(amended.substring(0, 7) + " Grace Hopper"));
    }

    @Test
    public void whoShowsThemIsToldWhenAViewBeginsOrStopsAndAFileGitDoesNotKeepIsSaidAndNotShown() throws Exception {
        Files.writeString(root.resolve("new.txt"), "new\n");
        EditorDocument editor = show("new.txt");
        List<String> told = new CopyOnWriteArrayList<>();
        Runnable listener = () -> told.add(String.valueOf(GitAnnotations.isShown(editor)));
        GitAnnotations.addListener(listener);
        try {
            JavaFxTestSupport.onFx(() -> GitAnnotations.setShown(editor, true));
            // Asked for, and taken back once git says it keeps no such file.
            until(() -> told.equals(List.of("true", "false")));
            assertFalse(JavaFxTestSupport.onFx(() -> GitAnnotations.isShown(editor)));
            assertEquals(1, Said.TEXTS.size());
            assertTrue(Said.TEXTS.get(0), Said.TEXTS.get(0).startsWith("new.txt cannot be annotated: "));
            // Asked for what it is already: nobody is told again.
            JavaFxTestSupport.onFx(() -> GitAnnotations.setShown(editor, false));
            assertEquals(2, told.size());
        } finally {
            GitAnnotations.removeListener(listener);
        }
        // What is no file has none to ask for.
        assertFalse(GitAnnotations.canShow((EditorDocument) null));
    }

    @Test
    public void theNotesAreOfTheLinesInACommitAndTheTextIsGivenToGitAsItWouldBeSaved() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        GitAnnotations.onCommit = null;
        List<LineNote> notes = GitAnnotations.notes(file, List.of(
                new GitBlame.Line("1234567890abcdef", "Ada Lovelace", java.time.Instant.ofEpochSecond(1_700_000_000L), "first"),
                new GitBlame.Line(null, "", null, ""),
                new GitBlame.Line("abcdef1234567890", "Grace Hopper", null, "second")));
        assertEquals(List.of(0, 2), notes.stream().map(LineNote::line).toList());
        assertEquals("1234567 Ada Lovelace", notes.get(0).text());
        assertTrue(notes.get(0).tooltip(), notes.get(0).tooltip().startsWith("1234567 first\nAda Lovelace, "));
        assertEquals("abcdef1 second\nGrace Hopper", notes.get(1).tooltip());
        // Only read, while nothing shows a commit.
        assertNull(notes.get(0).action());

        // With the line breaks the file has on disk: git would tell every line as changed otherwise.
        File windows = root.resolve("w.txt").toFile();
        Files.write(windows.toPath(), "one\r\ntwo\r\n".getBytes(StandardCharsets.UTF_8));
        assertArrayEquals("uno\r\ntwo\r\n".getBytes(StandardCharsets.UTF_8), GitAnnotations.asSaved("uno\ntwo\n", windows));
        // By what the editor says the line breaks are, where it does: of a file too large to be
        // read for them, and of one the user has changed them in.
        File unix = root.resolve("a.txt").toFile();
        assertArrayEquals("uno\r\ntwo\r\n".getBytes(StandardCharsets.UTF_8), GitAnnotations.asSaved("uno\ntwo\n", unix, "\r\n"));
        assertArrayEquals("uno\rtwo\r".getBytes(StandardCharsets.UTF_8), GitAnnotations.asSaved("uno\ntwo\n", unix, "\r"));
        assertArrayEquals("uno\ntwo\n".getBytes(StandardCharsets.UTF_8), GitAnnotations.asSaved("uno\ntwo\n", windows, "\n"));
        assertArrayEquals("uno\r\ntwo\r\n".getBytes(StandardCharsets.UTF_8), GitAnnotations.asSaved("uno\ntwo\n", windows, null));
        assertArrayEquals("uno\ntwo\n".getBytes(StandardCharsets.UTF_8),
                GitAnnotations.asSaved("uno\ntwo\n", root.resolve("a.txt").toFile()));
    }

    @Test
    public void showAnnotationsTogglesThemInTheSourceOfTheOneFileItIsOf() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        EditorDocument editor = show("a.txt");
        Tabs.OPEN.put(file, editor);
        AtomicReference<List<FileObject>> chosen = new AtomicReference<>(List.of(file));
        GitActions actions = new GitActions(() -> root, () -> { }, chosen::get, () -> { }, () -> { });
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> new GitMenuEntries(false, actions));

        JavaFxTestSupport.onFx(() -> {
            entries.lookAtTheRepository();
            assertFalse(entries.showAnnotations.isDisable());
            assertFalse(entries.showAnnotations.isSelected());
            assertNotNull(entries.showAnnotations.getGraphic());
            entries.showAnnotations.fire();
            // In the Source of its tab, which is brought there.
            assertEquals(List.of("a.txt source"), Tabs.ELEMENTS);
            assertTrue(actions.annotationsShown());
        });
        until(() -> notes(editor).size() == 4 && !notes(editor).get(0).isEmpty());

        // Chosen again, they are taken away: the entry is checked as the menu opens, and the tab is not asked for.
        JavaFxTestSupport.onFx(() -> {
            entries.showAnnotations.setSelected(false);
            entries.lookAtTheRepository();
            assertTrue(entries.showAnnotations.isSelected());
            entries.showAnnotations.fire();
            assertFalse(actions.annotationsShown());
            assertEquals(1, Tabs.ELEMENTS.size());
        });
        until(() -> labels(editor).isEmpty());

        // Of a folder and of more than one file there are none to show.
        Files.writeString(root.resolve("b.txt"), "b\n");
        for (List<FileObject> other : List.of(List.of(FileUtil.toFileObject(root.toFile())),
                List.of(file, FileUtil.toFileObject(root.resolve("b.txt").toFile())), List.<FileObject>of())) {
            chosen.set(other);
            JavaFxTestSupport.onFx(() -> {
                entries.lookAtTheRepository();
                assertTrue(entries.showAnnotations.isDisable());
                assertFalse(entries.showAnnotations.isSelected());
                actions.showAnnotations();
                assertEquals(1, Tabs.ELEMENTS.size());
                assertFalse(GitAnnotations.isShown(editor));
            });
        }

        // In an editor area whose tabs have no elements the file is opened as it is.
        chosen.set(List.of(file));
        Tabs.elements = false;
        JavaFxTestSupport.onFx(() -> {
            actions.showAnnotations();
            assertEquals(List.of("a.txt"), Tabs.FILES);
            assertTrue(GitAnnotations.isShown(file));
        });
        assertEquals(List.of(), List.copyOf(Said.TEXTS));
    }

    @Test
    public void theCommandOfTheBarIsOfTheOneFileSelectedAndSaysWhetherItsEditorShowsThem() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        EditorDocument editor = show("a.txt");
        Tabs.OPEN.put(file, editor);
        GitSelection selection = JavaFxTestSupport.onFx(() -> new GitSelection(GitRepositoryReads.getDefault()));
        try {
            GitCommand command = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.SHOW_ANNOTATIONS,
                    "Git.annotations.menu", GitIcons.ANNOTATE, () -> GitAnnotations.toggle(file),
                    selection.nothingToAnnotateProperty(), selection.annotatedProperty()));
            assertEquals("Show Annotations", command.getText());
            assertSame(selection.annotatedProperty(), command.selectedProperty());
            settle();
            assertTrue("nothing is selected", command.isDisabled());

            GitToolBarTest.Selected.CONTENT.set(List.of(file), null);
            settle();
            assertFalse(command.isDisabled());
            assertFalse(command.selectedProperty().getValue());

            // On from when it is asked for, and off when taken away: who shows them tells the bar.
            JavaFxTestSupport.onFx(command::run);
            settle();
            assertTrue(command.selectedProperty().getValue());

            // A folder has none; the file has them still when it is selected again.
            GitToolBarTest.Selected.CONTENT.set(List.of(FileUtil.toFileObject(root.toFile())), null);
            settle();
            assertTrue(command.isDisabled());
            assertFalse(command.selectedProperty().getValue());
            GitToolBarTest.Selected.CONTENT.set(List.of(file), null);
            settle();
            assertTrue(command.selectedProperty().getValue());

            JavaFxTestSupport.onFx(command::run);
            settle();
            assertFalse(command.selectedProperty().getValue());
            assertFalse(JavaFxTestSupport.onFx(() -> GitAnnotations.isShown(editor)));
        } finally {
            JavaFxTestSupport.onFx(selection::dispose);
        }
        // A command that does not toggle says nothing of it.
        assertNull(JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.SHOW_HISTORY, "Git.history.menu",
                GitIcons.SHOW_HISTORY, () -> { }, selection.unversionedProperty())).selectedProperty());
    }

    @Test
    public void aClickOnWhatALineSaysShowsItsCommitInTheHistoryOfTheFile() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        EditorDocument editor = show("a.txt");
        Tabs.OPEN.put(file, editor);
        GitHistoryElement history = JavaFxTestSupport.onFx(() -> {
            GitHistoryElement element = new GitHistoryElement(Lookups.fixed(file));
            Stage stage = new Stage();
            stage.setScene(new Scene((javafx.scene.Parent) element.getNode(), 800, 500));
            stage.show();
            return element;
        });
        // As a tab does: the History is read when it first comes to be shown.
        Tabs.showing = id -> {
            if (id.equals(GitHistoryElement.ID) && history.pane() == null) {
                history.componentOpened();
                history.componentShowing();
            }
        };
        try {
            JavaFxTestSupport.onFx(() -> GitAnnotations.setShown(editor, true));
            String ada = first.substring(0, 7) + " Ada Lovelace";
            String grace = second.substring(0, 7) + " Grace Hopper";
            until(() -> notes(editor).equals(List.of(ada, grace, ada, "")));

            // The older commit, which a History does not select of itself.
            JavaFxTestSupport.onFx(() -> click(editor, ada));
            assertEquals(List.of("a.txt " + GitHistoryElement.ID), Tabs.ELEMENTS);
            until(() -> first.equals(selectedIn(history)));
            // And in a History that is shown already, which is not told that it is shown.
            JavaFxTestSupport.onFx(() -> click(editor, grace));
            until(() -> second.equals(selectedIn(history)));
            // One it has not: what is selected stays.
            JavaFxTestSupport.onFx(() -> GitHistoryElement.show(file, "f".repeat(40)));
            settle();
            assertEquals(second, JavaFxTestSupport.onFx(() -> selectedIn(history)));
            // And who asked is told why nothing came of it.
            assertEquals(List.of("Commit fffffff is not among the commits found: search for more"), List.copyOf(Said.TEXTS));

            // Where the tab cannot show it, the History opens in a tab of its own.
            Tabs.elements = false;
            JavaFxTestSupport.onFx(() -> click(editor, ada));
            assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
            assertEquals(second, JavaFxTestSupport.onFx(() -> selectedIn(history)));
        } finally {
            JavaFxTestSupport.onFx(() -> {
                history.componentClosed();
                List.copyOf(GitHistoryViewTest.Content.OPENED).forEach(EditorDocument::dispose);
                GitHistoryViewTest.Content.OPENED.clear();
            });
        }
    }

    @Test
    public void theCommitAskedForIsSelectedAlsoWhereTheTabAnswersBeforeItsHistoryIsRead() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
        GitHistoryElement history = JavaFxTestSupport.onFx(() -> {
            GitHistoryElement element = new GitHistoryElement(Lookups.fixed(file));
            Stage stage = new Stage();
            stage.setScene(new Scene((javafx.scene.Parent) element.getNode(), 800, 500));
            stage.show();
            return element;
        });
        Tabs.answersFirst = true;
        Tabs.showing = id -> {
            if (history.pane() == null) {
                history.componentOpened();
                history.componentShowing();
            }
        };
        try {
            JavaFxTestSupport.onFx(() -> GitHistoryElement.show(file, first));
            until(() -> first.equals(selectedIn(history)));
            // Asked once: a History that is come back to is left as the user has it.
            JavaFxTestSupport.onFx(() -> {
                history.pane().table().select(history.pane().table().view().getRoot().getChildren().get(0).getValue());
                history.componentShowing();
            });
            settle();
            assertEquals(second, JavaFxTestSupport.onFx(() -> selectedIn(history)));
        } finally {
            JavaFxTestSupport.onFx(history::componentClosed);
        }
    }

    private static void click(EditorDocument editor, String text) {
        Label label = labels(editor).stream().filter(note -> note.getText().equals(text)).findFirst().orElseThrow();
        javafx.event.Event.fireEvent(label, new javafx.scene.input.MouseEvent(
                javafx.scene.input.MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, javafx.scene.input.MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null));
    }

    /** The id of the commit selected in {@code history}, or {@code null}. */
    private static String selectedIn(GitHistoryElement history) {
        GitHistoryPane pane = history.pane();
        return pane != null && pane.table().selected() instanceof HistoryRows.CommitRow row ? row.commit().id() : null;
    }

    /** Lets what was posted to the FX thread, and what that posted, run. */
    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            JavaFxTestSupport.onFx(() -> { });
        }
    }

    /** An editor of the file {@code name} of the repository, in a window. */
    private EditorDocument show(String name) throws Exception {
        return JavaFxTestSupport.onFx(() -> {
            EditorDocument editor = new EditorServiceImpl().createDocument(
                    FileUtil.toFileObject(root.resolve(name).toFile()));
            made.add(editor);
            Stage stage = new Stage();
            stage.setScene(new Scene((javafx.scene.Parent) editor.getNode(), 700, 400));
            stage.show();
            return editor;
        });
    }

    private static List<Label> labels(EditorDocument editor) {
        return editor.getNode().lookupAll(".line-note").stream().map(Label.class::cast)
                .sorted(java.util.Comparator.comparingDouble(label -> label.localToScene(0, 0).getY())).toList();
    }

    /** What the lines of {@code editor} say beside their numbers, from the top; empty for a line that says nothing. */
    private static List<String> notes(EditorDocument editor) {
        return labels(editor).stream().map(Label::getText).toList();
    }

    private static void until(BooleanSupplier reached) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end) {
            if (JavaFxTestSupport.onFx(reached::getAsBoolean)) {
                return;
            }
            Thread.sleep(30);
        }
        throw new AssertionError("not reached");
    }
}
