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
package org.netbeans.modules.nbfx.test.fx;

import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Verifies the shared headless JavaFX test support. */
public class JavaFxTestSupportTest {

    @Test
    public void runsOnTheFxThread() throws Exception {
        AtomicBoolean onFx = new AtomicBoolean();
        JavaFxTestSupport.onFx(() -> onFx.set(Platform.isFxApplicationThread()));

        assertTrue(onFx.get());
        assertFalse(Platform.isImplicitExit());
    }

    @Test
    public void flushWaitsForAlreadyQueuedFxTasks() throws Exception {
        AtomicBoolean ran = new AtomicBoolean();
        JavaFxTestSupport.onFx(() -> Platform.runLater(() -> ran.set(true)));

        JavaFxTestSupport.flush();

        assertTrue(ran.get());
    }

    @Test
    public void hideWindowsHidesAShowingStage() throws Exception {
        Stage stage = JavaFxTestSupport.onFx(() -> {
            Stage shown = new Stage();
            shown.show();
            return shown;
        });
        assertTrue(JavaFxTestSupport.onFx(stage::isShowing));

        JavaFxTestSupport.hideWindows();

        assertFalse(JavaFxTestSupport.onFx(stage::isShowing));
    }
}
