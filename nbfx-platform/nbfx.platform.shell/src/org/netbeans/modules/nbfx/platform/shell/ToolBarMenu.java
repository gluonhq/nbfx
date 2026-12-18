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
import javafx.beans.property.Property;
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

    private static final Object BOUND = new Object();

    private ToolBarMenu() {
    }

    static List<MenuItem> items(ToolBarContainer toolBars) {
        List<MenuItem> items = new ArrayList<>();
        for (ToolBar bar : toolBars.getToolBars()) {
            items.add(check(name(bar), bar.visibleProperty()));
        }
        items.add(new SeparatorMenuItem());
        if (toolBars.items() != null) {
            items.add(check(message("Menu.view.smallToolbarIcons"), toolBars.smallIconsProperty()));
            items.add(new SeparatorMenuItem());
        }
        // Where the bars are and which are shown: what is on them is reset in the dialog.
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

    private static CheckMenuItem check(String text, Property<Boolean> of) {
        CheckMenuItem item = new CheckMenuItem(text);
        item.selectedProperty().bindBidirectional(of);
        item.getProperties().put(BOUND, of);
        return item;
    }

    /**
     * Lets go of what {@code items}, made by {@link #items}, tell of: for a menu that is hidden or
     * filled again, which the bars would go on telling otherwise.
     */
    @SuppressWarnings("unchecked")
    static void release(List<? extends MenuItem> items) {
        for (MenuItem item : items) {
            if (item instanceof CheckMenuItem check && item.getProperties().remove(BOUND) instanceof Property<?> of) {
                check.selectedProperty().unbindBidirectional((Property<Boolean>) of);
            }
        }
    }

    private static String name(ToolBar bar) {
        String text = bar.getAccessibleText();
        return text == null || text.isBlank() ? bar.getId() : text;
    }

    private static String message(String key) {
        return NbBundle.getMessage(ToolBarMenu.class, key);
    }
}
