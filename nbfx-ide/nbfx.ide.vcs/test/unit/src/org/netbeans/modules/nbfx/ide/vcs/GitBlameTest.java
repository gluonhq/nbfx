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
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.modules.nbfx.ide.vcs.GitBlame.Line;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Verifies, against git itself, who is told to have changed each line of a file last: of the
 * file on disk and of the text of an editor, with the lines that are in no commit told as such.
 */
public class GitBlameTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private String first;
    private String second;

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        root = temp.newFolder("repo").toPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(root, "config", "user.name", "Ada Lovelace");
        GitRefsTest.git(root, "config", "user.email", "ada@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        GitRefsTest.git(root, "config", "core.autocrlf", "false");
        Files.createDirectories(root.resolve("src"));
        write("src/a.txt", "one\ntwo\nthree\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "first\n\nwith more to say");
        first = GitRefsTest.git(root, "rev-parse", "HEAD").strip();
        GitRefsTest.git(root, "config", "user.name", "Grace Hopper");
        write("src/a.txt", "one\n2\nthree\n");
        GitRefsTest.git(root, "commit", "--quiet", "-am", "the second line, as a number");
        second = GitRefsTest.git(root, "rev-parse", "HEAD").strip();
    }

    @Test
    public void eachLineIsOfTheCommitThatChangedItLastWithItsAuthorAndItsMessage() throws Exception {
        List<Line> lines = GitBlame.read(root, "src/a.txt", null, () -> false);

        assertEquals(List.of(first, second, first), lines.stream().map(Line::commit).toList());
        assertEquals(List.of("Ada Lovelace", "Grace Hopper", "Ada Lovelace"), lines.stream().map(Line::author).toList());
        // The first line of its message, and no more.
        assertEquals(List.of("first", "the second line, as a number", "first"),
                lines.stream().map(Line::summary).toList());
        assertTrue(lines.stream().allMatch(Line::committed));
        assertNotNull(lines.get(0).when());
        assertTrue(lines.get(0).when().isAfter(Instant.parse("2020-01-01T00:00:00Z")));
    }

    @Test
    public void aLineChangedSinceTheLastCommitIsOfNoneOnDiskAndAsItIsTyped() throws Exception {
        // On disk, and not committed: the line changed and the one added.
        write("src/a.txt", "one\n2\nTHREE\nfour\n");
        List<Line> onDisk = GitBlame.read(root, "src/a.txt", null, () -> false);
        assertEquals(List.of(true, true, false, false), onDisk.stream().map(Line::committed).toList());
        assertNull(onDisk.get(2).commit());
        assertEquals("", onDisk.get(2).author());
        assertNull(onDisk.get(2).when());

        // As it is typed, which is not what is on disk: the first line, and no other.
        List<Line> typed = GitBlame.read(root, "src/a.txt", "ONE\n2\nthree\n".getBytes(StandardCharsets.UTF_8),
                () -> false);
        assertEquals(List.of(false, true, true), typed.stream().map(Line::committed).toList());
        assertEquals(List.of(second, first), typed.subList(1, 3).stream().map(Line::commit).toList());
    }

    @Test
    public void aFileGitDoesNotKeepIsAFailureWithWhatGitSaid() throws Exception {
        write("src/new.txt", "new\n");
        IOException none = assertThrows(IOException.class, () -> GitBlame.read(root, "src/new.txt", null, () -> false));
        assertTrue(none.getMessage(), none.getMessage().contains("new.txt"));
        // One that is not wanted any more is not read.
        assertThrows(CancellationException.class, () -> GitBlame.read(root, "src/a.txt", null, () -> true));
    }

    @Test
    public void whatGitWritesIsReadWithACommitToldOnceAndALineThatBeginsAsACommitDoes() {
        String a = "a".repeat(40);
        String b = "b".repeat(40);
        // The second commit is told of once, and named again for its other line; a line of the
        // file that looks like a heading comes after a tab, and is no heading.
        String porcelain = a + " 1 1 1\nauthor Ada\nauthor-time 1700000000\nsummary first\nfilename a.txt\n\tone\n"
                + b + " 2 2 1\nauthor Grace\nauthor-time soon\nsummary second\nfilename a.txt\n\t" + a + " 1 1 1\n"
                + "0".repeat(40) + " 3 3 1\nauthor Not Committed Yet\nsummary none\nfilename a.txt\n\tthree\n"
                + b + " 4 4 1\n\tfour\n";
        List<Line> lines = GitBlame.parse(porcelain);

        assertEquals(4, lines.size());
        assertEquals(new Line(a, "Ada", Instant.ofEpochSecond(1_700_000_000L), "first"), lines.get(0));
        // A time that is none is left out: the rest is told.
        assertEquals(new Line(b, "Grace", null, "second"), lines.get(1));
        assertFalse(lines.get(2).committed());
        assertEquals(lines.get(1), lines.get(3));
        assertEquals(List.of(), GitBlame.parse(""));
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(root.resolve(name), content, StandardCharsets.UTF_8);
    }
}
