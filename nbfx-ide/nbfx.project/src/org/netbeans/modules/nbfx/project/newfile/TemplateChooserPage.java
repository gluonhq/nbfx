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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;
import org.netbeans.api.nbfx.project.ProjectIconProvider;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCategory;
import org.netbeans.api.nbfx.wizard.WizardPanel;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The first page of New File, Choose File Type: the project to create in, a filter, the
 * categories of templates and the templates of the one selected, with the description of the
 * template selected. It lists what the project chosen has a use for, and lists it anew when
 * another project is chosen.
 * <p>
 * It only chooses: the wizard does not finish from it, and the page that follows is the one of
 * the template chosen.
 */
public final class TemplateChooserPage implements WizardPanel {

    private static final Logger LOG = Logger.getLogger(TemplateChooserPage.class.getName());
    /** How far a module is set in under its project in the list of projects. */
    private static final double INDENT = 16;
    private static final String STYLESHEET = TemplateChooserPage.class.getResource("newfile.css").toExternalForm();

    private final Function<FileObject, List<TemplateCategory>> offered;
    private final Executor background;
    private final ComboBox<FileObject> project = new ComboBox<>();
    private final TextField filter = new TextField();
    private final TreeView<TemplateCategory> categories = new TreeView<>(new TreeItem<>());
    private final ListView<Template> templates = new ListView<>();
    private final Label description = new Label();
    private final GridPane grid = new GridPane();
    private List<TemplateCategory> listed = List.of();
    private Runnable changed = () -> { };
    /** How deep each project listed is in another: 0 for an open project, 1 for a module of it. */
    private Map<FileObject, Integer> depths = Map.of();
    /** Set while the projects are listed anew, which is not the user choosing another. */
    private boolean listingProjects;
    /** Counts the listings asked for, so that an answer that comes late is not shown. */
    private int asked;

    /**
     * Creates the page. Must run on the JavaFX thread.
     *
     * @param projects   the folders of the projects to choose from; none where there is no project
     * @param selected   the one of {@code projects} to start with, or {@code null}
     * @param offered    the categories to list for the folder of a project, or for {@code null}
     *                   where there is none; run on {@code background}
     * @param background what runs what reads the configuration, off the JavaFX thread
     */
    public TemplateChooserPage(List<FileObject> projects, FileObject selected,
            Function<FileObject, List<TemplateCategory>> offered, Executor background) {
        this.offered = offered;
        this.background = background;
        project.getItems().setAll(projects);
        project.setCellFactory(list -> new ProjectCell(true));
        project.setButtonCell(new ProjectCell(false));
        project.setMaxWidth(Double.MAX_VALUE);
        if (selected != null && projects.contains(selected)) {
            project.setValue(selected);
        } else if (!projects.isEmpty()) {
            project.setValue(projects.getFirst());
        }
        categories.setShowRoot(false);
        categories.setCellFactory(tree -> new CategoryCell());
        templates.setCellFactory(list -> new TemplateCell());
        description.setWrapText(true);
        description.getStyleClass().add("new-file-description");
        build();
        project.valueProperty().addListener((observable, old, now) -> {
            if (!listingProjects) {
                list();
            }
        });
        filter.textProperty().addListener((observable, old, now) -> showTemplates());
        categories.getSelectionModel().selectedItemProperty().addListener((observable, old, now) -> showTemplates());
        templates.getSelectionModel().selectedItemProperty().addListener((observable, old, now) -> {
            describe(now);
            changed.run();
        });
        list();
    }

    @Override
    public String getTitle() {
        return message("NewFile.chooser.title");
    }

    @Override
    public Node getComponent() {
        return grid;
    }

    @Override
    public Node getInitialFocus() {
        return filter;
    }

    @Override
    public boolean isValid() {
        return getTemplate() != null;
    }

    @Override
    public boolean isFinishable() {
        return false;
    }

    @Override
    public void setChangeListener(Runnable listener) {
        changed = listener;
    }

    /** The template chosen, or {@code null} while none is. */
    public Template getTemplate() {
        return templates.getSelectionModel().getSelectedItem();
    }

    /** The folder of the project chosen, or {@code null} where there is none. */
    public FileObject getProject() {
        return project.getValue();
    }

    /**
     * Lists {@code projects} to choose from in place of what was listed: each with how deep it
     * is in another, a module under its project. The project chosen stays chosen where it is
     * among them, and its templates are not listed anew.
     */
    public void setProjects(Map<FileObject, Integer> projects) {
        FileObject chosen = project.getValue();
        FileObject now = chosen != null && projects.containsKey(chosen)
                ? chosen
                : projects.keySet().stream().findFirst().orElse(null);
        listingProjects = true;
        try {
            depths = Map.copyOf(projects);
            // Cleared first: the box keeps the row that was selected, which after the items
            // change is the row of another project, and shows that one with the value unchanged.
            project.getSelectionModel().clearSelection();
            project.getItems().setAll(projects.keySet());
            if (now != null) {
                project.getSelectionModel().select(now);
            }
            project.setValue(now);
        } finally {
            listingProjects = false;
        }
        if (!java.util.Objects.equals(chosen, now)) {
            list();
        }
    }

    ComboBox<FileObject> projectBox() {
        return project;
    }

    TextField filterField() {
        return filter;
    }

    TreeView<TemplateCategory> categoryTree() {
        return categories;
    }

    ListView<Template> templateList() {
        return templates;
    }

    Label descriptionLabel() {
        return description;
    }

    private void build() {
        grid.getStyleClass().add("new-file-chooser");
        grid.getStylesheets().add(STYLESHEET);
        grid.setHgap(8);
        grid.setVgap(6);
        grid.setPadding(new Insets(4));
        ColumnConstraints left = new ColumnConstraints();
        left.setPercentWidth(42);
        ColumnConstraints right = new ColumnConstraints();
        right.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(left, right);

        Label projectLabel = label("NewFile.chooser.project", project);
        GridPane top = new GridPane();
        top.setHgap(8);
        top.setVgap(6);
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        top.getColumnConstraints().addAll(new ColumnConstraints(), fields);
        int row = 0;
        if (!project.getItems().isEmpty()) {
            top.addRow(row++, projectLabel, project);
        }
        Label filterLabel = label("NewFile.chooser.filter", filter);
        filterLabel.setGraphic(TemplateIcons.view(TemplateIcons.FIND));
        top.addRow(row, filterLabel, filter);
        grid.add(top, 0, 0, 2, 1);

        categories.setPrefSize(200, 170);
        templates.setPrefSize(260, 170);
        categories.setAccessibleRole(AccessibleRole.TREE_VIEW);
        VBox categoryBox = new VBox(4, label("NewFile.chooser.categories", categories), categories);
        VBox templateBox = new VBox(4, label("NewFile.chooser.templates", templates), templates);
        VBox.setVgrow(categories, Priority.ALWAYS);
        VBox.setVgrow(templates, Priority.ALWAYS);
        grid.add(categoryBox, 0, 1);
        grid.add(templateBox, 1, 1);

        ScrollPane described = new ScrollPane(description);
        described.setFitToWidth(true);
        described.setPrefHeight(64);
        described.setMinHeight(48);
        described.getStyleClass().add("new-file-description-pane");
        VBox descriptionBox = new VBox(4, label("NewFile.chooser.description", description), described);
        grid.add(descriptionBox, 0, 2, 2, 1);

        RowConstraints lists = new RowConstraints();
        lists.setVgrow(Priority.ALWAYS);
        grid.getRowConstraints().addAll(new RowConstraints(), lists, new RowConstraints());
    }

    /** Lists the templates the project chosen is offered, read off the JavaFX thread. */
    private void list() {
        int request = ++asked;
        FileObject chosen = project.getValue();
        background.execute(() -> {
            List<TemplateCategory> found;
            try {
                found = offered.apply(chosen);
            } catch (RuntimeException ex) {
                LOG.log(Level.WARNING, "The templates could not be listed", ex);
                found = List.of();
            }
            List<TemplateCategory> answer = found;
            onFx(() -> {
                if (request == asked) {
                    show(answer);
                }
            });
        });
    }

    /** Shows {@code found}, with the category and the template that were selected when they are still there. */
    private void show(List<TemplateCategory> found) {
        TreeItem<TemplateCategory> was = categories.getSelectionModel().getSelectedItem();
        String category = was == null ? null : was.getValue().id();
        Template template = getTemplate();
        listed = found;
        TreeItem<TemplateCategory> root = new TreeItem<>();
        TreeItem<TemplateCategory> again = null;
        for (TemplateCategory each : found) {
            TreeItem<TemplateCategory> item = item(each);
            root.getChildren().add(item);
            TreeItem<TemplateCategory> same = find(item, category);
            again = again == null ? same : again;
        }
        categories.setRoot(root);
        if (again != null) {
            categories.getSelectionModel().select(again);
        } else if (!root.getChildren().isEmpty()) {
            categories.getSelectionModel().select(root.getChildren().getFirst());
        }
        showTemplates();
        if (template != null && templates.getItems().contains(template)) {
            templates.getSelectionModel().select(template);
        }
        changed.run();
    }

    private static TreeItem<TemplateCategory> item(TemplateCategory category) {
        TreeItem<TemplateCategory> item = new TreeItem<>(category);
        for (TemplateCategory inside : category.categories()) {
            item.getChildren().add(item(inside));
        }
        item.setExpanded(true);
        return item;
    }

    private static TreeItem<TemplateCategory> find(TreeItem<TemplateCategory> item, String id) {
        if (id == null) {
            return null;
        }
        if (item.getValue().id().equals(id)) {
            return item;
        }
        for (TreeItem<TemplateCategory> child : item.getChildren()) {
            TreeItem<TemplateCategory> found = find(child, id);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * Shows the templates of the category selected, or with a filter those of every category
     * whose name has its text, and selects the first.
     */
    private void showTemplates() {
        String text = filter.getText() == null ? "" : filter.getText().trim().toLowerCase(Locale.ROOT);
        List<Template> shown = new ArrayList<>();
        if (text.isEmpty()) {
            TreeItem<TemplateCategory> selected = categories.getSelectionModel().getSelectedItem();
            if (selected != null && selected.getValue() != null) {
                shown.addAll(selected.getValue().templates());
            }
        } else {
            for (TemplateCategory category : listed) {
                for (Template template : category.allTemplates()) {
                    if (template.displayName().toLowerCase(Locale.ROOT).contains(text)) {
                        shown.add(template);
                    }
                }
            }
        }
        // With a filter the categories say nothing of what is listed.
        categories.setDisable(!text.isEmpty());
        Template was = getTemplate();
        templates.getItems().setAll(shown);
        if (was != null && shown.contains(was)) {
            templates.getSelectionModel().select(was);
        } else if (!shown.isEmpty()) {
            templates.getSelectionModel().selectFirst();
        } else {
            describe(null);
            changed.run();
        }
    }

    /** Shows the description of {@code template}, read from its page off the JavaFX thread. */
    private void describe(Template template) {
        description.setText("");
        if (template == null) {
            return;
        }
        if (template.description().isEmpty()) {
            description.setText(noDescription(template));
            return;
        }
        background.execute(() -> {
            String read = descriptionOf(template);
            String text = read.isEmpty() ? noDescription(template) : read;
            onFx(() -> {
                if (template.equals(getTemplate())) {
                    description.setText(text);
                }
            });
        });
    }

    /** What is said of a template that comes with no description: the kind of file it creates. */
    static String noDescription(Template template) {
        String extension = template.extension();
        return extension.isEmpty()
                ? message("NewFile.chooser.description.none", template.displayName())
                : message("NewFile.chooser.description.extension", extension);
    }

    /** The text of the page that describes {@code template}, without its markup. */
    static String descriptionOf(Template template) {
        try (InputStream in = URI.create(template.description()).toURL().openStream()) {
            return plainText(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(Level.FINE, "No description for " + template.id(), ex);
            return "";
        }
    }

    /**
     * The text of a page of HTML as one paragraph: what is between its tags, without its
     * comments, head and scripts, and with the few entities such pages use.
     */
    static String plainText(String html) {
        String text = html
                .replaceAll("(?s)<!--.*?-->", " ")
                .replaceAll("(?is)<(head|script|style)\\b.*?</\\1>", " ")
                .replaceAll("(?s)<[^>]*>", " ")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&");
        return text.replaceAll("\\s+", " ").trim();
    }

    private static void onFx(Runnable task) {
        if (Platform.isFxApplicationThread()) {
            task.run();
        } else {
            Platform.runLater(task);
        }
    }

    private static Label label(String key, Node field) {
        Label label = new Label(message(key));
        label.setLabelFor(field);
        return label;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(TemplateChooserPage.class, key, arguments);
    }

    /** A project with its icon; in the list, a module is set in under the project it is of. */
    private final class ProjectCell extends ListCell<FileObject> {
        private final boolean listed;

        ProjectCell(boolean listed) {
            this.listed = listed;
        }

        @Override
        protected void updateItem(FileObject item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            setText(NewFileTemplates.projectName(item));
            Node icon = projectIcon(item);
            int depth = listed ? depths.getOrDefault(item, 0) : 0;
            if (depth > 0) {
                // The cell keeps the padding of the theme; the icon is moved in.
                Region indent = new Region();
                indent.setMinWidth(depth * INDENT);
                setGraphic(icon == null ? indent : new HBox(indent, icon));
            } else {
                setGraphic(icon);
            }
        }
    }

    /**
     * The icon the Projects view has for the project in {@code folder}: of one of its roots, or
     * for a module the one of its kind of project. A new one each time, a node has one parent.
     */
    private static Node projectIcon(FileObject folder) {
        ProjectIconProvider icons = Lookup.getDefault().lookup(ProjectIconProvider.class);
        if (icons == null) {
            return null;
        }
        Node icon = icons.createIcon(folder);
        return icon != null ? icon : icons.createIcon(folder, NewFileTemplates.moduleIconName(folder));
    }

    private static final class CategoryCell extends TreeCell<TemplateCategory> {
        private final Node folder = TemplateIcons.folder();

        @Override
        protected void updateItem(TemplateCategory item, boolean empty) {
            super.updateItem(item, empty);
            boolean none = empty || item == null;
            setText(none ? null : item.displayName());
            setGraphic(none ? null : folder);
        }
    }

    private static final class TemplateCell extends ListCell<Template> {
        @Override
        protected void updateItem(Template item, boolean empty) {
            super.updateItem(item, empty);
            boolean none = empty || item == null;
            setText(none ? null : item.displayName());
            setGraphic(none ? null : TemplateIcons.view(item));
        }
    }
}
