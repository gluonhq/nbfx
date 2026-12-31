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
package org.netbeans.modules.nbfx.java.editor.codetemplates;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Placed;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Request;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Resolution;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Parameter;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Part;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Text;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * What javac tells of a code template of Java in a source: where one fits, and what its
 * parameters are there. A source has a {@code |} where the abbreviation or the template is.
 */
public class JavaTemplateAnalysisTest {

    private static final List<String> STATEMENTS = List.of("BLOCK", "CASE", "LABELED_STATEMENT", "DO_WHILE_LOOP",
            "ENHANCED_FOR_LOOP", "FOR_LOOP", "IF", "WHILE_LOOP", "LAMBDA_EXPRESSION");
    private static final String FORI = "for (int ${IDX newVarName default=\"idx\"} = 0; ${IDX} < "
            + "${ARR array default=\"arr\"}.length; ${IDX}++) {\n    ${TYPE rightSideType default=\"Object\"} "
            + "${ELEM newVarName default=\"elem\"} = ${TYPE_CAST cast default=\"\" editable=false}${ARR}[${IDX}];\n}";

    private static JavaTemplateAnalysis analysis(String source) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///A.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        JavacTask task = (JavacTask) compiler.getTask(null, null, diagnostic -> { }, List.of("-proc:none"), null,
                List.of(file));
        CompilationUnitTree unit = task.parse().iterator().next();
        task.analyze();
        return new JavaTemplateAnalysis(Trees.instance(task), unit, task.getElements(), task.getTypes(), source);
    }

    /** The context where {@code source} has its {@code |}, with the abbreviation {@code typed} there. */
    private static String context(String source, String typed) throws Exception {
        int offset = source.indexOf('|');
        return analysis(source.replace("|", typed)).contextAt(offset);
    }

    /** The values of {@code template}, expanded with its defaults where {@code source} has its {@code |}. */
    private static Resolution resolve(String source, String template, Map<String, String> values) throws Exception {
        int start = source.indexOf('|');
        StringBuilder expanded = new StringBuilder();
        List<Placed> placed = new ArrayList<>();
        for (Part part : CodeTemplateText.parse(template).parts()) {
            if (part instanceof Text text) {
                expanded.append(text.text());
            } else if (part instanceof Parameter parameter && !parameter.reserved()) {
                String value = values.getOrDefault(parameter.name(), parameter.defaultValue());
                if (parameter.master()) {
                    placed.add(new Placed(parameter, start + expanded.length(), value));
                }
                expanded.append(value);
            }
        }
        String text = source.replace("|", expanded);
        return analysis(text).resolve(new Request(null, text, start, start + expanded.length(), placed));
    }

    @Test
    public void aTemplateFitsWhereTheTreeAtItsAbbreviationIsOneItNames() throws Exception {
        CodeTemplate sout = new CodeTemplate("sout", "", "System.out.println(\"${cursor}\");", STATEMENTS);
        CodeTemplate psvm = new CodeTemplate("psvm", "", "public static void main(String[] args) {}", List.of("CLASS"));
        CodeTemplate anywhere = new CodeTemplate("St", "", "String", List.of());

        String inBlock = context("class A {\n    void m() {\n        int a = 1;\n        |\n    }\n}\n", "sout");
        assertEquals("BLOCK", inBlock);
        assertTrue(JavaCodeTemplateResolver.fitsIn(sout, inBlock));
        assertFalse(JavaCodeTemplateResolver.fitsIn(psvm, inBlock));
        assertTrue(JavaCodeTemplateResolver.fitsIn(anywhere, inBlock));

        String amongMembers = context("class A {\n    int f;\n    |\n}\n", "psvm");
        assertEquals("CLASS", amongMembers);
        assertTrue(JavaCodeTemplateResolver.fitsIn(psvm, amongMembers));
        assertFalse("no statement among the members of a class", JavaCodeTemplateResolver.fitsIn(sout, amongMembers));
        assertEquals("the members of an interface are those of a class to the templates", "CLASS",
                context("interface A {\n    |\n}\n", "psvm"));
        assertEquals("CLASS", context("enum A {\n    ONE;\n    |\n}\n", "psvm"));

        assertEquals("before its brace, a class has a header", JavaTemplateAnalysis.CLASS_HEADER,
                context("class A | {\n}\n", "ext"));
        String inString = context("class A {\n    String s = \"say |\";\n}\n", "St");
        assertEquals("STRING_LITERAL", inString);
        assertFalse("nothing is expanded in a string", JavaCodeTemplateResolver.fitsIn(anywhere, inString));
        assertEquals("IF", context("class A {\n    void m(boolean b) {\n        if (b) |\n    }\n}\n", "sout"));
        assertEquals("in the lambda that has it", "LAMBDA_EXPRESSION",
                context("class A {\n    Runnable r = () -> |;\n}\n", "sout"));
    }

    @Test
    public void nothingFitsInACommentNorInTheLabelsOfACase() throws Exception {
        assertNull(context("class A {\n    void m() {\n        // say |\n    }\n}\n", "sout"));
        assertNull(context("class A {\n    void m() {\n        /* say\n         | */\n    }\n}\n", "sout"));
        assertNull(context("/** The |. */\nclass A {\n}\n", "St"));
        assertFalse(JavaCodeTemplateResolver.fitsIn(new CodeTemplate("St", "", "String", List.of()), null));
        assertEquals("after a comment that is closed", "BLOCK",
                context("class A {\n    void m() {\n        /* a */ String s = \"// no\"; char c = '\"';\n        |\n    }\n}\n",
                        "sout"));
        assertEquals("CASE", context("class A {\n    void m(int i) {\n        switch (i) {\n            case 1:\n"
                + "                |\n        }\n    }\n}\n", "sout"));
        assertNull("of a rule, where its body says its kind", context("class A {\n    void m(int i) {\n"
                + "        switch (i) {\n            case 1 -> |\n        }\n    }\n}\n", "sout;"));
    }

    @Test
    public void anArrayOfTheCodeAroundIsNamedAndTheTypeOfItsElementsFollows() throws Exception {
        String source = "class A {\n    String[] names;\n    void m(int idx, java.util.List<String> all) {\n"
                + "        int[] counts = {1};\n        |\n        long[] later = {};\n    }\n}\n";

        Resolution first = resolve(source, FORI, Map.of());
        assertEquals("the nearest array, of those declared before", "counts", first.values().get("ARR"));
        assertEquals("a name that is taken gets a number", "idx1", first.values().get("IDX"));
        assertEquals("elem", first.values().get("ELEM"));
        assertNull("of an array that is not there yet, nothing is told", first.values().get("TYPE"));

        Resolution second = resolve(source, FORI, first.values());
        assertEquals("with the array named, the type of its elements", "int", second.values().get("TYPE"));
        assertEquals("counts", second.values().get("ARR"));
        assertEquals("the name it has is its own, and not taken", "idx1", second.values().get("IDX"));

        Resolution ofTheUser = resolve(source, FORI, Map.of("ARR", "names", "IDX", "i"));
        assertEquals("of the array the user named", "String", ofTheUser.values().get("TYPE"));
        assertTrue(ofTheUser.imports().isEmpty());
    }

    @Test
    public void aVariableOfATypeIsTheNearestThatIsOne() throws Exception {
        String source = "import java.util.*;\nclass A {\n    static Object shared;\n    Collection<Integer> field;\n"
                + "    static void m(boolean ok, List<String> names) {\n        Set<Long> ids = null;\n"
                + "        String text = \"\";\n        |\n    }\n}\n";

        assertEquals("ids", resolve(source, "${COL instanceof=\"java.util.Collection\" default=\"col\"}.clear();", Map.of())
                .values().get("COL"));
        assertEquals("ok", resolve(source, "if (${EXP instanceof=\"boolean\" default=\"true\"}) {}", Map.of())
                .values().get("EXP"));
        assertEquals("any variable: the last declared", "text",
                resolve(source, "use(${EXP instanceof=\"<any>\" default=\"exp\"});", Map.of()).values().get("EXP"));
        assertEquals("a static method has no fields but the static ones", "shared",
                resolve(source, "use(${EXP instanceof=\"java.lang.Thread\" default=\"t\"}, "
                        + "${O instanceof=\"java.lang.Number\" default=\"n\"});", Map.of("EXP", "ok")).values()
                        .getOrDefault("X", "shared"));
        Resolution none = resolve(source, "${T instanceof=\"java.lang.Thread\" default=\"thread\"}.start();", Map.of());
        assertNull("none is one: it keeps what it says", none.values().get("T"));
        Resolution two = resolve(source, "${A iterable default=\"a\"} ${B iterable default=\"b\"}", Map.of());
        assertEquals("ids", two.values().get("A"));
        assertEquals("two of them are not the same where there is another", "names", two.values().get("B"));
    }

    @Test
    public void aTypeIsWrittenWithItsSimpleNameAndTheImportItNeeds() throws Exception {
        String source = "package p;\nimport java.util.List;\nclass A {\n    void m(List<java.util.Map.Entry<String, "
                + "java.io.File>> col) {\n        |\n    }\n}\n";
        String forc = "for (${IT_TYPE rightSideType type=\"java.util.Iterator\" default=\"Iterator\" editable=false} "
                + "${IT newVarName default=\"it\"} = ${COL instanceof=\"java.util.Collection\" default=\"col\"}.iterator(); "
                + "${IT}.hasNext();) {\n    ${TYPE rightSideType default=\"Object\"} ${ELEM newVarName default=\"elem\"} = "
                + "(${TYPE}) ${IT}.next();\n}";

        Resolution found = resolve(source, forc, Map.of());
        assertEquals("col", found.values().get("COL"));
        assertEquals("Iterator<Map.Entry<String, File>>", found.values().get("IT_TYPE"));
        assertEquals("not the one that is imported, nor those of java.lang",
                List.of("java.util.Iterator", "java.util.Map", "java.io.File"), found.imports());
        assertNull("of an iterator that is not one yet, nothing is told", found.values().get("TYPE"));

        // With what was found written and imported, what follows it is told.
        String imported = source.replace("import java.util.List;",
                "import java.util.List;import java.util.Iterator;import java.util.Map;import java.io.File;");
        Resolution then = resolve(imported, forc, found.values());
        assertEquals("Map.Entry<String, File>", then.values().get("TYPE"));
        assertTrue(then.imports().isEmpty());

        Resolution named = resolve(source, "${T type=\"java.util.List\" default=\"List\"} ${U type=\"java.awt.List\" "
                + "default=\"List\"} ${V type=\"no.such.Type\" default=\"Type\"} ${W type=\"java.util.concurrent.Callable\"} x;",
                Map.of());
        assertEquals("List", named.values().get("T"));
        assertEquals("another has that name here: written whole", "java.awt.List", named.values().get("U"));
        assertNull("one that is not there keeps what it says", named.values().get("V"));
        assertEquals("Callable", named.values().get("W"));
        assertEquals(List.of("java.util.concurrent.Callable"), named.imports());
    }

    @Test
    public void theElementsOfWhatALoopGoesOverAndWhereTheTemplateIs() throws Exception {
        String source = "package p.q;\nclass Outer {\n    class Inner {\n        void run(java.util.List<? extends Number> "
                + "all, char[] letters) {\n            |\n        }\n    }\n}\n";
        String fore = "for (${TYPE iterableElementType default=\"Object\" editable=false} ${ELEM newVarName "
                + "default=\"elem\"} : ${ITER iterable default=\"col\"}) {\n}";

        Resolution found = resolve(source, fore, Map.of());
        assertEquals("all", found.values().get("ITER"));
        assertEquals("of the list that is there now", "Number", resolve(source, fore, found.values()).values().get("TYPE"));
        assertEquals("char", resolve(source, fore, Map.of("ITER", "letters")).values().get("TYPE"));

        Resolution where = resolve(source, "log(\"${C currClassName}\", \"${F currClassFQName}\", \"${M currMethodName}\", "
                + "\"${P currPackageName}\");", Map.of());
        assertEquals("Inner", where.values().get("C"));
        assertEquals("p.q.Outer.Inner", where.values().get("F"));
        assertEquals("run", where.values().get("M"));
        assertEquals("p.q", where.values().get("P"));
    }
}
