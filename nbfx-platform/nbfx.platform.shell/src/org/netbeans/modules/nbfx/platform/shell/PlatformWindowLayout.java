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

import org.netbeans.api.nbfx.views.WindowLayoutRegistration;

/**
 * The legacy platform fallback tree: the navigator left of the editor. The empty brackets mean
 * the initial divider comes from the explorer area's declared weight. The neutral layout in
 * {@link PlatformLayout} and product layouts selected through {@code Product.layoutId()} drive
 * first-run composition; this registration is read only when no layout resolves or composes.
 * Overriding this legacy {@code default} or an area weight does not change the resolved
 * {@link PlatformLayout}, whose explicit 0.3 divider is authoritative; products supply their own
 * registered layout and layout id instead.
 */
@WindowLayoutRegistration(id = "default", tree = "H[](P:NAVIGATOR,P:MAIN)")
final class PlatformWindowLayout {

    private PlatformWindowLayout() {
    }
}
