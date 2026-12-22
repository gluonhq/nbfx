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
import java.util.List;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.netbeans.spi.nbfx.multiview.MultiViewElementRegistration;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The History of a file as one of the views of its editor tab, beside its Source: the commits
 * that changed the file, over the diff of the one selected with the file as it is now - or with
 * what the commit changed of it - as NetBeans' History of an editor. Not the summary of Show
 * History, nor the files of each commit: those are of a folder or a project, in a tab of its own.
 * Registered for the files of every type, after the Source.
 * <p>
 * Nothing is read until the History is first shown. A file in no working tree has no history to
 * show, and says so; it is looked for again each time the view is shown, as the folder may have
 * become a repository meanwhile.
 *
 * @since 1.11
 */
@MultiViewElementRegistration(mimeType = "", id = GitHistoryElement.ID,
        displayName = "#Git.history.element", position = GitHistoryElement.POSITION)
public final class GitHistoryElement implements MultiViewElement {

    /** The id of the History among the elements of a tab. */
    public static final String ID = "git-history";

    /** Where the History is among the elements: far after the Source, as in NetBeans. */
    public static final int POSITION = 1_000_000;

    /** The commit to select in the History of a file, once it is shown: see {@link #show}. */
    private static final java.util.Map<FileObject, String> WANTED = new java.util.HashMap<>();
    /** Those there are; let go of with their tabs. */
    private static final java.util.Set<GitHistoryElement> LIVE =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private final FileObject file;
    private final StackPane holder = new StackPane();
    private final Label none = new Label(NbBundle.getMessage(GitHistoryElement.class, "Git.history.element.none"));
    private GitHistoryView.History history;
    private boolean closed;
    /** Whether the file was looked for in a working tree: until then a History may still come of it. */
    private boolean looked;
    private Node toolBar;
    /** When the file was last changed on disk, as the History last saw it. */
    private long seen;

    /**
     * @param context the context of the tab, with the {@link FileObject} it shows
     */
    public GitHistoryElement(Lookup context) {
        this.file = context.lookup(FileObject.class);
        holder.getStyleClass().add("git-history-element");
        none.getStyleClass().add("git-history-none");
        holder.getChildren().add(none);
        LIVE.add(this);
    }

    /**
     * Shows the History of {@code file} in its tab, with the commit {@code id} selected once
     * its commits are found; in a tab of its own, as it opens, where the tab of the file cannot
     * show it. The tab answers once its History is there, so that is when it is selected. Must run on the JavaFX Application Thread.
     */
    static void show(FileObject file, String id) {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        if (file == null || content == null) {
            GitHistoryView.show(file);
            return;
        }
        WANTED.put(file, id);
        content.openElement(file, ID, shown -> {
            if (shown) {
                // One that was shown already is not told that it is: asked here.
                List.copyOf(LIVE).forEach(GitHistoryElement::selectWanted);
                // Kept for a History that is not read yet, which selects it as it is: a tab may
                // answer before its element is told that it is shown. Of a file in no working
                // tree there is no History to select it in, and it is not kept for one.
                if (LIVE.stream().noneMatch(element -> file.equals(element.file) && !element.looked
                        && !element.closed)) {
                    WANTED.remove(file);
                }
            } else {
                WANTED.remove(file);
                GitHistoryView.show(file);
            }
        });
    }

    /** Selects the commit asked for with {@link #show}, if this is the History of its file and has one. */
    private void selectWanted() {
        if (history != null && file != null && WANTED.containsKey(file)) {
            history.pane().select(WANTED.remove(file));
        }
    }

    @Override
    public Node getNode() {
        return holder;
    }

    /**
     * The bar of the history - what steps through the diff, reverts and refreshes it, the
     * filter and what is compared with - beside the buttons of the tab; none while the file is
     * in no working tree.
     */
    @Override
    public Node getToolBar() {
        return toolBar;
    }

    /** The history shown, or {@code null} while the file is in no working tree; for tests. */
    GitHistoryPane pane() {
        return history == null ? null : history.pane();
    }

    @Override
    public void componentOpened() {
        read();
    }

    /** Come back to: a history is shown as it is by now, and one there was none of is looked for again. */
    @Override
    public void componentShowing() {
        if (history == null) {
            read();
        } else {
            history.shownAgain();
            // Saved from the Source meanwhile: the diff with the file as it is now is read again.
            long now = stamp();
            if (now != seen) {
                seen = now;
                history.pane().currentChanged();
            }
        }
    }

    /**
     * What tells the file on disk from what it was: when it was last changed, and its size, for
     * a change made in the same instant - by a program that writes as it is asked.
     */
    private long stamp() {
        File onDisk = file == null ? null : FileUtil.toFile(file);
        return onDisk == null ? 0 : onDisk.lastModified() * 31 + onDisk.length();
    }

    @Override
    public void componentClosed() {
        closed = true;
        if (history != null) {
            GitHistoryView.History shown = history;
            history = null;
            toolBar = null;
            holder.getChildren().setAll(none);
            shown.close();
        }
    }

    @Override
    public void requestFocus() {
        if (history != null) {
            history.pane().focusRows();
        } else {
            holder.requestFocus();
        }
    }

    /** Shows the history of the file, once it is in a working tree. */
    private void read() {
        if (closed || history != null) {
            return;
        }
        looked = true;
        File onDisk = file == null ? null : FileUtil.toFile(file);
        GitHistoryView.Scope scope = onDisk == null ? null : GitHistoryView.scopeOf(onDisk, null);
        if (scope == null) {
            // No History to select a commit in.
            WANTED.remove(file);
            return;
        }
        seen = stamp();
        history = GitHistoryView.history(scope, true);
        toolBar = history.pane().takeToolBar();
        holder.getChildren().setAll(history.pane());
        // Asked for before this was there to be asked.
        selectWanted();
    }
}
