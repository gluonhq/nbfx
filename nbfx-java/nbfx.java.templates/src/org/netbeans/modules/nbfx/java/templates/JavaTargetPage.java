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

import java.io.File;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.modules.nbfx.project.newfile.NewFileNames;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;

/**
 * The page of New File for what Java keeps in packages: a type - class, interface, enum,
 * record... - with its name, the source root to create it in and its package; a package, with
 * its name and the source root; and the two files with a name of their own,
 * {@code package-info} and {@code module-info}.
 */
final class JavaTargetPage implements NewFilePage {

    /** What the page asks for. */
    enum Kind {
        /** A type, named by the user, in a package. */
        TYPE,
        /** A package: a folder, named with dots. */
        PACKAGE,
        /** {@code package-info}: its name is fixed, and it is of a package. */
        PACKAGE_INFO,
        /** {@code module-info}: its name is fixed, and it is at the source root. */
        MODULE_INFO
    }

    /**
     * A source root to create in.
     *
     * @param displayName its name for the user, as Source Packages
     * @param root        its folder
     */
    record Location(String displayName, FileObject root) {
    }

    /** What a type can be said to extend or implement on the page: what its template has a place for. */
    enum Inherits {
        /** Nothing: an annotation, or a file that is no type. */
        NOTHING,
        /** Interfaces: an enum and a record implement them, an interface extends them. */
        INTERFACES,
        /** A superclass and interfaces: a class. */
        SUPERCLASS_AND_INTERFACES
    }

    /**
     * What the page knows of Java beyond names and folders.
     *
     * @param inherits    what the type can extend or implement
     * @param neededLevel the source level the template is written for, or 0 when any will do
     * @param types       finds the types to suggest
     * @param finder      what {@code types} is asked on, off the JavaFX thread: not what lists
     *                    the packages, which would wait behind an index that is being built
     * @param sourceLevel gives the source level of a source root, as {@code 17} or {@code 1.8},
     *                    or {@code null} when it is not known
     */
    record Java(Inherits inherits, int neededLevel, JavaTypes types, Executor finder,
            Function<FileObject, String> sourceLevel) {

        /** Nothing to extend, any source level. */
        static final Java PLAIN = new Java(Inherits.NOTHING, 0, JavaTypes.NONE, Runnable::run, root -> null);
    }

    private final Template template;
    private final Kind kind;
    private final String projectName;
    private final TemplateCreator creator;
    private final Executor background;
    private final TextField name = new TextField();
    private final ComboBox<Location> location = new ComboBox<>();
    private final ComboBox<String> packages = new ComboBox<>();
    private final TextField created = new TextField();
    private final TextField superclass = new TextField();
    private final TextField interfaces = new TextField();
    private final Java java;
    private final TypeSuggestions superclassSuggestions;
    private final TypeSuggestions interfacesSuggestions;
    private final GridPane grid = new GridPane();
    private Runnable changed = () -> { };
    /** Counts the listings of packages asked for, so that one that comes late is not shown. */
    private int asked;

    /**
     * Creates the page. Must run on the JavaFX thread.
     *
     * @param locations   the source roots of the project, not empty
     * @param folder      the folder New was asked on, or {@code null}
     * @param projectName the name of the project for the user
     * @param background  what lists the packages of a source root, off the JavaFX thread
     */
    JavaTargetPage(Template template, Kind kind, List<Location> locations, FileObject folder,
            String projectName, TemplateCreator creator, Executor background) {
        this(template, kind, Java.PLAIN, locations, folder, projectName, creator, background);
    }

    /**
     * Creates the page of a type that can extend or implement others, or that needs a source
     * level. Must run on the JavaFX thread.
     *
     * @param java what the page knows of Java
     */
    JavaTargetPage(Template template, Kind kind, Java java, List<Location> locations, FileObject folder,
            String projectName, TemplateCreator creator, Executor background) {
        this.java = kind == Kind.TYPE || java.inherits() == Inherits.NOTHING
                ? java : new Java(Inherits.NOTHING, java.neededLevel(), java.types(), java.finder(), java.sourceLevel());
        this.template = template;
        this.kind = kind;
        this.projectName = projectName;
        this.creator = creator;
        this.background = background;
        location.getItems().setAll(locations);
        location.setCellFactory(list -> new LocationCell());
        location.setButtonCell(new LocationCell());
        location.setMaxWidth(Double.MAX_VALUE);
        Location start = locations.getFirst();
        for (Location each : locations) {
            if (folder != null && (each.root().equals(folder) || FileUtil.isParentOf(each.root(), folder))) {
                start = each;
                break;
            }
        }
        location.setValue(start);
        String selected = folder != null && FileUtil.isParentOf(start.root(), folder)
                ? FileUtil.getRelativePath(start.root(), folder).replace('/', '.') : "";
        packages.setEditable(true);
        packages.setMaxWidth(Double.MAX_VALUE);
        packages.getEditor().setText(kind == Kind.MODULE_INFO ? "" : selected);
        packages.setDisable(kind == Kind.MODULE_INFO);
        name.setText(proposedName(start.root(), selected));
        name.setEditable(kind == Kind.TYPE || kind == Kind.PACKAGE);
        created.setEditable(false);
        created.setFocusTraversable(false);
        build();
        name.textProperty().addListener((observable, old, now) -> inputChanged());
        superclass.textProperty().addListener((observable, old, now) -> changed.run());
        interfaces.textProperty().addListener((observable, old, now) -> changed.run());
        superclassSuggestions = TypeSuggestions.attach(superclass, false, false, this::root, java.types(), java.finder());
        interfacesSuggestions = TypeSuggestions.attach(interfaces, true, true, this::root, java.types(), java.finder());
        packages.getEditor().textProperty().addListener((observable, old, now) -> inputChanged());
        location.valueProperty().addListener((observable, old, now) -> {
            listPackages();
            inputChanged();
        });
        listPackages();
        showCreated();
    }

    @Override
    public String getTitle() {
        return message("JavaFile.page.title");
    }

    @Override
    public Node getComponent() {
        return grid;
    }

    @Override
    public Node getInitialFocus() {
        return name.isEditable() ? name : packages.getEditor();
    }

    @Override
    public void setChangeListener(Runnable listener) {
        changed = listener;
    }

    @Override
    public boolean isValid() {
        WizardMessage said = getMessage();
        return said == null || said.kind() == WizardMessage.Kind.WARNING;
    }

    @Override
    public WizardMessage getMessage() {
        FileObject root = root();
        if (root == null || !root.isValid()) {
            return WizardMessage.error(message("JavaFile.error.noFolder"));
        }
        String typed = name();
        if (kind == Kind.PACKAGE) {
            if (typed.isEmpty()) {
                return WizardMessage.info(message("JavaFile.hint.package"));
            }
            if (!JavaNames.isPackageName(typed)) {
                return WizardMessage.error(message("JavaFile.error.package"));
            }
            return place(root, typed, null);
        }
        if (typed.isEmpty()) {
            return WizardMessage.info(message("JavaFile.hint.type"));
        }
        String simple = simpleName();
        if (kind == Kind.TYPE && !JavaNames.isTypeName(simple)) {
            return WizardMessage.error(message("JavaFile.error.type"));
        }
        String in = packageName();
        if (!in.isEmpty() && !JavaNames.isPackageName(in)) {
            return WizardMessage.error(message("JavaFile.error.package"));
        }
        if (in.isEmpty() && kind == Kind.PACKAGE_INFO) {
            return WizardMessage.info(message("JavaFile.hint.package"));
        }
        WizardMessage said = place(root, in, NewFileNames.fileName(simple, template.extension()));
        if (said == null) {
            said = inherited();
        }
        // The warnings, which do not stop Finish, when nothing else is to be said.
        if (said == null) {
            said = sourceLevel(root);
        }
        if (said == null && in.isEmpty() && kind == Kind.TYPE) {
            return WizardMessage.warning(message("JavaFile.warning.defaultPackage"));
        }
        return said;
    }

    /** What is wrong with the types to extend and implement as they are written, if anything. */
    private WizardMessage inherited() {
        String extended = superclass.getText() == null ? "" : superclass.getText().trim();
        if (java.inherits() == Inherits.SUPERCLASS_AND_INTERFACES && !extended.isEmpty()
                && !JavaNames.isPackageName(extended)) {
            return WizardMessage.error(message("JavaFile.error.superclass"));
        }
        if (java.inherits() != Inherits.NOTHING) {
            String typed = interfaces.getText() == null ? "" : interfaces.getText().trim();
            if (!typed.isEmpty()) {
                // A comma at the end is one that is being typed after.
                for (String each : typed.split(",")) {
                    if (!JavaNames.isPackageName(each.trim())) {
                        return WizardMessage.error(message("JavaFile.error.interfaces"));
                    }
                }
            }
        }
        return null;
    }

    /** A warning when the sources of {@code root} are of a level below the one the template needs. */
    private WizardMessage sourceLevel(FileObject root) {
        if (java.neededLevel() <= 0) {
            return null;
        }
        int level = JavaNames.sourceLevel(java.sourceLevel().apply(root));
        return level > 0 && level < java.neededLevel()
                ? WizardMessage.warning(message("JavaFile.warning.sourceLevel",
                        template.displayName(), java.neededLevel(), level))
                : null;
    }

    /** The types written in {@code field}, each with its package, as the template is told them. */
    private List<String> typesOf(TextField field, String in) {
        List<String> names = new java.util.ArrayList<>();
        String typed = field.getText() == null ? "" : field.getText();
        for (String each : typed.split(",")) {
            if (!each.isBlank()) {
                names.add(JavaNames.qualified(each.trim(), in));
            }
        }
        return names;
    }

    @Override
    public NewFileTask createTask() {
        // What the fields hold now: the task runs off the JavaFX thread, and reads no control.
        FileObject root = root();
        String in = kind == Kind.PACKAGE ? name() : packageName();
        String path = in.replace('.', '/');
        String simple = simpleName();
        if (kind == Kind.PACKAGE) {
            return () -> List.of(FileUtil.createFolder(root, path));
        }
        List<String> extended = java.inherits() == Inherits.SUPERCLASS_AND_INTERFACES
                ? typesOf(superclass, in) : List.of();
        List<String> implemented = java.inherits() == Inherits.NOTHING ? List.of() : typesOf(interfaces, in);
        return () -> {
            FileObject target = path.isEmpty() ? root : FileUtil.createFolder(root, path);
            TemplateRequest request = TemplateRequest.of(template, target).withName(simple)
                    // The template is told its package by who knows the class path, too; this
                    // is the package the user was shown, whatever the class path says.
                    .withParameter("package", in);
            if (kind == Kind.MODULE_INFO) {
                request = request.withParameter("moduleName", JavaNames.moduleName(projectName));
            }
            if (!extended.isEmpty()) {
                request = request.withParameter("superclass", extended.getFirst());
            }
            if (!implemented.isEmpty()) {
                // As NetBeans gives them to its templates: one on each line.
                request = request.withParameter("interfaces", String.join("\n", implemented));
            }
            List<FileObject> files = creator.create(request);
            CreatedText.rewrite(files.getFirst(), text -> CreatedText.withoutImportsOfNoPackage(
                    CreatedText.withoutLeadingLines(text)));
            return files;
        };
    }

    TextField superclassField() {
        return superclass;
    }

    TextField interfacesField() {
        return interfaces;
    }

    TypeSuggestions superclassSuggestions() {
        return superclassSuggestions;
    }

    TypeSuggestions interfacesSuggestions() {
        return interfacesSuggestions;
    }

    TextField nameField() {
        return name;
    }

    ComboBox<Location> locationBox() {
        return location;
    }

    ComboBox<String> packageBox() {
        return packages;
    }

    TextField createdField() {
        return created;
    }

    /**
     * What is in the way of creating {@code file} in the package {@code in} of {@code root},
     * or the package itself when {@code file} is {@code null}; nothing when all is well.
     */
    private WizardMessage place(FileObject root, String in, String file) {
        String path = in.replace('.', '/');
        FileObject deepest = NewFileNames.deepest(root, path);
        if (!deepest.isFolder()) {
            return WizardMessage.error(message("JavaFile.error.packageIsFile"));
        }
        if (!deepest.canWrite()) {
            return WizardMessage.error(message("JavaFile.error.readOnly"));
        }
        boolean there = path.isEmpty() || path.equals(FileUtil.getRelativePath(root, deepest));
        if (file == null) {
            return there ? WizardMessage.error(message("JavaFile.error.exists", in)) : null;
        }
        return there && deepest.getFileObject(file) != null
                ? WizardMessage.error(message("JavaFile.error.exists", file)) : null;
    }

    private void build() {
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(4));
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(new ColumnConstraints(), fields);
        TextField project = new TextField(projectName);
        project.setEditable(false);
        project.setFocusTraversable(false);
        int row = 0;
        grid.addRow(row++, label(kind == Kind.PACKAGE ? "JavaFile.name.package" : "JavaFile.name.type", name), name);
        grid.addRow(row++, label("JavaFile.project", project), project);
        grid.addRow(row++, label("JavaFile.location", location), location);
        if (kind != Kind.PACKAGE) {
            grid.addRow(row++, label("JavaFile.package", packages), packages);
        }
        if (java.inherits() == Inherits.SUPERCLASS_AND_INTERFACES) {
            superclass.setPromptText(message("JavaFile.prompt.type"));
            grid.addRow(row++, label("JavaFile.superclass", superclass), superclass);
        }
        if (java.inherits() != Inherits.NOTHING) {
            interfaces.setPromptText(message("JavaFile.prompt.types"));
            grid.addRow(row++, label("JavaFile.interfaces", interfaces), interfaces);
        }
        grid.addRow(row, label(kind == Kind.PACKAGE ? "JavaFile.created.folder" : "JavaFile.created.file", created),
                created);
    }

    /** Lists the packages of the source root chosen, found off the JavaFX thread. */
    private void listPackages() {
        if (kind == Kind.PACKAGE || kind == Kind.MODULE_INFO) {
            return;
        }
        int request = ++asked;
        FileObject root = root();
        background.execute(() -> {
            List<String> found = root == null ? List.of() : JavaNames.packages(root);
            Runnable show = () -> {
                if (request == asked) {
                    // The items of an editable box are choices: what is typed stays as it is.
                    String typed = packages.getEditor().getText();
                    packages.getItems().setAll(found);
                    packages.getEditor().setText(typed);
                }
            };
            if (Platform.isFxApplicationThread()) {
                show.run();
            } else {
                Platform.runLater(show);
            }
        });
    }

    private void inputChanged() {
        // A name written with its package says which package: a.b.Name is Name in a.b.
        if (kind == Kind.TYPE) {
            String typed = name();
            int dot = typed.lastIndexOf('.');
            if (dot > 0 && !typed.substring(0, dot).equals(packages.getEditor().getText())) {
                packages.getEditor().setText(typed.substring(0, dot));
                return;
            }
        }
        showCreated();
        changed.run();
    }

    private void showCreated() {
        FileObject root = root();
        if (root == null) {
            created.setText("");
            return;
        }
        StringBuilder shown = new StringBuilder(NewFileNames.displayPath(root));
        String in = kind == Kind.PACKAGE ? name() : packageName();
        if (!in.isEmpty()) {
            shown.append(File.separatorChar).append(in.replace('.', File.separatorChar));
        }
        if (kind != Kind.PACKAGE && !simpleName().isEmpty()) {
            shown.append(File.separatorChar).append(NewFileNames.fileName(simpleName(), template.extension()));
        }
        created.setText(shown.toString());
    }

    private FileObject root() {
        return location.getValue() == null ? null : location.getValue().root();
    }

    private String name() {
        return name.getText() == null ? "" : name.getText().trim();
    }

    /** The name of the type without the package it may be written with. */
    private String simpleName() {
        String typed = name();
        return kind == Kind.TYPE ? typed.substring(typed.lastIndexOf('.') + 1) : typed;
    }

    private String packageName() {
        String text = packages.getEditor().getText();
        return kind == Kind.MODULE_INFO || text == null ? "" : text.trim();
    }

    /** The name NetBeans proposes: one that is free, counted up from the first. */
    private String proposedName(FileObject root, String selected) {
        FileObject in = NewFileNames.deepest(root, selected.replace('.', '/'));
        return switch (kind) {
            case TYPE -> NewFileNames.free(in, "New" + template.name(), template.extension());
            case PACKAGE -> {
                String base = selected.isEmpty() ? "newpackage" : selected + ".newpackage";
                String proposed = base;
                for (int count = 1; root.getFileObject(proposed.replace('.', '/')) != null; count++) {
                    proposed = base + count;
                }
                yield proposed;
            }
            case PACKAGE_INFO, MODULE_INFO -> template.name();
        };
    }

    private static Label label(String key, Node field) {
        Label label = new Label(message(key));
        label.setLabelFor(field);
        return label;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(JavaTargetPage.class, key, arguments);
    }

    private static final class LocationCell extends ListCell<Location> {
        @Override
        protected void updateItem(Location item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty || item == null ? null : item.displayName());
        }
    }
}
