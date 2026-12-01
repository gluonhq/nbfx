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
package org.netbeans.modules.nbfx.platform.shell;

import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Verifies that a docked pane gets no smaller than what its selected tab shows can be laid out
 * in: the divider of the split pane it is in stops there, and gives way when a tab that needs
 * more room is selected.
 */
public class TabPaneMinimumSizeTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void aDividerStopsWhereTheContentOfTheSelectedTabIsAtItsLeastWidth() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = new NbfxTabPane(PaneRole.DOCKED);
            Tab narrow = new Tab("narrow", content(300, 100));
            Tab wide = new Tab("wide", content(500, 100));
            pane.getTabs().addAll(narrow, wide);
            SplitPane split = shown(Orientation.HORIZONTAL, pane);

            assertEquals(300, pane.minWidth(-1), 0.5);
            // Dragged as far as it goes: the pane keeps the room its content needs.
            split.setDividerPositions(0.99);
            split.layout();
            assertTrue(pane.getWidth() + "", pane.getWidth() >= 300 && pane.getWidth() < 320);

            // A tab that needs more: the divider gives way to it.
            pane.getSelectionModel().select(wide);
            split.layout();
            assertEquals(500, pane.minWidth(-1), 0.5);
            assertTrue(pane.getWidth() + "", pane.getWidth() >= 500);

            // Back to the one that needs less: it may be made that small again, and no smaller.
            pane.getSelectionModel().select(narrow);
            split.setDividerPositions(0.99);
            split.layout();
            assertTrue(pane.getWidth() + "", pane.getWidth() >= 300 && pane.getWidth() < 320);
        });
    }

    @Test
    public void aDividerStopsWhereTheContentIsAtItsLeastHeightUnderTheHeaderOfTheTabs() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = new NbfxTabPane(PaneRole.DOCKED);
            pane.getTabs().add(new Tab("low", content(100, 200)));
            SplitPane split = shown(Orientation.VERTICAL, pane);

            double header = pane.lookup(".tab-header-area").prefHeight(-1);
            assertTrue(header + "", header > 0);
            assertEquals(200 + header, pane.minHeight(-1), 1);
            split.setDividerPositions(0.99);
            split.layout();
            assertTrue(pane.getHeight() + "", pane.getHeight() >= 200 + header - 1);
        });
    }

    @Test
    public void aPaneOfWhatNeedsNextToNoRoomIsNotDraggedShut() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // As a text or a tree: laid out in whatever there is.
            NbfxTabPane pane = new NbfxTabPane(PaneRole.DOCKED);
            pane.getTabs().add(new Tab("text", content(0, 0)));
            SplitPane split = shown(Orientation.HORIZONTAL, pane);

            assertEquals(NbfxTabPane.LEAST_WIDTH, pane.minWidth(-1), 0.5);
            assertEquals(NbfxTabPane.LEAST_HEIGHT, pane.minHeight(-1), 0.5);
            split.setDividerPositions(0.999);
            split.layout();
            assertTrue(pane.getWidth() + "", pane.getWidth() >= NbfxTabPane.LEAST_WIDTH);

            // And one that holds nothing yet, the same.
            pane.getTabs().clear();
            split.setDividerPositions(0.999);
            split.layout();
            assertEquals(NbfxTabPane.LEAST_WIDTH, pane.minWidth(-1), 0.5);
            assertTrue(pane.getWidth() + "", pane.getWidth() >= NbfxTabPane.LEAST_WIDTH);
        });
    }

    @Test
    public void thePanelATabSlidesInToKeepsNoLeastSize() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // Sized by its own edge, not by a divider.
            NbfxTabPane slide = new NbfxTabPane(PaneRole.SLIDE);
            slide.getTabs().add(new Tab("wide", content(500, 400)));
            shown(Orientation.HORIZONTAL, slide);
            assertTrue(slide.minWidth(-1) + "", slide.minWidth(-1) < 100);
            assertTrue(slide.minHeight(-1) + "", slide.minHeight(-1) < 100);
        });
    }

    /** What a tab shows: a region that is laid out in no less than {@code width} by {@code height}. */
    private static Region content(double width, double height) {
        Region content = new Region();
        content.setMinSize(width, height);
        content.setPrefSize(width + 200, height + 200);
        return content;
    }

    /** {@code pane} after another, in a split pane that is shown and laid out. */
    private static SplitPane shown(Orientation orientation, NbfxTabPane pane) {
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
