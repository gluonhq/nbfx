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
package org.netbeans.api.nbfx.wizard;

import java.util.List;

/**
 * A JavaFX wizard: an ordered list of pages the user fills in, and the action that runs when they
 * press Finish.
 * <p>
 * Wizards are registered with {@code @WizardRegistration} and discovered through
 * {@link WizardRegistry}. A wizard is created fresh for every open; do not use instance fields to
 * carry state from one open to the next.
 *
 * @since 1.1
 */
public interface Wizard {

    /** The stable identifier of the wizard; must match the id used in {@code @WizardRegistration}. */
    String getId();

    /** The wizard's display name, used as the dialog title. */
    String getDisplayName();

    /** The name of the icon resource shown for the wizard, or an empty string. */
    default String getIconName() {
        return "";
    }

    /** The category the wizard belongs to (for example {@code "Project"} or {@code "File"}). */
    default String getCategory() {
        return "";
    }

    /**
     * The wizard's pages, in order; must not be empty.
     * <p>
     * It is asked again whenever the page shown {@linkplain WizardPanel#setChangeListener says
     * its input changed}, so the pages after that one may depend on what it chose: a page that
     * chooses a kind of file is followed by the page of that kind. The pages up to the one
     * shown stay the ones they were, and a page that is still part of the wizard is the same
     * object each time.
     */
    List<WizardPanel> getPages();

    /**
     * The names of the steps of the wizard, listed beside its pages with the one of the page
     * shown set apart. By default the titles of the {@linkplain #getPages() pages}. A wizard
     * whose later pages are not known yet names what it can: the first step, and a last one
     * that says more is to come.
     * <p>
     * Asked whenever the pages are; the step of a page is the one at its place among them.
     *
     * @since 1.2
     */
    default List<String> getSteps() {
        return getPages().stream().map(WizardPanel::getTitle).toList();
    }

    /** Performs the wizard's action, after the user presses Finish. Called on the JavaFX thread. */
    void finish();
}
