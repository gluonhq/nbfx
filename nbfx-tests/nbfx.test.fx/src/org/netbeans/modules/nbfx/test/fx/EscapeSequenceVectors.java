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
package org.netbeans.modules.nbfx.test.fx;

import java.util.List;

/**
 * Lines as a tool writes them, with escape sequences, and what each says without them: the one
 * grammar that two modules read on their own. The Output window ({@code platform.output}) reads
 * it to show the text, and the build runner ({@code ide.build}) to tell what kind of line it is
 * before the Output window has it - neither can use the other's reader. The tests of both run
 * these lines, so that what a line is classified by is what is shown of it; a sequence one of
 * them learns to read is added here, and the other fails until it reads it too.
 * <p>
 * A line has no line break, and stands alone: a sequence that its line cuts short is dropped as
 * far as it goes. The lone control characters that the Output window drops as well - a bell, a
 * backspace - are not of this grammar and are not here.
 */
public final class EscapeSequenceVectors {

    private static final String ESC = "\u001B";
    private static final String BEL = "\u0007";

    /**
     * A line and what it says.
     *
     * @param written the line as its tool writes it
     * @param shown   the line without its escape sequences
     * @param what    what the line is a case of, for the message of a failure
     */
    public record Line(String written, String shown, String what) {
    }

    private EscapeSequenceVectors() {
    }

    /** The lines, each a case of the grammar. */
    public static List<Line> lines() {
        return List.of(
                new Line("plain", "plain", "no sequence"),
                new Line("[" + ESC + "[1;34mINFO" + ESC + "[m] " + ESC + "[1;32mBUILD SUCCESS" + ESC + "[m",
                        "[INFO] BUILD SUCCESS", "SGR, as Maven colours a line"),
                new Line(ESC + "[1m> Task :run" + ESC + "[m" + ESC + "[0K", "> Task :run", "SGR and erase in line, as Gradle"),
                new Line(ESC + "[38;5;196mred" + ESC + "[0m " + ESC + "[48;2;1;2;3mrgb" + ESC + "[m", "red rgb",
                        "SGR of the 256 colours and of RGB"),
                new Line(ESC + "[38:2::1:2:3mcolon" + ESC + "[m", "colon", "SGR with colons between its parameters"),
                new Line("a" + ESC + "[2K" + ESC + "[1A" + ESC + "[?25l" + ESC + "[10;20Hb", "ab",
                        "control sequences that are not SGR, one private"),
                new Line("a" + ESC + "[>4;2m" + ESC + "[1 mb", "ab", "control sequences with a private marker and an intermediate"),
                new Line("a" + ESC + "]0;title" + BEL + ESC + "]2;title" + ESC + "\\b", "ab", "strings ended by BEL and by ST"),
                new Line("a " + ESC + "]8;;http://localhost/" + ESC + "\\link" + ESC + "]8;;" + BEL + " b", "a link b",
                        "a hyperlink around its text"),
                new Line("a" + ESC + "Pdevice" + ESC + "\\" + ESC + "_app" + ESC + "\\" + ESC + "^private" + ESC + "\\" + ESC + "Xstring"
                        + ESC + "\\b", "ab", "the other strings: DCS, APC, PM, SOS"),
                new Line("a" + ESC + "(B" + ESC + "7" + ESC + "=b", "ab", "sequences of two and three characters"),
                new Line("a" + ESC + "cb", "ab", "a reset"),
                new Line("before " + ESC + "]0;a title with no end", "before ", "a string its line cuts short"),
                new Line("before " + ESC + "]0;title" + ESC + "[1mafter", "before after", "a string another sequence interrupts"),
                new Line("cut" + ESC + "[38;5", "cut", "a control sequence its line cuts short"),
                new Line("lone" + ESC, "lone", "an escape its line cuts short"),
                new Line("a" + ESC + "[" + "1;".repeat(300) + "mb", "ab", "a control sequence with more parameters than are read"));
    }
}
