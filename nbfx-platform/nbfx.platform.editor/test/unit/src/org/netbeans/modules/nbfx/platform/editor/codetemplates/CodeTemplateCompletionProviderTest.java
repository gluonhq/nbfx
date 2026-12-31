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
import java.util.concurrent.CompletableFuture;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.api.nbfx.completion.CompletionContext;
import org.netbeans.api.nbfx.completion.CompletionItem;
import org.netbeans.api.nbfx.completion.CompletionProvider;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The code templates as the code completion lists them. */
public class CodeTemplateCompletionProviderTest {

    private static final CodeTemplate SOUT = new CodeTemplate("sout", "", "System.out.println(\"${cursor}\");",
            List.of("BLOCK"));
    private static final CodeTemplate SOUTV = new CodeTemplate("soutv", "",
            "System.out.println(\"${EXP instanceof=\"<any>\" default=\"exp\"} = \" + ${EXP});", List.of("BLOCK"));
    private static final CodeTemplate IFELSE = new CodeTemplate("ifelse", "if (<b>exp</b>) { ...| } else { ... } &amp; more",
            "if (${EXP}) {\n    ${cursor}\n} else {\n}\n", List.of("BLOCK"));
    private static final CodeTemplate PSVM = new CodeTemplate("psvm", "",
            "public static void main(String[] args) {\n    ${cursor}\n}\n", List.of("CLASS"));

    private FileObject file;
    private String mimeType;
    private final CodeTemplates templates = new CodeTemplates() {
        @Override
        public List<CodeTemplate> templates(String type) {
            return type.equals(mimeType) ? List.of(IFELSE, PSVM, SOUT, SOUTV) : List.of();
        }

        @Override
        public ExpandKey expandKey() {
            return ExpandKey.TAB;
        }

        @Override
        public OnExpand onExpand() {
            return OnExpand.REINDENT;
        }
    };
    /** A language where the first offsets are among the members of a class, and the rest in a block. */
    private final CodeTemplateResolver knows = new CodeTemplateResolver() {
        @Override
        public boolean supports(FileObject of) {
            return true;
        }

        @Override
        public boolean fits(FileObject of, String text, int offset, CodeTemplate template) {
            return template.fitsIn(offset < 10 ? "CLASS" : "BLOCK");
        }

        @Override
        public CompletableFuture<Resolution> resolve(Request request) {
            return CompletableFuture.completedFuture(Resolution.NONE);
        }
    };

    @Before
    public void setUp() throws Exception {
        file = FileUtil.createMemoryFileSystem().getRoot().createData("A.txt");
        mimeType = file.getMIMEType();
    }

    private static CompletionContext typed(FileObject file, String text, int anchor) {
        return new CompletionContext(file, text, text.length(), anchor, CompletionProvider.COMPLETION_QUERY_TYPE);
    }

    private List<CompletionItem> items(CodeTemplateCompletionProvider provider, CompletionContext context)
            throws Exception {
        return provider.query(context, () -> false).get();
    }

    @Test
    public void theTemplatesWhoseAbbreviationStartsWithWhatIsTypedAreListed() throws Exception {
        CodeTemplateCompletionProvider provider = new CodeTemplateCompletionProvider(templates, of -> null);
        CompletionContext context = typed(file, "            so", 12);

        assertTrue(provider.supports(context));
        List<CompletionItem> items = items(provider, context);

        assertEquals(List.of("sout", "soutv"), items.stream().map(CompletionItem::label).toList());
        CompletionItem sout = items.get(0);
        assertSame("chosen, it is expanded", SOUT, sout.codeTemplate());
        assertEquals("with the text it expands to", "System.out.println(\"|\");", sout.rightText());
        assertEquals("sout", sout.insertText());
        assertEquals(CodeTemplateCompletionProvider.PRIORITY, sout.sortPriority());
        assertEquals("System.out.println(\"exp = \" + exp);", items.get(1).rightText());
        assertTrue("told by case", items(provider, typed(file, "            SO", 12)).isEmpty());
    }

    @Test
    public void whatATemplateIsForIsReadAsTextAndALongTextIsCut() {
        assertEquals("if (exp) { ...| } else { ... } & more", CodeTemplateCompletionProvider.shown(IFELSE));
        assertEquals("on one line", "public static void main(String[] args) { | }",
                CodeTemplateCompletionProvider.shown(PSVM));
        String cut = CodeTemplateCompletionProvider.shown(new CodeTemplate("long", "", "x".repeat(200), List.of()));
        assertEquals(60, cut.length());
        assertTrue(cut.endsWith("\u2026"));
    }

    @Test
    public void onlyTheOnesThatFitWhereItIsTypedAreListed() throws Exception {
        CodeTemplateCompletionProvider provider = new CodeTemplateCompletionProvider(templates, of -> knows);

        assertEquals("among the members of a class", List.of("psvm"),
                items(provider, typed(file, "    p", 4)).stream().map(CompletionItem::label).toList());
        assertTrue("and not in a block", items(provider, typed(file, "            p", 12)).isEmpty());
        assertEquals(List.of("ifelse"),
                items(provider, typed(file, "            i", 12)).stream().map(CompletionItem::label).toList());
    }

    @Test
    public void noneIsListedWithNothingTypedNorForALanguageThatHasNone() throws Exception {
        CodeTemplateCompletionProvider provider = new CodeTemplateCompletionProvider(templates, of -> null);

        assertFalse("they are asked for by their abbreviation", provider.supports(typed(file, "    ", 4)));
        assertTrue(items(provider, typed(file, "    ", 4)).isEmpty());
        mimeType = "text/x-another";
        assertFalse(provider.supports(typed(file, "    so", 4)));
        assertTrue("asked all the same", items(provider, typed(file, "    so", 4)).isEmpty());
        assertTrue("given up", new CodeTemplateCompletionProvider(templates, of -> null)
                .query(typed(file, "so", 0), () -> true).get().isEmpty());
    }
}
