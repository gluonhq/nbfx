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
package org.netbeans.api.nbfx.templates;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** What the types of the templates contract do by themselves, whatever implements the services. */
public class TemplateContractTest {

    private static Template template(String id, boolean folder, String... kinds) {
        return new Template(id, id, "", "", Set.of(kinds), true, "", folder);
    }

    @Test
    public void aTemplateIsNamedAfterItsFile() {
        assertEquals("Class", template("Templates/Classes/Class.java", false).name());
        assertEquals("java", template("Templates/Classes/Class.java", false).extension());
        assertEquals("package-info", template("Templates/Classes/package-info.java", false).name());
        assertEquals("file", template("Templates/Other/file", false).name());
        assertEquals("", template("Templates/Other/file", false).extension());
        // A file that is all extension is all name.
        assertEquals(".gitignore", template("Templates/Other/.gitignore", false).name());
        assertEquals("", template("Templates/Other/.gitignore", false).extension());
        // The dot in the name of a folder is part of its name.
        assertEquals("Folder.d", template("Templates/Other/Folder.d", true).name());
        assertEquals("", template("Templates/Other/Folder.d", true).extension());
    }

    @Test
    public void aProjectIsOfferedTheKindsItHasAUseFor() {
        Template java = template("Templates/Classes/Class.java", false, "java-classes", "java-classes-basic");
        Template any = template("Templates/Other/Template.md", false);

        assertTrue(java.isOfferedFor(List.of("simple-files", "java-classes")));
        assertFalse(java.isOfferedFor(List.of("simple-files", "XML")));
        assertTrue("a project that names no kind takes them all", java.isOfferedFor(List.of()));
        assertTrue("a template of no kind is for every project", any.isOfferedFor(List.of("XML")));
        assertFalse(java.isOfferedWithoutProject());
        assertTrue(new Template("Templates/Other/file", "Empty File", "", "", Set.of(), false, "", false)
                .isOfferedWithoutProject());
    }

    @Test
    public void aCategoryIsFilteredWithWhatIsInsideIt() {
        Template javaClass = template("Templates/Classes/Class.java", false, "java-classes");
        Template form = template("Templates/GUIForms/JPanel.java", false, "java-forms");
        Template test = template("Templates/Classes/Tests/Test.java", false, "junit");
        TemplateCategory tests = new TemplateCategory("Templates/Classes/Tests", "Tests", List.of(), List.of(test));
        TemplateCategory java = new TemplateCategory("Templates/Classes", "Java", List.of(tests), List.of(javaClass));
        TemplateCategory forms = new TemplateCategory("Templates/GUIForms", "Forms", List.of(), List.of(form));
        TemplateRegistry registry = () -> List.of(java, forms);

        assertEquals(List.of(javaClass, test), java.allTemplates());
        List<TemplateCategory> offered = registry.categories(
                template -> template.isOfferedFor(List.of("java-classes")));
        assertEquals("the category left with nothing is gone", 1, offered.size());
        assertEquals(List.of(javaClass), offered.get(0).templates());
        assertTrue("and so is the one inside", offered.get(0).categories().isEmpty());
        assertEquals(List.of(test), registry.categories(t -> t.kinds().contains("junit")).get(0).allTemplates());
        assertTrue(registry.categories(template -> false).isEmpty());
        assertEquals(test, registry.find("Templates/Classes/Tests/Test.java").orElseThrow());
        assertTrue(registry.find("Templates/Classes/Gone.java").isEmpty());
    }

    @Test
    public void aRequestDoesNotChange() throws IOException {
        FileObject folder = FileUtil.createMemoryFileSystem().getRoot();
        Template template = template("Templates/Classes/Class.java", false);
        TemplateRequest request = TemplateRequest.of(template, folder);

        TemplateRequest named = request.withName("  Main ").withParameter("package", "org.example");

        assertEquals("", request.name());
        assertTrue(request.parameters().isEmpty());
        assertEquals("Main", named.name());
        assertEquals("org.example", named.parameters().get("package"));
        assertEquals(template, named.template());
        assertEquals(folder, named.folder());
        assertThrows(UnsupportedOperationException.class, () -> named.parameters().put("x", "y"));
        assertThrows(NullPointerException.class, () -> TemplateRequest.of(null, folder));
        assertThrows(NullPointerException.class, () -> request.withParameter("x", null));
    }
}
