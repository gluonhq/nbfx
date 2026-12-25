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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.execution.ExecutionDescriptor;
import org.netbeans.api.nbfx.execution.ExecutionService;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.DockLocation;
import org.netbeans.api.nbfx.views.ViewRegistration;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * The Terminal view: a dockable tab, opening along the bottom of the main area by default, with
 * a terminal that runs the shell of the user in their home folder. The shell starts when the
 * view is first shown; once it has ended, Enter starts another.
 * <p>
 * Where the execution service has no pseudo-terminals the view says so.
 */
@ServiceProvider(service = ViewProvider.class)
@ViewRegistration(id = TerminalViewProvider.ID, displayName = "Terminal",
        location = DockLocation.CENTER_BOTTOM, position = 40)
public final class TerminalViewProvider implements ViewProvider {

    /** The stable id of the view, used by the layout persistence and the view manager. */
    public static final String ID = "terminal";

    private static final Logger LOG = Logger.getLogger(TerminalViewProvider.class.getName());
    /** The lines a terminal keeps of what scrolled off. */
    private static final int SCROLLBACK = 10_000;

    private Node view;

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getTitle() {
        return NbBundle.getMessage(TerminalViewProvider.class, "Terminal.title");
    }

    @Override
    public DockLocation getDefaultLocation() {
        return DockLocation.CENTER_BOTTOM;
    }

    @Override
    public synchronized Node getView() {
        if (view == null) {
            view = create();
        }
        return view;
    }

    private static Node create() {
        ExecutionService execution = Lookup.getDefault().lookup(ExecutionService.class);
        if (execution == null || !execution.isPtySupported()) {
            Label none = new Label(NbBundle.getMessage(TerminalViewProvider.class, "Terminal.unsupported"));
            none.getStyleClass().add("terminal-empty");
            return new StackPane(none);
        }
        TerminalView terminal = new TerminalView();
        Runnable start = () -> {
            try {
                terminal.setSession(TerminalSession.start(execution, shell(), 80, 24, SCROLLBACK,
                        exit -> NbBundle.getMessage(TerminalViewProvider.class, "Terminal.ended", exit)));
            } catch (IOException ex) {
                LOG.log(Level.INFO, "The shell of the terminal did not start", ex);
                TerminalSession failed = new TerminalSession(80, 24, 0);
                failed.ended(NbBundle.getMessage(TerminalViewProvider.class, "Terminal.failed", ex.getMessage()));
                terminal.setSession(failed);
            }
        };
        terminal.setOnEnterWhenEnded(start);
        start.run();
        return terminal;
    }

    /**
     * The shell of the user, as a terminal starts it: the one {@code SHELL} names, as a login
     * shell so that it reads what sets up the user's environment, in their home folder.
     */
    static ExecutionDescriptor shell() {
        String shell = System.getenv("SHELL");
        if (shell == null || shell.isBlank() || !Files.isExecutable(Path.of(shell))) {
            shell = "/bin/sh";
        }
        Path home = Path.of(System.getProperty("user.home", "."));
        return ExecutionDescriptor.of(List.of(shell, "-l"), Files.isDirectory(home) ? home : Path.of("."))
                .withEnvironment(Map.of("TERM_PROGRAM", "nbfx", "COLORTERM", "truecolor"));
    }
}
