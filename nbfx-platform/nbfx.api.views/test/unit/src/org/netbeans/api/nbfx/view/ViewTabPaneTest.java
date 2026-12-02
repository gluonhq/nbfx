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

import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Verifies on the headless JavaFX toolkit that the tabs inside a view are as small as what they show, and no smaller. */
public class ViewTabPaneTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void thePaneIsNoSmallerThanWhatItsSelectedTabShowsUnderItsHeader() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ViewTabPane pane = new ViewTabPane();
            Tab narrow = new Tab("narrow", content(300, 200));
            Tab wide = new Tab("wide", content(500, 120));
            pane.getTabs().addAll(narrow, wide);
            SplitPane split = shown(Orientation.HORIZONTAL, pane);

            double header = header(pane);
            assertTrue(header + "", header > 0);
            assertEquals(300, pane.minWidth(-1), 0.5);
            assertEquals(200 + header, pane.minHeight(-1), 1);
            split.setDividerPositions(0.999);
            split.layout();
            assertTrue(pane.getWidth() + "", pane.getWidth() >= 300 && pane.getWidth() < 320);

            // Another tab, and the one selected given other content: measured by what is shown.
            pane.getSelectionModel().select(wide);
            split.layout();
            assertEquals(500, pane.minWidth(-1), 0.5);
            assertTrue(pane.getWidth() + "", pane.getWidth() >= 500);
            wide.setContent(content(350, 120));
            assertEquals(350, pane.minWidth(-1), 0.5);

            // With no tab, it asks for nothing.
            pane.getTabs().clear();
            assertEquals(0, pane.minWidth(-1), 0.5);
        });
    }

    @Test
    public void aHeaderThatIsHiddenIsNotCounted() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // As the views hide it for one tab alone.
            ViewTabPane pane = new ViewTabPane();
            pane.setStyle("-fx-tab-max-height: 0; -fx-tab-min-height: 0;");
            pane.getTabs().add(new Tab("only", content(300, 200)));
            shown(Orientation.VERTICAL, pane);

            assertTrue(header(pane) + "", header(pane) < 12);
            assertEquals(200 + header(pane), pane.minHeight(-1), 1);
        });
    }

    @Test
    public void theHeaderIsCountedOnTheSideItIsOn() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ViewTabPane pane = new ViewTabPane();
            pane.getTabs().add(new Tab("a tab with a rather long title to it", content(300, 200)));
            SplitPane split = shown(Orientation.HORIZONTAL, pane);
            for (javafx.geometry.Side side : java.util.List.of(javafx.geometry.Side.LEFT, javafx.geometry.Side.RIGHT)) {
                pane.setSide(side);
                split.applyCss();
                split.layout();
                // Turned beside the content: how thick it is, not how long, and in the width.
                double thick = header(pane);
                assertTrue(side + " " + thick, thick > 0 && thick < 60);
                assertEquals(side.toString(), 300 + thick, pane.minWidth(-1), 1);
                assertEquals(side.toString(), 200, pane.minHeight(-1), 0.5);
            }
            pane.setSide(javafx.geometry.Side.BOTTOM);
            split.applyCss();
            split.layout();
            assertEquals(300, pane.minWidth(-1), 0.5);
            assertEquals(200 + header(pane), pane.minHeight(-1), 1);
        });
    }

    @Test
    public void contentWhoseLeastWidthDependsOnItsHeightIsAskedWithTheRoomItHas() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // The lower it is, the wider it has to be.
            Region flowing = new Region() {
                @Override
                public Orientation getContentBias() {
                    return Orientation.VERTICAL;
                }

                @Override
                protected double computeMinWidth(double height) {
                    return height < 0 ? 200 : Math.max(200, 60000 / Math.max(height, 100));
                }

                @Override
                protected double computeMinHeight(double width) {
                    return 100;
                }
            };
            ViewTabPane pane = new ViewTabPane();
            pane.getTabs().add(new Tab("flowing", flowing));
            shown(Orientation.HORIZONTAL, pane);
            double header = header(pane);

            assertEquals(200, pane.minWidth(-1), 0.5);
            // Asked for a height, what it needs in the height left under the header.
            assertEquals(60000 / 200.0, pane.minWidth(200 + header), 1);
            assertEquals(60000 / 150.0, pane.minWidth(150 + header), 1);
            assertEquals(100 + header, pane.minHeight(400), 1);
        });
    }

    @Test
    public void contentThatGrowsWhereItIsIsFollowedAStepLater() throws Exception {
        ViewTabPane pane = JavaFxTestSupport.onFx(ViewTabPane::new);
        Region grown = JavaFxTestSupport.onFx(() -> content(300, 100));
        JavaFxTestSupport.onFx(() -> {
            pane.getTabs().add(new Tab("tab", grown));
            SplitPane split = shown(Orientation.HORIZONTAL, pane);
            split.setDividerPositions(0.999);
            split.layout();
            assertTrue(pane.getWidth() + "", pane.getWidth() < 320);
            // As a tree that is filtered, or a text that grows: it needs more where it is.
            grown.setMinWidth(600);
        });
        // Asked its least size again once what made it grow is over, with nothing laid out by hand.
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(600, JavaFxTestSupport.onFx(() -> pane.minWidth(-1)), 0.5);
        for (int i = 0; i < 100 && JavaFxTestSupport.onFx(() -> pane.getWidth()) < 600; i++) {
            Thread.sleep(30);
        }
        assertTrue(JavaFxTestSupport.onFx(() -> pane.getWidth()) + "", JavaFxTestSupport.onFx(() -> pane.getWidth()) >= 600);
    }

    @Test
    public void contentThatNeedsOtherRoomAtTheSizeItHasIsFollowedToo() throws Exception {
        // The lower it is, the wider it has to be; and by how much may change.
        // Enough for it to need more than its least of 200 at any height the window gives it.
        double[] area = {400000};
        Region flowing = JavaFxTestSupport.onFx(() -> new Region() {
            @Override
            public Orientation getContentBias() {
                return Orientation.VERTICAL;
            }

            @Override
            protected double computeMinWidth(double height) {
                return height < 0 ? 200 : Math.max(200, area[0] / Math.max(height, 100));
            }

            @Override
            protected double computeMinHeight(double width) {
                return 100;
            }
        });
        // Counts how often the pane itself is asked to lay out: what its content asks for stops
        // at the region the skin shows it in, so that is the pane saying its content changed.
        int[] asked = new int[1];
        ViewTabPane pane = JavaFxTestSupport.onFx(() -> new ViewTabPane() {
            @Override
            public void requestLayout() {
                asked[0]++;
                super.requestLayout();
            }
        });
        JavaFxTestSupport.onFx(() -> {
            pane.getTabs().add(new Tab("flowing", flowing));
            SplitPane split = shown(Orientation.HORIZONTAL, pane);
            split.layout();
        });
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> pane.getScene().getRoot().layout());
        JavaFxTestSupport.onFx(() -> { });
        // Asked to lay out once with nothing changed, so that what it needs is known to the
        // pane by now: what follows is told for a change, not for a first look.
        JavaFxTestSupport.onFx(flowing::requestLayout);
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> pane.getScene().getRoot().layout());
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> {
            asked[0] = 0;
            // What it needs at the height it has is another by now; asked for no height in
            // particular, it answers as before.
            double before = flowing.minWidth(flowing.getHeight());
            area[0] = 800000;
            assertEquals(200, flowing.minWidth(-1), 0.5);
            assertTrue(flowing.minWidth(flowing.getHeight()) + " after " + before,
                    flowing.minWidth(flowing.getHeight()) > before + 100);
            flowing.requestLayout();
            assertEquals("told from inside the request for a layout", 0, asked[0]);
        });
        // Followed all the same, a step later: the pane says that its content needs other room.
        JavaFxTestSupport.onFx(() -> { });
        assertTrue("the pane did not say that its content needs other room",
                JavaFxTestSupport.onFx(() -> asked[0]) >= 1);
    }

    @Test
    public void aPaneTakenOutOfItsWindowFollowsNothingAndMeasuresNothing() throws Exception {
        int[] measured = new int[1];
        Region counting = JavaFxTestSupport.onFx(() -> new Region() {
            @Override
            protected double computeMinWidth(double height) {
                measured[0]++;
                return 300;
            }
        });
        ViewTabPane pane = JavaFxTestSupport.onFx(ViewTabPane::new);
        SplitPane split = JavaFxTestSupport.onFx(() -> {
            pane.getTabs().add(new Tab("tab", new StackPane(counting)));
            SplitPane shown = shown(Orientation.HORIZONTAL, pane);
            shown.layout();
            return shown;
        });
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> { });

        JavaFxTestSupport.onFx(() -> {
            // Asked to lay out, and discarded with its view before the step that measures it.
            counting.requestLayout();
            split.getItems().remove(pane);
            measured[0] = 0;
        });
        JavaFxTestSupport.onFx(() -> { });
        assertEquals("measured for a pane that is in no window", 0, (int) JavaFxTestSupport.onFx(() -> measured[0]));
        // And what its content asks for from then on is not told to it.
        JavaFxTestSupport.onFx(() -> {
            counting.requestLayout();
            counting.requestLayout();
        });
        JavaFxTestSupport.onFx(() -> { });
        assertEquals(0, (int) JavaFxTestSupport.onFx(() -> measured[0]));
    }

    private static double header(ViewTabPane pane) {
        Node header = pane.getChildrenUnmodifiable().stream()
                .filter(child -> child.getStyleClass().contains("tab-header-area")).findFirst().orElseThrow();
        return header.prefHeight(-1);
    }

    private static Region content(double width, double height) {
        Region content = new Region();
        content.setMinSize(width, height);
        content.setPrefSize(width + 200, height + 200);
        return content;
    }

    private static SplitPane shown(Orientation orientation, ViewTabPane pane) {
        SplitPane split = new SplitPane(new StackPane(), pane);
        split.setOrientation(orientation);
        Stage stage = new Stage();
        stage.setScene(new Scene(split, 1200, 800));
        stage.show();
        split.applyCss();
        split.layout();
        return split;
    }
}
