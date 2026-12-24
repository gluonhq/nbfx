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
                javafx.scene.Scene scene = JavaFxTestSupport.themed(new javafx.scene.Scene(room, 1200, 200));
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
                            "test.keys".equals(id) ? new RunnableCommand(id, "Test", own, () -> { }) {
                    @Override
                    public Node getIcon() {
                        return new javafx.scene.shape.Rectangle(16, 16);
                    }
                            } : null)));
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
                    public Node getIcon() {
                        return new javafx.scene.shape.Rectangle(16, 16);
                    }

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
    public void aBarWithNoRoomInItsRowIsInALineBelowUntilThereIsSome() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ToolBar first = bar("first", 4);
            ToolBar second = bar("second", 4);
            ToolBar third = bar("third", 1);
            ToolBar below = bar("below", 1);
            ToolBarContainer container = container(first, second, third, below);
            assertTrue(container.applyArrangement("first,second,third;below"));
            List<String> told = new ArrayList<>();
            container.setOnVisibilityChanged(() -> told.add("visibility"));
            container.setOnArrangementChanged(() -> told.add("arrangement"));
            List<ToolBar> bars = List.of(first, second, third, below);

            lay(container, 1200);
            assertEquals(List.of(0, 0, 0, 1), lines(bars));
            double end = second.getLayoutX();
            double two = container.prefHeight(1200);

            // The second would start past the end of the row, at its end, or with room for less
            // than the menu at its end: in a line below, with the third. The other row is below that.
            for (double width : new double[] {end - 5, end, end + 3}) {
                lay(container, width);
                assertEquals("at " + width, List.of(0, 1, width - second.prefWidth(-1) >= third.minWidth(-1) ? 1 : 2,
                        width - second.prefWidth(-1) >= third.minWidth(-1) ? 2 : 3), lines(bars));
                assertTrue("and as high as they need", container.prefHeight(width) > two);
                for (ToolBar bar : bars) {
                    assertTrue(bar.getId(), bar.isVisible() && bar.getClip() == null && !bar.isDisabled());
                    assertTrue("nothing past the window", bar.getLayoutX() + bar.getWidth() <= width + 0.5);
                    assertTrue("with its menu at least", bar.getWidth() >= bar.minWidth(-1));
                }
            }
            // In a window narrower than a menu, the menu is whole.
            double menu = first.minWidth(-1);
            assertTrue(menu > 4);
            lay(container, menu - 4);
            assertEquals(menu, first.getWidth(), 0.5);
            // Room for its menu: in its row again, with what does not fit in that, and the third below.
            lay(container, end + second.minWidth(-1) + 1);
            assertEquals(List.of(0, 0, 1, 2), lines(bars));
            assertTrue(second.lookup(".tool-bar-overflow-button").isVisible());

            // The rows are as the user arranged them.
            assertEquals("first,second,third;below", container.getArrangement());
            assertEquals("", container.getHiddenToolBarIds());
            assertEquals(List.of(), told);
            lay(container, 1200);
            assertEquals(List.of(0, 0, 0, 1), lines(bars));
            assertEquals(two, container.prefHeight(1200), 0.01);
            return null;
        });
    }

    @Test
    public void whatHoldsTheBarsGivesThemTheHeightOfTheirLines() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ToolBar first = bar("first", 4);
            ToolBar second = bar("second", 4);
            ToolBarContainer container = new ToolBarContainer(first, second);
            javafx.scene.layout.Region center = new javafx.scene.layout.Region();
            // As a window has them: below the menu bar, over the rest.
            javafx.scene.layout.BorderPane window = new javafx.scene.layout.BorderPane(center);
            window.setTop(new javafx.scene.layout.VBox(new javafx.scene.control.MenuBar(), container));
            JavaFxTestSupport.themed(new javafx.scene.Scene(window, 1200, 400));
            window.resize(1200, 400);
            window.applyCss();
            window.layout();
            double one = container.getHeight();
            window.resize(second.getLayoutX(), 400);
            window.layout();
            assertTrue(second.getLayoutY() > 0);
            assertTrue(container.getHeight() > one);
            assertEquals("not over the rest", container.localToScene(0, container.getHeight()).getY(),
                    center.localToScene(0, 0).getY(), 0.5);
            assertTrue(second.getLayoutY() + second.getHeight() <= container.getHeight() + 0.5);
            window.resize(1200, 400);
            window.layout();
            assertEquals(one, container.getHeight(), 0.01);
            return null;
        });
    }

    @Test
    public void aBarThatIsHiddenLeavesNoGapNorDoesARowOfThem() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ToolBar first = bar("first", 2);
            ToolBar second = bar("second", 2);
            ToolBar third = bar("third", 2);
            ToolBar last = bar("last", 2);
            ToolBarContainer container = container(first, second, third, last);
            assertTrue(container.applyArrangement("first,second,third;last"));
            lay(container, 1200);
            double place = second.getLayoutX();
            double both = container.prefHeight(1200);
            second.setVisible(false);
            lay(container, 1200);
            assertEquals("in its place", place, third.getLayoutX(), 0.01);
            // With no room for the third, the hidden one is not counted either.
            lay(container, place);
            assertEquals(List.of(0, 1, 2), lines(List.of(first, third, last)));

            second.setVisible(true);
            first.setVisible(false);
            second.setVisible(false);
            third.setVisible(false);
            lay(container, 1200);
            assertEquals("at the top", first.getParent().getLayoutBounds().getMinY(), last.getLayoutY(), 0.01);
            assertEquals(last.prefHeight(-1), container.prefHeight(1200), 0.01);
            assertTrue(container.prefHeight(1200) < both);
            return null;
        });
    }

    @Test
    public void whileABarIsDraggedTheOthersStayInTheWindowAndADropIsWhatWasSeen() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ToolBar first = bar("first", 4);
            ToolBar second = bar("second", 4);
            ToolBar third = bar("third", 4);
            ToolBarContainer container = container(first, second, third);
            List<ToolBar> bars = List.of(first, second, third);
            lay(container, 1200);
            double height = first.getHeight();
            // Over the place of a new row, the height is at once that of two.
            container.beginDrag(third);
            lay(container, 1200);
            container.dragTo(1, height + 1);
            assertEquals(2 * height + 2, container.prefHeight(1200), 0.01);
            container.endDrag();
            double width = second.getLayoutX() + 3;
            lay(container, width);
            assertEquals(List.of(0, 1, 2), lines(bars));

            // The one with no room in its row is dragged over the first: before it.
            container.beginDrag(third);
            lay(container, width);
            container.dragTo(1, height / 2);
            lay(container, width);
            assertEquals(List.of(1, 2, 0), lines(bars));
            for (ToolBar bar : bars) {
                assertTrue(bar.getId() + " in the window", bar.getLayoutX() + bar.getWidth() <= width + 0.5);
            }
            List<javafx.geometry.Bounds> seen = bars.stream().map(Node::getBoundsInParent).toList();
            assertTrue(container.drop());
            container.endDrag();
            lay(container, width);
            assertEquals("third,first,second", container.getArrangement());
            assertEquals(seen, bars.stream().map(Node::getBoundsInParent).toList());

            // In the second line of a row: before the bar that is there, and after those above.
            container.beginDrag(third);
            lay(container, width);
            container.dragTo(1, height + 2 + height / 2);
            assertTrue(container.drop());
            container.endDrag();
            assertEquals("first,third,second", container.getArrangement());
            assertTrue(container.applyArrangement("third,first,second"));
            lay(container, width);

            // Where a row goes on in the next line no row is started: it would part them.
            container.beginDrag(third);
            lay(container, width);
            container.dragTo(width - 1, height - 1);
            assertTrue(container.drop());
            container.endDrag();
            assertEquals("first,third,second", container.getArrangement());
            // Below the last line, a row of its own.
            lay(container, width);
            container.beginDrag(third);
            lay(container, width);
            container.dragTo(1, 2 * height + 1);
            lay(container, width);
            assertTrue(container.drop());
            container.endDrag();
            assertEquals("first,second;third", container.getArrangement());
            // Let go of elsewhere, nothing changes.
            container.beginDrag(first);
            assertFalse(container.drop());
            container.endDrag();
            assertEquals("first,second;third", container.getArrangement());
            assertTrue(first.isVisible());
            return null;
        });
    }

    private static ToolBarContainer container(ToolBar... bars) {
        ToolBarContainer container = new ToolBarContainer(bars);
        javafx.scene.Scene scene = JavaFxTestSupport.themed(
                new javafx.scene.Scene(new javafx.scene.layout.Pane(container), 1200, 200));
        scene.getStylesheets().add(ShellToolBars.class.getResource("styles.css").toExternalForm());
        container.setManaged(false);
        return container;
    }

    /** The line each of {@code bars} is in, from the top. */
    private static List<Integer> lines(List<ToolBar> bars) {
        List<Double> tops = bars.stream().map(Node::getLayoutY).distinct().sorted().toList();
        return bars.stream().map(bar -> tops.indexOf(bar.getLayoutY())).toList();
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
                }) {
                    @Override
                    public Node getIcon() {
                        return new javafx.scene.shape.Rectangle(16, 16);
                    }
                }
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
