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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.spi.nbfx.shell.WindowPane;
import org.netbeans.modules.nbfx.platform.docking.DockTree;

/**
 * The resolved first-run composition: registered panes, the declared dock tree and the logical
 * layout-area role each layout-backed permanent pane represents.
 *
 * @param panes       the registered panes
 * @param tree        the first-run tree, or {@code null} to use the area's default shape
 * @param layoutRoles logical area role by permanent pane id; empty for legacy compositions
 * @since 1.0
 */
public record WindowComposition(List<WindowPane> panes, DockTree tree,
        Map<String, org.netbeans.api.nbfx.layout.PaneRole> layoutRoles) {

    public WindowComposition {
        panes = List.copyOf(panes);
        layoutRoles = Map.copyOf(Objects.requireNonNull(layoutRoles, "layoutRoles"));
    }

    /** A composition without a layout-area mapping (legacy or isolated runtime tests). */
    public WindowComposition(List<WindowPane> panes, DockTree tree) {
        this(panes, tree, Map.of());
    }

    /** The pane with {@code id}, if registered. */
    public Optional<WindowPane> pane(String id) {
        return panes.stream().filter(pane -> pane.id().equalsIgnoreCase(id)).findFirst();
    }

    /** The pane hosting {@code areaId}, if a registered pane declares it. */
    public Optional<WindowPane> paneForArea(String areaId) {
        if (areaId == null || areaId.isBlank()) {
            return Optional.empty();
        }
        return panes.stream().filter(pane -> areaId.equalsIgnoreCase(pane.area())).findFirst();
    }

    /**
     * The default role for a view when no area resolves; never the editor pane, and the built-in
     * navigator role when the composition declares no view pane.
     */
    public PaneRole defaultViewRole() {
        return WindowPaneRegistry.defaultViewRole(panes);
    }

    /** The logical area role a permanent pane represents, when the composition came from a layout. */
    Optional<org.netbeans.api.nbfx.layout.PaneRole> layoutRole(String paneId) {
        if (paneId == null) {
            return Optional.empty();
        }
        return layoutRoles.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(paneId))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    /** The permanent pane hosting {@code role}, when the composition came from a layout. */
    Optional<String> paneForLayoutRole(org.netbeans.api.nbfx.layout.PaneRole role) {
        if (role == null) {
            return Optional.empty();
        }
        return layoutRoles.entrySet().stream()
                .filter(entry -> entry.getValue().equals(role))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
