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
package org.netbeans.modules.nbfx.ide.workbench;

import org.netbeans.api.nbfx.shell.ShellChrome;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import junit.framework.Test;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.ActionRegistry;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.project.ProjectLifecycle;
import org.netbeans.junit.NbModuleSuite;
import org.netbeans.junit.NbTestCase;
import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;
import org.netbeans.modules.nbfx.platform.shell.DefaultShellChrome;
import org.netbeans.modules.nbfx.platform.shell.ShellApplication;
import org.netbeans.api.nbfx.status.StatusElementRegistry;
import org.openide.util.Lookup;

/**
 * The IDE's main window uses the generic shell chrome: the menu and tool bars come from the layer
 * and its contributions, not from a launcher-specific builder.
 */
public class AppChromeTest extends NbTestCase {

    public AppChromeTest(String name) {
        super(name);
    }

    public static Test suite() {
        return NbModuleSuite.createConfiguration(AppChromeTest.class)
                .clusters(".*")
                // every module but the GraalVM-only autoload, which cannot be enabled on a plain JDK
                .enableModules("(?!org\\.netbeans\\.libs\\.graalsdk\\.system).*")
                .gui(false)
                .suite();
    }

    public void testMainWindowUsesTheGenericChrome() throws Exception {
        startFx();
        JavaFXLaunchApp application = new JavaFXLaunchApp();
        ScenarioSupport.onFx(() -> {
            application.start(new Stage());
            return null;
        });
        ShellChrome installed = chrome(application);
        assertTrue("the IDE did not use the generic chrome", installed instanceof DefaultShellChrome);
        DefaultShellChrome chrome = (DefaultShellChrome) installed;
        assertNotNull(chrome.top());

        // The menus are refilled on the FX thread as views open (a refill clears a menu and adds its
        // items back), so they are only read there: read from this thread, a menu can be seen half filled.
        MenuBar menuBar = ScenarioSupport.onFx(() -> menuBar(chrome.top()));
        assertNotNull("the main window has no menu bar", menuBar);
        assertEquals(List.of("File", "Edit", "View", "Build", "Navigate", "Debug", "Team", "Tools", "Window"),
                ScenarioSupport.onFx(() -> menuIds(menuBar)));
        assertTrue("the recent-projects section is missing",
                ScenarioSupport.onFx(() -> hasMenu(menu(menuBar, "File"), "Open Recent Project")));
        assertTrue("the Configure Window section is missing",
                ScenarioSupport.onFx(() -> hasMenu(menu(menuBar, "Window"), "Configure Window")));
        Menu fileMenu = ScenarioSupport.onFx(() -> menu(menuBar, "File"));
        assertTrue("New Project is missing from File", ScenarioSupport.onFx(() -> hasItem(fileMenu, "New Project")));
        assertTrue("New File is missing from File", ScenarioSupport.onFx(() -> hasItem(fileMenu, "New File")));
        assertTrue("Open Project is missing from File", ScenarioSupport.onFx(() -> hasItem(fileMenu, "Open Project")));
        assertTrue("Close Project is missing from File", ScenarioSupport.onFx(() -> hasItem(fileMenu, "Close Project")));
        assertTrue("Close All Projects is missing from File", ScenarioSupport.onFx(() -> hasItem(fileMenu, "Close All Projects")));
        Menu windowMenu = ScenarioSupport.onFx(() -> menu(menuBar, "Window"));
        assertTrue("Next Project is missing from Window", ScenarioSupport.onFx(() -> hasItem(windowMenu, "Next Project")));
        assertTrue("Previous Project is missing from Window", ScenarioSupport.onFx(() -> hasItem(windowMenu, "Previous Project")));

        List<String> toolBarIds = ScenarioSupport.onFx(() ->
                chrome.toolBars().getToolBars().stream().map(toolBar -> toolBar.getId()).toList());
        assertFalse("the main window has no tool bars", toolBarIds.isEmpty());
        assertEquals(List.of("file", "clipboard", "edit", "build", "debug", "git"), toolBarIds);
        assertNotNull("the main window has no status bar", chrome.bottom());
        List<String> statusIds = StatusElementRegistry.discover().stream()
                .map(spec -> spec.id()).toList();
        assertTrue("the project status element is missing: " + statusIds, statusIds.contains("project"));
        assertTrue("the caret status element is missing: " + statusIds, statusIds.contains("caret"));
        assertTrue("the line-separator status element is missing: " + statusIds,
                statusIds.contains("line-separator"));

        ActionRegistry registry = Lookup.getDefault().lookup(ActionRegistry.class);
        assertNotNull("no action registry", registry);
        assertTrue("New Project is not registered",
                registry.find(IdeActionIds.NEW_PROJECT).isPresent());
        assertTrue("New File is not registered",
                registry.find(IdeActionIds.NEW_FILE).isPresent());
        assertTrue("Open Project is not registered",
                registry.find(IdeActionIds.OPEN_PROJECT).isPresent());
        assertTrue("Close Project is not registered",
                registry.find(IdeActionIds.CLOSE_PROJECT).isPresent());
        assertTrue("Close All Projects is not registered",
                registry.find(IdeActionIds.CLOSE_ALL_PROJECTS).isPresent());
        assertTrue("Next Project is not registered",
                registry.find(IdeActionIds.NEXT_PROJECT).isPresent());
        assertTrue("Previous Project is not registered",
                registry.find(IdeActionIds.PREVIOUS_PROJECT).isPresent());
        assertNotNull("the project lifecycle service is missing",
                Lookup.getDefault().lookup(ProjectLifecycle.class));

        // The Options service is declared in api.options and implemented in platform.options. It is
        // resolved here through the module class loaders: a flat test class path hides an
        // implementation module that lacks the run dependency on the API module.
        assertTrue("Options is not registered",
                registry.find(ActionIds.SELECT_OPTIONS).isPresent());
        ClassLoader system = Lookup.getDefault().lookup(ClassLoader.class);
        Class<?> optionsDisplayer = system.loadClass("org.netbeans.api.nbfx.options.OptionsDisplayer");
        assertNotNull("the Options service cannot be loaded",
                Lookup.getDefault().lookup(optionsDisplayer));
    }

    public void testRegisteredCommandsHaveNoDuplicateAccelerators() throws Exception {
        startFx();
        ActionRegistry registry = Lookup.getDefault().lookup(ActionRegistry.class);
        assertNotNull("no action registry", registry);
        Map<String, String> conflicts = ScenarioSupport.onFx(() -> {
            Map<String, String> owners = new LinkedHashMap<>();
            Map<String, String> found = new LinkedHashMap<>();
            for (Command command : registry.getCommands()) {
                KeyCombination accelerator = command.getAccelerator();
                if (accelerator == null) {
                    continue;
                }
                // Navigator file commands and console commands intentionally share keys with the
                // active editor context (and are disabled outside it); everything else must be unique.
                if (command.getId().startsWith("file.") || command.getId().startsWith("output")) {
                    continue;
                }
                String key = accelerator.toString();
                String owner = command.getId();
                String previous = owners.putIfAbsent(key, owner);
                if (previous != null && !previous.equals(owner)) {
                    found.put(owner, key + " already used by " + previous);
                }
            }
            return found;
        });
        assertTrue("registered commands share accelerators: " + conflicts, conflicts.isEmpty());
    }

    private static ShellChrome chrome(JavaFXLaunchApp application) throws Exception {
        Method getter = ShellApplication.class.getDeclaredMethod("getChrome");
        getter.setAccessible(true);
        return (ShellChrome) getter.invoke(application);
    }

    private static void startFx() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException alreadyRunning) {
            latch.countDown();
        }
        assertTrue("the JavaFX toolkit did not start", latch.await(30, TimeUnit.SECONDS));
    }

    private static MenuBar menuBar(Node top) {
        if (top instanceof MenuBar menuBar) {
            return menuBar;
        }
        if (top instanceof VBox box) {
            for (Node child : box.getChildren()) {
                MenuBar found = menuBar(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static List<String> menuIds(MenuBar menuBar) {
        List<String> ids = new ArrayList<>();
        for (Menu menu : menuBar.getMenus()) {
            if (!menu.getItems().isEmpty()) {
                ids.add(menu.getId());
            }
        }
        return ids;
    }

    private static Menu menu(MenuBar menuBar, String id) {
        for (Menu menu : menuBar.getMenus()) {
            if (id.equals(menu.getId())) {
                return menu;
            }
        }
        return null;
    }

    private static boolean hasItem(Menu parent, String text) {
        if (parent == null) {
            return false;
        }
        for (MenuItem item : parent.getItems()) {
            if (text.equals(item.getText())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMenu(Menu parent, String text) {
        if (parent == null) {
            return false;
        }
        for (MenuItem item : parent.getItems()) {
            if (item instanceof Menu menu && text.equals(menu.getText())) {
                return true;
            }
        }
        return false;
    }
}
