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
package org.netbeans.modules.nbfx.platform.editor.codearea;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.beans.InvalidationListener;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.EditorMark;
import org.netbeans.api.nbfx.editor.EditorMark.Kind;
import org.netbeans.api.nbfx.editor.EditorMarks;
import org.netbeans.api.nbfx.editor.LineDecoration;
import org.netbeans.api.nbfx.editor.MarkedDecoration;
import org.netbeans.api.nbfx.editor.SourceContext;
import org.netbeans.api.nbfx.editor.TokenCategory;
import org.netbeans.modules.nbfx.platform.editor.codearea.ErrorStripe.Slot;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.netbeans.spi.nbfx.editor.BaseLexDecorationProcessor;
import org.netbeans.spi.nbfx.editor.BaseSyntaxDecorator;
import org.netbeans.spi.nbfx.editor.SyntaxDecoratorFactory;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verifies the strip of marks at the right edge of an editor: where the marks are placed and
 * which show as one, what the square on top says, what a click and the keys do, on the headless
 * JavaFX toolkit; that an editor has the strip, a preview has none, and a view can hide it; and
 * that each editor of a split has its own, of the same marks and of the same analysis.
 */
public class ErrorStripeTest {

    private static final double EPSILON = 1e-6;

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    // --- Placement -------------------------------------------------------------------------------

    @Test
    public void aMarkIsPlacedByWhereItsLineIsInTheWholeText() {
        CodeTextModel model = model(100);
        EditorMark top = mark(model, 0, 0, Kind.ERROR, "top");
        EditorMark middle = mark(model, 50, 50, Kind.WARNING, "middle");
        EditorMark bottom = mark(model, 99, 99, Kind.ERROR, "bottom");

        List<Slot> slots = ErrorStripe.place(List.of(top, middle, bottom), 100, 400);
        assertEquals(3, slots.size());
        assertEquals(0, slots.get(0).y(), EPSILON);
        assertEquals(200, slots.get(1).y(), EPSILON);
        assertEquals(396, slots.get(2).y(), EPSILON);
        for (Slot slot : slots) {
            assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slot.height(), EPSILON);
        }
        assertEquals(Kind.WARNING, slots.get(1).kind());
        assertEquals(List.of(middle), slots.get(1).marks());
    }

    @Test
    public void aMarkOfOneLineOfALongTextIsHighEnoughToBeHit() {
        CodeTextModel model = model(10);
        // One line of ten thousand would be a twenty-fifth of a pixel.
        List<Slot> slots = ErrorStripe.place(List.of(mark(model, 5, 5, Kind.ERROR, "e")), 10_000, 400);
        assertEquals(1, slots.size());
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slots.getFirst().height(), EPSILON);
    }

    @Test
    public void aMarkOfManyLinesIsAsHighAsTheyAre() {
        CodeTextModel model = model(100);
        EditorMark block = mark(model, 25, 49, Kind.WARNING, "a long one");

        List<Slot> slots = ErrorStripe.place(List.of(block), 100, 400);
        assertEquals(1, slots.size());
        assertEquals(100, slots.getFirst().y(), EPSILON);
        assertEquals(100, slots.getFirst().height(), EPSILON);
    }

    @Test
    public void aMarkThatEndsWhereALineStartsIsNotPlacedOnThatLine() {
        // 100 lines in 400px: a line for each place.
        CodeTextModel model = model(100);
        EditorMark toLineStart = new EditorMark(model.getMarker(TextPos.ofLeading(10, 0)),
                model.getMarker(TextPos.ofLeading(11, 0)), Kind.ERROR, "the whole of a line");
        EditorMark intoTheLine = new EditorMark(model.getMarker(TextPos.ofLeading(50, 0)),
                model.getMarker(TextPos.ofLeading(51, 1)), Kind.ERROR, "and some of the next");

        List<Slot> slots = ErrorStripe.place(List.of(toLineStart, intoTheLine), 100, 400);

        assertEquals(2, slots.size());
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slots.get(0).height(), 0);
        assertEquals(2 * ErrorStripe.MIN_MARK_HEIGHT, slots.get(1).height(), 0);
    }

    @Test
    public void theMarksThatFallInTheSamePlaceShowAsOneOfTheMostSevereKind() {
        CodeTextModel model = model(1000);
        // A thousand lines in four hundred pixels: a place of four pixels is ten lines.
        EditorMark match = mark(model, 500, 500, Kind.SEARCH_MATCH, null);
        EditorMark warning = mark(model, 503, 503, Kind.WARNING, "w");
        EditorMark error = mark(model, 507, 507, Kind.ERROR, "first error");
        EditorMark other = mark(model, 509, 509, Kind.ERROR, "second error");
        EditorMark next = mark(model, 510, 510, Kind.OCCURRENCE, null);

        List<Slot> slots = ErrorStripe.place(List.of(match, warning, error, other, next), 1000, 400);
        assertEquals(2, slots.size());
        Slot merged = slots.get(0);
        assertEquals(200, merged.y(), EPSILON);
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, merged.height(), EPSILON);
        assertEquals(Kind.ERROR, merged.kind());
        assertEquals(List.of(match, warning, error, other), merged.marks());
        // A click goes to the first of the most severe.
        assertSame(error, merged.target());

        assertEquals(204, slots.get(1).y(), EPSILON);
        assertEquals(Kind.OCCURRENCE, slots.get(1).kind());
        assertSame(next, slots.get(1).target());
    }

    @Test
    public void aMarkOverAnotherIsCutWhereTheOtherIs() {
        CodeTextModel model = model(100);
        EditorMark block = mark(model, 0, 29, Kind.WARNING, "block");
        EditorMark inside = mark(model, 10, 10, Kind.ERROR, "inside");

        List<Slot> slots = ErrorStripe.place(List.of(block, inside), 100, 400);
        assertEquals(3, slots.size());
        assertEquals(List.of(Kind.WARNING, Kind.ERROR, Kind.WARNING), slots.stream().map(Slot::kind).toList());
        assertEquals(0, slots.get(0).y(), EPSILON);
        assertEquals(40, slots.get(0).height(), EPSILON);
        assertEquals(40, slots.get(1).y(), EPSILON);
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slots.get(1).height(), EPSILON);
        assertEquals(List.of(block, inside), slots.get(1).marks());
        assertEquals(44, slots.get(2).y(), EPSILON);
        assertEquals(76, slots.get(2).height(), EPSILON);
    }

    @Test
    public void theMarksOfATextSeenWholeAreBesideTheirLines() {
        CodeTextModel model = model(20);
        EditorMark first = mark(model, 0, 0, Kind.WARNING, "first");
        EditorMark tenth = mark(model, 9, 9, Kind.OCCURRENCE, null);
        EditorMark block = mark(model, 15, 17, Kind.ERROR, "three lines");

        // Twenty lines of sixteen pixels, from four down, in four hundred: seen whole.
        List<Slot> slots = ErrorStripe.place(List.of(first, tenth, block), 20, 400, 16, 4);
        assertEquals(3, slots.size());
        // In the middle of its line, and as high as a place, not as a twentieth of the strip.
        assertEquals(12, slots.get(0).y(), EPSILON);
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slots.get(0).height(), EPSILON);
        assertEquals(156, slots.get(1).y(), EPSILON);
        assertEquals(ErrorStripe.MIN_MARK_HEIGHT, slots.get(1).height(), EPSILON);
        // From the middle of its first line to that of its last.
        assertEquals(252, slots.get(2).y(), EPSILON);
        assertEquals(36, slots.get(2).height(), EPSILON);

        // A line that starts above the strip is at its top.
        assertEquals(0, ErrorStripe.place(List.of(first), 20, 400, 16, -12).getFirst().y(), EPSILON);

        // Too many lines to be seen whole: by where they are in the whole of the text.
        List<Slot> long1 = ErrorStripe.place(List.of(tenth), 26, 400, 16, 4);
        assertEquals(ErrorStripe.place(List.of(tenth), 26, 400).getFirst().y(), long1.getFirst().y(), EPSILON);
        assertEquals(144, long1.getFirst().y(), EPSILON);
        // And so when the height of a line is not known.
        assertEquals(188, ErrorStripe.place(List.of(tenth), 20, 400, 0, 4).getFirst().y(), EPSILON);
    }

    @Test
    public void nothingIsPlacedWithoutMarksOrWithoutRoom() {
        CodeTextModel model = model(10);
        EditorMark mark = mark(model, 5, 5, Kind.ERROR, "e");
        assertTrue(ErrorStripe.place(List.of(), 10, 400).isEmpty());
        assertTrue(ErrorStripe.place(List.of(mark), 10, 0).isEmpty());
        assertTrue(ErrorStripe.place(List.of(mark), 10, 3).isEmpty());

        // A text said to be shorter than where the mark is: at the end, not past it.
        List<Slot> slots = ErrorStripe.place(List.of(mark), 3, 400);
        assertEquals(1, slots.size());
        assertTrue(slots.getFirst().y() + slots.getFirst().height() <= 400 + EPSILON);
        assertEquals(1, ErrorStripe.place(List.of(mark), 0, 400).size());
    }

    // --- What it says ----------------------------------------------------------------------------

    @Test
    public void aPlaceSaysTheMessageOfItsMarkOrHowManyItHas() {
        CodeTextModel model = model(10);
        assertEquals("cannot find symbol",
                ErrorStripe.describe(slot(mark(model, 1, 1, Kind.ERROR, "cannot find symbol"))));
        assertEquals("1 search match", ErrorStripe.describe(slot(mark(model, 1, 1, Kind.SEARCH_MATCH, null))));
        assertEquals("1 occurrence", ErrorStripe.describe(slot(mark(model, 1, 1, Kind.OCCURRENCE, null))));
        assertEquals("2 errors, 1 warning, 3 search matches, 2 occurrences", ErrorStripe.describe(slot(
                mark(model, 1, 1, Kind.OCCURRENCE, null), mark(model, 1, 1, Kind.SEARCH_MATCH, null),
                mark(model, 1, 1, Kind.ERROR, "a"), mark(model, 2, 2, Kind.SEARCH_MATCH, null),
                mark(model, 2, 2, Kind.WARNING, "b"), mark(model, 2, 2, Kind.ERROR, "c"),
                mark(model, 3, 3, Kind.SEARCH_MATCH, null), mark(model, 3, 3, Kind.OCCURRENCE, null))));
    }

    @Test
    public void theSquareSaysHowManyErrorsAndWarningsThereAre() {
        assertEquals("No errors or warnings", ErrorStripe.describeStatus(0, 0));
        assertEquals("1 error", ErrorStripe.describeStatus(1, 0));
        assertEquals("3 warnings", ErrorStripe.describeStatus(0, 3));
        assertEquals("2 errors, 1 warning", ErrorStripe.describeStatus(2, 1));
    }

    // --- The strip -------------------------------------------------------------------------------

    @Test
    public void theSquareOfATextBeingAnalysedDoesNotSayItIsClean() throws Exception {
        CodeTextModel model = model(100);
        Marks marks = new Marks();
        ErrorStripe[] made = new ErrorStripe[1];
        JavaFxTestSupport.onFx(() -> {
            // A file just opened: its analysis has started and found nothing yet.
            marks.analyzing(true);
            ErrorStripe stripe = new ErrorStripe(marks, model::size, _ -> { });
            made[0] = stripe;
            show(stripe);
            assertTrue(stripe.status().getStyleClass().contains("analyzing"));
            assertFalse(stripe.status().getStyleClass().contains("clean"));
            assertEquals("Looking for errors and warnings\u2026", stripe.status().getAccessibleText());
            // The analysis ends with nothing found.
            marks.analyzing(false);
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            assertTrue(stripe.status().getStyleClass().contains("clean"));
            assertFalse(stripe.status().getStyleClass().contains("analyzing"));
            assertEquals("No errors or warnings", stripe.status().getAccessibleText());
            // The text is edited: analysed again, and not known to be clean until that ends.
            marks.analyzing(true);
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            assertTrue(stripe.status().getStyleClass().contains("analyzing"));
            // What was found before is still told while the text is analysed again.
            marks.set(mark(model, 10, 10, Kind.ERROR, "e"));
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            // In its colour, and said to be looked for again: the count may be of the text as it was.
            assertTrue(stripe.status().getStyleClass().contains("error"));
            assertFalse(stripe.status().getStyleClass().contains("analyzing"));
            assertEquals("1 error. Looking again\u2026", stripe.status().getAccessibleText());
            assertEquals(stripe.status().getAccessibleText(), tooltipOf(stripe.status()));
            // The analysis ends with the same error.
            marks.analyzing(false);
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            assertTrue(stripe.status().getStyleClass().contains("error"));
            assertEquals("1 error", stripe.status().getAccessibleText());
            assertEquals("1 error", tooltipOf(stripe.status()));
            // Search matches and occurrences are not what the analysis is for.
            marks.analyzing(true);
            marks.set(mark(model, 40, 40, Kind.SEARCH_MATCH, null));
        });
        JavaFxTestSupport.onFx(() -> {
            assertTrue(made[0].status().getStyleClass().contains("analyzing"));
            assertEquals("Looking for errors and warnings\u2026", made[0].status().getAccessibleText());
            made[0].dispose();
        });
    }

    @Test
    public void theSquareSaysThatWhatWasFoundIsBeingLookedForAgain() {
        assertEquals("Looking for errors and warnings\u2026", ErrorStripe.describeStatus(0, 0, true));
        assertEquals("1 error. Looking again\u2026", ErrorStripe.describeStatus(1, 0, true));
        assertEquals("2 errors, 3 warnings. Looking again\u2026", ErrorStripe.describeStatus(2, 3, true));
        assertEquals("1 warning. Looking again\u2026", ErrorStripe.describeStatus(0, 1, true));
        assertEquals("No errors or warnings", ErrorStripe.describeStatus(0, 0, false));
        assertEquals("2 errors, 3 warnings", ErrorStripe.describeStatus(2, 3, false));
    }

    @Test
    public void theStripShowsTheMarksAndTheSquareAgreesWithThem() throws Exception {
        CodeTextModel model = model(100);
        Marks marks = new Marks();
        List<EditorMark> chosen = new ArrayList<>();
        ErrorStripe[] made = new ErrorStripe[1];
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = new ErrorStripe(marks, model::size, chosen::add);
            made[0] = stripe;
            show(stripe);
            assertTrue(stripe.markNodes().isEmpty());
            assertTrue(stripe.status().getStyleClass().contains("clean"));
            // The square is there to be seen: it has a size of its own.
            Region square = (Region) stripe.status().getChildrenUnmodifiable().getFirst();
            assertTrue(square.getWidth() >= 6);
            assertTrue(square.getHeight() >= 6);
            assertEquals("No errors or warnings", stripe.status().getAccessibleText());

            marks.set(mark(model, 10, 10, Kind.WARNING, "unused"),
                    mark(model, 40, 40, Kind.SEARCH_MATCH, null),
                    mark(model, 80, 80, Kind.OCCURRENCE, null));
        });
        // The marks that became others are shown soon, not at once.
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            List<Region> nodes = stripe.markNodes();
            assertEquals(3, nodes.size());
            assertTrue(nodes.get(0).getStyleClass().containsAll(List.of("error-stripe-mark", "warning")));
            assertTrue(nodes.get(1).getStyleClass().contains("search-match"));
            assertTrue(nodes.get(2).getStyleClass().contains("occurrence"));
            assertEquals("Line 11: unused", nodes.get(0).getAccessibleText());
            assertEquals("Line 41: 1 search match", nodes.get(1).getAccessibleText());
            assertTrue(stripe.status().getStyleClass().contains("warning"));
            assertFalse(stripe.status().getStyleClass().contains("clean"));
            assertEquals("1 warning", stripe.status().getAccessibleText());

            // Placed over the height under the square, by their lines.
            stripe.applyCss();
            stripe.layout();
            double height = nodes.get(0).getParent().getLayoutBounds().getHeight();
            assertTrue(height > 100);
            assertEquals(stripe.slots().get(0).y(), nodes.get(0).getLayoutY(), EPSILON);
            assertTrue(nodes.get(0).getLayoutY() < nodes.get(1).getLayoutY());
            assertTrue(nodes.get(1).getLayoutY() < nodes.get(2).getLayoutY());
            assertTrue(nodes.get(2).getLayoutY() + nodes.get(2).getHeight() <= height + EPSILON);
            assertEquals(ErrorStripe.MIN_MARK_HEIGHT, nodes.get(0).getHeight(), 1);

            marks.set(mark(model, 10, 10, Kind.WARNING, "unused"), mark(model, 20, 20, Kind.ERROR, "e"),
                    mark(model, 30, 30, Kind.ERROR, "f"));
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = made[0];
            assertTrue(stripe.status().getStyleClass().contains("error"));
            assertFalse(stripe.status().getStyleClass().contains("warning"));
            assertEquals("2 errors, 1 warning", stripe.status().getAccessibleText());

            // Once disposed of, it follows the marks no more.
            stripe.dispose();
            marks.set();
        });
        JavaFxTestSupport.onFx(() -> assertEquals(3, made[0].markNodes().size()));
    }

    @Test
    public void aClickOnAMarkOrOnTheSquareGoesToTheText() throws Exception {
        CodeTextModel model = model(100);
        EditorMark warning = mark(model, 10, 10, Kind.WARNING, "w");
        EditorMark match = mark(model, 50, 50, Kind.SEARCH_MATCH, null);
        EditorMark error = mark(model, 50, 50, Kind.ERROR, "e");
        EditorMark last = mark(model, 90, 90, Kind.ERROR, "last");
        Marks marks = new Marks();
        marks.set(warning, match, error, last);
        List<EditorMark> chosen = new ArrayList<>();
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = new ErrorStripe(marks, model::size, chosen::add);
            show(stripe);
            stripe.refresh();
            List<Region> nodes = stripe.markNodes();
            assertEquals(3, nodes.size());

            click(nodes.get(0), MouseButton.PRIMARY);
            assertEquals(List.of(warning), chosen);
            // Where a search match and an error are one, to the error.
            click(nodes.get(1), MouseButton.PRIMARY);
            assertEquals(List.of(warning, error), chosen);
            click(nodes.get(2), MouseButton.SECONDARY);
            assertEquals(2, chosen.size());

            // The square: to the first of the errors, though a warning comes before.
            click(stripe.status(), MouseButton.PRIMARY);
            assertEquals(List.of(warning, error, error), chosen);

            // With warnings alone, to the first of them; with neither, nowhere.
            marks.set(match, warning);
            click(stripe.status(), MouseButton.PRIMARY);
            assertSame(warning, chosen.getLast());
            marks.set(match);
            int before = chosen.size();
            click(stripe.status(), MouseButton.PRIMARY);
            assertEquals(before, chosen.size());
        });
    }

    @Test
    public void theKeysGoThroughTheMarksFromTheSquare() throws Exception {
        CodeTextModel model = model(100);
        EditorMark warning = mark(model, 10, 10, Kind.WARNING, "w");
        EditorMark error = mark(model, 50, 50, Kind.ERROR, "e");
        Marks marks = new Marks();
        marks.set(warning, error);
        List<EditorMark> chosen = new ArrayList<>();
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = new ErrorStripe(marks, model::size, chosen::add);
            Scene scene = show(stripe);
            stripe.refresh();
            List<Region> nodes = stripe.markNodes();
            assertEquals(2, nodes.size());
            // The strip is one stop: the square, not each of its marks.
            assertTrue(stripe.status().isFocusTraversable());
            assertFalse(nodes.get(0).isFocusTraversable());
            // And the square says how the marks are reached from it.
            assertTrue(stripe.status().getAccessibleHelp().contains("arrow keys"));

            stripe.status().requestFocus();
            assertSame(stripe.status(), scene.getFocusOwner());
            press(stripe.status(), KeyCode.ENTER);
            assertEquals(List.of(error), chosen);

            press(stripe.status(), KeyCode.DOWN);
            assertSame(nodes.get(0), scene.getFocusOwner());
            press(nodes.get(0), KeyCode.SPACE);
            assertEquals(List.of(error, warning), chosen);
            press(nodes.get(0), KeyCode.DOWN);
            assertSame(nodes.get(1), scene.getFocusOwner());
            // The last one: no further.
            press(nodes.get(1), KeyCode.DOWN);
            assertSame(nodes.get(1), scene.getFocusOwner());
            press(nodes.get(1), KeyCode.ENTER);
            assertEquals(List.of(error, warning, error), chosen);

            // Shown again, the mark at the place of the one that had the focus has it.
            stripe.refresh();
            assertSame(stripe.markNodes().get(1), scene.getFocusOwner());
            marks.set(warning);
            stripe.refresh();
            assertSame(stripe.markNodes().get(0), scene.getFocusOwner());

            press(stripe.markNodes().get(0), KeyCode.UP);
            assertSame(stripe.status(), scene.getFocusOwner());
            press(stripe.status(), KeyCode.UP);
            assertSame(stripe.status(), scene.getFocusOwner());

            // With no marks left, the square has it.
            press(stripe.status(), KeyCode.DOWN);
            marks.set();
            stripe.refresh();
            assertSame(stripe.status(), scene.getFocusOwner());
        });
    }

    @Test
    public void aLineOverTheMarksIsWhereTheCaretIs() throws Exception {
        CodeTextModel model = model(100);
        EditorMark error = mark(model, 50, 50, Kind.ERROR, "e");
        Marks marks = new Marks();
        marks.set(error);
        List<EditorMark> chosen = new ArrayList<>();
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe stripe = new ErrorStripe(marks, model::size, chosen::add);
            show(stripe);
            stripe.refresh();
            Region line = stripe.currentLineMark();
            Region track = (Region) line.getParent();
            track.layout();
            double height = track.getHeight();
            assertTrue(line.isVisible());
            assertTrue(line.getLayoutY() < ErrorStripe.MIN_MARK_HEIGHT);

            stripe.setCurrentLine(50);
            track.layout();
            // Within the mark of its line, over it, and narrower.
            Region mark = stripe.markNodes().getFirst();
            assertSame(line, track.getChildrenUnmodifiable().getLast());
            assertTrue(line.getLayoutY() >= mark.getLayoutY());
            assertTrue(line.getLayoutY() + line.getHeight() <= mark.getLayoutY() + mark.getHeight() + EPSILON);
            assertTrue(line.getWidth() < mark.getWidth());
            assertEquals(height / 2, line.getLayoutY(), ErrorStripe.MIN_MARK_HEIGHT);
            // A click on it is for the mark under it.
            click(line, MouseButton.PRIMARY);
            assertEquals(List.of(error), chosen);

            stripe.setCurrentLine(99);
            track.layout();
            assertTrue(line.getLayoutY() > height - 2 * ErrorStripe.MIN_MARK_HEIGHT);
            assertTrue(line.getLayoutY() + line.getHeight() <= height + EPSILON);
            // Nothing under it: a click goes nowhere.
            click(line, MouseButton.PRIMARY);
            assertEquals(1, chosen.size());

            // It stays when the marks are shown again.
            marks.set();
            stripe.refresh();
            assertSame(track, line.getParent());
            assertTrue(stripe.markNodes().isEmpty());
        });
    }

    // --- In the editor ---------------------------------------------------------------------------

    @Test
    public void anEditorHasTheStripAtItsRightEdgeAndAViewCanHideIt() throws Exception {
        FileObject file = file("Stripe.txt", 60);
        JavaFxTestSupport.onFx(() -> {
            CodeEditor editor = new CodeEditor(file);
            EditorDocument clone = editor.cloneDocument();
            CodeEditor preview = CodeEditor.preview(file);
            try {
                assertNotNull(editor.errorStripe);
                assertSame(editor.errorStripe, ((BorderPane) editor.getNode()).getRight());
                assertTrue(editor.showErrorStripeProperty().get());
                assertTrue(editor.errorStripe.isVisible());
                assertTrue(editor.errorStripe.isManaged());

                editor.showErrorStripeProperty().set(false);
                assertFalse(editor.errorStripe.isVisible());
                assertFalse(editor.errorStripe.isManaged());
                // Of the view alone: a clone has its own, shown.
                assertTrue(clone.showErrorStripeProperty().get());
                assertTrue(((CodeEditor) clone).errorStripe.isVisible());
                editor.showErrorStripeProperty().set(true);
                assertTrue(editor.errorStripe.isVisible());

                // A preview is looked at, not worked on.
                assertNull(preview.errorStripe);
                assertNull(((BorderPane) preview.getNode()).getRight());
            } finally {
                preview.dispose();
                clone.dispose();
                editor.dispose();
            }
        });
    }

    @Test
    public void theStripOfAnEditorShowsItsSearchMatchesAndAClickPutsTheCaretThere() throws Exception {
        FileObject file = file("Click.txt", 60);
        CodeEditor[] made = new CodeEditor[1];
        JavaFxTestSupport.onFx(() -> {
            CodeEditor editor = new CodeEditor(file);
            made[0] = editor;
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(editor.getNode()), 400, 300));
            stage.show();
        });
        JavaFxTestSupport.onFx(() -> {
            CodeEditor editor = made[0];
            assertTrue(editor.errorStripe.markNodes().isEmpty());
            CodeTextModel model = (CodeTextModel) editor.codeArea.getModel();
            editor.decorator().applySearchDecorations(model, List.of(
                    new MarkedDecoration(model.getMarker(TextPos.ofLeading(20, 5)),
                            model.getMarker(TextPos.ofLeading(20, 7)), TokenCategory.SEARCH_MATCH.style(), null),
                    new MarkedDecoration(model.getMarker(TextPos.ofLeading(45, 0)),
                            model.getMarker(TextPos.ofLeading(45, 4)), TokenCategory.SEARCH_MATCH.style(), null)));
        });
        JavaFxTestSupport.onFx(() -> {
            CodeEditor editor = made[0];
            List<Region> nodes = editor.errorStripe.markNodes();
            assertEquals(2, nodes.size());
            assertEquals(0, editor.getCaretParagraph());

            click(nodes.get(0), MouseButton.PRIMARY);
            assertEquals(20, editor.getCaretParagraph());
            assertEquals(5, editor.getCaretColumn());
            click(nodes.get(1), MouseButton.PRIMARY);
            assertEquals(45, editor.getCaretParagraph());
            assertEquals(0, editor.getCaretColumn());
            // The line of the caret is shown where the mark it went to is.
            Region line = editor.errorStripe.currentLineMark();
            ((Region) line.getParent()).layout();
            assertTrue(line.getLayoutY() >= nodes.get(1).getLayoutY());
            assertTrue(line.getLayoutY() < nodes.get(1).getLayoutY() + nodes.get(1).getHeight());

            // Lines added above: the marks are placed again, lower.
            editor.replaceRange(0, 0, "\n".repeat(60));
        });
        JavaFxTestSupport.onFx(() -> {
            CodeEditor editor = made[0];
            List<Slot> slots = editor.errorStripe.slots();
            assertEquals(2, slots.size());
            assertEquals(80, slots.get(0).target().startLine());
            // A hundred and twenty lines now, more than are seen: the first match is two thirds of the way down.
            double height = editor.errorStripe.markNodes().getFirst().getParent().getLayoutBounds().getHeight();
            assertEquals(height * 80 / 120, slots.get(0).y(), ErrorStripe.MIN_MARK_HEIGHT);

            // The search closed: its marks go.
            editor.decorator().clearSearchDecorations((CodeTextModel) editor.codeArea.getModel());
        });
        JavaFxTestSupport.onFx(() -> {
            assertTrue(made[0].errorStripe.markNodes().isEmpty());
            made[0].dispose();
        });
    }

    @Test
    public void theTwoEditorsOfASplitHaveEachItsStripOfTheSameMarks() throws Exception {
        FileObject file = file("Split.txt", 60);
        CodeEditor[] made = new CodeEditor[2];
        Scene[] scene = new Scene[1];
        JavaFxTestSupport.onFx(() -> {
            made[0] = new CodeEditor(file);
            made[1] = (CodeEditor) made[0].cloneDocument();
            Stage stage = new Stage();
            scene[0] = new Scene(new SplitPane(made[0].getNode(), made[1].getNode()), 800, 300);
            stage.setScene(scene[0]);
            stage.show();
        });
        JavaFxTestSupport.onFx(() -> {
            CodeTextModel model = (CodeTextModel) made[0].codeArea.getModel();
            made[0].decorator().applySearchDecorations(model, List.of(
                    new MarkedDecoration(model.getMarker(TextPos.ofLeading(20, 5)),
                            model.getMarker(TextPos.ofLeading(20, 7)), TokenCategory.SEARCH_MATCH.style(), null),
                    new MarkedDecoration(model.getMarker(TextPos.ofLeading(45, 0)),
                            model.getMarker(TextPos.ofLeading(45, 4)), TokenCategory.SEARCH_MATCH.style(), null)));
        });
        JavaFxTestSupport.onFx(() -> {
            ErrorStripe first = made[0].errorStripe;
            ErrorStripe second = made[1].errorStripe;
            try {
                assertNotSame(first, second);
                assertSame(made[0].getMarks(), made[1].getMarks());
                // The marks of the text in both, and a square of its own on each that says the same.
                assertEquals(2, first.markNodes().size());
                assertEquals(2, second.markNodes().size());
                assertNotSame(first.status(), second.status());
                assertEquals("No errors or warnings", first.status().getAccessibleText());
                assertEquals(first.status().getAccessibleText(), second.status().getAccessibleText());

                // A stop for each, and the arrows of one stay in it.
                assertTrue(first.status().isFocusTraversable());
                assertTrue(second.status().isFocusTraversable());
                second.status().requestFocus();
                assertSame(second.status(), scene[0].getFocusOwner());
                press(second.status(), KeyCode.DOWN);
                assertSame(second.markNodes().get(0), scene[0].getFocusOwner());
                press(second.markNodes().get(0), KeyCode.DOWN);
                assertSame(second.markNodes().get(1), scene[0].getFocusOwner());
                press(second.markNodes().get(1), KeyCode.DOWN);
                assertSame(second.markNodes().get(1), scene[0].getFocusOwner());

                // A mark of one puts the caret of its editor there, and not that of the other.
                click(second.markNodes().get(1), MouseButton.PRIMARY);
                assertEquals(45, made[1].getCaretParagraph());
                assertEquals(0, made[0].getCaretParagraph());
                click(first.markNodes().get(0), MouseButton.PRIMARY);
                assertEquals(20, made[0].getCaretParagraph());
                assertEquals(45, made[1].getCaretParagraph());

                // One hidden, the other stays.
                made[0].showErrorStripeProperty().set(false);
                assertFalse(first.isVisible());
                assertTrue(second.isVisible());
            } finally {
                made[1].dispose();
                made[0].dispose();
            }
        });
    }

    @Test
    public void theTwoSquaresOfASplitSayTheErrorsAndThatTheTextIsBeingAnalysed() throws Exception {
        FileObject file = file("Split." + DiagnosticsFactory.EXTENSION, 60);
        CodeEditor[] made = new CodeEditor[2];
        Diagnostics[] decorator = new Diagnostics[1];
        CodeTextModel[] model = new CodeTextModel[1];
        MockServices.setServices(DiagnosticsFactory.class);
        try {
            JavaFxTestSupport.onFx(() -> {
                made[0] = new CodeEditor(file);
                made[1] = (CodeEditor) made[0].cloneDocument();
                Stage stage = new Stage();
                stage.setScene(new Scene(new SplitPane(made[0].getNode(), made[1].getNode()), 800, 300));
                stage.show();
                decorator[0] = (Diagnostics) made[0].decorator();
                assertSame(decorator[0], made[1].decorator());
                model[0] = (CodeTextModel) made[0].codeArea.getModel();
                // A file just opened: being analysed, with nothing found yet.
                decorator[0].analyzing(true);
            });
            JavaFxTestSupport.onFx(() -> {
                for (CodeEditor editor : made) {
                    Region square = editor.errorStripe.status();
                    assertTrue(square.getStyleClass().contains("analyzing"));
                    assertEquals("Looking for errors and warnings\u2026", square.getAccessibleText());
                    assertTrue(editor.errorStripe.markNodes().isEmpty());
                }
                // The analysis ends with an error and a warning.
                decorator[0].diagnostics(List.of(
                        decoration(model[0], 20, TokenCategory.ERROR, "an error"),
                        decoration(model[0], 45, TokenCategory.WARNING, "a warning")));
                decorator[0].analyzing(false);
            });
            JavaFxTestSupport.onFx(() -> {
                assertNotSame(made[0].errorStripe.status(), made[1].errorStripe.status());
                for (CodeEditor editor : made) {
                    Region square = editor.errorStripe.status();
                    assertTrue(square.getStyleClass().contains("error"));
                    assertFalse(square.getStyleClass().contains("analyzing"));
                    assertEquals("1 error, 1 warning", square.getAccessibleText());
                    assertEquals(2, editor.errorStripe.markNodes().size());
                }
                // The text is edited: analysed again, with what was found before still there.
                decorator[0].analyzing(true);
            });
            JavaFxTestSupport.onFx(() -> {
                for (CodeEditor editor : made) {
                    Region square = editor.errorStripe.status();
                    assertTrue(square.getStyleClass().contains("error"));
                    assertFalse(square.getStyleClass().contains("analyzing"));
                    assertEquals("1 error, 1 warning. Looking again\u2026", square.getAccessibleText());
                    assertEquals(square.getAccessibleText(), tooltipOf(square));
                    assertEquals(2, editor.errorStripe.markNodes().size());
                }
                // The square of one goes to the first error in its editor, and not in the other.
                made[1].errorStripe.status().requestFocus();
                press(made[1].errorStripe.status(), KeyCode.ENTER);
                assertEquals(20, made[1].getCaretParagraph());
                assertEquals(0, made[0].getCaretParagraph());
                // The error is fixed, and the analysis ends with the warning alone.
                decorator[0].diagnostics(List.of(decoration(model[0], 45, TokenCategory.WARNING, "a warning")));
                decorator[0].analyzing(false);
            });
            JavaFxTestSupport.onFx(() -> {
                for (CodeEditor editor : made) {
                    Region square = editor.errorStripe.status();
                    assertTrue(square.getStyleClass().contains("warning"));
                    assertFalse(square.getStyleClass().contains("error"));
                    assertEquals("1 warning", square.getAccessibleText());
                    assertEquals(1, editor.errorStripe.markNodes().size());
                }
            });
        } finally {
            MockServices.setServices();
            JavaFxTestSupport.onFx(() -> {
                if (made[1] != null) {
                    made[1].dispose();
                }
                if (made[0] != null) {
                    made[0].dispose();
                }
            });
        }
    }

    // --- Helpers ---------------------------------------------------------------------------------

    /** What the tooltip installed on {@code node} says. */
    private static String tooltipOf(Node node) {
        return ((Tooltip) node.getProperties().get("javafx.scene.control.Tooltip")).getText();
    }

    private static MarkedDecoration decoration(CodeTextModel model, int line, TokenCategory category, String message) {
        return new MarkedDecoration(model.getMarker(TextPos.ofLeading(line, 0)),
                model.getMarker(TextPos.ofLeading(line, 4)), category.style(), message);
    }

    /** The decorator of a language with diagnostics, which the test gives it. */
    public static final class Diagnostics extends BaseSyntaxDecorator {

        Diagnostics(FileObject file) {
            super(file);
        }

        void diagnostics(List<MarkedDecoration> diagnostics) {
            applyDiagnostics(diagnostics);
        }

        void analyzing(boolean analyzing) {
            setAnalyzing(analyzing);
        }

        @Override
        protected BaseLexDecorationProcessor getLexProcessor(FileObject file) {
            return new BaseLexDecorationProcessor(new SourceContext(file, null)) {
                @Override
                protected List<List<LineDecoration>> analyze() {
                    return List.of();
                }
            };
        }
    }

    /** Gives the files of its extension a {@link Diagnostics}, while it is registered. */
    public static final class DiagnosticsFactory implements SyntaxDecoratorFactory {

        static final String EXTENSION = "diagnosed";

        @Override
        public boolean supports(String extension) {
            return EXTENSION.equals(extension);
        }

        @Override
        public BaseSyntaxDecorator create(FileObject file) {
            return new Diagnostics(file);
        }
    }

    private static Scene show(ErrorStripe stripe) {
        Stage stage = new Stage();
        Scene scene = new Scene(new BorderPane(null, null, stripe, null, null), 200, 416);
        stage.setScene(scene);
        stage.show();
        stripe.applyCss();
        ((Region) scene.getRoot()).layout();
        return scene;
    }

    private static void click(Node node, MouseButton button) {
        Event.fireEvent(node, new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, button, 1,
                false, false, false, false, false, false, false, true, false, true, null));
    }

    private static void press(Node node, KeyCode code) {
        Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    private static Slot slot(EditorMark... marks) {
        Kind kind = List.of(marks).stream().map(EditorMark::kind).max(Kind::compareTo).orElseThrow();
        return new Slot(0, ErrorStripe.MIN_MARK_HEIGHT, kind, List.of(marks));
    }

    private static CodeTextModel model(int lines) {
        CodeTextModel model = new CodeTextModel();
        model.replace(null, TextPos.ZERO, model.getDocumentEnd(), "line of text\n".repeat(lines - 1) + "last");
        return model;
    }

    private static EditorMark mark(CodeTextModel model, int from, int to, Kind kind, String message) {
        return new EditorMark(model.getMarker(TextPos.ofLeading(from, 0)),
                model.getMarker(TextPos.ofLeading(to, 4)), kind, message);
    }

    private static FileObject file(String name, int lines) throws IOException {
        FileObject file = FileUtil.createMemoryFileSystem().getRoot().createData(name);
        try (OutputStream out = file.getOutputStream()) {
            out.write(("line of text\n".repeat(lines - 1) + "last").getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    /** Marks that are the ones last set, and tell when others are. */
    private static final class Marks implements EditorMarks {

        private final List<InvalidationListener> listeners = new ArrayList<>();
        private List<EditorMark> all = List.of();
        private boolean analyzing;

        void analyzing(boolean analyzing) {
            this.analyzing = analyzing;
            List.copyOf(listeners).forEach(listener -> listener.invalidated(this));
        }

        @Override
        public boolean isAnalyzing() {
            return analyzing;
        }

        void set(EditorMark... marks) {
            all = List.of(marks);
            List.copyOf(listeners).forEach(listener -> listener.invalidated(this));
        }

        @Override
        public List<EditorMark> all() {
            return all;
        }

        @Override
        public List<EditorMark> ofLine(int line) {
            return all.stream().filter(mark -> mark.touchesLine(line)).toList();
        }

        @Override
        public Optional<Kind> mostSevere() {
            return all.stream().map(EditorMark::kind).max(Kind::compareTo);
        }

        @Override
        public void addListener(InvalidationListener listener) {
            listeners.add(listener);
        }

        @Override
        public void removeListener(InvalidationListener listener) {
            listeners.remove(listener);
        }
    }
}
