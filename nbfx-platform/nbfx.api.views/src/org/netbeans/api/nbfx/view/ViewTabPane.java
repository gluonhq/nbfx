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
package org.netbeans.api.nbfx.view;

import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

/**
 * The tabs a view has inside it - the consoles of the Output, the queries of a search - whose
 * least size is that of what the selected one shows, under the header of the tabs.
 * <p>
 * A {@link TabPane} has no least size of its own, whatever its tabs hold. A view whose content
 * is one, docked in a pane that is not made smaller than its content can be laid out in, could
 * still be made as small as the pane lets any view be, with what the selected tab shows cut off
 * at its edge. With this one the view stops where that content is at its least.
 * <p>
 * The header counted is that of this pane, where it is and as high as it is: none while it is
 * hidden, as the views hide it for one tab alone. FX thread.
 *
 * @since 1.10
 */
public class ViewTabPane extends TabPane {

    private final ChangeListener<Node> contentReplaced = (observable, was, now) -> contentChanged();

    /** A pane with no tab yet. */
    public ViewTabPane() {
        getSelectionModel().selectedItemProperty().addListener((observable, was, now) -> {
            // Another tab, or the one selected given other content: measured by what is shown.
            if (was != null) {
                was.contentProperty().removeListener(contentReplaced);
            }
            if (now != null) {
                now.contentProperty().addListener(contentReplaced);
            }
            contentChanged();
        });
    }

    @Override
    protected double computeMinWidth(double height) {
        Node content = selectedContent();
        double header = getSide().isVertical() ? headerSize() : 0;
        double least = content == null ? 0 : snapSizeX(content.minWidth(-1));
        return snappedLeftInset() + header + least + snappedRightInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        Node content = selectedContent();
        double header = getSide().isHorizontal() ? headerSize() : 0;
        double least = content == null ? 0 : snapSizeY(content.minHeight(-1));
        return snappedTopInset() + header + least + snappedBottomInset();
    }

    private Node selectedContent() {
        Tab selected = getSelectionModel().getSelectedItem();
        return selected == null ? null : selected.getContent();
    }

    /**
     * How much of the pane the header of the tabs takes, across the side it is on: asked of the
     * part the default skin draws it with, a child of this pane with the style class
     * {@code tab-header-area}. None before it is there, or with a skin that has no such part.
     */
    private double headerSize() {
        for (Node child : getChildrenUnmodifiable()) {
            if (child.getStyleClass().contains("tab-header-area")) {
                // Turned on a side: its height is what it takes of the width, as the skin lays it out.
                return getSide().isHorizontal() ? snapSizeY(child.prefHeight(-1)) : snapSizeX(child.prefHeight(-1));
            }
        }
        return 0;
    }

    /** What the pane holds needs another room by now: who lays it out asks again how small it gets. */
    private void contentChanged() {
        requestLayout();
        if (getParent() != null) {
            getParent().requestLayout();
        }
    }
}
