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
package org.netbeans.modules.nbfx.platform.menus;

import org.junit.Test;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * The top-level menu registrations carry their bundle-backed display names, so the menu builder
 * never falls back to the raw folder ids.
 */
public class MenusTest {

    @Test
    public void topLevelMenusCarryBundleTitles() {
        assertTitle("File", "File");
        assertTitle("Edit", "Edit");
        assertTitle("View", "View");
        assertTitle("Navigate", "Navigate");
        assertTitle("Tools", "Tools");
        assertTitle("Window", "Window");
        assertTitle("Help", "Help");
    }

    @Test
    public void theLineEditsOfAnEditorAreInTheEditMenu() {
        // What the tool bar of the Source does with the mouse, reached with the keyboard.
        for (String id : new String[] {ActionIds.TOGGLE_SEARCH_HIGHLIGHT, ActionIds.SHIFT_LINE_LEFT,
                ActionIds.SHIFT_LINE_RIGHT, ActionIds.COMMENT_LINES, ActionIds.UNCOMMENT_LINES}) {
            FileObject reference = FileUtil.getConfigFile("NbFx/Menus/Edit/" + id + ".ref");
            assertNotNull("no entry of the Edit menu for " + id, reference);
            assertEquals(id, reference.getAttribute("actionId"));
        }
        // The highlight with what finds, the lines after the rest.
        assertEquals(85, FileUtil.getConfigFile("NbFx/Menus/Edit/toggleSearchHighlight.ref").getAttribute("position"));
        assertEquals(Boolean.TRUE,
                FileUtil.getConfigFile("NbFx/Menus/Edit/shiftLineLeft.ref").getAttribute("separatorBefore"));
    }

    private static void assertTitle(String id, String title) {
        FileObject file = FileUtil.getConfigFile("NbFx/Menus/" + id);
        assertNotNull("the " + id + " menu registration was not generated", file);
        assertEquals(title, file.getAttribute("displayName"));
    }
}
