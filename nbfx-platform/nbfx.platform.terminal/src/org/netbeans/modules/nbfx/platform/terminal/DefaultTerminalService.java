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

import java.nio.file.Path;
import java.util.Objects;
import javafx.application.Platform;
import org.netbeans.api.nbfx.terminal.TerminalService;
import org.openide.util.lookup.ServiceProvider;

/**
 * The terminal service of the platform: a terminal asked for is another tab of the Terminal
 * view, which comes to the front. It has terminals where the execution service has
 * pseudo-terminals.
 */
@ServiceProvider(service = TerminalService.class)
public final class DefaultTerminalService implements TerminalService {

    @Override
    public boolean isSupported() {
        return TerminalViewProvider.isSupported() && TerminalViewProvider.instance() != null;
    }

    @Override
    public void open(Path directory) {
        Objects.requireNonNull(directory, "directory");
        if (!isSupported()) {
            return;
        }
        if (Platform.isFxApplicationThread()) {
            openNow(directory);
        } else {
            Platform.runLater(() -> openNow(directory));
        }
    }

    private static void openNow(Path directory) {
        TerminalViewProvider view = TerminalViewProvider.instance();
        if (view != null) {
            view.open(directory);
        }
    }
}
