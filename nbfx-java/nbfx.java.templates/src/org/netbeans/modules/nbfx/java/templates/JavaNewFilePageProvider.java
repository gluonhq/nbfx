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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.netbeans.api.java.project.JavaProjectConstants;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.project.FileOwnerQuery;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.netbeans.api.project.SourceGroup;
import org.netbeans.api.project.Sources;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Kind;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.newfile.SimpleTargetPage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.ServiceProvider;

/**
 * The pages of New File for the Java templates of NetBeans - the types, the package,
 * {@code package-info} and {@code module-info} - which NetBeans asks for with a wizard of
 * Swing: here the source roots are the ones the project declares, and the package the one of
 * the folder New was asked on.
 */
@ServiceProvider(service = NewFilePageProvider.class)
public final class JavaNewFilePageProvider implements NewFilePageProvider {

    /** The folder NetBeans registers its Java templates in. */
    private static final String FOLDER = "Templates/Classes/";
    private static final String PACKAGE = FOLDER + "Package";
    private static final RequestProcessor BACKGROUND = new RequestProcessor("New Java File", 1);

    /** Creates the provider. */
    public JavaNewFilePageProvider() {
    }

    @Override
    public boolean handles(Template template) {
        return template.id().startsWith(FOLDER)
                && (template.kinds().contains("java-classes") || template.kinds().contains("java-main-class"))
                && (template.id().equals(PACKAGE) || template.extension().equals("java"));
    }

    @Override
    public NewFilePage createPage(Template template, NewFilePlace place) {
        Kind kind = kindOf(template);
        TemplateCreator creator = Lookup.getDefault().lookup(TemplateCreator.class);
        Project project = place.project() == null ? null : FileOwnerQuery.getOwner(place.project());
        List<Location> locations = project == null ? List.of() : locations(project, kind == Kind.PACKAGE);
        if (locations.isEmpty()) {
            // Not a project with Java sources: the file goes where any file goes.
            return new SimpleTargetPage(template, place, creator);
        }
        return new JavaTargetPage(template, kind, locations, place.folder(),
                ProjectUtils.getInformation(project).getDisplayName(), creator, BACKGROUND);
    }

    static Kind kindOf(Template template) {
        if (template.id().equals(PACKAGE)) {
            return Kind.PACKAGE;
        }
        return switch (template.name()) {
            case "package-info" -> Kind.PACKAGE_INFO;
            case "module-info" -> Kind.MODULE_INFO;
            default -> Kind.TYPE;
        };
    }

    /**
     * The source roots of {@code project} for Java, and with {@code resources} those of its
     * resources as well, where a package is a folder like any other.
     */
    private static List<Location> locations(Project project, boolean resources) {
        Sources sources = ProjectUtils.getSources(project);
        Map<FileObject, Location> found = new LinkedHashMap<>();
        List<String> types = new ArrayList<>(List.of(JavaProjectConstants.SOURCES_TYPE_JAVA));
        if (resources) {
            types.add(JavaProjectConstants.SOURCES_TYPE_RESOURCES);
        }
        for (String type : types) {
            for (SourceGroup group : sources.getSourceGroups(type)) {
                found.putIfAbsent(group.getRootFolder(),
                        new Location(group.getDisplayName(), group.getRootFolder()));
            }
        }
        return List.copyOf(found.values());
    }
}
