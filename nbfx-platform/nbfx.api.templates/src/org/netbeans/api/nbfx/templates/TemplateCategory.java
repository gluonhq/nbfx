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
 * A group of templates, as New File shows them: Java, XML, Other. Its categories and its
 * templates are in the order they are to be shown in.
 *
 * @param id          the path of the category in the configuration, as {@code Templates/Classes}
 * @param displayName its name for the user
 * @param categories  the categories inside it
 * @param templates   its own templates, without those of the categories inside it
 * @since 1.0
 */
public record TemplateCategory(String id, String displayName, List<TemplateCategory> categories,
        List<Template> templates) {

    /** Creates a category. */
    public TemplateCategory {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        categories = List.copyOf(categories);
        templates = List.copyOf(templates);
    }

    /** Its templates and those of the categories inside it, in order. */
    public List<Template> allTemplates() {
        List<Template> all = new ArrayList<>(templates);
        for (TemplateCategory category : categories) {
            all.addAll(category.allTemplates());
        }
        return List.copyOf(all);
    }

    /**
     * This category with the templates {@code offered} accepts alone, and without the
     * categories that are left with none; nothing when it is left with none itself.
     */
    public Optional<TemplateCategory> filter(Predicate<? super Template> offered) {
        List<Template> kept = templates.stream().filter(offered).toList();
        List<TemplateCategory> inside = new ArrayList<>();
        for (TemplateCategory category : categories) {
            category.filter(offered).ifPresent(inside::add);
        }
        return kept.isEmpty() && inside.isEmpty()
                ? Optional.empty()
                : Optional.of(new TemplateCategory(id, displayName, inside, kept));
    }
}
