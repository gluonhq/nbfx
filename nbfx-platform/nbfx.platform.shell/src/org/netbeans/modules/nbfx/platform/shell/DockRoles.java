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

import java.util.Locale;
import java.util.Optional;
import org.netbeans.api.nbfx.layout.PaneRole;

/**
 * Maps between the logical layout area roles used by docking API contracts and the legacy runtime
 * pane roles. Layout-backed compositions carry an explicit mapping; isolated or legacy compositions
 * fall back to the neutral editor/navigator and synthesized-id conventions.
 */
final class DockRoles {

    private DockRoles() {
    }

    static PaneRole layoutRole(org.netbeans.api.nbfx.shell.PaneRole runtimeRole) {
        if (runtimeRole == null) {
            return null;
        }
        WindowComposition composition = Docking.composition();
        if (composition != null) {
            Optional<PaneRole> mapped = composition.layoutRole(runtimeRole.name());
            if (mapped.isPresent()) {
                return mapped.get();
            }
        }
        if (runtimeRole == org.netbeans.api.nbfx.shell.PaneRole.MAIN) {
            return PaneRole.MAIN;
        }
        if (runtimeRole == org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR) {
            return PaneRole.SIDE;
        }
        return null;
    }

    static org.netbeans.api.nbfx.shell.PaneRole runtimeRole(PaneRole layoutRole) {
        if (layoutRole == null) {
            return null;
        }
        WindowComposition composition = Docking.composition();
        if (composition != null) {
            Optional<String> paneId = composition.paneForLayoutRole(layoutRole);
            if (paneId.isPresent()) {
                return org.netbeans.api.nbfx.shell.PaneRole.of(paneId.get());
            }
        }
        if (PaneRole.MAIN.equals(layoutRole) || PaneRole.CENTER.equals(layoutRole)
                || "nbfx:editor".equals(layoutRole.value())) {
            return org.netbeans.api.nbfx.shell.PaneRole.MAIN;
        }
        if (PaneRole.SIDE.equals(layoutRole) || "nbfx:explorer".equals(layoutRole.value())) {
            return org.netbeans.api.nbfx.shell.PaneRole.NAVIGATOR;
        }
        String candidate = layoutRole.value().toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9_]", "_");
        try {
            return org.netbeans.api.nbfx.shell.PaneRole.of(candidate);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
