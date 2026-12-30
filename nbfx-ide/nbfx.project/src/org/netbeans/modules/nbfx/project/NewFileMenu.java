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
package org.netbeans.modules.nbfx.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateIds;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.modules.nbfx.project.newfile.NewFileTemplates;
import org.netbeans.modules.nbfx.project.newfile.TemplateIcons;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.util.NbBundle;

/**
 * The New menu of a folder in a tree, as NetBeans has it: Folder, then the templates used last
 * that apply to the project, then the ones the project puts forward, each with its icon and
 * fifteen at most; then Other, which opens the chooser. An entry opens the page of its template
 * on the folder; nothing is created from the menu itself.
 * <p>
 * The entries are found as the menu is shown, not as it is created: the menu of a node is made
 * on each click, whether New is opened or not.
 */
final class NewFileMenu {

    /** The most templates the menu lists, the folder among them. */
    static final int LIMIT = 15;

    private NewFileMenu() {
    }

    /**
     * Creates the menu for {@code place}.
     *
     * @param entries finds the templates to list for the place
     * @param open    is given the template chosen, or {@code null} for Other
     */
    static Menu create(NewFilePlace place, java.util.function.Supplier<List<Template>> entries,
            Consumer<Template> open) {
        Menu menu = new Menu(message("NewFileMenu.new"));
        // A menu with no item has no arrow and does not open: this one stands until it is shown.
        menu.getItems().add(other(open));
        menu.setOnShowing(event -> {
            List<MenuItem> items = new ArrayList<>();
            for (Template template : entries.get()) {
                MenuItem item = new MenuItem(message("NewFileMenu.entry", template.displayName()));
                item.setGraphic(TemplateIcons.view(template));
                item.setOnAction(chosen -> open.accept(template));
                items.add(item);
            }
            if (!items.isEmpty()) {
                items.add(new SeparatorMenuItem());
            }
            items.add(other(open));
            menu.getItems().setAll(items);
        });
        return menu;
    }

    private static MenuItem other(Consumer<Template> open) {
        MenuItem other = new MenuItem(message("NewFileMenu.other"));
        other.setOnAction(event -> open.accept(null));
        return other;
    }

    /**
     * The templates to list: the folder, then of {@code recent} and then of {@code privileged},
     * ids of templates, those that are registered, that New File has a page for and that
     * {@code offered} says apply; none twice, and {@link #LIMIT} at most.
     */
    static List<Template> entries(TemplateRegistry registry, Collection<? extends NewFilePageProvider> providers,
            java.util.function.Predicate<Template> offered, List<String> recent, List<String> privileged) {
        List<String> ids = new ArrayList<>();
        ids.add(TemplateIds.FOLDER);
        ids.addAll(recent);
        ids.addAll(privileged);
        List<Template> entries = new ArrayList<>();
        for (String id : ids) {
            if (entries.size() == LIMIT) {
                break;
            }
            Template template = registry.find(id).orElse(null);
            if (template == null || entries.contains(template)) {
                continue;
            }
            // The folder is created anywhere; the others where the project has a use for them.
            if (id.equals(TemplateIds.FOLDER)
                    || NewFileTemplates.hasPage(template, providers) && offered.test(template)) {
                entries.add(template);
            }
        }
        return entries;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(NewFileMenu.class, key, arguments);
    }
}
