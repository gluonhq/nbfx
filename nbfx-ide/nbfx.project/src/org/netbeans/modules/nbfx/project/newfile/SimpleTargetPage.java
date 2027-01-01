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

import java.io.File;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.DirectoryChooser;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePage;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.netbeans.modules.nbfx.project.ui.api.NewFileTask;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.NbBundle;

/**
 * The page of New File for a template that needs a name and a folder and no more: any file
 * that is not of a language with a page of its own, and a folder. In a project the folder is
 * written from the folder of the project, and may be one that is not there yet; without one it
 * is a folder of the disk, chosen with Browse.
 */
public final class SimpleTargetPage implements NewFilePage {

    private final Template template;
    private final TemplateCreator creator;
    /** The folder of the project, or {@code null} without one. */
    private final FileObject project;
    /** Where the path of the Folder field starts: the folder of the project, or the folder chosen. */
    private FileObject base;
    private final TextField name = new TextField();
    private final TextField folder = new TextField();
    private final TextField created = new TextField();
    private final GridPane grid = new GridPane();
    private Runnable changed = () -> { };

    /**
     * Creates the page for {@code template} in {@code place}. Must run on the JavaFX thread.
     *
     * @param creator what creates from the template at Finish
     */
    public SimpleTargetPage(Template template, NewFilePlace place, TemplateCreator creator) {
        this.template = template;
        this.creator = creator;
        this.project = place.project();
        FileObject start = place.folder();
        if (project != null) {
            base = project;
            folder.setText(start != null && FileUtil.isParentOf(project, start)
                    ? FileUtil.getRelativePath(project, start) : "");
        } else {
            base = start != null ? start : home();
            folder.setText(base == null ? "" : NewFileNames.displayPath(base));
            // Without a project to start from, the folder is one that is there: chosen, not typed.
            folder.setEditable(false);
        }
        name.setText(NewFileNames.free(target(), proposedName(), template.extension()));
        created.setEditable(false);
        created.setFocusTraversable(false);
        build();
        name.textProperty().addListener((observable, old, now) -> inputChanged());
        folder.textProperty().addListener((observable, old, now) -> inputChanged());
        showCreated();
    }

    @Override
    public String getTitle() {
        return message("NewFile.page.title");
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
        String asked = name().isEmpty() ? null : name();
        if (base == null || !base.isValid()) {
            return WizardMessage.error(message("NewFile.error.noFolder"));
        }
        if (asked == null) {
            return WizardMessage.info(message(template.folder() ? "NewFile.hint.folder" : "NewFile.hint.file"));
        }
        // A folder may be named with the folders on its way; a file is named in its folder.
        boolean named = template.folder()
                ? NewFileNames.isRelativePath(asked)
                : asked.indexOf('/') < 0 && asked.indexOf('\\') < 0;
        if (!named) {
            return WizardMessage.error(message("NewFile.error.badName", asked));
        }
        String path = path();
        if (!NewFileNames.isRelativePath(path)) {
            return WizardMessage.error(message("NewFile.error.badFolder", folder.getText().trim()));
        }
        FileObject deepest = NewFileNames.deepest(base, path);
        if (!deepest.isFolder()) {
            return WizardMessage.error(message("NewFile.error.notFolder", deepest.getNameExt()));
        }
        if (!deepest.canWrite()) {
            return WizardMessage.error(message("NewFile.error.readOnly", FileUtil.getFileDisplayName(deepest)));
        }
        FileObject target = target();
        String file = NewFileNames.fileName(asked, template.extension());
        if (target != null && target.getFileObject(file) != null) {
            return WizardMessage.error(message("NewFile.error.exists", file));
        }
        return null;
    }

    @Override
    public NewFileTask createTask() {
        // What the fields hold now: the task runs off the JavaFX thread, and reads no control.
        FileObject from = base;
        String path = path();
        String asked = name();
        return () -> {
            FileObject target = path.isEmpty() ? from : FileUtil.createFolder(from, path);
            return creator.create(TemplateRequest.of(template, target).withName(asked));
        };
    }

    /** The field of the name, for a test to type in. */
    TextField nameField() {
        return name;
    }

    /** The field of the folder, for a test to type in. */
    TextField folderField() {
        return folder;
    }

    /** The field that shows what will be created. */
    TextField createdField() {
        return created;
    }

    private void build() {
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(4));
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(new ColumnConstraints(), fields, new ColumnConstraints());
        int row = 0;
        grid.addRow(row++, label(template.folder() ? "NewFile.name.folder" : "NewFile.name.file", name), name);
        if (project != null) {
            TextField shown = new TextField(NewFileTemplates.projectName(project));
            shown.setEditable(false);
            shown.setFocusTraversable(false);
            grid.addRow(row++, label("NewFile.project", shown), shown);
        }
        Button browse = new Button(message("NewFile.browse"));
        browse.setOnAction(event -> browse());
        grid.addRow(row++, label("NewFile.folder", folder), folder, browse);
        grid.addRow(row, label(template.folder() ? "NewFile.created.folder" : "NewFile.created.file", created),
                created);
    }

    /** Asks for a folder of the disk: any without a project, one of the project with one. */
    private void browse() {
        DirectoryChooser chooser = new DirectoryChooser();
        FileObject shown = target() != null ? target() : base;
        File start = shown == null ? null : FileUtil.toFile(shown);
        if (start != null && start.isDirectory()) {
            chooser.setInitialDirectory(start);
        }
        File chosen = chooser.showDialog(grid.getScene() == null ? null : grid.getScene().getWindow());
        FileObject picked = chosen == null ? null : FileUtil.toFileObject(FileUtil.normalizeFile(chosen));
        if (picked == null) {
            return;
        }
        if (project == null) {
            base = picked;
            folder.setText(NewFileNames.displayPath(picked));
        } else if (picked.equals(project)) {
            folder.setText("");
        } else if (FileUtil.isParentOf(project, picked)) {
            folder.setText(FileUtil.getRelativePath(project, picked));
        }
        // A folder outside the project is not one of it: the field stays as it was.
    }

    private void inputChanged() {
        showCreated();
        changed.run();
    }

    private void showCreated() {
        if (base == null) {
            created.setText("");
            return;
        }
        StringBuilder shown = new StringBuilder(NewFileNames.displayPath(base));
        for (String part : new String[] {path(), name().isEmpty() ? "" : fileName()}) {
            if (!part.isEmpty()) {
                shown.append(File.separatorChar).append(part.replace('/', File.separatorChar));
            }
        }
        created.setText(shown.toString());
    }

    private String fileName() {
        return NewFileNames.fileName(name(), template.extension());
    }

    private String name() {
        return name.getText() == null ? "" : name.getText().trim();
    }

    /** The path of the Folder field below {@link #base}, with {@code /} and none at its ends. */
    private String path() {
        if (project == null) {
            return "";
        }
        String text = folder.getText() == null ? "" : folder.getText().trim().replace(File.separatorChar, '/');
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    /** The folder to create in, or {@code null} while it is not there or not a folder. */
    private FileObject target() {
        if (base == null || !NewFileNames.isRelativePath(path())) {
            return null;
        }
        FileObject deepest = NewFileNames.deepest(base, path());
        boolean whole = path().isEmpty()
                ? deepest.equals(base)
                : path().equals(FileUtil.getRelativePath(base, deepest));
        return whole && deepest.isFolder() ? deepest : null;
    }

    /** The name NetBeans proposes: what the template says, or {@code new} and its own name. */
    private String proposedName() {
        if (!template.targetName().isEmpty()) {
            return template.targetName();
        }
        return template.folder() ? "newfolder" : "new" + template.name();
    }

    private static FileObject home() {
        String home = System.getProperty("user.home");
        return home == null ? null : FileUtil.toFileObject(FileUtil.normalizeFile(new File(home)));
    }

    private static Label label(String key, Node field) {
        Label label = new Label(message(key));
        label.setLabelFor(field);
        return label;
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(SimpleTargetPage.class, key, arguments);
    }
}
