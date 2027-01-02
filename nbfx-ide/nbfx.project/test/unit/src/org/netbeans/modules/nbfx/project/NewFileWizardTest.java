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
package org.netbeans.modules.nbfx.project;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javafx.scene.Node;
import javafx.scene.control.Label;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.api.nbfx.wizard.WizardPanel;
import org.netbeans.modules.nbfx.project.newfile.NewFileFixtures;
import org.netbeans.modules.nbfx.project.newfile.SimpleTargetPage;
import org.netbeans.modules.nbfx.project.newfile.TemplateChooserPage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** New File: its pages as a template is chosen, whose page each template has, and what Finish does. */
public class NewFileWizardTest {

    private final Template javaClass = NewFileFixtures.file("Templates/Classes/Class.java", "Java Class", "java-classes");
    private final Template css = NewFileFixtures.file("Templates/Other/CascadeStyleSheet.css",
            "Cascading Style Sheet", "simple-files");
    private final TemplateRegistry registry = () -> List.of(
            new TemplateCategory("Templates/Classes", "Java", List.of(), List.of(javaClass)),
            new TemplateCategory("Templates/Other", "Other", List.of(), List.of(css)));
    private final NewFileFixtures.Creator creator = new NewFileFixtures.Creator();
    private final List<FileObject> shown = new ArrayList<>();
    private final List<Template> used = new ArrayList<>();
    private final List<NewFilePlace> javaPlaces = new ArrayList<>();
    private FileObject project;
    private FileObject folder;
    /** The open projects, and the modules of each folder that has some. */
    private final List<FileObject> open = new ArrayList<>();
    private final java.util.Map<FileObject, List<FileObject>> modules = new java.util.HashMap<>() {
        @Override
        public List<FileObject> get(Object key) {
            return getOrDefault(key, List.of());
        }
    };

    /** A language module with a page for Java classes, which creates a file named by the page. */
    private final NewFilePageProvider javaPages = new NewFilePageProvider() {
        @Override
        public boolean handles(Template template) {
            return template.kinds().contains("java-classes");
        }

        @Override
        public NewFilePage createPage(Template template, NewFilePlace place) {
            javaPlaces.add(place);
            return new NewFilePage() {
                @Override
                public String getTitle() {
                    return "Java page";
                }

                @Override
                public Node getComponent() {
                    return new Label("java");
                }

                @Override
                public NewFileTask createTask() {
                    return () -> List.of(place.folder().createData("Made.java"));
                }
            };
        }
    };

    @Before
    public void setUp() throws Exception {
        project = FileUtil.createMemoryFileSystem().getRoot().createFolder("app");
        folder = FileUtil.createFolder(project, "src/app");
    }

    private NewFileWizard wizard(Template template) {
        // What runs in the background runs at once, and what was created is kept.
        return new NewFileWizard(new NewFilePlace(project, folder), template, new NewFileWizard.Services(
                registry, creator, List.of(javaPages), open, modules::get, Runnable::run, used::add, shown::addAll));
    }

    @Test
    public void thePageAfterTheChooserIsTheOneOfTheTemplateChosen() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            NewFileWizard wizard = wizard(null);
            TemplateChooserPage chooser = wizard.chooser();

            assertEquals("New File", wizard.getDisplayName());
            // The first template is chosen as the page opens: Java Class, of the language module.
            assertEquals(javaClass, chooser.getTemplate());
            List<WizardPanel> pages = wizard.getPages();
            assertEquals(2, pages.size());
            assertSame(chooser, pages.get(0));
            assertEquals("Java page", pages.get(1).getTitle());
            assertEquals(List.of("Choose File Type", "Name and Location"), wizard.getSteps());
            assertSame("the same page each time it is asked for", pages.get(1), wizard.getPages().get(1));
            assertEquals(1, javaPlaces.size());
            assertEquals(folder, javaPlaces.getFirst().folder());

            // A template no language module has a page for has the page of New File.
            NewFileFixtures.filter(chooser, "sheet");
            assertTrue(wizard.getPages().get(1) instanceof SimpleTargetPage);

            NewFileFixtures.filter(chooser, "no such thing");
            assertEquals(List.of(chooser), wizard.getPages());
            assertEquals(List.of("Choose File Type", "..."), wizard.getSteps());
        });
    }

    @Test
    public void theProjectAskedInIsChosenAmongTheOpenProjectsAndTheirModules() throws Exception {
        FileObject root = project.getParent();
        FileObject other = root.createFolder("other");
        FileObject parent = root.createFolder("parent");
        FileObject ui = parent.createFolder("ui");
        FileObject deep = ui.createFolder("deep");
        // The project New was asked in, app, is a module of the open project parent.
        open.addAll(List.of(parent, other));
        modules.put(parent, List.of(ui, project));
        modules.put(ui, List.of(deep));
        JavaFxTestSupport.onFx(() -> {
            NewFileWizard wizard = wizard(null);

            assertEquals(project, wizard.chooser().getProject());
            assertEquals(List.of(parent, ui, deep, project, other), NewFileFixtures.projects(wizard.chooser()));
            assertEquals("the box shows the project chosen", project, NewFileFixtures.shownProject(wizard.chooser()));
            // Its page is asked the folder New was asked on.
            wizard.getPages();
            assertEquals(folder, javaPlaces.getFirst().folder());
            assertEquals(project, javaPlaces.getFirst().project());
        });
    }

    @Test
    public void aProjectAskedInThatIsInNoOpenProjectIsListedFirst() throws Exception {
        FileObject other = project.getParent().createFolder("other");
        open.add(other);
        JavaFxTestSupport.onFx(() -> {
            NewFileWizard wizard = wizard(null);

            assertEquals(project, wizard.chooser().getProject());
            assertEquals(List.of(project, other), NewFileFixtures.projects(wizard.chooser()));
        });
    }

    @Test
    public void finishCreatesWithThePageOfTheTemplateAndShowsWhatWasCreated() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            NewFileWizard wizard = wizard(null);
            NewFileFixtures.filter(wizard.chooser(), "sheet");
            wizard.getPages();
            wizard.finish();
        });
        JavaFxTestSupport.flush();

        assertEquals(1, shown.size());
        assertEquals("app/src/app/newCascadeStyleSheet.css", shown.getFirst().getPath());
        assertEquals(css, creator.requests.getFirst().template());
        assertEquals("the template is one used last from now on", List.of(css), used);
    }

    @Test
    public void openedForATemplateItHasThatPageAlone() throws Exception {
        AtomicReference<NewFileWizard> opened = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            NewFileWizard wizard = wizard(javaClass);
            opened.set(wizard);

            assertNull(wizard.chooser());
            assertEquals("New Java Class", wizard.getDisplayName());
            assertEquals(1, wizard.getPages().size());
            assertEquals("Java page", wizard.getPages().getFirst().getTitle());
            assertEquals(List.of("Name and Location"), wizard.getSteps());
            wizard.finish();
        });
        JavaFxTestSupport.flush();

        assertEquals("Made.java", shown.getFirst().getNameExt());
    }
}
