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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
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
import org.netbeans.modules.nbfx.java.templates.JavaTargetPage.Location;
import org.netbeans.modules.nbfx.project.newfile.NewFileNames;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;

/**
 * The page of New File for an FXML file: its name, the source root to create it in - of the
 * resources or of the sources - and its package, and whether a controller class is created
 * with it. The controller goes in the same package of the Java sources that are beside the
 * root of the file: {@code src/main/java} for a file in {@code src/main/resources}.
 */
final class FxmlTargetPage implements NewFilePage {

    private static final String EXTENSION = "fxml";

    private final Template template;
    private final Template controllerTemplate;
    private final List<Location> javaRoots;
    private final String projectName;
    private final TemplateCreator creator;
    private final Executor background;
    private final TextField name = new TextField();
    private final ComboBox<Location> location = new ComboBox<>();
    private final ComboBox<String> packages = new ComboBox<>();
    private final TextField created = new TextField();
    private final CheckBox withController = new CheckBox(message("FxmlFile.controller"));
    private final TextField controller = new TextField();
    private final TextField createdController = new TextField();
    private final GridPane grid = new GridPane();
    private Runnable changed = () -> { };
    /** Counts the listings of packages asked for, so that one that comes late is not shown. */
    private int asked;
    /** Whether the name of the controller is the one proposed, which follows the name of the file. */
    private boolean controllerFollows = true;
    private boolean proposing;

    /**
     * Creates the page. Must run on the JavaFX thread.
     *
     * @param controllerTemplate the template of the controller, or {@code null} when there is none
     * @param locations          the source roots the file can go in, not empty
     * @param javaRoots          those of them that are of Java, where a controller can go
     * @param folder             the folder New was asked on, or {@code null}
     * @param projectName        the name of the project for the user
     * @param background         what lists the packages of a source root, off the JavaFX thread
     */
    FxmlTargetPage(Template template, Template controllerTemplate, List<Location> locations,
            List<Location> javaRoots, FileObject folder, String projectName, TemplateCreator creator,
            Executor background) {
        this.template = template;
        this.controllerTemplate = controllerTemplate;
        this.javaRoots = List.copyOf(javaRoots);
        this.projectName = projectName;
        this.creator = creator;
        this.background = background;
        location.getItems().setAll(locations);
        location.setCellFactory(list -> new LocationCell());
        location.setButtonCell(new LocationCell());
        location.setMaxWidth(Double.MAX_VALUE);
        Location start = null;
        for (Location each : locations) {
            if (folder != null && (each.root().equals(folder) || FileUtil.isParentOf(each.root(), folder))) {
                start = each;
                break;
            }
        }
        if (start == null) {
            // Asked on no source root: where the project keeps what is not Java, if it has such a place.
            start = locations.stream().filter(each -> !javaRoots.contains(each)).findFirst()
                    .orElse(locations.getFirst());
        }
        location.setValue(start);
        String selected = folder != null && FileUtil.isParentOf(start.root(), folder)
                ? FileUtil.getRelativePath(start.root(), folder).replace('/', '.') : "";
        packages.setEditable(true);
        packages.setMaxWidth(Double.MAX_VALUE);
        packages.getEditor().setText(selected);
        name.setText(NewFileNames.free(NewFileNames.deepest(start.root(), selected.replace('.', '/')),
                "NewFXML", EXTENSION));
        boolean canHaveController = controllerTemplate != null && !javaRoots.isEmpty();
        withController.setSelected(canHaveController);
        withController.setDisable(!canHaveController);
        controller.setText(proposedController());
        for (TextField shown : List.of(created, createdController)) {
            shown.setEditable(false);
            shown.setFocusTraversable(false);
        }
        build();
        name.textProperty().addListener((observable, old, now) -> {
            if (controllerFollows) {
                proposing = true;
                controller.setText(proposedController());
                proposing = false;
            }
            inputChanged();
        });
        controller.textProperty().addListener((observable, old, now) -> {
            if (!proposing) {
                controllerFollows = false;
                inputChanged();
            }
        });
        packages.getEditor().textProperty().addListener((observable, old, now) -> inputChanged());
        withController.selectedProperty().addListener((observable, old, now) -> inputChanged());
        location.valueProperty().addListener((observable, old, now) -> {
            listPackages();
            inputChanged();
        });
        controller.disableProperty().bind(withController.selectedProperty().not());
        listPackages();
        showCreated();
    }

    @Override
    public String getTitle() {
        return message("FxmlFile.page.title");
    }

    @Override
    public Node getComponent() {
        return grid;
    }

    @Override
    public Node getInitialFocus() {
        return name;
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
            return WizardMessage.error(message("FxmlFile.error.noFolder"));
        }
        String typed = name();
        if (typed.isEmpty()) {
            return WizardMessage.info(message("FxmlFile.hint.name"));
        }
        if (typed.indexOf('/') >= 0 || typed.indexOf('\\') >= 0 || typed.startsWith(".")) {
            return WizardMessage.error(message("FxmlFile.error.name"));
        }
        String in = packageName();
        if (!in.isEmpty() && !JavaNames.isPackageName(in)) {
            return WizardMessage.error(message("FxmlFile.error.package"));
        }
        WizardMessage said = place(root, in, NewFileNames.fileName(typed, EXTENSION));
        if (said != null || !withController.isSelected()) {
            return said;
        }
        String type = controllerName();
        if (type.isEmpty()) {
            return WizardMessage.info(message("FxmlFile.hint.controller"));
        }
        if (!JavaNames.isTypeName(type)) {
            return WizardMessage.error(message("FxmlFile.error.controller"));
        }
        return place(javaRootFor(root), in, NewFileNames.fileName(type, "java"));
    }

    @Override
    public NewFileTask createTask() {
        // What the fields hold now: the task runs off the JavaFX thread, and reads no control.
        FileObject root = root();
        FileObject javaRoot = withController.isSelected() ? javaRootFor(root) : null;
        String in = packageName();
        String path = in.replace('.', '/');
        String file = name();
        String type = controllerName();
        return () -> {
            FileObject target = path.isEmpty() ? root : FileUtil.createFolder(root, path);
            TemplateRequest request = TemplateRequest.of(template, target).withName(file);
            if (javaRoot != null) {
                request = request.withParameter("controller", in.isEmpty() ? type : in + '.' + type);
            }
            List<FileObject> files = new ArrayList<>(creator.create(request));
            // Where the licence is empty, as it is by default, its place is empty lines.
            CreatedText.rewrite(files.getFirst(), CreatedText::withSingleEmptyLines);
            if (javaRoot != null) {
                FileObject sources = path.isEmpty() ? javaRoot : FileUtil.createFolder(javaRoot, path);
                List<FileObject> classes = creator.create(TemplateRequest.of(controllerTemplate, sources)
                        .withName(type).withParameter("package", in)
                        .withParameter("fxml", NewFileNames.fileName(file, EXTENSION)));
                CreatedText.rewrite(classes.getFirst(), CreatedText::withoutLeadingLines);
                files.addAll(classes);
            }
            return files;
        };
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

    CheckBox controllerBox() {
        return withController;
    }

    TextField controllerField() {
        return controller;
    }

    TextField createdControllerField() {
        return createdController;
    }

    /**
     * The Java sources a controller goes in for a file in {@code root}: {@code root} when it
     * is of Java, and if not the root of Java that is nearest to it, the one that has the most
     * of its path - {@code src/main/java} for {@code src/main/resources}, and not
     * {@code src/test/java}. None when the project has no Java sources.
     */
    FileObject javaRootFor(FileObject root) {
        FileObject nearest = null;
        int most = -1;
        for (Location each : javaRoots) {
            if (each.root().equals(root)) {
                return root;
            }
            int shared = shared(each.root().getPath(), root.getPath());
            if (shared > most) {
                most = shared;
                nearest = each.root();
            }
        }
        return nearest;
    }

    /** How many folders the paths {@code one} and {@code other} start with in common. */
    private static int shared(String one, String other) {
        String[] first = one.split("/");
        String[] second = other.split("/");
        int count = 0;
        while (count < first.length && count < second.length && first[count].equals(second[count])) {
            count++;
        }
        return count;
    }

    /** What is in the way of creating {@code file} in the package {@code in} of {@code root}, if anything. */
    private WizardMessage place(FileObject root, String in, String file) {
        String path = in.replace('.', '/');
        FileObject deepest = NewFileNames.deepest(root, path);
        if (!deepest.isFolder()) {
            return WizardMessage.error(message("FxmlFile.error.packageIsFile"));
        }
        if (!deepest.canWrite()) {
            return WizardMessage.error(message("FxmlFile.error.readOnly"));
        }
        boolean there = path.isEmpty() || path.equals(FileUtil.getRelativePath(root, deepest));
        return there && deepest.getFileObject(file) != null
                ? WizardMessage.error(message("FxmlFile.error.exists", file)) : null;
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
        grid.addRow(row++, label("FxmlFile.name", name), name);
        grid.addRow(row++, label("FxmlFile.project", project), project);
        grid.addRow(row++, label("FxmlFile.location", location), location);
        grid.addRow(row++, label("FxmlFile.package", packages), packages);
        grid.addRow(row++, label("FxmlFile.created", created), created);
        grid.add(withController, 0, row++, 2, 1);
        GridPane.setMargin(withController, new Insets(8, 0, 0, 0));
        grid.addRow(row++, label("FxmlFile.controller.name", controller), controller);
        grid.addRow(row, label("FxmlFile.controller.created", createdController), createdController);
    }

    /** Lists the packages of the source root chosen, found off the JavaFX thread. */
    private void listPackages() {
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
        showCreated();
        changed.run();
    }

    private void showCreated() {
        FileObject root = root();
        String in = packageName();
        created.setText(root == null || name().isEmpty()
                ? "" : shown(root, in, NewFileNames.fileName(name(), EXTENSION)));
        FileObject javaRoot = root == null || !withController.isSelected() ? null : javaRootFor(root);
        createdController.setText(javaRoot == null || controllerName().isEmpty()
                ? "" : shown(javaRoot, in, NewFileNames.fileName(controllerName(), "java")));
    }

    private static String shown(FileObject root, String in, String file) {
        StringBuilder shown = new StringBuilder(NewFileNames.displayPath(root));
        if (!in.isEmpty()) {
            shown.append(File.separatorChar).append(in.replace('.', File.separatorChar));
        }
        return shown.append(File.separatorChar).append(file).toString();
    }

    /** The name proposed for the controller: the one of the file, as a class, with Controller. */
    private String proposedController() {
        String file = name();
        StringBuilder type = new StringBuilder();
        boolean upper = true;
        for (int i = 0; i < file.length(); i++) {
            char c = file.charAt(i);
            if (type.isEmpty() ? Character.isJavaIdentifierStart(c) : Character.isJavaIdentifierPart(c)) {
                type.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            } else {
                // What a class name cannot have starts a word of it: main-view is MainView.
                upper = true;
            }
        }
        return type.isEmpty() ? "" : type + "Controller";
    }

    private FileObject root() {
        return location.getValue() == null ? null : location.getValue().root();
    }

    private String name() {
        String typed = name.getText() == null ? "" : name.getText().trim();
        // The name is asked without its extension, and is often typed with it.
        return typed.toLowerCase(java.util.Locale.ROOT).endsWith('.' + EXTENSION)
                ? typed.substring(0, typed.length() - EXTENSION.length() - 1) : typed;
    }

    private String controllerName() {
        return controller.getText() == null ? "" : controller.getText().trim();
    }

    private String packageName() {
        String text = packages.getEditor().getText();
        return text == null ? "" : text.trim();
    }

    private static Label label(String key, Node field) {
        Label label = new Label(message(key));
        label.setLabelFor(field);
        return label;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(FxmlTargetPage.class, key, arguments);
    }

    private static final class LocationCell extends ListCell<Location> {
        @Override
        protected void updateItem(Location item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty || item == null ? null : item.displayName());
        }
    }
}
