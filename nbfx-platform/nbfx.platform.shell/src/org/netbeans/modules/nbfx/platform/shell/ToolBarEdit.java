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

import java.util.ArrayList;
import java.util.List;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ToolBar;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;

/**
 * The tool bars of the main window while the user customizes them. What is on them is dragged to
 * another place, to another bar, or off them, and commands are dragged onto them from the dialog;
 * the buttons do nothing else meanwhile. All of it is seen at once, and is kept, or taken back,
 * as the dialog is {@link #close closed}.
 *
 * <p>Dropped anywhere else in the window, or on the dialog, a button is off its bar. Dropped out
 * of them, or let go of with Escape, it stays where it was.
 *
 * @since 1.0
 */
final class ToolBarEdit {

    private static final DataFormat ITEM = new DataFormat("application/x-nbfx-toolbar-item");

    /** A place among the items of a bar. */
    record Place(String bar, int index) {
    }

    private final ToolBarContainer container;
    private final ToolBarItems model;
    private final String arrangement;
    private final List<String> order;
    private final String hidden;
    /** Where a drop puts what is dragged. */
    private final Region line = new Region();
    private final Scene scene;
    private final EventHandler<MouseEvent> pressed = this::onPressed;
    private final EventHandler<MouseEvent> detected = this::onDragDetected;
    private final EventHandler<DragEvent> over = event -> onDrag(event, true);
    private final EventHandler<DragEvent> exited = event -> {
        // Out of the window, and not from one thing in it to the next.
        if (event.getTarget() == event.getSource()) {
            line.setVisible(false);
        }
    };
    private final EventHandler<DragEvent> done = event -> endDrag();

    /** Whether the bars are held: until then nothing of them is changed, and nothing is to be put back. */
    private boolean held;

    private String item;
    /** Where what is dragged is from, or {@code null} for a command of the dialog. */
    private Place from;
    /** Where it goes, or {@code null}. */
    private Place to;

    ToolBarEdit(ToolBarContainer container) {
        this(container, () -> { });
    }

    /**
     * As the other, with {@code started} run when all is set up; for tests. If that or anything
     * of the setting up fails, the bars are as they were: not held, and not as customized.
     */
    ToolBarEdit(ToolBarContainer container, Runnable started) {
        this.container = container;
        this.model = container.items();
        this.arrangement = container.getArrangement();
        this.order = container.defaultOrder();
        this.hidden = container.getHiddenToolBarIds();
        this.scene = container.getScene();
        try {
            start();
            started.run();
        } catch (RuntimeException | Error failure) {
            // What fails while it is taken back is told with it, and not in its place.
            try {
                close(false);
            } catch (RuntimeException | Error second) {
                failure.addSuppressed(second);
            }
            throw failure;
        }
    }

    private void start() {
        model.hold();
        held = true;
        container.setCustomizing(true);
        line.getStyleClass().add("toolbar-insertion");
        line.setManaged(false);
        line.setMouseTransparent(true);
        line.setVisible(false);
        container.getChildren().add(line);
        container.addEventFilter(MouseEvent.MOUSE_PRESSED, pressed);
        container.addEventFilter(MouseEvent.DRAG_DETECTED, detected);
        container.addEventHandler(DragEvent.DRAG_DONE, done);
        if (scene != null) {
            // Of the whole window: the bars take what is dropped on them, the rest has it off them.
            scene.addEventFilter(DragEvent.DRAG_OVER, over);
            scene.addEventFilter(DragEvent.DRAG_DROPPED, over);
            scene.addEventFilter(DragEvent.DRAG_EXITED_TARGET, exited);
        }
    }

    ToolBarItems model() {
        return model;
    }

    ToolBarContainer container() {
        return container;
    }

    /** Keeps the bars as they are now, or has them as they were. */
    void close(boolean keep) {
        endDrag();
        // A bar that is being moved is put down: the bars are not arranged while one is.
        container.endDrag();
        container.getChildren().remove(line);
        container.removeEventFilter(MouseEvent.MOUSE_PRESSED, pressed);
        container.removeEventFilter(MouseEvent.DRAG_DETECTED, detected);
        container.removeEventHandler(DragEvent.DRAG_DONE, done);
        if (scene != null) {
            scene.removeEventFilter(DragEvent.DRAG_OVER, over);
            scene.removeEventFilter(DragEvent.DRAG_DROPPED, over);
            scene.removeEventFilter(DragEvent.DRAG_EXITED_TARGET, exited);
        }
        if (!held) {
            return;
        }
        held = false;
        try {
            if (!keep) {
                model.release(false);
                // A bar that was done away with is back as the last: put where it was to reset to.
                container.setDefaultOrder(order);
                container.applyArrangement(arrangement);
                container.applyHiddenToolBarIds(hidden);
            }
        } finally {
            // Also when one that is told of it fails: the buttons are not left doing nothing.
            container.setCustomizing(false);
        }
        if (keep) {
            // After who keeps the arrangement knows it: the two are kept together.
            model.release(true);
        }
    }

    // --- events ----------------------------------------------------------------

    private void onPressed(MouseEvent event) {
        if (event.getButton() == MouseButton.PRIMARY && itemAt(event.getX(), event.getY()) != null) {
            event.consume();
        }
    }

    /** Of the bars and not of a button: one that is disabled has no events, and is dragged too. */
    private void onDragDetected(MouseEvent event) {
        Place place = dragged(event);
        if (place != null) {
            Node node = shownItems(bar(place.bar())).get(place.index());
            start(container, node, model.items(place.bar()).get(place.index()), place);
            event.consume();
        }
    }

    /**
     * What {@code event}, which tells of a drag, is a drag of; {@code null} when of nothing. By
     * whether the primary button is down: which button the event is of is not told on every
     * platform, as a drag is told from a move of the mouse.
     */
    Place dragged(MouseEvent event) {
        return event.isPrimaryButtonDown() || event.getButton() == MouseButton.PRIMARY
                ? itemAt(event.getX(), event.getY()) : null;
    }

    /** Starts dragging a command of the dialog, from {@code source}. */
    void startDrag(Node source, Node view, String command) {
        source.setOnDragDone(done);
        start(source, view, command, null);
    }

    private void start(Node source, Node view, String dragged, Place place) {
        Dragboard board = source.startDragAndDrop(TransferMode.MOVE);
        if (view != null) {
            board.setDragView(view.snapshot(null, null));
        }
        ClipboardContent content = new ClipboardContent();
        content.put(ITEM, dragged);
        board.setContent(content);
        drag(dragged, place);
    }

    /** Has {@code node}, of the dialog, take what is dragged off the bars. */
    void takeOff(Node node) {
        node.addEventFilter(DragEvent.DRAG_OVER, event -> onDrag(event, false));
        node.addEventFilter(DragEvent.DRAG_DROPPED, event -> onDrag(event, false));
    }

    private void onDrag(DragEvent event, boolean window) {
        if (item == null || !event.getDragboard().hasContent(ITEM)) {
            return;
        }
        Point2D at = window ? container.sceneToLocal(event.getSceneX(), event.getSceneY()) : null;
        boolean taken = at == null ? overNothing() : over(at.getX(), at.getY());
        if (taken) {
            event.acceptTransferModes(TransferMode.MOVE);
        }
        if (event.getEventType() == DragEvent.DRAG_DROPPED) {
            event.setDropCompleted(taken && drop());
        }
        event.consume();
    }

    // --- what they do: for tests too, which have no drag of the system -----------

    void drag(String dragged, Place place) {
        item = dragged;
        from = place;
        to = null;
    }

    /** Shows where a drop at the given point of the bars goes; tells whether it can be dropped there. */
    boolean over(double x, double y) {
        if (!container.contains(x, y)) {
            return overNothing();
        }
        ToolBar bar = container.barAt(x, y);
        if (bar == null) {
            // Beside the bars is not on one, as the rest of the window: above them, below them and
            // before the first. After the end of a row, and between two bars of it, is the end of
            // the bar before ({@code barAt}): where a button is put to be its last.
            return overNothing();
        }
        if (!model.canHave(bar.getId(), item)) {
            // Not off its bar either: it was meant for this one, which cannot have it.
            to = null;
            line.setVisible(false);
            return false;
        }
        double in = x - bar.getLayoutX();
        int index = 0;
        double at = -1;
        for (Node node : shownItems(bar)) {
            Bounds bounds = bounds(bar, node);
            if (in < bounds.getCenterX()) {
                at = bounds.getMinX();
                break;
            }
            at = bounds.getMaxX();
            index++;
        }
        to = new Place(bar.getId(), index);
        double width = line.prefWidth(-1);
        line.resizeRelocate(bar.getLayoutX() + (at < 0 ? bar.getWidth() : at) - width / 2, bar.getLayoutY(), width,
                bar.getHeight());
        line.toFront();
        line.setVisible(true);
        return true;
    }

    /** On no bar: what is from one can be dropped there, and is off it. */
    boolean overNothing() {
        to = null;
        line.setVisible(false);
        return from != null;
    }

    /** Puts what is dragged where it was last {@link #over}. A command is once on each bar, and can be on several. */
    boolean drop() {
        if (item == null || to == null && from == null) {
            return false;
        }
        String dragged = item;
        Place source = from;
        Place target = to;
        endDrag();
        if (target != null) {
            List<String> items = new ArrayList<>(model.items(target.bar()));
            int before = source != null && source.bar().equals(target.bar()) ? source.index()
                    : ToolBarItems.isSeparator(dragged) ? -1 : items.indexOf(dragged);
            int index = target.index();
            if (before >= 0) {
                items.remove(before);
                index -= before < index ? 1 : 0;
            }
            items.add(index, dragged);
            set(target.bar(), items);
        }
        if (source != null && (target == null || !source.bar().equals(target.bar()))) {
            List<String> items = new ArrayList<>(model.items(source.bar()));
            items.remove(source.index());
            set(source.bar(), items);
        }
        return true;
    }

    private void set(String bar, List<String> items) {
        if (!ToolBarItems.parted(items).equals(model.items(bar))) {
            model.set(bar, items);
        }
    }

    void endDrag() {
        item = null;
        from = null;
        to = null;
        line.setVisible(false);
    }

    // --- where things are --------------------------------------------------------

    /** What is at the given point of the bars, if it can be moved. */
    Place itemAt(double x, double y) {
        ToolBar bar = container.barAt(x, y);
        if (bar == null || !model.has(bar.getId())) {
            return null;
        }
        List<Node> items = shownItems(bar);
        for (int i = 0; i < items.size(); i++) {
            if (bounds(bar, items.get(i)).contains(x - bar.getLayoutX(), y - bar.getLayoutY())) {
                return new Place(bar.getId(), i);
            }
        }
        return null;
    }

    private ToolBar bar(String id) {
        return container.getToolBars().stream().filter(bar -> id.equals(bar.getId())).findFirst().orElseThrow();
    }

    /**
     * Those of the items of {@code bar} that are in sight, which are its first: the others are in
     * the menu at its end. Without its handle, and without what is there for a bar with none.
     */
    private static List<Node> shownItems(ToolBar bar) {
        return bar.getItems().stream().filter(node -> !(node instanceof Label)
                && !node.getStyleClass().contains("toolbar-empty")
                && node.getScene() != null && node.getScene() == bar.getScene()).toList();
    }

    private static Bounds bounds(ToolBar bar, Node node) {
        return bar.sceneToLocal(node.localToScene(node.getLayoutBounds()));
    }
}
