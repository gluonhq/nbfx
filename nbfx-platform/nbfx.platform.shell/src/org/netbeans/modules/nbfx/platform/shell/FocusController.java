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

import java.util.List;
import java.util.Objects;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;

/**
 * The shell's focus policy: which window is active, which group is active and - through the
 * {@code ActiveComponentContext} - which content owns the global action context.
 * <p>
 * Window activation is driven by real stage focus, not by the last snapshot. Hiding or closing the
 * active window falls back to MAIN. Group activation follows the active tab pane and is cleared when
 * no pane is active.
 */
final class FocusController {

    private final ObjectProperty<WindowId> activeWindow =
            new SimpleObjectProperty<>(this, "activeWindow", SessionWindowState.MAIN_ID);
    private final ObjectProperty<DockGroupId> activeGroup =
            new SimpleObjectProperty<>(this, "activeGroup");
    private final ActiveWindowContextService publisher;
    /** The window that owns the active group, so a window-focus event for that window keeps it. */
    private WindowId activeGroupWindow;

    FocusController() {
        this(null);
    }

    FocusController(ActiveWindowContextService publisher) {
        this.publisher = publisher;
    }

    WindowId activeWindowId() {
        WindowId window = activeWindow.get();
        return window == null ? SessionWindowState.MAIN_ID : window;
    }

    DockGroupId activeGroupId() {
        return activeGroup.get();
    }

    /** A window gained focus; it becomes the active window and the old group is cleared. */
    void windowFocused(WindowId window) {
        WindowId id = Objects.requireNonNull(window, "window");
        boolean changed = !id.equals(activeWindow.get());
        if (changed && (activeGroupWindow == null || !activeGroupWindow.equals(id))) {
            // The active group belongs to another window; publish the cleared pair first.
            clearGroup();
        }
        activeWindow.set(id);
        if (publisher != null) {
            publisher.setActiveWindow(id);
        }
    }

    /** A window was hidden or closed; fall back to MAIN and clear the group when it was active. */
    void windowUnavailable(WindowId window) {
        if (Objects.requireNonNull(window, "window").equals(activeWindow.get())) {
            clearGroup();
            activeWindow.set(SessionWindowState.MAIN_ID);
            if (publisher != null) {
                publisher.setActiveWindow(SessionWindowState.MAIN_ID);
            }
        }
    }

    /** A pane's tab selection or focus changed; it becomes the active group of the active window. */
    void paneFocused(DockGroupId group) {
        paneFocused(group, activeWindow.get());
    }

    /** A pane in {@code window} became active; its window may not have published focus yet. */
    void paneFocused(DockGroupId group, WindowId window) {
        activeGroupWindow = window;
        activeGroup.set(group);
        if (publisher != null) {
            publisher.setActiveGroup(group);
        }
    }

    /** No pane is active (for example the shell lost focus). */
    void clearGroup() {
        activeGroupWindow = null;
        activeGroup.set(null);
        if (publisher != null) {
            publisher.setActiveGroup(null);
        }
    }

    /** Publishes the live window list. */
    void windowsChanged(List<WindowId> windows) {
        windowsChanged(windows, windows);
    }

    /** Publishes the live window list and the subset currently showing. */
    void windowsChanged(List<WindowId> windows, List<WindowId> showing) {
        if (publisher != null) {
            publisher.setOpenWindows(windows);
            publisher.setShowingWindows(showing);
        }
    }

    /** Publishes the current state after wiring a new publisher. */
    void publishCurrentState() {
        if (publisher != null) {
            publisher.setActiveGroup(activeGroupId());
            publisher.setActiveWindow(activeWindowId());
        }
    }

    /** Resets to the shell defaults and publishes them, for teardown. */
    void reset() {
        activeWindow.set(SessionWindowState.MAIN_ID);
        activeGroupWindow = null;
        activeGroup.set(null);
        publishCurrentState();
        windowsChanged(List.of(SessionWindowState.MAIN_ID));
    }
}
