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

import java.nio.file.Files;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import org.openide.util.NbBundle;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsStatus;

/**
 * A thin client over the {@code git} command line: repository detection, branch, status and commit.
 * Runs the command in {@code dir} and captures its output apart from what it says beside it - the
 * warnings of a hook, a helper or the configuration - which is no part of what is read.
 *
 * @since 1.0
 */
final class GitClient {

    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(GitClient.class.getName());

    /**
     * The exit code of a git command and what it wrote: its standard output when it succeeded, and
     * what it said of its failure - its standard error, or its output when that is empty - when not.
     */
    record Result(int exitCode, String output) {
    }

    /** The threads that read what a command writes while it is waited for. */
    static final ExecutorService READERS = Executors.newVirtualThreadPerTaskExecutor();
    /** How long a wait for a command lasts before it is asked whether it is still wanted. */
    private static final int POLL_MILLIS = 50;

    private GitClient() {
    }

    static boolean isRepository(Path dir) {
        return result(dir, "rev-parse", "--is-inside-work-tree").exitCode() == 0;
    }

    static Path rootOf(Path dir) {
        Result result = result(dir, "rev-parse", "--show-toplevel");
        return result.exitCode() == 0 ? Path.of(result.output().trim()) : dir;
    }

    static String branch(Path root) {
        Result result = result(root, "rev-parse", "--abbrev-ref", "HEAD");
        return result.exitCode() == 0 ? result.output().trim() : "";
    }

    /**
     * The changed files in {@code dir} and under it, with the index and the working tree told apart, so
     * that one read serves every {@link org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode}. Their
     * paths are relative to the repository root, whatever {@code dir} is. Untracked files are listed
     * one by one, not by folder.
     */
    /**
     * Whether git counts, in the repository at {@code root}, whether a file can be run:
     * {@code core.fileMode}, which is on unless it is set off - as on a disk that keeps no such
     * permission.
     */
    static boolean tracksFileMode(Path root, BooleanSupplier cancelled) {
        Output output = run(root, Map.of(), cancelled, "config", "--type=bool", "--get", "core.fileMode");
        return !(output.exitCode() == 0 && "false".equals(new String(output.output(), StandardCharsets.UTF_8).strip()));
    }

    static VcsStatus status(Path dir) throws IOException {
        return status(dir, () -> false);
    }

    /**
     * As {@link #status(Path)}, given up when {@code cancelled} says the status is no longer
     * wanted: git is ended.
     *
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static VcsStatus status(Path dir, BooleanSupplier cancelled) throws IOException {
        // Asked for in the background too: without the lock of the index, which git takes to keep
        // what it found, and which an Add or a Commit of that moment would fail for.
        Output output = run(dir, Map.of("GIT_OPTIONAL_LOCKS", "0"), cancelled, "status", "--porcelain=v2", "-z", "--untracked-files=all",
                "--", ".");
        // Read as is: the status records end with a NUL and their paths may hold any other character.
        Result result = new Result(output.exitCode(), output.exitCode() == 0 || output.error().isBlank()
                ? new String(output.output(), StandardCharsets.UTF_8) : output.error());
        if (result.exitCode() != 0) {
            throw new IOException(result.output());
        }
        try {
            return GitStatusParser.parse(result.output());
        } catch (IllegalArgumentException ex) {
            throw new IOException(ex.getMessage(), ex);
        }
    }

    /**
     * The content the file at {@code path}, relative to {@code root}, has in the last commit; see
     * {@link GitContentReader#head}. A file not in the commit, a binary one, one too large, and a
     * failure to read are each told as what they are.
     *
     * @param charset what the bytes git stores spell text in; see {@link #storedCharset}
     * @param maxBytes the largest file to read
     * @param cancelled whether the content is no longer wanted
     * @throws CancellationException when it was cancelled, or the thread interrupted
     */
    static GitContent headContent(Path root, String path, Charset charset, long maxBytes,
            BooleanSupplier cancelled) {
        return GitContentReader.head(root, path, charset, maxBytes, cancelled);
    }

    /**
     * The content the file at {@code path}, relative to {@code root}, has in the index - what the
     * next commit takes - as {@link #headContent} tells that of the commit; see
     * {@link GitContentReader#index}.
     */
    static GitContent indexContent(Path root, String path, Charset charset, long maxBytes,
            BooleanSupplier cancelled) {
        return GitContentReader.index(root, path, charset, maxBytes, cancelled);
    }

    /**
     * The charset of what git stores of the file at {@code path}, whose text in the working tree
     * is in {@code working}: that one, unless the file has a {@code working-tree-encoding}
     * attribute, with which git converts it on checkout and stores it as UTF-8. The attribute is
     * read where the content is: from the attributes of the last commit for
     * {@link #headContent}, from those in the index for {@link #indexContent} - not from the
     * working tree, whose attributes may have changed since.
     *
     * @param committed whether the content is that of the last commit, not of the index
     */
    static Charset storedCharset(Path root, String path, Charset working, boolean committed) {
        return storedCharset(root, path, working, committed, () -> false);
    }

    /**
     * As {@link #storedCharset(Path, String, Charset, boolean)}, given up when {@code cancelled}
     * says the content is no longer wanted: git is not started for it, or is ended.
     *
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static Charset storedCharset(Path root, String path, Charset working, boolean committed,
            BooleanSupplier cancelled) {
        return storedCharset(root, path, working, committed ? "HEAD" : null, cancelled);
    }

    /**
     * As {@link #storedCharset(Path, String, Charset, boolean, BooleanSupplier)}, of what the
     * commit {@code revision} names has of the file: the attribute is read from the attributes of
     * that commit. For {@code null} it is read from those in the index.
     * <p>
     * The attributes of a commit are asked with {@code git check-attr --source}, which git has
     * since 2.40. An older one - the git of Xcode was 2.39 for long - refuses the option: it is
     * then asked for the attributes in the index, which every git knows. Those are the ones of
     * the commit unless the attribute of the file was changed since: a file git converts is then
     * read as converted all the same, and only one whose attribute came or went between that
     * commit and the index is read in the wrong charset, as nothing better is known of it.
     *
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static Charset storedCharset(Path root, String path, Charset working, String revision,
            BooleanSupplier cancelled) {
        Output attribute = attribute(root, path, revision != null ? commitAttributes + revision : "--cached",
                cancelled);
        if (revision != null && attribute.exitCode() == UNKNOWN_OPTION) {
            if (OLDER_GIT_SAID.compareAndSet(false, true)) {
                // Said once, where what goes on with git is said: near, and not exact.
                LOG.info("This git is older than 2.40 and cannot read the attributes of a commit:"
                        + " those in the index are used, which differ for a file whose attributes changed since.");
            }
            attribute = attribute(root, path, "--cached", cancelled);
        }
        // "<path> NUL <attribute> NUL <value> NUL"; no commit yet is no attribute.
        String[] fields = new String(attribute.output(), StandardCharsets.UTF_8).split("\u0000");
        boolean converted = attribute.exitCode() == 0 && fields.length == 3
                && !List.of("unspecified", "unset", "set").contains(fields[2]);
        return converted ? StandardCharsets.UTF_8 : working;
    }

    /** Whether it was said already that this git has no attributes of a commit. */
    private static final java.util.concurrent.atomic.AtomicBoolean OLDER_GIT_SAID =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** What git ends with when it is given an option it does not know: its usage, and this. */
    private static final int UNKNOWN_OPTION = 129;
    /**
     * The option of {@code check-attr} that names the commit whose attributes are asked for, up
     * to the commit. Another one in tests, for a git that does not know it.
     */
    static String commitAttributes = "--source=";

    private static Output attribute(Path root, String path, String from, BooleanSupplier cancelled) {
        return run(root, Map.of("GIT_LITERAL_PATHSPECS", "1"), cancelled, "check-attr", from, "-z",
                "working-tree-encoding", "--", path);
    }

    /** Creates a repository in {@code dir}, as {@code git init}. */
    static Result init(Path dir) {
        return result(dir, "init");
    }

    /**
     * Commits every change in {@code dir} and under it as the working tree has it, the untracked files
     * as well: what the index held of them before does not matter. A change staged and undone on disk
     * is therefore no change, and nothing is committed where no other is left.
     *
     * <p>Nothing is staged or committed while a file in {@code dir} is conflicted: staging it would
     * tell git the conflict is resolved, with the conflict markers as its content.
     *
     * @return the result of the command that failed, or of the commit
     */
    static Result commitAll(Path dir, String message) {
        return commitAll(dir, GitCommitDraft.of(message));
    }

    /** As {@link #commitAll(Path, String)}, with more told of the commit than its message. */
    static Result commitAll(Path dir, GitCommitDraft draft) {
        Result refused = draft.refused(dir);
        if (refused != null) {
            return refused;
        }
        try {
            if (status(dir).hasConflicts()) {
                return new Result(1, NbBundle.getMessage(GitClient.class, "Git.commit.conflicts"));
            }
        } catch (IOException ex) {
            return new Result(1, ex.getMessage());
        }
        Result add = addAll(dir);
        if (add.exitCode() != 0) {
            return add;
        }
        // A merge is concluded by its commit, even one that changes nothing here.
        if (draft.amended() == null && !isMerging(dir) && result(dir, "diff", "--cached", "--quiet", "--", ".").exitCode() == 0) {
            return new Result(0, "");
        }
        return commit(dir, draft);
    }

    /**
     * How git names {@code path}, a file or a folder of the working tree at {@code root}, from
     * there: with {@code /} between its folders, and {@code .} for the tree itself. As it is on
     * disk, whatever links lead to it; one that is a link itself is the link, which is what git
     * keeps, and not what it leads to. {@code null} for one that is not in the tree.
     */
    static String named(Path root, Path path) {
        Path tree = real(root);
        Path file = entry(root, path);
        if (!file.startsWith(tree)) {
            return null;
        }
        String named = tree.relativize(file).toString().replace(java.io.File.separatorChar, '/');
        return named.isEmpty() ? "." : named;
    }

    /**
     * Whether {@code path}, in the working tree at {@code root}, is a folder to git: not a link
     * to one, which is a file to it.
     */
    static boolean isFolder(Path root, Path path) {
        return java.nio.file.Files.isDirectory(entry(root, path), java.nio.file.LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * {@code path} as it is on disk: a link in the tree at {@code root} as the link. A link from
     * elsewhere to the tree or into it - a project opened through one - is what it leads to.
     */
    private static Path entry(Path root, Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (java.nio.file.Files.isSymbolicLink(absolute) && !absolute.equals(root.toAbsolutePath().normalize())) {
            Path link = real(absolute.getParent()).resolve(absolute.getFileName());
            if (link.startsWith(real(root))) {
                return link;
            }
        }
        return real(absolute);
    }

    /** As it is on disk; of what is not there, as far up as it is. */
    private static Path real(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        try {
            return absolute.toRealPath();
        } catch (IOException gone) {
            Path parent = absolute.getParent();
            return parent == null ? absolute : real(parent).resolve(absolute.getFileName());
        }
    }

    /** Whether {@code file} is {@code named}, or in it: what git names with {@code /}. */
    static boolean within(String named, String file) {
        return file != null && (".".equals(named) || file.equals(named) || file.startsWith(named + "/"));
    }

    /**
     * Stages {@code path}, a file or a folder of the working tree at {@code root}, as it is on
     * disk: what changed in it, what is new and what is gone. Of a file in conflict it says the
     * conflict is resolved, as {@code git add} does. Its name is taken as it is written, whatever
     * characters it has.
     */
    static Result add(Path root, Path path) {
        String named = named(root, path);
        if (named == null) {
            return new Result(1, NbBundle.getMessage(GitClient.class, "Git.selection.outside", path));
        }
        return result(root, "--literal-pathspecs", "add", "-A", "--", named);
    }

    /**
     * Commits the changes of {@code path}, a file or a folder of the working tree at
     * {@code root}, as the working tree has them, the untracked files as well, and no other
     * change: what is staged elsewhere stays staged. Of the tree itself it is
     * {@link #commitAll(Path, String)}.
     *
     * <p>Nothing is staged or committed while a file of {@code path} is conflicted, nor while a
     * merge is not finished: git commits a merge as a whole. A file that was moved is committed
     * where it is; that it is gone from where it was is a change of that place.
     *
     * @return the result of the command that failed, or of the commit
     */
    static Result commitOf(Path root, Path path, String message) {
        return commitOf(root, path, GitCommitDraft.of(message));
    }

    /** As {@link #commitOf(Path, Path, String)}, with more told of the commit than its message. */
    static Result commitOf(Path root, Path path, GitCommitDraft draft) {
        Result refused = draft.refused(root);
        if (refused != null) {
            return refused;
        }
        String named = named(root, path);
        if (named == null) {
            return new Result(1, NbBundle.getMessage(GitClient.class, "Git.selection.outside", path));
        }
        if (".".equals(named)) {
            return commitAll(root, draft);
        }
        try {
            if (status(root).files().stream().anyMatch(file -> file.conflicted() && within(named, file.path()))) {
                return new Result(1, NbBundle.getMessage(GitClient.class, "Git.commit.conflicts"));
            }
        } catch (IOException ex) {
            return new Result(1, ex.getMessage());
        }
        if (isMerging(root)) {
            return new Result(1, NbBundle.getMessage(GitClient.class, "Git.commit.merging"));
        }
        Result add = add(root, path);
        if (add.exitCode() != 0) {
            return add;
        }
        if (draft.amended() == null && result(root, "--literal-pathspecs", "diff", "--cached", "--quiet", "--", named)
                .exitCode() == 0) {
            return new Result(0, "");
        }
        List<String> command = new ArrayList<>(List.of("--literal-pathspecs"));
        command.addAll(List.of(draft.command("--", named)));
        return result(root, draft.environment(), command.toArray(String[]::new));
    }

    /**
     * As {@link #commitOf(Path, Path, String)}, of the files at {@code paths}: those chosen among
     * the changes of a folder, each as git names it from {@code root}, with where it was for one
     * that was moved. The other changes of the folder stay as they are, staged or not.
     */
    static Result commitOf(Path root, List<String> paths, String message) {
        return commitOf(root, paths, GitCommitDraft.of(message));
    }

    /**
     * As {@link #commitOf(Path, List, String)}, with more told of the commit than its message. One
     * that is amended may be given no file: only what is told of it changes then, and what is
     * staged stays staged.
     */
    static Result commitOf(Path root, List<String> paths, GitCommitDraft draft) {
        Result refused = draft.refused(root);
        if (refused != null) {
            return refused;
        }
        if (paths.isEmpty()) {
            return result(root, draft.environment(), draft.command("--only"));
        }
        try {
            if (status(root).files().stream().anyMatch(file -> file.conflicted() && paths.contains(file.path()))) {
                return new Result(1, NbBundle.getMessage(GitClient.class, "Git.commit.conflicts"));
            }
        } catch (IOException ex) {
            return new Result(1, ex.getMessage());
        }
        if (isMerging(root)) {
            return new Result(1, NbBundle.getMessage(GitClient.class, "Git.commit.merging"));
        }
        Result add = stage(root, Map.of("LC_ALL", "C"), paths);
        return add.exitCode() != 0 ? add : withPaths(root, draft.environment(), paths, draft.command());
    }

    /** Stages the files at {@code paths} as they are on disk, in the index {@code environment} tells. */
    static Result stage(Path root, Map<String, String> environment, List<String> paths) {
        // What is neither on disk nor in the index has nothing left to stage - where a file was
        // before it was moved with git, say - and git would call staging it a failure.
        List<String> gone = paths.stream()
                .filter(path -> !java.nio.file.Files.exists(root.resolve(path), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                .toList();
        List<String> staged = paths;
        if (!gone.isEmpty()) {
            Result index = result(root, environment, "ls-files", "-z");
            if (index.exitCode() != 0) {
                return index;
            }
            // One in conflict is there up to three times, once for each side of it.
            java.util.Set<String> kept = new java.util.HashSet<>(List.of(index.output().split("\0")));
            staged = paths.stream().filter(path -> !gone.contains(path) || kept.contains(path)).toList();
        }
        return staged.isEmpty() ? new Result(0, "") : withPaths(root, environment, staged, "add", "-A");
    }

    /**
     * Runs the git command {@code args} in {@code root} on the files at {@code paths}, however
     * many they are: they are given to it in a file, each as it is written, and not on its
     * command line, which has room for so many and no more. For the commands that read their
     * paths so ({@code --pathspec-from-file}): add, commit, reset and checkout, of a git no
     * older than 2.26.
     */
    static Result withPaths(Path root, List<String> paths, String... args) {
        return withPaths(root, Map.of(), paths, args);
    }

    /** As the other, with {@code environment} added to that of the command. */
    static Result withPaths(Path root, Map<String, String> environment, List<String> paths, String... args) {
        java.nio.file.Path list = null;
        try {
            list = java.nio.file.Files.createTempFile("nbfx-git-paths", ".txt");
            // Each ended by a NUL: a path may hold any other character, a line break too.
            java.nio.file.Files.writeString(list, String.join("\0", paths) + "\0", StandardCharsets.UTF_8);
            List<String> command = new java.util.ArrayList<>(List.of("--literal-pathspecs"));
            command.addAll(List.of(args));
            command.add("--pathspec-from-file=" + list);
            command.add("--pathspec-file-nul");
            Map<String, String> all = new java.util.HashMap<>(Map.of("LC_ALL", "C"));
            all.putAll(environment);
            return result(root, all, command.toArray(String[]::new));
        } catch (IOException ex) {
            return new Result(1, ex.getMessage() == null ? ex.toString() : ex.getMessage());
        } finally {
            if (list != null) {
                try {
                    java.nio.file.Files.deleteIfExists(list);
                } catch (IOException ex) {
                    LOG.log(java.util.logging.Level.FINE, "The list of paths was not deleted", ex);
                }
            }
        }
    }

    /** Stages every change in {@code dir} and under it. */
    static Result addAll(Path dir) {
        return result(dir, "add", "-A", "--", ".");
    }

    /**
     * Commits what {@link #addAll(Path)} staged. In a folder below the repository root only the changes in that folder
     * are committed, as NetBeans commits a project that shares its repository with others. At the
     * root it is a plain commit, and so it is while merging, wherever {@code dir} is: git concludes
     * a merge as a whole or not at all, and refuses the commit of a part of it.
     */
    static Result commit(Path dir, String message) {
        return commit(dir, GitCommitDraft.of(message));
    }

    private static Result commit(Path dir, GitCommitDraft draft) {
        return result(dir, draft.environment(),
                isRoot(dir) || isMerging(dir) ? draft.command() : draft.command("--", "."));
    }

    /** Whether a merge was started in the repository of {@code dir} and is not yet committed. */
    static boolean isMerging(Path dir) {
        return result(dir, "rev-parse", "--quiet", "--verify", "MERGE_HEAD").exitCode() == 0;
    }

    private static boolean isRoot(Path dir) {
        try {
            return Files.isSameFile(dir, rootOf(dir));
        } catch (IOException ex) {
            return false;
        }
    }

    private static Result result(Path dir, String... args) {
        return result(dir, Map.of(), args);
    }

    /** As {@link #result(Path, String...)}, with {@code environment} added to that of the command. */
    static Result result(Path dir, Map<String, String> environment, String... args) {
        return result(run(dir, environment, args));
    }

    /**
     * As {@link #result(Path, Map, String...)}, unless {@code cancelled} says meanwhile that the
     * result is no longer wanted: the command is then ended, or not started.
     *
     * @throws CancellationException when cancelled or interrupted; the thread stays interrupted
     */
    static Result result(Path dir, Map<String, String> environment, BooleanSupplier cancelled, String... args) {
        return result(run(dir, environment, cancelled, args));
    }

    static Result result(Output output) {
        // Read as is: the status records end with a NUL and their paths may hold any other character.
        return new Result(output.exitCode(), output.exitCode() == 0 || output.error().isBlank()
                ? new String(output.output(), StandardCharsets.UTF_8) : output.error());
    }

    /** What a command wrote, as bytes, what it said beside it, and its exit code. */
    record Output(int exitCode, byte[] output, String error) {
    }

    /**
     * Runs a command to its end. A thread interrupted while it waits ends the command, stays
     * interrupted, and gets a failure for a result.
     */
    private static Output run(Path dir, Map<String, String> environment, String... args) {
        try {
            return run(dir, environment, () -> false, args);
        } catch (CancellationException ex) {
            return new Output(1, new byte[0], "Interrupted");
        }
    }

    /**
     * Runs a command to its end, unless {@code cancelled} says meanwhile that its result is no
     * longer wanted, or the thread is interrupted: the command is then ended. What cannot be read
     * of its output is a failure, never an output with less in it.
     *
     * @throws CancellationException when cancelled or interrupted; the thread stays interrupted
     */
    static Output run(Path dir, Map<String, String> environment, BooleanSupplier cancelled, String... args) {
        return run(dir, environment, cancelled, null, args);
    }

    /**
     * As {@link #run(Path, Map, BooleanSupplier, String...)}, with what the command reads: all of
     * {@code input} is written to it, and then it is told there is no more.
     *
     * @param input what the command is given to read, or {@code null} for nothing
     */
    static Output run(Path dir, Map<String, String> environment, BooleanSupplier cancelled, byte[] input,
            String... args) {
        // Not started for a result nobody wants.
        if (cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        Process process;
        try {
            process = start(dir, environment, args);
        } catch (IOException ex) {
            return new Output(1, new byte[0], String.valueOf(ex.getMessage()));
        }
        // Both read while the command writes: one that fills a stream waits for it to be read.
        Future<byte[]> error = READERS.submit(() -> process.getErrorStream().readAllBytes());
        Future<byte[]> output = READERS.submit(() -> process.getInputStream().readAllBytes());
        // Written while what it says is read: a command that says much before it has read all waits for neither.
        Future<?> fed = input == null ? null : READERS.submit(() -> {
            try (java.io.OutputStream to = process.getOutputStream()) {
                to.write(input);
            }
            return null;
        });
        try {
            byte[] written = await(output, process, cancelled);
            String said = new String(await(error, process, cancelled), StandardCharsets.UTF_8);
            while (!process.waitFor(POLL_MILLIS, TimeUnit.MILLISECONDS)) {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException();
                }
            }
            if (fed != null && process.exitValue() == 0) {
                // Ended well without having been given all it was to read: what it says is not
                // of that, and is not taken for it. One that failed says why itself.
                await(fed, process, cancelled);
            }
            return new Output(process.exitValue(), written, said);
        } catch (IOException ex) {
            return new Output(1, new byte[0], NbBundle.getMessage(GitClient.class, "Git.output.unread",
                    String.valueOf(ex.getMessage())));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } finally {
            // Ended if it still runs: after a cancellation, or what could not be read.
            process.destroyForcibly();
            error.cancel(true);
            output.cancel(true);
            if (fed != null) {
                fed.cancel(true);
            }
        }
    }

    /** Starts {@code git} with {@code args} in {@code dir}. */
    static Process start(Path dir, Map<String, String> environment, String... args) throws IOException {
        List<String> command = new ArrayList<>(args.length + 3);
        command.add("git");
        command.add("-C");
        command.add(dir.toString());
        command.addAll(List.of(args));
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().putAll(environment);
        return builder.start();
    }

    /**
     * What {@code reading} reads of {@code process}, waited for while asking whether it is still
     * wanted: when it is not, or the thread is interrupted, the process is ended, which ends the
     * read too.
     *
     * @throws IOException when the read failed
     * @throws CancellationException when cancelled or interrupted; the thread stays interrupted
     */
    static <T> T await(Future<T> reading, Process process, BooleanSupplier cancelled) throws IOException {
        while (true) {
            try {
                return reading.get(POLL_MILLIS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                if (cancelled.getAsBoolean()) {
                    process.destroyForcibly();
                    reading.cancel(true);
                    throw new CancellationException();
                }
            } catch (ExecutionException ex) {
                throw ex.getCause() instanceof IOException failed ? failed : new IOException(ex.getCause());
            } catch (InterruptedException ex) {
                process.destroyForcibly();
                reading.cancel(true);
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
        }
    }
}
