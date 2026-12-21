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
package org.netbeans.modules.nbfx.java.editor.codearea;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.java.classpath.ClassPath;
import org.netbeans.api.java.source.ClasspathInfo;
import org.netbeans.api.nbfx.editor.EditorMark;
import org.netbeans.api.nbfx.editor.TextPosResult;
import org.netbeans.api.nbfx.editor.TokenCategory;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.java.model.SourceAnalysis;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.filesystems.LocalFileSystem;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Verifies when the marks of a Java source say that its text is being analysed: from when an
 * analysis is asked for until the last one asked for has ended - with marks, with none, failed,
 * given up, never started or with nothing to analyse - and not before the one that is to come
 * when the typing stops. The analysis itself is the test's: a future it ends when it wants.
 */
public class JavaSyntaxDecoratorTest {

    private static final String SOURCE = "class A {\n    int x\n}\n";

    /** Long enough for an analysis to be ended, and looked at, before the delayed one starts. */
    private static final long TYPING_PAUSE_MS = 1000;

    /** The analyses asked for, in order: each is ended by the test. */
    private final List<CompletableFuture<List<TextPosResult>>> asked = new CopyOnWriteArrayList<>();
    /** The line left out of each of them. */
    private final List<Integer> editLines = new CopyOnWriteArrayList<>();
    /** What starting an analysis fails with, when it is to fail. */
    private volatile Throwable refused;

    private File folder;
    private FileObject file;
    private CodeTextModel model;

    @Before
    public void aSourceOnDisk() throws Exception {
        MockServices.setServices(NoProject.class);
        // A file that is on no disk is not analysed beyond its tokens.
        folder = Files.createTempDirectory("java-decorator").toFile();
        Files.writeString(folder.toPath().resolve("A.java"), SOURCE, StandardCharsets.UTF_8);
        LocalFileSystem disk = new LocalFileSystem();
        disk.setRootDirectory(folder);
        file = disk.findResource("A.java");
        model = JavaFxTestSupport.onFx(() -> {
            CodeTextModel made = new CodeTextModel();
            made.replace(null, TextPos.ZERO, made.getDocumentEnd(), SOURCE);
            return made;
        });
    }

    @After
    public void noSource() {
        MockServices.setServices();
        new File(folder, "A.java").delete();
        folder.delete();
    }

    @Test
    public void theTextIsBeingAnalysedFromWhenItIsAskedForUntilItEnds() throws Exception {
        JavaSyntaxDecorator decorator = decorator(0);
        assertFalse(analyzing(decorator));
        JavaFxTestSupport.onFx(() -> {
            decorator.analyzeInBackground(model);
            assertTrue(decorator.marks().isAnalyzing());
        });
        assertEquals(List.of(-1), editLines);
        settle();
        assertTrue(analyzing(decorator));

        asked.get(0).complete(List.of(error()));
        await(() -> !decorator.marks().isAnalyzing());
        // Its marks are there by the time it is said to have ended.
        assertEquals(List.of(EditorMark.Kind.ERROR), kinds(decorator));
    }

    @Test
    public void onlyTheEndOfTheLastAnalysisAskedForCounts() throws Exception {
        JavaSyntaxDecorator decorator = decorator(0);
        JavaFxTestSupport.onFx(() -> {
            decorator.analyzeInBackground(model);
            decorator.analyzeInBackground(model);
        });
        assertEquals(2, asked.size());

        // The first speaks late: it is of the text as it was, and neither its end nor its marks count.
        asked.get(0).complete(List.of(error()));
        settle();
        assertTrue(analyzing(decorator));
        assertEquals(List.of(), kinds(decorator));

        asked.get(1).complete(List.of());
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(List.of(), kinds(decorator));
    }

    @Test
    public void anAnalysisThatFailsOrIsGivenUpHasEnded() throws Exception {
        JavaSyntaxDecorator decorator = decorator(0);
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        asked.get(0).completeExceptionally(new IllegalStateException("the analysis failed"));
        await(() -> !decorator.marks().isAnalyzing());

        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        asked.get(1).cancel(true);
        await(() -> !decorator.marks().isAnalyzing());
    }

    @Test
    public void anAnalysisThatCannotStartHasEnded() throws Exception {
        JavaSyntaxDecorator decorator = decorator(0);
        // One is under way when the next cannot start.
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));

        refused = new IllegalStateException("the analysis cannot start");
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(1, asked.size());

        // What was under way was given up for it: it does not speak for the text any more.
        asked.get(0).complete(List.of(error()));
        settle();
        assertFalse(analyzing(decorator));
        assertEquals(List.of(), kinds(decorator));

        // Nor does the compiler that fails one of its own assertions leave the marks waiting.
        refused = new AssertionError("the compiler did not expect that");
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        await(() -> !decorator.marks().isAnalyzing());

        // Nor one that fails with any other error: a source too deep for the stack of the
        // compiler, as one is under way.
        refused = null;
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        refused = new StackOverflowError();
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(2, asked.size());

        // What the machine itself fails with is not kept here; the marks do not wait for it either.
        refused = null;
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        refused = new OutOfMemoryError("as if there were no memory left");
        Throwable[] thrown = new Throwable[1];
        JavaFxTestSupport.onFx(() -> {
            try {
                decorator.analyzeInBackground(model);
            } catch (OutOfMemoryError ex) {
                thrown[0] = ex;
            }
        });
        assertTrue(thrown[0] instanceof OutOfMemoryError);
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(3, asked.size());

        // And the next one that starts is waited for as any other.
        refused = null;
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        asked.get(3).complete(List.of());
        await(() -> !decorator.marks().isAnalyzing());
    }

    @Test
    public void aTextWithNothingToAnalyseEndsTheAnalysisUnderWay() throws Exception {
        JavaSyntaxDecorator decorator = decorator(0);
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        asked.get(0).complete(List.of(error()));
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(List.of(EditorMark.Kind.ERROR), kinds(decorator));

        // Another is under way when the text is emptied.
        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertTrue(analyzing(decorator));
        JavaFxTestSupport.onFx(() -> {
            model.replace(null, TextPos.ZERO, model.getDocumentEnd(), "");
            decorator.handleChange(model, TextPos.ZERO, TextPos.ZERO, 0, 0, 0);
            decorator.analyzeInBackground(model);
        });
        // Nothing is asked to be analysed; the text is not being analysed, and has no errors.
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(2, asked.size());
        assertEquals(List.of(), kinds(decorator));

        // What was under way speaks late, of a text that is gone.
        asked.get(1).complete(List.of(error()));
        settle();
        assertFalse(analyzing(decorator));
        assertEquals(List.of(), kinds(decorator));
    }

    @Test
    public void theTextIsStillBeingAnalysedUntilTheLineTypedInIsLookedAtToo() throws Exception {
        JavaSyntaxDecorator decorator = decorator(TYPING_PAUSE_MS);
        JavaFxTestSupport.onFx(() -> {
            // Typed in the second line: what is found on it is left out until the typing stops.
            decorator.handleChange(model, TextPos.ofLeading(1, 9), TextPos.ofLeading(1, 9), 0, 0, 0);
            decorator.analyzeInBackground(model);
        });
        assertEquals(List.of(1), editLines);
        asked.get(0).complete(List.of());
        settle();
        // It ended, and is not the last word: the one of the whole text is to come.
        assertTrue(analyzing(decorator));

        awaitOffFx(() -> asked.size() == 2);
        assertEquals(List.of(1, -1), editLines);
        settle();
        assertTrue(analyzing(decorator));
        asked.get(1).complete(List.of(error()));
        await(() -> !decorator.marks().isAnalyzing());
        assertEquals(List.of(EditorMark.Kind.ERROR), kinds(decorator));
    }

    @Test
    public void anEditMadeAsTheDelayedAnalysisOfAnotherStartsIsNotForgotten() throws Exception {
        JavaSyntaxDecorator decorator = decorator(TYPING_PAUSE_MS);
        JavaFxTestSupport.onFx(() -> {
            decorator.handleChange(model, TextPos.ofLeading(1, 9), TextPos.ofLeading(1, 9), 0, 0, 0);
            decorator.analyzeInBackground(model);
            // Made, and not analysed yet when the one that waited for the typing to stop starts.
            decorator.handleChange(model, TextPos.ofLeading(2, 0), TextPos.ofLeading(2, 0), 0, 0, 0);
        });
        awaitOffFx(() -> asked.size() == 2);
        assertEquals(List.of(1, -1), editLines);

        JavaFxTestSupport.onFx(() -> decorator.analyzeInBackground(model));
        assertEquals("its line is left out", List.of(1, -1, 2), editLines);
        // And looked at when the typing stops.
        awaitOffFx(() -> asked.size() == 4);
        assertEquals(List.of(1, -1, 2, -1), editLines);
    }

    // --- Helpers ---------------------------------------------------------------------------------

    /** The source of no project, with nothing on its class path: the one of the IDE asks the projects. */
    public static final class NoProject implements SourceAnalysis {

        @Override
        public FileObject inMemoryFile(FileObject original, String text) throws IOException {
            FileObject copy = FileUtil.createMemoryFileSystem().getRoot().createData(original.getNameExt());
            try (OutputStream out = copy.getOutputStream()) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return copy;
        }

        @Override
        public ClasspathInfo classpath(FileObject owner) {
            return ClasspathInfo.create(ClassPath.EMPTY, ClassPath.EMPTY, ClassPath.EMPTY);
        }
    }

    /** A decorator whose analyses are the futures of {@link #asked}, re-analysing {@code typingPauseMs} after an edit. */
    private JavaSyntaxDecorator decorator(long typingPauseMs) throws InterruptedException {
        return JavaFxTestSupport.onFx(() -> new JavaSyntaxDecorator(file, (snapshot, editLine) -> {
            Throwable failure = refused;
            if (failure instanceof Error error) {
                throw error;
            }
            if (failure instanceof RuntimeException exception) {
                throw exception;
            }
            CompletableFuture<List<TextPosResult>> future = new CompletableFuture<>();
            editLines.add(editLine);
            asked.add(future);
            return future;
        }, () -> false, typingPauseMs));
    }

    /** An error over the {@code x} of the second line. */
    private static TextPosResult error() {
        return TextPosResult.from(18, 19, new int[] {0, 10, 20}, TokenCategory.ERROR.style(), "';' expected");
    }

    private static boolean analyzing(JavaSyntaxDecorator decorator) throws InterruptedException {
        return JavaFxTestSupport.onFx(() -> decorator.marks().isAnalyzing());
    }

    private static List<EditorMark.Kind> kinds(JavaSyntaxDecorator decorator) throws InterruptedException {
        return JavaFxTestSupport.onFx(() -> decorator.marks().all().stream().map(EditorMark::kind).toList());
    }

    /** Lets what an analysis that ended has queued on the JavaFX thread run: its marks, and then its end. */
    private static void settle() throws InterruptedException {
        for (int i = 0; i < 4; i++) {
            JavaFxTestSupport.onFx(() -> { });
        }
    }

    /** Waits until {@code condition} holds on the JavaFX thread. */
    private static void await(BooleanSupplier condition) throws InterruptedException {
        awaitOffFx(() -> {
            try {
                return JavaFxTestSupport.onFx(condition::getAsBoolean);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        });
    }

    private static void awaitOffFx(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue("timed out waiting", System.nanoTime() < deadline);
            Thread.sleep(20);
        }
    }
}
