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
