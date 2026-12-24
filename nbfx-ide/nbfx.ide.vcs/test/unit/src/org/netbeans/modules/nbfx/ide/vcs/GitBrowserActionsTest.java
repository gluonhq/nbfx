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
    public void anActionOfTheBrowserAndOneOfTheHistoryHaveTheRepositoryInTurnAlsoWhenItIsReachedByALink()
            throws Exception {
        java.nio.file.Path link = temp.getRoot().toPath().resolve("link");
        try {
            Files.createSymbolicLink(link, root);
        } catch (java.io.IOException | UnsupportedOperationException noLinks) {
            Assume.assumeNoException(noLinks);
        }
        assertEquals(GitTurns.key(root), GitTurns.key(link));
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> order = new java.util.concurrent.CopyOnWriteArrayList<>();
        CountDownLatch began = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        CountDownLatch ran = new CountDownLatch(1);
        JavaFxTestSupport.onFx(() -> actions.run("Git.branch.merge.title", repository, false, () -> {
            order.add("of the browser");
            began.countDown();
            await(goOn);
            order.add("and its end");
            return new GitClient.Result(0, "");
        }));
        assertTrue(began.await(10, TimeUnit.SECONDS));
        GitCommitActions history = new GitCommitActions(link, () -> { }, () -> { },
                (title, said) -> failures.add(title + ": " + said));
        JavaFxTestSupport.onFx(() -> assertTrue(history.run("Git.commit.revert.title", false, () -> {
            order.add("of the History");
            ran.countDown();
            return new GitClient.Result(0, "");
        })));
        assertFalse("not while the other runs", ran.await(400, TimeUnit.MILLISECONDS));
        goOn.countDown();
        assertTrue(ran.await(10, TimeUnit.SECONDS));
        assertEquals(List.of("of the browser", "and its end", "of the History"), order);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test
    public void theActionsOfARepositoryRunAsAskedForAndThoseOfAnotherDoNotWaitNorIsTheDiskAskedOnTheFxThread()
            throws Exception {
        java.nio.file.Path other = temp.newFolder("another").toPath();
        GitRefsTest.git(other, "init", "--quiet");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> order = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<Boolean> askedOnFx = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.function.UnaryOperator<java.nio.file.Path> real = GitTurns.real;
        CountDownLatch began = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        CountDownLatch elsewhere = new CountDownLatch(1);
        CountDownLatch last = new CountDownLatch(1);
        GitTurns.real = path -> {
            askedOnFx.add(javafx.application.Platform.isFxApplicationThread());
            return real.apply(path);
        };
        try {
            GitCommitActions history = new GitCommitActions(root, () -> { }, () -> { },
                    (title, said) -> failures.add(title + ": " + said));
            GitCommitActions ofAnother = new GitCommitActions(other, () -> { }, () -> { },
                    (title, said) -> failures.add(title + ": " + said));
            JavaFxTestSupport.onFx(() -> {
                actions.run("Git.branch.merge.title", repository, false, () -> {
                    order.add("of the browser");
                    began.countDown();
                    await(goOn);
                    return new GitClient.Result(0, "");
                });
                assertTrue(history.run("Git.commit.revert.title", false, () -> {
                    order.add("of the History");
                    return new GitClient.Result(0, "");
                }));
                actions.run("Git.branch.merge.title", repository, false, () -> {
                    order.add("of the browser again");
                    last.countDown();
                    return new GitClient.Result(0, "");
                });
            });
            assertTrue(began.await(10, TimeUnit.SECONDS));
            // Of another repository, while the first has one running and two waiting.
            JavaFxTestSupport.onFx(() -> assertTrue(ofAnother.run("Git.commit.revert.title", false, () -> {
                elsewhere.countDown();
                return new GitClient.Result(0, "");
            })));
            assertTrue("it waited for the other repository", elsewhere.await(10, TimeUnit.SECONDS));
            assertEquals(List.of("of the browser"), order);
            goOn.countDown();
            assertTrue(last.await(10, TimeUnit.SECONDS));
            assertEquals(List.of("of the browser", "of the History", "of the browser again"), order);
            assertEquals(4, askedOnFx.size());
            assertFalse("the disk was asked on the FX thread", askedOnFx.contains(true));
        } finally {
            goOn.countDown();
            GitTurns.real = real;
        }
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test
    public void anActionRunsAndTheHistoryIsFreeAgainWhenTheRealPathCannotBeAsked() throws Exception {
        java.util.function.UnaryOperator<java.nio.file.Path> real = GitTurns.real;
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch second = new CountDownLatch(1);
        GitTurns.real = path -> {
            throw new IllegalStateException("no disk");
        };
        try {
            GitCommitActions history = new GitCommitActions(root, () -> { }, () -> { },
                    (title, said) -> failures.add(title + ": " + said));
            JavaFxTestSupport.onFx(() -> assertTrue(history.run("Git.commit.revert.title", false, () -> {
                first.countDown();
                return new GitClient.Result(0, "");
            })));
            assertTrue("the action was lost", first.await(10, TimeUnit.SECONDS));
            // Its last step, on the FX thread, gives the repository back: not refused after it.
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean taken = false;
            while (!taken && System.nanoTime() < until) {
                taken = JavaFxTestSupport.onFx(() -> history.run("Git.commit.revert.title", false, () -> {
                    second.countDown();
                    return new GitClient.Result(0, "");
                }));
            }
            assertTrue("the repository was not given back", taken);
            assertTrue(second.await(10, TimeUnit.SECONDS));
        } finally {
            GitTurns.real = real;
        }
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
    }

    /** The progress bar of the status bar, as a list of the tasks it was told of: begun, and ended. */
    public static final class Shown implements org.netbeans.api.nbfx.progress.Progress {

        static final List<String> TOLD = new CopyOnWriteArrayList<>();
        /** Whether a task was given something to cancel it with. */
        static volatile boolean cancellable;
        /** While set, a bar that fails to begin a task. */
        static volatile boolean broken;
        /** While set, a bar whose tasks fail to end. */
        static volatile boolean endless;

        @Override
        public Handle start(String message, Runnable onCancel) {
            if (broken) {
                throw new IllegalStateException("no bar");
            }
            cancellable |= onCancel != null;
            TOLD.add("begun: " + message);
            return new Handle() {
                @Override
                public void setMessage(String text) {
                    TOLD.add("said: " + text);
                }

                @Override
                public void setProgress(double fraction) {
                    TOLD.add("progress: " + fraction);
                }

                @Override
                public void finish() {
                    if (endless) {
                        throw new IllegalStateException("no end");
                    }
                    TOLD.add("ended: " + message);
                }
            };
        }
    }

    @Test
    public void anActionIsATaskOfTheProgressBarFromWhenItIsAskedForUntilItEndsHoweverItEnds() throws Exception {
        MockServices.setServices(Status.class, Shown.class);
        Shown.TOLD.clear();
        Shown.cancellable = false;
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch began = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        CountDownLatch last = new CountDownLatch(1);
        try {
            GitCommitActions history = new GitCommitActions(root, () -> { }, () -> { },
                    (title, said) -> failures.add(title + ": " + said));
            JavaFxTestSupport.onFx(() -> {
                actions.run("Git.branch.merge.title", repository, false, () -> {
                    began.countDown();
                    await(goOn);
                    return new GitClient.Result(0, "");
                });
                // One that waits for its turn is seen to already.
                assertTrue(history.run("Git.commit.revert.title", false, () -> {
                    last.countDown();
                    // Ended in an error: its task ends all the same.
                    throw new IllegalStateException("no git");
                }));
            });
            assertTrue(began.await(10, TimeUnit.SECONDS));
            // By its name and its repository, with no end told before it comes and nothing to cancel it with.
            assertEquals(List.of("begun: Merge Revision (repository)", "begun: Revert Commit (repository)"),
                    List.copyOf(Shown.TOLD));
            assertFalse(Shown.cancellable);
            goOn.countDown();
            assertTrue(last.await(10, TimeUnit.SECONDS));
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (Shown.TOLD.size() < 4 && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertEquals(List.of("begun: Merge Revision (repository)", "begun: Revert Commit (repository)",
                    "ended: Merge Revision (repository)", "ended: Revert Commit (repository)"), List.copyOf(Shown.TOLD));

            // What has no name of its own is Git, and a name loses the dots that say it asks first.
            Shown.TOLD.clear();
            CountDownLatch plain = new CountDownLatch(2);
            // The first waits until the second is asked for: both are told of before either ends.
            CountDownLatch both = new CountDownLatch(1);
            GitTurns.post(root, () -> {
                await(both);
                plain.countDown();
            });
            GitTurns.post(root, "Add...", plain::countDown);
            both.countDown();
            assertTrue(plain.await(10, TimeUnit.SECONDS));
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (Shown.TOLD.size() < 4 && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertEquals(List.of("begun: Git (repository)", "begun: Add (repository)", "ended: Git (repository)",
                    "ended: Add (repository)"), List.copyOf(Shown.TOLD));
            // Also where they are written as one letter, as another language may have them.
            Shown.TOLD.clear();
            CountDownLatch oneLetter = new CountDownLatch(1);
            GitTurns.post(root, "Commit\u2026", oneLetter::countDown);
            assertTrue(oneLetter.await(10, TimeUnit.SECONDS));
            // Until it is ended too: what comes next is not told of this one.
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (Shown.TOLD.size() < 2 && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertEquals(List.of("begun: Commit (repository)", "ended: Commit (repository)"), List.copyOf(Shown.TOLD));

            // One that throws, past all that would catch it: its task ends all the same.
            Shown.TOLD.clear();
            GitTurns.post(root, "Add", () -> {
                throw new IllegalStateException("thrown by an action, as the test has it");
            });
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (Shown.TOLD.size() < 2 && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertEquals(List.of("begun: Add (repository)", "ended: Add (repository)"), List.copyOf(Shown.TOLD));

            // A bar that fails: the action runs, and is only not seen to.
            Shown.broken = true;
            Shown.TOLD.clear();
            CountDownLatch unseen = new CountDownLatch(1);
            GitTurns.post(root, "Add", unseen::countDown);
            assertTrue(unseen.await(10, TimeUnit.SECONDS));
            assertEquals(List.of(), List.copyOf(Shown.TOLD));
            Shown.broken = false;

            // A bar that fails to end a task: the repository is free for the next action all the same.
            Shown.endless = true;
            CountDownLatch first = new CountDownLatch(1);
            CountDownLatch next = new CountDownLatch(1);
            GitTurns.post(root, "Add", first::countDown);
            GitTurns.post(root, "Commit", next::countDown);
            assertTrue(first.await(10, TimeUnit.SECONDS));
            assertTrue(next.await(10, TimeUnit.SECONDS));
            Shown.endless = false;

            // And with no bar at all the actions run as they did before there was one.
            MockServices.setServices(Status.class);
            CountDownLatch noBar = new CountDownLatch(2);
            GitTurns.post(root, "Add", noBar::countDown);
            GitTurns.post(root, noBar::countDown);
            assertTrue(noBar.await(10, TimeUnit.SECONDS));
        } finally {
            goOn.countDown();
            Shown.broken = false;
            Shown.endless = false;
            MockServices.setServices(Status.class);
        }
        JavaFxTestSupport.onFx(() -> { });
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
    public void commitOfASelectionWithNoChangesSaysSoAndMakesNoneOfItsOwn() throws Exception {
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch said = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            told.add(((javafx.scene.control.Label) pane.lookup(".git-commit-scope")).getText());
            ((javafx.scene.control.TextArea) pane.lookup(".text-area")).setText("typed");
            told.add("disabled: " + pane.lookupButton(javafx.scene.control.ButtonType.OK).isDisable());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire();
            said.countDown();
        });

        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));

        assertTrue("nothing was said", said.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(List.of("No changes in a.txt. The last commit can still be amended.", "disabled: true"), told);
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
    public void asANewBranchIsLeftAsTheUserHasItOnceTheyTickedItOrNot() throws Exception {
        GitRefsTest.git(root, "branch", "feature");
        for (String branch : List.of("topic", "other", "feature")) {
            GitRefsTest.git(root, "update-ref", "refs/remotes/origin/" + branch, "HEAD");
        }
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            javafx.scene.control.CheckBox asNew = (javafx.scene.control.CheckBox) pane.lookup(".check-box");
            // Of a branch of a remote it is proposed, and no longer of one whose name is taken.
            revision.getEditor().setText("origin/topic");
            told.add("of a remote: " + asNew.isSelected());
            revision.getEditor().setText("origin/feature");
            told.add("its name is taken: " + asNew.isSelected());
            revision.getEditor().setText("origin/topic");
            // Unticked by the user, another branch of a remote does not tick it.
            asNew.fire();
            revision.getEditor().setText("origin/other");
            told.add("unticked, another of a remote: " + asNew.isSelected());
            // And ticked by the user, one whose name is taken does not untick it.
            asNew.fire();
            revision.getEditor().setText("origin/feature");
            told.add("ticked, its name is taken: " + asNew.isSelected());
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.checkoutRevision(repository));
        JavaFxTestSupport.onFx(() -> { });
        answers.interrupt();
        assertEquals(List.of("of a remote: true", "its name is taken: false", "unticked, another of a remote: false",
                "ticked, its name is taken: true"), told);
    }

    @Test
    public void theListOfFilesIsAsHighAsItsRowsUpToThoseThatShowAndNotLowerAgain() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            GitBrowserActions.FileList list = new GitBrowserActions.FileList(4);
            list.view().setFixedCellSize(20);
            assertEquals(5 * 20 + 6, list.view().getPrefHeight(), 0.01);
            java.util.function.IntFunction<List<org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus>> files = count ->
                    java.util.stream.IntStream.range(0, count).mapToObj(
                            i -> new org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus("f" + i, null, null,
                                    org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind.MODIFIED, false)).toList();
            list.set(files.apply(6), file -> "Modified");
            assertEquals("of the six it has", 7 * 20 + 6, list.view().getPrefHeight(), 0.01);
            list.set(files.apply(30), file -> "Modified");
            assertEquals("of the eight that show", 9 * 20 + 6, list.view().getPrefHeight(), 0.01);
            list.set(files.apply(1), file -> "Modified");
            assertEquals("not lower again", 9 * 20 + 6, list.view().getPrefHeight(), 0.01);
        });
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
                    .equals("Brought into " + current + ", the branch that is checked out.\n"
                            + "Merges or rebases as git is configured.")));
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
        GitBrowserActions.Differing fromTag = GitBrowserActions.differing(root, List.of(root.resolve("src")), "v1", () -> false);
        assertEquals(null, fromTag.problem());
        assertEquals(List.of("src/b.txt Modified", "src/gone.txt Deleted"), fromTag.files().stream()
                .map(file -> file.path() + " " + GitStatusPane.label(file.unstaged())).toList());
        // From the index: what is on disk otherwise than staged.
        assertEquals(List.of("src/gone.txt"), GitBrowserActions.differing(root, List.of(root.resolve("src")), null, () -> false).files().stream()
                .map(org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus::path).toList());
        // What names no commit has no files, and says why.
        GitBrowserActions.Differing ofNone = GitBrowserActions.differing(root, List.of(root.resolve("src")), "no-such-branch", () -> false);
        assertTrue(ofNone.files().isEmpty());
        assertEquals("\"no-such-branch\" names no revision or branch.", ofNone.problem());
    }

    @Test
    public void aFileInConflictIsToldAsSuchFromARevisionAndIsNotOfACheckoutFromTheIndex() throws Exception {
        aConflict();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);

        assertEquals(null, GitBrowserActions.differing(root, List.of(root.resolve("src")), "HEAD", () -> false).problem());
        assertEquals(List.of("src/b.txt null true", "src/c.txt MODIFIED false"),
                GitBrowserActions.differing(root, List.of(root.resolve("src")), "HEAD", () -> false).files().stream()
                        .map(file -> file.path() + " " + file.unstaged() + " " + file.conflicted()).toList());
        assertEquals(List.of("src/c.txt"), GitBrowserActions.differing(root, List.of(root.resolve("src")), null, () -> false).files().stream()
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

    @Test
    public void addOfAFileInConflictAsksFirstAsItTellsGitThatItIsResolved() throws Exception {
        aConflict();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        for (javafx.scene.control.ButtonType button : List.of(javafx.scene.control.ButtonType.CANCEL,
                javafx.scene.control.ButtonType.OK)) {
            CountDownLatch answered = new CountDownLatch(1);
            Thread answers = answer(pane -> {
                told.add(pane.getContentText());
                ((javafx.scene.control.Button) pane.lookupButton(button)).fire();
                answered.countDown();
            });
            JavaFxTestSupport.onFx(() -> actions.add(repository, List.of(root.resolve("src"))));
            await(answered);
            answers.interrupt();
            if (button == javafx.scene.control.ButtonType.OK) {
                assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
            } else {
                JavaFxTestSupport.onFx(() -> { });
                assertTrue("nothing was added", GitClient.status(root).hasConflicts());
            }
        }
        assertFalse(GitClient.status(root).hasConflicts());
        assertEquals(List.of("Adding tells git that the conflict in src/b.txt is resolved, with what is on disk now."
                + " Add it all the same?"), told.stream().distinct().toList());
        assertTrue(failures.toString(), failures.isEmpty());
    }

    @Test
    public void commitOfWhatIsSelectedGoesOnToCommitAllWithTheMessageTyped() throws Exception {
        Files.writeString(root.resolve("a.txt"), "changed\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.txt"), "new\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch first = new CountDownLatch(1);
        Thread answers = answer(pane -> {
            ((javafx.scene.control.TextArea) pane.lookup(".text-area")).setText("typed for one");
            javafx.scene.control.ButtonType all = pane.getButtonTypes().stream()
                    .filter(type -> "Commit All...".equals(type.getText())).findFirst().orElseThrow();
            ((javafx.scene.control.Button) pane.lookupButton(all)).fire();
            first.countDown();
        });
        JavaFxTestSupport.onFx(() -> actions.commit(repository, List.of(root.resolve("a.txt"))));
        await(first);
        answers.interrupt();
        List<String> told = new CopyOnWriteArrayList<>();
        answers = answer(pane -> {
            told.add(((javafx.scene.control.TextArea) pane.lookup(".text-area")).getText());
            told.add(String.valueOf(pane.getButtonTypes().size()));
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });
        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals("nothing to go on to from there", List.of("typed for one", "2"), told);
        GitClient.Result last = GitClient.result(root, java.util.Map.of(), "log", "-1", "--format=%s", "--name-only");
        assertEquals(List.of("typed for one", "a.txt", "b.txt"), last.output().lines().filter(line -> !line.isBlank()).toList());
        assertTrue(GitClient.status(root).isClean());
    }

    @Test
    public void checkoutRevisionProposesABranchOfTheNameOfOneOfARemoteAndNotOverANameTyped() throws Exception {
        Path shared = temp.newFolder("shared.git").toPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
        String current = GitClient.branch(root);
        GitRefsTest.git(root, "push", "--quiet", "origin", current + ":" + current);
        GitRefsTest.git(root, "push", "--quiet", "origin", current + ":theirs");
        GitRepositoryInfo repository = GitRefs.read(root);
        List<String> told = new CopyOnWriteArrayList<>();
        Thread answers = answer(pane -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            javafx.scene.control.CheckBox asNew = (javafx.scene.control.CheckBox) pane.lookup(".check-box");
            javafx.scene.control.TextField name = pane.lookupAll(".text-field").stream()
                    .map(field -> (javafx.scene.control.TextField) field)
                    .filter(field -> field != revision.getEditor()).findFirst().orElseThrow();
            Consumer<String> type = text -> {
                revision.getEditor().setText(text);
                told.add(text + ": " + asNew.isSelected() + " " + name.getText());
            };
            type.accept("origin/theirs");
            // There is one of that name here, and that is no branch: none to propose.
            type.accept("origin/" + current);
            name.setText("mine");
            type.accept("origin/theirs");
            name.setText("");
            type.accept("HEAD");
            type.accept("origin/theirs");
            ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
        });

        JavaFxTestSupport.onFx(() -> actions.checkoutRevision(repository));

        assertTrue("the browser was not told to read again", done.await(10, TimeUnit.SECONDS));
        answers.interrupt();
        JavaFxTestSupport.onFx(() -> { });
        assertTrue(failures.toString(), failures.isEmpty());
        assertEquals(List.of("origin/theirs: true theirs", "origin/" + current + ": false ", "origin/theirs: false mine",
                "HEAD: false ", "origin/theirs: true theirs"), told);
        assertEquals("theirs", GitClient.branch(root));
        assertEquals("origin/theirs", GitBrowserActions.current(GitRefs.read(root)).upstream());
    }

    @Test
    public void theBranchTrackedCanBeOneOfTheRepositoryItself() throws Exception {
        String base = GitClient.branch(root);
        String id = GitClient.result(root, java.util.Map.of(), "rev-parse", "HEAD").output().strip();
        GitRefsTest.git(root, "checkout", "--quiet", "-b", "topic", "--track", base);
        // Not the tag of that name either.
        GitRefsTest.git(root, "commit", "--quiet", "--allow-empty", "-m", "on topic");
        GitRefsTest.git(root, "tag", "topic");
        GitRepositoryInfo.Branch topic = GitBrowserActions.current(GitRefs.read(root));
        assertEquals(base, topic.upstream());
        GitClient.Result tracked = GitRevisionDiff.resolve(root, GitBrowserActions.tracked(topic));
        assertEquals(tracked.output(), 0, tracked.exitCode());
        assertEquals(id, tracked.output());

        // And one of a remote, as before.
        Path shared = temp.newFolder("shared.git").toPath();
        GitRefsTest.git(shared, "init", "--quiet", "--bare");
        GitRefsTest.git(root, "remote", "add", "origin", shared.toString());
        GitRefsTest.git(root, "push", "--quiet", "origin", id + ":refs/heads/theirs");
        GitRefsTest.git(root, "branch", "--quiet", "--set-upstream-to=origin/theirs", "topic");
        topic = GitBrowserActions.current(GitRefs.read(root));
        assertEquals("origin/theirs", topic.upstream());
        assertEquals(id, GitRevisionDiff.resolve(root, GitBrowserActions.tracked(topic)).output());
    }

    @Test
    public void theTableOfFilesGoesByTheFontNamesItsBoxesAndKeepsATooltipForEachCell() throws Exception {
        List<org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus> files = List.of(differs("src/a.txt").files().get(0),
                differs("src/b.txt").files().get(0));
        JavaFxTestSupport.onFx(() -> {
            double[] heights = new double[2];
            for (int i = 0; i < 2; i++) {
                GitBrowserActions.FileList list = new GitBrowserActions.FileList(files);
                javafx.scene.layout.StackPane pane = new javafx.scene.layout.StackPane(list.view());
                pane.getStyleClass().add("git-commit");
                pane.getStylesheets().add(GitBrowserActions.class.getResource("vcs.css").toExternalForm());
                pane.setStyle("-fx-font-size: " + (i == 0 ? 13 : 26) + "px;");
                JavaFxTestSupport.themed(new javafx.scene.Scene(pane, 800, 600));
                pane.applyCss();
                pane.layout();
                heights[i] = list.view().getFixedCellSize();
                assertEquals("two rows and the heading", 3 * heights[i] + 6, list.view().getPrefHeight(), 0.01);

                assertEquals("room for a box", heights[i] * 4 / 3, list.view().getColumns().get(0).getWidth(), 1.01);

                assertEquals("Chosen", list.view().getColumns().get(0).getText());
                javafx.scene.control.Label heading = (javafx.scene.control.Label) list.view()
                        .lookup(".column-header.git-file-chosen .label");
                assertEquals("the name is not shown", javafx.scene.control.ContentDisplay.GRAPHIC_ONLY, heading.getContentDisplay());

                // The name and the path of a file: one tooltip for each cell, however often it is filled.
                for (int column : new int[] {1, 3}) {
                    @SuppressWarnings("unchecked")
                    javafx.scene.control.TableColumn<GitBrowserActions.FileList.Row, Object> of =
                            (javafx.scene.control.TableColumn<GitBrowserActions.FileList.Row, Object>) list.view().getColumns().get(column);
                    javafx.scene.control.TableCell<GitBrowserActions.FileList.Row, Object> cell = of.getCellFactory().call(of);
                    cell.updateTableView(list.view());
                    cell.updateTableColumn(of);
                    cell.updateIndex(0);
                    javafx.scene.control.Tooltip tooltip = cell.getTooltip();
                    assertTrue(tooltip.getText(), tooltip.getText().startsWith("src/a.txt"));
                    cell.updateIndex(1);
                    org.junit.Assert.assertSame(tooltip, cell.getTooltip());
                    assertTrue(tooltip.getText(), tooltip.getText().startsWith("src/b.txt"));
                    cell.updateIndex(-1);
                    assertEquals("nothing to tell of an empty one", null, cell.getTooltip());
                }
            }
            assertEquals("as it was with the usual font", 24, heights[0], 0.5);
            assertEquals(2 * heights[0], heights[1], 0.5);
        });
    }

    /** A file that a checkout would change, as {@link GitBrowserActions#differing} tells it. */
    private static GitBrowserActions.Differing differs(String path) {
        return new GitBrowserActions.Differing(List.of(new org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus(path, null,
                null, org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind.MODIFIED, false)), null);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue("never let go", latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    public void whatIsReadForARevisionNoLongerChosenIsGivenUpAndNeitherShownNorCheckedOut() throws Exception {
        aFolder();
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch slowGivenUp = new CountDownLatch(1);
        CountDownLatch slowEnds = new CountDownLatch(1);
        CountDownLatch slowEnded = new CountDownLatch(1);
        CountDownLatch indexEnds = new CountDownLatch(1);
        List<String> read = new CopyOnWriteArrayList<>();
        GitBrowserActions slowly = new GitBrowserActions(done::countDown, (title, said) -> failures.add(title + ": " + said),
                (tree, selection, revision, cancelled) -> {
                    read.add(String.valueOf(revision));
                    if ("slow".equals(revision)) {
                        slowStarted.countDown();
                        while (!cancelled.getAsBoolean()) {
                            Thread.onSpinWait();
                        }
                        slowGivenUp.countDown();
                        // Ends with files all the same, as one that was given up too late to be stopped.
                        await(slowEnds);
                        slowEnded.countDown();
                        return differs("src/of-slow.txt");
                    }
                    if (revision == null) {
                        await(indexEnds);
                        return differs("src/of-index.txt");
                    }
                    return differs("src/of-" + revision + ".txt");
                });
        java.util.concurrent.atomic.AtomicReference<javafx.scene.control.DialogPane> shown =
                new java.util.concurrent.atomic.AtomicReference<>();
        Thread answers = answer(shown::set);
        javafx.application.Platform.runLater(() -> slowly.checkoutFiles(repository, List.of(root.resolve("src"))));
        GitToolBarTest.await("the dialog", () -> shown.get() != null);
        try {
            javafx.scene.control.DialogPane pane = shown.get();
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                    (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
            @SuppressWarnings("unchecked")
            javafx.scene.control.ComboBox<String> revision = (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
            List<javafx.scene.control.RadioButton> from = pane.lookupAll(".radio-button").stream()
                    .map(button -> (javafx.scene.control.RadioButton) button).toList();
            javafx.scene.control.RadioButton fromRevision = from.get(0);
            javafx.scene.control.RadioButton fromIndex = from.get(1);
            javafx.scene.Node ok = pane.lookupButton(javafx.scene.control.ButtonType.OK);
            java.util.function.Supplier<List<String>> listed =
                    () -> files.getItems().stream().map(row -> row.file().path()).toList();
            GitToolBarTest.await("of HEAD", () -> listed.get().equals(List.of("src/of-HEAD.txt")) && !ok.isDisabled());

            // Typed: what is listed is of another revision at once, also before the new one is read.
            JavaFxTestSupport.onFx(() -> {
                revision.getEditor().setText("slow");
                assertTrue("the files listed are of HEAD", ok.isDisabled());
            });
            await(slowStarted);
            assertTrue(JavaFxTestSupport.onFx(() -> ok.isDisabled() && listed.get().isEmpty()));

            // The index, which is read beside it; and what was read for the revision comes first.
            JavaFxTestSupport.onFx(fromIndex::fire);
            await(slowGivenUp);
            slowEnds.countDown();
            await(slowEnded);
            GitToolBarTest.await("the index is read beside it", () -> read.contains("null"));
            JavaFxTestSupport.onFx(() -> { });
            assertTrue("of what is no longer chosen", JavaFxTestSupport.onFx(() -> ok.isDisabled() && listed.get().isEmpty()));
            indexEnds.countDown();
            GitToolBarTest.await("of the index", () -> listed.get().equals(List.of("src/of-index.txt")) && !ok.isDisabled());

            // What cannot be a revision is not asked for.
            JavaFxTestSupport.onFx(() -> {
                revision.getEditor().setText("--force");
                fromRevision.fire();
            });
            assertTrue(JavaFxTestSupport.onFx(() -> ok.isDisabled() && listed.get().isEmpty()));
            assertFalse(read.toString(), read.contains("--force"));

            // And back to a revision, as typed.
            JavaFxTestSupport.onFx(() -> revision.getEditor().setText("v1"));
            GitToolBarTest.await("of v1", () -> listed.get().equals(List.of("src/of-v1.txt")) && !ok.isDisabled());
        } finally {
            slowEnds.countDown();
            indexEnds.countDown();
            JavaFxTestSupport.onFx(() -> ((javafx.scene.control.Button) shown.get()
                    .lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire());
            answers.interrupt();
        }
    }

    @Test
    public void theReadsOfADialogAreGivenUpWhenItIsClosed() throws Exception {
        aFolder();
        GitRepositoryInfo repository = GitRefs.read(root);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch givenUp = new CountDownLatch(1);
        GitBrowserActions slowly = new GitBrowserActions(done::countDown, (title, said) -> failures.add(title + ": " + said),
                (tree, selection, revision, cancelled) -> {
                    started.countDown();
                    while (!cancelled.getAsBoolean()) {
                        Thread.onSpinWait();
                    }
                    givenUp.countDown();
                    throw new java.util.concurrent.CancellationException();
                });
        Thread answers = answer(pane -> new Thread(() -> {
            await(started);
            javafx.application.Platform.runLater(() -> ((javafx.scene.control.Button) pane.lookupButton(
                    javafx.scene.control.ButtonType.CANCEL)).fire());
        }, "closes the dialog").start());

        JavaFxTestSupport.onFx(() -> slowly.checkoutFiles(repository, List.of(root.resolve("src"))));

        answers.interrupt();
        assertTrue("read to its end for nobody", givenUp.await(10, TimeUnit.SECONDS));
        // git is ended too, wherever it is.
        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException.class,
                () -> GitBrowserActions.differing(root, List.of(root.resolve("src")), "HEAD", () -> true));
    }

    @Test
    public void aLongActionKeepsNeitherTheReadsNorTheActionsOfAnotherRepositoryWaitingAndItsOwnWait() throws Exception {
        aFolder();
        Files.writeString(root.resolve("src/c.txt"), "changed\n", StandardCharsets.UTF_8);
        GitRepositoryInfo repository = GitRefs.read(root);
        java.nio.file.Path otherRoot = temp.newFolder("another").toPath();
        GitRefsTest.git(otherRoot, "init", "--quiet");
        GitRepositoryInfo other = GitRefs.read(otherRoot);
        List<String> ran = new CopyOnWriteArrayList<>();
        CountDownLatch longStarted = new CountDownLatch(1);
        CountDownLatch longEnds = new CountDownLatch(1);
        CountDownLatch otherRan = new CountDownLatch(1);
        CountDownLatch all = new CountDownLatch(3);
        GitBrowserActions running = new GitBrowserActions(all::countDown, (title, said) -> failures.add(title + ": " + said));
        JavaFxTestSupport.onFx(() -> {
            running.run("Git.remote.fetch", repository, false, () -> {
                longStarted.countDown();
                await(longEnds);
                ran.add("the long one");
                return new GitClient.Result(0, "");
            });
            running.run("Git.add", repository, false, () -> {
                ran.add("the next one of its repository");
                return new GitClient.Result(0, "");
            });
            running.run("Git.add", other, false, () -> {
                otherRan.countDown();
                return new GitClient.Result(0, "");
            });
        });
        try {
            await(longStarted);
            await(otherRan);
            assertEquals(List.of(), ran);

            // The files of Checkout Files are listed meanwhile; it is then closed, and nothing is asked of git.
            List<String> told = new CopyOnWriteArrayList<>();
            Thread answers = answer(pane -> {
                @SuppressWarnings("unchecked")
                javafx.scene.control.TableView<GitBrowserActions.FileList.Row> files =
                        (javafx.scene.control.TableView<GitBrowserActions.FileList.Row>) pane.lookup(".git-file-list");
                Runnable check = () -> {
                    if (told.isEmpty() && !files.getItems().isEmpty()) {
                        files.getItems().forEach(row -> told.add(row.file().path()));
                        ((javafx.scene.control.Button) pane.lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire();
                    }
                };
                files.getItems().addListener((javafx.beans.InvalidationListener) items ->
                        javafx.application.Platform.runLater(check));
                javafx.application.Platform.runLater(check);
            });
            JavaFxTestSupport.onFx(() -> actions.checkoutFiles(repository, List.of(root.resolve("src"))));
            answers.interrupt();
            assertEquals(List.of("src/c.txt"), told);
            assertEquals("still running", List.of(), ran);
        } finally {
            longEnds.countDown();
        }
        assertTrue(all.await(10, TimeUnit.SECONDS));
        assertEquals(List.of("the long one", "the next one of its repository"), ran);
        assertTrue(failures.toString(), failures.isEmpty());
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
                            if (!answered.get() && !files.getItems().isEmpty() && told.isEmpty()) {
                                // Another revision is typed: the files of the one before are not
                                // listed as its own while it is read.
                                @SuppressWarnings("unchecked")
                                javafx.scene.control.ComboBox<String> revision =
                                        (javafx.scene.control.ComboBox<String>) pane.lookup(".combo-box");
                                pane.lookupAll(".radio-button").stream().map(javafx.scene.control.RadioButton.class::cast)
                                        .filter(button -> !button.isSelected() && button.getText().contains("revision"))
                                        .findFirst().ifPresent(javafx.scene.control.RadioButton::fire);
                                revision.getEditor().setText("HEAD~0");
                                told.add("while another is typed: " + files.getItems().size() + " " + ok.isDisable());
                            } else if (!answered.get() && !files.getItems().isEmpty()) {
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
        assertEquals(List.of("while another is typed: 0 true", "src/b.txt Modified true", "src/c.txt Modified true",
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
