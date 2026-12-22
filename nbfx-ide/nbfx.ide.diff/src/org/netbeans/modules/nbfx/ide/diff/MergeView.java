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

import java.util.List;
import java.util.Objects;
import javafx.scene.Node;
import org.openide.util.NbBundle;

/**
 * Opens a merge in a tab of the editor area: the two sides of a file in conflict above, and
 * below them the file that results as each conflict is taken ({@link MergeSource}).
 */
public final class MergeView {

    private MergeView() {
    }

    /**
     * Opens the merge of {@code source}, or brings its tab to the front when one with the same
     * {@code key} is open: that one shows {@code source} from then on, unless something was
     * chosen in it and not saved, which is kept - and where the file is no longer what those
     * choices were made on ({@link MergeSource#upToDateWith}), the tab says so and offers to
     * read it again. Must run on the JavaFX Application Thread.
     *
     * @param key what the merge is of: a file
     * @param name what the tab is called by, as "name [ Merge ]"
     * @param icon the icon of the tab, or {@code null}
     * @return whether there is an editor area that shows it
     */
    public static boolean open(Object key, String name, Node icon, MergeSource source) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(source, "source");
        // Not the diff of the same file, which may be open beside it.
        Object ofMerge = List.of(MergeView.class, key);
        return DiffView.open(ofMerge, name, icon,
                onDispose -> new DiffDocument(ofMerge, NbBundle.getMessage(MergeView.class, "Merge.title", name),
                        new MergePane(source), onDispose),
                open -> {
                    if (open.content() instanceof MergePane pane) {
                        if (!pane.modifiedProperty().getValue()) {
                            pane.setSource(source);
                        } else if (!pane.source().upToDateWith(source)) {
                            // What was chosen cannot be written over what the file is by now:
                            // kept to be looked at, with the file as it is one click away.
                            pane.outdated(source);
                        }
                    }
                });
    }

    /**
     * Tells the merge with {@code key}, if its tab is open, that there is nothing left to
     * merge - the file has no conflict any more, resolved elsewhere: it says {@code why}, takes
     * no more choices and has nothing to save, so that it closes without asking. Must run on
     * the JavaFX Application Thread.
     *
     * @return whether there was such a tab
     */
    public static boolean over(Object key, String why) {
        DiffDocument open = DiffView.openFor(List.of(MergeView.class, Objects.requireNonNull(key, "key")));
        if (open != null && open.content() instanceof MergePane pane) {
            pane.over(why);
            return true;
        }
        return false;
    }
}
