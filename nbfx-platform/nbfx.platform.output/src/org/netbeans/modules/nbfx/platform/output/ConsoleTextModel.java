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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.scene.paint.Color;
import jfx.incubator.scene.control.richtext.StyleResolver;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.RichParagraph;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;
import jfx.incubator.scene.control.richtext.model.StyledTextModelViewOnlyBase;
import org.netbeans.api.nbfx.output.OutputKind;

/**
 * The read-only text model the Output view renders a console with: one paragraph per
 * {@linkplain ConsoleLines console line}, built when the rich text area asks for it, so only the
 * lines on screen cost anything. The text is monospaced, at the size the user picked (Larger /
 * Smaller Font), each stretch in the theme's colour of its {@link OutputKind} unless its writer
 * asked for a {@linkplain AnsiStyle style} of its own.
 * <p>
 * The model owning the paragraphs is what makes the rest of the Output window possible without
 * touching the control: linked segments, and folds - a fold hides lines here and
 * draws its handle in the area's left side decorator.
 */
final class ConsoleTextModel extends StyledTextModelViewOnlyBase {

    private final ConsoleLines lines = new ConsoleLines();
    private double fontSize = OutputSettings.DEFAULT_FONT_SIZE;
    /** A kind of text in a style. */
    private record Look(OutputKind kind, AnsiStyle style) {
    }

    /** More looks than this were never meant to be kept: text of a colour for each character. */
    private static final int MAX_LOOKS = 512;

    /** The inline style of each look at the current font size, built on demand. */
    private final Map<Look, String> styles = new HashMap<>();

    @Override
    public int size() {
        return lines.size();
    }

    @Override
    public String getPlainText(int index) {
        return lines.line(index);
    }

    @Override
    public RichParagraph getParagraph(int index) {
        RichParagraph.Builder paragraph = RichParagraph.builder();
        List<ConsoleLines.Segment> segments = lines.segments(index);
        if (segments.isEmpty()) {
            // An empty line gets its segment too: the line is as tall as its font.
            paragraph.addWithInlineStyle("", style(OutputKind.NORMAL));
        }
        for (ConsoleLines.Segment segment : segments) {
            paragraph.addWithInlineStyle(segment.text(), style(segment.kind(), segment.style()));
        }
        int offset = 0;
        for (ConsoleLines.Segment segment : segments) {
            int length = segment.text().length();
            AnsiStyle style = segment.style();
            Color behind = colourBehind(style);
            if (behind != null) {
                paragraph.addHighlight(offset, length, behind);
            } else if (style.inverse()) {
                // The colours swapped, on the console: the colour of the text, the theme's, is behind it.
                paragraph.addHighlight(offset, length, style.foreground() == AnsiStyle.DEFAULT
                        ? backgroundClass(segment.kind()) : backgroundClass(style.foreground()));
            }
            offset += length;
        }
        return paragraph.build();
    }

    @Override
    public StyleAttributeMap getStyleAttributeMap(StyleResolver resolver, TextPos position, boolean forInsert) {
        return StyleAttributeMap.EMPTY;
    }

    /** Line {@code index} as its stretches of one kind, for tests. */
    List<ConsoleLines.Segment> segments(int index) {
        return lines.segments(index);
    }

    /** The inline style stretch {@code segment} of line {@code index} is drawn with, for tests. */
    String inlineStyle(int index, int segment) {
        ConsoleLines.Segment stretch = lines.segments(index).get(segment);
        return style(stretch.kind(), stretch.style());
    }

    /** The position after the last character. */
    TextPos end() {
        return TextPos.ofLeading(lines.size() - 1, lines.lastLineLength());
    }

    /** Appends {@code text} at the end, as {@code kind} in no style of its own. */
    void append(String text, OutputKind kind) {
        append(text, kind, AnsiStyle.NONE);
    }

    /** Appends {@code text} at the end, as {@code kind} in {@code style}. */
    void append(String text, OutputKind kind, AnsiStyle style) {
        ConsoleLines.Change change = lines.append(text, kind, style);
        if (change != null) {
            TextPos at = TextPos.ofLeading(change.line(), change.offset());
            fireChangeEvent(at, at, change.charsOnFirstLine(), change.linesAdded(), change.charsOnLastLine());
        }
    }

    /** Removes all the text. */
    void clear() {
        TextPos end = end();
        lines.clear();
        fireChangeEvent(TextPos.ZERO, end, 0, 0, 0);
    }

    /** The whole text, its lines joined with {@code \n}. */
    String text() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                text.append('\n');
            }
            text.append(lines.line(i));
        }
        return text.toString();
    }

    /** Shows the text {@code size} pixels tall. */
    void setFontSize(double size) {
        if (size != fontSize) {
            fontSize = size;
            styles.clear();
            fireStyleChangeEvent(TextPos.ZERO, end());
        }
    }

    /**
     * Builds the paragraphs again. The area keeps the colour each segment resolved, so a new theme
     * shows in the text only once its paragraphs are rebuilt.
     */
    void refreshStyles() {
        fireStyleChangeEvent(TextPos.ZERO, end());
    }

    /**
     * The inline style of text of {@code kind}. The colour is part of it: the area resolves a
     * styled segment to its own inline style, fill included, which a style sheet rule on the text
     * would not override. The colours are theme tokens, with their defaults in the theme module.
     */
    private String style(OutputKind kind) {
        return style(kind, AnsiStyle.NONE);
    }

    /**
     * The inline style of text of {@code kind} that its writer asked to be drawn as {@code style}.
     * A colour asked for takes the place of the colour of the kind; faint text with no colour of
     * its own is in the muted one, which reads on the console in every theme, and not in a
     * lighter shade of its colour, which may not. See {@link #fill} for the colour.
     */
    private String style(OutputKind kind, AnsiStyle style) {
        if (styles.size() >= MAX_LOOKS) {
            styles.clear();
        }
        return styles.computeIfAbsent(new Look(kind, style), look -> {
            StringBuilder css = new StringBuilder(String.format(Locale.ROOT,
                    "-fx-font-family: \"Monospaced\"; -fx-font-size: %.1fpx; -fx-fill: %s;",
                    fontSize, fill(look.kind(), look.style())));
            if (style.bold()) {
                css.append(" -fx-font-weight: bold;");
            }
            if (style.italic()) {
                css.append(" -fx-font-style: italic;");
            }
            if (style.underline()) {
                css.append(" -fx-underline: true;");
            }
            if (style.strikethrough()) {
                css.append(" -fx-strikethrough: true;");
            }
            return css.toString();
        });
    }

    /**
     * The colour of the text of {@code kind} in {@code style}: a theme token or a value.
     * <p>
     * On the console, a colour asked for by name is the theme's, made to read on it; swapped
     * with the console, text in a colour that is not the theme's is black or white on it. With a
     * colour asked for behind the text, the theme has no say: its colours are not made to read on
     * each other, so both are the values a terminal has for them - what the writer chose them
     * by -, and text with no colour of its own is black or white, whichever reads on what is
     * behind it.
     */
    static String fill(OutputKind kind, AnsiStyle style) {
        if (style.hasBackground()) {
            int colour = style.inverse() ? style.background() : style.foreground();
            if (style.inverse() && style.foreground() == AnsiStyle.DEFAULT || colour == AnsiStyle.DEFAULT) {
                return AnsiStyle.hex(AnsiStyle.readableOn(AnsiStyle.standardRgb(behind(style))));
            }
            return AnsiStyle.hex(AnsiStyle.standardRgb(colour));
        }
        if (style.inverse()) {
            if (style.foreground() != AnsiStyle.DEFAULT && !AnsiStyle.isThemed(style.foreground())) {
                // Behind the text is a value, which the colour of the console is not made to read on.
                return AnsiStyle.hex(AnsiStyle.readableOn(AnsiStyle.rgbOf(style.foreground())));
            }
            // The colours swapped, on the console: the text is in the colour of the console.
            return CONSOLE_TOKEN;
        }
        if (style.foreground() != AnsiStyle.DEFAULT) {
            return AnsiStyle.css(style.foreground());
        }
        return token(style.faint() ? OutputKind.MUTED : kind);
    }

    /**
     * The colour behind text of {@code style}, which {@linkplain AnsiStyle#hasBackground() has one}:
     * the one asked for or, the colours swapped, that of the text - when it has one of its own.
     */
    private static int behind(AnsiStyle style) {
        return style.inverse() && style.foreground() != AnsiStyle.DEFAULT ? style.foreground() : style.background();
    }

    /**
     * The colour drawn behind text of {@code style} when it is a value, or {@code null} when it
     * is none or the theme's, which a {@linkplain #backgroundClass(int) style class} gives. A
     * value it is with a colour asked for behind the text - the theme has no say then, see
     * {@link #fill} - and with the colours swapped, on the console, of text in a colour that is
     * not one of the 16 of the theme: one of the 256, or a red, green and blue.
     */
    static Color colourBehind(AnsiStyle style) {
        int rgb;
        if (style.hasBackground()) {
            rgb = AnsiStyle.standardRgb(behind(style));
        } else if (style.inverse() && style.foreground() != AnsiStyle.DEFAULT && !AnsiStyle.isThemed(style.foreground())) {
            rgb = AnsiStyle.rgbOf(style.foreground());
        } else {
            return null;
        }
        return Color.rgb(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
    }

    /** The theme token of what a console is drawn on, as {@code output.css} has it. */
    static final String CONSOLE_TOKEN = "-nbfx-editor-bg";

    /** The style class, of {@code output.css}, that fills with colour {@code index} of the theme, 0 to 15. */
    static String backgroundClass(int index) {
        return "output-ansi-bg-" + index;
    }

    /** The style class, of {@code output.css}, that fills with the colour of the text of {@code kind}. */
    static String backgroundClass(OutputKind kind) {
        return "output-ansi-bg-" + kind.name().toLowerCase(Locale.ROOT);
    }

    /** The theme token holding the colour of {@code kind}. */
    static String token(OutputKind kind) {
        return switch (kind) {
            case NORMAL -> "-nbfx-output-text";
            case ERROR -> "-nbfx-output-error";
            case WARNING -> "-nbfx-output-warning";
            case SUCCESS -> "-nbfx-output-success";
            case MUTED -> "-nbfx-output-muted";
        };
    }
}
