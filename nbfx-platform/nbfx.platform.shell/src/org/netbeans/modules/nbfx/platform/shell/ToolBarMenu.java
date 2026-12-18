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
import java.util.List;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToolBar;
import org.openide.util.NbBundle;

/**
 * The entries of View, Toolbars, which are those of the context menu of the tool bars too: which
 * of the bars are shown, the size of their icons, and what is on them.
 *
 * @since 1.0
 */
final class ToolBarMenu {

    private ToolBarMenu() {
    }

    static List<MenuItem> items(ToolBarContainer toolBars) {
        List<MenuItem> items = new ArrayList<>();
        for (ToolBar bar : toolBars.getToolBars()) {
            CheckMenuItem item = new CheckMenuItem(name(bar));
            item.selectedProperty().bindBidirectional(bar.visibleProperty());
            items.add(item);
        }
        items.add(new SeparatorMenuItem());
        if (toolBars.items() != null) {
            CheckMenuItem small = new CheckMenuItem(message("Menu.view.smallToolbarIcons"));
            small.selectedProperty().bindBidirectional(toolBars.smallIconsProperty());
            items.add(small);
            items.add(new SeparatorMenuItem());
        }
        MenuItem reset = new MenuItem(message("Menu.view.resetToolbars"));
        reset.setOnAction(event -> toolBars.resetArrangement());
        items.add(reset);
        if (toolBars.isCustomizable()) {
            MenuItem customize = new MenuItem(message("Menu.view.customizeToolbars"));
            customize.setOnAction(event -> toolBars.customize());
            items.add(customize);
        }
        return items;
    }

    private static String name(ToolBar bar) {
        String text = bar.getAccessibleText();
        return text == null || text.isBlank() ? bar.getId() : text;
    }

    private static String message(String key) {
        return NbBundle.getMessage(ToolBarMenu.class, key);
    }
}
