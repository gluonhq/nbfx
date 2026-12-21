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
import java.util.Comparator;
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
import org.netbeans.modules.nbfx.platform.docking.DockTree;
import org.netbeans.spi.nbfx.shell.WindowPane;

/**
 * Translates a content-free {@link LayoutSpec} into the runtime's pane/DockTree composition.
 * <p>
 * An area maps to a declared {@link WindowPane} by an explicit full area or namespace-safe pane id
 * match, a legacy hosted-area alias match, or the built-in area-kind fallback (main to
 * {@code editor}, side to {@code explorer}, bottom to {@code output}). Matching is one-to-one and
 * rank-ordered across all areas so a stronger match on a later area is never taken by an earlier
 * weaker one; editor areas only match editor panes and other areas never claim the editor pane.
 * Areas without a declared pane get a synthesized permanent pane with a deterministic legacy role
 * id derived from the full namespaced area id, positioned by the area's layout order. Matched panes
 * preserve their declared position; all panes are ordered by position after composition.
 * <p>
 * The legacy runtime has one permanent pane per area and can only represent additional groups or
 * slots as docked startup placeholders, which are dropped when still empty once the initial
 * layout completes, and only the {@code MAIN} pane may be an editor pane.
 */
final class LayoutComposition {

    private static final int NO_MATCH = Integer.MAX_VALUE;

    private LayoutComposition() {
    }

    static WindowComposition compose(LayoutSpec rawLayout, List<WindowPane> declaredPanes) {
        Objects.requireNonNull(rawLayout, "layout");
        List<WindowPane> declared = List.copyOf(declaredPanes);
        LayoutSpec layout = rawLayout.normalized();
        Map<PaneRole, WindowPane> matches = matchAreas(layout, declared);
        Set<WindowPane> claimed = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<PaneRole, String> areaPanes = new LinkedHashMap<>();
        Map<String, PaneRole> layoutRoles = new LinkedHashMap<>();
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
            layoutRoles.put(id, area.id());
        }
        if (panes.isEmpty()) {
            throw new IllegalArgumentException("Layout has no areas: " + layout.id());
        }
        for (WindowPane pane : declared) {
            if (!claimed.contains(pane)) {
                panes.add(pane);
            }
        }
        panes.sort(Comparator.comparingInt(WindowPane::position));
        DockTree tree = toTree(layout, layout.root(), areaPanes, new LinkedHashSet<>());
        return new WindowComposition(panes, tree, layoutRoles);
    }

    private static Map<PaneRole, WindowPane> matchAreas(LayoutSpec layout,
            List<WindowPane> declared) {
        Map<PaneRole, WindowPane> matches = new LinkedHashMap<>();
        Set<PaneRole> matchedAreas = new LinkedHashSet<>();
        Set<WindowPane> claimed = Collections.newSetFromMap(new IdentityHashMap<>());
        List<ViewArea> areas = List.copyOf(layout.areas().values());

        List<Candidate> explicit = new ArrayList<>();
        for (int areaIndex = 0; areaIndex < areas.size(); areaIndex++) {
            ViewArea area = areas.get(areaIndex);
            for (int paneIndex = 0; paneIndex < declared.size(); paneIndex++) {
                WindowPane pane = declared.get(paneIndex);
                int rank = matchRank(area, layout, pane);
                if (rank != NO_MATCH) {
                    explicit.add(new Candidate(area, pane, rank, areaIndex, paneIndex));
                }
            }
        }
        explicit.sort(candidateOrder());
        for (Candidate candidate : explicit) {
            PaneRole areaId = candidate.area().id();
            if (matchedAreas.contains(areaId) || claimed.contains(candidate.pane())) {
                continue;
            }
            matches.put(areaId, candidate.pane());
            matchedAreas.add(areaId);
            claimed.add(candidate.pane());
        }

        List<Candidate> fallback = new ArrayList<>();
        for (int areaIndex = 0; areaIndex < areas.size(); areaIndex++) {
            ViewArea area = areas.get(areaIndex);
            if (matchedAreas.contains(area.id())) {
                continue;
            }
            for (int paneIndex = 0; paneIndex < declared.size(); paneIndex++) {
                WindowPane pane = declared.get(paneIndex);
                if (claimed.contains(pane)) {
                    continue;
                }
                int rank = fallbackRank(area, layout, pane);
                if (rank != NO_MATCH) {
                    fallback.add(new Candidate(area, pane, rank, areaIndex, paneIndex));
                }
            }
        }
        fallback.sort(candidateOrder());
        for (Candidate candidate : fallback) {
            PaneRole areaId = candidate.area().id();
            if (matchedAreas.contains(areaId) || claimed.contains(candidate.pane())) {
                continue;
            }
            matches.put(areaId, candidate.pane());
            matchedAreas.add(areaId);
            claimed.add(candidate.pane());
        }
        return matches;
    }

    private static Comparator<Candidate> candidateOrder() {
        return Comparator.comparingInt(Candidate::rank)
                .thenComparingInt(candidate -> candidate.pane().position())
                .thenComparing(candidate -> candidate.pane().id(),
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(candidate -> candidate.pane().id())
                .thenComparingInt(candidate -> candidate.area().order())
                .thenComparing(candidate -> candidate.area().id().value())
                .thenComparingInt(Candidate::areaIndex)
                .thenComparingInt(Candidate::paneIndex);
    }

    /**
     * Rank of an explicit area-to-pane match, or {@link #NO_MATCH}. Pane ids are matched against
     * the canonical full area identity (or the built-in {@code nbfx} short name), never by an
     * arbitrary product area's local name; hosted legacy areas may also match the full canonical
     * id or their legacy unnamespaced name. Incompatible pane kinds never match.
     */
    private static int matchRank(ViewArea area, LayoutSpec layout, WindowPane pane) {
        if (!kindCompatible(area, layout, pane)) {
            return NO_MATCH;
        }
        String areaId = area.id().value();
        String name = area.id().name();
        if (pane.area().equalsIgnoreCase(areaId)) {
            return 0;
        }
        if (pane.id().equalsIgnoreCase(synthesizedBase(area.id()))
                || ("nbfx".equalsIgnoreCase(area.id().namespace())
                        && pane.id().equalsIgnoreCase(name))) {
            return 1;
        }
        if (pane.area().equalsIgnoreCase(name)) {
            return 2;
        }
        return NO_MATCH;
    }

    private static int fallbackRank(ViewArea area, LayoutSpec layout, WindowPane pane) {
        if (!kindCompatible(area, layout, pane)) {
            return NO_MATCH;
        }
        if (ViewAreaKind.MAIN.equals(area.kind())) {
            if (pane.area().equalsIgnoreCase("editor")) {
                return 0;
            }
            if (pane.role().isMain()) {
                return 1;
            }
            return NO_MATCH;
        }
        if (ViewAreaKind.SIDE.equals(area.kind())
                && pane.area().equalsIgnoreCase("explorer")) {
            return 0;
        }
        if (ViewAreaKind.BOTTOM.equals(area.kind())
                && pane.area().equalsIgnoreCase("output")) {
            return 0;
        }
        return NO_MATCH;
    }

    private static boolean kindCompatible(ViewArea area, LayoutSpec layout, WindowPane pane) {
        boolean editor = requiresEditor(area, layout);
        return editor
                ? pane.kind() == org.netbeans.api.nbfx.views.PaneKind.EDITOR
                : pane.kind() == org.netbeans.api.nbfx.views.PaneKind.VIEW;
    }

    private static boolean requiresEditor(ViewArea area, LayoutSpec layout) {
        return ViewAreaKind.MAIN.equals(area.kind()) || hasEditorGroup(area, layout);
    }

    private static WindowPane composePane(ViewArea area, LayoutSpec layout,
            WindowPane declared, String id) {
        org.netbeans.api.nbfx.shell.PaneRole role =
                org.netbeans.api.nbfx.shell.PaneRole.of(id);
        boolean editor = requiresEditor(area, layout) || role.isMain();
        if (editor && !role.isMain()) {
            throw new IllegalArgumentException("Layout area " + area.id()
                    + " requires an editor pane, but " + id + " is not MAIN");
        }
        Set<org.netbeans.api.nbfx.layout.ViewAreaCapability> capabilities =
                area.capabilities().isEmpty() && declared != null
                        ? declared.capabilities() : area.capabilities();
        int position = declared != null ? declared.position() : area.order();
        return new WindowPane(id, area.displayName(),
                editor ? org.netbeans.api.nbfx.views.PaneKind.EDITOR
                        : org.netbeans.api.nbfx.views.PaneKind.VIEW,
                declared != null ? declared.area() : area.id().value(),
                area.emptyPolicy() == EmptyAreaPolicy.KEEP, position, capabilities);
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
        String base = synthesizedBase(area.id());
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

    private static String synthesizedBase(PaneRole role) {
        String base = role.value().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]", "_");
        return base.isBlank() ? "PANE" : base;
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

    private record Candidate(ViewArea area, WindowPane pane, int rank, int areaIndex,
            int paneIndex) {
    }
}
