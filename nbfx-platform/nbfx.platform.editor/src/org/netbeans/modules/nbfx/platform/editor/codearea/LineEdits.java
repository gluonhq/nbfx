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
package org.netbeans.modules.nbfx.platform.editor.codearea;

import java.util.List;
import org.netbeans.api.nbfx.editor.EditorSettings;

/**
 * What the tool bar of an editor does to whole lines: shifts them a step of indentation to the
 * left or to the right, and puts them in a comment or takes them out of one. Each gives the lines
 * as they are afterwards, in the same order and as many; the editor replaces them as one edit.
 */
final class LineEdits {

    /**
     * A step of indentation, in spaces, of a text that does not tell its own - one with no line
     * indented with spaces under another - where the editor has no setting for it.
     */
    static final int STEP = EditorSettings.DEFAULT_INDENTATION;

    /**
     * The most lines of a text that are read to tell its step, each time lines are shifted: that
     * many take some 3 ms at first and 0.2 ms from then on, which is not worth keeping the step.
     */
    private static final int MOST_LINES = 5_000;

    /** The widest step a text is taken to be indented with. */
    private static final int WIDEST = 8;

    private LineEdits() {
    }

    /**
     * The step the text of {@code lines} is indented with, in spaces: two in a file indented by
     * two, four in one indented by four. It is how much further than the line before it a line
     * is indented, where it is - the amount found most often, and the least of those found as
     * often; a line that goes on from the one before it is further in by more, and there are
     * fewer of those. Lines indented with tabs say nothing of it, nor the lines of a comment
     * that start with its {@code *}, which are one space in from where it starts.
     * {@code otherwise} for a text that does not tell: with no line further in than the one
     * before - the indentation set in the editor.
     */
    static int stepOf(List<String> lines, int otherwise) {
        int[] found = new int[WIDEST + 1];
        int before = -1;
        int read = Math.min(lines.size(), MOST_LINES);
        for (int i = 0; i < read; i++) {
            String line = lines.get(i);
            if (line == null || line.isBlank()) {
                continue;
            }
            int spaces = 0;
            while (spaces < line.length() && line.charAt(spaces) == ' ') {
                spaces++;
            }
            char first = line.charAt(spaces);
            if (first == '\t' || first == '*') {
                // Not a line to measure, nor one to measure the next from.
                before = -1;
                continue;
            }
            int further = spaces - before;
            if (before >= 0 && further >= 2 && further <= WIDEST) {
                found[further]++;
            }
            before = spaces;
        }
        int step = otherwise;
        int most = 0;
        for (int width = 2; width <= WIDEST; width++) {
            if (found[width] > most) {
                most = found[width];
                step = width;
            }
        }
        return step;
    }

    /** {@link #stepOf(List, int)}, and {@link #STEP} for a text that does not tell. */
    static int stepOf(List<String> lines) {
        return stepOf(lines, STEP);
    }

    /** {@link #shiftRight(List, int)} by {@link #STEP}. */
    static List<String> shiftRight(List<String> lines) {
        return shiftRight(lines, STEP);
    }

    /**
     * Each line a step to the right; a line with nothing on it is left as it is. The step is
     * what the lines are indented with: a tab when one of them starts with one, so that a file
     * indented with tabs is not given spaces, and {@code step} spaces otherwise - the step of
     * the file they are of ({@link #stepOf}).
     */
    static List<String> shiftRight(List<String> lines, int step) {
        String added = lines.stream().anyMatch(line -> line.startsWith("\t")) ? "\t" : " ".repeat(step);
        return lines.stream().map(line -> line.isBlank() ? line : added + line).toList();
    }

    /** {@link #shiftLeft(List, int)} by {@link #STEP}. */
    static List<String> shiftLeft(List<String> lines) {
        return shiftLeft(lines, STEP);
    }

    /**
     * Each line a step to the left: without its first tab, or up to {@code step} of its leading
     * spaces.
     */
    static List<String> shiftLeft(List<String> lines, int step) {
        return lines.stream().map(line -> {
            if (line.startsWith("\t")) {
                return line.substring(1);
            }
            int spaces = 0;
            while (spaces < step && spaces < line.length() && line.charAt(spaces) == ' ') {
                spaces++;
            }
            return line.substring(spaces);
        }).toList();
    }

    /**
     * Each line in a comment: {@code prefix} before it and {@code suffix} after it, as NetBeans
     * comments lines - at the start of the line, whatever its indentation.
     */
    static List<String> comment(List<String> lines, String prefix, String suffix) {
        return lines.stream().map(line -> prefix + line + suffix).toList();
    }

    /**
     * Each line that is a comment out of it: without the {@code prefix} its text starts with,
     * after its indentation, and without the {@code suffix} it ends with, when there is one. A
     * line that is no comment is left as it is.
     */
    static List<String> uncomment(List<String> lines, String prefix, String suffix) {
        return lines.stream().map(line -> {
            int start = 0;
            while (start < line.length() && Character.isWhitespace(line.charAt(start))) {
                start++;
            }
            if (!line.startsWith(prefix, start)) {
                return line;
            }
            String rest = line.substring(start + prefix.length());
            if (!suffix.isEmpty()) {
                String trimmed = rest.stripTrailing();
                if (!trimmed.endsWith(suffix)) {
                    return line;
                }
                rest = trimmed.substring(0, trimmed.length() - suffix.length());
            }
            return line.substring(0, start) + rest;
        }).toList();
    }
}
