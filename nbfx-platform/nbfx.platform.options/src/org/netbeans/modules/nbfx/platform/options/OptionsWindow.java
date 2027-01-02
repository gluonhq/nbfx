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

import java.util.List;
import java.util.Optional;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.Node;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.StackPane;
import org.openide.util.NbBundle;

/**
 * The Options dialog: a category list on the left and the selected panel on the right, with
 * OK / Apply / Cancel, the way the NetBeans Options dialog works.
 *
 * @since 1.0
 */
final class OptionsWindow {

    private OptionsWindow() {
    }

    /** Shows the Options dialog. Must run on the JavaFX Application Thread. */
    static void show() {
        show(null);
    }

    /**
     * Shows the Options dialog, selecting {@code id} when it is registered.
     * Must run on the JavaFX Application Thread.
     */
    static void show(String id) {
        List<OptionsPanelEntry> panels = OptionsRegistry.discover();
        if (panels.isEmpty()) {
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(message("Options.title"));
        dialog.setResizable(true);
        DialogPane pane = dialog.getDialogPane();
        ButtonType apply = new ButtonType(message("Options.apply"), ButtonBar.ButtonData.APPLY);
        pane.getButtonTypes().addAll(ButtonType.OK, apply, ButtonType.CANCEL);
        pane.setPrefSize(860, 600);
        pane.getStyleClass().add("options-window");
        pane.getStylesheets().add(OptionsWindow.class.getResource("options.css").toExternalForm());

        ListView<OptionsPanelEntry> list = new ListView<>(FXCollections.observableArrayList(panels));
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(OptionsPanelEntry item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.displayName());
            }
        });
        StackPane content = new StackPane();
        list.getSelectionModel().selectedItemProperty().addListener((observable, old, now) -> {
            if (now != null) {
                content.getChildren().setAll(component(now, subPanelOf(now, id)));
            }
        });
        select(list, panels, id);

        SplitPane split = new SplitPane(list, content);
        split.setDividerPositions(0.3);
        pane.setContent(split);

        Button applyButton = (Button) pane.lookupButton(apply);
        applyButton.addEventFilter(ActionEvent.ACTION, event -> {
            applyAll(panels);
            event.consume();
        });

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.orElse(ButtonType.CANCEL) == ButtonType.CANCEL) {
            for (OptionsPanelEntry category : panels) {
                for (OptionsPanelEntry registration : category.withSubPanels()) {
                    registration.panel().cancel();
                }
            }
        } else {
            applyAll(panels);
        }
    }

    private static void select(ListView<OptionsPanelEntry> list, List<OptionsPanelEntry> panels,
            String id) {
        if (id != null) {
            // A sub-panel is told with its category: editor/codetemplates.
            String category = id.contains("/") ? id.substring(0, id.indexOf('/')) : id;
            for (OptionsPanelEntry entry : panels) {
                if (entry.id().equals(category)) {
                    list.getSelectionModel().select(entry);
                    return;
                }
            }
        }
        list.getSelectionModel().selectFirst();
    }

    private static void applyAll(List<OptionsPanelEntry> panels) {
        for (OptionsPanelEntry category : panels) {
            for (OptionsPanelEntry registration : category.withSubPanels()) {
                if (registration.panel().isValid()) {
                    registration.panel().apply();
                }
            }
        }
    }

    /** The sub-panel of {@code category} that {@code id} names, as {@code editor/codetemplates}; {@code null} for none. */
    static OptionsPanelEntry subPanelOf(OptionsPanelEntry category, String id) {
        if (id != null && id.startsWith(category.id() + "/")) {
            String name = id.substring(category.id().length() + 1);
            for (OptionsPanelEntry subPanel : category.subPanels()) {
                if (subPanel.id().equals(name)) {
                    return subPanel;
                }
            }
        }
        return null;
    }

    /**
     * What is shown of a category: its panel, or, when it has panels under it, a tab for its
     * own - General - and one for each of them, as the categories of NetBeans have theirs.
     * They are all loaded as the category is shown.
     *
     * @param selected the sub-panel whose tab is shown first; {@code null} for that of the category
     */
    static Node component(OptionsPanelEntry category, OptionsPanelEntry selected) {
        category.panel().load();
        if (category.subPanels().isEmpty()) {
            return category.panel().getComponent();
        }
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().add(new Tab(message("Options.general"), category.panel().getComponent()));
        for (OptionsPanelEntry subPanel : category.subPanels()) {
            subPanel.panel().load();
            Tab tab = new Tab(subPanel.displayName(), subPanel.panel().getComponent());
            tabs.getTabs().add(tab);
            if (subPanel == selected) {
                tabs.getSelectionModel().select(tab);
            }
        }
        return tabs;
    }

    private static String message(String key) {
        return NbBundle.getMessage(OptionsWindow.class, key);
    }
}
