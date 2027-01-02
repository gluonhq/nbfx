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

import javafx.scene.Node;

/**
 * One page of a {@link Wizard}: a title, a JavaFX component, and whether the input is valid.
 *
 * @since 1.1
 */
public interface WizardPanel {

    /** The page title, shown above the component. */
    String getTitle();

    /** The page's JavaFX component. Called once, on the JavaFX Application Thread. */
    Node getComponent();

    /** Whether the page's input is currently valid; the wizard gates Next/Finish on it. */
    default boolean isValid() {
        return true;
    }

    /**
     * Gives the page what to run when its input changed: when {@link #isValid()},
     * {@link #getMessage()} or, for a page others depend on, the {@linkplain Wizard#getPages()
     * pages} of its wizard may answer differently. The wizard then asks them again, and its
     * buttons follow what is typed. A page that never runs it is asked when it is shown, and
     * not again while it is.
     * <p>
     * Called once, on the JavaFX Application Thread, before the page is shown; {@code listener}
     * is run on that thread. Nothing by default.
     *
     * @since 1.2
     */
    default void setChangeListener(Runnable listener) {
    }

    /**
     * What the page has to say about its input as it is: why it is not valid, a warning, a
     * hint, or {@code null} for nothing, which is the default. It is shown under the page.
     *
     * @since 1.2
     */
    default WizardMessage getMessage() {
        return null;
    }

    /**
     * Whether the wizard can finish from this page, when its input is valid. A page that only
     * chooses what the following ones ask says no, and Finish waits for one of them. Yes by
     * default.
     *
     * @since 1.2
     */
    default boolean isFinishable() {
        return true;
    }

    /**
     * The control of the page that has the focus when the page is shown, or {@code null}, the
     * default, to leave it where it falls. The text of a text field is selected, for the user
     * to type over.
     *
     * @since 1.2
     */
    default Node getInitialFocus() {
        return null;
    }
}
