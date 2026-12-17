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
package org.netbeans.api.nbfx.editor;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;

/**
 * Shared, observable view/editor preferences that holds global user-facing display settings that apply to
 * every editor.
 */
public interface EditorSettings {

    /**
     * Whether line numbers are shown in the gutter of every code editor.
     *
     * @return the observable, writable "show line numbers" property
     */
    BooleanProperty showLineNumbers();

    /**
     * Whether the breadcrumbs bar is shown at the bottom of every code editor.
     *
     * @return the observable, writable "show breadcrumbs" property
     */
    BooleanProperty showBreadcrumbs();

    /** The indentation of a text that does not tell its own, in spaces, until the user sets one. */
    int DEFAULT_INDENTATION = 4;

    /** The least and the most spaces the indentation can be set to. */
    int MIN_INDENTATION = 1;
    int MAX_INDENTATION = 8;

    /**
     * The step of indentation, in spaces, of a text that does not tell its own: what its lines
     * are shifted by (Source &#9656; Shift Left and Shift Right) where no line of it is further
     * in than the one before it - a new file, a flat one. A text that is indented is shifted by
     * its own step, whatever this is, and a line that starts with a tab by a tab. Between
     * {@link #MIN_INDENTATION} and {@link #MAX_INDENTATION}: what is set out of them is brought
     * to the nearest of the two. The default is a property of its own on every call, at
     * {@link #DEFAULT_INDENTATION}: an implementation that keeps the setting gives the same one.
     *
     * @return the observable, writable "indentation" property
     * @since 1.14
     */
    default IntegerProperty indentation() {
        return new SimpleIntegerProperty(this, "indentation", DEFAULT_INDENTATION) {
            @Override
            public void set(int spaces) {
                super.set(Math.max(MIN_INDENTATION, Math.min(MAX_INDENTATION, spaces)));
            }
        };
    }

}
