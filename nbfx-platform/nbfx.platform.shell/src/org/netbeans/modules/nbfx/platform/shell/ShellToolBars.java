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

import javafx.beans.property.BooleanProperty;
import javafx.scene.image.ImageView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Orientation;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Separator;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellIconProvider;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import org.netbeans.api.nbfx.actions.ActionLayerReader;
import org.netbeans.api.nbfx.actions.ActionRef;
import org.netbeans.api.nbfx.actions.Command;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Builds tool bars from the {@code NbFx/Toolbars} layer. There are no hardcoded fallback bars.
 *
 * @since 1.0
 */
public final class ShellToolBars {

    private static final Logger LOG = Logger.getLogger(ShellToolBars.class.getName());

    private final ShellContext context;
    private final ShellChromeProfile profile;
    private final ToolBarContainer container;
    /** What is registered for each bar, also what the profile leaves out. */
    private final Map<ToolBar, ToolBarItems.Bar> registered = new LinkedHashMap<>();
    private final Map<ToolBar, Node> handles = new HashMap<>();
    /** One of each: the bars are filled again when they are customized. */
    private final Map<String, Command> commands = new HashMap<>();
    /** Those told of as having no icon: once each. */
    private final Set<String> withoutIcon = new HashSet<>();
    private final ToolBarItems items;
    /** Whether the items are those of another window, which these bars follow. */
    private final boolean follows;
    private final Consumer<String> itemsListener = this::itemsChanged;
    /** Whether the icons are small: of the main window, also for the bars that follow it. */
    private final BooleanProperty smallIcons;
    private final ChangeListener<Boolean> sizeListener = (value, was, now) -> fillAll();
    private final Runnable barsListener = this::ownBarsChanged;
    /** The bars of the main window, or {@code null} for those of this one. */
    private final ToolBarContainer main;

    public ShellToolBars(ShellContext context) {
        this(context, null);
    }

    /**
     * Bars that have what the user put on those of {@code main}, in as far as they are the same:
     * without what the profile of this window leaves out of what is registered. To be
     * {@link #dispose() disposed}.
     *
     * @param main the bars of the main window, or {@code null} for bars of their own
     */
    public ShellToolBars(ShellContext context, ToolBarContainer main) {
        this.context = context;
        this.profile = context.profile();
        this.main = main;
        this.container = build();
        this.follows = main != null && main.items() != null;
        this.items = follows ? main.items() : new ToolBarItems(registered.values().stream()
                .filter(bar -> profile.customizableToolBar(bar.id()))
                .map(bar -> new ToolBarItems.Bar(bar.id(), bar.name(), bar.registered().stream()
                        .filter(item -> ToolBarItems.isSeparator(item)
                                || profile.includeToolBarItem(bar.id(), item)).toList()))
                .toList(),
                (bar, id) -> profile.includeToolBarItem(bar, id) && command(id) != null);
        this.smallIcons = follows ? main.smallIconsProperty() : container.smallIconsProperty();
        container.setItems(context, items);
        container.setMain(main);
        container.getToolBars().forEach(this::followVisible);
        ownBarsChanged();
        fillAll();
        items.addListener(itemsListener);
        items.addBarsListener(barsListener);
        smallIcons.addListener(sizeListener);
        // A bar with nothing on it is there to be given something while they are customized.
        container.customizingProperty().addListener((value, was, now) -> registered.keySet().stream()
                .filter(bar -> items.has(bar.getId()) && items.items(bar.getId()).isEmpty()).forEach(this::fill));
    }

    /** Stops following the bars of the main window. */
    public void dispose() {
        items.removeListener(itemsListener);
        items.removeBarsListener(barsListener);
        container.getToolBars().forEach(bar -> bar.visibleProperty().unbind());
        smallIcons.removeListener(sizeListener);
    }

    /** A bar of another window is shown while that of the main one is. */
    private void followVisible(ToolBar bar) {
        if (main != null) {
            main.getToolBars().stream().filter(other -> bar.getId().equals(other.getId())).findFirst()
                    .ifPresent(other -> bar.visibleProperty().bind(other.visibleProperty()));
        }
    }

    /** Has the bars of the user's own that there are, with their names: in every window, as what the user put on a bar. */
    private void ownBarsChanged() {
        Map<String, String> own = new LinkedHashMap<>(items.own());
        boolean changed = false;
        for (ToolBar bar : container.getToolBars()) {
            if (!ToolBarItems.isOwn(bar.getId())) {
                continue;
            }
            String name = own.remove(bar.getId());
            if (name == null) {
                bar.visibleProperty().unbind();
                registered.remove(bar);
                handles.remove(bar);
                container.remove(bar);
                changed = true;
            } else if (!name.equals(bar.getAccessibleText())) {
                bar.setAccessibleText(name);
                if (handles.get(bar) instanceof Label handle) {
                    handle.getTooltip().setText(name);
                }
                changed = true;
            }
        }
        for (Map.Entry<String, String> one : own.entrySet()) {
            ToolBar bar = createBar(one.getKey(), one.getValue(), List.of());
            container.add(bar);
            followVisible(bar);
            fill(bar);
            changed = true;
        }
        if (changed) {
            container.barsChanged();
        }
    }

    private void fillAll() {
        registered.keySet().forEach(this::fill);
    }

    private void itemsChanged(String id) {
        registered.forEach((bar, as) -> {
            if (as.id().equals(id)) {
                fill(bar);
            }
        });
    }

    /**
     * The command of {@code id}, or {@code null}; one that is not there yet is asked for again.
     * One with no icon is not for a tool bar, and as good as not there.
     */
    private Command command(String id) {
        return commands.computeIfAbsent(id, key -> {
            Command command = context.command(key);
            if (command != null && icon(context, command, ShellIconProvider.TOOLBAR_SIZE) == null) {
                if (withoutIcon.add(key)) {
                    LOG.log(Level.INFO, "The command {0} has no icon, and is on no tool bar", key);
                }
                return null;
            }
            return command;
        });
    }

    /**
     * The icon of {@code command} at {@code size}, or at its own size if that is smaller, or
     * {@code null}. One the command has for the menus only is not used if the shell has a larger.
     */
    static Node icon(ShellContext context, Command command, double size) {
        Node icon = context.icon(command, ShellIconProvider.TOOLBAR_SIZE);
        ShellIconProvider provider = context.lookup().lookup(ShellIconProvider.class);
        if (provider != null && icon instanceof ImageView own && own.getImage() != null
                && own.getImage().getWidth() < ShellIconProvider.TOOLBAR_SIZE) {
            Node larger = provider.icon(command.getId(), ShellIconProvider.TOOLBAR_SIZE);
            icon = larger == null ? icon : larger;
        }
        if (icon instanceof ImageView view && view.getImage() != null) {
            // Not a drawing of 16 pixels made larger.
            double fit = Math.min(size, view.getImage().getWidth());
            view.setFitWidth(fit);
            view.setFitHeight(fit);
            view.setPreserveRatio(true);
        } else if (icon != null) {
            // A drawing has no image to fit: it is made smaller as a whole.
            double drawn = Math.max(icon.getBoundsInLocal().getWidth(), icon.getBoundsInLocal().getHeight());
            if (drawn > size) {
                icon.setScaleX(size / drawn);
                icon.setScaleY(size / drawn);
                icon = new Group(icon);
            }
        }
        return icon;
    }

    /** Whether {@code bar} has the command {@code id}, which is among its items. */
    private boolean has(ToolBarItems.Bar bar, String id) {
        // What the user put on a bar of the main window is on this one too: what the profile of
        // this window leaves out is of what is registered.
        // Nothing is registered for a bar of the user's own: all on it is asked of the profile.
        return command(id) != null && (profile.includeToolBarItem(bar.id(), id)
                || follows && !ToolBarItems.isOwn(bar.id()) && !bar.registered().contains(id));
    }

    /** Puts on {@code bar} what it is to have. With nothing on it, it has no handle either, and takes no place. */
    private void fill(ToolBar bar) {
        ToolBarItems.Bar as = registered.get(bar);
        List<String> all = items.has(as.id()) ? items.items(as.id()) : as.registered();
        List<Node> nodes = new ArrayList<>();
        for (String item : ToolBarItems.parted(all.stream()
                .filter(item -> ToolBarItems.isSeparator(item) || has(as, item)).toList())) {
            nodes.add(ToolBarItems.isSeparator(item) ? new Separator(Orientation.VERTICAL) : button(command(item)));
        }
        if (nodes.isEmpty() && container.customizingProperty().get() && items.has(as.id())) {
            Region empty = new Region();
            empty.getStyleClass().add("toolbar-empty");
            nodes.add(empty);
        }
        if (!nodes.isEmpty() && handles.containsKey(bar)) {
            nodes.addFirst(handles.get(bar));
        }
        bar.getItems().setAll(nodes);
    }

    /** The built tool bar container. */
    public ToolBarContainer container() {
        return container;
    }

    private ToolBarContainer build() {
        List<ToolBar> bars = new ArrayList<>();
        FileObject root = FileUtil.getConfigFile("NbFx/Toolbars");
        if (root != null) {
            List<FileObject> folders = new ArrayList<>();
            for (FileObject child : root.getChildren()) {
                if (child.isFolder() && profile.includeToolBar(child.getName())) {
                    folders.add(child);
                }
            }
            folders.sort(Comparator
                    .comparingInt((FileObject folder) -> intAttribute(folder, "position", Integer.MAX_VALUE))
                    .thenComparing(FileObject::getName));
            for (FileObject folder : folders) {
                ToolBar bar = createBar(folder);
                if (bar != null) {
                    bars.add(bar);
                }
            }
        }
        return new ToolBarContainer(bars.toArray(ToolBar[]::new));
    }

    /** The bar of {@code folder}, with its handle and nothing else yet, or {@code null} when it has no commands. */
    private ToolBar createBar(FileObject folder) {
        List<String> all = new ArrayList<>();
        boolean any = false;
        for (ActionRef ref : ActionLayerReader.readForProfile(folder, profile.id())) {
            if (ref.separatorBefore()) {
                all.add(ToolBarItems.SEPARATOR);
            }
            all.add(ref.actionId());
            any |= profile.includeToolBarItem(folder.getName(), ref.actionId()) && command(ref.actionId()) != null;
        }
        if (!any) {
            return null;
        }
        return createBar(folder.getName(), stringAttribute(folder, "displayName", folder.getName()),
                ToolBarItems.parted(all));
    }

    private ToolBar createBar(String id, String displayName, List<String> all) {
        ToolBar bar = new ToolBar();
        bar.setId(id);
        bar.setAccessibleText(displayName);
        registered.put(bar, new ToolBarItems.Bar(id, displayName, all));
        if (profile.movableToolBars()) {
            Label handle = new Label("\u22ee");
            handle.getStyleClass().add("toolbar-drag-handle");
            handle.setFocusTraversable(false);
            handle.setTooltip(new Tooltip(displayName));
            handles.put(bar, handle);
            bar.getItems().add(handle);
        }
        return bar;
    }

    private ButtonBase button(Command command) {
        // A command that toggles is shown as pressed while it is on: the button reads that, and
        // pressed it runs the command and shows what the command says then.
        ObservableValue<Boolean> selected = command.selectedProperty();
        ButtonBase button;
        if (selected == null) {
            button = new Button();
        } else {
            ToggleButton toggle = new ToggleButton();
            toggle.setSelected(Boolean.TRUE.equals(selected.getValue()));
            ChangeListener<Boolean> follow = (value, was, now) -> toggle.setSelected(Boolean.TRUE.equals(now));
            // Held by the button, and weakly by the command, which may outlive the bar.
            toggle.getProperties().put(ChangeListener.class, follow);
            selected.addListener(new WeakChangeListener<>(follow));
            button = toggle;
        }
        button.getStyleClass().add("toolbar-button");
        button.setFocusTraversable(false);
        button.setGraphic(icon(context, command,
                smallIcons.get() ? ShellIconProvider.MENU_SIZE : ShellIconProvider.TOOLBAR_SIZE));
        button.disableProperty().bind(command.disabledProperty());
        button.setOnAction(event -> {
            command.run();
            if (button instanceof ToggleButton toggle) {
                toggle.setSelected(Boolean.TRUE.equals(selected.getValue()));
            }
        });
        // With the keys as they are when the mouse comes: the user may have set others since.
        Tooltip tooltip = new Tooltip();
        Runnable describe = () -> tooltip.setText(
                SourceElement.withKeys(command.getText(), SourceElement.keysOf(command)));
        describe.run();
        button.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> describe.run());
        button.setTooltip(tooltip);
        return button;
    }

    private static int intAttribute(FileObject file, String name, int fallback) {
        return file.getAttribute(name) instanceof Integer value ? value : fallback;
    }

    private static String stringAttribute(FileObject file, String name, String fallback) {
        return file.getAttribute(name) instanceof String value && !value.isBlank() ? value : fallback;
    }
}
