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
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.netbeans.spi.nbfx.multiview.MultiViewElementRegistration;
import org.openide.util.Lookup;

/**
 * The Source of an editor tab: the element that shows the editor of the tab's document, for the
 * files of every type. It is what a tab with no other element shows by itself; registered, it has
 * its place among the others by position, and its button reads "Source".
 * <p>
 * It shows what the tab has of its document: the editor, or the two of a tab that is split
 * ({@link EditorSplit}). The document is the tab's, not the element's: it is saved, closed and
 * disposed of with the tab.
 */
@MultiViewElementRegistration(mimeType = "", id = SourceElement.ID,
        displayName = "#MultiView.source", position = SourceElement.POSITION)
public final class SourceElement implements MultiViewElement {

    /** The id of the Source among the elements of a tab. */
    public static final String ID = "source";

    /** Where the Source is among the elements: one registered below it comes first, and opens first. */
    public static final int POSITION = 1000;

    private final EditorDocument document;
    private final StackPane holder;

    /**
     * @param context the context of the tab, with its {@link EditorDocument}
     */
    public SourceElement(Lookup context) {
        this.document = Objects.requireNonNull(context.lookup(EditorDocument.class),
                "no document in the context of the tab");
        this.holder = new StackPane(document.getNode());
        holder.getStyleClass().add("multiview-source");
    }

    @Override
    public Node getNode() {
        return holder;
    }

    /** Shows {@code node} for the document: its editor, or the two of a split. */
    void present(Node node) {
        holder.getChildren().setAll(node);
    }

    @Override
    public void requestFocus() {
        document.requestFocus();
    }
}
