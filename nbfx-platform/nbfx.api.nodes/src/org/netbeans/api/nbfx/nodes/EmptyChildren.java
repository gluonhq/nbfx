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

/** Immutable empty {@link ChildrenModel} shared by leaves. */
final class EmptyChildren implements ChildrenModel {

    static final EmptyChildren INSTANCE = new EmptyChildren();

    private EmptyChildren() {
    }

    @Override
    public List<NodeModel> children() {
        return List.of();
    }

    @Override
    public void addChangeListener(Runnable listener) {
        if (listener == null) {
            throw new NullPointerException("listener");
        }
    }

    @Override
    public void removeChangeListener(Runnable listener) {
        if (listener == null) {
            throw new NullPointerException("listener");
        }
    }
}
