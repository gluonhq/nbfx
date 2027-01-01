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

import java.io.IOException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.api.nbfx.options.OptionsPanelController;
import org.netbeans.api.nbfx.options.OptionsSubRegistration;
import org.netbeans.modules.nbfx.platform.options.CodeTemplatesOptionsModel.Row;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * Editor &rarr; Code Templates in the options: the code templates of a language, to add, change
 * and remove, and the key that expands one and what is done to its text, which are of all
 * languages. What is changed is written when the options are applied.
 */
@OptionsSubRegistration(id = CodeTemplatesOptionsPanel.ID, location = EditorOptionsPanel.ID,
        displayName = "Code Templates", keywords = "code templates,abbreviations", position = 100)
public final class CodeTemplatesOptionsPanel implements OptionsPanelController {

    /** The panel id under that of the Editor: {@code editor/codetemplates}. */
    public static final String ID = "codetemplates";

    private static final Logger LOG = Logger.getLogger(CodeTemplatesOptionsPanel.class.getName());

    private final VBox root = new VBox(8);
    private final CodeTemplatesOptionsModel model;
    private final ComboBox<String> languages = new ComboBox<>();
    private final TableView<Row> table = new TableView<>();
    private final TextField abbreviation = new TextField();
    private final TextArea text = new TextArea();
    private final TextField description = new TextField();
    private final TextField contexts = new TextField();
    private final Button add = new Button(message("CodeTemplates.new"));
    private final Button remove = new Button(message("CodeTemplates.remove"));
    private final ComboBox<CodeTemplates.ExpandKey> expandKey = new ComboBox<>();
    private final ComboBox<CodeTemplates.OnExpand> onExpand = new ComboBox<>();
    private final Label problem = new Label();
    /** Set while the fields are filled from a template, which is no change of it. */
    private boolean showing;

    /** Creates the panel over the code templates of the global Lookup. Must run on the JavaFX Application Thread. */
    public CodeTemplatesOptionsPanel() {
        this(Lookup.getDefault().lookup(CodeTemplates.class));
    }

    CodeTemplatesOptionsPanel(CodeTemplates service) {
        model = service == null ? null : new CodeTemplatesOptionsModel(service);
        root.setPadding(new Insets(8));
        if (model == null) {
            root.getChildren().add(new Label(message("CodeTemplates.empty")));
            return;
        }
        languages.setConverter(converter(model::languageName));
        languages.setAccessibleText(message("CodeTemplates.language"));
        languages.valueProperty().addListener((value, was, now) -> showLanguage(now));
        Label languageLabel = new Label(message("CodeTemplates.language"));
        languageLabel.setLabelFor(languages);

        table.getColumns().add(column("CodeTemplates.abbreviation", row -> row.abbreviation, 90));
        table.getColumns().add(column("CodeTemplates.text", Row::line, 260));
        table.getColumns().add(column("CodeTemplates.description", row -> row.description, 130));
        // The columns share the width there is: nothing is scrolled sideways.
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setMinWidth(0);
        table.setPlaceholder(new Label(message("CodeTemplates.empty")));
        table.setPrefHeight(170);
        table.getSelectionModel().selectedItemProperty().addListener((value, was, now) -> showTemplate(now));
        VBox.setVgrow(table, Priority.ALWAYS);

        add.setOnAction(event -> {
            Row row = model.add(languages.getValue());
            table.getItems().setAll(model.rows(languages.getValue()));
            table.getSelectionModel().select(row);
            table.scrollTo(row);
            abbreviation.requestFocus();
            abbreviation.selectAll();
            check();
        });
        remove.setOnAction(event -> {
            Row row = table.getSelectionModel().getSelectedItem();
            if (row != null) {
                int index = table.getSelectionModel().getSelectedIndex();
                model.remove(languages.getValue(), row);
                table.getItems().remove(row);
                if (!table.getItems().isEmpty()) {
                    table.getSelectionModel().select(Math.min(index, table.getItems().size() - 1));
                }
                check();
            }
        });
        VBox buttons = new VBox(8, add, remove);
        // As wide as what they say, whatever the table would take.
        buttons.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        add.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        remove.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        add.setMaxWidth(Double.MAX_VALUE);
        remove.setMaxWidth(Double.MAX_VALUE);
        HBox list = new HBox(8, table, buttons);
        HBox.setHgrow(table, Priority.ALWAYS);
        VBox.setVgrow(list, Priority.ALWAYS);

        text.setPrefRowCount(6);
        text.getStyleClass().add("code-template-text");
        contexts.setTooltip(new Tooltip(message("CodeTemplates.contexts.tooltip")));
        edits(abbreviation, (row, typed) -> row.abbreviation = typed);
        edits(text, (row, typed) -> row.text = typed);
        edits(description, (row, typed) -> row.description = typed);
        edits(contexts, (row, typed) -> row.contexts = typed);
        GridPane fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(6);
        ColumnConstraints labels = new ColumnConstraints();
        ColumnConstraints values = new ColumnConstraints();
        values.setHgrow(Priority.ALWAYS);
        fields.getColumnConstraints().addAll(labels, values);
        fields.addRow(0, labelled("CodeTemplates.abbreviation", abbreviation), abbreviation);
        fields.addRow(1, labelled("CodeTemplates.text", text), text);
        fields.addRow(2, labelled("CodeTemplates.description", description), description);
        fields.addRow(3, labelled("CodeTemplates.contexts", contexts), contexts);

        expandKey.setItems(FXCollections.observableArrayList(CodeTemplates.ExpandKey.values()));
        expandKey.setConverter(converter(key -> message("CodeTemplates.key." + key.name())));
        expandKey.valueProperty().addListener((value, was, now) -> {
            if (now != null && !showing) {
                model.setExpandKey(now);
            }
        });
        onExpand.setItems(FXCollections.observableArrayList(CodeTemplates.OnExpand.values()));
        onExpand.setConverter(converter(action -> message("CodeTemplates.action." + action.name())));
        onExpand.valueProperty().addListener((value, was, now) -> {
            if (now != null && !showing) {
                model.setOnExpand(now);
            }
        });
        HBox expanding = new HBox(8, labelled("CodeTemplates.expandKey", expandKey), expandKey,
                labelled("CodeTemplates.onExpand", onExpand), onExpand);
        expanding.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox language = new HBox(8, languageLabel, languages);
        language.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        problem.getStyleClass().add("options-problem");
        problem.setWrapText(true);
        problem.setManaged(false);
        problem.setVisible(false);
        root.getChildren().addAll(language, list, fields, expanding, problem);
        load();
    }

    private static Label labelled(String key, Node node) {
        Label label = new Label(message(key));
        label.setLabelFor(node);
        label.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        if (node instanceof javafx.scene.control.Control control) {
            control.setAccessibleText(message(key));
        }
        return label;
    }

    private static TableColumn<Row, String> column(String key, Function<Row, String> value, double width) {
        TableColumn<Row, String> column = new TableColumn<>(message(key));
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        return column;
    }

    private static <T> StringConverter<T> converter(Function<T, String> name) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : name.apply(value);
            }

            @Override
            public T fromString(String string) {
                return null;
            }
        };
    }

    /** What is typed in {@code field} is of the template selected. */
    private void edits(TextInputControl field, BiConsumer<Row, String> set) {
        field.textProperty().addListener((value, was, now) -> {
            Row row = table.getSelectionModel().getSelectedItem();
            if (showing || row == null) {
                return;
            }
            set.accept(row, now == null ? "" : now);
            model.changed(languages.getValue());
            table.refresh();
            check();
        });
    }

    private void showLanguage(String mimeType) {
        table.getItems().setAll(mimeType == null ? java.util.List.of() : model.rows(mimeType));
        add.setDisable(mimeType == null);
        if (table.getItems().isEmpty()) {
            showTemplate(null);
        } else {
            table.getSelectionModel().selectFirst();
        }
    }

    private void showTemplate(Row row) {
        showing = true;
        try {
            abbreviation.setText(row == null ? "" : row.abbreviation);
            text.setText(row == null ? "" : row.text);
            description.setText(row == null ? "" : row.description);
            contexts.setText(row == null ? "" : row.contexts);
        } finally {
            showing = false;
        }
        for (Node field : new Node[] {abbreviation, text, description, contexts, remove}) {
            field.setDisable(row == null);
        }
    }

    /** Says what is wrong, when something is: the options are then not written. */
    private void check() {
        CodeTemplatesOptionsModel.Problem found = model.problem();
        problem.setText(found == null ? "" : NbBundle.getMessage(CodeTemplatesOptionsPanel.class,
                "CodeTemplates.problem." + found.kind().name(), model.languageName(found.mimeType()),
                found.abbreviation()));
        problem.setManaged(found != null);
        problem.setVisible(found != null);
    }

    @Override
    public Node getComponent() {
        return root;
    }

    /** Takes the templates as they are kept, unless some were changed here and are still to be applied. */
    @Override
    public void load() {
        if (model == null || model.isChanged()) {
            return;
        }
        reload();
    }

    private void reload() {
        String language = languages.getValue();
        model.load();
        showing = true;
        try {
            expandKey.setValue(model.expandKey());
            onExpand.setValue(model.onExpand());
        } finally {
            showing = false;
        }
        languages.getItems().setAll(model.languages());
        if (language != null && languages.getItems().contains(language)) {
            languages.setValue(language);
            showLanguage(language);
        } else if (!languages.getItems().isEmpty()) {
            languages.getSelectionModel().selectFirst();
        } else {
            showLanguage(null);
        }
        check();
    }

    @Override
    public void apply() {
        if (model == null || !model.isChanged()) {
            return;
        }
        try {
            model.apply();
        } catch (IOException ex) {
            LOG.log(Level.WARNING, "The code templates could not be written", ex);
        }
    }

    @Override
    public void cancel() {
        if (model != null) {
            reload();
        }
    }

    @Override
    public boolean isValid() {
        return model == null || model.problem() == null;
    }

    private static String message(String key) {
        return NbBundle.getMessage(CodeTemplatesOptionsPanel.class, key);
    }

    /** The parts of the panel; for tests. */
    ComboBox<String> languageChoice() {
        return languages;
    }

    TableView<Row> templateTable() {
        return table;
    }

    TextField abbreviationField() {
        return abbreviation;
    }

    TextArea textField() {
        return text;
    }

    Button addButton() {
        return add;
    }

    Button removeButton() {
        return remove;
    }

    ComboBox<CodeTemplates.ExpandKey> expandKeyChoice() {
        return expandKey;
    }

    Label problemLabel() {
        return problem;
    }
}
