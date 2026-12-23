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
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.icons.ToolIcons;
import org.openide.util.NbBundle;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.netbeans.spi.nbfx.multiview.MultiViewElementRegistration;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.ActionRegistry;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.KeyMap;
import javafx.scene.input.KeyCombination;
import org.openide.util.Lookup;
import org.openide.util.lookup.ProxyLookup;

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
 * and uncomments them. The buttons do not take the keyboard from the editor they act on: with
 * the keyboard each is reached from the Edit menu, by its shortcut where it has one. In a tab
 * that is split they act on the half that has the keyboard, as the menu does. Each does what its
 * command does, resolved for this document's lookup ({@link ActionRegistry#resolve}); in an
 * application without those commands the buttons do it by themselves.
 * <p>
 * Its registration names no icon, on purpose: the button that picks an element reads its name,
 * as the Source, History and Design buttons of a NetBeans editor do.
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
    /** The editor the tool bar acts on: of a tab that is split, the half with the keyboard. */
    private Supplier<EditorDocument> target = () -> null;
    /** The editor the commands act on: what {@link #target} gave when it was last asked. */
    private final ReadOnlyObjectWrapper<EditorDocument> scope = new ReadOnlyObjectWrapper<>();
    /** The changing lookup the commands resolve against for {@link #scope}. */
    private final ProxyLookup.Controller commandContextController = new ProxyLookup.Controller();
    private final ProxyLookup commandContext = new ProxyLookup(commandContextController);
    private final Subscription scopeContext;
    /** The commands of the bar, each made for {@link #scope}; none of an application without them. */
    private final List<Command> commands = new ArrayList<>();
    /** Whether the lines could be commented when that was last asked. */
    private boolean commentsThen;
    private ToolBar toolBar;
    private ToggleButton highlight;
    /** The highlight of the search of the document, as the toggle is bound to it. */
    private BooleanProperty highlightOf;
    private Button comment;
    private Button uncomment;
    private Button shiftLeft;
    private Button shiftRight;
    /** Writes what each button tells, with its keys as they are by then. */
    private final List<Runnable> descriptions = new ArrayList<>();
    /** The buttons that do what a command does, and can be pressed when it says so. */
    private final List<Button> byCommand = new ArrayList<>();
    /** What has the toggle say whether the highlight is on, by its command. */
    private Subscription highlighted = Subscription.EMPTY;
    private boolean closed;
    /** What follows the mouse over the bar, until the tab is closed. */
    private Subscription overBar = Subscription.EMPTY;

    /**
     * @param context the context of the tab, with its {@link EditorDocument}
     */
    public SourceElement(Lookup context) {
        this.document = Objects.requireNonNull(context.lookup(EditorDocument.class),
                "no document in the context of the tab");
        this.holder = new StackPane(document.getNode());
        holder.getStyleClass().add("multiview-source");
        this.scopeContext = scope.subscribe(this::updateCommandContext);
    }

    private void updateCommandContext(EditorDocument document) {
        commandContextController.setLookups(document == null
                ? new Lookup[0] : new Lookup[] {document.getLookup()});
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
        // Asked each time the bar is put in sight: a language that came since has its comment.
        commentsAsNow();
        descriptions.forEach(Runnable::run);
        return toolBar;
    }

    private ToolBar createToolBar() {
        Button findSelection = button(ToolIcons.FIND_SELECTION, "findSelection", ActionIds.FIND_SELECTION, EditorDocument::findSelection);
        Button findPrevious = button(ToolIcons.FIND_PREVIOUS, "findPrevious", ActionIds.FIND_PREVIOUS, EditorDocument::findPrevious);
        Button findNext = button(ToolIcons.FIND_NEXT, "findNext", ActionIds.FIND_NEXT, EditorDocument::findNext);
        highlight = new ToggleButton();
        describe(highlight, ToolIcons.TOGGLE_HIGHLIGHT, "highlight", ActionIds.TOGGLE_SEARCH_HIGHLIGHT);
        Command toggle = scoped(ActionIds.TOGGLE_SEARCH_HIGHLIGHT);
        if (toggle != null && toggle.selectedProperty() != null) {
            ObservableValue<Boolean> on = toggle.selectedProperty();
            highlighted = on.subscribe(now -> highlight.setSelected(Boolean.TRUE.equals(now)));
            highlight.disableProperty().bind(toggle.disabledProperty());
            highlight.setOnAction(event -> {
                follow();
                // Asked again of the half it acts on by now: the button says what was so of the last one.
                if (!toggle.disabledProperty().get()) {
                    toggle.run();
                }
                // What the command says, and not what the press made of the button.
                highlight.setSelected(Boolean.TRUE.equals(on.getValue()));
            });
        } else {
            highlightOf = document.searchHighlightProperty();
            highlight.selectedProperty().bindBidirectional(highlightOf);
        }
        shiftLeft = button(ToolIcons.SHIFT_LINE_LEFT, "shiftLeft", ActionIds.SHIFT_LINE_LEFT, EditorDocument::shiftLeft);
        shiftRight = button(ToolIcons.SHIFT_LINE_RIGHT, "shiftRight", ActionIds.SHIFT_LINE_RIGHT,
                EditorDocument::shiftRight);
        comment = button(ToolIcons.COMMENT, "comment", ActionIds.COMMENT_LINES, EditorDocument::comment);
        uncomment = button(ToolIcons.UNCOMMENT, "uncomment", ActionIds.UNCOMMENT_LINES, EditorDocument::uncomment);
        // Of a text that takes edits; and, to comment it, of a language that has a comment.
        for (Button edits : new Button[] {shiftLeft, shiftRight}) {
            if (!edits.disableProperty().isBound()) {
                edits.disableProperty().bind(document.editableProperty().not());
            }
        }
        // A tool bar, which sends what does not fit in a narrow tab to the menu at its end:
        // not in sight, a button is not in the way of the keyboard either, and is still there
        // for the mouse.
        ToolBar bar = new ToolBar(new Separator(Orientation.VERTICAL), findSelection, findPrevious, findNext,
                highlight, new Separator(Orientation.VERTICAL), shiftLeft, shiftRight,
                new Separator(Orientation.VERTICAL), comment, uncomment);
        bar.setMinWidth(0);
        bar.getStyleClass().add("multiview-source-tool-bar");
        // And as the mouse comes to the bar, for a bar that stays in sight all along.
        overBar = bar.hoverProperty().subscribe(over -> {
            if (over) {
                commentsAsNow();
                descriptions.forEach(Runnable::run);
            }
        });
        return bar;
    }

    /**
     * Comment and Uncomment are of a text that takes edits, in a language that has a comment:
     * asked of the editor the bar acts on as it is now, which may have got its language since the
     * bar was made.
     */
    private void commentsAsNow() {
        if (comment == null) {
            return;
        }
        follow();
        // Of the half the buttons act on, which is another editor, and may have got its language later.
        boolean comments = acted().canComment();
        if (comments != commentsThen) {
            // A command asks it of a document as it gets it: given it again.
            commentsThen = comments;
            scope.set(null);
            follow();
        }
        for (Button edits : new Button[] {comment, uncomment}) {
            if (byCommand.contains(edits)) {
                continue;
            }
            edits.disableProperty().unbind();
            if (comments) {
                edits.disableProperty().bind(document.editableProperty().not());
            } else {
                edits.setDisable(true);
            }
        }
    }

    /**
     * The tab is closed: the bar lets go of the document - of its highlight, of whether it takes
     * edits, for every button that follows it, and of asking it for its comment as the mouse
     * comes over.
     */
    @Override
    public void componentClosed() {
        if (highlight != null) {
            if (highlightOf != null) {
                highlight.selectedProperty().unbindBidirectional(highlightOf);
            }
            highlighted.unsubscribe();
            highlight.disableProperty().unbind();
            byCommand.forEach(button -> button.disableProperty().unbind());
            for (Button edits : new Button[] {shiftLeft, shiftRight, comment, uncomment}) {
                edits.disableProperty().unbind();
            }
            commands.forEach(Command::dispose);
            commands.clear();
            scopeContext.unsubscribe();
            scope.set(null);
            commandContextController.setLookups(new Lookup[0]);
            closed = true;
            overBar.unsubscribe();
            overBar = Subscription.EMPTY;
        }
    }

    private Button button(String icon, String key, String command, Consumer<EditorDocument> action) {
        Button button = new Button();
        describe(button, icon, key, command);
        Command does = scoped(command);
        if (does == null) {
            button.setOnAction(event -> action.accept(acted()));
        } else {
            byCommand.add(button);
            button.disableProperty().bind(does.disabledProperty());
            button.setOnAction(event -> {
                follow();
                // Asked again of the half it acts on by now: the button says what was so of the
                // last one, and that one may take no edits, or have no comment.
                if (!does.disabledProperty().get()) {
                    does.run();
                }
            });
        }
        return button;
    }

    /**
     * The command {@code id} made for the editor the bar acts on, which is not always the active
     * one: what a button does, and when it can, is said there once, for the menu and for the bar.
     * {@code null} in an application that has no such command: the button does it by itself.
     */
    private Command scoped(String id) {
        follow();
        ActionRegistry registry = Lookup.getDefault().lookup(ActionRegistry.class);
        if (registry == null) {
            return null;
        }
        Command canonical = registry.find(id).orElse(null);
        Command command = registry.resolve(id, commandContext).orElse(null);
        if (command == null || command == canonical) {
            // No document-scoped view: the button falls back to its direct editor action.
            return null;
        }
        commands.add(command);
        return command;
    }

    /** Has the commands act on the half of a split that has the keyboard by now. */
    private void follow() {
        if (!closed) {
            scope.set(acted());
        }
    }

    /** The editor to act on: the one told by the tab, or the document when it tells none. */
    private EditorDocument acted() {
        EditorDocument told = target.get();
        return told == null ? document : told;
    }

    /**
     * Has the tool bar act on the editor {@code target} gives when a button is pressed - the
     * clone, while the second half of a split has the keyboard - and on the document of the tab
     * when it gives none.
     */
    void actOn(Supplier<EditorDocument> target) {
        this.target = Objects.requireNonNull(target);
    }

    /**
     * @param command the id of the command of the Edit menu that does the same: its keys are said
     *        with what the button does, as NetBeans says them, to who points at it; those the
     *        user gave it in the options, also while the bar is in sight
     */
    private void describe(ButtonBase button, String icon, String key, String command) {
        String text = NbBundle.getMessage(SourceElement.class, "MultiView.source." + key);
        button.setGraphic(ToolIcons.view(icon));
        Tooltip tooltip = new Tooltip();
        descriptions.add(() -> tooltip.setText(withKeys(text, keysOf(command))));
        button.setTooltip(tooltip);
        button.setAccessibleText(text);
        button.getStyleClass().add("multiview-tool-button");
        // The keyboard stays in the editor, with the selection the button acts on: pressed with
        // the mouse only, and reached with the keyboard from the Edit menu.
        button.setFocusTraversable(false);
    }

    /**
     * The keys of the command {@code id} as the menus have them, those the user gave it before its
     * own; or {@code null}: no such command here, or one with none.
     */
    private static KeyCombination keysOf(String id) {
        ActionRegistry registry = Lookup.getDefault().lookup(ActionRegistry.class);
        return registry == null ? null : registry.find(id).map(SourceElement::keysOf).orElse(null);
    }

    /** The keys of {@code command}, those the user gave it before its own; or {@code null} for none. */
    static KeyCombination keysOf(Command command) {
        KeyMap keyMap = Lookup.getDefault().lookup(KeyMap.class);
        return keyMap == null ? command.getAccelerator()
                : keyMap.accelerator(command.getId(), command.getAccelerator());
    }

    /** What a button tells who points at it: what it does and, in brackets, the keys that do the same. */
    static String withKeys(String text, KeyCombination keys) {
        return keys == null ? text : text + " (" + keys.getDisplayText() + ")";
    }

    /** Shows {@code node} for the document: its editor, or the two of a split. */
    void present(Node node) {
        holder.getChildren().setAll(node);
    }

    @Override
    public void requestFocus() {
        // Of a split, the half that has the keyboard, or had it last: not always the first.
        acted().requestFocus();
    }
}
