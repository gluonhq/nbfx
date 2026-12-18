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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Where the keyboard goes when a view is asked for, and which pane says that it is the active one
 * when its window is focused again.
 */
public class PaneFocusTest {

    /** Two panes side by side in a window, each showing its only view: a list under a tool bar. */
    private static final class Window {

        final NbfxTabPane first = new NbfxTabPane(PaneRole.NAVIGATOR);
        final NbfxTabPane second = new NbfxTabPane(PaneRole.DOCKED);
        final ListView<String> firstList = new ListView<>();
        final ListView<String> secondList = new ListView<>();
        final TextField field = new TextField();
        final Stage stage = new Stage();

        Window() {
            first.getTabs().add(new Tab("First", new VBox(new ToolBar(new Button("Refresh")), firstList)));
            second.getTabs().add(new Tab("Second", new VBox(new ToolBar(new Button("Refresh")), secondList)));
            // And what is in no pane: a field of a tool bar.
            stage.setScene(new Scene(new VBox(field, new HBox(first, second)), 600, 300));
            stage.show();
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
        }

        /**
         * The window loses the focus, as to the menu bar of macOS or to another application, and
         * its scene keeps its focus owner. Told as its peer tells it: the window of a test is not
         * left for another one that is shown, nor by being hidden.
         */
        void leave() {
            com.sun.javafx.stage.WindowHelper.setFocused(stage, false);
        }

        /** And is focused again, with the focus owner its scene has by then. */
        void comeBack() {
            com.sun.javafx.stage.WindowHelper.setFocused(stage, true);
        }

        void close() {
            stage.hide();
            NbfxTabPane.unregister(first);
            NbfxTabPane.unregister(second);
        }
    }

    @Test
    public void theKeyboardGoesToWhatAViewShowsAndNotToItsPane() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            // What the view is for, and not what comes first in it.
            TreeView<String> tree = new TreeView<>();
            assertSame(tree, NbfxTabPane.keyboardTargetOf(new VBox(new ToolBar(new Button("Refresh"), new TextField()),
                    new Pane(tree))));
            ListView<String> list = new ListView<>();
            assertSame(list, NbfxTabPane.keyboardTargetOf(new VBox(new Label("Found"), list, new Button("Close"))));
            // With no tree, table, list or text: the first thing that takes the keyboard.
            TextField field = new TextField();
            assertSame(field, NbfxTabPane.keyboardTargetOf(new VBox(new Label("Find"), field, new Button("Next"))));
            // Not what is out of sight, nor what cannot be used.
            TreeView<String> hidden = new TreeView<>();
            hidden.setVisible(false);
            Button disabled = new Button("Not now");
            disabled.setDisable(true);
            Button close = new Button("Close");
            assertSame(close, NbfxTabPane.keyboardTargetOf(new VBox(hidden, disabled, close)));
            // And nothing in a view that only shows: the pane takes it then.
            assertNull(NbfxTabPane.keyboardTargetOf(new VBox(new Label("Nothing to show"))));
        });

        Window window = JavaFxTestSupport.onFx(Window::new);
        try {
            JavaFxTestSupport.onFx(() -> {
                window.firstList.requestFocus();
                NbfxTabPane.focusDocument(window.second.getTabs().get(0));
            });
            JavaFxTestSupport.onFx(() -> { });
            JavaFxTestSupport.onFx(() -> {
                assertSame("its list, one Tab nearer than its pane", window.secondList,
                        window.stage.getScene().getFocusOwner());
                assertSame(window.second, NbfxTabPane.componentPane());
            });
        } finally {
            JavaFxTestSupport.onFx(window::close);
        }
    }

    @Test
    public void aPaneDoesNotTakeTheKeyboardBackFromWhatGotItMeanwhile() throws Exception {
        Window window = JavaFxTestSupport.onFx(Window::new);
        try {
            // Views that take the keyboard themselves: a pane passes it on to them in a later turn.
            JavaFxTestSupport.onFx(() -> {
                window.first.getTabs().get(0).setContent(window.firstList);
                window.second.getTabs().get(0).setContent(window.secondList);
                window.stage.getScene().getRoot().applyCss();
                window.stage.getScene().getRoot().layout();
            });
            for (Node other : List.of(window.secondList, window.field)) {
                JavaFxTestSupport.onFx(() -> {
                    window.first.requestFocus();
                    other.requestFocus();
                });
                settle();
                JavaFxTestSupport.onFx(() -> assertSame(other, window.stage.getScene().getFocusOwner()));
            }
            // With nobody else asking, it is passed on.
            JavaFxTestSupport.onFx(window.first::requestFocus);
            settle();
            JavaFxTestSupport.onFx(() -> assertSame(window.firstList, window.stage.getScene().getFocusOwner()));

            // And of two views asked for, the last one has it.
            JavaFxTestSupport.onFx(() -> {
                window.field.requestFocus();
                NbfxTabPane.focusDocument(window.first.getTabs().get(0));
                NbfxTabPane.focusDocument(window.second.getTabs().get(0));
            });
            settle();
            JavaFxTestSupport.onFx(() -> assertSame(window.secondList, window.stage.getScene().getFocusOwner()));
        } finally {
            JavaFxTestSupport.onFx(window::close);
        }
    }

    /** Lets what was left for later turns of the JavaFX thread run. */
    private static void settle() throws InterruptedException {
        for (int i = 0; i < 4; i++) {
            JavaFxTestSupport.onFx(() -> { });
        }
    }

    @Test
    public void aViewAskedForWhileItsWindowIsNotFocusedKeepsTheKeyboardWhenTheWindowIsFocusedAgain() throws Exception {
        Window window = JavaFxTestSupport.onFx(Window::new);
        List<TabPane> told = new ArrayList<>();
        Consumer<TabPane> listener = told::add;
        try {
            JavaFxTestSupport.onFx(() -> {
                window.firstList.requestFocus();
                assertSame(window.first, NbfxTabPane.componentPane());
                // The menu bar of macOS, a dialog, another application: the window is left.
                window.leave();
            });
            JavaFxTestSupport.onFx(() -> { });
            assertFalse(JavaFxTestSupport.onFx(window.stage::isFocused));

            // The other view is asked for meanwhile, as from the Window menu.
            JavaFxTestSupport.onFx(() -> NbfxTabPane.focusDocument(window.second.getTabs().get(0)));
            JavaFxTestSupport.onFx(() -> { });
            JavaFxTestSupport.onFx(() -> {
                assertSame(window.secondList, window.stage.getScene().getFocusOwner());
                NbfxTabPane.addActivePaneListener(listener);
                window.comeBack();
            });
            JavaFxTestSupport.onFx(() -> { });
            JavaFxTestSupport.onFx(() -> { });
            JavaFxTestSupport.onFx(() -> {
                assertTrue(window.stage.isFocused());
                // The pane that had the keyboard before does not take it back.
                assertSame(window.secondList, window.stage.getScene().getFocusOwner());
                assertTrue(window.second.isFocusWithin());
                // And the one that has it is the only one to say that it is the active one: not
                // every pane of the window, with the last of them left as the one.
                assertFalse(told.isEmpty());
                assertFalse("the pane that lost it says nothing", told.contains(window.first));
                assertSame(window.second, NbfxTabPane.componentPane());
            });
        } finally {
            NbfxTabPane.removeActivePaneListener(listener);
            JavaFxTestSupport.onFx(window::close);
        }
    }

    @Test
    public void aWindowFocusedAgainLeavesTheKeyboardWhereItIsAndOnePaneSpeaksForIt() throws Exception {
        Window window = JavaFxTestSupport.onFx(Window::new);
        List<TabPane> told = new ArrayList<>();
        Consumer<TabPane> listener = told::add;
        try {
            // In the first pane, which is not the last one made.
            leaveAndComeBack(window, window.firstList, told, listener);
            JavaFxTestSupport.onFx(() -> {
                assertSame(window.firstList, window.stage.getScene().getFocusOwner());
                assertEquals("it alone", List.of(window.first), told.stream().distinct().toList());
                assertSame(window.first, NbfxTabPane.componentPane());
            });

            // In no pane: a field of a tool bar keeps it, and the pane that had it last speaks.
            told.clear();
            leaveAndComeBack(window, window.field, told, listener);
            JavaFxTestSupport.onFx(() -> {
                assertSame("not taken by a pane", window.field, window.stage.getScene().getFocusOwner());
                assertEquals(List.of(window.first), told.stream().distinct().toList());
            });
        } finally {
            NbfxTabPane.removeActivePaneListener(listener);
            JavaFxTestSupport.onFx(window::close);
        }
    }

    /** Focuses {@code node}, leaves the window for another one and comes back; {@code told} has who spoke then. */
    private static void leaveAndComeBack(Window window, Node node, List<TabPane> told, Consumer<TabPane> listener)
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            node.requestFocus();
            assertSame(node, window.stage.getScene().getFocusOwner());
            window.leave();
        });
        JavaFxTestSupport.onFx(() -> { });
        assertFalse(JavaFxTestSupport.onFx(window.stage::isFocused));
        JavaFxTestSupport.onFx(() -> {
            told.clear();
            NbfxTabPane.addActivePaneListener(listener);
            window.comeBack();
        });
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> { });
        NbfxTabPane.removeActivePaneListener(listener);
        assertTrue(JavaFxTestSupport.onFx(window.stage::isFocused));
    }
}
