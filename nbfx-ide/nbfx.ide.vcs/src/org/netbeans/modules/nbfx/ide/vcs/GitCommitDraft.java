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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.openide.util.NbBundle;

/**
 * What a commit is made with, next to what it is of: its message, who wrote it and who commits
 * it, and whether it takes the place of the last one.
 *
 * @param message the message
 * @param amended the id of the commit it takes the place of, which is the last one by then or
 *        nothing is done; {@code null} for a commit of its own
 * @param author who wrote it, as {@code Name <address>}; {@code null} for who git takes: the
 *        one it is configured with, or of a commit that is amended its own author
 * @param committer who commits it, as {@code author}; {@code null} for the one git is configured with
 */
record GitCommitDraft(String message, String amended, String author, String committer) {

    private static final Pattern PERSON = Pattern.compile("[ \\t]*([^<>\\s][^<>\\r\\n]*?)[ \\t]*<([^<>\\s]+)>[ \\t]*");

    /** A commit of its own with {@code message}, by who git is configured with. */
    static GitCommitDraft of(String message) {
        return new GitCommitDraft(message, null, null, null);
    }

    /** Whether {@code text} tells a person as git writes one: {@code Name <address>}. */
    static boolean isPerson(String text) {
        return PERSON.matcher(text).matches();
    }

    /** The command that commits, with {@code rest} after its options. */
    String[] command(String... rest) {
        List<String> command = new ArrayList<>(List.of("commit"));
        if (amended != null) {
            command.add("--amend");
        }
        if (author != null) {
            command.add("--author=" + author.strip());
        }
        command.addAll(List.of("-m", message));
        command.addAll(List.of(rest));
        return command.toArray(String[]::new);
    }

    /** The environment of the command: git is told who commits nowhere else. */
    Map<String, String> environment() {
        Map<String, String> environment = new HashMap<>();
        Matcher person = committer == null ? null : PERSON.matcher(committer);
        if (person != null && person.matches()) {
            environment.put("GIT_COMMITTER_NAME", person.group(1));
            environment.put("GIT_COMMITTER_EMAIL", person.group(2));
        }
        return environment;
    }

    /** Why it cannot be committed in {@code root}: the last commit is another one by now. {@code null} when it can. */
    GitClient.Result refused(Path root) {
        return amended == null || amended.equals(line(root, "rev-parse", "--quiet", "--verify", "HEAD")) ? null
                : new GitClient.Result(1, NbBundle.getMessage(GitCommitDraft.class, "Git.commit.amend.outdated"));
    }

    /**
     * What the dialog of a commit starts with.
     *
     * @param author who git takes for the author of a new commit; empty when it knows none
     * @param committer who it takes for the committer
     * @param last the id of the last commit; {@code null} when there is none to amend: in a new
     *        repository, and while a merge or a cherry-pick is not finished
     * @param lastMessage its message
     * @param lastAuthor its author
     * @param pushed whether a branch of a remote has it, as far as was last fetched or pushed
     */
    record Known(String author, String committer, String last, String lastMessage, String lastAuthor, boolean pushed) {
    }

    /** Reads what the dialog starts with. Runs git: not for the FX thread. */
    static Known known(Path root) {
        String author = person(line(root, "var", "GIT_AUTHOR_IDENT"));
        String committer = person(line(root, "var", "GIT_COMMITTER_IDENT"));
        String last = line(root, "rev-parse", "--quiet", "--verify", "HEAD");
        // Nor while a revert is stopped at a conflict: amended then, it would be the commit
        // before that took what the revert is of.
        if (last.isEmpty() || GitClient.isMerging(root) || GitCommits.unfinished(root) != null) {
            return new Known(author, committer, null, "", "", false);
        }
        GitClient.Result elsewhere = GitClient.result(root, Map.of(), "rev-list", "-1", last, "--not", "--remotes");
        return new Known(author, committer, last, line(root, "log", "-1", "--encoding=UTF-8", "--format=%B", last),
                line(root, "log", "-1", "--encoding=UTF-8", "--format=%an <%ae>", last),
                elsewhere.exitCode() == 0 && elsewhere.output().isBlank());
    }

    /** {@code ident} without the time git writes after the person. */
    private static String person(String ident) {
        return ident.substring(0, ident.lastIndexOf('>') + 1);
    }

    private static String line(Path root, String... args) {
        GitClient.Result result = GitClient.result(root, Map.of(), args);
        return result.exitCode() == 0 ? result.output().strip() : "";
    }
}
