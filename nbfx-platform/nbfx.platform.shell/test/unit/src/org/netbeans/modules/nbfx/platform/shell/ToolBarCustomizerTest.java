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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.prefs.Preferences;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToolBar;
import javafx.scene.control.TreeItem;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.ActionRegistry;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.RunnableCommand;
import org.netbeans.api.nbfx.views.DynamicMenu;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Customize Toolbars: what is offered, what is done with it, and the bars that come of it. */
public class ToolBarCustomizerTest {

    private final SimpleBooleanProperty on = new SimpleBooleanProperty(true);
    private final List<String> ran = new ArrayList<>();
    private final Registry registry = new Registry();
    private final Preferences preferences = Preferences.userRoot().node("nbfx-test-bars-" + System.nanoTime());

    /** The commands that are registered, in their order. */
    private static final class Registry implements ActionRegistry {

        private final Map<String, Command> commands = new LinkedHashMap<>();

        @Override
        public void register(Command command) {
            commands.put(command.getId(), command);
        }

        @Override
        public Optional<Command> find(String id) {
            return Optional.ofNullable(commands.get(id));
        }

        @Override
        public Collection<Command> getCommands() {
            return commands.values();
        }

        @Override
        public Optional<Command> createScoped(String id, ObservableValue<EditorDocument> activeDocument) {
            return Optional.empty();
        }
    }

    private static ImageView icon(int size) {
        return new ImageView(new WritableImage(size, size));
    }

    private class Plain extends RunnableCommand {

        Plain(String id, String text) {
            super(id, text, null, () -> ran.add(id));
        }

        @Override
        public Node getIcon() {
            return icon(64);
        }
    }

    @Before
    public void register() throws Exception {
        ref("NbFx/Toolbars/onebar", "t.cut", 10, false);
        ref("NbFx/Toolbars/onebar", "t.copy", 20, false);
        ref("NbFx/Toolbars/onebar", "t.paste", 30, true);
        ref("NbFx/Toolbars/twobar", "t.run", 10, false);
        ref("NbFx/Menus/TestMenu", "t.copy", 10, false);
        ref("NbFx/Menus/TestMenu/Deep", "t.deep", 10, false);
        registry.register(new Plain("t.cut", "Cut"));
        registry.register(new Plain("t.copy", "Copy"));
        registry.register(new Plain("t.paste", "Paste"));
        registry.register(new Plain("t.run", "Run"));
        registry.register(new Plain("t.deep", "Deep"));
        registry.register(new Plain("t.file.cut", "Cut"));
        registry.register(new Plain("t.zoom", "Zoom"));
        registry.register(new Plain("t.nameless", " "));
        registry.register(new Plain("t.small", "Small") {
            @Override
            public Node getIcon() {
                return icon(16);
            }
        });
        registry.register(new Plain("t.noicon", "No Icon") {
            @Override
            public Node getIcon() {
                return null;
            }
        });
        registry.register(new Plain("t.stash", "Stash") {
            @Override
            public String getCategory() {
                return "Git";
            }
        });
        registry.register(new Plain("t.toggle", "Toggle") {
            @Override
            public ObservableValue<Boolean> selectedProperty() {
                return on;
            }
        });
    }

    @After
    public void cleanUp() throws Exception {
        for (String folder : List.of("NbFx/Toolbars/onebar", "NbFx/Toolbars/twobar", "NbFx/Menus/TestMenu")) {
            FileUtil.getConfigFile(folder).delete();
        }
        preferences.removeNode();
    }

    private static void ref(String folder, String id, int position, boolean separator) throws Exception {
        FileObject file = FileUtil.createFolder(FileUtil.getConfigRoot(), folder).createData(id, "ref");
        file.setAttribute("actionId", id);
        file.setAttribute("position", position);
        file.setAttribute("separatorBefore", separator);
    }

    private ShellContext context(Object... more) {
        List<Object> all = new ArrayList<>(List.of(more));
        all.add(registry);
        return new ShellContext(Lookups.fixed(all.toArray()));
    }

    @Test
    public void allThatHaveANameAndAnIconAreOfferedByTheirCategory() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ToolBarCustomizer customizer = customizer(new ShellToolBars(context()));
            Map<String, List<String>> shown = shown(customizer);
            assertEquals("of the menu, also of a menu in it", List.of("Copy", "Deep"), shown.get("TestMenu"));
            assertEquals("of the bar, when in no menu", List.of("Cut", "Paste"), shown.get("onebar"));
            assertEquals("as it says", List.of("Stash"), shown.get("Git"));
            assertEquals("the rest, also one with the name of another", List.of("Cut", "Small", "Toggle", "Zoom"),
                    shown.get("Other"));
            assertEquals("told apart by what it is", List.of("t.cut", "t.file.cut"),
                    customizer.commands.getRoot().getChildren().stream().flatMap(one -> one.getChildren().stream())
                            .map(one -> customizer.told(one.getValue())).filter(java.util.Objects::nonNull).toList());
            assertFalse(customizer.resetAll.isDisabled());
            assertFalse("closed at first", customizer.commands.getRoot().getChildren().getFirst().isExpanded());
            assertFalse(customizer.notFound.isVisible());
            assertEquals("the last", "Other", List.copyOf(shown.keySet()).getLast());

            customizer.search.setText(" CO");
            assertEquals(Map.of("TestMenu", List.of("Copy")), shown(customizer));
            assertTrue(customizer.commands.getRoot().getChildren().getFirst().isExpanded());
            customizer.search.setText("no such");
            assertEquals(Map.of(), shown(customizer));
            assertTrue(customizer.notFound.isVisible());

            // One the user opened is open when the commands are shown again, and the others are not.
            customizer.search.setText("");
            assertFalse(customizer.notFound.isVisible());
            List<TreeItem<ToolBarCustomizer.Entry>> categories = customizer.commands.getRoot().getChildren();
            assertFalse(categories.getFirst().isExpanded());
            categories.getLast().setExpanded(true);
            customizer.search.setText("co");
            customizer.search.setText("");
            categories = customizer.commands.getRoot().getChildren();
            assertTrue(categories.getLast().isExpanded());
            assertFalse(categories.getFirst().isExpanded());
            categories.getLast().setExpanded(false);
            customizer.search.setText("co");
            customizer.search.setText("");
            assertFalse(customizer.commands.getRoot().getChildren().getLast().isExpanded());
            return null;
        });
    }

    @Test
    public void theBarsChangeAsItIsUsedAndAreThatWayTheNextTimeWhenItIsAgreedTo() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            new AppState(preferences).initToolbars(bars.container());
            ToolBar one = bar(bars, "onebar");
            Node handle = one.getItems().getFirst();
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(one));

            ToolBarCustomizer customizer = customizer(bars);
            choose(customizer, "Cut");
            assertTrue("it is there already", customizer.add.isDisabled());
            customizer.items.getSelectionModel().select(0);
            customizer.remove.fire();
            assertFalse("and now it is not", customizer.add.isDisabled());
            choose(customizer, "Toggle");
            customizer.items.getSelectionModel().select(0);
            assertTrue(customizer.up.isDisabled());
            customizer.add.fire();
            customizer.down.fire();
            customizer.down.fire();
            assertTrue("the last", customizer.down.isDisabled());
            customizer.up.fire();
            customizer.items.getSelectionModel().clearSelection();
            customizer.separator.fire();
            choose(customizer, "Zoom");
            customizer.add.fire();
            assertEquals(List.of("t.copy", "|", "t.toggle", "t.paste", "|", "t.zoom"), customizer.items.getItems());
            assertEquals("at once", List.of("Copy", "|", "Toggle", "Paste", "|", "Zoom"), texts(one));
            assertEquals("not kept yet", null, preferences.node("toolbars.items").get("onebar", null));

            customizer.close(true);
            assertEquals(List.of("Copy", "|", "Toggle", "Paste", "|", "Zoom"), texts(one));
            assertSame("with its handle", handle, one.getItems().getFirst());
            assertEquals("the other as it was", List.of("Run"), texts(bar(bars, "twobar")));
            ToggleButton toggle = (ToggleButton) one.getItems().get(3);
            assertTrue(toggle.isSelected());
            on.set(false);
            assertFalse(toggle.isSelected());
            toggle.fire();
            assertEquals(List.of("t.toggle"), ran);
            assertEquals("Toggle", toggle.getTooltip().getText());

            ShellToolBars next = new ShellToolBars(context());
            new AppState(preferences).initToolbars(next.container());
            assertEquals(texts(one), texts(bar(next, "onebar")));

            customizer = customizer(next);
            customizer.resetAll.fire();
            customizer.close(true);
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(next, "onebar")));
            assertEquals(null, preferences.node("toolbars.items").get("onebar", null));
            return null;
        });
    }

    @Test
    public void resetIsOfTheBarThatIsShown() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            ToolBarCustomizer customizer = customizer(bars);
            customizer.items.getSelectionModel().select(0);
            customizer.remove.fire();
            customizer.bars.getSelectionModel().select(1);
            customizer.items.getSelectionModel().select(0);
            customizer.remove.fire();
            assertEquals(List.of(), customizer.items.getItems());
            customizer.reset.fire();
            assertEquals(List.of("t.run"), customizer.items.getItems());
            customizer.close(true);
            assertEquals(List.of("Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            assertEquals(List.of("Run"), texts(bar(bars, "twobar")));
            return null;
        });
    }

    @Test
    public void resetAlsoLetsGoOfWhatIsNotThereNow() throws Exception {
        preferences.node("toolbars.items").put("twobar", "t.run\n\nt.run\nt.gone");
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            new AppState(preferences).initToolbars(bars.container());
            ToolBarCustomizer customizer = customizer(bars);
            customizer.close(true);
            assertEquals("not changed, and left alone", "t.run\n\nt.run\nt.gone",
                    preferences.node("toolbars.items").get("twobar", null));
            customizer = customizer(bars);
            customizer.resetAll.fire();
            customizer.close(true);
            assertEquals(null, preferences.node("toolbars.items").get("twobar", null));
            return null;
        });
    }

    @Test
    public void aBarWithNothingOnItTakesNoPlaceAndCanBeGivenSomethingAgain() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            ToolBarContainer container = bars.container();
            new javafx.scene.Scene(new javafx.scene.layout.Pane(container), 1200, 200);
            container.setManaged(false);
            ToolBar one = bar(bars, "onebar");
            ToolBar two = bar(bars, "twobar");
            lay(container);
            double at = one.getLayoutX();
            assertTrue(two.getLayoutX() > at);

            container.items().set("onebar", List.of());
            lay(container);
            assertEquals(List.of(), one.getItems());
            assertEquals(at, two.getLayoutX(), 0.01);
            assertEquals(0, one.getWidth(), 0);
            assertTrue("the user did not hide it", one.isVisible());
            assertEquals("", container.getHiddenToolBarIds());

            container.items().set("onebar", List.of("t.zoom"));
            lay(container);
            assertEquals(List.of("Zoom"), texts(one));
            assertTrue(one.getItems().getFirst().getStyleClass().contains("toolbar-drag-handle"));
            assertTrue(two.getLayoutX() > at);
            return null;
        });
    }

    private static void lay(ToolBarContainer container) {
        container.resize(1200, 90);
        container.getParent().applyCss();
        container.layout();
    }

    @Test
    public void aCommandWithNoIconIsOnNoBar() throws Exception {
        ref("NbFx/Toolbars/onebar", "t.noicon", 40, false);
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            bars.container().items().set("onebar", List.of("t.noicon", "t.copy"));
            assertEquals(List.of("Copy"), texts(bar(bars, "onebar")));
            return null;
        });
    }

    @Test
    public void theIconsAreSmallWhenAskedForInEveryWindowAndTheNextTime() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            new AppState(preferences).initToolbars(bars.container());
            bars.container().items().set("onebar", List.of("t.copy", "t.small"));
            ShellToolBars other = new ShellToolBars(context(), bars.container());
            assertEquals("one drawn small is not made larger", List.of(24.0, 16.0), sizes(bars));

            small(bars.container()).setSelected(true);
            assertEquals(List.of(16.0, 16.0), sizes(bars));
            assertEquals(List.of(16.0, 16.0), sizes(other));
            ShellToolBars next = new ShellToolBars(context());
            new AppState(preferences).initToolbars(next.container());
            assertEquals(List.of(16.0, 16.0), sizes(next));

            other.dispose();
            small(bars.container()).setSelected(false);
            assertEquals(List.of(24.0, 16.0), sizes(bars));
            assertEquals("closed", List.of(16.0, 16.0), sizes(other));
            return null;
        });
    }

    @Test
    public void aLargerIconOfTheShellIsTakenForOneDrawnSmall() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            org.netbeans.api.nbfx.shell.ShellIconProvider shell = (id, size) -> "t.small".equals(id) ? icon(64) : null;
            ShellToolBars bars = new ShellToolBars(context(shell));
            bars.container().items().set("onebar", List.of("t.small"));
            assertEquals(List.of(24.0), sizes(bars));
            return null;
        });
    }

    private static void click(Node node) {
        for (javafx.event.EventType<javafx.scene.input.MouseEvent> type : List.of(
                javafx.scene.input.MouseEvent.MOUSE_ENTERED, javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                javafx.scene.input.MouseEvent.MOUSE_RELEASED)) {
            javafx.event.Event.fireEvent(node, new javafx.scene.input.MouseEvent(type, 1, 1, 1, 1,
                    javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                    type == javafx.scene.input.MouseEvent.MOUSE_PRESSED, false, false, true, false, true, null));
        }
    }

    private static CheckMenuItem small(ToolBarContainer container) {
        return (CheckMenuItem) container.createMenu().getItems().stream()
                .filter(item -> "Small Toolbar Icons".equals(item.getText())).findFirst().orElseThrow();
    }

    private static List<Double> sizes(ShellToolBars bars) {
        return bar(bars, "onebar").getItems().stream().filter(ButtonBase.class::isInstance)
                .map(item -> ((ImageView) ((ButtonBase) item).getGraphic()).getFitWidth()).toList();
    }

    @Test
    public void theMenuOfTheBarsIsThatOfTheViewMenuAndIsOfTheMainWindow() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            ShellToolBars other = new ShellToolBars(context(), bars.container());
            List<MenuItem> items = other.container().createMenu().getItems();
            List<String> expected = new ArrayList<>(bars.container().getToolBars().stream()
                    .map(ToolBar::getAccessibleText).toList());
            expected.addAll(java.util.Arrays.asList(null, "Small Toolbar Icons", null, "Reset Toolbar Layout", "Customize..."));
            assertEquals(expected, items.stream().map(MenuItem::getText).toList());
            assertEquals(expected, menu(bars));

            CheckMenuItem first = (CheckMenuItem) items.getFirst();
            assertTrue(first.isSelected());
            first.setSelected(false);
            assertFalse(bars.container().getToolBars().getFirst().isVisible());
            items.get(items.size() - 2).fire();
            assertTrue(first.isSelected());
            return null;
        });
    }

    @Test
    public void theMenuIsShownWhereTheMouseAsksForItOnABar() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(new javafx.scene.Scene(new javafx.scene.layout.VBox(bars.container()), 600, 100));
            stage.show();
            try {
                Node button = bar(bars, "onebar").getItems().get(1);
                for (int i = 0; i < 2; i++) {
                    javafx.event.Event.fireEvent(button, new javafx.scene.input.ContextMenuEvent(
                            javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED, 1, 1, 50, 50, false, null));
                    assertEquals("one at a time", 1, javafx.stage.Window.getWindows().stream()
                            .filter(window -> window instanceof javafx.scene.control.ContextMenu && window.isShowing())
                            .count());
                }
                // A click on the bars hides it, and does nothing else: the next one is of the button.
                click(button);
                assertTrue(javafx.stage.Window.getWindows().stream()
                        .noneMatch(javafx.scene.control.ContextMenu.class::isInstance));
                assertEquals(List.of(), ran);
                click(button);
                assertEquals(List.of("t.cut"), ran);
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    @Test
    public void theBarsOfAnotherWindowFollowButForWhatItLeavesOut() throws Exception {
        ShellChromeProfile reduced = new ShellChromeProfile() {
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
                return "onebar".equals(toolBarId);
            }

            @Override
            public boolean includeToolBarItem(String toolBarId, String itemId) {
                return "t.copy".equals(itemId);
            }

            @Override
            public boolean movableToolBars() {
                return false;
            }
        };
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars main = new ShellToolBars(context());
            main.container().items().set("onebar", List.of("t.zoom", "t.paste", "t.copy"));
            ShellToolBars other = new ShellToolBars(context(reduced), main.container());
            assertEquals("one the user put there, and not what it leaves out of what is registered",
                    List.of("Zoom", "Copy"), texts(bar(other, "onebar")));
            main.container().items().set("onebar", List.of("t.copy", "t.deep"));
            assertEquals(List.of("Copy", "Deep"), texts(bar(other, "onebar")));
            other.dispose();
            main.container().items().reset("onebar");
            assertEquals("closed", List.of("Copy", "Deep"), texts(bar(other, "onebar")));
            return null;
        });
    }

    @Test
    public void aProductKeepsABarAsItIsAndItsCommandsToItself() throws Exception {
        boolean[] any = {true};
        ShellChromeProfile product = new ShellChromeProfile() {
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
                return !"t.zoom".equals(itemId);
            }

            @Override
            public boolean customizableToolBar(String toolBarId) {
                return any[0] && "onebar".equals(toolBarId);
            }
        };
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context(product));
            assertEquals(List.of("Run"), texts(bar(bars, "twobar")));
            ToolBarCustomizer customizer = new ToolBarCustomizer(context(product),
                    new ToolBarEdit(bars.container()));
            assertEquals(List.of("onebar"), customizer.bars.getItems().stream().map(ToolBarItems.Bar::id).toList());
            assertEquals(List.of("Cut", "Small", "Toggle"), shown(customizer).get("Other"));
            assertEquals("of the bar that stays as it is", List.of("Run"), shown(customizer).get("twobar"));
            assertTrue(menu(bars).contains("Customize..."));
            customizer.close(false);
            any[0] = false;
            assertFalse(menu(new ShellToolBars(context(product))).contains("Customize..."));
            return null;
        });
    }

    private int keys(String node) {
        try {
            return preferences.node(node).keys().length;
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }
    }

    /** The bars in a window, laid out. */
    /** A profile with the bars, those that can be customized and the commands that the three tell. */
    private static ShellChromeProfile profile(java.util.function.Predicate<String> bars,
            java.util.function.Predicate<String> customizable, java.util.function.Predicate<String> commands) {
        return new ShellChromeProfile() {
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
                return bars.test(toolBarId);
            }

            @Override
            public boolean includeToolBarItem(String toolBarId, String itemId) {
                return commands.test(itemId);
            }

            @Override
            public boolean customizableToolBar(String toolBarId) {
                return customizable.test(toolBarId);
            }
        };
    }

    private static javafx.scene.input.MouseEvent dragDetected(javafx.geometry.Point2D at,
            javafx.scene.input.MouseButton button, boolean primaryDown) {
        return new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.DRAG_DETECTED, at.getX(), at.getY(),
                0, 0, button, 1, false, false, false, false, primaryDown, false, false, false, false, false, null);
    }

    @Test
    public void aDragIsOfTheButtonUnderTheMouseWhileThePrimaryButtonIsDownWhateverTheEventIsToldOf()
            throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ToolBarEdit edit = new ToolBarEdit(bars.container());
            javafx.geometry.Point2D at = at(bars, "onebar", 1, 0);
            ToolBarEdit.Place second = new ToolBarEdit.Place("onebar", 1);
            assertEquals("as told from a move of the mouse", second,
                    edit.dragged(dragDetected(at, javafx.scene.input.MouseButton.NONE, true)));
            assertEquals(second, edit.dragged(dragDetected(at, javafx.scene.input.MouseButton.PRIMARY, false)));
            assertEquals("with another button", null,
                    edit.dragged(dragDetected(at, javafx.scene.input.MouseButton.SECONDARY, false)));
            assertEquals("of no button", null, edit.dragged(dragDetected(new javafx.geometry.Point2D(at.getX(), -40),
                    javafx.scene.input.MouseButton.NONE, true)));
            edit.close(false);
            return null;
        });
    }

    @Test
    public void aBarOfTheUsersOwnHasInAnotherWindowOnlyWhatThatWindowHas() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars main = new ShellToolBars(context());
            String own = main.container().items().create("Mine");
            main.container().items().set(own, List.of("t.zoom", "t.copy"));
            main.container().items().set("onebar", List.of("t.zoom", "t.copy"));
            ShellToolBars other = new ShellToolBars(context(profile(bar -> true, bar -> true, "t.copy"::equals)),
                    main.container());
            assertEquals("nothing is registered for it: all on it is asked for", List.of("Copy"),
                    texts(bar(other, own)));
            assertEquals("of a registered one, what the user put there", List.of("Zoom", "Copy"),
                    texts(bar(other, "onebar")));
            other.dispose();
            return null;
        });
    }

    @Test
    public void withNoBarLeftTheDialogHasNoneChosenAndAnotherCanBeMade() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellChromeProfile none = profile(bar -> false, bar -> false, id -> true);
            ShellToolBars bars = new ShellToolBars(context(none));
            DynamicMenu view = new ViewMenuFactory().create(Lookups.fixed(bars.container()));
            assertEquals("no bars, no menu of them", List.of(), view.items());
            String id = bars.container().items().create("Mine");
            assertEquals("one that comes later is in it", "Mine",
                    ((Menu) view.items().getFirst()).getItems().getFirst().getText());

            ToolBarCustomizer customizer = new ToolBarCustomizer(context(none), new ToolBarEdit(bars.container()));
            assertEquals(id, customizer.bars.getValue().id());
            customizer.delete.fire();
            assertEquals(null, customizer.bars.getValue());
            assertEquals(List.of(), customizer.items.getItems());
            assertEquals(List.of(), view.items());
            assertEquals("no bar to offer a command for", Map.of(), shown(customizer));
            assertTrue(customizer.notFound.isVisible());
            assertEquals("No toolbar selected", customizer.notFound.getText());
            assertEquals("No toolbar selected", customizer.commands.getAccessibleHelp());
            assertEquals("No toolbar selected", customizer.search.getAccessibleHelp());
            for (javafx.scene.control.Button button : List.of(customizer.add, customizer.separator, customizer.reset,
                    customizer.resetAll, customizer.rename, customizer.delete)) {
                assertTrue(button.getText(), button.isDisabled());
            }
            assertFalse(customizer.create.isDisabled());
            customizer.nameAsker = name -> "Again";
            customizer.create.fire();
            assertEquals("Again", customizer.bars.getValue().name());
            assertFalse("offered for it", shown(customizer).isEmpty());
            assertFalse(customizer.notFound.isVisible());
            assertEquals(null, customizer.search.getAccessibleHelp());
            customizer.close(false);
            view.dispose();
            return null;
        });
    }

    @Test
    public void aMenuOfTheBarsThatIsHiddenOrFilledAgainIsToldNoMore() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = new ShellToolBars(context());
            ToolBar first = bars.container().getToolBars().getFirst();
            DynamicMenu dynamic = new ViewMenuFactory().create(Lookups.fixed(bars.container()));
            Menu view = (Menu) dynamic.items().getFirst();
            CheckMenuItem before = (CheckMenuItem) view.getItems().getFirst();
            bars.container().items().create("Mine");
            CheckMenuItem after = (CheckMenuItem) view.getItems().getFirst();
            assertFalse("filled again", before == after);
            before.setSelected(false);
            assertTrue("the one of before is let go of", first.isVisible());
            after.setSelected(false);
            assertFalse(first.isVisible());
            dynamic.dispose();
            after.setSelected(true);
            assertFalse("disposed of", first.isVisible());

            javafx.scene.control.ContextMenu menu = bars.container().createMenu();
            CheckMenuItem shown = (CheckMenuItem) menu.getItems().getFirst();
            shown.setSelected(true);
            assertTrue(first.isVisible());
            menu.getOnHidden().handle(null);
            shown.setSelected(false);
            assertTrue("hidden", first.isVisible());
            return null;
        });
    }

    @Test
    public void takenBackABarThatWasDoneAwayWithIsWhereItWasAlsoWhenTheBarsAreReset() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            String first = bars.container().items().create("First");
            bars.container().items().create("Second");
            List<String> order = bars.container().defaultOrder();
            ToolBarCustomizer customizer = customizer(bars);
            customizer.bars.setValue(customizer.bars.getItems().stream().filter(bar -> first.equals(bar.id()))
                    .findFirst().orElseThrow());
            customizer.delete.fire();
            assertFalse(bars.container().defaultOrder().contains(first));
            customizer.close(false);
            assertEquals(order, bars.container().defaultOrder());
            bars.container().resetArrangement();
            assertEquals(String.join(",", order), bars.container().getArrangement());
            return null;
        });
    }

    @Test
    public void anEmptyBarTakesNoPlaceAlsoAloneInItsRow() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ToolBarContainer container = bars.container();
            assertTrue(container.applyArrangement("twobar;" + container.getToolBars().stream().map(ToolBar::getId)
                    .filter(id -> !"twobar".equals(id)).collect(java.util.stream.Collectors.joining(","))));
            lay(container);
            ToolBar two = bar(bars, "twobar");
            assertTrue(two.getWidth() > 0);
            container.items().set("twobar", List.of());
            lay(container);
            assertEquals(0, two.getWidth(), 0);
            assertEquals(0, two.getHeight(), 0);
            return null;
        });
    }

    @Test
    public void anIconThatIsADrawingIsMadeSmallAsAWholeAndACategoryWithNoNameIsNone() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            Command drawn = new Plain("t.drawn", "Drawn") {
                @Override
                public Node getIcon() {
                    return new javafx.scene.shape.Rectangle(24, 24);
                }

                @Override
                public String getCategory() {
                    return " ";
                }
            };
            assertEquals(24, ShellToolBars.icon(context(), drawn, 24).getLayoutBounds().getWidth(), 0.01);
            Node small = ShellToolBars.icon(context(), drawn, 16);
            assertEquals(16, small.getLayoutBounds().getWidth(), 0.01);
            assertEquals(16, small.getLayoutBounds().getHeight(), 0.01);

            registry.register(drawn);
            ToolBarCustomizer customizer = customizer(new ShellToolBars(context()));
            assertTrue(shown(customizer).get("Other").contains("Drawn"));
            assertFalse(shown(customizer).containsKey(" "));
            customizer.close(false);
            return null;
        });
    }

    @Test
    public void afterTheEndOfARowAndBetweenTwoBarsIsTheEndOfTheBarBeforeAndNotOffTheBars() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ToolBarEdit edit = new ToolBarEdit(bars.container());
            pick(bars, edit, "onebar", 0);
            double row = at(bars, "twobar", 0, 0).getY();
            assertSame(bar(bars, "twobar"), bars.container().barAt(1190, row));
            assertTrue(edit.over(1190, row) && edit.drop());
            assertEquals(List.of("Run", "Cut"), texts(bar(bars, "twobar")));
            assertEquals(List.of("Copy", "|", "Paste"), texts(bar(bars, "onebar")));

            pick(bars, edit, "twobar", 0);
            lay(bars.container());
            assertTrue(edit.over(bar(bars, "twobar").getLayoutX() - 1, row) && edit.drop());
            assertEquals(List.of("Copy", "|", "Paste", "Run"), texts(bar(bars, "onebar")));
            assertEquals(List.of("Cut"), texts(bar(bars, "twobar")));
            edit.close(false);
            return null;
        });
    }

    @Test
    public void askedForInADetachedWindowTheDialogIsOfTheMainOneWhoseBarsItChanges() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(bars.container().getScene());
            // Of a profile that would have nothing customized: it is not its bars that are.
            ShellToolBars other = new ShellToolBars(context(profile(bar -> true, bar -> false, id -> true)),
                    bars.container());
            javafx.stage.Stage detached = new javafx.stage.Stage();
            detached.setScene(new javafx.scene.Scene(new javafx.scene.layout.Pane(other.container()), 600, 200));
            stage.show();
            detached.show();
            detached.requestFocus();
            try {
                other.container().createMenu().getItems().getLast().fire();
                assertEquals("of the main window", 1, dialogs(stage).size());
                assertEquals(List.of(), dialogs(detached));
                assertTrue(bars.container().customizingProperty().get());
                assertFalse(other.container().customizingProperty().get());
                assertFalse(other.container().getStyleClass().contains("toolbar-customizing"));
                // What is changed on the main bars is on those of the detached window, as ever.
                ToolBarEdit.Place first = new ToolBarEdit.Place("onebar", 0);
                javafx.scene.control.DialogPane pane = (javafx.scene.control.DialogPane) dialogs(stage).getFirst()
                        .getScene().getRoot();
                ToolBarCustomizer customizer = (ToolBarCustomizer) pane.getContent();
                customizer.bars.setValue(customizer.bars.getItems().stream()
                        .filter(bar -> first.bar().equals(bar.id())).findFirst().orElseThrow());
                customizer.items.getSelectionModel().select(first.index());
                customizer.remove.fire();
                assertEquals(List.of("Copy", "|", "Paste"), texts(bar(other, "onebar")));
                // Closed with the window it is of, and not with the detached one.
                detached.hide();
                assertEquals(1, dialogs(stage).size());
                ((ButtonBase) pane.lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire();
                assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            } finally {
                detached.hide();
                stage.hide();
            }
            return null;
        });
    }

    @Test
    public void ifTheDialogFailsWhileItIsMadeOrShownAllIsTakenBack() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            javafx.scene.control.Dialog<?>[] made = {null};
            try {
                ToolBarCustomizer.show(context(), bars.container(), () -> { }, dialog -> {
                    made[0] = dialog;
                    assertTrue(bars.container().customizingProperty().get());
                    // Also when it is on the screen by then.
                    dialog.show();
                    assertTrue(dialog.isShowing());
                    throw new IllegalStateException("not shown");
                });
                org.junit.Assert.fail();
            } catch (IllegalStateException expected) {
                assertEquals("not shown", expected.getMessage());
            }
            assertFalse("not left as customized", bars.container().customizingProperty().get());
            assertFalse("nor on the screen", made[0].isShowing());
            ToolBarCustomizer customizer = (ToolBarCustomizer) made[0].getDialogPane().getContent();
            int before = customizer.bars.getItems().size();
            bars.container().items().create("Mine");
            assertEquals("not told of it", before, customizer.bars.getItems().size());
            bars.container().items().set("onebar", List.of("t.zoom"));
            assertEquals("and what is changed from then on is kept", 1, keys("toolbars.items"));

            // The same when the edit itself fails while it is made.
            ShellToolBars others = inWindow();
            int children = others.container().getChildren().size();
            try {
                new ToolBarEdit(others.container(), () -> {
                    assertTrue(others.container().customizingProperty().get());
                    throw new IllegalStateException("not made");
                });
                org.junit.Assert.fail();
            } catch (IllegalStateException expected) {
                assertEquals("not made", expected.getMessage());
            }
            assertFalse(others.container().customizingProperty().get());
            assertFalse(others.container().getStyleClass().contains("toolbar-customizing"));
            assertEquals("nothing of it left on the bars", children, others.container().getChildren().size());
            others.container().items().set("twobar", List.of("t.zoom"));
            assertEquals("not held", 2, keys("toolbars.items"));

            // And when taking it back fails too, that is told with what failed first, and the
            // bars are not left as customized.
            ShellToolBars more = inWindow();
            Runnable failing = () -> {
                throw new IllegalArgumentException("told of the bars");
            };
            try {
                new ToolBarEdit(more.container(), () -> {
                    more.container().items().create("Mine");
                    more.container().items().addBarsListener(failing);
                    throw new IllegalStateException("not made");
                });
                org.junit.Assert.fail();
            } catch (IllegalStateException expected) {
                assertEquals("not made", expected.getMessage());
                assertEquals(1, expected.getSuppressed().length);
                assertEquals("told of the bars", expected.getSuppressed()[0].getMessage());
            } finally {
                more.container().items().removeBarsListener(failing);
            }
            assertFalse(more.container().customizingProperty().get());
            return null;
        });
    }

    @Test
    public void commandsWithOneNameAreToldApartAlsoWithoutAMouseAndNoneAtAllIsSaid() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ToolBarCustomizer customizer = customizer(new ShellToolBars(context()));
            new javafx.scene.Scene(customizer, 700, 500);
            customizer.search.setText("cu");
            customizer.applyCss();
            customizer.layout();
            Map<String, String> read = new java.util.TreeMap<>();
            Map<String, String> tips = new java.util.TreeMap<>();
            for (Node node : customizer.commands.lookupAll(".tree-cell")) {
                javafx.scene.control.TreeCell<?> cell = (javafx.scene.control.TreeCell<?>) node;
                if (cell.getItem() instanceof ToolBarCustomizer.Entry entry && entry.command() != null) {
                    read.put(entry.command().getId(), cell.getAccessibleText());
                    tips.put(entry.command().getId(), cell.getTooltip() == null ? null : cell.getTooltip().getText());
                }
            }
            assertEquals(Map.of("t.cut", "Cut (t.cut)", "t.file.cut", "Cut (t.file.cut)"), read);
            assertEquals(Map.of("t.cut", "t.cut", "t.file.cut", "t.file.cut"), tips);
            assertEquals(null, customizer.search.getAccessibleHelp());
            customizer.search.setText("zoo");
            customizer.layout();
            for (Node node : customizer.commands.lookupAll(".tree-cell")) {
                javafx.scene.control.TreeCell<?> cell = (javafx.scene.control.TreeCell<?>) node;
                if (cell.getItem() instanceof ToolBarCustomizer.Entry entry && entry.command() != null) {
                    assertEquals("one of its name", null, cell.getAccessibleText());
                    assertEquals(null, cell.getTooltip());
                }
            }
            assertEquals(null, customizer.commands.getAccessibleHelp());
            // The cells are used again: of the two with one name once more.
            customizer.search.setText("cu");
            customizer.layout();
            read.clear();
            for (Node node : customizer.commands.lookupAll(".tree-cell")) {
                javafx.scene.control.TreeCell<?> cell = (javafx.scene.control.TreeCell<?>) node;
                if (cell.getItem() instanceof ToolBarCustomizer.Entry entry && entry.command() != null) {
                    read.put(entry.command().getId(), cell.getAccessibleText());
                }
            }
            assertEquals(Map.of("t.cut", "Cut (t.cut)", "t.file.cut", "Cut (t.file.cut)"), read);
            customizer.search.setText("no such");
            assertEquals("No commands found", customizer.notFound.getText());
            assertEquals("No commands found", customizer.commands.getAccessibleHelp());
            assertEquals("where the focus is while it is typed", "No commands found",
                    customizer.search.getAccessibleHelp());
            customizer.close(false);

            // Of a product that has no command for the bars.
            ShellChromeProfile none = profile(bar -> true, bar -> true, id -> false);
            ShellToolBars nothing = new ShellToolBars(context(none));
            nothing.container().items().create("Mine");
            ToolBarCustomizer empty = new ToolBarCustomizer(context(none), new ToolBarEdit(nothing.container()));
            assertEquals("a bar, and nothing for it", "Mine", empty.bars.getValue().name());
            assertTrue(empty.notFound.isVisible());
            assertEquals("No commands available", empty.notFound.getText());
            assertEquals("No commands available", empty.commands.getAccessibleHelp());
            empty.close(false);
            return null;
        });
    }

    private ShellToolBars inWindow() {
        ShellToolBars bars = new ShellToolBars(context());
        new AppState(preferences).initToolbars(bars.container());
        new javafx.scene.Scene(new javafx.scene.layout.Pane(bars.container()), 1200, 200);
        bars.container().setManaged(false);
        lay(bars.container());
        return bars;
    }

    /** The middle of the item at {@code index} of {@code bar}, {@code by} to the right, in the container. */
    private static javafx.geometry.Point2D at(ShellToolBars bars, String bar, int index, double by) {
        lay(bars.container());
        Node node = bar(bars, bar).getItems().stream().filter(item -> !(item instanceof javafx.scene.control.Label))
                .toList().get(index);
        javafx.geometry.Bounds bounds = bars.container().sceneToLocal(node.localToScene(node.getLayoutBounds()));
        return new javafx.geometry.Point2D(bounds.getCenterX() + by, bounds.getCenterY());
    }

    private static boolean drop(ToolBarEdit edit, javafx.geometry.Point2D at) {
        return edit.over(at.getX(), at.getY()) && edit.drop();
    }

    private static void pick(ShellToolBars bars, ToolBarEdit edit, String bar, int index) {
        javafx.geometry.Point2D at = at(bars, bar, index, 0);
        ToolBarEdit.Place place = edit.itemAt(at.getX(), at.getY());
        assertEquals(new ToolBarEdit.Place(bar, index), place);
        edit.drag(bars.container().items().items(bar).get(index), place);
    }

    @Test
    public void whatIsOnTheBarsIsDraggedToAnotherPlaceToAnotherBarAndOffThem() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ToolBarEdit edit = new ToolBarEdit(bars.container());
            ToolBarCustomizer customizer = new ToolBarCustomizer(context(), edit);
            customizer.bars.setValue(customizer.bars.getItems().stream().filter(bar -> "onebar".equals(bar.id()))
                    .findFirst().orElseThrow());
            // Cut, after Copy: to the right on its own bar.
            pick(bars, edit, "onebar", 0);
            assertTrue(drop(edit, at(bars, "onebar", 1, 3)));
            assertEquals(List.of("Copy", "Cut", "|", "Paste"), texts(bar(bars, "onebar")));
            assertEquals("shown in the dialog", List.of("t.copy", "t.cut", "|", "t.paste"), customizer.items.getItems());
            // And back, to the left.
            pick(bars, edit, "onebar", 1);
            assertTrue(drop(edit, at(bars, "onebar", 0, -3)));
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            // Where it is already.
            pick(bars, edit, "onebar", 0);
            assertTrue(drop(edit, at(bars, "onebar", 0, 3)));
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            // To another bar, at its end: after it is of that one too, when no other follows.
            pick(bars, edit, "onebar", 3);
            assertTrue(drop(edit, at(bars, "twobar", 0, 3)));
            assertEquals("the separator parts nothing now", List.of("Cut", "Copy"), texts(bar(bars, "onebar")));
            assertEquals(List.of("Run", "Paste"), texts(bar(bars, "twobar")));
            // Off, in the rest of the window.
            pick(bars, edit, "twobar", 0);
            assertTrue(edit.over(10, 5000) && edit.drop());
            assertEquals(List.of("Paste"), texts(bar(bars, "twobar")));
            // And beside the bars, where there is none: below them.
            pick(bars, edit, "onebar", 1);
            assertTrue(bars.container().contains(10, 85));
            assertTrue(edit.over(10, 85) && edit.drop());
            assertEquals(List.of("Cut"), texts(bar(bars, "onebar")));
            edit.drag("t.copy", null);
            assertTrue(drop(edit, at(bars, "onebar", 0, 3)));
            assertEquals(List.of("Cut", "Copy"), texts(bar(bars, "onebar")));

            // One that is on a bar is put on another too: once on each.
            edit.drag("t.cut", null);
            assertTrue(drop(edit, at(bars, "twobar", 0, 3)));
            assertEquals(List.of("Paste", "Cut"), texts(bar(bars, "twobar")));
            assertEquals(List.of("Cut", "Copy"), texts(bar(bars, "onebar")));

            // From the dialog: one that is there is moved, and is there once.
            edit.drag("t.zoom", null);
            assertTrue(drop(edit, at(bars, "onebar", 1, -3)));
            edit.drag("t.cut", null);
            assertTrue(drop(edit, at(bars, "onebar", 2, 3)));
            assertEquals(List.of("Zoom", "Copy", "Cut"), texts(bar(bars, "onebar")));
            edit.drag("t.zoom", null);
            assertFalse("from no bar, it is off none", edit.over(10, 5000));
            assertFalse("nor beside the bars", edit.over(10, 85));
            assertFalse(edit.drop());
            assertFalse("nothing is dragged", new ToolBarEdit(inWindow().container()).drop());

            customizer.close(false);
            assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));
            assertEquals(List.of("Run"), texts(bar(bars, "twobar")));
            assertEquals(0, keys("toolbars.items"));
            return null;
        });
    }

    @Test
    public void whileTheyAreCustomizedTheButtonsDoNothingAndAnEmptyBarCanBeGivenSomething() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ToolBar two = bar(bars, "twobar");
            ToolBarEdit edit = new ToolBarEdit(bars.container());
            press(bars, "onebar", 0);
            assertEquals(List.of(), ran);
            pick(bars, edit, "twobar", 0);
            assertTrue(edit.overNothing() && edit.drop());
            lay(bars.container());
            assertTrue("it has a place", two.getWidth() > 20);
            javafx.geometry.Point2D in = new javafx.geometry.Point2D(two.getLayoutX() + two.getWidth() / 2,
                    two.getLayoutY() + 5);
            assertEquals("nothing to drag", null, edit.itemAt(in.getX(), in.getY()));
            edit.drag("t.zoom", null);
            assertTrue(drop(edit, in));
            assertEquals(List.of("Zoom"), texts(two));
            pick(bars, edit, "twobar", 0);
            assertTrue(edit.overNothing() && edit.drop());
            edit.close(true);
            assertEquals(List.of(), two.getItems());
            press(bars, "onebar", 0);
            assertEquals(List.of("t.cut"), ran);
            return null;
        });
    }

    private static void press(ShellToolBars bars, String bar, int index) {
        javafx.geometry.Point2D at = at(bars, bar, index, 0);
        Node button = bar(bars, bar).getItems().get(index + 1);
        for (javafx.event.EventType<javafx.scene.input.MouseEvent> type : List.of(
                javafx.scene.input.MouseEvent.MOUSE_ENTERED, javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                javafx.scene.input.MouseEvent.MOUSE_RELEASED)) {
            javafx.geometry.Point3D point = new javafx.geometry.Point3D(at.getX(), at.getY(), 0);
            javafx.event.Event.fireEvent(button, new javafx.scene.input.MouseEvent(type, at.getX(), at.getY(),
                    at.getX(), at.getY(), javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                    type == javafx.scene.input.MouseEvent.MOUSE_PRESSED, false, false, true, false, true,
                    new javafx.scene.input.PickResult(bars.container().getScene().getRoot(), point, 0)));
        }
    }

    @Test
    public void theUserHasBarsOfTheirOwnWithANameInEveryWindowAndTheNextTime() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            ShellToolBars other = new ShellToolBars(context(), bars.container());
            Menu view = (Menu) new ViewMenuFactory().create(Lookups.fixed(bars.container())).items().getFirst();
            ToolBarCustomizer customizer = customizer(bars);
            assertTrue(customizer.rename.isDisabled());
            assertTrue(customizer.delete.isDisabled());
            customizer.nameAsker = name -> null;
            customizer.create.fire();
            assertEquals("given up", "onebar", customizer.bars.getValue().id());
            customizer.nameAsker = name -> name + "Mine";
            customizer.create.fire();
            String id = customizer.bars.getValue().id();
            assertEquals("Mine", customizer.bars.getValue().name());
            assertTrue("nothing is registered for it", customizer.reset.isDisabled());
            choose(customizer, "Zoom");
            customizer.add.fire();
            assertEquals(List.of("Zoom"), texts(bar(bars, id)));
            assertEquals(List.of("Zoom"), texts(bar(other, id)));
            customizer.nameAsker = name -> name + " Too";
            customizer.rename.fire();
            assertEquals("Mine Too", bar(other, id).getAccessibleText());
            assertTrue(view.getItems().stream().anyMatch(item -> "Mine Too".equals(item.getText())));
            assertFalse(customizer.canBeNamed(" ", ""));
            assertFalse("another has it", customizer.canBeNamed(" mine too", ""));
            assertTrue("its own", customizer.canBeNamed("Mine Too", "Mine Too"));
            assertTrue("in other capitals", customizer.canBeNamed("MINE TOO", "Mine Too"));
            assertFalse("of another, in other capitals", customizer.canBeNamed("MINE TOO", "Other"));
            assertEquals("A toolbar has this name.", customizer.refusal("mine too", ""));
            assertEquals("plain enough", null, customizer.refusal(" ", ""));
            assertEquals(null, customizer.refusal("Another", ""));
            customizer.resetAll.fire();
            assertEquals("as it was", List.of("Zoom"), texts(bar(bars, id)));
            customizer.close(true);

            bar(bars, id).setVisible(false);
            assertFalse(bar(other, id).isVisible());
            String arrangement = "twobar," + id + ";" + bars.container().getToolBars().stream().map(ToolBar::getId)
                    .filter(one -> !one.equals(id) && !"twobar".equals(one))
                    .collect(java.util.stream.Collectors.joining(","));
            assertTrue(bars.container().applyArrangement(arrangement));
            customizer(bars).close(true);

            preferences.put("toolbars.arrangement", arrangement);
            ShellToolBars next = inWindow();
            assertEquals("Mine Too", bar(next, id).getAccessibleText());
            assertEquals(List.of("Zoom"), texts(bar(next, id)));
            assertEquals(arrangement, next.container().getArrangement());

            // Taken back, a bar done away with is where it was, and as it was.
            bar(next, id).setVisible(false);
            customizer = customizer(next);
            customizer.bars.setValue(customizer.bars.getItems().getLast());
            customizer.deleteAsker = bar -> false;
            customizer.delete.fire();
            assertEquals("with something on it, not unless it is agreed to", List.of("Zoom"), texts(bar(next, id)));
            customizer.deleteAsker = bar -> true;
            customizer.delete.fire();
            assertTrue(next.container().getToolBars().stream().noneMatch(bar -> id.equals(bar.getId())));
            customizer.close(false);
            assertEquals(List.of("Zoom"), texts(bar(next, id)));
            assertFalse(bar(next, id).isVisible());
            assertEquals(arrangement, next.container().getArrangement());

            customizer = customizer(next);
            customizer.bars.setValue(customizer.bars.getItems().getLast());
            customizer.delete.fire();
            customizer.close(true);
            assertEquals(0, keys("toolbars.own"));
            assertEquals(null, preferences.node("toolbars.items").get(id, null));
            assertFalse(preferences.get("toolbars.arrangement", "").contains(id));
            return null;
        });
    }

    @Test
    public void theDialogIsOneStaysOpenBesideTheWindowAndClosedTakesAllBack() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ShellToolBars bars = inWindow();
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(bars.container().getScene());
            stage.show();
            try {
                bars.container().customize();
                bars.container().customize();
                List<javafx.stage.Stage> dialogs = dialogs(stage);
                assertEquals(1, dialogs.size());
                assertEquals(javafx.stage.Modality.NONE, dialogs.getFirst().getModality());
                assertTrue(bars.container().customizingProperty().get());
                assertTrue(bars.container().getStyleClass().contains("toolbar-customizing"));
                bars.container().items().set("onebar", List.of("t.zoom"));
                // Also while a bar is being moved, and what was arranged meanwhile.
                String arrangement = bars.container().getArrangement();
                assertTrue(bars.container().applyArrangement("twobar;onebar"));
                bars.container().beginDrag(bar(bars, "onebar"));
                // As with the button of the window.
                javafx.event.Event.fireEvent(dialogs.getFirst(), new javafx.stage.WindowEvent(dialogs.getFirst(),
                        javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST));
                assertFalse(bars.container().customizingProperty().get());
                assertFalse(bars.container().getStyleClass().contains("toolbar-customizing"));
                assertEquals(arrangement, bars.container().getArrangement());
                assertEquals(List.of("Cut", "Copy", "|", "Paste"), texts(bar(bars, "onebar")));

                bars.container().customize();
                bars.container().items().set("onebar", List.of("t.zoom"));
                javafx.scene.control.DialogPane pane = (javafx.scene.control.DialogPane) dialogs(stage).getFirst()
                        .getScene().getRoot();
                ((ButtonBase) pane.lookupButton(javafx.scene.control.ButtonType.OK)).fire();
                assertEquals(List.of(), dialogs(stage));
                assertEquals(List.of("Zoom"), texts(bar(bars, "onebar")));
            } finally {
                stage.hide();
            }
            return null;
        });
    }

    private static List<javafx.stage.Stage> dialogs(javafx.stage.Stage owner) {
        return javafx.stage.Window.getWindows().stream().filter(javafx.stage.Stage.class::isInstance)
                .map(javafx.stage.Stage.class::cast).filter(one -> one.getOwner() == owner).toList();
    }

    private static List<String> menu(ShellToolBars bars) {
        Menu toolbars = (Menu) new ViewMenuFactory().create(Lookups.fixed(bars.container())).items().getFirst();
        return toolbars.getItems().stream().map(MenuItem::getText).toList();
    }

    private ToolBarCustomizer customizer(ShellToolBars bars) {
        ToolBarCustomizer customizer = new ToolBarCustomizer(context(), new ToolBarEdit(bars.container()));
        customizer.bars.getSelectionModel().select(customizer.bars.getItems().stream()
                .filter(bar -> "onebar".equals(bar.id())).findFirst().orElseThrow());
        customizer.deleteAsker = bar -> true;
        return customizer;
    }

    private static void choose(ToolBarCustomizer customizer, String text) {
        for (TreeItem<ToolBarCustomizer.Entry> category : customizer.commands.getRoot().getChildren()) {
            for (TreeItem<ToolBarCustomizer.Entry> command : category.getChildren()) {
                if (text.equals(command.getValue().text())) {
                    category.setExpanded(true);
                    customizer.commands.getSelectionModel().select(command);
                    return;
                }
            }
        }
        throw new AssertionError(text);
    }

    private static Map<String, List<String>> shown(ToolBarCustomizer customizer) {
        Map<String, List<String>> shown = new LinkedHashMap<>();
        customizer.commands.getRoot().getChildren().forEach(category -> shown.put(category.getValue().text(),
                category.getChildren().stream().map(command -> command.getValue().text()).toList()));
        return shown;
    }

    private static ToolBar bar(ShellToolBars bars, String id) {
        return bars.container().getToolBars().stream().filter(bar -> id.equals(bar.getId())).findFirst().orElseThrow();
    }

    /** What is on {@code bar} after its handle: the names in the tooltips, and the separators. */
    private static List<String> texts(ToolBar bar) {
        return bar.getItems().stream().filter(item -> !(item instanceof javafx.scene.control.Label))
                .map(item -> item instanceof Separator ? "|" : ((ButtonBase) item).getTooltip().getText()).toList();
    }
}
