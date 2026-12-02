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
