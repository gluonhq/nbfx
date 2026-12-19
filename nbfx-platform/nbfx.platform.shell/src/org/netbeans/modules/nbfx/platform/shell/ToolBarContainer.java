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

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.ContextMenu;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;
import javafx.scene.control.MenuItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javafx.collections.ListChangeListener;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.ToolBar;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import org.netbeans.api.nbfx.shell.ShellContext;

/**
 * Hosts the application tool bars in an explicit list of rows and lets the user reorder them by
 * dragging their leading drag handle. Tool bars are always packed to the left within a row and the
 * rows are packed to the top. A row with no room for all its bars goes on in a line below.
 * <p>A drag gesture can reorder tool bars inside a row, move one to another row, and create a brand-new row
 * (including above the first row and below the last).</p>
 * <p>While the gesture is in progress, the dragged tool bar is shown at its prospective drop slot as a
 * placeholder with a thin red dashed border, while its snapshot follows the cursor, and the other tool bars
 * move aside to preview the result.</p>
 * <p>The model is only changed when the drop actually completes, so a canceled drop leaves
 * everything untouched.</p>
 */
public final class ToolBarContainer extends Pane {

    private static final DataFormat TOOLBAR = new DataFormat("application/x-nbfx-toolbar");

    private static final String DRAG_HANDLE_STYLE_CLASS = "toolbar-drag-handle";
    private static final String PLACEHOLDER_STYLE_CLASS = "toolbar-drag-placeholder";
    private static final String OUTLINE_STYLE_CLASS = "toolbar-drop-outline";

    private static final double HGAP = 0;
    private static final double VGAP = 2;
    private static final double NEW_ROW_EDGE = 8;

    private final List<ToolBar> toolBars = new ArrayList<>();
    /** The toolbars in their original order, used to restore the default arrangement on reset. */
    private final List<ToolBar> defaultOrder = new ArrayList<>();
    private List<List<ToolBar>> rows = new ArrayList<>();
    private List<List<ToolBar>> dragOthers;
    private final Region dropOutline = new Region();
    private Runnable onArrangementChanged;
    private Runnable onVisibilityChanged;
    private ToolBarItems items;
    private ShellContext context;
    private final BooleanProperty smallIcons = new SimpleBooleanProperty(this, "smallIcons");
    /** The bars of the main window, when these follow them: its menu is of those. */
    private ToolBarContainer main;
    private ContextMenu menu;
    private final List<Runnable> barsListeners = new ArrayList<>();
    private final ReadOnlyBooleanWrapper customizing = new ReadOnlyBooleanWrapper(this, "customizing");
    /** The dialog the bars are customized with, while it is open. */
    private Dialog<?> customizer;

    private boolean dragging;
    /** Opens the dialog of {@link #customize()}; another in tests. */
    java.util.function.Function<ToolBarEdit, Dialog<?>> opener =
            edit -> ToolBarCustomizer.show(context, edit, () -> customizer = null);
    private ToolBar dragged;
    private Target dragTarget;
    private double dragPinnedHeight;

    public ToolBarContainer(ToolBar... toolBars) {
        getStyleClass().add("toolbar-container");
        // Make the whole bounding box a drop target, including any empty area kept while dragging.
        setPickOnBounds(true);
        List<ToolBar> firstRow = new ArrayList<>();
        for (ToolBar toolBar : toolBars) {
            getChildren().add(toolBar);
            firstRow.add(toolBar);
            this.toolBars.add(toolBar);
            installDragSource(toolBar);
            installVisibilityTracking(toolBar);
        }
        rows.add(firstRow);
        defaultOrder.addAll(this.toolBars);

        dropOutline.getStyleClass().add(OUTLINE_STYLE_CLASS);
        dropOutline.setManaged(false);
        dropOutline.setMouseTransparent(true);
        dropOutline.setVisible(false);
        getChildren().add(dropOutline);

        setOnContextMenuRequested(event -> {
            if (menu != null) {
                menu.hide();
            }
            menu = createMenu();
            // Of the window, and not of this node: a click on the bars would not hide it then.
            menu.show(getScene().getWindow(), event.getScreenX(), event.getScreenY());
            event.consume();
        });
        addEventFilter(DragEvent.DRAG_OVER, this::onDragOver);
        addEventFilter(DragEvent.DRAG_DROPPED, this::onDragDropped);
        addEventHandler(DragEvent.DRAG_EXITED, this::onDragExited);
    }

    // --- what is on the bars -------------------------------------------------

    /** Says what the bars are filled from, and where their commands are from. */
    void setItems(ShellContext context, ToolBarItems items) {
        this.context = context;
        this.items = items;
    }

    /** What the bars are filled from, or {@code null} when they have what they were made with. */
    ToolBarItems items() {
        return items;
    }

    /** Has the menu of these bars be that of {@code main}, which they follow. */
    void setMain(ToolBarContainer main) {
        this.main = main;
    }

    /** The menu of the bars, where the mouse asks for it. */
    ContextMenu createMenu() {
        ContextMenu bars = new ContextMenu(ToolBarMenu.items(main == null ? this : main).toArray(MenuItem[]::new));
        // The click that hides it is not one on the button under it too.
        bars.setConsumeAutoHidingEvents(true);
        bars.setOnHidden(event -> ToolBarMenu.release(bars.getItems()));
        return bars;
    }

    /** Whether the icons of the bars are of the size of a menu. */
    BooleanProperty smallIconsProperty() {
        return smallIcons;
    }

    /** Whether the user can choose what is on any of the bars. */
    boolean isCustomizable() {
        return items != null && !items.bars().isEmpty();
    }

    /** Has the user choose what is on the bars: with one dialog, which stays open beside them. */
    void customize() {
        if (customizer != null) {
            Scene shown = customizer.getDialogPane().getScene();
            if (shown != null && shown.getWindow() != null) {
                shown.getWindow().requestFocus();
            }
            return;
        }
        ToolBarEdit edit = new ToolBarEdit(this);
        try {
            customizer = opener.apply(edit);
        } catch (RuntimeException | Error failure) {
            // Not left as being customized, with buttons that do nothing.
            edit.close(false);
            throw failure;
        }
    }

    /** The ids of the bars in the order {@link #resetArrangement} has them. */
    List<String> defaultOrder() {
        return defaultOrder.stream().map(ToolBar::getId).toList();
    }

    /** Has {@link #resetArrangement} have the bars in the order of {@code ids}, and any other after them. */
    void setDefaultOrder(List<String> ids) {
        defaultOrder.sort(java.util.Comparator.comparingInt(bar -> {
            int at = ids.indexOf(bar.getId());
            return at < 0 ? Integer.MAX_VALUE : at;
        }));
    }

    /** Whether the user is choosing what is on the bars: their buttons are then moved, and not pressed. */
    ReadOnlyBooleanProperty customizingProperty() {
        return customizing.getReadOnlyProperty();
    }

    /** While they are customized nobody is told how the bars are arranged: it may be taken back. */
    void setCustomizing(boolean on) {
        customizing.set(on);
        // Seen on the bars: their buttons are moved, and the cursor says so.
        getStyleClass().remove("toolbar-customizing");
        if (on) {
            getStyleClass().add("toolbar-customizing");
        }
        if (!on) {
            arrangementChanged();
            visibilityChanged();
        }
    }

    private void arrangementChanged() {
        if (onArrangementChanged != null && !customizing.get()) {
            onArrangementChanged.run();
        }
    }

    private void visibilityChanged() {
        if (onVisibilityChanged != null && !customizing.get()) {
            onVisibilityChanged.run();
        }
    }

    // --- bars that come and go -----------------------------------------------

    /** Adds a bar, after the last one. */
    void add(ToolBar bar) {
        getChildren().add(getChildren().indexOf(dropOutline), bar);
        toolBars.add(bar);
        defaultOrder.add(bar);
        rows.getLast().add(bar);
        installDragSource(bar);
        installVisibilityTracking(bar);
        arrangementChanged();
    }

    void remove(ToolBar bar) {
        getChildren().remove(bar);
        toolBars.remove(bar);
        defaultOrder.remove(bar);
        rows.forEach(row -> row.remove(bar));
        if (rows.size() > 1) {
            rows.removeIf(List::isEmpty);
        }
        if (rows.isEmpty()) {
            rows.add(new ArrayList<>());
        }
        requestLayout();
        arrangementChanged();
    }

    /** Has {@code listener} told when there are other bars, or with other names. */
    void addBarsListener(Runnable listener) {
        barsListeners.add(listener);
    }

    void removeBarsListener(Runnable listener) {
        barsListeners.remove(listener);
    }

    void barsChanged() {
        List.copyOf(barsListeners).forEach(Runnable::run);
    }

    /**
     * The bar at the given container-local point, or the last of the line it is in for one after
     * the end of that; {@code null} with none.
     */
    ToolBar barAt(double x, double y) {
        ToolBar last = null;
        for (ToolBar bar : toolBars) {
            if (isShown(bar) && y >= bar.getLayoutY() && y < bar.getLayoutY() + bar.getHeight()) {
                if (x >= bar.getLayoutX() && x < bar.getLayoutX() + bar.getWidth()) {
                    return bar;
                }
                if (x >= bar.getLayoutX() && (last == null || bar.getLayoutX() > last.getLayoutX())) {
                    last = bar;
                }
            }
        }
        return last;
    }

    // --- arrangement persistence ---------------------------------------------

    /** Runs the given action whenever the user completes a drag that changes the arrangement. */
    public void setOnArrangementChanged(Runnable action) {
        this.onArrangementChanged = action;
    }

    /** Runs the given action whenever a toolbar is shown or hidden. */
    public void setOnVisibilityChanged(Runnable action) {
        this.onVisibilityChanged = action;
    }

    // --- toolbar visibility --------------------------------------------------

    /** Returns the toolbars in their original order (whatever their current arrangement or visibility). */
    public List<ToolBar> getToolBars() {
        return List.copyOf(toolBars);
    }

    /**
     * Restores the default arrangement: all toolbars visible, in their original order, on a single
     * row. Notifies both the arrangement and visibility listeners so the new state is persisted.
     */
    public void resetArrangement() {
        List<List<ToolBar>> model = new ArrayList<>();
        model.add(new ArrayList<>(defaultOrder));
        rows = model;
        for (ToolBar bar : toolBars) {
            bar.setVisible(true);
        }
        requestLayout();
        arrangementChanged();
    }

    /** Comma-separated ids of the currently hidden toolbars, in original order (empty if none are hidden). */
    public String getHiddenToolBarIds() {
        StringBuilder sb = new StringBuilder();
        for (ToolBar bar : toolBars) {
            if (!bar.isVisible()) {
                String id = bar.getId();
                if (id == null || id.isBlank()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(id);
            }
        }
        return sb.toString();
    }

    /**
     * Applies a hidden-toolbar set previously produced by {@link #getHiddenToolBarIds()}: toolbars
     * whose id is listed are hidden, all others are shown. A {@code null} or blank value shows all.
     */
    public void applyHiddenToolBarIds(String hidden) {
        Set<String> hiddenIds = new HashSet<>();
        if (hidden != null && !hidden.isBlank()) {
            for (String token : hidden.split(",")) {
                String id = token.trim();
                if (!id.isBlank()) {
                    hiddenIds.add(id);
                }
            }
        }
        for (ToolBar bar : toolBars) {
            bar.setVisible(!hiddenIds.contains(bar.getId()));
        }
    }

    private void installVisibilityTracking(ToolBar toolBar) {
        toolBar.setManaged(isShown(toolBar));
        toolBar.getItems().addListener((ListChangeListener<Node>) change -> {
            toolBar.setManaged(isShown(toolBar));
            requestLayout();
        });
        toolBar.visibleProperty().addListener((obs, was, now) -> {
            toolBar.setManaged(isShown(toolBar));
            requestLayout();
            visibilityChanged();
        });
    }

    /**
     * Serializes the current arrangement as rows of tool-bar ids, tool bars within a row separated
     * by {@code ,} and rows separated by {@code ;}, e.g. {@code "file,clipboard;edit"}. Returns an
     * empty string if any tool bar lacks a usable id (arrangement can't be persisted reliably).
     */
    public String getArrangement() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < rows.size(); r++) {
            if (r > 0) {
                sb.append(';');
            }
            List<ToolBar> row = rows.get(r);
            for (int j = 0; j < row.size(); j++) {
                String id = row.get(j).getId();
                if (id == null || id.isBlank()) {
                    return "";
                }
                if (j > 0) {
                    sb.append(',');
                }
                sb.append(id);
            }
        }
        return sb.toString();
    }

    /**
     * Restores an arrangement previously produced by {@link #getArrangement()}. The value must
     * reference every tool bar exactly once (by id); otherwise it is rejected and the current
     * arrangement is kept. This tolerates changes to the number/order of tool bars: any stored
     * value that no longer matches the current set is simply ignored.
     *
     * @return {@code true} if the arrangement was valid and applied
     */
    public boolean applyArrangement(String arrangement) {
        if (dragging || arrangement == null || arrangement.isBlank()) {
            return false;
        }
        Map<String, ToolBar> byId = new HashMap<>();
        for (ToolBar bar : toolBars) {
            String id = bar.getId();
            if (id == null || id.isBlank() || byId.put(id, bar) != null) {
                return false; // missing or duplicate ids: can't restore reliably
            }
        }
        List<List<ToolBar>> model = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String group : arrangement.split(";")) {
            if (group.isBlank()) {
                continue;
            }
            List<ToolBar> row = new ArrayList<>();
            for (String token : group.split(",")) {
                String id = token.trim();
                ToolBar bar = byId.get(id);
                if (bar == null || !seen.add(id)) {
                    return false;
                }
                row.add(bar);
            }
            if (!row.isEmpty()) {
                model.add(row);
            }
        }
        if (seen.size() != toolBars.size() || model.isEmpty()) {
            return false;
        }
        rows = model;
        requestLayout();
        return true;
    }

    // --- drag-and-drop -------------------------------------------------------

    private void installDragSource(ToolBar toolBar) {
        Node handle = findDragHandle(toolBar);
        if (handle == null) {
            return;
        }
        handle.setOnDragDetected(e -> {
            Dragboard db = handle.startDragAndDrop(TransferMode.MOVE);
            db.setDragView(toolBar.snapshot(null, null));
            db.setDragViewOffsetX(e.getX());
            db.setDragViewOffsetY(e.getY());
            ClipboardContent content = new ClipboardContent();
            content.put(TOOLBAR, Boolean.TRUE);
            db.setContent(content);
            beginDrag(toolBar);
            e.consume();
        });
        handle.setOnDragDone(e -> {
            endDrag();
            e.consume();
        });
    }

    /** Starts dragging {@code toolBar}; package-private for tests, which have no drag of the system. */
    void beginDrag(ToolBar toolBar) {
        dragging = true;
        dragged = toolBar;
        dragTarget = null;
        dragPinnedHeight = rowsHeight(rows, getWidth());
        dragOthers = rowsWithoutDragged();
        dragged.getStyleClass().add(PLACEHOLDER_STYLE_CLASS);
        requestLayout();
    }

    void endDrag() {
        dragging = false;
        if (dragged != null) {
            dragged.getStyleClass().remove(PLACEHOLDER_STYLE_CLASS);
            dragged.setVisible(true);
        }
        dragged = null;
        dragOthers = null;
        dragTarget = null;
        dragPinnedHeight = 0;
        dropOutline.setVisible(false);
        requestLayout();
    }

    private void onDragOver(DragEvent e) {
        if (dragging && e.getDragboard().hasContent(TOOLBAR)) {
            e.acceptTransferModes(TransferMode.MOVE);
            dragTo(e.getX(), e.getY());
        }
        e.consume();
    }

    /** Previews a drop at the given container-local point. */
    void dragTo(double x, double y) {
        Target target = computeTarget(dragOthers, x, y);
        if (!target.equals(dragTarget)) {
            dragTarget = target;
            // Before the height is asked for, which is with the row it may have of its own.
            dragged.setVisible(true);
            requestLayout();
        }
    }

    private void onDragDropped(DragEvent e) {
        e.setDropCompleted(drop());
        e.consume();
    }

    /** Arranges the bars as they are previewed, if they are. */
    boolean drop() {
        if (!dragging || dragTarget == null) {
            return false;
        }
        rows = rowsWithDragged();
        arrangementChanged();
        return true;
    }

    private void onDragExited(DragEvent e) {
        if (dragging && dragTarget != null) {
            dragTarget = null;
            requestLayout();
        }
        e.consume();
    }

    private List<List<ToolBar>> rowsWithoutDragged() {
        List<List<ToolBar>> result = new ArrayList<>();
        for (List<ToolBar> row : rows) {
            List<ToolBar> copy = new ArrayList<>();
            for (ToolBar bar : row) {
                if (bar != dragged) {
                    copy.add(bar);
                }
            }
            if (!copy.isEmpty()) {
                result.add(copy);
            }
        }
        return result;
    }

    /** The rows with the dragged tool bar at {@link #dragTarget}: what is previewed, and what a drop makes. */
    private List<List<ToolBar>> rowsWithDragged() {
        List<List<ToolBar>> model = copyRows(dragOthers);
        if (dragTarget.newRow) {
            model.add(dragTarget.rowIndex, new ArrayList<>(List.of(dragged)));
        } else {
            model.get(dragTarget.rowIndex).add(dragTarget.pos, dragged);
        }
        return model;
    }

    /**
     * Computes where the dragged tool bar should be inserted among {@code others} for a drop at the
     * given container-local point.
     */
    private Target computeTarget(List<List<ToolBar>> others, double x, double y) {
        double rowTop = getInsets().getTop();
        List<Line> lines = lines(others, getWidth());
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            double rowBottom = rowTop + rowHeight(line.bars);
            // Between two lines of one row there is no place for another row: it would part them.
            boolean first = i == 0 || lines.get(i - 1).rowIndex != line.rowIndex;
            boolean last = i == lines.size() - 1 || lines.get(i + 1).rowIndex != line.rowIndex;
            if (first && y < rowTop + NEW_ROW_EDGE) {
                // Above this row, in the gap before it, or at its edge: start a new row here.
                return new Target(line.rowIndex, 0, true);
            }
            if (y <= rowBottom || !last && y < rowBottom + VGAP) {
                if (last && y > rowBottom - NEW_ROW_EDGE) {
                    return new Target(line.rowIndex + 1, 0, true);
                }
                return new Target(line.rowIndex, line.start + horizontalPos(line.bars, x, getInsets().getLeft()), false);
            }
            rowTop = rowBottom + VGAP;
        }
        // Below the last row: append as a new row.
        return new Target(others.size(), 0, true);
    }

    /** Insertion position within a line for horizontal coordinate {@code x} (by tool bar midpoints). */
    private int horizontalPos(List<ToolBar> line, double x, double left) {
        double cx = left;
        for (int j = 0; j < line.size(); j++) {
            ToolBar bar = line.get(j);
            if (isShown(bar)) {
                double w = barWidth(bar);
                if (x < cx + w / 2) {
                    return j;
                }
                cx += w + HGAP;
            }
        }
        return line.size();
    }

    private static Node findDragHandle(ToolBar toolBar) {
        for (Node item : toolBar.getItems()) {
            if (item.getStyleClass().contains(DRAG_HANDLE_STYLE_CLASS)) {
                return item;
            }
        }
        return null;
    }

    // --- layout --------------------------------------------------------------

    @Override
    protected void layoutChildren() {
        if (dragging) {
            layoutDragging();
        } else {
            layoutRows(rows);
        }
    }

    /**
     * Tells the rows as the lines they are shown in: one for each row, and more for a row that
     * does not fit in {@code width}. The bar that passes the end of its line is given what is
     * left of it, with what does not fit in the menu at its end; where that is no room even for
     * the menu, the row goes on in a line below, as a text does. No bar is out of sight, or out
     * of reach, for being where there is no room: with its handle it can be dragged elsewhere.
     * The rows themselves are as the user arranged them, and are shown so once there is room.
     *
     * <p>Hidden bars are in the line they would be in, and a row of nothing else has no line.
     */
    private List<Line> lines(List<List<ToolBar>> model, double width) {
        double room = width - getInsets().getLeft() - getInsets().getRight();
        List<Line> lines = new ArrayList<>();
        for (int r = 0; r < model.size(); r++) {
            List<ToolBar> row = model.get(r);
            int start = 0;
            boolean any = false;
            double x = 0;
            for (int j = 0; j < row.size(); j++) {
                ToolBar bar = row.get(j);
                if (!isShown(bar)) {
                    continue;
                }
                double w = barWidth(bar);
                // Not laid out yet, it has no width, and none to go by.
                if (any && width > 0 && x + w > room && room - x < bar.minWidth(-1)) {
                    lines.add(new Line(r, start, row.subList(start, j)));
                    start = j;
                    x = 0;
                }
                any = true;
                x += w + HGAP;
            }
            if (any) {
                lines.add(new Line(r, start, row.subList(start, row.size())));
            }
        }
        return lines;
    }

    /** Lays the bars out in their {@link #lines}, each as wide as it likes while its line has the room. */
    private void layoutRows(List<List<ToolBar>> model) {
        // Also one in a row with nothing to show, which is in no line.
        toolBars.stream().filter(bar -> !isShown(bar)).forEach(bar -> bar.resize(0, 0));
        double left = getInsets().getLeft();
        double right = getWidth() - getInsets().getRight();
        double y = getInsets().getTop();
        for (Line line : lines(model, getWidth())) {
            double rowHeight = rowHeight(line.bars);
            double x = left;
            for (ToolBar bar : line.bars) {
                if (isShown(bar)) {
                    // No narrower than its menu, also in a window that is.
                    double w = Math.min(barWidth(bar), Math.max(bar.minWidth(-1), right - x));
                    bar.resizeRelocate(x, y, w, rowHeight);
                    x += w + HGAP;
                } else {
                    bar.resize(0, 0);
                }
            }
            y += rowHeight + VGAP;
        }
    }

    /**
     * Lays the resting tool bars out with the dragged one at {@link #dragTarget} as a placeholder,
     * as a drop there would have them, so its neighbors move aside to preview the result. A
     * mouse-transparent overlay draws the red dashed outline around the slot.
     */
    private void layoutDragging() {
        // Outside the container: no preview - show only the resting tool bars.
        boolean preview = dragTarget != null;
        dragged.setVisible(preview);
        dropOutline.setVisible(preview);
        layoutRows(preview ? rowsWithDragged() : dragOthers);
        if (preview) {
            dropOutline.resizeRelocate(dragged.getLayoutX(), dragged.getLayoutY(), dragged.getWidth(),
                    dragged.getHeight());
            dropOutline.toFront();
        }
    }

    /** As high as its lines, and those are as many as its width makes them. */
    @Override
    public Orientation getContentBias() {
        return Orientation.HORIZONTAL;
    }

    @Override
    protected double computePrefWidth(double height) {
        double max = 0;
        for (List<ToolBar> row : rows) {
            double width = 0;
            for (ToolBar bar : row) {
                if (isShown(bar)) {
                    width += (width > 0 ? HGAP : 0) + barWidth(bar);
                }
            }
            max = Math.max(max, width);
        }
        return getInsets().getLeft() + max + getInsets().getRight();
    }

    @Override
    protected double computePrefHeight(double width) {
        double content;
        if (dragging) {
            content = Math.max(dragPinnedHeight, rowsHeight(dragTarget == null ? dragOthers : rowsWithDragged(), width));
        } else {
            content = rowsHeight(rows, width);
        }
        return getInsets().getTop() + content + getInsets().getBottom();
    }

    private double rowsHeight(List<List<ToolBar>> model, double width) {
        double height = 0;
        List<Line> lines = lines(model, width);
        for (int i = 0; i < lines.size(); i++) {
            height += rowHeight(lines.get(i).bars);
            if (i > 0) {
                height += VGAP;
            }
        }
        return height;
    }

    private static double rowHeight(List<ToolBar> row) {
        double height = 0;
        for (ToolBar bar : row) {
            height = Math.max(height, barHeight(bar));
        }
        return height;
    }

    /** Whether {@code bar} takes a place: the user wants to see it, and there is something on it. */
    private static boolean isShown(ToolBar bar) {
        return bar.isVisible() && !bar.getItems().isEmpty();
    }

    /** Effective width of a toolbar for layout: zero when hidden, so hidden bars take no space. */
    private static double barWidth(ToolBar bar) {
        return isShown(bar) ? bar.prefWidth(-1) : 0;
    }

    /** Effective height of a toolbar for layout: zero when hidden, so hidden bars take no space. */
    private static double barHeight(ToolBar bar) {
        return isShown(bar) ? bar.prefHeight(-1) : 0;
    }

    private static List<List<ToolBar>> copyRows(List<List<ToolBar>> source) {
        List<List<ToolBar>> copy = new ArrayList<>();
        for (List<ToolBar> row : source) {
            copy.add(new ArrayList<>(row));
        }
        return copy;
    }

    /**
     * A line of a row as it is shown.
     *
     * @param rowIndex the row it is of
     * @param start where in the row its first bar is
     * @param bars those in it, with the hidden ones among them
     */
    private record Line(int rowIndex, int start, List<ToolBar> bars) {
    }

    /** An insertion target: either a new row at {@code rowIndex}, or position {@code pos} in row {@code rowIndex}. */
    private record Target(int rowIndex, int pos, boolean newRow) {
    }
}
