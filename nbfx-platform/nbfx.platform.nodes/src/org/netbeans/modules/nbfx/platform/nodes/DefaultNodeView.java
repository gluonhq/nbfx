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
package org.netbeans.modules.nbfx.platform.nodes;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Control;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.control.TreeView;
import javafx.scene.image.Image;
import org.netbeans.api.nbfx.icons.ThemedImageView;
import org.netbeans.api.nbfx.nodes.ChildrenModel;
import org.netbeans.api.nbfx.nodes.ExplorerContext;
import org.netbeans.api.nbfx.nodes.NodeModel;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.views.NodeContextMenuBuilder;
import org.netbeans.api.nbfx.views.NodeView;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ProxyLookup;

/**
 * The default JavaFX NodeView renderer: tree, list, tree-table and table over the toolkit-free
 * explorer model, with icon/name cells, multiple selection published as ExplorerContext,
 * child-model subscriptions and a context-menu builder hook.
 */
final class DefaultNodeView implements NodeView {

    private static final Logger LOG = Logger.getLogger(DefaultNodeView.class.getName());
    private static final int ICON_SIZE = 16;
    private static final Map<String, Image> IMAGES = new ConcurrentHashMap<>();
    private static final Map<String, Image> MISSING = new ConcurrentHashMap<>();

    private final Kind kind;
    private final Control control;
    private final TreeView<NodeModel> tree;
    private final TreeTableView<NodeModel> treeTable;
    private final ListView<NodeModel> list;
    private final TableView<NodeModel> table;
    private final ContextMenu contextMenu = new ContextMenu();
    private final Map<TreeItem<NodeModel>, TreeListener> treeListeners = new IdentityHashMap<>();
    private final Set<TreeItem<NodeModel>> loadedItems =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private NodeModel root;
    private ChildrenModel flatModel;
    private Runnable flatListener;
    private NodeContextMenuBuilder contextMenuBuilder;
    private ExplorerContext selection = ExplorerContext.empty();
    private boolean disposed;

    DefaultNodeView(Kind kind) {
        fxThread();
        this.kind = Objects.requireNonNull(kind, "kind");
        TreeView<NodeModel> treeValue = null;
        TreeTableView<NodeModel> treeTableValue = null;
        ListView<NodeModel> listValue = null;
        TableView<NodeModel> tableValue = null;
        Control controlValue;
        switch (kind) {
            case TREE -> {
                treeValue = new TreeView<>();
                treeValue.setShowRoot(true);
                treeValue.setCellFactory(view -> new NodeTreeCell());
                treeValue.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                treeValue.getSelectionModel().getSelectedItems().addListener(
                        (ListChangeListener<TreeItem<NodeModel>>) change -> updateSelection());
                treeValue.getFocusModel().focusedItemProperty().addListener(
                        (ChangeListener<TreeItem<NodeModel>>) (observable, old, now) -> updateSelection());
                treeValue.focusedProperty().addListener(
                        (ChangeListener<Boolean>) (observable, old, now) -> updateSelection());
                controlValue = treeValue;
            }
            case TREE_TABLE -> {
                treeTableValue = new TreeTableView<>();
                treeTableValue.setShowRoot(true);
                TreeTableColumn<NodeModel, NodeModel> column = new TreeTableColumn<>(
                        message("NodeView.column"));
                column.setCellValueFactory(cell ->
                        new ReadOnlyObjectWrapper<>(cell.getValue().getValue()));
                column.setCellFactory(c -> new NodeTreeTableCell());
                treeTableValue.getColumns().add(column);
                treeTableValue.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                treeTableValue.getSelectionModel().getSelectedItems().addListener(
                        (ListChangeListener<TreeItem<NodeModel>>) change -> updateSelection());
                treeTableValue.getFocusModel().focusedItemProperty().addListener(
                        (ChangeListener<TreeItem<NodeModel>>) (observable, old, now) -> updateSelection());
                treeTableValue.focusedProperty().addListener(
                        (ChangeListener<Boolean>) (observable, old, now) -> updateSelection());
                controlValue = treeTableValue;
            }
            case LIST -> {
                listValue = new ListView<>();
                listValue.setCellFactory(view -> new NodeListCell());
                listValue.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                listValue.getSelectionModel().getSelectedItems().addListener(
                        (ListChangeListener<NodeModel>) change -> updateSelection());
                listValue.getFocusModel().focusedItemProperty().addListener(
                        (ChangeListener<NodeModel>) (observable, old, now) -> updateSelection());
                listValue.focusedProperty().addListener(
                        (ChangeListener<Boolean>) (observable, old, now) -> updateSelection());
                controlValue = listValue;
            }
            case TABLE -> {
                tableValue = new TableView<>();
                TableColumn<NodeModel, NodeModel> column = new TableColumn<>(
                        message("NodeView.column"));
                column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
                column.setCellFactory(c -> new NodeTableCell());
                tableValue.getColumns().add(column);
                tableValue.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                tableValue.getSelectionModel().getSelectedItems().addListener(
                        (ListChangeListener<NodeModel>) change -> updateSelection());
                tableValue.getFocusModel().focusedItemProperty().addListener(
                        (ChangeListener<NodeModel>) (observable, old, now) -> updateSelection());
                tableValue.focusedProperty().addListener(
                        (ChangeListener<Boolean>) (observable, old, now) -> updateSelection());
                controlValue = tableValue;
            }
            default -> throw new IllegalStateException("Unknown NodeView kind: " + kind);
        }
        this.tree = treeValue;
        this.treeTable = treeTableValue;
        this.list = listValue;
        this.table = tableValue;
        this.control = controlValue;
        control.getStyleClass().addAll("nbfx-node-view",
                "nbfx-node-view-" + kind.name().toLowerCase(Locale.ROOT));
        control.setAccessibleText(message("NodeView.accessibleText"));
    }

    @Override
    public Node node() {
        return control;
    }

    @Override
    public void setRoot(NodeModel root) {
        fxThread();
        ensureOpen();
        unbind();
        this.root = root;
        if (tree != null) {
            tree.setRoot(root == null ? null : createTreeItem(root));
        } else if (treeTable != null) {
            treeTable.setRoot(root == null ? null : createTreeItem(root));
        } else {
            flatModel = root == null ? null : root.children();
            flatListener = flatModel == null ? null : () -> runOnFx(this::refreshFlat);
            if (flatModel != null) {
                flatModel.addChangeListener(flatListener);
            }
            refreshFlat();
        }
        updateSelection();
    }

    @Override
    public ExplorerContext selection() {
        fxThread();
        return selection;
    }

    @Override
    public void setContextMenuBuilder(NodeContextMenuBuilder builder) {
        fxThread();
        ensureOpen();
        this.contextMenuBuilder = builder;
        if (builder == null) {
            control.setContextMenu(null);
            contextMenu.getItems().clear();
        } else {
            contextMenu.setOnShowing(event -> populateContextMenu());
            control.setContextMenu(contextMenu);
        }
    }

    @Override
    public void dispose() {
        fxThread();
        if (disposed) {
            return;
        }
        disposed = true;
        unbind();
        if (contextMenuBuilder != null) {
            control.setContextMenu(null);
            contextMenuBuilder = null;
        }
        contextMenu.getItems().clear();
        contextMenu.setOnShowing(null);
        selection = ExplorerContext.empty();
    }

    /** Package-visible context menu for tests. */
    ContextMenu contextMenu() {
        return contextMenu;
    }

    /** Package-visible menu population for tests. */
    void populateContextMenu() {
        contextMenu.getItems().clear();
        if (contextMenuBuilder == null) {
            return;
        }
        List<MenuItem> items;
        try {
            items = contextMenuBuilder.itemsFor(selection);
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Node context-menu builder failed", ex);
            return;
        }
        if (items == null) {
            return;
        }
        for (MenuItem item : items) {
            if (item != null) {
                contextMenu.getItems().add(item);
            }
        }
    }

    private void refreshFlat() {
        if (disposed) {
            return;
        }
        Set<String> selected = selectedIds();
        List<NodeModel> items = flatModel == null ? List.of() : flatModel.children();
        if (list != null) {
            list.getItems().setAll(items);
        } else if (table != null) {
            table.getItems().setAll(items);
        }
        restoreSelection(selected);
        updateSelection();
    }

    private TreeItem<NodeModel> createTreeItem(NodeModel node) {
        TreeItem<NodeModel> item = new TreeItem<>(node);
        ChildrenModel model = node.children();
        TreeListener entry = new TreeListener(model, () ->
                runOnFx(() -> treeChildrenChanged(item, node)));
        model.addChangeListener(entry.listener);
        treeListeners.put(item, entry);
        item.expandedProperty().addListener((observable, wasExpanded, expanded) -> {
            if (expanded) {
                ensureTreeChildren(item, node);
            }
        });
        if (!model.children().isEmpty()) {
            item.getChildren().add(new TreeItem<>(null));
        }
        return item;
    }

    private void ensureTreeChildren(TreeItem<NodeModel> item, NodeModel node) {
        if (loadedItems.contains(item)) {
            return;
        }
        item.getChildren().clear();
        for (NodeModel child : node.children().children()) {
            item.getChildren().add(createTreeItem(child));
        }
        loadedItems.add(item);
    }

    private void treeChildrenChanged(TreeItem<NodeModel> item, NodeModel node) {
        if (!treeListeners.containsKey(item)) {
            return;
        }
        List<NodeModel> children = node.children().children();
        if (!loadedItems.contains(item)) {
            item.getChildren().clear();
            if (!children.isEmpty()) {
                item.getChildren().add(new TreeItem<>(null));
            }
            return;
        }
        Set<String> expanded = expandedIds(item);
        Set<String> selected = selectedIds();
        removeChildListeners(item);
        item.getChildren().clear();
        for (NodeModel child : children) {
            item.getChildren().add(createTreeItem(child));
        }
        restoreExpanded(item, expanded);
        restoreSelection(selected);
        updateSelection();
    }

    private Set<String> expandedIds(TreeItem<NodeModel> item) {
        Set<String> ids = new LinkedHashSet<>();
        collectExpanded(item, ids);
        return ids;
    }

    private static void collectExpanded(TreeItem<NodeModel> item, Set<String> ids) {
        for (TreeItem<NodeModel> child : item.getChildren()) {
            NodeModel node = child.getValue();
            if (node != null && child.isExpanded()) {
                ids.add(node.id());
            }
            collectExpanded(child, ids);
        }
    }

    private static void restoreExpanded(TreeItem<NodeModel> item, Set<String> ids) {
        for (TreeItem<NodeModel> child : item.getChildren()) {
            NodeModel node = child.getValue();
            if (node != null && ids.contains(node.id()) && !child.isExpanded()) {
                child.setExpanded(true);
            }
            restoreExpanded(child, ids);
        }
    }

    private void removeChildListeners(TreeItem<NodeModel> item) {
        for (TreeItem<NodeModel> child : item.getChildren()) {
            removeListenersRecursively(child);
        }
    }

    private void removeListenersRecursively(TreeItem<NodeModel> item) {
        loadedItems.remove(item);
        TreeListener entry = treeListeners.remove(item);
        if (entry != null) {
            entry.model.removeChangeListener(entry.listener);
        }
        for (TreeItem<NodeModel> child : item.getChildren()) {
            removeListenersRecursively(child);
        }
    }

    private void unbind() {
        if (flatModel != null && flatListener != null) {
            flatModel.removeChangeListener(flatListener);
        }
        flatModel = null;
        flatListener = null;
        for (TreeListener entry : new ArrayList<>(treeListeners.values())) {
            entry.model.removeChangeListener(entry.listener);
        }
        treeListeners.clear();
        loadedItems.clear();
        root = null;
    }

    private Set<String> selectedIds() {
        List<NodeModel> selected = selectedNodes();
        Set<String> ids = new LinkedHashSet<>();
        for (NodeModel node : selected) {
            ids.add(node.id());
        }
        return ids;
    }

    private void restoreSelection(Set<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        if (tree != null) {
            tree.getSelectionModel().clearSelection();
            selectTreeNodes(tree.getRoot(), ids, tree.getSelectionModel()::select);
        } else if (treeTable != null) {
            treeTable.getSelectionModel().clearSelection();
            selectTreeNodes(treeTable.getRoot(), ids, treeTable.getSelectionModel()::select);
        } else if (list != null) {
            list.getSelectionModel().clearSelection();
            for (NodeModel item : list.getItems()) {
                if (ids.contains(item.id())) {
                    list.getSelectionModel().select(item);
                }
            }
        } else if (table != null) {
            table.getSelectionModel().clearSelection();
            for (NodeModel item : table.getItems()) {
                if (ids.contains(item.id())) {
                    table.getSelectionModel().select(item);
                }
            }
        }
    }

    private static void selectTreeNodes(TreeItem<NodeModel> item, Set<String> ids,
            java.util.function.Consumer<TreeItem<NodeModel>> select) {
        if (item == null) {
            return;
        }
        NodeModel node = item.getValue();
        if (node != null && ids.contains(node.id())) {
            select.accept(item);
        }
        for (TreeItem<NodeModel> child : item.getChildren()) {
            selectTreeNodes(child, ids, select);
        }
    }

    private List<NodeModel> selectedNodes() {
        if (tree != null) {
            return selectedTreeNodes(tree.getSelectionModel().getSelectedItems());
        }
        if (treeTable != null) {
            return selectedTreeNodes(treeTable.getSelectionModel().getSelectedItems());
        }
        if (list != null) {
            return new ArrayList<>(list.getSelectionModel().getSelectedItems());
        }
        return new ArrayList<>(table.getSelectionModel().getSelectedItems());
    }

    private static List<NodeModel> selectedTreeNodes(
            List<TreeItem<NodeModel>> selected) {
        List<NodeModel> nodes = new ArrayList<>();
        for (TreeItem<NodeModel> item : selected) {
            if (item != null && item.getValue() != null) {
                nodes.add(item.getValue());
            }
        }
        return nodes;
    }

    private void updateSelection() {
        if (disposed) {
            return;
        }
        List<NodeModel> selected = selectedNodes();
        NodeModel focus = control.isFocused() ? focusedNode() : null;
        if (focus == null && control.isFocused() && !selected.isEmpty()) {
            focus = selected.get(0);
        }
        List<Lookup> lookups = new ArrayList<>();
        Set<NodeModel> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (NodeModel node : selected) {
            if (node != null && seen.add(node)) {
                Lookup lookup = node.getLookup();
                if (lookup != null && !lookups.contains(lookup)) {
                    lookups.add(lookup);
                }
            }
        }
        if (focus != null && seen.add(focus)) {
            Lookup lookup = focus.getLookup();
            if (lookup != null && !lookups.contains(lookup)) {
                lookups.add(lookup);
            }
        }
        Lookup merged = lookups.isEmpty() ? Lookup.EMPTY
                : lookups.size() == 1 ? lookups.get(0)
                : new ProxyLookup(lookups.toArray(Lookup[]::new));
        selection = new ExplorerContext(selected, merged, focus);
    }

    private NodeModel focusedNode() {
        if (tree != null) {
            TreeItem<NodeModel> item = tree.getFocusModel().getFocusedItem();
            return item == null ? null : item.getValue();
        }
        if (treeTable != null) {
            TreeItem<NodeModel> item = treeTable.getFocusModel().getFocusedItem();
            return item == null ? null : item.getValue();
        }
        if (list != null) {
            return list.getFocusModel().getFocusedItem();
        }
        return table == null ? null : table.getFocusModel().getFocusedItem();
    }

    private static void updateCell(Labeled cell, NodeModel item, boolean empty) {
        if (empty || item == null) {
            cell.setText(null);
            cell.setGraphic(null);
            cell.setAccessibleText(null);
            return;
        }
        cell.setText(item.displayName());
        cell.setGraphic(graphicFor(item));
        cell.setAccessibleText(item.displayName());
    }

    /** Package-visible icon/name graphic helper. */
    static Node graphicFor(NodeModel node) {
        return graphicFor(node, Lookup.getDefault());
    }

    static Node graphicFor(NodeModel node, Lookup moduleLookup) {
        if (node == null || node.icon() == null) {
            return null;
        }
        ResourceRef icon = node.icon();
        URL light = ModuleResources.resolve(icon, moduleLookup);
        if (light == null) {
            logMissing(ModuleResources.describe(icon));
            return null;
        }
        Image lightImage = image(light.toExternalForm());
        if (lightImage == null) {
            return null;
        }
        String darkPath = ThemedImageView.darkName(icon.path());
        ResourceRef darkRef = ResourceRef.of(icon.module(), darkPath);
        URL dark = ModuleResources.resolve(darkRef, moduleLookup);
        Image darkImage = dark == null ? null : image(dark.toExternalForm());
        if (dark != null && darkImage == null) {
            logMissing(ModuleResources.describe(darkRef));
        }
        ThemedImageView view = new ThemedImageView(lightImage, darkImage);
        view.setFitWidth(ICON_SIZE);
        view.setFitHeight(ICON_SIZE);
        view.setPreserveRatio(true);
        return view;
    }

    private static Image image(String url) {
        synchronized (MISSING) {
            if (MISSING.containsKey(url)) {
                return null;
            }
        }
        Image cached = IMAGES.get(url);
        if (cached != null) {
            return cached;
        }
        try {
            Image loaded = new Image(url);
            if (loaded.isError()) {
                MISSING.put(url, loaded);
                return null;
            }
            IMAGES.put(url, loaded);
            return loaded;
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Cannot load node icon " + url, ex);
            return null;
        }
    }

    private static void logMissing(String path) {
        if (LOG.isLoggable(Level.FINE)) {
            LOG.fine("Node icon resource not found: " + path);
        }
    }

    private static void runOnFx(Runnable task) {
        if (Platform.isFxApplicationThread()) {
            task.run();
        } else {
            Platform.runLater(task);
        }
    }

    private void ensureOpen() {
        if (disposed) {
            throw new IllegalStateException("NodeView is disposed");
        }
    }

    private static void fxThread() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("NodeView requires the JavaFX Application Thread");
        }
    }

    private static String message(String key) {
        return NbBundle.getMessage(DefaultNodeView.class, key);
    }

    private record TreeListener(ChildrenModel model, Runnable listener) {
    }

    private static final class NodeTreeCell extends TreeCell<NodeModel> {
        @Override
        protected void updateItem(NodeModel item, boolean empty) {
            super.updateItem(item, empty);
            updateCell(this, item, empty);
        }
    }

    private static final class NodeTreeTableCell extends TreeTableCell<NodeModel, NodeModel> {
        @Override
        protected void updateItem(NodeModel item, boolean empty) {
            super.updateItem(item, empty);
            updateCell(this, item, empty);
        }
    }

    private static final class NodeListCell extends ListCell<NodeModel> {
        @Override
        protected void updateItem(NodeModel item, boolean empty) {
            super.updateItem(item, empty);
            updateCell(this, item, empty);
        }
    }

    private static final class NodeTableCell extends TableCell<NodeModel, NodeModel> {
        @Override
        protected void updateItem(NodeModel item, boolean empty) {
            super.updateItem(item, empty);
            updateCell(this, item, empty);
        }
    }
}
