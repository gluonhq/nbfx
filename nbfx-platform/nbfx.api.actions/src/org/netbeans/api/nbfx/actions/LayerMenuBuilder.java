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
package org.netbeans.api.nbfx.actions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import javafx.scene.control.Menu;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.KeyCombination;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;

/**
 * Builds JavaFX menu items from the action references contributed to a menu surface, resolving each
 * reference against the {@link ActionRegistry}. This is the JavaFX counterpart of the NetBeans
 * action presenters: the menu contents are declared in the layer, not hard-coded in the UI.
 *
 * @since 1.0
 */
public final class LayerMenuBuilder {

    private static final Logger LOG = Logger.getLogger(LayerMenuBuilder.class.getName());

    private final ActionRegistry registry;

    /**
     * Creates a builder resolving references against {@code registry}.
     *
     * @param registry the action registry that supplies the referenced actions
     */
    public LayerMenuBuilder(ActionRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /**
     * Builds the menu items for {@code folder}, resolving each reference against the
     * {@link ActionRegistry} and turning non-empty nested folders into {@link Menu} submenus,
     * inserting separators where an entry asks for one. Nesting honors {@code displayName} and
     * {@code position} attributes on the folders. Must be called on the JavaFX Application Thread.
     *
     * @param folder the surface folder (for example {@code NbFx/Menus/File}); may be {@code null}
     * @return the menu items, in order
     */
    public List<MenuItem> build(FileObject folder) {
        List<Node> nodes = new ArrayList<>();
        for (ActionRef ref : ActionLayerReader.read(folder)) {
            registry.find(ref.actionId()).ifPresentOrElse(
                    command -> nodes.add(new Node(ref.position(),
                            ref.separatorBefore(), item(command))),
                    () -> LOG.warning("No command registered for action reference: " + ref.actionId()));
        }
        for (ActionLayerReader.Submenu submenu : ActionLayerReader.readSubmenus(folder)) {
            List<MenuItem> children = build(submenu.folder());
            if (!children.isEmpty()) {
                Menu menu = new Menu(submenu.displayName());
                menu.getItems().addAll(children);
                nodes.add(new Node(submenu.position(), submenu.separatorBefore(), menu));
            }
        }
        nodes.sort(Comparator.comparingInt(Node::position));
        List<MenuItem> items = new ArrayList<>();
        MenuItem previous = null;
        for (Node node : nodes) {
            if (node.separatorBefore() && previous != null && !(previous instanceof SeparatorMenuItem)) {
                items.add(new SeparatorMenuItem());
            }
            items.add(node.item());
            previous = node.item();
        }
        return items;
    }

    /**
     * Builds the menu items for the layer folder at {@code layerPath}.
     *
     * @param layerPath the layer path (for example {@code "NbFx/Menus/File"})
     * @return the menu items, in order
     */
    public List<MenuItem> build(String layerPath) {
        return build(layerPath == null ? null : org.openide.filesystems.FileUtil.getConfigFile(layerPath));
    }

    private MenuItem item(Command command) {
        ObservableValue<Boolean> selected = command.selectedProperty();
        MenuItem item = selected == null ? new MenuItem(command.getText()) : checkItem(command, selected);
        KeyCombination accelerator = accelerator(command);
        if (accelerator != null) {
            item.setAccelerator(accelerator);
        }
        item.disableProperty().bind(command.disabledProperty());
        if (selected == null) {
            item.setOnAction(_ -> command.run());
        }
        return item;
    }

    /**
     * A check item for a command that toggles: checked while the command says it is on. Chosen,
     * it runs the command, and shows what the command says then, not what the click made of it.
     */
    private static MenuItem checkItem(Command command, ObservableValue<Boolean> selected) {
        CheckMenuItem item = new CheckMenuItem(command.getText());
        item.setSelected(Boolean.TRUE.equals(selected.getValue()));
        // Held by the item, and weakly by the command: an item that is let go of is not kept
        // by a command that outlives it.
        ChangeListener<Boolean> follow = (value, was, now) -> item.setSelected(Boolean.TRUE.equals(now));
        item.getProperties().put(ChangeListener.class, follow);
        selected.addListener(new WeakChangeListener<>(follow));
        item.setOnAction(event -> {
            command.run();
            item.setSelected(Boolean.TRUE.equals(selected.getValue()));
        });
        return item;
    }

    /** The command's accelerator, overridden by the user {@link KeyMap} when one is registered. */
    private static KeyCombination accelerator(Command command) {
        KeyMap keyMap = Lookup.getDefault().lookup(KeyMap.class);
        return keyMap == null ? command.getAccelerator()
                : keyMap.accelerator(command.getId(), command.getAccelerator());
    }

    /** A built menu item at its folder position; separators are resolved once ordered. */
    private record Node(int position, boolean separatorBefore, MenuItem item) {
        Node {
            Objects.requireNonNull(item, "item");
        }
    }
}
