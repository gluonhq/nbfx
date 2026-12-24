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

import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.util.Lookup;

/**
 * One node in the toolkit-free explorer model: a stable identity, display metadata, optional icon,
 * child model and typed lookup. Nodes carry no Swing/FX or DataObject type; a renderer reads this
 * model and a product supplies its own nodes through {@link ChildFactory} or direct construction.
 *
 * @since 1.1
 */
public interface NodeModel extends Lookup.Provider {

    /** The stable non-null identity of this node within its explorer structure. */
    String id();

    /** The non-null user-visible display name, already localized by the provider. */
    String displayName();

    /**
     * The optional icon resource reference, or {@code null} when the node has no icon. Resolution
     * happens at the rendering boundary.
     */
    default ResourceRef icon() {
        return null;
    }

    /**
     * The child model, never {@code null}. A leaf node returns an empty model; the default is
     * {@link ChildrenModel#empty()}.
     */
    default ChildrenModel children() {
        return ChildrenModel.empty();
    }

    /** The typed lookup of this node, never {@code null}; empty by default. */
    @Override
    default Lookup getLookup() {
        return Lookup.EMPTY;
    }
}
