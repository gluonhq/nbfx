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

import java.util.Collection;
import java.util.Objects;
import java.util.Set;

/**
 * What a template says of itself: what New File lists, and what a {@link TemplateCreator}
 * creates from. It is metadata alone, read from the configuration without loading anything of
 * the module that registered the template.
 * <p>
 * A template names the kinds of thing it is ({@code java-classes}, {@code simple-files}...),
 * and a project names the kinds it has a use for: {@link #isOfferedFor} is how the two meet.
 *
 * @param id              the path of the template in the configuration, as
 *                        {@code Templates/Classes/Class.java}: what names it wherever it is kept
 * @param displayName     its name for the user
 * @param icon            the address of its icon, or an empty string
 * @param description     the address of the page that describes it, or an empty string
 * @param kinds           the kinds it declares; none for a template every project is offered
 * @param requiresProject whether it is only of use in a project
 * @param targetName      the name it proposes for what is created, or an empty string
 * @param folder          whether it creates a folder and not a file
 * @since 1.0
 */
public record Template(String id, String displayName, String icon, String description,
        Set<String> kinds, boolean requiresProject, String targetName, boolean folder) {

    /** Creates the metadata of a template. */
    public Template {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(icon, "icon");
        Objects.requireNonNull(description, "description");
        kinds = Set.copyOf(kinds);
        Objects.requireNonNull(targetName, "targetName");
    }

    /**
     * The name of the template without its folder and its extension: {@code Class} for
     * {@code Templates/Classes/Class.java}.
     */
    public String name() {
        String file = fileName();
        int dot = folder ? -1 : file.lastIndexOf('.');
        return dot <= 0 ? file : file.substring(0, dot);
    }

    /**
     * The extension of the files it creates, without the dot: {@code java} for
     * {@code Templates/Classes/Class.java}, and an empty string for a folder or a template
     * that has none.
     */
    public String extension() {
        String file = fileName();
        int dot = folder ? -1 : file.lastIndexOf('.');
        return dot <= 0 ? "" : file.substring(dot + 1);
    }

    /**
     * Whether a project that has a use for the kinds {@code recommended} is offered this
     * template: when it declares one of them, when it declares none, or when the project
     * names none and so takes them all.
     */
    public boolean isOfferedFor(Collection<String> recommended) {
        if (recommended.isEmpty() || kinds.isEmpty()) {
            return true;
        }
        for (String kind : recommended) {
            if (kinds.contains(kind)) {
                return true;
            }
        }
        return false;
    }

    /** Whether it is offered where there is no project: when it does not require one. */
    public boolean isOfferedWithoutProject() {
        return !requiresProject;
    }

    private String fileName() {
        return id.substring(id.lastIndexOf('/') + 1);
    }
}
