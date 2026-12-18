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
import javafx.beans.property.SimpleBooleanProperty;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** What settings that only say what they must have of the rest. */
public class EditorSettingsTest {

    /** With the indentation of the default. */
    private static final class Settings implements EditorSettings {

        @Override
        public BooleanProperty showLineNumbers() {
            return new SimpleBooleanProperty();
        }

        @Override
        public BooleanProperty showBreadcrumbs() {
            return new SimpleBooleanProperty();
        }
    }

    @Test
    public void anIndentationOutOfItsBoundsIsBroughtToTheNearest() {
        IntegerProperty indentation = new Settings().indentation();
        assertEquals(EditorSettings.DEFAULT_INDENTATION, indentation.get());
        indentation.set(0);
        assertEquals(EditorSettings.MIN_INDENTATION, indentation.get());
        indentation.set(40);
        assertEquals(EditorSettings.MAX_INDENTATION, indentation.get());
        indentation.setValue(-3);
        assertEquals(EditorSettings.MIN_INDENTATION, indentation.get());
        indentation.set(2);
        assertEquals("one within them is kept", 2, indentation.get());
    }
}
