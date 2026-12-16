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

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.scene.control.Spinner;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.EditorSettings;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/** The Editor panel of the options sets the indentation of the editor, and shows it as it is set elsewhere. */
public class EditorOptionsPanelTest {

    /** Settings that are kept, as those of the editor module are. */
    public static final class Settings implements EditorSettings {

        static final BooleanProperty LINE_NUMBERS = new SimpleBooleanProperty(true);
        static final BooleanProperty BREADCRUMBS = new SimpleBooleanProperty(true);
        static final IntegerProperty INDENTATION = new SimpleIntegerProperty(DEFAULT_INDENTATION);

        @Override
        public BooleanProperty showLineNumbers() {
            return LINE_NUMBERS;
        }

        @Override
        public BooleanProperty showBreadcrumbs() {
            return BREADCRUMBS;
        }

        @Override
        public IntegerProperty indentation() {
            return INDENTATION;
        }
    }

    @After
    public void cleanUp() {
        Settings.INDENTATION.set(EditorSettings.DEFAULT_INDENTATION);
        MockServices.setServices();
    }

    @Test
    public void theIndentationIsSetInThePanelAndShownAsItIsSetElsewhere() throws Exception {
        MockServices.setServices(Settings.class);
        JavaFxTestSupport.onFx(() -> {
            Settings.INDENTATION.set(2);
            EditorOptionsPanel panel = new EditorOptionsPanel();
            Spinner<Integer> indentation = panel.indentationSpinner();
            assertNotNull(indentation);
            assertEquals("as it is set", Integer.valueOf(2), indentation.getValue());
            assertEquals("Number of Spaces per Indent:", indentation.getAccessibleText());

            // Set in the panel.
            indentation.increment();
            assertEquals(3, Settings.INDENTATION.get());
            indentation.getValueFactory().setValue(8);
            assertEquals(8, Settings.INDENTATION.get());
            // No further than it can be.
            indentation.increment();
            assertEquals(8, Settings.INDENTATION.get());

            // Set elsewhere while the panel is open: shown.
            Settings.INDENTATION.set(4);
            assertEquals(Integer.valueOf(4), indentation.getValue());
            return null;
        });
    }
}
