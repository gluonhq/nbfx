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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The conflicts of a file that git could not merge, as git leaves them in it: between the lines
 * both sides agree on, the lines of each side of a conflict, marked off -
 * <pre>
 * &lt;&lt;&lt;&lt;&lt;&lt;&lt; ours
 * the lines of this side
 * ||||||| base
 * what both started from, where git is asked to say it
 * =======
 * the lines of the other side
 * &gt;&gt;&gt;&gt;&gt;&gt;&gt; theirs
 * </pre>
 * Read from the text of the file, as NetBeans does; what Resolve Conflicts shows the two sides
 * and the result from. A text is told apart into what is the same and what is in conflict, and
 * put together again with each conflict as it is taken: from one side, from both, or left as it
 * is, with its marks, for one that is not resolved yet - so nothing of the file is lost by
 * writing it half way.
 * <p>
 * The line breaks are kept as they are. A mark that opens a conflict that is never closed is
 * text like any other, and so is one that opens a conflict inside another. The other marks are
 * taken for what they say wherever they are: inside a side, a line of seven {@code =} goes on
 * to the other side, and one that begins with seven {@code >} ends the conflict - a text that
 * has such lines of its own in a conflict is not told apart rightly, and is better resolved by
 * hand.
 * <p>
 * The marks are those of seven characters, which git writes unless told otherwise: of a file
 * whose marks are longer ({@code merge.conflictMarkerSize}, or the {@code conflict-marker-size}
 * attribute, for texts that have such lines of their own) no conflict is found here.
 *
 * @since 1.13
 */
final class GitConflicts {

    /** How a conflict is taken into the result. */
    enum Take {
        /** Not resolved: left as it is in the file, with its marks. */
        NONE,
        /** The lines of this side. */
        OURS,
        /** The lines of the other side. */
        THEIRS,
        /** The lines of this side, and then those of the other. */
        BOTH,
        /** The lines of the other side, and then those of this. */
        BOTH_THEIRS_FIRST
    }

    /** A part of the file: lines that are the same on both sides, or a conflict. */
    sealed interface Part permits Same, Conflict {
    }

    /** Lines both sides agree on, with their line breaks. */
    record Same(String text) implements Part {
    }

    /**
     * A conflict.
     *
     * @param ours the lines of this side, with their line breaks; empty where it has none
     * @param theirs the lines of the other side
     * @param base what both started from, or {@code null} where the file does not say
     * @param oursName what git calls this side after its mark - {@code HEAD}, a branch; empty for nothing
     * @param theirsName what git calls the other side
     * @param marked the conflict as it is in the file, with its marks
     */
    record Conflict(String ours, String theirs, String base, String oursName, String theirsName, String marked)
            implements Part {

        /** The lines this conflict is in the result as, when taken as {@code take}. */
        String taken(Take take) {
            return switch (take) {
                case NONE -> marked;
                case OURS -> ours;
                case THEIRS -> theirs;
                case BOTH -> ours + theirs;
                case BOTH_THEIRS_FIRST -> theirs + ours;
            };
        }
    }

    /**
     * Where a conflict is in a text.
     *
     * @param line the line it starts at, from 0
     * @param lines how many lines it has there; 0 where it has none, and {@code line} is then
     *        the line it would be before
     */
    record Range(int line, int lines) {
    }

    /** A file, told apart. */
    record Parsed(List<Part> parts) {

        Parsed {
            parts = List.copyOf(parts);
        }

        /** The conflicts, in the order of the file. */
        List<Conflict> conflicts() {
            return parts.stream().filter(Conflict.class::isInstance).map(Conflict.class::cast).toList();
        }

        /** The file as this side has it: every conflict with its lines of this side. */
        String ours() {
            return text(conflict -> conflict.ours());
        }

        /** The file as the other side has it. */
        String theirs() {
            return text(conflict -> conflict.theirs());
        }

        /**
         * The file with each conflict taken as {@code takes} says, in the order of the file.
         *
         * @throws IllegalArgumentException when there is not one for each conflict
         */
        String resolved(List<Take> takes) {
            return text(taken(takes));
        }

        /** Where the conflicts are in {@link #ours()}. */
        List<Range> oursRanges() {
            return ranges(conflict -> conflict.ours());
        }

        /** Where the conflicts are in {@link #theirs()}. */
        List<Range> theirsRanges() {
            return ranges(conflict -> conflict.theirs());
        }

        /** Where the conflicts are in {@link #resolved(List)}. */
        List<Range> resolvedRanges(List<Take> takes) {
            return ranges(taken(takes));
        }

        private Function<Conflict, String> taken(List<Take> takes) {
            List<Conflict> conflicts = conflicts();
            if (takes.size() != conflicts.size()) {
                throw new IllegalArgumentException(takes.size() + " for " + conflicts.size() + " conflicts");
            }
            // By what it is, not by what it says: two conflicts may say the same. Found once for all.
            java.util.Map<Conflict, Take> of = new java.util.IdentityHashMap<>();
            for (int i = 0; i < conflicts.size(); i++) {
                of.put(conflicts.get(i), takes.get(i));
            }
            return conflict -> conflict.taken(of.get(conflict));
        }

        private String text(Function<Conflict, String> of) {
            StringBuilder text = new StringBuilder();
            for (Part part : parts) {
                text.append(part instanceof Conflict conflict ? of.apply(conflict) : ((Same) part).text());
            }
            return text.toString();
        }

        private List<Range> ranges(Function<Conflict, String> of) {
            List<Range> ranges = new ArrayList<>();
            int line = 0;
            for (Part part : parts) {
                int lines = lines(part instanceof Conflict conflict ? of.apply(conflict) : ((Same) part).text());
                if (part instanceof Conflict) {
                    ranges.add(new Range(line, lines));
                }
                line += lines;
            }
            return ranges;
        }
    }

    private static final String OURS = "<<<<<<<";
    private static final String BASE = "|||||||";
    private static final String BETWEEN = "=======";
    private static final String THEIRS = ">>>>>>>";

    private GitConflicts() {
    }

    /** Whether {@code text} has a conflict, as git marks them. */
    static boolean has(String text) {
        return text.contains(OURS) && !parse(text).conflicts().isEmpty();
    }

    /** Tells {@code text} apart into what is the same on both sides and what is in conflict. */
    static Parsed parse(String text) {
        List<Part> parts = new ArrayList<>();
        StringBuilder same = new StringBuilder();
        // Of the conflict being read: all of it as it is, and each of its sides.
        StringBuilder marked = new StringBuilder();
        StringBuilder ours = new StringBuilder();
        StringBuilder base = null;
        StringBuilder theirs = new StringBuilder();
        String oursName = "";
        // 0 outside a conflict; then its side, what both started from, and the other side.
        int in = 0;
        int at = 0;
        while (at < text.length()) {
            int end = text.indexOf('\n', at);
            String line = text.substring(at, end < 0 ? text.length() : end + 1);
            at += line.length();
            if (in == 0) {
                if (marks(line, OURS)) {
                    in = 1;
                    oursName = nameOf(line);
                    marked.append(line);
                } else {
                    same.append(line);
                }
                continue;
            }
            marked.append(line);
            if (in == 1 && marks(line, BASE)) {
                in = 2;
                base = new StringBuilder();
            } else if (in < 3 && marks(line, BETWEEN)) {
                in = 3;
            } else if (in == 3 && marks(line, THEIRS)) {
                if (!same.isEmpty()) {
                    parts.add(new Same(same.toString()));
                    same.setLength(0);
                }
                parts.add(new Conflict(ours.toString(), theirs.toString(), base == null ? null : base.toString(),
                        oursName, nameOf(line), marked.toString()));
                in = 0;
                marked.setLength(0);
                ours.setLength(0);
                theirs.setLength(0);
                base = null;
            } else {
                (in == 1 ? ours : in == 2 ? base : theirs).append(line);
            }
        }
        // Opened and never closed: text like any other.
        same.append(marked);
        if (!same.isEmpty()) {
            parts.add(new Same(same.toString()));
        }
        return new Parsed(parts);
    }

    /** Whether {@code line} is the mark {@code mark}: that alone, or with a name after a space. */
    private static boolean marks(String line, String mark) {
        if (!line.startsWith(mark)) {
            return false;
        }
        String rest = line.substring(mark.length());
        return rest.isBlank() || rest.charAt(0) == ' ';
    }

    private static String nameOf(String line) {
        return line.substring(OURS.length()).strip();
    }

    /** How many lines {@code text} is, each with its line break; one more for an end that has none. */
    static int lines(String text) {
        int lines = 0;
        for (int at = text.indexOf('\n'); at >= 0; at = text.indexOf('\n', at + 1)) {
            lines++;
        }
        return text.isEmpty() || text.endsWith("\n") ? lines : lines + 1;
    }
}
