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
package org.netbeans.modules.nbfx.platform.shell;

import java.util.prefs.Preferences;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.EditorSettings;

import static org.junit.Assert.assertEquals;

/** The indentation of the editor is kept with the session, as its other settings are. */
public class AppStateEditorSettingsTest {

    private Preferences preferences;

    /** Settings that are kept, and that bring the indentation within what it can be. */
    private static final class Settings implements EditorSettings {

        private final BooleanProperty lineNumbers = new SimpleBooleanProperty(true);
        private final BooleanProperty breadcrumbs = new SimpleBooleanProperty(true);
        private final IntegerProperty indentation = new SimpleIntegerProperty(DEFAULT_INDENTATION) {
            @Override
            public void set(int spaces) {
                super.set(Math.max(MIN_INDENTATION, Math.min(MAX_INDENTATION, spaces)));
            }
        };

        @Override
        public BooleanProperty showLineNumbers() {
            return lineNumbers;
        }

        @Override
        public BooleanProperty showBreadcrumbs() {
            return breadcrumbs;
        }

        @Override
        public IntegerProperty indentation() {
            return indentation;
        }
    }

    @Before
    public void preferences() {
        preferences = Preferences.userRoot().node("nbfx-test-editor-settings-" + System.nanoTime());
    }

    @After
    public void cleanUp() throws Exception {
        preferences.removeNode();
    }

    @Test
    public void theIndentationSetIsKeptWithTheSessionAndThereInTheNext() {
        // Nothing kept yet: the indentation of an editor that was never set.
        Settings first = new Settings();
        AppState state = new AppState(preferences);
        state.initViewSettings(first);
        assertEquals(EditorSettings.DEFAULT_INDENTATION, first.indentation().get());

        // Set, and kept as the session ends.
        first.indentation().set(2);
        state.save();
        assertEquals(2, preferences.getInt("editor.indentation", -1));

        // The next session has it before an editor is opened.
        Settings next = new Settings();
        new AppState(preferences).initViewSettings(next);
        assertEquals(2, next.indentation().get());

        // What was kept and cannot be is brought within what it can be.
        preferences.putInt("editor.indentation", 400);
        Settings mended = new Settings();
        new AppState(preferences).initViewSettings(mended);
        assertEquals(EditorSettings.MAX_INDENTATION, mended.indentation().get());
    }
}
