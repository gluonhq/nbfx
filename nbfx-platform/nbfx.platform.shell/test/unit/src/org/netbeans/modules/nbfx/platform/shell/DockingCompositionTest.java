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

import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.DockGroupSpec;
import org.netbeans.api.nbfx.layout.EmptyAreaPolicy;
import org.netbeans.api.nbfx.layout.LayoutBuilder;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutSpec;
import org.netbeans.api.nbfx.layout.SplitOrientation;
import org.netbeans.api.nbfx.layout.ViewAreaKind;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;
import org.netbeans.api.nbfx.layout.ViewAreaCapability;
import org.netbeans.api.nbfx.views.DockLocation;
import org.netbeans.api.nbfx.views.ViewArea;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.spi.nbfx.shell.WindowPane;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Runtime placement resolves against the composition the shell started with, not a later registry
 * read.
 */
public class DockingCompositionTest {

    @Test
    public void areaAndLifecycleLookupsUseTheResolvedComposition() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane custom = new NbfxTabPane(PaneRole.of("CUSTOM"));
            WindowPane declaration = new WindowPane("CUSTOM", "Custom", PaneKind.VIEW,
                    "custom-area", true, 30, Set.of(ViewAreaCapability.MAXIMIZABLE));
            WindowComposition composition = new WindowComposition(List.of(declaration), null);
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            panes.put(PaneRole.MAIN.name(), main);
            panes.put("CUSTOM", custom);

            Docking.create(composition, panes);

            assertSame("the editor pane stays the main pane", main, Docking.area().mainPane());
            assertSame(composition, Docking.composition());
            assertSame(custom, Docking.paneOf(
                    new ViewArea("custom-area", "Custom", DockLocation.RIGHT, 0.2)));
            assertTrue(Docking.keepsWhenEmpty(custom));
            assertTrue("composition capabilities drive pane operations",
                    PaneCapabilities.declared(PaneRole.of("CUSTOM"))
                            .contains(ViewAreaCapability.MAXIMIZABLE));
            assertFalse(PaneCapabilities.declared(PaneRole.of("CUSTOM"))
                    .contains(ViewAreaCapability.MINIMIZABLE));
            return null;
        });
    }

    @Test
    public void synthesizedLayoutAreaIsAcceptedAndShownByDockRuntime() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                    .area(area("product:editor", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 0))
                    .area(area("product:outline", ViewAreaKind.CUSTOM, EmptyAreaPolicy.KEEP, 1))
                    .group(group("product:editor.main", "product:editor",
                            org.netbeans.api.nbfx.layout.PaneKind.EDITOR))
                    .group(group("product:outline.main", "product:outline",
                            org.netbeans.api.nbfx.layout.PaneKind.VIEW))
                    .split(SplitOrientation.HORIZONTAL, List.of(0.7),
                            LayoutNode.group("product:editor.main"),
                            LayoutNode.group("product:outline.main"))
                    .build();
            WindowComposition composition = LayoutComposition.compose(layout, List.of(
                    new WindowPane("MAIN", "Editor", PaneKind.EDITOR, "editor", true, 20)));
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            for (WindowPane pane : composition.panes()) {
                panes.put(pane.role().name(), new NbfxTabPane(pane.role(), pane.kind()));
            }

            DockRuntime runtime = new DockRuntime(composition, panes);

            String expected = "H[0.7000](P:MAIN,P:PRODUCT_OUTLINE)";
            assertEquals(expected, DockTrees.format(composition.tree()));
            assertEquals("runtime accepts the synthesized layout tree",
                    expected, DockTrees.format(runtime.area().tree()));
            NbfxTabPane outline = runtime.primary(PaneRole.of("PRODUCT_OUTLINE"));
            assertNotNull("synthesized pane exists", outline);
            assertFalse("kept synthesized pane is shown",
                    runtime.area().isPrimaryHidden(outline));
            runtime.completeStartupLayout();
            return null;
        });
    }

    @Test
    public void emptyAdditionalGroupPlaceholderIsDroppedAtStartupCompletion()
            throws InterruptedException {
        AtomicReference<DockRuntime> runtimeRef = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            LayoutSpec layout = LayoutBuilder.builder("product.example", 1)
                    .area(area("product:editor", ViewAreaKind.MAIN, EmptyAreaPolicy.KEEP, 0))
                    .group(group("product:editor.top", "product:editor",
                            org.netbeans.api.nbfx.layout.PaneKind.EDITOR))
                    .group(group("product:editor.bottom", "product:editor",
                            org.netbeans.api.nbfx.layout.PaneKind.EDITOR))
                    .split(SplitOrientation.VERTICAL, List.of(0.5),
                            LayoutNode.group("product:editor.top"),
                            LayoutNode.group("product:editor.bottom"))
                    .build();
            WindowComposition composition = LayoutComposition.compose(layout, List.of(
                    new WindowPane("MAIN", "Editor", PaneKind.EDITOR, "editor", true, 20)));
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            for (WindowPane pane : composition.panes()) {
                panes.put(pane.role().name(), new NbfxTabPane(pane.role(), pane.kind()));
            }
            DockRuntime runtime = new DockRuntime(composition, panes);
            assertEquals("V[0.5000](P:MAIN,L)",
                    DockTrees.format(runtime.area().tree()));
            runtimeRef.set(runtime);
            return null;
        });
        JavaFxTestSupport.onFx(() -> {
            runtimeRef.get().completeStartupLayout();
            return null;
        });
        JavaFxTestSupport.onFx(() -> {
            String tree = DockTrees.format(runtimeRef.get().area().tree());
            assertFalse("empty placeholder dropped after startup: " + tree,
                    tree.contains("L"));
            return null;
        });
    }

    private static org.netbeans.api.nbfx.layout.ViewArea area(String id, ViewAreaKind kind,
            EmptyAreaPolicy policy, int order) {
        return org.netbeans.api.nbfx.layout.ViewArea.builder(
                        org.netbeans.api.nbfx.layout.PaneRole.of(id), "Title " + id)
                .kind(kind)
                .emptyPolicy(policy)
                .order(order)
                .build();
    }

    private static DockGroupSpec group(String id, String area,
            org.netbeans.api.nbfx.layout.PaneKind kind) {
        return DockGroupSpec.builder(
                        DockGroupId.of(id), org.netbeans.api.nbfx.layout.PaneRole.of(area))
                .kind(kind)
                .build();
    }
}
