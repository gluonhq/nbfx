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
package org.netbeans.modules.nbfx.platform.editor;

import org.netbeans.api.nbfx.editor.EditorSettings;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;

import org.openide.util.lookup.ServiceProvider;

/**
 * Default {@link EditorSettings} holding the shared, observable display preferences. Line numbers
 * and breadcrumbs are shown by default, and the indentation is of four spaces; the launcher overrides this from persisted state at startup.
 */
@ServiceProvider(service = EditorSettings.class)
public class EditorSettingsImpl implements EditorSettings {

    private final BooleanProperty showLineNumbers = new SimpleBooleanProperty(this, "showLineNumbers", true);
    private final BooleanProperty showBreadcrumbs = new SimpleBooleanProperty(this, "showBreadcrumbs", true);
    /** Kept within what it can be: set out of it, it is the nearest of the least and the most. */
    private final IntegerProperty indentation = new SimpleIntegerProperty(this, "indentation", DEFAULT_INDENTATION) {
        @Override
        public void set(int spaces) {
            super.set(Math.max(MIN_INDENTATION, Math.min(MAX_INDENTATION, spaces)));
        }
    };

    @Override
    public BooleanProperty showLineNumbers() {
        return showLineNumbers;
    }

    @Override
    public BooleanProperty showBreadcrumbs() {
        return showBreadcrumbs;
    }

    @Override
    public IntegerProperty indentation() {
        return indentation;
    }
}
