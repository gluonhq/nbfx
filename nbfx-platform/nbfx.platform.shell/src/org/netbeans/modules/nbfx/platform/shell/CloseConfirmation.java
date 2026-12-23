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

import org.netbeans.api.nbfx.editor.EditorDocument;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;

/**
 * Prompts the user before closing editors that have unsaved changes, offering to Save, Discard
 * or Cancel. Used both when closing a single tab and when closing a window with one or more
 * modified files. Saving never fails silently: a save error is surfaced and aborts the close so
 * the user cannot lose data unknowingly.
 */
public final class CloseConfirmation {

    private static final ButtonType SAVE =
            new ButtonType(message("CloseConfirmation.button.save"), ButtonBar.ButtonData.YES);
    private static final ButtonType DISCARD =
            new ButtonType(message("CloseConfirmation.button.discard"), ButtonBar.ButtonData.NO);
    private static final ButtonType CANCEL =
            new ButtonType(message("CloseConfirmation.button.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);

    private CloseConfirmation() {
    }

    /**
     * Confirms closing the given documents.
     *
     * @param documents the documents being closed (unmodified ones are ignored)
     * @return {@code true} if the caller may proceed to close, {@code false} to abort
     */
    public static boolean confirmClose(List<EditorDocument> documents) {
        List<EditorDocument> unsaved = unsavedOf(documents);
        if (unsaved.isEmpty()) {
            return true;
        }

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        ShellDialogSupport.install(alert, message("CloseConfirmation.title"));
        alert.setHeaderText(headerText(unsaved));
        // A locked (non-editable) document cannot be saved
        boolean saveAllowed = saveAllowed(unsaved);
        alert.setContentText(message(saveAllowed
                ? "CloseConfirmation.content" : "CloseConfirmation.content.locked"));
        if (saveAllowed) {
            alert.getButtonTypes().setAll(SAVE, DISCARD, CANCEL);
        } else {
            alert.getButtonTypes().setAll(DISCARD, CANCEL);
        }

        ButtonType choice = alert.showAndWait().orElse(CANCEL);
        if (choice == DISCARD) {
            return true;
        }
        if (choice == SAVE) {
            return saveAll(unsaved);
        }
        return false;
    }

    /**
     * The documents of {@code closing} with unsaved changes that would be lost: one per shared content,
     * and only when no clone of it stays open - closing one of several clones loses nothing, as in
     * NetBeans, where only the last editor of a file asks to save.
     */
    static List<EditorDocument> unsavedOf(List<EditorDocument> closing) {
        List<EditorDocument> unsaved = new ArrayList<>();
        for (EditorDocument document : closing) {
            if (!document.isModified()
                    // Asked of both, as of the clones outside: in whatever order the two are closed.
                    || unsaved.stream().anyMatch(other -> document.sharesContentWith(other)
                            || other.sharesContentWith(document))
                    || hasOpenCloneOutside(document, closing)) {
                continue;
            }
            unsaved.add(document);
        }
        return unsaved;
    }

    private static boolean hasOpenCloneOutside(EditorDocument document, List<EditorDocument> closing) {
        return EditorContexts.documentsSnapshot().stream()
                // Asked of both: a tab that shows the text among others - a diff - knows of the
                // editor of the file, which does not know of it.
                .anyMatch(open -> open != document && !closing.contains(open)
                        && (document.sharesContentWith(open) || open.sharesContentWith(document)));
    }

    /**
     * Whether Save may be offered for the given unsaved documents: a locked (non-editable)
     * document cannot be saved, so Save is only allowed when every document says it can be -
     * which one that accepts edits does, and one that is changed without being typed in too.
     */
    static boolean saveAllowed(List<EditorDocument> unsaved) {
        return unsaved.stream().allMatch(EditorDocument::isSaveable);
    }

    private static String headerText(List<EditorDocument> unsaved) {
        if (unsaved.size() == 1) {
            return message("CloseConfirmation.header.single", unsaved.get(0).getTitle());
        }
        StringBuilder sb = new StringBuilder(message("CloseConfirmation.header.multiple")).append('\n');
        unsaved.forEach(d -> sb.append(message("CloseConfirmation.header.item", d.getTitle())).append('\n'));
        return sb.toString();
    }

    private static boolean saveAll(List<EditorDocument> unsaved) {
        List<String> failures = new ArrayList<>();
        for (EditorDocument document : unsaved) {
            try {
                document.save();
            } catch (IOException ex) {
                failures.add(message("CloseConfirmation.error.item", document.getTitle(), messageOf(ex)));
            }
        }
        if (failures.isEmpty()) {
            return true;
        }
        Alert error = new Alert(Alert.AlertType.ERROR);
        ShellDialogSupport.install(error, message("CloseConfirmation.error.title"));
        error.setHeaderText(message("CloseConfirmation.error.header"));
        error.setContentText(String.join("\n", failures));
        error.showAndWait();
        return false;
    }

    private static String messageOf(Throwable error) {
        String message = error.getMessage();
        return (message == null || message.isBlank()) ? error.toString() : message;
    }

    private static String message(String key, Object... args) {
        return ShellDialogSupport.message(key, args);
    }
}
