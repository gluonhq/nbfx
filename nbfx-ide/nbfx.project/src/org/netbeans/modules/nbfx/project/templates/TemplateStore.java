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
package org.netbeans.modules.nbfx.project.templates;

import org.openide.util.Lookup;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePageProvider;
import org.netbeans.modules.nbfx.project.newfile.NewFileTemplates;
import org.netbeans.api.nbfx.templates.TemplateRegistry;
import java.util.function.Predicate;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateIds;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileStateInvalidException;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;

/**
 * The templates as the Template Manager works on them: the files and folders of the
 * configuration under {@code Templates/}, with the attributes New File reads. What is changed
 * here is kept in the user directory over what the modules give, as every change to the
 * configuration is, and New File lists the result as it finds it.
 * <p>
 * It reads and writes the configuration: small files, and a caller that minds calls it off
 * the JavaFX thread.
 */
public final class TemplateStore {

    /** The attribute that makes a file a template. */
    static final String TEMPLATE = "template";
    /** The name New File shows, where it is not the one of the file. */
    static final String DISPLAY_NAME = "displayName";
    /** The name a template had before it was first given another here, to give it back. */
    static final String ORIGINAL_NAME = "nbfxOriginalDisplayName";
    /** What writes the text of a template: FreeMarker, which puts the name, the user, the date in it. */
    static final String SCRIPT_ENGINE = "javax.script.ScriptEngine";
    /** The layers of the modules that give a file: none for one the user made. */
    static final String LAYERS = "layers";
    /** Where every template finds what it is told of the user. */
    static final String SETTINGS = "Properties/User.properties";

    /** What is said of a template that a copy of it keeps, and a copy of a file leaves out. */
    private static final Set<String> KEPT = Set.of("templateCategory", "templateWizardURL",
            "instantiatingWizardURL", "iconBase", "SystemFileSystem.icon", "requireProject");

    private final Supplier<FileObject> root;
    private final Predicate<FileObject> offered;

    /** Whether {@code file} is a file of the templates of the configuration, the settings among them. */
    public static boolean isTemplateFile(FileObject file) {
        FileObject templates = FileUtil.getConfigFile(TemplateIds.ROOT);
        return file != null && file.isData() && templates != null && FileUtil.isParentOf(templates, file);
    }

    /** Creates the store of the templates of the configuration. */
    public TemplateStore() {
        this(() -> FileUtil.getConfigFile(TemplateIds.ROOT), TemplateStore::isOfferedByNewFile);
    }

    /** Creates the store of the templates under what {@code root} gives, all of them offered. */
    TemplateStore(Supplier<FileObject> root) {
        this(root, file -> true);
    }

    /**
     * Creates the store of the templates under what {@code root} gives.
     *
     * @param root    gives the folder of the templates
     * @param offered whether New File offers the template of a file
     */
    TemplateStore(Supplier<FileObject> root, Predicate<FileObject> offered) {
        this.root = root;
        this.offered = offered;
    }

    /** Whether New File lists the template of {@code file} and has a page to ask for it. */
    private static boolean isOfferedByNewFile(FileObject file) {
        TemplateRegistry registry = Lookup.getDefault().lookup(TemplateRegistry.class);
        return registry != null && registry.find(file.getPath())
                .filter(template -> NewFileTemplates.hasPage(template,
                        Lookup.getDefault().lookupAll(NewFilePageProvider.class)))
                .isPresent();
    }

    /**
     * A template or a folder of templates.
     *
     * @param file     its file in the configuration
     * @param name     its name for the user
     * @param category whether it is a folder to keep templates in, and not a template
     * @param children what a folder has, in the order New File lists it; none for a template
     */
    public record Entry(FileObject file, String name, boolean category, List<Entry> children) {

        /** Creates an entry. */
        public Entry {
            children = List.copyOf(children);
        }
    }

    /** The folder of all templates, or {@code null} when the configuration has none. */
    public FileObject root() {
        return root.get();
    }

    /**
     * The folders and templates right under the root, each folder with what it has: what New
     * File offers, so that all that is changed here is reached there - a template of a module
     * New File has no page for (the forms of Swing, say) is left out, and so is a folder of a
     * module left with nothing. Besides, the two folders whose files New File writes into
     * every file and does not list: the licences and the settings. All that the user made.
     */
    public List<Entry> entries() {
        FileObject templates = root.get();
        return templates == null ? List.of() : entriesIn(templates);
    }

    /**
     * Makes {@code source}, a file of the disk, a template in {@code folder}: a copy of it,
     * under a name that is free. A file of text is written by FreeMarker from then on, so it
     * can name what New File tells every template: {@code ${name}}, {@code ${user}}, {@code ${date}}.
     */
    public FileObject add(FileObject source, FileObject folder) throws IOException {
        if (source == null || !source.isData()) {
            throw new IOException(message("TemplateStore.error.notFile"));
        }
        FileObject added = FileUtil.copyFile(source, folder, freeName(folder, source.getName(), source.getExt()));
        added.setAttribute(TEMPLATE, Boolean.TRUE);
        if (isText(source)) {
            added.setAttribute(SCRIPT_ENGINE, "freemarker");
        }
        return added;
    }

    /**
     * Copies {@code template} beside itself, right after it, under a name that says it is a
     * copy: its text, where it is offered, its icon and its description.
     */
    public FileObject duplicate(FileObject template) throws IOException {
        FileObject folder = template.getParent();
        String shown = nameOf(template);
        FileObject copy = template.copy(folder, freeName(folder, template.getName(), template.getExt()),
                template.getExt());
        // A copy of a file leaves out what is said of a template: of that, the copy keeps what
        // says where it is offered, its icon and its description, and not the wizard of Swing,
        // which is of the original and of no use here.
        FileUtil.copyAttributes(template, copy, (name, value) -> KEPT.contains(name) ? value : null);
        copy.setAttribute(DISPLAY_NAME, message("TemplateStore.copyOf", shown));
        // The copy is of the user, whatever is said of where the original comes from.
        for (String ofTheOriginal : List.of(ORIGINAL_NAME, LAYERS)) {
            if (copy.getAttribute(ofTheOriginal) != null) {
                copy.setAttribute(ofTheOriginal, null);
            }
        }
        List<FileObject> order = ordered(folder);
        order.remove(copy);
        order.add(order.indexOf(template) + 1, copy);
        FileUtil.setOrder(order);
        return copy;
    }

    /** Creates a folder for templates called {@code name} in {@code parent}. */
    public FileObject newFolder(FileObject parent, String name) throws IOException {
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty() || wanted.indexOf('/') >= 0 || wanted.indexOf('\\') >= 0 || wanted.startsWith(".")) {
            throw new IOException(message("TemplateStore.error.badName", wanted));
        }
        if (parent.getFileObject(wanted) != null) {
            throw new IOException(message("TemplateStore.error.exists", wanted));
        }
        return parent.createFolder(wanted);
    }

    /**
     * Gives {@code file} the name {@code name} for the user: the name New File shows. The file
     * keeps its own, which is its id and says its kind.
     */
    public void rename(FileObject file, String name) throws IOException {
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty()) {
            throw new IOException(message("TemplateStore.error.badName", wanted));
        }
        if (file.getAttribute(ORIGINAL_NAME) == null && isOfModule(file)) {
            file.setAttribute(ORIGINAL_NAME, nameOf(file));
        }
        file.setAttribute(DISPLAY_NAME, wanted);
    }

    /** Deletes {@code file}: a template, or a folder with all it has. */
    public void delete(FileObject file) throws IOException {
        file.delete();
    }

    /** Whether {@code file} can go {@code by} places among the entries of its folder: -1 up, 1 down. */
    public boolean canMove(FileObject file, int by) {
        List<FileObject> shown = shown(file.getParent());
        int to = shown.indexOf(file) + by;
        return shown.contains(file) && to >= 0 && to < shown.size();
    }

    /** Moves {@code file} {@code by} places among the entries of its folder, where it {@linkplain #canMove can}. */
    public void move(FileObject file, int by) throws IOException {
        if (!canMove(file, by)) {
            return;
        }
        FileObject folder = file.getParent();
        List<FileObject> shown = shown(folder);
        FileObject other = shown.get(shown.indexOf(file) + by);
        // Its place among all the files of the folder, those that are not shown too: the order is of all.
        List<FileObject> order = ordered(folder);
        int from = order.indexOf(file);
        int to = order.indexOf(other);
        order.set(from, other);
        order.set(to, file);
        FileUtil.setOrder(order);
    }

    /**
     * Whether {@code file} can be as its module has it again: it comes from a module, and its
     * text was changed, or its name, or for a folder something in it. Not one the user made,
     * which has nothing to go back to.
     */
    public boolean canRevert(FileObject file) {
        return isOfModule(file) && (file.canRevert() || file.getAttribute(ORIGINAL_NAME) instanceof String);
    }

    /**
     * Makes {@code file} as its module has it: its text and its name. For a folder, all that
     * was changed in it goes - texts, names, order, what was deleted comes back - and what the
     * user added to it goes too.
     */
    public void revert(FileObject file) throws IOException {
        if (!isOfModule(file)) {
            return;
        }
        if (file.getAttribute(ORIGINAL_NAME) instanceof String original) {
            file.setAttribute(DISPLAY_NAME, original);
            file.setAttribute(ORIGINAL_NAME, null);
        }
        if (file.canRevert()) {
            file.revert();
        }
    }

    /** The file of the settings every template is told, or {@code null} when it is not there. */
    public FileObject settings() {
        FileObject templates = root.get();
        return templates == null ? null : templates.getFileObject(SETTINGS);
    }

    /** {@code file} as New File knows a template, for its icon. */
    public static Template asTemplate(FileObject file) {
        String icon = "";
        if (file.getAttribute("iconBase") instanceof String base && !base.isBlank()) {
            icon = "nbresloc:/" + base;
        } else if (file.getAttribute("SystemFileSystem.icon") instanceof URL url) {
            icon = url.toExternalForm();
        }
        return new Template(file.getPath(), nameOf(file), icon, "", Set.of(), true, "", file.isFolder());
    }

    /** The name of {@code file} for the user, as New File reads it. */
    static String nameOf(FileObject file) {
        if (file.getAttribute(DISPLAY_NAME) instanceof String name && !name.isBlank()) {
            return name;
        }
        try {
            String annotated = file.getFileSystem().getDecorator().annotateName(file.getNameExt(), Set.of(file));
            return annotated == null || annotated.isBlank() ? file.getNameExt() : annotated;
        } catch (FileStateInvalidException ex) {
            return file.getNameExt();
        }
    }

    /** Whether a module gives {@code file}: the configuration says which layers it is of. */
    static boolean isOfModule(FileObject file) {
        return file.getAttribute(LAYERS) instanceof URL[] layers && layers.length > 0;
    }

    private static boolean isTemplate(FileObject file) {
        return Boolean.TRUE.equals(file.getAttribute(TEMPLATE));
    }

    /** Whether {@code file} is one of text: nothing in its start says it is not. */
    private static boolean isText(FileObject file) throws IOException {
        byte[] start = new byte[4096];
        int read;
        try (java.io.InputStream in = file.getInputStream()) {
            read = in.readNBytes(start, 0, start.length);
        }
        for (int i = 0; i < read; i++) {
            if (start[i] == 0) {
                return false;
            }
        }
        return true;
    }

    private List<Entry> entriesIn(FileObject folder) {
        List<Entry> entries = new ArrayList<>();
        for (FileObject child : shown(folder)) {
            boolean category = child.isFolder() && !isTemplate(child);
            entries.add(new Entry(child, nameOf(child), category, category ? entriesIn(child) : List.of()));
        }
        return entries;
    }

    /** The children of {@code folder} that are entries, in order: its folders and its templates. */
    private List<FileObject> shown(FileObject folder) {
        List<FileObject> shown = new ArrayList<>();
        for (FileObject child : ordered(folder)) {
            if (isShown(child)) {
                shown.add(child);
            }
        }
        return shown;
    }

    private boolean isShown(FileObject file) {
        if (file.isFolder() && !isTemplate(file)) {
            // Not the folders that are no place for templates of files - those of projects, the
            // ones kept for what was used last - which say so as NetBeans has them say it; nor
            // a folder of a module with nothing to show. One the user made is shown empty.
            return !Boolean.FALSE.equals(file.getAttribute("simple"))
                    && (!isOfModule(file) || !shown(file).isEmpty());
        }
        // The settings are no template, and are what their folder is there for.
        if (file.getPath().endsWith('/' + SETTINGS)) {
            return true;
        }
        return isTemplate(file) && (!isOfModule(file) || isWrittenIntoFiles(file.getParent()) || offered.test(file));
    }

    /** Whether {@code folder} is one New File does not list and takes from: the licences, the settings. */
    private static boolean isWrittenIntoFiles(FileObject folder) {
        return folder.getAttribute("templateCategory") instanceof String kinds
                && (kinds.contains("invisible") || kinds.contains("helper-files"));
    }

    private static List<FileObject> ordered(FileObject folder) {
        return new ArrayList<>(FileUtil.getOrder(List.of(folder.getChildren()), false));
    }

    /** A name for a file of {@code extension} in {@code folder} that is free: {@code base}, or with a number. */
    private static String freeName(FileObject folder, String base, String extension) {
        String name = base;
        for (int count = 1; folder.getFileObject(name, extension) != null; count++) {
            name = base + '_' + count;
        }
        return name;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(TemplateStore.class, key, arguments);
    }
}
