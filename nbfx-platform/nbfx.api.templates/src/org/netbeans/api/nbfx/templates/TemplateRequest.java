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
package org.netbeans.api.nbfx.templates;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.openide.filesystems.FileObject;

/**
 * What to create: from which template, in which folder, with which name, and with what the
 * template is told besides. A request does not change: each {@code with} gives another.
 * <p>
 * A template is told a good deal without being asked - the name, the date, the user, and in a
 * project its package, licence and encoding, by whatever knows them. A parameter of the
 * request is for what only the caller knows, and comes before those.
 *
 * @since 1.0
 */
public final class TemplateRequest {

    private final Template template;
    private final FileObject folder;
    private final String name;
    private final Map<String, Object> parameters;

    private TemplateRequest(Template template, FileObject folder, String name, Map<String, Object> parameters) {
        this.template = template;
        this.folder = folder;
        this.name = name;
        this.parameters = parameters;
    }

    /**
     * A request to create from {@code template} in {@code folder}, which exists, with the name
     * the template gives when none is {@linkplain #withName set}.
     */
    public static TemplateRequest of(Template template, FileObject folder) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(folder, "folder");
        return new TemplateRequest(template, folder, "", Map.of());
    }

    /**
     * This request with the name of what is created: of a file without its extension, which is
     * the template's; of a folder, with a {@code /} for each folder inside another.
     */
    public TemplateRequest withName(String name) {
        Objects.requireNonNull(name, "name");
        return new TemplateRequest(template, folder, name.trim(), parameters);
    }

    /** This request with {@code value} given to the template under {@code key}. */
    public TemplateRequest withParameter(String key, Object value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        Map<String, Object> all = new LinkedHashMap<>(parameters);
        all.put(key, value);
        return new TemplateRequest(template, folder, name, Collections.unmodifiableMap(all));
    }

    /** The template to create from. */
    public Template template() {
        return template;
    }

    /** The folder to create in. */
    public FileObject folder() {
        return folder;
    }

    /** The name asked for, or an empty string when the template is to give it. */
    public String name() {
        return name;
    }

    /** What the template is told, by key; it cannot be changed. */
    public Map<String, Object> parameters() {
        return parameters;
    }
}
