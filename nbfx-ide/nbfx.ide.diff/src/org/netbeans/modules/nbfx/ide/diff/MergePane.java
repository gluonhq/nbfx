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
package org.netbeans.modules.nbfx.ide.diff;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ObservableValue;
import javafx.geometry.HPos;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.EditorService;
import org.netbeans.api.nbfx.editor.LineBand;
import org.netbeans.api.nbfx.icons.ToolIcons;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * A file in conflict, as NetBeans' merge editor shows it: its two sides beside each other, each
 * in a read-only editor under its heading, and below them the file that results. The conflicts
 * are marked in the three; two buttons, and the keys of the diff, go from one to the next, and
 * the one the view is at is taken with the button of a side - Accept - or as both have it. What
 * is taken shows in the result at once, and the view goes on to the next conflict that is not
 * resolved. A conflict that is taken can be taken another way.
 * <p>
 * The result is not typed in: it is what the choices make it. Saving writes it through the
 * {@link MergeSource}, also half way, with the conflicts that are left as they were in the file.
 */
final class MergePane extends BorderPane implements DiffContent {

    private static final Logger LOG = Logger.getLogger(MergePane.class.getName());
    /** The lines kept in view above the conflict gone to. */
    private static final int CONTEXT_LINES = 3;

    private MergeSource source;
    private List<MergeChoice> choices = List.of();
    private int current = -1;
    private EditorDocument left;
    private EditorDocument right;
    private EditorDocument result;
    /** The conflicts as they are marked in the three texts. */
    private List<LineBand> leftBands = List.of();
    private List<LineBand> rightBands = List.of();
    private List<LineBand> resultBands = List.of();
    /** Where the conflicts are in the result as it is shown: asked of the source once for each result. */
    private List<MergeRange> resultRanges = List.of();
    /** What the tab says above its texts - the file changed, or what failed after a save - and is hidden without. */
    private final Label noticeText = new Label();
    private final Button readAgain = new Button(message("Merge.readAgain"));
    private final HBox notice = new HBox(noticeText, readAgain);
    /** The file as it was read again, while it waits to be shown in place of what is; or {@code null}. */
    private MergeSource newer;
    /** Whether there is nothing left to merge: the file has no conflict any more. */
    private boolean over;
    private final VBox resultSide = new VBox();
    private final Label summary = new Label();
    private final Label counter = DiffPane.heading("");
    private final Button previous = DiffPane.button(ToolIcons.PREVIOUS_MATCH, "Merge.previous", DiffPane.PREVIOUS_KEY);
    private final Button next = DiffPane.button(ToolIcons.NEXT_MATCH, "Merge.next", DiffPane.NEXT_KEY);
    private final Button acceptLeft = accept();
    private final Button acceptRight = accept();
    private final Button acceptBoth = accept();
    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified", false);
    private final ReadOnlyObjectWrapper<EditorDocument> activeEditor = new ReadOnlyObjectWrapper<>(this, "activeEditor");
    private boolean disposed;

    MergePane(MergeSource source) {
        getStyleClass().addAll("diff-pane", "merge-pane");
        getStylesheets().add(Objects.requireNonNull(MergePane.class.getResource("diff.css")).toExternalForm());
        summary.getStyleClass().add("diff-summary");
        summary.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(summary, Priority.ALWAYS);
        counter.setMaxWidth(USE_PREF_SIZE);
        previous.setOnAction(event -> go(false));
        next.setOnAction(event -> go(true));
        acceptLeft.setOnAction(event -> take(MergeChoice.LEFT));
        acceptRight.setOnAction(event -> take(MergeChoice.RIGHT));
        acceptBoth.setText(message("Merge.accept.both"));
        acceptBoth.setOnAction(event -> take(MergeChoice.BOTH));
        HBox bar = new HBox(previous, next, counter, new Separator(Orientation.VERTICAL), summary);
        bar.getStyleClass().add("diff-bar");
        bar.setAlignment(Pos.CENTER_LEFT);
        notice.getStyleClass().add("merge-notice");
        notice.setAlignment(Pos.CENTER_LEFT);
        noticeText.setWrapText(true);
        noticeText.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(noticeText, Priority.ALWAYS);
        readAgain.setTooltip(new Tooltip(message("Merge.readAgain.tip")));
        readAgain.setOnAction(event -> {
            if (newer != null && !disposed) {
                setSource(newer);
            }
        });
        say(null, null);
        setTop(new VBox(bar, notice));
        resultSide.getStyleClass().addAll("diff-side", "merge-result");
        // Told once, of whichever editor the result is in by then: each choice makes a new one,
        // and one told for each would keep them all.
        resultSide.focusWithinProperty().subscribe(focused -> {
            if (focused && result != null) {
                activeEditor.set(result);
            }
        });
        // The keys of the diff, wherever in the merge the keyboard is.
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (DiffPane.NEXT_KEY.match(event)) {
                go(true);
                event.consume();
            } else if (DiffPane.PREVIOUS_KEY.match(event)) {
                go(false);
                event.consume();
            }
        });
        setSource(source);
    }

    /** Shows {@code source} in place of what is shown, with nothing taken. Must run on the JavaFX Application Thread. */
    void setSource(MergeSource source) {
        this.source = Objects.requireNonNull(source);
        int conflicts = source.leftRanges().size();
        if (source.rightRanges().size() != conflicts) {
            throw new IllegalArgumentException(conflicts + " conflicts on the left, " + source.rightRanges().size()
                    + " on the right");
        }
        choices = new ArrayList<>(Collections.nCopies(conflicts, MergeChoice.NONE));
        modified.set(false);
        over = false;
        say(null, null);
        disposeEditors();
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        try {
            if (editors != null) {
                left = preview(editors, source.fileName(), source.left());
                right = preview(editors, source.fileName(), source.right());
                // The line numbers of the left text next to those of the right one, as in the diff.
                left.gutterPositionProperty().set(HPos.RIGHT);
            }
        } catch (IOException | RuntimeException ex) {
            LOG.log(Level.INFO, "Cannot show the sides of " + source.fileName(), ex);
            disposeEditors();
        }
        if (left == null || right == null) {
            setCenter(DiffPane.notice(message("Merge.failed")));
            select(-1);
            return;
        }
        left.getNode().setAccessibleText(source.leftTitle());
        right.getNode().setAccessibleText(source.rightTitle());
        HBox sides = new HBox(side(source.leftTitle(), acceptLeft, left, true), side(source.rightTitle(), acceptRight, right, false));
        sides.getStyleClass().add("diff-sides");
        SplitPane parts = new SplitPane(sides, resultSide);
        parts.setOrientation(Orientation.VERTICAL);
        parts.getStyleClass().add("merge-parts");
        setCenter(parts);
        activeEditor.set(right);
        showResult();
        select(conflicts == 0 ? -1 : 0);
    }

    private static EditorDocument preview(EditorService editors, String name, String text) throws IOException {
        EditorDocument editor = editors.createPreviewDocument(DiffPane.inMemory(name, text));
        // Three texts, not where the caret is in one; and the conflicts are marked in them here.
        editor.showBreadcrumbsProperty().set(false);
        editor.showErrorStripeProperty().set(false);
        return editor;
    }

    private VBox side(String title, Button accept, EditorDocument editor, boolean isLeft) {
        VBox side = new VBox(heading(title, accept), editor.getNode());
        VBox.setVgrow(editor.getNode(), Priority.ALWAYS);
        side.getStyleClass().addAll("diff-side", isLeft ? "merge-side-left" : "merge-side-right");
        // The two sides share the width equally, whatever their texts would like.
        side.setMinWidth(0);
        side.setPrefWidth(0);
        HBox.setHgrow(side, Priority.ALWAYS);
        follow(side, editor);
        return side;
    }

    /** The editor the keyboard goes into is the one Copy and Find are of; a side is let go of with its editor. */
    private void follow(Node side, EditorDocument editor) {
        side.focusWithinProperty().subscribe(focused -> {
            if (focused && (editor == left || editor == right)) {
                activeEditor.set(editor);
            }
        });
    }

    /** Says {@code text} above the texts, with the file to read again where there is one; nothing for {@code null}. */
    private void say(String text, MergeSource again) {
        newer = again;
        noticeText.setText(text == null ? "" : text);
        readAgain.setVisible(again != null);
        readAgain.setManaged(again != null);
        notice.setVisible(text != null);
        notice.setManaged(text != null);
    }

    /**
     * The file is no longer what the choices here were made on, and {@code newer} is what it is
     * now: said, with what was chosen kept to be looked at until it is read again.
     */
    void outdated(MergeSource newer) {
        if (!disposed) {
            say(NbBundle.getMessage(MergePane.class, "Merge.outdated", source.fileName()), Objects.requireNonNull(newer));
        }
    }

    /** Nothing is left to merge, for {@code why}: said, with no more choices taken and nothing to save. */
    void over(String why) {
        if (disposed) {
            return;
        }
        over = true;
        modified.set(false);
        say(why, null);
        // Not how many of them were resolved here: there are none.
        summary.setText(message("Merge.none"));
        select(-1);
    }

    /** What followed a save failed, for {@code why}: said, and as not saved again, to be tried again. */
    private void failedLater(MergeSource saved, String why) {
        if (!disposed && !over && saved == source) {
            say(why, null);
            modified.set(true);
        }
    }

    MergeSource source() {
        return source;
    }

    String notice() {
        return notice.isVisible() ? noticeText.getText() : null;
    }

    Button readAgainButton() {
        return readAgain;
    }

    /** A heading with the button that takes the conflict the view is at as this text has it. */
    private static HBox heading(String title, Button accept) {
        Label name = DiffPane.heading(title);
        HBox.setHgrow(name, Priority.ALWAYS);
        HBox heading = new HBox(name, accept);
        heading.getStyleClass().add("merge-heading");
        heading.setAlignment(Pos.CENTER);
        return heading;
    }

    private static Button accept() {
        Button button = new Button(message("Merge.accept"));
        button.getStyleClass().add("merge-accept");
        return button;
    }

    /** Takes the conflict the view is at as {@code choice}, and goes on to the next that is not resolved. */
    private void take(MergeChoice choice) {
        if (current >= 0) {
            take(current, choice);
        }
    }

    /** Takes the conflict at {@code index} as {@code choice}: the result has it so at once. */
    void take(int index, MergeChoice choice) {
        if (disposed || over || choices.get(index) == choice) {
            return;
        }
        choices.set(index, choice);
        modified.set(true);
        showResult();
        // On to the next one that waits, after this or before it; this one, with none.
        int waits = -1;
        for (int i = 1; i <= choices.size() && waits < 0; i++) {
            int at = (index + i) % choices.size();
            if (choices.get(at) == MergeChoice.NONE) {
                waits = at;
            }
        }
        select(waits < 0 || choice == MergeChoice.NONE ? index : waits);
    }

    /** The result as the choices make it, in a new editor in place of the one shown; the sides marked by them. */
    private void showResult() {
        EditorDocument was = result;
        result = null;
        EditorService editors = Lookup.getDefault().lookup(EditorService.class);
        Node shown;
        try {
            result = preview(Objects.requireNonNull(editors), source.fileName(), source.result(choices));
            resultRanges = source.resultRanges(choices);
            resultBands = bands(resultRanges, true);
            result.setLineBands(resultBands);
            result.getNode().setAccessibleText(message("Merge.result"));
            shown = result.getNode();
        } catch (IOException | RuntimeException ex) {
            LOG.log(Level.INFO, "Cannot show the result of " + source.fileName(), ex);
            shown = DiffPane.notice(message("Merge.failed"));
        }
        VBox.setVgrow(shown, Priority.ALWAYS);
        resultSide.getChildren().setAll(heading(message("Merge.result"), acceptBoth), shown);
        if (activeEditor.get() == was) {
            activeEditor.set(result != null ? result : right);
        }
        release(was);
        leftBands = bands(source.leftRanges(), false, MergeChoice.LEFT);
        rightBands = bands(source.rightRanges(), false, MergeChoice.RIGHT);
        left.setLineBands(leftBands);
        right.setLineBands(rightBands);
        long resolved = choices.stream().filter(choice -> choice != MergeChoice.NONE).count();
        summary.setText(choices.isEmpty() ? message("Merge.none")
                : NbBundle.getMessage(MergePane.class, "Merge.summary", resolved, choices.size()));
    }

    /**
     * The conflicts marked in a text: one that waits as a change; in the result, one that is
     * taken as added; in a side, as added where it was taken from that side, and as deleted
     * where it was taken from the other alone.
     */
    private List<LineBand> bands(List<MergeRange> ranges, boolean ofResult, MergeChoice... side) {
        List<LineBand> bands = new ArrayList<>(ranges.size());
        for (int i = 0; i < ranges.size(); i++) {
            MergeChoice choice = choices.get(i);
            boolean taken = ofResult || choice == side[0] || choice == MergeChoice.BOTH
                    || choice == MergeChoice.BOTH_RIGHT_FIRST;
            bands.add(new LineBand(ranges.get(i).line(), ranges.get(i).lines(),
                    choice == MergeChoice.NONE ? DiffLines.CHANGED : taken ? DiffLines.ADDED : DiffLines.DELETED));
        }
        return bands;
    }

    private void go(boolean forward) {
        int target = DiffLines.step(current, choices.size(), forward);
        if (target != current) {
            select(target);
        }
    }

    /** Makes the conflict at {@code index} the one the view is at, and brings it into view in the three texts. */
    void select(int index) {
        current = over || index < 0 || index >= choices.size() ? -1 : index;
        counter.setText(current < 0 ? ""
                : NbBundle.getMessage(MergePane.class, "Diff.counter", current + 1, choices.size()));
        previous.setDisable(current <= 0);
        next.setDisable(current < 0 || current >= choices.size() - 1);
        for (Button accept : List.of(acceptLeft, acceptRight, acceptBoth)) {
            accept.setDisable(current < 0);
        }
        if (current < 0 || source == null || left == null) {
            return;
        }
        String leftTip = NbBundle.getMessage(MergePane.class, "Merge.accept.tip", current + 1, choices.size(),
                source.leftTitle());
        String rightTip = NbBundle.getMessage(MergePane.class, "Merge.accept.tip", current + 1, choices.size(),
                source.rightTitle());
        String bothTip = NbBundle.getMessage(MergePane.class, "Merge.accept.both.tip", current + 1, choices.size(),
                source.leftTitle(), source.rightTitle());
        tell(acceptLeft, leftTip);
        tell(acceptRight, rightTip);
        tell(acceptBoth, bothTip);
        left.scrollToParagraph(Math.max(0, source.leftRanges().get(current).line() - CONTEXT_LINES));
        right.scrollToParagraph(Math.max(0, source.rightRanges().get(current).line() - CONTEXT_LINES));
        if (result != null) {
            result.scrollToParagraph(Math.max(0, resultRanges.get(current).line() - CONTEXT_LINES));
        }
    }

    private static void tell(Button button, String text) {
        button.setTooltip(new Tooltip(text));
        button.setAccessibleText(text);
    }

    @Override
    public ObservableValue<Boolean> modifiedProperty() {
        return modified.getReadOnlyProperty();
    }

    /** Writes the result as it is chosen by now; with a conflict left, as one that is not resolved yet. */
    @Override
    public void save() throws IOException {
        if (over) {
            return;
        }
        MergeSource saved = source;
        saved.save(saved.result(choices), !choices.contains(MergeChoice.NONE),
                why -> Platform.runLater(() -> failedLater(saved, why)));
        modified.set(false);
        // What was said of a save that failed half way is said no longer of one that was asked again.
        if (newer == null) {
            say(null, null);
        }
    }

    /**
     * What is chosen here is saved though nothing is typed here: who closes the tab offers to.
     * Not once nothing is left to merge, nor while the file is no longer what the choices were
     * made on: a save offered then would only fail, and it is said above the texts why.
     */
    @Override
    public boolean isSaveable() {
        return !over && !disposed && newer == null;
    }

    @Override
    public FileObject subject() {
        return source.subject();
    }

    @Override
    public ObservableValue<EditorDocument> activeEditorProperty() {
        return activeEditor.getReadOnlyProperty();
    }

    @Override
    public void focusEditor() {
        EditorDocument in = activeEditor.get();
        if (in != null) {
            in.requestFocus();
        } else {
            requestFocus();
        }
    }

    /** Nothing to read again: the source says the same each time. */
    @Override
    public void refresh() {
    }

    @Override
    public void dispose() {
        disposed = true;
        disposeEditors();
    }

    private void disposeEditors() {
        EditorDocument[] were = {left, right, result};
        left = null;
        right = null;
        result = null;
        activeEditor.set(null);
        for (EditorDocument editor : were) {
            release(editor);
        }
    }

    /** Each is released whatever becomes of the others: one that fails at it is logged, not thrown. */
    private static void release(EditorDocument editor) {
        if (editor != null) {
            try {
                editor.dispose();
            } catch (RuntimeException failed) {
                LOG.log(Level.INFO, "An editor of the merge could not be released", failed);
            }
        }
    }

    List<LineBand> leftBands() {
        return leftBands;
    }

    List<LineBand> rightBands() {
        return rightBands;
    }

    List<LineBand> resultBands() {
        return resultBands;
    }

    List<MergeChoice> choices() {
        return List.copyOf(choices);
    }

    int current() {
        return current;
    }

    String counter() {
        return counter.getText();
    }

    String summary() {
        return summary.getText();
    }

    Button previousButton() {
        return previous;
    }

    Button nextButton() {
        return next;
    }

    Button acceptLeftButton() {
        return acceptLeft;
    }

    Button acceptRightButton() {
        return acceptRight;
    }

    Button acceptBothButton() {
        return acceptBoth;
    }

    EditorDocument leftEditor() {
        return left;
    }

    EditorDocument rightEditor() {
        return right;
    }

    EditorDocument resultEditor() {
        return result;
    }

    private static String message(String key) {
        return NbBundle.getMessage(MergePane.class, key);
    }
}
