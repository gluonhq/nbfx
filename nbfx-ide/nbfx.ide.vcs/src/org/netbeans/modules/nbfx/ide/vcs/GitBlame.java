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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who changed each line of a file last, and in which commit: what {@code git blame} tells, for
 * Show Annotations. Of the file as it is on disk, or as it is typed in its editor and not saved
 * yet: a line that is in no commit - new, or changed since the last one - is of none.
 *
 * @since 1.12
 */
final class GitBlame {

    /**
     * A line of the file.
     *
     * @param commit the id of the commit it is from, or {@code null} for a line that is not committed
     * @param author who wrote that commit; empty for a line that is not committed
     * @param when when it was written, or {@code null} where git does not say
     * @param summary the first line of its message; empty for a line that is not committed
     */
    record Line(String commit, String author, Instant when, String summary) {

        /** Whether the line is in a commit. */
        boolean committed() {
            return commit != null;
        }
    }

    /** What git names a line of no commit by. */
    private static final String NONE = "0".repeat(40);
    private static final Pattern HEADER = Pattern.compile("([0-9a-f]{40,64}) \\d+ \\d+( \\d+)?");

    private GitBlame() {
    }

    /**
     * The lines of the file at {@code path} in the working tree at {@code root}, in their order.
     * Runs git: not for the FX thread.
     *
     * @param path the path of the file, relative to {@code root}, with {@code /} between its folders
     * @param contents the file as it is to be told of, in the bytes it would be saved as, where
     *        that is not what is on disk; {@code null} for the file on disk
     * @throws IOException with what git said, when it failed: a file it does not keep, say
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static List<Line> read(Path root, String path, byte[] contents, BooleanSupplier cancelled) throws IOException {
        List<String> args = new ArrayList<>(List.of("--literal-pathspecs", "blame", "--porcelain"));
        if (contents != null) {
            args.addAll(List.of("--contents", "-"));
        }
        args.addAll(List.of("--", path));
        GitClient.Output said = GitClient.run(root, Map.of("LC_ALL", "C"), cancelled, contents,
                args.toArray(String[]::new));
        if (said.exitCode() != 0) {
            throw new IOException(said.error().isBlank() ? "git blame: " + said.exitCode() : said.error().strip());
        }
        return parse(new String(said.output(), StandardCharsets.UTF_8));
    }

    /**
     * The lines {@code porcelain} tells of - what {@code git blame --porcelain} writes: for each
     * line the commit it is from and where, what is known of that commit the first time it is
     * named, and the line itself after a tab.
     */
    static List<Line> parse(String porcelain) {
        Map<String, Map<String, String>> commits = new HashMap<>();
        List<String> order = new ArrayList<>();
        String current = null;
        for (String line : porcelain.split("\n", -1)) {
            if (line.startsWith("\t")) {
                // The line of the file itself: one more of the commit named before it.
                if (current != null) {
                    order.add(current);
                }
                continue;
            }
            Matcher header = HEADER.matcher(line);
            if (header.matches()) {
                current = header.group(1);
                commits.computeIfAbsent(current, id -> new HashMap<>());
            } else if (current != null) {
                int space = line.indexOf(' ');
                commits.get(current).putIfAbsent(space < 0 ? line : line.substring(0, space),
                        space < 0 ? "" : line.substring(space + 1));
            }
        }
        List<Line> lines = new ArrayList<>();
        Map<String, Line> made = new HashMap<>();
        for (String id : order) {
            lines.add(made.computeIfAbsent(id, commit -> line(commit, commits.get(commit))));
        }
        return List.copyOf(lines);
    }

    private static Line line(String id, Map<String, String> told) {
        // A hash of another length is of none as well when it is all zeros.
        if (id.equals(NONE) || id.chars().allMatch(letter -> letter == '0')) {
            return new Line(null, "", null, "");
        }
        Instant when = null;
        try {
            when = told.containsKey("author-time") ? Instant.ofEpochSecond(Long.parseLong(told.get("author-time"))) : null;
        } catch (NumberFormatException | java.time.DateTimeException notATime) {
            // Told without: when is not what the line is annotated by.
        }
        return new Line(id, told.getOrDefault("author", ""), when, told.getOrDefault("summary", ""));
    }
}
