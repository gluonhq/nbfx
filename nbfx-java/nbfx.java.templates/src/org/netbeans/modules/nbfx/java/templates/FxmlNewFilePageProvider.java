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
import java.util.Set;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.project.FileOwnerQuery;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.newfile.SimpleTargetPage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.ServiceProvider;

/**
 * The page of New File for an FXML file, a template of ours: the file goes in a package of
 * the resources or of the sources, and its controller, when one is asked for, in the same
 * package of the Java sources.
 */
@ServiceProvider(service = NewFilePageProvider.class)
public final class FxmlNewFilePageProvider implements NewFilePageProvider {

    /** The FXML file. */
    static final String FXML = "Templates/JavaFX/FXML.fxml";
    /** Its controller, which is created with it and not chosen by itself. */
    static final String CONTROLLER = "Templates/JavaFXParts/FXMLController.java";
    private static final RequestProcessor BACKGROUND = new RequestProcessor("New FXML File", 1);

    /** Creates the provider. */
    public FxmlNewFilePageProvider() {
    }

    /**
     * The template of the controller. The registry lists what is to choose from, and this is
     * not: it is named here by its place in the layer, which is all its creation needs.
     */
    static Template controller() {
        return new Template(CONTROLLER, NbBundle.getMessage(FxmlNewFilePageProvider.class, CONTROLLER), "", "",
                Set.of("java-classes"), true, "", false);
    }

    @Override
    public boolean handles(Template template) {
        return template.id().equals(FXML);
    }

    @Override
    public boolean appliesTo(Template template, NewFilePlace place) {
        Project project = place.project() == null ? null : FileOwnerQuery.getOwner(place.project());
        if (project == null) {
            return true;
        }
        List<Location> all = JavaNewFilePageProvider.locations(project, true);
        List<Location> java = JavaNewFilePageProvider.locations(project, false);
        return JavaNewFilePageProvider.fits(place.folder(), resourcesOf(all, java), all);
    }

    /**
     * Where an FXML file goes, of the source roots {@code all} of a project: the ones that
     * are not of Java, its resources, when it has some, as a Maven or a Gradle project does;
     * and its Java sources when it has no other, as a project of Ant.
     */
    static List<Location> resourcesOf(List<Location> all, List<Location> java) {
        List<Location> resources = all.stream().filter(each -> !java.contains(each)).toList();
        return resources.isEmpty() ? all : resources;
    }

    @Override
    public NewFilePage createPage(Template template, NewFilePlace place) {
        TemplateCreator creator = Lookup.getDefault().lookup(TemplateCreator.class);
        Project project = place.project() == null ? null : FileOwnerQuery.getOwner(place.project());
        List<Location> locations = project == null ? List.of() : JavaNewFilePageProvider.locations(project, true);
        if (locations.isEmpty()) {
            // Not a project with Java sources: a file like any other, without a controller.
            return new SimpleTargetPage(template, place, creator);
        }
        return new FxmlTargetPage(template, controller(), locations,
                JavaNewFilePageProvider.locations(project, false), place.folder(),
                ProjectUtils.getInformation(project).getDisplayName(), creator, BACKGROUND);
    }
}
