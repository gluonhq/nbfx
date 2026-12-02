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
package org.netbeans.api.nbfx.view;

import java.util.List;

import javafx.geometry.Bounds;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Verifies on the headless JavaFX toolkit that the bar of a view keeps its buttons in a narrow one. */
public class ViewToolBarTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void inANarrowViewEveryButtonStaysAndALabelGivesWay() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<Button> buttons = List.of(new Button("One"), new Button("Two"), new Button("Three"));
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label told = new Label("something told at the end of the bar that takes far more room than the buttons");
            ViewToolBar bar = new ViewToolBar(buttons.get(0), buttons.get(1), new Separator(), buttons.get(2), spacer,
                    told);
            BorderPane view = narrow(bar, Orientation.HORIZONTAL);

            double needed = buttons.stream().mapToDouble(button -> button.prefWidth(-1)).sum();
            assertTrue(bar.minWidth(-1) + " for " + needed, bar.minWidth(-1) >= needed);
            // What is told is not what the view is kept wide for.
            assertTrue(bar.minWidth(-1) + "", bar.minWidth(-1) < needed + 100);
            assertTrue(view.getWidth() + "", view.getWidth() < needed + 100);
            for (Button button : buttons) {
                assertTrue(button.getText(), inBar(bar, button));
                Bounds in = view.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
                assertTrue(button.getText() + " " + in, in.getMinX() >= 0 && in.getMaxX() <= view.getWidth());
            }
            // What gave way is in the menu at the end of the bar, not in the bar.
            assertFalse(inBar(bar, told));
        });
    }

    @Test
    public void aBarOfButtonsAloneKeepsNoRoomForAMenuItNeverShows() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<Button> buttons = List.of(new Button("One"), new Button("Two"), new Button("Three"));
            ViewToolBar alone = new ViewToolBar(buttons.toArray(Button[]::new));
            BorderPane view = narrow(alone, Orientation.HORIZONTAL);
            ViewToolBar telling = new ViewToolBar(new Button("One"), new Button("Two"), new Button("Three"),
                    new Label("told"));
            narrow(telling, Orientation.HORIZONTAL);

            // The same buttons: the one with something that gives way has the room of the menu too.
            assertTrue(alone.minWidth(-1) + " and " + telling.minWidth(-1), alone.minWidth(-1) < telling.minWidth(-1));
            // And at its least, every button is still there and whole.
            for (Button button : buttons) {
                assertTrue(button.getText(), button.getScene() != null);
                Bounds in = view.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
                assertTrue(button.getText() + " " + in, in.getMinX() >= 0 && in.getMaxX() <= view.getWidth());
            }
        });
    }

    @Test
    public void aPlainToolBarGivesItsButtonsUp() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // What the bar of a view is there for: without it the buttons go to the menu.
            List<Button> buttons = List.of(new Button("One"), new Button("Two"), new Button("Three"));
            ToolBar bar = new ToolBar(buttons.toArray(Button[]::new));
            BorderPane view = narrow(bar, Orientation.HORIZONTAL);

            double needed = buttons.stream().mapToDouble(button -> button.prefWidth(-1)).sum();
            assertTrue(view.getWidth() + " for " + needed, view.getWidth() < needed);
        });
    }

    @Test
    public void aBarDownTheSideKeepsItsButtonsInAViewThatIsLow() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<Button> buttons = List.of(new Button("One"), new Button("Two"), new Button("Three"));
            ViewToolBar bar = new ViewToolBar(buttons.toArray(Button[]::new));
            bar.setOrientation(Orientation.VERTICAL);
            BorderPane view = narrow(bar, Orientation.VERTICAL);

            double needed = buttons.stream().mapToDouble(button -> button.prefHeight(-1)).sum();
            assertTrue(bar.minHeight(-1) + " for " + needed, bar.minHeight(-1) >= needed);
            assertTrue(view.getHeight() + "", view.getHeight() >= needed);
            // Across, it is as any tool bar.
            assertEquals(new ToolBar().minWidth(-1), new ViewToolBar().minWidth(-1), 30);

            // One that would rather give up its buttons than its room says so, as any tool bar.
            bar.setMinHeight(0);
            assertEquals(0, bar.minHeight(-1), 0.5);
        });
    }

    @Test
    public void anotherControlCountsByTheSizeTheBarGivesIt() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // A bar does not make an item smaller to fit it: counted by less, it would go to the menu.
            Button button = new Button("One");
            TextField field = new TextField();
            field.setMinWidth(40);
            field.setPrefWidth(300);
            ViewToolBar bar = new ViewToolBar(button, field);
            BorderPane view = narrow(bar, Orientation.HORIZONTAL);

            assertTrue(bar.minWidth(-1) + "", bar.minWidth(-1) >= button.prefWidth(-1) + 300);
            assertTrue(inBar(bar, button) && inBar(bar, field));
            assertTrue(view.getWidth() + "", field.getWidth() >= 299);
        });
    }

    @Test
    public void whatComesBeforeAButtonStaysWithItAndIsCounted() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // A tool bar sends to its menu every item from the first that does not fit on: a
            // label before the buttons has to fit for them to stay.
            Label lead = new Label("A label that leads the bar and is far from short");
            Button one = new Button("One");
            Button two = new Button("Two");
            Label told = new Label("and something told at the end, which may go");
            ViewToolBar bar = new ViewToolBar(lead, one, two, told);
            BorderPane view = narrow(bar, Orientation.HORIZONTAL);

            double needed = lead.prefWidth(-1) + one.prefWidth(-1) + two.prefWidth(-1);
            assertTrue(bar.minWidth(-1) + " for " + needed, bar.minWidth(-1) >= needed);
            assertTrue(bar.minWidth(-1) + "", bar.minWidth(-1) < needed + told.prefWidth(-1));
            // The label and the two buttons are in the bar; what follows the last button is not.
            assertTrue(inBar(bar, lead) && inBar(bar, one) && inBar(bar, two));
            assertFalse(inBar(bar, told));
            for (Button button : List.of(one, two)) {
                Bounds in = view.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
                assertTrue(button.getText() + " " + in, in.getMinX() >= 0 && in.getMaxX() <= view.getWidth());
            }

            // The least of the reviewer's cases: a label, then a button.
            Button only = new Button("b");
            ViewToolBar small = new ViewToolBar(new Label("lead"), only);
            narrow(small, Orientation.HORIZONTAL);
            assertTrue(inBar(small, only));
        });
    }

    @Test
    public void whatIsNotLaidOutIsNotCountedAndWhatIsOnlyHiddenIsAsTheBarLaysItOut() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // Taken out of the layout: as if it were not there.
            Button gone = new Button("A button with a long text that is there and not laid out");
            gone.setVisible(false);
            gone.setManaged(false);
            Button one = new Button("One");
            Button two = new Button("Two");
            ViewToolBar bar = new ViewToolBar(gone, one, two);
            ViewToolBar plain = new ViewToolBar(new Button("One"), new Button("Two"));
            narrow(bar, Orientation.HORIZONTAL);
            narrow(plain, Orientation.HORIZONTAL);
            assertEquals(plain.minWidth(-1), bar.minWidth(-1), 0.5);
            assertTrue(inBar(bar, one) && inBar(bar, two));
            // The room between the items, not one after the last: the two, one gap and the edges.
            double spacing = ((HBox) plain.lookup(".container")).getSpacing();
            double edges = plain.snappedLeftInset() + plain.snappedRightInset();
            assertEquals(one.prefWidth(-1) + two.prefWidth(-1) + spacing + edges, plain.minWidth(-1), 1.5);

            // Only made invisible, a tool bar keeps its room and counts it for what fits: so
            // does this one, before the buttons, between them and after them - and the buttons
            // that are shown stay in the bar, with no menu at its end.
            for (int at = 0; at < 3; at++) {
                Button first = new Button("One");
                Button second = new Button("Two");
                Button hidden = new Button("Hidden and wide enough to matter");
                hidden.setVisible(false);
                List<javafx.scene.Node> items = new java.util.ArrayList<>(List.of(first, second));
                items.add(at, hidden);
                ViewToolBar with = new ViewToolBar(items.toArray(javafx.scene.Node[]::new));
                BorderPane view = narrow(with, Orientation.HORIZONTAL);
                String where = "hidden at " + at;
                assertTrue(where + " " + with.minWidth(-1), with.minWidth(-1) >= first.prefWidth(-1)
                        + second.prefWidth(-1) + hidden.prefWidth(-1));
                assertTrue(where, inBar(with, first) && inBar(with, second));
                javafx.scene.Node overflow = with.lookup(".tool-bar-overflow-button");
                assertTrue(where + ": a menu with nothing to show", overflow == null || !overflow.isVisible());
                for (Button button : List.of(first, second)) {
                    Bounds in = view.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
                    assertTrue(where + " " + in, in.getMinX() >= 0 && in.getMaxX() <= view.getWidth());
                    assertTrue(where + " " + button.getWidth(), button.getWidth() >= Math.floor(button.prefWidth(-1)));
                }
            }
        });
    }

    @Test
    public void aSeparatorStaysBeforeAButtonAndGivesWayAfterTheLast() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            Button one = new Button("One");
            Button two = new Button("Two");
            Separator between = new Separator(Orientation.VERTICAL);
            Separator last = new Separator(Orientation.VERTICAL);
            Label told = new Label("something told at the end of the bar, after a separator");
            ViewToolBar bar = new ViewToolBar(one, between, two, last, told);
            narrow(bar, Orientation.HORIZONTAL);

            assertTrue(inBar(bar, one) && inBar(bar, between) && inBar(bar, two));
            // What follows the last button keeps nothing in the bar: the label, nor its separator.
            assertFalse(inBar(bar, told));
            double needed = one.prefWidth(-1) + between.prefWidth(-1) + two.prefWidth(-1);
            assertTrue(bar.minWidth(-1) + " for " + needed, bar.minWidth(-1) >= needed);
            assertTrue(bar.minWidth(-1) + "", bar.minWidth(-1) < needed + told.prefWidth(-1));
        });
    }

    @Test
    public void aBarOnTheSideIsNoNarrowerThanTheMenuAtItsEnd() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // Buttons narrower than the menu would be, with something below them that gives way.
            Button small = new Button();
            small.setMinSize(4, 20);
            small.setPrefSize(4, 20);
            small.setMaxSize(4, 20);
            ViewToolBar bar = new ViewToolBar(small, new Label("told"));
            bar.setOrientation(Orientation.VERTICAL);
            narrow(bar, Orientation.HORIZONTAL);

            javafx.scene.Node overflow = bar.lookup(".tool-bar-overflow-button");
            org.junit.Assume.assumeNotNull(overflow);
            assertTrue(bar.minWidth(-1) + " for " + overflow.prefWidth(-1),
                    bar.minWidth(-1) >= overflow.prefWidth(-1));
        });
    }

    @Test
    public void aLabelDownABarOnTheSideDoesNotKeepTheViewAsWideAsItsText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            List<Button> buttons = List.of(new Button("One"), new Button("Two"));
            Label told = new Label("something told below the buttons that is far wider than they are");
            ViewToolBar bar = new ViewToolBar(buttons.get(0), buttons.get(1), told);
            bar.setOrientation(Orientation.VERTICAL);
            narrow(bar, Orientation.HORIZONTAL);

            double widest = Math.max(buttons.get(0).prefWidth(-1), buttons.get(1).prefWidth(-1));
            assertTrue(bar.minWidth(-1) + " for " + widest, bar.minWidth(-1) >= widest);
            assertTrue(bar.minWidth(-1) + " and " + told.prefWidth(-1), bar.minWidth(-1) < told.prefWidth(-1));
        });
    }

    /** Whether {@code node} is in the bar itself, where the skin lays its items out: not in the menu at its end. */
    private static boolean inBar(ToolBar bar, javafx.scene.Node node) {
        javafx.scene.Node container = bar.lookup(".container");
        for (javafx.scene.Node at = node; at != null; at = at.getParent()) {
            if (at == container) {
                return true;
            }
        }
        return false;
    }

    /** A view with {@code bar} on its edge, docked after something else and made as small as it gets. */
    private static BorderPane narrow(ToolBar bar, Orientation along) {
        BorderPane view = new BorderPane(new StackPane());
        if (along == Orientation.HORIZONTAL) {
            view.setTop(bar);
        } else {
            view.setLeft(bar);
        }
        SplitPane split = new SplitPane(new StackPane(), view);
        split.setOrientation(along);
        Stage stage = new Stage();
        stage.setScene(new Scene(split, 1200, 800));
        stage.show();
        split.applyCss();
        split.layout();
        split.setDividerPositions(0.999);
        split.layout();
        split.layout();
        return view;
    }
}
