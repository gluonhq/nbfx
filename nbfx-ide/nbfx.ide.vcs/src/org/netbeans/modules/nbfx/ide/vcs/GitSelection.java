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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.LookupListener;

/**
 * What the commands of the Git tool bar are enabled by: whether the selected project is in a
 * working tree, whether there is something there for Diff to compare, and what the repository has
 * for the commands that need it - a branch checked out, a branch it tracks, a remote.
 * <p>
 * The selected project is that of the file selected, or of the editor ({@code ProjectContext}):
 * so the selection is looked at again when that file changes, and when a project is opened or
 * closed, which changes whose the file is. It is looked at again too when a repository is made
 * here ({@link GitInitDialog}), and when a window of the IDE gets the focus: a repository made or
 * removed meanwhile in a terminal is seen then. The repository is read when the selection is in
 * another one, when the IDE gets the focus, when the state of its files changes and after a
 * command is done ({@link GitRepositoryReads}); until it is read, a command is enabled as in any
 * repository, and says what is missing when chosen.
 * <p>
 * The one of the commands ({@link #getDefault()}) lives as long as the IDE, as the provider of
 * the commands does, and what it listens to is never taken back; one made for less,
 * as in a test, is let go of with {@link #dispose()}. The properties change on the JavaFX
 * Application Thread.
 *
 * @since 1.2
 */
final class GitSelection {

    private static final Logger LOG = Logger.getLogger(GitSelection.class.getName());
    private static final GitSelection DEFAULT = new GitSelection(GitRepositoryReads.getDefault());

    private final ReadOnlyBooleanWrapper unversioned = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper nothingToDiff = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper noBranch = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper notTracking = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper noRemote = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper notIgnorable = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyBooleanWrapper notUnignorable = new ReadOnlyBooleanWrapper(true);
    private final GitRepositoryReads reads;
    /** Reads whether what is selected can be ignored or unignored, and tells it on the FX thread. */
    private final Consumer<Consumer<GitIgnore.State>> ignoreReader;
    /** What {@link #notIgnorable} was last asked of, and how many times it was asked; FX thread. */
    private List<FileObject> ignoreOf = List.of();
    private int ignoreReads;
    /** Held: a result that is not is collected, and its listener with it. */
    private final List<Lookup.Result<?>> results = new ArrayList<>();
    private final LookupListener listener = event -> refresh();
    /** Asked while there is no context yet, for the one that comes. */
    private Lookup.Result<ActionContext> contexts;
    private final LookupListener contextCame = event -> listen();
    private ObservableList<OpenProject> projects;
    private final ListChangeListener<OpenProject> projectsListener = change -> refresh();
    private final Runnable statusListener = this::reread;
    /** Stops looking again when a window is focused; FX thread. */
    private Runnable unfocus;
    private boolean listening;
    private volatile boolean disposed;
    /** The working tree last told of; FX thread. */
    private Path tree;

    /** One of its own, for tests, with what reads a repository: the commands have {@link #getDefault()}. */
    GitSelection(GitRepositoryReads reads) {
        this(reads, then -> GitActions.ofTheSelectedProject().readIgnore(then));
    }

    /** As the other, with what reads whether the selection can be ignored. */
    GitSelection(GitRepositoryReads reads, Consumer<Consumer<GitIgnore.State>> ignoreReader) {
        this.reads = reads;
        this.ignoreReader = ignoreReader;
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

    /** True in no working tree, and in one that is known to have no branch checked out: nothing to start a branch from. */
    ReadOnlyBooleanProperty noBranchProperty() {
        listen();
        return noBranch.getReadOnlyProperty();
    }

    /** True in no working tree, and in one whose branch is known to track none: nothing to pull from or push to. */
    ReadOnlyBooleanProperty notTrackingProperty() {
        listen();
        return notTracking.getReadOnlyProperty();
    }

    /** True in no working tree, and in one that is known to have no remote: nothing to fetch from. */
    ReadOnlyBooleanProperty noRemoteProperty() {
        listen();
        return noRemote.getReadOnlyProperty();
    }

    /** True until what is selected is known to be neither kept nor ignored by git: nothing for Ignore. */
    ReadOnlyBooleanProperty notIgnorableProperty() {
        listen();
        return notIgnorable.getReadOnlyProperty();
    }

    /** True until what is selected is known to be ignored: nothing for Unignore. */
    ReadOnlyBooleanProperty notUnignorableProperty() {
        listen();
        return notUnignorable.getReadOnlyProperty();
    }

    /** Looks at the selection again, and reads its repository if it is another one; from any thread. */
    void refresh() {
        look(false);
    }

    /** As {@link #refresh()}, and reads the repository again: it may have changed. From any thread. */
    void reread() {
        look(true);
    }

    private void look(boolean again) {
        try {
            if (Platform.isFxApplicationThread()) {
                lookNow(again);
            } else {
                Platform.runLater(() -> lookNow(again));
            }
        } catch (IllegalStateException noToolkit) {
            // Without JavaFX there is no bar to enable.
        }
    }

    private void lookNow(boolean again) {
        if (disposed) {
            return;
        }
        Path now = GitActions.selectedTree();
        boolean other = !Objects.equals(now, tree);
        tree = now;
        unversioned.set(now == null);
        nothingToDiff.set(!GitActions.hasTargets());
        tell(reads.last(now));
        lookAtIgnore();
        if (now != null && (other || again)) {
            reads.read(now, read -> {
                // Not of what was selected when it was asked for, if that is no longer selected.
                if (!disposed && now.equals(tree)) {
                    tell(read);
                }
            }, failure -> {
                LOG.log(Level.FINE, "Not read, its commands are as of any repository: " + now, failure);
                // What it had when it was last read is not known to hold any more.
                if (!disposed && now.equals(tree)) {
                    tell(null);
                }
            });
        }
    }

    /**
     * As the entries of the menus, which read it when they are shown: here each time the selection
     * is looked at, and of another selection nothing is known until it is read.
     */
    private void lookAtIgnore() {
        List<FileObject> now = GitActions.targets();
        if (!now.equals(ignoreOf)) {
            ignoreOf = now;
            notIgnorable.set(true);
            notUnignorable.set(true);
        }
        int mine = ++ignoreReads;
        if (!now.isEmpty()) {
            ignoreReader.accept(state -> {
                if (!disposed && mine == ignoreReads) {
                    notIgnorable.set(!state.ignorable());
                    notUnignorable.set(!state.unignorable());
                }
            });
        }
    }

    /** Tells the commands of a repository apart by what was read of it; {@code null} when not read. */
    private void tell(GitRepositoryInfo read) {
        GitActions.Able able = GitActions.Able.of(read);
        noBranch.set(tree == null || !able.branch());
        notTracking.set(tree == null || !able.tracking());
        noRemote.set(tree == null || !able.remote());
    }

    /**
     * From the first that asks. The commands are made once, and may be made before there is a
     * context to follow: then it is waited for, and followed from when it comes.
     */
    private synchronized void listen() {
        if (listening || disposed) {
            return;
        }
        ActionContext context = ActionContext.getDefault();
        if (context == null) {
            if (contexts == null) {
                contexts = Lookup.getDefault().lookupResult(ActionContext.class);
                contexts.addLookupListener(contextCame);
                contexts.allItems();
            }
            return;
        }
        listening = true;
        if (contexts != null) {
            contexts.removeLookupListener(contextCame);
            contexts = null;
        }
        for (Class<?> type : List.of(FileObject.class, EditorDocument.class, OpenProject.class)) {
            Lookup.Result<?> result = context.lookupResult(type);
            result.addLookupListener(listener);
            result.allItems();
            results.add(result);
        }
        // Whose the selected file is changes with the projects that are open, and not the file.
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        projects = registry == null ? null : registry.getOpenProjects();
        if (projects != null) {
            projects.addListener(projectsListener);
        }
        GitStatusCache.getDefault().addChangeListener(statusListener);
        try {
            // A repository made or removed outside the IDE, a branch checked out there.
            Platform.runLater(() -> {
                if (!disposed) {
                    unfocus = GitStatusTriggers.whenAWindowIsFocused(this::reread);
                }
            });
        } catch (IllegalStateException noToolkit) {
            // Without JavaFX there is no window to come back to.
        }
        refresh();
    }

    /** Takes back all it listens to, and tells no more. Must run on the JavaFX Application Thread. */
    synchronized void dispose() {
        disposed = true;
        if (contexts != null) {
            contexts.removeLookupListener(contextCame);
            contexts = null;
        }
        results.forEach(result -> result.removeLookupListener(listener));
        results.clear();
        if (projects != null) {
            projects.removeListener(projectsListener);
            projects = null;
        }
        GitStatusCache.getDefault().removeChangeListener(statusListener);
        if (unfocus != null) {
            unfocus.run();
            unfocus = null;
        }
    }
}
