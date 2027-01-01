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
import org.netbeans.modules.nbfx.java.model.JavaFiles;
import org.netbeans.spi.nbfx.editor.BaseSyntaxDecorator;

import org.netbeans.api.nbfx.editor.LineDecoration;
import org.netbeans.api.nbfx.editor.MarkedDecoration;
import org.netbeans.api.nbfx.editor.TokenCategory;
import org.netbeans.spi.nbfx.editor.BaseLexDecorationProcessor;
import org.netbeans.modules.nbfx.java.editor.processor.lex.JavaLexDecorationProcessor;
import org.netbeans.modules.nbfx.java.editor.processor.semantics.JavaFileProcessor;
import org.netbeans.modules.nbfx.java.editor.processor.semantics.MarkOccurrencesProcessor;
import org.netbeans.modules.nbfx.java.editor.processor.semantics.JavaSourceContext;
import org.netbeans.api.nbfx.editor.TextPosResult;
import javafx.application.Platform;
import jfx.incubator.scene.control.richtext.Marker;
import jfx.incubator.scene.control.richtext.SyntaxDecorator;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.java.source.SourceUtils;

/**
 * A {@link SyntaxDecorator} extension that combines lex-based syntax highlighting
 * with Java semantic analysis (method name highlighting).
 * <p>This decorator produces decorated lines, one by one. Each line can have multiple decorations.
 * </p>
 * <p>Lex analysis tokenizes the full source and caches per-line results;
 * the cache is invalidated in {@link #handleChange} and lazily rebuilt on the next {@link #createRichParagraph} call.
 * </p>
 * <p>Java semantic analysis is scheduled in the background via {@link #analyzeInBackground}.
 * Java decorations are stored as {@link MarkedDecoration}s ({@link Marker}-based ranges)
 * that use auto-track across edits and don't require cache invalidation.
 * </p>
 * <p>When the caret moves, braces and mark-occurrences highlights are recomputed for the
 * new position, and stored as {@link MarkedDecoration}s.
 * </p>
 */
public class JavaSyntaxDecorator extends BaseSyntaxDecorator {

    private static final Logger LOG = Logger.getLogger(JavaSyntaxDecorator.class.getName());

    private static final Executor FX_EXECUTOR = Platform::runLater;

    /** Delay (ms) before re-running analysis without editing-line suppression. */
    private static final long DIAGNOSTIC_DELAY_MS = 1500;

    /** What analyses a snapshot of the text: the Java processor, or what a test puts in its place. */
    @FunctionalInterface
    interface Analysis {

        /**
         * @param snapshot the text to analyse, never {@code null}
         * @param editLine 0-based line being edited, or -1
         * @return what is found, when it is
         */
        CompletableFuture<List<TextPosResult>> process(JavaSourceContext.Snapshot snapshot, int editLine);
    }

    /** Threads debouncing the analyses of the open documents, whatever project they belong to. */
    private static final int SCHEDULER_THREADS =
            Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 2, 4);

    /**
     * Debounces the analyses of every open document. Several projects can be open at once, each
     * with several open files, so a single thread would make one document's delayed kick-off wait
     * for another's: a small bounded pool keeps them independent while still bounding the load
     * (the analyses themselves run on the common pool, this only starts them).
     */
    private static final ScheduledExecutorService SCHEDULED_EXECUTOR =
            Executors.newScheduledThreadPool(SCHEDULER_THREADS, new ThreadFactory() {
                private final AtomicInteger index = new AtomicInteger();

                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "diagnostic-delay-" + index.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                }
            });

    /**
     * Whether the file is analyzed beyond its tokens. A file that is on no disk and in no archive -
     * the text of an earlier revision shown by a diff - belongs to no project and has no class
     * path: its analysis would mark every name as unresolved.
     */
    private final boolean analyzable;
    private final JavaSourceContext context;
    private final Analysis analysis;
    /** Whether the java indexer is scanning: what is found meanwhile is of a class path that is not whole. */
    private final BooleanSupplier scanInProgress;
    private final long diagnosticDelayMs;
    private final MarkOccurrencesProcessor occurrencesProcessor;

    private List<MarkedDecoration> javaDecorations = List.of();

    /**
     * Currently running background Java analysis, canceled on each new change. Restarted both from
     * the FX thread and from the delayed re-analysis, hence volatile and only touched inside
     * {@link #restartJavaAnalysis}, which is synchronized so the cancel-then-restart is atomic.
     */
    private volatile CompletableFuture<?> javaAnalysisFuture;

    /**
     * Currently running background mark-occurrences analysis, canceled on each caret move.
     * Assigned by the scheduled kick-off and read on the FX thread, hence volatile.
     */
    private volatile CompletableFuture<?> occurrencesFuture;

    /** Pending debounced kick-off of the mark-occurrences analysis. */
    private ScheduledFuture<?> pendingOccurrences;

    /**
     * Whether a re-analysis is already registered for the end of the current classpath scan, so
     * repeated analyses during one scan don't stack up multiple registrations.
     */
    private final AtomicBoolean rescanScheduled = new AtomicBoolean();

    /** Whether the next analysis is the first one for this editor (grants the scan-start grace period). */
    private final AtomicBoolean firstAnalysis = new AtomicBoolean(true);

    /** Delay between a caret move and the start of the mark-occurrences analysis. */
    private static final long OCCURRENCES_DELAY_MS = 250;

    /** Interval between checks of the java indexer scan state. */
    private static final long SCAN_POLL_MS = 500;

    /** How many polls to wait for a scan to start before giving up */
    private static final int SCAN_START_GRACE_POLLS = 60;

    /** An edit, by the line it was made in: no two are the same one, also of the same line. */
    private static final class Edit {

        private final int line;

        Edit(int line) {
            this.line = line;
        }
    }

    /**
     * The last edit, whose line is left out of what is found, or {@code null} when no line is.
     * Taken back by the delayed re-analysis that was asked for it, and by no other: one that
     * starts as another edit is made leaves that one for the re-analysis to come.
     */
    private final AtomicReference<Edit> lastEdit = new AtomicReference<>();

    /** Pending delayed re-analysis without suppression, reset on each keystroke. */
    private ScheduledFuture<?> delayedAnalysis;

    /** How many delayed re-analyses have been asked for: each has its number. */
    private final AtomicInteger delayedAsked = new AtomicInteger();

    /**
     * The number of the delayed re-analysis that is still to start, {@code 0} when none is: until
     * it has started, the end of an analysis is not the end of what the marks wait for. Taken
     * back by the re-analysis itself as it starts, and not read from its {@link ScheduledFuture},
     * which is not done until it has returned - after an end it has asked for may be looked at.
     */
    private final AtomicInteger delayedPending = new AtomicInteger();

    /** How many analyses have been asked for: the last one is the one whose end counts. */
    private final AtomicInteger analysisRuns = new AtomicInteger();

    public JavaSyntaxDecorator(FileObject fo) {
        this(fo, null, SourceUtils::isScanInProgress, DIAGNOSTIC_DELAY_MS);
    }

    /**
     * @param fo the file
     * @param analysis what analyses the text; {@code null} for the Java processor
     * @param scanInProgress whether the java indexer is scanning
     * @param diagnosticDelayMs how long after an edit the text is analysed again, the line typed in included
     */
    JavaSyntaxDecorator(FileObject fo, Analysis analysis, BooleanSupplier scanInProgress, long diagnosticDelayMs) {
        super(fo);
        this.context = (JavaSourceContext) lexProcessor.context();
        this.analysis = analysis != null ? analysis : new JavaFileProcessor(context)::process;
        this.scanInProgress = scanInProgress;
        this.diagnosticDelayMs = diagnosticDelayMs;
        this.occurrencesProcessor = new MarkOccurrencesProcessor();
        // Nor a template of the configuration, which is of a disk once the user changed it.
        this.analyzable = (FileUtil.toFile(fo) != null || FileUtil.getArchiveFile(fo) != null)
                && !JavaFiles.isOfConfiguration(fo);
    }

    @Override
    protected BaseLexDecorationProcessor getLexProcessor(FileObject fo) {
        return new JavaLexDecorationProcessor(new JavaSourceContext(fo));
    }

    @Override
    public String getLineCommentPrefix() {
        return "//";
    }

    @Override
    protected List<LineDecoration> lineDecorations(int index, String text) {
        List<LineDecoration> lexDecorations = lexProcessor.getLineDecorations(index);

        // Brace-match and mark-occurrence decorations for this line (overlay)
        List<LineDecoration> caretOverlays = caretOverlays(index, text.length());

        // Java decorations for this line (Markers already have up-to-date positions)
        List<LineDecoration> allJavaDecs = javaDecorations.stream()
                .filter(md -> md.touchesLine(index))
                .map(md -> md.toLineLocal(index, text.length()))
                .sorted(Comparator.comparingInt(LineDecoration::start))
                .toList();

        // Separate squiggly overlays (errors/warnings) from text-style decorations
        // so squiggly decorations don't cut into keyword/identifier coloring.
        List<LineDecoration> javaTextDecs = new ArrayList<>();
        List<LineDecoration> squigglyDecs = new ArrayList<>();
        for (LineDecoration dec : allJavaDecs) {
            if (dec.style() != null && dec.style().startsWith(TokenCategory.SQUIGGLY_PREFIX)) {
                squigglyDecs.add(dec);
            } else {
                javaTextDecs.add(dec);
            }
        }

        // Merge lex + Java text decorations (java takes precedence on overlap)
        List<LineDecoration> merged = LineDecoration.mergeDecorations(javaTextDecs, lexDecorations);

        // Clip overlapping squiggly decorations so no two underlines overlap
        squigglyDecs = clipOverlappingSquigglies(squigglyDecs);

        // Append brace, occurrence and squiggly overlays
        List<LineDecoration> results = new ArrayList<>(merged.size() +
                caretOverlays.size() + squigglyDecs.size());
        results.addAll(merged);
        results.addAll(caretOverlays);
        results.addAll(squigglyDecs);
        return results;
    }

    @Override
    public void handleChange(CodeTextModel m, TextPos start, TextPos end, int charsTop, int linesAdded, int charsBottom) {
        // Invalidate lex cache and source context, and drop the braces and
        // mark-occurrences highlights (re-computed on the next caret update)
        super.handleChange(m, start, end, charsTop, linesAdded, charsBottom);
        cancelPendingOccurrences();

        // Record the line being edited so diagnostics on it can be suppressed
        lastEdit.set(new Edit(start.index()));
    }

    /**
     * Schedules a mark-occurrences analysis for the current caret position.
     */
    @Override
    public void updateOccurrencesInBackground(CodeTextModel model, TextPos caret) {
        if (model == null || caret == null || !analyzable) {
            return;
        }
        // cancel any pending or running request.
        cancelPendingOccurrences();

        ensureSource(model);
        JavaSourceContext.Snapshot snapshot = context.snapshot();
        if (snapshot == null) {
            clearOccurrences(model);
            return;
        }

        int[] lineStarts = snapshot.lineStarts();
        int caretIndex = caret.index();
        int lineStart = caretIndex < lineStarts.length ? lineStarts[caretIndex] : snapshot.source().length();
        final int caretOffset = lineStart + caret.offset();
        final int expectedLineCount = model.size();
        final String capturedSource = snapshot.source();

        pendingOccurrences = SCHEDULED_EXECUTOR.schedule(() -> {
            CompletableFuture<List<TextPosResult>> f = occurrencesProcessor.process(snapshot, caretOffset);
            occurrencesFuture = f.thenAcceptAsync(list -> {
                // Discard invalid results if the model changed in the meantime.
                if (model.size() != expectedLineCount || !capturedSource.equals(context.source())) {
                    return;
                }
                applyOccurrenceDecorations(model, TextPosResult.toMarkedDecorations(list, model));
            }, FX_EXECUTOR);
        }, OCCURRENCES_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Clears any active mark-occurrences highlights and refreshes the previously
     * affected paragraphs.
     */
    @Override
    public void clearOccurrences(CodeTextModel model) {
        cancelPendingOccurrences();
        super.clearOccurrences(model);
    }

    private void cancelPendingOccurrences() {
        ScheduledFuture<?> pending = pendingOccurrences;
        if (pending != null) {
            pending.cancel(false);
            pendingOccurrences = null;
        }
        CompletableFuture<?> running = occurrencesFuture;
        if (running != null && !running.isDone()) {
            running.cancel(true);
        }
    }

    /**
     * Triggers a background Java semantic analysis of the full source.
     * Call this after the model content has been set, and after successive edits.
     */
    @Override
    public void analyzeInBackground(CodeTextModel model) {
        if (!analyzable) {
            return;
        }
        Edit edit = lastEdit.get();
        // After a typing pause, re-run analysis without suppression so that
        // real errors on the edited line become visible.
        if (edit != null) {
            ScheduledFuture<?> prev = delayedAnalysis;
            if (prev != null) {
                prev.cancel(false);
            }
            // Said before the analysis of now is asked for: its end is not the last word.
            final int delayed = delayedAsked.incrementAndGet();
            delayedPending.set(delayed);
            delayedAnalysis = SCHEDULED_EXECUTOR.schedule(() -> {
                if (delayed != delayedAsked.get()) {
                    // Too late to be given up, and another was asked for: that one is of the text as it is.
                    return;
                }
                lastEdit.compareAndSet(edit, null);
                // Started: from here on the end that counts is that of the analysis it asks for.
                delayedPending.compareAndSet(delayed, 0);
                restartJavaAnalysis(model, -1);
            }, diagnosticDelayMs, TimeUnit.MILLISECONDS);
        }
        restartJavaAnalysis(model, edit == null ? -1 : edit.line);
    }

    private synchronized void restartJavaAnalysis(CodeTextModel model, int editLine) {
        // What is under way is of the text as it was: given up, and its end counts for nothing.
        if (javaAnalysisFuture != null && !javaAnalysisFuture.isDone()) {
            javaAnalysisFuture.cancel(true);
        }
        // The marks say that the text is being analysed until the last analysis asked for ends:
        // each has its number, also one that has nothing to analyse or fails to start.
        final int run = analysisRuns.incrementAndGet();
        CompletableFuture<List<TextPosResult>> started;
        final int expectedLineCount;
        try {
            ensureSource(model);
            JavaSourceContext.Snapshot snapshot = context.snapshot();
            if (snapshot == null) {
                // Nothing to analyse, and nothing wrong in it: what was found before is of a text that is gone.
                FX_EXECUTOR.execute(() -> {
                    if (run == analysisRuns.get() && !javaDecorations.isEmpty()) {
                        javaDecorations = List.of();
                        applyDiagnostics(List.of());
                    }
                    analysisEnded(run);
                });
                return;
            }
            expectedLineCount = model.size();
            onFx(() -> setAnalyzing(true));

            // Diagnostics computed while the java indexer is still scanning see an incomplete
            // classpath and report spurious "cannot find symbol" errors: re-run once the scan ends.
            rerunWhenScanFinishes(model);

            started = analysis.process(snapshot, editLine);
        } catch (RuntimeException | Error ex) {
            // It never started: it has ended all the same, or the marks would wait for it for good.
            // Whatever it failed with - a class that is not found, a source too deep for the stack.
            LOG.log(Level.WARNING, "Could not start the java analysis of " + context.fileObject().getNameExt(), ex);
            FX_EXECUTOR.execute(() -> analysisEnded(run));
            if (ex instanceof VirtualMachineError fatal && !(ex instanceof StackOverflowError)) {
                // Out of memory, or the machine itself: not for here to keep to itself.
                throw fatal;
            }
            return;
        }

        javaAnalysisFuture = started
                .thenAcceptAsync(analysisResults -> {
                    // Discard stale results: another analysis has been asked for since, or the model changed
                    if (run != analysisRuns.get() || model.size() != expectedLineCount) {
                        return;
                    }
                    List<MarkedDecoration> newDecorations = TextPosResult.toMarkedDecorations(analysisResults, model);
                    if (MarkedDecoration.sameDecorations(newDecorations, javaDecorations)) {
                        return; // nothing changed, skip re-render
                    }
                    javaDecorations = newDecorations;
                    // The errors and warnings are marks of the document too, for the gutter and the tooltips.
                    applyDiagnostics(newDecorations.stream()
                            .filter(md -> md.style().startsWith(TokenCategory.SQUIGGLY_PREFIX))
                            .toList());
                    model.fireStyleChangeEvent(TextPos.ZERO, model.getDocumentEnd());
                }, FX_EXECUTOR)
                // However it ended - with marks, with the same ones, given up or failed.
                .whenCompleteAsync((_, _) -> analysisEnded(run), FX_EXECUTOR);
    }

    /**
     * The analysis {@code run} has ended: the text is no longer being analysed, unless another
     * has been asked for since, or one is to come when the typing stops - what there is until
     * then leaves out the line being typed in, and is not what the text has.
     */
    private void analysisEnded(int run) {
        if (run == analysisRuns.get() && delayedPending.get() == 0) {
            setAnalyzing(false);
        }
    }

    private static void onFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            FX_EXECUTOR.execute(action);
        }
    }

    /**
     * Re-analysis to run once the java indexer finishes scanning, to reevaluate files already opened.
     * Polls {@link SourceUtils#isScanInProgress()} and covers the case where the scan has
     * not started yet because the owning project is still being opened in the background.
     */
    private void rerunWhenScanFinishes(CodeTextModel model) {
        boolean first = firstAnalysis.compareAndSet(true, false);
        if (!first && !scanInProgress.getAsBoolean()) {
            return; // after the initial open, only re-run when a scan is actually running
        }
        if (!rescanScheduled.compareAndSet(false, true)) {
            return;
        }
        pollScanState(model, scanInProgress.getAsBoolean(), 0);
    }

    private void pollScanState(CodeTextModel model, boolean scanSeen, int polls) {
        SCHEDULED_EXECUTOR.schedule(() -> {
            if (scanInProgress.getAsBoolean()) {
                pollScanState(model, true, polls + 1);
            } else if (scanSeen) {
                // The scan just finished: rebuild the classpath (the project is now fully
                // opened and indexed) and re-run the analysis once.
                rescanScheduled.set(false);
                LOG.log(Level.FINE, "Scan finished, re-running java analysis for {0}",
                        new Object[]{context.fileObject().getNameExt()});
                context.refreshClasspath();
                FX_EXECUTOR.execute(() -> restartJavaAnalysis(model, -1));
            } else if (polls < SCAN_START_GRACE_POLLS) {
                // No scan observed yet: give the project opening some time to trigger one
                pollScanState(model, false, polls + 1);
            } else {
                rescanScheduled.set(false);
            }
        }, SCAN_POLL_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Clips overlapping squiggly decorations so that no two wavy underlines
     * cover the same character range.  When decorations overlap, errors
     * (higher severity) take priority over warnings.
     */
    private static List<LineDecoration> clipOverlappingSquigglies(List<LineDecoration> sorted) {
        if (sorted.size() <= 1) {
            return sorted;
        }
        // Sort by start, then errors before warnings at the same start position
        String errorStyle = TokenCategory.ERROR.style();
        List<LineDecoration> work = new ArrayList<>(sorted);
        work.sort(Comparator.comparingInt(LineDecoration::start)
                .thenComparing(d -> errorStyle.equals(d.style()) ? 0 : 1));

        List<LineDecoration> result = new ArrayList<>();
        result.add(work.getFirst());
        for (int i = 1; i < work.size(); i++) {
            LineDecoration prev = result.getLast();
            LineDecoration curr = work.get(i);
            if (curr.start() < prev.end()) {
                // Overlap: clip current to start after previous
                if (curr.end() > prev.end()) {
                    result.add(new LineDecoration(prev.end(), curr.end(), curr.style()));
                }
                // else fully contained – skip
            } else {
                result.add(curr);
            }
        }
        return result;
    }
}
