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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Parameter;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Part;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Text;

/**
 * A code template in the document, while its parameters are filled in: the text it was expanded
 * to, where each parameter is written in it, and what typing in one of them makes of the text.
 * It knows offsets and no editor: who holds it does to the document what it says.
 *
 * <p>A parameter written in several places is one value: typing in one of them changes them
 * all, as one edit of the document - the stretch from the first of them to the last, replaced -
 * so that one undo takes back what one key did.
 */
final class TemplateSession {

    /**
     * An edit of the document.
     *
     * @param start where the text replaced starts
     * @param end   where it ends
     * @param text  what goes in its place
     * @param caret where the caret is left
     */
    record Edit(int start, int end, String text, int caret) {
    }

    /**
     * A stretch of the document.
     *
     * @param start its start
     * @param end   its end
     */
    record Range(int start, int end) {
    }

    /** What the text is made of: what is written as it is, or the value of a field. */
    private record Piece(String text, Field field) {
    }

    /** A parameter to fill in, with the value it has now. */
    private static final class Field {
        private final String name;
        private final boolean editable;
        private String value;

        Field(String name, boolean editable, String value) {
            this.name = name;
            this.editable = editable;
            this.value = value;
        }
    }

    private final int base;
    private final List<Piece> pieces = new ArrayList<>();
    private final List<Field> editable = new ArrayList<>();
    /** The piece the caret is left at, or the number of pieces for the end. */
    private int cursorPiece;
    private int active = -1;

    /**
     * Creates the session of a template.
     *
     * @param template    the text of the template, read
     * @param base        where its text starts in the document
     * @param lineIndent  what the line it is asked for in starts with, which its other lines
     *                    start with too; {@code null} to leave the text as it is written
     * @param step        the spaces of a step of indentation, for the steps the text is written with
     * @param keepNewline whether a new line the text ends with is kept
     */
    TemplateSession(CodeTemplateText template, int base, String lineIndent, int step, boolean keepNewline) {
        this.base = base;
        Map<String, Field> fields = new LinkedHashMap<>();
        cursorPiece = -1;
        boolean indent = lineIndent != null && !template.noIndent();
        boolean lineStart = false;
        List<Part> parts = template.parts();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            if (part instanceof Text text) {
                String written = text.text();
                if (i == parts.size() - 1 && !keepNewline && written.endsWith("\n")) {
                    written = written.substring(0, written.length() - 1);
                }
                pieces.add(new Piece(indent ? indented(written, lineIndent, step, lineStart) : written, null));
                lineStart = written.endsWith("\n");
            } else if (part instanceof Parameter parameter) {
                if (indent && lineStart) {
                    pieces.add(new Piece(lineIndent, null));
                }
                lineStart = false;
                if (CodeTemplateText.CURSOR.equals(parameter.name())) {
                    if (cursorPiece < 0) {
                        cursorPiece = pieces.size();
                    }
                } else if (!parameter.reserved()) {
                    Field field = fields.computeIfAbsent(parameter.name(), name -> {
                        Field made = new Field(name, parameter.editable(), parameter.defaultValue());
                        if (made.editable) {
                            editable.add(made);
                        }
                        return made;
                    });
                    pieces.add(new Piece(null, field));
                }
            }
        }
        if (cursorPiece < 0) {
            cursorPiece = pieces.size();
        }
        if (indent && lineStart) {
            // What was after the abbreviation on its line is on a line of its own now.
            pieces.add(new Piece(lineIndent, null));
        }
    }

    /**
     * {@code text} with the lines after its first starting as the line of the template does,
     * and their steps of four spaces, as the templates are written, made the steps of the file.
     */
    private static String indented(String text, String lineIndent, int step, boolean atLineStart) {
        StringBuilder indented = new StringBuilder();
        int index = 0;
        boolean lineStart = atLineStart;
        while (index < text.length()) {
            if (lineStart) {
                int spaces = 0;
                while (index + spaces < text.length() && text.charAt(index + spaces) == ' ') {
                    spaces++;
                }
                // A line with nothing on it is left with nothing.
                boolean blank = index + spaces < text.length() && text.charAt(index + spaces) == '\n';
                if (!blank) {
                    indented.append(lineIndent).append(" ".repeat(spaces / 4 * step + spaces % 4));
                }
                index += spaces;
                lineStart = false;
            } else {
                char c = text.charAt(index++);
                indented.append(c);
                lineStart = c == '\n';
            }
        }
        return indented.toString();
    }

    /** The text of the template as it is now, with the values of its parameters. */
    String text() {
        StringBuilder text = new StringBuilder();
        for (Piece piece : pieces) {
            text.append(piece.field == null ? piece.text : piece.field.value);
        }
        return text.toString();
    }

    /** Where the text starts in the document. */
    int start() {
        return base;
    }

    /** Where the text ends in the document. */
    int end() {
        return base + text().length();
    }

    /** Whether there is something to fill in. */
    boolean hasFields() {
        return !editable.isEmpty();
    }

    /** Where the caret is left when the template is filled in. */
    int cursor() {
        return offsetOf(cursorPiece);
    }

    private int offsetOf(int pieceIndex) {
        int offset = base;
        for (int i = 0; i < pieceIndex && i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            offset += (piece.field == null ? piece.text : piece.field.value).length();
        }
        return offset;
    }

    /** Where {@code field} is written, in order. */
    private List<Range> written(Field field) {
        List<Range> written = new ArrayList<>();
        int offset = base;
        for (Piece piece : pieces) {
            int length = (piece.field == null ? piece.text : piece.field.value).length();
            if (piece.field == field) {
                written.add(new Range(offset, offset + length));
            }
            offset += length;
        }
        return written;
    }

    /** The first parameter to fill in, to select; {@code null} when there is none. */
    Range first() {
        return go(0);
    }

    /** The parameter after the one being filled in, or the first after the last; {@code null} when there is none. */
    Range next() {
        return editable.isEmpty() ? null : go((active + 1) % editable.size());
    }

    /** The parameter before the one being filled in, or the last before the first; {@code null} when there is none. */
    Range previous() {
        return editable.isEmpty() ? null : go((Math.max(active, 0) + editable.size() - 1) % editable.size());
    }

    private Range go(int index) {
        if (index < 0 || index >= editable.size()) {
            return null;
        }
        active = index;
        return written(editable.get(index)).get(0);
    }

    /** The parameter to fill in that {@code start} to {@code end} is in, in the place it is in; {@code null} when in none. */
    private Field fieldAt(int start, int end, Range[] where) {
        for (Field field : editable) {
            for (Range range : written(field)) {
                if (range.start <= start && end <= range.end) {
                    where[0] = range;
                    return field;
                }
            }
        }
        return null;
    }

    /** Whether {@code start} to {@code end}, the selection, is in a parameter to fill in. */
    boolean inField(int start, int end) {
        return fieldAt(Math.min(start, end), Math.max(start, end), new Range[1]) != null;
    }

    /**
     * What is typed over the selection {@code start} to {@code end}: the edit of the document
     * that has all the places of its parameter say the same, or {@code null} when the
     * selection is in no parameter to fill in.
     */
    Edit type(int start, int end, String typed) {
        int from = Math.min(start, end);
        int to = Math.max(start, end);
        Range[] where = new Range[1];
        Field field = fieldAt(from, to, where);
        if (field == null) {
            return null;
        }
        active = editable.indexOf(field);
        String before = text();
        int in = from - where[0].start;
        int place = written(field).indexOf(where[0]);
        field.value = field.value.substring(0, in) + typed + field.value.substring(to - where[0].start);
        String after = text();
        int caret = written(field).get(place).start + in + typed.length();
        // The least of the document that says it: what the two texts do not share.
        int prefix = 0;
        int shortest = Math.min(before.length(), after.length());
        while (prefix < shortest && before.charAt(prefix) == after.charAt(prefix)) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < shortest - prefix
                && before.charAt(before.length() - 1 - suffix) == after.charAt(after.length() - 1 - suffix)) {
            suffix++;
        }
        return new Edit(base + prefix, base + before.length() - suffix,
                after.substring(prefix, after.length() - suffix), caret);
    }

    /**
     * What Backspace ({@code forward} false) or Delete does at the selection {@code start} to
     * {@code end}; {@code null} when it is in no parameter to fill in, and an edit of nothing
     * at the edge of one, where there is nothing of it to take.
     */
    Edit delete(int start, int end, boolean forward) {
        int from = Math.min(start, end);
        int to = Math.max(start, end);
        Range[] where = new Range[1];
        if (fieldAt(from, to, where) == null) {
            return null;
        }
        if (from == to) {
            if (forward && to < where[0].end) {
                to += 1;
            } else if (!forward && from > where[0].start) {
                from -= 1;
            } else {
                return new Edit(from, from, "", from);
            }
        }
        return type(from, to, "");
    }
}
