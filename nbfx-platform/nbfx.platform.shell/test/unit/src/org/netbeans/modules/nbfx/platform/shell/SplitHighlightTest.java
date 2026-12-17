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

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.modules.nbfx.platform.editor.EditorServiceImpl;
import org.netbeans.modules.nbfx.platform.editor.codearea.search.SearchHistory;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.netbeans.spi.nbfx.multiview.MultiViewDescription;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The highlight of the search in a tab that is split, with the editors of the editor module:
 * toggled while the clone - the second half - has the keyboard, from the bar of the Source and
 * as the command of the menu does it, it is toggled in both halves, and the button of the bar
 * says so. The highlight is one setting for every editor; the bar is bound to the document of
 * the tab, and the menu acts on the half with the keyboard.
 */
public class SplitHighlightTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    @After
    public void hide() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void toggledWithTheCloneOfASplitFocusedTheHighlightIsThatOfBothHalvesFromTheBarAndFromTheMenu()
            throws Exception {
        File onDisk = temp.newFile("Split.txt");
        Files.writeString(onDisk.toPath(), "one two one\n");
        org.openide.filesystems.LocalFileSystem disk = new org.openide.filesystems.LocalFileSystem();
        disk.setRootDirectory(onDisk.getParentFile());
        FileObject file = disk.findResource(onDisk.getName());
        JavaFxTestSupport.onFx(() -> {
            SearchHistory history = SearchHistory.getDefault();
            boolean was = history.getOptions().highlight();
            EditorDocument document = new EditorServiceImpl().createDocument(file);
            Tab tab = new Tab();
            try {
                NbfxTabPane.setDocument(tab, document);
                MultiViewTab.install(tab, document, List.of(description(SourceElement.ID, SourceElement::new),
                        description("other", context -> () -> new Label("other"))), null);
                Parent host = (Parent) tab.getContent();
                Stage stage = new Stage();
                stage.setScene(new Scene(host, 800, 400));
                stage.show();
                EditorSplit.split(tab, Orientation.VERTICAL);
                host.applyCss();
                host.layout();
                ToggleButton highlight = host.lookupAll(".multiview-tool-button").stream()
                        .filter(ToggleButton.class::isInstance).map(ToggleButton.class::cast)
                        .findFirst().orElseThrow();
                assertEquals(was, highlight.isSelected());

                // The clone has the keyboard: it is the half acted on.
                focus(half(tab, 0));
                assertSame(document, EditorSplit.focusedDocumentOf(tab));
                focus(half(tab, 1));
                EditorDocument clone = EditorSplit.focusedDocumentOf(tab);
                assertNotSame(document, clone);
                assertTrue(document.sharesContentWith(clone));
                assertSame("the clone has the keyboard", clone, EditorSplit.focusedDocumentOf(tab));

                // From the bar.
                highlight.fire();
                assertEquals(!was, highlight.isSelected());
                assertEquals("in the half with the keyboard", !was, clone.searchHighlightProperty().get());
                assertEquals("and in the other", !was, document.searchHighlightProperty().get());
                assertEquals(!was, history.getOptions().highlight());
                assertSame("the keyboard stays where it was", clone, EditorSplit.focusedDocumentOf(tab));

                // From the menu, as its command does: of the document that is acted on.
                EditorDocument acted = EditorSplit.focusedDocumentOf(tab);
                acted.searchHighlightProperty().set(!acted.searchHighlightProperty().get());
                assertEquals(was, clone.searchHighlightProperty().get());
                assertEquals(was, document.searchHighlightProperty().get());
                assertEquals("the button of the bar says so", was, highlight.isSelected());

                // And once more from each, back in the first half.
                focus(half(tab, 0));
                assertSame(document, EditorSplit.focusedDocumentOf(tab));
                highlight.fire();
                assertEquals(!was, clone.searchHighlightProperty().get());
                document.searchHighlightProperty().set(was);
                assertEquals(was, clone.searchHighlightProperty().get());
                assertEquals(was, highlight.isSelected());
            } finally {
                history.setOptions(history.getOptions().withHighlight(was));
                EditorSplit.clear(tab);
                document.dispose();
            }
            return null;
        });
    }

    /** The first or the second half of the split of {@code tab}. */
    private static Node half(Tab tab, int index) {
        Node split = tab.getContent().lookup(".nbfx-editor-split-pane");
        return ((javafx.scene.control.SplitPane) split).getItems().get(index);
    }

    /** Gives the keyboard to {@code half}: to the text itself, where it goes in it. */
    private static void focus(Node half) {
        Node text = half.lookupAll("*").stream()
                .filter(jfx.incubator.scene.control.richtext.CodeArea.class::isInstance).findFirst().orElseThrow();
        text.requestFocus();
        assertTrue("the keyboard is in the text of that half", text.isFocused());
    }

    private static MultiViewDescription description(String id,
            java.util.function.Function<Lookup, MultiViewElement> factory) {
        return new MultiViewDescription() {
            @Override
            public String getId() {
                return id;
            }

            @Override
            public String getDisplayName() {
                return id;
            }

            @Override
            public MultiViewElement createElement(Lookup context) {
                return factory.apply(context);
            }
        };
    }
}
