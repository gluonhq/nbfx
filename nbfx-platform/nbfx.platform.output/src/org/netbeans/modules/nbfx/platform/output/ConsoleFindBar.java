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

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javafx.css.PseudoClass;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.SelectionSegment;
import jfx.incubator.scene.control.richtext.TextPos;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.KeyMap;
import org.netbeans.modules.nbfx.platform.output.ConsoleTextModel.Match;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The find bar of a console, under its text, as the one of the code editor: what is typed is
 * looked for in the text as it is typed, every match is marked and the one the search is at is
 * selected, which brings it into view. Enter and Shift+Enter, the two arrows, and the keys of
 * Find Next and Find Previous go from match to match, around the ends of the text; Esc closes
 * the bar, which takes the marks away and gives the keyboard back to the text.
 * <p>
 * The matches are the {@linkplain ConsoleTextModel#setFind text model's}, which keeps them as
 * text is appended: the count the bar shows follows a build that is running. The keys are those
 * the Keymap has for the Find, Find Next and Find Previous of the Edit menu, which act on an
 * editor: the same keys find in what has the keyboard.
 */
final class ConsoleFindBar extends HBox {

    private static final PseudoClass NOT_FOUND = PseudoClass.getPseudoClass("not-found");

    private final RichTextArea area;
    private final ConsoleTextModel text;
    private final Label label = new Label(message("LBL_Find"));
    private final TextField field = new TextField();
    private final Button previous = button("find_previous", "TIP_FindPrevious");
    private final Button next = button("find_next", "TIP_FindNext");
    private final ToggleButton matchCase = toggle("matchCase", "TIP_MatchCase");
    private final ToggleButton regex = toggle("regexp", "TIP_Regex");
    private final Label counter = new Label();
    private final Button close = new Button("\u2715");
    /** Whether what is typed is not a regular expression, with that asked for. */
    private boolean invalid;
    /** What is typed is acted on at once, or in a long output when the typing pauses. */
    private final TypingPause typing;

    ConsoleFindBar(RichTextArea area, ConsoleTextModel text) {
        this.area = area;
        this.text = text;
        getStyleClass().add("output-find-bar");
        setAlignment(Pos.CENTER_LEFT);
        setMinWidth(0);
        setVisible(false);
        setManaged(false);

        label.getStyleClass().add("find-label");
        label.setLabelFor(field);
        field.getStyleClass().add("find-field");
        field.setTooltip(new Tooltip(message("TIP_FindField")));
        field.setPrefColumnCount(24);
        counter.getStyleClass().add("find-counter");
        counter.setMinWidth(Region.USE_PREF_SIZE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        spacer.setMinWidth(0);
        close.getStyleClass().add("find-close");
        close.setFocusTraversable(false);
        close.setTooltip(new Tooltip(message("TIP_CloseFind")));
        close.setAccessibleText(message("TIP_CloseFind"));
        getChildren().addAll(label, field, previous, next, new Separator(Orientation.VERTICAL),
                matchCase, regex, spacer, counter, close);

        typing = new TypingPause(text::lineCount, this::search);
        field.textProperty().subscribe(value -> typing.typed());
        matchCase.selectedProperty().subscribe(value -> search());
        regex.selectedProperty().subscribe(value -> search());
        previous.setOnAction(e -> findPrevious());
        next.setOnAction(e -> findNext());
        close.setOnAction(e -> close());
        addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        text.setOnMatchesChanged(this::showCount);
        area.selectionProperty().subscribe(value -> showCount());
    }

    /** Whether the bar is shown. */
    boolean isOpen() {
        return isVisible();
    }

    /** Forgets what was typed and waits: the pane of the bar is going, and nothing is to be done in it later. */
    void dispose() {
        typing.cancel();
    }

    /** Whether what was typed is not looked for yet: in a long output it is when the typing pauses. */
    boolean isTypingPending() {
        return typing.isWaiting();
    }

    /** The field what is looked for is typed in, for tests. */
    TextField field() {
        return field;
    }

    /** What the bar says of the matches, for tests. */
    String counterText() {
        return counter.getText();
    }

    ToggleButton matchCaseToggle() {
        return matchCase;
    }

    ToggleButton regexToggle() {
        return regex;
    }

    /**
     * Shows the bar and gives it the keyboard, to look for the text selected in the console when
     * that is of one line, and otherwise for what was looked for last, all of it selected: what
     * is typed takes its place.
     */
    void open() {
        String selected = selectedText();
        boolean wasOpen = isOpen();
        setManaged(true);
        setVisible(true);
        if (selected != null && !selected.equals(field.getText())) {
            // Looked for as it is set: at once, as it was asked for and not typed.
            field.setText(selected);
            typing.settle();
        } else if (!wasOpen) {
            search();
        }
        field.requestFocus();
        field.selectAll();
    }

    /** Hides the bar, takes the marks off the text and gives the text the keyboard. */
    void close() {
        if (!isOpen()) {
            return;
        }
        typing.cancel();
        setVisible(false);
        setManaged(false);
        text.setFind(null);
        area.requestFocus();
    }

    /**
     * Goes to the match after the selection, the first one from the last. A closed bar is opened
     * first, on what was looked for last: the match is the next one from the selection then too,
     * and not the one the selection may already be.
     */
    void findNext() {
        reopen();
        // What was typed last is what is looked for, even if it still waited for a pause.
        typing.settle();
        List<Match> matches = text.matches();
        if (matches.isEmpty()) {
            return;
        }
        TextPos from = area.getSelection() == null ? TextPos.ZERO : area.getSelection().getMax();
        Match found = matches.get(0);
        for (Match match : matches) {
            if (compare(match.line(), match.start(), from) >= 0) {
                found = match;
                break;
            }
        }
        select(found);
    }

    /** Goes to the match before the selection, the last one from the first; a closed bar is opened first, as for the next. */
    void findPrevious() {
        reopen();
        typing.settle();
        List<Match> matches = text.matches();
        if (matches.isEmpty()) {
            return;
        }
        TextPos from = area.getSelection() == null ? text.end() : area.getSelection().getMin();
        Match found = matches.get(matches.size() - 1);
        for (int i = matches.size() - 1; i >= 0; i--) {
            Match match = matches.get(i);
            if (compare(match.line(), match.end(), from) <= 0) {
                found = match;
                break;
            }
        }
        select(found);
    }

    /** Opens the bar when it is closed, on what was looked for last; the selection is left where it is. */
    private void reopen() {
        if (isOpen()) {
            return;
        }
        setManaged(true);
        setVisible(true);
        search(false);
    }

    /**
     * Looks for what the field has, as the toggles say, and goes to its first match from where
     * the selection starts: the match grows with what is typed, and does not jump to the next.
     */
    private void search() {
        search(true);
    }

    /** Looks for what the field has; with {@code select}, goes to its first match from where the selection starts. */
    private void search(boolean select) {
        typing.cancel();
        if (!isOpen()) {
            return;
        }
        String query = field.getText();
        Pattern pattern = null;
        invalid = false;
        if (query != null && !query.isEmpty()) {
            int flags = matchCase.isSelected() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
            try {
                pattern = Pattern.compile(regex.isSelected() ? query : Pattern.quote(query), flags);
            } catch (PatternSyntaxException ex) {
                invalid = true;
            }
        }
        TextPos from = area.getSelection() == null ? TextPos.ZERO : area.getSelection().getMin();
        text.setFind(pattern);
        List<Match> matches = text.matches();
        if (select && !matches.isEmpty()) {
            Match found = matches.get(0);
            for (Match match : matches) {
                if (compare(match.line(), match.start(), from) >= 0) {
                    found = match;
                    break;
                }
            }
            select(found);
        }
        showCount();
    }

    private void select(Match match) {
        area.select(TextPos.ofLeading(match.line(), match.start()), TextPos.ofLeading(match.line(), match.end()));
        showCount();
    }

    /**
     * Says how many matches there are, and which of them is selected when one is: that one is
     * marked apart from the others.
     */
    private void showCount() {
        if (!isOpen()) {
            return;
        }
        List<Match> matches = text.matches();
        int selected = selectedMatch(matches);
        text.setCurrentMatch(selected < 0 ? null : matches.get(selected));
        String query = field.getText();
        boolean asked = query != null && !query.isEmpty();
        String message;
        if (invalid) {
            message = message("MSG_InvalidRegex");
        } else if (!asked) {
            message = "";
        } else if (matches.isEmpty()) {
            message = message("MSG_NoMatches");
        } else {
            int index = selected;
            if (index >= 0) {
                message = NbBundle.getMessage(ConsoleFindBar.class, "MSG_MatchOf", index + 1, matches.size());
            } else if (matches.size() == 1) {
                message = message("MSG_OneMatch");
            } else {
                message = NbBundle.getMessage(ConsoleFindBar.class, "MSG_Matches", matches.size());
            }
        }
        counter.setText(message);
        pseudoClassStateChanged(NOT_FOUND, invalid || asked && matches.isEmpty());
    }

    /** The index of the match the selection is, or -1. */
    private int selectedMatch(List<Match> matches) {
        SelectionSegment selection = area.getSelection();
        if (selection == null || selection.isCollapsed()) {
            return -1;
        }
        TextPos min = selection.getMin();
        TextPos max = selection.getMax();
        int low = 0;
        int high = matches.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            Match match = matches.get(middle);
            int order = compare(match.line(), match.start(), min);
            if (order == 0) {
                return max.index() == match.line() && max.offset() == match.end() ? middle : -1;
            }
            if (order < 0) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return -1;
    }

    /** The text selected in the console when it is of one line, or {@code null}. */
    private String selectedText() {
        SelectionSegment selection = area.getSelection();
        if (selection == null || selection.isCollapsed() || selection.getMin().index() != selection.getMax().index()) {
            return null;
        }
        String line = text.getPlainText(selection.getMin().index());
        int from = Math.min(selection.getMin().offset(), line.length());
        int to = Math.min(selection.getMax().offset(), line.length());
        return from < to ? line.substring(from, to) : null;
    }

    private static int compare(int line, int offset, TextPos position) {
        return line != position.index() ? Integer.compare(line, position.index())
                : Integer.compare(offset, position.offset());
    }

    private void keyPressed(KeyEvent event) {
        if (event.getCode() == KeyCode.ESCAPE) {
            close();
        } else if (event.getCode() == KeyCode.ENTER) {
            if (event.isShiftDown()) {
                findPrevious();
            } else {
                findNext();
            }
        } else if (findNextShortcut().match(event)) {
            findNext();
        } else if (findPreviousShortcut().match(event)) {
            findPrevious();
        } else if (findShortcut().match(event)) {
            field.requestFocus();
            field.selectAll();
        } else {
            return;
        }
        event.consume();
    }

    // --- the keys ---

    /** The key of Find, as the Keymap has it for the Edit menu. */
    static KeyCombination findShortcut() {
        return shortcut(ActionIds.FIND, new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN));
    }

    /** The key of Find Next. */
    static KeyCombination findNextShortcut() {
        return shortcut(ActionIds.FIND_NEXT, new KeyCodeCombination(KeyCode.F3));
    }

    /** The key of Find Previous. */
    static KeyCombination findPreviousShortcut() {
        return shortcut(ActionIds.FIND_PREVIOUS, new KeyCodeCombination(KeyCode.F3, KeyCombination.SHIFT_DOWN));
    }

    private static KeyCombination shortcut(String id, KeyCombination fallback) {
        KeyMap keyMap = Lookup.getDefault().lookup(KeyMap.class);
        KeyCombination shortcut = keyMap == null ? fallback : keyMap.accelerator(id, fallback);
        // A command the user left without a key keeps the usual one here: a console has no menu bar to find it in.
        return shortcut == null ? fallback : shortcut;
    }

    // --- the buttons ---

    private static Button button(String icon, String tooltipKey) {
        Button button = new Button();
        decorate(button, icon, tooltipKey);
        return button;
    }

    static ToggleButton toggle(String icon, String tooltipKey) {
        ToggleButton button = new ToggleButton();
        decorate(button, icon, tooltipKey);
        return button;
    }

    /** The icons are those of the find bar of the code editor, NetBeans' (Apache 2.0). */
    private static void decorate(ButtonBase button, String icon, String tooltipKey) {
        ImageView view = new ImageView(new Image(Objects.requireNonNull(
                ConsoleFindBar.class.getResource("icons/" + icon + ".png")).toExternalForm()));
        view.setFitWidth(16);
        view.setFitHeight(16);
        view.setPreserveRatio(true);
        button.setGraphic(view);
        button.setTooltip(new Tooltip(message(tooltipKey)));
        button.setAccessibleText(message(tooltipKey));
        button.getStyleClass().add("find-tool-button");
        button.setFocusTraversable(false);
    }

    private static String message(String key) {
        return NbBundle.getMessage(ConsoleFindBar.class, key);
    }
}
