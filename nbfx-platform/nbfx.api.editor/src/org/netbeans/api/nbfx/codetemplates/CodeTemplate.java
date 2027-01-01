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

import java.util.List;

/**
 * A code template: an abbreviation the editor expands into a text with places to fill in, as
 * {@code sout} into {@code System.out.println("|");}.
 *
 * @param abbreviation what is typed to ask for it
 * @param description  what it is for, as the user is told; empty when it has none. It may be
 *                     marked up as NetBeans marks it up ({@code <b>}), and is no plain text then
 * @param text         the text it expands to, with its parameters as they are written:
 *                     see {@link CodeTemplateText}
 * @param contexts     where it fits, in the words of its language (for Java the kinds of tree
 *                     the caret is in: {@code BLOCK}, {@code CLASS}); empty when it fits anywhere
 */
public record CodeTemplate(String abbreviation, String description, String text, List<String> contexts) {

    /** Creates a code template. */
    public CodeTemplate {
        if (abbreviation == null || abbreviation.isEmpty()) {
            throw new IllegalArgumentException("A code template has an abbreviation");
        }
        description = description == null ? "" : description;
        text = text == null ? "" : text;
        contexts = contexts == null ? List.of() : List.copyOf(contexts);
    }

    /** The text of this template, read: what is written as it is and the parameters between. */
    public CodeTemplateText parsed() {
        return CodeTemplateText.parse(text);
    }

    /** Whether this template fits in {@code context}: it names it, or names none. */
    public boolean fitsIn(String context) {
        return contexts.isEmpty() || contexts.contains(context);
    }
}
