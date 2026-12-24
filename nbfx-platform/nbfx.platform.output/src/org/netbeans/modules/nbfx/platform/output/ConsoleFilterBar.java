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

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.TextPos;
import org.openide.util.NbBundle;

/**
 * The filter bar of a console, under its text and over its {@linkplain ConsoleFindBar find bar},
 * which it looks like: only the lines that have what is typed are shown, as it is typed and as
 * text is written to the console. The other lines are not lost: closing the bar - Esc, or its
 * button - or emptying its field shows them all again, and saving the console saves them all.
 * <p>
 * The lines shown are the {@linkplain ConsoleTextModel#setFilter text model's}. The caret stays
 * on its line, or goes to the next one shown; at the end of the text it stays there, so the
 * console goes on following what is written.
 */
final class ConsoleFilterBar extends HBox {

    private static final PseudoClass NOT_FOUND = PseudoClass.getPseudoClass("not-found");

    private final RichTextArea area;
    private final ConsoleTextModel text;
    private final Label label = new Label(message("LBL_Filter"));
    private final TextField field = new TextField();
    private final ToggleButton matchCase = ConsoleFindBar.toggle("matchCase", "TIP_MatchCase");
    private final ToggleButton regex = ConsoleFindBar.toggle("regexp", "TIP_Regex");
    private final Label counter = new Label();
    private final Button close = new Button("\u2715");
    /** Whether what is typed is not a regular expression, with that asked for. */
    private boolean invalid;
    /** What is typed is acted on at once, or in a long output when the typing pauses. */
    private final TypingPause typing;

    ConsoleFilterBar(RichTextArea area, ConsoleTextModel text) {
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
        field.setTooltip(new Tooltip(message("TIP_FilterField")));
        field.setPrefColumnCount(24);
        counter.getStyleClass().add("find-counter");
        counter.setMinWidth(Region.USE_PREF_SIZE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        spacer.setMinWidth(0);
        close.getStyleClass().add("find-close");
        close.setFocusTraversable(false);
        close.setTooltip(new Tooltip(message("TIP_CloseFilter")));
        close.setAccessibleText(message("TIP_CloseFilter"));
        getChildren().addAll(label, field, matchCase, regex, spacer, counter, close);

        typing = new TypingPause(text::lineCount, this::filter);
        field.textProperty().subscribe(value -> typing.typed());
        matchCase.selectedProperty().subscribe(value -> filter());
        regex.selectedProperty().subscribe(value -> filter());
        close.setOnAction(e -> close());
        addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        text.setOnShownChanged(this::showCount);
    }

    /** Whether the bar is shown. */
    boolean isOpen() {
        return isVisible();
    }

    /** The field what the lines shown have is typed in, for tests. */
    TextField field() {
        return field;
    }

    /** What the bar says of the lines shown, for tests. */
    String counterText() {
        return counter.getText();
    }

    ToggleButton matchCaseToggle() {
        return matchCase;
    }

    ToggleButton regexToggle() {
        return regex;
    }

    /** Shows the bar and gives it the keyboard, with the filter it had last, all of it selected. */
    void open() {
        if (!isOpen()) {
            setManaged(true);
            setVisible(true);
            filter();
        }
        field.requestFocus();
        field.selectAll();
    }

    /** Hides the bar, shows every line again and gives the text the keyboard. */
    void close() {
        if (!isOpen()) {
            return;
        }
        typing.cancel();
        setVisible(false);
        setManaged(false);
        apply(null);
        area.requestFocus();
    }

    /** Forgets what was typed and waits: the pane of the bar is going, and nothing is to be done in it later. */
    void dispose() {
        typing.cancel();
    }

    /** Whether what was typed is not the filter yet: in a long output it is when the typing pauses. */
    boolean isTypingPending() {
        return typing.isWaiting();
    }

    /** Shows the lines that have what the field has, as the toggles say; all of them for an empty field. */
    private void filter() {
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
        apply(pattern);
        showCount();
    }

    private void apply(Pattern pattern) {
        TextPos caret = area.getCaretPosition();
        boolean atEnd = caret == null || caret.isSameInsertionIndex(text.end());
        int line = caret == null ? 0 : Math.max(0, text.lineOf(Math.min(caret.index(), text.size() - 1)));
        text.setFilter(pattern);
        area.select(atEnd ? text.end() : TextPos.ofLeading(text.paragraphFrom(line), 0));
    }

    /** Says how many of the lines are shown. */
    private void showCount() {
        if (!isOpen()) {
            return;
        }
        boolean filtered = text.isFiltered();
        counter.setText(invalid ? message("MSG_InvalidRegex")
                : !filtered ? ""
                : NbBundle.getMessage(ConsoleFilterBar.class, "MSG_LinesOf", text.shownLineCount(), text.lineCount()));
        pseudoClassStateChanged(NOT_FOUND, invalid || filtered && text.shownLineCount() == 0 && text.lineCount() > 0);
    }

    private void keyPressed(KeyEvent event) {
        if (event.getCode() == KeyCode.ESCAPE) {
            close();
        } else if (event.getCode() == KeyCode.ENTER) {
            // On to the lines, which are those of what was typed: not of what was, to change
            // under the user when the typing has paused.
            typing.settle();
            area.requestFocus();
        } else {
            return;
        }
        event.consume();
    }

    private static String message(String key) {
        return NbBundle.getMessage(ConsoleFilterBar.class, key);
    }
}
