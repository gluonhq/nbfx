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
package org.netbeans.modules.nbfx.ide.vcs;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.scene.image.ImageView;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.junit.MockServices;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.AbstractLookup;
import org.openide.util.lookup.InstanceContent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The commands of the Git tool bar: which they are, their icons, and what enables them. */
public class GitToolBarTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    /** What is selected in the IDE: a file, or nothing. */
    public static final class Selected extends ActionContext {

        static final InstanceContent CONTENT = new InstanceContent();
        private static final Lookup LOOKUP = new AbstractLookup(CONTENT);

        @Override
        public <T> T lookup(Class<T> type) {
            return LOOKUP.lookup(type);
        }

        @Override
        public <T> Result<T> lookup(Template<T> template) {
            return LOOKUP.lookup(template);
        }
    }

    @Before
    public void services() {
        MockServices.setServices(Selected.class, OpenProjectsStub.class);
        OpenProjectsStub.reset();
        Selected.CONTENT.set(List.of(), null);
    }

    @After
    public void cleanUp() throws Exception {
        Selected.CONTENT.set(List.of(), null);
        JavaFxTestSupport.onFx(() -> { });
        OpenProjectsStub.reset();
        MockServices.setServices();
    }

    @Test
    public void theBarHasTheCommandsOfNetBeansInItsOrderEachWithAnIconOfItsSize() throws Exception {
        List<Command> commands = JavaFxTestSupport.onFx(
                () -> List.copyOf(new GitCommandsProvider().createCommands()));

        assertEquals(List.of("selectGit", GitCommand.ANNOTATIONS, GitCommand.SHOW_HISTORY, GitCommand.REVERT,
                GitCommand.COMMIT, GitCommand.SHOW_CHANGES, GitCommand.DIFF, GitCommand.CREATE_BRANCH,
                GitCommand.SWITCH_BRANCH, GitCommand.FETCH, GitCommand.PULL, GitCommand.PUSH),
                commands.stream().map(Command::getId).toList());
        assertEquals(List.of("Show Annotations", "Show History", "Revert Modifications...", "Commit All...",
                "Show Changes", "Diff", "Create Branch...", "Switch To Branch...", "Fetch", "Pull...", "Push..."),
                commands.stream().skip(1).map(Command::getText).toList());
        for (Command command : commands.subList(1, commands.size())) {
            ImageView icon = JavaFxTestSupport.onFx(() -> (ImageView) command.getIcon());
            assertEquals(command.getId(), GitIcons.TOOL_BAR_SIZE, icon.getFitWidth(), 0);
            // Drawn from the large image: not the small one of the menu bar, made larger.
            assertEquals(command.getId(), 64, icon.getImage().getWidth(), 0);
        }
    }

    @Test
    public void everyCommandOfTheBarIsReferredToInTheLayerAndBack() throws Exception {
        // The layer of this module, among those of all on the class path.
        String layer = null;
        for (java.net.URL url : java.util.Collections.list(
                GitCommand.class.getClassLoader().getResources("META-INF/generated-layer.xml"))) {
            try (var in = url.openStream()) {
                String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (text.contains(GitToolbarRegistrations.class.getName())) {
                    layer = text;
                }
            }
        }
        assertNotNull("the layer of the module", layer);
        List<Command> commands = JavaFxTestSupport.onFx(
                () -> List.copyOf(new GitCommandsProvider().createCommands()));
        int bar = layer.indexOf("<folder name=\"git\">", layer.indexOf("<folder name=\"Toolbars\">"));
        assertTrue(bar > 0);
        for (Command command : commands.subList(1, commands.size())) {
            assertTrue(command.getId(), layer.indexOf("\"" + command.getId() + ".ref\"", bar) > 0);
        }
        assertEquals("no reference to a command that is not there", commands.size() - 1,
                layer.substring(bar).split("\\.ref\"", -1).length - 1);
    }

    @Test
    public void theCommandsAreOfARepositoryAndWhatIsNotDoneYetIsNeverEnabled() throws Exception {
        Path repository = temp.newFolder("repo").toPath().toRealPath();
        // Told from its .git entry, as the menus do: git is not run to find it.
        Files.createDirectories(repository.resolve(".git"));
        File inside = Files.writeString(repository.resolve("App.java"), "class App {}").toFile();
        Path plain = temp.newFolder("plain").toPath().toRealPath();
        File outside = Files.writeString(plain.resolve("notes.txt"), "notes").toFile();

        GitSelection selection = JavaFxTestSupport.onFx(GitSelection::new);
        GitCommand history = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.SHOW_HISTORY,
                "Git.history.menu", GitIcons.SHOW_HISTORY, () -> { }, selection.unversionedProperty()));
        GitCommand diff = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.DIFF, "Git.diff", GitIcons.DIFF,
                () -> { }, selection.nothingToDiffProperty()));
        GitCommand annotations = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.ANNOTATIONS,
                "Git.menu.annotations", GitIcons.ANNOTATE, null, null));
        JavaFxTestSupport.onFx(() -> { });

        assertTrue("nothing is selected", history.isDisabled());
        assertTrue(diff.isDisabled());
        assertTrue(annotations.notYet());
        assertTrue(annotations.isDisabled());

        // A file of a project in a working tree.
        JavaFxTestSupport.onFx(() -> OpenProjectsStub.open(repository));
        select(FileUtil.toFileObject(inside));
        assertFalse(history.isDisabled());
        assertFalse(diff.isDisabled());
        assertTrue("not done yet, whatever is selected", annotations.isDisabled());

        // And one of a project in none.
        JavaFxTestSupport.onFx(() -> OpenProjectsStub.open(plain));
        select(FileUtil.toFileObject(outside));
        assertTrue(history.isDisabled());
        assertTrue(diff.isDisabled());
    }

    /** Selects {@code file}, and lets the selection be told on the FX thread. */
    private static void select(FileObject file) throws InterruptedException {
        assertNotNull(file);
        Selected.CONTENT.set(List.of(file), null);
        JavaFxTestSupport.onFx(() -> { });
        JavaFxTestSupport.onFx(() -> { });
    }
}
