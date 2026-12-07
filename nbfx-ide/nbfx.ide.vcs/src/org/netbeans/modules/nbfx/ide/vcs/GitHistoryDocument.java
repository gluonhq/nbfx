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

import java.io.File;
import java.util.Objects;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import org.netbeans.api.nbfx.editor.CaretInfo;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

/**
 * The document of a History tab in the editor area: a {@link GitHistoryPane} that the shell treats
 * as it does an editor - a tab with a title, closed and moved like the others - though it is the
 * editor of no file. There is nothing in it to save, undo or paste. It is told apart from other
 * histories by its {@link #scope()}, and opened again with the session from it.
 * <p>
 * It is the history of a file or folder, and says so in its lookup: with its tab active, the
 * project of that is the one selected, and when that project is closed the tab is closed with
 * it, as the editors of the project's files are ({@code ProjectEditorScope}).
 *
 * @since 1.7
 */
final class GitHistoryDocument implements EditorDocument {

    private final GitHistoryView.Scope scope;
    private final String title;
    private final GitHistoryPane pane;
    private final Runnable onClose;
    /** The file or folder as it was asked for, where that is known; else {@code null}. */
    private final File asked;
    private final ReadOnlyBooleanWrapper never = new ReadOnlyBooleanWrapper(this, "never", false);
    private final ObservableValue<CaretInfo> noCaret = new SimpleObjectProperty<>();
    private final ObservableValue<String> noLineSeparator = new SimpleObjectProperty<>();

    GitHistoryDocument(GitHistoryView.Scope scope, String title, GitHistoryPane pane) {
        this(scope, title, pane, () -> { });
    }

    /** As the other, with what to run when the tab is closed. */
    GitHistoryDocument(GitHistoryView.Scope scope, String title, GitHistoryPane pane, Runnable onClose) {
        this(scope, title, pane, null, onClose);
    }

    /**
     * As the other, with the file or folder as it was asked for: the way to it the project it is
     * of may know it by, where the scope has it as the disk does.
     */
    GitHistoryDocument(GitHistoryView.Scope scope, String title, GitHistoryPane pane, File asked, Runnable onClose) {
        this.scope = Objects.requireNonNull(scope);
        this.title = Objects.requireNonNull(title);
        this.pane = Objects.requireNonNull(pane);
        this.asked = asked;
        this.onClose = Objects.requireNonNull(onClose);
    }

    /**
     * The history itself and what it is the history of: with its tab active, the project of that
     * file or folder is still the one selected, and what is done with a file is done with it.
     */
    @Override
    public Lookup getLookup() {
        FileObject subject = subject();
        return subject == null ? Lookups.fixed(this) : Lookups.fixed(this, subject);
    }

    /**
     * What this is the history of, for who asks what is selected: as it was asked for, which is
     * how a project opened through a link to its folder knows its files; else as the disk has
     * it. Once it is deleted, the nearest folder that is still there, up to the root of the
     * repository: the project it was of is still the one the tab is about.
     */
    FileObject subject() {
        if (asked != null && asked.exists()) {
            FileObject known = FileUtil.toFileObject(FileUtil.normalizeFile(asked));
            if (known != null) {
                return known;
            }
        }
        return VcsSubjects.nearest(scope.root(), scope.path());
    }

    /** What this is the history of: opening the history of the same shows this tab again. */
    GitHistoryView.Scope scope() {
        return scope;
    }

    GitHistoryPane pane() {
        return pane;
    }

    /** No file: a history is not the editor of what it is the history of. */
    @Override
    public FileObject getFileObject() {
        return null;
    }

    /**
     * What opens this history again with the session: its scope, and whether it is of a project -
     * one of a project that is not opened again is not restored, as the editors of its files are not.
     */
    @Override
    public SavedDocument getSavedState() {
        return new SavedDocument(GitHistoryView.RESTORER_ID,
                VcsSubjects.saved(scope.saved(), VcsSubjects.inOpenProject(subject())));
    }

    @Override
    public Node getNode() {
        return pane;
    }

    /** The tab is closed: what is being read for the history is given up, and nothing more is. */
    @Override
    public void dispose() {
        try {
            pane.dispose();
        } finally {
            // Whatever closing the pane came to: not kept as the History that is open.
            onClose.run();
        }
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public boolean isModified() {
        return false;
    }

    @Override
    public ReadOnlyBooleanProperty modifiedProperty() {
        return never.getReadOnlyProperty();
    }

    @Override
    public void save() {
        // Nothing to save.
    }

    @Override
    public void undo() {
    }

    @Override
    public void redo() {
    }

    @Override
    public void copy() {
    }

    @Override
    public void cut() {
    }

    @Override
    public void paste() {
    }

    @Override
    public ReadOnlyBooleanProperty canUndoProperty() {
        return never.getReadOnlyProperty();
    }

    @Override
    public ReadOnlyBooleanProperty canRedoProperty() {
        return never.getReadOnlyProperty();
    }

    @Override
    public ReadOnlyBooleanProperty hasSelectionProperty() {
        return never.getReadOnlyProperty();
    }

    @Override
    public ReadOnlyBooleanProperty editableProperty() {
        return never.getReadOnlyProperty();
    }

    @Override
    public ObservableValue<CaretInfo> caretInfoProperty() {
        return noCaret;
    }

    @Override
    public ObservableValue<String> lineSeparatorProperty() {
        return noLineSeparator;
    }

    @Override
    public void setLineSeparator(String separator) {
    }

    @Override
    public void requestFocus() {
        pane.focusRows();
    }
}
