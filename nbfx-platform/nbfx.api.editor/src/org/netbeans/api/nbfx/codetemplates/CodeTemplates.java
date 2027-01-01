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
package org.netbeans.api.nbfx.codetemplates;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * The code templates of the languages, a service of the global Lookup: what there is to expand
 * for a MIME type, and how the user wants them expanded. They are the ones of NetBeans, with
 * what the user changed over the defaults of the modules.
 */
public interface CodeTemplates {

    /**
     * The code templates of {@code mimeType}, by abbreviation.
     *
     * @param mimeType the MIME type of a language, as {@code text/x-java}
     * @return its templates; empty when it has none
     */
    List<CodeTemplate> templates(String mimeType);

    /**
     * The template of {@code mimeType} with the abbreviation {@code abbreviation}, which is
     * told by case.
     */
    default Optional<CodeTemplate> find(String mimeType, String abbreviation) {
        for (CodeTemplate template : templates(mimeType)) {
            if (template.abbreviation().equals(abbreviation)) {
                return Optional.of(template);
            }
        }
        return Optional.empty();
    }

    /** The key that expands the abbreviation before the caret. */
    /**
     * The MIME types that have code templates of their own, to list them by language.
     *
     * @return the MIME types, in the order of their names; none where they cannot be told
     * @since 1.20
     */
    default List<String> mimeTypes() {
        return List.of();
    }

    /**
     * The name of the language of a MIME type, as it is shown.
     *
     * @param mimeType the MIME type
     * @return its name, or the MIME type itself where it has none
     * @since 1.20
     */
    default String languageName(String mimeType) {
        return mimeType;
    }

    /**
     * The code templates of a MIME type itself: without those it has of the types it is made
     * of, as a POM has those of XML. They are what {@link #save} writes.
     *
     * @param mimeType the MIME type
     * @return its own templates, by abbreviation
     * @since 1.20
     */
    default List<CodeTemplate> templatesOf(String mimeType) {
        return templates(mimeType);
    }

    /**
     * Keeps the code templates of a MIME type itself: those given are the ones it has from now
     * on, in every editor, the ones left out being removed.
     *
     * @param mimeType  the MIME type
     * @param templates all its own templates
     * @throws IOException when they cannot be kept, or are not kept here
     * @since 1.20
     */
    default void save(String mimeType, List<CodeTemplate> templates) throws IOException {
        throw new IOException("Code templates are not kept here");
    }

    /**
     * Sets the key that expands an abbreviation.
     *
     * @param key the key
     * @since 1.20
     */
    default void setExpandKey(ExpandKey key) {
    }

    /**
     * Sets what is done to the text of a template once it is expanded.
     *
     * @param action what is done
     * @since 1.20
     */
    default void setOnExpand(OnExpand action) {
    }

    ExpandKey expandKey();

    /** What is done to the text of a template once it is in the document. */
    OnExpand onExpand();

    /** The keys an abbreviation can be expanded with. */
    enum ExpandKey {
        /** Tab, the default. */
        TAB,
        /** Enter. */
        ENTER,
        /** Space. */
        SPACE,
        /** Shift and Space. */
        SHIFT_SPACE
    }

    /** What is done to the text of a template once it is in the document. */
    enum OnExpand {
        /** It is formatted as the code of its language is, the default. */
        REFORMAT,
        /** Its lines are indented as the line it was asked for in. */
        REINDENT,
        /** It is left as it is written. */
        NOTHING
    }
}
