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

import java.net.URL;
import java.util.Objects;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.modules.ModuleInfo;
import org.openide.util.Lookup;

/** Resolves renderer resources through the class loader of the module owning them. */
final class ModuleResources {

    private ModuleResources() {
    }

    static URL resolve(ResourceRef ref, Lookup lookup) {
        Objects.requireNonNull(ref, "ref");
        Objects.requireNonNull(lookup, "lookup");
        ModuleInfo module = lookup.lookupAll(ModuleInfo.class).stream()
                .filter(candidate -> ref.module().equals(candidate.getCodeNameBase()))
                .findFirst().orElse(null);
        if (module == null || !module.isEnabled()) {
            return null;
        }
        ClassLoader loader;
        try {
            loader = module.getClassLoader();
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return loader == null ? null : loader.getResource(ref.path());
    }

    static String describe(ResourceRef ref) {
        return ref.module() + "/" + ref.path();
    }
}
