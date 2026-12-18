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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.openide.util.NbBundle;

/**
 * Checkout Revision, Checkout Files and Revert Modifications, as git does them: what is checked
 * out of the repository, what the file or the folder selected is taken back to, and what is
 * undone of its changes. The name of the file is given to git as it is written, whatever
 * characters it has; a revision that is typed is given as one, and never as an option.
 *
 * @since 1.2
 */
final class GitRevert {

    /** What Revert Modifications undoes, as NetBeans has it. */
    enum Kind {
        /** Every change that is not committed, in the working tree and in the index: as the last commit. */
        ALL,
        /** The changes of the working tree that are not staged: as the index. */
        WORKING_TREE,
        /** What is staged, and nothing on disk: the index as the last commit. */
        INDEX
    }

    /** What Reset does with the changes since the commit it goes back to. */
    enum Reset {
        /** Kept, and staged. */
        SOFT,
        /** Kept on disk, and not staged. */
        MIXED,
        /** Lost, also those that were never committed. */
        HARD
    }

    private GitRevert() {
    }

    /** Whether {@code revision} can be given to git as one: something, in one word, that is no option. */
    static boolean valid(String revision) {
        return revision != null && !revision.isBlank() && !revision.strip().startsWith("-")
                && revision.strip().chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c));
    }

    /**
     * Checks {@code revision} out: a branch of the repository as the branch to be on, anything
     * else - a branch of a remote, a tag, a commit - as its commit, on no branch. With
     * {@code branch}, a new branch of that name is started there and checked out.
     *
     * @param branch the name of a branch to start, or {@code null}
     */
    static GitClient.Result checkoutRevision(Path root, String revision, String branch) {
        if (!valid(revision) || branch != null && !GitRemotes.validBranch(branch)) {
            return new GitClient.Result(1, NbBundle.getMessage(GitRevert.class, "Git.checkout.invalid",
                    valid(revision) ? branch : revision));
        }
        String named = revision.strip();
        if (branch != null) {
            return git(root, "checkout", GitCommits.NO_OVERWRITE_IGNORE, "-b", branch.strip(), named, "--");
        }
        boolean local = git(root, "show-ref", "--verify", "--quiet", "refs/heads/" + named).exitCode() == 0;
        return local ? git(root, "checkout", GitCommits.NO_OVERWRITE_IGNORE, named, "--")
                : git(root, "checkout", GitCommits.NO_OVERWRITE_IGNORE, "--detach", named, "--");
    }

    /**
     * Takes {@code path}, a file or a folder of the working tree at {@code root}, back to what
     * it is in {@code revision}, on disk and in the index; with {@code null}, to what it is in
     * the index, on disk. Its changes since are lost. What is new in it stays.
     */
    static GitClient.Result checkoutFiles(Path root, Path path, String revision) {
        String named = GitClient.named(root, path);
        if (named == null) {
            return outside(path);
        }
        if (revision == null) {
            return git(root, "--literal-pathspecs", "checkout", "--", named);
        }
        if (!valid(revision)) {
            return new GitClient.Result(1, NbBundle.getMessage(GitRevert.class, "Git.checkout.invalid", revision));
        }
        return git(root, "--literal-pathspecs", "checkout", revision.strip(), "--", named);
    }

    /**
     * Undoes the changes of {@code path}, a file or a folder of the working tree at {@code root},
     * that are not committed: those {@code kind} tells. A file that was added and never committed
     * is no longer staged, and stays on disk as a new one.
     *
     * @param removeNew whether the files and folders git does not keep are deleted as well; not
     *        those it ignores, and nothing for {@link Kind#INDEX}, which changes nothing on disk
     * @return the result of the command that failed, or of the last
     */
    static GitClient.Result revert(Path root, Path path, Kind kind, boolean removeNew) {
        String named = GitClient.named(root, path);
        if (named == null) {
            return outside(path);
        }
        GitClient.Result done = new GitClient.Result(0, "");
        if (kind != Kind.WORKING_TREE) {
            done = git(root, "--literal-pathspecs", "reset", "--quiet", "HEAD", "--", named);
        }
        // Nothing to take back from an index that has nothing of it: git would call that a failure.
        if (done.exitCode() == 0 && kind != Kind.INDEX
                && !git(root, "--literal-pathspecs", "ls-files", "--", named).output().isBlank()) {
            done = git(root, "--literal-pathspecs", "checkout", "--", named);
        }
        if (done.exitCode() == 0 && kind != Kind.INDEX && removeNew) {
            done = git(root, "--literal-pathspecs", "clean", "--force", "-d", "--quiet", "--", named);
        }
        return done;
    }

    /**
     * As {@link #checkoutFiles(Path, Path, String)}, of the files at {@code paths}: those chosen
     * among the files of a folder that differ, each as git names it from {@code root}. The
     * others of the folder stay as they are.
     */
    static GitClient.Result checkoutFiles(Path root, List<String> paths, String revision) {
        if (revision == null) {
            return GitClient.withPaths(root, paths, "checkout");
        }
        if (!valid(revision)) {
            return new GitClient.Result(1, NbBundle.getMessage(GitRevert.class, "Git.checkout.invalid", revision));
        }
        return GitClient.withPaths(root, paths, "checkout", revision.strip());
    }

    /** Takes the branch checked out to {@code revision}, with what is changed since then as {@code kind} tells. */
    static GitClient.Result reset(Path root, String revision, Reset kind) {
        if (!valid(revision)) {
            return new GitClient.Result(1, NbBundle.getMessage(GitRevert.class, "Git.checkout.invalid", revision));
        }
        return git(root, "reset", "--quiet", "--" + kind.name().toLowerCase(java.util.Locale.ROOT), revision.strip(), "--");
    }

    /** How many paths a command is given on its line at once, where it reads them from nowhere else. */
    private static final int AT_ONCE = 100;

    /**
     * As {@link #revert(Path, Path, Kind, boolean)}, of the files at {@code paths}: those chosen
     * among the changes of a folder, each as git names it from {@code root}, with where it was
     * for one that was moved. The other changes of the folder stay.
     */
    static GitClient.Result revert(Path root, List<String> paths, Kind kind, boolean removeNew) {
        GitClient.Result done = new GitClient.Result(0, "");
        if (kind != Kind.WORKING_TREE) {
            done = GitClient.withPaths(root, paths, "reset", "--quiet", "HEAD");
        }
        if (done.exitCode() == 0 && kind != Kind.INDEX) {
            // Only what the index has of them: of a path it has nothing of, git would call it a failure.
            List<String> kept = new ArrayList<>();
            for (List<String> some : some(paths)) {
                GitClient.Result listed = git(root, with(some, "--literal-pathspecs", "ls-files", "-z", "--"));
                if (listed.exitCode() != 0) {
                    return listed;
                }
                for (String file : listed.output().split("\0")) {
                    if (!file.isEmpty()) {
                        kept.add(file);
                    }
                }
            }
            if (!kept.isEmpty()) {
                done = GitClient.withPaths(root, kept, "checkout");
            }
        }
        if (done.exitCode() == 0 && kind != Kind.INDEX && removeNew) {
            for (List<String> some : some(paths)) {
                done = git(root, with(some, "--literal-pathspecs", "clean", "--force", "-d", "--quiet", "--"));
                if (done.exitCode() != 0) {
                    break;
                }
            }
        }
        return done;
    }

    /** {@code paths}, no more than {@link #AT_ONCE} at a time. */
    private static List<List<String>> some(List<String> paths) {
        List<List<String>> some = new ArrayList<>();
        for (int from = 0; from < paths.size(); from += AT_ONCE) {
            some.add(paths.subList(from, Math.min(paths.size(), from + AT_ONCE)));
        }
        return some;
    }

    private static String[] with(List<String> paths, String... args) {
        List<String> command = new ArrayList<>(List.of(args));
        command.addAll(paths);
        return command.toArray(String[]::new);
    }

    private static GitClient.Result outside(Path path) {
        return new GitClient.Result(1, NbBundle.getMessage(GitRevert.class, "Git.selection.outside", path));
    }

    private static GitClient.Result git(Path root, String... args) {
        // What git says is shown: in its own words, whatever the language of the machine.
        return GitClient.result(root, Map.of("LC_ALL", "C"), args);
    }
}
