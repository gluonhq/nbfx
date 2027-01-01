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
package org.netbeans.api.nbfx.codetemplates;

import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Parameter;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Part;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Text;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The text of a code template, read as NetBeans writes it. */
public class CodeTemplateTextTest {

    @Test
    public void theTextIsWhatIsInsertedAndTheParametersBetween() {
        CodeTemplateText sout = CodeTemplateText.parse("System.out.println(\"${cursor}\");");

        List<Part> parts = sout.parts();
        assertEquals(3, parts.size());
        assertEquals(new Text("System.out.println(\""), parts.get(0));
        assertEquals(new Parameter("cursor", Map.of(), true), parts.get(1));
        assertEquals(new Text("\");"), parts.get(2));
        assertTrue("the caret is no place to fill in", sout.parameters().isEmpty());
        assertEquals("System.out.println(\"|\");", sout.preview("|"));
        assertEquals("System.out.println(\"\");", sout.preview(""));
    }

    @Test
    public void aNameWrittenAgainIsTheSameParameter() {
        CodeTemplateText fori = CodeTemplateText.parse("for (int ${IDX newVarName default=\"idx\"} = 0; ${IDX} < "
                + "${ARR array default=\"arr\"}.length; ${IDX}++) {\n    ${selection}${cursor}\n}\n");

        List<Parameter> parameters = fori.parameters();
        assertEquals(List.of("IDX", "ARR"), parameters.stream().map(Parameter::name).toList());
        Parameter index = parameters.get(0);
        assertEquals("idx", index.defaultValue());
        assertEquals("a hint with no value", "true", index.hint("newVarName"));
        assertNull(index.hint("array"));
        assertTrue(index.editable());
        long written = fori.parts().stream().filter(part -> part instanceof Parameter p && p.name().equals("IDX")).count();
        assertEquals(3, written);
        long masters = fori.parts().stream().filter(part -> part instanceof Parameter p && p.name().equals("IDX")
                && p.master()).count();
        assertEquals("the first of them is the one typed in", 1, masters);
        assertTrue(fori.takesSelection());
        assertFalse(fori.noIndent());
        assertEquals("for (int idx = 0; idx < arr.length; idx++) {\n    |\n}\n", fori.preview("|"));
    }

    @Test
    public void whatIsSaidOfAParameterIsReadAsItIsWritten() {
        CodeTemplateText text = CodeTemplateText.parse("${IT_TYPE rightSideType type=\"java.util.Iterator\" "
                + "default=\"Iterator\" editable=false} ${CATCH default=\"catch (Exception e) {\\n}\" editable=false}"
                + "${Q default=\"say \\\"hi\\\" in C:\\\\dir \\x\"}${plain}${no-indent}");

        Parameter type = (Parameter) text.parts().get(0);
        assertEquals("java.util.Iterator", type.hint("type"));
        assertEquals("Iterator", type.defaultValue());
        assertFalse("it says it is not one to type in", type.editable());
        assertEquals(List.of("rightSideType", "type", "default", "editable"), List.copyOf(type.hints().keySet()));
        Parameter caught = (Parameter) text.parts().get(2);
        assertEquals("a new line written as one", "catch (Exception e) {\n}", caught.defaultValue());
        Parameter quoted = (Parameter) text.parts().get(3);
        assertEquals("say \"hi\" in C:\\dir \\x", quoted.defaultValue());
        Parameter plain = (Parameter) text.parts().get(4);
        assertEquals("with no value said, its name", "plain", plain.defaultValue());
        assertTrue(text.noIndent());
        assertEquals("what is not typed in is still a parameter with a value", 4, text.parameters().size());
    }

    @Test
    public void aDollarAndWhatIsNotClosedAreText() {
        assertEquals(List.of(new Text("costs $5 and ${not} a parameter, $x, $")),
                CodeTemplateText.parse("costs $$5 and $${not} a parameter, $x, $").parts());
        assertEquals(List.of(new Text("open ${name default=\"x")),
                CodeTemplateText.parse("open ${name default=\"x").parts());
        assertEquals(List.of(new Text("open ${name")), CodeTemplateText.parse("open ${name").parts());
        assertTrue(CodeTemplateText.parse("").parts().isEmpty());
        assertTrue(CodeTemplateText.parse(null).parts().isEmpty());
    }

    @Test
    public void aTemplateSaysWhereItFitsAndGivesItsTextRead() {
        CodeTemplate psvm = new CodeTemplate("psvm", null, "public static void main(String[] args) {\n    ${cursor}\n}\n",
                List.of("CLASS"));

        assertEquals("", psvm.description());
        assertTrue(psvm.fitsIn("CLASS"));
        assertFalse(psvm.fitsIn("BLOCK"));
        assertEquals("public static void main(String[] args) {\n    |\n}\n", psvm.parsed().preview("|"));
    }
}
