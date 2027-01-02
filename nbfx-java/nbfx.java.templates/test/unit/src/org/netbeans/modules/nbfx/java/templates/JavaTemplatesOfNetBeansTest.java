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
}
