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
import java.util.Map;
import java.util.Optional;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupSpec;
import org.netbeans.api.nbfx.layout.EmptyAreaPolicy;
import org.netbeans.api.nbfx.layout.LayoutBuilder;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutSpec;
import org.netbeans.api.nbfx.layout.PaneKind;
import org.netbeans.api.nbfx.layout.PaneRole;
import org.netbeans.api.nbfx.layout.ViewArea;
import org.netbeans.api.nbfx.layout.ViewAreaKind;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductProvider;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

/** Product layout selection and the legacy runtime fallback. */
public class WindowCompositionResolverTest {

    @Test
    public void resolvesNeutralLayoutWithoutProduct() {
        List<String> requested = new ArrayList<>();
        Map<String, LayoutSpec> layouts = Map.of("default", layout("default", 0.4));

        WindowComposition composition = WindowCompositionResolver.resolve(Lookup.EMPTY, id -> {
            requested.add(id);
            return Optional.ofNullable(layouts.get(id));
        });

        assertEquals(List.of("default"), requested);
        assertEquals("H[0.4000](P:NAVIGATOR,P:MAIN)",
                DockTrees.format(composition.tree()));
    }

    @Test
    public void resolvesProductLayoutById() {
        List<String> requested = new ArrayList<>();
        Map<String, LayoutSpec> layouts = Map.of(
                "product.example", layout("product.example", 0.25),
                "default", layout("default", 0.4));

        WindowComposition composition = WindowCompositionResolver.resolve(
                Lookups.singleton(productProvider("product.example")), id -> {
                    requested.add(id);
                    return Optional.ofNullable(layouts.get(id));
                });

        assertEquals(List.of("product.example"), requested);
        assertEquals("H[0.2500](P:NAVIGATOR,P:MAIN)",
                DockTrees.format(composition.tree()));
    }

    @Test
    public void missingProductLayoutFallsBackToNeutralLayout() {
        List<String> requested = new ArrayList<>();
        Map<String, LayoutSpec> layouts = Map.of("default", layout("default", 0.4));

        WindowComposition composition = WindowCompositionResolver.resolve(
                Lookups.singleton(productProvider("product.missing")), id -> {
                    requested.add(id);
                    return Optional.ofNullable(layouts.get(id));
                });

        assertEquals(List.of("product.missing", "default"), requested);
        assertEquals("H[0.4000](P:NAVIGATOR,P:MAIN)",
                DockTrees.format(composition.tree()));
    }

    @Test
    public void fallsBackToLegacyCompositionWhenNoLayoutApplies() {
        WindowComposition composition = WindowCompositionResolver.resolve(
                Lookup.EMPTY, id -> Optional.empty());

        assertNotNull(composition.tree());
        assertEquals("H[0.3000](P:NAVIGATOR,P:MAIN)",
                DockTrees.format(composition.tree()));
        assertEquals(WindowPaneRegistry.discover(), composition.panes());
    }

    @Test
    public void fallsBackToLegacyCompositionWhenSelectedLayoutCannotCompose() {
        LayoutSpec unsupported = LayoutBuilder.builder("product.unsupported", 1)
                .area(ViewArea.builder(PaneRole.of("product:side"), "Side")
                        .kind(ViewAreaKind.CUSTOM)
                        .emptyPolicy(EmptyAreaPolicy.HIDE)
                        .order(0)
                        .build())
                .group(DockGroupSpec.builder(
                                org.netbeans.api.nbfx.layout.DockGroupId.of("product:side.main"),
                                PaneRole.of("product:side"))
                        .kind(PaneKind.EDITOR)
                        .build())
                .root(LayoutNode.group("product:side.main"))
                .build();

        WindowComposition composition = WindowCompositionResolver.resolve(Lookup.EMPTY,
                id -> "default".equals(id) ? Optional.of(unsupported) : Optional.empty());

        assertEquals("H[0.3000](P:NAVIGATOR,P:MAIN)",
                DockTrees.format(composition.tree()));
    }

    @Test
    public void duplicateProductProvidersFail() {
        assertThrows(IllegalStateException.class, () -> WindowCompositionResolver.resolve(
                Lookups.fixed(productProvider("product.one"), productProvider("product.two")),
                id -> Optional.empty()));
    }

    private static LayoutSpec layout(String id, double divider) {
        ViewArea side = ViewArea.builder(PaneRole.of("nbfx:explorer"), "Navigator")
                .kind(ViewAreaKind.SIDE)
                .emptyPolicy(EmptyAreaPolicy.HIDE)
                .order(0)
                .build();
        ViewArea main = ViewArea.builder(PaneRole.of("nbfx:editor"), "Editor")
                .kind(ViewAreaKind.MAIN)
                .emptyPolicy(EmptyAreaPolicy.KEEP)
                .order(1)
                .build();
        return LayoutBuilder.builder(id, 1)
                .area(side)
                .area(main)
                .group(DockGroupSpec.builder(
                                org.netbeans.api.nbfx.layout.DockGroupId.of("nbfx:explorer.main"),
                                PaneRole.of("nbfx:explorer"))
                        .kind(PaneKind.VIEW)
                        .build())
                .group(DockGroupSpec.builder(
                                org.netbeans.api.nbfx.layout.DockGroupId.of("nbfx:editor.main"),
                                PaneRole.of("nbfx:editor"))
                        .kind(PaneKind.EDITOR)
                        .build())
                .split(org.netbeans.api.nbfx.layout.SplitOrientation.HORIZONTAL,
                        List.of(divider),
                        LayoutNode.group("nbfx:explorer.main"),
                        LayoutNode.group("nbfx:editor.main"))
                .build();
    }

    private static ProductProvider productProvider(String layoutId) {
        Product product = new Product(
                new ProductIdentity("example", "Example", "1.0", null, null, null, null),
                new ProductIcons(List.of(), null, List.of()),
                new ProductStyle(List.of(), List.of(), List.of()),
                "theme.default", layoutId, "shell.default", "product:chrome",
                List.of(), new AboutInfo("", List.of(), List.of(), null));
        return () -> product;
    }
}
