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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.netbeans.api.editor.settings.CodeTemplateDescription;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates.ExpandKey;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates.OnExpand;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The code templates of NetBeans as the editor is told them. */
public class CodeTemplatesServiceTest {

    private final Map<String, String> stored = new HashMap<>();
    private final Preferences preferences = new AbstractPreferences(null, "") {
        @Override
        protected void putSpi(String key, String value) {
            stored.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return stored.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            stored.remove(key);
        }

        @Override
        protected void removeNodeSpi() {
        }

        @Override
        protected String[] keysSpi() {
            return stored.keySet().toArray(String[]::new);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return new String[0];
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return null;
        }

        @Override
        protected void syncSpi() {
        }

        @Override
        protected void flushSpi() {
        }
    };

    private final CodeTemplatesService service = new CodeTemplatesService(mimeType -> mimeType.equals("text/x-java")
            ? List.of(
                    new CodeTemplateDescription("sout", null, "System.out.println(\"${cursor}\");",
                            List.of("BLOCK", "CASE"), "sout-id"),
                    new CodeTemplateDescription("fori", "a <b>for</b> over an array", "for (int ${IDX} = 0;) {}",
                            null, "fori-id"),
                    new CodeTemplateDescription("St", null, "String", List.of(), "St-id"))
            : List.of(), () -> preferences);

    @Test
    public void theTemplatesOfALanguageAreListedByAbbreviation() {
        List<CodeTemplate> java = service.templates("text/x-java");

        assertEquals(List.of("St", "fori", "sout"), java.stream().map(CodeTemplate::abbreviation).toList());
        CodeTemplate sout = service.find("text/x-java", "sout").orElseThrow();
        assertEquals("one with no description has an empty one", "", sout.description());
        assertEquals("System.out.println(\"${cursor}\");", sout.text());
        assertTrue(sout.fitsIn("BLOCK"));
        assertTrue("not where it does not name", !sout.fitsIn("CLASS"));
        CodeTemplate fori = service.find("text/x-java", "fori").orElseThrow();
        assertEquals("a <b>for</b> over an array", fori.description());
        assertTrue("one that names no context fits anywhere", fori.fitsIn("CLASS"));
        assertTrue("told by case", service.find("text/x-java", "st").isEmpty());
        assertTrue(service.templates("text/x-nothing").isEmpty());
        assertTrue(service.templates("").isEmpty());
        assertTrue(service.templates(null).isEmpty());
    }

    @Test
    public void theKeyAndWhatIsDoneToTheTextAreTheOnesNetBeansKeeps() {
        assertEquals("with nothing said, as NetBeans", ExpandKey.TAB, service.expandKey());
        assertEquals(OnExpand.REFORMAT, service.onExpand());

        stored.put(CodeTemplatesService.EXPAND_KEY, "S-SPACE");
        stored.put(CodeTemplatesService.ON_EXPAND, "INDENT");
        assertEquals(ExpandKey.SHIFT_SPACE, service.expandKey());
        assertEquals(OnExpand.REINDENT, service.onExpand());

        stored.put(CodeTemplatesService.EXPAND_KEY, "ENTER");
        stored.put(CodeTemplatesService.ON_EXPAND, "NOOP");
        assertEquals(ExpandKey.ENTER, service.expandKey());
        assertEquals(OnExpand.NOTHING, service.onExpand());

        stored.put(CodeTemplatesService.EXPAND_KEY, "SPACE");
        assertEquals(ExpandKey.SPACE, service.expandKey());
        stored.put(CodeTemplatesService.EXPAND_KEY, "a key that is none");
        assertEquals(ExpandKey.TAB, service.expandKey());
    }

    @Test
    public void withNoPreferencesTheDefaultsHold() {
        CodeTemplatesService bare = new CodeTemplatesService(mimeType -> List.of(), () -> null);

        assertEquals(ExpandKey.TAB, bare.expandKey());
        assertEquals(OnExpand.REFORMAT, bare.onExpand());
    }

    /** What keeps the templates of each type itself, in memory. */
    private static final class Kept implements CodeTemplatesService.Store {
        final Map<String, Map<String, CodeTemplateDescription>> templates = new HashMap<>();

        @Override
        public Map<String, CodeTemplateDescription> load(String mimeType) {
            return templates.getOrDefault(mimeType, Map.of());
        }

        @Override
        public void save(String mimeType, Map<String, CodeTemplateDescription> all) {
            templates.put(mimeType, Map.copyOf(all));
        }

        @Override
        public List<String> mimeTypes() {
            return List.of("text/xml", "text/x-java", "text/x-pom");
        }

        @Override
        public String languageName(String mimeType) {
            return switch (mimeType) {
                case "text/x-java" -> "Java";
                case "text/xml" -> "XML";
                default -> null;
            };
        }
    }

    @Test
    public void theTemplatesOfALanguageAreKeptAsTheyAreGiven() throws Exception {
        Kept kept = new Kept();
        CodeTemplateDescription sout = new CodeTemplateDescription("sout", null, "System.out.println();",
                List.of("BLOCK"), "sout-id", "text/x-java");
        CodeTemplateDescription fori = new CodeTemplateDescription("fori", "a for", "for (;;) {}", List.of("BLOCK"),
                "fori-id", "text/x-java");
        CodeTemplateDescription gone = new CodeTemplateDescription("gone", null, "gone", List.of(), "gone-id",
                "text/x-java");
        kept.templates.put("text/x-java", Map.of("sout", sout, "fori", fori, "gone", gone));
        CodeTemplatesService keeping = new CodeTemplatesService(mimeType -> List.of(), () -> preferences, kept);

        assertEquals("by the names of their languages, one without a name by its type",
                List.of("Java", "text/x-pom", "XML"),
                keeping.mimeTypes().stream().map(keeping::languageName).toList());
        assertEquals(List.of("fori", "gone", "sout"),
                keeping.templatesOf("text/x-java").stream().map(CodeTemplate::abbreviation).toList());

        keeping.save("text/x-java", List.of(
                new CodeTemplate("sout", "", "System.out.println();", List.of("BLOCK")),
                new CodeTemplate("fori", "a for", "for (int i = 0;;) {}", List.of("BLOCK", "CASE")),
                new CodeTemplate("mine", "", "int ${x};", List.of())));

        Map<String, CodeTemplateDescription> now = kept.templates.get("text/x-java");
        assertEquals("the one left out is gone", java.util.Set.of("sout", "fori", "mine"), now.keySet());
        assertTrue("one that is as it was is the one it was", now.get("sout") == sout);
        assertEquals("for (int i = 0;;) {}", now.get("fori").getParametrizedText());
        assertEquals("one changed is still told from another of its abbreviation", "fori-id",
                now.get("fori").getUniqueId());
        assertEquals(List.of("BLOCK", "CASE"), now.get("fori").getContexts());
        assertEquals("text/x-java", now.get("mine").getMimePath());
        assertEquals(null, now.get("mine").getDescription());

        keeping.setExpandKey(ExpandKey.SHIFT_SPACE);
        keeping.setOnExpand(OnExpand.NOTHING);
        assertEquals("as NetBeans writes them", Map.of(CodeTemplatesService.EXPAND_KEY, "S-SPACE",
                CodeTemplatesService.ON_EXPAND, "NOOP"), stored);
        assertEquals(ExpandKey.SHIFT_SPACE, keeping.expandKey());
        assertEquals(OnExpand.NOTHING, keeping.onExpand());
    }

    @Test
    public void whereNothingKeepsThemTheyAreNotSaved() {
        CodeTemplatesService bare = new CodeTemplatesService(mimeType -> List.of(), () -> null);

        assertTrue(bare.mimeTypes().isEmpty());
        assertEquals("text/x-java", bare.languageName("text/x-java"));
        try {
            bare.save("text/x-java", List.of());
            org.junit.Assert.fail("not kept");
        } catch (java.io.IOException expected) {
            // Told, and not taken as done.
        }
        bare.setExpandKey(ExpandKey.ENTER);
    }
}
