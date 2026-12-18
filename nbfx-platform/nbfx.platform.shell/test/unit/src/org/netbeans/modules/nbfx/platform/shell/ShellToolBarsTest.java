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

import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ToolBar;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.RunnableCommand;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellCommandResolver;
import org.netbeans.api.nbfx.shell.ShellProfileSpec;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Tool bars follow the chrome profile: excluded bars are absent, a non-movable profile has no
 * leading drag handle, and a bar with no resolvable commands is omitted entirely.
 */
public class ShellToolBarsTest {

    @Test
    public void profileFiltersToolBarsAndDragHandle() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject root = FileUtil.getConfigRoot();
            FileObject folder = createFolder(root, "NbFx/Toolbars/profilebar");
            try {
                createRef(folder, "action.ref", "test.action");

                ShellChromeProfile noHandles = new ShellChromeProfile() {
                    @Override
                    public boolean includeMenu(String menuId) {
                        return true;
                    }

                    @Override
                    public boolean includeMenuItem(String menuId, String itemId) {
                        return true;
                    }

                    @Override
                    public boolean includeToolBar(String toolBarId) {
                        return true;
                    }

                    @Override
                    public boolean movableToolBars() {
                        return false;
                    }
                };
                ShellToolBars bars = new ShellToolBars(new ShellContext(
                        Lookups.fixed(resolver(), noHandles)));
                ToolBar bar = bars.container().getToolBars().get(0);
                assertEquals(1, bar.getItems().size());
                assertTrue(bar.getItems().get(0) instanceof Button);

                ShellChromeProfile excluded = new ShellChromeProfile() {
                    @Override
                    public boolean includeMenu(String menuId) {
                        return true;
                    }

                    @Override
                    public boolean includeMenuItem(String menuId, String itemId) {
                        return true;
                    }

                    @Override
                    public boolean includeToolBar(String toolBarId) {
                        return false;
                    }
                };
                ShellToolBars none = new ShellToolBars(new ShellContext(
                        Lookups.fixed(resolver(), excluded)));
                assertTrue(none.container().getToolBars().isEmpty());
            } finally {
                deleteTree(folder);
            }
            return null;
        });
    }

    @Test
    public void profileFiltersToolBarItems() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject root = FileUtil.getConfigRoot();
            FileObject folder = createFolder(root, "NbFx/Toolbars/filteredbar");
            try {
                createRef(folder, "action.ref", "test.action");

                ShellChromeProfile profile = new ShellChromeProfile() {
                    @Override
                    public boolean includeMenu(String menuId) {
                        return true;
                    }

                    @Override
                    public boolean includeMenuItem(String menuId, String itemId) {
                        return true;
                    }

                    @Override
                    public boolean includeToolBar(String toolBarId) {
                        return true;
                    }

                    @Override
                    public boolean includeToolBarItem(String toolBarId, String itemId) {
                        return !"test.action".equals(itemId);
                    }
                };
                ShellToolBars bars = new ShellToolBars(new ShellContext(
                        Lookups.fixed(resolver(), profile)));
                assertTrue("a bar whose items are all filtered out must be skipped",
                        bars.container().getToolBars().isEmpty());
            } finally {
                deleteTree(folder);
            }
            return null;
        });
    }

    @Test
    public void actionReferenceProfilesFilterToolBarItems() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject folder = createFolder(FileUtil.getConfigRoot(), "NbFx/Toolbars/actionprofilebar");
            try {
                createRef(folder, "any.ref", "test.action");
                createRef(folder, "main.ref", "test.action");
                FileObject other = createData(folder, "other.ref");
                set(other, "actionId", "test.action");
                set(other, "position", 20);
                set(other, "profiles", "presentation");
                ShellProfileSpec profile = new ShellProfileSpec("main", WindowKind.MAIN,
                        Set.of(), null, true);
                ShellToolBars bars = new ShellToolBars(new ShellContext(
                        Lookups.fixed(resolver(), profile)));
                assertEquals(1, bars.container().getToolBars().size());
                assertEquals(3, bars.container().getToolBars().get(0).getItems().size());
            } finally {
                deleteTree(folder);
            }
            return null;
        });
    }

    @Test
    public void emptyToolBarsAreSkipped() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject root = FileUtil.getConfigRoot();
            FileObject empty = createFolder(root, "NbFx/Toolbars/emptybar");
            FileObject full = createFolder(root, "NbFx/Toolbars/fullbar");
            try {
                createRef(full, "action.ref", "test.action");

                ShellToolBars bars = new ShellToolBars(new ShellContext(
                        Lookups.fixed(resolver())));

                assertEquals(1, bars.container().getToolBars().size());
                ToolBar bar = bars.container().getToolBars().get(0);
                assertEquals("fullbar", bar.getId());
                assertEquals(2, bar.getItems().size());
                assertTrue(bar.getItems().get(0).getStyleClass().contains("toolbar-drag-handle"));
                assertTrue(bar.getItems().get(1) instanceof Button);
            } finally {
                deleteTree(empty);
                deleteTree(full);
            }
            return null;
        });
    }

    @Test
    public void inAWindowTooNarrowForABarWhatDoesNotFitIsInItsMenuAndStillReached() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject root = FileUtil.getConfigRoot();
            // A bar of eleven commands, as the Git one is, after a short one.
            FileObject first = createFolder(root, "NbFx/Toolbars/abar");
            FileObject folder = createFolder(root, "NbFx/Toolbars/widebar");
            try {
                createRef(first, "first.ref", "wide.0");
                for (int i = 1; i <= 11; i++) {
                    FileObject ref = createData(folder, String.format("command%02d.ref", i));
                    set(ref, "actionId", "wide." + i);
                    set(ref, "position", i * 10);
                }
                List<String> ran = new ArrayList<>();
                // Each with an icon, as those of a tool bar are: a button of one size, not a text
                // that gives way.
                ShellToolBars bars = new ShellToolBars(new ShellContext(Lookups.fixed((ShellCommandResolver) id ->
                        !id.startsWith("wide.") ? null
                                : new RunnableCommand(id, "Command " + id, null, () -> ran.add(id)) {
                                    @Override
                                    public Node getIcon() {
                                        return new javafx.scene.shape.Rectangle(16, 16);
                                    }
                                })));
                ToolBarContainer container = bars.container();
                ToolBar bar = container.getToolBars().stream()
                        .filter(candidate -> "widebar".equals(candidate.getId())).findFirst().orElseThrow();
                ToolBar before = container.getToolBars().stream()
                        .filter(candidate -> "abar".equals(candidate.getId())).findFirst().orElseThrow();
                List<Node> tools = bar.getItems().stream().filter(Button.class::isInstance).toList();
                assertEquals(11, tools.size());

                javafx.scene.layout.Pane room = new javafx.scene.layout.Pane(container);
                javafx.scene.Scene scene = new javafx.scene.Scene(room, 1200, 200);
                scene.getStylesheets().add(ShellToolBars.class.getResource("styles.css").toExternalForm());
                container.setManaged(false);
                container.resize(1200, 60);
                room.applyCss();
                container.layout();
                container.layout();
                // Wide enough: all of it in the bar, and no menu.
                assertTrue(tools.stream().allMatch(tool -> within(tool, bar) && shown(tool)));
                double whole = bar.getWidth();
                double beforeWidth = before.getWidth();

                // Room for the first bar and for half of this one.
                double narrow = bar.getLayoutX() + whole / 2;
                container.resize(narrow, 60);
                container.layout();
                container.layout();
                assertEquals("the bar before it is whole", beforeWidth, before.getWidth(), 0.5);
                assertEquals("what is left of the row, and nothing past the window",
                        narrow, bar.getLayoutX() + bar.getWidth(), 0.5);
                Node menu = bar.lookup(".tool-bar-overflow-button");
                assertTrue("the menu of the bar", menu != null && menu.isVisible());
                List<Node> inTheBar = tools.stream().filter(tool -> within(tool, bar) && shown(tool)).toList();
                assertFalse("some of it is in the bar still", inTheBar.isEmpty());
                assertTrue("and some is not", inTheBar.size() < tools.size());
                for (Node tool : inTheBar) {
                    assertTrue("what is in the bar is in sight",
                            tool.localToScene(tool.getBoundsInLocal()).getMaxX() <= narrow + 0.5);
                }
                // What is not in the bar is in its menu, and does what it did.
                ((Button) tools.get(tools.size() - 1)).fire();
                assertEquals(List.of("wide.11"), ran);

                // Wide again: all of it back in the bar.
                container.resize(1200, 60);
                container.layout();
                container.layout();
                assertEquals(whole, bar.getWidth(), 0.5);
                assertTrue(tools.stream().allMatch(tool -> within(tool, bar) && shown(tool)));
            } finally {
                deleteTree(first);
                deleteTree(folder);
            }
            return null;
        });
    }

    @Test
    public void aButtonTellsTheKeysTheUserSet() throws InterruptedException {
        org.netbeans.junit.MockServices.setServices(MultiViewTabTest.UserKeys.class);
        try {
            JavaFxTestSupport.onFx(() -> {
                FileObject folder = createFolder(FileUtil.getConfigRoot(), "NbFx/Toolbars/keysbar");
                javafx.scene.input.KeyCombination own = javafx.scene.input.KeyCombination.valueOf("F3");
                javafx.scene.input.KeyCombination set = javafx.scene.input.KeyCombination.valueOf("F8");
                org.netbeans.api.nbfx.actions.KeyMap keys =
                        Lookup.getDefault().lookup(org.netbeans.api.nbfx.actions.KeyMap.class);
                try {
                    createRef(folder, "action.ref", "test.keys");
                    ShellToolBars bars = new ShellToolBars(new ShellContext(Lookups.fixed((ShellCommandResolver) id ->
                            "test.keys".equals(id) ? new RunnableCommand(id, "Test", own, () -> { }) : null)));
                    Button button = (Button) bars.container().getToolBars().stream()
                            .filter(bar -> "keysbar".equals(bar.getId())).findFirst().orElseThrow().getItems().get(1);
                    assertEquals(SourceElement.withKeys("Test", own), button.getTooltip().getText());
                    // Set while the bar is there, and then taken away: told as the mouse comes.
                    keys.setAccelerator("test.keys", set);
                    enter(button);
                    assertEquals(SourceElement.withKeys("Test", set), button.getTooltip().getText());
                    keys.setAccelerator("test.keys", null);
                    enter(button);
                    assertEquals("Test", button.getTooltip().getText());
                } finally {
                    keys.reset("test.keys");
                    deleteTree(folder);
                }
                return null;
            });
        } finally {
            org.netbeans.junit.MockServices.setServices();
        }
    }

    private static void enter(Node node) {
        javafx.event.Event.fireEvent(node, new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_ENTERED,
                1, 1, 1, 1, javafx.scene.input.MouseButton.NONE, 0, false, false, false, false, false, false, false,
                true, false, false, null));
    }

    @Test
    public void aCommandThatTogglesIsAButtonShownAsPressedWhileItIsOn() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            FileObject root = FileUtil.getConfigRoot();
            FileObject folder = createFolder(root, "NbFx/Toolbars/togglebar");
            try {
                createRef(folder, "action.ref", "test.toggle");
                javafx.beans.property.SimpleBooleanProperty on = new javafx.beans.property.SimpleBooleanProperty(true);
                // One that refuses to be turned off while it is locked, as a command may.
                boolean[] locked = {false};
                Command toggle = new RunnableCommand("test.toggle", "Toggle", null, () -> {
                    if (!locked[0]) {
                        on.set(!on.get());
                    }
                }) {
                    @Override
                    public javafx.beans.value.ObservableValue<Boolean> selectedProperty() {
                        return on;
                    }
                };
                ShellToolBars bars = new ShellToolBars(new ShellContext(
                        Lookups.fixed((ShellCommandResolver) id -> "test.toggle".equals(id) ? toggle : null)));
                ToolBar bar = bars.container().getToolBars().stream()
                        .filter(candidate -> "togglebar".equals(candidate.getId())).findFirst().orElseThrow();
                javafx.scene.control.ToggleButton button = (javafx.scene.control.ToggleButton) bar.getItems().get(1);

                assertTrue("on as the command is", button.isSelected());
                // Pressed, it runs the command.
                button.fire();
                assertFalse(on.get());
                assertFalse(button.isSelected());
                // Turned on elsewhere - from the menu - the button follows.
                on.set(true);
                assertTrue(button.isSelected());
                // What the command says, and not what the press made of the button.
                locked[0] = true;
                button.fire();
                assertTrue(on.get());
                assertTrue(button.isSelected());
            } finally {
                deleteTree(folder);
            }
            return null;
        });
    }

    @Test
    public void aBarWithNoRoomInItsRowIsNotShownNorReachedUntilThereIsSome() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ToolBar first = bar("first", 4);
            ToolBar second = bar("second", 4);
            ToolBar third = bar("third", 1);
            ToolBar below = bar("below", 1);
            ToolBarContainer container = new ToolBarContainer(first, second, third, below);
            assertTrue(container.applyArrangement("first,second,third;below"));
            List<String> told = new ArrayList<>();
            container.setOnVisibilityChanged(() -> told.add("visibility"));
            container.setOnArrangementChanged(() -> told.add("arrangement"));
            javafx.scene.layout.Pane room = new javafx.scene.layout.Pane(container);
            javafx.scene.Scene scene = new javafx.scene.Scene(room, 1200, 200);
            scene.getStylesheets().add(ShellToolBars.class.getResource("styles.css").toExternalForm());
            container.setManaged(false);
            List<ToolBar> bars = List.of(first, second, third, below);

            lay(container, 1200);
            assertEquals(List.of(true, true, true, true), bars.stream().map(ShellToolBarsTest::inSight).toList());
            double end = second.getLayoutX();

            // The second starts past the end of the row, at its end, and with room for less than
            // the menu at its end: not there, and with it the third. The other row has its own.
            for (double width : new double[] {end - 5, end, end + 3}) {
                lay(container, width);
                assertEquals("at " + width, List.of(true, false, false, true),
                        bars.stream().map(ShellToolBarsTest::inSight).toList());
                for (Node item : second.getItems()) {
                    assertTrue("out of the way of the keyboard", item.isDisabled());
                }
                for (ToolBar bar : bars) {
                    assertTrue("nothing past the window", bar.getLayoutX() + bar.getWidth() <= width + 0.5);
                }
            }
            // Room for its menu: it is there again, and what does not fit is in that.
            lay(container, end + second.minWidth(-1) + 1);
            assertEquals(List.of(true, true, false, true), bars.stream().map(ShellToolBarsTest::inSight).toList());
            assertTrue(second.lookup(".tool-bar-overflow-button").isVisible());

            // What the user chose to see is as it was, and nothing is kept of it.
            assertTrue(bars.stream().allMatch(Node::isVisible));
            assertEquals("", container.getHiddenToolBarIds());
            assertEquals(List.of(), told);

            // One the user hides while it has no room is hidden when there is some.
            lay(container, end);
            second.setVisible(false);
            lay(container, 1200);
            assertFalse(second.isVisible());
            assertTrue("in the place of the second", inSight(third) && third.getLayoutX() <= end + 0.5);
            second.setVisible(true);
            lay(container, 1200);
            assertEquals(List.of(true, true, true, true), bars.stream().map(ShellToolBarsTest::inSight).toList());
            assertFalse(second.getItems().get(0).isDisabled());
            return null;
        });
    }

    private static ToolBar bar(String id, int buttons) {
        ToolBar bar = new ToolBar();
        bar.setId(id);
        for (int i = 0; i < buttons; i++) {
            bar.getItems().add(new Button(null, new javafx.scene.shape.Rectangle(16, 16)));
        }
        return bar;
    }

    private static void lay(ToolBarContainer container, double width) {
        container.resize(width, 90);
        container.getParent().applyCss();
        container.layout();
        container.layout();
    }

    /** Whether the bar is drawn and takes the mouse and the keyboard. */
    private static boolean inSight(ToolBar bar) {
        return bar.isVisible() && bar.getClip() == null && !bar.isDisabled() && bar.getWidth() > 0;
    }

    private static boolean within(Node node, Node ancestor) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }
        return false;
    }

    private static boolean shown(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }

    private static ShellCommandResolver resolver() {
        return id -> "test.action".equals(id)
                ? new RunnableCommand(id, "Test", null, () -> {
                })
                : null;
    }

    private static void createRef(FileObject folder, String name, String actionId) {
        FileObject file = createData(folder, name);
        set(file, "actionId", actionId);
        set(file, "position", 10);
    }

    private static FileObject createFolder(FileObject parent, String path) {
        try {
            return FileUtil.createFolder(parent, path);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static FileObject createData(FileObject folder, String name) {
        try {
            return FileUtil.createData(folder, name);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void set(FileObject file, String name, Object value) {
        try {
            file.setAttribute(name, value);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void deleteTree(FileObject file) {
        if (file == null) {
            return;
        }
        for (FileObject child : file.getChildren()) {
            deleteTree(child);
        }
        try {
            file.delete();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
