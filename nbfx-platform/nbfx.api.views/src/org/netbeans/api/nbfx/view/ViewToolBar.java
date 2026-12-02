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

import java.util.ArrayList;
import java.util.List;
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
 * says how much room it needs, along the way it runs, for its items up to the last control that
 * is to stay - a button, or any control that is neither a {@link Label} nor a {@link Separator}
 * - and the docking area does not make the view smaller than that. A separator stays when a
 * control that is to stay follows it, and gives way when none does: it parts what is in the bar,
 * and keeps nothing there by itself.
 * <p>
 * <strong>What gives way is what comes after the last such control</strong>: a label that only
 * tells something, as the name of a branch, or a region that only takes up room. Those go to the
 * menu, which has its room in the bar too. A tool bar sends to its menu every item from the first
 * that does not fit on, in the order they are in: so what comes <em>before</em> a button stays
 * with it, a label too, and is counted. Put what may give way at the end.
 * <p>
 * Every item that stays is counted by the size it asks for, which is the size the bar gives it:
 * a bar does not make an item smaller to fit it. A text field that asks for much room keeps the
 * view that wide; give it the size it is to have.
 * <p>
 * An item that is not laid out ({@link Node#isManaged() managed}) is not counted. One that is
 * only made invisible is: a tool bar keeps its room, and sends it to the menu, as if it were
 * shown. Take an item away by making it unmanaged as well, or by removing it. The bar of a view that would rather
 * give up its buttons than its room - one along the side of a view that may be a few lines high
 * - sets its least size to zero, as with any tool bar. FX thread.
 * <p>
 * The room between the items, and that of the menu, are asked of the skin a {@code ToolBar} has
 * by default, by the style classes of its parts ({@code container},
 * {@code tool-bar-overflow-button}): with another skin they are taken for none, and the bar asks
 * for a little less than it needs.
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
        boolean along = getOrientation() == Orientation.HORIZONTAL;
        double needed = along ? along(true) : across(true);
        return needed < 0 ? super.computeMinWidth(height) : snappedLeftInset() + needed + snappedRightInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        boolean along = getOrientation() == Orientation.VERTICAL;
        double needed = along ? along(false) : across(false);
        return needed < 0 ? super.computeMinHeight(width) : snappedTopInset() + needed + snappedBottomInset();
    }

    /**
     * The items the bar lays out, in their order: those that are managed, shown or not. That is
     * what its skin goes by when it decides what fits and what goes to the menu, so it is what
     * is counted here: counting less would leave a button without the room the skin takes from it.
     */
    private List<Node> shown() {
        List<Node> shown = new ArrayList<>();
        for (Node item : getItems()) {
            if (item.isManaged()) {
                shown.add(item);
            }
        }
        return shown;
    }

    /** How many of {@code shown}, from the first, stay: up to the last control that is to. */
    private static int staying(List<Node> shown) {
        for (int i = shown.size() - 1; i >= 0; i--) {
            Node item = shown.get(i);
            if (item instanceof ButtonBase
                    || item instanceof Control && !(item instanceof Label) && !(item instanceof Separator)) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * The room the items that stay need along the bar, with that of the menu the others go to,
     * if any do; less than zero for a bar with nothing that is to stay, which is as any tool bar.
     *
     * @param width whether the bar runs from left to right, and the room is a width
     */
    private double along(boolean width) {
        List<Node> shown = shown();
        int staying = staying(shown);
        if (staying == 0) {
            return -1;
        }
        // The box the skin lays the items out in, with the room it leaves between them.
        Node box = lookup(".container");
        double spacing = box instanceof HBox row ? row.getSpacing() : box instanceof VBox column ? column.getSpacing() : 0;
        double room = 0;
        for (int i = 0; i < staying; i++) {
            // As the bar sizes it: an item is not made smaller than it asks to be.
            double size = width ? shown.get(i).prefWidth(-1) : shown.get(i).prefHeight(-1);
            room += (width ? snapSizeX(size) : snapSizeY(size)) + (i > 0 ? spacing : 0);
        }
        // The menu is there for what gives way only: a bar that is all to stay never shows it.
        Node overflow = staying < shown.size() ? lookup(".tool-bar-overflow-button") : null;
        if (overflow != null) {
            double menu = width ? overflow.prefWidth(-1) : overflow.prefHeight(-1);
            room += (width ? snapSizeX(menu) : snapSizeY(menu)) + spacing;
        }
        return room;
    }

    /**
     * The room the items that stay need across the bar: that of the one that asks for most. What
     * gives way is not counted here either: a label down a bar on the side does not keep the view
     * as wide as its text.
     *
     * @param width whether the room is a width: of a bar that runs from top to bottom
     */
    private double across(boolean width) {
        List<Node> shown = shown();
        int staying = staying(shown);
        if (staying == 0) {
            return -1;
        }
        double room = 0;
        for (int i = 0; i < staying; i++) {
            double size = width ? shown.get(i).prefWidth(-1) : shown.get(i).prefHeight(-1);
            room = Math.max(room, width ? snapSizeX(size) : snapSizeY(size));
        }
        // The menu what gives way goes to is in the bar too, at its end: no narrower than it.
        Node overflow = staying < shown.size() ? lookup(".tool-bar-overflow-button") : null;
        if (overflow != null) {
            double menu = width ? overflow.prefWidth(-1) : overflow.prefHeight(-1);
            room = Math.max(room, width ? snapSizeX(menu) : snapSizeY(menu));
        }
        return room;
    }
}
