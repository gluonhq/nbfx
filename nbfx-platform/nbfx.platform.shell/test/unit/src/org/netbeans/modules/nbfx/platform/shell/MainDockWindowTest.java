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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.scene.Scene;
import javafx.scene.control.TabPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The main-window handle goes through the same close request as the OS close button. */
public class MainDockWindowTest {

    @Test
    public void closeFiresTheCloseRequestAndHonoursVeto() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            panes.put(PaneRole.MAIN.name(), main);
            panes.put(PaneRole.NAVIGATOR.name(), navigator);
            DockRuntime runtime = new DockRuntime(new WindowComposition(List.of(), null), panes);
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(), 320, 200));
            stage.show();
            AtomicBoolean requested = new AtomicBoolean();
            stage.setOnCloseRequest(event -> {
                requested.set(true);
                event.consume();
            });
            MainDockWindow window = new MainDockWindow(runtime.slides(), runtime.area(), stage,
                    () -> null);

            window.close();
            assertTrue("main close requested", requested.get());
            assertTrue("vetoed close must not hide the stage", stage.isShowing());
            runtime.dispose();
            stage.close();
            return null;
        });
    }
}
