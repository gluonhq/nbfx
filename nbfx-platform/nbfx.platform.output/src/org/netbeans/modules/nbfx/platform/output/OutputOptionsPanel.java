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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Background;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import org.netbeans.api.nbfx.options.OptionsPanelController;
import org.netbeans.api.nbfx.options.OptionsRegistration;
import org.openide.util.NbBundle;

/**
 * The Output page of the Options window: the font of the consoles and its size, whether long
 * lines wrap, the lines a console keeps, and the colours of the text. What is set here is that of
 * every console, the {@link OutputSettings}, and is theirs with OK or Apply.
 * <p>
 * A colour is the theme's until the user picks one in its place: the page shows the colour the
 * text is in now, and Use Theme Colors drops the ones picked.
 */
@OptionsRegistration(id = OutputOptionsPanel.ID, categoryName = "Output", position = 30)
public final class OutputOptionsPanel implements OptionsPanelController {

    /** The panel id, referenced by {@code @OptionsRegistration} and by Settings... in the menu of a console. */
    public static final String ID = "output";

    /** What a colour of the theme is shown as while the page is in no window, with no theme to ask. */
    private static final Color NO_THEME = Color.GRAY;

    private final OutputSettings settings;
    private final GridPane grid = new GridPane();
    private final ComboBox<String> family = new ComboBox<>();
    private final Spinner<Integer> size = new Spinner<>((int) OutputSettings.MIN_FONT_SIZE,
            (int) OutputSettings.MAX_FONT_SIZE, (int) OutputSettings.DEFAULT_FONT_SIZE);
    private final CheckBox wrap = new CheckBox(message("Options.wrapText"));
    private final Spinner<Integer> lines = new Spinner<>(OutputSettings.MIN_LINE_LIMIT,
            OutputSettings.MAX_LINE_LIMIT, OutputSettings.DEFAULT_LINE_LIMIT, 1000);
    private final Button themeColours = new Button(message("Options.themeColours"));
    /** By theme token: what picks the colour, and a node drawn in the colour of the theme, to read it from. */
    private final Map<String, ColorPicker> pickers = new LinkedHashMap<>();
    private final Map<String, Region> probes = new LinkedHashMap<>();
    /** The colours picked, not yet those of the consoles. */
    private final Map<String, Color> picked = new LinkedHashMap<>();
    /** Whether the page shows the settings: only then has it anything to apply. */
    private boolean loaded;
    /** Whether the page, and not the user, is setting the colour pickers. */
    private boolean showing;

    /** Creates the panel. Must run on the JavaFX Application Thread. */
    public OutputOptionsPanel() {
        this(OutputSettings.getDefault());
    }

    OutputOptionsPanel(OutputSettings settings) {
        this.settings = settings;
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(8));

        List<String> families = new ArrayList<>(Font.getFamilies());
        families.remove(OutputSettings.DEFAULT_FONT_FAMILY);
        families.add(0, OutputSettings.DEFAULT_FONT_FAMILY);
        family.setItems(FXCollections.observableArrayList(families));
        family.setVisibleRowCount(12);
        grid.addRow(0, label("Options.font", family), family, label("Options.fontSize", size), size);
        size.setPrefWidth(72);

        grid.add(wrap, 0, 1, 4, 1);

        lines.setEditable(true);
        lines.setPrefWidth(110);
        lines.setTooltip(new Tooltip(message("Options.lineLimit.tooltip")));
        // What is typed is the value once the keyboard leaves, and not only with Enter.
        lines.focusedProperty().subscribe(focused -> {
            if (!focused) {
                commitLines();
            }
        });
        grid.add(label("Options.lineLimit", lines), 0, 2);
        grid.add(lines, 1, 2);

        Label colours = new Label(message("Options.colours"));
        colours.setStyle("-fx-font-weight: bold;");
        GridPane.setMargin(colours, new Insets(8, 0, 0, 0));
        grid.add(colours, 0, 3, 4, 1);
        int row = 4;
        for (String token : OutputSettings.COLOUR_TOKENS) {
            ColorPicker picker = new ColorPicker(NO_THEME);
            picker.valueProperty().subscribe(colour -> {
                if (!showing && colour != null) {
                    picked.put(token, opaque(colour));
                }
            });
            pickers.put(token, picker);
            // Not laid out and of no size: it is only there to have the colour of the theme.
            Region probe = new Region();
            probe.setManaged(false);
            probe.setMouseTransparent(true);
            probe.setStyle("-fx-background-color: " + token + ";");
            probes.put(token, probe);
            grid.add(label("Options.colour." + token.substring("-nbfx-output-".length()), picker), 0, row);
            grid.add(picker, 1, row++);
            grid.getChildren().add(probe);
        }
        themeColours.setTooltip(new Tooltip(message("Options.themeColours.tooltip")));
        themeColours.setOnAction(e -> {
            picked.clear();
            showColours();
        });
        grid.add(themeColours, 1, row);

        // The theme is the window's: its colours can be read once the page is in one.
        grid.sceneProperty().subscribe(scene -> {
            if (scene != null) {
                Platform.runLater(this::showColours);
            }
        });
    }

    @Override
    public Node getComponent() {
        return grid;
    }

    /** Shows the settings, unless the page already does: what was changed in it and not applied stays. */
    @Override
    public void load() {
        if (loaded) {
            return;
        }
        String font = settings.fontFamilyProperty().get();
        if (!family.getItems().contains(font)) {
            family.getItems().add(font);
        }
        family.setValue(font);
        size.getValueFactory().setValue((int) Math.round(settings.fontSizeProperty().get()));
        wrap.setSelected(settings.wrapTextProperty().get());
        lines.getValueFactory().setValue(OutputSettings.clampLines(settings.lineLimitProperty().get()));
        picked.clear();
        picked.putAll(settings.coloursProperty().get());
        showColours();
        loaded = true;
    }

    @Override
    public void apply() {
        if (!loaded) {
            return;
        }
        commitLines();
        settings.fontFamilyProperty().set(OutputSettings.family(family.getValue()));
        settings.fontSizeProperty().set(size.getValue());
        settings.wrapTextProperty().set(wrap.isSelected());
        settings.lineLimitProperty().set(lines.getValue());
        settings.setColours(picked);
    }

    @Override
    public void cancel() {
        loaded = false;
    }

    /** Each picker at the colour picked or, with none, at the colour of the theme. */
    private void showColours() {
        showing = true;
        try {
            for (String token : OutputSettings.COLOUR_TOKENS) {
                Color colour = picked.get(token);
                pickers.get(token).setValue(colour != null ? colour : themeColour(token));
            }
        } finally {
            showing = false;
        }
    }

    /** The colour the theme of the window has for {@code token}. */
    private Color themeColour(String token) {
        Region probe = probes.get(token);
        if (probe.getScene() != null) {
            probe.applyCss();
            Background background = probe.getBackground();
            if (background != null && !background.getFills().isEmpty()
                    && background.getFills().get(0).getFill() instanceof Color colour) {
                return opaque(colour);
            }
        }
        return NO_THEME;
    }

    /** Makes what is typed for the lines kept the value, within its limits; what is no number is dropped. */
    private void commitLines() {
        try {
            int typed = Integer.parseInt(lines.getEditor().getText().replaceAll("[\\s,._]", ""));
            lines.getValueFactory().setValue(OutputSettings.clampLines(typed));
        } catch (NumberFormatException notANumber) {
            // Shown again as it was.
        }
        lines.getEditor().setText(lines.getValueFactory().getConverter().toString(lines.getValue()));
    }

    private static Color opaque(Color colour) {
        return Color.color(colour.getRed(), colour.getGreen(), colour.getBlue());
    }

    private static Label label(String key, Node of) {
        Label label = new Label(message(key));
        label.setLabelFor(of);
        return label;
    }

    private static String message(String key) {
        return NbBundle.getMessage(OutputOptionsPanel.class, key);
    }

    // --- for tests ---

    ComboBox<String> familyBox() {
        return family;
    }

    Spinner<Integer> sizeSpinner() {
        return size;
    }

    CheckBox wrapBox() {
        return wrap;
    }

    Spinner<Integer> linesSpinner() {
        return lines;
    }

    ColorPicker picker(String token) {
        return pickers.get(token);
    }

    Button themeColoursButton() {
        return themeColours;
    }
}
