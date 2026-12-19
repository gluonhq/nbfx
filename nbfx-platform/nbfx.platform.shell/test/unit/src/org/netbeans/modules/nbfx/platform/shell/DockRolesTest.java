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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.PaneRole;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.netbeans.spi.nbfx.shell.WindowPane;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Mapping between logical docking areas and the legacy runtime pane roles. */
public class DockRolesTest {

    @Test
    public void mapsLayoutBackedAndLegacyRoles() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(org.netbeans.api.nbfx.shell.PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR);
            NbfxTabPane right = new NbfxTabPane(
                    org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_RIGHT"));
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            panes.put("MAIN", main);
            panes.put("NAVIGATOR", navigator);
            panes.put("PRODUCT_RIGHT", right);
            WindowComposition layoutBacked = new WindowComposition(List.of(
                    new WindowPane("NAVIGATOR", "Navigator",
                            org.netbeans.api.nbfx.views.PaneKind.VIEW, "explorer", false, 10),
                    new WindowPane("MAIN", "Editor",
                            org.netbeans.api.nbfx.views.PaneKind.EDITOR, "editor", true, 20),
                    new WindowPane("PRODUCT_RIGHT", "Right",
                            org.netbeans.api.nbfx.views.PaneKind.VIEW, "product:right", false, 30)),
                    null,
                    Map.of("NAVIGATOR", PaneRole.of("nbfx:explorer"),
                            "MAIN", PaneRole.MAIN,
                            "PRODUCT_RIGHT", PaneRole.of("product:right")));
            try {
                Docking.create(layoutBacked, panes);
                assertEquals(PaneRole.of("nbfx:explorer"),
                        DockRoles.layoutRole(org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR));
                assertEquals(PaneRole.of("product:right"),
                        DockRoles.layoutRole(
                                org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_RIGHT")));
                assertEquals(org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_RIGHT"),
                        DockRoles.runtimeRole(PaneRole.of("product:right")));
                assertEquals(org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR,
                        DockRoles.runtimeRole(PaneRole.of("nbfx:explorer")));

                Docking.runtime().dispose();
                Docking.create(new WindowComposition(List.of(), null), panes);
                assertEquals(PaneRole.MAIN,
                        DockRoles.layoutRole(org.netbeans.api.nbfx.shell.PaneRole.MAIN));
                assertEquals(PaneRole.SIDE,
                        DockRoles.layoutRole(org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR));
                assertNull(DockRoles.layoutRole(
                        org.netbeans.api.nbfx.shell.PaneRole.DETACHED));
                assertNull(DockRoles.layoutRole(
                        org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_RIGHT")));
                assertEquals(org.netbeans.api.nbfx.shell.PaneRole.MAIN,
                        DockRoles.runtimeRole(PaneRole.MAIN));
                assertEquals(org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR,
                        DockRoles.runtimeRole(PaneRole.SIDE));
                assertEquals(org.netbeans.api.nbfx.shell.PaneRole.of("PRODUCT_RIGHT"),
                        DockRoles.runtimeRole(PaneRole.of("product:right")));
            } finally {
                if (Docking.runtime() != null) {
                    Docking.runtime().dispose();
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
                NbfxTabPane.unregister(right);
            }
            return null;
        });
    }
}
