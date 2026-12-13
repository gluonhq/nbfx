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
package org.netbeans.modules.nbfx.ide.vcs;

import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.LookupListener;

/**
 * What the commands of the Git tool bar are enabled by: whether the selected project is in a
 * working tree, and whether there is something there for Diff to compare. Told again when the
 * selection changes, and when a repository is made here ({@link GitInitDialog}); one made or
 * removed outside the IDE is seen at the next change of the selection. The properties change on
 * the JavaFX Application Thread.
 *
 * @since 1.2
 */
final class GitSelection {

    private static final GitSelection DEFAULT = new GitSelection();

    private final ReadOnlyBooleanWrapper unversioned = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper nothingToDiff = new ReadOnlyBooleanWrapper(true);
    /** Held: a result that is not is collected, and its listener with it. */
    private final List<Lookup.Result<?>> results = new ArrayList<>();
    private final LookupListener listener = event -> refresh();
    private boolean listening;

    /** One of its own, for tests: the commands have {@link #getDefault()}. */
    GitSelection() {
    }

    static GitSelection getDefault() {
        return DEFAULT;
    }

    /** True while the selected project is in no working tree: what disables a command of a repository. */
    ReadOnlyBooleanProperty unversionedProperty() {
        listen();
        return unversioned.getReadOnlyProperty();
    }

    /** True while there is nothing for Diff to compare. */
    ReadOnlyBooleanProperty nothingToDiffProperty() {
        listen();
        return nothingToDiff.getReadOnlyProperty();
    }

    /** Looks at the selection again; from any thread. */
    void refresh() {
        if (Platform.isFxApplicationThread()) {
            refreshNow();
        } else {
            Platform.runLater(this::refreshNow);
        }
    }

    private void refreshNow() {
        unversioned.set(!GitActions.selectedIsVersioned());
        nothingToDiff.set(GitActions.diffTarget() == null);
    }

    /** From the first that asks: there is no selection to follow before the commands are made. */
    private synchronized void listen() {
        if (listening) {
            return;
        }
        ActionContext context = ActionContext.getDefault();
        if (context == null) {
            return;
        }
        listening = true;
        for (Class<?> type : List.of(FileObject.class, EditorDocument.class)) {
            Lookup.Result<?> result = context.lookupResult(type);
            result.addLookupListener(listener);
            result.allItems();
            results.add(result);
        }
        refresh();
    }
}
