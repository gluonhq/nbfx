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
import org.netbeans.modules.nbfx.ide.diff.DiffEntry;
import org.netbeans.modules.nbfx.ide.diff.DiffPair;
import org.netbeans.modules.nbfx.ide.vcs.GitRevisionDiff.Change;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Diff To Tracked and Diff To... compare a revision with the working tree: the files git keeps
 * that differ, in the file or the folder asked for, each with what the revision has of it and
 * what is on disk. Skipped where git is not installed.
 */
public class GitRevisionDiffTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private String v1;

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        root = temp.newFolder("repository").toPath().toRealPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(root, "config", "user.name", "nbfx test");
        GitRefsTest.git(root, "config", "user.email", "test@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        write("a.txt", "first\n");
        write("src/b.txt", "first\n");
        write("src/gone.txt", "not for long\n");
        write("src/same.txt", "as it was\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "initial");
        GitRefsTest.git(root, "tag", "v1");
        v1 = GitRefsTest.git(root, "rev-parse", "v1").strip();
        // Since then: a commit, a change that is staged, one that is not, and a new file.
        write("a.txt", "second\n");
        write("src/added.txt", "added\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "second");
        write("src/b.txt", "changed on disk\n");
        Files.delete(root.resolve("src/gone.txt"));
        write("src/new.txt", "git does not keep it yet\n");
    }

    @Test
    public void theFilesThatDifferAreThoseGitKeepsCommittedSinceOrNot() throws Exception {
        assertEquals(List.of(new Change("a.txt", VcsChangeKind.MODIFIED),
                new Change("src/added.txt", VcsChangeKind.ADDED), new Change("src/b.txt", VcsChangeKind.MODIFIED),
                new Change("src/gone.txt", VcsChangeKind.DELETED)), GitRevisionDiff.changes(root, v1, "", () -> false));
    }

    @Test
    public void ofAFolderOnlyItsFilesAreListedAndOfAFileThatOne() throws Exception {
        assertEquals(List.of("src/added.txt", "src/b.txt", "src/gone.txt"),
                GitRevisionDiff.changes(root, v1, "src", () -> false).stream().map(Change::path).toList());
        assertEquals(List.of(new Change("a.txt", VcsChangeKind.MODIFIED)),
                GitRevisionDiff.changes(root, v1, "a.txt", () -> false));

        // The diff of one file has that file, changed or not.
        List<DiffEntry> entries = new GitRevisionDiff.Provider(root, "src/same.txt", true, "v1", v1)
                .entries(null, () -> false);
        assertEquals(List.of("src/same.txt"), entries.stream().map(DiffEntry::location).toList());
        assertEquals("", entries.get(0).status());
        assertFalse(new GitRevisionDiff.Provider(root, "src/same.txt", true, "v1", v1).listed());
        assertTrue(new GitRevisionDiff.Provider(root, "src", false, "v1", v1).listed());
    }

    @Test
    public void aFileIsComparedAsTheRevisionHasItWithWhatIsOnDisk() throws Exception {
        DiffPair changed = GitRevisionDiff.pair(root, "src/b.txt", "v1", v1, false, () -> false);
        assertEquals("v1", changed.left().title());
        assertEquals("first\n", changed.left().text());
        assertEquals("changed on disk\n", changed.right().text());

        // Committed since: the revision has what it had then, not what the last commit has.
        assertEquals("first\n", GitRevisionDiff.pair(root, "a.txt", "v1", v1, false, () -> false).left().text());

        DiffPair added = GitRevisionDiff.pair(root, "src/added.txt", "v1", v1, true, () -> false);
        assertTrue(added.left().isMissing());
        assertEquals("added\n", added.right().text());

        DiffPair gone = GitRevisionDiff.pair(root, "src/gone.txt", "v1", v1, false, () -> false);
        assertEquals("not for long\n", gone.left().text());
        assertNull(gone.right().text());
    }

    @Test
    public void aRevisionIsToldByTheCommitItNamesAndWhatNamesNoneIsAFailure() throws Exception {
        GitClient.Result named = GitRevisionDiff.resolve(root, " v1 ");
        assertEquals(named.output(), 0, named.exitCode());
        assertEquals(v1, named.output());
        assertEquals(GitRefsTest.git(root, "rev-parse", "HEAD").strip(), GitRevisionDiff.resolve(root, "main").output());

        assertNotEquals(0, GitRevisionDiff.resolve(root, "no-such-branch").exitCode());
        assertEquals("\"no-such-branch\" names no revision or branch.",
                GitRevisionDiff.resolve(root, "no-such-branch").output());
        // Never given to git as an option.
        assertNotEquals(0, GitRevisionDiff.resolve(root, "--all").exitCode());
        assertNotEquals(0, GitRevisionDiff.resolve(root, "").exitCode());
    }

    private void write(String path, String text) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }
}
