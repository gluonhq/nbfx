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

import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/**
 * The tool bar of a view, whose buttons all stay in it however narrow the view is docked.
 * <p>
 * A {@link ToolBar} has no least size of its own: in a view made narrower than its bar, the
 * items go one after the other to the menu at the end of it, the buttons among them. This one
 * says how much room its buttons and separators need, along the way it runs, and the docking
 * area does not make the view smaller than that. What still gives way is what only tells
 * something - a {@link Label}, as the name of a branch - and the regions that only take up room:
 * those go to the menu, which has its room in the bar too. Any other control counts by the least
 * it can be laid out in.
 * <p>
 * The bar of a view that would rather give up its buttons than its room - one along the side of a
 * view that may be a few lines high - sets its least size to zero, as with any tool bar. FX
 * thread.
 *
 * @since 1.10
 */
public class ViewToolBar extends ToolBar {

    /** A bar of {@code items}, running from left to right until told otherwise. */
    public ViewToolBar(Node... items) {
        super(items);
    }

    @Override
    protected double computeMinWidth(double height) {
        if (getOrientation() != Orientation.HORIZONTAL) {
            return super.computeMinWidth(height);
        }
        return snappedLeftInset() + needed(true) + snappedRightInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        if (getOrientation() != Orientation.VERTICAL) {
            return super.computeMinHeight(width);
        }
        return snappedTopInset() + needed(false) + snappedBottomInset();
    }

    /** The room the items that stay need along the bar, with that of the menu the others go to, if any do. */
    private double needed(boolean across) {
        // The box the skin lays the items out in, with the room it leaves between them.
        Node box = lookup(".container");
        double spacing = box instanceof HBox row ? row.getSpacing() : box instanceof VBox column ? column.getSpacing() : 0;
        double room = 0;
        boolean givesWay = false;
        for (Node item : getItems()) {
            if (!item.isManaged()) {
                continue;
            }
            double least;
            if (item instanceof ButtonBase || item instanceof Separator) {
                // As they are drawn: a button is not made smaller than what it shows.
                least = across ? item.prefWidth(-1) : item.prefHeight(-1);
            } else if (item instanceof Control && !(item instanceof Label)) {
                least = across ? item.minWidth(-1) : item.minHeight(-1);
            } else {
                // Goes to the menu when there is no room for it.
                givesWay = true;
                continue;
            }
            room += (across ? snapSizeX(least) : snapSizeY(least)) + spacing;
        }
        // The menu is there for what gives way only: a bar of buttons alone never shows it.
        Node overflow = givesWay ? lookup(".tool-bar-overflow-button") : null;
        if (overflow != null) {
            double menu = across ? overflow.prefWidth(-1) : overflow.prefHeight(-1);
            room += (across ? snapSizeX(menu) : snapSizeY(menu)) + spacing;
        }
        return room;
    }
}
