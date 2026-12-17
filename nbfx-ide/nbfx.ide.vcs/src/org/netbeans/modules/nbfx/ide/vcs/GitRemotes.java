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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.openide.util.NbBundle;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Branch;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Remote;

/**
 * What the Repository Browser does with the remotes, through the {@code git} command line: add and
 * remove one, fetch and pull from one and push to one. Git is not let ask for a name or a password
 * where there is no one to answer: what a credential helper or an agent does not know fails, and
 * says so.
 *
 * @since 1.6
 */
final class GitRemotes {

    private GitRemotes() {
    }

    /** Adds the remote {@code name}, fetched from and pushed to {@code url}; nothing is fetched yet. */
    static GitClient.Result add(Path root, String name, String url) {
        return git(root, "remote", "add", "--", name, url);
    }

    /** Removes {@code remote}, and with it what the repository knows of its branches. */
    static GitClient.Result remove(Path root, Remote remote) {
        return git(root, "remote", "remove", "--", remote.name());
    }

    /** Fetches from {@code remote} what its configuration has fetched. */
    static GitClient.Result fetch(Path root, Remote remote) {
        return git(root, "fetch", "--", remote.name());
    }

    /** Fetches from every remote what its configuration has fetched. */
    static GitClient.Result fetchAll(Path root) {
        return git(root, "fetch", "--all");
    }

    /**
     * Fetches and brings into {@code branch}, the branch that is checked out, the one it tracks, as
     * {@code git pull} does; a merge that needs a commit gets the message git proposes. Nothing is
     * pulled when the branch is no longer the one checked out, or tracks another by now
     * ({@link #changed}).
     */
    static GitClient.Result pull(Path root, Branch branch) {
        GitClient.Result changed = changed(root, branch);
        return changed != null ? changed : git(root, pullArguments(reconciles(root), null));
    }

    /**
     * Pushes {@code branch}, the branch that is checked out, to the one it tracks, as
     * {@code git push} does. Nothing is pushed when the branch is no longer the one checked out, or
     * tracks another by now ({@link #changed}).
     */
    static GitClient.Result push(Path root, Branch branch) {
        GitClient.Result changed = changed(root, branch);
        return changed != null ? changed : git(root, "push");
    }

    /**
     * Fetches from {@code remote} and brings into {@code branch}, the branch that is checked out,
     * the branch that one tracks there, as git has it; a merge that needs a commit gets the message
     * git proposes. Nothing is pulled when the branch is no longer the one checked out, or tracks
     * another by now ({@link #changed}).
     */
    static GitClient.Result pull(Path root, Remote remote, Branch branch) {
        GitClient.Result changed = changed(root, branch);
        return changed != null ? changed : git(root, pullArguments(reconciles(root), remote));
    }

    /**
     * The failure of a branch that is not what was read of it by now - no longer the one checked
     * out, or tracking another branch, or none - or {@code null} when it is. What is pulled into
     * and pushed is what git has checked out when it runs: what was agreed to of one branch is not
     * done with another.
     */
    static GitClient.Result changed(Path root, Branch branch) {
        GitClient.Result head = git(root, "symbolic-ref", "--quiet", "HEAD");
        if (head.exitCode() == 0 && head.output().trim().equals(branch.ref())) {
            GitClient.Result tracked = git(root, "for-each-ref", "--format=%(upstream:short)", branch.ref());
            if (tracked.exitCode() == 0
                    && tracked.output().trim().equals(branch.upstream() == null ? "" : branch.upstream())) {
                return null;
            }
        }
        return new GitClient.Result(1, NbBundle.getMessage(GitRemotes.class, "Git.repository.outdated", branch.name()));
    }

    /**
     * Whether {@code name} can be the name of a branch, as git has it ({@code git check-ref-format}).
     * Not the same as a revision: of {@code main:refs/heads/other} a pull would make a branch
     * {@code other} here, and a push one there.
     */
    static boolean validBranch(String name) {
        if (!GitRevert.valid(name)) {
            return false;
        }
        String named = name.strip();
        return !named.equals("@") && !named.equals("HEAD")
                && named.chars().noneMatch(c -> ":?*[\\^~".indexOf(c) >= 0)
                && !named.contains("..") && !named.contains("@{") && !named.endsWith(".")
                // Each of its parts is something, starts with no dot and is no lock of git.
                && Arrays.stream(named.split("/", -1))
                        .noneMatch(part -> part.isEmpty() || part.startsWith(".") || part.endsWith(".lock"));
    }

    private static GitClient.Result invalid(String name) {
        return new GitClient.Result(1, NbBundle.getMessage(GitRemotes.class, "Git.checkout.invalid", name));
    }

    /**
     * Whether the configuration of git - of the repository, the user or the machine - says how
     * branches that both have commits the other has not are brought together by a pull.
     */
    static boolean reconciles(Path root) {
        return git(root, "config", "--get", "pull.rebase").exitCode() == 0
                || git(root, "config", "--get", "pull.ff").exitCode() == 0;
    }

    /**
     * The arguments of a pull, from {@code remote} or as the branch has it. Branches that both have
     * commits the other has not are merged or rebased as the configuration of git says, or
     * neither, and the pull fails, where it allows no more than to go forward
     * ({@code pull.ff=only}); where it says nothing ({@code reconciles} is not so), git refuses to choose, and they are merged, as
     * git did before it asked.
     */
    static String[] pullArguments(boolean reconciles, Remote remote) {
        List<String> args = new ArrayList<>(List.of("pull", "--no-edit"));
        if (!reconciles) {
            args.add("--no-rebase");
        }
        if (remote != null) {
            args.add("--");
            args.add(remote.name());
        }
        return args.toArray(String[]::new);
    }

    /**
     * Pushes {@code branch}, the branch that is checked out, to {@code remote}. A branch that tracks
     * one of this remote is pushed as git has it, to that one. Any other is pushed to the branch of
     * its own name, and one that tracks none tracks that one from then on. Nothing is pushed when
     * the branch is no longer the one checked out, or tracks another by now ({@link #changed}).
     */
    static GitClient.Result push(Path root, Remote remote, Branch branch) {
        GitClient.Result changed = changed(root, branch);
        if (changed != null) {
            return changed;
        }
        if (tracks(branch, remote)) {
            return git(root, "push", "--", remote.name());
        }
        List<String> args = new ArrayList<>(List.of("push"));
        if (branch.upstream() == null) {
            args.add("--set-upstream");
        }
        args.addAll(List.of("--", remote.name(), branch.ref() + ":" + branch.ref()));
        return git(root, args.toArray(String[]::new));
    }

    /**
     * Fetches the branch {@code from} of {@code remote} and brings it into {@code branch}, the
     * branch that is checked out, whatever that one tracks; as the other pulls otherwise.
     *
     * @param from the name the branch has in the remote: {@code main}
     */
    static GitClient.Result pull(Path root, Remote remote, String from, Branch branch) {
        if (!validBranch(from)) {
            return invalid(from);
        }
        GitClient.Result changed = changed(root, branch);
        if (changed != null) {
            return changed;
        }
        List<String> args = new ArrayList<>(List.of(pullArguments(reconciles(root), remote)));
        args.add("refs/heads/" + from);
        return git(root, args.toArray(String[]::new));
    }

    /**
     * Pushes {@code branch}, the branch that is checked out, to the branch {@code to} of
     * {@code remote}, which is made there when it has none of that name.
     *
     * @param to the name of the branch in the remote: {@code main}
     * @param track whether {@code branch} tracks that one from then on
     */
    static GitClient.Result push(Path root, Remote remote, Branch branch, String to, boolean track) {
        if (!validBranch(to)) {
            return invalid(to);
        }
        GitClient.Result changed = changed(root, branch);
        if (changed != null) {
            return changed;
        }
        List<String> args = new ArrayList<>(List.of("push"));
        if (track) {
            args.add("--set-upstream");
        }
        args.addAll(List.of("--", remote.name(), branch.ref() + ":refs/heads/" + to));
        return git(root, args.toArray(String[]::new));
    }

    /**
     * The name {@code branch} has in {@code remote} when it tracks a branch of it - {@code main}
     * for one that tracks {@code origin/main} - or {@code null}.
     */
    static String trackedIn(Branch branch, Remote remote) {
        return branch != null && tracks(branch, remote) ? branch.upstream().substring(remote.name().length() + 1)
                : null;
    }

    /** Whether {@code branch} tracks a branch of {@code remote}. */
    static boolean tracks(Branch branch, Remote remote) {
        return branch.upstream() != null && branch.upstream().startsWith(remote.name() + "/");
    }

    private static GitClient.Result git(Path root, String... args) {
        // In git's own words, whatever the language of the machine, and without asking the terminal there is none of.
        return GitClient.result(root, Map.of("LC_ALL", "C", "GIT_TERMINAL_PROMPT", "0"), args);
    }
}
