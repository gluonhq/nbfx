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
package org.netbeans.modules.nbfx.platform.theme.impl;

import java.net.URI;
import java.net.URL;
import java.util.Set;
import org.junit.Test;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.openide.modules.Dependency;
import org.openide.modules.ModuleInfo;
import org.openide.modules.SpecificationVersion;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Theme resource references resolve through the module owning the resource. */
public class ThemeResourcesTest {

    @Test
    public void builtInThemeResourcesUseTheThemeModule() {
        URL dark = NbfxTheme.class.getResource("themes/dark.css");
        assertEquals(dark, ThemeResources.resolve(
                ResourceRef.of(ThemeResources.MODULE,
                        "org/netbeans/modules/nbfx/platform/theme/themes/dark.css"),
                Lookup.EMPTY));
    }

    @Test
    public void externalResourcesResolveThroughTheOwningModule() throws Exception {
        URL first = URI.create("file:///theme-a/same.css").toURL();
        URL second = URI.create("file:///theme-b/same.css").toURL();
        ModuleInfo a = new TestModuleInfo("org.example.theme-a",
                loading("same.css", first), true);
        ModuleInfo b = new TestModuleInfo("org.example.theme-b",
                loading("same.css", second), true);
        Lookup lookup = Lookups.fixed(a, b);
        assertEquals(first, ThemeResources.resolve(
                ResourceRef.of("org.example.theme-a", "same.css"), lookup));
        assertEquals(second, ThemeResources.resolve(
                ResourceRef.of("org.example.theme-b", "same.css"), lookup));
        assertNull(ThemeResources.resolve(
                ResourceRef.of("org.example.missing", "same.css"), lookup));
        ModuleInfo disabled = new TestModuleInfo("org.example.disabled",
                loading("same.css", first), false);
        assertNull(ThemeResources.resolve(
                ResourceRef.of("org.example.disabled", "same.css"), Lookups.fixed(disabled)));
    }

    private static ClassLoader loading(String path, URL url) {
        return new ClassLoader(null) {
            @Override
            public URL getResource(String name) {
                return path.equals(name) ? url : null;
            }
        };
    }

    private static final class TestModuleInfo extends ModuleInfo {

        private final String codeName;
        private final ClassLoader loader;
        private final boolean enabled;

        TestModuleInfo(String codeName, ClassLoader loader, boolean enabled) {
            this.codeName = codeName;
            this.loader = loader;
            this.enabled = enabled;
        }

        @Override
        public String getCodeNameBase() {
            return codeName;
        }

        @Override
        public int getCodeNameRelease() {
            return -1;
        }

        @Override
        public String getCodeName() {
            return codeName;
        }

        @Override
        public SpecificationVersion getSpecificationVersion() {
            return null;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public Object getAttribute(String attr) {
            return null;
        }

        @Override
        public Object getLocalizedAttribute(String attr) {
            return null;
        }

        @Override
        public Set<Dependency> getDependencies() {
            return Set.of();
        }

        @Override
        public boolean owns(Class<?> clazz) {
            return false;
        }

        @Override
        public ClassLoader getClassLoader() {
            if (!enabled) {
                throw new IllegalArgumentException("module is disabled");
            }
            return loader;
        }
    }
}
