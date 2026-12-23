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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.CommandsProvider;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Close Document and Close Other Documents have window-scoped variants, so a detached window's
 * Cmd+W acts on that window's document rather than the globally focused one.
 */
public class ShellCommandsProviderTest {

    @Test
    public void closeDocumentAndCloseOthersResolveFromTheContext() {
        ShellCommandsProvider provider = new ShellCommandsProvider();
        Command closeCanonical = provider.createCommands().stream()
                .filter(command -> ActionIds.CLOSE_DOCUMENT.equals(command.getId()))
                .findFirst().orElseThrow();
        EditorDocument document = (EditorDocument) java.lang.reflect.Proxy.newProxyInstance(
                EditorDocument.class.getClassLoader(), new Class<?>[] {EditorDocument.class},
                (proxy, method, arguments) -> defaultPrimitive(method.getReturnType()));
        Command close = closeCanonical.forContext(org.openide.util.lookup.Lookups.fixed(document));
        assertEquals(ActionIds.CLOSE_DOCUMENT, close.getId());
        assertFalse(close.isDisabled());
        assertTrue("a context without a document disables close",
                closeCanonical.forContext(Lookup.EMPTY).isDisabled());

        Command closeOthers = provider.createCommands().stream()
                .filter(command -> ActionIds.CLOSE_OTHER_DOCUMENTS.equals(command.getId()))
                .findFirst().orElseThrow();
        assertEquals(ActionIds.CLOSE_OTHER_DOCUMENTS,
                closeOthers.forContext(org.openide.util.lookup.Lookups.fixed(document)).getId());
        close.dispose();
        closeOthers.dispose();
    }

    private static Object defaultPrimitive(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        return 0;
    }

    @Test
    public void maximizeAndMinimizePaneCommandsHaveShortcuts() {
        ShellCommandsProvider provider = new ShellCommandsProvider();

        Command maximize = provider.createCommands().stream()
                .filter(command -> ActionIds.MAXIMIZE_PANE.equals(command.getId()))
                .findFirst().orElseThrow();
        Command minimize = provider.createCommands().stream()
                .filter(command -> ActionIds.MINIMIZE_PANE.equals(command.getId()))
                .findFirst().orElseThrow();

        assertNotNull(maximize.getAccelerator());
        assertNotNull(minimize.getAccelerator());
        assertTrue("no focused pane yet", maximize.isDisabled());
        assertTrue("no focused pane yet", minimize.isDisabled());
    }

    @Test
    public void closeWindowIsEnabledOnlyForDetachedActiveWindow() {
        ActiveWindowContextService windows = new ActiveWindowContextService();
        MockLookup.setInstances(windows);
        try {
            ShellCommandsProvider provider = new ShellCommandsProvider();
            Command close = provider.createCommands().stream()
                    .filter(command -> ActionIds.CLOSE_WINDOW.equals(command.getId()))
                    .findFirst().orElseThrow();
            Command hide = provider.createCommands().stream()
                    .filter(command -> ActionIds.HIDE_WINDOW.equals(command.getId()))
                    .findFirst().orElseThrow();
            assertTrue("MAIN cannot be closed as a window", close.isDisabled());
            assertTrue("MAIN cannot be hidden as a window", hide.isDisabled());
            assertEquals(new KeyCodeCombination(KeyCode.F4, KeyCombination.SHORTCUT_DOWN,
                    KeyCombination.SHIFT_DOWN), close.getAccelerator());
            assertNull("Hide Window must not steal Replace in Projects",
                    hide.getAccelerator());

            windows.setActiveWindow(WindowId.of("product:window.floating"));
            assertFalse(close.isDisabled());
            assertFalse(hide.isDisabled());

            windows.setActiveWindow(SessionWindowState.MAIN_ID);
            assertTrue(close.isDisabled());
            assertTrue(hide.isDisabled());
        } finally {
            MockLookup.setInstances();
        }
    }

    @Test
    public void windowCyclingWrapsAndNeedsTwoWindows() {
        WindowId main = SessionWindowState.MAIN_ID;
        WindowId floating = WindowId.of("product:window.cycle");
        List<WindowId> windows = List.of(main, floating);

        assertEquals(floating, ShellCommandsProvider.cycle(windows, main, 1));
        assertEquals(main, ShellCommandsProvider.cycle(windows, floating, 1));
        assertEquals(floating, ShellCommandsProvider.cycle(windows, main, -1));
        assertNull(ShellCommandsProvider.cycle(List.of(main), main, 1));
        assertEquals(floating, ShellCommandsProvider.cycle(windows, WindowId.of("product:gone"), 1));
    }

    @Test
    public void openWindowListStartsAtMainAndIsReadOnly() {
        ActiveWindowContextService windows = new ActiveWindowContextService();

        assertEquals(List.of(SessionWindowState.MAIN_ID), windows.openWindows());
        assertThrows(UnsupportedOperationException.class,
                () -> windows.openWindows().add(WindowId.of("product:window.extra")));
    }

    @Test
    public void windowCyclingCommandsFollowShowingWindowCount() {
        ActiveWindowContextService windows = new ActiveWindowContextService();
        MockLookup.setInstances(windows);
        try {
            ShellCommandsProvider provider = new ShellCommandsProvider();
            Command next = provider.createCommands().stream()
                    .filter(command -> ActionIds.NEXT_WINDOW.equals(command.getId()))
                    .findFirst().orElseThrow();
            Command previous = provider.createCommands().stream()
                    .filter(command -> ActionIds.PREVIOUS_WINDOW.equals(command.getId()))
                    .findFirst().orElseThrow();
            assertTrue("one window cannot cycle", next.isDisabled());
            assertTrue("one window cannot cycle", previous.isDisabled());

            WindowId floating = WindowId.of("product:window.cycle");
            windows.setOpenWindows(List.of(SessionWindowState.MAIN_ID, floating));
            assertTrue("a hidden second window cannot cycle", next.isDisabled());
            assertTrue("a hidden second window cannot cycle", previous.isDisabled());

            windows.setShowingWindows(List.of(SessionWindowState.MAIN_ID, floating));

            assertFalse(next.isDisabled());
            assertFalse(previous.isDisabled());
        } finally {
            MockLookup.setInstances();
        }
    }

    @Test
    public void registeredCommandsDoNotShareAccelerators() throws InterruptedException {
        Map<String, String> accelerators = new LinkedHashMap<>();
        List<String> conflicts = JavaFxTestSupport.onFx(() -> {
            List<String> found = new ArrayList<>();
            for (CommandsProvider provider : Lookup.getDefault().lookupAll(CommandsProvider.class)) {
                for (Command command : provider.createCommands()) {
                    KeyCombination accelerator = command.getAccelerator();
                    if (accelerator == null) {
                        continue;
                    }
                    String key = accelerator.toString();
                    String owner = provider.getClass().getName() + "#" + command.getId();
                    String previous = accelerators.putIfAbsent(key, owner);
                    if (previous != null && !previous.equals(owner)) {
                        found.add(key + ": " + previous + " and " + owner);
                    }
                }
            }
            return found;
        });
        assertTrue("commands share accelerators: " + conflicts, conflicts.isEmpty());
        assertFalse("no command providers were discovered", accelerators.isEmpty());
    }

    @Test
    public void closeOtherWindowsFollowsOpenAndActiveWindow() {
        ActiveWindowContextService windows = new ActiveWindowContextService();
        MockLookup.setInstances(windows);
        try {
            ShellCommandsProvider provider = new ShellCommandsProvider();
            Command closeOthers = provider.createCommands().stream()
                    .filter(command -> ActionIds.CLOSE_OTHER_WINDOWS.equals(command.getId()))
                    .findFirst().orElseThrow();
            WindowId first = WindowId.of("product:window.first");
            WindowId second = WindowId.of("product:window.second");
            assertTrue(closeOthers.isDisabled());

            windows.setOpenWindows(List.of(SessionWindowState.MAIN_ID, first));
            windows.setActiveWindow(SessionWindowState.MAIN_ID);
            assertFalse(closeOthers.isDisabled());

            windows.setActiveWindow(first);
            assertTrue("only the active detached window remains", closeOthers.isDisabled());

            windows.setOpenWindows(List.of(SessionWindowState.MAIN_ID, first, second));
            assertFalse(closeOthers.isDisabled());
        } finally {
            MockLookup.setInstances();
        }
    }

    @Test
    public void restoreMinimizedCommandHasShortcutAndStartsDisabled() {
        ShellCommandsProvider provider = new ShellCommandsProvider();

        Command restore = provider.createCommands().stream()
                .filter(command -> ActionIds.RESTORE_MINIMIZED.equals(command.getId()))
                .findFirst().orElseThrow();

        assertEquals(new KeyCodeCombination(KeyCode.U, KeyCombination.SHORTCUT_DOWN,
                KeyCombination.ALT_DOWN), restore.getAccelerator());
        assertTrue("nothing is minimized yet", restore.isDisabled());
    }
}
