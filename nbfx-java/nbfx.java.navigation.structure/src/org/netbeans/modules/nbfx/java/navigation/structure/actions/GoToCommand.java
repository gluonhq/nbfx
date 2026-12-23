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
package org.netbeans.modules.nbfx.java.navigation.structure.actions;

import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;

import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.GO_TO_DECLARATION;
import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.GO_TO_IMPLEMENTATION;
import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.GO_TO_SOURCE;
import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.GO_TO_SUPER_IMPLEMENTATION;

import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.actions.ContextSensitiveCommand;
import org.netbeans.api.nbfx.views.MenuRegistration;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.java.navigation.structure.model.GoToResolver;
import org.netbeans.modules.nbfx.java.navigation.structure.ui.GoToOpener;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.openide.util.NbBundle;

/**
 * Navigate &#9656; Go to Source (Shift+Shortcut+B), Go to Declaration (Ctrl+Shift+G), Go to Super
 * Implementation (Shift+Shortcut+P) and Go to Implementation (Alt+Shortcut+B), also in the editor's
 * Navigate context submenu: opens the file declaring what the caret of the active Java document
 * stands for, at its declaration (see {@link GoToResolver.Kind}); Go to Implementation lists the
 * implementations in a popup at the caret first. Enabled while the active document is a Java file.
 * <p>
 * The editor's Navigate submenu is declared here, in the layer, as the Go to commands are the first
 * of its entries; the menu bar's Navigate menu is the shell's.
 */
@MenuRegistration(id = "Navigate", path = "ContextMenus/Editor", displayName = "#MENU_Navigate",
        position = 100, separatorBefore = true)
@ActionReference(id = GO_TO_SOURCE, path = "Menus/Navigate", position = 10)
@ActionReference(id = GO_TO_DECLARATION, path = "Menus/Navigate", position = 20)
@ActionReference(id = GO_TO_SUPER_IMPLEMENTATION, path = "Menus/Navigate", position = 30)
@ActionReference(id = GO_TO_IMPLEMENTATION, path = "Menus/Navigate", position = 40)
@ActionReference(id = GO_TO_SOURCE, path = "ContextMenus/Editor/Navigate", position = 10)
@ActionReference(id = GO_TO_DECLARATION, path = "ContextMenus/Editor/Navigate", position = 20)
@ActionReference(id = GO_TO_SUPER_IMPLEMENTATION, path = "ContextMenus/Editor/Navigate", position = 30)
@ActionReference(id = GO_TO_IMPLEMENTATION, path = "ContextMenus/Editor/Navigate", position = 40)
final class GoToCommand extends ContextSensitiveCommand {

    static final KeyCombination SOURCE_SHORTCUT =
            new KeyCodeCombination(KeyCode.B, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN);
    static final KeyCombination DECLARATION_SHORTCUT =
            new KeyCodeCombination(KeyCode.G, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN);
    static final KeyCombination SUPER_IMPLEMENTATION_SHORTCUT =
            new KeyCodeCombination(KeyCode.P, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN);
    static final KeyCombination IMPLEMENTATION_SHORTCUT =
            new KeyCodeCombination(KeyCode.B, KeyCombination.SHORTCUT_DOWN, KeyCombination.ALT_DOWN);

    private final GoToResolver.Kind kind;

    GoToCommand(GoToResolver.Kind kind) {
        super(idOf(kind), NbBundle.getMessage(GoToCommand.class, textKeyOf(kind)), shortcutOf(kind),
                EditorDocument.class);
        this.kind = kind;
    }

    /** The command id of {@code kind}. */
    static String idOf(GoToResolver.Kind kind) {
        return switch (kind) {
            case SOURCE -> IdeActionIds.GO_TO_SOURCE;
            case DECLARATION -> IdeActionIds.GO_TO_DECLARATION;
            case SUPER_IMPLEMENTATION -> IdeActionIds.GO_TO_SUPER_IMPLEMENTATION;
            case IMPLEMENTATION -> IdeActionIds.GO_TO_IMPLEMENTATION;
        };
    }

    private static String textKeyOf(GoToResolver.Kind kind) {
        return switch (kind) {
            case SOURCE -> "CTL_GoToSourceCommand";
            case DECLARATION -> "CTL_GoToDeclarationCommand";
            case SUPER_IMPLEMENTATION -> "CTL_GoToSuperImplementationCommand";
            case IMPLEMENTATION -> "CTL_GoToImplementationCommand";
        };
    }

    private static KeyCombination shortcutOf(GoToResolver.Kind kind) {
        return switch (kind) {
            case SOURCE -> SOURCE_SHORTCUT;
            case DECLARATION -> DECLARATION_SHORTCUT;
            case SUPER_IMPLEMENTATION -> SUPER_IMPLEMENTATION_SHORTCUT;
            case IMPLEMENTATION -> IMPLEMENTATION_SHORTCUT;
        };
    }

    @Override
    public boolean scopesToActiveDocument() {
        return true;
    }

    @Override
    protected boolean isEnabled(ActionContext context) {
        return InspectMembersCommand.isJava(context.lookup(EditorDocument.class));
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
        if (!InspectMembersCommand.isJava(document)) {
            return;
        }
        if (kind == GoToResolver.Kind.IMPLEMENTATION) {
            GoToOpener.goToImplementation(document.getFileObject(), document.getCaretOffset(),
                    document.getCaretScreenPosition(), getText());
        } else {
            GoToOpener.goTo(kind, document.getFileObject(), document.getCaretOffset(), getText());
        }
    }
}
