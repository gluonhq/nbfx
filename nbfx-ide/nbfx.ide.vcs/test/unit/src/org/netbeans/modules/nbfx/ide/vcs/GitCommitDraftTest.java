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
import javafx.scene.control.CheckBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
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

/** Commit, with the last commit amended and with an author and a committer told. */
public class GitCommitDraftTest {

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
    public void amendedTheLastCommitHasItsMessageAndAuthorAndTheFilesChosenToo() throws Exception {
        write("a.txt", "third\n");
        write("b.txt", "second\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        answer(pane -> {
            told.add(fields(pane).toString());
            amend(pane).fire();
            told.add(text(pane).getText() + " " + fields(pane) + " " + pushed(pane));
            amend(pane).fire();
            told.add(text(pane).getText() + fields(pane));
            amend(pane).fire();
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));
        isDone();
        String me = "nbfx test <test@example.invalid>";
        assertEquals(List.of("[" + me + ", " + me + "]",
                "second [Someone Else <else@example.invalid>, " + me + "] false", "[" + me + ", " + me + "]"), told);
        assertEquals("second|Someone Else", git("log", "-1", "--format=%s|%an").strip());
        assertEquals("2", git("rev-list", "--count", "HEAD").strip());
        assertEquals("third\n", git("show", "HEAD:a.txt"));
        assertEquals("the other is not in it", "first\n", git("show", "HEAD:b.txt"));
    }

    @Test
    public void whoWroteItAndWhoCommitsItAreThoseTyped() throws Exception {
        write("a.txt", "third\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<Boolean> disabled = new CopyOnWriteArrayList<>();
        answer(pane -> {
            text(pane).setText("by others");
            List<TextField> fields = people(pane);
            fields.get(0).setText("nobody");
            disabled.add(ok(pane).isDisable());
            fields.get(0).setText("Ann Author <ann@example.invalid>");
            fields.get(1).setText("Carl Committer <carl@example.invalid>");
            disabled.add(ok(pane).isDisable());
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commitAll(repository));
        isDone();
        assertEquals(List.of(true, false), disabled);
        assertEquals("by others|Ann Author <ann@example.invalid>|Carl Committer <carl@example.invalid>",
                git("log", "-1", "--format=%s|%an <%ae>|%cn <%ce>").strip());
    }

    @Test
    public void commitAllGoesOnWithTheAmendThatWasTicked() throws Exception {
        write("a.txt", "third\n");
        write("b.txt", "second\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch first = answer(pane -> {
            amend(pane).fire();
            text(pane).setText("both");
            ButtonType all = pane.getButtonTypes().stream()
                    .filter(type -> "Commit All...".equals(type.getText())).findFirst().orElseThrow();
            ((Button) pane.lookupButton(all)).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));
        assertTrue(first.await(10, TimeUnit.SECONDS));
        answer(pane -> ok(pane).fire());
        isDone();
        assertEquals("both|Someone Else", git("log", "-1", "--format=%s|%an").strip());
        assertEquals("2", git("rev-list", "--count", "HEAD").strip());
        assertEquals("", git("status", "--porcelain").strip());
    }

    @Test
    public void withNoFileChosenOnlyTheMessageIsAmendedAndWhatIsStagedStays() throws Exception {
        write("b.txt", "staged\n");
        git("add", "b.txt");
        String last = git("rev-parse", "HEAD").strip();
        GitClient.Result result = GitClient.commitOf(root, List.of(), new GitCommitDraft("said better", last, null, null));
        assertEquals(result.output(), 0, result.exitCode());
        assertEquals("said better", git("log", "-1", "--format=%s").strip());
        assertEquals("first\n", git("show", "HEAD:b.txt"));
        assertEquals("M  b.txt", git("status", "--porcelain").strip());
        // In the dialog too, with none ticked.
        GitRepositoryInfo repository = GitRefs.read(root);
        List<Boolean> disabled = new CopyOnWriteArrayList<>();
        CountDownLatch answered = answer(pane -> {
            text(pane).setText("typed");
            pane.lookupAll(".check-box").stream().map(CheckBox.class::cast)
                    .filter(box -> box.getText() == null || box.getText().isEmpty()).findFirst().orElseThrow().fire();
            disabled.add(ok(pane).isDisable());
            amend(pane).fire();
            disabled.add(ok(pane).isDisable());
            ((Button) pane.lookupButton(ButtonType.CANCEL)).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commitAll(repository));
        assertTrue(answered.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of(true, false), disabled);
    }

    @Test
    public void withNothingChangedTheMessageOfTheLastCommitCanBeAmended() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        answer(pane -> {
            amend(pane).fire();
            text(pane).setText("said better");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commitAll(repository));
        isDone();
        assertEquals("said better|Someone Else", git("log", "-1", "--format=%s|%an").strip());
        assertEquals("2", git("rev-list", "--count", "HEAD").strip());
        assertEquals("second\n", git("show", "HEAD:a.txt"));
    }

    @Test
    public void theFolderOfTheGitWindowIsCommittedAndAMergeIsConcludedThereAsAWhole() throws Exception {
        Files.createDirectories(root.resolve("project"));
        write("project/c.txt", "new\n");
        write("b.txt", "changed\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        answer(pane -> {
            text(pane).setText("project only");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commitFolder(repository, root.resolve("project")));
        isDone();
        assertEquals("project/c.txt", git("show", "--format=", "--name-only", "HEAD").strip());
        assertEquals(" M b.txt", git("status", "--porcelain").stripTrailing());

        git("checkout", "--quiet", "--", "b.txt");
        git("checkout", "--quiet", "-b", "side", "HEAD~1");
        write("b.txt", "side\n");
        git("commit", "--quiet", "-a", "-m", "side");
        git("merge", "--no-commit", "--no-ff", "main");
        CountDownLatch again = new CountDownLatch(1);
        answer(pane -> {
            text(pane).setText("merged");
            ok(pane).fire();
        });
        JavaFxTestSupport.onFx(() -> new GitBrowserActions(again::countDown,
                (title, said) -> failures.add(title + ": " + said)).commitFolder(repository, root.resolve("project")));
        assertTrue(again.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of(), failures);
        assertEquals("merged", git("log", "-1", "--merges", "--format=%s").strip());
    }

    @Test
    public void anotherLastCommitIsNotAmendedNorOneWhileAMergeIsNotFinished() throws Exception {
        GitCommitDraft.Known known = GitCommitDraft.known(root);
        assertEquals(git("rev-parse", "HEAD").strip(), known.last());
        assertFalse(known.pushed());
        write("a.txt", "third\n");
        GitClient.Result result = GitClient.commitAll(root,
                new GitCommitDraft("no", git("rev-parse", "HEAD~1").strip(), null, null));
        assertEquals("The last commit is another one by now: nothing was done.", result.output());
        assertEquals("second", git("log", "-1", "--format=%s").strip());

        // As if a remote had it.
        git("update-ref", "refs/remotes/origin/main", "HEAD");
        assertTrue(GitCommitDraft.known(root).pushed());

        git("checkout", "--quiet", "-b", "side", "HEAD~1", "--force");
        write("b.txt", "side\n");
        git("commit", "--quiet", "-a", "-m", "side");
        git("merge", "--no-commit", "--no-ff", "main");
        assertEquals(null, GitCommitDraft.known(root).last());
    }

    @Test
    public void theLastCommitIsNotAmendedWhileARevertIsStoppedAtAConflict() throws Exception {
        write("a.txt", "third\n");
        git("commit", "--quiet", "-a", "-m", "third");
        assertTrue(GitCommitDraft.known(root).last() != null);
        // Of the commit before the last: its lines are changed since, and it stops.
        GitClient.Result reverted = GitClient.result(root, java.util.Map.of(), "revert", "--no-edit", "HEAD~1");
        assertTrue(reverted.output(), reverted.exitCode() != 0);
        assertEquals(GitCommits.Unfinished.REVERT, GitCommits.unfinished(root));
        assertEquals(null, GitCommitDraft.known(root).last());
    }

    @Test
    public void whoCommitsIsWrittenAsGitWritesOneWhichIsSaidWhenItIsNot() throws Exception {
        assertTrue(GitCommitDraft.isPerson("Some One <some@example.invalid>"));
        assertFalse(GitCommitDraft.isPerson("Some One"));
        assertFalse("in one line", GitCommitDraft.isPerson("Some\nOne <some@example.invalid>"));
        assertFalse(GitCommitDraft.isPerson("\nSome One <some@example.invalid>"));
        write("a.txt", "third\n");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new java.util.concurrent.CopyOnWriteArrayList<>();
        answer(pane -> {
            javafx.scene.Node how = pane.lookup(".git-commit-person");
            List<javafx.scene.control.TextField> people = pane.lookupAll(".text-field").stream()
                    .map(javafx.scene.control.TextField.class::cast)
                    .filter(field -> "Name <address>".equals(field.getPromptText())).toList();
            text(pane).setText("said");
            told.add(people.size() + " " + how.isVisible() + " " + ok(pane).isDisable());
            people.get(0).setText("nobody");
            told.add(how.isVisible() + " " + ok(pane).isDisable() + " " + ((javafx.scene.control.Label) how).getText());
            people.get(0).setText("Some One <some@example.invalid>");
            told.add(how.isVisible() + " " + ok(pane).isDisable());
            // And what the other button is of, which its name does not say.
            pane.getButtonTypes().stream().filter(type -> "Commit All...".equals(type.getText())).findFirst()
                    .ifPresent(type -> told.add(((javafx.scene.control.Control) pane.lookupButton(type)).getTooltip().getText()));
            ((Button) pane.lookupButton(ButtonType.CANCEL)).fire();
        });
        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));
        JavaFxTestSupport.onFx(() -> { });
        long until = System.currentTimeMillis() + 10_000;
        while (told.size() < 4 && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        assertEquals(List.of("2 false false", "true true Author and Committer are written as: Name <address>",
                "false false", "Commits every change of the repository, and not only these."), told);
    }

    private static CheckBox amend(DialogPane pane) {
        return pane.lookupAll(".check-box").stream().map(CheckBox.class::cast)
                .filter(box -> "Amend last commit".equals(box.getText())).findFirst().orElseThrow();
    }

    private static TextArea text(DialogPane pane) {
        return (TextArea) pane.lookup(".text-area");
    }

    private static boolean pushed(DialogPane pane) {
        return pane.lookupAll(".git-dialog-warning").stream().map(Label.class::cast).anyMatch(Label::isVisible);
    }

    /** The author and the committer. */
    private static List<TextField> people(DialogPane pane) {
        return pane.lookupAll(".text-field").stream().map(TextField.class::cast).toList();
    }

    private static List<String> fields(DialogPane pane) {
        return people(pane).stream().map(TextField::getText).toList();
    }
}
