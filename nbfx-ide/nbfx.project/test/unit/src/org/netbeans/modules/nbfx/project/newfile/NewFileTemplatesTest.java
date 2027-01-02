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

import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Which templates New File offers: those it has a page for, among those that apply. */
public class NewFileTemplatesTest {

    private static final String FOLDER = "Templates/NewFileTemplatesTest";
    private FileObject folder;
    private final NewFilePageProvider forms = new NewFilePageProvider() {
        @Override
        public boolean handles(Template template) {
            return template.kinds().contains("handled");
        }

        @Override
        public NewFilePage createPage(Template template, NewFilePlace place) {
            throw new AssertionError("not asked for a page to list the templates");
        }

        @Override
        public boolean appliesTo(Template template, NewFilePlace place) {
            return place.folder() != null;
        }
    };

    @Before
    public void setUp() throws Exception {
        folder = FileUtil.createFolder(FileUtil.getConfigRoot(), FOLDER);
    }

    @After
    public void tearDown() throws Exception {
        folder.delete();
    }

    private Template registered(String name, boolean ownWizard, boolean requiresProject, String... kinds)
            throws Exception {
        FileObject file = folder.createData(name);
        if (ownWizard) {
            // As a layer names the Swing wizard of a template; only the name is looked at.
            file.setAttribute("instantiatingIterator", "a wizard");
        }
        return new Template(FOLDER + '/' + name, name, "", "", Set.of(kinds), requiresProject, "", false);
    }

    @Test
    public void aTemplateWithAWizardOfItsOwnNeedsAProviderForIt() throws Exception {
        Template plain = registered("plain.css", false, true);
        Template wizard = registered("Form.java", true, true);
        Template handled = registered("Class.java", true, true, "handled");

        assertTrue("a name and a folder are all it needs", NewFileTemplates.hasPage(plain, List.of()));
        assertFalse(NewFileTemplates.hasPage(wizard, List.of(forms)));
        assertTrue(NewFileTemplates.hasPage(handled, List.of(forms)));
        assertFalse("without the language module it is not offered", NewFileTemplates.hasPage(handled, List.of()));
        assertTrue("the folder is created by New File itself",
                NewFileTemplates.hasPage(NewFileFixtures.folder(), List.of()));
    }

    @Test
    public void theFormBesideAClassWithAWizardIsNotAFileToAskFor() throws Exception {
        registered("JFrame.java", true, true);
        Template form = registered("JFrame.form", false, true);
        registered("Plain.java", false, true);
        Template notes = registered("Plain.txt", false, true);

        assertFalse("it is created with the class, by the wizard of the class",
                NewFileTemplates.hasPage(form, List.of()));
        assertTrue("beside a template with no wizard it is a template as any other",
                NewFileTemplates.hasPage(notes, List.of()));
    }

    @Test
    public void whereThereIsNoProjectOnlyWhatNeedsNoneIsOffered() throws Exception {
        Template ofProject = registered("plain.css", false, true);
        Template ofNone = registered("notes.md", false, false);
        Template wizard = registered("Form.java", true, false);
        TemplateRegistry registry = () -> List.of(
                new TemplateCategory(FOLDER, "Test", List.of(), List.of(ofProject, ofNone, wizard)));

        List<TemplateCategory> offered = NewFileTemplates.offered(registry, null, List.of(forms));

        assertEquals(List.of(ofNone), offered.getFirst().templates());
    }

    @Test
    public void aTemplateIsPutForwardWhereItsProviderSaysAndAPlainOneAnywhere() throws Exception {
        Template plain = registered("notes.txt", false, false);
        Template handled = registered("Panel.java", true, true, "handled");
        NewFilePlace onFolder = new NewFilePlace(null, folder);
        NewFilePlace nowhere = new NewFilePlace(null, null);

        assertTrue(NewFileTemplates.appliesTo(handled, onFolder, List.of(forms)));
        assertFalse(NewFileTemplates.appliesTo(handled, nowhere, List.of(forms)));
        assertTrue(NewFileTemplates.appliesTo(plain, nowhere, List.of(forms)));
    }
}
