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
package org.netbeans.api.nbfx.shell;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javafx.beans.value.ObservableValue;
import javafx.scene.image.Image;
import org.openide.util.Lookup;

/**
 * Legacy application identity and behavioral shell hooks. A product registers an implementation
 * to replace the neutral default.
 * <p>
 * When a {@link org.netbeans.api.nbfx.product.Product} is resolved, the product owns the static
 * identity: base window title, window icons, stylesheets and root style classes. The selected
 * branding still supplies the behavioral hooks {@link #titleProperty(ShellContext)},
 * {@link #minimumWidth()}, {@link #minimumHeight()}, {@link #emptyEditorText()} and
 * {@link #dispose()}; changes of a non-null live title override the base title, and a null change
 * restores it. Without a product the branding supplies the identity as well.
 *
 * @since 1.0
 */
public interface ShellBranding {

    /** The neutral application name used when no product branding is registered. */
    String DEFAULT_APPLICATION_NAME = "NetBeansFX";

    /**
     * The precedence when several brandings are registered. The highest priority wins, so a
     * product branding can replace the neutral platform default without ambiguity.
     *
     * @return the priority; the default is {@code 0}
     */
    default int priority() {
        return 0;
    }

    /** The application name, used by the default title. */
    String applicationName();

    /** The window title for {@code context}. */
    default String title(ShellContext context) {
        return applicationName();
    }

    /**
     * A live title for {@code context}, or {@code null} when the title does not change. The shell
     * sets the initial title from the product name or {@link #title(ShellContext)} and then follows
     * later changes of this property: a non-null change overrides the base title, and a null change
     * restores it. The property's initial value is not applied as a startup override.
     *
     * @param context the shell context
     * @return the observable title, or {@code null}
     */
    default ObservableValue<String> titleProperty(ShellContext context) {
        return null;
    }

    /** The window icons, or an empty list for the platform default. */
    default List<Image> icons() {
        return List.of();
    }

    /** The minimum window width, or {@code 0} for no minimum. */
    default double minimumWidth() {
        return 0;
    }

    /** The minimum window height, or {@code 0} for no minimum. */
    default double minimumHeight() {
        return 0;
    }

    /** Style classes added to the shell root. */
    default List<String> rootStyleClasses() {
        return List.of();
    }

    /** Stylesheets added to the shell scene. */
    default List<String> sceneStylesheets() {
        return List.of();
    }

    /**
     * Text shown in an empty editor pane, or {@code null} to use the platform default. A product
     * can use this to invite the user to open its own kind of view instead of a file.
     */
    default String emptyEditorText() {
        return null;
    }

    /** Releases any listeners held by this branding. */
    default void dispose() {
    }

    /**
     * Selects the branding with the highest priority; equal priorities are ordered by class name so
     * the result is deterministic.
     *
     * @param lookup the shell lookup
     * @return the selected branding, or empty
     */
    static Optional<ShellBranding> select(Lookup lookup) {
        return lookup.lookupAll(ShellBranding.class).stream()
                .map(branding -> (ShellBranding) branding)
                .max(Comparator.comparingInt(ShellBranding::priority)
                        .thenComparing(branding -> branding.getClass().getName()));
    }
}
