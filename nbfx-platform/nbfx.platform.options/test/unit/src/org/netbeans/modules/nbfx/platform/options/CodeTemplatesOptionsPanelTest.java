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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.modules.nbfx.platform.options.CodeTemplatesOptionsModel.Kind;
import org.netbeans.modules.nbfx.platform.options.CodeTemplatesOptionsModel.Row;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The code templates in the options: changed in a copy, and written when the options are applied. */
public class CodeTemplatesOptionsPanelTest {

    /** Code templates that are kept in memory, and say what was written. */
    private static final class Kept implements CodeTemplates {
        final Map<String, List<CodeTemplate>> templates = new TreeMap<>();
        final List<String> saved = new ArrayList<>();
        ExpandKey key = ExpandKey.TAB;
        OnExpand action = OnExpand.REINDENT;

        Kept() {
            templates.put("text/x-java", List.of(
                    new CodeTemplate("fori", "", "for (int ${IDX} = 0; ; ) {\n    ${cursor}\n}\n", List.of("BLOCK", "CASE")),
                    new CodeTemplate("sout", "prints a line", "System.out.println(\"${cursor}\");", List.of("BLOCK"))));
            templates.put("text/xml", List.of(new CodeTemplate("cd", "", "<![CDATA[${cursor}]]>", List.of())));
        }

        @Override
        public List<CodeTemplate> templates(String mimeType) {
            return templates.getOrDefault(mimeType, List.of());
        }

        @Override
        public List<String> mimeTypes() {
            return List.copyOf(templates.keySet());
        }

        @Override
        public String languageName(String mimeType) {
            return mimeType.equals("text/x-java") ? "Java" : "XML";
        }

        @Override
        public void save(String mimeType, List<CodeTemplate> all) throws IOException {
            saved.add(mimeType);
            templates.put(mimeType, List.copyOf(all));
        }

        @Override
        public ExpandKey expandKey() {
            return key;
        }

        @Override
        public OnExpand onExpand() {
            return action;
        }

        @Override
        public void setExpandKey(ExpandKey to) {
            key = to;
        }

        @Override
        public void setOnExpand(OnExpand to) {
            action = to;
        }
    }

    @Test
    public void whatIsChangedIsWrittenForItsLanguageWhenApplied() throws Exception {
        Kept kept = new Kept();
        CodeTemplatesOptionsModel model = new CodeTemplatesOptionsModel(kept);

        assertEquals(List.of("text/x-java", "text/xml"), model.languages());
        List<Row> java = model.rows("text/x-java");
        assertEquals("BLOCK, CASE", java.get(0).contexts);
        assertEquals("for (int ${IDX} = 0; ; ) { ${cursor} }", java.get(0).line());
        assertFalse(model.isChanged());
        model.apply();
        assertTrue("nothing changed, nothing written", kept.saved.isEmpty());

        Row added = model.add("text/x-java");
        assertEquals("new", added.abbreviation);
        assertEquals("another has that name", "new1", model.add("text/x-java").abbreviation);
        model.remove("text/x-java", model.rows("text/x-java").get(3));
        added.abbreviation = "log";
        added.text = "LOG.info(\"${cursor}\");";
        added.contexts = "BLOCK,  LAMBDA_EXPRESSION";
        java.get(1).text = "System.err.println(\"${cursor}\");";
        model.changed("text/x-java");
        model.setExpandKey(CodeTemplates.ExpandKey.ENTER);
        assertTrue(model.isChanged());
        assertEquals("not written yet", 2, kept.templates.get("text/x-java").size());

        model.apply();

        assertEquals("the language changed, and no other", List.of("text/x-java"), kept.saved);
        assertEquals(List.of("fori", "sout", "log"),
                kept.templates.get("text/x-java").stream().map(CodeTemplate::abbreviation).toList());
        CodeTemplate log = kept.templates.get("text/x-java").get(2);
        assertEquals(List.of("BLOCK", "LAMBDA_EXPRESSION"), log.contexts());
        assertEquals("System.err.println(\"${cursor}\");", kept.templates.get("text/x-java").get(1).text());
        assertEquals(CodeTemplates.ExpandKey.ENTER, kept.key);
        assertFalse(model.isChanged());
    }

    @Test
    public void nothingIsWrittenWhileAnAbbreviationIsWrongAndWhatIsNotAppliedIsDropped() throws Exception {
        Kept kept = new Kept();
        CodeTemplatesOptionsModel model = new CodeTemplatesOptionsModel(kept);
        Row added = model.add("text/xml");

        added.abbreviation = "";
        assertEquals(Kind.BLANK, model.problem().kind());
        added.abbreviation = "two words";
        assertEquals(new CodeTemplatesOptionsModel.Problem(Kind.SPACES, "text/xml", "two words"), model.problem());
        added.abbreviation = "cd";
        assertEquals(Kind.DUPLICATE, model.problem().kind());
        model.apply();
        assertTrue(kept.saved.isEmpty());
        added.abbreviation = "cd2";
        assertNull(model.problem());

        model.load();
        assertFalse(model.isChanged());
        assertEquals("as it is kept", 1, model.rows("text/xml").size());
        model.apply();
        assertTrue(kept.saved.isEmpty());
    }

    @Test
    public void thePanelShowsTheTemplatesOfALanguageAndWritesWhatIsTypedInIt() throws Exception {
        Kept kept = new Kept();
        JavaFxTestSupport.onFx(() -> {
            CodeTemplatesOptionsPanel panel = new CodeTemplatesOptionsPanel(kept);

            assertEquals("the first language", "text/x-java", panel.languageChoice().getValue());
            assertEquals("Java", panel.languageChoice().getConverter().toString("text/x-java"));
            assertEquals(2, panel.templateTable().getItems().size());
            assertEquals("the first template is shown", "fori", panel.abbreviationField().getText());
            assertEquals(CodeTemplates.ExpandKey.TAB, panel.expandKeyChoice().getValue());
            assertTrue(panel.isValid());

            // Looking at a template is no change of it.
            panel.templateTable().getSelectionModel().select(1);
            assertEquals("System.out.println(\"${cursor}\");", panel.textField().getText());
            panel.apply();
            assertTrue(kept.saved.isEmpty());

            panel.textField().setText("System.out.print(\"${cursor}\");");
            panel.addButton().fire();
            assertEquals("the new one is shown, to be named", "new", panel.abbreviationField().getText());
            panel.abbreviationField().setText("sout");
            assertFalse("two of a name", panel.isValid());
            assertTrue(panel.problemLabel().isVisible());
            assertEquals("Java: two code templates have the abbreviation \"sout\"", panel.problemLabel().getText());
            panel.abbreviationField().setText("serr");
            assertTrue(panel.isValid());
            assertFalse(panel.problemLabel().isVisible());
            panel.expandKeyChoice().setValue(CodeTemplates.ExpandKey.SHIFT_SPACE);

            // Shown again before it is applied, as when another category was looked at: kept.
            panel.load();
            assertEquals(3, panel.templateTable().getItems().size());
            panel.apply();

            assertEquals(List.of("text/x-java"), kept.saved);
            assertEquals(List.of("fori", "sout", "serr"),
                    kept.templates.get("text/x-java").stream().map(CodeTemplate::abbreviation).toList());
            assertEquals("System.out.print(\"${cursor}\");", kept.templates.get("text/x-java").get(1).text());
            assertEquals(CodeTemplates.ExpandKey.SHIFT_SPACE, kept.key);

            // Another language, and what is done to it given up.
            panel.languageChoice().setValue("text/xml");
            assertEquals("cd", panel.abbreviationField().getText());
            panel.removeButton().fire();
            assertTrue(panel.templateTable().getItems().isEmpty());
            assertTrue(panel.abbreviationField().isDisabled());
            panel.cancel();
            assertEquals("text/xml", panel.languageChoice().getValue());
            assertEquals(1, panel.templateTable().getItems().size());
            panel.apply();
            assertEquals("nothing more written", 1, kept.saved.size());
            return null;
        });
    }
}
