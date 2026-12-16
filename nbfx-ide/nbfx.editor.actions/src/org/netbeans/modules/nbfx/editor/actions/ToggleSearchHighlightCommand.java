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

import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.editor.EditorDocument;
import javafx.beans.property.BooleanProperty;
import javafx.beans.value.ObservableValue;
import javafx.scene.input.KeyCode;
import org.openide.util.NbBundle;

/**
 * Edit ▸ Toggle Highlight Search: turns the highlight of the matches of the search on or off in
 * the active editor document (Alt+Shift+H as in NetBeans, Control+Shift+H on macOS), and is
 * checked in the menu while it is on. Enabled whenever there is an active document.
 */
class ToggleSearchHighlightCommand extends ActiveDocumentCommand {

    private final ObservableValue<Boolean> selected;

    ToggleSearchHighlightCommand(ObservableValue<EditorDocument> activeDocument) {
        super(ActionIds.TOGGLE_SEARCH_HIGHLIGHT,
                NbBundle.getMessage(ToggleSearchHighlightCommand.class, "CTL_ToggleSearchHighlightCommand"),
                EditorKeys.altShift(KeyCode.H), activeDocument, doc -> ActiveDocumentCommand.ALWAYS, doc -> {
                    BooleanProperty highlight = doc.searchHighlightProperty();
                    highlight.set(!highlight.get());
                });
        // Of the active document, and off with none.
        this.selected = activeDocument.flatMap(EditorDocument::searchHighlightProperty).orElse(false);
    }

    /** Whether the matches of the search are highlighted in the active document: what the menu checks. */
    @Override
    public ObservableValue<Boolean> selectedProperty() {
        return selected;
    }
}
