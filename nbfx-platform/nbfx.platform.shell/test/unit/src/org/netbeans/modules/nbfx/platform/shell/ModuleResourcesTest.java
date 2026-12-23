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

import java.net.URI;
import java.net.URL;
import org.junit.Test;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.modules.ModuleInfo;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Resource references resolve through the class loader of the named module. */
public class ModuleResourcesTest {

    @Test
    public void resolvesTheSamePathThroughTheOwningModule() throws Exception {
        URL first = URI.create("file:///module-a/same.css").toURL();
        URL second = URI.create("file:///module-b/same.css").toURL();
        ModuleInfo a = new TestModuleInfo("org.example.first",
                loading("same.css", first), true);
        ModuleInfo b = new TestModuleInfo("org.example.second",
                loading("same.css", second), true);

        assertEquals(first, ModuleResources.resolve(
                ResourceRef.of("org.example.first", "same.css"), Lookups.fixed(a, b)));
        assertEquals(second, ModuleResources.resolve(
                ResourceRef.of("org.example.second", "same.css"), Lookups.fixed(a, b)));
    }

    @Test
    public void missingModuleDisabledModuleAndMissingPathReturnNull() throws Exception {
        ModuleInfo enabled = new TestModuleInfo("org.example.enabled",
                loading("present.css", URI.create("file:///present.css").toURL()), true);
        ModuleInfo disabled = new TestModuleInfo("org.example.disabled",
                loading("present.css", URI.create("file:///disabled.css").toURL()), false);

        assertNull(ModuleResources.resolve(
                ResourceRef.of("org.example.missing", "present.css"), Lookups.fixed(enabled)));
        assertNull(ModuleResources.resolve(
                ResourceRef.of("org.example.disabled", "present.css"), Lookups.fixed(disabled)));
        assertNull(ModuleResources.resolve(
                ResourceRef.of("org.example.enabled", "absent.css"), Lookups.fixed(enabled)));
    }

    private static ClassLoader loading(String path, URL url) {
        return new ClassLoader(null) {
            @Override
            public URL getResource(String name) {
                return path.equals(name) ? url : null;
            }
        };
    }
}
