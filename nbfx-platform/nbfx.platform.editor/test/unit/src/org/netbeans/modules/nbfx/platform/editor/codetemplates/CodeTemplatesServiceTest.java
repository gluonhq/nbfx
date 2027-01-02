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
}
