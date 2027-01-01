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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The templates the application has: the service New File lists them from, found in the global
 * Lookup. What it answers is metadata, read from the configuration each time it is asked, so a
 * module enabled since is seen; nothing of a template is loaded or created.
 * <p>
 * It can be asked from any thread. It reads the configuration, so a user interface asks it
 * off its own thread.
 *
 * @since 1.0
 */
public interface TemplateRegistry {

    /**
     * The categories of templates, in order, each with the categories and the templates inside
     * it. A category with no template anywhere in it is left out, and so are those that are not
     * for the user to choose from.
     */
    List<TemplateCategory> categories();

    /**
     * The categories with the templates {@code offered} accepts alone: those a project is
     * {@linkplain Template#isOfferedFor offered}, or those of use
     * {@linkplain Template#isOfferedWithoutProject() without one}.
     */
    default List<TemplateCategory> categories(Predicate<? super Template> offered) {
        Objects.requireNonNull(offered, "offered");
        List<TemplateCategory> kept = new ArrayList<>();
        for (TemplateCategory category : categories()) {
            category.filter(offered).ifPresent(kept::add);
        }
        return List.copyOf(kept);
    }

    /**
     * The template with {@code id}, the path {@link Template#id()} gives, or nothing when
     * there is none - a template kept from an earlier run, of a module that is gone.
     */
    default Optional<Template> find(String id) {
        Objects.requireNonNull(id, "id");
        for (TemplateCategory category : categories()) {
            for (Template template : category.allTemplates()) {
                if (template.id().equals(id)) {
                    return Optional.of(template);
                }
            }
        }
        return Optional.empty();
    }
}
