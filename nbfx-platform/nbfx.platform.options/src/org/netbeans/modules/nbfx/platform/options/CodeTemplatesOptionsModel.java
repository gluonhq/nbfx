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
package org.netbeans.modules.nbfx.platform.options;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;

/**
 * The code templates as the options have them while they are changed: a copy of those of each
 * language looked at, written back for the languages changed when the options are applied, and
 * dropped when they are not.
 */
final class CodeTemplatesOptionsModel {

    /** A code template being changed. */
    static final class Row {
        String abbreviation;
        String text;
        String description;
        /** The contexts as they are typed: with commas between. */
        String contexts;

        Row(String abbreviation, String text, String description, String contexts) {
            this.abbreviation = abbreviation;
            this.text = text;
            this.description = description;
            this.contexts = contexts;
        }

        /** The text on one line, for a list. */
        String line() {
            return text.strip().replaceAll("\\s+", " ");
        }
    }

    /** What keeps the templates of a language from being written. */
    enum Kind {
        BLANK,
        SPACES,
        DUPLICATE
    }

    /**
     * What is wrong, and where.
     *
     * @param kind         what
     * @param mimeType     the language
     * @param abbreviation the abbreviation, empty for one that is missing
     */
    record Problem(Kind kind, String mimeType, String abbreviation) {
    }

    private final CodeTemplates service;
    private final Map<String, List<Row>> rows = new LinkedHashMap<>();
    private final Set<String> changed = new LinkedHashSet<>();
    private CodeTemplates.ExpandKey expandKey;
    private CodeTemplates.OnExpand onExpand;

    CodeTemplatesOptionsModel(CodeTemplates service) {
        this.service = service;
        load();
    }

    /** Takes everything as it is kept: what was changed and not applied is dropped. */
    void load() {
        rows.clear();
        changed.clear();
        expandKey = service.expandKey();
        onExpand = service.onExpand();
    }

    List<String> languages() {
        return service.mimeTypes();
    }

    String languageName(String mimeType) {
        return service.languageName(mimeType);
    }

    /** The templates of a language, to be changed in place; {@link #changed} is told when they are. */
    List<Row> rows(String mimeType) {
        return rows.computeIfAbsent(mimeType, type -> {
            List<Row> copy = new ArrayList<>();
            for (CodeTemplate template : service.templatesOf(type)) {
                copy.add(new Row(template.abbreviation(), template.text(), template.description(),
                        String.join(", ", template.contexts())));
            }
            return copy;
        });
    }

    /** Adds a template to a language, with an abbreviation none of its templates has. */
    Row add(String mimeType) {
        List<Row> all = rows(mimeType);
        Set<String> taken = new HashSet<>();
        all.forEach(row -> taken.add(row.abbreviation));
        String abbreviation = "new";
        for (int i = 1; taken.contains(abbreviation); i++) {
            abbreviation = "new" + i;
        }
        Row row = new Row(abbreviation, "${cursor}", "", "");
        all.add(row);
        changed.add(mimeType);
        return row;
    }

    void remove(String mimeType, Row row) {
        if (rows(mimeType).remove(row)) {
            changed.add(mimeType);
        }
    }

    /** Tells that a template of {@code mimeType} was changed. */
    void changed(String mimeType) {
        changed.add(mimeType);
    }

    boolean isChanged() {
        return !changed.isEmpty() || expandKey != service.expandKey() || onExpand != service.onExpand();
    }

    CodeTemplates.ExpandKey expandKey() {
        return expandKey;
    }

    void setExpandKey(CodeTemplates.ExpandKey key) {
        expandKey = key;
    }

    CodeTemplates.OnExpand onExpand() {
        return onExpand;
    }

    void setOnExpand(CodeTemplates.OnExpand action) {
        onExpand = action;
    }

    /** The first thing wrong in the languages changed; {@code null} when they can be written. */
    Problem problem() {
        for (String mimeType : changed) {
            Set<String> seen = new HashSet<>();
            for (Row row : rows(mimeType)) {
                String abbreviation = row.abbreviation == null ? "" : row.abbreviation;
                if (abbreviation.isEmpty()) {
                    return new Problem(Kind.BLANK, mimeType, "");
                }
                // An abbreviation is what is typed before the key: of what a name is made of.
                if (!abbreviation.chars().allMatch(Character::isJavaIdentifierPart)) {
                    return new Problem(Kind.SPACES, mimeType, abbreviation);
                }
                if (!seen.add(abbreviation)) {
                    return new Problem(Kind.DUPLICATE, mimeType, abbreviation);
                }
            }
        }
        return null;
    }

    /**
     * Writes the templates of the languages changed, and the key and what is done on expanding
     * when they were set. Nothing is written while something is wrong.
     */
    void apply() throws IOException {
        if (problem() != null) {
            return;
        }
        for (String mimeType : List.copyOf(changed)) {
            List<CodeTemplate> templates = new ArrayList<>();
            for (Row row : rows(mimeType)) {
                templates.add(new CodeTemplate(row.abbreviation, row.description.strip(), row.text,
                        contexts(row.contexts)));
            }
            service.save(mimeType, templates);
            changed.remove(mimeType);
        }
        if (expandKey != service.expandKey()) {
            service.setExpandKey(expandKey);
        }
        if (onExpand != service.onExpand()) {
            service.setOnExpand(onExpand);
        }
    }

    /** The contexts typed, one by one. */
    static List<String> contexts(String typed) {
        List<String> contexts = new ArrayList<>();
        for (String context : typed.split("[,\\s]+")) {
            if (!context.isEmpty()) {
                contexts.add(context);
            }
        }
        return contexts;
    }
}
