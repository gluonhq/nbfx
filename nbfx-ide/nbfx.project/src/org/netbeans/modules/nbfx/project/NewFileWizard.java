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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.dialogs.ErrorReporter;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.api.nbfx.view.NavigatorRevealer;
import org.netbeans.api.nbfx.wizard.Wizard;
import org.netbeans.api.nbfx.wizard.WizardPanel;
import org.netbeans.api.nbfx.wizard.WizardRegistration;
import org.netbeans.modules.nbfx.project.newfile.NewFileRecents;
import org.netbeans.modules.nbfx.project.newfile.NewFileTemplates;
import org.netbeans.modules.nbfx.project.newfile.SimpleTargetPage;
import org.netbeans.modules.nbfx.project.newfile.TemplateChooserPage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * New File: a page to choose a template among those the project has a use for, then the page
 * of that template, which asks for the name and the place - the one of a language module for
 * its files, or the one that asks for a name and a folder. Finish creates from the template,
 * opens the file and selects it in the Projects view.
 * <p>
 * Opened for one template, as from the New menu of a folder, it has that template's page alone.
 *
 * @since 1.0
 */
@WizardRegistration(id = NewFileWizard.ID, displayName = "#NewFileWizard.title",
        category = "File", position = 10)
public final class NewFileWizard implements Wizard {

    /** The wizard id, referenced by the New File command. */
    public static final String ID = "newFile";

    private static final Logger LOG = Logger.getLogger(NewFileWizard.class.getName());
    private static final RequestProcessor BACKGROUND = new RequestProcessor("New File", 2);

    private final NewFilePlace place;
    /** The template the wizard was opened for, or {@code null} when it is chosen in it. */
    private final Template template;
    private final Services services;
    private final TemplateChooserPage chooser;
    /** The page of each template that was chosen, for each project it was chosen in. */
    private final Map<String, NewFilePage> targets = new HashMap<>();

    /**
     * What the wizard works with, so that a test gives it its own.
     *
     * @param registry   lists the templates
     * @param creator    creates from them
     * @param providers  have the pages of the templates of their languages
     * @param projects   the folders of the open projects
     * @param modulesOf  the folders of the projects inside the project of a folder: its modules
     * @param background runs what reads and writes files
     * @param used       is given the template something was created from
     * @param created    is given what was created, on the JavaFX thread
     */
    record Services(TemplateRegistry registry, TemplateCreator creator,
            Collection<? extends NewFilePageProvider> providers, List<FileObject> projects,
            Function<FileObject, List<FileObject>> modulesOf,
            Executor background, Consumer<Template> used, Consumer<List<FileObject>> created) {
    }

    /** Creates the wizard for where the selection is. Must run on the JavaFX Application Thread. */
    public NewFileWizard() {
        this(selectedPlace(), null);
    }

    /**
     * Creates the wizard to create in {@code place}: from {@code template}, or from the one
     * chosen in it when {@code template} is {@code null}. Must run on the JavaFX Application
     * Thread.
     */
    public NewFileWizard(NewFilePlace place, Template template) {
        this(place, template, defaultServices());
    }

    NewFileWizard(NewFilePlace place, Template template, Services services) {
        this.place = place;
        this.template = template;
        this.services = services;
        if (template == null) {
            List<FileObject> projects = new ArrayList<>(services.projects());
            // The project New was asked in may be a module of an open one, not open itself.
            if (place.project() != null && !projects.contains(place.project())) {
                projects.addFirst(place.project());
            }
            chooser = new TemplateChooserPage(projects, place.project(),
                    project -> NewFileTemplates.offered(services.registry(), project, services.providers()),
                    services.background());
            listModules(place.project());
        } else {
            chooser = null;
        }
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return template == null
                ? message("NewFileWizard.title")
                : message("NewFileWizard.title.template", template.displayName());
    }

    @Override
    public String getCategory() {
        return "File";
    }

    @Override
    public List<WizardPanel> getPages() {
        if (chooser == null) {
            return List.of(target(template, place));
        }
        Template chosen = chooser.getTemplate();
        return chosen == null ? List.of(chooser) : List.of(chooser, target(chosen, chosenPlace()));
    }

    @Override
    public List<String> getSteps() {
        if (chooser == null) {
            return List.of(message("NewFileWizard.step.target"));
        }
        return List.of(chooser.getTitle(), chooser.getTemplate() == null
                ? message("NewFileWizard.step.more")
                : message("NewFileWizard.step.target"));
    }

    @Override
    public void finish() {
        Template chosen = chooser == null ? template : chooser.getTemplate();
        if (chosen == null) {
            return;
        }
        NewFileTask task = target(chosen, chooser == null ? place : chosenPlace()).createTask();
        services.background().execute(() -> {
            try {
                List<FileObject> created = task.create();
                services.used().accept(chosen);
                Platform.runLater(() -> services.created().accept(created));
            } catch (IOException | RuntimeException ex) {
                LOG.log(Level.INFO, "New File: nothing created from " + chosen.id(), ex);
                String reason = ex.getLocalizedMessage() == null
                        ? message("NewFileWizard.error.unknown") : ex.getLocalizedMessage();
                Platform.runLater(() -> ErrorReporter.report(message("NewFileWizard.error.title"),
                        message("NewFileWizard.error.header", chosen.displayName()), reason));
            }
        });
    }

    /** The chooser, for a test to choose in; {@code null} when the wizard is of one template. */
    TemplateChooserPage chooser() {
        return chooser;
    }

    /**
     * Lists in the chooser each open project with its modules under it, and theirs: a module is
     * a project to create in as the one it is of, and is not open itself. They are found off
     * the JavaFX thread, since a module that was not looked at yet is loaded to be found.
     */
    private void listModules(FileObject asked) {
        List<FileObject> open = List.copyOf(services.projects());
        services.background().execute(() -> {
            Map<FileObject, Integer> depths = new LinkedHashMap<>();
            for (FileObject project : open) {
                addWithModules(project, 0, depths);
            }
            if (asked != null) {
                // One that is in no open project comes first, as it did.
                Map<FileObject, Integer> all = new LinkedHashMap<>();
                if (!depths.containsKey(asked)) {
                    all.put(asked, 0);
                }
                all.putAll(depths);
                depths = all;
            }
            Map<FileObject, Integer> listed = depths;
            onFx(() -> chooser.setProjects(listed));
        });
    }

    private void addWithModules(FileObject project, int depth, Map<FileObject, Integer> depths) {
        if (depths.putIfAbsent(project, depth) != null) {
            return;
        }
        List<FileObject> modules;
        try {
            modules = services.modulesOf().apply(project);
        } catch (RuntimeException ex) {
            LOG.log(Level.FINE, "The modules of " + project + " could not be listed", ex);
            modules = List.of();
        }
        for (FileObject module : modules) {
            addWithModules(module, depth + 1, depths);
        }
    }

    private static void onFx(Runnable task) {
        if (Platform.isFxApplicationThread()) {
            task.run();
        } else {
            Platform.runLater(task);
        }
    }

    /** Where to create when the project was chosen in the wizard: the folder asked, if it is of it. */
    private NewFilePlace chosenPlace() {
        FileObject project = chooser.getProject();
        if (project == null || project.equals(place.project())) {
            return new NewFilePlace(project, place.folder());
        }
        return new NewFilePlace(project, null);
    }

    /** The page of {@code chosen} in {@code where}: the same one each time it is asked for. */
    private NewFilePage target(Template chosen, NewFilePlace where) {
        String key = chosen.id() + '\n' + (where.project() == null ? "" : where.project().getPath());
        return targets.computeIfAbsent(key, each -> {
            NewFilePageProvider provider = NewFileTemplates.providerOf(chosen, services.providers());
            return provider != null
                    ? provider.createPage(chosen, where)
                    : new SimpleTargetPage(chosen, where, services.creator());
        });
    }

    /**
     * Where the selection is: the folder selected, or the folder of the file selected, in the
     * project it is of; or else the selected project.
     */
    private static NewFilePlace selectedPlace() {
        ActionContext context = ActionContext.getDefault();
        if (context != null) {
            for (FileObject selected : context.lookupAll(FileObject.class)) {
                FileObject folder = selected.isFolder() ? selected : selected.getParent();
                if (folder != null) {
                    LOG.log(Level.FINE, "New File asked on {0}", selected);
                    return new NewFilePlace(NewFileTemplates.projectOf(folder), folder);
                }
            }
            // An editor that says nothing of its file but that it is its document.
            EditorDocument document = context.lookup(EditorDocument.class);
            FileObject edited = document == null ? null : document.getFileObject();
            if (edited != null && edited.getParent() != null) {
                LOG.log(Level.FINE, "New File asked in the editor of {0}", edited);
                return new NewFilePlace(NewFileTemplates.projectOf(edited.getParent()), edited.getParent());
            }
        }
        if (LOG.isLoggable(Level.FINE)) {
            LOG.log(Level.FINE, "New File asked with no file selected, in the project that is selected; selected: {0}",
                    context == null ? null : context.lookupAll(Object.class));
        }
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        OpenProject project = registry == null ? null : registry.getSelected();
        return new NewFilePlace(project == null ? null : project.getRoot(), null);
    }

    static Services defaultServices() {
        Lookup lookup = Lookup.getDefault();
        ProjectRegistry registry = lookup.lookup(ProjectRegistry.class);
        List<FileObject> projects = new ArrayList<>();
        if (registry != null) {
            for (OpenProject project : registry.getOpenProjects()) {
                projects.add(project.getRoot());
            }
        }
        return new Services(lookup.lookup(TemplateRegistry.class), lookup.lookup(TemplateCreator.class),
                List.copyOf(lookup.lookupAll(NewFilePageProvider.class)), projects,
                NewFileTemplates::modulesOf, BACKGROUND,
                template -> NewFileRecents.getDefault().used(template.id()), NewFileWizard::show);
    }

    /** Selects the first of {@code created} in the Projects view, and opens it when it is a file. */
    private static void show(List<FileObject> created) {
        if (created.isEmpty()) {
            return;
        }
        FileObject first = created.getFirst();
        NavigatorRevealer revealer = Lookup.getDefault().lookup(NavigatorRevealer.class);
        if (revealer != null) {
            // The view has no node for it yet: it selects the node when it gets it.
            revealer.reveal(first);
        }
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        if (content != null && first.isData()) {
            content.openFile(first, null);
        }
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(NewFileWizard.class, key, arguments);
    }
}
