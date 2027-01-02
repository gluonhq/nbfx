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
package org.netbeans.api.nbfx.completion;

import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.language.ElementModifiers;
import org.netbeans.api.nbfx.language.SourceElementKind;
import org.netbeans.api.nbfx.language.SourceTypeKind;

/**
 * Describes one completion entry. Implementations should define the content for such entry
 * in a way that allows the renderer to display it in a completion list and
 * insert the appropriate text when committed.
 */
public interface CompletionItem {

    /**
     * Primary proposal label shown to users.
     *
     * @return item label
     */
    String label();

    /**
     * Text inserted into the document when this proposal is committed.
     *
     * @return insertion text
     */
    String insertText();

    /**
     * Secondary sort key applied after {@link #sortPriority()}.
     *
     * @return sort text, defaults to {@link #label()}
     */
    default String sortText() {
        return label();
    }

    /**
     * Primary sort priority value, where lower values rank first.
     *
     * @return sort priority
     */
    default int sortPriority() {
        return 0;
    }

    /**
     * Left-side text rendered in completion rows.
     *
     * @return left column text, defaults to {@link #label()}
     */
    default String leftText() {
        return label();
    }

    /**
     * Right-side text rendered in completion rows.
     *
     * @return right column text, defaults to empty
     */
    default String rightText() {
        return "";
    }

    /**
     * General semantic category used for icon/styling.
     *
     * @return item kind, defaults to {@link SourceElementKind#OTHER}
     */
    default SourceElementKind kind() {
        return SourceElementKind.OTHER;
    }

    /**
     * Detailed type hint when {@link #kind()} is {@link SourceElementKind#TYPE}.
     *
     * @return type kind, defaults to {@link SourceTypeKind#OTHER}
     */
    default SourceTypeKind typeKind() {
        return SourceTypeKind.OTHER;
    }

    /**
     * The element's neutral modifiers, for its icon and styling.
     *
     * @return the neutral modifiers, never {@code null}
     */
    default ElementModifiers modifiers() {
        return ElementModifiers.NONE;
    }

    /**
     * Rendering hint for emphasizing members.
     *
     * @return {@code true} to render emphasized text
     */
    default boolean emphasized() {
        return false;
    }

    /**
     * Whether this completion item represents a deprecated member.
     *
     * @return {@code true} when this item should be rendered as deprecated
     */
    default boolean deprecated() {
        return false;
    }

    /**
     * Fully-qualified name of the type this item inserts, or empty if nothing to import.
     *
     * @return fully-qualified type name, defaults to empty
     */
    default String qualifiedName() {
        return "";
    }

    /**
     * Minimal visual row length for width calculations.
     *
     * @return left/right text length
     */
    /**
     * The code template this proposal expands, when it is one: chosen, its text is put over
     * what was typed of its abbreviation, with its parameters to fill in, where another
     * proposal has its {@link #insertText()} inserted.
     *
     * @return the code template, or {@code null} for a proposal that is none
     * @since 1.19
     */
    default CodeTemplate codeTemplate() {
        return null;
    }

    default double length() {
        return leftText().length() + rightText().length();
    }
}

