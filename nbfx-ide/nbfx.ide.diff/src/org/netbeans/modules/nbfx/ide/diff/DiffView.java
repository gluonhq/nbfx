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
package org.netbeans.modules.nbfx.ide.diff;

import java.util.logging.Logger;
import java.util.logging.Level;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.scene.Node;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * Opens diff tabs in the editor area: two texts side by side with their differences marked. What
 * the two texts are - a file and its last commit, two revisions - is the caller's; this module
 * knows nothing of version control.
 * <p>
 * The text on the right is edited in the diff when its {@link DiffSource} says so - it is of a
 * file on disk that can be written - as in an editor of that file and sharing its text with them;
 * a block of it, or all of it, can be reverted to the text on the left. Any other text is only
 * shown.
 */
public final class DiffView {

    /**
     * The diffs that are open, by what they are of, from the moment they are asked for until
     * their tab is closed. Read and changed on the JavaFX Application Thread only.
     */
    private static final Map<Object, DiffDocument> OPEN = new HashMap<>();

    private DiffView() {
    }

    /**
     * Shows the differences between {@code left} and {@code right} in a tab titled
     * "{@code name} [ Diff ]". A diff open with the same {@code key} is brought to the front, not
     * opened twice, and shows {@code left} and {@code right} in place of what it showed. Must run on the JavaFX Application Thread.
     *
     * @param key what the diff is of, by {@code equals}: the file, or the file and what it is
     *        compared with
     * @param name the name in the title of the tab, usually the file's
     * @param icon the icon of the tab, or {@code null}
     * @param left the text compared from, shown on the left
     * @param right the text compared to, shown on the right
     */
    public static void open(Object key, String name, Node icon, DiffSource left, DiffSource right) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        open(key, name, icon, onDispose -> {
            DiffPane pane = new DiffPane(left, right);
            // On the tab the last diff was left on.
            DiffSettings.attach(pane);
            return new DiffDocument(key, title(name), pane, onDispose);
        },
                // What it is of by now, not what it was of when it was opened.
                open -> {
                    if (open.content() instanceof DiffPane pane) {
                        pane.setSources(left, right);
                    } else {
                        open.content().refresh();
                    }
                });
    }

    /**
     * Shows the diff of what {@code provider} has in a tab titled "{@code name} [ Diff ]": the ways
     * it can compare as toggles, its files in a table when it lists them, and the two texts of the
     * file selected. A diff open with the same {@code key} is brought to the front and compared
     * again, in the way to compare asked for - or the one it is in, for {@code null}; it keeps the
     * provider it was opened with, and {@code provider} is {@linkplain DiffProvider#dispose()
     * disposed of} at once, unused. Must run on the JavaFX Application Thread.
     *
     * @param key what the diff is of, by {@code equals}: the file or the folder
     * @param name the name in the title of the tab
     * @param icon the icon of the tab, or {@code null}
     * @param provider what differs, and how it can be compared
     * @param mode the way to compare the diff opens in - one of the provider's - or {@code null}
     *        for its first
     */
    public static void open(Object key, String name, Node icon, DiffProvider provider, DiffMode mode) {
        open(key, name, icon, provider, mode, null);
    }

    /**
     * As {@link #open(Object, String, Node, DiffProvider, DiffMode)}, showing at first the diff of
     * the file at {@code location} when the provider has it - as a diff restored from the last
     * session does - not that of its first file. A diff already open stays at the file it shows.
     *
     * @param key what the diff is of, by {@code equals}
     * @param name the name in the title of the tab
     * @param icon the icon of the tab, or {@code null}
     * @param provider what differs, and how it can be compared
     * @param mode the way to compare the diff opens in, or {@code null} for the provider's first
     * @param location the {@link DiffEntry#location() location} of the file to show at first, or
     *        {@code null} for the first
     * @return whether the diff was handed to the editor area, which shows it in a later step:
     *         not when there is no editor area, or one that shows no document it is handed. The
     *         provider is then let go of here, as it is by the diff when its tab is closed
     */
    public static boolean open(Object key, String name, Node icon, DiffProvider provider, DiffMode mode,
            String location) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(provider, "provider");
        ContentManager area = Lookup.getDefault().lookup(ContentManager.class);
        if (area == null || !area.opensDocuments()) {
            // No diff is made of it, with no editor area or one that shows no document it is
            // handed: nobody else would let go of it.
            try {
                provider.dispose();
            } catch (RuntimeException ex) {
                Logger.getLogger(DiffView.class.getName()).log(Level.INFO, "The provider could not be released", ex);
            }
            return false;
        }
        return open(key, name, icon, onDispose -> {
            DiffBrowser browser = new DiffBrowser(provider, mode, location);
            // As the last diff was left: a list or a tree, and the columns.
            DiffSettings.attach(browser);
            return new DiffDocument(key, title(name), browser, onDispose);
        }, open -> {
            // Asked for again, and maybe in another way to compare: that is the one it shows.
            DiffProvider used = null;
            if (open.content() instanceof DiffBrowser browser) {
                browser.show(mode);
                used = browser.provider();
            } else {
                open.content().refresh();
            }
            if (provider != used) {
                // The diff that is open keeps the provider it has; this one was made for nothing.
                try {
                    provider.dispose();
                } catch (RuntimeException ex) {
                    Logger.getLogger(DiffView.class.getName()).log(Level.INFO, "The provider could not be released", ex);
                }
            }
        });
    }

    /**
     * Brings the diff open for {@code key} to the front, after {@code again} had it show what it
     * is of by now, or opens the one {@code factory} makes, given what to run when its tab is
     * closed.
     */
    private static boolean open(Object key, String name, Node icon, Function<Runnable, DiffDocument> factory,
            Consumer<DiffDocument> again) {
        Objects.requireNonNull(key, "key");
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        // None made for an editor area that would leave it unshown, with its editors and its
        // provider held and never let go of.
        if (content == null || !content.opensDocuments()) {
            return false;
        }
        DiffDocument open = OPEN.get(key);
        if (open != null) {
            again.accept(open);
            content.openDocument(open, icon);
            return true;
        }
        DiffDocument document = factory.apply(() -> OPEN.remove(key));
        // Known here from now on, not from when its tab is there: asked for twice in a row, before
        // the editor area has it, a diff is still opened once.
        OPEN.put(key, document);
        try {
            content.openDocument(document, icon);
        } catch (RuntimeException ex) {
            // No tab for it: not the diff to bring to the front when asked for again, and what
            // it holds - its editors, its provider - is released.
            OPEN.remove(key, document);
            try {
                document.dispose();
            } catch (RuntimeException failed) {
                ex.addSuppressed(failed);
            }
            throw ex;
        }
        return true;
    }

    private static String title(String name) {
        return NbBundle.getMessage(DiffView.class, "Diff.title", name);
    }

    /** The diff open for {@code key}, or {@code null}; for tests. */
    static DiffDocument openFor(Object key) {
        return OPEN.get(key);
    }
}
