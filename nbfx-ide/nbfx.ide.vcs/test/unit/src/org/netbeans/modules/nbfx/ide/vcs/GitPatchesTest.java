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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.RadioButton;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The Patches menu, and Revert Commit and Reset of the Revert/Recover menu, for real. */
public class GitPatchesTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final CountDownLatch done = new CountDownLatch(1);
    private Path root;
    private GitBrowserActions actions;

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        // Running before a dialog is waited for.
        JavaFxTestSupport.onFx(() -> { });
        root = temp.newFolder("repository").toPath().toRealPath();
        git("init", "--quiet", "--initial-branch=main");
        git("config", "user.name", "nbfx test");
        git("config", "user.email", "test@example.invalid");
        git("config", "commit.gpgsign", "false");
        git("config", "core.autocrlf", "false");
        write("a.txt", "first\n");
        write("b.txt", "first\n");
        git("add", "-A");
        git("commit", "--quiet", "-m", "initial");
        write("a.txt", "second\n");
        git("commit", "--quiet", "-a", "-m", "second", "--author=Someone Else <else@example.invalid>");
        actions = new GitBrowserActions(done::countDown, (title, said) -> failures.add(title + ": " + said));
    }

    @After
    public void closed() throws Exception {
        JavaFxTestSupport.hideWindows();
    }

    private String git(String... args) throws Exception {
        return GitRefsTest.git(root, args);
    }

    private void write(String path, String text) throws Exception {
        Files.writeString(root.resolve(path), text, StandardCharsets.UTF_8);
    }

    private String read(String path) throws Exception {
        return Files.readString(root.resolve(path), StandardCharsets.UTF_8);
    }

    private void isDone() throws Exception {
        assertTrue("nothing was done: " + failures, done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of(), failures);
    }

    /** Has {@code with} answer the next dialog, not before one is shown. */
    private static CountDownLatch answer(Consumer<DialogPane> with) {
        CountDownLatch answered = new CountDownLatch(1);
        Thread thread = new Thread(() -> {
            for (int i = 0; i < 200 && answered.getCount() > 0; i++) {
                Platform.runLater(() -> {
                    for (Window window : List.copyOf(Window.getWindows())) {
                        if (answered.getCount() > 0 && window.isShowing() && window.getScene() != null
                                && window.getScene().getRoot() instanceof DialogPane pane) {
                            answered.countDown();
                            with.accept(pane);
                        }
                    }
                });
                try {
                    Thread.sleep(50);
                } catch (InterruptedException ex) {
                    return;
                }
            }
        }, "answers a dialog");
        thread.setDaemon(true);
        thread.start();
        return answered;
    }

    private static Button ok(DialogPane pane) {
        return (Button) pane.lookupButton(ButtonType.OK);
    }

    @Test
    public void whatIsNotCommittedIsExportedWithTheNewFilesAndAppliesElsewhere() throws Exception {
        write("a.txt", "staged\n");
        git("add", "a.txt");
        write("b.txt", "changed\n");
        write("new.txt", "new\n");
        Files.write(root.resolve("latin.txt"), new byte[] {(byte) 0xe9, '\n'});
        git("rm", "--quiet", "--cached", "b.txt");
        git("config", "diff.noprefix", "true");
        String before = git("status", "--porcelain");
        Path patch = temp.getRoot().toPath().resolve("all.patch");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> proposed = new CopyOnWriteArrayList<>();
        actions.setFiles((title, name) -> {
            proposed.add(title + " " + name);
            return patch;
        });
        JavaFxTestSupport.onFx(() -> actions.exportChanges(repository, List.of(root)));
        isDone();
        assertEquals(List.of("Export Uncommitted Changes repository.patch"), proposed);
        assertEquals("what is staged stays as it was", before, git("status", "--porcelain"));

        // Back as committed, the patch makes the same files of it.
        git("add", "-A");
        git("reset", "--quiet", "--hard");
        GitClient.Result applied = GitPatches.apply(root, patch);
        assertEquals(applied.output(), 0, applied.exitCode());
        assertEquals("staged\n", read("a.txt"));
        assertEquals("changed\n", read("b.txt"));
        assertEquals("new\n", read("new.txt"));
        assertEquals("byte for byte", (byte) 0xe9, Files.readAllBytes(root.resolve("latin.txt"))[0]);
        assertEquals("nothing is staged", "", git("diff", "--cached", "--name-only").strip());
    }

    @Test
    public void onlyTheChangesOfWhatIsSelectedAreExportedAndAFileThatIsGoneToo() throws Exception {
        write("a.txt", "changed\n");
        git("add", "a.txt");
        git("rm", "--quiet", "b.txt");
        Path patch = temp.getRoot().toPath().resolve("b.patch");
        GitClient.Result written = GitPatches.export(root, List.of("b.txt"), List.of("b.txt"), patch);
        assertEquals(written.output(), 0, written.exitCode());
        String text = Files.readString(patch);
        assertTrue(text, text.contains("deleted file") && !text.contains("a.txt"));
    }

    @Test
    public void aPatchThatDoesNotFitIsSaidAndChangesNothing() throws Exception {
        write("a.txt", "changed\n");
        write("b.txt", "changed\n");
        Path patch = temp.getRoot().toPath().resolve("both.patch");
        GitPatches.export(root, List.of("."), List.of("a.txt", "b.txt"), patch);
        git("checkout", "--quiet", "--", ".");
        write("b.txt", "something else\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        actions.setFiles((title, name) -> patch);
        JavaFxTestSupport.onFx(() -> actions.applyPatch(repository));
        assertTrue(done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(1, failures.size());
        assertTrue(failures.get(0), failures.get(0).startsWith("Apply Patch: ") && failures.get(0).contains("b.txt"));
        assertEquals("second\n", read("a.txt"));
    }

    @Test
    public void aCommitThatIsAskedForIsExportedAndOneThatIsNoneIsSaid() throws Exception {
        Path patch = temp.getRoot().toPath().resolve("commit.patch");
        GitRepositoryInfo repository = GitRefs.read(root);
        actions.setFiles((title, name) -> patch);
        answer(pane -> {
            revision(pane).getEditor().setText("HEAD~1");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.exportCommit(repository));
        for (int i = 0; i < 200 && (!Files.exists(patch) || Files.size(patch) == 0); i++) {
            Thread.sleep(50);
        }
        assertTrue(Files.readString(patch).contains("Subject: [PATCH] initial"));

        answer(pane -> {
            revision(pane).getEditor().setText("no-such");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.exportCommit(repository));
        for (int i = 0; i < 200 && failures.isEmpty(); i++) {
            Thread.sleep(50);
        }
        assertEquals(List.of("Export Commit: \"no-such\" names no revision or branch."), failures);
    }

    @Test
    public void aCommitThatIsAskedForIsRevertedOnceThatIsAgreedTo() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch chosen = answer(pane -> {
            revision(pane).getEditor().setText("main");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.revertCommit(repository));
        assertTrue(chosen.await(10, TimeUnit.SECONDS));
        List<String> asked = new CopyOnWriteArrayList<>();
        answer(pane -> {
            asked.add(pane.getContentText());
            ok(pane).fire();
        });
        isDone();
        assertTrue(asked.toString(), asked.get(0).contains("(second)"));
        assertEquals("first\n", read("a.txt"));
        assertEquals("3", git("rev-list", "--count", "HEAD").strip());
    }

    @Test
    public void resetKeepsTheChangesUnlessToldToDiscardThem() throws Exception {
        assertEquals(0, GitRevert.reset(root, "HEAD~1", GitRevert.Reset.SOFT).exitCode());
        assertEquals("M  a.txt", git("status", "--porcelain").stripTrailing());
        assertEquals(0, GitRevert.reset(root, "ORIG_HEAD", GitRevert.Reset.SOFT).exitCode());
        assertEquals(0, GitRevert.reset(root, "HEAD~1", GitRevert.Reset.MIXED).exitCode());
        assertEquals(" M a.txt", git("status", "--porcelain").stripTrailing());
        assertEquals(1, GitRevert.reset(root, "--hard", GitRevert.Reset.SOFT).exitCode());

        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        answer(pane -> {
            List<RadioButton> kinds = pane.lookupAll(".radio-button").stream().map(RadioButton.class::cast).toList();
            told.add(kinds.stream().filter(RadioButton::isSelected).map(RadioButton::getText).toList() + " "
                    + pane.lookup(".git-dialog-warning").isVisible() + " " + ok(pane).isDisable());
            revision(pane).getEditor().setText("HEAD");
            kinds.get(2).fire();
            told.add(pane.lookup(".git-dialog-warning").isVisible() + " " + ok(pane).isDisable());
            // Asked once more, and not agreed to: nothing is discarded.
            answer(asked -> {
                told.add(asked.getContentText());
                ((Button) asked.lookupButton(ButtonType.CANCEL)).fire();
            });
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.reset(repository));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(" M a.txt", git("status", "--porcelain").stripTrailing());
        answer(pane -> {
            revision(pane).getEditor().setText("HEAD");
            pane.lookupAll(".radio-button").stream().map(RadioButton.class::cast).toList().get(2).fire();
            answer(asked -> ok(asked).fire());
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.reset(repository));
        isDone();
        assertEquals(List.of("[Mixed: keep the changes, not staged] false true", "true false",
                "Reset to HEAD, and discard every change that is not committed?"), told);
        assertEquals("first\n", read("a.txt"));
        assertEquals("", git("status", "--porcelain").strip());
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<String> revision(DialogPane pane) {
        return (ComboBox<String>) pane.lookup(".combo-box");
    }
}
