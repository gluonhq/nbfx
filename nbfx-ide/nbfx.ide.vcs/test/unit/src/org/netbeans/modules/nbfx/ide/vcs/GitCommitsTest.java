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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Commit;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Criteria;
import org.netbeans.modules.nbfx.ide.vcs.GitHistoryPane.CommitAction;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Does to the commits of a real repository what the History view offers, through the {@code git}
 * command line. Skipped where git is not installed.
 * <p>
 * The repository has, the newest first: {@code merge} (of the branch {@code side}, which added
 * {@code side.txt}), {@code second} (which changed {@code a.txt}), {@code side} and {@code first}.
 */
public class GitCommitsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private Commit merge;
    private Commit second;
    private Commit first;

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", gitAvailable());
        root = temp.newFolder("repo").toPath();
        git("init", "--quiet", "--initial-branch=main");
        // The test must not depend on the machine's configuration.
        git("config", "user.name", "nbfx test");
        git("config", "user.email", "test@example.invalid");
        git("config", "commit.gpgsign", "false");
        // Nor a tag: what the user has set for their own is not what is tested.
        git("config", "tag.gpgSign", "false");
        git("config", "core.autocrlf", "false");
        write("a.txt", "one\n");
        git("add", "-A");
        git("commit", "--quiet", "-m", "first");
        git("checkout", "--quiet", "-b", "side");
        write("side.txt", "side\n");
        git("add", "-A");
        git("commit", "--quiet", "-m", "side");
        git("checkout", "--quiet", "main");
        write("a.txt", "one\ntwo\n");
        git("commit", "--quiet", "-am", "second");
        git("merge", "--quiet", "--no-ff", "side", "-m", "merge");
        List<Commit> commits = GitLog.read(root, Criteria.of(List.of())).commits();
        merge = commits.get(0);
        second = commits.stream().filter(commit -> commit.summary().equals("second")).findFirst().orElseThrow();
        first = commits.stream().filter(commit -> commit.summary().equals("first")).findFirst().orElseThrow();
    }

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void aCommitIsCheckedOutOnNoBranchOrAsANewOne() throws Exception {
        assertEquals(0, GitCommits.checkout(root, first).exitCode());
        assertEquals(first.id(), gitOutput("rev-parse", "HEAD"));
        // On no branch: git names none.
        assertTrue(gitFails("symbolic-ref", "--quiet", "HEAD"));
        assertEquals("one\n", Files.readString(root.resolve("a.txt")));

        assertEquals(0, GitCommits.branch(root, "from-second", second, true).exitCode());
        assertEquals("refs/heads/from-second", gitOutput("symbolic-ref", "HEAD"));
        assertEquals(second.id(), gitOutput("rev-parse", "HEAD"));

        // A branch made and not checked out.
        assertEquals(0, GitCommits.branch(root, "kept", first, false).exitCode());
        assertEquals(first.id(), gitOutput("rev-parse", "refs/heads/kept"));
        assertEquals("refs/heads/from-second", gitOutput("symbolic-ref", "HEAD"));
        // What git refuses is said in its words.
        GitClient.Result again = GitCommits.branch(root, "kept", first, false);
        assertNotEquals(0, again.exitCode());
        assertTrue(again.output(), again.output().contains("already exists"));
    }

    @Test
    public void aCommitIsTaggedWithOrWithoutAMessage() throws Exception {
        assertEquals(0, GitCommits.tag(root, "plain", first, " ").exitCode());
        assertEquals(0, GitCommits.tag(root, "said", second, "The second one\n").exitCode());

        assertEquals(first.id(), gitOutput("rev-parse", "refs/tags/plain^{commit}"));
        assertEquals("commit", gitOutput("cat-file", "-t", "refs/tags/plain"));
        assertEquals(second.id(), gitOutput("rev-parse", "refs/tags/said^{commit}"));
        assertEquals("tag", gitOutput("cat-file", "-t", "refs/tags/said"));
        assertEquals("The second one", gitOutput("tag", "-l", "--format=%(contents:subject)", "said"));
    }

    @Test
    public void aCommitIsAppliedAgainElsewhereAndUndone() throws Exception {
        // Where the change of the second commit is not: the branch made from the first.
        git("checkout", "--quiet", "-b", "elsewhere", first.id());
        assertEquals("one\n", Files.readString(root.resolve("a.txt")));

        assertEquals(0, GitCommits.cherryPick(root, second).exitCode());
        assertEquals("one\ntwo\n", Files.readString(root.resolve("a.txt")));
        assertEquals("second", gitOutput("log", "-1", "--format=%s"));
        assertEquals("elsewhere", gitOutput("rev-parse", "--abbrev-ref", "HEAD"));

        assertEquals(0, GitCommits.revert(root, second).exitCode());
        assertEquals("one\n", Files.readString(root.resolve("a.txt")));
        assertEquals("Revert \"second\"", gitOutput("log", "-1", "--format=%s"));
    }

    @Test
    public void aMergeIsAppliedAndUndoneAsWhatItBroughtToItsBranch() throws Exception {
        // Undone on its own branch: the file the merged branch added goes.
        assertEquals(0, GitCommits.revert(root, merge).exitCode());
        assertFalse(Files.exists(root.resolve("side.txt")));
        assertEquals("one\ntwo\n", Files.readString(root.resolve("a.txt")));

        // And applied where that file is not.
        git("checkout", "--quiet", "-b", "elsewhere", first.id());
        assertEquals(0, GitCommits.cherryPick(root, merge).exitCode());
        assertEquals("side\n", Files.readString(root.resolve("side.txt")));
        assertEquals("one\n", Files.readString(root.resolve("a.txt")));
    }

    @Test
    public void aCommitIsWrittenAsAPatchThatAppliesElsewhere() throws Exception {
        GitClient.Result patch = GitCommits.patch(root, second);

        assertEquals(0, patch.exitCode());
        assertTrue(patch.output(), patch.output().startsWith("From " + second.id()));
        assertTrue(patch.output().contains("Subject: [PATCH] second"));
        assertTrue(patch.output().contains("+two"));
        // A commit that merges others has no changes of its own: refused, not the commits it merged.
        GitClient.Result ofMerge = GitCommits.patch(root, merge);
        assertNotEquals(0, ofMerge.exitCode());
        assertFalse(ofMerge.output(), ofMerge.output().contains("Subject:"));

        // The action says it is done on the FX thread, which must be there.
        JavaFxTestSupport.onFx(() -> { });
        Path file = temp.newFolder("out").toPath().resolve("second.patch");
        new GitCommitActions(root, () -> { }, () -> { }).export(second, file);
        for (int i = 0; i < 200 && !Files.exists(file); i++) {
            Thread.sleep(50);
        }
        assertEquals(patch.output(), Files.readString(file));
        git("checkout", "--quiet", "-b", "elsewhere", first.id());
        git("am", "--quiet", file.toString());
        assertEquals("one\ntwo\n", Files.readString(root.resolve("a.txt")));
    }

    @Test
    public void theActionsOfACommitAreThoseOfItsLinks() {
        GitCommitActions of = new GitCommitActions(root, () -> { }, () -> { });

        // Each asks before it does anything, and says so.
        assertEquals(List.of("Checkout " + second.shortId() + "...", "Tag Commit...", "Cherry Pick...",
                "Export Commit...", "Revert Commit..."), of.actions(second).stream().map(CommitAction::text).toList());
        // A commit that merges others has no patch of its own: that is not offered for it.
        assertEquals(List.of("Checkout " + merge.shortId() + "...", "Tag Commit...", "Cherry Pick...",
                "Revert Commit..."), of.actions(merge).stream().map(CommitAction::text).toList());
    }

    @Test
    public void aPatchIsWrittenInUtf8WhateverTheRepositoryWritesItsLogIn() throws Exception {
        git("config", "i18n.logOutputEncoding", "ISO-8859-1");
        write("a.txt", "one\ntwo\nthree\n");
        git("add", "a.txt");
        git("commit", "--quiet", "-m", "R\u00e9sum\u00e9 caf\u00e9");
        Commit accented = GitLog.read(root, GitHistory.Criteria.of(List.of()), 0).commits().get(0);

        GitClient.Result patch = GitCommits.patch(root, accented);

        assertEquals(0, patch.exitCode());
        // Told as UTF-8 in its headers, and read as such: not the bytes of another encoding.
        assertTrue(patch.output(), patch.output().contains("charset=UTF-8"));
        assertFalse(patch.output(), patch.output().contains("\ufffd"));
    }

    @Test
    public void onlyWhatChangedWhatIsCheckedOutHasTheViewSearchAgain() throws Exception {
        JavaFxTestSupport.onFx(() -> { });
        List<String> told = new CopyOnWriteArrayList<>();
        List<String> failures = new CopyOnWriteArrayList<>();
        GitCommitActions actions = new GitCommitActions(root, () -> told.add("files"), () -> told.add("history"),
                (title, said) -> failures.add(title));

        // A tag changes neither the files nor the commits shown: the view stays as the user has it.
        actions.run("Git.branch.tag.title", false, () -> GitCommits.tag(root, "v1", first, null));
        // A checkout that git refuses may have left files changed, and no other commit checked out.
        actions.run("Git.branch.checkout.title", true, () -> new GitClient.Result(1, "error: would be overwritten"));
        // One that is done changes both.
        actions.run("Git.branch.checkout.title", true, () -> GitCommits.checkout(root, first));
        for (int i = 0; i < 200 && !told.contains("history"); i++) {
            Thread.sleep(50);
        }
        JavaFxTestSupport.onFx(() -> { });

        assertEquals(List.of("files", "files", "history"), told);
        // Said once: by the one git refused.
        assertEquals(1, failures.size());
        assertEquals(first.id(), gitOutput("rev-parse", "refs/tags/v1^{commit}"));
        assertEquals(first.id(), gitOutput("rev-parse", "HEAD"));
    }

    @Test
    public void anActionThatCouldNotBeRunOrThatGitRefusesIsSaidAndItsFilesLookedAtAgain() throws Exception {
        JavaFxTestSupport.onFx(() -> { });
        List<String> failures = new CopyOnWriteArrayList<>();
        // The first only is said to change files; the last tells when all three were run.
        CountDownLatch done = new CountDownLatch(1);
        CountDownLatch files = new CountDownLatch(1);
        GitCommitActions actions = new GitCommitActions(root, files::countDown, () -> { },
                (title, said) -> failures.add(title + ": " + said));

        // One that throws, one git refuses with an address in what it says, and one that is fine.
        actions.run("Git.branch.tag.title", true, () -> {
            throw new IllegalStateException("could not be run");
        });
        actions.run("Git.commit.revert.title", false,
                () -> new GitClient.Result(1, " fatal: unable to access 'https://user:secret@example.invalid/a.git/' \n"));
        actions.run("Git.branch.tag.title", false, () -> {
            try {
                return GitCommits.tag(root, "v2", first, null);
            } finally {
                done.countDown();
            }
        });

        assertTrue("not run to the end", done.await(10, TimeUnit.SECONDS));
        assertTrue("the files were not looked at again", files.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("Create Tag: could not be run",
                "Revert Commit: fatal: unable to access 'https://***@example.invalid/a.git/'"), failures);
        assertEquals(first.id(), gitOutput("rev-parse", "refs/tags/v2^{commit}"));
    }

    @Test
    public void aPatchThatCannotBeWrittenIsSaid() throws Exception {
        JavaFxTestSupport.onFx(() -> { });
        List<String> failures = new CopyOnWriteArrayList<>();
        GitCommitActions actions = new GitCommitActions(root, () -> { }, () -> { },
                (title, said) -> failures.add(title + ": " + said));

        // Into a folder there is none of; and of a merge, which git has no patch for.
        actions.export(second, temp.getRoot().toPath().resolve("no-such-folder/second.patch"));
        actions.export(merge, temp.newFolder("merged").toPath().resolve("merge.patch"));
        for (int i = 0; i < 200 && failures.size() < 2; i++) {
            Thread.sleep(50);
            JavaFxTestSupport.onFx(() -> { });
        }

        assertEquals(failures.toString(), 2, failures.size());
        assertTrue(failures.toString(), failures.stream().allMatch(said -> said.startsWith("Export Commit: ")
                && said.length() > "Export Commit: ".length()));
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(root.resolve(name), content, StandardCharsets.UTF_8);
    }

    private void git(String... args) throws Exception {
        GitClient.Result result = run(args);
        assertEquals(String.join(" ", args) + "\n" + result.output(), 0, result.exitCode());
    }

    private boolean gitFails(String... args) throws Exception {
        return run(args).exitCode() != 0;
    }

    private String gitOutput(String... args) throws Exception {
        return run(args).output().strip();
    }

    private GitClient.Result run(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-C", root.toString()));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new GitClient.Result(process.waitFor(), output);
    }

    private static boolean gitAvailable() {
        try {
            Process process = new ProcessBuilder("git", "--version").redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor() == 0;
        } catch (IOException ex) {
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
