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
package org.netbeans.modules.nbfx.platform.templates;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateIds;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * The templates of a configuration, listed as NetBeans lists them and created from with its
 * builder: on a configuration in memory, laid out as the layers of NetBeans lay theirs.
 */
public class TemplateServiceTest {

    private FileObject templates;
    private FileObject target;
    private TemplateService service;

    @Before
    public void setUp() throws IOException {
        FileObject config = FileUtil.createMemoryFileSystem().getRoot();
        templates = config.createFolder(TemplateIds.ROOT);
        target = FileUtil.createMemoryFileSystem().getRoot().createFolder("project");
        service = new TemplateService(() -> templates);
    }

    @Test
    public void categoriesAndTemplatesComeInTheOrderOfTheirPositions() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        FileObject java = category("Classes", "Java", 900);
        template(java, "Interface.java", "Java Interface", 200, "");
        template(java, "Class.java", "Java Class", 100, "");
        template(other, "file", "Empty File", 2000, "");

        List<TemplateCategory> categories = service.categories();

        assertEquals(List.of("Java", "Other"), categories.stream().map(TemplateCategory::displayName).toList());
        assertEquals("Templates/Classes", categories.get(0).id());
        assertEquals(List.of("Java Class", "Java Interface"),
                categories.get(0).templates().stream().map(Template::displayName).toList());
    }

    @Test
    public void aTemplateSaysWhatItsLayerSaysOfIt() throws Exception {
        FileObject java = category("Classes", "Java", 900);
        FileObject file = template(java, "Class.java", "Java Class", 100, "");
        file.setAttribute("templateCategory", "java-classes, java-classes-basic");
        file.setAttribute("iconBase", "org/example/class.png");
        file.setAttribute("instantiatingWizardURL", new java.net.URI("file:/docs/Class.html").toURL());
        file.setAttribute("targetName", "NewType");
        FileObject plain = template(java, "Plain.txt", "", 200, "");
        plain.setAttribute("requireProject", Boolean.FALSE);

        Template template = service.find("Templates/Classes/Class.java").orElseThrow();
        assertEquals("Java Class", template.displayName());
        assertEquals(Set.of("java-classes", "java-classes-basic"), template.kinds());
        assertEquals("nbresloc:/org/example/class.png", template.icon());
        assertEquals("file:/docs/Class.html", template.description());
        assertEquals("NewType", template.targetName());
        assertEquals("Class", template.name());
        assertEquals("java", template.extension());
        // A template is of a project unless it says it is not.
        assertTrue(template.requiresProject());
        assertFalse(template.folder());

        Template unnamed = service.find("Templates/Classes/Plain.txt").orElseThrow();
        assertEquals("with no name of its own, its file's", "Plain.txt", unnamed.displayName());
        assertEquals("", unnamed.icon());
        assertEquals("", unnamed.description());
        assertFalse(unnamed.requiresProject());
        assertTrue(unnamed.kinds().isEmpty());
    }

    @Test
    public void whatIsNotToChooseFromIsLeftOut() throws IOException {
        FileObject java = category("Classes", "Java", 900);
        template(java, "Class.java", "Java Class", 100, "");
        // A file that templates are made with, and is not one.
        java.createData("Helper.txt");
        // The project templates are not files to create.
        FileObject projects = category("Project", "Projects", 100);
        projects.setAttribute("simple", Boolean.FALSE);
        template(projects, "App", "Application", 100, "");
        // What templates include.
        FileObject licenses = category("Licenses", "Licenses", 200);
        licenses.setAttribute("templateCategory", "invisible");
        template(licenses, "license-default.txt", "Default", 100, "");
        FileObject properties = category("Properties", "Properties", 300);
        properties.setAttribute("templateCategory", "helper-files");
        template(properties, "User.properties", "User", 100, "");
        // A category with nothing in it, and one with a template only deeper in it.
        category("Empty", "Empty", 400);
        FileObject outer = category("Outer", "Outer", 1500);
        FileObject inner = outer.createFolder("Inner");
        inner.setAttribute("displayName", "Inner");
        template(inner, "Deep.txt", "Deep", 100, "");
        // A template right under the root has no category.
        template(templates, "Stray.txt", "Stray", 50, "");

        List<TemplateCategory> categories = service.categories();

        assertEquals(List.of("Java", "Outer"), categories.stream().map(TemplateCategory::displayName).toList());
        assertEquals(List.of("Java Class"),
                categories.get(0).templates().stream().map(Template::displayName).toList());
        assertTrue(categories.get(1).templates().isEmpty());
        assertEquals("Deep", categories.get(1).categories().get(0).templates().get(0).displayName());
        assertEquals(List.of("Deep"), categories.get(1).allTemplates().stream().map(Template::displayName).toList());
        assertTrue(service.find("Templates/Licenses/license-default.txt").isEmpty());
        assertTrue(service.find("Templates/Stray.txt").isEmpty());
    }

    @Test
    public void aConfigurationWithoutTemplatesHasNone() {
        assertTrue(new TemplateService(() -> null).categories().isEmpty());
    }

    @Test
    public void aFileIsCreatedFromTheTextOfItsTemplate() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        template(other, "notes.txt", "Notes", 100, "Things to do\n");
        Template template = service.find("Templates/Other/notes.txt").orElseThrow();

        List<FileObject> created = service.create(TemplateRequest.of(template, target).withName("today"));

        assertEquals(1, created.size());
        assertEquals("today.txt", created.get(0).getNameExt());
        assertEquals(target, created.get(0).getParent());
        assertEquals("Things to do\n", created.get(0).asText());
        // What says how to list the template says nothing of the file.
        assertNull(created.get(0).getAttribute("template"));
        assertNull(created.get(0).getAttribute("displayName"));
    }

    @Test
    public void aScriptedTemplateIsToldTheNameAndWhatTheRequestAdds() throws IOException {
        FileObject java = category("Classes", "Java", 900);
        FileObject file = template(java, "Class.java", "Java Class", 100,
                "<#if package?? && package != \"\">package ${package};\n\n</#if>public class ${name} {\n}\n");
        file.setAttribute("javax.script.ScriptEngine", "freemarker");
        Template template = service.find("Templates/Classes/Class.java").orElseThrow();

        FileObject plain = service.create(TemplateRequest.of(template, target).withName("Plain")).get(0);
        FileObject placed = service.create(TemplateRequest.of(template, target).withName("Placed")
                .withParameter("package", "org.example")).get(0);

        assertEquals("Plain.java", plain.getNameExt());
        assertEquals("public class Plain {\n}\n", plain.asText());
        assertEquals("package org.example;\n\npublic class Placed {\n}\n", placed.asText());
    }

    @Test
    public void withoutANameTheTemplateGivesIt() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        template(other, "notes.txt", "Notes", 100, "x");
        Template template = service.find("Templates/Other/notes.txt").orElseThrow();

        FileObject created = service.create(TemplateRequest.of(template, target)).get(0);

        assertEquals("notes.txt", created.getNameExt());
    }

    @Test
    public void aNameThatIsTakenFailsAndCreatesNothing() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        template(other, "notes.txt", "Notes", 100, "new");
        Template template = service.find("Templates/Other/notes.txt").orElseThrow();
        write(target.createData("today.txt"), "old");

        IOException failure = assertThrows(IOException.class,
                () -> service.create(TemplateRequest.of(template, target).withName("today")));

        assertTrue(failure.getMessage(), failure.getMessage().contains("today.txt"));
        assertEquals(1, target.getChildren().length);
        assertEquals("old", target.getFileObject("today.txt").asText());
        assertThrows("a file is not named with a path", IOException.class,
                () -> service.create(TemplateRequest.of(template, target).withName("sub/today")));
    }

    @Test
    public void aFolderIsCreatedEmptyWithTheFoldersOnItsWay() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        FileObject folder = other.createFolder("Folder");
        folder.setAttribute("template", Boolean.TRUE);
        folder.setAttribute("displayName", "Folder");
        folder.setAttribute("requireProject", Boolean.FALSE);
        Template template = service.find(TemplateIds.FOLDER).orElseThrow();
        assertTrue(template.folder());
        assertEquals("", template.extension());

        FileObject created = service.create(TemplateRequest.of(template, target).withName("a/b.c")).get(0);

        assertTrue(created.isFolder());
        assertEquals("project/a/b.c", created.getPath());
        assertEquals(0, created.getChildren().length);
        assertNull("nothing of the template is on the folder", created.getAttribute("requireProject"));
        assertNotNull(target.getFileObject("a"));
        assertThrows("it exists", IOException.class,
                () -> service.create(TemplateRequest.of(template, target).withName("a/b.c")));
        assertThrows("no name", IOException.class, () -> service.create(TemplateRequest.of(template, target)));
        for (String bad : List.of("../out", "a//b", "/a", "a/", ".")) {
            assertThrows(bad, IOException.class,
                    () -> service.create(TemplateRequest.of(template, target).withName(bad)));
        }
        assertEquals(1, target.getChildren().length);
    }

    @Test
    public void aTemplateThatIsGoneOrAFolderThatIsFailWithTheirReason() throws IOException {
        FileObject other = category("Other", "Other", 2100);
        FileObject file = template(other, "notes.txt", "Notes", 100, "x");
        Template template = service.find("Templates/Other/notes.txt").orElseThrow();
        FileObject gone = target.createFolder("gone");
        gone.delete();

        assertThrows(IOException.class, () -> service.create(TemplateRequest.of(template, gone).withName("a")));
        file.delete();
        IOException failure = assertThrows(IOException.class,
                () -> service.create(TemplateRequest.of(template, target).withName("a")));
        assertTrue(failure.getMessage(), failure.getMessage().contains("Templates/Other/notes.txt"));
        assertEquals(0, target.getChildren().length);
    }

    private FileObject category(String name, String displayName, int position) throws IOException {
        FileObject folder = templates.createFolder(name);
        folder.setAttribute("displayName", displayName);
        folder.setAttribute("position", position);
        return folder;
    }

    private static FileObject template(FileObject folder, String name, String displayName, int position,
            String text) throws IOException {
        FileObject file = folder.createData(name);
        write(file, text);
        file.setAttribute("template", Boolean.TRUE);
        if (!displayName.isEmpty()) {
            file.setAttribute("displayName", displayName);
        }
        file.setAttribute("position", position);
        return file;
    }

    private static void write(FileObject file, String text) throws IOException {
        try (OutputStream out = file.getOutputStream()) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }
}
