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
package org.netbeans.modules.nbfx.platform.editor.codetemplates;

import java.util.Optional;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates.ExpandKey;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates.OnExpand;
import org.netbeans.modules.nbfx.platform.editor.codetemplates.TemplateSession.Edit;
import org.netbeans.modules.nbfx.platform.editor.codetemplates.TemplateSession.Range;

/**
 * Code templates in an editor: the abbreviation before the caret and the key of the user's
 * choice put the text of its template in its place, and its parameters are then filled in -
 * Tab and Shift+Tab go from one to the other, what is typed in one is written wherever it is
 * named, Enter leaves the caret where the template says and Escape where it is.
 *
 * <p>It is told the keys and does to its {@link Editor} what they mean; it has no toolkit type,
 * and the code area gives it the keys through {@link CodeTemplateSupport}.
 */
final class TemplateExpander {

    /** The editor the templates are expanded in, by offsets in its text. */
    interface Editor {

        /** The MIME type of what is edited. */
        String mimeType();

        /** Whether its text can be changed. */
        boolean editable();

        /** All its text. */
        String text();

        /** Where its selection starts: the end that does not move. */
        int anchor();

        /** Where its caret is. */
        int caret();

        /** The spaces of a step of indentation. */
        int indentationStep();

        /** Replaces {@code start} to {@code end} with {@code text}, as one edit to undo. */
        void replace(int start, int end, String text);

        /** Selects {@code anchor} to {@code caret}, or puts the caret there when they are the same. */
        void select(int anchor, int caret);
    }

    /** The keys that mean something here. */
    enum Key {
        TAB, ENTER, SPACE, ESCAPE, BACK_SPACE, DELETE
    }

    private final Editor editor;
    private final CodeTemplates templates;
    private TemplateSession session;
    private boolean editing;

    /**
     * Creates the expander of {@code editor}.
     *
     * @param editor    the editor
     * @param templates the code templates; {@code null} when there are none, and nothing is expanded
     */
    TemplateExpander(Editor editor, CodeTemplates templates) {
        this.editor = editor;
        this.templates = templates;
    }

    /** Whether a template is being filled in. */
    boolean filling() {
        return session != null;
    }

    /** Whether the edit under way is one of this expander, and not of the user. */
    boolean editing() {
        return editing;
    }

    /** The text was changed by another: what was being filled in is left as it is. */
    void changedByAnother() {
        if (!editing) {
            session = null;
        }
    }

    /**
     * A key was pressed.
     *
     * @param key   the key
     * @param shift whether with Shift
     * @return whether it was taken: the editor is not to do with it what it does
     */
    boolean pressed(Key key, boolean shift) {
        if (!editor.editable()) {
            return false;
        }
        if (session != null) {
            return pressedFilling(key, shift);
        }
        return isExpandKey(key, shift) && expand();
    }

    private boolean pressedFilling(Key key, boolean shift) {
        switch (key) {
            case TAB -> {
                Range range = shift ? session.previous() : session.next();
                editor.select(range.start(), range.end());
                return true;
            }
            case ENTER -> {
                int cursor = session.cursor();
                session = null;
                editor.select(cursor, cursor);
                return true;
            }
            case ESCAPE -> {
                session = null;
                return true;
            }
            case BACK_SPACE, DELETE -> {
                Edit edit = session.delete(editor.anchor(), editor.caret(), key == Key.DELETE);
                if (edit == null) {
                    // Outside what is filled in: the template is done with, and the key is the editor's.
                    session = null;
                    return false;
                }
                apply(edit);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * A character was typed.
     *
     * @return whether it was taken: written here, in all the places of its parameter
     */
    boolean typed(String character) {
        if (session == null || !editor.editable() || character == null || character.isEmpty()) {
            return false;
        }
        Edit edit = session.type(editor.anchor(), editor.caret(), character);
        if (edit == null) {
            session = null;
            return false;
        }
        apply(edit);
        return true;
    }

    private void apply(Edit edit) {
        editing = true;
        try {
            if (edit.start() != edit.end() || !edit.text().isEmpty()) {
                editor.replace(edit.start(), edit.end(), edit.text());
            }
            editor.select(edit.caret(), edit.caret());
        } finally {
            editing = false;
        }
    }

    private boolean isExpandKey(Key key, boolean shift) {
        if (templates == null) {
            return false;
        }
        ExpandKey wanted = templates.expandKey();
        return switch (key) {
            case TAB -> wanted == ExpandKey.TAB && !shift;
            case ENTER -> wanted == ExpandKey.ENTER && !shift;
            case SPACE -> shift ? wanted == ExpandKey.SHIFT_SPACE : wanted == ExpandKey.SPACE;
            default -> false;
        };
    }

    /** Expands the abbreviation before the caret; {@code false} when there is none of a template. */
    private boolean expand() {
        int caret = editor.caret();
        if (caret != editor.anchor()) {
            return false;
        }
        String text = editor.text();
        if (caret > text.length()) {
            return false;
        }
        int start = caret;
        while (start > 0 && Character.isJavaIdentifierPart(text.charAt(start - 1))) {
            start--;
        }
        if (start == caret) {
            return false;
        }
        Optional<CodeTemplate> template = templates.find(editor.mimeType(), text.substring(start, caret));
        if (template.isEmpty()) {
            return false;
        }
        int lineStart = text.lastIndexOf('\n', start - 1) + 1;
        int indentEnd = lineStart;
        while (indentEnd < start && (text.charAt(indentEnd) == ' ' || text.charAt(indentEnd) == '\t')) {
            indentEnd++;
        }
        int lineEnd = text.indexOf('\n', caret);
        String rest = text.substring(caret, lineEnd < 0 ? text.length() : lineEnd);
        // With nothing after it on its line, the new line a template ends with would leave an
        // empty line that has the indentation and nothing else.
        boolean keepNewline = !rest.isBlank();
        String lineIndent = templates.onExpand() == OnExpand.NOTHING ? null : text.substring(lineStart, indentEnd);
        TemplateSession expanded = new TemplateSession(template.get().parsed(), start, lineIndent,
                editor.indentationStep(), keepNewline);
        editing = true;
        try {
            editor.replace(start, caret, expanded.text());
        } finally {
            editing = false;
        }
        Range first = expanded.first();
        if (first == null) {
            // Nothing to fill in: done as it is written.
            editor.select(expanded.cursor(), expanded.cursor());
        } else {
            session = expanded;
            editor.select(first.start(), first.end());
        }
        return true;
    }
}
