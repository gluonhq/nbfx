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

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Predicate;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.EditorDocument;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CloseConfirmationTest {

    @Test
    public void aTextTwoTabsShowIsAskedAboutOnceInWhateverOrderTheyAreClosed() {
        // An editor of a file knows the editors of that file; a tab that shows the text among
        // others - a diff - knows of the editor, which does not know of it.
        EditorDocument[] both = new EditorDocument[2];
        both[0] = document("editor", other -> other == both[0]);
        both[1] = document("diff", other -> other == both[1] || other == both[0]);
        EditorDocument alone = document("other", other -> false);

        assertEquals(List.of(both[0]), CloseConfirmation.unsavedOf(List.of(both[0], both[1])));
        assertEquals(List.of(both[1]), CloseConfirmation.unsavedOf(List.of(both[1], both[0])));
        // A text of its own is asked about beside them.
        assertEquals(List.of(both[1], alone), CloseConfirmation.unsavedOf(List.of(both[1], alone, both[0])));
    }

    @Test
    public void saveIsOfferedForWhatCanBeSavedWhichIsNotOnlyWhatTakesEdits() {
        // Typed in; locked, after its file was changed under what was typed; and changed by
        // choices made in it, with nothing typed - a merge - which is saved all the same.
        EditorDocument typed = saved("typed", true, null);
        EditorDocument locked = saved("locked", false, null);
        EditorDocument chosen = saved("merge", false, true);

        assertTrue(CloseConfirmation.saveAllowed(List.of(typed)));
        assertFalse(CloseConfirmation.saveAllowed(List.of(locked)));
        assertTrue(CloseConfirmation.saveAllowed(List.of(chosen)));
        assertTrue(CloseConfirmation.saveAllowed(List.of(typed, chosen)));
        assertFalse(CloseConfirmation.saveAllowed(List.of(chosen, locked)));
    }

    /** A document that takes edits or not, and says for itself whether it can be saved where {@code saveable} is not {@code null}. */
    private static EditorDocument saved(String name, boolean editable, Boolean saveable) {
        return (EditorDocument) Proxy.newProxyInstance(EditorDocument.class.getClassLoader(),
                new Class<?>[] {EditorDocument.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "editableProperty" -> new javafx.beans.property.ReadOnlyBooleanWrapper(editable).getReadOnlyProperty();
                    case "isSaveable" -> saveable != null ? saveable
                            : java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                    case "toString" -> name;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** A document with edits that are not saved, which shares its text as {@code shares} says. */
    private static EditorDocument document(String name, Predicate<EditorDocument> shares) {
        return (EditorDocument) Proxy.newProxyInstance(EditorDocument.class.getClassLoader(),
                new Class<?>[] {EditorDocument.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isModified" -> true;
                    case "sharesContentWith" -> shares.test((EditorDocument) args[0]);
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> name;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
