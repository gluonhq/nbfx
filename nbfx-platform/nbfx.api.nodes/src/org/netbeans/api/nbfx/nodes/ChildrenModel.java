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

import java.util.List;

/**
 * The children of one {@link NodeModel}. {@link #children()} returns an immutable snapshot;
 * listeners are notified when the snapshot changes. Implementations own thread affinity and
 * listener notification; the model itself is toolkit-free.
 *
 * @since 1.1
 */
public interface ChildrenModel {

    /** The current children in display order as an immutable snapshot; never {@code null}. */
    List<NodeModel> children();

    /**
     * Registers a listener notified when the children change.
     *
     * @param listener the listener, never {@code null}
     * @throws NullPointerException when {@code listener} is {@code null}
     */
    void addChangeListener(Runnable listener);

    /**
     * Removes a listener registered with {@link #addChangeListener(Runnable)}.
     *
     * @param listener the listener
     * @throws NullPointerException when {@code listener} is {@code null}
     */
    void removeChangeListener(Runnable listener);

    /** An immutable empty child model that never changes. */
    static ChildrenModel empty() {
        return EmptyChildren.INSTANCE;
    }
}
