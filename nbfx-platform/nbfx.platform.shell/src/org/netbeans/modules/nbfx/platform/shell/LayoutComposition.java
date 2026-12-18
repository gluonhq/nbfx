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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javafx.geometry.Orientation;
import org.netbeans.api.nbfx.layout.DockGroupSpec;
import org.netbeans.api.nbfx.layout.EmptyAreaPolicy;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutSpec;
import org.netbeans.api.nbfx.layout.PaneKind;
import org.netbeans.api.nbfx.layout.PaneRole;
import org.netbeans.api.nbfx.layout.SplitOrientation;
import org.netbeans.api.nbfx.layout.ViewArea;
import org.netbeans.api.nbfx.layout.ViewAreaKind;
import org.netbeans.modules.nbfx.platform.workspace.DockTree;
import org.netbeans.spi.nbfx.shell.WindowPane;

/**
 * Translates a content-free {@link LayoutSpec} into the runtime's pane/DockTree composition.
 * <p>
 * An area maps to a declared {@link WindowPane} when the pane id or hosted legacy area matches the
 * area id, or by the built-in area-kind fallback (main to {@code editor}, side to {@code explorer},
 * bottom to {@code output}). Areas without a declared pane get a synthesized permanent pane with a
 * deterministic legacy role id derived from the full namespaced area id. Declared panes that no
 * area covers are retained after the layout panes so legacy product panes keep working.
 * <p>
 * The legacy runtime has one permanent pane per area and can only represent additional groups or
 * slots as docked placeholders, and only the {@code MAIN} pane may be an editor pane.
 */
final class LayoutComposition {

    private LayoutComposition() {
    }

    static WindowComposition compose(LayoutSpec rawLayout, List<WindowPane> declaredPanes) {
        Objects.requireNonNull(rawLayout, "layout");
        List<WindowPane> declared = List.copyOf(declaredPanes);
        LayoutSpec layout = rawLayout.normalized();
        Map<PaneRole, WindowPane> matches = matchAreas(layout, declared);
        Set<WindowPane> claimed = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<PaneRole, String> areaPanes = new LinkedHashMap<>();
        List<WindowPane> panes = new ArrayList<>();
        Set<String> reservedIds = new LinkedHashSet<>();
        for (WindowPane pane : declared) {
            reservedIds.add(pane.id().toLowerCase(Locale.ROOT));
        }
        for (ViewArea area : layout.areas().values()) {
            WindowPane declaredPane = matches.get(area.id());
            String id = declaredPane != null
                    ? declaredPane.id()
                    : uniquePaneId(area, reservedIds, areaPanes);
            if (declaredPane != null) {
                claimed.add(declaredPane);
            }
            panes.add(composePane(area, layout, declaredPane, id));
            areaPanes.put(area.id(), id);
        }
        if (panes.isEmpty()) {
            throw new IllegalArgumentException("Layout has no areas: " + layout.id());
        }
        for (WindowPane pane : declared) {
            if (!claimed.contains(pane)) {
                panes.add(pane);
            }
        }
        DockTree tree = toTree(layout, layout.root(), areaPanes, new LinkedHashSet<>());
        return new WindowComposition(panes, tree);
    }

    private static Map<PaneRole, WindowPane> matchAreas(LayoutSpec layout,
            List<WindowPane> declared) {
        Map<PaneRole, WindowPane> matches = new LinkedHashMap<>();
        Set<WindowPane> claimed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ViewArea area : layout.areas().values()) {
            WindowPane best = null;
            int bestRank = Integer.MAX_VALUE;
            for (WindowPane pane : declared) {
                if (claimed.contains(pane)) {
                    continue;
                }
                int rank = matchRank(area, pane);
                if (rank < bestRank) {
                    best = pane;
                    bestRank = rank;
                }
            }
            if (best != null) {
                matches.put(area.id(), best);
                claimed.add(best);
            }
        }
        for (ViewArea area : layout.areas().values()) {
            if (matches.containsKey(area.id())) {
                continue;
            }
            WindowPane fallback = fallbackPane(area, declared, claimed);
            if (fallback != null) {
                matches.put(area.id(), fallback);
                claimed.add(fallback);
            }
        }
        return matches;
    }

    private static int matchRank(ViewArea area, WindowPane pane) {
        String name = area.id().name();
        String value = area.id().value();
        if (pane.id().equalsIgnoreCase(name)) {
            return 0;
        }
        if (pane.area().equalsIgnoreCase(name)) {
            return 1;
        }
        if (pane.area().equalsIgnoreCase(value)) {
            return 2;
        }
        return Integer.MAX_VALUE;
    }

    private static WindowPane fallbackPane(ViewArea area, List<WindowPane> declared,
            Set<WindowPane> claimed) {
        String fallbackArea = null;
        if (ViewAreaKind.MAIN.equals(area.kind())) {
            fallbackArea = "editor";
        } else if (ViewAreaKind.SIDE.equals(area.kind())) {
            fallbackArea = "explorer";
        } else if (ViewAreaKind.BOTTOM.equals(area.kind())) {
            fallbackArea = "output";
        }
        if (fallbackArea != null) {
            for (WindowPane pane : declared) {
                if (!claimed.contains(pane) && pane.area().equalsIgnoreCase(fallbackArea)) {
                    return pane;
                }
            }
        }
        if (ViewAreaKind.MAIN.equals(area.kind())) {
            for (WindowPane pane : declared) {
                if (!claimed.contains(pane) && pane.role().isMain()) {
                    return pane;
                }
            }
        }
        return null;
    }

    private static WindowPane composePane(ViewArea area, LayoutSpec layout,
            WindowPane declared, String id) {
        org.netbeans.api.nbfx.shell.PaneRole role =
                org.netbeans.api.nbfx.shell.PaneRole.of(id);
        boolean editor = role.isMain() || ViewAreaKind.MAIN.equals(area.kind())
                || hasEditorGroup(area, layout);
        if (editor && !role.isMain()) {
            throw new IllegalArgumentException("Layout area " + area.id()
                    + " requires an editor pane, but " + id + " is not MAIN");
        }
        Set<org.netbeans.api.nbfx.layout.ViewAreaCapability> capabilities =
                area.capabilities().isEmpty() && declared != null
                        ? declared.capabilities() : area.capabilities();
        return new WindowPane(id, area.displayName(),
                editor ? org.netbeans.api.nbfx.views.PaneKind.EDITOR
                        : org.netbeans.api.nbfx.views.PaneKind.VIEW,
                declared != null ? declared.area() : area.id().value(),
                area.emptyPolicy() == EmptyAreaPolicy.KEEP, area.order(), capabilities);
    }

    private static boolean hasEditorGroup(ViewArea area, LayoutSpec layout) {
        for (DockGroupSpec group : layout.groups().values()) {
            if (group.area().equals(area.id()) && group.kind() == PaneKind.EDITOR) {
                return true;
            }
        }
        return false;
    }

    private static String uniquePaneId(ViewArea area, Set<String> reservedIds,
            Map<PaneRole, String> areaPanes) {
        String base = area.id().value().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]", "_");
        if (base.isBlank()) {
            base = "PANE";
        }
        Set<String> used = new LinkedHashSet<>(reservedIds);
        for (String id : areaPanes.values()) {
            used.add(id.toLowerCase(Locale.ROOT));
        }
        String candidate = base;
        int suffix = 2;
        while (used.contains(candidate.toLowerCase(Locale.ROOT))) {
            candidate = base + "_" + suffix++;
        }
        return candidate;
    }

    private static DockTree toTree(LayoutSpec layout, LayoutNode node,
            Map<PaneRole, String> areaPanes, Set<PaneRole> primaryAreas) {
        if (node instanceof LayoutNode.Split split) {
            Orientation orientation = split.orientation() == SplitOrientation.VERTICAL
                    ? Orientation.VERTICAL : Orientation.HORIZONTAL;
            List<DockTree> children = split.children().stream()
                    .map(child -> toTree(layout, child, areaPanes, primaryAreas))
                    .toList();
            return new DockTree.Split(orientation, children, split.dividers());
        }
        if (node instanceof LayoutNode.Group group) {
            DockGroupSpec groupSpec = layout.groups().get(group.groupId());
            if (groupSpec == null) {
                throw new IllegalArgumentException("Layout references missing group " + group.groupId());
            }
            String paneId = areaPanes.get(groupSpec.area());
            if (paneId == null) {
                throw new IllegalArgumentException("Layout group area has no pane " + groupSpec.area());
            }
            return primaryAreas.add(groupSpec.area()) ? DockTree.primary(paneId) : DockTree.DOCKED;
        }
        if (node instanceof LayoutNode.Slot) {
            return DockTree.DOCKED;
        }
        throw new IllegalArgumentException("Unsupported layout node " + node);
    }
}
