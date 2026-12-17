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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellIconProvider;

/**
 * Customize Toolbars: the commands there are, by category, and what is on each tool bar. The bars
 * change when it is agreed to, and not before.
 *
 * @since 1.0
 */
final class ToolBarCustomizer extends HBox {

    /** What the tree shows: a category, which has no command, or a command. */
    record Entry(String text, Command command) {
    }

    final TextField search = new TextField();
    final TreeView<Entry> commands = new TreeView<>();
    final ComboBox<ToolBarItems.Bar> bars = new ComboBox<>();
    final ListView<String> items = new ListView<>();
    final Button add = button("ToolBarCustomizer.add", this::add);
    final Button remove = button("ToolBarCustomizer.remove", this::remove);
    final Button separator = button("ToolBarCustomizer.addSeparator", () -> insert(ToolBarItems.SEPARATOR));
    final Button up = button("ToolBarCustomizer.up", () -> move(-1));
    final Button down = button("ToolBarCustomizer.down", () -> move(1));
    final Button reset = button("ToolBarCustomizer.reset", () -> reset(bars.getValue()));
    final Button resetAll = button("ToolBarCustomizer.resetAll", this::resetAll);

    private final ShellContext context;
    private final ToolBarItems model;
    /** What each bar is to have. */
    private final Map<String, List<String>> edited = new LinkedHashMap<>();
    private final Set<String> wereReset = new HashSet<>();
    private final Map<String, Command> known = new LinkedHashMap<>();
    private List<ToolBarCommands.Category> offered = List.of();

    ToolBarCustomizer(ShellContext context, ToolBarItems model) {
        this.context = context;
        this.model = model;
        getStyleClass().add("toolbar-customizer");
        for (ToolBarItems.Bar bar : model.bars()) {
            edited.put(bar.id(), new ArrayList<>(model.items(bar.id())));
        }

        search.setPromptText(message("ToolBarCustomizer.search"));
        search.setAccessibleText(message("ToolBarCustomizer.search"));
        commands.setShowRoot(false);
        commands.setRoot(new TreeItem<>());
        commands.setCellFactory(view -> new CommandCell());
        commands.getSelectionModel().selectedItemProperty().subscribe(entry -> updateButtons());
        commands.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && !add.isDisabled()) {
                add();
            }
        });
        bars.getItems().setAll(model.bars());
        bars.setMaxWidth(Double.MAX_VALUE);
        bars.setConverter(new StringConverter<>() {
            @Override
            public String toString(ToolBarItems.Bar bar) {
                return bar == null ? "" : bar.name();
            }

            @Override
            public ToolBarItems.Bar fromString(String text) {
                return null;
            }
        });
        items.setCellFactory(view -> new ItemCell());
        items.getSelectionModel().selectedIndexProperty().subscribe(index -> updateButtons());

        Label commandsLabel = new Label(message("ToolBarCustomizer.commands"));
        commandsLabel.setLabelFor(commands);
        Label barLabel = new Label(message("ToolBarCustomizer.bar"));
        barLabel.setLabelFor(bars);
        barLabel.setMinWidth(USE_PREF_SIZE);
        HBox barRow = new HBox(barLabel, bars);
        barRow.getStyleClass().add("toolbar-customizer-row");
        HBox.setHgrow(bars, Priority.ALWAYS);
        VBox left = new VBox(commandsLabel, search, commands);
        VBox middle = new VBox(add, remove, separator, up, down, reset, resetAll);
        VBox right = new VBox(barRow, items);
        for (Node button : middle.getChildren()) {
            ((Button) button).setMaxWidth(Double.MAX_VALUE);
            ((Button) button).setMinWidth(USE_PREF_SIZE);
        }
        middle.setAlignment(Pos.CENTER);
        for (VBox column : List.of(left, middle, right)) {
            column.getStyleClass().add("toolbar-customizer-column");
        }
        VBox.setVgrow(commands, Priority.ALWAYS);
        VBox.setVgrow(items, Priority.ALWAYS);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        getChildren().addAll(left, middle, right);

        bars.valueProperty().subscribe(bar -> {
            if (bar != null) {
                offered = ToolBarCommands.offered(context, bar.id());
                offered.forEach(category -> category.commands()
                        .forEach(command -> known.putIfAbsent(command.getId(), command)));
                items.getItems().setAll(edited.get(bar.id()));
                items.getSelectionModel().clearSelection();
                showCommands();
            }
        });
        bars.getSelectionModel().selectFirst();
        search.textProperty().addListener((value, was, now) -> showCommands());
    }

    /** Asks, and changes the bars if agreed to. */
    static void show(ShellContext context, ToolBarItems model) {
        ToolBarCustomizer customizer = new ToolBarCustomizer(context, model);
        Dialog<ButtonType> dialog = new Dialog<>();
        ShellDialogSupport.install(dialog, message("ToolBarCustomizer.title"));
        dialog.getDialogPane().getStyleClass().add("toolbar-customizer-dialog");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().setContent(customizer);
        dialog.setOnShown(event -> customizer.search.requestFocus());
        dialog.showAndWait().filter(ButtonType.OK::equals).ifPresent(ok -> customizer.apply());
    }

    /** Has the bars as they are here; those not changed are left alone. */
    void apply() {
        edited.forEach((bar, changed) -> {
            if (wereReset.contains(bar)) {
                model.reset(bar);
            }
            List<String> parted = ToolBarItems.parted(changed);
            if (!parted.equals(model.items(bar))) {
                model.set(bar, parted);
            }
        });
    }

    private void add() {
        insert(commands.getSelectionModel().getSelectedItem().getValue().command().getId());
    }

    /** After the item selected, or at the end. */
    private void insert(String item) {
        int selected = items.getSelectionModel().getSelectedIndex();
        int at = selected < 0 ? items.getItems().size() : selected + 1;
        items.getItems().add(at, item);
        edited(at);
    }

    private void remove() {
        int at = items.getSelectionModel().getSelectedIndex();
        items.getItems().remove(at);
        edited(Math.min(at, items.getItems().size() - 1));
    }

    private void move(int by) {
        int at = items.getSelectionModel().getSelectedIndex();
        String item = items.getItems().remove(at);
        items.getItems().add(at + by, item);
        edited(at + by);
    }

    private void reset(ToolBarItems.Bar bar) {
        wereReset.add(bar.id());
        edited.put(bar.id(), new ArrayList<>(model.registered(bar.id())));
        if (bar.equals(bars.getValue())) {
            items.getItems().setAll(edited.get(bar.id()));
            items.getSelectionModel().clearSelection();
            updateButtons();
        }
    }

    private void resetAll() {
        model.bars().forEach(this::reset);
    }

    private void edited(int select) {
        edited.put(bars.getValue().id(), new ArrayList<>(items.getItems()));
        items.getSelectionModel().clearSelection();
        if (select >= 0) {
            items.getSelectionModel().select(select);
            items.scrollTo(select);
        }
        updateButtons();
    }

    private void updateButtons() {
        TreeItem<Entry> chosen = commands.getSelectionModel().getSelectedItem();
        Command command = chosen == null || chosen.getValue() == null ? null : chosen.getValue().command();
        add.setDisable(command == null || items.getItems().contains(command.getId()));
        int at = items.getSelectionModel().getSelectedIndex();
        remove.setDisable(at < 0);
        up.setDisable(at <= 0);
        down.setDisable(at < 0 || at >= items.getItems().size() - 1);
    }

    /** Those of the categories, or those with what is searched for in their names. */
    private void showCommands() {
        String text = search.getText().strip().toLowerCase(Locale.ROOT);
        List<TreeItem<Entry>> shown = new ArrayList<>();
        for (ToolBarCommands.Category category : offered) {
            TreeItem<Entry> item = new TreeItem<>(new Entry(category.name(), null));
            for (Command command : category.commands()) {
                if (command.getText().toLowerCase(Locale.ROOT).contains(text)) {
                    item.getChildren().add(new TreeItem<>(new Entry(command.getText(), command)));
                }
            }
            item.setExpanded(!text.isEmpty());
            if (!item.getChildren().isEmpty()) {
                shown.add(item);
            }
        }
        commands.getSelectionModel().clearSelection();
        commands.getRoot().getChildren().setAll(shown);
        updateButtons();
    }

    /** The icon of {@code command} in the room of one, so that the names are in line. */
    private Node icon(Command command) {
        StackPane room = new StackPane();
        room.setMinSize(ShellIconProvider.TOOLBAR_SIZE, ShellIconProvider.TOOLBAR_SIZE);
        Node icon = command == null ? null : ShellToolBars.icon(context, command, ShellIconProvider.TOOLBAR_SIZE);
        if (icon != null) {
            room.getChildren().add(icon);
        }
        return room;
    }

    private Button button(String key, Runnable action) {
        Button button = new Button(message(key));
        button.setOnAction(event -> action.run());
        return button;
    }

    private static String message(String key) {
        return ShellDialogSupport.message(key);
    }

    private final class CommandCell extends TreeCell<Entry> {

        @Override
        protected void updateItem(Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            boolean nothing = empty || entry == null;
            setText(nothing ? null : entry.text());
            setGraphic(nothing || entry.command() == null ? null : icon(entry.command()));
        }
    }

    private final class ItemCell extends ListCell<String> {

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            boolean nothing = empty || item == null;
            boolean part = !nothing && ToolBarItems.isSeparator(item);
            Command command = nothing || part ? null : known.computeIfAbsent(item, context::command);
            setText(nothing ? null : part ? message("ToolBarCustomizer.separator")
                    : command == null ? item : command.getText());
            setGraphic(nothing ? null : icon(command));
        }
    }
}
