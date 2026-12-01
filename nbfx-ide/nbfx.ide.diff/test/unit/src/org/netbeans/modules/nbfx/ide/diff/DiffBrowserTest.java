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
package org.netbeans.modules.nbfx.ide.diff;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import javafx.stage.Stage;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.control.TreeTableRow;
import javafx.event.Event;
import javafx.scene.input.KeyCode;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.event.Event;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import org.netbeans.junit.MockServices;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verifies what the diff browser makes of a provider on the headless JavaFX toolkit: the files it
 * lists, the diff of the one selected, and what choosing a way to compare and Refresh ask for.
 */
public class DiffBrowserTest {

    /** Without editors: these tests are of what is around the two texts, not of the texts. */
    @Before
    public void noEditors() {
        MockServices.setServices(NoEditors.class);
    }

    /**
     * Lets go of whatever a test still held up. The files are listed and read on one thread, by
     * every test of this class: a test that fails before it lets go of what it held would leave
     * that thread waiting, and the tests after it would fail for that and not for what they test.
     */
    @After
    public void letGoOfWhatWasHeld() {
        for (Files files : List.copyOf(Files.MADE)) {
            files.untilCancelled = false;
            CountDownLatch list = files.listHeld;
            CountDownLatch load = files.loadHeld;
            files.listHeld = null;
            files.loadHeld = null;
            if (list != null) {
                list.countDown();
            }
            if (load != null) {
                load.countDown();
            }
        }
        Files.MADE.clear();
    }

    private static final DiffMode ALL = new DiffMode("all", "Everything", Region::new);
    private static final DiffMode STAGED = new DiffMode("staged", "Staged", Region::new);

    /** Two files in the first mode, the second of them alone in the other; counts what it is asked. */
    private static final class Files implements DiffProvider {

        /** Those made by the test that runs, for {@link #letGoOfWhatWasHeld()}. */
        static final List<Files> MADE = new CopyOnWriteArrayList<>();

        Files() {
            MADE.add(this);
        }

        final List<String> asked = new CopyOnWriteArrayList<>();
        volatile boolean listed = true;
        volatile boolean empty;
        /** Whether listing the files fails. */
        volatile boolean broken;
        volatile String secondText = "a\nx\nc\ny\n";
        /** The modes the user chose, as the provider was told; and whether it was let go of. */
        final List<String> chosen = new CopyOnWriteArrayList<>();
        volatile int disposed;
        /** Whether the provider fails at what it is asked on the FX thread. */
        volatile boolean failing;
        /** Held up while set: the list of the files, and the reading of the texts of one. */
        volatile CountDownLatch listHeld;
        volatile CountDownLatch loadHeld;
        final AtomicInteger loads = new AtomicInteger();
        /** How many times the texts of a file were begun to be read, held up or not. */
        final AtomicInteger reading = new AtomicInteger();
        /** While set, the texts of a file are read until they are no longer wanted. */
        volatile boolean untilCancelled;
        final AtomicInteger givenUp = new AtomicInteger();
        /** Whether the list was still wanted each time it was asked for, as it was told on its way. */
        final List<Boolean> listCancelled = new CopyOnWriteArrayList<>();

        private static void hold(CountDownLatch latch) {
            try {
                if (latch != null && !latch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("never let go");
                }
            } catch (InterruptedException ex) {
                throw new IllegalStateException(ex);
            }
        }

        private DiffEntry held(DiffEntry entry) {
            return new DiffEntry(entry.name(), entry.location(), entry.status(), entry.kind(), entry.icon(), cancelled -> {
                reading.incrementAndGet();
                hold(loadHeld);
                if (untilCancelled) {
                    // As a read that takes long does: asks whether it is still wanted, and gives up.
                    for (int i = 0; i < 1000 && !cancelled.getAsBoolean(); i++) {
                        try {
                            Thread.sleep(10);
                        } catch (InterruptedException ex) {
                            throw new IllegalStateException(ex);
                        }
                    }
                    if (cancelled.getAsBoolean()) {
                        givenUp.incrementAndGet();
                        throw new CancellationException();
                    }
                }
                try {
                    return entry.loader().load(cancelled);
                } finally {
                    loads.incrementAndGet();
                }
            });
        }

        @Override
        public void modeChosen(DiffMode mode) {
            chosen.add(mode.id());
        }

        @Override
        public void dispose() {
            disposed++;
        }

        @Override
        public List<DiffMode> modes() {
            if (failing) {
                throw new IllegalStateException("no modes");
            }
            return List.of(ALL, STAGED);
        }

        @Override
        public boolean listed() {
            return listed;
        }

        @Override
        public SavedDocument savedState(DiffMode mode) {
            if (failing) {
                throw new IllegalStateException("no state");
            }
            return new SavedDocument("test-diff", mode.id());
        }

        @Override
        public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
            asked.add(mode.id());
            hold(listHeld);
            listCancelled.add(cancelled.getAsBoolean());
            if (broken) {
                throw new IllegalStateException("cannot list");
            }
            List<DiffEntry> entries = new ArrayList<>();
            if (empty) {
                return entries;
            }
            if (mode.equals(ALL)) {
                entries.add(held(entry("A.txt", "src/A.txt", "Modified", DiffEntry.Kind.MODIFIED, "a\nb\n", "a\nB\n")));
            }
            entries.add(held(entry("B.txt", "src/B.txt", "Added", DiffEntry.Kind.ADDED, "a\nb\nc\nd\n", secondText)));
            return entries;
        }
    }

    @Test
    public void opensAtTheFileAskedForAndSavesTheOneShown() throws Exception {
        Files files = new Files();
        List<String> saved = new CopyOnWriteArrayList<>();
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return files.modes();
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                return files.entries(mode, cancelled);
            }

            @Override
            public SavedDocument savedState(DiffMode mode, String selected) {
                saved.add(selected == null ? "none" : selected);
                return new SavedDocument("test-diff", mode.id());
            }
        };
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL, "src/B.txt"));
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertEquals("B.txt", browser.selected().name());
            assertEquals("2 differences", browser.summary());
            browser.savedState();
            assertEquals(List.of("src/B.txt"), saved);
            browser.dispose();
        });

        // One it does not have: its first, as without.
        DiffBrowser other = JavaFxTestSupport.onFx(() -> new DiffBrowser(files, ALL, "src/Gone.txt"));
        await(other);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("A.txt", other.selected().name());
            other.dispose();
        });
    }

    @Test
    public void theTabChosenIsToldAndKeptForTheDiffsToCome() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        int[] told = new int[1];
        JavaFxTestSupport.onFx(() -> browser.setTextual(true));
        await(browser);
        // Once the diff is there and laid out: only what the tab chosen tells is counted.
        JavaFxTestSupport.onFx(() -> { });
        int[] laidOut = new int[1];
        JavaFxTestSupport.onFx(() -> {
            browser.setOnTabChanged(() -> told[0]++);
            browser.setOnLayoutChanged(() -> laidOut[0]++);
        });

        JavaFxTestSupport.onFx(() -> {
            told[0] = 0;
            laidOut[0] = 0;
            assertTrue(browser.isTextual());
            assertTrue(browser.pane().isTextual());
            browser.pane().graphicalTab().fire();
            assertFalse(browser.isTextual());
            // Told at once, and by itself: not with the layout, which is told later.
            assertEquals(1, told[0]);
        });
        JavaFxTestSupport.onFx(() -> {
            assertEquals(1, told[0]);
            assertEquals(0, laidOut[0]);
            // The layout, in turn, tells nothing of the tab.
            browser.treeToggle().fire();
        });
        JavaFxTestSupport.onFx(() -> {
            assertEquals(1, told[0]);
            assertEquals(1, laidOut[0]);
            // Changed and closed at once: what is told later is not of a diff that is gone.
            browser.listToggle().fire();
            browser.dispose();
        });
        JavaFxTestSupport.onFx(() -> assertEquals(1, laidOut[0]));
    }

    /** Says where the diff is at with how it compares, as a provider restored with the session does. */
    private static final class Located implements DiffProvider {
        final Files files = new Files();

        @Override
        public List<DiffMode> modes() {
            return files.modes();
        }

        @Override
        public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
            return files.entries(mode, cancelled);
        }

        @Override
        public SavedDocument savedState(DiffMode mode, String location) {
            return new SavedDocument("test-diff", mode.id() + "@" + location);
        }
    }

    @Test
    public void aDiffOpenedAtAFileIsKnownByItBeforeItsFilesAreListed() throws Exception {
        Located provider = new Located();
        provider.files.listHeld = new CountDownLatch(1);
        SavedDocument saved = new SavedDocument("test-diff", "all@src/B.txt");
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL, "src/B.txt"));
        try {
            // Not listed yet, and no file is selected: it is what it was saved as all the same,
            // which is how the session finds its tab.
            JavaFxTestSupport.onFx(() -> {
                assertNull(browser.selected());
                assertEquals(saved, browser.savedState());
            });
        } finally {
            provider.files.listHeld.countDown();
        }
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("B.txt", browser.selected().name());
            assertEquals(saved, browser.savedState());
            // Another file chosen: that one, from then on.
            browser.select(0);
            assertEquals(new SavedDocument("test-diff", "all@src/A.txt"), browser.savedState());
        });
        await(browser);
        JavaFxTestSupport.onFx(browser::dispose);
    }

    @Test
    public void aDiffOpenedAtAFileThatIsGoneStaysWhatItWasSavedAsUntilTheUserChooses() throws Exception {
        Located provider = new Located();
        SavedDocument saved = new SavedDocument("test-diff", "all@src/Gone.txt");
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL, "src/Gone.txt"));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            // The first file is shown in its place; the tab is still the one that was saved.
            assertEquals("A.txt", browser.selected().name());
            assertEquals(saved, browser.savedState());
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("A.txt", browser.selected().name());
            assertEquals(saved, browser.savedState());
            browser.select(1);
            assertEquals(new SavedDocument("test-diff", "all@src/B.txt"), browser.savedState());
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            // Or another way to compare: of that way, at the file shown in it.
            browser.modeToggles().get(1).fire();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(new SavedDocument("test-diff", "staged@src/B.txt"), browser.savedState());
            browser.dispose();
        });
    }

    @Test
    public void theFileShownIsShownAgainAfterAnAnswerThatHadNone() throws Exception {
        Located provider = new Located();
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            provider.files.empty = true;
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            // None listed, none selected: the diff is still at the file it was at.
            assertNull(browser.selected());
            assertEquals(new SavedDocument("test-diff", "all@src/B.txt"), browser.savedState());
            provider.files.empty = false;
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("B.txt", browser.selected().name());
            browser.dispose();
        });
    }

    @Test
    public void theFileShownIsShownAgainAfterTheFilesCouldNotBeListed() throws Exception {
        Located provider = new Located();
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL));
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            provider.files.broken = true;
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            // The provider failed: nothing listed, and the diff is still at the file it was at.
            assertNull(browser.selected());
            assertNull(browser.pane());
            assertTrue(browser.entries().isEmpty());
            assertEquals(new SavedDocument("test-diff", "all@src/B.txt"), browser.savedState());
            provider.files.broken = false;
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("B.txt", browser.selected().name());
            assertNotNull(browser.pane());
            browser.dispose();
        });
    }

    @Test
    public void theFileShownInPlaceOfOneThatIsGoneIsChosenWhenItIsClicked() throws Exception {
        Located provider = new Located();
        Stage[] stage = new Stage[1];
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> {
            DiffBrowser made = new DiffBrowser(provider, ALL, "src/Gone.txt");
            stage[0] = new Stage();
            stage[0].setScene(new Scene(made, 600, 400));
            stage[0].show();
            return made;
        });
        try {
            await(browser);
            JavaFxTestSupport.onFx(() -> {
                browser.applyCss();
                browser.layout();
                assertEquals("A.txt", browser.selected().name());
                assertEquals(new SavedDocument("test-diff", "all@src/Gone.txt"), browser.savedState());
                int asked = provider.files.loads.get();
                // Clicked beside the rows: nothing is chosen by that.
                click(browser.table(), browser.table());
                assertEquals(new SavedDocument("test-diff", "all@src/Gone.txt"), browser.savedState());
                // The row selected already: no other is selected, and it is the user's choice.
                Node row = browser.table().lookupAll(".tree-table-row-cell").stream()
                        .filter(cell -> cell instanceof TreeTableRow<?> shown && shown.getTreeItem() != null
                                && shown.getTreeItem() == browser.table().getSelectionModel().getSelectedItem())
                        .findFirst().orElseThrow();
                click(browser.table(), row);
                assertEquals(new SavedDocument("test-diff", "all@src/A.txt"), browser.savedState());
                // Shown already: not read again for it.
                assertFalse(browser.isBusy());
                assertEquals(asked, provider.files.loads.get());
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                browser.dispose();
                stage[0].hide();
            });
        }
    }

    /** A click of the mouse in {@code table}, on {@code on}. */
    private static void click(Node table, Node on) {
        Event.fireEvent(on, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false, false,
                false, false, true, false, false, true, false, true, new PickResult(on, 0, 0)));
    }

    @Test
    public void aWayToCompareChosenBeforeTheFilesAreListedKeepsTheFileAskedFor() throws Exception {
        Located provider = new Located();
        provider.files.listHeld = new CountDownLatch(1);
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL, "src/B.txt"));
        try {
            JavaFxTestSupport.onFx(() -> {
                browser.modeToggles().get(1).fire();
                // Of the way chosen, and still at the file it was opened at.
                assertEquals(new SavedDocument("test-diff", "staged@src/B.txt"), browser.savedState());
            });
        } finally {
            provider.files.listHeld.countDown();
        }
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("B.txt", browser.selected().name());
            assertEquals(new SavedDocument("test-diff", "staged@src/B.txt"), browser.savedState());
            browser.dispose();
        });
    }

    @Test
    public void nothingIsAskedOfTheProviderOfADiffThatIsClosed() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);
        int asked = files.asked.size();
        int loads = files.loads.get();
        JavaFxTestSupport.onFx(() -> {
            browser.dispose();
            assertEquals(1, files.disposed);
            // By who still holds it: asked again, another file, another way to compare, its state.
            browser.refresh();
            browser.select(1);
            browser.modeToggles().get(1).fire();
            assertNull(browser.savedState());
            assertFalse(browser.isBusy());
        });
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(asked, files.asked.size());
        assertEquals(loads, files.loads.get());
        assertTrue(files.chosen.isEmpty());
        assertEquals(1, files.disposed);
    }

    @Test
    public void theFileAskedForIsShownByTheFirstAnswerThatHasFiles() throws Exception {
        Located provider = new Located();
        provider.files.empty = true;
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, ALL, "src/B.txt"));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertNull(browser.selected());
            assertEquals(new SavedDocument("test-diff", "all@src/B.txt"), browser.savedState());
            provider.files.empty = false;
            browser.refresh();
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            // Not the first file: the one it was opened at, though the first answer had none.
            assertEquals("B.txt", browser.selected().name());
            browser.dispose();
        });
    }

    @Test
    public void listsTheFilesAndShowsTheDiffOfTheFirst() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, null);
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertEquals(ALL, browser.mode());
            assertTrue(browser.modeToggles().get(0).isSelected());
            assertEquals(List.of("src/A.txt", "src/B.txt"), browser.entries().stream().map(DiffEntry::location).toList());
            assertEquals("A.txt", browser.selected().name());
            assertEquals("1 difference", browser.summary());
        });
    }

    @Test
    public void filesAreListedOneAfterTheOtherOrUnderTheirFolders() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, null);
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.listToggle().isSelected());
            assertEquals(List.of("A.txt", "B.txt"), browser.rows());
            // The "+" button of the header, to choose the columns from.
            assertTrue(browser.table().isTableMenuButtonVisible());

            browser.treeToggle().fire();

            assertEquals(List.of("src", "A.txt", "B.txt"), browser.rows());
            // The file selected stays so, and its diff is not read again.
            assertEquals("B.txt", browser.selected().name());
            assertFalse(browser.isBusy());
            assertEquals("2 differences", browser.summary());
        });
        assertEquals(List.of("all"), files.asked);
    }

    @Test
    public void aRefreshKeepsTheSelectedFileInViewAndTheLayoutIsToldAndRestored() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, null);
        await(browser);
        int[] changes = new int[1];

        JavaFxTestSupport.onFx(() -> {
            browser.setOnLayoutChanged(() -> changes[0]++);
            browser.setTree(true);
            assertTrue(browser.isTree());
            browser.table().getTreeItem(0).setExpanded(false);
            assertEquals(List.of("src"), browser.rows());
            browser.refreshButton().fire();
        });
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            // The selected file is shown again, so its folder opens; with none it stays collapsed.
            assertEquals(List.of("src", "A.txt", "B.txt"), browser.rows());
            assertTrue(changes[0] > 0);

            List<DiffBrowser.ColumnState> saved = DiffSettings.parse("path=300.0:true,file=200.0:true,status=90.0:false");
            browser.restoreColumns(saved);
            assertEquals(List.of("path", "file", "status"),
                    browser.columns().stream().map(DiffBrowser.ColumnState::id).toList());
            assertFalse(browser.columns().get(2).visible());
            assertEquals(saved.stream().map(DiffBrowser.ColumnState::id).toList(),
                    DiffSettings.parse(DiffSettings.format(browser.columns())).stream()
                            .map(DiffBrowser.ColumnState::id).toList());
            assertTrue(DiffSettings.parse("file=wide:true").isEmpty());

            browser.setTableShare(0.4);
            assertEquals(0.4, browser.tableShare(), 0.001);
            // Not a share of the height: left as it is.
            browser.setTableShare(-1);
            assertEquals(0.4, browser.tableShare(), 0.001);
        });
    }

    @Test
    public void theDocumentIsSavedAsTheProviderSaysInTheModeChosen() throws Exception {
        DiffBrowser browser = browser(new Files(), null);
        await(browser);
        DiffDocument document = new DiffDocument("key", "src [ Diff ]", browser);

        assertEquals(new SavedDocument("test-diff", "all"), JavaFxTestSupport.onFx(document::getSavedState));
        JavaFxTestSupport.onFx(() -> browser.modeToggles().get(1).fire());
        await(browser);
        assertEquals(new SavedDocument("test-diff", "staged"), JavaFxTestSupport.onFx(document::getSavedState));
    }

    @Test
    public void theNextFileIsShownOnTheTabTheLastOneWasOn() throws Exception {
        DiffBrowser browser = browser(new Files(), null);
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.pane().setTextual(true));

        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.pane().isTextual());
            assertTrue(browser.pane().unified().startsWith("--- HEAD\n+++ Working Tree\n@@ "));
        });
    }

    @Test
    public void selectingAFileShowsItsDiff() throws Exception {
        DiffBrowser browser = browser(new Files(), null);
        await(browser);

        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertEquals("2 differences", browser.summary());
            assertEquals(2, browser.pane().differences().size());
        });
    }

    @Test
    public void choosingAModeAsksAgainAndKeepsTheFileSelected() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, null);
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);

        JavaFxTestSupport.onFx(() -> browser.modeToggles().get(1).fire());
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertEquals(STAGED, browser.mode());
            assertEquals(List.of("src/B.txt"), browser.entries().stream().map(DiffEntry::location).toList());
            assertEquals("B.txt", browser.selected().name());
            assertEquals("2 differences", browser.summary());
            // A click on the chosen mode leaves it chosen, and asks nothing.
            browser.modeToggles().get(1).fire();
            assertTrue(browser.modeToggles().get(1).isSelected());
        });
        assertEquals(List.of("all", "staged"), files.asked);
    }

    @Test
    public void aDiffAskedForAgainComparesInTheWayAskedForAndOnlyTheUsersChoiceIsKept() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);

        // Asked for again in another way, by a provider made anew: its mode is told by its id.
        JavaFxTestSupport.onFx(() -> browser.show(new DiffMode("staged", "Staged", Region::new)));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(STAGED, browser.mode());
            assertTrue(browser.modeToggles().get(1).isSelected());
            assertEquals(1, browser.entries().size());
        });
        // Not the user's choice: nothing for the provider to keep.
        assertEquals(List.of(), files.chosen);

        // In the same way, or in none, or one it does not have: compared again as it is.
        JavaFxTestSupport.onFx(() -> browser.show(STAGED));
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.show(null));
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.show(new DiffMode("other", "Other", Region::new)));
        await(browser);
        assertEquals(STAGED, JavaFxTestSupport.onFx(browser::mode));
        assertEquals(List.of("all", "staged", "staged", "staged", "staged"), files.asked);
        assertEquals(List.of(), files.chosen);

        // The toggle, which is the user's: told to the provider.
        JavaFxTestSupport.onFx(() -> browser.modeToggles().get(0).fire());
        await(browser);
        assertEquals(List.of("all"), files.chosen);
    }

    @Test
    public void theSameFileComparedAgainKeepsItsDiffAndAnotherOneGivesWayAtOnce() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);
        DiffPane shown = JavaFxTestSupport.onFx(browser::pane);
        assertEquals("2 differences", JavaFxTestSupport.onFx(browser::summary));

        // Refresh with the file changed: the diff that is there takes the new texts.
        files.secondText = "a\nb\nc\nD\n";
        JavaFxTestSupport.onFx(() -> {
            browser.refreshButton().fire();
            assertSame(shown, browser.pane());
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertSame(shown, browser.pane());
            assertEquals("1 difference", browser.summary());
        });

        // Another file chosen: the diff shown gives way at once, to the word that one is coming.
        JavaFxTestSupport.onFx(() -> {
            browser.select(0);
            assertNull(browser.pane());
            assertEquals("Comparing...", browser.placeholderText());
        });
        await(browser);
        assertEquals("1 difference", JavaFxTestSupport.onFx(browser::summary));
    }

    @Test
    public void aClosedDiffLetsGoOfItsProviderAndAsksItNothingMore() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);
        int asked = files.asked.size();

        JavaFxTestSupport.onFx(() -> {
            // Asked for, and closed before it is answered.
            browser.refresh();
            browser.dispose();
        });
        // Let go of once what was asked for is back, whether or not it reached the provider.
        for (int i = 0; i < 200 && files.disposed == 0; i++) {
            Thread.sleep(25);
        }
        assertEquals(1, files.disposed);
        // The list may have been begun on its thread just before the diff was closed: once at most.
        int afterClosing = files.asked.size();
        assertTrue("asked " + (afterClosing - asked) + " times", afterClosing - asked <= 1);

        // Closed: whoever still holds it asks the provider nothing more.
        JavaFxTestSupport.onFx(browser::refresh);
        Thread.sleep(300);

        assertEquals(afterClosing, files.asked.size());
        assertEquals(1, files.disposed);
        assertNull(JavaFxTestSupport.onFx(browser::pane));
    }

    @Test
    public void aProviderThatFailsOnTheFxThreadIsTakenAsOneWithNothingToTell() throws Exception {
        Files files = new Files();
        files.failing = true;

        // No modes, so none to choose; its files are listed all the same.
        DiffBrowser browser = browser(files, null);

        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.modeToggles().isEmpty());
            assertNull(browser.mode());
            // Asked as the session is kept: not restored, and nothing thrown.
            assertNull(browser.savedState());
        });
    }

    @Test
    public void theBarIsReachedWithTheKeyboard() throws Exception {
        DiffBrowser browser = browser(new Files(), ALL);
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            browser.modeToggles().forEach(toggle -> assertTrue(toggle.isFocusTraversable()));
            assertTrue(browser.refreshButton().isFocusTraversable());
            assertTrue(browser.previousButton().isFocusTraversable());
        });
    }

    @Test
    public void opensInTheModeAskedFor() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, STAGED);
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertEquals(STAGED, browser.mode());
            assertTrue(browser.modeToggles().get(1).isSelected());
            assertEquals(1, browser.entries().size());
        });
    }

    @Test
    public void refreshReadsTheTextsAgain() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, STAGED);
        await(browser);

        files.secondText = "a\nb\nc\nd\n";
        JavaFxTestSupport.onFx(() -> browser.refreshButton().fire());
        await(browser);

        JavaFxTestSupport.onFx(() -> assertEquals("No differences", browser.summary()));
        assertEquals(List.of("staged", "staged"), files.asked);
    }

    @Test
    public void nothingToCompareSaysSo() throws Exception {
        Files files = new Files();
        files.empty = true;
        DiffBrowser browser = browser(files, null);
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.entries().isEmpty());
            assertNull(browser.pane());
            assertEquals("", browser.summary());
            // No table for no file: one line says there is nothing, in place of both.
            assertTrue(browser.getCenter() instanceof Label);
            assertEquals("No changes", ((Label) browser.getCenter()).getText());
            assertFalse(browser.previousButton().isVisible() && !browser.previousButton().isDisable());
        });

        // A file to list again: the table is back.
        files.empty = false;
        JavaFxTestSupport.onFx(browser::refresh);
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertFalse(browser.getCenter() instanceof Label);
            assertEquals(2, browser.entries().size());
        });
    }

    @Test
    public void aProviderOfOneFileHasNoTable() throws Exception {
        Files files = new Files();
        files.listed = false;
        DiffBrowser browser = browser(files, STAGED);
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            assertTrue(browser.lookupAll(".diff-files").isEmpty());
            assertEquals("2 differences", browser.summary());
            browser.dispose();
            assertNull(browser.pane());
        });
    }

    @Test
    public void aProviderStillAskedWhenItsDiffIsClosedIsReleasedOnceItHasAnswered() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);
        files.listHeld = new CountDownLatch(1);
        CountDownLatch held = files.listHeld;
        JavaFxTestSupport.onFx(browser::refresh);
        for (int i = 0; i < 200 && files.asked.size() < 2; i++) {
            Thread.sleep(10);
        }
        assertEquals(2, files.asked.size());

        // Closed while the provider lists, on another thread: not released under it.
        JavaFxTestSupport.onFx(browser::dispose);
        assertEquals(0, files.disposed);
        held.countDown();
        files.listHeld = null;
        for (int i = 0; i < 200 && files.disposed == 0; i++) {
            Thread.sleep(10);
        }
        assertEquals(1, files.disposed);
        // And once only, however it is closed again.
        JavaFxTestSupport.onFx(browser::dispose);
        assertEquals(1, files.disposed);
    }

    private static DiffBrowser browser(DiffProvider provider, DiffMode mode) throws Exception {
        return JavaFxTestSupport.onFx(() -> new DiffBrowser(provider, mode));
    }

    /** Until the provider has answered, the texts are read and they are compared. */
    private static void await(DiffBrowser browser) throws Exception {
        for (int i = 0; i < 100; i++) {
            boolean settled = JavaFxTestSupport.onFx(() -> !browser.isBusy()
                    && !"Comparing...".equals(browser.summary()));
            if (settled) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("the diff was not shown");
    }

    private static DiffEntry entry(String name, String location, String status, DiffEntry.Kind kind,
            String left, String right) {
        return new DiffEntry(name, location, status, kind, null,
                cancelled -> new DiffPair(DiffSource.of("HEAD", name, left), DiffSource.of("Working Tree", name, right)));
    }

    @Test
    public void textsReadForTheListBeforeAreNotShownOnceTheFilesAreAskedForAgain() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);

        // The texts of the second file are being read, in the first mode...
        CountDownLatch loadHeld = new CountDownLatch(1);
        CountDownLatch listHeld = new CountDownLatch(1);
        files.loadHeld = loadHeld;
        int loads = files.loads.get();
        int reading = files.reading.get();
        try {
            JavaFxTestSupport.onFx(() -> browser.select(1));
            // Being read, not only asked for: one that is given up before it is begun is not read
            // at all, and there would be no texts to arrive.
            for (int i = 0; i < 1000 && files.reading.get() == reading; i++) {
                Thread.sleep(10);
            }
            assertEquals(reading + 1, files.reading.get());
            // ...when the other mode is chosen, whose list takes its time.
            files.listHeld = listHeld;
            JavaFxTestSupport.onFx(() -> browser.modeToggles().get(1).fire());

            // The texts arrive first: they are of the mode before, and are not shown under the new one.
            loadHeld.countDown();
            for (int i = 0; i < 1000 && files.loads.get() == loads; i++) {
                Thread.sleep(10);
            }
            assertEquals(loads + 1, files.loads.get());
            JavaFxTestSupport.onFx(() -> { });
            JavaFxTestSupport.onFx(() -> {
                assertNull(browser.pane());
                assertEquals("Comparing...", browser.placeholderText());
                assertTrue(browser.isBusy());
            });
        } finally {
            // Whatever was found: the one thread that reads is not left waiting for the tests that follow.
            files.loadHeld = null;
            files.listHeld = null;
            loadHeld.countDown();
            listHeld.countDown();
        }
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals(STAGED, browser.mode());
            assertEquals("2 differences", browser.summary());
        });
    }

    @Test
    public void whileTheFilesAreAskedForAgainTheDiffShownSaysSoAndIsNotSteppedThrough() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("2 differences", browser.summary());
            assertFalse(browser.nextButton().isDisable());
        });

        files.listHeld = new CountDownLatch(1);
        JavaFxTestSupport.onFx(() -> {
            browser.refresh();
            // At once, with the diff of before still there.
            assertNotNull(browser.pane());
            assertEquals("Comparing...", browser.summary());
            assertTrue(browser.nextButton().isDisable());
            assertTrue(browser.previousButton().isDisable());
        });

        files.listHeld.countDown();
        files.listHeld = null;
        await(browser);
        JavaFxTestSupport.onFx(() -> {
            assertEquals("2 differences", browser.summary());
            assertFalse(browser.nextButton().isDisable());
        });
    }

    @Test
    public void theKeyboardSentToADiffThatIsNotThereYetGoesToItWhenItComes() throws Exception {
        Files files = new Files();
        files.listHeld = new CountDownLatch(1);
        Stage[] stage = new Stage[1];
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> {
            DiffBrowser made = new DiffBrowser(files, ALL);
            stage[0] = new Stage();
            stage[0].setScene(new Scene(made, 600, 400));
            stage[0].show();
            // As the tab is selected, before the provider has answered.
            made.focusEditor();
            return made;
        });
        try {
            JavaFxTestSupport.onFx(() -> {
                assertNull(browser.pane());
                // Not on what takes no keys: on the table, until there is a text to be in.
                assertSame(browser.table(), browser.getScene().getFocusOwner());
            });

            files.listHeld.countDown();
            files.listHeld = null;
            await(browser);
            JavaFxTestSupport.onFx(() -> assertTrue("the keyboard is in " + browser.getScene().getFocusOwner(),
                    within(browser.getScene().getFocusOwner(), browser.pane())));

            // The file whose diff has the keyboard gives way to another: the keyboard is in that one.
            JavaFxTestSupport.onFx(() -> browser.select(1));
            await(browser);
            JavaFxTestSupport.onFx(() -> assertTrue("the keyboard is in " + browser.getScene().getFocusOwner(),
                    within(browser.getScene().getFocusOwner(), browser.pane())));

            // Put elsewhere by the user meanwhile, it stays there.
            JavaFxTestSupport.onFx(() -> {
                browser.select(0);
                browser.refreshButton().requestFocus();
            });
            await(browser);
            JavaFxTestSupport.onFx(() -> assertSame(browser.refreshButton(), browser.getScene().getFocusOwner()));
        } finally {
            JavaFxTestSupport.onFx(() -> stage[0].hide());
        }
    }

    @Test
    public void theKeysOfTheNextAndPreviousDifferenceWorkFromTheTableAndTheButtons() throws Exception {
        Files files = new Files();
        Stage[] stage = new Stage[1];
        // In a window: the table is part of the tab once the tab is shown.
        DiffBrowser browser = JavaFxTestSupport.onFx(() -> {
            DiffBrowser made = new DiffBrowser(files, ALL);
            stage[0] = new Stage();
            stage[0].setScene(new Scene(made, 600, 400));
            stage[0].show();
            return made;
        });
        await(browser);
        JavaFxTestSupport.onFx(() -> browser.select(1));
        await(browser);

        JavaFxTestSupport.onFx(() -> {
            // At the first of its two differences, as a diff opens.
            assertEquals(0, browser.pane().current());
            Event.fireEvent(browser.table(), key(KeyCode.PERIOD));
            assertEquals(1, browser.pane().current());
            Event.fireEvent(browser.refreshButton(), key(KeyCode.COMMA));
            assertEquals(0, browser.pane().current());
            Event.fireEvent(browser.modeToggles().get(0), key(KeyCode.PERIOD));
            assertEquals(1, browser.pane().current());
            stage[0].hide();
        });
    }

    private static KeyEvent key(KeyCode code) {
        return new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, true, false, false);
    }

    private static boolean within(Node node, Node part) {
        while (node != null && node != part) {
            node = node.getParent();
        }
        return node != null && part != null;
    }

    @Test
    public void whatIsNoLongerWantedIsToldSoWhileItIsReadAndListed() throws Exception {
        Files files = new Files();
        DiffBrowser browser = browser(files, ALL);
        await(browser);

        // The texts of the second file take long to read; meanwhile the first is chosen again.
        files.untilCancelled = true;
        JavaFxTestSupport.onFx(() -> browser.select(1));
        Thread.sleep(100);
        files.untilCancelled = false;
        JavaFxTestSupport.onFx(() -> browser.select(0));
        await(browser);
        // The read was told, and gave up: nothing of it is shown, nor is a failure said.
        assertEquals(1, files.givenUp.get());
        JavaFxTestSupport.onFx(() -> {
            assertEquals("A.txt", browser.selected().name());
            assertEquals("1 difference", browser.summary());
        });

        // A list that is asked for again while it is made is told too.
        files.listCancelled.clear();
        files.listHeld = new CountDownLatch(1);
        JavaFxTestSupport.onFx(browser::refresh);
        for (int i = 0; i < 200 && files.asked.size() < 2; i++) {
            Thread.sleep(10);
        }
        JavaFxTestSupport.onFx(browser::refresh);
        files.listHeld.countDown();
        files.listHeld = null;
        await(browser);
        assertEquals(List.of(true, false), files.listCancelled);
    }

    @Test
    public void whatElseDiffersBetweenTheTwoSidesIsSaidWithTheDiff() throws Exception {
        DiffProvider provider = new DiffProvider() {
            @Override
            public List<DiffMode> modes() {
                return List.of();
            }

            @Override
            public boolean listed() {
                return false;
            }

            @Override
            public List<DiffEntry> entries(DiffMode mode, BooleanSupplier cancelled) {
                return List.of(new DiffEntry("run.sh", "run.sh", "Modified", DiffEntry.Kind.MODIFIED, null,
                        gone -> new DiffPair(DiffSource.of("HEAD", "run.sh", "echo\n"),
                                DiffSource.of("Working Tree", "run.sh", "echo\n"), "File mode changed")));
            }
        };
        DiffBrowser browser = browser(provider, null);
        await(browser);

        JavaFxTestSupport.onFx(() -> assertEquals("File mode changed", browser.summary()));
    }
}
