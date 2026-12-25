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
package org.netbeans.modules.nbfx.platform.terminal;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.CommandsProvider;
import org.netbeans.api.nbfx.terminal.TerminalService;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The terminals of the view: their tabs, their tool bar, and what the platform registers for them. */
public class TerminalPaneTest {

    private static final String ESC = "\u001B";

    /** What the pane asked to start, and what was asked of each. */
    private final List<Path> started = new ArrayList<>();
    private final List<TerminalSession> sessions = new ArrayList<>();
    private final List<String> closed = new ArrayList<>();
    private boolean failing;
    private TerminalPane pane;

    @After
    public void hide() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    private TerminalSession start(Path directory) throws IOException {
        if (failing) {
            throw new IOException("no shell");
        }
        started.add(directory);
        TerminalSession session = new TerminalSession(80, 24, 10);
        session.attach(new TerminalSession.Connection() {
            @Override
            public void write(String text) {
            }

            @Override
            public void resize(int columns, int rows) {
            }

            @Override
            public void close() {
                closed.add(directory.getFileName().toString());
            }
        });
        sessions.add(session);
        return session;
    }

    private void show() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            pane = new TerminalPane(this::start, Path.of("/home/duke"));
            Stage stage = new Stage();
            stage.setScene(new Scene(pane, 600, 300));
            stage.show();
        });
        JavaFxTestSupport.flush();
    }

    private static boolean single(TerminalPane pane) {
        return pane.tabs().getPseudoClassStates().stream().anyMatch(state -> state.getPseudoClassName().equals("single"));
    }

    @Test
    public void aTerminalIsATabNamedByItsFolderAndOneAloneNamesTheView() throws Exception {
        show();
        JavaFxTestSupport.onFx(() -> {
            assertEquals("Terminal", pane.titleProperty().get());
            assertFalse("with no terminal the tabs are not shown", pane.tabs().isVisible());
            Tab first = pane.open(Path.of("/work/project"));
            assertEquals("project", first.getText());
            assertTrue(pane.tabs().isVisible());
            assertTrue("one terminal alone has no tab header", single(pane));
            assertEquals("Terminal - project", pane.titleProperty().get());
            Tab second = pane.open(Path.of("/work/other"));
            assertFalse(single(pane));
            assertEquals("Terminal", pane.titleProperty().get());
            assertSame("the terminal opened is in front", second, pane.tabs().getSelectionModel().getSelectedItem());
        });
        assertEquals(List.of(Path.of("/work/project"), Path.of("/work/other")), started);
    }

    @Test
    public void aTerminalIsNamedByWhatRunsInItOnceThatSaysItsName() throws Exception {
        show();
        JavaFxTestSupport.onFx(() -> {
            Tab tab = pane.open(Path.of("/work/project"));
            sessions.get(0).output(ESC + "]0;vim notes" + "\u0007");
            ((TerminalView) tab.getContent()).drawNow();
            assertEquals("vim notes", tab.getText());
            assertEquals("Terminal - vim notes", pane.titleProperty().get());
            sessions.get(0).output(ESC + "]0;" + "\u0007");
            ((TerminalView) tab.getContent()).drawNow();
            assertEquals("project", tab.getText());
        });
    }

    @Test
    public void theToolBarOpensAnotherTerminalInTheHomeFolderAndKeepsThePlaceOfTheSettings() throws Exception {
        show();
        JavaFxTestSupport.onFx(() -> {
            pane.newTerminalButton().fire();
            pane.newTerminalButton().fire();
            assertEquals(2, pane.tabs().getTabs().size());
            assertEquals("duke", pane.tabs().getTabs().get(0).getText());
            assertTrue("the settings are to come", pane.settingsButton().isDisabled());
            assertNotNull(pane.newTerminalButton().getTooltip());
            assertNotNull(pane.settingsButton().getTooltip());
        });
        assertEquals(List.of(Path.of("/home/duke"), Path.of("/home/duke")), started);
    }

    @Test
    public void closingATabEndsWhatRunsInItsTerminal() throws Exception {
        show();
        JavaFxTestSupport.onFx(() -> {
            pane.open(Path.of("/work/one"));
            Tab two = pane.open(Path.of("/work/two"));
            pane.open(Path.of("/work/three"));
            // The menu of a tab: Close Tab, Close All Tabs, Close Other Tabs.
            two.getContextMenu().getItems().get(0).fire();
            assertEquals(List.of("two"), closed);
            assertEquals(2, pane.tabs().getTabs().size());
            pane.tabs().getTabs().get(1).getContextMenu().getItems().get(2).fire();
            assertEquals(List.of("two", "one"), closed);
            pane.tabs().getTabs().get(0).getContextMenu().getItems().get(1).fire();
            assertEquals(List.of("two", "one", "three"), closed);
            assertFalse("with no terminal left the view says so", pane.tabs().isVisible());
            assertFalse("and can open another", pane.newTerminalButton().isDisabled());
            assertEquals("Terminal", pane.titleProperty().get());
        });
    }

    @Test
    public void aShellThatDoesNotStartLeavesATerminalThatSaysWhyAndEnterTriesAgain() throws Exception {
        show();
        JavaFxTestSupport.onFx(() -> {
            failing = true;
            Tab tab = pane.open(Path.of("/work/project"));
            TerminalView view = (TerminalView) tab.getContent();
            assertTrue(view.getSession().isEnded());
            String said = view.getSession().read(TerminalScreen::text);
            assertTrue(said, said.contains("no shell"));
            failing = false;
            view.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "",
                    KeyCode.ENTER, false, false, false, false));
            assertFalse(view.getSession().isEnded());
        });
        assertEquals(List.of(Path.of("/work/project")), started);
    }

    /** What the module registers: the service, and Window ▸ Terminal with its icon and Shortcut+9. */
    @Test
    public void thePlatformRegistersTheServiceAndTheCommandOfTheView() throws Exception {
        TerminalService service = Lookup.getDefault().lookup(TerminalService.class);
        assertNotNull("the terminal service is registered", service);
        assertEquals(TerminalViewProvider.isSupported(), service.isSupported());
        assertNotNull(TerminalViewProvider.instance());
        Command select = Lookup.getDefault().lookupAll(CommandsProvider.class).stream()
                .filter(TerminalCommandsProvider.class::isInstance)
                .flatMap(provider -> provider.createCommands().stream())
                .filter(command -> command.getId().equals(TerminalCommandsProvider.SELECT_TERMINAL))
                .findFirst().orElseThrow();
        assertEquals(KeyCombination.keyCombination("Shortcut+9"), select.getAccelerator());
        assertNotNull(JavaFxTestSupport.onFx(select::getIcon));
        assertNotNull("the icon of the tab", TerminalViewProvider.class.getResource("terminal.png"));
    }
}
