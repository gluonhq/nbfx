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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.editor.EditorDocument;

/**
 * The editors a diff shown alone keeps though it does not show them any more: of a side that gave
 * way to another while it had edits not saved, which would be lost with the last editor of the
 * file. Each is kept until it is saved - here, or in another editor of its file: it has nothing
 * more to keep then, and what is typed in that editor later is not this diff's to save - shown
 * again, or the diff is closed. Used on the JavaFX Application Thread.
 */
final class KeptEditors {

    private static final Logger LOG = Logger.getLogger(KeptEditors.class.getName());

    private final List<EditorDocument> kept = new ArrayList<>();
    private final Map<EditorDocument, Subscription> watched = new IdentityHashMap<>();
    private final Runnable changed;

    /** @param changed run when an editor is kept or released, or one kept is locked or takes edits again */
    KeptEditors(Runnable changed) {
        this.changed = changed;
    }

    /** Keeps {@code editor}, unless one of the same text is kept already: that one is enough. */
    void keep(EditorDocument editor) {
        if (kept.stream().anyMatch(editor::sharesContentWith)) {
            dispose(editor);
        } else {
            kept.add(editor);
            watched.put(editor, editor.modifiedProperty().subscribe((was, now) -> {
                if (!now) {
                    // Saved in another editor of its file: nothing more to keep it for.
                    release(editor);
                }
            }).and(editor.editableProperty().subscribe((was, now) -> changed.run())));
        }
        changed.run();
    }

    /** Lets go of {@code editor}, once: of one not kept, nothing. */
    void release(EditorDocument editor) {
        if (!kept.remove(editor)) {
            return;
        }
        Subscription listening = watched.remove(editor);
        if (listening != null) {
            listening.unsubscribe();
        }
        dispose(editor);
        changed.run();
    }

    /** Lets go of those that show the text {@code shown} shows: it is edited there from now on. */
    void releaseSharing(EditorDocument shown) {
        List.copyOf(kept).stream().filter(editor -> editor != shown && editor.sharesContentWith(shown))
                .forEach(this::release);
    }

    void releaseAll() {
        List.copyOf(kept).forEach(this::release);
    }

    /**
     * Writes each, and lets go of those written.
     *
     * @throws IOException the first failure, with the others as suppressed; those editors stay kept
     */
    void save() throws IOException {
        IOException failed = null;
        for (EditorDocument editor : List.copyOf(kept)) {
            try {
                editor.save();
                release(editor);
            } catch (IOException ex) {
                if (failed == null) {
                    failed = ex;
                } else {
                    failed.addSuppressed(ex);
                }
            }
        }
        if (failed != null) {
            throw failed;
        }
    }

    /** Those with edits that are not saved. */
    List<EditorDocument> modified() {
        return kept.stream().filter(EditorDocument::isModified).toList();
    }

    List<EditorDocument> all() {
        return List.copyOf(kept);
    }

    private static void dispose(EditorDocument editor) {
        try {
            editor.dispose();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "An editor kept for its edits could not be released", ex);
        }
    }
}
