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
package org.netbeans.modules.nbfx.platform.templates;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateIds;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.netbeans.api.templates.FileBuilder;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileStateInvalidException;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;
import org.openide.util.lookup.ServiceProviders;

/**
 * The templates of the platform: the ones registered under {@code Templates} in the
 * configuration, as NetBeans registers them, read as they are and created from with the
 * {@link FileBuilder} of NetBeans. So a template of a NetBeans module is one here, with the
 * script it is written in and with what the providers of the application tell it; its wizard,
 * which is not read, is the business of whoever shows the templates.
 */
@ServiceProviders({
    @ServiceProvider(service = TemplateRegistry.class),
    @ServiceProvider(service = TemplateCreator.class)
})
public final class TemplateService implements TemplateRegistry, TemplateCreator {

    /** The kinds of the categories that hold what templates are made with, not templates to choose. */
    private static final Set<String> NOT_TO_CHOOSE = Set.of("invisible", "helper-files");

    private final Supplier<FileObject> root;

    /** Creates the service on the templates of the configuration. */
    public TemplateService() {
        this(() -> FileUtil.getConfigFile(TemplateIds.ROOT));
    }

    /** Creates the service on the templates under what {@code root} gives, which may be nothing. */
    TemplateService(Supplier<FileObject> root) {
        this.root = root;
    }

    @Override
    public List<TemplateCategory> categories() {
        FileObject templates = root.get();
        if (templates == null) {
            return List.of();
        }
        // The templates right under the root have no category to be listed in, as in NetBeans.
        return categoriesIn(templates);
    }

    @Override
    public List<FileObject> create(TemplateRequest request) throws IOException {
        Template template = request.template();
        FileObject folder = request.folder();
        if (!folder.isValid() || !folder.isFolder()) {
            throw new IOException(message("Templates.error.noFolder", FileUtil.getFileDisplayName(folder)));
        }
        if (!folder.canWrite()) {
            throw new IOException(message("Templates.error.readOnly", FileUtil.getFileDisplayName(folder)));
        }
        FileObject source = sourceOf(template);
        String name = request.name();
        if (source.isFolder() && source.getChildren().length == 0) {
            // An empty folder is created, not copied: a copy would take the attributes of the
            // template along, which say how to list it and nothing of the folder.
            return List.of(createFolder(folder, name));
        }
        if (!name.isEmpty()) {
            if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                throw new IOException(message("Templates.error.badName", name));
            }
            // The builder would give a name that is taken a number, and the caller another
            // file than the one it asked for.
            String created = source.isFolder() || source.getExt().isEmpty() ? name : name + '.' + source.getExt();
            if (folder.getFileObject(created) != null) {
                throw new IOException(message("Templates.error.exists", created));
            }
        }
        FileBuilder builder = new FileBuilder(source, folder)
                .withParameters(request.parameters())
                .defaultMode(FileBuilder.Mode.COPY);
        if (!name.isEmpty()) {
            builder.name(name);
        }
        List<FileObject> created = builder.build();
        if (created == null || created.isEmpty()) {
            throw new IOException(message("Templates.error.nothing", template.displayName()));
        }
        return List.copyOf(created);
    }

    private static FileObject createFolder(FileObject folder, String name) throws IOException {
        if (name.isEmpty()) {
            throw new IOException(message("Templates.error.noName"));
        }
        for (String part : name.split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals("..") || part.indexOf('\\') >= 0) {
                throw new IOException(message("Templates.error.badName", name));
            }
        }
        if (folder.getFileObject(name) != null) {
            throw new IOException(message("Templates.error.exists", name));
        }
        return FileUtil.createFolder(folder, name);
    }

    /** The file of {@code template} in the configuration, when it still is a template there. */
    private FileObject sourceOf(Template template) throws IOException {
        FileObject templates = root.get();
        FileObject source = null;
        if (templates != null) {
            try {
                source = templates.getFileSystem().findResource(template.id());
            } catch (FileStateInvalidException ex) {
                source = null;
            }
        }
        if (source == null || !isTemplate(source) || !FileUtil.isParentOf(templates, source)) {
            throw new IOException(message("Templates.error.gone", template.id()));
        }
        return source;
    }

    private static List<TemplateCategory> categoriesIn(FileObject folder) {
        List<TemplateCategory> categories = new ArrayList<>();
        for (FileObject child : ordered(folder)) {
            if (child.isFolder() && !isTemplate(child) && isToChoose(child)) {
                TemplateCategory category = category(child);
                if (!category.categories().isEmpty() || !category.templates().isEmpty()) {
                    categories.add(category);
                }
            }
        }
        return List.copyOf(categories);
    }

    private static TemplateCategory category(FileObject folder) {
        List<Template> templates = new ArrayList<>();
        for (FileObject child : ordered(folder)) {
            if (isTemplate(child)) {
                templates.add(template(child));
            }
        }
        return new TemplateCategory(folder.getPath(), displayName(folder), categoriesIn(folder), templates);
    }

    private static Template template(FileObject file) {
        return new Template(file.getPath(), displayName(file), icon(file), description(file), kinds(file),
                !Boolean.FALSE.equals(file.getAttribute("requireProject")),
                file.getAttribute("targetName") instanceof String name ? name : "",
                file.isFolder());
    }

    /** The children of {@code folder} in the order their positions give. */
    private static List<FileObject> ordered(FileObject folder) {
        return FileUtil.getOrder(List.of(folder.getChildren()), false);
    }

    private static boolean isTemplate(FileObject file) {
        return Boolean.TRUE.equals(file.getAttribute("template"));
    }

    /** Whether the templates of {@code category} are for the user to choose from. */
    private static boolean isToChoose(FileObject category) {
        if (Boolean.FALSE.equals(category.getAttribute("simple"))) {
            return false;
        }
        for (String kind : kinds(category)) {
            if (NOT_TO_CHOOSE.contains(kind)) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> kinds(FileObject file) {
        Set<String> kinds = new LinkedHashSet<>();
        if (file.getAttribute("templateCategory") instanceof String declared) {
            for (String kind : declared.split(",")) {
                if (!kind.isBlank()) {
                    kinds.add(kind.trim());
                }
            }
        }
        return kinds;
    }

    /** The name the layer gives {@code file}: its own attribute, or what its bundle says of its path. */
    private static String displayName(FileObject file) {
        if (file.getAttribute("displayName") instanceof String name && !name.isBlank()) {
            return name;
        }
        try {
            String annotated = file.getFileSystem().getDecorator().annotateName(file.getNameExt(), Set.of(file));
            return annotated == null || annotated.isBlank() ? file.getNameExt() : annotated;
        } catch (FileStateInvalidException ex) {
            return file.getNameExt();
        }
    }

    private static String icon(FileObject file) {
        if (file.getAttribute("iconBase") instanceof String base && !base.isBlank()) {
            return "nbresloc:/" + base;
        }
        return file.getAttribute("SystemFileSystem.icon") instanceof URL url ? url.toExternalForm() : "";
    }

    private static String description(FileObject file) {
        if (file.getAttribute("instantiatingWizardURL") instanceof URL url) {
            return url.toExternalForm();
        }
        return file.getAttribute("templateWizardURL") instanceof URL url ? url.toExternalForm() : "";
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(TemplateService.class, key, arguments);
    }
}
