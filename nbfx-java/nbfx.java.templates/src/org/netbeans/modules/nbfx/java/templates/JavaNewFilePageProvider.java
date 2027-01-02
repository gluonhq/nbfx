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
import org.netbeans.api.java.queries.SourceLevelQuery;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Inherits;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Java;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Kind;
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.newfile.SimpleTargetPage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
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
    /** Finds the types to suggest: by itself, since the index makes who asks wait while it is built. */
    private static final RequestProcessor TYPES = new RequestProcessor("New Java File Types", 1);

    /** Creates the provider. */
    public JavaNewFilePageProvider() {
    }

    @Override
    public boolean handles(Template template) {
        // The controller of an FXML file is a class as the others, beside its file.
        return template.id().equals(FxmlNewFilePageProvider.CONTROLLER)
                || template.id().startsWith(FOLDER)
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
        Java java = new Java(inherits(template), neededLevel(template), JavaTypes.indexed(), TYPES,
                SourceLevelQuery::getSourceLevel);
        return new JavaTargetPage(template, kind, java, locations, place.folder(),
                ProjectUtils.getInformation(project).getDisplayName(), creator, BACKGROUND);
    }

    @Override
    public boolean appliesTo(Template template, NewFilePlace place) {
        Project project = place.project() == null ? null : FileOwnerQuery.getOwner(place.project());
        if (project == null) {
            return true;
        }
        List<Location> java = locations(project, false);
        List<Location> all = locations(project, true);
        // A package is a folder, among the resources as among the sources.
        return kindOf(template) == Kind.PACKAGE || fits(place.folder(), java, all);
    }

    /**
     * Whether {@code folder} is a place for what goes in the source roots {@code wanted}, of
     * all the source roots {@code all} of its project: it is in one of them, or in none at all,
     * as the folder of the project is - then the page puts the file where it goes. In a source
     * root that is not one of those wanted, it is no place for it.
     */
    static boolean fits(FileObject folder, List<Location> wanted, List<Location> all) {
        if (folder == null || isIn(folder, wanted)) {
            return true;
        }
        return !isIn(folder, all);
    }

    private static boolean isIn(FileObject folder, List<Location> roots) {
        for (Location each : roots) {
            if (each.root().equals(folder) || FileUtil.isParentOf(each.root(), folder)) {
                return true;
            }
        }
        return false;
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
     * What a type created from {@code template} can be said to extend or implement: what the
     * template of NetBeans has a place for, by its name.
     */
    static Inherits inherits(Template template) {
        if (kindOf(template) != Kind.TYPE) {
            return Inherits.NOTHING;
        }
        return switch (template.name()) {
            case "Class", "Exception", "Main", "Singleton" -> Inherits.SUPERCLASS_AND_INTERFACES;
            case "Interface", "Enum", "Record" -> Inherits.INTERFACES;
            default -> Inherits.NOTHING;
        };
    }

    /** The source level {@code template} is written for, or 0 when any will do. */
    static int neededLevel(Template template) {
        return switch (template.name()) {
            case "Record" -> 16;
            case "module-info" -> 9;
            default -> 0;
        };
    }

    /**
     * The source roots of {@code project} for Java, and with {@code resources} those of its
     * resources as well, where a package is a folder like any other.
     */
    static List<Location> locations(Project project, boolean resources) {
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
