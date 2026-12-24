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
package org.netbeans.modules.nbfx.platform.output;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.netbeans.modules.nbfx.test.fx.EscapeSequenceVectors;

/**
 * Verifies what is left of the text written to a console once its escape sequences are read, and
 * the style each stretch of it is given.
 */
public class AnsiParserTest {

    private static final String ESC = "\u001B";

    private final AnsiParser parser = new AnsiParser();
    private final List<String> stretches = new ArrayList<>();

    /** Feeds {@code text} and gives what came out of it, each stretch as {@code text} or {@code text{how}}. */
    private String feed(String text) {
        stretches.clear();
        parser.feed(text, (shown, style) -> stretches.add(shown + describe(style)));
        return String.join("|", stretches);
    }

    private static String describe(AnsiStyle style) {
        if (style == AnsiStyle.NONE) {
            return "";
        }
        List<String> how = new ArrayList<>();
        if (style.foreground() != AnsiStyle.DEFAULT) {
            how.add("fg=" + AnsiStyle.css(style.foreground()));
        }
        if (style.background() != AnsiStyle.DEFAULT) {
            how.add("bg=" + AnsiStyle.css(style.background()));
        }
        if (style.bold()) {
            how.add("bold");
        }
        if (style.faint()) {
            how.add("faint");
        }
        if (style.italic()) {
            how.add("italic");
        }
        if (style.underline()) {
            how.add("underline");
        }
        if (style.strikethrough()) {
            how.add("strike");
        }
        if (style.inverse()) {
            how.add("inverse");
        }
        return "{" + String.join(",", how) + "}";
    }

    /**
     * What is shown of a line is what the build runner classifies it by: the lines both read,
     * each by a reader of its own.
     */
    @Test
    public void aLineIsShownAsTheBuildRunnerReadsIt() {
        for (EscapeSequenceVectors.Line line : EscapeSequenceVectors.lines()) {
            StringBuilder shown = new StringBuilder();
            new AnsiParser().feed(line.written(), (text, style) -> shown.append(text));
            assertEquals(line.what(), line.shown(), shown.toString());
        }
    }

    @Test
    public void textWithoutSequencesIsOneStretch() {
        assertEquals("BUILD SUCCESS\n", feed("BUILD SUCCESS\n"));
    }

    /** A line of Maven, as it writes it to a terminal. */
    @Test
    public void aLineOfMaven() {
        assertEquals("[|INFO{fg=-nbfx-output-ansi-blue,bold}|] |BUILD SUCCESS{fg=-nbfx-output-ansi-green,bold}|\n",
                feed("[" + ESC + "[1;34mINFO" + ESC + "[m] " + ESC + "[1;32mBUILD SUCCESS" + ESC + "[m\n"));
    }

    @Test
    public void theColoursOfTheThemeAndTheirBrightOnes() {
        assertEquals("a{fg=-nbfx-output-ansi-black}|b{fg=-nbfx-output-ansi-white}"
                + "|c{fg=-nbfx-output-ansi-bright-black}|d{fg=-nbfx-output-ansi-bright-white}",
                feed(ESC + "[30ma" + ESC + "[37mb" + ESC + "[90mc" + ESC + "[97md"));
        assertEquals("a{fg=-nbfx-output-ansi-bright-white,bg=-nbfx-output-ansi-red}"
                + "|b{fg=-nbfx-output-ansi-bright-white,bg=-nbfx-output-ansi-bright-cyan}",
                feed(ESC + "[41ma" + ESC + "[106mb"));
    }

    @Test
    public void theColoursOfThe256AndThoseOfRedGreenAndBlue() {
        assertEquals("a{fg=-nbfx-output-ansi-bright-red}", feed(ESC + "[0;38;5;9ma"));
        // The cube of colours and the greys, as every terminal has them.
        assertEquals("a{fg=#FF0000}", feed(ESC + "[0;38;5;196ma"));
        assertEquals("a{fg=#5F87AF}", feed(ESC + "[0;38;5;67ma"));
        assertEquals("a{fg=#080808}|b{fg=#EEEEEE}", feed(ESC + "[0;38;5;232ma" + ESC + "[38;5;255mb"));
        assertEquals("a{fg=#0A141E,bg=#FFFEFD}", feed(ESC + "[0;38;2;10;20;30;48;2;255;254;253ma"));
        // With colons, and with the id of a colour space before the values.
        assertEquals("a{fg=#0A141E}|b{fg=#010203}|c{fg=#00D700}",
                feed(ESC + "[0;38:2:10:20:30ma" + ESC + "[38:2::1:2:3mb" + ESC + "[38:5:40mc"));
    }

    @Test
    public void whatIsTurnedOnIsTurnedOff() {
        assertEquals("a{bold,faint,italic,underline,strike,inverse}", feed(ESC + "[1;2;3;4;7;9ma"));
        assertEquals("b{italic,underline,strike,inverse}", feed(ESC + "[22mb"));
        assertEquals("c{strike}", feed(ESC + "[23;24;27mc"));
        assertEquals("d", feed(ESC + "[29md"));
        assertEquals("e{fg=-nbfx-output-ansi-red,bg=-nbfx-output-ansi-blue}|f{bg=-nbfx-output-ansi-blue}|g",
                feed(ESC + "[31;44me" + ESC + "[39mf" + ESC + "[49mg"));
        assertEquals("h{underline}|i", feed(ESC + "[4:3mh" + ESC + "[4:0mi"));
    }

    @Test
    public void aResetGivesTheSameStyleAsNoSequence() {
        parser.feed(ESC + "[1;31mred" + ESC + "[0m", (shown, style) -> { });
        assertSame(AnsiStyle.NONE, parser.style());
        parser.feed(ESC + "[1m" + ESC + "[22m", (shown, style) -> { });
        assertSame(AnsiStyle.NONE, parser.style());
    }

    /** The style lasts, and a sequence cut where its writer flushed is read when the rest comes. */
    @Test
    public void aStyleAndASequenceGoOnFromOneFeedToTheNext() {
        assertEquals("a{fg=-nbfx-output-ansi-red}", feed(ESC + "[31ma"));
        assertEquals("b{fg=-nbfx-output-ansi-red}", feed("b" + ESC));
        assertEquals("", feed("[1"));
        assertEquals("c{fg=-nbfx-output-ansi-green,bold}", feed(";32mc"));
        parser.reset();
        assertEquals("d", feed("d"));
    }

    @Test
    public void theOtherSequencesAreDropped() {
        // The cursor moved, the line erased, the cursor hidden.
        assertEquals("ab", feed("a" + ESC + "[2K" + ESC + "[1A" + ESC + "[?25l" + ESC + "[10;20Hb"));
        // The title of the window, ended either way, and a hyperlink around its text.
        assertEquals("ab", feed("a" + ESC + "]0;title\u0007" + ESC + "]2;title" + ESC + "\\b"));
        assertEquals("link", feed(ESC + "]8;;http://localhost/" + ESC + "\\link" + ESC + "]8;;" + ESC + "\\"));
        // A set of characters chosen, the cursor saved, the keypad set.
        assertEquals("ab", feed("a" + ESC + "(B" + ESC + "7" + ESC + "=b"));
        // An m that is not of a style: with a private mark, or with a byte before it.
        assertEquals("ab", feed("a" + ESC + "[>4;2m" + ESC + "[1 mb"));
    }

    @Test
    public void controlCharactersAreDroppedButTheBreaksAndTheTab() {
        assertEquals("a\tb\r\nc", feed("a\tb\u0007\b\r\n\u0000c\u007F"));
    }

    /** A sequence that never ends takes no more than its line. */
    @Test
    public void aSequenceALineBreakInterruptsIsGivenUp() {
        assertEquals("a\nb", feed("a" + ESC + "[31\nb"));
        assertEquals("a\nb", feed("a" + ESC + "]0;title\nb"));
        assertEquals("a\nb", feed("a" + ESC + "\nb"));
    }

    @Test
    public void whatIsNotAStyleChangesNothing() {
        assertEquals("a", feed(ESC + "[5;8;10;53;58;5;1;999ma"));
        // A colour that is not one: the rest of its sequence cannot be told from its values.
        assertEquals("b", feed(ESC + "[38;7;1mb"));
        assertEquals("c", feed(ESC + "[38;5;256m" + ESC + "[38;2;300;0;0mc"));
    }
}
