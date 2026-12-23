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
package org.netbeans.modules.nbfx.platform.nodes;

import org.netbeans.api.nbfx.views.NodeView;
import org.netbeans.api.nbfx.views.NodeViewFactory;
import org.openide.util.lookup.ServiceProvider;

/** Provides the default JavaFX NodeView renderer. */
@ServiceProvider(service = NodeViewFactory.class)
public final class DefaultNodeViewFactory implements NodeViewFactory {

    /** Creates a factory. Must be called on the JavaFX Application Thread when creating views. */
    public DefaultNodeViewFactory() {
    }

    @Override
    public NodeView create(NodeView.Kind kind) {
        return new DefaultNodeView(kind);
    }
}
