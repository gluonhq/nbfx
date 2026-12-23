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
import java.nio.file.Path;
import java.util.List;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.modules.nbfx.ide.vcs.GitConflicts.Conflict;
import org.netbeans.modules.nbfx.ide.vcs.GitConflicts.Parsed;
import org.netbeans.modules.nbfx.ide.vcs.GitConflicts.Range;
import org.netbeans.modules.nbfx.ide.vcs.GitConflicts.Same;
import org.netbeans.modules.nbfx.ide.vcs.GitConflicts.Take;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Verifies how a file in conflict is told apart into what both sides agree on and what they do
 * not, and put together again as each conflict is taken - on texts as git marks them, and on a
 * file git itself could not merge.
 */
public class GitConflictsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private static final String TWO = "one\n"
            + "<<<<<<< HEAD\n"
            + "two of ours\n"
            + "=======\n"
            + "two of theirs\n"
            + "and a half\n"
            + ">>>>>>> feature\n"
            + "three\n"
            + "<<<<<<< HEAD\n"
            + "=======\n"
            + "four of theirs\n"
            + ">>>>>>> feature\n";

    @Test
    public void aFileIsToldApartIntoWhatIsTheSameAndItsConflictsEachWithItsTwoSides() {
        Parsed parsed = GitConflicts.parse(TWO);

        assertEquals(4, parsed.parts().size());
        assertEquals(new Same("one\n"), parsed.parts().get(0));
        assertEquals(new Same("three\n"), parsed.parts().get(2));
        List<Conflict> conflicts = parsed.conflicts();
        assertEquals(2, conflicts.size());
        assertEquals("two of ours\n", conflicts.get(0).ours());
        assertEquals("two of theirs\nand a half\n", conflicts.get(0).theirs());
        assertEquals("HEAD", conflicts.get(0).oursName());
        assertEquals("feature", conflicts.get(0).theirsName());
        assertNull("the file does not say what both started from", conflicts.get(0).base());
        // A side that has no lines there.
        assertEquals("", conflicts.get(1).ours());
        assertEquals("four of theirs\n", conflicts.get(1).theirs());

        assertEquals("one\ntwo of ours\nthree\n", parsed.ours());
        assertEquals("one\ntwo of theirs\nand a half\nthree\nfour of theirs\n", parsed.theirs());
        // Where each conflict is in them: one of no lines is before the line it would be at.
        assertEquals(List.of(new Range(1, 1), new Range(3, 0)), parsed.oursRanges());
        assertEquals(List.of(new Range(1, 2), new Range(4, 1)), parsed.theirsRanges());
        assertTrue(GitConflicts.has(TWO));
    }

    @Test
    public void theResultHasEachConflictAsItIsTakenAndOneThatIsNotWithItsMarks() {
        Parsed parsed = GitConflicts.parse(TWO);

        // Nothing taken: the file as it is, to the letter.
        assertEquals(TWO, parsed.resolved(List.of(Take.NONE, Take.NONE)));
        assertEquals(List.of(new Range(1, 6), new Range(8, 4)), parsed.resolvedRanges(List.of(Take.NONE, Take.NONE)));
        assertEquals(parsed.ours(), parsed.resolved(List.of(Take.OURS, Take.OURS)));
        assertEquals(parsed.theirs(), parsed.resolved(List.of(Take.THEIRS, Take.THEIRS)));
        assertEquals("one\ntwo of ours\ntwo of theirs\nand a half\nthree\nfour of theirs\n",
                parsed.resolved(List.of(Take.BOTH, Take.THEIRS)));
        assertEquals(List.of(new Range(1, 3), new Range(5, 1)), parsed.resolvedRanges(List.of(Take.BOTH, Take.THEIRS)));
        assertEquals("one\ntwo of theirs\nand a half\ntwo of ours\nthree\n",
                parsed.resolved(List.of(Take.BOTH_THEIRS_FIRST, Take.OURS)));
        // Half way: the one that is not taken is as git left it, and is found again as it was.
        String halfWay = parsed.resolved(List.of(Take.THEIRS, Take.NONE));
        assertEquals("one\ntwo of theirs\nand a half\nthree\n<<<<<<< HEAD\n=======\nfour of theirs\n>>>>>>> feature\n",
                halfWay);
        assertEquals(List.of(parsed.conflicts().get(1)), GitConflicts.parse(halfWay).conflicts());
        assertFalse(GitConflicts.has(parsed.resolved(List.of(Take.OURS, Take.THEIRS))));

        assertThrows(IllegalArgumentException.class, () -> parsed.resolved(List.of(Take.OURS)));
    }

    @Test
    public void twoConflictsThatSayTheSameAreEachTakenAsAsked() {
        String conflict = "<<<<<<< HEAD\na\n=======\nb\n>>>>>>> other\n";
        Parsed parsed = GitConflicts.parse(conflict + "between\n" + conflict);

        assertEquals(parsed.conflicts().get(0), parsed.conflicts().get(1));
        assertEquals("a\nbetween\nb\n", parsed.resolved(List.of(Take.OURS, Take.THEIRS)));
        assertEquals("b\nbetween\na\n", parsed.resolved(List.of(Take.THEIRS, Take.OURS)));
    }

    @Test
    public void whatBothStartedFromIsReadWhereTheFileSaysItAndIsInNeitherSide() {
        Parsed parsed = GitConflicts.parse("<<<<<<< HEAD\nours\n||||||| 1a2b3c4\nbase\n=======\ntheirs\n>>>>>>> other\nend");

        Conflict conflict = parsed.conflicts().get(0);
        assertEquals("ours\n", conflict.ours());
        assertEquals("base\n", conflict.base());
        assertEquals("theirs\n", conflict.theirs());
        // A last line with no line break is a line.
        assertEquals("ours\nend", parsed.ours());
        assertEquals(2, GitConflicts.lines(parsed.ours()));
        assertEquals(0, GitConflicts.lines(""));
    }

    @Test
    public void theLineBreaksAreKeptAndAMarkThatClosesNothingOrIsNotAloneIsText() {
        // As Windows has them: kept in each side, and a mark is one with them after it.
        Parsed windows = GitConflicts.parse("one\r\n<<<<<<< HEAD\r\nours\r\n=======\r\ntheirs\r\n>>>>>>> other\r\n");
        assertEquals("one\r\nours\r\n", windows.ours());
        assertEquals("one\r\ntheirs\r\n", windows.theirs());
        assertEquals("other", windows.conflicts().get(0).theirsName());

        // Opened and never closed, a rule of a text that is not a mark, one that only begins as a mark.
        for (String text : List.of("<<<<<<< HEAD\nours\n=======\ntheirs\n", "a\n=======\nb\n>>>>>>> x\n",
                "<<<<<<<HEAD\na\n=======\nb\n>>>>>>>x\n", "========\n", "")) {
            Parsed parsed = GitConflicts.parse(text);
            assertEquals(text, List.of(), parsed.conflicts());
            assertEquals(text, parsed.ours());
            assertFalse(GitConflicts.has(text));
        }
        // A mark that opens inside a conflict is of its lines.
        Parsed nested = GitConflicts.parse("<<<<<<< HEAD\n<<<<<<< older\n=======\nb\n>>>>>>> x\n");
        assertEquals("<<<<<<< older\n", nested.conflicts().get(0).ours());
        // And a rule of the other side, after the one that parts the two, is of its lines too.
        Parsed ruled = GitConflicts.parse("<<<<<<< HEAD\na\n=======\nTitle\n=======\n>>>>>>> x\n");
        assertEquals("Title\n=======\n", ruled.conflicts().get(0).theirs());
    }

    @Test
    public void aFileGitCouldNotMergeIsToldApartIntoItsSidesAsTheyAreInTheirBranches() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        Path root = temp.newFolder("repo").toPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(root, "config", "user.name", "Ada Lovelace");
        GitRefsTest.git(root, "config", "user.email", "ada@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        GitRefsTest.git(root, "config", "core.autocrlf", "false");
        Path file = root.resolve("a.txt");
        Files.writeString(file, "one\ntwo\nthree\nfour\nfive\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "first");
        GitRefsTest.git(root, "checkout", "--quiet", "-b", "feature");
        String theirs = "one\nTWO of theirs\nthree\nfour\nfive\nsix\n";
        Files.writeString(file, theirs);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "theirs");
        GitRefsTest.git(root, "checkout", "--quiet", "main");
        String ours = "one\nTWO of ours\nthree\nfour\nfive\n";
        Files.writeString(file, ours);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "ours");
        try {
            GitRefsTest.git(root, "merge", "feature");
        } catch (Exception | AssertionError conflict) {
            // As wanted: it could not be merged.
        }

        Parsed parsed = GitConflicts.parse(Files.readString(file));

        assertEquals(1, parsed.conflicts().size());
        assertEquals("HEAD", parsed.conflicts().get(0).oursName());
        assertEquals("feature", parsed.conflicts().get(0).theirsName());
        // What git merged by itself is in both: the line the other side added at the end.
        assertEquals(ours + "six\n", parsed.ours());
        assertEquals(theirs, parsed.theirs());
        assertEquals(List.of(new Range(1, 1)), parsed.oursRanges());
    }
}
