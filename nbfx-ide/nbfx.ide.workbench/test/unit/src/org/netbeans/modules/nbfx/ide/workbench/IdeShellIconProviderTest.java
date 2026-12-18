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
package org.netbeans.modules.nbfx.ide.workbench;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.image.ImageView;
import org.junit.BeforeClass;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.shell.ShellIconProvider;
import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The icons of the commands of the IDE: one with none can be on no tool bar. */
public class IdeShellIconProviderTest {

    /** Those that others do: Cut does Cut of a file, and the Show Changes of the Git bar the other one. */
    private static final Set<String> NOT_HERE = Set.of(IdeActionIds.SELECT_GIT,
            IdeActionIds.FILE_CUT, IdeActionIds.FILE_COPY, IdeActionIds.FILE_PASTE, IdeActionIds.FILE_UNDO,
            IdeActionIds.FILE_REDO);

    /** Those of the windows, which have none yet (#229): they are on no tool bar, and are not offered for one. */
    private static final Set<String> NOT_YET = Set.of(ActionIds.MAXIMIZE_PANE, ActionIds.MINIMIZE_PANE,
            ActionIds.RESTORE_MINIMIZED, ActionIds.CLOSE_WINDOW, ActionIds.HIDE_WINDOW, ActionIds.NEXT_WINDOW,
            ActionIds.PREVIOUS_WINDOW, ActionIds.CLOSE_OTHER_WINDOWS);

    @BeforeClass
    public static void startFx() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException alreadyRunning) {
            latch.countDown();
        }
        assertTrue("the JavaFX toolkit did not start", latch.await(30, TimeUnit.SECONDS));
    }

    @Test
    public void everyCommandHasALargeIconForTheToolBars() throws Exception {
        Set<String> without = new TreeSet<>();
        for (Class<?> ids : List.of(ActionIds.class, IdeActionIds.class)) {
            for (java.lang.reflect.Field field : ids.getFields()) {
                String id = (String) field.get(null);
                Node icon = IdeShellIconProvider.INSTANCE.icon(id, ShellIconProvider.TOOLBAR_SIZE);
                if (icon == null) {
                    without.add(id);
                } else {
                    assertEquals(id, 64, ((ImageView) icon).getImage().getWidth(), 0);
                }
            }
        }
        Set<String> expected = new TreeSet<>(NOT_HERE);
        expected.addAll(NOT_YET);
        assertEquals(expected, without);
    }

    @Test
    public void inTheMenusAnIconIsTheSmallDrawing() throws Exception {
        for (Class<?> ids : List.of(ActionIds.class, IdeActionIds.class)) {
            for (java.lang.reflect.Field field : ids.getFields()) {
                String id = (String) field.get(null);
                Node icon = IdeShellIconProvider.INSTANCE.icon(id, ShellIconProvider.MENU_SIZE);
                if (icon == null) {
                    assertTrue(id, NOT_HERE.contains(id) || NOT_YET.contains(id));
                } else {
                    // The system menu bar of macOS does not scale it.
                    assertEquals(id, 16, ((ImageView) icon).getImage().getWidth(), 0);
                }
            }
        }
    }
}
