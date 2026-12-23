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
package org.netbeans.modules.nbfx.ide.usages.actions;

import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;

import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.actions.ContextSensitiveCommand;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.ide.usages.model.UsagesModel;
import org.netbeans.modules.nbfx.ide.usages.query.UsagesQuery;
import org.netbeans.modules.nbfx.ide.usages.ui.UsagesViewProvider;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;

/**
 * Edit ▸ Find Usages (Ctrl+F7): finds the usages of the element at the caret of the active
 * document, then shows them in a new tab of the Usages view. Enabled while a usages provider
 * handles the active file. Its code editor context menu entry
 * ({@code NbFx/ContextMenus/Editor/findUsages.ref}) is registered here.
 */
@ActionReference(id = IdeActionIds.FIND_USAGES, path = "ContextMenus/Editor", position = 140, separatorBefore = true)
final class FindUsagesCommand extends ContextSensitiveCommand {

    private static final Logger LOG = Logger.getLogger(FindUsagesCommand.class.getName());
    static final KeyCombination SHORTCUT = new KeyCodeCombination(KeyCode.F7, KeyCombination.CONTROL_DOWN);

    private final UsagesModel model;

    FindUsagesCommand(UsagesModel model) {
        super(IdeActionIds.FIND_USAGES, NbBundle.getMessage(FindUsagesCommand.class, "CTL_FindUsagesCommand"),
                SHORTCUT, EditorDocument.class);
        this.model = model;
    }

    /** Whether a usages provider handles {@code document}'s file. */
    private boolean isSearchable(EditorDocument document) {
        FileObject file = document == null ? null : document.getFileObject();
        return model.handles(file);
    }

    @Override
    public boolean scopesToActiveDocument() {
        return true;
    }

    @Override
    protected boolean isEnabled(ActionContext context) {
        return isSearchable(context.lookup(EditorDocument.class));
    }

    @Override
    public void run() {
        ActionContext context = context();
        if (context != null) {
            run(context);
        }
    }

    @Override
    protected void run(ActionContext context) {
        EditorDocument document = context.lookup(EditorDocument.class);
        if (!isSearchable(document)) {
            return;
        }
        FileObject file = document.getFileObject();
        show(model.findUsages(file, document.getCaretOffset()),
                NbBundle.getMessage(FindUsagesCommand.class, "ERR_NoElementAtCaret"));
    }

    /**
     * Shows the query {@code pending} resolves to in the Usages view, or reports why there is none:
     * {@code noTarget} when nothing searchable was found, the failure otherwise.
     */
    static void show(CompletableFuture<UsagesQuery> pending, String noTarget) {
        pending.whenComplete((query, failure) -> Platform.runLater(() -> onResolved(query, failure, noTarget)));
    }

    private static void onResolved(UsagesQuery query, Throwable failure, String noTarget) {
        if (failure != null) {
            LOG.log(Level.WARNING, "Find Usages failed", failure);
            ErrorReporter.report(NbBundle.getMessage(FindUsagesCommand.class, "CTL_FindUsagesCommand"),
                    NbBundle.getMessage(FindUsagesCommand.class, "ERR_FindUsages"), null, failure);
            return;
        }
        if (query == null) {
            ErrorReporter.report(NbBundle.getMessage(FindUsagesCommand.class, "CTL_FindUsagesCommand"), null, noTarget);
            return;
        }
        UsagesViewProvider view = UsagesViewProvider.instance();
        if (view != null) {
            view.show(query);
        }
    }
}
