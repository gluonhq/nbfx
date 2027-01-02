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

import static org.junit.Assert.assertNotNull;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Java;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Inherits;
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
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Kind;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The page of a Java type and of a package: what it proposes, what it refuses, what it creates. */
public class JavaTargetPageTest {

    private final Template javaClass = template("Templates/Classes/Class.java");
    private final List<TemplateRequest> requests = new ArrayList<>();
    private final TemplateCreator creator = new TemplateCreator() {
        @Override
        public List<FileObject> create(TemplateRequest request) throws IOException {
            requests.add(request);
            FileObject file = request.folder().createData(request.name() + ".java");
            // As the templates of NetBeans write it where the licence is empty.
            try (java.io.OutputStream out = file.getOutputStream()) {
                out.write(("\n  \npackage x;\n\nclass " + request.name() + " {\n}\n").getBytes());
            }
            return List.of(file);
        }
    };
    private FileObject main;
    private FileObject test;
    private FileObject ui;
    private List<Location> locations;

    private static Template template(String id) {
        return new Template(id, id, "", "", Set.of("java-classes"), true, "", false);
    }

    @Before
    public void setUp() throws Exception {
        FileObject project = FileUtil.createMemoryFileSystem().getRoot().createFolder("app");
        main = FileUtil.createFolder(project, "src/main/java");
        test = FileUtil.createFolder(project, "src/test/java");
        ui = FileUtil.createFolder(main, "org/example/ui");
        ui.createData("NewClass.java");
        FileUtil.createData(test, "org/example/AppTest.java");
        locations = List.of(new Location("Source Packages", main), new Location("Test Packages", test));
    }

    private JavaTargetPage page(Template template, Kind kind, FileObject folder) {
        return new JavaTargetPage(template, kind, locations, folder, "My App", creator, Runnable::run);
    }

    @Test
    public void aTypeIsProposedInThePackageOfTheFolderNewWasAskedOn() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage page = page(javaClass, Kind.TYPE, ui);

            assertEquals("NewClass1", page.nameField().getText());
            assertEquals("Source Packages", page.locationBox().getValue().displayName());
            assertEquals("org.example.ui", page.packageBox().getEditor().getText());
            assertEquals(List.of("", "org.example.ui"), page.packageBox().getItems());
            assertTrue(page.createdField().getText().replace('\\', '/')
                    .endsWith("src/main/java/org/example/ui/NewClass1.java"));
            assertTrue(page.isValid());
            assertNull(page.getMessage());

            // Another source root has other packages; what is typed stays.
            page.locationBox().setValue(locations.get(1));
            assertEquals(List.of("", "org.example"), page.packageBox().getItems());
            assertEquals("org.example.ui", page.packageBox().getEditor().getText());
            assertTrue(page.createdField().getText().replace('\\', '/')
                    .endsWith("src/test/java/org/example/ui/NewClass1.java"));
        });
    }

    @Test
    public void itSaysWhyATypeWillNotDo() throws Exception {
        FileUtil.createData(main, "org/example/notes");
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage page = page(javaClass, Kind.TYPE, ui);
            int[] changes = {0};
            page.setChangeListener(() -> changes[0]++);

            page.nameField().setText("");
            assertEquals(WizardMessage.Kind.INFO, page.getMessage().kind());
            assertFalse(page.isValid());
            assertEquals(1, changes[0]);

            page.nameField().setText("New Class");
            assertEquals(WizardMessage.Kind.ERROR, page.getMessage().kind());
            page.nameField().setText("NewClass");
            assertTrue(page.getMessage().text(), page.getMessage().text().contains("NewClass.java"));
            assertFalse(page.isValid());

            page.nameField().setText("Main");
            assertTrue(page.isValid());
            page.packageBox().getEditor().setText("org..example");
            assertFalse(page.isValid());
            page.packageBox().getEditor().setText("org.example.notes.deep");
            assertFalse("a file is in the way of the package", page.isValid());
            page.packageBox().getEditor().setText("org.example.fresh");
            assertTrue("a package that is not there yet is created", page.isValid());

            page.packageBox().getEditor().setText("");
            assertTrue("the default package is allowed", page.isValid());
            assertEquals(WizardMessage.Kind.WARNING, page.getMessage().kind());
        });
    }

    @Test
    public void aNameWrittenWithItsPackageSaysThePackage() throws Exception {
        JavaTargetPage page = JavaFxTestSupport.onFx(() -> {
            JavaTargetPage created = page(javaClass, Kind.TYPE, ui);
            created.nameField().setText("org.example.model.Order");
            assertEquals("org.example.model", created.packageBox().getEditor().getText());
            assertTrue(created.isValid());
            assertTrue(created.createdField().getText().replace('\\', '/')
                    .endsWith("src/main/java/org/example/model/Order.java"));
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        FileObject file = task.create().get(0);

        assertEquals("app/src/main/java/org/example/model/Order.java", file.getPath());
        assertEquals("no empty line is left at the start", "package x;\n\nclass Order {\n}\n", file.asText());
        assertEquals("Order", requests.get(0).name());
        assertEquals("the template is told the package it was shown",
                "org.example.model", requests.get(0).parameters().get("package"));
    }

    @Test
    public void aPackageIsAFolderNamedWithDots() throws Exception {
        Template packageTemplate = template("Templates/Classes/Package");
        JavaTargetPage page = JavaFxTestSupport.onFx(() -> {
            JavaTargetPage created = page(packageTemplate, Kind.PACKAGE, ui);
            assertEquals("org.example.ui.newpackage", created.nameField().getText());
            created.nameField().setText("org.example.ui");
            assertFalse("it is there", created.isValid());
            created.nameField().setText("org.example.");
            assertFalse(created.isValid());
            created.nameField().setText("org.example.model.io");
            assertTrue(created.isValid());
            assertTrue(created.createdField().getText().replace('\\', '/')
                    .endsWith("src/main/java/org/example/model/io"));
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        FileObject folder = task.create().get(0);

        assertTrue(folder.isFolder());
        assertEquals("app/src/main/java/org/example/model/io", folder.getPath());
        assertTrue("no template is behind a package", requests.isEmpty());
    }

    @Test
    public void theFilesWithANameOfTheirOwnKeepIt() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage info = page(template("Templates/Classes/package-info.java"), Kind.PACKAGE_INFO, main);
            assertEquals("package-info", info.nameField().getText());
            assertFalse(info.nameField().isEditable());
            assertFalse("it is of a package", info.isValid());
            assertEquals(WizardMessage.Kind.INFO, info.getMessage().kind());
            info.packageBox().getEditor().setText("org.example");
            assertTrue(info.isValid());
            assertEquals(info.packageBox().getEditor(), info.getInitialFocus());

            JavaTargetPage module = page(template("Templates/Classes/module-info.java"), Kind.MODULE_INFO, ui);
            assertEquals("module-info", module.nameField().getText());
            assertTrue("it is at the source root, whatever was selected", module.packageBox().isDisable());
            assertTrue(module.createdField().getText().replace('\\', '/').endsWith("src/main/java/module-info.java"));
            assertTrue(module.isValid());
            assertNull(module.getMessage());
        });
        JavaTargetPage module = JavaFxTestSupport.onFx(
                () -> page(template("Templates/Classes/module-info.java"), Kind.MODULE_INFO, ui));
        NewFileTask task = JavaFxTestSupport.onFx(() -> module.createTask());
        task.create();
        assertEquals("My.App", requests.get(0).parameters().get("moduleName"));
        assertEquals(main, requests.get(0).folder());
    }

    /** Finds two types, whatever is asked: a class when classes are asked for, an interface if not. */
    private final JavaTypes types = (root, prefix, interfaces, limit) -> interfaces
            ? List.of(new JavaTypes.Found("java.io.Serializable"), new JavaTypes.Found("org.example.Sized"))
            : List.of(new JavaTypes.Found("javafx.scene.layout.Pane"));

    private JavaTargetPage page(Inherits inherits, int neededLevel, String sourceLevel) {
        return new JavaTargetPage(javaClass, Kind.TYPE, new Java(inherits, neededLevel, types, Runnable::run, root -> sourceLevel),
                locations, ui, "My App", creator, Runnable::run);
    }

    @Test
    public void aClassIsToldWhatItExtendsAndImplementsEachWithItsPackage() throws Exception {
        JavaTargetPage page = JavaFxTestSupport.onFx(() -> {
            JavaTargetPage created = page(Inherits.SUPERCLASS_AND_INTERFACES, 0, null);
            created.nameField().setText("Order");
            created.superclassField().setText("Base");
            created.interfacesField().setText("Runnable, java.io.Serializable ,");
            assertTrue(created.isValid());
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        task.create();

        assertEquals("one of its package, when it is written without one",
                "org.example.ui.Base", requests.get(0).parameters().get("superclass"));
        assertEquals("one on each line, as the templates of NetBeans read them",
                "java.lang.Runnable\njava.io.Serializable", requests.get(0).parameters().get("interfaces"));
    }

    @Test
    public void whatATypeCannotExtendIsNotAskedForNorGiven() throws Exception {
        JavaTargetPage page = JavaFxTestSupport.onFx(() -> {
            JavaTargetPage created = page(Inherits.INTERFACES, 0, null);
            assertNull("an enum has no superclass to name", created.superclassField().getParent());
            assertNotNull(created.interfacesField().getParent());
            created.superclassField().setText("not asked for, so not looked at: <>");
            assertTrue(created.isValid());
            assertNull(page(Inherits.NOTHING, 0, null).interfacesField().getParent());
            return created;
        });
        NewFileTask task = JavaFxTestSupport.onFx(() -> page.createTask());

        task.create();

        assertFalse(requests.get(0).parameters().containsKey("superclass"));
        assertFalse(requests.get(0).parameters().containsKey("interfaces"));
    }

    @Test
    public void itSaysWhenWhatIsExtendedIsNoNameOfAType() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage page = page(Inherits.SUPERCLASS_AND_INTERFACES, 0, null);
            int[] changes = {0};
            page.setChangeListener(() -> changes[0]++);

            page.superclassField().setText("List<String>");
            assertEquals(WizardMessage.Kind.ERROR, page.getMessage().kind());
            assertEquals(1, changes[0]);
            page.superclassField().setText("java.util.AbstractList");
            assertTrue(page.isValid());

            page.interfacesField().setText("Runnable; Cloneable");
            assertFalse(page.isValid());
            page.interfacesField().setText("Runnable, Cloneable");
            assertTrue(page.isValid());
        });
    }

    @Test
    public void aTypeIsSuggestedByTheStartOfItsNameAndWrittenWithItsPackage() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage page = page(Inherits.SUPERCLASS_AND_INTERFACES, 0, null);

            page.superclassField().setText("P");
            assertTrue("not from one letter", page.superclassSuggestions().shown().isEmpty());
            page.superclassField().setText("Pa");
            assertEquals(List.of(new JavaTypes.Found("javafx.scene.layout.Pane")), page.superclassSuggestions().shown());
            page.superclassSuggestions().choose(page.superclassSuggestions().shown().get(0));
            assertEquals("javafx.scene.layout.Pane", page.superclassField().getText());
            assertTrue("what was chosen is not suggested for", page.superclassSuggestions().shown().isEmpty());

            // In a field of several, it is the last that is suggested for and replaced.
            page.interfacesField().setText("java.lang.Runnable, Si");
            assertEquals(2, page.interfacesSuggestions().shown().size());
            page.interfacesSuggestions().choose(page.interfacesSuggestions().shown().get(1));
            assertEquals("java.lang.Runnable, org.example.Sized", page.interfacesField().getText());
            page.interfacesField().setText("java.lang.Runnable, org.example.Si");
            assertTrue("a name written with its package is known", page.interfacesSuggestions().shown().isEmpty());
        });
    }

    @Test
    public void itWarnsWhenTheSourcesAreOfALevelBelowTheOneTheTemplateNeeds() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            JavaTargetPage below = page(Inherits.NOTHING, 16, "11");
            assertEquals(WizardMessage.Kind.WARNING, below.getMessage().kind());
            assertTrue(below.getMessage().text(), below.getMessage().text().contains("16"));
            assertTrue("a warning does not stop Finish", below.isValid());
            // An error is said first.
            below.nameField().setText("1x");
            assertEquals(WizardMessage.Kind.ERROR, below.getMessage().kind());

            assertNull(page(Inherits.NOTHING, 16, "17").getMessage());
            assertEquals(WizardMessage.Kind.WARNING, page(Inherits.NOTHING, 9, "1.8").getMessage().kind());
            assertNull("a level that is not known is not judged", page(Inherits.NOTHING, 16, null).getMessage());
        });
    }
}
