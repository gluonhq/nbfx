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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Branch;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Push and Pull of a branch of a remote that is asked for: to and from that branch, whatever the
 * branch checked out tracks. The remote is a repository in a folder. Skipped where git is not
 * installed.
 */
public class GitRemotesTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private Path shared;

    @Before
    public void createRepositories() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        shared = temp.newFolder("shared.git").toPath().toRealPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare", "--initial-branch=main");
        root = create("repository");
        Files.writeString(root.resolve("a.txt"), "first\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "initial");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
    }

    @Test
    public void aBranchThatTracksNoneIsPushedToTheBranchNamedAndTracksItWhenAsked() throws Exception {
        GitRepositoryInfo read = GitRefs.read(root);
        Branch main = GitBrowserActions.current(read);
        Remote origin = read.remotes().get(0);
        assertNull(main.upstream());
        assertNull(GitRemotes.trackedIn(main, origin));

        // Under another name, and without tracking it.
        GitClient.Result pushed = GitRemotes.push(root, origin, main, "review", false);
        assertEquals(pushed.output(), 0, pushed.exitCode());
        assertEquals(GitRefsTest.git(root, "rev-parse", "main"), GitRefsTest.git(shared, "rev-parse", "review"));
        assertNull(GitBrowserActions.current(GitRefs.read(root)).upstream());

        // Under its own, tracked from then on: what the dialog proposes for the next push.
        pushed = GitRemotes.push(root, origin, main, "main", true);
        assertEquals(pushed.output(), 0, pushed.exitCode());
        Branch tracking = GitBrowserActions.current(GitRefs.read(root));
        assertEquals("origin/main", tracking.upstream());
        assertEquals("main", GitRemotes.trackedIn(tracking, origin));
    }

    @Test
    public void aBranchOfTheRemoteIsPulledIntoTheOneCheckedOutWhateverThatTracks() throws Exception {
        GitRepositoryInfo read = GitRefs.read(root);
        GitRemotes.push(root, read.remotes().get(0), GitBrowserActions.current(read), "main", true);
        // Someone else gives the remote a branch with a commit of its own.
        Path other = create("other");
        GitRefsTest.git(other, "remote", "add", "origin", shared.toString());
        GitRefsTest.git(other, "pull", "--quiet", "origin", "main");
        GitRefsTest.git(other, "checkout", "--quiet", "-b", "feature");
        Files.writeString(other.resolve("b.txt"), "theirs\n", StandardCharsets.UTF_8);
        GitRefsTest.git(other, "add", "-A");
        GitRefsTest.git(other, "commit", "--quiet", "-m", "theirs");
        GitRefsTest.git(other, "push", "--quiet", "origin", "feature");

        read = GitRefs.read(root);
        GitClient.Result pulled = GitRemotes.pull(root, read.remotes().get(0), "feature", GitBrowserActions.current(read));

        assertEquals(pulled.output(), 0, pulled.exitCode());
        assertEquals("theirs\n", Files.readString(root.resolve("b.txt")));
        assertEquals("origin/main", GitBrowserActions.current(GitRefs.read(root)).upstream());
    }

    @Test
    public void whatIsNoNameOfABranchIsNeitherPulledNorPushedTo() throws Exception {
        GitRepositoryInfo read = GitRefs.read(root);
        Remote origin = read.remotes().get(0);
        Branch main = GitBrowserActions.current(read);
        GitRemotes.push(root, origin, main, "main", false);
        for (String name : List.of("main:refs/heads/other", "a..b", "a@{1}", "/", "a/", "/a", "a//b", "a.", ".a",
                "a/.b", "a.lock", "a.lock/b", "a b", "-a", "a~1", "a^", "a?", "a*", "a[b", "a\\b", "HEAD", "")) {
            assertFalse(name, GitRemotes.validBranch(name));
            assertEquals(name, 1, GitRemotes.pull(root, origin, name, main).exitCode());
            assertEquals(name, 1, GitRemotes.push(root, origin, main, name, false).exitCode());
            assertFalse("git takes it: " + name, GitClient.result(root, java.util.Map.of(), "check-ref-format", "--branch", name).exitCode() == 0);
        }
        // Git takes this one, for the one checked out.
        assertFalse(GitRemotes.validBranch("@"));
        // Nothing was made, here or there.
        assertEquals(List.of("main"), GitRefs.read(root).localBranches().stream().map(Branch::name).toList());
        assertEquals("main", GitClient.result(shared, java.util.Map.of(), "for-each-ref", "--format=%(refname:short)").output().strip());

        for (String name : List.of("main", "feature/one", "274.5-git-actions5", "a@b", "a.b", "\u00f1and\u00fa")) {
            assertTrue(name, GitRemotes.validBranch(name));
            assertEquals(name, 0, GitClient.result(root, java.util.Map.of(), "check-ref-format", "--branch", name).exitCode());
        }
        GitClient.Result pushed = GitRemotes.push(root, origin, main, "feature/one", false);
        assertEquals(pushed.output(), 0, pushed.exitCode());
    }

    private Path create(String name) throws Exception {
        Path repository = temp.newFolder(name).toPath().toRealPath();
        GitRefsTest.git(repository, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(repository, "config", "user.name", "nbfx test");
        GitRefsTest.git(repository, "config", "user.email", "test@example.invalid");
        GitRefsTest.git(repository, "config", "commit.gpgsign", "false");
        return repository;
    }
}
