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
package org.netbeans.modules.nbfx.ide.workbench;

import org.netbeans.api.nbfx.shell.ShellCommandResolver;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javafx.beans.value.ObservableValue;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.ActionRegistry;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;
import org.netbeans.modules.nbfx.platform.shell.DispatchingCommand;
import org.openide.util.Lookup;
import org.openide.util.lookup.ProxyLookup;

/**
 * Scopes the main window's commands to its own selected editor, independent of which window has
 * focus, and dispatches Cut/Copy/Paste/Undo/Redo to the project tree while it is focused.
 */
final class IdeShellCommandResolver implements ShellCommandResolver {

    private final ActionRegistry registry;
    private final boolean hasWindowScope;
    private final ObservableValue<Boolean> preferFile;
    private final List<Command> scopedSink;
    private final Map<String, Optional<Command>> scoped = new HashMap<>();
    private final ProxyLookup.Controller scopeController = new ProxyLookup.Controller();
    private final ProxyLookup scopeLookup = new ProxyLookup(scopeController);
    private final Set<Command> owned = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Subscription scopeSubscription;

    IdeShellCommandResolver(ObservableValue<EditorDocument> mainScope, ObservableValue<Boolean> preferFile) {
        this(Lookup.getDefault().lookup(ActionRegistry.class), mainScope, preferFile, null);
    }

    IdeShellCommandResolver(ActionRegistry registry, ObservableValue<EditorDocument> mainScope,
            ObservableValue<Boolean> preferFile) {
        this(registry, mainScope, preferFile, null);
    }

    IdeShellCommandResolver(ActionRegistry registry, ObservableValue<EditorDocument> mainScope,
            ObservableValue<Boolean> preferFile, List<Command> scopedSink) {
        this.registry = registry;
        this.hasWindowScope = mainScope != null;
        this.preferFile = preferFile;
        this.scopedSink = scopedSink;
        if (mainScope != null) {
            this.scopeSubscription = mainScope.subscribe(this::updateScope);
            updateScope(mainScope.getValue());
        } else {
            this.scopeSubscription = null;
        }
    }

    private void updateScope(EditorDocument document) {
        List<Lookup> lookups = new java.util.ArrayList<>(2);
        if (document != null) {
            lookups.add(document.getLookup());
        }
        ActionContext global = ActionContext.getDefault();
        if (global != null) {
            lookups.add(global);
        }
        scopeController.setLookups(lookups.toArray(Lookup[]::new));
    }

    @Override
    public Command resolve(String id) {
        if (registry == null) {
            return null;
        }
        boolean absent = !scoped.containsKey(id);
        Command canonical = registry.find(id).orElse(null);
        // Without a window document scope (for example a test fixture without a main pane),
        // keep the canonical command so non-document commands still read the global context.
        // Only document-bound commands see the window document first; focus-driven commands such
        // as Build/Run keep resolving against the global context of the focused view.
        Lookup surfaceContext = canonical != null && canonical.scopesToActiveDocument()
                ? scopeLookup : globalLookup();
        Command scopedCommand = hasWindowScope
                ? scoped.computeIfAbsent(id, key -> registry.resolve(key, surfaceContext)).orElse(null)
                : null;
        if (absent && scopedCommand != null && scopedCommand != canonical) {
            owned.add(scopedCommand);
            if (scopedSink != null) {
                scopedSink.add(scopedCommand);
            }
        }
        Command editor = scopedCommand != null ? scopedCommand : canonical;
        if (editor == null) {
            return null;
        }
        if (preferFile != null) {
            Command file = fileCommandFor(id);
            if (file != null) {
                return new DispatchingCommand(editor, file, preferFile);
            }
        }
        return editor;
    }

    private static Lookup globalLookup() {
        ActionContext global = ActionContext.getDefault();
        return global != null ? global : Lookup.EMPTY;
    }

    /** The registered file-scoped counterpart of {@code commandId}, or {@code null} if none applies. */
    private Command fileCommandFor(String commandId) {
        String fileId = switch (commandId) {
            case ActionIds.CUT -> IdeActionIds.FILE_CUT;
            case ActionIds.COPY -> IdeActionIds.FILE_COPY;
            case ActionIds.PASTE -> IdeActionIds.FILE_PASTE;
            case ActionIds.UNDO -> IdeActionIds.FILE_UNDO;
            case ActionIds.REDO -> IdeActionIds.FILE_REDO;
            case ActionIds.FIND -> IdeActionIds.FILE_FIND;
            default -> null;
        };
        return fileId == null || registry == null ? null : registry.find(fileId).orElse(null);
    }

    @Override
    public void close() {
        if (scopeSubscription != null) {
            scopeSubscription.unsubscribe();
        }
        scopeController.setLookups(new Lookup[0]);
        if (scopedSink == null) {
            owned.forEach(Command::dispose);
        }
        owned.clear();
        scoped.clear();
    }
}
