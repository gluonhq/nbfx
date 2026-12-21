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
import java.util.function.Consumer;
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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        MockServices.setServices(Said.class);
        Said.TEXTS.clear();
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
        GitAnnotations.onCommit = null;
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
        JavaFxTestSupport.onFx(() -> {
            Label ofGrace = labels(editor).stream().filter(label -> label.getText().equals(grace)).findFirst().orElseThrow();
            javafx.event.Event.fireEvent(ofGrace, new javafx.scene.input.MouseEvent(
                    javafx.scene.input.MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, javafx.scene.input.MouseButton.PRIMARY, 1,
                    false, false, false, false, false, false, false, true, false, true, null));
        });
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
        assertFalse(GitAnnotations.canShow(null));
    }

    @Test
    public void theNotesAreOfTheLinesInACommitAndTheTextIsGivenToGitAsItWouldBeSaved() throws Exception {
        FileObject file = FileUtil.toFileObject(root.resolve("a.txt").toFile());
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
        assertArrayEquals("uno\ntwo\n".getBytes(StandardCharsets.UTF_8),
                GitAnnotations.asSaved("uno\ntwo\n", root.resolve("a.txt").toFile()));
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
