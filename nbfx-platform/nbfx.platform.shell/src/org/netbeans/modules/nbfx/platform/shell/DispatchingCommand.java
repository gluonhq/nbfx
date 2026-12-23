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

import java.util.Objects;

import org.netbeans.api.nbfx.actions.AbstractCommand;
import org.netbeans.api.nbfx.actions.Command;

import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableValue;
import org.openide.util.Lookup;

/**
 * A {@link Command} that dispatches to one of two delegate commands based on where keyboard focus
 * is: a file command when the project tree is focused, or an editor command otherwise. Its display
 * text and accelerator come from the editor command (labels are identical across targets), while its
 * enabled state and action follow whichever target is currently active.
 */
public final class DispatchingCommand extends AbstractCommand {

    private final Command editorCommand;
    private final Command fileCommand;
    private final ObservableValue<Boolean> preferFile;
    private final boolean ownsEditor;
    private final boolean ownsFile;

    public DispatchingCommand(Command editorCommand, Command fileCommand, ObservableValue<Boolean> preferFile) {
        this(editorCommand, fileCommand, preferFile, false, false);
    }

    private DispatchingCommand(Command editorCommand, Command fileCommand,
            ObservableValue<Boolean> preferFile, boolean ownsEditor, boolean ownsFile) {
        super(editorCommand.getId(), editorCommand.getText(), editorCommand.getAccelerator());
        this.editorCommand = Objects.requireNonNull(editorCommand);
        this.fileCommand = Objects.requireNonNull(fileCommand);
        this.preferFile = Objects.requireNonNull(preferFile);
        this.ownsEditor = ownsEditor;
        this.ownsFile = ownsFile;
        bindDisabled(Bindings.createBooleanBinding(
                () -> active().isDisabled(),
                preferFile, editorCommand.disabledProperty(), fileCommand.disabledProperty()));
    }

    private Command active() {
        return Boolean.TRUE.equals(preferFile.getValue()) ? fileCommand : editorCommand;
    }

    @Override
    public void run() {
        active().run();
    }

    @Override
    public boolean scopesToActiveDocument() {
        return editorCommand.scopesToActiveDocument() || fileCommand.scopesToActiveDocument();
    }

    @Override
    public Command forContext(Lookup context) {
        Objects.requireNonNull(context, "context");
        Command editor = editorCommand.forContext(context);
        Command file = fileCommand.forContext(context);
        boolean ownEditor = editor != editorCommand;
        boolean ownFile = file != fileCommand;
        if (!ownEditor && !ownFile) {
            return this;
        }
        return new DispatchingCommand(editor, file, preferFile, ownEditor, ownFile);
    }

    @Override
    public void dispose() {
        if (ownsEditor) {
            editorCommand.dispose();
        }
        if (ownsFile) {
            fileCommand.dispose();
        }
    }
}
