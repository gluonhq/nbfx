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
package org.netbeans.modules.nbfx.platform.editor.completion;

import org.netbeans.api.nbfx.completion.CompletionItem;
import org.netbeans.api.nbfx.language.SourceElementKind;
import org.netbeans.api.nbfx.editor.ElementIcons;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.ListCell;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.text.Text;
import javafx.css.PseudoClass;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders one completion item with icon, primary label to the left, and right-side text.
 * Icons come from the shared {@link ElementIcons} mapping.
 * <p>The cell also manages selection, where two clicks are needed to commit the insert
 * text.</p>
 */
final class CompletionItemCell extends ListCell<CompletionItem> {

    private static final double ICON_SIZE = ElementIcons.ICON_SIZE;
    private static final PseudoClass EMPHASIZED = PseudoClass.getPseudoClass("emphasized");
    private static final PseudoClass SEPARATOR = PseudoClass.getPseudoClass("separator");

    private static final int MAX_MEASURED_WIDTH_CACHE_SIZE = 4096;
    private static final Map<CompletionItem, Integer> MEASURED_WIDTH_CACHE = new ConcurrentHashMap<>();

    private final ImageView iconView;
    private final Text leftText, rightText;
    private final Region separatorLine;
    private final HBox row;

    private boolean wasSelected = false;

    CompletionItemCell() {
        this(null);
    }

    CompletionItemCell(Runnable onCommit) {
        iconView = new ImageView();
        iconView.getStyleClass().add("completion-popup-icon");
        iconView.setFitWidth(ICON_SIZE);
        iconView.setFitHeight(ICON_SIZE);
        iconView.setPreserveRatio(true);
        leftText = new Text();
        leftText.getStyleClass().add("completion-popup-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        rightText = new Text();
        rightText.getStyleClass().add("completion-popup-detail");
        row = new HBox(8, iconView, leftText, spacer, rightText);
        row.getStyleClass().add("completion-popup-row");

        separatorLine = new Region();
        separatorLine.getStyleClass().add("completion-popup-separator");

        getStyleClass().add("completion-popup-cell");
        addEventFilter(MouseEvent.MOUSE_PRESSED,
                _ -> wasSelected = getListView().getSelectionModel().isSelected(getIndex()));
        // One click just selects, two clicks (either double-click or separated second click) commits.
        setOnMouseClicked(event -> {
            if (!isEmpty() && getItem() != null && onCommit != null) {
                if (event.getClickCount() > 1 || wasSelected) {
                    onCommit.run();
                }
            }
        });
    }

    @Override
    protected void updateItem(CompletionItem item, boolean empty) {
        super.updateItem(item, empty);
        setText(null);
        setDisable(false);
        pseudoClassStateChanged(SEPARATOR, item != null && item.kind() == SourceElementKind.SEPARATOR);
        if (empty || item == null) {
            setGraphic(null);
            return;
        }

        if (item.kind() == SourceElementKind.SEPARATOR) {
            setGraphic(separatorLine);
            setDisable(true);
            return;
        }

        updateGlyph(item);
        leftText.setText(item.leftText());
        leftText.pseudoClassStateChanged(EMPHASIZED, item.emphasized());
        leftText.setStrikethrough(item.deprecated());
        rightText.setText(item.rightText());
        rightText.setManaged(!item.rightText().isBlank());
        rightText.setVisible(!item.rightText().isBlank());

        setGraphic(row);
    }

    /** The icon of a code template, a drawing of ours ({@code code_template.svg}): a text with a place to fill in. */
    private static final javafx.scene.image.Image CODE_TEMPLATE = new javafx.scene.image.Image(
            java.util.Objects.requireNonNull(CompletionItemCell.class.getResource("code_template.png")).toExternalForm());

    private void updateGlyph(CompletionItem item) {
        iconView.setImage(item.codeTemplate() != null ? CODE_TEMPLATE
                : ElementIcons.iconFor(item.kind(), item.typeKind(), item.modifiers()));
    }

    /**
     * Returns the off-screen rendered width of a cell laid out with {@code item}, used
     * to size the popup. Results are cached by item as the same item can occur across queries.
     */
    static int measureCellLength(CompletionItem item) {
        Integer cached = MEASURED_WIDTH_CACHE.get(item);
        if (cached != null) {
            return cached;
        }
        CompletionItemCell cell = new CompletionItemCell();
        cell.updateItem(item, false);

        Group group = new Group(cell);
        // Measured in a scene of its own, which has no theme: the colours the rows look up are
        // given here, any of them - they are no part of a width - so that they are not reported
        // as missing for every row measured.
        group.setStyle("-nbfx-popup-text: black; -nbfx-popup-muted: gray;");
        Scene scene = new Scene(group);
        scene.getStylesheets().add(
                Objects.requireNonNull(CompletionItemCell.class.getResource("completion-popup.css")).toExternalForm());
        group.applyCss();
        group.layout();
        int width = (int) Math.ceil(group.getLayoutBounds().getWidth());
        if (MEASURED_WIDTH_CACHE.size() >= MAX_MEASURED_WIDTH_CACHE_SIZE) {
            MEASURED_WIDTH_CACHE.clear();
        }
        MEASURED_WIDTH_CACHE.put(item, width);
        return width;
    }
}

