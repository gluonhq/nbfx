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
package org.netbeans.modules.nbfx.platform.options;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.netbeans.api.nbfx.options.OptionsPanelController;

/**
 * A registered options panel: the id and metadata from the generated layer entry plus the panel
 * implementation.
 *
 * @param id          the panel id (the layer file's base name)
 * @param displayName the display name
 * @param position    the position among the panels
 * @param panel       the panel
 * @param subPanels   the panels registered under this one, shown as its tabs; none for most
 * @since 1.0
 */
record OptionsPanelEntry(String id, String displayName, int position,
        OptionsPanelController panel, List<OptionsPanelEntry> subPanels) {

    public OptionsPanelEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(panel, "panel");
        subPanels = List.copyOf(subPanels);
    }

    /** A panel with none under it. */
    OptionsPanelEntry(String id, String displayName, int position, OptionsPanelController panel) {
        this(id, displayName, position, panel, List.of());
    }

    /** This panel and those under it: all that is loaded, applied and cancelled with it. */
    List<OptionsPanelEntry> withSubPanels() {
        List<OptionsPanelEntry> all = new ArrayList<>();
        all.add(this);
        all.addAll(subPanels);
        return all;
    }
}
