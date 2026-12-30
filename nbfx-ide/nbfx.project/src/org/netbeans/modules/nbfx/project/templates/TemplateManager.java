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
package org.netbeans.modules.nbfx.project.templates;

import java.io.File;
import java.io.IOException;
import java.util.Optional;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TextInputDialog;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Window;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The Template Manager, Tools &gt; Templates: the dialog NetBeans has to add templates of
 * one's own and to change the ones that are there. It holds the window it was opened from,
 * and closes when a template is opened in the editor, as the one of NetBeans does: a manager
 * left open beside the editor went behind the window as the editor took the focus, and came
 * back over it at the next click.
 */
public final class TemplateManager {

    private static final int WIDTH = 560;
    private static final int HEIGHT = 460;
    /** The manager that is open, so that there is one. */
    private static Dialog<ButtonType> shown;

    private TemplateManager() {
    }

    /** Shows the Template Manager, or the one that is open. Must run on the JavaFX thread. */
    public static void show() {
        if (shown != null && shown.isShowing()) {
            Window window = shown.getDialogPane().getScene().getWindow();
            if (window instanceof javafx.stage.Stage stage) {
                stage.toFront();
            }
            window.requestFocus();
            return;
        }
        Window owner = Window.getWindows().stream().filter(Window::isFocused).findFirst().orElse(null);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(message("TemplateManager.title"));
        dialog.setResizable(true);
        if (owner != null) {
            dialog.initOwner(owner);
            dialog.initModality(Modality.WINDOW_MODAL);
        }
        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setPrefSize(WIDTH, HEIGHT);
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        pane.setContent(new TemplateManagerPane(new TemplateStore(), new Asking(dialog), file -> {
            if (content != null && file != null) {
                // Closed first: the editor is of the window the manager holds.
                dialog.close();
                content.openFile(file, null);
            }
        }).getComponent());
        dialog.setOnHidden(event -> shown = null);
        shown = dialog;
        dialog.show();
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(TemplateManager.class, key, arguments);
    }

    /** Asks the user with the dialogs of JavaFX, owned by the manager. */
    private record Asking(Dialog<ButtonType> manager) implements TemplateManagerPane.Prompts {

        private Window window() {
            return manager.getDialogPane().getScene().getWindow();
        }

        @Override
        public Optional<String> name(String title, String initial) {
            TextInputDialog dialog = new TextInputDialog(initial);
            dialog.initOwner(window());
            dialog.setTitle(title);
            dialog.setHeaderText(null);
            dialog.setContentText(message("TemplateManager.name"));
            return dialog.showAndWait().map(String::trim).filter(name -> !name.isEmpty());
        }

        @Override
        public boolean confirm(String question) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION, question, ButtonType.OK, ButtonType.CANCEL);
            alert.initOwner(window());
            alert.setTitle(message("TemplateManager.title"));
            alert.setHeaderText(null);
            return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
        }

        @Override
        public Optional<FileObject> file() {
            FileChooser chooser = new FileChooser();
            chooser.setTitle(message("TemplateManager.add.title"));
            File chosen = chooser.showOpenDialog(window());
            return Optional.ofNullable(chosen == null ? null : FileUtil.toFileObject(FileUtil.normalizeFile(chosen)));
        }

        @Override
        public void failed(String what, IOException why) {
            String reason = why.getLocalizedMessage() == null ? why.toString() : why.getLocalizedMessage();
            ErrorReporter.report(message("TemplateManager.title"), message("TemplateManager.failed", what), reason);
        }
    }
}
