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
package org.netbeans.api.nbfx.views;

import org.openide.util.Lookup;

/**
 * Platform service creating {@link NodeView}s. The JavaFX renderer lives in the platform
 * implementation module and is discovered through {@link #defaultFactory()}; products use the
 * public {@link NodeView} contract and never import platform control classes.
 *
 * @since 1.14
 */
public interface NodeViewFactory {

    /** Creates a view of {@code kind}; must be called on the JavaFX Application Thread. */
    NodeView create(NodeView.Kind kind);

    /** The registered factory service. */
    static NodeViewFactory defaultFactory() {
        NodeViewFactory factory = Lookup.getDefault().lookup(NodeViewFactory.class);
        if (factory == null) {
            throw new IllegalStateException("No NodeViewFactory service is available");
        }
        return factory;
    }
}
