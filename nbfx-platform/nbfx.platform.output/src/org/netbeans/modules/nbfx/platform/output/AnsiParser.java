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

/**
 * Reads the escape sequences out of the text written to a console, as a terminal would: the text
 * comes out without them, each stretch with the {@linkplain AnsiStyle style} the SGR sequences
 * before it asked for. Every other sequence - moving the cursor, erasing, the title of the
 * window, a hyperlink - is dropped, and so are the control characters but the line break, the
 * carriage return and the tab.
 * <p>
 * The style and a sequence cut short are kept from one {@link #feed} to the next, as a writer
 * sends its text in pieces. A sequence that a line break or another control character interrupts
 * is given up, so one that never ends does not swallow the text after it. Not thread-safe.
 * <p>
 * Its limits, by choice:
 * <ul>
 * <li>A sequence starts with ESC. The control characters of 8 bits that stand for ESC and the
 * character after it (U+0080 to U+009F, as U+009B for {@code ESC [}) are not read: they are not
 * used in text that is UTF-8, which is what is written to a console, and are left in the text
 * as any other character.</li>
 * <li>An SGR sequence with more than {@value #MAX_PARAMETERS} characters of parameters is
 * dropped whole and changes no style: no writer sends one.</li>
 * <li>A console has one parser, and so one style, for all that is written to it: a colour the
 * output stream of a process sets and does not reset is also that of what its error stream
 * writes next.</li>
 * </ul>
 */
final class AnsiParser {

    /** Receives the text, in order, without its escape sequences. */
    @FunctionalInterface
    interface Sink {

        /** {@code text}, never empty, to be drawn as {@code style}. */
        void text(String text, AnsiStyle style);
    }

    private static final char ESC = '\u001B';
    private static final char BEL = '\u0007';
    /** A sequence of parameters longer than this is not an SGR one. */
    private static final int MAX_PARAMETERS = 256;

    private enum State {
        /** Text to show. */
        TEXT,
        /** After ESC. */
        ESCAPE,
        /** After ESC and bytes that say another follows: a sequence of three or more characters. */
        ESCAPE_INTERMEDIATE,
        /** In a control sequence, after {@code ESC [}. */
        CONTROL,
        /** In a string up to its terminator: {@code ESC ]} and the like. */
        STRING,
        /** After ESC in a string: the terminator when {@code \} follows. */
        STRING_ESCAPE
    }

    private State state = State.TEXT;
    /** The parameters of the control sequence being read. */
    private final StringBuilder parameters = new StringBuilder();
    /** Whether the control sequence being read is not one this parser understands. */
    private boolean unknown;

    private int foreground = AnsiStyle.DEFAULT;
    private int background = AnsiStyle.DEFAULT;
    private boolean bold;
    private boolean faint;
    private boolean italic;
    private boolean underline;
    private boolean strikethrough;
    private boolean inverse;
    /** The style of the fields above, or {@code null} after one of them changed. */
    private AnsiStyle style = AnsiStyle.NONE;

    /** Forgets the style and any sequence cut short: the console was cleared. */
    void reset() {
        state = State.TEXT;
        parameters.setLength(0);
        resetStyle();
    }

    /** The style the next text is drawn as. */
    AnsiStyle style() {
        if (style == null) {
            style = new AnsiStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
            if (style.equals(AnsiStyle.NONE)) {
                style = AnsiStyle.NONE;
            }
        }
        return style;
    }

    /** Reads {@code text}, passing what is to be shown of it to {@code sink}, a stretch for each style. */
    void feed(String text, Sink sink) {
        StringBuilder plain = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (state) {
                case TEXT -> {
                    if (c == ESC) {
                        state = State.ESCAPE;
                    } else if (c >= ' ' && c != '\u007F' || c == '\n' || c == '\r' || c == '\t') {
                        plain.append(c);
                    }
                }
                case ESCAPE -> {
                    if (c == '[') {
                        state = State.CONTROL;
                        parameters.setLength(0);
                        unknown = false;
                    } else if (c == ']' || c == 'P' || c == 'X' || c == '^' || c == '_') {
                        state = State.STRING;
                    } else if (c >= ' ' && c <= '/') {
                        state = State.ESCAPE_INTERMEDIATE;
                    } else if (c >= '0' && c <= '~') {
                        state = State.TEXT;
                    } else if (c != ESC) {
                        i = giveUp(i);
                    }
                }
                case ESCAPE_INTERMEDIATE -> {
                    if (c >= '0' && c <= '~') {
                        state = State.TEXT;
                    } else if (c < ' ' || c > '/') {
                        i = giveUp(i);
                    }
                }
                case CONTROL -> {
                    if (c >= '0' && c <= '?') {
                        if (parameters.length() < MAX_PARAMETERS) {
                            parameters.append(c);
                        } else {
                            unknown = true;
                        }
                    } else if (c >= ' ' && c <= '/') {
                        unknown = true;
                    } else if (c >= '@' && c <= '~') {
                        state = State.TEXT;
                        if (c == 'm' && !unknown && !isPrivate()) {
                            // What was read so far is of the style before this sequence.
                            flush(plain, sink);
                            selectGraphicRendition(parameters.toString());
                        }
                    } else if (c == ESC) {
                        state = State.ESCAPE;
                    } else {
                        i = giveUp(i);
                    }
                }
                case STRING -> {
                    if (c == BEL) {
                        state = State.TEXT;
                    } else if (c == ESC) {
                        state = State.STRING_ESCAPE;
                    } else if (c == '\n') {
                        i = giveUp(i);
                    }
                }
                case STRING_ESCAPE -> {
                    if (c == '\\') {
                        state = State.TEXT;
                    } else {
                        // Not the terminator: an escape sequence of its own.
                        state = State.ESCAPE;
                        i--;
                    }
                }
            }
        }
        flush(plain, sink);
    }

    /** Gives up the sequence being read; the character at {@code i} is read again, as text. */
    private int giveUp(int i) {
        state = State.TEXT;
        return i - 1;
    }

    private void flush(StringBuilder plain, Sink sink) {
        if (plain.length() > 0) {
            sink.text(plain.toString(), style());
            plain.setLength(0);
        }
    }

    /** Whether the parameters read are of a private sequence, which {@code m} does not make an SGR one. */
    private boolean isPrivate() {
        if (parameters.length() == 0) {
            return false;
        }
        char first = parameters.charAt(0);
        return first >= '<' && first <= '?';
    }

    private void resetStyle() {
        foreground = AnsiStyle.DEFAULT;
        background = AnsiStyle.DEFAULT;
        bold = false;
        faint = false;
        italic = false;
        underline = false;
        strikethrough = false;
        inverse = false;
        style = AnsiStyle.NONE;
    }

    /** Applies the parameters of an SGR sequence, each a change to the style, in order. */
    private void selectGraphicRendition(String sequence) {
        style = null;
        String[] codes = sequence.split(";", -1);
        for (int i = 0; i < codes.length; i++) {
            String code = codes[i];
            if (code.indexOf(':') >= 0) {
                withSubParameters(code.split(":", -1));
                continue;
            }
            int value = number(code);
            if (value == 38 || value == 48 || value == 58) {
                // A colour of the 256, "5;n", or a red-green-blue one, "2;r;g;b": of the text, of
                // what is behind it or - read to know where it ends, and not kept - of its underline.
                int form = i + 1 < codes.length ? number(codes[i + 1]) : -1;
                int colour;
                if (form == 5 && i + 2 < codes.length) {
                    colour = indexed(number(codes[i + 2]));
                    i += 2;
                } else if (form == 2 && i + 4 < codes.length) {
                    colour = rgb(number(codes[i + 2]), number(codes[i + 3]), number(codes[i + 4]));
                    i += 4;
                } else {
                    // Not a colour this parser knows the length of: what follows cannot be told.
                    return;
                }
                if (value != 58) {
                    setColour(value == 38, colour);
                }
            } else {
                apply(value);
            }
        }
    }

    /** A parameter with its own, separated by colons: a colour, or the kind of an underline. */
    private void withSubParameters(String[] parts) {
        int value = number(parts[0]);
        if (value == 4) {
            underline = number(parts[1]) != 0;
        } else if (value == 38 || value == 48) {
            int form = number(parts[1]);
            if (form == 5 && parts.length >= 3) {
                setColour(value == 38, indexed(number(parts[2])));
            } else if (form == 2 && parts.length >= 5) {
                // The last three: an id of the colour space may come before them.
                int n = parts.length;
                setColour(value == 38, rgb(number(parts[n - 3]), number(parts[n - 2]), number(parts[n - 1])));
            }
        }
    }

    /** Sets a colour, unless it is {@code Integer.MIN_VALUE}: one that was not read. */
    private void setColour(boolean ofText, int colour) {
        if (colour == Integer.MIN_VALUE) {
            return;
        }
        if (ofText) {
            foreground = colour;
        } else {
            background = colour;
        }
    }

    private static int indexed(int index) {
        return index >= 0 && index <= 255 ? index : Integer.MIN_VALUE;
    }

    private static int rgb(int red, int green, int blue) {
        if (red < 0 || red > 255 || green < 0 || green > 255 || blue < 0 || blue > 255) {
            return Integer.MIN_VALUE;
        }
        return AnsiStyle.rgb(red, green, blue);
    }

    private void apply(int code) {
        switch (code) {
            case 0 -> resetStyle();
            case 1 -> bold = true;
            case 2 -> faint = true;
            case 3 -> italic = true;
            case 4, 21 -> underline = true;
            case 7 -> inverse = true;
            case 9 -> strikethrough = true;
            case 22 -> {
                bold = false;
                faint = false;
            }
            case 23 -> italic = false;
            case 24 -> underline = false;
            case 27 -> inverse = false;
            case 29 -> strikethrough = false;
            case 39 -> foreground = AnsiStyle.DEFAULT;
            case 49 -> background = AnsiStyle.DEFAULT;
            default -> {
                if (code >= 30 && code <= 37) {
                    foreground = code - 30;
                } else if (code >= 40 && code <= 47) {
                    background = code - 40;
                } else if (code >= 90 && code <= 97) {
                    foreground = code - 90 + 8;
                } else if (code >= 100 && code <= 107) {
                    background = code - 100 + 8;
                }
                // The rest - blinking, fonts, concealed text - changes nothing here.
            }
        }
        style = null;
    }

    /** The number {@code digits} is, 0 for none as a terminal reads it, -1 for what is not a number. */
    private static int number(String digits) {
        if (digits.isEmpty()) {
            return 0;
        }
        int value = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9' || value > 100_000) {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }
}
