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
package org.netbeans.modules.nbfx.project.newfile;

import java.util.Set;
import org.junit.Test;
import org.netbeans.api.nbfx.icons.ThemedImageView;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The icon of each kind of file in Choose File Type: found by what the layer names, or by extension. */
public class TemplateIconsTest {

    private static Template template(String id, String icon) {
        return new Template(id, id, icon, "", Set.of(), true, "", false);
    }

    @Test
    public void theIconTheLayerNamesIsTheOneOfThatNameHere() {
        String templates = "nbresloc:/org/netbeans/spi/java/project/support/ui/templates/";
        assertEquals("interface", TemplateIcons.nameOf(template("Templates/Classes/Interface.java", templates + "interface.png")));
        assertEquals("annotation", TemplateIcons.nameOf(template("Templates/Classes/AnnotationType.java", templates + "annotation.png")));
        assertEquals("main-class", TemplateIcons.nameOf(template("Templates/Classes/Main.java",
                "nbresloc:/org/netbeans/modules/java/project/ui/resources/main-class.png")));
        assertEquals("package", TemplateIcons.nameOf(template("Templates/Classes/Package",
                "nbresloc:/org/netbeans/spi/java/project/support/ui/package.gif")));
        // Named otherwise by NetBeans.
        assertEquals("style_sheet", TemplateIcons.nameOf(template("Templates/Other/CascadeStyleSheet.css",
                "nbresloc:/org/netbeans/modules/css/resources/style_sheet_16.png")));
        assertEquals("hint", TemplateIcons.nameOf(template("Templates/Other/HintSample.hint",
                "nbresloc:/org/netbeans/modules/java/hints/declarative/resources/duke.gif")));
    }

    @Test
    public void withoutOneItIsTheIconOfTheExtension() {
        assertEquals("sql", TemplateIcons.nameOf(template("Templates/Other/SQLTemplate.sql", "")));
        assertEquals("html", TemplateIcons.nameOf(template("Templates/Other/xhtml.xhtml", "")));
        assertEquals("markdown", TemplateIcons.nameOf(template("Templates/Other/Template.md", "")));
        assertEquals("yaml", TemplateIcons.nameOf(template("Templates/Other/EmptyYAML.yml", "")));
        assertEquals("jflex", TemplateIcons.nameOf(template("Templates/Grammar/jflexTemplate.flex", "")));
        assertEquals("kotlin", TemplateIcons.nameOf(template("Templates/Classes/Kotlin.kt", "")));
        // The templates of ours.
        assertEquals("json", TemplateIcons.nameOf(template("Templates/Other/JsonFile.json", "")));
        assertEquals("fxml", TemplateIcons.nameOf(template("Templates/JavaFX/FXML.fxml", "")));
        assertEquals("the script of Ant is told by its id", "ant",
                TemplateIcons.nameOf(template("Templates/Other/Project.xml", "")));
        // An icon this module has no drawing of does not hide the one of the extension.
        assertEquals("xmlObject", TemplateIcons.nameOf(template("Templates/XML/some.xml", "nbresloc:/a/b/unknown.gif")));
        assertEquals(TemplateIcons.FILE, TemplateIcons.nameOf(template("Templates/Other/file", "")));
        assertEquals(TemplateIcons.FILE, TemplateIcons.nameOf(template("Templates/Other/thing.xyz", "nbresloc:/a/unknown.png")));
    }

    @Test
    public void everyIconNamedIsThereAndFollowsTheThemeWhereItHasADarkDrawing() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            for (String name : new String[] {"annotation", "ant", "class", "docker_file", "entObject", "enum", "env",
                "find", "fxml", "hint", "html", "interface", "jflex", "json", "kotlin", "main-class", "markdown", "newFile",
                "package", "propertiesObject", "sql", "style_sheet", "toml", "xmlObject", "yaml"}) {
                assertTrue(name, TemplateIcons.has(name));
                ThemedImageView view = (ThemedImageView) TemplateIcons.view(name);
                assertEquals(name, 64, view.getLightImage().getWidth(), 0);
                boolean dark = name.equals("markdown") || name.equals("toml");
                if (dark) {
                    assertNotNull(name, view.getDarkImage());
                } else {
                    assertNull(name, view.getDarkImage());
                }
            }
            assertNotNull(TemplateIcons.view(NewFileFixtures.folder()).getImage());
        });
    }
}
