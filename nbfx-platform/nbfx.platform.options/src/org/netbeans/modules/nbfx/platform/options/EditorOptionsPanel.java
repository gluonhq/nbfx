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
package org.netbeans.modules.nbfx.platform.options;

import org.netbeans.api.nbfx.options.OptionsPanelController;
import org.netbeans.api.nbfx.options.OptionsRegistration;
import org.netbeans.api.nbfx.editor.EditorSettings;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The Editor options panel: whether every editor shows line numbers and the breadcrumbs bar, and
 * the indentation of a file that does not tell its own. The
 * controls are bound to the shared {@link EditorSettings}, which the launcher persists with the
 * session.
 *
 * @since 1.0
 */
@OptionsRegistration(id = EditorOptionsPanel.ID, categoryName = "Editor", position = 10)
public final class EditorOptionsPanel implements OptionsPanelController {

    /** The panel id, referenced by {@code @OptionsRegistration}. */
    public static final String ID = "editor";

    private final GridPane grid = new GridPane();
    private Spinner<Integer> indentation;
    /** Held here, and weakly by the settings, which outlive the panel. */
    private ChangeListener<Number> followed;

    /** Creates the panel. Must run on the JavaFX Application Thread. */
    public EditorOptionsPanel() {
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(8));
        EditorSettings settings = Lookup.getDefault().lookup(EditorSettings.class);
        if (settings != null) {
            CheckBox lineNumbers = new CheckBox(message("Options.showLineNumbers"));
            lineNumbers.selectedProperty().bindBidirectional(settings.showLineNumbers());
            CheckBox breadcrumbs = new CheckBox(message("Options.showBreadcrumbs"));
            breadcrumbs.selectedProperty().bindBidirectional(settings.showBreadcrumbs());
            // Of a file that does not tell its own: one that is indented is shifted by its step.
            Label indentationLabel = new Label(message("Options.indentation"));
            indentation = new Spinner<>(EditorSettings.MIN_INDENTATION, EditorSettings.MAX_INDENTATION,
                    settings.indentation().get());
            indentation.setAccessibleText(message("Options.indentation"));
            indentation.setTooltip(new Tooltip(message("Options.indentation.tooltip")));
            indentation.setPrefWidth(64);
            indentationLabel.setLabelFor(indentation);
            // Both ways: set here, and from elsewhere while the panel is open.
            indentation.valueProperty().addListener((value, was, now) -> {
                if (now != null && now != settings.indentation().get()) {
                    settings.indentation().set(now);
                }
            });
            followed = (value, was, now) -> indentation.getValueFactory().setValue(now.intValue());
            settings.indentation().addListener(new WeakChangeListener<>(followed));
            grid.add(lineNumbers, 0, 0, 2, 1);
            grid.add(breadcrumbs, 0, 1, 2, 1);
            grid.addRow(2, indentationLabel, indentation);
        }
    }

    @Override
    public Node getComponent() {
        return grid;
    }

    /** What sets the indentation; for tests. */
    Spinner<Integer> indentationSpinner() {
        return indentation;
    }

    private static String message(String key) {
        return NbBundle.getMessage(EditorOptionsPanel.class, key);
    }
}
