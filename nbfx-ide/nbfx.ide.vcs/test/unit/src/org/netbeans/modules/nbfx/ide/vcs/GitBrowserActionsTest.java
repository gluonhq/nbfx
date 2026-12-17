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
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.ide.vcs.GitRepositoryInfo.Remote;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * How the actions of the Repository Browser end: what failed is said, the status bar stops saying
 * that a command runs, and the browser is told to read again - also when the command could not be
 * run at all. Skipped where git is not installed.
 */
public class GitBrowserActionsTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private CountDownLatch done;
    private GitBrowserActions actions;

    /** The status bar: keeps all it was told to say. */
    public static final class Status implements StatusMessageService {
        static final List<String> SAID = new CopyOnWriteArrayList<>();

        @Override
        public void setMessage(String message) {
            SAID.add(String.valueOf(message));
        }

        @Override
        public String getMessage() {
            return SAID.isEmpty() ? null : SAID.get(SAID.size() - 1);
        }

        @Override
        public void addListener(Consumer<String> listener) {
        }

        @Override
        public void removeListener(Consumer<String> listener) {
        }
    }

    @Before
    public void createRepository() throws Exception {
        Assume.assumeTrue("git is not installed", GitRefsTest.gitAvailable());
        MockServices.setServices(Status.class);
        Status.SAID.clear();
        root = temp.newFolder("repository").toPath();
        GitRefsTest.git(root, "init", "--quiet");
        GitRefsTest.git(root, "config", "user.name", "nbfx test");
        GitRefsTest.git(root, "config", "user.email", "test@example.invalid");
        GitRefsTest.git(root, "config", "commit.gpgsign", "false");
        Files.writeString(root.resolve("a.txt"), "first\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "initial");
        done = new CountDownLatch(1);
        actions = new GitBrowserActions(done::countDown, (title, said) -> failures.add(title + ": " + said));
    }

    @Test
    public void aCommandThatCouldNotBeRunIsAFailureAndTheBrowserReadsAgain() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);

        JavaFxTestSupport.onFx(() -> actions.run("Git.branch.merge.title", repository, true, () -> {
            throw new IllegalStateException("could not be run");
        }));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("Merge Revision: could not be run"), failures);
    }

    @Test
    public void aCommandThatSucceedsSaysNothingAndTheBrowserReadsAgain() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);

        JavaFxTestSupport.onFx(() -> actions.run("Git.branch.merge.title", repository, false,
                () -> new GitClient.Result(0, "fine")));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test
    public void theStatusBarStopsSayingThatACommandRunsWhenItFailed() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        // No such remote, at an address that signs in: git fails, and names neither.
        Remote gone = new Remote("gone", List.of(), List.of());

        JavaFxTestSupport.onFx(() -> actions.fetch(repository, gone));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        // Said to run, then nothing more: not that it was done.
        assertEquals(List.of("Fetching from gone...", "null"), Status.SAID);
        assertEquals(1, failures.size());
        assertTrue(failures.get(0), failures.get(0).startsWith("Fetch: ") && failures.get(0).length() > "Fetch: ".length());
    }

    @Test
    public void theStatusBarSaysThatACommandIsDoneWhenItIs() throws Exception {
        Path other = temp.newFolder("other.git").toPath();
        GitRefsTest.git(other, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "backup", other.toString());
        GitRepositoryInfo repository = GitRefs.read(root);

        JavaFxTestSupport.onFx(() -> actions.fetch(repository, repository.remotes().get(0)));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("Fetching from backup...", "Fetched from backup"), Status.SAID);
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test
    public void addStagesTheSelectionAndTheBrowserReadsAgain() throws Exception {
        Files.writeString(root.resolve("a.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);

        JavaFxTestSupport.onFx(() -> actions.add(repository, List.of(root.resolve("a.txt"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("a.txt"), GitClient.status(root).files(
                org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode.HEAD_VS_INDEX).stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
    }

    @Test
    public void theAddEntryOfAMenuStagesWhatTheMenuIsOfAndNoOtherChange() throws Exception {
        Files.writeString(root.resolve("a.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        org.openide.filesystems.FileObject file = org.openide.filesystems.FileUtil.toFileObject(
                root.resolve("a.txt").toFile());
        GitMenuEntries entries = JavaFxTestSupport.onFx(() -> new GitMenuEntries(false,
                new GitActions(new GitRepositoryReads(GitRefs::read), () -> root, () -> { }, () -> List.of(file),
                        () -> { }, () -> { })));

        JavaFxTestSupport.onFx(() -> entries.add.fire());

        GitToolBarTest.await("staged", () -> {
            try {
                return List.of("a.txt").equals(GitClient.status(root).files(
                        org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode.HEAD_VS_INDEX).stream()
                        .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
            } catch (java.io.IOException ex) {
                return false;
            }
        });
    }

    @Test
    public void commitOfAFileSaysWhatItCommitsAndCommitsThatWithTheMessageGiven() throws Exception {
        Files.writeString(root.resolve("a.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add(ok.getText() + (ok.isDisable() ? ", disabled" : ""));
            ((javafx.scene.control.TextArea) pane.lookup(".text-area")).setText("only a.txt");
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        // Nothing to commit without a message, as in Commit All.
        assertEquals(List.of("Commits the changes of a.txt, and no other.", "Commit, disabled"), told);
        GitClient.Result last = GitClient.result(root, java.util.Map.of(), "log", "-1", "--format=%s", "--name-only");
        assertEquals(List.of("only a.txt", "a.txt"), last.output().lines().filter(line -> !line.isBlank()).toList());
        // The other change is as it was.
        assertEquals(List.of("b.txt"), GitClient.status(root).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
    }

    @Test
    public void commitOfAFolderListsItsChangesToChooseFromAndCommitsThoseChosen() throws Exception {
        Files.createDirectories(root.resolve("src"));
        Files.writeString(root.resolve("src/b.txt"), "new\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/c.txt"), "new\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "src/c.txt");
        Files.writeString(root.resolve("a.txt"), "changed elsewhere\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            javafx.scene.control.Label scope = (javafx.scene.control.Label) pane.lookup(".git-commit-scope");
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            ((javafx.scene.control.TextArea) pane.lookup(".text-area")).setText("only c.txt");
            // A table as that of NetBeans, whose columns share its width: nothing scrolls sideways.
            told.add(files.getColumns().stream().skip(1).map(javafx.scene.control.TableColumn::getText).toList().toString());
            pane.applyCss();
            pane.layout();
            told.add("scrolls sideways: " + files.lookupAll(".scroll-bar").stream()
                    .map(bar -> (javafx.scene.control.ScrollBar) bar)
                    .anyMatch(bar -> bar.getOrientation() == javafx.geometry.Orientation.HORIZONTAL && bar.isVisible()));
            javafx.scene.control.CheckBox every = (javafx.scene.control.CheckBox) files.getColumns().get(0).getGraphic();
            told.add("every: " + every.isSelected());
            // All of them at first, each with how it changed.
            told.add(scope.getText());
            files.getItems().forEach(row -> told.add(GitBrowserActions.FileList.text(row.file()) + " " + row.chosen().get()));
            every.fire();
            told.add("none chosen: " + ok.isDisable() + ", " + files.getItems().stream().noneMatch(row -> row.chosen().get()));
            files.getItems().get(1).chosen().set(true);
            told.add(scope.getText() + " " + ok.isDisable());
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("src"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("[File, Status, Repository Path]", "scrolls sideways: false", "every: true",
                "Commits every change in src: 2 files.", "src/b.txt (Untracked) true", "src/c.txt (Added) true",
                "none chosen: true, true",
                "Commits the changes of 1 of the 2 files that changed in src, and no other. false"), told);
        GitClient.Result last = GitClient.result(root, java.util.Map.of(), "log", "-1", "--format=%s", "--name-only");
        assertEquals(List.of("only c.txt", "src/c.txt"), last.output().lines().filter(line -> !line.isBlank()).toList());
        assertEquals(List.of("a.txt", "src/b.txt"), GitClient.status(root).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).sorted().toList());
    }

    @Test
    public void revertModificationsOfAFolderListsItsChangesAndRevertsThoseChosen() throws Exception {
        Files.createDirectories(root.resolve("src"));
        Files.writeString(root.resolve("src/b.txt"), "first\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/c.txt"), "first\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "a folder");
        Files.writeString(root.resolve("src/b.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            javafx.scene.control.Label scope = (javafx.scene.control.Label) pane.lookup(".git-commit-scope");
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add(scope.getText());
            files.getItems().forEach(row -> told.add(GitBrowserActions.FileList.text(row.file())));
            files.getItems().get(0).chosen().set(false);
            told.add(scope.getText());
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.revert(repository, List.of(root.resolve("src"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("Reverts the changes that are not committed in src: 2 files. They are lost.",
                "src/b.txt (Modified)", "src/c.txt (Modified)",
                "Reverts the changes that are not committed of 1 of the 2 files that changed in src. They are lost."), told);
        assertEquals("changed\n", Files.readString(root.resolve("src/b.txt")));
        assertEquals("first\n", Files.readString(root.resolve("src/c.txt")));
    }

    @Test
    public void commitOfASelectionWithNoChangesSaysSoAndAsksForNoMessage() throws Exception {
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch said = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            told.add(pane.getContentText());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
            said.countDown();
        });

        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));

        assertTrue("nothing was said", said.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("There are no changes in a.txt to commit."), told);
        assertEquals("no command was run", 1, done.getCount());
    }

    @Test
    public void revertModificationsSaysWhatItRevertsAndRevertsAsIsChosen() throws Exception {
        Files.writeString(root.resolve("a.txt"), "staged\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "a.txt");
        Files.writeString(root.resolve("a.txt"), "changed again\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
            List<javafx.scene.control.RadioButton> kinds = pane.lookupAll(".radio-button").stream()
                    .map(node -> (javafx.scene.control.RadioButton) node).toList();
            kinds.forEach(kind -> told.add(kind.getText() + (kind.isSelected() ? ", chosen" : "")));
            javafx.scene.control.CheckBox removeNew = (javafx.scene.control.CheckBox) pane.lookup(".check-box");
            // What only takes back what is staged removes nothing.
            kinds.get(2).setSelected(true);
            told.add(removeNew.getText() + (removeNew.isDisable() ? ", disabled" : ""));
            kinds.get(1).setSelected(true);
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add(ok.getText());
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.revert(repository, List.of(root.resolve("a.txt"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("Reverts the changes that are not committed in a.txt: 1 file. They are lost.",
                "Revert all uncommitted changes in Working Tree and Index, chosen",
                "Revert uncommitted changes in Working Tree to the state in Index",
                "Revert only uncommitted changes in Index to HEAD",
                "Remove also new files and folders, disabled", "Revert"), told);
        // To the index, as was chosen: what was staged is the file, and the new file is left.
        assertEquals("staged\n", Files.readString(root.resolve("a.txt")));
        assertTrue(Files.exists(root.resolve("b.txt")));
    }

    @Test
    public void revertModificationsOfASelectionWithNoChangesSaysSoAndAsksNothing() throws Exception {
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch said = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            told.add(pane.getContentText());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
            said.countDown();
        });

        JavaFxTestSupport.onFx(() -> actions.revert(repository, List.of(root.resolve("a.txt"))));

        assertTrue("nothing was said", said.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("There are no changes in a.txt to revert."), told);
        assertEquals("no command was run", 1, done.getCount());
    }

    @Test
    public void checkoutRevisionOffersTheRevisionsOfTheRepositoryAndChecksOutWhatIsTyped() throws Exception {
        GitRefsTest.git(root, "branch", "feature");
        GitRefsTest.git(root, "tag", "v1");
        GitRepositoryInfo repository = GitRefs.read(root);
        String current = GitClient.branch(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add(String.join(" ", revision.getItems()));
            // Nothing typed, an option, and the branch that is checked out: none to check out.
            told.add("nothing: " + ok.isDisable());
            revision.getEditor().setText("--force");
            told.add("an option: " + ok.isDisable());
            revision.getEditor().setText(current);
            told.add("the one checked out: " + ok.isDisable());
            // A tag is checked out on no branch, which is said.
            javafx.scene.Node detached = pane.lookup(".git-commit-scope");
            revision.getEditor().setText("v1");
            told.add("a tag: " + ok.isDisable() + ", on no branch said: " + detached.isVisible());
            revision.getEditor().setText("feature");
            told.add("a branch: " + ok.isDisable() + ", on no branch said: " + detached.isVisible());
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.checkoutRevision(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("feature v1", "nothing: true", "an option: true", "the one checked out: true",
                "a tag: false, on no branch said: true", "a branch: false, on no branch said: false"), told);
        assertEquals("feature", GitClient.branch(root));
    }

    @Test
    public void checkoutFilesTakesTheFileBackToTheRevisionProposedAndSaysWhatIsLost() throws Exception {
        Files.writeString(root.resolve("a.txt"), "changed\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            told.add(revision.getEditor().getText());
            told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.checkoutFiles(repository, List.of(root.resolve("a.txt"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("HEAD", "The changes of a.txt since then are lost, those that are not committed as well."), told);
        assertEquals("first\n", Files.readString(root.resolve("a.txt")));
    }

    @Test
    public void switchToBranchOffersTheOtherBranchesAndChecksOutTheOneChosen() throws Exception {
        GitRefsTest.git(root, "branch", "feature");
        GitRefsTest.git(root, "branch", "fix");
        GitRepositoryInfo repository = GitRefs.read(root);
        String current = GitClient.branch(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> to = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            told.add(String.join(" ", to.getItems()));
            told.add("the one checked out among them: " + to.getItems().contains(current));
            told.add("a branch is started: " + pane.lookup(".git-commit-scope").isVisible());
            to.setValue("fix");
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.switchBranch(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("feature fix", "the one checked out among them: false", "a branch is started: false"), told);
        assertEquals("fix", GitClient.branch(root));
    }

    @Test
    public void switchToABranchOfARemoteStartsOneOfItsNameThatTracksItWhichIsSaid() throws Exception {
        Path shared = temp.newFolder("shared.git").toPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
        String current = GitClient.branch(root);
        GitRefsTest.git(root, "push", "--quiet", "origin", current + ":" + current, current + ":theirs");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> to = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            // That of the remote the repository has one of the name of is that one, and not offered.
            told.add(String.join(" ", to.getItems()));
            told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.switchBranch(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("origin/theirs",
                "A branch theirs is started from origin/theirs and checked out; it tracks that one."), told);
        assertEquals("theirs", GitClient.branch(root));
        assertEquals("origin/theirs", GitBrowserActions.current(GitRefs.read(root)).upstream());
    }

    @Test
    public void switchToBranchWithNoOtherBranchSaysSoAndAsksNothing() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch said = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            told.add(pane.getContentText());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
            said.countDown();
        });

        JavaFxTestSupport.onFx(() -> actions.switchBranch(repository));

        assertTrue("nothing was said", said.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("The repository has no other branch to switch to."), told);
        assertEquals("no command was run", 1, done.getCount());
    }

    @Test
    public void pushAsksForTheRemoteAndTheBranchAndProposesToTrackItForABranchThatTracksNone() throws Exception {
        Path shared = temp.newFolder("shared.git").toPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
        GitRepositoryInfo repository = GitRefs.read(root);
        String current = GitClient.branch(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> to = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            javafx.scene.control.TextField name = (javafx.scene.control.TextField) pane.lookup(".text-field");
            javafx.scene.control.CheckBox track = (javafx.scene.control.CheckBox) pane.lookup(".check-box");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add(to.getValue() + " " + name.getText().equals(current) + " " + track.isSelected());
            name.setText("");
            told.add("no name: " + ok.isDisable());
            name.setText("--delete");
            told.add("an option: " + ok.isDisable());
            name.setText(current);
            ok.fire();
        });

        JavaFxTestSupport.onFx(() -> actions.pushTo(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("origin true true", "no name: true", "an option: true"), told);
        assertEquals(GitRefsTest.git(root, "rev-parse", "HEAD"), GitRefsTest.git(shared, "rev-parse", current));
        assertEquals("origin/" + current, GitBrowserActions.current(GitRefs.read(root)).upstream());
    }

    @Test
    public void pullAsksForTheRemoteAndProposesItsBranchesTheOneTrackedFirst() throws Exception {
        Path shared = temp.newFolder("shared.git").toPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
        String current = GitClient.branch(root);
        GitRefsTest.git(root, "push", "--quiet", "--set-upstream", "origin", current + ":" + current);
        GitRefsTest.git(root, "push", "--quiet", "origin", current + ":theirs");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            java.util.List<javafx.scene.Node> combos = List.copyOf(pane.lookupAll(".combo-box"));
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> name = (javafx.scene.control.ComboBox<String>) combos.stream()
                    .filter(combo -> ((javafx.scene.control.ComboBox<?>) combo).isEditable()).findFirst().orElseThrow();
            told.add(String.valueOf(name.getItems().contains("theirs") && name.getItems().contains(current)));
            told.add(String.valueOf(name.getEditor().getText().equals(current)));
            told.add(String.valueOf(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText()
                    .equals("Brought into " + current + ", the branch that is checked out.")));
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.pullFrom(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("true", "true", "true"), told);
    }

    @Test
    public void diffToARevisionThatNamesNoCommitIsSaidAndNoDiffIsOpened() throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        org.openide.filesystems.FileObject file = org.openide.filesystems.FileUtil.toFileObject(root.resolve("a.txt").toFile());
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch answered = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            told.add("nothing: " + ok.isDisable());
            revision.getEditor().setText("--all");
            told.add("an option: " + ok.isDisable());
            revision.getEditor().setText("no-such-branch");
            told.add("a name: " + ok.isDisable());
            ok.fire();
            answered.countDown();
        });

        JavaFxTestSupport.onFx(() -> actions.diffTo(repository, file));

        assertTrue("nothing was asked", answered.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        for (int i = 0; i < 100 && failures.isEmpty(); i++) {
            Thread.sleep(50);
            JavaFxTestSupport.onFx(() -> { });
        }
        assertEquals(List.of("nothing: true", "an option: true", "a name: false"), told);
        assertEquals(List.of("Diff To: \"no-such-branch\" names no revision or branch."), List.copyOf(failures));
    }

    @Test
    public void whatACheckoutOfAFolderWouldChangeIsWhatDiffersAndIsNotNewSince() throws Exception {
        Files.createDirectories(root.resolve("src"));
        Files.writeString(root.resolve("src/b.txt"), "first\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/gone.txt"), "first\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "a folder");
        GitRefsTest.git(root, "tag", "v1");
        Files.writeString(root.resolve("src/b.txt"), "committed since\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/added.txt"), "added since\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "second");
        Files.delete(root.resolve("src/gone.txt"));
        Files.writeString(root.resolve("src/new.txt"), "git does not keep it\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("a.txt"), "changed elsewhere\n", StandardCharsets.UTF_8);

        // From the tag: what it has and differs; not what was added since, which stays.
        GitBrowserActions.Differing fromTag = GitBrowserActions.differing(root, List.of(root.resolve("src")), "v1");
        assertEquals(null, fromTag.problem());
        assertEquals(List.of("src/b.txt Modified", "src/gone.txt Deleted"), fromTag.files().stream()
                .map(file -> file.path() + " " + GitStatusPane.label(file.unstaged())).toList());
        // From the index: what is on disk otherwise than staged.
        assertEquals(List.of("src/gone.txt"), GitBrowserActions.differing(root, List.of(root.resolve("src")), null).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
        // What names no commit has no files, and says why.
        GitBrowserActions.Differing ofNone = GitBrowserActions.differing(root, List.of(root.resolve("src")), "no-such-branch");
        assertTrue(ofNone.files().isEmpty());
        assertEquals("\"no-such-branch\" names no revision or branch.", ofNone.problem());
    }

    @Test
    public void aFileInConflictIsToldAsSuchFromARevisionAndIsNotOfACheckoutFromTheIndex() throws Exception {
        aConflict();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);

        assertEquals(null, GitBrowserActions.differing(root, List.of(root.resolve("src")), "HEAD").problem());
        assertEquals(List.of("src/b.txt null true", "src/c.txt MODIFIED false"),
                GitBrowserActions.differing(root, List.of(root.resolve("src")), "HEAD").files().stream()
                        .map(file -> file.path() + " " + file.unstaged() + " " + file.conflicted()).toList());
        assertEquals(List.of("src/c.txt"), GitBrowserActions.differing(root, List.of(root.resolve("src")), null).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
    }

    @Test
    public void checkoutFilesOfAFolderAsProposedKeepsAConflictAndWhatIsOnlyStaged() throws Exception {
        aConflict();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        // Staged, and on disk as in the last commit: it does not differ, and is not listed.
        Files.writeString(root.resolve("src/d.txt"), "only staged\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "src/d.txt");
        Files.writeString(root.resolve("src/d.txt"), "first\n", StandardCharsets.UTF_8);
        String conflict = Files.readString(root.resolve("src/b.txt"));

        assertEquals(List.of("src/b.txt Conflicted false", "src/c.txt Modified true"), checkOutAsProposed(false));

        assertEquals("first\n", Files.readString(root.resolve("src/c.txt")));
        assertEquals(conflict, Files.readString(root.resolve("src/b.txt")));
        assertTrue(GitClient.status(root).files().stream()
                .anyMatch(file -> file.path().equals("src/b.txt") && file.conflicted()));
        assertEquals("only staged", GitClient.result(root, java.util.Map.of(), "show", ":src/d.txt").output().strip());
    }

    @Test
    public void checkoutFilesWithEveryFileTickedKeepsWhatIsOnlyStaged() throws Exception {
        aFolder();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/d.txt"), "only staged\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "src/d.txt");
        Files.writeString(root.resolve("src/d.txt"), "first\n", StandardCharsets.UTF_8);

        assertEquals(List.of("src/c.txt Modified true"), checkOutAsProposed(true));

        assertEquals("first\n", Files.readString(root.resolve("src/c.txt")));
        assertEquals("only staged", GitClient.result(root, java.util.Map.of(), "show", ":src/d.txt").output().strip());
    }

    /** Three folders with a file each, committed, and each file changed; {@code src/c} is never selected. */
    private void threeFolders() throws Exception {
        for (String folder : List.of("src/a", "src/b", "src/c")) {
            Files.createDirectories(root.resolve(folder));
            Files.writeString(root.resolve(folder).resolve("file.txt"), "first\n", StandardCharsets.UTF_8);
        }
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "folders");
        for (String folder : List.of("src/a", "src/b", "src/c")) {
            Files.writeString(root.resolve(folder).resolve("file.txt"), "changed\n", StandardCharsets.UTF_8);
        }
    }

    private List<java.nio.file.Path> twoOfThem() {
        return List.of(root.resolve("src/a"), root.resolve("src/b"));
    }

    private List<String> changedPaths() throws Exception {
        return GitClient.status(root).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).sorted().toList();
    }

    /** Runs {@code action}, answers its dialog with OK once its files are listed, and gives what it said and listed. */
    private List<String> acceptedAsProposed(Consumer<javafx.scene.control.DialogPane> before, Runnable action) throws Exception {
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            before.accept(pane);
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            Runnable check = () -> {
                if (told.isEmpty() && !files.getItems().isEmpty()) {
                    told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
                    files.getItems().forEach(row -> told.add(row.file().path()));
                    ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
                }
            };
            files.getItems().addListener((javafx.beans.InvalidationListener) items ->
                    javafx.application.Platform.runLater(check));
            javafx.application.Platform.runLater(check);
        });
        JavaFxTestSupport.onFx(action::run);
        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        return told;
    }

    @Test
    public void addOfSeveralFoldersStagesThemAndNotTheFolderThatHoldsThemAll() throws Exception {
        threeFolders();
        GitRepositoryInfo repository = GitRefs.read(root);

        JavaFxTestSupport.onFx(() -> actions.add(repository, twoOfThem()));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("src/a/file.txt", "src/b/file.txt"), GitClient.status(root).files(
                org.netbeans.modules.nbfx.ide.vcs.model.VcsCompareMode.HEAD_VS_INDEX).stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).sorted().toList());
    }

    @Test
    public void commitOfSeveralFoldersIsOfThemAndNotOfTheFolderThatHoldsThemAll() throws Exception {
        threeFolders();
        GitRefsTest.git(root, "add", "src/c/file.txt");
        GitRepositoryInfo repository = GitRefs.read(root);

        assertEquals(List.of("Commits every change in src/a, src/b: 2 files.", "src/a/file.txt", "src/b/file.txt"),
                acceptedAsProposed(pane -> ((javafx.scene.control.TextArea) pane.lookup(".text-area")).setText("two of them"),
                        () -> actions.commit(repository, twoOfThem())));

        GitClient.Result last = GitClient.result(root, java.util.Map.of(), "log", "-1", "--format=%s", "--name-only");
        assertEquals(List.of("two of them", "src/a/file.txt", "src/b/file.txt"),
                last.output().lines().filter(line -> !line.isBlank()).toList());
        assertEquals("staged, and left so", List.of("src/c/file.txt"), changedPaths());
    }

    @Test
    public void revertOfSeveralFoldersIsOfThemAndNotOfTheFolderThatHoldsThemAll() throws Exception {
        threeFolders();
        Files.createDirectories(root.resolve("src/b/new"));
        Files.writeString(root.resolve("src/b/new/file.txt"), "new\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/new.txt"), "new, and beside them\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);

        assertEquals(List.of("Reverts the changes that are not committed in src/a, src/b: 3 files. They are lost.",
                "src/a/file.txt", "src/b/file.txt", "src/b/new/file.txt"),
                acceptedAsProposed(pane -> pane.lookupAll(".check-box").stream()
                        .map(box -> (javafx.scene.control.CheckBox) box)
                        .filter(box -> "Remove also new files and folders".equals(box.getText()))
                        .forEach(box -> box.setSelected(true)),
                        () -> actions.revert(repository, twoOfThem())));

        assertEquals(List.of("src/c/file.txt", "src/new.txt"), changedPaths());
        assertFalse("a new folder goes with its files", Files.exists(root.resolve("src/b/new")));
        assertEquals("changed\n", Files.readString(root.resolve("src/c/file.txt")));
    }

    @Test
    public void checkoutFilesOfSeveralFoldersIsOfThemAndNotOfTheFolderThatHoldsThemAll() throws Exception {
        threeFolders();
        GitRepositoryInfo repository = GitRefs.read(root);

        List<String> told = acceptedAsProposed(pane -> { }, () -> actions.checkoutFiles(repository, twoOfThem()));

        assertEquals(List.of("src/a/file.txt", "src/b/file.txt"), told.subList(1, told.size()));
        assertEquals(List.of("src/c/file.txt"), changedPaths());
    }

    @Test
    public void ignoreOfSeveralFoldersWritesEachOfThemAndUnignoreTakesEachOut() throws Exception {
        for (String folder : List.of("out/a/in", "out/b", "out/c")) {
            Files.createDirectories(root.resolve(folder));
            Files.writeString(root.resolve(folder).resolve("made.txt"), "made\n", StandardCharsets.UTF_8);
        }
        GitRepositoryInfo repository = GitRefs.read(root);
        // One that is in another of them is ignored with that one.
        List<java.nio.file.Path> selected = List.of(root.resolve("out/a/in"), root.resolve("out/a"), root.resolve("out/b"));
        assertEquals(new GitIgnore.State(true, false), GitIgnore.state(root, selected));

        JavaFxTestSupport.onFx(() -> actions.ignore(repository, selected));
        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals("/out/a/\n/out/b/\n", Files.readString(root.resolve(".gitignore")));
        assertEquals(new GitIgnore.State(false, true), GitIgnore.state(root, selected));
        // One that is ignored and one that is not: neither can be done with both.
        assertEquals(new GitIgnore.State(false, false),
                GitIgnore.state(root, List.of(root.resolve("out/a"), root.resolve("out/c"))));

        done = new CountDownLatch(1);
        GitBrowserActions again = new GitBrowserActions(done::countDown, (title, said) -> failures.add(title + ": " + said));
        JavaFxTestSupport.onFx(() -> again.unignore(repository, selected));
        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals("", Files.readString(root.resolve(".gitignore")));
    }

    @Test
    public void severalAreCalledByTheirPathsAndOneByItsName() throws Exception {
        threeFolders();
        Files.createDirectories(root.resolve("test/a"));
        GitBrowserActions.Chosen one = GitBrowserActions.Chosen.of(root, List.of(root.resolve("src/a")));
        assertEquals("a", one.name());
        assertTrue("a folder", one.listed());
        GitBrowserActions.Chosen file = GitBrowserActions.Chosen.of(root, List.of(root.resolve("src/a/file.txt")));
        assertEquals("file.txt", file.name());
        assertFalse(file.listed());
        // Two of one name are told apart.
        assertEquals("src/a, test/a", GitBrowserActions.Chosen.of(root,
                List.of(root.resolve("src/a"), root.resolve("test/a"))).name());
        assertEquals("src/a, src/b, src/c and 1 more", GitBrowserActions.Chosen.of(root, List.of(root.resolve("src/a"),
                root.resolve("src/b"), root.resolve("src/c"), root.resolve("test/a"))).name());
        // A file and the folder it is in: the folder. The tree itself: all of it.
        assertEquals(List.of("src/a"), GitBrowserActions.Chosen.of(root,
                List.of(root.resolve("src/a/file.txt"), root.resolve("src/a"))).named());
        assertTrue(GitBrowserActions.Chosen.of(root, List.of(root.resolve("src/a"), root)).all());
        // One that is elsewhere: nothing is done with the others either.
        java.nio.file.Path elsewhere = temp.newFolder("elsewhere").toPath();
        GitBrowserActions.Chosen outside = GitBrowserActions.Chosen.of(root, List.of(root.resolve("src/a"), elsewhere));
        assertEquals(elsewhere, outside.outside());
        assertTrue(outside.paths().isEmpty());
    }

    /** A folder with three files, committed. */
    private void aFolder() throws Exception {
        Files.createDirectories(root.resolve("src"));
        for (String name : List.of("b.txt", "c.txt", "d.txt")) {
            Files.writeString(root.resolve("src").resolve(name), "first\n", StandardCharsets.UTF_8);
        }
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "a folder");
    }

    /** {@link #aFolder()}, with {@code src/b.txt} in conflict. */
    private void aConflict() throws Exception {
        aFolder();
        String here = GitClient.result(root, java.util.Map.of(), "symbolic-ref", "--short", "HEAD").output().strip();
        GitRefsTest.git(root, "checkout", "--quiet", "-b", "theirs");
        Files.writeString(root.resolve("src/b.txt"), "theirs\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "theirs");
        GitRefsTest.git(root, "checkout", "--quiet", here);
        Files.writeString(root.resolve("src/b.txt"), "ours\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "commit", "--quiet", "-am", "ours");
        assertFalse("no conflict", GitClient.result(root, java.util.Map.of(), "merge", "theirs").exitCode() == 0);
    }

    /** Checkout Files of {@code src} from HEAD, with the files ticked that are so at first: each, and whether it is. */
    private List<String> checkOutAsProposed(boolean every) throws Exception {
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            Runnable check = () -> {
                if (told.isEmpty() && !files.getItems().isEmpty()) {
                    files.getItems().forEach(row -> told.add(row.file().path() + " " + row.status() + " "
                            + row.chosen().get()));
                    assertEquals(every, ((javafx.scene.control.CheckBox) files.getColumns().get(0).getGraphic()).isSelected());
                    ok.fire();
                }
            };
            // The files are read off this thread: answered once they are there, and ticked as they will be.
            files.getItems().addListener((javafx.beans.InvalidationListener) items ->
                    javafx.application.Platform.runLater(check));
            javafx.application.Platform.runLater(check);
        });
        JavaFxTestSupport.onFx(() -> actions.checkoutFiles(repository, List.of(root.resolve("src"))));
        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        return told;
    }

    @Test
    public void checkoutFilesOfAFolderListsWhatDiffersAndTakesBackThoseChosen() throws Exception {
        Files.createDirectories(root.resolve("src"));
        Files.writeString(root.resolve("src/b.txt"), "first\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/c.txt"), "first\n", StandardCharsets.UTF_8);
        GitRefsTest.git(root, "add", "-A");
        GitRefsTest.git(root, "commit", "--quiet", "-m", "a folder");
        Files.writeString(root.resolve("src/b.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            javafx.scene.control.Button ok = (javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK);
            // The files are read off this thread: answered once they are there.
            java.util.concurrent.atomic.AtomicBoolean answered = new java.util.concurrent.atomic.AtomicBoolean();
            Thread read = new Thread(() -> {
                try {
                    while (!answered.get()) {
                        Thread.sleep(50);
                        javafx.application.Platform.runLater(() -> {
                            if (!answered.get() && !files.getItems().isEmpty()) {
                                answered.set(true);
                                files.getItems().forEach(row -> told.add(row.file().path() + " " + row.status() + " "
                                        + row.chosen().get()));
                                files.getItems().get(0).chosen().set(false);
                                told.add("one left out: " + ok.isDisable());
                                ok.fire();
                            }
                        });
                    }
                } catch (InterruptedException ex) {
                    // Not read in time.
                }
            }, "waits for the files");
            read.setDaemon(true);
            read.start();
        });

        JavaFxTestSupport.onFx(() -> actions.checkoutFiles(repository, List.of(root.resolve("src"))));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("src/b.txt Modified true", "src/c.txt Modified true",
                "one left out: false"), told);
        assertEquals("changed\n", Files.readString(root.resolve("src/b.txt")));
        assertEquals("first\n", Files.readString(root.resolve("src/c.txt")));
    }

    /**
     * Answers the next dialog that shows, once: it is waited for on the JavaFX thread, which a
     * dialog that waits for its answer keeps running.
     */
    private static Thread answer(Consumer<javafx.scene.control.DialogPane> with) {
        Thread thread = new Thread(() -> {
            java.util.concurrent.atomic.AtomicBoolean answered = new java.util.concurrent.atomic.AtomicBoolean();
            try {
                while (!answered.get()) {
                    Thread.sleep(50);
                    javafx.application.Platform.runLater(() -> {
                        for (javafx.stage.Window window : List.copyOf(javafx.stage.Window.getWindows())) {
                            if (!answered.get() && window.isShowing() && window.getScene() != null
                                    && window.getScene().getRoot() instanceof javafx.scene.control.DialogPane pane) {
                                answered.set(true);
                                with.accept(pane);
                            }
                        }
                    });
                }
            } catch (InterruptedException ex) {
                // No dialog came.
            }
        }, "answers a dialog");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
