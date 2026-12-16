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
package org.netbeans.modules.nbfx.platform.theme;

import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;

/**
 * The headers of the columns of a table and of a tree table are of the theme, in whichever view
 * they are: the sheet of the common controls styles them, and no view has to.
 */
public class ThemeTableHeaderTest {

    @After
    public void tearDown() throws InterruptedException {
        NbfxTheme.dispose();
        JavaFxTestSupport.hideWindows();
        NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
        NbPreferences.forModule(NbfxTheme.class).remove("theme");
    }

    @Test
    public void theHeadersOfATableAndOfATreeTableAreOfTheTheme() throws Exception {
        for (String theme : List.of("light", "dark")) {
            NbPreferences.forModule(NbfxTheme.class).put("themeMode",
                    ("dark".equals(theme) ? ThemeMode.DARK : ThemeMode.LIGHT).name());
            Map<String, String> tokens = ThemeContrastTest.tokensOf(theme);
            Color canvas = ThemeContrastTest.colorOf(tokens, "-nbfx-canvas");
            Color border = ThemeContrastTest.colorOf(tokens, "-nbfx-border");
            Color text = ThemeContrastTest.colorOf(tokens, "-nbfx-text");

            JavaFxTestSupport.onFx(() -> {
                TableView<String> table = new TableView<>();
                table.getColumns().add(new TableColumn<>("File"));
                table.getColumns().add(new TableColumn<>("Status"));
                TreeTableView<String> tree = new TreeTableView<>();
                tree.getColumns().add(new TreeTableColumn<>("File"));
                tree.getColumns().add(new TreeTableColumn<>("Status"));
                Stage stage = new Stage();
                Scene scene = new Scene(new VBox(table, tree), 400, 300);
                stage.setScene(scene);
                stage.show();
                NbfxTheme.apply(scene);
                assertEquals(theme, NbfxTheme.current());
                scene.getRoot().applyCss();
                scene.getRoot().layout();

                for (Control view : List.of(table, tree)) {
                    // Those of the columns: each with the label of its title.
                    List<Node> headers = view.lookupAll(".column-header").stream()
                            .filter(node -> !node.getStyleClass().contains("nested-column-header")
                                    && node.lookup(".label") != null).toList();
                    assertEquals(theme + ": the headers of " + view, 2, headers.size());
                    for (Node node : headers) {
                        // The canvas, over the border that shows as the line under and beside it.
                        List<BackgroundFill> fills = ((Region) node).getBackground().getFills();
                        assertEquals(theme + ": " + fills, 2, fills.size());
                        assertEquals(theme, border, fills.get(0).getFill());
                        assertEquals(theme, canvas, fills.get(1).getFill());
                        Label label = (Label) node.lookup(".label");
                        assertEquals(theme, text, label.getTextFill());
                        assertEquals(theme, "Regular", label.getFont().getStyle());
                    }
                }
                stage.hide();
                return null;
            });
        }
    }
}
