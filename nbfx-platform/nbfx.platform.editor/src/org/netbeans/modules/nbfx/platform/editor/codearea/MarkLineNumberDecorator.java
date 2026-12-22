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

import org.netbeans.api.nbfx.editor.EditorAnnotation;
import org.netbeans.api.nbfx.editor.EditorMark;
import org.netbeans.api.nbfx.editor.EditorMarks;
import org.netbeans.api.nbfx.editor.LineNote;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.AccessibleAction;
import javafx.scene.AccessibleRole;
import javafx.scene.Cursor;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import jfx.incubator.scene.control.richtext.Marker;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;

import java.text.DecimalFormat;
import java.util.Arrays;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.beans.property.ObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.text.Font;
import jfx.incubator.scene.control.richtext.SideDecorator;
import org.openide.util.NbBundle;

/**
 * A {@link SideDecorator} that shows line numbers (like the built-in
 * {@code LineNumberDecorator}) but shows a glyph in place of the number of a line that has one,
 * as NetBeans does: that of an error or of a warning, with their messages in its tooltip, or that
 * of its {@link EditorAnnotation}.
 * <p>
 * A line with both shows the glyph of the diagnostic, which matters more: the icon of its
 * annotation is not seen then, but its tooltip says the annotation after the messages, and a
 * click on it does what the annotation does.
 * <p>
 * The glyphs are not stops of the keyboard: a gutter with one for each line that has something
 * would be many, and what they do is done from the text - the diagnostics are gone through with
 * the marks of the {@link ErrorStripe}, and the action of an annotation is that of a command of
 * its language at the caret. To a screen reader each glyph is named by its line and what it
 * tells, an image when it does nothing and a button that can be pressed when it has an action.
 * <p>
 * And the {@link LineNote notes} of the lines, when the view is given some: a column of its own
 * at the left of the numbers, as wide as the longest of them up to {@value #NOTE_CHARS} letters,
 * with the note of each line that has one and nothing for the others.
 */
public class MarkLineNumberDecorator implements SideDecorator {

    private static final DecimalFormat FORMAT = new DecimalFormat("###0");

    /** The side of the glyphs, and the width the gutter keeps for them when line numbers are hidden. */
    private static final double BADGE_SIZE = 16;
    /** The room a glyph leaves in the height of its line, over and under it together. */
    private static final double GLYPH_MARGIN = 2;

    private final EditorMarks marks;
    private final ObjectProperty<Font> fontProperty;

    private boolean showLineNumbers = true;
    /** The annotations, on markers so they follow the text's edits. */
    private final List<PlacedAnnotation> annotations = new ArrayList<>();

    private record PlacedAnnotation(Marker marker, EditorAnnotation annotation) {
    }

    /** How many letters the column of the notes is wide at most: a longer note is cut. */
    static final int NOTE_CHARS = 28;
    /** The notes, on markers so they follow the text's edits; none for no column. */
    private final List<PlacedNote> notes = new ArrayList<>();
    /** How many letters the longest note has, up to {@link #NOTE_CHARS}. */
    private int noteChars;

    private record PlacedNote(Marker marker, LineNote note) {
    }

    /**
     * @param marks           the marks of the document, with its errors and warnings
     * @param fontProperty    the CodeArea font property to bind label fonts to
     */
    public MarkLineNumberDecorator(EditorMarks marks, ObjectProperty<Font> fontProperty) {
        this.marks = marks;
        this.fontProperty = fontProperty;
    }

    /** Sets whether line numbers are shown.*/
    public void setShowLineNumbers(boolean showLineNumbers) {
        this.showLineNumbers = showLineNumbers;
    }

    /** Replaces the annotations shown, each kept on a marker of {@code model} at its line. */
    public void setAnnotations(CodeTextModel model, List<EditorAnnotation> newAnnotations) {
        annotations.clear();
        for (EditorAnnotation annotation : newAnnotations) {
            if (annotation.line() < model.size()) {
                annotations.add(new PlacedAnnotation(model.getMarker(TextPos.ofLeading(annotation.line(), 0)), annotation));
            }
        }
    }

    /** Replaces the notes shown, each kept on a marker of {@code model} at its line; none takes their column away. */
    public void setNotes(CodeTextModel model, List<LineNote> newNotes) {
        notes.clear();
        noteChars = 0;
        // The first of two for one line is the one shown: the other does not widen the column.
        java.util.Set<Integer> lines = new java.util.HashSet<>();
        for (LineNote note : newNotes) {
            if (note.line() < model.size() && lines.add(note.line())) {
                notes.add(new PlacedNote(model.getMarker(TextPos.ofLeading(note.line(), 0)), note));
                noteChars = Math.clamp(note.text().length(), noteChars, NOTE_CHARS);
            }
        }
    }

    /**
     * The note of the line at {@code index}: the first, of two that edits brought to one line.
     * Looked for among all of them, for each line that is drawn: a marker moves with its line,
     * and where it is now is for it to say.
     */
    private LineNote noteAt(int index) {
        for (PlacedNote placed : notes) {
            if (placed.marker().getIndex() == index) {
                return placed.note();
            }
        }
        return null;
    }

    private EditorAnnotation annotationAt(int index) {
        for (PlacedAnnotation placed : annotations) {
            if (placed.marker().getIndex() == index) {
                return placed.annotation();
            }
        }
        return null;
    }

    @Override
    public double getPrefWidth(double viewWidth) {
        return 0;
    }

    @Override
    public Node getMeasurementNode(int index) {
        if (!showLineNumbers) {
            // No numbers to take the glyphs' place: room for a glyph all the same, there or not,
            // so that the text does not move when the first one comes.
            return notes.isEmpty() ? spacer() : createNode("", -1, List.of());
        }
        String s = FORMAT.format(index + 300);
        char[] cs = new char[s.length()];
        Arrays.fill(cs, '8');
        return createNode(new String(cs), -1, List.of());
    }

    @Override
    public Node getNode(int index) {
        return createNode(FORMAT.format(index + 1), index, diagnosticsOn(index));
    }

    /** The errors and warnings on a line, in the order of the text. */
    private List<EditorMark> diagnosticsOn(int index) {
        return marks.ofLine(index).stream().filter(mark -> mark.kind().isDiagnostic()).toList();
    }

    /** As wide as a glyph, and empty: the cell of a line with nothing to show when the numbers are hidden. */
    private static Region spacer() {
        Region spacer = new Region();
        spacer.getStyleClass().add("line-number-decorator");
        spacer.setMinSize(BADGE_SIZE, 1);
        spacer.setPrefSize(BADGE_SIZE, 1);
        return spacer;
    }

    private Node createNode(String text, int index, List<EditorMark> diagnostics) {
        // The line is shown as the most severe of what it has: an error, else a warning.
        EditorMark.Kind severity = diagnostics.stream()
                .map(EditorMark::kind).max(Comparator.naturalOrder()).orElse(null);
        EditorAnnotation annotation = index < 0 ? null : annotationAt(index);
        boolean noted = !notes.isEmpty();
        if (severity == null && !showLineNumbers && annotation == null && !noted) {
            return spacer();
        }

        HBox container = new HBox();
        container.getStyleClass().add("line-number-decorator");
        container.setAlignment(Pos.CENTER_RIGHT);
        container.setMinSize(BADGE_SIZE, 1);
        container.setPrefSize(BADGE_SIZE, 1);
        container.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        if (noted) {
            // At the left of the number, in the room the longest of them needs: measured by as
            // many letters as that one has.
            container.getChildren().add(index < 0 ? noteLabel("8".repeat(noteChars), null, index)
                    : noteLabel(null, noteAt(index), index));
            container.setPrefWidth(-1);
        }

        if (severity != null || annotation != null) {
            // The line's glyph takes the place of its number, at the right, as in NetBeans. That
            // of an error or a warning comes before that of an annotation, which is still told of
            // in the tooltip, and still done by a click.
            Runnable[] action = new Runnable[1];
            StackPane badge = new StackPane() {
                @Override
                public void executeAccessibleAction(AccessibleAction fired, Object... parameters) {
                    // What a screen reader does with the glyph it is on: what a click does.
                    if (fired == AccessibleAction.FIRE && action[0] != null) {
                        action[0].run();
                    } else {
                        super.executeAccessibleAction(fired, parameters);
                    }
                }
            };
            badge.getStyleClass().add("annotation-badge");
            if (severity != null) {
                badge.getStyleClass().add("diagnostic-glyph");
            }
            // As wide as a glyph, and as high as the line is, which is for the font to say.
            badge.setMinSize(BADGE_SIZE, 1);
            badge.setPrefSize(BADGE_SIZE, 1);
            badge.setMaxSize(BADGE_SIZE, Double.MAX_VALUE);
            ImageView glyph = new ImageView(severity != null ? glyph(severity) : annotation.icon());
            // The glyph within its line, with a little room over and under it: at its full size
            // it would reach into the lines next to it, and touch their glyphs.
            DoubleBinding side = Bindings.createDoubleBinding(() -> {
                double height = container.getHeight();
                return height <= 0 ? BADGE_SIZE : Math.clamp(height - GLYPH_MARGIN, 1, BADGE_SIZE);
            }, container.heightProperty());
            glyph.fitWidthProperty().bind(side);
            glyph.fitHeightProperty().bind(side);
            glyph.setPreserveRatio(true);
            glyph.setSmooth(true);
            badge.getChildren().add(glyph);
            String told = tooltipText(diagnostics, annotation);
            if (told != null) {
                Tooltip tooltip = new Tooltip();
                DiagnosticsSupport.say(tooltip, told);
                Tooltip.install(badge, tooltip);
            }
            // Named by its line and what it tells; a glyph that tells nothing, by its line alone.
            badge.setAccessibleText(told == null
                    ? NbBundle.getMessage(MarkLineNumberDecorator.class, "Gutter.line", index + 1)
                    : NbBundle.getMessage(MarkLineNumberDecorator.class, "Gutter.glyph", index + 1, told));
            if (annotation != null && annotation.action() != null) {
                badge.setCursor(Cursor.HAND);
                badge.setAccessibleRole(AccessibleRole.BUTTON);
                badge.setOnMouseClicked(e -> {
                    if (e.getButton() == MouseButton.PRIMARY) {
                        Bounds bounds = badge.localToScreen(badge.getBoundsInLocal());
                        annotation.action().accept(bounds == null
                                ? new Point2D(e.getScreenX(), e.getScreenY())
                                : new Point2D(bounds.getMaxX(), bounds.getMaxY()));
                        e.consume();
                    }
                });
                action[0] = () -> {
                    Bounds bounds = badge.localToScreen(badge.getBoundsInLocal());
                    annotation.action().accept(bounds == null ? Point2D.ZERO : new Point2D(bounds.getMaxX(), bounds.getMaxY()));
                };
            } else {
                // Something to be read, and nothing to be done: it is not a control.
                badge.setAccessibleRole(AccessibleRole.IMAGE_VIEW);
            }
            container.getChildren().add(badge);
            container.setPrefWidth(-1);
        } else if (showLineNumbers) {
            Label numberLabel = new Label(text);
            numberLabel.getStyleClass().add("line-number-decorator-label");
            numberLabel.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            numberLabel.setMinHeight(1);
            numberLabel.setPrefHeight(1);
            numberLabel.setAlignment(Pos.CENTER_RIGHT);
            numberLabel.setOpacity(1.0);
            if (fontProperty != null) {
                numberLabel.fontProperty().bind(fontProperty);
            }
            // What room there is more goes to the note, where there are notes: the numbers stay at the right.
            HBox.setHgrow(numberLabel, noted ? Priority.NEVER : Priority.ALWAYS);
            container.getChildren().add(numberLabel);
            container.setPrefWidth(-1);
        } else if (noted) {
            // Neither a number nor a glyph: the room of a glyph, as the lines that have one.
            Region room = new Region();
            room.setMinSize(BADGE_SIZE, 1);
            room.setPrefSize(BADGE_SIZE, 1);
            container.getChildren().add(room);
        }
        return container;
    }

    /**
     * The cell of the note of a line, or of none: empty then, and as wide.
     *
     * @param measure what to measure the column by, for the cell that only measures; else {@code null}
     */
    private Label noteLabel(String measure, LineNote note, int index) {
        Label label = new Label(measure != null ? measure : note == null ? "" : note.text()) {
            @Override
            public void executeAccessibleAction(AccessibleAction fired, Object... parameters) {
                if (fired == AccessibleAction.FIRE && note != null && note.action() != null) {
                    note.action().run();
                } else {
                    super.executeAccessibleAction(fired, parameters);
                }
            }
        };
        label.getStyleClass().add("line-note");
        label.setTextOverrun(OverrunStyle.ELLIPSIS);
        label.setAlignment(Pos.CENTER_LEFT);
        label.setMinSize(0, 1);
        label.setPrefHeight(1);
        label.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        if (fontProperty != null) {
            label.fontProperty().bind(fontProperty);
        }
        HBox.setHgrow(label, Priority.ALWAYS);
        if (note != null) {
            if (note.tooltip() != null) {
                Tooltip.install(label, new Tooltip(note.tooltip()));
            }
            label.setAccessibleText(NbBundle.getMessage(MarkLineNumberDecorator.class, "Gutter.glyph", index + 1,
                    note.tooltip() != null ? note.tooltip() : note.text()));
            if (note.action() != null) {
                label.setCursor(Cursor.HAND);
                label.setAccessibleRole(AccessibleRole.BUTTON);
                label.setOnMouseClicked(e -> {
                    if (e.getButton() == MouseButton.PRIMARY) {
                        note.action().run();
                        e.consume();
                    }
                });
            }
        }
        return label;
    }

    /**
     * What the glyph of a line says: the messages of its errors and warnings, each apart, and
     * then what its annotation says. An error or a warning without a message is told as what it
     * is, once for its kind, so that its glyph is never one that says nothing; {@code null} when
     * the line has no diagnostic and its annotation says nothing.
     */
    static String tooltipText(List<EditorMark> diagnostics, EditorAnnotation annotation) {
        List<String> told = new ArrayList<>();
        for (EditorMark diagnostic : diagnostics) {
            String message = diagnostic.message() != null ? diagnostic.message()
                    : NbBundle.getMessage(MarkLineNumberDecorator.class,
                            diagnostic.kind() == EditorMark.Kind.ERROR ? "Gutter.error" : "Gutter.warning");
            if (diagnostic.message() != null || !told.contains(message)) {
                told.add(message);
            }
        }
        if (annotation != null && annotation.tooltip() != null) {
            told.add(annotation.tooltip());
        }
        return told.isEmpty() ? null : String.join("\n\n", told);
    }

    /** The glyph of a line with an error, or with a warning and no error: those of NetBeans' hints. */
    static Image glyph(EditorMark.Kind severity) {
        return severity == EditorMark.Kind.ERROR ? Glyphs.ERROR : Glyphs.WARNING;
    }

    /** Loaded when the first line with a diagnostic is shown, and shared by every gutter. */
    private static final class Glyphs {

        static final Image ERROR = load("error-glyph.png");
        static final Image WARNING = load("warning-glyph.png");

        private static Image load(String name) {
            return new Image(Objects.requireNonNull(MarkLineNumberDecorator.class.getResource(name), name).toExternalForm());
        }
    }
}
