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
package org.netbeans.api.nbfx.nodes;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.openide.util.Lookup;

/**
 * The explorer selection and focus snapshot: the selected nodes in selection order, the merged
 * action lookup for that selection, and the focus owner. A context is immutable and contains no
 * toolkit or {@code Action} array; a renderer publishes it on selection/focus changes. Selected
 * nodes must have unique non-null ids, so one logical node cannot appear twice in a selection.
 *
 * @param selected     selected nodes in selection order, never {@code null}
 * @param mergedLookup merged lookup for the selection, never {@code null}
 * @param focusOwner   the node with keyboard focus, or {@code null} when no node has focus
 * @throws NullPointerException     when {@code selected}, {@code mergedLookup} or a selected node is
 *                                  {@code null}, or a selected node id is {@code null}
 * @throws IllegalArgumentException when two selected nodes share an id
 * @since 1.1
 */
public record ExplorerContext(List<NodeModel> selected, Lookup mergedLookup, NodeModel focusOwner) {

    /** Creates a context. */
    public ExplorerContext {
        Objects.requireNonNull(selected, "selected");
        selected = List.copyOf(selected);
        Set<String> ids = new HashSet<>();
        for (NodeModel node : selected) {
            Objects.requireNonNull(node, "selected node");
            String id = Objects.requireNonNull(node.id(), "selected node id");
            if (!ids.add(id)) {
                throw new IllegalArgumentException("duplicate selected node id: " + id);
            }
        }
        mergedLookup = Objects.requireNonNull(mergedLookup, "mergedLookup");
    }

    /** An empty selection with an empty lookup and no focus owner. */
    public static ExplorerContext empty() {
        return new ExplorerContext(List.of(), Lookup.EMPTY, null);
    }
}
