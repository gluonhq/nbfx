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
package org.netbeans.modules.nbfx.platform.editor.codetemplates;

import java.util.List;
import javafx.event.Event;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.api.nbfx.editor.SourceUtils;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The keys of a code area as code templates take them, on the headless JavaFX toolkit. */
public class CodeTemplateSupportTest {

    /** The templates of every language, for a text that is of none. */
    public static final class Templates implements CodeTemplates {
        @Override
        public List<CodeTemplate> templates(String mimeType) {
            return List.of(new CodeTemplate("fori", "", "for (int ${IDX default=\"idx\"} = 0; ${IDX} < "
                    + "${ARR default=\"arr\"}.length; ${IDX}++) {\n    ${cursor}\n}\n", List.of()));
        }

        @Override
        public ExpandKey expandKey() {
            return ExpandKey.TAB;
        }

        @Override
        public OnExpand onExpand() {
            return OnExpand.REINDENT;
        }
    }

    @Before
    public void setUp() {
        MockServices.setServices(Templates.class);
    }

    @After
    public void tearDown() {
        MockServices.setServices();
    }

    private static boolean press(CodeArea area, KeyCode code, boolean shift) {
        KeyEvent event = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, false, false, false);
        boolean[] reached = {false};
        javafx.event.EventHandler<KeyEvent> after = pressed -> reached[0] = true;
        area.addEventHandler(KeyEvent.KEY_PRESSED, after);
        Event.fireEvent(area, event);
        area.removeEventHandler(KeyEvent.KEY_PRESSED, after);
        return !reached[0];
    }

    private static boolean type(CodeArea area, String character) {
        // As a keyboard does it: the key is pressed, and then its character typed.
        Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.getKeyCode(character.toUpperCase()),
                false, false, false, false));
        KeyEvent event = new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false, false, false);
        boolean[] reached = {false};
        javafx.event.EventHandler<KeyEvent> after = typed -> reached[0] = true;
        area.addEventHandler(KeyEvent.KEY_TYPED, after);
        Event.fireEvent(area, event);
        area.removeEventHandler(KeyEvent.KEY_TYPED, after);
        return !reached[0];
    }

    @Test
    public void theKeysOfTheAreaExpandATemplateAndFillItIn() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            CodeTextModel model = new CodeTextModel();
            CodeArea area = new CodeArea(model);
            CodeTemplateSupport.install(null, area, model, () -> 4);
            area.replaceText(TextPos.ZERO, TextPos.ZERO, "    fori");
            area.select(model.getDocumentEnd());

            assertTrue("Tab is taken: it is no tab", press(area, KeyCode.TAB, false));
            assertEquals("    for (int idx = 0; idx < arr.length; idx++) {\n        \n    }", SourceUtils.getFullText(model));
            assertEquals("the first parameter is selected", "idx", selected(area, model));

            assertTrue(type(area, "i"));
            assertEquals("    for (int i = 0; i < arr.length; i++) {\n        \n    }", SourceUtils.getFullText(model));
            assertTrue(press(area, KeyCode.TAB, false));
            assertEquals("arr", selected(area, model));
            assertTrue(press(area, KeyCode.TAB, true));
            assertEquals("i", selected(area, model));

            assertTrue(press(area, KeyCode.ENTER, false));
            assertEquals("the caret is where the template says", new TextPos(1, 8, 8, true).index() * 100 + 8,
                    area.getCaretPosition().index() * 100 + area.getCaretPosition().offset());
            assertFalse("done: the keys are the area's again", press(area, KeyCode.TAB, false));
            assertFalse(type(area, "x"));
        });
    }

    @Test
    public void anEditOfAnotherEndsTheFillingAndOneUndoTakesTheExpansionBack() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            CodeTextModel model = new CodeTextModel();
            CodeArea area = new CodeArea(model);
            CodeTemplateSupport.install(null, area, model, () -> 4);
            area.replaceText(TextPos.ZERO, TextPos.ZERO, "fori");
            area.select(model.getDocumentEnd());
            press(area, KeyCode.TAB, false);
            assertTrue(SourceUtils.getFullText(model).startsWith("for (int idx"));

            model.undo(null);
            assertEquals("fori", SourceUtils.getFullText(model));
            assertFalse("the places are gone with it: what is typed is typed by the area", type(area, "x"));

            // A key with the shortcut is not of the templates.
            area.select(model.getDocumentEnd());
            KeyEvent shortcut = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, false, true, false, false);
            Event.fireEvent(area, shortcut);
            assertEquals("fori", SourceUtils.getFullText(model));
        });
    }

    private static String selected(CodeArea area, CodeTextModel model) {
        int anchor = SourceUtils.toGlobalOffset(model, area.getSelection().getAnchor());
        int caret = SourceUtils.toGlobalOffset(model, area.getSelection().getCaret());
        return SourceUtils.getFullText(model).substring(Math.min(anchor, caret), Math.max(anchor, caret));
    }
}
