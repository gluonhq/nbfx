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
package org.netbeans.modules.nbfx.editor.actions;

import org.netbeans.api.nbfx.actions.AbstractCommand;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.editor.EditorDocument;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.input.KeyCombination;
import javafx.util.Subscription;
import org.openide.util.Lookup;
import org.openide.util.LookupListener;

/**
 * Base class for editor commands that act on an active {@link EditorDocument} and whose
 * enablement is driven by a per-document observable state (for example, "can undo" or "has
 * selection"). The command re-observes that state whenever the active document changes, so
 * enablement always follows the current context. The active document is taken from the supplied
 * observable, so the same command works globally (the shared
 * {@link org.netbeans.api.nbfx.editor.EditorContext#activeDocumentProperty() active document})
 * or scoped to a single window (that window's selected editor).
 */
abstract class ActiveDocumentCommand extends AbstractCommand {

    /** The enablement of a command that is available for any active document. */
    static final ReadOnlyBooleanProperty ALWAYS = new ReadOnlyBooleanWrapper(true).getReadOnlyProperty();

    /** The enablement of a command that the active document has no use for. */
    static final ReadOnlyBooleanProperty NEVER = new ReadOnlyBooleanWrapper(false).getReadOnlyProperty();

    private final ObservableValue<EditorDocument> activeDocument;
    private final Function<EditorDocument, ReadOnlyBooleanProperty> enablement;
    private final Consumer<EditorDocument> action;
    private final Function<EditorDocument, ObservableValue<Boolean>> selected;
    private final ReadOnlyObjectWrapper<Boolean> selectedValue;
    private final Runnable disposeHook;
    private final ChangeListener<Boolean> enablementListener = (obs, was, now) -> updateDisabled();
    private final ChangeListener<Boolean> selectedListener = (obs, was, now) -> updateSelected();
    private final Subscription activeDocumentSubscription;
    private ReadOnlyBooleanProperty observed;
    private ObservableValue<Boolean> observedSelected;
    private boolean disposed;

    ActiveDocumentCommand(String id, String text, KeyCombination accelerator,
                          ObservableValue<EditorDocument> activeDocument,
                          Function<EditorDocument, ReadOnlyBooleanProperty> enablement,
                          Consumer<EditorDocument> action) {
        this(id, text, accelerator, activeDocument, enablement, action, null, null);
    }

    ActiveDocumentCommand(String id, String text, KeyCombination accelerator,
                          ObservableValue<EditorDocument> activeDocument,
                          Function<EditorDocument, ReadOnlyBooleanProperty> enablement,
                          Consumer<EditorDocument> action,
                          Function<EditorDocument, ObservableValue<Boolean>> selected) {
        this(id, text, accelerator, activeDocument, enablement, action, selected, null);
    }

    private ActiveDocumentCommand(String id, String text, KeyCombination accelerator,
                          ObservableValue<EditorDocument> activeDocument,
                          Function<EditorDocument, ReadOnlyBooleanProperty> enablement,
                          Consumer<EditorDocument> action,
                          Function<EditorDocument, ObservableValue<Boolean>> selected,
                          Runnable disposeHook) {
        super(id, text, accelerator);
        this.activeDocument = activeDocument;
        this.enablement = enablement;
        this.action = action;
        this.selected = selected;
        this.selectedValue = selected == null ? null : new ReadOnlyObjectWrapper<>(false);
        this.disposeHook = disposeHook;
        this.activeDocumentSubscription = activeDocument.subscribe(this::onActiveDocumentChanged);
    }

    @Override
    public ObservableValue<Boolean> selectedProperty() {
        return selectedValue;
    }

    /**
     * Binds this command to the document carried by {@code context}, following context changes.
     * A document lookup without an {@link EditorDocument} yields a disabled view.
     */
    @Override
    public boolean scopesToActiveDocument() {
        return true;
    }

    @Override
    public Command forContext(Lookup context) {
        Objects.requireNonNull(context, "context");
        Lookup.Result<EditorDocument> result = context.lookupResult(EditorDocument.class);
        ReadOnlyObjectWrapper<EditorDocument> current = new ReadOnlyObjectWrapper<>();
        LookupListener listener = event -> current.set(firstDocument(result));
        result.addLookupListener(listener);
        try {
            current.set(firstDocument(result));
            return new Bound(getId(), getText(), getAccelerator(), current.getReadOnlyProperty(),
                    enablement, action, selected, () -> result.removeLookupListener(listener));
        } catch (RuntimeException | Error ex) {
            result.removeLookupListener(listener);
            throw ex;
        }
    }

    private static EditorDocument firstDocument(Lookup.Result<EditorDocument> result) {
        for (EditorDocument document : result.allInstances()) {
            return document;
        }
        return null;
    }

    @Override
    public void run() {
        EditorDocument active = activeDocument.getValue();
        if (active == null) {
            return;
        }
        ReadOnlyBooleanProperty state = enablement.apply(active);
        if (state != null && state.get()) {
            action.accept(active);
        }
    }

    /**
     * Detaches from the active-document property and from the document currently observed. Window-scoped
     * instances observe documents that outlive their window, so this must run when that window closes.
     */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        activeDocumentSubscription.unsubscribe();
        if (observed != null) {
            observed.removeListener(enablementListener);
            observed = null;
        }
        if (observedSelected != null) {
            observedSelected.removeListener(selectedListener);
            observedSelected = null;
        }
        if (disposeHook != null) {
            disposeHook.run();
        }
    }

    private void onActiveDocumentChanged(EditorDocument active) {
        if (observed != null) {
            observed.removeListener(enablementListener);
        }
        if (observedSelected != null) {
            observedSelected.removeListener(selectedListener);
        }
        observed = active == null ? null : enablement.apply(active);
        if (observed != null) {
            observed.addListener(enablementListener);
        }
        observedSelected = active == null || selected == null ? null : selected.apply(active);
        if (observedSelected != null) {
            observedSelected.addListener(selectedListener);
        }
        updateDisabled();
        updateSelected();
    }

    private void updateDisabled() {
        setDisabled(observed == null || !observed.get());
    }

    private void updateSelected() {
        if (selectedValue != null) {
            selectedValue.set(observedSelected != null
                    && Boolean.TRUE.equals(observedSelected.getValue()));
        }
    }


    private static final class Bound extends ActiveDocumentCommand {

        private Bound(String id, String text, KeyCombination accelerator,
                      ObservableValue<EditorDocument> activeDocument,
                      Function<EditorDocument, ReadOnlyBooleanProperty> enablement,
                      Consumer<EditorDocument> action,
                      Function<EditorDocument, ObservableValue<Boolean>> selected,
                      Runnable disposeHook) {
            super(id, text, accelerator, activeDocument, enablement, action, selected, disposeHook);
        }
    }
}
