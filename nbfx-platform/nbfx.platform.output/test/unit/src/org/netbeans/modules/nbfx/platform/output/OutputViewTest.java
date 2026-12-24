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
package org.netbeans.modules.nbfx.platform.output;

import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import javafx.css.PseudoClass;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.TextPos;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.KeyMap;
import org.netbeans.api.nbfx.icons.ThemedImageView;
import org.netbeans.api.nbfx.output.ConsoleInput;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;
import org.netbeans.api.nbfx.output.OutputConsole;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;
import org.openide.util.test.MockLookup;

/**
 * Verifies the Output view on the headless JavaFX toolkit: a tab per console, styled as the panes
 * of the main window, showing the console text; the tool bar following the selected console's
 * re-run and stop actions; closing a tab forgetting its console.
 */
public class OutputViewTest {

    @Test
    public void everyConsoleGetsATabShowingItsText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            output.console("Build").append("before the view\n");
            OutputView view = new OutputView(output, new OutputSettings());

            output.console("Run").append("run:\nBUILD SUCCESSFUL\n");
            output.console("Build").append("after");

            assertTrue(view.tabs().getStyleClass().contains("nbfx-tab-pane"));
            assertEquals(2, view.tabs().getTabs().size());
            Tab build = view.tabs().getTabs().get(0);
            Tab run = view.tabs().getTabs().get(1);
            assertEquals("Build", build.getText());
            assertEquals("before the view\nafter", ((ConsolePane) build.getContent()).shownText());
            assertEquals("Run", run.getText());
            assertEquals("run:\nBUILD SUCCESSFUL\n", ((ConsolePane) run.getContent()).shownText());
            assertSame(run, view.tabs().getSelectionModel().getSelectedItem());

            output.console("Build").show();
            assertSame(build, view.tabs().getSelectionModel().getSelectedItem());

            output.console("Run").clear();
            assertEquals("", ((ConsolePane) run.getContent()).shownText());
            return null;
        });
    }

    /** Each stretch of a line is drawn as the kind it was appended as, each kind in its theme colour. */
    @Test
    public void textIsColouredByKind() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            ConsolePanel build = output.console("Build");
            build.append("run:\n", OutputKind.MUTED);
            build.append("compiling ");
            build.append("failed\n", OutputKind.ERROR);
            build.append("\nBUILD SUCCESSFUL", OutputKind.SUCCESS);
            ConsoleTextModel model = ((ConsolePane) view.tabs().getTabs().get(0).getContent()).textModel();

            assertEquals(List.of(new ConsoleLines.Segment("run:", OutputKind.MUTED)), model.segments(0));
            assertEquals(List.of(new ConsoleLines.Segment("compiling ", OutputKind.NORMAL),
                    new ConsoleLines.Segment("failed", OutputKind.ERROR)), model.segments(1));
            assertEquals(List.of(new ConsoleLines.Segment("BUILD SUCCESSFUL", OutputKind.SUCCESS)), model.segments(3));
            // The paragraphs the area draws: a segment per stretch, and one for an empty line.
            assertEquals(1, model.getParagraph(0).getSegmentCount());
            assertEquals(2, model.getParagraph(1).getSegmentCount());
            assertEquals(1, model.getParagraph(2).getSegmentCount());
            assertEquals("failed", model.getParagraph(1).getSegment(1).getText());
            return null;
        });
    }

    /**
     * What a program asks for with escape sequences is how its text is drawn: the colour asked for
     * in the place of the colour of its kind, the weight and the lines, and a colour behind it.
     */
    @Test
    public void textIsDrawnAsItsEscapeSequencesAsk() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            ConsolePanel run = output.console("Run");
            run.append("[\u001B[1;34mINFO\u001B[m] \u001B[4;9;3;38;5;196mgone\u001B[0m\n");
            run.append("\u001B[41mon red\u001B[97;103mwhite on yellow\u001B[0;7mswapped\u001B[31mred\u001B[0m\n", OutputKind.ERROR);
            run.append("\u001B[2mfaint\u001B[32mgreen\u001B[0m");
            ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
            ConsoleTextModel model = pane.textModel();

            assertEquals("[INFO] gone\non redwhite on yellowswappedred\nfaintgreen", pane.shownText());
            assertEquals(4, model.getParagraph(0).getSegmentCount());
            String info = model.inlineStyle(0, 1);
            assertTrue(info, info.contains("-fx-fill: -nbfx-output-ansi-blue;"));
            assertTrue(info, info.contains("-fx-font-weight: bold;"));
            String plain = model.inlineStyle(0, 2);
            assertTrue(plain, plain.contains("-fx-fill: -nbfx-output-text;"));
            assertFalse(plain, plain.contains("bold"));
            String gone = model.inlineStyle(0, 3);
            assertTrue(gone, gone.contains("-fx-fill: #FF0000;"));
            assertTrue(gone, gone.contains("-fx-underline: true;"));
            assertTrue(gone, gone.contains("-fx-strikethrough: true;"));
            assertTrue(gone, gone.contains("-fx-font-style: italic;"));

            // With a colour behind it, the text is in the values of a terminal, not of the theme:
            // black or white, whichever reads, when it has no colour of its own. With its colours
            // swapped on the console, it is in the colour of the console.
            assertEquals(4, model.getParagraph(1).getSegmentCount());
            String onRed = model.inlineStyle(1, 0);
            assertTrue(onRed, onRed.contains("-fx-fill: #FFFFFF;"));
            String onYellow = model.inlineStyle(1, 1);
            assertTrue(onYellow, onYellow.contains("-fx-fill: #FFFFFF;"));
            String swapped = model.inlineStyle(1, 2);
            assertTrue(swapped, swapped.contains("-fx-fill: " + ConsoleTextModel.CONSOLE_TOKEN + ";"));
            String swappedRed = model.inlineStyle(1, 3);
            assertTrue(swappedRed, swappedRed.contains("-fx-fill: " + ConsoleTextModel.CONSOLE_TOKEN + ";"));
            assertEquals("#000000", ConsoleTextModel.fill(OutputKind.NORMAL,
                    new AnsiStyle(AnsiStyle.DEFAULT, 11, false, false, false, false, false, false)));
            // Swapped with both colours: each in the place of the other.
            assertEquals("#0000EE", ConsoleTextModel.fill(OutputKind.NORMAL,
                    new AnsiStyle(7, 4, false, false, false, false, false, true)));

            // Swapped on the console in a colour that is not the theme's - one of the 256, a
            // red, green and blue -: that colour is behind the text, as a value, and the text
            // is black or white on it.
            AnsiStyle swapped196 = new AnsiStyle(196, AnsiStyle.DEFAULT, false, false, false, false, false, true);
            assertEquals(Color.rgb(255, 0, 0), ConsoleTextModel.colourBehind(swapped196));
            assertEquals("#000000", ConsoleTextModel.fill(OutputKind.NORMAL, swapped196));
            AnsiStyle swappedRgb = new AnsiStyle(AnsiStyle.rgb(0, 0, 128), AnsiStyle.DEFAULT,
                    false, false, false, false, false, true);
            assertEquals(Color.rgb(0, 0, 128), ConsoleTextModel.colourBehind(swappedRgb));
            assertEquals("#FFFFFF", ConsoleTextModel.fill(OutputKind.NORMAL, swappedRgb));
            // In a colour of the theme, or in none, it is the theme's that is behind it: by a style class.
            assertNull(ConsoleTextModel.colourBehind(
                    new AnsiStyle(1, AnsiStyle.DEFAULT, false, false, false, false, false, true)));
            assertNull(ConsoleTextModel.colourBehind(
                    new AnsiStyle(AnsiStyle.DEFAULT, AnsiStyle.DEFAULT, false, false, false, false, false, true)));
            assertNull(ConsoleTextModel.colourBehind(AnsiStyle.NONE));
            assertEquals(Color.rgb(0xCD, 0, 0), ConsoleTextModel.colourBehind(
                    new AnsiStyle(AnsiStyle.DEFAULT, 1, false, false, false, false, false, false)));
            // As the parser reads them.
            ConsolePanel high = output.console("High");
            high.append("\u001B[38;5;196;7mindexed\u001B[0m \u001B[38;2;0;0;128;7mvalue\u001B[0m");
            ConsoleTextModel highModel = ((ConsolePane) view.tabs().getTabs().get(1).getContent()).textModel();
            assertTrue(highModel.inlineStyle(0, 0), highModel.inlineStyle(0, 0).contains("-fx-fill: #000000;"));
            assertTrue(highModel.inlineStyle(0, 2), highModel.inlineStyle(0, 2).contains("-fx-fill: #FFFFFF;"));

            // Faint text is muted, unless it has a colour of its own.
            String faint = model.inlineStyle(2, 0);
            assertTrue(faint, faint.contains("-fx-fill: -nbfx-output-muted;"));
            String green = model.inlineStyle(2, 1);
            assertTrue(green, green.contains("-fx-fill: -nbfx-output-ansi-green;"));
            return null;
        });
    }

    /** What is looked for is found in every line, as the model has it and as text is appended to it. */
    @Test
    public void theModelFindsInTheTextAndInWhatIsAppended() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleTextModel model = new ConsoleTextModel();
            AtomicInteger changes = new AtomicInteger();
            model.setOnMatchesChanged(changes::incrementAndGet);
            model.append("error: an Error\nno match\nerr", OutputKind.NORMAL);

            model.setFind(Pattern.compile(Pattern.quote("error"), Pattern.CASE_INSENSITIVE));
            assertEquals(List.of(new ConsoleTextModel.Match(0, 0, 5), new ConsoleTextModel.Match(0, 10, 15)),
                    model.matches());
            assertEquals(0, changes.get());

            // The last line is looked in again, with what was appended to it, and so are the new ones.
            model.append("or\nplain\nERROR error", OutputKind.ERROR);
            assertEquals(List.of(new ConsoleTextModel.Match(0, 0, 5), new ConsoleTextModel.Match(0, 10, 15),
                    new ConsoleTextModel.Match(2, 0, 5), new ConsoleTextModel.Match(4, 0, 5),
                    new ConsoleTextModel.Match(4, 6, 11)), model.matches());
            assertEquals(1, changes.get());
            model.append(" and nothing more\n", OutputKind.NORMAL);
            assertEquals("text without a match changes none", 1, changes.get());
            assertEquals(5, model.matches().size());

            model.setFind(Pattern.compile("error"));
            assertEquals(3, model.matches().size());
            // A match is not empty, and is within a line.
            model.setFind(Pattern.compile("x*"));
            assertEquals(List.of(), model.matches());
            model.setFind(Pattern.compile("more\\s+"));
            assertEquals(List.of(), model.matches());

            model.setFind(Pattern.compile("o+"));
            int found = model.matches().size();
            assertTrue(found > 0);
            model.clear();
            assertEquals(List.of(), model.matches());
            assertEquals(2, changes.get());
            model.append("foo", OutputKind.NORMAL);
            assertEquals(List.of(new ConsoleTextModel.Match(0, 1, 3)), model.matches());
            model.setFind(null);
            assertEquals(List.of(), model.matches());
            return null;
        });
    }

    /**
     * The matches follow what changes under them without a new search: the lines that go from
     * the start move the ones left, and what is being typed is looked in as it is typed. The
     * same filter set again looks at nothing.
     */
    @Test
    public void theMatchesFollowTheLinesThatGoAndWhatIsBeingTyped() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleTextModel model = new ConsoleTextModel();
            AtomicInteger changes = new AtomicInteger();
            model.setOnMatchesChanged(changes::incrementAndGet);
            StringBuilder lines = new StringBuilder();
            for (int i = 0; i < 300; i++) {
                lines.append(i == 250 ? "needle\n" : "hay\n");
            }
            model.append(lines.toString(), OutputKind.NORMAL);
            model.setFind(Pattern.compile("needle"));
            assertEquals(List.of(new ConsoleTextModel.Match(250, 0, 6)), model.matches());
            model.setCurrentMatch(model.matches().get(0));

            // No match is among the lines that go, and the one there is has another paragraph.
            model.limitLines(100);
            assertEquals(101, model.size());
            assertEquals(List.of(new ConsoleTextModel.Match(50, 0, 6)), model.matches());
            assertEquals(new ConsoleTextModel.Match(50, 0, 6), model.currentMatch());
            assertEquals("told, as the match moved", 1, changes.get());

            // What is being typed, at the end of the last line.
            int last = model.size() - 1;
            model.setInput("a nee");
            assertEquals(1, model.matches().size());
            assertEquals(1, changes.get());
            model.setInput("a needle");
            assertEquals(List.of(new ConsoleTextModel.Match(50, 0, 6), new ConsoleTextModel.Match(last, 2, 8)),
                    model.matches());
            assertEquals(2, changes.get());
            model.setCurrentMatch(model.matches().get(1));
            model.setInput("a needl");
            assertEquals(1, model.matches().size());
            assertNull("the match that went is not the current one", model.currentMatch());
            assertEquals(3, changes.get());
            model.setInput("");
            assertEquals(3, changes.get());

            // The same filter again: the lines shown are not looked at again, nor is the view told.
            model.setFilter(Pattern.compile("needle", Pattern.CASE_INSENSITIVE));
            int told = changes.get();
            AtomicInteger shown = new AtomicInteger();
            model.addListener(change -> shown.incrementAndGet());
            model.setFilter(Pattern.compile("needle", Pattern.CASE_INSENSITIVE));
            assertEquals(told, changes.get());
            assertEquals(0, shown.get());
            model.setFilter(Pattern.compile("needle"));
            assertEquals("other flags are another filter", told + 1, changes.get());
            assertTrue(shown.get() > 0);
            return null;
        });
    }

    /**
     * The find bar of a console: the key of Find opens it, what is typed is selected where it is
     * found, the keys go from match to match around the ends, and Esc closes it.
     */
    @Test
    public void theFindBarGoesFromMatchToMatch() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                run.append("\u001B[1mCompiling\u001B[m 3 files\nwarning: one\nWarning: two\n");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                ConsoleFindBar bar = pane.findBar();
                RichTextArea area = pane.textArea();
                area.select(TextPos.ZERO);
                assertFalse(bar.isOpen());

                press(pane, KeyCode.F);
                assertTrue(bar.isOpen());
                assertEquals("", bar.counterText());

                bar.field().setText("warning");
                assertEquals("the first match from the caret is selected", TextPos.ofLeading(1, 0), area.getSelection().getMin());
                assertEquals(TextPos.ofLeading(1, 7), area.getSelection().getMax());
                assertEquals("1 of 2 matches", bar.counterText());
                assertEquals("the match the search is at is marked apart",
                        new ConsoleTextModel.Match(1, 0, 7), pane.textModel().currentMatch());

                bar.findNext();
                assertEquals(TextPos.ofLeading(2, 0), area.getSelection().getMin());
                assertEquals("2 of 2 matches", bar.counterText());
                bar.findNext();
                assertEquals("around the end", TextPos.ofLeading(1, 0), area.getSelection().getMin());
                bar.findPrevious();
                assertEquals("around the start", TextPos.ofLeading(2, 0), area.getSelection().getMin());
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F3, true, false, false, false));
                assertEquals("Shift+F3 in the text", TextPos.ofLeading(1, 0), area.getSelection().getMin());
                Event.fireEvent(bar.field(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
                assertEquals("Enter in the field", TextPos.ofLeading(2, 0), area.getSelection().getMin());

                // The text is looked in without its escape sequences.
                bar.field().setText("compiling 3");
                assertEquals(TextPos.ofLeading(0, 0), area.getSelection().getMin());
                assertEquals(TextPos.ofLeading(0, 11), area.getSelection().getMax());
                assertEquals("1 of 1 matches", bar.counterText());

                bar.matchCaseToggle().setSelected(true);
                assertEquals("No matches", bar.counterText());
                assertTrue(bar.getPseudoClassStates().contains(PseudoClass.getPseudoClass("not-found")));
                bar.matchCaseToggle().setSelected(false);
                bar.regexToggle().setSelected(true);
                bar.field().setText("[wW]arning: (");
                assertEquals("Invalid regular expression", bar.counterText());
                bar.field().setText("^[wW]arning: \\w+$");
                assertEquals(2, pane.textModel().matches().size());

                // Output that comes while the bar is open is looked in, and the selection stays.
                TextPos selected = area.getSelection().getMin();
                run.append("warning: three\n");
                assertEquals(3, pane.textModel().matches().size());
                assertEquals(selected, area.getSelection().getMin());
                assertTrue(bar.counterText(), bar.counterText().endsWith("of 3 matches"));

                // The caret off a match: the count alone.
                area.select(TextPos.ZERO);
                assertEquals("3 matches", bar.counterText());
                assertNull(pane.textModel().currentMatch());

                Event.fireEvent(bar.field(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
                assertFalse(bar.isOpen());
                assertEquals("the marks go with the bar", List.of(), pane.textModel().matches());

                // Find Next with the bar closed opens it on what was looked for last.
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F3, false, false, false, false));
                assertTrue(bar.isOpen());
                assertEquals(3, pane.textModel().matches().size());
                assertEquals("and goes to the next match from the caret", TextPos.ofLeading(1, 0), area.getSelection().getMin());

                // With the selection on a match, it goes on from it in the direction asked.
                bar.close();
                assertEquals(TextPos.ofLeading(1, 0), area.getSelection().getMin());
                bar.findNext();
                assertTrue(bar.isOpen());
                assertEquals("the next one, and not the one selected again", TextPos.ofLeading(2, 0), area.getSelection().getMin());
                bar.close();
                bar.findPrevious();
                assertTrue(bar.isOpen());
                assertEquals(TextPos.ofLeading(1, 0), area.getSelection().getMin());
                assertEquals("1 of 3 matches", bar.counterText());

                // Find on a selection of one line looks for it.
                area.select(TextPos.ofLeading(0, 0), TextPos.ofLeading(0, 9));
                bar.regexToggle().setSelected(false);
                press(pane, KeyCode.F);
                assertEquals("Compiling", bar.field().getText());
                assertEquals("1 of 1 matches", bar.counterText());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /**
     * In a long output what is typed in the find bar or the filter bar is acted on when the
     * typing pauses, and not at each key: every line is looked at for it. What needs the result
     * before that - going to a match - has it at once, and a bar that closes forgets it.
     */
    @Test
    public void inALongOutputTheBarsWaitForTheTypingToPause() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                StringBuilder lines = new StringBuilder();
                for (int i = 0; i <= TypingPause.LONG_OUTPUT; i++) {
                    lines.append(i % 1000 == 0 ? "needle " : "hay ").append(i).append('\n');
                }
                run.append(lines.toString());
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                // The output is delivered to the view in its own turn.
                pause(300);
                ConsoleTextModel model = pane.textModel();
                assertTrue(model.lineCount() > TypingPause.LONG_OUTPUT);

                ConsoleFilterBar filter = pane.filterBar();
                pane.filter();
                filter.field().setText("n");
                filter.field().setText("needle");
                assertTrue("not at each key", filter.isTypingPending());
                assertFalse(model.isFiltered());
                pause(3 * (int) TypingPause.PAUSE.toMillis());
                assertFalse(filter.isTypingPending());
                assertTrue(model.isFiltered());
                assertEquals(6, model.shownLineCount());
                // A bar that closes forgets what was typed last.
                filter.field().setText("hay");
                assertTrue(filter.isTypingPending());
                filter.close();
                assertFalse(filter.isTypingPending());
                pause(3 * (int) TypingPause.PAUSE.toMillis());
                assertFalse(model.isFiltered());

                ConsoleFindBar find = pane.findBar();
                pane.textArea().select(TextPos.ZERO);
                find.open();
                find.field().setText("needle 3");
                assertTrue(find.isTypingPending());
                assertEquals(List.of(), model.matches());
                // Going to a match does not wait for the pause.
                find.findNext();
                assertFalse(find.isTypingPending());
                assertEquals(1, model.matches().size());
                assertEquals(TextPos.ofLeading(3000, 0), pane.textArea().getSelection().getMin());

                // Enter in the filter bar goes on to the lines of what was typed, not of what was.
                find.close();
                pane.filter();
                filter.field().setText("needle 4");
                assertTrue(filter.isTypingPending());
                Event.fireEvent(filter.field(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER,
                        false, false, false, false));
                assertFalse(filter.isTypingPending());
                assertEquals(1, model.shownLineCount());
                filter.close();
                // Find opened on what is selected looks for it at once: it was asked for, not typed.
                pane.textArea().select(TextPos.ofLeading(2000, 0), TextPos.ofLeading(2000, 6));
                find.open();
                assertEquals("needle", find.field().getText());
                assertFalse(find.isTypingPending());
                assertEquals(6, model.matches().size());
                // A pane that goes does nothing later for what was typed in its bars.
                find.field().setText("hay");
                assertTrue(find.isTypingPending());
                pane.dispose();
                assertFalse(find.isTypingPending());
                pause(3 * (int) TypingPause.PAUSE.toMillis());
                assertEquals(6, model.matches().size());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** An output of a usual length is looked in at each key, as it always was. */
    @Test
    public void inAnOutputOfAUsualLengthTheBarsDoNotWait() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                run.append("needle\n");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                pause(300);
                ConsoleFindBar find = pane.findBar();
                find.open();
                find.field().setText("need");
                assertFalse(find.isTypingPending());
                assertEquals(1, pane.textModel().matches().size());
                ConsoleFilterBar filter = pane.filterBar();
                pane.filter();
                filter.field().setText("hay");
                assertFalse(filter.isTypingPending());
                assertEquals(0, pane.textModel().shownLineCount());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** Lets the JavaFX thread go on for {@code millis}: deliveries and pauses happen meanwhile. */
    private static void pause(int millis) {
        Object key = new Object();
        javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.millis(millis));
        wait.setOnFinished(e -> javafx.application.Platform.exitNestedEventLoop(key, null));
        wait.play();
        javafx.application.Platform.enterNestedEventLoop(key);
    }

    /** With a filter only the lines that have it are paragraphs, of the text there is and of what is appended; none is lost. */
    @Test
    public void theModelShowsTheLinesThatPassTheFilter() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleTextModel model = new ConsoleTextModel();
            AtomicInteger changes = new AtomicInteger();
            model.setOnShownChanged(changes::incrementAndGet);
            model.append("[INFO] one\n[WARNING] two\n[INFO] three\n", OutputKind.NORMAL);
            assertEquals(3, model.lineCount());
            assertEquals(3, model.shownLineCount());

            model.setFilter(Pattern.compile("INFO"));
            assertTrue(model.isFiltered());
            assertEquals(List.of("[INFO] one", "[INFO] three"), paragraphs(model));
            assertEquals(2, model.shownLineCount());
            assertEquals(TextPos.ofLeading(1, 12), model.end());
            assertEquals(2, model.lineOf(1));
            assertEquals("a line not shown is at the next one that is", 1, model.paragraphFrom(1));
            assertEquals("[INFO] one\n[WARNING] two\n[INFO] three\n", model.text());

            // What is appended: a line that passes only once it is whole, one that does not, one that does.
            model.append("[IN", OutputKind.NORMAL);
            assertEquals(List.of("[INFO] one", "[INFO] three"), paragraphs(model));
            model.append("FO] four", OutputKind.NORMAL);
            assertEquals(List.of("[INFO] one", "[INFO] three", "[INFO] four"), paragraphs(model));
            model.append(" more\n[ERROR] five\n[INFO] six\n", OutputKind.ERROR);
            assertEquals(List.of("[INFO] one", "[INFO] three", "[INFO] four more", "[INFO] six"), paragraphs(model));
            assertEquals(6, model.lineCount());
            assertEquals(4, model.shownLineCount());
            assertEquals(3, changes.get());

            // What is looked for is looked for in the lines shown, by their paragraph.
            model.setFind(Pattern.compile("o"));
            assertEquals(List.of(new ConsoleTextModel.Match(0, 7, 8), new ConsoleTextModel.Match(2, 8, 9),
                    new ConsoleTextModel.Match(2, 13, 14)), model.matches());
            model.append("[INFO] over\n", OutputKind.NORMAL);
            assertEquals(4, model.matches().size());
            assertEquals(new ConsoleTextModel.Match(4, 7, 8), model.matches().get(3));

            // No line passes: one empty paragraph, as a model has one at least.
            model.setFilter(Pattern.compile("nothing"));
            assertEquals(List.of(""), paragraphs(model));
            assertEquals(0, model.shownLineCount());
            assertEquals(List.of(), model.matches());
            model.append("nothing here\n", OutputKind.NORMAL);
            assertEquals(List.of("nothing here"), paragraphs(model));
            model.append("and nothing there", OutputKind.NORMAL);
            assertEquals(List.of("nothing here", "and nothing there"), paragraphs(model));

            model.clear();
            assertEquals(List.of(""), paragraphs(model));
            assertEquals(0, model.lineCount());
            model.append("nothing again\nsomething\n", OutputKind.NORMAL);
            assertEquals(List.of("nothing again"), paragraphs(model));

            // Without the filter every line is back.
            model.setFilter(null);
            assertFalse(model.isFiltered());
            assertEquals(List.of("nothing again", "something", ""), paragraphs(model));
            assertEquals(2, model.matches().size());
            return null;
        });
    }

    /** The filter bar of a console: its command opens it, the text shows the lines that have what is typed, and Esc shows them all again. */
    @Test
    public void theFilterBarShowsTheLinesThatMatch() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                run.append("[\u001B[1;34mINFO\u001B[m] one\n[WARNING] two\n[INFO] three\n");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                ConsoleFilterBar bar = pane.filterBar();
                RichTextArea area = pane.textArea();
                assertFalse(bar.isOpen());

                press(pane, KeyCode.G);
                assertTrue(bar.isOpen());
                assertEquals("", bar.counterText());
                assertEquals(4, area.getParagraphCount());

                bar.field().setText("info");
                assertEquals(2, area.getParagraphCount());
                assertEquals("[INFO] one", area.getPlainText(0));
                assertEquals("[INFO] three", area.getPlainText(1));
                assertEquals("2 of 3 lines", bar.counterText());
                assertEquals("the lines keep their colours", 3, pane.textModel().getParagraph(0).getSegmentCount());
                assertEquals("the console goes on following", pane.textModel().end(), area.getCaretPosition());

                // What is written while the filter is on.
                run.append("[INFO] four\n[ERROR] five\n");
                assertEquals(3, area.getParagraphCount());
                assertEquals("3 of 5 lines", bar.counterText());
                assertEquals(pane.textModel().end(), area.getCaretPosition());
                assertEquals("the text of the console is all of it",
                        "[INFO] one\n[WARNING] two\n[INFO] three\n[INFO] four\n[ERROR] five\n", run.text());

                // The caret on a line stays on it, or goes to the next one shown.
                area.select(TextPos.ofLeading(1, 3));
                bar.matchCaseToggle().setSelected(true);
                assertEquals("No line has 'info' in that case", 1, area.getParagraphCount());
                assertEquals("0 of 5 lines", bar.counterText());
                assertTrue(bar.getPseudoClassStates().contains(PseudoClass.getPseudoClass("not-found")));
                bar.matchCaseToggle().setSelected(false);
                area.select(TextPos.ofLeading(1, 3));
                bar.regexToggle().setSelected(true);
                bar.field().setText("(");
                assertEquals("Invalid regular expression", bar.counterText());
                assertEquals("every line, with no filter to go by", 6, area.getParagraphCount());
                area.select(TextPos.ofLeading(1, 3));
                bar.field().setText("^\\[(INFO|ERROR)\\] f");
                assertEquals(2, area.getParagraphCount());
                assertEquals("from [WARNING] two to the next line shown", TextPos.ofLeading(0, 0), area.getCaretPosition());
                assertEquals("[INFO] four", area.getPlainText(0));

                // Find looks in the lines shown.
                press(pane, KeyCode.F);
                pane.findBar().field().setText("five");
                assertEquals("1 of 1 matches", pane.findBar().counterText());
                assertEquals(TextPos.ofLeading(1, 8), area.getSelection().getMin());

                // Esc closes the find bar, then the filter bar: every line is back.
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
                assertFalse(pane.findBar().isOpen());
                assertTrue(bar.isOpen());
                area.select(TextPos.ofLeading(1, 2));
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false, false));
                assertFalse(bar.isOpen());
                assertEquals(6, area.getParagraphCount());
                assertEquals("on the line the caret was on", 4, area.getCaretPosition().index());

                // Opened again, the bar has the filter it had.
                OutputCommands.activate(pane);
                OutputCommands.FILTER.run();
                assertTrue(bar.isOpen());
                assertEquals(2, area.getParagraphCount());
                pane.clear();
                assertEquals(1, area.getParagraphCount());
                assertEquals("0 of 0 lines", bar.counterText());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    private static List<String> paragraphs(ConsoleTextModel model) {
        List<String> paragraphs = new ArrayList<>();
        for (int i = 0; i < model.size(); i++) {
            paragraphs.add(model.getPlainText(i));
        }
        return paragraphs;
    }

    /** The text model drops its oldest lines past a limit, with their paragraphs, the lines shown of them and what was found in them. */
    @Test
    public void theModelDropsItsOldestLines() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleTextModel model = new ConsoleTextModel();
            for (int i = 0; i < 30; i++) {
                model.append((i % 3 == 0 ? "odd " : "even ") + i + "\n", OutputKind.NORMAL);
            }
            model.limitLines(28);
            assertEquals("within a tenth of the limit nothing goes", 31, model.size());

            model.setFind(Pattern.compile("odd"));
            assertEquals(10, model.matches().size());
            model.setCurrentMatch(model.matches().get(9));
            model.limitLines(20);
            assertEquals(21, model.size());
            assertEquals("even 10", model.getPlainText(0));
            assertEquals("the matches follow their lines", new ConsoleTextModel.Match(2, 0, 3), model.matches().get(0));
            assertEquals(6, model.matches().size());
            assertEquals(new ConsoleTextModel.Match(17, 0, 3), model.currentMatch());

            // With a filter: the paragraphs of the lines shown that go.
            model.setFilter(Pattern.compile("odd"));
            assertEquals(List.of("odd 12", "odd 15", "odd 18", "odd 21", "odd 24", "odd 27"), paragraphs(model));
            model.limitLines(10);
            assertEquals(List.of("odd 21", "odd 24", "odd 27"), paragraphs(model));
            assertEquals(3, model.matches().size());
            assertEquals(new ConsoleTextModel.Match(0, 0, 3), model.matches().get(0));
            assertEquals(10, model.lineCount());
            model.append("odd 30\n", OutputKind.NORMAL);
            assertEquals(List.of("odd 21", "odd 24", "odd 27", "odd 30"), paragraphs(model));

            // Every line shown goes.
            model.setFilter(Pattern.compile("odd 2"));
            model.limitLines(1);
            assertEquals(List.of(""), paragraphs(model));
            assertEquals(List.of(), model.matches());
            model.setFilter(null);
            assertEquals(List.of("odd 30", ""), paragraphs(model));
            return null;
        });
    }

    /** A console shows the last lines of a long output, and the caret at the end stays there. */
    @Test
    public void aConsoleShowsTheLastLinesOfALongOutput() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputSettings settings = new OutputSettings();
            settings.lineLimitProperty().set(50);
            OutputView view = new OutputView(output, settings);
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                for (int i = 0; i < 500; i++) {
                    run.append("line " + i + "\n");
                }
                assertTrue(area.getParagraphCount() + " paragraphs", area.getParagraphCount() <= 56);
                assertEquals("line 499", area.getPlainText(area.getParagraphCount() - 2));
                assertEquals(pane.textModel().end(), area.getCaretPosition());
                assertEquals(run.text(), pane.shownText());

                // The caret up in the text stays on its line as the lines above it go.
                area.select(TextPos.ofLeading(area.getParagraphCount() - 3, 2));
                for (int i = 500; i < 520; i++) {
                    run.append("line " + i + "\n");
                }
                assertEquals("line 498", area.getPlainText(area.getCaretPosition().index()));

                settings.lineLimitProperty().set(10);
                assertEquals(11, area.getParagraphCount());
                assertEquals("line 510", area.getPlainText(0));
                assertEquals(run.text(), pane.shownText());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /**
     * The view is at the end of a long output, and the oldest lines go, more of them than it
     * shows: the area, which lays its text out as soon as the caret is told to move with the
     * lines, then asks for the paragraphs it was showing, which are past the end now. It gets
     * empty ones, until it is told of the change itself.
     */
    @Test
    public void theViewFollowsTheEndAsItsOldestLinesGo() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputSettings settings = new OutputSettings();
            settings.lineLimitProperty().set(500);
            OutputView view = new OutputView(output, settings);
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                int line = 0;
                for (int round = 0; round < 4; round++) {
                    // Up to the slack of the limit, shown: the view is at the last lines.
                    while (area.getParagraphCount() < 540) {
                        run.append("line " + line++ + "\n");
                    }
                    view.applyCss();
                    view.layout();
                    // And over it: the first lines go, in the delivery that brings the last.
                    StringBuilder more = new StringBuilder();
                    for (int i = 0; i < 20; i++) {
                        more.append("line ").append(line++).append('\n');
                    }
                    run.append(more.toString());
                    view.applyCss();
                    view.layout();
                    assertEquals(501, area.getParagraphCount());
                    assertEquals("line " + (line - 1), area.getPlainText(499));
                    assertEquals(pane.textModel().end(), area.getCaretPosition());
                    assertEquals(run.text(), pane.shownText());
                }
                // Past the end there is nothing, and nothing fails.
                assertEquals("", pane.textModel().getPlainText(501));
                assertEquals("", pane.textModel().getParagraph(900).getPlainText());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** The text model draws a link underlined, in the colour of links, and finds it by its place: with a filter and as lines go, too. */
    @Test
    public void theModelDrawsALinkAndFindsItByItsPlace() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleTextModel model = new ConsoleTextModel();
            OutputLink first = () -> {
            };
            OutputLink second = () -> {
            };
            model.append("plain\n", OutputKind.NORMAL);
            model.append("at ", OutputKind.ERROR);
            model.append("Foo.java:3", OutputKind.ERROR, AnsiStyle.NONE, first);
            model.append(" and ", OutputKind.ERROR);
            model.append("Bar.java:5", OutputKind.ERROR, AnsiStyle.NONE, second);
            model.append("\nlast\n", OutputKind.NORMAL);

            assertEquals("at Foo.java:3 and Bar.java:5", model.getPlainText(1));
            List<ConsoleLines.Segment> segments = model.segments(1);
            assertEquals(4, segments.size());
            assertNull(segments.get(0).link());
            assertSame(first, segments.get(1).link());
            assertEquals("Foo.java:3", segments.get(1).text());
            assertSame(second, segments.get(3).link());

            String link = model.inlineStyle(1, 1);
            assertTrue(link, link.contains("-fx-fill: -nbfx-output-link;"));
            assertTrue(link, link.contains("-fx-underline: true;"));
            String text = model.inlineStyle(1, 0);
            assertTrue(text, text.contains("-fx-fill: -nbfx-output-error;"));
            assertFalse(text, text.contains("-fx-underline"));

            assertNull(model.linkAt(1, 2));
            assertSame(first, model.linkAt(1, 3));
            assertSame(first, model.linkAt(1, 12));
            assertNull(model.linkAt(1, 13));
            assertSame(second, model.linkAt(1, 18));
            assertSame(second, model.linkAt(1, 27));
            assertNull("past the end of the line", model.linkAt(1, 28));
            assertNull(model.linkAt(1, -1));
            assertNull(model.linkAt(0, 2));
            assertNull(model.linkAt(9, 0));

            // A paragraph is the line a filter shows there.
            model.setFilter(Pattern.compile("java"));
            assertSame(first, model.linkAt(0, 3));
            model.setFilter(Pattern.compile("nothing has this"));
            assertNull(model.linkAt(0, 3));
            model.setFilter(null);

            // The lines above go: the link is where its text is.
            for (int i = 0; i < 30; i++) {
                model.append("more " + i + "\n", OutputKind.NORMAL);
            }
            model.append("see ", OutputKind.NORMAL);
            model.append("Baz.java:7", OutputKind.NORMAL, AnsiStyle.NONE, second);
            model.limitLines(10);
            int last = model.size() - 1;
            assertEquals("see Baz.java:7", model.getPlainText(last));
            assertSame(second, model.linkAt(last, 4));
            assertNull(model.linkAt(last, 3));
            return null;
        });
    }

    /** A link is opened with Enter while the caret is in it or right after it, and with a click on its text; not from the text around it. */
    @Test
    public void aLinkOpensWithEnterAndWithAClick() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                AtomicInteger opened = new AtomicInteger();
                run.append("Compiling\n");
                run.append("error at ", OutputKind.ERROR);
                run.append("Foo.java:3", OutputKind.ERROR, opened::incrementAndGet);
                run.append(": missing\n", OutputKind.ERROR);
                assertEquals("Compiling\nerror at Foo.java:3: missing\n", run.text());
                assertEquals("error at Foo.java:3: missing", area.getPlainText(1));

                // At the end of the output, where the caret follows it: no link.
                enter(area);
                assertEquals(0, opened.get());
                area.select(TextPos.ofLeading(1, 4));
                enter(area);
                assertEquals(0, opened.get());
                area.select(TextPos.ofLeading(1, 9));
                enter(area);
                assertEquals(1, opened.get());
                area.select(TextPos.ofLeading(1, 19));
                enter(area);
                assertEquals("right after the link", 2, opened.get());
                area.select(TextPos.ofLeading(1, 20));
                enter(area);
                assertEquals(2, opened.get());

                // A link that fails does not take the console with it.
                run.append("broken", OutputKind.NORMAL, () -> {
                    throw new IllegalStateException("gone");
                });
                area.select(TextPos.ofLeading(2, 1));
                java.util.logging.Logger logger = java.util.logging.Logger.getLogger(ConsolePane.class.getName());
                java.util.logging.Level level = logger.getLevel();
                logger.setLevel(java.util.logging.Level.OFF);
                try {
                    enter(area);
                } finally {
                    logger.setLevel(level);
                }

                // A click on the text of the link, and one on the text before it.
                view.applyCss();
                view.layout();
                javafx.scene.text.Text link = null;
                javafx.scene.text.Text before = null;
                for (Node node : area.lookupAll("Text")) {
                    if (node instanceof javafx.scene.text.Text shown && "Foo.java:3".equals(shown.getText())) {
                        link = shown;
                    } else if (node instanceof javafx.scene.text.Text shown && "error at ".equals(shown.getText())) {
                        before = shown;
                    }
                }
                assertNotNull("the link has a text node of its own", link);
                assertNotNull(before);
                click(area, before);
                assertEquals(2, opened.get());
                click(area, link);
                assertEquals(3, opened.get());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    private static void enter(RichTextArea area) {
        Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
    }

    /** Clicks in the middle of {@code text}, a node of the text of {@code area}. */
    private static void click(RichTextArea area, javafx.scene.text.Text text) {
        javafx.geometry.Bounds bounds = text.localToScreen(text.getBoundsInLocal());
        javafx.geometry.Point2D scene = text.localToScene(text.getBoundsInLocal().getCenterX(), text.getBoundsInLocal().getCenterY());
        double x = bounds.getCenterX();
        double y = bounds.getCenterY();
        Event.fireEvent(area, new MouseEvent(MouseEvent.MOUSE_CLICKED, scene.getX(), scene.getY(), x, y,
                MouseButton.PRIMARY, 1, false, false, false, false, false, false, false, false, false, true,
                new javafx.scene.input.PickResult(text, scene.getX(), scene.getY())));
    }

    /**
     * What is being typed is for the run going on: a run that takes its place does not get it,
     * and a pane that is gone no longer follows the runs of its console, which may go on.
     */
    @Test
    public void whatIsBeingTypedIsForTheRunGoingOn() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                ConsoleTextModel model = pane.textModel();
                List<String> first = new ArrayList<>();
                List<String> second = new ArrayList<>();

                run.startRun(null, first::add);
                type(area, "o");
                type(area, "l");
                type(area, "d");
                assertEquals("old", model.input());
                // Another run that reads input takes the place of the first.
                ConsoleRun next = run.startRun(null, second::add);
                assertEquals("typed for the first, it goes with it", "", model.input());
                type(area, "n");
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
                assertEquals(List.of(), first);
                assertEquals(List.of("n\n"), second);

                // The pane goes, as with its tab, while the run goes on.
                type(area, "k");
                assertEquals("k", model.input());
                pane.dispose();
                next.finish();
                run.startRun(null, first::add);
                assertEquals("the pane is told of no run any more", "k", model.input());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /**
     * What takes the input of a run is the run's, and may fail: the failure stays there, out of
     * the event loop, and the console goes on taking what is typed.
     */
    @Test
    public void aRunWhoseInputFailsLeavesTheConsoleAsItIs() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            Thread.UncaughtExceptionHandler handler = Thread.currentThread().getUncaughtExceptionHandler();
            List<Throwable> uncaught = new ArrayList<>();
            Thread.currentThread().setUncaughtExceptionHandler((thread, thrown) -> uncaught.add(thrown));
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                List<String> asked = new ArrayList<>();
                run.startRun(null, new ConsoleInput() {
                    @Override
                    public void write(String text) {
                        asked.add(text);
                        throw new IllegalStateException("the process went");
                    }

                    @Override
                    public void end() {
                        asked.add("<end>");
                        throw new IllegalStateException("closed already");
                    }
                });

                type(area, "a");
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
                assertEquals(List.of("a\n"), asked);
                assertEquals("entered, as far as the console goes", "a\n", run.text());
                assertEquals("", pane.textModel().input());
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.D, false, true, false, false));
                assertEquals(List.of("a\n", "<end>"), asked);

                // The console goes on: what is typed next is taken as before.
                type(area, "b");
                assertEquals("b", pane.textModel().input());
                assertEquals("nothing got out to the event loop", List.of(), uncaught);
            } finally {
                Thread.currentThread().setUncaughtExceptionHandler(handler);
                stage.hide();
            }
            return null;
        });
    }

    /**
     * While a run reads input, what is typed in the text of its console is shown at its end,
     * where it is edited, and Enter gives it to the run and, as input, to the console. Without
     * such a run the console takes no input.
     */
    @Test
    public void aRunThatReadsInputGetsWhatIsTyped() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 600, 300)));
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                RichTextArea area = pane.textArea();
                ConsoleTextModel model = pane.textModel();
                List<String> read = new ArrayList<>();
                ConsoleInput input = new ConsoleInput() {
                    @Override
                    public void write(String text) {
                        read.add(text);
                    }

                    @Override
                    public void end() {
                        read.add("<end>");
                    }
                };

                // Nothing runs, and then a run that reads nothing.
                type(area, "x");
                assertEquals("", model.input());
                ConsoleRun silent = run.startRun(null);
                type(area, "x");
                assertFalse(pane.type("x"));
                assertEquals("", model.input());
                assertEquals("", area.getPlainText(0));
                silent.finish();

                ConsoleRun asking = run.startRun(null, input);
                run.append("Name: ");
                type(area, "D");
                assertEquals("D", model.input());
                assertEquals("Name: D", area.getPlainText(0));
                assertEquals("it is not text of the console yet", "Name: ", run.text());
                assertEquals(TextPos.ofLeading(0, 7), area.getCaretPosition());
                // A command is not input.
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_TYPED, "c", "", KeyCode.UNDEFINED, false, true, false, false));
                assertEquals("D", model.input());
                type(area, "k");
                type(area, "e");
                // Edited where the caret is: in what is typed, and at its end from anywhere else.
                area.select(TextPos.ofLeading(0, 7));
                type(area, "u");
                assertEquals("Duke", model.input());
                assertEquals(TextPos.ofLeading(0, 8), area.getCaretPosition());
                area.select(TextPos.ofLeading(0, 2));
                type(area, "s");
                assertEquals("Dukes", model.input());
                assertEquals(TextPos.ofLeading(0, 11), area.getCaretPosition());
                key(area, KeyCode.BACK_SPACE);
                assertEquals("Duke", model.input());
                area.select(TextPos.ofLeading(0, 6));
                key(area, KeyCode.BACK_SPACE);
                assertEquals("the prompt is not what is typed", "Duke", model.input());
                key(area, KeyCode.DELETE);
                assertEquals("uke", model.input());
                type(area, "D");
                assertEquals("Duke", model.input());
                assertEquals(TextPos.ofLeading(0, 7), area.getCaretPosition());
                assertTrue(model.getParagraph(0).getPlainText().endsWith("Duke"));

                // Tab types a tab, and the keyboard stays in the text.
                area.requestFocus();
                key(area, KeyCode.TAB);
                assertEquals("D\tuke", model.input());
                assertTrue(area.isFocused());
                key(area, KeyCode.BACK_SPACE);
                assertEquals("Duke", model.input());

                // Output goes before what is being typed.
                run.append("wait\nAgain: ");
                assertEquals("Name: wait", area.getPlainText(0));
                assertEquals("Again: Duke", area.getPlainText(1));
                assertEquals(List.of(), read);

                key(area, KeyCode.ENTER);
                assertEquals(List.of("Duke\n"), read);
                assertEquals("", model.input());
                assertEquals("Name: wait\nAgain: Duke\n", run.text());
                List<ConsoleLines.Segment> line = model.segments(1);
                assertEquals(OutputKind.NORMAL, line.get(0).kind());
                assertEquals("Duke", line.get(1).text());
                assertEquals(OutputKind.INPUT, line.get(1).kind());
                assertTrue(model.inlineStyle(1, 1).contains("-fx-fill: -nbfx-output-input;"));
                assertEquals("the console follows what was entered", model.end(), area.getCaretPosition());

                // An empty line is a line; a paste enters its whole lines and leaves the rest to edit.
                key(area, KeyCode.ENTER);
                assertEquals(List.of("Duke\n", "\n"), read);
                assertTrue(pane.type("one\r\ntwo\nthr"));
                assertEquals(List.of("Duke\n", "\n", "one\n", "two\n"), read);
                assertEquals("thr", model.input());
                assertTrue(run.text(), run.text().endsWith("\none\ntwo\n"));

                // A filter shows the line being typed, whatever it has, and the count of lines is of the console's.
                model.setFilter(Pattern.compile("Again"));
                assertEquals(List.of("Again: Duke", "thr"), paragraphs(model));
                type(area, "ee");
                assertEquals(List.of("Again: Duke", "three"), paragraphs(model));
                model.setFilter(null);

                // Ctrl+D ends the input, with nothing typed only.
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.D, false, true, false, false));
                assertEquals(4, read.size());
                key(area, KeyCode.ENTER);
                Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.D, false, true, false, false));
                assertEquals(List.of("Duke\n", "\n", "one\n", "two\n", "three\n", "<end>"), read);

                // Clearing the console keeps what is being typed; the end of the run does not.
                type(area, "y");
                run.clear();
                assertEquals("y", area.getPlainText(0));
                assertEquals(1, area.getParagraphCount());
                assertEquals("", run.text());
                asking.finish();
                assertEquals("", model.input());
                assertEquals("", area.getPlainText(0));
                type(area, "z");
                key(area, KeyCode.ENTER);
                assertEquals("", model.input());
                assertEquals(6, read.size());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** Presses {@code code} in {@code area}, with no modifier. */
    private static void key(RichTextArea area, KeyCode code) {
        Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    /** Types {@code character} in {@code area}. */
    private static void type(RichTextArea area, String character) {
        Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false, false, false));
    }

    /** The style sheet of the view has a rule for every colour the model draws behind text by its class. */
    @Test
    public void everyColourBehindTextHasARule() throws Exception {
        String css;
        try (InputStream in = ConsoleTextModel.class.getResourceAsStream("output.css")) {
            css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (int index = 0; index < 16; index++) {
            String rule = ".output-console ." + ConsoleTextModel.backgroundClass(index)
                    + " { -fx-fill: " + AnsiStyle.token(index) + ";";
            assertTrue(rule, css.contains(rule));
        }
        for (OutputKind kind : OutputKind.values()) {
            String rule = ".output-console ." + ConsoleTextModel.backgroundClass(kind)
                    + " { -fx-fill: " + ConsoleTextModel.token(kind) + ";";
            assertTrue(rule, css.contains(rule));
        }
    }

    /** Every kind has its own theme token; the theme module's test checks that each has a default. */
    @Test
    public void everyKindHasAThemeToken() {
        Set<String> seen = new HashSet<>();
        for (OutputKind kind : OutputKind.values()) {
            String token = ConsoleTextModel.token(kind);
            assertTrue(token, token.startsWith("-nbfx-output-"));
            assertTrue(token, seen.add(token));
        }
    }

    @Test
    public void toolBarFollowsTheSelectedConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            assertTrue(view.rerunButton().isDisable());
            assertTrue(view.stopButton().isDisable());

            AtomicInteger reruns = new AtomicInteger();
            AtomicInteger stops = new AtomicInteger();
            ConsolePanel run = output.console("Run");
            run.setRerun(reruns::incrementAndGet);
            assertFalse(view.rerunButton().isDisable());
            assertTrue(view.stopButton().isDisable());

            // Running: it can be stopped, not started again.
            ConsoleRun first = run.startRun(stops::incrementAndGet);
            assertTrue(view.rerunButton().isDisable());
            assertFalse(view.stopButton().isDisable());
            view.stopButton().fire();
            assertEquals(1, stops.get());

            // The next run starts before the first one reports its end: Stop stays.
            ConsoleRun second = run.startRun(stops::incrementAndGet);
            first.finish();
            assertFalse(view.stopButton().isDisable());
            assertTrue(view.rerunButton().isDisable());

            second.finish();
            assertTrue(view.stopButton().isDisable());
            view.rerunButton().fire();
            assertEquals(1, reruns.get());

            // A run that cannot be stopped is still a run.
            ConsoleRun unstoppable = run.startRun(null);
            assertTrue(view.stopButton().isDisable());
            assertTrue(view.rerunButton().isDisable());
            unstoppable.finish();

            // Another console is selected: it has nothing to run again.
            output.console("Debug");
            assertTrue(view.rerunButton().isDisable());
            view.tabs().getSelectionModel().select(0);
            assertFalse(view.rerunButton().isDisable());
            return null;
        });
    }

    /** The actions of the tool behind a console: each enabled once the console has it, Re-run With not while it runs. */
    @Test
    public void theToolOfAConsoleGivesItsActions() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            assertTrue(view.rerunWithButton().isDisable());
            assertTrue(view.toolSettingsButton().isDisable());

            AtomicInteger asked = new AtomicInteger();
            AtomicInteger shown = new AtomicInteger();
            ConsoleModel build = output.console("Build");
            assertTrue(view.rerunWithButton().isDisable());
            assertTrue(view.toolSettingsButton().isDisable());
            build.setRerunWith(asked::incrementAndGet);
            build.setToolSettings(shown::incrementAndGet);
            assertFalse(view.rerunWithButton().isDisable());
            assertFalse(view.toolSettingsButton().isDisable());
            view.rerunWithButton().fire();
            view.toolSettingsButton().fire();
            assertEquals(1, asked.get());
            assertEquals(1, shown.get());

            // Running: the settings can be seen, the build not started again.
            ConsoleRun run = build.startRun(null);
            assertTrue(view.rerunWithButton().isDisable());
            assertFalse(view.toolSettingsButton().isDisable());
            run.finish();
            assertFalse(view.rerunWithButton().isDisable());

            // Another console has no tool behind it.
            output.console("Debug");
            assertTrue(view.rerunWithButton().isDisable());
            assertTrue(view.toolSettingsButton().isDisable());
            view.tabs().getSelectionModel().select(0);
            assertFalse(view.rerunWithButton().isDisable());

            // A closed console forgets them, with what they hold.
            output.close(build);
            assertNull(build.rerunWithProperty().get());
            assertNull(build.toolSettingsProperty().get());
            return null;
        });
    }

    @Test
    public void closingATabForgetsItsConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            ConsoleModel run = output.console("Run");
            run.append("first");
            assertTrue(view.tabs().isVisible());

            output.close(run);

            assertTrue(view.tabs().getTabs().isEmpty());
            assertFalse(view.tabs().isVisible());
            assertTrue(view.rerunButton().isDisable());

            output.console("Run").append("second");
            assertEquals(1, view.tabs().getTabs().size());
            assertEquals("second", ((ConsolePane) view.tabs().getTabs().get(0).getContent()).shownText());
            return null;
        });
    }

    /** One console: no inner tab header, and the Output tab is titled after the console, as NetBeans. */
    @Test
    public void aSingleConsoleIsNamedByTheOutputTab() throws Exception {
        PseudoClass single = PseudoClass.getPseudoClass("single");
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            assertEquals("Output", view.titleProperty().get());
            assertFalse(view.tabs().getPseudoClassStates().contains(single));

            ConsoleModel run = output.console("Run (mavenproject5)");
            assertEquals("Output - Run (mavenproject5)", view.titleProperty().get());
            assertTrue(view.tabs().getPseudoClassStates().contains(single));

            ConsoleModel build = output.console("Build (mavenproject5)");
            assertEquals("Output", view.titleProperty().get());
            assertFalse(view.tabs().getPseudoClassStates().contains(single));

            output.close(run);
            assertEquals("Output - Build (mavenproject5)", view.titleProperty().get());
            assertTrue(view.tabs().getPseudoClassStates().contains(single));

            output.close(build);
            assertEquals("Output", view.titleProperty().get());
            return null;
        });
    }

    /** The tab's own close button, as the user presses it, forgets the console as closing it any other way does. */
    @Test
    public void theTabCloseButtonForgetsTheConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 400, 300)));
            stage.show();
            ConsoleModel run = output.console("Run");
            run.setRerun(() -> {
            });
            output.console("Build");
            try {
                view.applyCss();
                view.layout();
                Tab tab = view.tabs().getTabs().get(0);
                ConsolePane pane = (ConsolePane) tab.getContent();
                Node close = view.tabs().lookupAll(".tab").stream()
                        .filter(header -> header.lookup(".tab-label") instanceof Labeled label
                                && "Run".equals(label.getText()))
                        .map(header -> header.lookup(".tab-close-button"))
                        .findFirst().orElseThrow();
                for (EventType<MouseEvent> type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
                    Event.fireEvent(close, new MouseEvent(type, 2, 2, 2, 2, MouseButton.PRIMARY, 1,
                            false, false, false, false, type == MouseEvent.MOUSE_PRESSED, false, false,
                            false, false, false, null));
                }

                assertEquals(1, view.tabs().getTabs().size());
                assertEquals("Build", view.tabs().getTabs().get(0).getText());
                assertEquals(List.of(output.console("Build")), output.consoles());
                assertNull(run.rerunProperty().get());
                // The closed console is no longer shown: what its activity still writes goes nowhere.
                run.append("late");
                assertEquals("", pane.shownText());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /**
     * The view shows the platform's consoles whatever the Lookup holds as the console service -
     * nothing yet, or somebody else's - and whenever it is created.
     */
    @Test
    public void theViewDoesNotDependOnTheServiceInTheLookup() throws Exception {
        String name = "OutputViewTest-" + System.nanoTime();
        try {
            MockLookup.setInstances();
            OutputView view = JavaFxTestSupport.onFx(() -> (OutputView) new OutputViewProvider().getView());
            MockLookup.setInstances((OutputConsole) (id, consoleName) -> {
                throw new AssertionError("the view must not ask a foreign service for consoles");
            });

            JavaFxTestSupport.onFx(() -> {
                ConsoleModel console = ConsoleRegistry.getDefault().console(name);
                console.append("platform console");
                Tab tab = view.tabs().getTabs().stream()
                        .filter(candidate -> name.equals(candidate.getText()))
                        .findFirst().orElseThrow();
                assertEquals("platform console", ((ConsolePane) tab.getContent()).shownText());
                ConsoleRegistry.getDefault().close(console);
                return null;
            });
        } finally {
            MockLookup.setInstances();
        }
    }

    /** A new theme on the scene rebuilds the paragraphs, whose colours the area resolved under the old one. */
    @Test
    public void aThemeSwitchRestylesTheText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            Scene scene = themed(new Scene(view, 400, 300));
            stage.setScene(scene);
            stage.show();
            output.console("Run").append("some output");
            ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
            AtomicInteger restyles = new AtomicInteger();
            pane.textArea().getModel().addListener(change -> {
                if (!change.isEdit()) {
                    restyles.incrementAndGet();
                }
            });
            try {
                scene.getProperties().put(ThemeManager.SCENE_THEME_PROPERTY, "file:/theme/dark.css");
                assertEquals(1, restyles.get());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** The tool bar icons have a drawing for dark themes next to the one for light themes. */
    @Test
    public void toolBarIconsAreThemed() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            OutputView view = new OutputView(new ConsoleRegistry(), new OutputSettings());

            assertEquals(4, view.toolBarButtons().size());
            for (Button button : view.toolBarButtons()) {
                assertTrue(button.getGraphic() instanceof ThemedImageView);
                ThemedImageView icon = (ThemedImageView) button.getGraphic();
                assertNotNull(icon.getLightImage());
                assertNotNull("no dark drawing for " + button.getTooltip().getText(), icon.getDarkImage());
                assertNotEquals(icon.getLightImage().getUrl(), icon.getDarkImage().getUrl());
            }
            return null;
        });
    }

    /** Save As writes the whole console text, off the JavaFX Application Thread. */
    @Test
    public void saveAsWritesTheConsoleText() throws Exception {
        Path file = Files.createTempFile("nbfx-output", ".txt");
        try {
            RequestProcessor.Task task = JavaFxTestSupport.onFx(() -> {
                ConsoleRegistry output = new ConsoleRegistry();
                OutputView view = new OutputView(output, new OutputSettings());
                output.console("Run").append("run:\nBUILD SUCCESSFUL\n");
                return ((ConsolePane) view.tabs().getTabs().get(0).getContent()).saveTo(file);
            });
            task.waitFinished();

            assertEquals("run:\nBUILD SUCCESSFUL\n", Files.readString(file));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** Focus in the console text marks the tab pane active, as focus on its tab header does. */
    @Test
    public void focusInTheTextMarksTheTabsActive() throws Exception {
        PseudoClass active = PseudoClass.getPseudoClass("active");
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Button elsewhere = new Button();
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(new VBox(elsewhere, view), 400, 300)));
            stage.show();
            output.console("Run").append("some output");
            ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
            try {
                elsewhere.requestFocus();
                assertFalse(view.tabs().getPseudoClassStates().contains(active));

                pane.textArea().requestFocus();
                assertTrue(pane.textArea().isFocused());
                assertTrue(view.tabs().getPseudoClassStates().contains(active));

                elsewhere.requestFocus();
                assertFalse(view.tabs().getPseudoClassStates().contains(active));
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** The keys of NetBeans' Output window, with the platform's shortcut modifier. */
    @Test
    public void keysActOnTheConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputSettings settings = new OutputSettings();
            OutputView view = new OutputView(output, settings);
            ConsolePanel run = output.console("Run");
            run.append("some output");
            ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();

            press(pane, KeyCode.R);
            assertTrue(settings.wrapTextProperty().get());
            assertTrue(pane.textArea().isWrapText());

            press(pane, KeyCode.UP);
            assertEquals(OutputSettings.DEFAULT_FONT_SIZE + 1, settings.fontSizeProperty().get(), 0);
            press(pane, KeyCode.DOWN);
            assertEquals(OutputSettings.DEFAULT_FONT_SIZE, settings.fontSizeProperty().get(), 0);

            press(pane, KeyCode.L);
            assertEquals("", run.text());
            assertEquals("", pane.shownText());

            press(pane, KeyCode.F4);
            assertTrue(view.tabs().getTabs().isEmpty());
            return null;
        });
    }

    /** The shortcuts are the keymap's: a shortcut the user changed replaces the default one. */
    @Test
    public void keysFollowTheKeymap() throws Exception {
        Map<String, KeyCombination> overrides = new HashMap<>();
        MockLookup.setInstances(new KeyMap() {
            @Override
            public KeyCombination accelerator(String actionId, KeyCombination defaultAccelerator) {
                return overrides.containsKey(actionId) ? overrides.get(actionId) : defaultAccelerator;
            }

            @Override
            public void setAccelerator(String actionId, KeyCombination accelerator) {
                overrides.put(actionId, accelerator);
            }

            @Override
            public void reset(String actionId) {
                overrides.remove(actionId);
            }

            @Override
            public Map<String, KeyCombination> overrides() {
                return overrides;
            }
        });
        try {
            JavaFxTestSupport.onFx(() -> {
                ConsoleRegistry output = new ConsoleRegistry();
                OutputSettings settings = new OutputSettings();
                OutputView view = new OutputView(output, settings);
                output.console("Run").append("some output");
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();

                overrides.put(OutputCommands.WRAP_TEXT.getId(), new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
                press(pane, KeyCode.R);
                assertFalse(settings.wrapTextProperty().get());
                press(pane, KeyCode.W);
                assertTrue(settings.wrapTextProperty().get());

                // The user removed the shortcut.
                overrides.put(OutputCommands.CLEAR.getId(), null);
                press(pane, KeyCode.L);
                assertEquals("some output", pane.shownText());
                return null;
            });
        } finally {
            MockLookup.setInstances();
        }
    }

    /** The commands the Keymap options list act on the console that has the focus, and only then. */
    @Test
    public void commandsActOnTheFocusedConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Button elsewhere = new Button();
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(new VBox(elsewhere, view), 400, 300)));
            stage.show();
            ConsolePanel run = output.console("Run");
            run.append("some output");
            ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
            try {
                assertTrue(new OutputCommandsProvider().createCommands().containsAll(OutputCommands.all()));

                elsewhere.requestFocus();
                assertTrue(OutputCommands.CLEAR.isDisabled());
                OutputCommands.CLEAR.run();
                assertEquals("some output", run.text());

                pane.textArea().requestFocus();
                assertFalse(OutputCommands.CLEAR.isDisabled());
                OutputCommands.CLEAR.run();
                assertEquals("", run.text());

                OutputCommands.CLOSE.run();
                assertTrue(view.tabs().getTabs().isEmpty());
                assertTrue(OutputCommands.CLOSE.isDisabled());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    /** Gives the scene the theme, as the application does: output.css only names theme tokens. */
    private static Scene themed(Scene scene) {
        ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
        assertNotNull("ThemeManager service", manager);
        manager.attach(scene);
        return scene;
    }

    /** Presses {@code code} with the shortcut modifier, whichever key the platform uses for it. */
    private static void press(ConsolePane pane, KeyCode code) {
        boolean meta = new KeyCodeCombination(code, KeyCombination.SHORTCUT_DOWN)
                .match(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, true));
        Event.fireEvent(pane.textArea(),
                new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, !meta, false, meta));
    }

    @Test
    public void fontSizeAndWrapAreSharedByTheConsoles() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            OutputSettings settings = new OutputSettings();
            settings.fontSizeProperty().set(OutputSettings.MAX_FONT_SIZE - 1);

            settings.largerFont();
            settings.largerFont();
            assertEquals(OutputSettings.MAX_FONT_SIZE, settings.fontSizeProperty().get(), 0);

            settings.fontSizeProperty().set(OutputSettings.MIN_FONT_SIZE);
            settings.smallerFont();
            assertEquals(OutputSettings.MIN_FONT_SIZE, settings.fontSizeProperty().get(), 0);
            assertEquals("the preferences follow nbfx.<capability>.<key>", "nbfx/output", OutputSettings.NODE);
            return null;
        });
    }

    /**
     * The tabs of the consoles are a {@code ViewTabPane}, which is tested by itself: here, that the
     * view it is in is no smaller for it than the console shown, and follows what that needs.
     */
    @Test
    public void theViewIsNoSmallerThanTheConsoleOfItsSelectedTabUnderTheHeaderOfItsTabs() throws Exception {
        ConsoleRegistry output = JavaFxTestSupport.onFx(ConsoleRegistry::new);
        OutputView view = JavaFxTestSupport.onFx(() -> new OutputView(output, new OutputSettings()));
        SplitPane split = JavaFxTestSupport.onFx(() -> {
            // As it is docked: under what is above it, with a divider that can be dragged down.
            SplitPane docked = new SplitPane(new StackPane(), view);
            docked.setOrientation(Orientation.VERTICAL);
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(docked, 900, 600)));
            stage.show();
            return docked;
        });
        JavaFxTestSupport.onFx(() -> {
            // With no console the tabs are hidden, and take no room: not that of their header.
            // The view is as small as what it says instead.
            split.applyCss();
            split.layout();
            assertFalse(view.tabs().isVisible());
            assertFalse(view.tabs().isManaged());
            assertEquals(view.emptyLabel().minHeight(-1), view.minHeight(-1), 1);
            assertEquals(view.emptyLabel().minWidth(-1), view.minWidth(-1), 1);

            output.console("Build").append("compiling\n");
            assertTrue(view.tabs().isManaged());
            assertFalse(view.emptyLabel().isManaged());
            split.applyCss();
            split.layout();
            Region build = (Region) view.tabs().getSelectionModel().getSelectedItem().getContent();
            double console = build.minHeight(-1);
            assertTrue(console + "", console > 0);
            // One console: the header of its tab is hidden, and not counted.
            assertEquals(0, header(view), 0.5);
            assertEquals(console, view.minHeight(-1), 0.5);
            // Beside the tool bar, in the width.
            assertEquals(view.getLeft().minWidth(-1) + build.minWidth(-1), view.minWidth(-1), 0.5);

            // Two: each under the header of the tabs, which is there by now.
            output.console("Run").append("run:\n");
            split.applyCss();
            split.layout();
            Region run = (Region) view.tabs().getSelectionModel().getSelectedItem().getContent();
            double header = header(view);
            assertTrue(header + "", header > 0);
            double least = view.tabs().getInsets().getTop() + header + run.minHeight(-1);
            assertEquals(least, view.minHeight(-1), 1);
            // The divider dragged to the end leaves the view that much, and the console its own.
            split.setDividerPositions(0.999);
            split.layout();
            assertTrue(view.getHeight() + "", view.getHeight() >= least - 1 && view.getHeight() < least + 12);
            assertTrue(run.getHeight() + "", run.getHeight() >= run.minHeight(-1) - 0.5);

            // Another tab is measured by what it shows.
            build.setMinHeight(90);
            assertEquals(least, view.minHeight(-1), 1);
            view.tabs().getSelectionModel().select(0);
            assertEquals(view.tabs().getInsets().getTop() + header + 90, view.minHeight(-1), 1);
            // And the console shown that comes to need more where it is, a step later.
            build.setMinHeight(150);
        });
        JavaFxTestSupport.onFx(() -> { });
        double grown = JavaFxTestSupport.onFx(() -> view.tabs().getInsets().getTop() + header(view) + 150);
        assertEquals(grown, JavaFxTestSupport.onFx(() -> view.minHeight(-1)), 1);
        // With nothing laid out by hand: the split is told, and makes the room.
        for (int i = 0; i < 100 && JavaFxTestSupport.onFx(view::getHeight) < grown - 1; i++) {
            Thread.sleep(30);
        }
        assertTrue(JavaFxTestSupport.onFx(view::getHeight) + "", JavaFxTestSupport.onFx(view::getHeight) >= grown - 1);
    }

    @Test
    public void withNoConsoleTheViewSaysSoAndHasNoToolBar() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputView view = new OutputView(output, new OutputSettings());
            Stage stage = new Stage();
            stage.setScene(themed(new Scene(view, 400, 300)));
            stage.show();
            view.applyCss();
            view.layout();

            // As the Search and Usages views with nothing to show: no tool bar, which acts on a console.
            assertNull(view.getLeft());
            view.toolBarButtons().forEach(button -> assertNull(button.getScene()));
            assertTrue(view.emptyLabel().isVisible());
            assertEquals("No output", view.emptyLabel().getText());
            // Nothing in the empty view is a stop of the keyboard: there is nothing to act on.
            assertTrue(view.lookupAll("*").stream().noneMatch(node -> node.isFocusTraversable()
                    && node.isVisible() && node.getParent() != null && node.getParent().isVisible()
                    && treeVisible(node)));
            assertFalse(view.tabs().isVisible());
            assertEquals("Output", view.titleProperty().get());
            // Drawn on what it is docked in, as those two are: not on the canvas of the tool bar.
            assertTrue(view.getBackground() == null || view.getBackground().getFills().stream()
                    .allMatch(fill -> fill.getFill().equals(javafx.scene.paint.Color.TRANSPARENT)));

            // With a console, the tool bar is beside it, and nothing is said in its place.
            ConsoleModel run = output.console("Run");
            view.applyCss();
            view.layout();
            assertNotNull(view.getLeft());
            view.toolBarButtons().forEach(button -> assertNotNull(button.getScene()));
            assertFalse(view.emptyLabel().isVisible());
            assertTrue(view.tabs().isVisible());
            assertTrue(view.getLeft().getLayoutBounds().getWidth() > 0);
            assertTrue(view.getBackground().getFills().stream()
                    .noneMatch(fill -> fill.getFill().equals(javafx.scene.paint.Color.TRANSPARENT)));

            // And closed again, the last one: as before there was any.
            output.close(run);
            view.applyCss();
            view.layout();
            assertNull(view.getLeft());
            assertTrue(view.emptyLabel().isVisible());
            assertFalse(view.tabs().isVisible());
        });
    }

    /** How high the header of the tabs of the consoles is; none while it is hidden. */
    private static double header(OutputView view) {
        Node header = view.tabs().lookup(".tab-header-area");
        return header == null ? 0 : header.prefHeight(-1);
    }

    private static void assertSame(Object expected, Object actual) {
        org.junit.Assert.assertSame(expected, actual);
    }

    private static boolean treeVisible(javafx.scene.Node node) {
        for (javafx.scene.Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }
}
