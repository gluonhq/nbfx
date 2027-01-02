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
package org.netbeans.modules.nbfx.platform.options;

import java.io.IOException;
import java.util.List;
import javafx.scene.Node;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import org.junit.Test;
import org.netbeans.api.nbfx.layer.LayerEntry;
import org.netbeans.api.nbfx.options.OptionsDisplayer;
import org.netbeans.api.nbfx.options.OptionsPanelController;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileSystem;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

/**
 * Verifies that options panels are read from a layer folder with their metadata and ordered by
 * position then id.
 *
 * @since 1.0
 */
public class OptionsRegistryTest {

    @Test
    public void displayerServiceIsRegistered() {
        assertNotNull(Lookup.getDefault().lookup(OptionsDisplayer.class));
    }

    @Test
    public void readsAttributesAndOrders() throws IOException {
        FileObject folder = optionsFolder();
        FileObject bravo = folder.createData("bravo", "instance");
        bravo.setAttribute("displayName", "Bravo");
        bravo.setAttribute("position", 20);
        FileObject alpha = folder.createData("alpha", "instance");
        alpha.setAttribute("displayName", "Alpha");
        alpha.setAttribute("position", 10);

        List<OptionsPanelEntry> registrations = OptionsRegistry.read(List.of(
                new LayerEntry<>(panel(), bravo),
                new LayerEntry<>(panel(), alpha)));

        assertEquals(List.of("alpha", "bravo"),
                registrations.stream().map(OptionsPanelEntry::id).toList());
        assertEquals("Alpha", registrations.get(0).displayName());
    }

    @Test
    public void fallsBackToPanelDefaults() throws IOException {
        FileObject folder = optionsFolder();
        FileObject file = folder.createData("x", "instance");

        List<OptionsPanelEntry> registrations =
                OptionsRegistry.read(List.of(new LayerEntry<>(panel(), file)));

        assertEquals("x", registrations.get(0).id());
        assertEquals("x", registrations.get(0).displayName());
    }

    /** A panel the layer creates. */
    public static final class Panel implements OptionsPanelController {
        @Override
        public Node getComponent() {
            return null;
        }
    }

    @Test
    public void aPanelHasThePanelsOfTheFolderOfItsId() throws IOException {
        FileObject folder = optionsFolder();
        for (String path : List.of("editor.instance", "keymap.instance", "editor/templates.instance",
                "editor/abbreviations.instance")) {
            FileUtil.createData(folder, path).setAttribute("instanceClass", Panel.class.getName());
        }
        folder.getFileObject("editor/templates.instance").setAttribute("displayName", "Code Templates");
        folder.getFileObject("editor/templates.instance").setAttribute("position", 20);
        folder.getFileObject("editor/abbreviations.instance").setAttribute("position", 10);

        List<OptionsPanelEntry> panels = OptionsRegistry.discover(folder);

        assertEquals("the categories, and not what is under them",
                List.of("editor", "keymap"), panels.stream().map(OptionsPanelEntry::id).toList());
        OptionsPanelEntry editor = panels.get(0);
        assertEquals(List.of("abbreviations", "templates"),
                editor.subPanels().stream().map(OptionsPanelEntry::id).toList());
        assertEquals("Code Templates", editor.subPanels().get(1).displayName());
        assertEquals(3, editor.withSubPanels().size());
        assertEquals(List.of(), panels.get(1).subPanels());
        assertEquals("told with its category", editor.subPanels().get(1),
                OptionsWindow.subPanelOf(editor, "editor/templates"));
        assertEquals(null, OptionsWindow.subPanelOf(editor, "editor"));
        assertEquals(null, OptionsWindow.subPanelOf(editor, "editor/none"));
        assertEquals(List.of(), OptionsRegistry.discover(null));
    }

    private static FileObject optionsFolder() throws IOException {
        FileSystem fs = FileUtil.createMemoryFileSystem();
        return FileUtil.createFolder(fs.getRoot(), "NbFx/Options");
    }

    private static OptionsPanelController panel() {
        return new OptionsPanelController() {
            @Override
            public Node getComponent() {
                return null;
            }
        };
    }
}
