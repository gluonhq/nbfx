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
package org.netbeans.modules.nbfx.platform.shell;

import java.util.Objects;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.icons.ToolIcons;
import org.openide.util.NbBundle;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.netbeans.spi.nbfx.multiview.MultiViewElementRegistration;
import org.openide.util.Lookup;

/**
 * The Source of an editor tab: the element that shows the editor of the tab's document, for the
 * files of every type. It is what a tab with no other element shows by itself; registered, it has
 * its place among the others by position, and its button reads "Source".
 * <p>
 * It shows what the tab has of its document: the editor, or the two of a tab that is split
 * ({@link EditorSplit}). The document is the tab's, not the element's: it is saved, closed and
 * disposed of with the tab.
 * <p>
 * Its tool bar, beside the buttons that pick the element, is the start of NetBeans' editor tool
 * bar: what finds the selection, its previous and next occurrence, and toggles the highlight of
 * the search; what shifts the lines selected to the left and to the right; and what comments
 * and uncomments them. The buttons do not take the keyboard from the editor they act on.
 */
@MultiViewElementRegistration(mimeType = "", id = SourceElement.ID,
        displayName = "#MultiView.source", position = SourceElement.POSITION)
public final class SourceElement implements MultiViewElement {

    /** The id of the Source among the elements of a tab. */
    public static final String ID = "source";

    /** Where the Source is among the elements: one registered below it comes first, and opens first. */
    public static final int POSITION = 1000;

    private final EditorDocument document;
    private final StackPane holder;
    private HBox toolBar;

    /**
     * @param context the context of the tab, with its {@link EditorDocument}
     */
    public SourceElement(Lookup context) {
        this.document = Objects.requireNonNull(context.lookup(EditorDocument.class),
                "no document in the context of the tab");
        this.holder = new StackPane(document.getNode());
        holder.getStyleClass().add("multiview-source");
    }

    @Override
    public Node getNode() {
        return holder;
    }

    @Override
    public Node getToolBar() {
        if (toolBar == null) {
            toolBar = createToolBar();
        }
        return toolBar;
    }

    private HBox createToolBar() {
        Button findSelection = button(ToolIcons.FIND_SELECTION, "findSelection", document::findSelection);
        Button findPrevious = button(ToolIcons.FIND_PREVIOUS, "findPrevious", document::findPrevious);
        Button findNext = button(ToolIcons.FIND_NEXT, "findNext", document::findNext);
        ToggleButton highlight = new ToggleButton();
        describe(highlight, ToolIcons.TOGGLE_HIGHLIGHT, "highlight");
        highlight.selectedProperty().bindBidirectional(document.searchHighlightProperty());
        Button shiftLeft = button(ToolIcons.SHIFT_LINE_LEFT, "shiftLeft", document::shiftLeft);
        Button shiftRight = button(ToolIcons.SHIFT_LINE_RIGHT, "shiftRight", document::shiftRight);
        Button comment = button(ToolIcons.COMMENT, "comment", document::comment);
        Button uncomment = button(ToolIcons.UNCOMMENT, "uncomment", document::uncomment);
        // Of a text that takes edits; and, to comment it, of a language that has a comment.
        for (Button edits : new Button[] {shiftLeft, shiftRight}) {
            edits.disableProperty().bind(document.editableProperty().not());
        }
        boolean comments = document.canComment();
        for (Button edits : new Button[] {comment, uncomment}) {
            if (comments) {
                edits.disableProperty().bind(document.editableProperty().not());
            } else {
                edits.setDisable(true);
            }
        }
        HBox bar = new HBox(new Separator(Orientation.VERTICAL), findSelection, findPrevious, findNext, highlight,
                new Separator(Orientation.VERTICAL), shiftLeft, shiftRight, new Separator(Orientation.VERTICAL),
                comment, uncomment);
        bar.getStyleClass().add("multiview-source-tool-bar");
        return bar;
    }

    private static Button button(String icon, String key, Runnable action) {
        Button button = new Button();
        describe(button, icon, key);
        button.setOnAction(event -> action.run());
        return button;
    }

    private static void describe(ButtonBase button, String icon, String key) {
        String text = NbBundle.getMessage(SourceElement.class, "MultiView.source." + key);
        button.setGraphic(ToolIcons.view(icon));
        button.setTooltip(new Tooltip(text));
        button.setAccessibleText(text);
        button.getStyleClass().add("multiview-tool-button");
        // The keyboard stays in the editor, with the selection the button acts on.
        button.setFocusTraversable(false);
    }

    /** Shows {@code node} for the document: its editor, or the two of a split. */
    void present(Node node) {
        holder.getChildren().setAll(node);
    }

    @Override
    public void requestFocus() {
        document.requestFocus();
    }
}
