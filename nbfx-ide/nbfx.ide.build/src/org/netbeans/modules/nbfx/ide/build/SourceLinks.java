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
package org.netbeans.modules.nbfx.ide.build;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.collections.ObservableList;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.netbeans.api.nbfx.project.ProjectSourceRoots;
import org.netbeans.api.nbfx.project.SourceRoot;
import org.netbeans.api.queries.FileEncodingQuery;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;

/**
 * The places in source files that the output of a build names, as links of its console: the
 * file and line of a compiler message, and the frame of a stack trace.
 * <p>
 * <b>A compiler message</b> names a file by its path, followed by its line, as {@code javac} and
 * Gradle write it ({@code Foo.java:12: error: ...}, with a column too for other compilers,
 * {@code Foo.kt:12:5}) or as Maven does ({@code Foo.java:[12,5] ...}). The path is one of a file
 * that exists: absolute, or relative to the folder of the build. That it exists is what tells a
 * path from text that looks like one, and where a path with spaces starts.
 * <p>
 * <b>A stack frame</b> ({@code at org.example.Foo.bar(Foo.java:12)}) names a class and the name
 * of its file: the file is looked for, by the package of the class, in the source roots of the
 * open projects - first in those of the project the build is of, as two projects may have a
 * class of that name. A frame of the JDK or of a library, which has no source there, is no link.
 * <p>
 * The places are looked for on the thread that reads the output of the build. The open projects
 * are a list of the JavaFX thread: what is read here is a copy of it, kept up to date there.
 * <p>
 * The text of a link is the path, or the file name of the frame, with its line. A line of output
 * has one link at most: its first.
 */
final class SourceLinks {

    /** A line longer than this is not looked at: no compiler writes a place that far into one. */
    private static final int MAX_LINE = 4_000;

    /**
     * The end of a path and the line after it: an extension, then {@code :line}, optionally
     * {@code :column}, or Maven's {@code :[line,column]}.
     */
    private static final Pattern LOCATION = Pattern.compile(
            "\\.[A-Za-z][A-Za-z0-9]{0,9}(?::(\\d{1,9})(?::(\\d{1,9}))?(?![\\d.])|:\\[(\\d{1,9})(?:,(\\d{1,9}))?\\])");

    /**
     * A frame of a stack trace: the class - after the class loader and the module, which a JDK
     * writes before it -, the method, and the file name with the line.
     */
    private static final Pattern FRAME = Pattern.compile(
            "\\bat (?:[^\\s/()]*/)*([\\w$.]+)\\.[\\w$<>]+\\(([\\w$-]+\\.[A-Za-z]+):(\\d{1,9})\\)");

    /** The most places a relative path with spaces is looked for from, the nearest to its end: each is a look at the disk. */
    private static final int MAX_STARTS = 12;

    /**
     * Whether a path is a file, and where the source of a class is, as found out a moment ago:
     * the lines of a build ask the same again and again - every warning of a file, every frame
     * of a stack trace that repeats - and each asking is a look at the disk, on the thread that
     * reads the output. Good for a short while, as a build writes files too: for that while a
     * file the build has just written is no link yet, and one it has just deleted still is -
     * followed, it opens nothing - and a class that had no source has none, until the answer is
     * old or the open projects change.
     */
    private static final int RECENT_ANSWERS = 512;
    private static final long RECENT_MILLIS = 2_000;
    private static final Recent<Path, Boolean> FILES = new Recent<>(RECENT_ANSWERS, RECENT_MILLIS);
    private static final Recent<Frame, Path> SOURCES = new Recent<>(RECENT_ANSWERS, RECENT_MILLIS);

    /** The source asked for of a frame: the file, by the package of its class, for a build in a folder. */
    private record Frame(String relative, Path dir) {
    }

    /** Where a {@code file:} URI starts: its scheme is written in either case. */
    private static final Pattern FILE_URI = Pattern.compile("\\bfile:(?=/)", Pattern.CASE_INSENSITIVE);

    /**
     * A {@code file:} URI of another machine: with a host that is not {@code localhost}. It is
     * no link: its file is not here, and to see whether it is there - as a share, where there
     * are shares - is to ask the network, for a name the output of a build gives, on the thread
     * that reads that output.
     */
    private static final Pattern REMOTE_URI = Pattern.compile("\\bfile://(?!localhost/)[^/\\s]+/\\S*", Pattern.CASE_INSENSITIVE);

    /** The link whose file is being read to be opened: a link followed after it takes its place. */
    private static final AtomicLong OPENING = new AtomicLong();
    private static RequestProcessor.Task opening;

    /** The scheme of a {@code file:} URI, and the slashes of it that are not of the path found after them. */
    private static final Pattern FILE_SCHEME = Pattern.compile("\\bfile:/{0,3}$", Pattern.CASE_INSENSITIVE);

    /** Reads the file a link leads to, which is not for the JavaFX thread the link is followed on. */
    private static final RequestProcessor OPENER = new RequestProcessor("nbfx-output-link", 1);

    /** What is left, before a relative path, of the escape sequence that colours it. */
    private static final Pattern COLOUR_END = Pattern.compile("^\\[[0-9;]*m");

    /**
     * A place a line of output names.
     *
     * @param start  where the text of the link starts in the line
     * @param end    where it ends
     * @param file   the file
     * @param line   the line in it, from 1
     * @param column the column in the line, from 1, or 0 when the output names none
     */
    record Place(int start, int end, Path file, int line, int column) {
    }

    private SourceLinks() {
    }

    /**
     * Appends {@code text} to {@code console} as {@code kind}, the places it names as links.
     * The text is looked at a line at a time, so a place is found when its line comes in one
     * piece - as the lines of a build do, each read whole from its tool.
     *
     * @param dir the folder of the build, which relative paths are relative to
     */
    static void append(ConsolePanel console, Path dir, String text, OutputKind kind) {
        if (text == null || text.isEmpty()) {
            return;
        }
        // What is appended as it is: the text up to the next link.
        int plain = 0;
        int from = 0;
        while (from < text.length()) {
            int lineBreak = text.indexOf('\n', from);
            int to = lineBreak < 0 ? text.length() : lineBreak + 1;
            Place place = find(text.substring(from, to), dir);
            if (place != null) {
                if (from + place.start() > plain) {
                    console.append(text.substring(plain, from + place.start()), kind);
                }
                console.append(text.substring(from + place.start(), from + place.end()), kind, link(place));
                plain = from + place.end();
            }
            from = to;
        }
        if (plain < text.length()) {
            console.append(text.substring(plain), kind);
        }
    }

    /**
     * The first place {@code line} names, or {@code null}. The line may have escape sequences in
     * it; a path has none.
     *
     * @param dir the folder relative paths are relative to; may be {@code null}
     */
    static Place find(String line, Path dir) {
        if (line.length() > MAX_LINE) {
            return null;
        }
        Place place = null;
        if (line.indexOf(':') > 0) {
            Matcher location = LOCATION.matcher(line);
            while (place == null && location.find()) {
                place = located(line, location, dir);
            }
        }
        if (line.indexOf('(') > 0) {
            Matcher frame = FRAME.matcher(line);
            while (frame.find() && (place == null || frame.start(2) < place.start())) {
                Path file = sourceOf(frame.group(1), frame.group(2), dir);
                if (file != null) {
                    place = new Place(frame.start(2), frame.end(3), file, Integer.parseInt(frame.group(3)), 0);
                    break;
                }
            }
        }
        return place;
    }

    /** The place whose path ends where {@code location} starts, or {@code null} when no file is there. */
    private static Place located(String line, Matcher location, Path dir) {
        // After the extension.
        int pathEnd = line.indexOf(':', location.start());
        boolean maven = location.group(3) != null;
        int number = Integer.parseInt(location.group(maven ? 3 : 1));
        String column = location.group(maven ? 4 : 2);
        if (number == 0) {
            return null;
        }
        int place = column == null ? 0 : Integer.parseInt(column);
        // The file of another machine is no link, nor is the path of it a file of this one:
        // no path is looked for in what is written of such a URI, up to its first blank. A path
        // of this machine after it on the line is a link as any other.
        BitSet remote = new BitSet();
        Matcher other = REMOTE_URI.matcher(line).region(0, pathEnd);
        while (other.find()) {
            remote.set(other.start(), other.end());
        }
        // A file: URI first, read as one: its path may be written with escapes, after a host.
        Matcher uri = FILE_URI.matcher(line).region(0, pathEnd);
        while (uri.find()) {
            Path named = remote.get(uri.start()) ? null : fileOf(line.substring(uri.start(), pathEnd));
            if (named != null && Files.isRegularFile(named)) {
                return new Place(uri.start(), location.end(), named, number, place);
            }
        }
        int start = pathStart(line, pathEnd, dir, remote);
        if (start < 0) {
            return null;
        }
        Path file = resolve(line.substring(start, pathEnd), dir);
        // A path after file: that is no URI - with a blank in it, as it is - is a link from its
        // scheme all the same, and not from its second slash.
        Matcher scheme = FILE_SCHEME.matcher(line).region(0, start);
        if (scheme.find()) {
            start = scheme.start();
        }
        return new Place(start, location.end(), file, number, place);
    }

    /**
     * The file the {@code file:} URI {@code text} names, or {@code null} when it is no such URI
     * or names none here: its path with the escapes read - {@code %20}, a character not of
     * ASCII -, when it has no host or {@code localhost}. One with another host names no file
     * here.
     */
    static Path fileOf(String text) {
        try {
            URI uri = new URI(text);
            String path = uri.getPath();
            if (!"file".equalsIgnoreCase(uri.getScheme()) || path == null || path.isEmpty()) {
                return null;
            }
            String host = uri.getHost();
            if (host != null && !host.isEmpty() && !host.equalsIgnoreCase("localhost")) {
                return null;
            }
            // A drive letter comes after a slash: /C:/work is C:/work.
            if (path.matches("/[A-Za-z]:.*") && java.io.File.separatorChar == '\\') {
                path = path.substring(1);
            }
            return Path.of(path).normalize();
        } catch (URISyntaxException | InvalidPathException ex) {
            return null;
        }
    }

    /**
     * Where the path that ends at {@code end} starts, or -1 when none does: the first place
     * from which what is there is the path of a file - absolute, from a separator or a drive
     * letter, which finds a path with spaces - or else relative to {@code dir}: the last word
     * or, for a path with spaces, the first of the words before it from which it is a file.
     */
    private static int pathStart(String line, int end, Path dir, BitSet remote) {
        for (int i = 0; i < end; i++) {
            if (remote.get(i)) {
                continue;
            }
            char c = line.charAt(i);
            boolean root = c == '/' && (i == 0 || line.charAt(i - 1) != '/')
                    || i + 2 < end && line.charAt(i + 1) == ':' && (line.charAt(i + 2) == '\\' || line.charAt(i + 2) == '/')
                            && Character.isLetter(c) && (i == 0 || !Character.isLetterOrDigit(line.charAt(i - 1)));
            if (root && isFile(line.substring(i, end), null)) {
                return i;
            }
        }
        if (dir == null) {
            return -1;
        }
        // The last word: the path as it is written most, with one look at the disk.
        int last = wordStart(line, end, end);
        if (last < end && !remote.get(last) && isFile(line.substring(last, end), dir)) {
            return last;
        }
        // With spaces in it, the path starts at an earlier word: the first from which it is a file.
        List<Integer> starts = new ArrayList<>();
        for (int at = last; at > 0 && starts.size() < MAX_STARTS;) {
            // Before the break that ends the word before this one.
            int before = at - 1;
            while (before > 0 && isBreak(line.charAt(before - 1))) {
                before--;
            }
            int word = wordStart(line, before, end);
            if (word < before) {
                starts.add(word);
            }
            // Always nearer the start of the line than the word before.
            at = Math.min(word, before);
        }
        for (int i = starts.size() - 1; i >= 0; i--) {
            int start = starts.get(i);
            if (!remote.get(start) && isFile(line.substring(start, end), dir)) {
                return start;
            }
        }
        return -1;
    }

    /**
     * Where the word that ends before {@code wordEnd} starts: after the break before it, and
     * after what is left there of the escape sequence that colours it. The path is to {@code end}.
     */
    private static int wordStart(String line, int wordEnd, int end) {
        int word = wordEnd;
        while (word > 0 && !isBreak(line.charAt(word - 1))) {
            word--;
        }
        Matcher colour = COLOUR_END.matcher(line).region(word, end);
        if (word > 0 && line.charAt(word - 1) == '\u001b' && colour.find()) {
            word = colour.end();
        }
        return word;
    }

    /** Whether {@code c} is not part of a path written without spaces. */
    private static boolean isBreak(char c) {
        return Character.isWhitespace(c) || c < ' ' || c == '"' || c == '\'' || c == '(' || c == ')';
    }

    private static boolean isFile(String path, Path dir) {
        Path file = resolve(path, dir);
        return file != null && FILES.get(file, Files::isRegularFile);
    }

    /** {@code path} as a path, against {@code dir} when it is relative; {@code null} when it is none, or relative with no folder. */
    private static Path resolve(String path, Path dir) {
        try {
            Path file = Path.of(path);
            if (!file.isAbsolute()) {
                if (dir == null) {
                    return null;
                }
                file = dir.resolve(file);
            }
            return file.normalize();
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    /**
     * The source file of the class {@code className} - as a stack trace writes it, a nested
     * class after a {@code $} - whose name is {@code fileName}: the file of that name in the
     * package of the class, in a source root of an open project - of the project {@code dir} is
     * in before any other. {@code null} when there is none.
     */
    private static Path sourceOf(String className, String fileName, Path dir) {
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        if (registry == null) {
            return null;
        }
        int packageEnd = className.lastIndexOf('.');
        String relative = (packageEnd < 0 ? "" : className.substring(0, packageEnd).replace('.', '/') + "/") + fileName;
        return SOURCES.get(new Frame(relative, dir), frame -> sourceIn(registry, relative, dir));
    }

    /** The file {@code relative} in a source root of an open project of {@code registry}, of the project {@code dir} is in first. */
    private static Path sourceIn(ProjectRegistry registry, String relative, Path dir) {
        for (OpenProject project : nearestFirst(openProjects(registry), dir)) {
            for (ProjectSourceRoots roots : Lookup.getDefault().lookupAll(ProjectSourceRoots.class)) {
                for (SourceRoot root : roots.roots(project)) {
                    FileObject source = root.root().getFileObject(relative);
                    java.io.File file = source == null || !source.isData() ? null : FileUtil.toFile(source);
                    if (file != null) {
                        return file.toPath();
                    }
                }
            }
        }
        return null;
    }

    /**
     * {@code projects} with those {@code dir} is in first, the innermost before the ones around
     * it, and the others after them in their order.
     */
    static List<OpenProject> nearestFirst(List<OpenProject> projects, Path dir) {
        if (dir == null || projects.size() < 2) {
            return projects;
        }
        List<OpenProject> ordered = new ArrayList<>(projects);
        // Stable: projects that are as near keep their order.
        ordered.sort(Comparator.comparingInt((OpenProject project) -> depthAround(project, dir)).reversed());
        return ordered;
    }

    /** How deep the folder of {@code project} is, when {@code dir} is it or is in it; -1 when it is not. */
    private static int depthAround(OpenProject project, Path dir) {
        try {
            Path root = Path.of(project.getPath()).normalize();
            return dir.normalize().startsWith(root) ? root.getNameCount() : -1;
        } catch (InvalidPathException | NullPointerException notAFolder) {
            return -1;
        }
    }

    private static final Object WATCH = new Object();
    /** The registry whose open projects {@link #open} is a copy of; guarded by {@link #WATCH}. */
    private static ProjectRegistry watched;
    /** The open projects of {@link #watched}, as last seen on the JavaFX thread. */
    private static volatile List<OpenProject> open = List.of();

    /**
     * The open projects, for a thread that is not the JavaFX one: a copy of the list of
     * {@code registry}, taken on the JavaFX thread and kept up to date there. The thread that
     * asks never waits for the JavaFX one: a build has the copy taken as it starts, on that
     * thread ({@link #watchProjects()}), and where none was, the JavaFX thread is asked for it
     * and there is no project until it has answered.
     */
    static List<OpenProject> openProjects(ProjectRegistry registry) {
        synchronized (WATCH) {
            if (watched == registry) {
                return open;
            }
        }
        Runnable watch = () -> {
            synchronized (WATCH) {
                if (watched == registry) {
                    return;
                }
                watched = registry;
                ObservableList<OpenProject> projects = registry.getOpenProjects();
                open = List.copyOf(projects);
                SOURCES.clear();
                projects.addListener((InvalidationListener) changed -> {
                    synchronized (WATCH) {
                        if (watched == registry) {
                            open = List.copyOf(projects);
                            // Where a class was found a moment ago is of the projects there were.
                            SOURCES.clear();
                        }
                    }
                });
            }
        };
        if (!hasToolkit()) {
            // No JavaFX thread to race with: the list is read as it is.
            watch.run();
        } else if (Platform.isFxApplicationThread()) {
            watch.run();
        } else {
            try {
                // No project for now, and the copy once the JavaFX thread has taken it.
                Platform.runLater(watch);
                return List.of();
            } catch (IllegalStateException notStarted) {
                // The toolkit is there and not started: no JavaFX thread yet, either.
                watch.run();
            }
        }
        synchronized (WATCH) {
            return watched == registry ? open : List.of();
        }
    }

    /**
     * Takes the copy of the open projects that the links of a build are found with, so that it
     * is there before the first line of the build: called as a build starts, on the JavaFX
     * thread, where the list is read. Without a project registry there is nothing to take.
     */
    static void watchProjects() {
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        if (registry != null) {
            openProjects(registry);
        }
    }

    /** Forgets what was found out a moment ago: for tests, which change files and projects faster than a build does. */
    static void forgetRecent() {
        FILES.clear();
        SOURCES.clear();
    }

    /** Whether there is a JavaFX toolkit to ask: there is none where a build runs with no window, as in a test. */
    private static boolean hasToolkit() {
        try {
            Platform.isFxApplicationThread();
            return true;
        } catch (RuntimeException noToolkit) {
            return false;
        }
    }

    /**
     * The link to {@code place}: it opens the file in the editor with the caret there. It holds
     * the path and the numbers only. A file that is gone by then, or has fewer lines, opens
     * nothing or at its end.
     * <p>
     * The file is read, to tell where the line is in it, off the thread the link is followed
     * on - the JavaFX thread -, in the encoding the editor reads it in; the editor opens once
     * that is known. Another link followed meanwhile takes its place: the last one followed is
     * the one that opens.
     */
    static OutputLink link(Place place) {
        Path file = place.file();
        int line = place.line();
        int column = place.column();
        return () -> open(file, line, column);
    }

    private static void open(Path file, int line, int column) {
        ContentManager editors = Lookup.getDefault().lookup(ContentManager.class);
        if (editors == null) {
            return;
        }
        open(editors, () -> FileUtil.toFileObject(file.toFile()), line, column);
    }

    /** Opens in {@code editors} the file {@code file} gives, if any, at its line and column: read, and found, off the calling thread. */
    static void open(ContentManager editors, Supplier<FileObject> file, int line, int column) {
        synchronized (OPENING) {
            long mine = OPENING.incrementAndGet();
            if (opening != null) {
                // Not started yet: it never is. Reading, it finds out when it is done.
                opening.cancel();
            }
            opening = OPENER.post(() -> open(editors, file, line, column, mine));
        }
    }

    private static void open(ContentManager editors, Supplier<FileObject> file, int line, int column, long mine) {
        {
            FileObject source = file.get();
            if (source == null) {
                return;
            }
            int offset = offsetIn(source, line, column);
            Runnable show = () -> {
                if (OPENING.get() == mine) {
                    editors.openFile(source, offset, offset);
                }
            };
            if (!hasToolkit()) {
                // No JavaFX thread to open it on, as in a test.
                show.run();
                return;
            }
            try {
                Platform.runLater(show);
            } catch (IllegalStateException notStarted) {
                show.run();
            }
        }
    }

    /**
     * The offset of column {@code column} of line {@code line} in {@code source} as the editor
     * has it: read in the encoding of the file, with its line breaks as one character each. 0
     * for a file that cannot be read.
     * <p>
     * The bytes are read as the editor reads them ({@code FileObject.asText}), so what the
     * encoding makes of a byte order mark - a character, or nothing - it makes here too.
     */
    static int offsetIn(FileObject source, int line, int column) {
        try {
            String text = new String(source.asBytes(), encodingOf(source));
            // A line break is one character in the editor, however the file writes it.
            return offset(text.replace("\r\n", "\n").replace('\r', '\n'), line, column);
        } catch (IOException ex) {
            Logger.getLogger(SourceLinks.class.getName()).log(Level.FINE, "Cannot read " + source, ex);
            return 0;
        }
    }

    /** The encoding the editor reads {@code source} in; UTF-8 where nothing can tell, as with no project system. */
    private static Charset encodingOf(FileObject source) {
        try {
            return FileEncodingQuery.getEncoding(source);
        } catch (RuntimeException | LinkageError ex) {
            Logger.getLogger(SourceLinks.class.getName()).log(Level.FINE, "No encoding for " + source, ex);
            return StandardCharsets.UTF_8;
        }
    }

    /** The offset in {@code text} of column {@code column} of line {@code line}, both from 1; of the start of the line without a column. */
    static int offset(String text, int line, int column) {
        int start = 0;
        for (int at = 1; at < line; at++) {
            int lineBreak = text.indexOf('\n', start);
            if (lineBreak < 0) {
                return text.length();
            }
            start = lineBreak + 1;
        }
        int end = text.indexOf('\n', start);
        if (end < 0) {
            end = text.length();
        }
        return Math.min(end, start + Math.max(0, column - 1));
    }
}
