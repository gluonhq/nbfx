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

import java.net.URL;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.modules.ModuleInfo;
import org.openide.util.Lookup;

/**
 * Resolves {@link ResourceRef}s through the class loader of the module that owns the resource.
 * A module that is absent, disabled or does not contain the path is reported and skipped.
 */
final class ModuleResources {

    private static final Logger LOG = Logger.getLogger(ModuleResources.class.getName());

    private ModuleResources() {
    }

    static URL resolve(ResourceRef ref) {
        return resolve(ref, Lookup.getDefault());
    }

    static URL resolve(ResourceRef ref, Lookup lookup) {
        Objects.requireNonNull(ref, "ref");
        Objects.requireNonNull(lookup, "lookup");
        ModuleInfo module = lookup.lookupAll(ModuleInfo.class).stream()
                .filter(candidate -> ref.module().equals(candidate.getCodeNameBase()))
                .findFirst().orElse(null);
        if (module == null) {
            LOG.warning(() -> "Module not found for resource " + describe(ref));
            return null;
        }
        ClassLoader loader;
        try {
            if (!module.isEnabled()) {
                LOG.warning(() -> "Module is disabled for resource " + describe(ref));
                return null;
            }
            loader = module.getClassLoader();
        } catch (IllegalArgumentException ex) {
            LOG.log(Level.WARNING, "Cannot access module class loader for " + describe(ref), ex);
            return null;
        }
        URL url = loader == null ? null : loader.getResource(ref.path());
        if (url == null) {
            LOG.warning(() -> "Resource not found in module " + describe(ref));
        }
        return url;
    }

    static String describe(ResourceRef ref) {
        return ref.module() + "/" + ref.path();
    }
}
