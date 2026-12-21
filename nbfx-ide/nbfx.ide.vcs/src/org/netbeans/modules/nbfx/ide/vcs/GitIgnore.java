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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.application.Platform;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Ignore and Unignore, as NetBeans has them: a file or a folder that git does not keep is
 * written to the {@code .gitignore} at the root of its working tree, by its path from there
 * ({@code /target/} for a folder), and taken out of it again. The file is made where there is
 * none; what else it holds is left as it is, with the ends of line it has.
 * <p>
 * A name with a line break in it is in no rule, as a rule is a line: that is said as well.
 * A file that git keeps is not ignored, whatever {@code .gitignore} says: it is said, and nothing
 * is written. What is ignored by a rule that was not written here - a pattern, a rule of a
 * folder, of the user or of the repository - is not unignored: the rule is told.
 *
 * @since 1.2
 */
final class GitIgnore {

    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-ignore", 1);
    static final String FILE = ".gitignore";

    /** What can be done with a file or a folder: ignored, when git neither keeps nor ignores it; unignored, when it ignores it. */
    record State(boolean ignorable, boolean unignorable) {
    }

    private GitIgnore() {
    }

    /**
     * The line that ignores {@code path}, a file or a folder of the working tree at {@code root},
     * and no other: from the root, with what is a pattern to git written as it is, and a
     * {@code /} at the end of a folder. {@code null} for the tree itself and for what is not in it.
     */
    static String pattern(Path root, Path path) {
        String named = GitClient.named(root, path);
        if (named == null || ".".equals(named)) {
            return null;
        }
        StringBuilder pattern = new StringBuilder("/");
        for (int i = 0; i < named.length(); i++) {
            char c = named.charAt(i);
            // A space at the end of a line is not of the name, unless it is said to be.
            boolean lastSpace = c == ' ' && i == named.length() - 1 && !GitClient.isFolder(root, path);
            if (c == '\\' || c == '*' || c == '?' || c == '[' || lastSpace) {
                pattern.append('\\');
            }
            pattern.append(c);
        }
        return GitClient.isFolder(root, path) ? pattern.append('/').toString() : pattern.toString();
    }

    /** Whether {@code named} cannot be written as a rule: a rule is a line, and has no way to write the end of one. */
    private static boolean hasLineBreak(String named) {
        return named.indexOf('\n') >= 0 || named.indexOf('\r') >= 0;
    }

    /** What can be done with {@code path}; runs git. */
    static State state(Path root, Path path) {
        String named = GitClient.named(root, path);
        if (named == null || ".".equals(named)) {
            return new State(false, false);
        }
        boolean ignored = ignored(root, named);
        return new State(!ignored && !kept(root, path, named), ignored);
    }

    /** What can be done with all of {@code paths}: ignored when each of them can be, and so unignored; runs git. */
    static State state(Path root, List<Path> paths) {
        // Of those the actions are of: one inside another is taken as that one, and is not asked
        // about. With one outside the working tree, nothing can be done.
        GitBrowserActions.Chosen chosen = GitBrowserActions.Chosen.of(root, paths);
        List<State> states = chosen.outside() != null ? List.of()
                : chosen.paths().stream().map(path -> state(root, path)).toList();
        return new State(!states.isEmpty() && states.stream().allMatch(State::ignorable),
                !states.isEmpty() && states.stream().allMatch(State::unignorable));
    }

    /** Reads {@link #state(Path, List)} off the FX thread, and tells it on that thread. */
    static void read(Path root, List<Path> paths, Consumer<State> then) {
        RP.post(() -> {
            State state = state(root, paths);
            Platform.runLater(() -> then.accept(state));
        });
    }

    /** Writes {@code path} to the {@code .gitignore} of {@code root}. */
    static GitClient.Result ignore(Path root, Path path) {
        String pattern = pattern(root, path);
        String name = String.valueOf(path.getFileName());
        if (pattern == null) {
            return failed(GitClient.named(root, path) == null ? "Git.selection.outside" : "Git.ignore.tree", path);
        }
        String named = GitClient.named(root, path);
        if (kept(root, path, named)) {
            return failed("Git.ignore.tracked", name);
        }
        if (ignored(root, named)) {
            return failed("Git.ignore.already", name);
        }
        if (hasLineBreak(named)) {
            return failed("Git.ignore.lineBreak", name.replaceAll("[\r\n]+", " "));
        }
        try {
            Path file = root.resolve(FILE);
            String text = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
            String end = text.contains("\r\n") ? "\r\n" : "\n";
            String before = text.isEmpty() || text.endsWith("\n") ? text : text + end;
            Files.writeString(file, before + pattern + end, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ex) {
            return failed("Git.ignore.failed", String.valueOf(ex.getMessage()));
        }
        return new GitClient.Result(0, "");
    }

    /** Takes {@code path} out of the {@code .gitignore} of {@code root}: the line that {@link #ignore} wrote. */
    static GitClient.Result unignore(Path root, Path path) {
        String pattern = pattern(root, path);
        String name = String.valueOf(path.getFileName());
        if (pattern == null) {
            return failed(GitClient.named(root, path) == null ? "Git.selection.outside" : "Git.ignore.tree", path);
        }
        String named = GitClient.named(root, path);
        if (!ignored(root, named)) {
            return failed("Git.ignore.not", name);
        }
        try {
            Path file = root.resolve(FILE);
            String text = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
            String end = text.contains("\r\n") ? "\r\n" : "\n";
            // Of a folder, written by hand without the / at its end as well.
            String other = pattern.endsWith("/") ? pattern.substring(0, pattern.length() - 1) : pattern;
            List<String> kept = new ArrayList<>();
            boolean found = false;
            for (String line : text.split("\r?\n", -1)) {
                if (line.equals(pattern) || line.equals(other)) {
                    found = true;
                } else {
                    kept.add(line);
                }
            }
            if (found) {
                Files.writeString(file, String.join(end, kept), StandardCharsets.UTF_8);
            }
            if (!found || ignored(root, named)) {
                return new GitClient.Result(1, NbBundle.getMessage(GitIgnore.class, "Git.ignore.other", name, rule(root, named)));
            }
        } catch (IOException | RuntimeException ex) {
            return failed("Git.ignore.failed", String.valueOf(ex.getMessage()));
        }
        return new GitClient.Result(0, "");
    }

    /** It is asked by its name, which is no pattern to what checks it. */
    private static boolean ignored(Path root, String named) {
        return GitClient.result(root, Map.of(), "check-ignore", "--quiet", "--", named)
                .exitCode() == 0;
    }

    /** Whether git keeps the file; a folder is not kept, whatever it keeps of what is in it. */
    private static boolean kept(Path root, Path path, String named) {
        return !GitClient.isFolder(root, path) && GitClient.result(root, Map.of(), "--literal-pathspecs", "ls-files",
                "--error-unmatch", "--", named).exitCode() == 0;
    }

    /** The rule that ignores it, as git tells it: where it is written, and what it is. */
    private static String rule(Path root, String named) {
        GitClient.Result told = GitClient.result(root, Map.of(), "check-ignore", "--verbose", "--", named);
        String rule = told.output().strip();
        int tab = rule.indexOf('\t');
        return tab < 0 ? rule : rule.substring(0, tab);
    }

    private static GitClient.Result failed(String key, Object what) {
        return new GitClient.Result(1, NbBundle.getMessage(GitIgnore.class, key, what));
    }
}
