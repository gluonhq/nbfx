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
package org.netbeans.modules.nbfx.editor.actions;

import java.util.Locale;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;

/**
 * The shortcuts NetBeans has with Alt+Shift, on a key that every keyboard has where NetBeans
 * has it: an arrow, a letter. On macOS Alt+Shift with an arrow selects by word and with a letter
 * types another one, so they are with Control+Shift there, which does neither; elsewhere they
 * are as in NetBeans.
 */
final class EditorKeys {

    private EditorKeys() {
    }

    /** {@code code} with Alt+Shift, or with Control+Shift on macOS. */
    static KeyCombination altShift(KeyCode code) {
        return altShift(code, System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac"));
    }

    /** As {@link #altShift(KeyCode)}, for the platform told. */
    static KeyCombination altShift(KeyCode code, boolean mac) {
        return new KeyCodeCombination(code, KeyCombination.SHIFT_DOWN,
                mac ? KeyCombination.CONTROL_DOWN : KeyCombination.ALT_DOWN);
    }
}
