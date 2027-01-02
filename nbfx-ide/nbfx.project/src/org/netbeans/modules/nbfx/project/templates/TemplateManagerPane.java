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
package org.netbeans.modules.nbfx.project.templates;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.netbeans.modules.nbfx.project.newfile.TemplateIcons;
import org.netbeans.modules.nbfx.project.templates.TemplateStore.Entry;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;

/**
 * What the Template Manager shows: the templates as a tree, in the order New File lists them,
 * and beside it what can be done to the one selected - add a file as a template, make a
 * folder, duplicate, rename, move, revert to what its module gives, delete, open in the
 * editor - and the settings every template is told.
 */
final class TemplateManagerPane {

    /**
     * What the pane asks the user, so that a test answers in their place.
     */
    interface Prompts {

        /** A name, asked under {@code title} with {@code initial} proposed; nothing when the user gives none. */
        Optional<String> name(String title, String initial);

        /** Whether the user agrees to {@code question}. */
        boolean confirm(String question);

        /** A file of the disk to add as a template; nothing when the user chooses none. */
        Optional<FileObject> file();

        /** Says that {@code what} was not done, and why. */
        void failed(String what, IOException why);
    }

    private static final String STYLESHEET = TemplateIcons.class.getResource("newfile.css").toExternalForm();

    private final TemplateStore store;
    private final Prompts prompts;
    private final Consumer<FileObject> opener;
    private final TreeView<Entry> tree = new TreeView<>();
    private final Button add = button("TemplateManager.add");
    private final Button newFolder = button("TemplateManager.newFolder");
    private final Button duplicate = button("TemplateManager.duplicate");
    private final Button rename = button("TemplateManager.rename");
    private final Button moveUp = button("TemplateManager.moveUp");
    private final Button moveDown = button("TemplateManager.moveDown");
    private final Button revert = button("TemplateManager.revert");
    private final Button delete = button("TemplateManager.delete");
    private final Button settings = button("TemplateManager.settings");
    private final Button open = button("TemplateManager.open");
    private final BorderPane pane = new BorderPane();

    /**
     * Creates the pane. Must run on the JavaFX thread.
     *
     * @param opener opens a file in the editor
     */
    TemplateManagerPane(TemplateStore store, Prompts prompts, Consumer<FileObject> opener) {
        this.store = store;
        this.prompts = prompts;
        this.opener = opener;
        tree.setShowRoot(false);
        tree.setCellFactory(view -> new EntryCell());
        tree.getSelectionModel().selectedItemProperty().addListener((observable, old, now) -> enable());
        tree.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !open.isDisable()) {
                open.fire();
            }
        });
        add.setOnAction(event -> add());
        newFolder.setOnAction(event -> newFolder());
        duplicate.setOnAction(event -> run("TemplateManager.duplicate", () -> store.duplicate(selected())));
        rename.setOnAction(event -> rename());
        moveUp.setOnAction(event -> move(-1));
        moveDown.setOnAction(event -> move(1));
        revert.setOnAction(event -> revert());
        delete.setOnAction(event -> delete());
        settings.setOnAction(event -> opener.accept(store.settings()));
        open.setOnAction(event -> opener.accept(selected()));
        build();
        reload(null);
    }

    /** The pane. */
    Node getComponent() {
        return pane;
    }

    TreeView<Entry> tree() {
        return tree;
    }

    /** The button of {@code key}, as {@code TemplateManager.add}, for a test to press. */
    Button button(Key key) {
        return switch (key) {
            case ADD -> add;
            case NEW_FOLDER -> newFolder;
            case DUPLICATE -> duplicate;
            case RENAME -> rename;
            case MOVE_UP -> moveUp;
            case MOVE_DOWN -> moveDown;
            case REVERT -> revert;
            case DELETE -> delete;
            case SETTINGS -> settings;
            case OPEN -> open;
        };
    }

    /** The buttons of the pane. */
    enum Key {
        ADD, NEW_FOLDER, DUPLICATE, RENAME, MOVE_UP, MOVE_DOWN, REVERT, DELETE, SETTINGS, OPEN
    }

    /** Selects the entry of {@code file}, with the folders it is in open. */
    void select(FileObject file) {
        TreeItem<Entry> item = find(tree.getRoot(), file);
        if (item != null) {
            for (TreeItem<Entry> parent = item.getParent(); parent != null; parent = parent.getParent()) {
                parent.setExpanded(true);
            }
            tree.getSelectionModel().select(item);
            tree.scrollTo(tree.getRow(item));
        } else {
            tree.getSelectionModel().clearSelection();
        }
        enable();
    }

    private void build() {
        pane.getStyleClass().add("new-file-chooser");
        pane.getStylesheets().add(STYLESHEET);
        pane.setPadding(new Insets(4));
        Label title = new Label(message("TemplateManager.templates"));
        title.setLabelFor(tree);
        VBox left = new VBox(4, title, tree);
        VBox.setVgrow(tree, Priority.ALWAYS);
        pane.setCenter(left);
        Region grow = new Region();
        VBox.setVgrow(grow, Priority.ALWAYS);
        VBox buttons = new VBox(6, add, newFolder, gap(), duplicate, rename, gap(), moveUp, moveDown, gap(),
                revert, delete, gap(), settings, grow, open);
        buttons.setPadding(new Insets(21, 0, 0, 10));
        buttons.setFillWidth(true);
        pane.setRight(buttons);
    }

    private static Region gap() {
        Region gap = new Region();
        gap.setMinHeight(6);
        return gap;
    }

    private static Button button(String key) {
        Button button = new Button(message(key));
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }

    /** Lists the templates again, as they are now, with what was open still open, and selects {@code file}. */
    private void reload(FileObject file) {
        Set<FileObject> expanded = new HashSet<>();
        collectExpanded(tree.getRoot(), expanded);
        TreeItem<Entry> root = new TreeItem<>();
        fill(root, store.entries(), expanded);
        tree.setRoot(root);
        select(file);
    }

    private static void fill(TreeItem<Entry> parent, List<Entry> entries, Set<FileObject> expanded) {
        for (Entry entry : entries) {
            TreeItem<Entry> item = new TreeItem<>(entry);
            fill(item, entry.children(), expanded);
            item.setExpanded(expanded.contains(entry.file()));
            parent.getChildren().add(item);
        }
    }

    private static void collectExpanded(TreeItem<Entry> item, Set<FileObject> expanded) {
        if (item == null) {
            return;
        }
        if (item.isExpanded() && item.getValue() != null) {
            expanded.add(item.getValue().file());
        }
        item.getChildren().forEach(child -> collectExpanded(child, expanded));
    }

    private static TreeItem<Entry> find(TreeItem<Entry> item, FileObject file) {
        if (item == null || file == null) {
            return null;
        }
        if (item.getValue() != null && item.getValue().file().equals(file)) {
            return item;
        }
        for (TreeItem<Entry> child : item.getChildren()) {
            TreeItem<Entry> found = find(child, file);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void enable() {
        Entry entry = entry();
        FileObject file = entry == null ? null : entry.file();
        boolean none = file == null;
        duplicate.setDisable(none || entry.category() || file.isFolder());
        rename.setDisable(none);
        moveUp.setDisable(none || !store.canMove(file, -1));
        moveDown.setDisable(none || !store.canMove(file, 1));
        revert.setDisable(none || !store.canRevert(file));
        delete.setDisable(none);
        open.setDisable(none || !file.isData());
        settings.setDisable(store.settings() == null);
        add.setDisable(store.root() == null);
        newFolder.setDisable(store.root() == null);
    }

    private Entry entry() {
        TreeItem<Entry> item = tree.getSelectionModel().getSelectedItem();
        return item == null ? null : item.getValue();
    }

    private FileObject selected() {
        Entry entry = entry();
        return entry == null ? null : entry.file();
    }

    /** The folder what is added goes in: the one selected, the one of the template selected, or the root. */
    private FileObject folder() {
        Entry entry = entry();
        if (entry == null) {
            return store.root();
        }
        return entry.category() ? entry.file() : entry.file().getParent();
    }

    private void add() {
        FileObject folder = folder();
        prompts.file().ifPresent(file -> run("TemplateManager.add", () -> store.add(file, folder)));
    }

    private void newFolder() {
        FileObject folder = folder();
        prompts.name(message("TemplateManager.newFolder.title"), message("TemplateManager.newFolder.name"))
                .ifPresent(name -> run("TemplateManager.newFolder", () -> store.newFolder(folder, name)));
    }

    private void rename() {
        Entry entry = entry();
        prompts.name(message("TemplateManager.rename.title"), entry.name())
                .ifPresent(name -> run("TemplateManager.rename", () -> {
                    store.rename(entry.file(), name);
                    return entry.file();
                }));
    }

    private void move(int by) {
        FileObject file = selected();
        run(by < 0 ? "TemplateManager.moveUp" : "TemplateManager.moveDown", () -> {
            store.move(file, by);
            return file;
        });
    }

    private void revert() {
        Entry entry = entry();
        // A folder goes back with all it has, what the user added to it too: asked first.
        if (entry.category() && !prompts.confirm(message("TemplateManager.revert.folder", entry.name()))) {
            return;
        }
        run("TemplateManager.revert", () -> {
            store.revert(entry.file());
            return entry.file();
        });
    }

    private void delete() {
        Entry entry = entry();
        String question = entry.category() ? "TemplateManager.delete.folder" : "TemplateManager.delete.template";
        if (!prompts.confirm(message(question, entry.name()))) {
            return;
        }
        FileObject parent = entry.file().getParent();
        run("TemplateManager.delete", () -> {
            store.delete(entry.file());
            return parent.equals(store.root()) ? null : parent;
        });
    }

    /** Something to do to the templates that gives the file to select after it. */
    private interface Change {
        FileObject apply() throws IOException;
    }

    private void run(String what, Change change) {
        FileObject select = selected();
        try {
            select = change.apply();
        } catch (IOException ex) {
            prompts.failed(message(what), ex);
        }
        reload(select != null && select.isValid() ? select : null);
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(TemplateManagerPane.class, key, arguments);
    }

    private static final class EntryCell extends TreeCell<Entry> {
        @Override
        protected void updateItem(Entry item, boolean empty) {
            super.updateItem(item, empty);
            boolean none = empty || item == null;
            setText(none ? null : item.name());
            setGraphic(none ? null : TemplateIcons.view(TemplateStore.asTemplate(item.file())));
        }
    }
}
