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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.scene.paint.Color;
import jfx.incubator.scene.control.richtext.StyleResolver;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.RichParagraph;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;
import jfx.incubator.scene.control.richtext.model.StyledTextModelViewOnlyBase;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;

/**
 * The read-only text model the Output view renders a console with: one paragraph per
 * {@linkplain ConsoleLines console line}, built when the rich text area asks for it, so only the
 * lines on screen cost anything. The text is in the font and at the size the user picked (the
 * Options window; Larger / Smaller Font), monospaced unless they say otherwise, each stretch in the theme's colour of its {@link OutputKind} unless its writer
 * asked for a {@linkplain AnsiStyle style} of its own.
 * <p>
 * The model owning the paragraphs is what makes the rest of the Output window possible without
 * touching the control: a stretch that is a {@linkplain OutputLink link} is drawn as one here
 * and found again by its place in the text, and folds - a fold hides lines here and draws its
 * handle in the area's left side decorator.
 */
final class ConsoleTextModel extends StyledTextModelViewOnlyBase {

    private final ConsoleLines lines = new ConsoleLines();
    /** What the user is typing; see {@link #input()}. */
    private String input = "";
    private double fontSize = OutputSettings.DEFAULT_FONT_SIZE;
    private String fontFamily = OutputSettings.DEFAULT_FONT_FAMILY;
    /**
     * A stretch of paragraph {@code line} - a line as the text shows it, which with a filter is
     * not the line of that index -, from {@code start} to before {@code end}, that is what is
     * looked for.
     */
    record Match(int line, int start, int end) {
    }

    /** The style class, of {@code output.css}, of what marks a match. */
    static final String MATCH_CLASS = "output-find-match";

    /** The style class of what marks the match the search is at, which the others are told from. */
    static final String CURRENT_MATCH_CLASS = "output-find-current";

    /** The match the search is at, or {@code null}. */
    private Match current;

    /** What is looked for in the text, or {@code null}. */
    private Pattern find;
    /** The matches of {@link #find}, in the order of the text; a match is within a line. */
    private final List<Match> matches = new ArrayList<>();
    private final List<Match> matchesView = Collections.unmodifiableList(matches);
    /** Told when the matches changed, as text was appended or cleared. */
    private Runnable onMatchesChanged = () -> {
    };

    /** What a line has to have to be shown, or {@code null} to show them all. */
    private Pattern filter;
    /**
     * The lines shown, in order, with a {@link #filter}: paragraph {@code i} of the text is line
     * {@code shown.get(i)}. With none shown the text is one empty paragraph, as a model is never
     * without one. {@code null} without a filter: every line is its paragraph.
     */
    private List<Integer> shown;
    /** Told when the lines shown may have changed, as text was appended or cleared with a filter set. */
    private Runnable onShownChanged = () -> {
    };

    /** Whether text is being appended {@linkplain #beginAppend() more than once}, and where the text ended when that started. */
    private boolean appending;
    private TextPos appendEnd;
    private int appendLine;
    private int appendOffset;

    /** A kind of text in a style, a link or not. */
    private record Look(OutputKind kind, AnsiStyle style, boolean link) {
    }

    /** The theme token holding the colour of a link. */
    static final String LINK_TOKEN = "-nbfx-output-link";

    /** More looks than this were never meant to be kept: text of a colour for each character. */
    private static final int MAX_LOOKS = 512;

    /** The inline style of each look at the current font size, built on demand. */
    private final Map<Look, String> styles = new HashMap<>();

    @Override
    public int size() {
        return shown == null ? lines.size() : Math.max(1, shown.size());
    }

    @Override
    public String getPlainText(int index) {
        int line = lineOf(index);
        return line < 0 ? "" : line == lines.size() - 1 ? lines.line(line) + input : lines.line(line);
    }

    // --- input ---

    /**
     * What the user is typing for the run of the console to read, not entered yet: it is shown
     * at the end of the last line, as {@link OutputKind#INPUT}, and is not text of the console -
     * what is appended goes before it, and {@link #text()} does not have it. A filter shows the
     * last line while there is some, whatever the line has.
     */
    String input() {
        return input;
    }

    /** Sets {@linkplain #input() what the user is typing}; empty for nothing. */
    void setInput(String value) {
        if (value.equals(input)) {
            return;
        }
        if (shown != null && value.isEmpty() != input.isEmpty()) {
            // The last line comes or goes with it.
            TextPos oldEnd = end();
            input = value;
            refilter();
            current = null;
            matches.clear();
            if (find != null) {
                findFrom(0);
            }
            fireReplaced(oldEnd);
            onMatchesChanged.run();
            onShownChanged.run();
            return;
        }
        int last = size() - 1;
        TextPos oldEnd = end();
        TextPos start = TextPos.ofLeading(last, oldEnd.offset() - input.length());
        input = value;
        if (lineOf(last) == lines.size() - 1) {
            // What is looked for is looked for in what is being typed as well: before the
            // paragraph is told, so that it is drawn with the matches it has now.
            boolean found = find != null && findFrom(last);
            if (found && current != null && current.line() == last && !matches.contains(current)) {
                current = null;
            }
            fireChangeEvent(start, oldEnd, value.length(), 0, 0);
            if (found) {
                onMatchesChanged.run();
            }
        }
    }

    /** Where {@linkplain #input() what the user is typing} starts in the last paragraph. */
    int inputStart() {
        return end().offset() - (lineOf(size() - 1) == lines.size() - 1 ? input.length() : 0);
    }

    /** Whether line {@code line} is shown with the filter there is. */
    private boolean passes(int line) {
        return line == lines.size() - 1 && !input.isEmpty() || filter.matcher(lines.line(line)).find();
    }

    /** Looks at every line again for the filter there is. */
    private void refilter() {
        shown = new ArrayList<>();
        for (int line = 0; line < lines.size(); line++) {
            if (passes(line)) {
                shown.add(line);
            }
        }
    }

    /**
     * The line that paragraph {@code paragraph} shows; -1 for the one paragraph of a text that
     * shows no line, and for a paragraph past the end.
     * <p>
     * The area asks for those: lines going from the start of the text move the caret first, and
     * the area, told of the caret, lays out what it was showing - paragraphs that may be past
     * the end by then - before it is told of the lines. Such a paragraph is empty, for the
     * moment until it is.
     */
    int lineOf(int paragraph) {
        if (paragraph >= size()) {
            return -1;
        }
        if (shown == null) {
            return paragraph;
        }
        return shown.isEmpty() ? -1 : shown.get(paragraph);
    }

    /** The paragraph that shows line {@code line}, or the first one after it when it is not shown; the last one when there is none. */
    int paragraphFrom(int line) {
        if (shown == null) {
            return Math.min(line, lines.size() - 1);
        }
        int low = 0;
        int high = shown.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (shown.get(middle) < line) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return Math.max(0, Math.min(low, shown.size() - 1));
    }

    @Override
    public RichParagraph getParagraph(int index) {
        RichParagraph.Builder paragraph = RichParagraph.builder();
        int line = lineOf(index);
        List<ConsoleLines.Segment> segments = line < 0 ? List.of() : lines.segments(line);
        if (segments.isEmpty() && (input.isEmpty() || line != lines.size() - 1)) {
            // An empty line gets its segment too: the line is as tall as its font.
            paragraph.addWithInlineStyle("", style(OutputKind.NORMAL));
        }
        for (ConsoleLines.Segment segment : segments) {
            paragraph.addWithInlineStyle(segment.text(), style(segment.kind(), segment.style(), segment.link() != null));
        }
        if (line == lines.size() - 1 && !input.isEmpty()) {
            paragraph.addWithInlineStyle(input, style(OutputKind.INPUT));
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
        // The matches of what is looked for, over what is behind the text.
        for (int i = line < 0 ? matches.size() : firstMatchFrom(index); i < matches.size() && matches.get(i).line() == index; i++) {
            Match match = matches.get(i);
            paragraph.addHighlight(match.start(), match.end() - match.start(),
                    match.equals(current) ? CURRENT_MATCH_CLASS : MATCH_CLASS);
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
        return style(stretch.kind(), stretch.style(), stretch.link() != null);
    }

    /**
     * What the character at {@code offset} of paragraph {@code paragraph} leads to, or
     * {@code null}: a place with no link, or with no text.
     */
    OutputLink linkAt(int paragraph, int offset) {
        if (paragraph < 0 || paragraph >= size()) {
            return null;
        }
        int line = lineOf(paragraph);
        return line < 0 ? null : lines.linkAt(line, offset);
    }

    /** The position after the last character. */
    TextPos end() {
        int last = size() - 1;
        return TextPos.ofLeading(last, getPlainText(last).length());
    }

    /** Appends {@code text} at the end, as {@code kind} in no style of its own. */
    void append(String text, OutputKind kind) {
        append(text, kind, AnsiStyle.NONE);
    }

    /** Appends {@code text} at the end, as {@code kind} in {@code style}: by itself, or as part of {@linkplain #beginAppend() more}. */
    void append(String text, OutputKind kind, AnsiStyle style) {
        append(text, kind, style, null);
    }

    /** {@link #append(String, OutputKind, AnsiStyle)}, with what the text leads to, or {@code null}. */
    void append(String text, OutputKind kind, AnsiStyle style, OutputLink link) {
        boolean alone = !appending;
        if (alone) {
            beginAppend();
        }
        lines.append(text, kind, style, link);
        if (alone) {
            endAppend();
        }
    }

    /**
     * Starts appending more than once: what is appended until {@link #endAppend()} is told to the
     * view as one change, and looked at once for the filter and for what is looked for. A
     * console hands over what was written since its last delivery so, however many stretches it is.
     */
    void beginAppend() {
        appending = true;
        appendEnd = end();
        appendLine = lines.size() - 1;
        appendOffset = lines.lastLineLength();
    }

    /** Ends what {@link #beginAppend()} started. */
    void endAppend() {
        appending = false;
        int first = appendLine;
        int added = lines.size() - 1 - first;
        if (added == 0 && lines.lastLineLength() == appendOffset) {
            return;
        }
        if (shown != null) {
            appendedFiltered(first, appendEnd);
            return;
        }
        boolean found = find != null && findFrom(first);
        TextPos at = TextPos.ofLeading(first, appendOffset);
        fireChangeEvent(at, at, lines.line(first).length() - appendOffset, added, added == 0 ? 0 : lines.lastLineLength());
        if (found) {
            onMatchesChanged.run();
        }
    }

    /**
     * Text was appended with a filter set, from line {@code changed} on: that line, the last one
     * there was, is looked at again with what it got, and so are the new ones. The paragraphs
     * from the one of that line on are told as replaced.
     */
    private void appendedFiltered(int changed, TextPos oldEnd) {
        boolean wasShown = !shown.isEmpty() && shown.get(shown.size() - 1) == changed;
        if (wasShown) {
            shown.remove(shown.size() - 1);
        }
        int first = shown.size();
        for (int line = changed; line < lines.size(); line++) {
            if (passes(line)) {
                shown.add(line);
            }
        }
        if (wasShown || shown.size() > first) {
            if (first == 0) {
                fireReplaced(oldEnd);
            } else {
                // From the end of the paragraph before: the break and the paragraph of the last
                // line go, when it was shown, and those of the lines now shown come.
                TextPos from = TextPos.ofLeading(first - 1, getPlainText(first - 1).length());
                int added = shown.size() - first;
                fireChangeEvent(from, oldEnd, 0, added, added == 0 ? 0 : getPlainText(shown.size() - 1).length());
            }
            if (find != null && findFrom(first)) {
                onMatchesChanged.run();
            }
        }
        onShownChanged.run();
    }

    /** Tells the whole text, which ended at {@code oldEnd}, replaced by what the paragraphs are now. */
    private void fireReplaced(TextPos oldEnd) {
        int last = size() - 1;
        fireChangeEvent(TextPos.ZERO, oldEnd, getPlainText(0).length(), last, last == 0 ? 0 : getPlainText(last).length());
    }

    // --- filter ---

    /**
     * Shows only the lines {@code pattern} is found in, of the text there is and of what is
     * appended from now on. The other lines are kept: {@link #text()} is all of them, and they
     * are back with another filter or none. What is {@linkplain #setFind looked for} is looked
     * for in the lines shown.
     *
     * @param pattern what a line has to have, or {@code null} to show every line
     */
    void setFilter(Pattern pattern) {
        if (pattern == null && filter == null) {
            return;
        }
        if (pattern != null && filter != null && pattern.flags() == filter.flags()
                && pattern.pattern().equals(filter.pattern())) {
            // The same filter again shows the same lines: nothing to look at again.
            return;
        }
        TextPos oldEnd = end();
        filter = pattern;
        if (pattern == null) {
            shown = null;
        } else {
            refilter();
        }
        current = null;
        matches.clear();
        if (find != null) {
            findFrom(0);
        }
        fireReplaced(oldEnd);
        onMatchesChanged.run();
    }

    /** Whether only some lines are shown. */
    boolean isFiltered() {
        return shown != null;
    }

    /** The number of lines with text in them or after them: the empty line after the last line break is not one. */
    int lineCount() {
        return lines.size() - (lines.lastLineLength() == 0 ? 1 : 0);
    }

    /** The number of {@linkplain #lineCount() lines} shown. */
    int shownLineCount() {
        if (shown == null) {
            return lineCount();
        }
        boolean emptyLast = !shown.isEmpty() && shown.get(shown.size() - 1) == lines.size() - 1
                && lines.lastLineLength() == 0;
        return shown.size() - (emptyLast ? 1 : 0);
    }

    /** Sets what is told when text appended or cleared with a filter set may have changed the lines shown. */
    void setOnShownChanged(Runnable listener) {
        onShownChanged = listener;
    }

    // --- find ---

    /**
     * Looks for {@code pattern} in the text, and in what is appended from now on: its matches are
     * {@link #matches()}, each marked in its line. A match is within a line, and is not empty.
     *
     * @param pattern what to look for, or {@code null} to look for nothing and take the marks away
     */
    void setFind(Pattern pattern) {
        if (pattern == null && find == null) {
            return;
        }
        find = pattern;
        current = null;
        matches.clear();
        if (pattern != null) {
            findFrom(0);
        }
        // The marks are part of the paragraphs.
        fireStyleChangeEvent(TextPos.ZERO, end());
    }

    /**
     * Marks {@code match} as the one the search is at, apart from the others: the selection of
     * the text, which is on it, is not drawn while the keyboard is in the find bar.
     *
     * @param match one of {@link #matches()}, or {@code null} for none
     */
    void setCurrentMatch(Match match) {
        if (Objects.equals(match, current)) {
            return;
        }
        Match before = current;
        current = match;
        for (Match changed : new Match[] {before, match}) {
            if (changed != null && changed.line() < size()) {
                fireStyleChangeEvent(TextPos.ofLeading(changed.line(), 0),
                        TextPos.ofLeading(changed.line(), getPlainText(changed.line()).length()));
            }
        }
    }

    /** The match the search is at, or {@code null}; for tests. */
    Match currentMatch() {
        return current;
    }

    /** The matches of what is looked for, in the order of the text; a view that follows the text. */
    List<Match> matches() {
        return matchesView;
    }

    /** Sets what is told when text appended or cleared changed the matches; called on the thread of the model. */
    void setOnMatchesChanged(Runnable listener) {
        onMatchesChanged = listener;
    }

    /**
     * Looks again from paragraph {@code first} to the end: what was appended went to the last
     * line there was and to new ones.
     *
     * @return whether the matches changed
     */
    private boolean findFrom(int first) {
        int before = matches.size();
        int kept = firstMatchFrom(first);
        List<Match> last = List.copyOf(matches.subList(kept, before));
        matches.subList(kept, before).clear();
        for (int line = first; line < size(); line++) {
            Matcher matcher = find.matcher(getPlainText(line));
            int from = 0;
            while (from <= matcher.regionEnd() && matcher.find(from)) {
                if (matcher.end() > matcher.start()) {
                    matches.add(new Match(line, matcher.start(), matcher.end()));
                    from = matcher.end();
                } else {
                    from = matcher.end() + 1;
                }
            }
        }
        return !last.equals(matches.subList(kept, matches.size()));
    }

    /** The index of the first match in line {@code line} or after it; the number of matches when there is none. */
    private int firstMatchFrom(int line) {
        int low = 0;
        int high = matches.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (matches.get(middle).line() < line) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    // --- the lines kept ---

    /**
     * Drops the oldest lines when there are more than {@code limit} and a tenth of it: as the
     * console behind the view does, for the lines it keeps. The paragraphs of those lines go,
     * and what is looked for in them.
     */
    void limitLines(int limit) {
        int count = lines.size() - 1 - limit;
        if (count <= ConsoleModel.slack(limit)) {
            return;
        }
        TextPos oldEnd = end();
        lines.removeFirst(count);
        // The paragraphs that go: those of the lines dropped, the ones shown of them with a filter.
        int gone = count;
        if (shown != null) {
            gone = 0;
            while (gone < shown.size() && shown.get(gone) < count) {
                gone++;
            }
            boolean all = gone == shown.size();
            shown.subList(0, gone).clear();
            shown.replaceAll(line -> line - count);
            if (all) {
                // One empty paragraph is left.
                if (gone > 0) {
                    fireReplaced(oldEnd);
                }
                gone = Integer.MAX_VALUE;
            }
        }
        if (gone > 0 && gone != Integer.MAX_VALUE) {
            fireChangeEvent(TextPos.ZERO, TextPos.ofLeading(gone, 0), 0, 0, 0);
        }
        if (!matches.isEmpty() && gone > 0) {
            int paragraphs = gone;
            int kept = paragraphs == Integer.MAX_VALUE ? matches.size() : firstMatchFrom(paragraphs);
            matches.subList(0, kept).clear();
            matches.replaceAll(match -> new Match(match.line() - paragraphs, match.start(), match.end()));
            if (current != null) {
                current = current.line() < paragraphs ? null
                        : new Match(current.line() - paragraphs, current.start(), current.end());
            }
            // Told even when no match went: those left are in other paragraphs now.
            onMatchesChanged.run();
        }
        if (shown != null) {
            onShownChanged.run();
        }
    }

    /** Removes all the text. */
    void clear() {
        TextPos end = end();
        lines.clear();
        if (shown != null) {
            shown.clear();
            if (passes(0)) {
                shown.add(0);
            }
        }
        boolean found = !matches.isEmpty();
        matches.clear();
        current = null;
        // What is being typed stays, in the one line there is.
        fireChangeEvent(TextPos.ZERO, end, getPlainText(0).length(), 0, 0);
        if (found) {
            onMatchesChanged.run();
        }
        if (shown != null) {
            onShownChanged.run();
        }
    }

    /** The whole text, its lines joined with {@code \n}: those a filter hides too. */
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

    /** Shows the text in the font of {@code family}. */
    void setFontFamily(String family) {
        String name = OutputSettings.family(family);
        if (!name.equals(fontFamily)) {
            fontFamily = name;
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
        return style(kind, AnsiStyle.NONE, false);
    }

    /**
     * The inline style of text of {@code kind} that its writer asked to be drawn as {@code style}.
     * A colour asked for takes the place of the colour of the kind; faint text with no colour of
     * its own is in the muted one, which reads on the console in every theme, and not in a
     * lighter shade of its colour, which may not. See {@link #fill} for the colour.
     * <p>
     * A link is underlined, in the colour of links: what tells it from the text around it,
     * whatever that is. With a colour asked for behind it, it keeps the colour that reads on that.
     */
    private String style(OutputKind kind, AnsiStyle style, boolean link) {
        if (styles.size() >= MAX_LOOKS) {
            styles.clear();
        }
        return styles.computeIfAbsent(new Look(kind, style, link), look -> {
            StringBuilder css = new StringBuilder(String.format(Locale.ROOT,
                    "-fx-font-family: \"%s\"; -fx-font-size: %.1fpx; -fx-fill: %s;",
                    fontFamily, fontSize, link && !style.hasBackground() && !style.inverse()
                            ? LINK_TOKEN : fill(look.kind(), look.style())));
            if (style.bold()) {
                css.append(" -fx-font-weight: bold;");
            }
            if (style.italic()) {
                css.append(" -fx-font-style: italic;");
            }
            if (style.underline() || link) {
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
            case INPUT -> "-nbfx-output-input";
        };
    }
}
