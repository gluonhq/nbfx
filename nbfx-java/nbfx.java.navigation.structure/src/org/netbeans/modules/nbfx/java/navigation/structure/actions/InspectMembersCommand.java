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

import org.netbeans.modules.nbfx.java.model.JavaFiles;
import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;

import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.INSPECT_FILE_MEMBERS;
import static org.netbeans.modules.nbfx.ide.actions.IdeActionIds.INSPECT_MEMBERS;

import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.actions.ContextSensitiveCommand;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.java.navigation.structure.ui.ClassMemberPanel;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;

/**
 * Navigate &#9656; Inspect &#9656; Members (Shift+Shortcut+F12) and Navigate &#9656; Inspect &#9656;
 * File Members (Shortcut+F12): shows in the Navigator the members of the type at the caret of the
 * active Java document, or of the document's main type, and records it in the Inspect Members
 * history. Enabled while the active document is a Java file.
 */
@ActionReference(id = INSPECT_MEMBERS, path = "Menus/Navigate", position = 50, separatorBefore = true)
@ActionReference(id = INSPECT_FILE_MEMBERS, path = "Menus/Navigate", position = 60)
@ActionReference(id = INSPECT_MEMBERS, path = "ContextMenus/Editor/Navigate", position = 50, separatorBefore = true)
final class InspectMembersCommand extends ContextSensitiveCommand {

    static final KeyCombination MEMBERS_SHORTCUT =
            new KeyCodeCombination(KeyCode.F12, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN);
    static final KeyCombination FILE_MEMBERS_SHORTCUT =
            new KeyCodeCombination(KeyCode.F12, KeyCombination.SHORTCUT_DOWN);

    private final boolean atCaret;

    /** @param atCaret the type at the caret ({@code true}) or the file's main type */
    InspectMembersCommand(boolean atCaret) {
        super(atCaret ? IdeActionIds.INSPECT_MEMBERS : IdeActionIds.INSPECT_FILE_MEMBERS,
                NbBundle.getMessage(InspectMembersCommand.class,
                        atCaret ? "CTL_InspectMembersCommand" : "CTL_InspectFileMembersCommand"),
                atCaret ? MEMBERS_SHORTCUT : FILE_MEMBERS_SHORTCUT, EditorDocument.class);
        this.atCaret = atCaret;
    }

    static boolean isJava(EditorDocument document) {
        FileObject file = document == null ? null : document.getFileObject();
        return JavaFiles.isSource(file);
    }

    @Override
    public boolean scopesToActiveDocument() {
        return true;
    }

    @Override
    protected boolean isEnabled(ActionContext context) {
        return isJava(context.lookup(EditorDocument.class));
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
        ClassMemberPanel members = ClassMemberPanel.instance();
        if (!isJava(document) || members == null) {
            return;
        }
        if (atCaret) {
            members.inspectAt(document.getFileObject(), document.getCaretOffset());
        } else {
            members.inspectFile(document.getFileObject());
        }
    }
}
