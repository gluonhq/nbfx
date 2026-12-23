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

import java.util.Set;
import org.openide.modules.Dependency;
import org.openide.modules.ModuleInfo;
import org.openide.modules.SpecificationVersion;

/** Minimal module metadata for resource-resolution tests. */
final class TestModuleInfo extends ModuleInfo {

    private final String codeName;
    private final ClassLoader loader;
    private final boolean enabled;

    TestModuleInfo(String codeName, ClassLoader loader) {
        this(codeName, loader, true);
    }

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
