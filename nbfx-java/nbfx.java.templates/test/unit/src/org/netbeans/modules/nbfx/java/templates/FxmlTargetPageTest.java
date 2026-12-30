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
package org.netbeans.modules.nbfx.java.templates;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The page of an FXML file: where the file goes, where its controller goes with it, what it
 * says of what is typed, and what it asks the templates for.
 */
public class FxmlTargetPageTest {

    private final Template fxml = new Template(FxmlNewFilePageProvider.FXML, "FXML File", "", "",
            Set.of("java-classes"), true, "", false);
    private final Template controller = new Template(FxmlNewFilePageProvider.CONTROLLER, "FXML Controller", "",
            "", Set.of("java-classes"), true, "", false);
    private final List<TemplateRequest> requests = new ArrayList<>();
    private final TemplateCreator creator = new TemplateCreator() {
        @Override
        public List<FileObject> create(TemplateRequest request) throws IOException {
            requests.add(request);
            boolean scene = request.template().equals(fxml);
            FileObject file = request.folder().createData(request.name() + (scene ? ".fxml" : ".java"));
            try (java.io.OutputStream out = file.getOutputStream()) {
                // As the templates write them where the licence is empty.
                out.write((scene ? "<?xml?>\n\n\n<?import a?>\n" : "\npackage x;\n").getBytes());
            }
            return List.of(file);
        }
    };
    private FileObject java;
    private FileObject testJava;
    private FileObject resources;
    private FileObject testResources;
    private FileObject ui;
    private List<Location> javaRoots;
    private List<Location> locations;

    @Before
    public void setUp() throws Exception {
        FileObject project = FileUtil.createMemoryFileSystem().getRoot().createFolder("app");
        java = FileUtil.createFolder(project, "src/main/java");
        testJava = FileUtil.createFolder(project, "src/test/java");
        resources = FileUtil.createFolder(project, "src/main/resources");
        testResources = FileUtil.createFolder(project, "src/test/resources");
        ui = FileUtil.createFolder(resources, "org/example/ui");
        ui.createData("NewFXML.fxml");
        javaRoots = List.of(new Location("Source Packages", java), new Location("Test Packages", testJava));
        locations = List.of(javaRoots.get(0), javaRoots.get(1), new Location("Other Sources", resources),
                new Location("Other Test Sources", testResources));
    }

    private FxmlTargetPage page(FileObject folder) {
        return new FxmlTargetPage(fxml, controller, locations, javaRoots, folder, "My App", creator, Runnable::run);
    }

    @Test
    public void theFileIsProposedWhereNewWasAskedAndItsControllerInTheJavaSourcesBeside() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            FxmlTargetPage page = page(ui);

            assertEquals("NewFXML1", page.nameField().getText());
            assertEquals("Other Sources", page.locationBox().getValue().displayName());
            assertEquals("org.example.ui", page.packageBox().getEditor().getText());
            assertEquals(List.of("", "org.example.ui"), page.packageBox().getItems());
            assertTrue(page.createdField().getText().replace('\\', '/')
                    .endsWith("src/main/resources/org/example/ui/NewFXML1.fxml"));
            assertTrue(page.controllerBox().isSelected());
            assertEquals("NewFXML1Controller", page.controllerField().getText());
            assertTrue(page.createdControllerField().getText().replace('\\', '/')
                    .endsWith("src/main/java/org/example/ui/NewFXML1Controller.java"));
            assertTrue(page.isValid());
            assertNull(page.getMessage());

            assertEquals(java, page.javaRootFor(resources));
            assertEquals("the tests have their own", testJava, page.javaRootFor(testResources));
            assertEquals(testJava, page.javaRootFor(testJava));
        });
    }

    @Test
    public void askedOnNoSourceRootItGoesWhereTheProjectKeepsWhatIsNotJava() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            assertEquals("Other Sources", page(null).locationBox().getValue().displayName());
            FxmlTargetPage javaOnly = new FxmlTargetPage(fxml, controller, javaRoots, javaRoots, null, "My App",
                    creator, Runnable::run);
            assertEquals("Source Packages", javaOnly.locationBox().getValue().displayName());
            FxmlTargetPage alone = new FxmlTargetPage(fxml, null, locations, javaRoots, ui, "My App", creator,
                    Runnable::run);
            assertFalse("no controller without its template", alone.controllerBox().isSelected());
            assertTrue(alone.controllerBox().isDisable());
            assertEquals("", alone.createdControllerField().getText());
        });
    }

    @Test
    public void theControllerIsNamedAfterTheFileUntilItIsGivenAName() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            FxmlTargetPage page = page(ui);
            int[] changes = {0};
            page.setChangeListener(() -> changes[0]++);

            page.nameField().setText("main-view");
            assertEquals("MainViewController", page.controllerField().getText());
            assertEquals("once for what was typed", 1, changes[0]);
            page.nameField().setText("login.fxml");
            assertEquals("the extension can be typed", "LoginController", page.controllerField().getText());
            assertTrue(page.createdField().getText().replace('\\', '/').endsWith("ui/login.fxml"));

            page.controllerField().setText("Login");
            page.nameField().setText("signin");
            assertEquals("a name that was given is kept", "Login", page.controllerField().getText());
        });
    }

    @Test
    public void itSaysWhyAFileOrItsControllerWillNotDo() throws Exception {
        FileUtil.createData(java, "org/example/ui/TakenController.java");
        JavaFxTestSupport.onFx(() -> {
            FxmlTargetPage page = page(ui);

            page.nameField().setText("");
            assertEquals(WizardMessage.Kind.INFO, page.getMessage().kind());
            page.nameField().setText("a/b");
            assertEquals(WizardMessage.Kind.ERROR, page.getMessage().kind());
            page.nameField().setText("NewFXML");
            assertFalse("it is there", page.isValid());
            page.nameField().setText("Taken");
            assertFalse("its controller is there", page.isValid());
            page.controllerBox().setSelected(false);
            assertTrue("without a controller, none is in the way", page.isValid());
            assertEquals("", page.createdControllerField().getText());
            assertTrue(page.controllerField().isDisable());
            page.controllerBox().setSelected(true);
            page.controllerField().setText("2nd");
            assertEquals(WizardMessage.Kind.ERROR, page.getMessage().kind());
            page.controllerField().setText("");
            assertEquals(WizardMessage.Kind.INFO, page.getMessage().kind());
            page.controllerField().setText("Second");
            assertTrue(page.isValid());
            page.packageBox().getEditor().setText("org..example");
            assertFalse(page.isValid());
        });
    }

    @Test
    public void theFileAndItsControllerAreCreatedInTheSamePackageOfTheirRoots() throws Exception {
        FxmlTargetPage page = JavaFxTestSupport.onFx(() -> {
            FxmlTargetPage created = page(ui);
            created.nameField().setText("main");
            created.packageBox().getEditor().setText("org.example.view");
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        List<FileObject> files = task.create();

        assertEquals(2, files.size());
        assertEquals("the file is the one to open", "app/src/main/resources/org/example/view/main.fxml",
                files.get(0).getPath());
        assertEquals("app/src/main/java/org/example/view/MainController.java", files.get(1).getPath());
        assertEquals("org.example.view.MainController", requests.get(0).parameters().get("controller"));
        assertEquals("org.example.view", requests.get(1).parameters().get("package"));
        assertEquals("main.fxml", requests.get(1).parameters().get("fxml"));
        assertEquals("one empty line where the licence was", "<?xml?>\n\n<?import a?>\n", files.get(0).asText());
        assertEquals("package x;\n", files.get(1).asText());
    }

    @Test
    public void withoutAControllerTheFileNamesNone() throws Exception {
        FxmlTargetPage page = JavaFxTestSupport.onFx(() -> {
            FxmlTargetPage created = page(java);
            created.controllerBox().setSelected(false);
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        List<FileObject> files = task.create();

        assertEquals(1, files.size());
        assertEquals("app/src/main/java/NewFXML.fxml", files.get(0).getPath());
        assertFalse(requests.get(0).parameters().containsKey("controller"));
    }

    @Test
    public void theMenuOfAFolderPutsItForwardAmongTheResourcesAndAJavaClassAmongTheSources() {
        List<Location> fxmlRoots = FxmlNewFilePageProvider.resourcesOf(locations, javaRoots);
        assertEquals(List.of("Other Sources", "Other Test Sources"),
                fxmlRoots.stream().map(Location::displayName).toList());

        assertTrue(JavaNewFilePageProvider.fits(ui, fxmlRoots, locations));
        assertTrue(JavaNewFilePageProvider.fits(resources, fxmlRoots, locations));
        assertFalse("not among the Java sources of a project with resources",
                JavaNewFilePageProvider.fits(java, fxmlRoots, locations));
        assertTrue("on the project, the page puts it where it goes",
                JavaNewFilePageProvider.fits(java.getParent().getParent().getParent(), fxmlRoots, locations));
        assertTrue(JavaNewFilePageProvider.fits(null, fxmlRoots, locations));

        assertTrue(JavaNewFilePageProvider.fits(testJava, javaRoots, locations));
        assertFalse("a Java class is not offered among the resources",
                JavaNewFilePageProvider.fits(ui, javaRoots, locations));

        // A project with no resources of its own, as one of Ant: the file goes with the classes.
        assertEquals(javaRoots, FxmlNewFilePageProvider.resourcesOf(javaRoots, javaRoots));
        assertTrue(JavaNewFilePageProvider.fits(java, javaRoots, javaRoots));
    }
}
