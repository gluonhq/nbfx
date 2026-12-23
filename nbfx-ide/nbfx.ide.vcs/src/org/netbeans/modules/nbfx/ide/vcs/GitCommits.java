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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Commit;
import org.openide.util.NbBundle;

/**
 * What is done with a commit of the history, through the {@code git} command line: checked out,
 * branched from, tagged, applied again where the repository is now, undone, and written out as a
 * patch. Each runs on the calling thread and answers with what git said.
 * <p>
 * A commit that merges others is applied again and undone as what it brought to the first of the
 * lines it joined, which is how the history lists its files.
 *
 * @since 1.8
 */
final class GitCommits {

    /** What git says is matched, and shown, as said, not translated. */
    private static final Map<String, String> ENVIRONMENT = Map.of("LC_ALL", "C");

    /**
     * For a checkout: a file git is told to ignore is not written over. Left to itself git takes
     * such a file for one that can be made again, and puts in its place, without a word, the
     * file the commit checked out has there. With this it refuses, as it does for a file it
     * does not know of at all.
     */
    static final String NO_OVERWRITE_IGNORE = "--no-overwrite-ignore";

    private GitCommits() {
    }

    /**
     * What git was left in the middle of: applying a commit, or undoing one, stopped where what
     * it changes is changed otherwise too, until that is solved and it is gone on with, or it is
     * given up.
     */
    enum Unfinished {
        CHERRY_PICK("cherry-pick", "CHERRY_PICK_HEAD"),
        REVERT("revert", "REVERT_HEAD");

        private final String command;
        private final String mark;

        Unfinished(String command, String mark) {
            this.command = command;
            this.mark = mark;
        }
    }

    /** What the repository at {@code root} is in the middle of, or {@code null} for nothing of this. */
    static Unfinished unfinished(Path root) {
        for (Unfinished kind : Unfinished.values()) {
            // The commit being applied or undone, kept by git while it is not done with it.
            if (git(root, "rev-parse", "--quiet", "--verify", kind.mark).exitCode() == 0) {
                return kind;
            }
        }
        return null;
    }

    /** Gives {@code unfinished} up: the branch and the working tree are as they were before it. */
    static GitClient.Result abort(Path root, Unfinished unfinished) {
        return git(root, unfinished.command, "--abort");
    }

    /**
     * Goes on with {@code unfinished} once what stopped it is solved and added: commits it, with
     * the message it had. Refused by git while a file is still in conflict.
     */
    static GitClient.Result proceed(Path root, Unfinished unfinished) {
        // No editor for the message: the one it has is kept.
        return git(root, "-c", "core.editor=true", unfinished.command, "--continue");
    }

    /**
     * Whether a file git keeps has changes that are not committed, staged or not: what a checkout
     * may refuse to go over, or carry to what it checks out. Files it does not keep are not
     * counted; {@code false} too where git cannot tell.
     */
    static boolean hasChanges(Path root, BooleanSupplier cancelled) {
        GitClient.Result result = GitClient.result(root, ENVIRONMENT, cancelled, "status", "--porcelain",
                "--untracked-files=no");
        return result.exitCode() == 0 && !result.output().isBlank();
    }

    /**
     * The files a checkout of {@code commit} would write over and lose something of, which is
     * what git refuses it for: those it keeps that have changes not committed, staged or not,
     * and that {@code commit} has otherwise than the commit checked out; and those on disk that
     * it does not keep - ignored or not - where {@code commit} has a file and the commit checked
     * out has none - or has a file where {@code commit} has a folder: then that file, which is
     * in the way of all the folder holds - or has a folder where {@code commit} has a file,
     * and something in that folder is not what git takes away with it: then that folder. By
     * their paths in the repository, in their order. A change git would carry
     * along - of a file the two commits have the same - is not among them. None where git
     * cannot tell. Runs git and asks the disk: not for the FX thread.
     */
    static List<String> overwrittenBy(Path root, Commit commit, BooleanSupplier cancelled) {
        GitClient.Result changed = GitClient.result(root, ENVIRONMENT, cancelled, "diff", "--name-only", "-z",
                "--no-renames", "HEAD", "--");
        GitClient.Result between = GitClient.result(root, ENVIRONMENT, cancelled, "diff", "--name-status", "-z",
                "--no-renames", "HEAD", commit.id(), "--");
        if (changed.exitCode() != 0 || between.exitCode() != 0) {
            return List.of();
        }
        Set<String> notCommitted = new HashSet<>(List.of(changed.output().split("\0")));
        Set<String> lost = new TreeSet<>();
        String[] fields = between.output().split("\0");
        // What the commit checked out keeps and the other has not: not in the way, git takes it away.
        Set<String> leaves = new HashSet<>();
        for (int i = 0; i + 1 < fields.length; i += 2) {
            if (fields[i].startsWith("D")) {
                leaves.add(fields[i + 1]);
            }
        }
        for (int i = 0; i + 1 < fields.length; i += 2) {
            String path = fields[i + 1];
            if (notCommitted.contains(path)) {
                lost.add(path);
            } else if (fields[i].startsWith("A")) {
                // Not kept, or it would be told as changed: one the commit would put its own over.
                String inTheWay = inTheWay(root, path, leaves, notCommitted, cancelled);
                if (inTheWay != null) {
                    lost.add(inTheWay);
                }
            }
        }
        return List.copyOf(lost);
    }

    /**
     * What is on disk where {@code path} is to be, and is not of {@code leaves}: the path
     * itself, or the file that is where one of its folders is to be; {@code null} for nothing.
     * A folder where {@code path} is to be is in the way for what it holds that git does not
     * take away: a file it does not keep, ignored or not, or one of {@code notCommitted} that
     * does not leave.
     */
    private static String inTheWay(Path root, String path, Set<String> leaves, Set<String> notCommitted,
            BooleanSupplier cancelled) {
        try {
            String[] names = path.split("/");
            String at = "";
            for (int i = 0; i < names.length; i++) {
                at = at.isEmpty() ? names[i] : at + "/" + names[i];
                Path onDisk = root.resolve(at);
                boolean last = i == names.length - 1;
                if (!Files.exists(onDisk, LinkOption.NOFOLLOW_LINKS)) {
                    return null;
                }
                if (last) {
                    if (!Files.isDirectory(onDisk, LinkOption.NOFOLLOW_LINKS)) {
                        return at;
                    }
                    // A folder of files that leave is taken away with them, and an empty one
                    // too: not one that holds a file more, which git would not write over.
                    String within = at + "/";
                    if (notCommitted.stream().anyMatch(added -> added.startsWith(within) && !leaves.contains(added))) {
                        return at;
                    }
                    GitClient.Result notKept = GitClient.result(root, ENVIRONMENT, cancelled, "ls-files", "--others",
                            "--directory", "--no-empty-directory", "-z", "--", within);
                    return notKept.exitCode() == 0 && !notKept.output().isEmpty() ? at : null;
                }
                if (!Files.isDirectory(onDisk, LinkOption.NOFOLLOW_LINKS)) {
                    return leaves.contains(at) ? null : at;
                }
            }
            return null;
        } catch (RuntimeException notAPath) {
            return null;
        }
    }

    /** Checks {@code commit} out, on no branch. */
    static GitClient.Result checkout(Path root, Commit commit) {
        return git(root, "checkout", NO_OVERWRITE_IGNORE, "--detach", commit.id());
    }

    /**
     * Creates the branch {@code name} at {@code commit}.
     *
     * @param checkout whether the new branch is checked out as well
     */
    static GitClient.Result branch(Path root, String name, Commit commit, boolean checkout) {
        return checkout ? git(root, "checkout", NO_OVERWRITE_IGNORE, "-b", name, commit.id())
                : git(root, "branch", "--", name, commit.id());
    }

    /**
     * Tags {@code commit} as {@code name}.
     *
     * @param message what the tag says; with none the tag is a plain name of the commit
     */
    static GitClient.Result tag(Path root, String name, Commit commit, String message) {
        if (message == null || message.isBlank()) {
            return git(root, "tag", "--", name, commit.id());
        }
        return git(root, "tag", "-a", "-m", message.strip(), "--", name, commit.id());
    }

    /** Applies the changes of {@code commit} to what is checked out, as a new commit. */
    static GitClient.Result cherryPick(Path root, Commit commit) {
        return git(root, withMainline("cherry-pick", commit));
    }

    /** Undoes the changes of {@code commit}, with a new commit that says so. */
    static GitClient.Result revert(Path root, Commit commit) {
        List<String> args = new ArrayList<>(List.of(withMainline("revert", commit)));
        args.add(1, "--no-edit");
        return git(root, args.toArray(String[]::new));
    }

    /**
     * {@code commit} as a patch to mail or to apply elsewhere - its author, date and message, and
     * its changes - as the output of the result. A commit that merges others has no changes of
     * its own, and git would write the commits it merged in its place: that is refused, and said.
     */
    static GitClient.Result patch(Path root, Commit commit) {
        return GitClient.result(patch(root, commit, () -> false));
    }

    /**
     * As {@link #patch(Path, Commit)}, unless {@code cancelled} says meanwhile that the patch is
     * no longer wanted: git is then ended, or not started. Nothing is changed by it, so that it
     * can be. As bytes: the files it changes are in whatever encoding they are in.
     *
     * @throws java.util.concurrent.CancellationException when cancelled
     */
    static GitClient.Output patch(Path root, Commit commit, BooleanSupplier cancelled) {
        if (commit.isMerge()) {
            return new GitClient.Output(1, new byte[0],
                    NbBundle.getMessage(GitCommits.class, "Git.commit.export.merge"));
        }
        // Its message in UTF-8, whatever the repository writes its log in.
        return GitClient.run(root, ENVIRONMENT, cancelled, "-c", "i18n.logOutputEncoding=UTF-8", "format-patch",
                "-1", "--stdout", commit.id());
    }

    /** {@code command} of {@code commit}, told for a merge which of its lines it is taken against. */
    private static String[] withMainline(String command, Commit commit) {
        return commit.isMerge() ? new String[] {command, "-m", "1", commit.id()} : new String[] {command, commit.id()};
    }

    private static GitClient.Result git(Path root, String... args) {
        return GitClient.result(root, ENVIRONMENT, args);
    }
}
