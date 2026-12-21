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
import java.util.Set;
import java.util.function.Predicate;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.geometry.Pos;
import javafx.scene.AccessibleAttribute;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Alert;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellIconProvider;

/**
 * Customize Toolbars: the commands there are, by category, and what is on each tool bar; and the
 * bars of the user's own, made, named and done away with. The bars change as it is used, and
 * commands can be dragged onto them: see {@link ToolBarEdit}, which keeps it all or takes it back.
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
    final Button create = button("ToolBarCustomizer.new", this::create);
    final Button rename = button("ToolBarCustomizer.rename", this::rename);
    final Button delete = button("ToolBarCustomizer.delete", () -> delete(bars.getValue()));
    /** Asks for the name of a bar, with the one it has; replaced by tests. */
    UnaryOperator<String> nameAsker = this::askName;
    /** Asks whether a bar with something on it is done away with; another in tests. */
    Predicate<ToolBarItems.Bar> deleteAsker = this::askDelete;

    private final ShellContext context;
    private final ToolBarEdit edit;
    private final ToolBarItems model;
    private final Consumer<String> itemsListener = this::itemsChanged;
    private final Runnable barsListener = this::showBars;
    /** What each bar has, with the separators at its end that are not shown until something follows them. */
    private final Map<String, List<String>> edited = new LinkedHashMap<>();
    private final Map<String, Command> known = new LinkedHashMap<>();
    private List<ToolBarCommands.Category> offered = List.of();
    /** The names that more than one of the commands offered has. */
    private Set<String> shared = Set.of();
    /** The categories the user opened, which are open again when the commands are shown anew. */
    private final Set<String> opened = new HashSet<>();
    /** Shown in place of the commands when the search finds none. */
    final Label notFound = new Label(message("ToolBarCustomizer.notFound"));

    ToolBarCustomizer(ShellContext context, ToolBarEdit edit) {
        this.context = context;
        this.edit = edit;
        this.model = edit.model();
        getStyleClass().add("toolbar-customizer");
        search.setPromptText(message("ToolBarCustomizer.search"));
        search.setAccessibleText(message("ToolBarCustomizer.search"));
        items.setAccessibleText(message("ToolBarCustomizer.items"));
        commands.setShowRoot(false);
        commands.setRoot(new TreeItem<>());
        commands.setCellFactory(view -> new CommandCell());
        commands.getSelectionModel().selectedItemProperty().subscribe(entry -> updateButtons());
        commands.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && !add.isDisabled()) {
                add();
            }
        });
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
        Label hint = new Label(message("ToolBarCustomizer.hint"));
        hint.setWrapText(true);
        hint.setMinHeight(USE_PREF_SIZE);
        StackPane found = new StackPane(commands, notFound);
        notFound.setVisible(false);
        VBox left = new VBox(commandsLabel, search, found, hint);
        VBox middle = new VBox(add, remove, separator, up, down, reset, resetAll);
        HBox ownRow = new HBox(create, rename, delete);
        ownRow.getStyleClass().add("toolbar-customizer-row");
        VBox right = new VBox(barRow, ownRow, items);
        ownRow.getChildren().forEach(button -> HBox.setHgrow(button, Priority.ALWAYS));
        for (Node button : Stream.concat(middle.getChildren().stream(), ownRow.getChildren().stream()).toList()) {
            ((Button) button).setMaxWidth(Double.MAX_VALUE);
            ((Button) button).setMinWidth(USE_PREF_SIZE);
        }
        middle.setAlignment(Pos.CENTER);
        for (VBox column : List.of(left, middle, right)) {
            column.getStyleClass().add("toolbar-customizer-column");
        }
        VBox.setVgrow(found, Priority.ALWAYS);
        VBox.setVgrow(items, Priority.ALWAYS);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        getChildren().addAll(left, middle, right);

        bars.valueProperty().subscribe(bar -> {
            if (bar != null) {
                offered = ToolBarCommands.offered(context, bar.id());
                Set<String> names = new HashSet<>();
                shared = offered.stream().flatMap(category -> category.commands().stream()).map(Command::getText)
                        .filter(name -> !names.add(name)).collect(Collectors.toSet());
                offered.forEach(category -> category.commands()
                        .forEach(command -> known.putIfAbsent(command.getId(), command)));
                showItems();
                showCommands();
            } else {
                // With no bar there is none to offer a command for.
                offered = List.of();
                shared = Set.of();
                showCommands();
            }
        });
        showBars();
        search.textProperty().addListener((value, was, now) -> showCommands());
        model.addListener(itemsListener);
        model.addBarsListener(barsListener);
    }

    /** Opens it beside the window of the bars, which can be used meanwhile, and runs {@code closed} at its end. */
    /** Has the user choose what is on the bars of {@code container}, which are customized from now until it is closed. */
    static Dialog<?> show(ShellContext context, ToolBarContainer container, Runnable closed) {
        return show(context, container, closed, Dialog::show);
    }

    /**
     * As the other, shown by {@code shower}. If that or anything before it fails, all is taken
     * back here: the bars are not left as customized, with buttons that do nothing, and nothing
     * is left listening to them.
     */
    static Dialog<?> show(ShellContext context, ToolBarContainer container, Runnable closed,
            Consumer<Dialog<?>> shower) {
        ToolBarEdit edit = null;
        ToolBarCustomizer customizer = null;
        try {
            // Which takes itself back if it fails while it is made.
            edit = new ToolBarEdit(container);
            customizer = new ToolBarCustomizer(context, edit);
            return show(customizer, edit, closed, shower);
        } catch (RuntimeException | Error failure) {
            if (customizer != null) {
                customizer.forget();
            }
            if (edit != null) {
                // What fails while it is taken back is told with it, and not in its place.
                try {
                    edit.close(false);
                } catch (RuntimeException | Error second) {
                    failure.addSuppressed(second);
                }
            }
            throw failure;
        }
    }

    private static Dialog<?> show(ToolBarCustomizer customizer, ToolBarEdit edit, Runnable closed,
            Consumer<Dialog<?>> shower) {
        Dialog<ButtonType> dialog = new Dialog<>();
        ShellDialogSupport.install(dialog, message("ToolBarCustomizer.title"));
        dialog.getDialogPane().getStyleClass().add("toolbar-customizer-dialog");
        dialog.initModality(Modality.NONE);
        // Of the window whose bars it changes, also when asked for in a detached one, which
        // follows them: the buttons are dragged there, and it is closed with that window.
        if (edit.container().getScene() != null) {
            dialog.initOwner(edit.container().getScene().getWindow());
        }
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().setContent(customizer);
        dialog.setOnShown(event -> {
            customizer.search.requestFocus();
            // Before the window it was asked for in, when that is not its own.
            if (dialog.getDialogPane().getScene().getWindow() instanceof Stage stage) {
                stage.toFront();
            }
        });
        edit.takeOff(dialog.getDialogPane());
        dialog.setOnHidden(event -> {
            customizer.close(dialog.getResult() == ButtonType.OK);
            closed.run();
        });
        try {
            shower.accept(dialog);
        } catch (RuntimeException | Error failure) {
            // Not left on the screen with nothing behind it; who called takes the rest back.
            dialog.setOnHidden(null);
            if (dialog.isShowing()) {
                dialog.getDialogPane().getScene().getWindow().hide();
            }
            throw failure;
        }
        return dialog;
    }

    /** Keeps the bars as they are, or has them as they were. */
    /** Listens to the bars no more. */
    private void forget() {
        model.removeListener(itemsListener);
        model.removeBarsListener(barsListener);
    }

    void close(boolean keep) {
        forget();
        edit.close(keep);
    }

    /** The bars there are, with the one that was chosen, or the first. */
    private void showBars() {
        ToolBarItems.Bar chosen = bars.getValue();
        List<ToolBarItems.Bar> all = model.bars();
        all.forEach(bar -> edited.computeIfAbsent(bar.id(), id -> new ArrayList<>(model.items(id))));
        edited.keySet().retainAll(all.stream().map(ToolBarItems.Bar::id).toList());
        bars.getItems().setAll(all);
        bars.setValue(all.stream().filter(bar -> chosen != null && bar.id().equals(chosen.id())).findFirst()
                .orElse(all.isEmpty() ? null : all.getFirst()));
        if (all.isEmpty()) {
            showItems();
        }
    }

    private void showItems() {
        items.getItems().setAll(bars.getValue() == null ? List.of() : edited.get(bars.getValue().id()));
        items.getSelectionModel().clearSelection();
        updateButtons();
    }

    /** Something was dragged onto {@code bar}, or off it, if it has other items than are shown here. */
    private void itemsChanged(String bar) {
        if (edited.containsKey(bar) && !ToolBarItems.parted(edited.get(bar)).equals(model.items(bar))) {
            edited.put(bar, new ArrayList<>(model.items(bar)));
            if (bars.getValue() != null && bar.equals(bars.getValue().id())) {
                showItems();
            }
        }
    }

    private void create() {
        String name = nameAsker.apply("");
        if (name != null) {
            String id = model.create(name);
            bars.getItems().stream().filter(bar -> id.equals(bar.id())).findFirst().ifPresent(bars::setValue);
        }
    }

    private void rename() {
        ToolBarItems.Bar bar = bars.getValue();
        String name = nameAsker.apply(bar.name());
        if (name != null) {
            model.rename(bar.id(), name);
        }
    }

    private void delete(ToolBarItems.Bar bar) {
        if (model.items(bar.id()).isEmpty() || deleteAsker.test(bar)) {
            model.delete(bar.id());
        }
    }

    /** Asks for the name of a bar; {@code null} if it is given up. */
    private boolean askDelete(ToolBarItems.Bar bar) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, java.text.MessageFormat.format(message("ToolBarCustomizer.deleteAsk"), bar.name()),
                ButtonType.OK, ButtonType.CANCEL);
        ShellDialogSupport.install(alert, message("ToolBarCustomizer.deleteTitle"));
        alert.setHeaderText(null);
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private String askName(String name) {
        TextInputDialog dialog = new TextInputDialog(name);
        ShellDialogSupport.install(dialog, message(name.isEmpty() ? "ToolBarCustomizer.newTitle"
                : "ToolBarCustomizer.renameTitle"));
        dialog.setHeaderText(null);
        dialog.setGraphic(null);
        dialog.setContentText(message("ToolBarCustomizer.name"));
        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(dialog.getEditor().textProperty()
                .map(text -> !canBeNamed(text, name)));
        Label why = new Label();
        why.textProperty().bind(dialog.getEditor().textProperty().map(text -> refusal(text, name)).orElse(""));
        if (dialog.getDialogPane().getContent() instanceof GridPane grid) {
            grid.add(why, 1, 1);
        }
        return dialog.showAndWait().map(String::strip).orElse(null);
    }

    /** Whether a bar that has the name {@code name} can have {@code text} for one: no other has it. */
    /** Why a bar named {@code name} cannot be named {@code text}, when that is not plain; {@code null} otherwise. */
    String refusal(String text, String name) {
        return !text.isBlank() && !canBeNamed(text, name) ? message("ToolBarCustomizer.nameTaken") : null;
    }

    boolean canBeNamed(String text, String name) {
        String wanted = text.strip();
        return !wanted.isEmpty() && model.bars().stream().map(ToolBarItems.Bar::name)
                .noneMatch(other -> other.equalsIgnoreCase(wanted) && !other.equals(name));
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
        model.reset(bar.id());
        edited.put(bar.id(), new ArrayList<>(model.items(bar.id())));
        if (bar.equals(bars.getValue())) {
            showItems();
        }
    }

    /** Those of the user's own are left as they are: nothing is registered for them. */
    private void resetAll() {
        model.bars().stream().filter(bar -> !ToolBarItems.isOwn(bar.id())).forEach(this::reset);
    }

    private void edited(int select) {
        String bar = bars.getValue().id();
        edited.put(bar, new ArrayList<>(items.getItems()));
        List<String> parted = ToolBarItems.parted(items.getItems());
        if (!parted.equals(model.items(bar))) {
            model.set(bar, parted);
        }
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
        boolean none = bars.getValue() == null;
        add.setDisable(none || command == null || items.getItems().contains(command.getId()));
        separator.setDisable(none);
        int at = items.getSelectionModel().getSelectedIndex();
        remove.setDisable(at < 0);
        up.setDisable(at <= 0);
        down.setDisable(at < 0 || at >= items.getItems().size() - 1);
        boolean own = bars.getValue() != null && ToolBarItems.isOwn(bars.getValue().id());
        reset.setDisable(own || none);
        resetAll.setDisable(model.bars().stream().allMatch(bar -> ToolBarItems.isOwn(bar.id())));
        rename.setDisable(!own);
        delete.setDisable(!own);
    }

    /** Those of the categories, or those with what is searched for in their names. */
    /** What tells {@code entry} from another command with its name: its id; {@code null} when none has it. */
    String told(Entry entry) {
        return entry.command() != null && shared.contains(entry.text()) ? entry.command().getId() : null;
    }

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
            item.setExpanded(!text.isEmpty() || opened.contains(category.name()));
            if (text.isEmpty()) {
                item.expandedProperty().subscribe(open -> {
                    if (open) {
                        opened.add(category.name());
                    } else {
                        opened.remove(category.name());
                    }
                });
            }
            if (!item.getChildren().isEmpty()) {
                shown.add(item);
            }
        }
        commands.getSelectionModel().clearSelection();
        commands.getRoot().getChildren().setAll(shown);
        notFound.setVisible(shown.isEmpty());
        notFound.setText(message(!text.isEmpty() ? "ToolBarCustomizer.notFound"
                : bars.getValue() == null ? "ToolBarCustomizer.noBar" : "ToolBarCustomizer.notAvailable"));
        // The label is only seen. Said of the search too, which has the focus while it is typed
        // in, and told as a change; and of the list, for when the focus goes there.
        String said = shown.isEmpty() ? notFound.getText() : null;
        commands.setAccessibleHelp(said);
        if (!java.util.Objects.equals(said, search.getAccessibleHelp())) {
            search.setAccessibleHelp(said);
            search.notifyAccessibleAttributeChanged(AccessibleAttribute.HELP);
        }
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

        CommandCell() {
            setOnDragDetected(event -> {
                if (getItem() != null && getItem().command() != null) {
                    edit.startDrag(this, getGraphic(), getItem().command().getId());
                    event.consume();
                }
            });
        }

        @Override
        protected void updateItem(Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            boolean nothing = empty || entry == null;
            setText(nothing ? null : entry.text());
            String which = nothing ? null : told(entry);
            setTooltip(which == null ? null : new Tooltip(which));
            // Also for who does not see it, or has no mouse: read with the name.
            setAccessibleText(which == null ? null : entry.text() + " (" + which + ")");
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
