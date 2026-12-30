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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateIds;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.api.project.FileOwnerQuery;
import org.netbeans.api.project.Project;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.project.ui.api.ProjectKinds;
import org.netbeans.spi.project.ui.PrivilegedTemplates;
import org.netbeans.spi.project.ui.RecommendedTemplates;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Which templates New File offers, and to which project: the ones the project has a use for,
 * as it says itself, among those New File has a page to ask for.
 */
public final class NewFileTemplates {

    /** The attributes with which a template names a wizard of its own, a Swing one in NetBeans. */
    private static final List<String> OWN_WIZARD = List.of("instantiatingIterator", "templateWizardIterator");

    private NewFileTemplates() {
    }

    /**
     * The categories of {@code registry} with the templates to offer in {@code project}, the
     * folder of a project, or where there is no project when it is {@code null}. It reads the
     * configuration and the project: not for the JavaFX thread.
     */
    public static List<TemplateCategory> offered(TemplateRegistry registry, FileObject project,
            Collection<? extends NewFilePageProvider> providers) {
        List<String> recommended = project == null ? null : recommendedIn(project);
        return registry.categories(template -> hasPage(template, providers) && isOffered(template, recommended));
    }

    /**
     * Whether {@code template} applies in {@code project}, the folder of a project, or where
     * there is no project when it is {@code null}: the project has a use for its kind.
     */
    public static boolean isOfferedIn(Template template, FileObject project) {
        return isOffered(template, project == null ? null : recommendedIn(project));
    }

    private static boolean isOffered(Template template, List<String> recommended) {
        return recommended == null ? template.isOfferedWithoutProject() : template.isOfferedFor(recommended);
    }

    /**
     * The ids of the templates the project in {@code folder} puts forward for its New menu, in
     * its order; none when it says nothing, or for {@code null}.
     */
    public static List<String> privilegedIn(FileObject folder) {
        Project owner = folder == null ? null : FileOwnerQuery.getOwner(folder);
        PrivilegedTemplates privileged = owner == null
                ? null
                : owner.getLookup().lookup(PrivilegedTemplates.class);
        String[] ids = privileged == null ? null : privileged.getPrivilegedTemplates();
        return ids == null ? List.of() : List.of(ids);
    }

    /**
     * Whether {@code template} is one to put forward for {@code place}, as the New menu of a
     * folder does: the provider that has its page says so, and a template with no provider is
     * a file like any other, which goes anywhere.
     */
    public static boolean appliesTo(Template template, NewFilePlace place,
            Collection<? extends NewFilePageProvider> providers) {
        NewFilePageProvider provider = providerOf(template, providers);
        return provider == null || provider.appliesTo(template, place);
    }

    /**
     * Whether New File can ask for what {@code template} needs: a provider has its page, or it
     * needs a name and a folder and no more. A template with a wizard of its own in NetBeans
     * asks for more than that, and is left out until a provider has its page.
     */
    public static boolean hasPage(Template template, Collection<? extends NewFilePageProvider> providers) {
        return providerOf(template, providers) != null
                || template.id().equals(TemplateIds.FOLDER)
                || !hasOwnWizard(template) && !isPartOfAnother(template);
    }

    /**
     * Whether {@code template} is one of the files of another template: one beside it with its
     * name and a wizard of its own, as the form of a Swing class is beside the class. NetBeans
     * lists the two as one, which its wizard creates; alone it is no file to ask for.
     */
    static boolean isPartOfAnother(Template template) {
        FileObject file = FileUtil.getConfigFile(template.id());
        if (file == null || file.getParent() == null) {
            return false;
        }
        for (FileObject beside : file.getParent().getChildren()) {
            if (!beside.equals(file) && beside.isData() && beside.getName().equals(file.getName())
                    && hasOwnWizard(beside)) {
                return true;
            }
        }
        return false;
    }

    /** The first of {@code providers} that handles {@code template}, or {@code null}. */
    public static NewFilePageProvider providerOf(Template template,
            Collection<? extends NewFilePageProvider> providers) {
        for (NewFilePageProvider provider : providers) {
            if (provider.handles(template)) {
                return provider;
            }
        }
        return null;
    }

    /**
     * The folder of the project {@code folder} is of - the nearest one, a module of a larger
     * project when it is in one - or {@code null}.
     */
    public static FileObject projectOf(FileObject folder) {
        Project owner = folder == null ? null : FileOwnerQuery.getOwner(folder);
        return owner == null ? null : owner.getProjectDirectory();
    }

    /**
     * The folders of the projects inside the project in {@code folder} - its modules, as the
     * Projects view lists them under it - or none.
     */
    public static List<FileObject> modulesOf(FileObject folder) {
        Project owner = FileOwnerQuery.getOwner(folder);
        if (owner == null || !owner.getProjectDirectory().equals(folder)) {
            return List.of();
        }
        List<FileObject> modules = new ArrayList<>();
        for (Project module : ProjectKinds.providerOf(owner).subprojects(owner)) {
            modules.add(module.getProjectDirectory());
        }
        return modules;
    }

    /**
     * The name of the icon the Projects view has for the project in {@code folder} that is not
     * one of its roots, a module: the one of its kind of project, or {@code null}.
     */
    static String moduleIconName(FileObject folder) {
        Project owner = FileOwnerQuery.getOwner(folder);
        return owner == null ? null : ProjectKinds.providerOf(owner).iconName(owner, false);
    }

    /** The name of the project in {@code folder} for the user. */
    public static String projectName(FileObject folder) {
        Project owner = FileOwnerQuery.getOwner(folder);
        // As the Projects view names it, which for a module is not always what the project says.
        return owner == null
                ? folder.getNameExt()
                : ProjectKinds.getProjectName(owner, ProjectKinds.providerOf(owner));
    }

    /**
     * The kinds of template the project in {@code folder} says it has a use for: none when it
     * says nothing, which is to take them all.
     */
    static List<String> recommendedIn(FileObject folder) {
        Project owner = FileOwnerQuery.getOwner(folder);
        RecommendedTemplates recommended = owner == null
                ? null
                : owner.getLookup().lookup(RecommendedTemplates.class);
        String[] types = recommended == null ? null : recommended.getRecommendedTypes();
        return types == null ? List.of() : List.of(types);
    }

    /**
     * Whether the layer names a wizard for {@code template}. Only the names of its attributes
     * are read: reading the attribute itself would create the wizard.
     */
    static boolean hasOwnWizard(Template template) {
        FileObject file = FileUtil.getConfigFile(template.id());
        return file != null && hasOwnWizard(file);
    }

    private static boolean hasOwnWizard(FileObject file) {
        return !Collections.disjoint(Collections.list(file.getAttributes()), OWN_WIZARD);
    }
}
