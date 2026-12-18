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
            assertEquals("the rest, but for the second Cut", List.of("Small", "Toggle", "Zoom"), shown.get("Other"));
            assertEquals("the last", "Other", List.copyOf(shown.keySet()).getLast());

            customizer.search.setText(" CO");
            assertEquals(Map.of("TestMenu", List.of("Copy")), shown(customizer));
            assertTrue(customizer.commands.getRoot().getChildren().getFirst().isExpanded());
            return null;
        });
    }

    @Test
    public void theBarsChangeWhenItIsAgreedToAndAreThatWayTheNextTime() throws Exception {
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
            assertEquals("not yet", List.of("Cut", "Copy", "|", "Paste"), texts(one));

            customizer.apply();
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
            customizer.apply();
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
            customizer.apply();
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
            customizer.apply();
            assertEquals("not changed, and left alone", "t.run\n\nt.run\nt.gone",
                    preferences.node("toolbars.items").get("twobar", null));
            customizer.resetAll.fire();
            customizer.apply();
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
            expected.addAll(java.util.Arrays.asList(null, "Small Toolbar Icons", null, "Reset Toolbars", "Customize..."));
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
            ToolBarCustomizer customizer = new ToolBarCustomizer(context(product), bars.container().items());
            assertEquals(List.of("onebar"), customizer.bars.getItems().stream().map(ToolBarItems.Bar::id).toList());
            assertEquals(List.of("Small", "Toggle"), shown(customizer).get("Other"));
            assertEquals("of the bar that stays as it is", List.of("Run"), shown(customizer).get("twobar"));
            assertTrue(menu(bars).contains("Customize..."));
            any[0] = false;
            assertFalse(menu(new ShellToolBars(context(product))).contains("Customize..."));
            return null;
        });
    }

    private static List<String> menu(ShellToolBars bars) {
        Menu toolbars = (Menu) new ViewMenuFactory().create(Lookups.fixed(bars.container())).items().getFirst();
        return toolbars.getItems().stream().map(MenuItem::getText).toList();
    }

    private ToolBarCustomizer customizer(ShellToolBars bars) {
        ToolBarCustomizer customizer = new ToolBarCustomizer(context(), bars.container().items());
        customizer.bars.getSelectionModel().select(customizer.bars.getItems().stream()
                .filter(bar -> "onebar".equals(bar.id())).findFirst().orElseThrow());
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
