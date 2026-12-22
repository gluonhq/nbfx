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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.ide.diff.MergeChoice;
import org.netbeans.modules.nbfx.ide.diff.MergeRange;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Verifies Resolve Conflicts on a file git itself could not merge: the merge editor it opens,
 * what is written when it is saved, the file added once no conflict is left, and the entry and
 * the command, which are of a file in conflict only.
 */
public class GitResolveConflictsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private File conflicted;
    private File clean;

    /** The status line, as a list of what it was told. */
    public static final class Said implements StatusMessageService {

        static final List<String> TEXTS = new CopyOnWriteArrayList<>();

        @Override
        public void setMessage(String message) {
            TEXTS.add(String.valueOf(message));
        }

        @Override
        public String getMessage() {
            return TEXTS.isEmpty() ? null : TEXTS.get(TEXTS.size() - 1);
        }

        @Override
        public void addListener(Consumer<String> listener) {
        }

        @Override
        public void removeListener(Consumer<String> listener) {
        }
    }

    /** The files that are edited and not saved: those a test says. */
    public static final class Unsaved implements OpenSources {

        static volatile Set<FileObject> files = Set.of();

        @Override
        public Set<FileObject> modifiedFiles() {
            return files;
        }

        @Override
        public String textOf(FileObject file) {
            return null;
        }
    }

    private static final String OURS = "one\nTWO of ours\nthree\nfour\nfive\nsix\nseven\nEIGHT of ours\nnine\n";
    private static final String THEIRS = "one\nTWO of theirs\nthree\nfour\nfive\nsix\nseven\nEIGHT of theirs\nnine\n";

    @Before
    public void aMergeThatFails() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        MockServices.setServices(Said.class, Unsaved.class, GitHistoryViewTest.Content.class,
                GitToolBarTest.Selected.class);
        GitToolBarTest.Selected.CONTENT.set(List.of(), null);
        Said.TEXTS.clear();
        Unsaved.files = Set.of();
        GitHistoryViewTest.Content.OPENED.clear();
        root = temp.newFolder("repo").toPath().toRealPath();
        GitRefsTest.git(root, "init", "--quiet", "--initial-branch=main");
        GitRefsTest.git(root, "config", "user.name", "Ada Lovelace");
        GitRefsTest.git(root, "config", "user.email", "ada@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        GitRefsTest.git(root, "config", "core.autocrlf", "false");
        conflicted = root.resolve("a.txt").toFile();
        clean = root.resolve("b.txt").toFile();
        Files.writeString(conflicted.toPath(), "one\ntwo\nthree\nfour\nfive\nsix\nseven\neight\nnine\n");
        Files.writeString(clean.toPath(), "b\n");
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "first");
        GitRefsTest.git(root, "checkout", "--quiet", "-b", "feature");
        Files.writeString(conflicted.toPath(), THEIRS);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "theirs");
        GitRefsTest.git(root, "checkout", "--quiet", "main");
        Files.writeString(conflicted.toPath(), OURS);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "ours");
        try {
            GitRefsTest.git(root, "merge", "feature");
        } catch (Exception | AssertionError conflict) {
            // As wanted: it could not be merged.
        }
        assertEquals("a.txt", unmerged());
    }

    @After
    public void closed() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List.copyOf(GitHistoryViewTest.Content.OPENED).forEach(EditorDocument::dispose);
            GitHistoryViewTest.Content.OPENED.clear();
        });
        GitToolBarTest.Selected.CONTENT.set(List.of(), null);
        JavaFxTestSupport.hideWindows();
        MockServices.setServices();
    }

    @Test
    public void theTwoSidesOfAFileInConflictAreItsBranchesAndTheResultIsWrittenAndAddedOnceNoneIsLeft() throws Exception {
        FileObject file = FileUtil.toFileObject(conflicted);
        GitResolveConflicts.Source source = GitResolveConflicts.read(file, conflicted);

        assertNotNull(source);
        assertEquals("a.txt", source.fileName());
        assertEquals("HEAD", source.leftTitle());
        assertEquals("feature", source.rightTitle());
        assertEquals(OURS, source.left());
        assertEquals(THEIRS, source.right());
        assertEquals(List.of(new MergeRange(1, 1), new MergeRange(7, 1)), source.leftRanges());
        assertEquals(source.leftRanges(), source.rightRanges());
        assertSame(file, source.subject());
        String asItIs = Files.readString(conflicted.toPath());
        assertEquals(asItIs, source.result(List.of(MergeChoice.NONE, MergeChoice.NONE)));
        assertEquals(List.of(new MergeRange(1, 5), new MergeRange(11, 5)),
                source.resultRanges(List.of(MergeChoice.NONE, MergeChoice.NONE)));

        // Half way: written, with the one that is left as it was, and the file is in conflict still.
        String half = source.result(List.of(MergeChoice.RIGHT, MergeChoice.NONE));
        source.save(half, false);
        done();
        assertEquals(half, Files.readString(conflicted.toPath()));
        assertTrue(half, half.startsWith("one\nTWO of theirs\nthree\n") && half.contains("<<<<<<< HEAD\nEIGHT of ours\n"));
        assertEquals("a.txt", unmerged());

        // The rest, each in its way: written and added, which is how git is told.
        String whole = source.result(List.of(MergeChoice.RIGHT, MergeChoice.BOTH_RIGHT_FIRST));
        source.save(whole, true);
        done();
        assertEquals("one\nTWO of theirs\nthree\nfour\nfive\nsix\nseven\nEIGHT of theirs\nEIGHT of ours\nnine\n",
                Files.readString(conflicted.toPath()));
        assertEquals("", unmerged());
        assertEquals("a.txt", GitRefsTest.git(root, "diff", "--cached", "--name-only").strip());
        assertEquals(List.of(), List.copyOf(Said.TEXTS));
    }

    @Test
    public void aFileChangedSinceItsConflictsWereReadIsNotWrittenOver() throws Exception {
        FileObject file = FileUtil.toFileObject(conflicted);
        GitResolveConflicts.Source source = GitResolveConflicts.read(file, conflicted);
        Files.writeString(conflicted.toPath(), "resolved by hand\n");

        IOException refused = assertThrows(IOException.class,
                () -> source.save(source.result(List.of(MergeChoice.LEFT, MergeChoice.LEFT)), true));
        assertEquals("a.txt was changed since its conflicts were read; open Resolve Conflicts again", refused.getMessage());
        done();
        assertEquals("resolved by hand\n", Files.readString(conflicted.toPath()));
        assertEquals("not added either", "a.txt", unmerged());
        // And of what it is now there is nothing to show.
        assertNull(GitResolveConflicts.read(file, conflicted));
    }

    @Test
    public void resolveConflictsOpensTheMergeEditorOnAFileInConflictAndSaysWhyNotOnAnother() throws Exception {
        FileObject file = FileUtil.toFileObject(conflicted);
        until(() -> GitResolveConflicts.inConflict(file));
        assertFalse(GitResolveConflicts.inConflict(FileUtil.toFileObject(clean)));
        // Nor one that is changed, and no more than that.
        Files.writeString(clean.toPath(), "changed\n");
        GitStatusCache.getDefault().refresh(root);
        until(() -> GitStatusCache.getDefault().statusOf(clean.toPath()).isPresent());
        assertFalse(GitResolveConflicts.inConflict(FileUtil.toFileObject(clean)));
        assertFalse(GitResolveConflicts.inConflict(FileUtil.toFileObject(root.toFile())));
        assertFalse(GitResolveConflicts.inConflict(null));

        // Edited and not saved: its conflicts are read from the file, so that first.
        Unsaved.files = Set.of(file);
        JavaFxTestSupport.onFx(() -> GitResolveConflicts.open(file));
        assertEquals(List.of("Save a.txt first: its conflicts are read from the file"), List.copyOf(Said.TEXTS));
        Unsaved.files = Set.of();

        JavaFxTestSupport.onFx(() -> GitResolveConflicts.open(file));
        until(() -> GitHistoryViewTest.Content.OPENED.size() == 1);
        EditorDocument tab = GitHistoryViewTest.Content.OPENED.get(0);
        assertEquals("a.txt [ Merge ]", tab.getTitle());
        assertFalse(tab.isModified());
        // Of the file: with its tab active, its project is the one selected.
        assertSame(file, JavaFxTestSupport.onFx(() -> tab.getLookup().lookup(FileObject.class)));
        // Saved with nothing taken, the file is as it was, and in conflict.
        String before = Files.readString(conflicted.toPath());
        JavaFxTestSupport.onFx(() -> {
            try {
                tab.save();
            } catch (IOException ex) {
                throw new AssertionError(ex);
            }
        });
        done();
        assertEquals(before, Files.readString(conflicted.toPath()));
        assertEquals("a.txt", unmerged());

        // Resolved by hand, and not added yet: in conflict for git, with nothing to show of it.
        Files.writeString(conflicted.toPath(), "resolved by hand\n");
        JavaFxTestSupport.onFx(() -> GitResolveConflicts.open(file));
        until(() -> Said.TEXTS.size() == 2);
        assertEquals("a.txt has no conflict marked in its text; Add marks it as resolved", Said.TEXTS.get(1));
        assertEquals(1, GitHistoryViewTest.Content.OPENED.size());
    }

    @Test
    public void theEntryAndTheCommandAreOfOneFileInConflict() throws Exception {
        FileObject file = FileUtil.toFileObject(conflicted);
        FileObject other = FileUtil.toFileObject(clean);
        until(() -> GitResolveConflicts.inConflict(file));
        AtomicReference<List<FileObject>> chosen = new AtomicReference<>(List.of(file));
        GitActions actions = new GitActions(() -> root, () -> { }, chosen::get, () -> { }, () -> { });
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> new GitMenuEntries(false, actions));
        GitSelection selection = JavaFxTestSupport.onFx(() -> new GitSelection(GitRepositoryReads.getDefault()));
        try {
            GitCommand command = JavaFxTestSupport.onFx(() -> GitCommandsProvider.commands(actions, selection).stream()
                    .filter(GitCommand.class::isInstance).map(GitCommand.class::cast)
                    .filter(one -> one.getId().equals(GitCommand.RESOLVE_CONFLICTS)).findFirst().orElseThrow());
            assertEquals("Resolve Conflicts", command.getText());
            assertNotNull(JavaFxTestSupport.onFx(command::getIcon));
            settle();
            assertTrue("nothing is selected", command.isDisabled());

            JavaFxTestSupport.onFx(() -> {
                assertEquals("Resolve Conflicts", entries.resolveConflicts.getText());
                assertNotNull(entries.resolveConflicts.getGraphic());
                entries.lookAtTheRepository();
                assertFalse(entries.resolveConflicts.isDisable());
            });
            GitToolBarTest.Selected.CONTENT.set(List.of(file), null);
            settle();
            assertFalse(command.isDisabled());

            // A file that is not in conflict, a folder with one in it, and more than one file.
            for (List<FileObject> others : List.of(List.of(other), List.of(FileUtil.toFileObject(root.toFile())),
                    List.of(file, other))) {
                chosen.set(others);
                JavaFxTestSupport.onFx(() -> {
                    entries.lookAtTheRepository();
                    assertTrue(entries.resolveConflicts.isDisable());
                    actions.resolveConflicts();
                });
                GitToolBarTest.Selected.CONTENT.set(others, null);
                settle();
                assertTrue(command.isDisabled());
            }
            Thread.sleep(300);
            assertEquals("none was opened for them", 0, GitHistoryViewTest.Content.OPENED.size());

            // Chosen for the file in conflict, it opens its merge.
            chosen.set(List.of(file));
            JavaFxTestSupport.onFx(() -> entries.resolveConflicts.fire());
            until(() -> GitHistoryViewTest.Content.OPENED.size() == 1);
            assertEquals("a.txt [ Merge ]", GitHistoryViewTest.Content.OPENED.get(0).getTitle());
        } finally {
            JavaFxTestSupport.onFx(selection::dispose);
        }
    }

    /** The files git has as not merged, one to a line. */
    private String unmerged() throws Exception {
        return GitRefsTest.git(root, "diff", "--name-only", "--diff-filter=U").strip();
    }

    /** Waits for what the repository was asked to do. */
    private void done() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        GitTurns.post(root, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            JavaFxTestSupport.onFx(() -> { });
        }
    }

    private static void until(BooleanSupplier reached) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end) {
            if (reached.getAsBoolean()) {
                return;
            }
            Thread.sleep(30);
        }
        throw new AssertionError("not reached");
    }
}
