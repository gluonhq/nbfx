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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.Map;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.openide.filesystems.FileObject;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver;
import org.netbeans.modules.nbfx.platform.editor.codetemplates.TemplateExpander.Key;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Code templates expanded in an editor, and their parameters filled in. */
public class TemplateExpanderTest {

    /** An editor that is a text, a selection and the edits made to it. */
    private static class Text implements TemplateExpander.Editor {
        private final StringBuilder text = new StringBuilder();
        private int anchor;
        private int caret;
        private boolean editable = true;
        private String mimeType = "text/x-java";
        private int step = 4;
        private final List<String> edits = new ArrayList<>();

        /** Has the text {@code written}, with the caret where it has a {@code |}. */
        Text(String written) {
            int at = written.indexOf('|');
            text.append(written.replace("|", ""));
            anchor = caret = at < 0 ? text.length() : at;
        }

        @Override
        public String mimeType() {
            return mimeType;
        }

        @Override
        public boolean editable() {
            return editable;
        }

        @Override
        public String text() {
            return text.toString();
        }

        @Override
        public int anchor() {
            return anchor;
        }

        @Override
        public int caret() {
            return caret;
        }

        @Override
        public int indentationStep() {
            return step;
        }

        @Override
        public void replace(int start, int end, String with) {
            edits.add(text.substring(start, end) + "->" + with);
            text.replace(start, end, with);
        }

        @Override
        public void select(int from, int to) {
            anchor = from;
            caret = to;
        }

        /** The text with the selection between brackets, or a bar for the caret. */
        String shown() {
            StringBuilder shown = new StringBuilder(text);
            int from = Math.min(anchor, caret);
            int to = Math.max(anchor, caret);
            if (from == to) {
                shown.insert(from, '|');
            } else {
                shown.insert(to, ']').insert(from, '[');
            }
            return shown.toString();
        }
    }

    private CodeTemplates.ExpandKey expandKey = CodeTemplates.ExpandKey.TAB;
    private CodeTemplates.OnExpand onExpand = CodeTemplates.OnExpand.REFORMAT;
    private final CodeTemplates templates = new CodeTemplates() {
        @Override
        public List<CodeTemplate> templates(String mimeType) {
            if (!mimeType.equals("text/x-java")) {
                return List.of();
            }
            return List.of(
                    new CodeTemplate("sout", "", "System.out.println(\"${cursor}\");", List.of()),
                    new CodeTemplate("fori", "", "for (int ${IDX newVarName default=\"idx\"} = 0; ${IDX} < "
                            + "${ARR array default=\"arr\"}.length; ${IDX}++) {\n    ${selection}${cursor}\n}\n", List.of()),
                    new CodeTemplate("St", "", "String", List.of()),
                    new CodeTemplate("raw", "", "${no-indent}a {\n    b\n}", List.of()),
                    new CodeTemplate("fixed", "", "${T default=\"Object\" editable=false} ${V default=\"v\"} = (${T}) ${V};",
                            List.of()));
        }

        @Override
        public ExpandKey expandKey() {
            return expandKey;
        }

        @Override
        public OnExpand onExpand() {
            return onExpand;
        }
    };

    private TemplateExpander expander(Text text) {
        return new TemplateExpander(text, templates);
    }

    private static void type(TemplateExpander expander, Text text, String typed) {
        for (char c : typed.toCharArray()) {
            assertTrue("typed in the parameter: " + c, expander.typed(String.valueOf(c)));
        }
    }

    @Test
    public void theAbbreviationBeforeTheCaretIsExpandedWhereItIs() {
        Text text = new Text("class A {\n    void m() {\n        sout|\n    }\n}\n");
        TemplateExpander expander = expander(text);

        assertTrue(expander.pressed(Key.TAB, false));

        assertEquals("class A {\n    void m() {\n        System.out.println(\"|\");\n    }\n}\n", text.shown());
        assertEquals("one edit, which one undo takes back", List.of("sout->System.out.println(\"\");"), text.edits);
        assertFalse("nothing to fill in: done", expander.filling());
    }

    @Test
    public void whatIsNoAbbreviationLeavesTheKeyToTheEditor() {
        for (String written : List.of("    |", "    nothing|", "    sout |", "    xsout|", "|", "    so|ut")) {
            Text text = new Text(written);
            assertFalse(written, expander(text).pressed(Key.TAB, false));
            assertTrue(text.edits.isEmpty());
        }
        Text selected = new Text("    sout|");
        selected.anchor = 4;
        assertFalse("with a selection, Tab is of the selection", expander(selected).pressed(Key.TAB, false));
        Text html = new Text("sout|");
        html.mimeType = "text/html";
        assertFalse("a template of another language", expander(html).pressed(Key.TAB, false));
        Text locked = new Text("sout|");
        locked.editable = false;
        assertFalse(expander(locked).pressed(Key.TAB, false));
        assertFalse("told by case", expander(new Text("st|")).pressed(Key.TAB, false));
        assertFalse("no templates at all", new TemplateExpander(new Text("sout|"), null).pressed(Key.TAB, false));
    }

    @Test
    public void theLinesOfATemplateAreIndentedAsItsLineAndByTheStepOfTheFile() {
        Text text = new Text("  fori|");
        text.step = 2;
        TemplateExpander expander = expander(text);

        assertTrue(expander.pressed(Key.TAB, false));

        assertEquals("the first parameter is selected, to type over; the new line at its end is not kept",
                "  for (int [idx] = 0; idx < arr.length; idx++) {\n    \n  }", text.shown());
        assertTrue(expander.filling());

        Text before = new Text("\tfori| // loop");
        assertTrue(expander(before).pressed(Key.TAB, false));
        assertEquals("what was after it goes on a line of its own, indented as its line was",
                "\tfor (int [idx] = 0; idx < arr.length; idx++) {\n\t    \n\t}\n\t // loop", before.shown());
    }

    @Test
    public void aTemplateIsLeftAsWrittenWhereItOrTheUserSaysSo() {
        Text raw = new Text("    raw|");
        assertTrue(expander(raw).pressed(Key.TAB, false));
        assertEquals("    a {\n    b\n}|", raw.shown());

        onExpand = CodeTemplates.OnExpand.NOTHING;
        Text text = new Text("    fori|");
        assertTrue(expander(text).pressed(Key.TAB, false));
        assertEquals("    for (int [idx] = 0; idx < arr.length; idx++) {\n    \n}", text.shown());
    }

    @Test
    public void whatIsTypedInAParameterIsWrittenWhereverItIsNamed() {
        Text text = new Text("fori|");
        TemplateExpander expander = expander(text);
        expander.pressed(Key.TAB, false);
        text.edits.clear();

        type(expander, text, "i");
        assertEquals("for (int i| = 0; i < arr.length; i++) {\n    \n}", text.shown());
        assertEquals("the three of them in one edit", 1, text.edits.size());
        type(expander, text, "x");
        assertEquals("for (int ix| = 0; ix < arr.length; ix++) {\n    \n}", text.shown());

        assertTrue(expander.pressed(Key.BACK_SPACE, false));
        assertEquals("for (int i| = 0; i < arr.length; i++) {\n    \n}", text.shown());
        text.select(text.caret - 1, text.caret - 1);
        assertTrue(expander.pressed(Key.DELETE, false));
        assertEquals("for (int | = 0;  < arr.length; ++) {\n    \n}", text.shown());
        assertTrue("at its edge there is nothing of it to take, and what is beside it is kept",
                expander.pressed(Key.BACK_SPACE, false));
        assertEquals("for (int | = 0;  < arr.length; ++) {\n    \n}", text.shown());
        type(expander, text, "n");

        // In another of its places: typed there, the same everywhere.
        int second = text.text().indexOf("n <") + 1;
        text.select(second, second);
        type(expander, text, "2");
        assertEquals("for (int n2 = 0; n2| < arr.length; n2++) {\n    \n}", text.shown());
    }

    @Test
    public void tabGoesFromAParameterToTheNextAndEnterToWhereTheTemplateSays() {
        Text text = new Text("fori|");
        TemplateExpander expander = expander(text);
        expander.pressed(Key.TAB, false);
        type(expander, text, "i");

        assertTrue(expander.pressed(Key.TAB, false));
        assertEquals("for (int i = 0; i < [arr].length; i++) {\n    \n}", text.shown());
        type(expander, text, "names");
        assertTrue("after the last, the first", expander.pressed(Key.TAB, false));
        assertEquals("for (int [i] = 0; i < names.length; i++) {\n    \n}", text.shown());
        assertTrue(expander.pressed(Key.TAB, true));
        assertEquals("for (int i = 0; i < [names].length; i++) {\n    \n}", text.shown());

        assertTrue(expander.pressed(Key.ENTER, false));
        assertEquals("for (int i = 0; i < names.length; i++) {\n    |\n}", text.shown());
        assertFalse(expander.filling());
        assertFalse("done: Tab is the editor's again", expander.pressed(Key.TAB, false));
    }

    @Test
    public void aParameterThatIsNotTypedInFollowsNothingAndIsSkipped() {
        Text text = new Text("fixed|");
        TemplateExpander expander = expander(text);
        expander.pressed(Key.TAB, false);

        assertEquals("Object [v] = (Object) v;", text.shown());
        type(expander, text, "o");
        assertTrue(expander.pressed(Key.TAB, false));
        assertEquals("the only one", "Object [o] = (Object) o;", text.shown());
    }

    @Test
    public void fillingEndsWithEscapeOutsideAParameterAndWhenTheTextIsChangedByAnother() {
        Text text = new Text("fori|");
        TemplateExpander expander = expander(text);
        expander.pressed(Key.TAB, false);
        assertTrue(expander.pressed(Key.ESCAPE, false));
        assertFalse(expander.filling());
        assertEquals("left as it is", "for (int [idx] = 0; idx < arr.length; idx++) {\n    \n}", text.shown());
        assertFalse("and Escape is the editor's again", expander.pressed(Key.ESCAPE, false));

        Text outside = new Text("fori|");
        TemplateExpander typing = expander(outside);
        typing.pressed(Key.TAB, false);
        outside.select(0, 0);
        assertFalse("what is typed outside is typed by the editor", typing.typed("x"));
        assertFalse(typing.filling());

        Text deleting = new Text("fori|");
        TemplateExpander deleter = expander(deleting);
        deleter.pressed(Key.TAB, false);
        deleting.select(1, 1);
        assertFalse(deleter.pressed(Key.BACK_SPACE, false));
        assertFalse(deleter.filling());

        Text changed = new Text("fori|");
        TemplateExpander other = expander(changed);
        other.pressed(Key.TAB, false);
        assertTrue(other.filling());
        other.changedByAnother();
        assertFalse("an undo, a paste, a completion: the places are no longer known", other.filling());
    }

    @Test
    public void theKeyIsTheOneTheUserChose() {
        expandKey = CodeTemplates.ExpandKey.SHIFT_SPACE;
        Text text = new Text("sout|");
        TemplateExpander expander = expander(text);
        assertFalse(expander.pressed(Key.TAB, false));
        assertFalse(expander.pressed(Key.SPACE, false));
        assertTrue(expander.pressed(Key.SPACE, true));
        assertEquals("System.out.println(\"|\");", text.shown());

        expandKey = CodeTemplates.ExpandKey.ENTER;
        Text entered = new Text("St|");
        assertTrue(expander(entered).pressed(Key.ENTER, false));
        assertEquals("String|", entered.shown());

        expandKey = CodeTemplates.ExpandKey.SPACE;
        Text spaced = new Text("St|");
        assertFalse(expander(spaced).pressed(Key.SPACE, true));
        assertTrue(expander(spaced).pressed(Key.SPACE, false));
    }

    /** What knows a language, as a test has it: it answers at once what it is told to. */
    private static final class Knows implements CodeTemplateResolver {
        private boolean fits = true;
        private final List<Request> asked = new ArrayList<>();
        private final List<Resolution> answers = new ArrayList<>();

        @Override
        public boolean supports(FileObject file) {
            return true;
        }

        @Override
        public boolean fits(FileObject file, String text, int offset, CodeTemplate template) {
            return fits;
        }

        @Override
        public CompletableFuture<Resolution> resolve(Request request) {
            asked.add(request);
            return CompletableFuture.completedFuture(answers.isEmpty() ? Resolution.NONE : answers.remove(0));
        }
    }

    private TemplateExpander expander(Text text, Knows knows) {
        return new TemplateExpander(text, templates, file -> knows, Runnable::run);
    }

    @Test
    public void aTemplateIsNotExpandedWhereItsLanguageSaysItDoesNotFit() {
        Knows knows = new Knows();
        knows.fits = false;
        Text text = new Text("class A {\n    sout|\n}");

        assertFalse("the key is the editor's", expander(text, knows).pressed(Key.TAB, false));
        assertTrue(text.edits.isEmpty());

        knows.fits = true;
        assertTrue(expander(text, knows).pressed(Key.TAB, false));
    }

    @Test
    public void theParametersAreWhatTheLanguageFindsInTheCodeAround() {
        Knows knows = new Knows();
        // The array first, and then, asked again with it, the type that follows it.
        knows.answers.add(new CodeTemplateResolver.Resolution(Map.of("ARR", "names", "IDX", "idx1"), List.of()));
        knows.answers.add(new CodeTemplateResolver.Resolution(Map.of("ARR", "names", "IDX", "idx1"), List.of()));
        Text text = new Text("    fori|");
        TemplateExpander expander = expander(text, knows);

        assertTrue(expander.pressed(Key.TAB, false));

        assertEquals("the first parameter is still the one selected, with the name it was given",
                "    for (int [idx1] = 0; idx1 < names.length; idx1++) {\n        \n    }", text.shown());
        assertEquals("asked again after an answer that changed something, and no more after one that did not",
                2, knows.asked.size());
        CodeTemplateResolver.Request first = knows.asked.get(0);
        assertEquals("the template in its text", "for (int idx = 0; idx < arr.length; idx++) {\n        \n    }",
                first.text().substring(first.start(), first.end()));
        assertEquals(List.of("IDX@13=idx", "ARR@28=arr"), first.parameters().stream()
                .map(placed -> placed.parameter().name() + "@" + placed.offset() + "=" + placed.value()).toList());
        assertEquals("names", knows.asked.get(1).parameters().get(1).value());

        // What the user types is the user's: asked about again, and not written over.
        knows.answers.add(new CodeTemplateResolver.Resolution(Map.of("IDX", "idx1", "ARR", "others"), List.of()));
        type(expander, text, "i");
        assertEquals("    for (int i| = 0; i < others.length; i++) {\n        \n    }", text.shown());
        assertTrue(expander.pressed(Key.TAB, false));
        assertEquals("    for (int i = 0; i < [others].length; i++) {\n        \n    }", text.shown());
    }

    @Test
    public void aTypeFoundIsImportedAndTheTemplateIsFurtherOn() {
        Knows knows = new Knows();
        knows.answers.add(new CodeTemplateResolver.Resolution(Map.of("T", "Iterator"), List.of("java.util.Iterator")));
        Text text = new Text("class A {\n    fixed|\n}") {
            @Override
            public TemplateExpander.Inserted addImport(String qualifiedName) {
                String line = "import " + qualifiedName + ";\n";
                replace(0, 0, line);
                return new TemplateExpander.Inserted(0, line.length());
            }
        };
        TemplateExpander expander = expander(text, knows);

        assertTrue(expander.pressed(Key.TAB, false));

        assertEquals("import java.util.Iterator;\nclass A {\n    Iterator [v] = (Iterator) v;\n}", text.shown());
        type(expander, text, "it");
        assertEquals("the places are known where they are now",
                "import java.util.Iterator;\nclass A {\n    Iterator it| = (Iterator) it;\n}", text.shown());
    }

    @Test
    public void anAnswerThatComesLateIsOfATextThatIsGone() {
        List<Runnable> pending = new ArrayList<>();
        Knows knows = new Knows();
        knows.answers.add(new CodeTemplateResolver.Resolution(Map.of("ARR", "names"), List.of()));
        Text text = new Text("fori|");
        TemplateExpander expander = new TemplateExpander(text, templates, file -> knows, pending::add);
        expander.pressed(Key.TAB, false);
        assertEquals(1, pending.size());

        assertTrue(expander.pressed(Key.ESCAPE, false));
        pending.forEach(Runnable::run);

        assertEquals("for (int [idx] = 0; idx < arr.length; idx++) {\n    \n}", text.shown());
    }

    @Test
    public void aTemplateChosenInTheCompletionIsExpandedOverWhatWasTypedOfIt() {
        Knows knows = new Knows();
        // Not asked where it fits: what listed it has asked.
        knows.fits = false;
        Text text = new Text("    fo|");
        TemplateExpander expander = expander(text, knows);
        CodeTemplate fori = templates.find("text/x-java", "fori").orElseThrow();

        assertTrue(expander.expand(fori, 4));

        assertEquals("    for (int [idx] = 0; idx < arr.length; idx++) {\n        \n    }", text.shown());
        assertEquals(List.of("fo->for (int idx = 0; idx < arr.length; idx++) {\n        \n    }"), text.edits);
        assertTrue(expander.filling());
        type(expander, text, "i");
        assertEquals("    for (int i| = 0; i < arr.length; i++) {\n        \n    }", text.shown());

        Text locked = new Text("fo|");
        locked.editable = false;
        assertFalse(expander(locked, knows).expand(fori, 0));
        assertFalse("not after the caret", expander(new Text("fo|"), knows).expand(fori, 5));
    }
}
