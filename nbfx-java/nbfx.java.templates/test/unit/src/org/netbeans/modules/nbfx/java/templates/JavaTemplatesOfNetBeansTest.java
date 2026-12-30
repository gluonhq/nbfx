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

import java.util.List;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Kind;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The Java templates as NetBeans registers them, read from its layers and created from through
 * the services of the platform: what the pages of this module rely on.
 */
public class JavaTemplatesOfNetBeansTest {

    /**
     * The layer of this module, which a test does not get by itself: the layers are read from
     * the manifests of the jars, and the classes under test are in none.
     */
    @org.openide.util.lookup.ServiceProvider(service = org.openide.filesystems.FileSystem.class)
    public static final class OwnLayer extends org.openide.filesystems.MultiFileSystem {
        /** Reads the layer. */
        public OwnLayer() throws org.xml.sax.SAXException {
            super(new org.openide.filesystems.XMLFileSystem(
                    JavaNewFilePageProvider.class.getResource("resources/layer.xml")));
        }
    }

    private final TemplateRegistry registry = Lookup.getDefault().lookup(TemplateRegistry.class);
    private final TemplateCreator creator = Lookup.getDefault().lookup(TemplateCreator.class);
    private final JavaNewFilePageProvider provider = new JavaNewFilePageProvider();

    @Test
    public void theProviderHandlesTheJavaTemplatesOfNetBeans() {
        assertNotNull(registry);
        assertEquals(Kind.TYPE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Class.java")));
        assertEquals(Kind.TYPE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Interface.java")));
        assertEquals(Kind.TYPE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Enum.java")));
        assertEquals(Kind.TYPE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Record.java")));
        assertEquals(Kind.TYPE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Main.java")));
        assertEquals(Kind.PACKAGE, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/Package")));
        assertEquals(Kind.PACKAGE_INFO, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/package-info.java")));
        assertEquals(Kind.MODULE_INFO, JavaNewFilePageProvider.kindOf(handled("Templates/Classes/module-info.java")));
        assertEquals("Java Class", handled("Templates/Classes/Class.java").displayName());
    }

    @Test
    public void aClassIsWrittenWithItsPackageAndWithoutTheAddressesOfNetBeans() throws Exception {
        FileObject folder = FileUtil.createFolder(FileUtil.createMemoryFileSystem().getRoot(), "org/example");

        List<FileObject> created = creator.create(TemplateRequest.of(handled("Templates/Classes/Class.java"), folder)
                .withName("Order").withParameter("package", "org.example"));

        assertEquals("Order.java", created.get(0).getNameExt());
        String text = created.get(0).asText();
        // An empty line is left where the licence was: the page takes it off what it creates.
        assertTrue(text, text.startsWith("\npackage org.example;"));
        assertTrue(text, text.contains("public class Order {"));
        assertFalse("the licence of NetBeans tells to click its addresses", text.contains("nbfs:"));
    }

    @Test
    public void aModuleIsWrittenWithTheNameItIsGiven() throws Exception {
        FileObject folder = FileUtil.createMemoryFileSystem().getRoot().createFolder("java");

        String text = creator.create(TemplateRequest.of(handled("Templates/Classes/module-info.java"), folder)
                .withName("module-info").withParameter("package", "").withParameter("moduleName", "my.app"))
                .get(0).asText();

        assertTrue(text, text.contains("module my.app {"));
    }

    private Template handled(String id) {
        Template template = registry.find(id).orElseThrow(() -> new AssertionError(id + " is not registered"));
        assertTrue(id, provider.handles(template));
        return template;
    }

    @Test
    public void aClassIsWrittenWithWhatItExtendsAndImplements() throws Exception {
        FileObject folder = FileUtil.createFolder(FileUtil.createMemoryFileSystem().getRoot(), "org/example");
        Template template = handled("Templates/Classes/Class.java");
        assertEquals(JavaTargetPage.Inherits.SUPERCLASS_AND_INTERFACES, JavaNewFilePageProvider.inherits(template));
        assertEquals(JavaTargetPage.Inherits.INTERFACES,
                JavaNewFilePageProvider.inherits(handled("Templates/Classes/Record.java")));
        assertEquals(JavaTargetPage.Inherits.NOTHING,
                JavaNewFilePageProvider.inherits(handled("Templates/Classes/AnnotationType.java")));
        assertEquals(16, JavaNewFilePageProvider.neededLevel(handled("Templates/Classes/Record.java")));
        assertEquals(9, JavaNewFilePageProvider.neededLevel(handled("Templates/Classes/module-info.java")));
        assertEquals(0, JavaNewFilePageProvider.neededLevel(template));

        String text = creator.create(TemplateRequest.of(template, folder).withName("Order")
                .withParameter("package", "org.example")
                .withParameter("superclass", "javafx.scene.layout.Pane")
                .withParameter("interfaces", "java.lang.Runnable\norg.example.Sized\njava.io.Serializable"))
                .get(0).asText();

        assertTrue(text, text.contains("public class Order extends Pane implements Runnable, Sized, Serializable {"));
        assertTrue(text, text.contains("import javafx.scene.layout.Pane;"));
        assertTrue(text, text.contains("import java.io.Serializable;"));
        assertFalse("what is of java.lang or of its package is not imported", text.contains("import java.lang"));
        assertFalse(text, text.contains("import org.example.Sized"));
    }

    @Test
    public void anFxmlFileOfOursNamesItsControllerWhichIsAClassToCreateByItselfToo() throws Exception {
        Template fxml = registry.find(FxmlNewFilePageProvider.FXML).orElseThrow();
        Template controller = FxmlNewFilePageProvider.controller();
        assertEquals("FXML Controller", controller.displayName());
        assertTrue(new FxmlNewFilePageProvider().handles(fxml));
        assertEquals("FXML File", fxml.displayName());
        assertTrue("offered where Java classes are", fxml.kinds().contains("java-classes"));
        boolean[] listed = {false, false};
        registry.categories().forEach(category -> look(category, fxml, controller, listed));
        assertTrue("the file is listed", listed[0]);
        assertTrue("and its controller beside it, a class to create by itself too", listed[1]);
        assertTrue(new JavaNewFilePageProvider().handles(registry.find(FxmlNewFilePageProvider.CONTROLLER).orElseThrow()));
        FileObject root = FileUtil.createMemoryFileSystem().getRoot();

        String scene = creator.create(TemplateRequest.of(fxml, root).withName("main")
                .withParameter("controller", "org.example.MainController")).get(0).asText();
        String plain = creator.create(TemplateRequest.of(fxml, root).withName("plain")).get(0).asText();
        String type = creator.create(TemplateRequest.of(controller, root).withName("MainController")
                .withParameter("package", "org.example").withParameter("fxml", "main.fxml")).get(0).asText();

        assertTrue(scene, scene.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"));
        assertTrue(scene, scene.contains("fx:controller=\"org.example.MainController\">"));
        assertTrue(scene, scene.contains("<?import javafx.scene.layout.AnchorPane?>"));
        assertFalse("the header of the template file is not of the file created", scene.contains("Apache"));
        assertFalse(plain, plain.contains("fx:controller"));
        assertTrue(type, type.contains("package org.example;"));
        assertTrue(type, type.contains("public class MainController {"));
        assertTrue(type, type.contains("The controller of main.fxml."));
        String alone = creator.create(TemplateRequest.of(controller, root).withName("Alone")).get(0).asText();
        assertTrue("created by itself, it names no file", alone.contains(" * An FXML controller."));
        assertFalse(type, type.contains("Apache"));
    }

    private static void look(org.netbeans.api.nbfx.templates.TemplateCategory category, Template fxml,
            Template controller, boolean[] listed) {
        listed[0] |= category.templates().contains(fxml);
        listed[1] |= category.templates().stream().anyMatch(each -> each.id().equals(controller.id()));
        category.categories().forEach(inner -> look(inner, fxml, controller, listed));
    }

    @Test
    public void aJsonFileOfOursIsAnEmptyObject() throws Exception {
        Template json = registry.find("Templates/Other/JsonFile.json").orElseThrow();
        assertEquals("JSON File", json.displayName());
        assertTrue("it needs no project", json.isOfferedWithoutProject());

        FileObject created = creator.create(TemplateRequest.of(json, FileUtil.createMemoryFileSystem().getRoot())
                .withName("settings")).get(0);

        assertEquals("settings.json", created.getNameExt());
        assertEquals("{\n}\n", created.asText());
    }
}
