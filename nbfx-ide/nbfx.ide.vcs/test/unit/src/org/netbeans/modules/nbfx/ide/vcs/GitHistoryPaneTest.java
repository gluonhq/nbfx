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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Labeled;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Change;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Commit;
import org.netbeans.modules.nbfx.ide.vcs.GitHistory.Criteria;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.ActionsRow;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.CommitRow;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.Field;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.FileRow;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.MoreRow;
import org.netbeans.modules.nbfx.ide.vcs.HistoryRows.Row;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Verifies the History summary on the headless JavaFX toolkit, over a stand-in for git: what it
 * searches with, what it shows of what is found, and what Show All Files, the filter and Show more
 * do.
 */
public class GitHistoryPaneTest {

    private static final Change APP = new Change(VcsChangeKind.MODIFIED, "src/app/App.java", null);
    private static final Change README = new Change(VcsChangeKind.ADDED, "README.md", null);
    private static final Commit NEWEST = commit("3333333ccc", "Grace Hopper", "Tidy up\n\nNothing else.", APP);
    private static final Commit MIDDLE = commit("2222222bbb", "Ada Lovelace", "Add the guide", APP);
    private static final Commit OLDEST = commit("1111111aaa", "Ada Lovelace", "first", APP);

    /** What the stand-in was asked: the criteria of each search, with what was skipped. */
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private volatile String failure;
    /** What reading more commits, or the other files of one, fails with; {@code null} when it does not. */
    private volatile String moreFailure;
    private volatile String changesFailure;
    /** While set, a search is not answered: it waits to be given up. */
    private volatile boolean held;
    private final AtomicInteger givenUp = new AtomicInteger();
    /** What is found past the commits of the first search. */
    private volatile GitHistory next = new GitHistory(List.of(OLDEST), false);

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void showsWhatTheSearchFindsAndOpensACommitToItsFiles() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, false), new MoreRow()),
                JavaFxTestSupport.onFx(() -> List.copyOf(pane.rows())));
        // The first search is for the paths the pane was made for, with the usual limit.
        assertEquals(List.of(new Criteria("", "", "", "", "", 50, true, List.of("src")) + " skip 0"), asked);

        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(1);
            pane.toggle(MIDDLE);
            assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, true), new FileRow(MIDDLE, APP),
                    new MoreRow()), List.copyOf(pane.rows()));
            // The commit that was selected still is, opened.
            assertEquals(new CommitRow(MIDDLE, true), pane.list().getSelectionModel().getSelectedItem());
            pane.toggle(MIDDLE);
            assertEquals(3, pane.rows().size());
        });
    }

    @Test
    public void showMoreAddsTheNextCommitsOfTheSearch() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(pane::showMore);
        await(() -> pane.rows().size() == 3 && !(pane.rows().get(2) instanceof MoreRow));

        assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, false), new CommitRow(OLDEST, false)),
                JavaFxTestSupport.onFx(() -> List.copyOf(pane.rows())));
        assertTrue(asked.toString(), asked.get(1).endsWith(" skip 2"));
        // Nothing more to ask for: what is asked next is the search that follows.
        JavaFxTestSupport.onFx(() -> {
            pane.showMore();
            pane.search();
        });
        await(() -> pane.rows().size() == 3 && pane.rows().get(2) instanceof MoreRow);
        assertEquals(3, asked.size());
        assertTrue(asked.toString(), asked.get(2).endsWith(" skip 0"));
    }

    @Test
    public void moreCommitsThatCannotBeReadAreSaidSoAndAskedForAgain() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        assertEquals(null, JavaFxTestSupport.onFx(pane::problemText));

        moreFailure = "fatal: unable to read tree";
        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(2);
            pane.showMore();
        });
        await(() -> pane.problemText() != null);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("No more commits could be read: fatal: unable to read tree", pane.problemText());
            // What was found stays, with the row to ask again.
            assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, false), new MoreRow()),
                    List.copyOf(pane.rows()));
        });

        moreFailure = null;
        JavaFxTestSupport.onFx(pane::showMore);
        await(() -> pane.rows().size() == 3 && !(pane.rows().get(2) instanceof MoreRow));
        JavaFxTestSupport.onFx(() -> {
            assertEquals(null, pane.problemText());
            // The row that asked is gone: the first commit it brought is selected in its place.
            assertEquals(new CommitRow(OLDEST, false), pane.list().getSelectionModel().getSelectedItem());
        });
    }

    @Test
    public void showMoreSelectsTheFirstCommitItBringsAlsoWithMoreToAskFor() throws Exception {
        next = new GitHistory(List.of(OLDEST), true);
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(2);
            pane.showMore();
        });
        await(() -> pane.rows().size() == 4);
        JavaFxTestSupport.onFx(() -> {
            // The row that asked is still there, further down: not selected in place of the commit.
            assertEquals(new MoreRow(), pane.rows().get(3));
            assertEquals(new CommitRow(OLDEST, false), pane.list().getSelectionModel().getSelectedItem());
        });

        // Another row was selected meanwhile: left where it is.
        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(0);
            pane.showMore();
        });
        await(() -> pane.rows().size() == 5);
        assertEquals(new CommitRow(NEWEST, false),
                JavaFxTestSupport.onFx(() -> pane.list().getSelectionModel().getSelectedItem()));
    }

    @Test
    public void whatFailedOfMoreCommitsAndOfTheFilesOfACommitAreSaidApart() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        String more = "No more commits could be read: fatal: unable to read tree";
        String newest = "The other files of 3333333 could not be read: fatal: bad object";
        String middle = "The other files of 2222222 could not be read: fatal: bad object";

        moreFailure = "fatal: unable to read tree";
        changesFailure = "fatal: bad object";
        JavaFxTestSupport.onFx(pane::showMore);
        await(() -> more.equals(pane.problemText()));
        JavaFxTestSupport.onFx(() -> {
            pane.showAll().setSelected(true);
            pane.toggle(NEWEST);
            pane.toggle(MIDDLE);
        });
        await(() -> (more + "\n" + newest + "\n" + middle).equals(pane.problemText()));

        // The files of one are read at last: what was said of the other, and of the commits, stays.
        changesFailure = null;
        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            pane.toggle(NEWEST);
        });
        await(() -> (more + "\n" + middle).equals(pane.problemText()));

        // And the commits: what was said of the files of the other stays.
        moreFailure = null;
        JavaFxTestSupport.onFx(pane::showMore);
        await(() -> middle.equals(pane.problemText()));

        // Searched again, nothing of the search before is said.
        JavaFxTestSupport.onFx(pane::search);
        assertEquals(null, JavaFxTestSupport.onFx(pane::problemText));
    }

    @Test
    public void theRootAsAPathIsTheWholeRepository() throws Exception {
        // However it is written.
        for (String written : List.of(".", "", "./", "./.", ".//")) {
            asked.clear();
            GitHistoryPane pane = show(List.of(written));
            await(() -> pane.rows().size() == 3);

            assertEquals(written, List.of(new Criteria("", "", "", "", "", 50, true, List.of()) + " skip 0"), asked);
            assertFalse(written,
                    JavaFxTestSupport.onFx(() -> pane.showAll().isVisible() || pane.showAll().isManaged()));
        }
        // A folder is not it, nor one that only starts as it is written.
        asked.clear();
        GitHistoryPane ofFolder = show(List.of("./src"));
        await(() -> ofFolder.rows().size() == 3);
        assertTrue(JavaFxTestSupport.onFx(() -> ofFolder.showAll().isVisible()));
    }

    @Test
    public void whatIsSaidOfTheFilesOfACommitIsSaidWhileItsRowIsThere() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        String newest = "The other files of 3333333 could not be read: fatal: bad object";

        changesFailure = "fatal: bad object";
        JavaFxTestSupport.onFx(() -> {
            pane.showAll().setSelected(true);
            pane.toggle(NEWEST);
        });
        await(() -> newest.equals(pane.problemText()));

        JavaFxTestSupport.onFx(() -> {
            // Filtered away, and back.
            pane.filterText().setText("ada");
            assertEquals(null, pane.problemText());
            pane.filterText().setText("");
            assertEquals(newest, pane.problemText());
            // Only the files of the search asked for, and all of them again: that asks again.
            pane.showAll().setSelected(false);
            assertEquals(null, pane.problemText());
        });
        int before = asked.size();
        JavaFxTestSupport.onFx(() -> pane.showAll().setSelected(true));
        await(() -> asked.size() == before + 1 && newest.equals(pane.problemText()));
        // Closed: nothing is said of a row that is not there.
        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            assertEquals(null, pane.problemText());
        });
        // Opened again it is asked for again, and what was said of the last time is not said meanwhile.
        changesFailure = null;
        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            assertEquals(null, pane.problemText());
        });
        await(() -> pane.rows().size() == 5);
        assertEquals(null, JavaFxTestSupport.onFx(pane::problemText));
    }

    @Test
    public void theRowThatAsksForMoreIsChosenWithTheKeyboard() throws Exception {
        next = new GitHistory(List.of(OLDEST), true);
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(2);
            // Another key asks for nothing.
            press(pane, KeyCode.RIGHT);
            assertEquals(1, asked.size());
            press(pane, KeyCode.ENTER);
        });
        await(() -> pane.rows().size() == 4);
        assertEquals(2, asked.size());
        JavaFxTestSupport.onFx(() -> {
            // The commit it brought is selected: the row is chosen again, with the other key.
            pane.list().getSelectionModel().select(3);
            press(pane, KeyCode.SPACE);
        });
        await(() -> pane.rows().size() == 5);
        assertEquals(3, asked.size());
        // And on a commit, the same keys open it: not asked of the search.
        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(0);
            press(pane, KeyCode.ENTER);
            assertEquals(new CommitRow(NEWEST, true), pane.rows().get(0));
        });
        assertEquals(3, asked.size());
    }

    private static void press(GitHistoryPane pane, KeyCode code) {
        Event.fireEvent(pane.list(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    @Test
    public void aFileIsToldWithTheCommitItIsOf() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> pane.toggle(NEWEST));
        JavaFxTestSupport.onFx(() -> {
            pane.applyCss();
            pane.layout();
            assertEquals("Modified: src/app/App.java, in commit 3333333 Tidy up", cell(pane, 1).getAccessibleText());
        });

        // One moved says where it was too: the row shows that under the pointer only.
        Change moved = new Change(VcsChangeKind.RENAMED, "src/app/Main.java", "src/old/Start.java");
        Commit mover = commit("5555555eee", "Ada Lovelace", "Move it", moved);
        GitHistoryPane other = show(List.of("src"), new GitHistory(List.of(mover), false));
        await(() -> other.rows().size() == 1);
        JavaFxTestSupport.onFx(() -> other.toggle(mover));
        JavaFxTestSupport.onFx(() -> {
            other.applyCss();
            other.layout();
            assertEquals("Renamed: src/app/Main.java, from src/old/Start.java, in commit 5555555 Move it",
                    cell(other, 1).getAccessibleText());
        });
    }

    @Test
    public void theTextsOfASelectedRowAreThoseThatReadOnIt() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        Color strong = Color.web("#010203");
        Color onAccent = Color.web("#040506");

        JavaFxTestSupport.onFx(() -> {
            // The colours of the theme, as far as the rows look them up.
            pane.setStyle("-nbfx-text-strong: #010203; -nbfx-on-accent: #040506; -nbfx-accent: #2775BF;"
                    + " -nbfx-output-success: #1E9347; -nbfx-text-faint: #8A8A8A; -nbfx-border: #C0C0C0;"
                    + " -nbfx-danger: #C00000;");
            pane.toggle(NEWEST);
            // Something else has the focus: the row is selected on the neutral bar.
            pane.filterText().requestFocus();
        });
        // The commit, its file, and the row to ask for more: each selected in turn.
        for (int index : List.of(0, 1, 3)) {
            JavaFxTestSupport.onFx(() -> {
                pane.list().getSelectionModel().select(index);
                pane.applyCss();
                pane.layout();
                assertFalse(pane.list().isFocused());
                List<Labeled> texts = texts(cell(pane, index));
                assertFalse(texts.isEmpty());
                texts.forEach(text -> assertEquals(text.getStyleClass() + " " + text.getText(), strong,
                        text.getTextFill()));
            });
        }
        JavaFxTestSupport.onFx(() -> pane.list().requestFocus());
        for (int index : List.of(0, 1, 3)) {
            JavaFxTestSupport.onFx(() -> {
                pane.list().getSelectionModel().select(index);
                pane.applyCss();
                pane.layout();
                assertTrue(pane.list().isFocused());
                texts(cell(pane, index)).forEach(text -> assertEquals(text.getStyleClass() + " " + text.getText(),
                        onAccent, text.getTextFill()));
            });
        }
        // And one that is not selected keeps the colour of its change.
        JavaFxTestSupport.onFx(() -> {
            pane.list().getSelectionModel().select(0);
            pane.applyCss();
            pane.layout();
            assertEquals(Color.web("#2775BF"), ((Labeled) cell(pane, 1).lookup(".git-history-kind")).getTextFill());
        });
    }

    /** The texts a row shows: its labels, and the link of the one that asks for more. */
    private static List<Labeled> texts(ListCell<?> cell) {
        List<Labeled> texts = new ArrayList<>();
        cell.lookupAll(".label").forEach(node -> texts.add((Labeled) node));
        cell.lookupAll(".hyperlink").forEach(node -> texts.add((Labeled) node));
        return texts.stream().filter(text -> text.isVisible() && text != cell).toList();
    }

    @Test
    public void aSearchGivenUpForAnotherIsEndedAndWhatTheOtherFindsIsShown() throws Exception {
        held = true;
        GitHistoryPane pane = show(List.of("src"));
        await(() -> asked.size() == 1);
        assertEquals(0, givenUp.get());

        // Searched again while the first is still on its way: that one is told, and gives up.
        JavaFxTestSupport.onFx(() -> pane.option("message").setText("guide"));
        JavaFxTestSupport.onFx(pane::search);
        awaitOff(() -> givenUp.get() == 1);
        assertTrue(JavaFxTestSupport.onFx(() -> pane.rows().isEmpty()));
        // And once more, while the second is on its way too: given up as the first was, before
        // the third is let go on - let go on first, the second could answer and not give up.
        JavaFxTestSupport.onFx(pane::search);
        awaitOff(() -> givenUp.get() == 2);
        assertTrue(JavaFxTestSupport.onFx(() -> pane.rows().isEmpty()));
        held = false;
        await(() -> pane.rows().size() == 3);
        assertEquals(3, asked.size());
        assertEquals(2, givenUp.get());
    }

    @Test
    public void aPaneThatIsClosedGivesUpWhatItReadsAndReadsNothingMore() throws Exception {
        held = true;
        GitHistoryPane pane = show(List.of("src"));
        await(() -> asked.size() == 1);

        JavaFxTestSupport.onFx(pane::dispose);
        awaitOff(() -> givenUp.get() == 1);
        held = false;
        JavaFxTestSupport.onFx(() -> {
            pane.search();
            pane.showMore();
            pane.toggle(NEWEST);
            pane.showAll().setSelected(true);
        });
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(1, asked.size());
        assertTrue(JavaFxTestSupport.onFx(() -> pane.rows().isEmpty()));
        // Nothing is on its way any longer, and it is not said to be.
        assertEquals("", JavaFxTestSupport.onFx(pane::placeholderText));
    }

    @Test
    public void theOtherFilesOfACommitThatCouldNotBeReadAreAskedForAgain() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        changesFailure = "fatal: bad object";
        JavaFxTestSupport.onFx(() -> {
            pane.showAll().setSelected(true);
            pane.toggle(NEWEST);
        });
        await(() -> pane.problemText() != null);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("The other files of 3333333 could not be read: fatal: bad object", pane.problemText());
            // The files the search listed are shown meanwhile.
            assertEquals(List.of(new CommitRow(NEWEST, true), new FileRow(NEWEST, APP), new CommitRow(MIDDLE, false),
                    new MoreRow()), List.copyOf(pane.rows()));
        });

        // Not taken for read: closed and opened again, it is asked for again.
        changesFailure = null;
        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            pane.toggle(NEWEST);
        });
        await(() -> pane.rows().size() == 5);
        assertEquals(null, JavaFxTestSupport.onFx(pane::problemText));
        assertEquals(List.of("changes " + NEWEST.id(), "changes " + NEWEST.id()), asked.subList(1, 3));
    }

    @Test
    public void theArrowOpensACommitWithOneClickOfTheButtonThatOpens() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> {
            pane.applyCss();
            pane.layout();
            Node arrow = pane.list().lookupAll(".git-history-arrow-box").iterator().next();
            click(arrow, MouseButton.SECONDARY, 1);
            click(arrow, MouseButton.MIDDLE, 1);
            assertEquals(new CommitRow(NEWEST, false), pane.rows().get(0));
            // Clicked twice: opened by the first, and left so by the second.
            click(arrow, MouseButton.PRIMARY, 1);
            assertEquals(new CommitRow(NEWEST, true), pane.rows().get(0));
            pane.applyCss();
            pane.layout();
            click(pane.list().lookupAll(".git-history-arrow-box").iterator().next(), MouseButton.PRIMARY, 2);
            assertEquals(new CommitRow(NEWEST, true), pane.rows().get(0));
        });
    }

    private static void click(Node on, MouseButton button, int count) {
        Event.fireEvent(on, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, button, count, false, false, false,
                false, button == MouseButton.PRIMARY, button == MouseButton.MIDDLE, button == MouseButton.SECONDARY,
                true, false, true, new PickResult(on, 0, 0)));
    }

    @Test
    public void aLongMessageIsReadWholeWhenItsCommitIsOpened() throws Exception {
        String line = "A first line that goes on and on, far past what a row of the list has room for, "
                + "and then some more of it so that it cannot fit in nine hundred pixels by any means at all";
        Commit wordy = commit("4444444ddd", "Ada Lovelace", line + "\n\n" + line + " " + line, APP);
        GitHistoryPane pane = show(List.of("src"), new GitHistory(List.of(wordy), false));
        await(() -> pane.rows().size() == 1);

        double closed = JavaFxTestSupport.onFx(() -> {
            pane.applyCss();
            pane.layout();
            ListCell<?> cell = cell(pane, 0);
            // No wider than the list, whatever it holds; its first line is there whole when pointed at.
            assertTrue(cell.getWidth() + " in " + pane.list().getWidth(), cell.getWidth() <= pane.list().getWidth());
            Label summary = (Label) cell.lookup(".git-history-summary");
            assertEquals(line, summary.getTooltip().getText());
            assertTrue(cell.getAccessibleText(), cell.getAccessibleText().endsWith(", collapsed"));
            return cell.getHeight();
        });
        JavaFxTestSupport.onFx(() -> pane.toggle(wordy));
        JavaFxTestSupport.onFx(() -> {
            pane.applyCss();
            pane.layout();
            ListCell<?> cell = cell(pane, 0);
            // Opened, it takes the lines it needs.
            assertTrue(cell.getHeight() + " over " + closed, cell.getHeight() > closed * 2);
            assertTrue(cell.getWidth() <= pane.list().getWidth());
            assertTrue(cell.getAccessibleText(), cell.getAccessibleText().endsWith(", expanded"));
        });
    }

    private static ListCell<?> cell(GitHistoryPane pane, int index) {
        return pane.list().lookupAll(".list-cell").stream().map(cell -> (ListCell<?>) cell)
                .filter(cell -> !cell.isEmpty() && cell.getIndex() == index).findFirst().orElseThrow();
    }

    @Test
    public void searchOptionsAreWhatIsSearchedWith() throws Exception {
        GitHistoryPane pane = show(List.of());
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> {
            pane.option("message").setText("guide");
            pane.option("author").setText("ada");
            pane.option("branch").setText("main");
            pane.option("from").setText("2026-03-01");
            pane.option("to").setText("v1");
            pane.option("limit").setText("many");
            pane.includeMerges().setSelected(false);
            pane.toggle(NEWEST);
            pane.search();
            // What was shown goes while the new search runs.
            assertTrue(pane.rows().isEmpty());
            assertEquals("Searching...", pane.placeholderText());
            // A limit that is no number is the usual one, and says so.
            assertEquals("50", pane.option("limit").getText());
        });
        await(() -> pane.rows().size() == 3);

        assertEquals(new Criteria("main", "guide", "ada", "2026-03-01", "v1", 50, false, List.of()) + " skip 0",
                asked.get(1));
        // A new search starts with every commit closed.
        assertEquals(new CommitRow(NEWEST, false), JavaFxTestSupport.onFx(() -> pane.rows().get(0)));
        // The whole repository has no other files to show: none are offered.
        assertFalse(JavaFxTestSupport.onFx(() -> pane.showAll().isVisible() || pane.showAll().isManaged()));
        // The options are closed until asked for, and say once what From and To take.
        JavaFxTestSupport.onFx(() -> {
            assertFalse(pane.options().isExpanded());
            assertEquals(1, pane.options().getContent().lookupAll(".git-history-hint").size());
        });
    }

    @Test
    public void showAllFilesReadsTheOtherFilesOfAnOpenedCommit() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        assertTrue(JavaFxTestSupport.onFx(() -> pane.showAll().isVisible() && !pane.showAll().isDisabled()));

        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            pane.showAll().setSelected(true);
        });
        await(() -> pane.rows().size() == 5);

        assertEquals(List.of(new CommitRow(NEWEST, true), new FileRow(NEWEST, README), new FileRow(NEWEST, APP),
                new CommitRow(MIDDLE, false), new MoreRow()), JavaFxTestSupport.onFx(() -> List.copyOf(pane.rows())));
        assertEquals("changes " + NEWEST.id(), asked.get(1));

        // Read once: opened again, and another one opened, each asks once.
        JavaFxTestSupport.onFx(() -> {
            pane.toggle(NEWEST);
            pane.toggle(NEWEST);
            pane.toggle(MIDDLE);
        });
        await(() -> pane.rows().size() == 7);
        assertEquals(3, asked.size());

        JavaFxTestSupport.onFx(() -> pane.showAll().setSelected(false));
        assertEquals(5, (int) JavaFxTestSupport.onFx(() -> pane.rows().size()));
    }

    @Test
    public void theFilterLeavesTheCommitsThatHaveItsText() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);

        JavaFxTestSupport.onFx(() -> {
            pane.filterText().setText("grace");
            assertEquals(List.of(new CommitRow(NEWEST, false), new MoreRow()), List.copyOf(pane.rows()));
            pane.filterField().setValue(Field.MESSAGE);
            // None left of those read so far, and there are more to read: the row to ask for
            // them stays, and says why it is alone.
            assertEquals(List.of(new MoreRow()), List.copyOf(pane.rows()));
            assertEquals("None of the 2 commits found so far has that text. Show more...", pane.moreText());
            pane.filterText().setText("");
            assertEquals(3, pane.rows().size());
            assertEquals("Show more...", pane.moreText());
            pane.filterText().setText("grace");
            pane.showMore();
        });
        // None in the rest either, and no more to read: said in place of the rows.
        await(() -> pane.rows().isEmpty());
        assertEquals("No commit among those found has that text", JavaFxTestSupport.onFx(pane::placeholderText));
        JavaFxTestSupport.onFx(() -> pane.filterText().setText(""));
        assertEquals(3, (int) JavaFxTestSupport.onFx(() -> pane.rows().size()));
    }

    @Test
    public void anOpenedCommitOffersItsActionsAsLinksAndInItsMenu() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        List<String> done = new CopyOnWriteArrayList<>();

        JavaFxTestSupport.onFx(() -> {
            // Without actions an opened commit shows its files only.
            pane.toggle(MIDDLE);
            assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, true), new FileRow(MIDDLE, APP),
                    new MoreRow()), List.copyOf(pane.rows()));

            pane.setCommitActions(commit -> List.of(
                    new GitHistoryPane.CommitAction("Checkout " + commit.shortId(),
                            () -> done.add("checkout " + commit.id())),
                    new GitHistoryPane.CommitAction("Tag Commit", () -> done.add("tag " + commit.id()))));
            assertEquals(List.of(new CommitRow(NEWEST, false), new CommitRow(MIDDLE, true), new ActionsRow(MIDDLE),
                    new FileRow(MIDDLE, APP), new MoreRow()), List.copyOf(pane.rows()));
        });
        // Drawn as links that do what they say.
        await(() -> !links(pane).isEmpty());
        JavaFxTestSupport.onFx(() -> {
            List<Hyperlink> links = links(pane);
            assertEquals(List.of("Checkout 2222222", "Tag Commit"), links.stream().map(Hyperlink::getText).toList());
            links.get(1).fire();
            assertEquals(List.of("tag " + MIDDLE.id()), done);

            // And in the menu of the commit, whichever of its rows is selected, when it is asked
            // for with the keyboard.
            pane.list().getSelectionModel().select(3);
            List<MenuItem> items = menuAt(pane, null);
            assertEquals(List.of("Checkout 2222222", "Tag Commit"), items.stream().map(MenuItem::getText).toList());
            items.get(0).fire();
            assertEquals(List.of("tag " + MIDDLE.id(), "checkout " + MIDDLE.id()), done);
        });
    }

    @Test
    public void theMenuIsOfTheCommitPointedAtNotOfTheOneSelected() throws Exception {
        GitHistoryPane pane = show(List.of("src"));
        await(() -> pane.rows().size() == 3);
        JavaFxTestSupport.onFx(() -> {
            pane.setCommitActions(commit -> List.of(new GitHistoryPane.CommitAction("Checkout " + commit.shortId(),
                    () -> { })));
            pane.toggle(MIDDLE);
            // 3333333, 2222222 with its links and its file, and the row that asks for more.
            pane.list().getSelectionModel().select(0);
        });
        JavaFxTestSupport.onFx(() -> {
            pane.applyCss();
            pane.layout();
            // The newest commit is selected; the other one, and each of its rows, is pointed at.
            for (int index : List.of(1, 2, 3)) {
                assertEquals("row " + index, List.of("Checkout 2222222"),
                        menuAt(pane, cell(pane, index)).stream().map(MenuItem::getText).toList());
            }
            // Something inside a row is that row.
            assertEquals(List.of("Checkout 3333333"), menuAt(pane, cell(pane, 0).lookup(".git-history-summary"))
                    .stream().map(MenuItem::getText).toList());
            assertEquals(new CommitRow(NEWEST, false), pane.list().getSelectionModel().getSelectedItem());
            // The row that asks for more is of no commit, and below the rows there is none.
            assertEquals(List.of(), menuAt(pane, cell(pane, 4)));
            assertEquals(List.of(), menuAt(pane, pane.list()));
            ListCell<?> blank = pane.list().lookupAll(".list-cell").stream().map(cell -> (ListCell<?>) cell)
                    .filter(ListCell::isEmpty).findFirst().orElse(null);
            if (blank != null) {
                assertEquals(List.of(), menuAt(pane, blank));
            }
        });
    }

    /** The menu asked for with the mouse over {@code node}; with the keyboard for {@code null}. */
    private static List<MenuItem> menuAt(GitHistoryPane pane, Node node) {
        pane.list().getOnContextMenuRequested().handle(new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                0, 0, 0, 0, node == null, new PickResult(node == null ? pane.list() : node, 0, 0)));
        return List.copyOf(pane.list().getContextMenu().getItems());
    }

    @Test
    public void aSearchThatFailsSaysWhatGitSaid() throws Exception {
        failure = "fatal: bad revision 'nowhere'";
        GitHistoryPane pane = show(List.of("src"));
        await(() -> "fatal: bad revision 'nowhere'".equals(pane.placeholderText()));
        assertTrue(JavaFxTestSupport.onFx(() -> pane.rows().isEmpty()));

        // One that says nothing is said to have failed, not shown as nothing.
        failure = "";
        JavaFxTestSupport.onFx(pane::search);
        await(() -> "The history could not be read".equals(pane.placeholderText()));

        failure = null;
        JavaFxTestSupport.onFx(pane::search);
        await(() -> pane.rows().size() == 3);
    }

    @Test
    public void aCommitIsToldByWhoMadeItAndAChangeByItsLetter() {
        assertTrue(GitHistoryPane.who(NEWEST), GitHistoryPane.who(NEWEST)
                .startsWith("Grace Hopper <grace.hopper@example.invalid>  "));
        assertEquals("A", GitHistoryPane.letter(VcsChangeKind.ADDED));
        assertEquals("M", GitHistoryPane.letter(VcsChangeKind.MODIFIED));
        assertEquals("D", GitHistoryPane.letter(VcsChangeKind.DELETED));
        assertEquals("R", GitHistoryPane.letter(VcsChangeKind.RENAMED));
        assertEquals("C", GitHistoryPane.letter(VcsChangeKind.COPIED));
        assertEquals("T", GitHistoryPane.letter(VcsChangeKind.TYPE_CHANGED));
    }

    /** A pane over a history of three commits, found two at a time. */
    private GitHistoryPane show(List<String> paths) throws InterruptedException {
        return show(paths, new GitHistory(List.of(NEWEST, MIDDLE), true));
    }

    /** A pane whose search finds {@code first}, and {@code OLDEST} past it. */
    private GitHistoryPane show(List<String> paths, GitHistory first) throws InterruptedException {
        GitHistoryPane.Reader reader = new GitHistoryPane.Reader() {
            @Override
            public GitHistory read(Criteria criteria, int skip, BooleanSupplier cancelled) throws IOException {
                asked.add(criteria + " skip " + skip);
                while (held && !cancelled.getAsBoolean()) {
                    try {
                        Thread.sleep(5);
                    } catch (InterruptedException ex) {
                        throw new IllegalStateException(ex);
                    }
                }
                if (cancelled.getAsBoolean()) {
                    givenUp.incrementAndGet();
                    throw new CancellationException();
                }
                String failed = skip == 0 ? failure : moreFailure;
                if (failed != null) {
                    throw new IOException(failed.isEmpty() ? null : failed);
                }
                return skip == 0 ? first : next;
            }

            @Override
            public List<Change> changes(String id, BooleanSupplier cancelled) throws IOException {
                asked.add("changes " + id);
                if (changesFailure != null) {
                    throw new IOException(changesFailure);
                }
                return List.of(README, APP);
            }
        };
        return JavaFxTestSupport.onFx(() -> {
            GitHistoryPane pane = new GitHistoryPane(reader, paths);
            Stage stage = new Stage();
            stage.setScene(new Scene(pane, 900, 600));
            stage.show();
            return pane;
        });
    }

    /** The links of the action rows that are drawn. */
    private static List<Hyperlink> links(GitHistoryPane pane) {
        return pane.list().lookupAll(".git-history-actions .hyperlink").stream().map(Hyperlink.class::cast).toList();
    }

    private static void await(BooleanSupplier reached) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end) {
            if (JavaFxTestSupport.onFx(reached::getAsBoolean)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("not reached");
    }

    /** Waits for what happens off the FX thread. */
    private static void awaitOff(BooleanSupplier reached) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end) {
            if (reached.getAsBoolean()) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("not reached");
    }

    private static Commit commit(String id, String author, String message, Change... changes) {
        String email = author.toLowerCase().replace(' ', '.') + "@example.invalid";
        return new Commit(id, new ArrayList<>(), author, email, Instant.ofEpochSecond(1_770_000_000L), message,
                List.of(changes));
    }
}
