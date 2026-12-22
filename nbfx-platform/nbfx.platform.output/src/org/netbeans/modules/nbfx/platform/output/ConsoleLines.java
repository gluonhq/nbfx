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
package org.netbeans.modules.nbfx.platform.output;

import java.util.ArrayList;
import java.util.List;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;

/**
 * The lines of a console, as the Output view shows them: the appended text cut at its line breaks,
 * each line keeping the {@linkplain OutputKind kind} its stretches of text were appended as and
 * the {@linkplain AnsiStyle style} their writer asked for.
 * There is always a last line, empty after a line break, which the next append continues. Not
 * thread-safe: the view owns it on the JavaFX Application Thread.
 */
final class ConsoleLines {

    /**
     * What an append changed, in the terms of a text model's change event: where the text went in,
     * how many characters joined that line, how many lines came after it and how many characters
     * the last of them holds.
     */
    record Change(int line, int offset, int charsOnFirstLine, int linesAdded, int charsOnLastLine) {
    }

    /** A stretch of a line appended as one kind, in one style, leading to {@code link} when it is one. */
    record Segment(String text, OutputKind kind, AnsiStyle style, OutputLink link) {

        /** A stretch in no style of its own. */
        Segment(String text, OutputKind kind) {
            this(text, kind, AnsiStyle.NONE);
        }

        /** A stretch that leads nowhere. */
        Segment(String text, OutputKind kind, AnsiStyle style) {
            this(text, kind, style, null);
        }
    }

    /** A line: its text, and where each kind and style ends in it. */
    private static final class Line {

        private final StringBuilder text = new StringBuilder();
        /**
         * The end offset of each stretch, with its kind, its style and its link at the same
         * index of {@link #kinds}, {@link #styles} and {@link #links}.
         */
        private final List<Integer> ends = new ArrayList<>(1);
        private final List<OutputKind> kinds = new ArrayList<>(1);
        private final List<AnsiStyle> styles = new ArrayList<>(1);
        /** {@code null} until the line has a link: most have none. */
        private List<OutputLink> links;

        void append(char c, OutputKind kind, AnsiStyle style, OutputLink link) {
            text.append(c);
            int last = kinds.size() - 1;
            if (last >= 0 && kinds.get(last) == kind && link(last) == link && styles.get(last).equals(style)) {
                ends.set(last, text.length());
            } else {
                if (link != null && links == null) {
                    links = new ArrayList<>(kinds.size() + 1);
                    for (int i = 0; i < kinds.size(); i++) {
                        links.add(null);
                    }
                }
                ends.add(text.length());
                kinds.add(kind);
                styles.add(style);
                if (links != null) {
                    links.add(link);
                }
            }
        }

        OutputLink link(int stretch) {
            return links == null ? null : links.get(stretch);
        }

        /** The index of the stretch that has the character at {@code offset}, or -1. */
        int stretchAt(int offset) {
            if (offset < 0) {
                return -1;
            }
            for (int i = 0; i < ends.size(); i++) {
                if (offset < ends.get(i)) {
                    return i;
                }
            }
            return -1;
        }

        List<Segment> segments() {
            List<Segment> segments = new ArrayList<>(kinds.size());
            int from = 0;
            for (int i = 0; i < kinds.size(); i++) {
                segments.add(new Segment(text.substring(from, ends.get(i)), kinds.get(i), styles.get(i), link(i)));
                from = ends.get(i);
            }
            return segments;
        }
    }

    private final List<Line> lines = new ArrayList<>();

    ConsoleLines() {
        lines.add(new Line());
    }

    /** The number of lines, at least one. */
    int size() {
        return lines.size();
    }

    /** The text of line {@code index}, without its line break. */
    String line(int index) {
        return lines.get(index).text.toString();
    }

    /** Line {@code index} as its stretches of one kind and style, in order; empty for an empty line. */
    List<Segment> segments(int index) {
        return lines.get(index).segments();
    }

    /** What the character at {@code offset} of line {@code index} leads to, or {@code null}: it is no link, or there is none there. */
    OutputLink linkAt(int index, int offset) {
        Line line = lines.get(index);
        int stretch = line.links == null ? -1 : line.stretchAt(offset);
        return stretch < 0 ? null : line.link(stretch);
    }

    /** The length of the last line: with {@code size() - 1}, the end of the text. */
    int lastLineLength() {
        return lines.get(lines.size() - 1).text.length();
    }

    /** Appends {@code text} as {@link OutputKind#NORMAL}; see {@link #append(String, OutputKind)}. */
    Change append(String text) {
        return append(text, OutputKind.NORMAL);
    }

    /** Appends {@code text} as {@code kind} in no style of its own; see {@link #append(String, OutputKind, AnsiStyle)}. */
    Change append(String text, OutputKind kind) {
        return append(text, kind, AnsiStyle.NONE);
    }

    /**
     * Appends {@code text} as {@code kind} in {@code style}, starting a line at each {@code \n}.
     * Carriage returns are dropped, so {@code \r\n} breaks a line once. The text is shown as it
     * is: its escape sequences are read before, by an {@link AnsiParser}.
     *
     * @return what changed, or {@code null} when nothing was added
     */
    Change append(String text, OutputKind kind, AnsiStyle style) {
        return append(text, kind, style, null);
    }

    /**
     * {@link #append(String, OutputKind, AnsiStyle)}, with what the text leads to: each line of
     * it is a link to {@code link}, when that is not {@code null}.
     */
    Change append(String text, OutputKind kind, AnsiStyle style, OutputLink link) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        int line = lines.size() - 1;
        int offset = lastLineLength();
        Line current = lines.get(line);
        int charsOnFirstLine = 0;
        int linesAdded = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                current = new Line();
                lines.add(current);
                linesAdded++;
            } else if (c != '\r') {
                current.append(c, kind, style, link);
                if (linesAdded == 0) {
                    charsOnFirstLine++;
                }
            }
        }
        if (charsOnFirstLine == 0 && linesAdded == 0) {
            return null;
        }
        return new Change(line, offset, charsOnFirstLine, linesAdded, linesAdded == 0 ? 0 : current.text.length());
    }

    /** Drops the first {@code count} lines, fewer than there are. */
    void removeFirst(int count) {
        lines.subList(0, count).clear();
    }

    /** Drops every line, leaving the one empty line of a new console. */
    void clear() {
        lines.clear();
        lines.add(new Line());
    }
}
