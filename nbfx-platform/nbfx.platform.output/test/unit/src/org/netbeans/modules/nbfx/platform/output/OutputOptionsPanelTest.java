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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** The Output page of the Options window sets the look the consoles share, and the consoles follow it. */
public class OutputOptionsPanelTest {

    private static final String ERROR = "-nbfx-output-error";
    private static final String TEXT = "-nbfx-output-text";

    /** The page shows the settings, and what is set in it is theirs only once applied. */
    @Test
    public void thePageShowsTheSettingsAndAppliesWhatIsSetInIt() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            OutputSettings settings = new OutputSettings();
            settings.fontSizeProperty().set(15);
            settings.wrapTextProperty().set(true);
            settings.lineLimitProperty().set(2000);
            settings.setColours(Map.of(ERROR, Color.web("#102030")));
            OutputOptionsPanel panel = new OutputOptionsPanel(settings);

            // A page that was never shown has nothing to apply.
            panel.sizeSpinner().getValueFactory().setValue(30);
            panel.apply();
            assertEquals(15, settings.fontSizeProperty().get(), 0);

            panel.load();
            assertEquals(OutputSettings.DEFAULT_FONT_FAMILY, panel.familyBox().getValue());
            assertEquals(OutputSettings.DEFAULT_FONT_FAMILY, panel.familyBox().getItems().get(0));
            assertEquals(Integer.valueOf(15), panel.sizeSpinner().getValue());
            assertTrue(panel.wrapBox().isSelected());
            assertEquals(Integer.valueOf(2000), panel.linesSpinner().getValue());
            assertEquals(Color.web("#102030"), panel.picker(ERROR).getValue());

            panel.familyBox().setValue("Serif");
            panel.sizeSpinner().getValueFactory().setValue(20);
            panel.wrapBox().setSelected(false);
            // Typed, and not entered.
            panel.linesSpinner().getEditor().setText("5,000");
            panel.picker(TEXT).setValue(Color.web("#445566"));
            assertEquals("not yet", 15, settings.fontSizeProperty().get(), 0);
            assertEquals("not yet", 2000, settings.lineLimitProperty().get());
            assertEquals(1, settings.coloursProperty().get().size());

            // Shown again, as with another page picked and this one after it: what was set stays.
            panel.load();
            assertEquals(Integer.valueOf(20), panel.sizeSpinner().getValue());

            panel.apply();
            assertEquals("Serif", settings.fontFamilyProperty().get());
            assertEquals(20, settings.fontSizeProperty().get(), 0);
            assertFalse(settings.wrapTextProperty().get());
            assertEquals(5000, settings.lineLimitProperty().get());
            assertEquals("-nbfx-output-text: #445566; -nbfx-output-error: #102030;", settings.colourStyle());

            // The lines kept stay within their limits, and what is no number is not a value.
            panel.linesSpinner().getEditor().setText("7");
            panel.apply();
            assertEquals(OutputSettings.MIN_LINE_LIMIT, settings.lineLimitProperty().get());
            panel.linesSpinner().getEditor().setText("many");
            panel.apply();
            assertEquals(OutputSettings.MIN_LINE_LIMIT, settings.lineLimitProperty().get());
            assertEquals("100", panel.linesSpinner().getEditor().getText());

            // The colours of the theme again.
            panel.themeColoursButton().fire();
            assertEquals("not yet", 2, settings.coloursProperty().get().size());
            panel.apply();
            assertTrue(settings.coloursProperty().get().isEmpty());
            assertEquals("", settings.colourStyle());
            return null;
        });
    }

    /** What is set and not applied is gone with Cancel: the page shows the settings again. */
    @Test
    public void cancelDropsWhatWasSet() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            OutputSettings settings = new OutputSettings();
            OutputOptionsPanel panel = new OutputOptionsPanel(settings);
            panel.load();
            panel.sizeSpinner().getValueFactory().setValue(22);
            panel.picker(ERROR).setValue(Color.RED);
            panel.cancel();
            panel.apply();
            assertEquals(OutputSettings.DEFAULT_FONT_SIZE, settings.fontSizeProperty().get(), 0);
            assertTrue(settings.coloursProperty().get().isEmpty());
            panel.load();
            assertEquals(Integer.valueOf((int) OutputSettings.DEFAULT_FONT_SIZE), panel.sizeSpinner().getValue());
            panel.apply();
            assertTrue("a colour of the theme is not one picked", settings.coloursProperty().get().isEmpty());
            return null;
        });
    }

    /** A colour that was not picked is shown as the theme of the window has it. */
    @Test
    public void aColourNotPickedIsShownAsThatOfTheTheme() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            OutputSettings settings = new OutputSettings();
            settings.setColours(Map.of(ERROR, Color.web("#102030")));
            OutputOptionsPanel panel = new OutputOptionsPanel(settings);
            Scene scene = new Scene(new StackPane(panel.getComponent()), 600, 500);
            NbfxTheme.apply(scene);
            panel.load();
            assertEquals(Color.web("#102030"), panel.picker(ERROR).getValue());
            Color success = panel.picker("-nbfx-output-success").getValue();
            Color text = panel.picker(TEXT).getValue();
            assertNotEquals("the colours of the theme, each its own", success, text);
            // Read from the theme, they are not colours the user picked.
            panel.apply();
            assertEquals(1, settings.coloursProperty().get().size());
            return null;
        });
    }

    /** A console is in the font of the settings, and its text in the colours picked in place of the theme's. */
    @Test
    public void aConsoleIsInTheFontAndTheColoursOfTheSettings() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry output = new ConsoleRegistry();
            OutputSettings settings = new OutputSettings();
            OutputView view = new OutputView(output, settings);
            Stage stage = new Stage();
            Scene scene = new Scene(view, 600, 300);
            NbfxTheme.apply(scene);
            stage.setScene(scene);
            stage.show();
            try {
                ConsolePanel run = output.console("Run");
                run.append("plain\n");
                run.append("boom\n", OutputKind.ERROR);
                ConsolePane pane = (ConsolePane) view.tabs().getTabs().get(0).getContent();
                ConsoleTextModel model = pane.textModel();
                assertTrue(model.inlineStyle(0, 0), model.inlineStyle(0, 0).contains("-fx-font-family: \"Monospaced\";"));
                pulse(view);
                Color themed = (Color) text(view, "boom").getFill();

                settings.fontFamilyProperty().set("Serif");
                assertTrue(model.inlineStyle(0, 0), model.inlineStyle(0, 0).contains("-fx-font-family: \"Serif\";"));

                Color picked = Color.web("#123456");
                assertNotEquals(themed, picked);
                settings.setColours(Map.of(ERROR, picked));
                assertEquals("-nbfx-output-error: #123456;", pane.textArea().getStyle());
                // The text is still told its colour by the token: the token is what changed.
                assertTrue(model.inlineStyle(1, 0), model.inlineStyle(1, 0).contains("-fx-fill: -nbfx-output-error;"));
                pulse(view);
                assertEquals(picked, text(view, "boom").getFill());
                assertNotEquals(picked, text(view, "plain").getFill());

                settings.setColours(Map.of());
                assertEquals("", pane.textArea().getStyle());
                pulse(view);
                assertEquals(themed, text(view, "boom").getFill());
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    private static void pulse(Parent root) {
        root.applyCss();
        root.layout();
        root.applyCss();
    }

    /** The node drawing {@code content} under {@code root}. */
    private static Text text(Parent root, String content) {
        List<Text> found = new ArrayList<>();
        collect(root, content, found);
        assertEquals("the text '" + content + "'", 1, found.size());
        return found.get(0);
    }

    private static void collect(Node node, String content, List<Text> found) {
        if (node instanceof Text text && content.equals(text.getText())) {
            found.add(text);
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collect(child, content, found);
            }
        }
    }
}
