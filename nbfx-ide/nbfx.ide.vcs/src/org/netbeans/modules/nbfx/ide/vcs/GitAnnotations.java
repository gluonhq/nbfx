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
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.LineNote;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Show Annotations, as in NetBeans: who changed each line of a file last, and in which commit,
 * beside the line numbers of its Source - the {@linkplain EditorDocument#setLineNotes notes} of
 * the view they are asked for. A line says the start of the id of its commit and its author,
 * and the rest of it to who points at it: the first line of the message, and when it was
 * written. A line that is in no commit - new, or changed since - says nothing.
 * <p>
 * Read off the FX thread ({@link GitBlame}), of the text as it is in the editor, saved or not;
 * and read again, a moment after the last key, as the text is typed in, and when the repository
 * is found changed - a commit was made. A file git does not keep, or one in no working tree,
 * cannot be annotated: that is said in the status bar, and nothing is shown. A click on what a
 * line says shows its commit in the History of the file, in its tab.
 * <p>
 * To be used on the JavaFX Application Thread.
 *
 * @since 1.12
 */
final class GitAnnotations {

    /** Two at a time: the files of two tabs do not wait for one another. */
    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-annotations", 2);
    /** How long after the last change of the text it is read again. */
    static final int DELAY_MILLIS = 500;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault());
    /** The views that show them; let go of with their documents. */
    private static final Map<EditorDocument, Shown> SHOWN = new WeakHashMap<>();
    /** Told, on the FX thread, when a view begins to show them or stops. */
    private static final List<Runnable> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static boolean followingRepositories;
    /**
     * What a click on the annotation of a line does with the file and the id of the commit;
     * {@code null} for nothing, and the annotations are then only read.
     */
    static volatile BiConsumer<FileObject, String> onCommit = GitHistoryElement::show;
    /** The Source among the elements of a tab, as the editor area names it. */
    private static final String SOURCE = "source";

    private GitAnnotations() {
    }

    /** Whether the annotations of {@code document} can be asked for: it is the editor of a file on disk. */
    static boolean canShow(EditorDocument document) {
        return document != null && canShow(document.getFileObject());
    }

    /** Whether the annotations of {@code file} can be asked for: it is a file on disk. */
    static boolean canShow(FileObject file) {
        return file != null && file.isData() && FileUtil.toFile(file) != null;
    }

    /** Whether the editor of {@code file} shows them, or is about to; not that of a file that is not open. */
    static boolean isShown(FileObject file) {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        return content != null && file != null && isShown(content.documentForFile(file));
    }

    /**
     * Show Annotations, which toggles: shows them in the editor of {@code file}, opened and
     * brought to its Source if it is not there, or takes them away from it. Must run on the
     * JavaFX Application Thread.
     */
    static void toggle(FileObject file) {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        if (content == null || !canShow(file)) {
            return;
        }
        EditorDocument open = content.documentForFile(file);
        if (isShown(open)) {
            setShown(open, false);
            return;
        }
        // Where they are seen: the Source, also of a tab that shows its History.
        content.openElement(file, SOURCE, there -> {
            if (!there) {
                content.openFile(file, null);
            }
            EditorDocument editor = content.documentForFile(file);
            if (editor != null) {
                setShown(editor, true);
            }
        });
    }

    /** Whether {@code document} shows them, or is about to. */
    static boolean isShown(EditorDocument document) {
        return document != null && SHOWN.containsKey(document);
    }

    /** Shows the annotations in {@code document}, or takes them away. Nothing for one that cannot show them. */
    static void setShown(EditorDocument document, boolean shown) {
        if (shown == isShown(document) || shown && !canShow(document)) {
            return;
        }
        if (shown) {
            Shown made = new Shown(document);
            SHOWN.put(document, made);
            if (!followingRepositories) {
                followingRepositories = true;
                GitStatusCache.getDefault().addRepositoryListener(CHANGED);
            }
            made.following = document.textVersionProperty().subscribe((was, now) -> made.readSoon());
            made.read();
        } else {
            SHOWN.remove(document).close();
            document.setLineNotes(List.of());
        }
        LISTENERS.forEach(Runnable::run);
    }

    /** Has {@code listener} told, on the FX thread, when a view begins to show them or stops. */
    static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    /** Told off the FX thread, when the state of the files of a repository is read and has changed. */
    static final Consumer<Path> CHANGED = root -> Platform.runLater(() -> {
        for (Shown shown : List.copyOf(SHOWN.values())) {
            // Of that repository; of any, when which folder is in which was found to be otherwise.
            if (root == null || root.equals(shown.root)) {
                shown.readSoon();
            }
        }
    });

    /** The notes for {@code lines}: one for each that is in a commit. */
    static List<LineNote> notes(FileObject file, List<GitBlame.Line> lines) {
        List<LineNote> notes = new ArrayList<>();
        BiConsumer<FileObject, String> opener = onCommit;
        for (int i = 0; i < lines.size(); i++) {
            GitBlame.Line line = lines.get(i);
            if (line.committed()) {
                String id = GitHistory.shortId(line.commit());
                String said = NbBundle.getMessage(GitAnnotations.class, line.when() == null
                        ? "Git.annotations.tooltip.undated" : "Git.annotations.tooltip", id, line.summary(), line.author(),
                        line.when() == null ? "" : DATE.format(line.when()));
                notes.add(new LineNote(i, NbBundle.getMessage(GitAnnotations.class, "Git.annotations.note", id,
                        line.author()), said, opener == null ? null : () -> opener.accept(file, line.commit())));
            }
        }
        return notes;
    }

    /**
     * {@code text}, with a {@code \n} for each line break as an editor gives it, in the bytes the
     * file at {@code onDisk} would be saved as: in its charset, and with the line breaks it has
     * on disk, so that git tells a line that was not touched as the same.
     */
    static byte[] asSaved(String text, File onDisk) {
        Charset charset = GitDiff.workingCharset(onDisk.toPath());
        boolean windows = false;
        try {
            if (onDisk.isFile() && onDisk.length() <= GitDiff.MOST_BYTES) {
                windows = new String(Files.readAllBytes(onDisk.toPath()), StandardCharsets.ISO_8859_1).contains("\r\n");
            }
        } catch (IOException | RuntimeException unread) {
            // As the editor has it.
        }
        return (windows ? text.replace("\n", "\r\n") : text).getBytes(charset);
    }

    /** A view that shows them. */
    private static final class Shown {

        /** Not kept by this: it is what keeps this. */
        private final WeakReference<EditorDocument> document;
        private final FileObject file;
        /** Counts what is asked: what an earlier read finds is no longer wanted. */
        private final AtomicLong asked = new AtomicLong();
        private final RequestProcessor.Task soon = RP.create(() -> Platform.runLater(this::read));
        private Subscription following = Subscription.EMPTY;
        /** The working tree of the file, once it is read; {@code null} until then. */
        private volatile Path root;
        private volatile boolean closed;

        Shown(EditorDocument document) {
            this.document = new WeakReference<>(document);
            this.file = document.getFileObject();
        }

        void readSoon() {
            if (!closed) {
                soon.schedule(DELAY_MILLIS);
            }
        }

        /** Reads who changed the lines of the text as it is now, and shows it unless asked again meanwhile. */
        void read() {
            EditorDocument view = document.get();
            if (closed || view == null) {
                return;
            }
            long request = asked.incrementAndGet();
            // As it is typed, where that is not what is on disk.
            OpenSources open = Lookup.getDefault().lookup(OpenSources.class);
            String typed = view.isModified() && open != null ? open.textOf(file) : null;
            BooleanSupplier cancelled = () -> closed || asked.get() != request;
            RP.post(() -> {
                List<GitBlame.Line> lines = null;
                String failure = null;
                try {
                    File onDisk = FileUtil.toFile(file);
                    GitHistoryView.Scope scope = onDisk == null ? null : GitHistoryView.scopeOf(onDisk, null);
                    if (scope == null) {
                        failure = NbBundle.getMessage(GitAnnotations.class, "Git.annotations.noRepository");
                    } else {
                        root = scope.root();
                        lines = GitBlame.read(scope.root(), scope.path(), typed == null ? null : asSaved(typed, onDisk),
                                cancelled);
                    }
                } catch (CancellationException ex) {
                    return;
                } catch (IOException | RuntimeException ex) {
                    failure = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                }
                List<GitBlame.Line> found = lines;
                String failed = failure;
                Platform.runLater(() -> {
                    EditorDocument shown = document.get();
                    if (cancelled.getAsBoolean() || shown == null) {
                        return;
                    }
                    if (found == null) {
                        // Not left on, with nothing to show: said, and taken away.
                        say(NbBundle.getMessage(GitAnnotations.class, "Git.annotations.failed", file.getNameExt(), failed));
                        setShown(shown, false);
                    } else {
                        shown.setLineNotes(notes(file, found));
                    }
                });
            });
        }

        void close() {
            closed = true;
            asked.incrementAndGet();
            soon.cancel();
            following.unsubscribe();
        }
    }

    private static void say(String text) {
        StatusMessageService status = Lookup.getDefault().lookup(StatusMessageService.class);
        if (status != null) {
            status.setMessage(text);
        }
    }
}
