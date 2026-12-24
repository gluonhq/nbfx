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

import java.util.Objects;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.util.Lookup;

/**
 * A simple immutable {@link NodeModel} holding id, display name, optional icon, child model and
 * lookup. Convenience for headless models and tests; products may implement {@link NodeModel}
 * directly when nodes need custom behavior.
 *
 * @since 1.1
 */
public final class SimpleNodeModel implements NodeModel {

    private final String id;
    private final String displayName;
    private final ResourceRef icon;
    private final ChildrenModel children;
    private final Lookup lookup;

    /**
     * Creates a leaf node with an empty lookup and no icon or children.
     *
     * @param id stable non-blank node id
     * @param displayName non-blank user-visible name
     * @throws NullPointerException when {@code id} or {@code displayName} is {@code null}
     * @throws IllegalArgumentException when {@code id} or {@code displayName} is blank
     */
    public SimpleNodeModel(String id, String displayName) {
        this(id, displayName, null, ChildrenModel.empty(), Lookup.EMPTY);
    }

    /**
     * Creates a node with explicit metadata. A {@code null} children model means
     * {@link ChildrenModel#empty()}, and a {@code null} lookup means {@link Lookup#EMPTY}. The
     * icon is optional.
     *
     * @param id stable non-blank node id
     * @param displayName non-blank user-visible name
     * @param icon optional resource icon
     * @param children child model, or {@code null} for empty children
     * @param lookup typed node lookup, or {@code null} for an empty lookup
     * @throws NullPointerException when {@code id} or {@code displayName} is {@code null}
     * @throws IllegalArgumentException when {@code id} or {@code displayName} is blank
     */
    public SimpleNodeModel(String id, String displayName, ResourceRef icon,
            ChildrenModel children, Lookup lookup) {
        id = Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        displayName = Objects.requireNonNull(displayName, "displayName");
        if (displayName.isBlank()) {
            throw new IllegalArgumentException("displayName must not be blank");
        }
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.children = children == null ? ChildrenModel.empty() : children;
        this.lookup = lookup == null ? Lookup.EMPTY : lookup;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public ResourceRef icon() {
        return icon;
    }

    @Override
    public ChildrenModel children() {
        return children;
    }

    @Override
    public Lookup getLookup() {
        return lookup;
    }
}
