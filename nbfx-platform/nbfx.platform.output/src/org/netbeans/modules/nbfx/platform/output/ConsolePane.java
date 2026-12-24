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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.beans.value.ChangeListener;
import javafx.collections.MapChangeListener;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.util.Subscription;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.TextPos;
import org.netbeans.api.nbfx.output.ConsoleInput;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.modules.nbfx.platform.output.OutputCommands.ConsoleCommand;
import org.netbeans.api.nbfx.options.OptionsDisplayer;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The content of a console tab: the console text in a read-only {@link RichTextArea} over a
 * {@link ConsoleTextModel}, with the context menu and the keys of NetBeans' Output window, and a
 * {@linkplain ConsoleFindBar find bar} under it. While the run filling the console reads input,
 * what is typed or pasted in the text is shown at its end, and Enter hands it to the run: the
 * area is not editable, the keys are handled here and the {@linkplain ConsoleTextModel#input()
 * text model} shows what is being typed. Text that is a {@linkplain OutputLink link} is
 * opened with a click on it, or with Enter while the caret is in it. New text scrolls into view as long as the caret
 * sits at the end, so moving the caret up to read - or to a match of what is looked for - stops
 * the view from following the output.
 */
final class ConsolePane extends StackPane {

    /** Writes the consoles to files, one at a time. */
    private static final RequestProcessor SAVER = new RequestProcessor("nbfx-output-save", 1);

    private static final KeyCombination COPY = shortcut(KeyCode.C);
    private static final KeyCombination PASTE = shortcut(KeyCode.V);

    private final ConsoleModel console;
    private final OutputSettings settings;
    private final Runnable close;
    private final ConsoleTextModel text = new ConsoleTextModel();
    private final RichTextArea area = new RichTextArea(text);
    private final ConsoleFindBar findBar = new ConsoleFindBar(area, text);
    private final ConsoleFilterBar filterBar = new ConsoleFilterBar(area, text);
    /** Whether a delivery of the console is being appended, and whether the caret was at the end when it started. */
    private boolean delivering;
    private boolean follow;
    /** Kept in a field so that {@link #dispose} can remove it from the shared settings. */
    private final ChangeListener<Number> fontSizeListener = (obs, was, now) -> text.setFontSize(now.doubleValue());
    private final ChangeListener<Number> lineLimitListener = (obs, was, now) -> limitLines(now.intValue());
    private final ChangeListener<String> fontFamilyListener = (obs, was, now) -> text.setFontFamily(now);
    private final ChangeListener<Object> coloursListener = (obs, was, now) -> showColours();
    /** Follows the runs of the console, which may outlive this pane: {@link #dispose} ends it. */
    private final Subscription runSubscription;

    /** Recolours the text when the scene's theme changes, as the code editor does. */
    private final MapChangeListener<Object, Object> themeListener = change -> {
        if (ThemeManager.SCENE_THEME_PROPERTY.equals(change.getKey()) && change.wasAdded()) {
            text.refreshStyles();
        }
    };

    /**
     * @param console  the console to show
     * @param settings the look the consoles share
     * @param select   brings this pane's tab to the front
     * @param close    closes this pane's tab
     */
    ConsolePane(ConsoleModel console, OutputSettings settings, Runnable select, Runnable close) {
        this.console = console;
        this.settings = settings;
        this.close = close;
        area.getStyleClass().add("output-console");
        area.setEditable(false);
        area.wrapTextProperty().bind(settings.wrapTextProperty());
        text.setFontSize(settings.fontSizeProperty().get());
        settings.fontSizeProperty().addListener(fontSizeListener);
        text.setFontFamily(settings.fontFamilyProperty().get());
        settings.fontFamilyProperty().addListener(fontFamilyListener);
        area.setStyle(settings.colourStyle());
        settings.coloursProperty().addListener(coloursListener);
        VBox.setVgrow(area, Priority.ALWAYS);
        getChildren().add(new VBox(area, filterBar, findBar));
        // What was being typed for a run goes with it: it is not for the run that takes its place.
        runSubscription = console.runProperty().subscribe(run -> {
            if (!text.input().isEmpty()) {
                text.setInput("");
            }
        });
        sceneProperty().addListener((obs, oldScene, scene) -> {
            if (oldScene != null) {
                oldScene.getProperties().removeListener(themeListener);
            }
            if (scene != null) {
                scene.getProperties().addListener(themeListener);
            }
        });
        installContextMenu();
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        area.addEventFilter(KeyEvent.KEY_TYPED, this::keyTyped);
        area.addEventFilter(MouseEvent.MOUSE_CLICKED, this::mouseClicked);
        area.addEventFilter(MouseEvent.MOUSE_MOVED, this::mouseMoved);
        focusWithinProperty().subscribe(within -> {
            if (within) {
                OutputCommands.activate(this);
            } else {
                OutputCommands.deactivate(this);
            }
        });
        console.setLineLimit(settings.lineLimitProperty().get());
        settings.lineLimitProperty().addListener(lineLimitListener);
        console.attach(this::append, text::clear, select, this::delivered);
    }

    /** Stops following the console and the shared settings; called when the tab goes away. */
    void dispose() {
        // What was typed in a bar a moment ago is not looked for in a pane that is gone.
        findBar.dispose();
        filterBar.dispose();
        OutputCommands.deactivate(this);
        console.detach();
        runSubscription.unsubscribe();
        area.wrapTextProperty().unbind();
        settings.fontSizeProperty().removeListener(fontSizeListener);
        settings.lineLimitProperty().removeListener(lineLimitListener);
        settings.fontFamilyProperty().removeListener(fontFamilyListener);
        settings.coloursProperty().removeListener(coloursListener);
    }

    /**
     * Gives the text the colours the user picked in place of the theme's: they are the values of
     * the theme tokens for the area, and the paragraphs are built again, as with a new theme.
     */
    private void showColours() {
        area.setStyle(settings.colourStyle());
        text.refreshStyles();
    }

    /** The Output page of the Options window, where the look of the consoles is set. */
    private static void outputSettings() {
        OptionsDisplayer options = OptionsDisplayer.getDefault();
        if (options != null) {
            options.open(OutputOptionsPanel.ID);
        }
    }

    /** Moves the keyboard focus to the text. */
    void requestTextFocus() {
        area.requestFocus();
    }

    /** The text area, for tests. */
    RichTextArea textArea() {
        return area;
    }

    /** The filter bar, for tests. */
    ConsoleFilterBar filterBar() {
        return filterBar;
    }

    /** The find bar, for tests. */
    ConsoleFindBar findBar() {
        return findBar;
    }

    /** The text model, for tests. */
    ConsoleTextModel textModel() {
        return text;
    }

    /** The text as the view holds it, for tests. */
    String shownText() {
        return text.text();
    }

    /** The console and its view keep {@code limit} lines from now on. */
    private void limitLines(int limit) {
        console.setLineLimit(limit);
        text.limitLines(limit);
    }

    /** A stretch of a delivery of the console: the first one tells whether the caret is at the end, to follow. */
    private void append(String delta, OutputKind kind, AnsiStyle style, OutputLink link) {
        if (!delivering) {
            delivering = true;
            TextPos caret = area.getCaretPosition();
            follow = caret == null || caret.isSameInsertionIndex(text.end());
            text.beginAppend();
        }
        text.append(delta, kind, style, link);
    }

    /**
     * A delivery of the console is whole: what is done once for it, and not for each of its
     * stretches. The view is told of the text, the oldest lines go when there are too many, and the caret that was at the end
     * goes to the new one, which brings the last line into view.
     */
    private void delivered() {
        boolean toEnd = delivering && follow;
        if (delivering) {
            text.endAppend();
        }
        delivering = false;
        text.limitLines(settings.lineLimitProperty().get());
        if (toEnd) {
            area.select(text.end());
        }
    }

    // --- input ---

    /** What takes the user's input now: that of the run filling the console, or {@code null}. */
    private ConsoleInput input() {
        ConsoleModel.Run run = console.runProperty().get();
        return run == null ? null : run.input();
    }

    /**
     * Where the caret is in what is being typed, from 0 to its length; -1 when it is elsewhere
     * in the text.
     */
    private int inputCaret() {
        TextPos caret = area.getCaretPosition();
        int start = text.inputStart();
        if (caret == null || caret.index() != text.size() - 1 || caret.offset() < start) {
            return -1;
        }
        return Math.min(caret.offset() - start, text.input().length());
    }

    /** Sets what is being typed, with the caret {@code caret} characters into it. */
    private void setInput(String value, int caret) {
        text.setInput(value);
        area.select(TextPos.ofLeading(text.size() - 1, text.inputStart() + caret));
    }

    /**
     * Puts {@code typed} in what is being typed, at the caret when it is there and at its end
     * when the caret is elsewhere in the text. Each line of it that is whole is entered.
     *
     * @return whether the run reads input
     */
    boolean type(String typed) {
        if (input() == null) {
            return false;
        }
        String pending = text.input();
        int at = inputCaret();
        if (at < 0) {
            at = pending.length();
        }
        String now = pending.substring(0, at) + typed.replace("\r\n", "\n").replace('\r', '\n');
        String after = pending.substring(at);
        int lineBreak;
        while ((lineBreak = now.indexOf('\n')) >= 0) {
            setInput(now.substring(0, lineBreak), lineBreak);
            enter();
            now = now.substring(lineBreak + 1);
        }
        setInput(now + after, now.length());
        return true;
    }

    /**
     * Enters what is being typed: the run gets it as a line, and the console has it from now
     * on, as input - a process that is not on a terminal does not show what it reads.
     */
    private void enter() {
        ConsoleInput input = input();
        if (input == null) {
            return;
        }
        String line = text.input() + "\n";
        text.setInput("");
        area.select(text.end());
        console.append(line, OutputKind.INPUT);
        hand(() -> input.write(line));
    }

    /**
     * Hands the run its input, or the end of it: what takes it is the run's own and may fail -
     * a process that went, a stream that was closed -, which is logged, as a link that fails
     * to open is, and is not an error of the Output window. The console goes on.
     */
    private static void hand(Runnable toTheRun) {
        try {
            toTheRun.run();
        } catch (RuntimeException ex) {
            Logger.getLogger(ConsolePane.class.getName()).log(Level.WARNING, "The input of a run failed to take it", ex);
        }
    }

    /**
     * What is typed in the text, while the run reads input, is what the run will read: it is
     * shown at the end of the text, where it can be edited until it is entered. Keys that are
     * commands - with the shortcut key, Control or Alt - and those that type nothing are not
     * input.
     */
    private void keyTyped(KeyEvent event) {
        String typed = event.getCharacter();
        if (typed == null || typed.isEmpty() || typed.charAt(0) < ' ' || typed.charAt(0) == 127
                || event.isShortcutDown() || event.isControlDown() || event.isAltDown() || event.isMetaDown()) {
            return;
        }
        if (type(typed)) {
            event.consume();
        }
    }

    /**
     * The keys that edit and enter what is being typed, while the run reads input: Enter, the
     * end of the input - Ctrl+D with nothing typed, as in a terminal -, paste, Tab, which
     * types a tab and does not move the keyboard to the next control, and deleting a character
     * on either side of the caret.
     *
     * @return whether {@code event} was one of them
     */
    private boolean inputKeyPressed(KeyEvent event) {
        ConsoleInput input = input();
        if (input == null) {
            return false;
        }
        String pending = text.input();
        int at = inputCaret();
        if (PASTE.match(event)) {
            paste();
        } else if (event.getCode() == KeyCode.D && event.isControlDown() && !event.isAltDown() && !event.isMetaDown()
                && !event.isShiftDown()) {
            if (!pending.isEmpty()) {
                return false;
            }
            hand(input::end);
        } else if (event.isShortcutDown() || event.isAltDown() || event.isMetaDown() || event.isControlDown()) {
            return false;
        } else if (event.getCode() == KeyCode.ENTER) {
            enter();
        } else if (event.getCode() == KeyCode.TAB && !event.isShiftDown()) {
            // A character of the input, as in a terminal, and not the way out of the text.
            type("\t");
        } else if (event.getCode() == KeyCode.BACK_SPACE && at > 0) {
            int from = pending.offsetByCodePoints(at, -1);
            setInput(pending.substring(0, from) + pending.substring(at), from);
        } else if (event.getCode() == KeyCode.DELETE && at >= 0 && at < pending.length()) {
            setInput(pending.substring(0, at) + pending.substring(pending.offsetByCodePoints(at, 1)), at);
        } else {
            return false;
        }
        return true;
    }

    /** Pastes the text of the clipboard into what is being typed, when the run reads input. */
    void paste() {
        String clip = Clipboard.getSystemClipboard().getString();
        if (clip != null && !clip.isEmpty()) {
            type(clip);
        }
    }

    // --- links ---

    /**
     * The link under the mouse, or {@code null}. Only over the text itself: the position the
     * area gives for a place past the end of a line is the end of that line, where a link may end.
     */
    private OutputLink linkUnder(MouseEvent event) {
        if (!(event.getPickResult().getIntersectedNode() instanceof Text)) {
            return null;
        }
        TextPos position = area.getTextPosition(event.getScreenX(), event.getScreenY());
        return position == null ? null : text.linkAt(position.index(), position.charIndex());
    }

    /** The link the caret is in or right after, or {@code null}. */
    OutputLink linkAtCaret() {
        TextPos caret = area.getCaretPosition();
        if (caret == null) {
            return null;
        }
        OutputLink link = text.linkAt(caret.index(), caret.offset());
        return link != null ? link : text.linkAt(caret.index(), caret.offset() - 1);
    }

    /** A click on a link opens it: one click of the main button that selects nothing. */
    private void mouseClicked(MouseEvent event) {
        if (event.getButton() != MouseButton.PRIMARY || event.getClickCount() != 1
                || !event.isStillSincePress() || event.isShiftDown() || area.hasNonEmptySelection()) {
            return;
        }
        OutputLink link = linkUnder(event);
        if (link != null) {
            open(link);
            event.consume();
        }
    }

    /**
     * Over a link the mouse is a hand. The cursor is set on the text node of the link - the
     * area has its own for the text, which one set on the area would not replace -; a paragraph
     * that is built again has new nodes.
     */
    private void mouseMoved(MouseEvent event) {
        if (event.getPickResult().getIntersectedNode() instanceof Text node) {
            Cursor cursor = linkUnder(event) == null ? null : Cursor.HAND;
            if (node.getCursor() != cursor) {
                ((Node) node).setCursor(cursor);
            }
        }
    }

    /** Opens {@code link}; one that fails is logged and the console goes on. */
    private static void open(OutputLink link) {
        try {
            link.open();
        } catch (RuntimeException ex) {
            Logger.getLogger(ConsolePane.class.getName()).log(Level.WARNING, "An output link failed to open", ex);
        }
    }

    // --- actions ---

    private void rerun() {
        Runnable rerun = console.rerunProperty().get();
        if (rerun != null && console.runProperty().get() == null) {
            rerun.run();
        }
    }

    private void rerunWith() {
        Runnable rerunWith = console.rerunWithProperty().get();
        if (rerunWith != null && console.runProperty().get() == null) {
            rerunWith.run();
        }
    }

    private void toolSettings() {
        Runnable settings = console.toolSettingsProperty().get();
        if (settings != null) {
            settings.run();
        }
    }

    private void stop() {
        ConsoleModel.Run run = console.runProperty().get();
        if (run != null) {
            run.stop();
        }
    }

    /** Opens the filter bar: only the lines that have what is typed in it are shown. */
    void filter() {
        filterBar.open();
    }

    void toggleWrapText() {
        settings.wrapTextProperty().set(!settings.wrapTextProperty().get());
    }

    void largerFont() {
        settings.largerFont();
    }

    void smallerFont() {
        settings.smallerFont();
    }

    /** Clears the console: its text is gone for good. */
    void clear() {
        console.clear();
    }

    /** Closes this pane's tab. */
    void close() {
        close.run();
    }

    /** Asks for a file and {@linkplain #saveTo saves} the console text to it. */
    void saveAs() {
        if (getScene() == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(message("TITLE_SaveAs"));
        chooser.setInitialFileName(console.getName().replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt");
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file != null) {
            saveTo(file.toPath());
        }
    }

    /**
     * Writes the console text, as UTF-8, to {@code file}, off the JavaFX Application Thread: a long
     * build log takes time to gather and to write. A failure is reported to the user.
     *
     * @return the task doing the writing
     */
    RequestProcessor.Task saveTo(Path file) {
        return SAVER.post(() -> {
            try {
                Files.writeString(file, console.text(), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException ex) {
                ErrorReporter.report(message("TITLE_SaveAs"),
                        NbBundle.getMessage(ConsolePane.class, "ERR_SaveAs", file), null, ex);
            }
        });
    }

    /**
     * Runs the {@linkplain OutputCommands command} whose shortcut, as the keymap has it, was
     * pressed, or finds: the keys of Find, Find Next and Find Previous are the find bar's.
     */
    private void keyPressed(KeyEvent event) {
        Runnable find = ConsoleFindBar.findShortcut().match(event) ? findBar::open
                : ConsoleFindBar.findNextShortcut().match(event) ? findBar::findNext
                : ConsoleFindBar.findPreviousShortcut().match(event) ? findBar::findPrevious
                : event.getCode() != KeyCode.ESCAPE ? null
                // Esc closes the bars from the bottom one up.
                : findBar.isOpen() ? findBar::close : filterBar.isOpen() ? filterBar::close : null;
        if (find != null) {
            find.run();
            event.consume();
            return;
        }
        // In what is being typed, Enter enters it: a link may end right where that starts.
        if (event.getCode() == KeyCode.ENTER && !event.isShiftDown() && !event.isShortcutDown() && !event.isAltDown()
                && (input() == null || inputCaret() < 0)) {
            OutputLink link = linkAtCaret();
            if (link != null) {
                open(link);
                event.consume();
                return;
            }
        }
        if (inputKeyPressed(event)) {
            event.consume();
            return;
        }
        for (ConsoleCommand command : OutputCommands.all()) {
            KeyCombination shortcut = command.shortcut();
            if (shortcut != null && shortcut.match(event)) {
                run(command);
                event.consume();
                return;
            }
        }
    }

    /** Runs {@code command} on this console: the console the user is acting on is the active one. */
    private void run(ConsoleCommand command) {
        OutputCommands.activate(this);
        command.run();
    }

    // --- context menu ---

    /**
     * NetBeans' Output window menu. It is shown from an event filter, as the rich text area's
     * behaviour consumes the context-menu request itself, and a press in the text hides it, as a
     * popup anchored on a node does not auto-hide on clicks inside that node. The accelerators
     * are what the items display - for the {@link OutputCommands}, the shortcuts of the keymap -;
     * {@link #keyPressed} is what handles the keys. Keys and items run the same registered command.
     */
    private void installContextMenu() {
        MenuItem rerun = item("CTX_Rerun", null, this::rerun);
        MenuItem rerunWith = item("CTX_RerunWith", null, this::rerunWith);
        MenuItem stop = item("CTX_Stop", null, this::stop);
        MenuItem toolSettings = item("CTX_ToolSettings", null, this::toolSettings);

        MenuItem copy = item("CTX_Copy", COPY, area::copy);
        MenuItem paste = item("CTX_Paste", PASTE, this::paste);

        MenuItem find = item("CTX_Find", null, findBar::open);
        MenuItem findNext = item("CTX_FindNext", null, findBar::findNext);
        MenuItem findPrevious = item("CTX_FindPrevious", null, findBar::findPrevious);
        MenuItem filter = item("CTX_Filter", null, () -> run(OutputCommands.FILTER));

        CheckMenuItem wrap = new CheckMenuItem(message("CTX_WrapText"));
        wrap.setOnAction(e -> run(OutputCommands.WRAP_TEXT));
        MenuItem larger = item("CTX_LargerFont", null, () -> run(OutputCommands.LARGER_FONT));
        MenuItem smaller = item("CTX_SmallerFont", null, () -> run(OutputCommands.SMALLER_FONT));
        MenuItem outputSettings = item("CTX_Settings", null, ConsolePane::outputSettings);

        MenuItem saveAs = item("CTX_SaveAs", null, () -> run(OutputCommands.SAVE_AS));
        MenuItem clear = item("CTX_Clear", null, () -> run(OutputCommands.CLEAR));
        MenuItem closeItem = item("CTX_Close", null, () -> run(OutputCommands.CLOSE));

        // TODO folds: the text model hides the folded lines, a left side decorator draws the handles
        Menu folds = new Menu(message("CTX_OutputFolds"));
        folds.setDisable(true);

        ContextMenu menu = new ContextMenu(
                rerun, rerunWith, stop, toolSettings,
                new SeparatorMenuItem(), copy, paste,
                new SeparatorMenuItem(), find, findNext, findPrevious, filter,
                new SeparatorMenuItem(), wrap, larger, smaller, outputSettings,
                new SeparatorMenuItem(), saveAs, clear, closeItem,
                new SeparatorMenuItem(), folds);
        menu.setOnShowing(e -> {
            // The shortcuts as the keymap has them now.
            find.setAccelerator(ConsoleFindBar.findShortcut());
            findNext.setAccelerator(ConsoleFindBar.findNextShortcut());
            findPrevious.setAccelerator(ConsoleFindBar.findPreviousShortcut());
            filter.setAccelerator(OutputCommands.FILTER.shortcut());
            wrap.setAccelerator(OutputCommands.WRAP_TEXT.shortcut());
            larger.setAccelerator(OutputCommands.LARGER_FONT.shortcut());
            smaller.setAccelerator(OutputCommands.SMALLER_FONT.shortcut());
            saveAs.setAccelerator(OutputCommands.SAVE_AS.shortcut());
            clear.setAccelerator(OutputCommands.CLEAR.shortcut());
            closeItem.setAccelerator(OutputCommands.CLOSE.shortcut());
            ConsoleModel.Run running = console.runProperty().get();
            rerun.setDisable(running != null || console.rerunProperty().get() == null);
            rerunWith.setDisable(running != null || console.rerunWithProperty().get() == null);
            stop.setDisable(running == null || !running.canStop());
            toolSettings.setDisable(console.toolSettingsProperty().get() == null);
            wrap.setSelected(settings.wrapTextProperty().get());
            copy.setDisable(!area.hasNonEmptySelection());
            paste.setDisable(input() == null);
            outputSettings.setDisable(OptionsDisplayer.getDefault() == null);
            larger.setDisable(settings.fontSizeProperty().get() >= OutputSettings.MAX_FONT_SIZE);
            smaller.setDisable(settings.fontSizeProperty().get() <= OutputSettings.MIN_FONT_SIZE);
        });
        area.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, e -> {
            if (!area.isFocused()) {
                area.requestFocus();
            }
            menu.hide();
            menu.show(area, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        area.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> menu.hide());
    }

    private static MenuItem item(String key, KeyCombination accelerator, Runnable action) {
        MenuItem item = new MenuItem(message(key));
        item.setAccelerator(accelerator);
        item.setOnAction(e -> action.run());
        return item;
    }

    private static KeyCombination shortcut(KeyCode code) {
        return new KeyCodeCombination(code, KeyCombination.SHORTCUT_DOWN);
    }

    private static String message(String key) {
        return NbBundle.getMessage(ConsolePane.class, key);
    }
}
