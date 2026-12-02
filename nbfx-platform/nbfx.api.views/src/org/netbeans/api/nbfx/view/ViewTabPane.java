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

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Parent;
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
 * The content is asked its least size within the room it has: for a height or a width that is
 * given, less the header where that is on the same axis, so that content whose width depends on
 * its height is measured as it will be laid out. The pane follows the tab selected, the content
 * it is given, and content that comes to need other room where it is - a tree that is filtered,
 * a text that grows - a step after it asks to be laid out.
 * <p>
 * The header counted is that of this pane, where it is and as thick as it is: none while it is
 * hidden, as the views hide it for one tab alone. It is asked of the part the default skin draws
 * it with, a child of this pane with the style class {@code tab-header-area}; with a skin that
 * has no such part it is taken for none. FX thread.
 *
 * @since 1.10
 */
public class ViewTabPane extends TabPane {

    private final ChangeListener<Node> contentReplaced = (observable, was, now) -> {
        watchContent();
        contentChanged();
    };

    /**
     * What the skin shows the content of the selected tab in, and the least size that content
     * had when it was last asked. The skin lays that out by itself: what the content asks for
     * from there down is not told to the pane, whose least size would stay what it was.
     */
    private Parent contentHolder;
    private double contentMinWidth = -1;
    private double contentMinHeight = -1;
    private boolean contentCheckPending;
    private final ChangeListener<Boolean> contentToLayOut = (observable, was, now) -> {
        if (now && !contentCheckPending) {
            // Not here and now: this is told from inside the request for a layout, which may
            // come while the window is being laid out, and of content that is half put
            // together. It is measured once what is going on is over, in a step of its own.
            contentCheckPending = true;
            Platform.runLater(() -> {
                contentCheckPending = false;
                // Taken out of its window meanwhile, with its view: nothing to measure for.
                if (getScene() != null) {
                    contentMayNeedOtherRoom();
                }
            });
        }
    };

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
            watchContent();
            contentChanged();
        });
        // Out of a window, it follows nothing: what held its content is let go of, so that a
        // pane that is discarded is not kept by what it listened to. Back in one, it follows
        // again as it is laid out.
        sceneProperty().addListener((observable, was, now) -> {
            if (now == null) {
                unwatchContent();
            }
        });
    }

    @Override
    protected double computeMinWidth(double height) {
        Node content = selectedContent();
        double header = getSide().isVertical() ? headerSize() : 0;
        // Asked for a height, the content is asked for what is left of it: under the header,
        // when that is above or below it.
        double within = height < 0 ? -1 : Math.max(0, height - snappedTopInset() - snappedBottomInset()
                - (getSide().isHorizontal() ? headerSize() : 0));
        double least = content == null ? 0 : snapSizeX(content.minWidth(within));
        return snappedLeftInset() + header + least + snappedRightInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        Node content = selectedContent();
        double header = getSide().isHorizontal() ? headerSize() : 0;
        double within = width < 0 ? -1 : Math.max(0, width - snappedLeftInset() - snappedRightInset()
                - (getSide().isVertical() ? headerSize() : 0));
        double least = content == null ? 0 : snapSizeY(content.minHeight(within));
        return snappedTopInset() + header + least + snappedBottomInset();
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        // The skin is there by now, and the content of the selected tab where it shows it.
        watchContent();
    }

    private Node selectedContent() {
        Tab selected = getSelectionModel().getSelectedItem();
        return selected == null ? null : selected.getContent();
    }

    /** Follows the layout of what holds the content of the selected tab, once the skin has it there. */
    private void watchContent() {
        Node content = selectedContent();
        Parent holder = getScene() == null || content == null || content.getParent() == this ? null
                : content.getParent();
        if (holder != contentHolder) {
            if (contentHolder != null) {
                contentHolder.needsLayoutProperty().removeListener(contentToLayOut);
            }
            contentHolder = holder;
            if (holder != null) {
                holder.needsLayoutProperty().addListener(contentToLayOut);
            }
        }
    }

    private void unwatchContent() {
        if (contentHolder != null) {
            contentHolder.needsLayoutProperty().removeListener(contentToLayOut);
            contentHolder = null;
        }
    }

    /**
     * The content was laid out again: if it needs another room at its least, the pane says so.
     * Asked as it is laid out: content whose least width depends on its height is asked for
     * the height it has, and the other way round - asked for no size in particular, it may
     * answer the same while what it needs where it is has changed.
     */
    private void contentMayNeedOtherRoom() {
        Node content = selectedContent();
        if (content == null) {
            return;
        }
        Orientation bias = content.getContentBias();
        double width = content.minWidth(bias == Orientation.VERTICAL ? content.getLayoutBounds().getHeight() : -1);
        double height = content.minHeight(bias == Orientation.HORIZONTAL ? content.getLayoutBounds().getWidth() : -1);
        if (width != contentMinWidth || height != contentMinHeight) {
            contentMinWidth = width;
            contentMinHeight = height;
            contentChanged();
        }
    }

    /**
     * How much of the pane the header of the tabs takes, across the side it is on; none before
     * it is there.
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
