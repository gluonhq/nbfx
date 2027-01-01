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
package org.netbeans.modules.nbfx.project.templates;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.modules.nbfx.project.templates.TemplateStore.Entry;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** What the Template Manager does to the templates of the configuration. */
public class TemplateStoreTest {

    private FileObject templates;
    private FileObject java;
    private FileObject javaClass;
    private FileObject javaInterface;
    private FileObject other;
    private FileObject disk;
    private TemplateStore store;

    @Before
    public void setUp() throws Exception {
        templates = FileUtil.createMemoryFileSystem().getRoot().createFolder("Templates");
        other = category("Other", "Other", 2100);
        java = category("Classes", "Java", 900);
        javaInterface = template(java, "Interface.java", "Java Interface", 200);
        javaClass = template(java, "Class.java", "Java Class", 100);
        // What templates are made with, and is none.
        java.createData("Helper.txt").setAttribute("position", 150);
        disk = FileUtil.createMemoryFileSystem().getRoot().createFolder("home");
        store = new TemplateStore(() -> templates);
    }

    private FileObject category(String name, String shown, int position) throws IOException {
        FileObject folder = templates.createFolder(name);
        folder.setAttribute("displayName", shown);
        folder.setAttribute("position", position);
        return folder;
    }

    private static FileObject template(FileObject folder, String name, String shown, int position)
            throws IOException {
        FileObject file = folder.createData(name);
        file.setAttribute("template", Boolean.TRUE);
        file.setAttribute("displayName", shown);
        file.setAttribute("position", position);
        // As the configuration says of a file a module gives.
        file.setAttribute(TemplateStore.LAYERS, new URL[] {new URL("file:/modules/layer.xml")});
        return file;
    }

    private static void write(FileObject file, String text) throws IOException {
        try (OutputStream out = file.getOutputStream()) {
            out.write(text.getBytes());
        }
    }

    private List<String> names(FileObject folder) {
        for (Entry entry : store.entries()) {
            if (entry.file().equals(folder)) {
                return entry.children().stream().map(Entry::name).toList();
            }
        }
        throw new AssertionError(folder + " is not listed");
    }

    @Test
    public void theFoldersAndTheirTemplatesAreListedInTheirOrder() throws Exception {
        FileObject folderTemplate = other.createFolder("Folder");
        folderTemplate.setAttribute("template", Boolean.TRUE);
        folderTemplate.createData("inside.txt");
        // A folder New File does not list is listed here: its files are changed here.
        FileObject properties = category("Properties", "Settings", 3000);
        properties.setAttribute("templateCategory", "helper-files");
        // The templates of projects are no files to create, and not listed here either.
        FileObject projects = category("Project", "Projects", 100);
        projects.setAttribute("simple", Boolean.FALSE);
        template(projects, "App", "Application", 100);
        properties.createData("User.properties");

        List<Entry> entries = store.entries();

        assertEquals(List.of("Java", "Other", "Settings"), entries.stream().map(Entry::name).toList());
        assertTrue(entries.get(0).category());
        assertEquals("what is no template is not listed", List.of("Java Class", "Java Interface"), names(java));
        Entry folder = entries.get(1).children().get(0);
        assertFalse("a folder that is a template is one, and not a place for others", folder.category());
        assertTrue(folder.children().isEmpty());
        assertEquals("the settings, which are what their folder is for", List.of("User.properties"),
                names(properties));
        assertEquals(properties.getFileObject("User.properties"), store.settings());
    }

    @Test
    public void aFileOfTheDiskIsAddedAsATemplateThatFreeMarkerWrites() throws Exception {
        FileObject source = disk.createData("Presenter.java");
        write(source, "class ${name} {}");
        source.setAttribute("mine", "not of the template");

        FileObject added = store.add(source, java);
        FileObject again = store.add(source, java);

        assertEquals("Templates/Classes/Presenter.java", added.getPath());
        assertEquals("a name that is free", "Presenter_1.java", again.getNameExt());
        assertEquals("class ${name} {}", added.asText());
        assertEquals(Boolean.TRUE, added.getAttribute("template"));
        assertEquals("freemarker", added.getAttribute("javax.script.ScriptEngine"));
        FileObject image = disk.createData("logo.png");
        try (OutputStream out = image.getOutputStream()) {
            out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 13});
        }
        assertNull("what is not text is copied as it is", store.add(image, java).getAttribute("javax.script.ScriptEngine"));
        assertTrue(names(java).contains("Presenter.java"));
        assertFalse("nothing to go back to", store.canRevert(added));
        try {
            store.add(disk, java);
            fail("a folder is no template to add");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("file"));
        }
    }

    @Test
    public void aCopyIsBesideItsTemplateWithAllThatIsSaidOfIt() throws Exception {
        write(javaClass, "class ${name} {}");
        javaClass.setAttribute("templateCategory", "java-classes");
        javaClass.setAttribute("instantiatingIterator", "a wizard");

        FileObject copy = store.duplicate(javaClass);

        assertEquals("Class_1.java", copy.getNameExt());
        assertEquals("class ${name} {}", copy.asText());
        assertEquals("where it is offered", "java-classes", copy.getAttribute("templateCategory"));
        assertNull("not the wizard of Swing of the original", copy.getAttribute("instantiatingIterator"));
        assertEquals(Boolean.TRUE, copy.getAttribute("template"));
        assertFalse("it is of the user", TemplateStore.isOfModule(copy));
        assertEquals(List.of("Java Class", "Copy of Java Class", "Java Interface"), names(java));
    }

    @Test
    public void aNameIsTheOneNewFileShowsAndTheFileKeepsItsOwn() throws Exception {
        store.rename(javaClass, "  Plain Class ");

        assertEquals("Class.java", javaClass.getNameExt());
        assertEquals("Plain Class", javaClass.getAttribute("displayName"));
        assertEquals(List.of("Plain Class", "Java Interface"), names(java));
        try {
            store.rename(javaClass, " ");
            fail("no name");
        } catch (IOException expected) {
            assertEquals("Plain Class", javaClass.getAttribute("displayName"));
        }
    }

    @Test
    public void aTemplateOfAModuleGoesBackToItsNameAndItsText() throws Exception {
        assertFalse("nothing was changed", store.canRevert(javaClass));

        store.rename(javaClass, "Plain Class");
        store.rename(javaClass, "Plainer Class");
        assertTrue(store.canRevert(javaClass));
        store.revert(javaClass);

        assertEquals("the name it had before the first of them", "Java Class", javaClass.getAttribute("displayName"));
        assertFalse(store.canRevert(javaClass));

        // As the configuration says of a file whose text was changed: it gives what takes the change away.
        boolean[] reverted = {false};
        javaClass.setAttribute("removeWritables", (Callable<Void>) () -> {
            reverted[0] = true;
            return null;
        });
        if (javaClass.canRevert()) {
            assertTrue(store.canRevert(javaClass));
            store.revert(javaClass);
            assertTrue(reverted[0]);
        }
    }

    @Test
    public void whatTheUserMadeHasNothingToGoBackTo() throws Exception {
        FileObject mine = store.add(disk.createData("Mine.txt"), other);
        store.rename(mine, "My Notes");

        assertNull("no name is kept to go back to", mine.getAttribute(TemplateStore.ORIGINAL_NAME));
        assertFalse(store.canRevert(mine));
        store.revert(mine);
        assertTrue("it is not deleted for it", mine.isValid());
        assertEquals("My Notes", mine.getAttribute("displayName"));
    }

    @Test
    public void anEntryMovesAmongTheEntriesOfItsFolder() throws Exception {
        assertFalse(store.canMove(javaClass, -1));
        assertTrue(store.canMove(javaClass, 1));
        assertFalse(store.canMove(javaInterface, 1));

        store.move(javaClass, 1);
        assertEquals(List.of("Java Interface", "Java Class"), names(java));
        store.move(javaClass, 1);
        assertEquals("it is the last", List.of("Java Interface", "Java Class"), names(java));
        store.move(javaClass, -1);
        assertEquals(List.of("Java Class", "Java Interface"), names(java));

        store.move(other, -1);
        assertEquals(List.of("Other", "Java"), store.entries().stream().map(Entry::name).toList());
    }

    @Test
    public void aFolderIsMadeAndWhatIsSelectedIsDeleted() throws Exception {
        FileObject mine = store.newFolder(templates, " Mine ");

        assertEquals("Templates/Mine", mine.getPath());
        assertTrue(store.entries().stream().anyMatch(entry -> entry.name().equals("Mine") && entry.category()));
        for (String bad : new String[] {"", "a/b", ".hidden", "Mine"}) {
            try {
                store.newFolder(templates, bad);
                fail(bad);
            } catch (IOException expected) {
                assertTrue(mine.isValid());
            }
        }

        store.delete(javaClass);
        assertEquals(List.of("Java Interface"), names(java));
        store.delete(java);
        assertEquals(List.of("Other", "Mine"), store.entries().stream().map(Entry::name).toList());
    }

    @Test
    public void aFileOfTheTemplatesOfTheConfigurationIsToldFromAnyOther() throws Exception {
        FileObject ofConfiguration = FileUtil.createData(FileUtil.getConfigRoot(), "Templates/Mine/Told.java");
        try {
            assertTrue(TemplateStore.isTemplateFile(ofConfiguration));
            assertFalse("a folder is no file to open", TemplateStore.isTemplateFile(ofConfiguration.getParent()));
            assertFalse("a file of that name elsewhere", TemplateStore.isTemplateFile(disk.createData("Told.java")));
            assertFalse(TemplateStore.isTemplateFile(null));
        } finally {
            ofConfiguration.getParent().delete();
        }
    }

    @Test
    public void whatNewFileDoesNotOfferIsNotListedUnlessTheUserMadeIt() throws Exception {
        FileObject forms = category("GUIForms", "Swing GUI Forms", 1000);
        forms.setAttribute(TemplateStore.LAYERS, new URL[] {new URL("file:/modules/layer.xml")});
        template(forms, "JFrame.java", "JFrame Form", 100);
        FileObject empty = category("JWS", "JWS", 1100);
        empty.setAttribute(TemplateStore.LAYERS, new URL[] {new URL("file:/modules/layer.xml")});
        FileObject licences = category("Licenses", "Licenses", 1200);
        licences.setAttribute("templateCategory", "invisible");
        template(licences, "license-mit.txt", "MIT License", 100);
        TemplateStore asNewFile = new TemplateStore(() -> templates, file -> !file.getPath().contains("GUIForms"));

        List<String> listed = asNewFile.entries().stream().map(Entry::name).toList();
        assertEquals("not the forms nor the folder with nothing; the licences, written into every file",
                List.of("Java", "Licenses", "Other"), listed);

        FileObject mine = asNewFile.duplicate(forms.getFileObject("JFrame.java"));
        assertTrue("a folder of a module with something of the user", asNewFile.entries().stream()
                .anyMatch(entry -> entry.file().equals(forms) && entry.children().size() == 1
                        && entry.children().get(0).file().equals(mine)));
    }
}
