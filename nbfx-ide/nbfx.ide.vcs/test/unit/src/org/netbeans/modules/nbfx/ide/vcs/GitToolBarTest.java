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
        org.w3c.dom.Document layer = null;
        for (java.net.URL url : java.util.Collections.list(
                GitCommand.class.getClassLoader().getResources("META-INF/generated-layer.xml"))) {
            byte[] bytes;
            try (var in = url.openStream()) {
                bytes = in.readAllBytes();
            }
            if (new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                    .contains(GitToolbarRegistrations.class.getName())) {
                layer = parsed(bytes);
            }
        }
        assertNotNull("the layer of the module", layer);
        List<Command> commands = JavaFxTestSupport.onFx(
                () -> List.copyOf(new GitCommandsProvider().createCommands()));
        // The folder of the bar, read as what it is: its references and no others, whatever
        // comes after it in the layer - another tool bar, a menu.
        List<String> references = referencesOf(layer, "NbFx", "Toolbars", "git");
        assertEquals("every command of the bar is referred to, and no command that is not there",
                commands.stream().skip(1).map(command -> command.getId() + ".ref").sorted().toList(),
                references.stream().sorted().toList());
    }

    @Test
    public void theReferencesOfABarAreThoseOfItsFolderAndNotOfWhatComesAfterIt() throws Exception {
        org.w3c.dom.Document layer = parsed(("""
                <filesystem>
                  <folder name="NbFx">
                    <folder name="Toolbars">
                      <folder name="git">
                        <attr name="position" intvalue="60"/>
                        <file name="gitDiff.ref"><attr name="actionId" stringvalue="gitDiff"/></file>
                        <file name="gitPush.ref"/>
                        <file name="notes.txt"/>
                      </folder>
                      <folder name="later">
                        <file name="other.ref"/>
                      </folder>
                    </folder>
                    <folder name="Menu">
                      <folder name="git">
                        <file name="menu.ref"/>
                      </folder>
                    </folder>
                  </folder>
                </filesystem>
                """).getBytes(java.nio.charset.StandardCharsets.UTF_8));

        assertEquals(List.of("gitDiff.ref", "gitPush.ref"), referencesOf(layer, "NbFx", "Toolbars", "git"));
        assertEquals(List.of("other.ref"), referencesOf(layer, "NbFx", "Toolbars", "later"));
        assertEquals("a folder that is not there has none", List.of(), referencesOf(layer, "NbFx", "Toolbars", "nope"));
    }

    /** A layer, read as XML: its DTD is not fetched. */
    private static org.w3c.dom.Document parsed(byte[] layer) throws Exception {
        javax.xml.parsers.DocumentBuilder builder =
                javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new org.xml.sax.InputSource(new java.io.StringReader("")));
        return builder.parse(new java.io.ByteArrayInputStream(layer));
    }

    /** The names of the files that end in {@code .ref} in the folder of {@code path}, in their order. */
    private static List<String> referencesOf(org.w3c.dom.Document layer, String... path) {
        org.w3c.dom.Element folder = layer.getDocumentElement();
        for (String name : path) {
            folder = child(folder, "folder", name);
            if (folder == null) {
                return List.of();
            }
        }
        List<String> references = new java.util.ArrayList<>();
        for (org.w3c.dom.Node node = folder.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof org.w3c.dom.Element file && "file".equals(file.getTagName())
                    && file.getAttribute("name").endsWith(".ref")) {
                references.add(file.getAttribute("name"));
            }
        }
        return references;
    }

    private static org.w3c.dom.Element child(org.w3c.dom.Element parent, String tag, String name) {
        for (org.w3c.dom.Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof org.w3c.dom.Element element && tag.equals(element.getTagName())
                    && name.equals(element.getAttribute("name"))) {
                return element;
            }
        }
        return null;
    }

    @Test
    public void aCommandRunsWhatItDoesWhileItIsEnabledAndNothingWhileItIsNot() throws Exception {
        javafx.beans.property.SimpleBooleanProperty disabled = new javafx.beans.property.SimpleBooleanProperty(true);
        List<String> ran = new java.util.ArrayList<>();
        GitCommand diff = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.DIFF, "Git.diff", GitIcons.DIFF,
                () -> ran.add("diff"), disabled));
        GitCommand annotations = JavaFxTestSupport.onFx(() -> new GitCommand(GitCommand.ANNOTATIONS,
                "Git.menu.annotations", GitIcons.ANNOTATE, null, null));

        // Disabled: run by its id - a key, a script - it does nothing, as its button does.
        assertTrue(diff.isDisabled());
        JavaFxTestSupport.onFx(diff::run);
        assertEquals(List.of(), ran);

        // Enabled: it does what it is for, once for each time it is run.
        JavaFxTestSupport.onFx(() -> disabled.set(false));
        assertFalse(diff.isDisabled());
        JavaFxTestSupport.onFx(diff::run);
        JavaFxTestSupport.onFx(diff::run);
        assertEquals(List.of("diff", "diff"), ran);

        // And disabled again, nothing again.
        JavaFxTestSupport.onFx(() -> disabled.set(true));
        JavaFxTestSupport.onFx(diff::run);
        assertEquals(List.of("diff", "diff"), ran);

        // One that is not done yet has nothing to run, and does not fail for it.
        assertTrue(annotations.isDisabled());
        JavaFxTestSupport.onFx(annotations::run);
        assertEquals(List.of("diff", "diff"), ran);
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
