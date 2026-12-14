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
package org.netbeans.modules.nbfx.platform.editor.codearea;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Verifies what the tool bar of an editor makes of whole lines: shifted, commented, uncommented. */
public class LineEditsTest {

    @Test
    public void linesAreShiftedAStepAndBlankOnesLeftAlone() {
        assertEquals(List.of("    a", "", "        b", "  "), LineEdits.shiftRight(List.of("a", "", "    b", "  ")));
        // Up to a step of spaces, or one tab; what has none stays.
        assertEquals(List.of("a", "  b", "c", "\td", "", "e"),
                LineEdits.shiftLeft(List.of("    a", "      b", "  c", "\t\td", "", "e")));
    }

    @Test
    public void linesAreCommentedAtTheirStartAndUncommentedAfterTheirIndentation() {
        assertEquals(List.of("//int a;", "//    int b;", "//"), LineEdits.comment(List.of("int a;", "    int b;", ""), "//", ""));
        assertEquals(List.of("int a;", "    int b;", "    int c;", "plain", ""),
                LineEdits.uncomment(List.of("//int a;", "//    int b;", "    //int c;", "plain", "//"), "//", ""));
    }

    @Test
    public void aCommentThatIsClosedIsPutAroundTheLineAndTakenOffWhole() {
        assertEquals(List.of("<!--<a/>-->", "<!--  <b/>-->"), LineEdits.comment(List.of("<a/>", "  <b/>"), "<!--", "-->"));
        assertEquals(List.of("<a/>", "  <b/>", "<!-- open", "<c/>"),
                LineEdits.uncomment(List.of("<!--<a/>-->", "  <!--<b/>-->  ", "<!-- open", "<c/>"), "<!--", "-->"));
        assertEquals(List.of("a { }"), LineEdits.uncomment(LineEdits.comment(List.of("a { }"), "/*", "*/"), "/*", "*/"));
    }

    @Test
    public void linesIndentedWithTabsAreShiftedByATab() {
        assertEquals(List.of("\t\ta", "\tb", ""), LineEdits.shiftRight(List.of("\ta", "b", "")));
        assertEquals(List.of("\ta", "b", ""), LineEdits.shiftLeft(List.of("\t\ta", "\tb", "")));
        // With spaces alone, a step of spaces as ever.
        assertEquals(List.of("     a"), LineEdits.shiftRight(List.of(" a")));
    }

    @Test
    public void theSpaceAfterTheCommentIsOfTheLine() {
        // What follows the prefix is the line as it was: a space written there stays.
        assertEquals(List.of(" x", "  y"), LineEdits.uncomment(List.of("// x", "  //y"), "//", ""));
        assertEquals(List.of("// x"), LineEdits.comment(List.of(" x"), "//", ""));
    }

    @Test
    public void theStepIsThatOfTheTextAndFourOfATextThatDoesNotTell() {
        // By two, by four, by three: how much further in a line is than the one before it.
        assertEquals(2, LineEdits.stepOf(List.of("a:", "  b:", "    c: 1", "  d: 2")));
        assertEquals(4, LineEdits.stepOf(List.of("class A {", "    void a() {", "        b();", "    }", "}")));
        assertEquals(3, LineEdits.stepOf(List.of("if a", "   b", "      c")));
        // A line that goes on from the one before is further in by more, and there are fewer.
        assertEquals(2, LineEdits.stepOf(List.of("a {", "  b(c,", "      d);", "  e {", "    f();", "  }", "}")));
        // As often one as the other: the least.
        assertEquals(2, LineEdits.stepOf(List.of("a", "    b", "c", "  d")));
        // The lines of a comment are one space in from where it starts, and say nothing.
        assertEquals(4, LineEdits.stepOf(List.of("/**", " * A.", " */", "class A {", "    /**", "     * b.",
                "     */", "    int b;", "}")));
        // Nor do lines indented with tabs, blank lines, or one space.
        assertEquals(LineEdits.STEP, LineEdits.stepOf(List.of("a", "\tb", "\t\tc", "", " d")));
        assertEquals(LineEdits.STEP, LineEdits.stepOf(List.of()));
        assertEquals(LineEdits.STEP, LineEdits.stepOf(List.of("a", "b")));
    }

    @Test
    public void linesAreShiftedByTheStepTheyAreGiven() {
        assertEquals(List.of("  a", "", "    b"), LineEdits.shiftRight(List.of("a", "", "  b"), 2));
        assertEquals(List.of("a", "  b", " c", "d"), LineEdits.shiftLeft(List.of("  a", "    b", "   c", " d"), 2));
        // A tab is a tab, whatever the step.
        assertEquals(List.of("\t\ta", "\tb"), LineEdits.shiftRight(List.of("\ta", "b"), 2));
        assertEquals(List.of("a"), LineEdits.shiftLeft(List.of("\ta"), 2));
    }

    @Test
    public void aTextThatDoesNotTellItsStepTakesTheOneSetInTheEditor() {
        assertEquals(2, LineEdits.stepOf(List.of("a", "b"), 2));
        assertEquals(8, LineEdits.stepOf(List.of(), 8));
        // One that tells keeps its own, whatever is set.
        assertEquals(4, LineEdits.stepOf(List.of("a {", "    b", "}"), 2));
        assertEquals(2, LineEdits.stepOf(List.of("a:", "  b: 1"), 8));
    }
}
