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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.beans.binding.Bindings;
import javafx.application.Platform;
import javafx.beans.value.ObservableValue;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableRow;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.icons.ToolIcons;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The diff of what a {@link DiffProvider} has, as NetBeans' diff window: a bar with the ways to
 * compare, the buttons that go from one difference to the next and Refresh; under it, when the
 * provider lists its files, a table of them - one after the other or under their folders, with
 * the columns to choose from, as the Git window has them; and the two texts of the file selected, side by side
 * in a {@link DiffPane}. Choosing a way to compare, and Refresh, ask the provider again and keep
 * the file selected when it is still there.
 * <p>
 * The provider is asked, and the texts are read, off the FX thread.
 */
final class DiffBrowser extends BorderPane implements DiffContent {

    private static final Logger LOG = Logger.getLogger(DiffBrowser.class.getName());
    private static final RequestProcessor RP = new RequestProcessor("nbfx-diff-browser", 1);
    /** The most of the height the table of files takes at first. */
    private static final double TABLE_SHARE = 0.25;
    /** The height of the header of the table and of one of its rows, about: what it is sized by at first. */
    private static final double ROW_HEIGHT = 24;

    private final DiffProvider provider;
    private final List<ToggleButton> toggles = new ArrayList<>();
    private final TreeTableView<DiffTree.Row> table = new TreeTableView<>();
    private final TreeItem<DiffTree.Row> root = new TreeItem<>(new DiffTree.Folder("", ""));
    private final ToggleButton listToggle = toggle(ToolIcons.FILE_VIEW, "Diff.view.list");
    private final ToggleButton treeToggle = toggle(ToolIcons.LOGICAL_VIEW, "Diff.view.tree");
    private List<DiffEntry> entries = List.of();
    /** The folders the user collapsed, by path, so that a refresh keeps them collapsed. */
    private final Set<String> collapsed = new HashSet<>();
    private Runnable onLayoutChanged = () -> { };
    private boolean restoringColumns;
    private boolean layoutChangePending;
    private final StackPane holder = new StackPane();
    private final Label placeholder = new Label();
    private final Label summary = new Label();
    private final Button previous = button(ToolIcons.PREVIOUS_MATCH, "Diff.previous");
    private final Button next = button(ToolIcons.NEXT_MATCH, "Diff.next");
    private final Button refresh = button(ToolIcons.REFRESH, "Diff.refresh");
    private final Button revertAll = button(DiffIcons.revertAll(), "Diff.revertAll");
    /** The editor of the side edited in the diff shown; of none while neither is. */
    private final ReadOnlyObjectWrapper<EditorDocument> editor = new ReadOnlyObjectWrapper<>(this, "editor");
    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified", false);
    /**
     * The editors of the files edited here and left without saving, kept though not shown: their
     * edits would be lost with the last editor of the file. Released when saved, or with the tab.
     */
    private final List<EditorDocument> unsaved = new ArrayList<>();
    /** Set when the tab is closed; the provider is released then, or when what it still does is back. */
    private boolean closed;
    private boolean providerReleased;
    /** What listens to each of those, to be let go of with it. */
    private final Map<EditorDocument, Subscription> watched = new IdentityHashMap<>();
    private final ReadOnlyBooleanWrapper takesEdits = new ReadOnlyBooleanWrapper(this, "takesEdits", false);
    /** Whether the file shown has edits not saved, and takes edits: as its pane says. */
    private final ReadOnlyBooleanWrapper shownModified = new ReadOnlyBooleanWrapper(this, "shownModified", false);
    private final ReadOnlyBooleanWrapper shownTakesEdits = new ReadOnlyBooleanWrapper(this, "shownTakesEdits", false);
    /** The table over the diff, or {@code null} when the provider lists no files. */
    private SplitPane split;
    /** Whether the table was given the height of its rows: once, then it is the user's to size. */
    private boolean sized;
    private DiffMode mode;
    /** Set while a mode is selected because it was asked for with the diff, not chosen by the user. */
    private boolean settingMode;
    private DiffPane pane;
    /** The location of the file whose diff is shown, and of the one whose diff is about to be. */
    private String shownAt;
    private String comingAt;
    /** Where the diff of each file was left - the line its block starts at, the line at its top - by location, for when it is shown again. */
    private final Map<String, double[]> views = new HashMap<>();
    /** The editor each file was last edited in, by location: shown, or kept for its edits. */
    private final Map<String, EditorDocument> editorsAt = new HashMap<>();
    /** The locations of the files with edits that are not saved, as the table marks them. */
    private Set<String> unsavedAt = Set.of();
    /** Set while the diff shown is put in place of another; see {@link #show(DiffPane, String)}. */
    private boolean showing;
    /**
     * The location of the file the diff is at: the one it was asked to open at, then the one
     * shown or chosen last. Kept whatever is selected in the table - through an answer of the
     * provider that fails or has no files, which leaves none selected - for the next answer to
     * show it again, and to tell where the diff is at meanwhile.
     */
    private String at;
    /**
     * The location the diff was asked to open at, told as the file shown - whatever the provider
     * has answered, or not yet - until the user chooses a file or a way to compare: a diff opened
     * again with the session is known by what it was saved as, before its files are listed and
     * when the file it was at is no longer among them. {@code null} from then on, and when that
     * file is the one shown.
     */
    private String restoredAt;
    /** Set when a file was saved, here or in an editor of it: the files are listed again, once. */
    private boolean relist;
    /** Set while the files are saved: what became of them is told once, when all were tried. */
    private boolean saving;
    /** Whether the file shown had edits not saved when that was last told, and the editor they were in. */
    private boolean shownWas;
    private EditorDocument shownIn;
    private Runnable onTabChanged = () -> { };
    /** Whether the diff shown last was on its Textual tab. */
    private boolean textual;
    /** The editor the keyboard is in, or was in last, of the diff shown; of none while there is none. */
    private final ReadOnlyObjectWrapper<EditorDocument> activeEditor = new ReadOnlyObjectWrapper<>(this, "activeEditor");
    /** Set while the table is filled: the selection is acted on once, when it is. */
    private boolean filling;
    /** Counts what is asked of the provider: an answer to an earlier question is not shown, nor waited for. */
    private final AtomicLong listing = new AtomicLong();
    private final AtomicLong loading = new AtomicLong();
    /** What is said in place of the table and the diff when there is no file to list. */
    private final Label empty = new Label();
    /** What was asked off the FX thread and is not answered yet. */
    private int busy;
    /** Whether anything is: what is shown may not be what there is, and says so. */
    private final ReadOnlyBooleanWrapper waiting = new ReadOnlyBooleanWrapper(this, "waiting");
    /**
     * Where the keyboard waits for a diff, sent here while there was none to take it; {@code null}
     * when it does not. The next diff takes it, if it is still there.
     */
    private Node parked;

    DiffBrowser(DiffProvider provider, DiffMode initial) {
        this(provider, initial, null);
    }

    /**
     * @param location the location of the file whose diff is shown at first, when the provider
     *        has it; {@code null} for its first file
     */
    DiffBrowser(DiffProvider provider, DiffMode initial, String location) {
        this.provider = Objects.requireNonNull(provider);
        this.at = location;
        this.restoredAt = location;
        // A file left with edits and shown again is edited in the editor shown: the one kept for
        // it has nothing more to keep, and the file is saved - and named, if that fails - once.
        editor.subscribe(shown -> {
            if (shown != null) {
                List.copyOf(unsaved).stream().filter(kept -> kept != shown && kept.sharesContentWith(shown))
                        .forEach(this::release);
                if (shownAt != null) {
                    // Unless an editor of another text is kept for the edits made at this file:
                    // that one tells of them, until they are saved.
                    EditorDocument mapped = editorsAt.get(shownAt);
                    if (mapped == null || !unsaved.contains(mapped)) {
                        editorsAt.put(shownAt, shown);
                    }
                }
                updateModified();
            } else if (!showing && shownAt != null) {
                // The side edited gave way, in the diff shown, to one that is not: its editor is
                // held on to only if it was kept for its edits.
                editorsAt.computeIfPresent(shownAt, (file, edited) -> unsaved.contains(edited) ? edited : null);
                updateModified();
            }
        });
        List<DiffMode> modes = modesOf(provider);
        mode = initial != null && modes.contains(initial) ? initial : modes.isEmpty() ? null : modes.getFirst();
        getStyleClass().add("diff-browser");
        getStylesheets().add(Objects.requireNonNull(DiffBrowser.class.getResource("diff.css")).toExternalForm());

        HBox bar = new HBox();
        bar.getStyleClass().add("diff-bar");
        bar.setAlignment(Pos.CENTER_LEFT);
        ToggleGroup group = new ToggleGroup();
        for (DiffMode offered : modes) {
            ToggleButton toggle = new ToggleButton();
            toggle.setGraphic(offered.icon().get());
            toggle.setTooltip(new Tooltip(offered.title()));
            toggle.setAccessibleText(offered.title());
            toggle.getStyleClass().add("diff-tool-button");
            toggle.setUserData(offered);
            toggle.setToggleGroup(group);
            toggle.setSelected(offered.equals(mode));
            toggles.add(toggle);
        }
        group.selectedToggleProperty().subscribe((was, now) -> {
            if (now == null) {
                // A click on the selected toggle would leave none selected.
                group.selectToggle(was);
            } else if (!now.getUserData().equals(mode)) {
                mode = (DiffMode) now.getUserData();
                if (!settingMode && !closed) {
                    // Chosen by the user, not asked for with the diff: what the provider may keep.
                    restoredAt = null;
                    try {
                        provider.modeChosen(mode);
                    } catch (RuntimeException ex) {
                        LOG.log(Level.INFO, "The provider could not take the mode chosen", ex);
                    }
                }
                refresh();
            }
        });
        bar.getChildren().addAll(toggles);
        if (!toggles.isEmpty()) {
            bar.getChildren().add(new Separator(Orientation.VERTICAL));
        }
        boolean listed = listed(provider);
        if (listed) {
            ToggleGroup flavours = new ToggleGroup();
            listToggle.setToggleGroup(flavours);
            treeToggle.setToggleGroup(flavours);
            listToggle.setSelected(true);
            flavours.selectedToggleProperty().subscribe((was, now) -> {
                if (now == null) {
                    flavours.selectToggle(was);
                } else if (was != null) {
                    arrange(selected());
                    layoutChanged();
                }
            });
            bar.getChildren().addAll(listToggle, treeToggle, new Separator(Orientation.VERTICAL));
        }
        summary.getStyleClass().add("diff-summary");
        summary.setMaxWidth(Double.MAX_VALUE);
        summary.setAlignment(Pos.CENTER);
        HBox.setHgrow(summary, Priority.ALWAYS);
        bar.getChildren().addAll(previous, next, new Separator(Orientation.VERTICAL), revertAll, refresh, summary);
        revertAll.setOnAction(event -> {
            if (pane != null) {
                pane.revertAll();
            }
        });
        // Of the file shown, as it is edited, saved and locked; those left with edits tell of theirs.
        shownModified.subscribe(now -> updateModified());
        shownTakesEdits.subscribe(now -> updateModified());
        previous.setOnAction(event -> fire(true));
        next.setOnAction(event -> fire(false));
        refresh.setOnAction(event -> refresh());
        setTop(bar);
        // The keys of the next and the previous difference, wherever in the tab the keyboard is:
        // in the table of the files and on the buttons as in the two texts.
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (DiffPane.NEXT_KEY.match(event) || DiffPane.PREVIOUS_KEY.match(event)) {
                fire(DiffPane.PREVIOUS_KEY.match(event));
                event.consume();
            }
        });

        placeholder.getStyleClass().add("diff-placeholder");
        holder.getChildren().add(placeholder);
        empty.getStyleClass().add("diff-placeholder");
        if (listed) {
            buildTable();
            split = new SplitPane(table, holder);
            split.setOrientation(Orientation.VERTICAL);
            split.setDividerPositions(TABLE_SHARE);
            split.getStyleClass().add("diff-split");
            SplitPane.setResizableWithParent(table, false);
            split.getDividers().getFirst().positionProperty().subscribe(position -> layoutChanged());
            setCenter(split);
        } else {
            setCenter(holder);
        }
        show((DiffPane) null, "");
        refresh();
    }

    /** The files listed, as last told by the provider. */
    List<DiffEntry> entries() {
        return entries;
    }

    /** The file whose diff is shown, or {@code null}. */
    DiffEntry selected() {
        TreeItem<DiffTree.Row> item = table.getSelectionModel().getSelectedItem();
        return item != null && item.getValue() instanceof DiffTree.File file ? file.entry() : null;
    }

    /** Shows the diff of the file of that index among {@link #entries()}. */
    void select(int index) {
        select(root, entries.get(index));
    }

    /** What the rows of the table read in the File column, top to bottom. */
    List<String> rows() {
        List<String> names = new ArrayList<>();
        for (int row = 0; row < table.getExpandedItemCount(); row++) {
            names.add(table.getTreeItem(row).getValue().name());
        }
        return names;
    }

    /**
     * A column of the table as the user arranged it.
     *
     * @param id the column: {@code file}, {@code status} or {@code path}
     * @param width its width, restored as the preferred width the columns share the table from
     * @param visible whether it is shown
     */
    record ColumnState(String id, double width, boolean visible) {

        ColumnState {
            Objects.requireNonNull(id);
        }
    }

    /** Whether the files are laid out under their folders, not one after the other. */
    boolean isTree() {
        return treeToggle.isSelected();
    }

    /** Lays the files out under their folders, or one after the other. */
    void setTree(boolean tree) {
        (tree ? treeToggle : listToggle).setSelected(true);
    }

    /**
     * The share of the height the table of files takes, from 0 to 1; -1 when the provider lists no
     * files.
     */
    double tableShare() {
        return split == null ? -1 : split.getDividerPositions()[0];
    }

    /** Gives the table of files that share of the height, in place of the height of its rows. */
    void setTableShare(double share) {
        if (split != null && share > 0 && share < 1) {
            sized = true;
            split.setDividerPositions(share);
        }
    }

    /** The columns in their order, with their widths and visibility. */
    List<ColumnState> columns() {
        return table.getColumns().stream()
                .map(column -> new ColumnState(column.getId(), column.getWidth(), column.isVisible())).toList();
    }

    /** Arranges the columns as {@code saved}; a column it does not name keeps its place after the others. */
    void restoreColumns(List<ColumnState> saved) {
        restoringColumns = true;
        try {
            Map<String, TreeTableColumn<DiffTree.Row, ?>> byId = new LinkedHashMap<>();
            for (TreeTableColumn<DiffTree.Row, ?> column : table.getColumns()) {
                byId.put(column.getId(), column);
            }
            List<TreeTableColumn<DiffTree.Row, ?>> ordered = new ArrayList<>();
            for (ColumnState state : saved) {
                TreeTableColumn<DiffTree.Row, ?> column = byId.remove(state.id());
                if (column != null) {
                    column.setPrefWidth(state.width());
                    // The File column is always shown: its visibility is bound.
                    if (!column.visibleProperty().isBound()) {
                        column.setVisible(state.visible());
                    }
                    ordered.add(column);
                }
            }
            ordered.addAll(byId.values());
            table.getColumns().setAll(ordered);
        } finally {
            restoringColumns = false;
        }
    }

    /**
     * Runs after the user chose the list or the tree, moved, resized, showed or hid a column, or
     * moved the divider under the table, once per pulse.
     */
    void setOnLayoutChanged(Runnable action) {
        onLayoutChanged = Objects.requireNonNull(action);
    }

    private void layoutChanged() {
        if (restoringColumns || layoutChangePending) {
            return;
        }
        layoutChangePending = true;
        Platform.runLater(() -> {
            layoutChangePending = false;
            if (!closed) {
                // Not of a diff closed meanwhile: how it was laid out is not what is kept.
                onLayoutChanged.run();
            }
        });
    }

    /**
     * Runs when the user chose the Graphical or the Textual tab of the diff shown, at once: not
     * with the other changes of the layout, which are told later and of the whole of it.
     */
    void setOnTabChanged(Runnable action) {
        onTabChanged = Objects.requireNonNull(action);
    }

    /** The toggle that lays the files out one after the other. */
    ToggleButton listToggle() {
        return listToggle;
    }

    /** The toggle that lays the files out under their folders. */
    ToggleButton treeToggle() {
        return treeToggle;
    }

    TreeTableView<DiffTree.Row> table() {
        return table;
    }

    /**
     * Compares as {@code asked} from now on, and compares again: the diff that is open was asked
     * for again, in that way. The mode is one of another provider of the same diff, so it is told
     * by its id; one the provider does not have, or {@code null}, leaves the mode as it is.
     */
    void show(DiffMode asked) {
        ToggleButton toggle = asked == null ? null : toggles.stream()
                .filter(offered -> ((DiffMode) offered.getUserData()).id().equals(asked.id())).findFirst().orElse(null);
        if (toggle == null || toggle.isSelected()) {
            refresh();
            return;
        }
        settingMode = true;
        try {
            // Selecting it compares again, as the user's choice of it does.
            toggle.setSelected(true);
        } finally {
            settingMode = false;
        }
    }

    /** The way to compare chosen, or {@code null} when the provider has none. */
    DiffMode mode() {
        return mode;
    }

    /** The toggles of the ways to compare, in the order of the provider. */
    List<ToggleButton> modeToggles() {
        return List.copyOf(toggles);
    }

    Button previousButton() {
        return previous;
    }

    Button nextButton() {
        return next;
    }

    Button refreshButton() {
        return refresh;
    }

    /** The two texts shown, or {@code null} when no file is selected or its texts are not read yet. */
    DiffPane pane() {
        return pane;
    }

    /** What is said in place of the diff while there is none: that it is on its way, or why not. */
    String placeholderText() {
        return placeholder.getText();
    }

    /** The text beside the buttons: of the diff shown, or why there is none. */
    String summary() {
        return summary.getText();
    }

    private void busy(int change) {
        busy += change;
        waiting.set(busy > 0);
        if (busy == 0 && closed) {
            // The last of what was asked of the provider is back: it is asked nothing more.
            releaseProvider();
        }
    }

    private void releaseProvider() {
        if (providerReleased) {
            return;
        }
        providerReleased = true;
        try {
            provider.dispose();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "The provider could not be released", ex);
        }
    }

    /** The provider the files and their texts are asked of. */
    DiffProvider provider() {
        return provider;
    }

    /** Whether the provider was asked and has not answered, or the texts of a file are being read. */
    boolean isBusy() {
        return busy > 0;
    }

    /** Whether the diffs are shown as a unified diff, not side by side. */
    boolean isTextual() {
        return pane != null ? pane.isTextual() : textual;
    }

    /** Shows the diffs as a unified diff, or side by side. */
    void setTextual(boolean shown) {
        textual = shown;
        if (pane != null) {
            pane.setTextual(shown);
        }
    }

    /** Asks the provider again, and shows again the file that was selected if it is still there. */
    @Override
    public void refresh() {
        if (closed) {
            // The tab is closed: its provider is let go of, or about to be, and asked nothing more.
            return;
        }
        long asked = listing.incrementAndGet();
        // The texts being read are of the list before this one, and maybe of another mode: not shown.
        loading.incrementAndGet();
        DiffMode compared = mode;
        busy(1);
        if (pane == null) {
            // Nothing shown yet, or nothing left to show: said to be on its way.
            placeholder.setText(message("Diff.loading"));
        }
        RP.post(() -> {
            if (asked != listing.get()) {
                // Asked again meanwhile, or closed: not asked of the provider at all.
                Platform.runLater(() -> busy(-1));
                return;
            }
            List<DiffEntry> found;
            String failure = null;
            try {
                found = List.copyOf(provider.entries(compared, () -> asked != listing.get()));
            } catch (CancellationException ex) {
                // Given up because it is no longer wanted: nothing to show, nor to say.
                Platform.runLater(() -> busy(-1));
                return;
            } catch (IOException | RuntimeException ex) {
                LOG.log(Level.INFO, "Cannot list what differs", ex);
                found = List.of();
                failure = message("Diff.failed");
            }
            List<DiffEntry> entries = found;
            String why = failure;
            Platform.runLater(() -> {
                busy(-1);
                if (asked == listing.get()) {
                    list(entries, why);
                }
            });
        });
    }

    /**
     * To the text compared to of the diff shown. While there is none, to the table of the files -
     * or to Refresh, where there is no table - and on to the diff when it comes.
     */
    @Override
    public void focusEditor() {
        if (pane != null) {
            pane.focusEditor();
        } else {
            // No diff yet - asked for, or none to show: the keyboard waits where it can be used,
            // and goes to the text compared to when there is one.
            park();
        }
    }

    @Override
    public ObservableValue<EditorDocument> activeEditorProperty() {
        return activeEditor.getReadOnlyProperty();
    }

    @Override
    public SavedDocument savedState() {
        if (closed) {
            return null;
        }
        try {
            DiffEntry shown = selected();
            // As it was asked to open, until the user chose otherwise: not as the provider has
            // answered by now, which who looks for this diff by what it was saved as cannot wait
            // for. With no file selected - not listed yet, or the list failed - the one it is at.
            return provider.savedState(mode, restoredAt != null ? restoredAt : shown == null ? at : shown.location());
        } catch (RuntimeException ex) {
            // Asked as the session is kept: a provider that fails is not restored, and nothing else is lost.
            LOG.log(Level.INFO, "The provider could not tell how to open its diff again", ex);
            return null;
        }
    }

    /** What the provider says the diff is of; nothing, of a provider that fails to say. */
    @Override
    public FileObject subject() {
        try {
            return provider.subject();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "The provider could not tell what its diff is of", ex);
            return null;
        }
    }

    @Override
    public ObservableValue<EditorDocument> editorProperty() {
        return editor.getReadOnlyProperty();
    }

    @Override
    public ObservableValue<Boolean> modifiedProperty() {
        return modified.getReadOnlyProperty();
    }

    @Override
    public ObservableValue<Boolean> editableProperty() {
        return takesEdits.getReadOnlyProperty();
    }

    /**
     * Writes the edits of the file shown and of those left without saving: each that can be
     * written is, whatever becomes of the others. A file that could not be written keeps its
     * edits, here, to be saved again.
     *
     * @throws IOException when one or more could not be written: it names each of them, and has
     *         what failed for the others as suppressed
     */
    @Override
    public void save() throws IOException {
        List<String> names = new ArrayList<>();
        List<IOException> failures = new ArrayList<>();
        EditorDocument shownNow = editor.get();
        // What became of the files is told once all were tried: each that was written is listed
        // again - with the others, once - though another could not be and keeps its edits.
        saving = true;
        try {
            for (EditorDocument kept : List.copyOf(unsaved)) {
                if (shownNow != null && kept.sharesContentWith(shownNow)) {
                    // The file shown: saved once, below, and named once if that fails.
                    release(kept);
                    continue;
                }
                try {
                    kept.save();
                    relist = true;
                    release(kept);
                } catch (IOException ex) {
                    names.add(nameOf(kept));
                    failures.add(ex);
                }
            }
            boolean edits = shownModified.get();
            try {
                if (pane != null) {
                    pane.save();
                    relist |= edits;
                }
            } catch (IOException ex) {
                DiffEntry shown = selected();
                names.add(shown == null ? String.valueOf(ex.getMessage()) : shown.location());
                failures.add(ex);
            }
        } finally {
            saving = false;
            updateModified();
        }
        if (!failures.isEmpty()) {
            IOException failed = new IOException(NbBundle.getMessage(DiffBrowser.class, "Diff.save.failed",
                    String.join("\n", names)), failures.getFirst());
            failures.stream().skip(1).forEach(failed::addSuppressed);
            throw failed;
        }
    }

    private static String nameOf(EditorDocument document) {
        return document.getFileObject() == null ? document.getTitle() : document.getFileObject().getPath();
    }

    /** Lets go of an editor kept for its edits, and of what listened to it. */
    private void release(EditorDocument kept) {
        if (!unsaved.remove(kept)) {
            // Let go of already: saved, and with that no longer kept.
            return;
        }
        editorsAt.values().removeIf(edited -> edited == kept);
        if (shownAt != null && editor.get() != null && editor.get() != kept) {
            // It told of the edits made at the file shown, in another text of it: the editor
            // shown tells of its own from here on.
            editorsAt.putIfAbsent(shownAt, editor.get());
        }
        Subscription listening = watched.remove(kept);
        if (listening != null) {
            listening.unsubscribe();
        }
        try {
            kept.dispose();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "An editor kept for its edits could not be released", ex);
        }
    }

    /** The locations of the files the table marks as having edits that are not saved. */
    Set<String> unsavedLocations() {
        return Set.copyOf(unsavedAt);
    }

    /** The locations of the files an editor is held on to for: the one shown, and those kept for their edits. */
    Set<String> editorLocations() {
        return Set.copyOf(editorsAt.keySet());
    }

    /** The editors kept for their edits, of files not shown. */
    List<EditorDocument> unsaved() {
        return List.copyOf(unsaved);
    }

    Button revertAllButton() {
        return revertAll;
    }

    private void updateModified() {
        if (showing || saving) {
            return;
        }
        // Saved in another editor of its file: nothing more to keep it for.
        for (EditorDocument kept : List.copyOf(unsaved)) {
            if (!kept.isModified()) {
                release(kept);
                relist = true;
            }
        }
        // The file shown, saved in another editor of it while others here still have edits: in
        // the same editor, that is - one that gave way with its edits to another side, or to
        // none, is kept with them and was not saved.
        EditorDocument shownNow = pane == null ? null : pane.editor();
        relist |= shownWas && !shownModified.get() && shownNow == shownIn;
        shownWas = shownModified.get();
        shownIn = shownNow;
        boolean was = modified.get();
        modified.set(shownModified.get() || !unsaved.isEmpty());
        Set<String> marked = new HashSet<>();
        editorsAt.forEach((location, edited) -> {
            if ((edited == editor.get() || unsaved.contains(edited)) && edited.isModified()) {
                marked.add(location);
            }
        });
        if (!marked.equals(unsavedAt)) {
            // Said in the table, of each file: which have edits that Save would write.
            unsavedAt = marked;
            table.refresh();
        }
        boolean again = relist || was && !modified.get();
        relist = false;
        if (again && !closed) {
            // Saved, here or in an editor of the file - all of them, or one while others keep
            // their edits: it may be listed otherwise now, or no longer, and what is on disk -
            // how its lines end - is what was written. Listed and read again, once and in
            // place: the diff shown takes the texts and stays where it is. With no diff shown
            // too - another is on its way, or could not be read - as the table is of all.
            refresh();
        }
        // A file that is locked is not saved by saving the tab: one that takes edits is.
        takesEdits.set(shownTakesEdits.get()
                || unsaved.stream().anyMatch(kept -> kept.editableProperty().get()));
    }

    @Override
    public boolean isEditing() {
        return pane != null && pane.isEditing();
    }

    /**
     * Whether all that was edited here and not saved - in the file shown and in those left - is
     * of the file {@code other} is an editor of: a file with edits that {@code other} does not
     * show would lose them with this tab.
     */
    @Override
    public boolean losesNothingBeside(EditorDocument other) {
        List<EditorDocument> held = new ArrayList<>(unsaved);
        if (editor.get() != null) {
            held.add(editor.get());
        }
        List<EditorDocument> dirty = held.stream().filter(EditorDocument::isModified).toList();
        // With no edits there is nothing to lose: said of the file shown, as an editor of it would.
        return dirty.isEmpty() ? editor.get() != null && editor.get().sharesContentWith(other)
                : dirty.stream().allMatch(owned -> owned.sharesContentWith(other));
    }

    /** Keeps the editor of a file left with edits, unless one of that file is kept already. */
    private void keep(EditorDocument left) {
        EditorDocument already = unsaved.stream().filter(left::sharesContentWith).findFirst().orElse(null);
        if (already != null) {
            // Where this one was edited, the one kept is what tells of the edits from now on.
            editorsAt.replaceAll((location, edited) -> edited == left ? already : edited);
            try {
                left.dispose();
            } catch (RuntimeException ex) {
                LOG.log(Level.INFO, "An editor of a file kept already could not be released", ex);
            }
        } else {
            unsaved.add(left);
            watched.put(left, left.modifiedProperty().subscribe(now -> updateModified())
                    .and(left.editableProperty().subscribe(now -> updateModified())));
        }
    }

    @Override
    public void dispose() {
        // From here on nothing more is asked of the provider: not by what letting go of the
        // editors tells, nor by who still holds this diff afterwards. What it is being asked on
        // another thread is told that it is no longer wanted, and may have started just before:
        // the provider is let go of once that is back, not under it.
        closed = true;
        listing.incrementAndGet();
        loading.incrementAndGet();
        try {
            show((DiffPane) null, "");
        } finally {
            // The tab is closed: the user was asked, and what is left was not to be saved.
            List.copyOf(unsaved).forEach(this::release);
            updateModified();
            if (busy == 0) {
                releaseProvider();
            }
            // Else it is still listing or reading, on another thread, and is told to give up: it
            // is released when that is back, not under it.
        }
    }

    /** The modes of {@code provider}; none for one that fails to tell. */
    private static List<DiffMode> modesOf(DiffProvider provider) {
        try {
            return List.copyOf(provider.modes());
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "The provider could not tell its ways to compare", ex);
            return List.of();
        }
    }

    /** Whether {@code provider} lists its files; it does, for one that fails to tell. */
    private static boolean listed(DiffProvider provider) {
        try {
            return provider.listed();
        } catch (RuntimeException ex) {
            LOG.log(Level.INFO, "The provider could not tell whether it lists its files", ex);
            return true;
        }
    }

    private void list(List<DiffEntry> found, String failure) {
        DiffEntry was = selected();
        entries = found;
        // The file shown, if it is still there; with none - when the diff opens, or after an
        // answer that failed - the one the diff is at.
        String location = was != null ? was.location() : at;
        DiffEntry now = found.stream()
                .filter(entry -> entry.location().equals(location) && (was == null || entry.name().equals(was.name())))
                .findFirst().orElse(found.isEmpty() ? null : found.getFirst());
        if (now != null) {
            // Answered with files, and one of them is shown: the one asked for, or the first
            // without it. An answer that failed, or had none, leaves where the diff is at for
            // the next.
            at = now.location();
            if (now.location().equals(restoredAt)) {
                // The file shown tells where the diff is at, from here on.
                restoredAt = null;
            }
        }
        arrange(now);
        if (split != null && !sized && !found.isEmpty()) {
            sized = true;
            // Once laid out: as high as its rows, a few of them, so that one file takes one row.
            Platform.runLater(() -> {
                if (split.getHeight() > 0) {
                    double wanted = (table.getExpandedItemCount() + 1.5) * ROW_HEIGHT / split.getHeight();
                    split.setDividerPositions(Math.min(TABLE_SHARE, wanted));
                }
            });
        }
        // With no file to list there is no table to show either: one line says so, or what failed.
        if (split != null) {
            empty.setText(failure != null ? failure : message("Diff.noChanges"));
            boolean waitedInTable = parked == table && found.isEmpty();
            setCenter(found.isEmpty() ? empty : split);
            if (waitedInTable) {
                // The table it waited in is gone with its files.
                park();
            }
        }
        if (now == null) {
            loading.incrementAndGet();
            show((DiffPane) null, failure != null ? failure : message("Diff.noChanges"));
        } else {
            // The file that was shown, compared again where it is; another one, in its place.
            load(now, was != null && pane != null && now.name().equals(was.name())
                    && now.location().equals(was.location()));
        }
    }

    /** Lays the files out as the toggles say, with {@code chosen} selected; its diff is not read again. */
    private void arrange(DiffEntry chosen) {
        filling = true;
        List<DiffTree.Node> nodes = treeToggle.isSelected() ? DiffTree.tree(entries) : DiffTree.list(entries);
        root.getChildren().setAll(nodes.stream().map(this::item).toList());
        if (chosen == null || !select(root, chosen)) {
            table.getSelectionModel().clearSelection();
        }
        filling = false;
    }

    private TreeItem<DiffTree.Row> item(DiffTree.Node node) {
        TreeItem<DiffTree.Row> item = new TreeItem<>(node.row());
        item.getChildren().setAll(node.children().stream().map(this::item).toList());
        if (node.row() instanceof DiffTree.Folder folder) {
            item.setExpanded(!collapsed.contains(folder.path()));
            item.expandedProperty().subscribe(expanded -> {
                if (expanded) {
                    collapsed.remove(folder.path());
                } else {
                    collapsed.add(folder.path());
                }
            });
        }
        return item;
    }

    private boolean select(TreeItem<DiffTree.Row> under, DiffEntry entry) {
        for (TreeItem<DiffTree.Row> item : under.getChildren()) {
            if (item.getValue() instanceof DiffTree.File file && file.entry() == entry) {
                // In view, whatever was collapsed: a row that is not shown cannot be the selected one.
                for (TreeItem<DiffTree.Row> parent = item.getParent(); parent != null; parent = parent.getParent()) {
                    parent.setExpanded(true);
                }
                table.getSelectionModel().select(item);
                return true;
            }
            if (select(item, entry)) {
                return true;
            }
        }
        return false;
    }

    private void load(DiffEntry entry) {
        load(entry, false);
    }

    /**
     * Reads the two texts of {@code entry} and shows them.
     *
     * @param inPlace whether they are the texts of the file shown, read again: the diff that is
     *        there takes them, and stays where it is scrolled to, at the block it is at; else the
     *        diff shown gives way at once to the word that another is on its way
     */
    private void load(DiffEntry entry, boolean inPlace) {
        if (closed) {
            return;
        }
        long asked = loading.incrementAndGet();
        busy(1);
        if (!inPlace) {
            show((DiffPane) null, message("Diff.loading"));
        }
        RP.post(() -> {
            if (asked != loading.get()) {
                Platform.runLater(() -> busy(-1));
                return;
            }
            DiffPair pair = null;
            try {
                pair = entry.loader().load(() -> asked != loading.get());
            } catch (CancellationException ex) {
                Platform.runLater(() -> busy(-1));
                return;
            } catch (IOException | RuntimeException ex) {
                LOG.log(Level.INFO, "Cannot read " + entry.location(), ex);
            }
            DiffPair read = pair;
            Platform.runLater(() -> {
                busy(-1);
                if (asked != loading.get()) {
                    return;
                }
                if (read == null) {
                    show((DiffPane) null, message("Diff.failed"));
                } else if (inPlace && pane != null) {
                    pane.setSources(read.left(), read.right(), read.note());
                } else {
                    DiffPane made = new DiffPane(read.left(), read.right(), read.note(), false);
                    double[] left = views.get(entry.location());
                    if (left != null) {
                        // Shown before, in this tab: where it was left.
                        made.setFirstView((int) left[0], left[1]);
                    }
                    comingAt = entry.location();
                    show(made, "");
                }
            });
        });
    }

    /** Shows {@code shown} in place of the diff before, or {@code why} there is none. */
    private void show(DiffPane shown, String why) {
        // One diff gives way to another: whether there are edits is told once both are in
        // place - not in between, when the editor that goes is not yet among those kept.
        showing = true;
        try {
            place(shown, why);
        } finally {
            showing = false;
            // Of the diff that is shown now: one that came with no edits did not just lose any.
            shownWas = shownModified.get();
            shownIn = pane == null ? null : pane.editor();
            updateModified();
        }
    }

    private void place(DiffPane shown, String why) {
        if (pane != null) {
            if (shown != pane && holds(pane)) {
                // The keyboard was in the diff that goes: it waits for the one that comes.
                park();
            }
            if (shownAt != null && shown != pane && pane.currentLine() >= 0 && pane.top() >= 0) {
                // The block by the line it starts at: found again though others come or go.
                views.put(shownAt, new double[] {pane.currentLine(), pane.top()});
            }
            // The next file is shown as this one was: side by side, or as a unified diff.
            textual = pane.isTextual();
            previous.disableProperty().unbind();
            next.disableProperty().unbind();
            summary.textProperty().unbind();
            revertAll.disableProperty().unbind();
            editor.unbind();
            editor.set(null);
            shownModified.unbind();
            shownModified.set(false);
            shownTakesEdits.unbind();
            shownTakesEdits.set(false);
            // Edited and not saved: its editor is kept, or the edits would go with it.
            EditorDocument left = pane.disposeKeepingEdits();
            if (left != null) {
                keep(left);
            }
            if (shownAt != null) {
                // Left with no edits: its editor is released, and not held on to here either.
                editorsAt.computeIfPresent(shownAt, (location, edited) -> unsaved.contains(edited) ? edited : null);
            }
        }
        pane = shown;
        shownAt = shown == null ? null : comingAt;
        comingAt = null;
        activeEditor.unbind();
        if (pane == null) {
            activeEditor.set(null);
            previous.setDisable(true);
            next.setDisable(true);
            revertAll.setDisable(true);
            summary.setText("");
            placeholder.setText(why);
            holder.getChildren().setAll(placeholder);
        } else {
            DiffPane now = pane;
            // A side that gives way in this diff with edits not saved - compared another way,
            // or not to be shown any more - leaves its editor here, as a file left does.
            now.setOnDisplaced(displaced -> {
                keep(displaced);
                updateModified();
            });
            // While the provider is asked again or the texts are read again, what is shown is of
            // before: said so beside the buttons, and not stepped through.
            previous.disableProperty().bind(waiting.or(now.previousButton().disableProperty()));
            next.disableProperty().bind(waiting.or(now.nextButton().disableProperty()));
            summary.textProperty().bind(Bindings.createStringBinding(
                    () -> waiting.get() ? message("Diff.loading") : now.summaryProperty().get(),
                    waiting, now.summaryProperty()));
            revertAll.disableProperty().bind(waiting.or(now.revertAllButton().disableProperty()));
            editor.bind(now.editorProperty());
            shownModified.bind(now.modifiedProperty());
            shownTakesEdits.bind(now.editableProperty());
            pane.setTextual(textual);
            pane.setOnTabChanged(() -> {
                if (now == pane && !closed) {
                    textual = now.isTextual();
                    onTabChanged.run();
                }
            });
            activeEditor.bind(pane.activeEditorProperty());
            holder.getChildren().setAll(pane);
            if (parked != null) {
                Node waitedAt = parked;
                parked = null;
                Node owner = getScene() == null ? null : getScene().getFocusOwner();
                // Still where it was left to wait: not where the user put it since.
                if (getScene() != null && (owner == null || owner == waitedAt)) {
                    pane.focusEditor();
                }
            }
        }
    }

    /** Whether the keyboard is in {@code part} of this diff. */
    private boolean holds(Node part) {
        Node owner = getScene() == null ? null : getScene().getFocusOwner();
        while (owner != null && owner != part) {
            owner = owner.getParent();
        }
        return owner != null;
    }

    /**
     * Has the keyboard wait for the diff to come where it can be used meanwhile: in the table of
     * the files, or on Refresh where no table is shown.
     */
    private void park() {
        parked = split != null && getCenter() == split ? table : refresh;
        parked.requestFocus();
    }

    private void fire(boolean back) {
        if (pane != null) {
            (back ? pane.previousButton() : pane.nextButton()).fire();
        }
    }

    private void buildTable() {
        table.setRoot(root);
        table.setShowRoot(false);
        root.setExpanded(true);
        table.getStyleClass().add("diff-files");
        table.setPlaceholder(new Label(""));
        TreeTableColumn<DiffTree.Row, DiffTree.Row> file = new TreeTableColumn<>(message("Diff.column.file"));
        file.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getValue()));
        file.setCellFactory(column -> new FileCell(location -> unsavedAt.contains(location)));
        file.setId("file");
        file.setPrefWidth(280);
        // Always shown: the table's column menu disables the entry of a column whose visibility is bound.
        file.visibleProperty().bind(new ReadOnlyBooleanWrapper(true));
        TreeTableColumn<DiffTree.Row, String> status = new TreeTableColumn<>(message("Diff.column.status"));
        status.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                cell.getValue().getValue() instanceof DiffTree.File row ? row.entry().status() : ""));
        // In full under the pointer: two changes in one cell may not fit it.
        status.setCellFactory(column -> new TreeTableCell<>() {
            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                setText(empty ? null : text);
                setTooltip(empty || text == null || text.isEmpty() ? null : new Tooltip(text));
            }
        });
        status.setId("status");
        status.setPrefWidth(140);
        TreeTableColumn<DiffTree.Row, String> path = new TreeTableColumn<>(message("Diff.column.location"));
        path.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                cell.getValue().getValue() instanceof DiffTree.File row ? row.entry().location() : ""));
        path.setId("path");
        path.setPrefWidth(280);
        table.getColumns().setAll(List.of(file, status, path));
        table.setTreeColumn(file);
        // The "+" button of the header shows and hides columns, as in the Search view and the Git window.
        table.setTableMenuButtonVisible(true);
        // The columns always fill the table, as there: a resize is shared in proportion to the
        // preferred widths, a dragged edge is absorbed by the columns after it, and there is no
        // horizontal scroll bar.
        table.setColumnResizePolicy(TreeTableView.CONSTRAINED_RESIZE_POLICY_SUBSEQUENT_COLUMNS);
        for (TreeTableColumn<DiffTree.Row, ?> column : table.getColumns()) {
            // The rows keep the order of the provider, and of the tree.
            column.setSortable(false);
            column.widthProperty().subscribe(width -> layoutChanged());
            column.visibleProperty().subscribe(visible -> layoutChanged());
        }
        table.getColumns().addListener((ListChangeListener<TreeTableColumn<DiffTree.Row, ?>>) change -> layoutChanged());
        table.getSelectionModel().selectedItemProperty().subscribe(item -> {
            if (!filling && !closed && item != null && item.getValue() instanceof DiffTree.File row) {
                // Chosen by the user: where the diff is at from now on.
                restoredAt = null;
                at = row.entry().location();
                load(row.entry());
            }
        });
        // The file selected already, clicked: no other is selected by that, and it is chosen all
        // the same - the one shown in place of a file that is gone is where the diff is at.
        table.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
            Node clicked = event.getPickResult().getIntersectedNode();
            while (clicked != null && clicked != table && !(clicked instanceof TreeTableRow)) {
                clicked = clicked.getParent();
            }
            TreeItem<DiffTree.Row> selected = table.getSelectionModel().getSelectedItem();
            if (!closed && selected != null && clicked instanceof TreeTableRow<?> row && row.getTreeItem() == selected
                    && selected.getValue() instanceof DiffTree.File) {
                restoredAt = null;
            }
        });
    }

    /** The File column: the icon and the name, coloured by how the file changed. */
    private static final class FileCell extends TreeTableCell<DiffTree.Row, DiffTree.Row> {

        private static final List<String> KINDS = List.of("diff-file-added", "diff-file-modified",
                "diff-file-deleted", "diff-file-conflicted");

        private final java.util.function.Predicate<String> unsaved;

        /** @param unsaved whether the file at a location has edits that are not saved */
        FileCell(java.util.function.Predicate<String> unsaved) {
            this.unsaved = unsaved;
            getStyleClass().add("diff-file-cell");
        }

        @Override
        protected void updateItem(DiffTree.Row row, boolean empty) {
            super.updateItem(row, empty);
            getStyleClass().removeAll(KINDS);
            getStyleClass().remove("diff-file-unsaved");
            setAccessibleText(null);
            if (empty || row == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            setText(row.name());
            if (row instanceof DiffTree.File file && unsaved.test(file.entry().location())) {
                // As a tab with edits is: in bold - and said, for who does not see the weight.
                getStyleClass().add("diff-file-unsaved");
                setText(NbBundle.getMessage(DiffBrowser.class, "Diff.file.unsaved", row.name()));
                setAccessibleText(NbBundle.getMessage(DiffBrowser.class, "Diff.file.unsaved.said", row.name()));
            }
            setGraphic(icon(row));
            if (row instanceof DiffTree.File file) {
                switch (file.entry().kind()) {
                    case ADDED -> getStyleClass().add("diff-file-added");
                    case MODIFIED -> getStyleClass().add("diff-file-modified");
                    case DELETED -> getStyleClass().add("diff-file-deleted");
                    case CONFLICTED -> getStyleClass().add("diff-file-conflicted");
                    case OTHER -> { }
                }
            }
        }

        private static Node icon(DiffTree.Row row) {
            if (row instanceof DiffTree.File file) {
                Node icon = file.entry().icon() == null ? null : file.entry().icon().get();
                if (icon == null) {
                    // Keeps the name in line with those that have one.
                    Region blank = new Region();
                    blank.setMinSize(ToolIcons.SIZE, ToolIcons.SIZE);
                    blank.setPrefSize(ToolIcons.SIZE, ToolIcons.SIZE);
                    return blank;
                }
                return icon;
            }
            return ToolIcons.view(ToolIcons.FOLDER);
        }
    }

    private static ToggleButton toggle(String icon, String key) {
        ToggleButton button = new ToggleButton();
        button.setGraphic(ToolIcons.view(icon));
        button.setTooltip(new Tooltip(message(key)));
        button.setAccessibleText(message(key));
        button.getStyleClass().add("diff-tool-button");
        return button;
    }

    private static Button button(String icon, String key) {
        return button(ToolIcons.view(icon), key);
    }

    private static Button button(Node icon, String key) {
        Button button = new Button();
        button.setGraphic(icon);
        button.setTooltip(new Tooltip(message(key)));
        button.setAccessibleText(message(key));
        button.getStyleClass().add("diff-tool-button");
        return button;
    }

    private static String message(String key) {
        return NbBundle.getMessage(DiffBrowser.class, key);
    }
}
