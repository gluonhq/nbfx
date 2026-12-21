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
import java.util.Set;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.DockGroupSpec;
import org.netbeans.api.nbfx.layout.EmptyAreaPolicy;
import org.netbeans.api.nbfx.layout.LayoutBuilder;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutRegistry;
import org.netbeans.api.nbfx.layout.LayoutSpec;
import org.netbeans.api.nbfx.layout.PaneKind;
import org.netbeans.api.nbfx.layout.PaneRole;
import org.netbeans.api.nbfx.layout.ViewArea;
import org.netbeans.api.nbfx.layout.ViewAreaCapability;
import org.netbeans.api.nbfx.layout.ViewAreaKind;
import org.netbeans.modules.nbfx.platform.docking.DockTrees;
import org.netbeans.spi.nbfx.shell.WindowPane;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** The layout-to-runtime bridge and the neutral platform layout. */
public class LayoutCompositionTest {

    @Test
    public void neutralDefaultLayoutMapsDeclaredPanesAndRetainsExtras() {
        LayoutSpec neutral = LayoutRegistry.find("default").orElseThrow();
        WindowPane custom = new WindowPane("RIGHT_SIDEBAR", "Right Sidebar",
                org.netbeans.api.nbfx.views.PaneKind.VIEW, "right-sidebar", true, 30);
        WindowComposition composition = LayoutComposition.compose(neutral, List.of(
                new WindowPane("NAVIGATOR", "Old Navigator",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "explorer", true, 10),
                new WindowPane("MAIN", "Old Editor",
                        org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", false, 20),
                custom));

        assertEquals("H[0.3000](P:NAVIGATOR,P:MAIN)", DockTrees.format(composition.tree()));
        assertEquals(List.of("NAVIGATOR", "MAIN", "RIGHT_SIDEBAR"),
                composition.panes().stream().map(WindowPane::id).toList());
        WindowPane navigator = composition.pane("NAVIGATOR").orElseThrow();
        assertEquals("Navigator", navigator.displayName());
        assertFalse(navigator.keepWhenEmpty());
        assertEquals("explorer", navigator.area());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.VIEW, navigator.kind());
        assertTrue("neutral layout does not duplicate capabilities",
                navigator.capabilities().isEmpty());
        assertTrue(PaneCapabilities.of(navigator.role(), navigator.kind(),
                navigator.capabilities()).contains(ViewAreaCapability.MINIMIZABLE));
        WindowPane editor = composition.pane("MAIN").orElseThrow();
        assertEquals("Editor", editor.displayName());
        assertTrue(editor.keepWhenEmpty());
        assertEquals("editor", editor.area());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.EDITOR, editor.kind());
        assertEquals(custom, composition.pane("RIGHT_SIDEBAR").orElseThrow());
        assertEquals(PaneRole.of("nbfx:explorer"),
                composition.layoutRole("NAVIGATOR").orElseThrow());
        assertEquals("MAIN",
                composition.paneForLayoutRole(PaneRole.of("nbfx:editor")).orElseThrow());
        assertTrue(composition.layoutRole("RIGHT_SIDEBAR").isEmpty());
    }

    @Test
    public void productLayoutUsesKindFallbackAndSynthesizesProductAreas() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:canvas", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 0))
                .area(area("product:sidebar", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 1))
                .area(area("product:outline", ViewAreaKind.CUSTOM, EmptyAreaPolicy.COLLAPSE, 2))
                .group(group("product:canvas.main", "product:canvas", PaneKind.EDITOR))
                .group(group("product:sidebar.main", "product:sidebar", PaneKind.VIEW))
                .group(group("product:outline.main", "product:outline", PaneKind.VIEW))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL,
                        List.of(0.25, 0.5),
                        LayoutNode.group("product:canvas.main"),
                        LayoutNode.group("product:sidebar.main"),
                        LayoutNode.group("product:outline.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("NAVIGATOR", "Navigator",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "explorer", false, 10),
                new WindowPane("MAIN", "Editor",
                        org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", true, 20)));

        assertEquals("H[0.2500,0.5000](P:MAIN,P:NAVIGATOR,P:PRODUCT_OUTLINE)",
                DockTrees.format(composition.tree()));
        WindowPane canvas = composition.pane("MAIN").orElseThrow();
        assertEquals("Title product:canvas", canvas.displayName());
        assertEquals("editor", canvas.area());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.EDITOR, canvas.kind());
        WindowPane sidebar = composition.pane("NAVIGATOR").orElseThrow();
        assertEquals("explorer", sidebar.area());
        WindowPane outline = composition.paneForArea("product:outline").orElseThrow();
        assertEquals("PRODUCT_OUTLINE", outline.id());
        assertEquals("Title product:outline", outline.displayName());
        assertFalse(outline.keepWhenEmpty());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.VIEW, outline.kind());
        assertTrue(outline.capabilities().isEmpty());
        assertEquals(PaneRole.of("product:outline"),
                composition.layoutRole("PRODUCT_OUTLINE").orElseThrow());
        assertEquals("PRODUCT_OUTLINE",
                composition.paneForLayoutRole(PaneRole.of("product:outline")).orElseThrow());
    }

    @Test
    public void explicitMatchesWinOverKindFallback() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:other", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 0))
                .area(area("nbfx:explorer", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 1))
                .group(group("product:other.main", "product:other", PaneKind.VIEW))
                .group(group("nbfx:explorer.main", "nbfx:explorer", PaneKind.VIEW))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL, List.of(0.6),
                        LayoutNode.group("product:other.main"),
                        LayoutNode.group("nbfx:explorer.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("NAVIGATOR", "Navigator",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "explorer", false, 10)));

        assertEquals("H[0.6000](P:PRODUCT_OTHER,P:NAVIGATOR)",
                DockTrees.format(composition.tree()));
        assertEquals("explorer", composition.pane("NAVIGATOR").orElseThrow().area());
        assertEquals("product:other", composition.pane("PRODUCT_OTHER").orElseThrow().area());
    }

    @Test
    public void matchedAreaKeepsHostedAreaAndLayoutMetadata() {
        ViewArea area = ViewArea.builder(PaneRole.of("product:right-sidebar"), "Layout Sidebar")
                .kind(ViewAreaKind.SIDE)
                .emptyPolicy(EmptyAreaPolicy.HIDE)
                .capabilities(Set.of(ViewAreaCapability.MAXIMIZABLE))
                .order(3)
                .build();
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area)
                .group(group("product:right-sidebar.main", "product:right-sidebar", PaneKind.VIEW))
                .root(LayoutNode.group("product:right-sidebar.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("RIGHT_SIDEBAR", "Old Right",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "right-sidebar", true, 30,
                        Set.of(ViewAreaCapability.MOVABLE))));

        WindowPane pane = composition.pane("RIGHT_SIDEBAR").orElseThrow();
        assertEquals("right-sidebar", pane.area());
        assertEquals("Layout Sidebar", pane.displayName());
        assertFalse(pane.keepWhenEmpty());
        assertEquals("matched panes keep their declared position", 30, pane.position());
        assertEquals(Set.of(ViewAreaCapability.MAXIMIZABLE), pane.capabilities());
        assertEquals("P:RIGHT_SIDEBAR", DockTrees.format(composition.tree()));
    }

    @Test
    public void emptyAreaCapabilitiesInheritDeclaredPaneCapabilities() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:right-sidebar", ViewAreaKind.SIDE, EmptyAreaPolicy.KEEP, 0))
                .group(group("product:right-sidebar.main", "product:right-sidebar", PaneKind.VIEW))
                .root(LayoutNode.group("product:right-sidebar.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("RIGHT_SIDEBAR", "Right",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "right-sidebar", false, 30,
                        Set.of(ViewAreaCapability.MOVABLE))));

        assertEquals(Set.of(ViewAreaCapability.MOVABLE),
                composition.pane("RIGHT_SIDEBAR").orElseThrow().capabilities());
    }

    @Test
    public void additionalGroupsAndSlotsBecomeDockedPlaceholders() {
        LayoutSpec groups = LayoutBuilder.builder("product.example", 1)
                .area(area("product:editor", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 0))
                .group(group("product:editor.top", "product:editor", PaneKind.EDITOR))
                .group(group("product:editor.bottom", "product:editor", PaneKind.EDITOR))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.VERTICAL, List.of(0.5),
                        LayoutNode.group("product:editor.top"),
                        LayoutNode.group("product:editor.bottom"))
                .build();
        WindowComposition split = LayoutComposition.compose(groups, List.of(
                new WindowPane("MAIN", "Editor",
                        org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", true, 20)));
        assertEquals("V[0.5000](P:MAIN,L)", DockTrees.format(split.tree()));

        LayoutSpec slots = LayoutBuilder.builder("product.example", 1)
                .area(area("product:sidebar", ViewAreaKind.CUSTOM, EmptyAreaPolicy.HIDE, 0))
                .group(group("product:sidebar.main", "product:sidebar", PaneKind.VIEW))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL, List.of(0.4),
                        LayoutNode.group("product:sidebar.main"),
                        LayoutNode.slot("product:slot", PaneRole.of("product:sidebar"),
                                org.netbeans.api.nbfx.layout.DockSide.START))
                .build();
        WindowComposition withSlot = LayoutComposition.compose(slots, List.of());
        assertEquals("H[0.4000](P:PRODUCT_SIDEBAR,L)", DockTrees.format(withSlot.tree()));
    }

    @Test
    public void zeroContentLayoutComposesFromItsRootGroup() {
        LayoutSpec layout = LayoutBuilder.builder("product.empty", 1)
                .area(area("product:empty", ViewAreaKind.CUSTOM, EmptyAreaPolicy.KEEP, 0))
                .group(group("product:empty.main", "product:empty", PaneKind.VIEW))
                .root(LayoutNode.group("product:empty.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of());

        assertEquals("P:PRODUCT_EMPTY", DockTrees.format(composition.tree()));
        WindowPane pane = composition.pane("PRODUCT_EMPTY").orElseThrow();
        assertEquals("product:empty", pane.area());
        assertTrue(pane.keepWhenEmpty());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.VIEW, pane.kind());
    }

    @Test
    public void synthesizedPaneIdsAreValidAndUnique() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:side.left", ViewAreaKind.CUSTOM, EmptyAreaPolicy.HIDE, 0))
                .area(area("product:side-left", ViewAreaKind.CUSTOM, EmptyAreaPolicy.HIDE, 1))
                .group(group("product:left.main", "product:side.left", PaneKind.VIEW))
                .group(group("product:dash.main", "product:side-left", PaneKind.VIEW))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL, List.of(0.5),
                        LayoutNode.group("product:left.main"),
                        LayoutNode.group("product:dash.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of());

        assertEquals("H[0.5000](P:PRODUCT_SIDE_LEFT,P:PRODUCT_SIDE_LEFT_2)",
                DockTrees.format(composition.tree()));
        composition.panes().forEach(pane -> org.netbeans.api.nbfx.shell.PaneRole.of(pane.id()));
        assertEquals(List.of("product:side.left", "product:side-left"),
                composition.panes().stream().map(WindowPane::area).toList());
    }

    @Test
    public void productLocalNameDoesNotClaimTheEditorPane() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:main", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 0))
                .group(group("product:main.main", "product:main", PaneKind.VIEW))
                .root(LayoutNode.group("product:main.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("MAIN", "Editor",
                        org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", true, 20)));

        WindowPane synthesized = composition.paneForArea("product:main").orElseThrow();
        assertEquals("PRODUCT_MAIN", synthesized.id());
        assertEquals(org.netbeans.api.nbfx.views.PaneKind.VIEW, synthesized.kind());
        assertEquals("P:PRODUCT_MAIN", DockTrees.format(composition.tree()));
        assertTrue("the editor pane remains available",
                composition.pane("MAIN").isPresent());
    }

    @Test
    public void laterExactHostedAreaMatchWinsOverEarlierPaneIdMatch() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:sidebar", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 0))
                .area(area("product:other", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 1))
                .group(group("product:sidebar.main", "product:sidebar", PaneKind.VIEW))
                .group(group("product:other.main", "product:other", PaneKind.VIEW))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL,
                        List.of(0.5),
                        LayoutNode.group("product:sidebar.main"),
                        LayoutNode.group("product:other.main"))
                .build();

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("PRODUCT_SIDEBAR", "Side",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "product:other", false, 10)));

        assertEquals("product:other", composition.pane("PRODUCT_SIDEBAR").orElseThrow().area());
        assertTrue(composition.paneForArea("product:sidebar").isPresent());
        assertFalse("product:sidebar", composition.paneForArea("product:sidebar")
                .orElseThrow().id().equals("PRODUCT_SIDEBAR"));
        assertEquals("H[0.5000](P:PRODUCT_SIDEBAR_2,P:PRODUCT_SIDEBAR)",
                DockTrees.format(composition.tree()));
    }

    @Test
    public void uncoveredViewPaneKeepsDeclaredPositionForDefaultViewRole() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("nbfx:explorer", ViewAreaKind.SIDE, EmptyAreaPolicy.HIDE, 0))
                .area(area("nbfx:editor", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 1))
                .group(group("nbfx:explorer.main", "nbfx:explorer", PaneKind.VIEW))
                .group(group("nbfx:editor.main", "nbfx:editor", PaneKind.EDITOR))
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL,
                        List.of(0.3),
                        LayoutNode.group("nbfx:explorer.main"),
                        LayoutNode.group("nbfx:editor.main"))
                .build();
        WindowPane productView = new WindowPane("PRODUCT_VIEW", "Product View",
                org.netbeans.api.nbfx.views.PaneKind.VIEW, "product:view", false, 5);

        WindowComposition composition = LayoutComposition.compose(layout, List.of(
                new WindowPane("NAVIGATOR", "Navigator",
                        org.netbeans.api.nbfx.views.PaneKind.VIEW, "explorer", false, 10),
                new WindowPane("MAIN", "Editor",
                        org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", true, 20),
                productView));

        assertEquals(org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_VIEW"),
                composition.defaultViewRole());
        assertEquals(5, composition.pane("PRODUCT_VIEW").orElseThrow().position());
        assertEquals(10, composition.pane("NAVIGATOR").orElseThrow().position());
        assertEquals(20, composition.pane("MAIN").orElseThrow().position());
        assertEquals(List.of("PRODUCT_VIEW", "NAVIGATOR", "MAIN"),
                composition.panes().stream().map(WindowPane::id).toList());
    }

    @Test
    public void editorAreaWithoutMainPaneIsRejected() {
        LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                .area(area("product:canvas", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 0))
                .group(group("product:canvas.main", "product:canvas", PaneKind.VIEW))
                .root(LayoutNode.group("product:canvas.main"))
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> LayoutComposition.compose(layout, List.of()));
    }

    private static ViewArea area(String id, ViewAreaKind kind, EmptyAreaPolicy policy, int order) {
        return ViewArea.builder(PaneRole.of(id), "Title " + id)
                .kind(kind)
                .emptyPolicy(policy)
                .order(order)
                .build();
    }

    private static DockGroupSpec group(String id, String area, PaneKind kind) {
        return DockGroupSpec.builder(DockGroupId.of(id), PaneRole.of(area))
                .kind(kind)
                .build();
    }
}
