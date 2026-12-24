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
package org.netbeans.modules.nbfx.ide.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.HPos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.RowConstraints;
import javafx.stage.Modality;
import javafx.stage.Window;
import org.openide.util.NbBundle;

/**
 * <em>Re-run with Different Parameters</em> for the console of a build: asks for what the build
 * tool runs, starting from the arguments of the build that filled the console, and runs the tool
 * with what the user makes of them, in the same console.
 * <p>
 * One dialog for every tool, in two parts as NetBeans asks for them: a line with what the tool
 * runs - the goals of Maven, the tasks of Gradle, the targets of Ant, with the options that go
 * with them, as on the tool's command line - and the properties of the build, one
 * {@code name=value} a line, which are its {@code -Dname=value} arguments: for Gradle those
 * are system properties and are called so, its project properties being {@code -P} options of
 * the line. Reset puts back what the build ran. Nothing to run is not run: OK waits for a
 * command, except for Ant, which runs the default target of the build file without one.
 */
final class RerunWith {

    private static final String PROPERTY = "-D";

    /**
     * Asks for the arguments of the tool named by its project type id, given those to start
     * from: {@code null} when the user cancels. A field, for a test to answer in place of the
     * dialog.
     */
    static BiFunction<String, List<String>, List<String>> prompt = RerunWith::ask;

    private RerunWith() {
    }

    /**
     * The action of a console: asks for the arguments of {@code tool} - {@code maven},
     * {@code gradle}, {@code ant} or another -, from {@code arguments}, and gives {@code run}
     * what the user makes of them, unless they cancel.
     */
    static Runnable action(String tool, List<String> arguments, Consumer<List<String>> run) {
        List<String> from = List.copyOf(arguments);
        return () -> {
            List<String> changed = prompt.apply(tool, from);
            if (changed != null) {
                run.accept(changed);
            }
        };
    }

    /** What the tool runs among {@code arguments}: all but its properties, as a line. */
    static String command(List<String> arguments) {
        List<String> words = new ArrayList<>();
        for (String argument : arguments) {
            if (!isProperty(argument)) {
                words.add(argument);
            }
        }
        return Arguments.format(words);
    }

    /** The properties among {@code arguments}: each {@code -Dname=value} as a line {@code name=value}. */
    static String properties(List<String> arguments) {
        StringBuilder lines = new StringBuilder();
        for (String argument : arguments) {
            if (isProperty(argument)) {
                lines.append(argument, PROPERTY.length(), argument.length()).append('\n');
            }
        }
        return lines.toString();
    }

    /**
     * The arguments of the two parts: the properties first, a line each - whatever blanks its
     * value has -, then the words of {@code command}.
     */
    static List<String> arguments(String command, String properties) {
        List<String> arguments = new ArrayList<>();
        if (properties != null) {
            for (String line : properties.split("\\R")) {
                String property = line.strip();
                if (!property.isEmpty()) {
                    // Written as on the command line: the same property.
                    arguments.add(property.startsWith(PROPERTY) ? property : PROPERTY + property);
                }
            }
        }
        arguments.addAll(Arguments.parse(command));
        return arguments;
    }

    /**
     * Whether {@code tool} has something to run with {@code command} as its line: any tool with
     * a goal, a task or a target there, and Ant with none, for the default target.
     */
    static boolean runs(String tool, String command) {
        return "ant".equalsIgnoreCase(tool) || command != null && !Arguments.parse(command).isEmpty();
    }

    private static boolean isProperty(String argument) {
        return argument.startsWith(PROPERTY) && argument.length() > PROPERTY.length();
    }

    /** The dialog. Called on the JavaFX Application Thread. */
    private static List<String> ask(String tool, List<String> arguments) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(message("RerunWith.title"));
        dialog.setResizable(true);
        Window owner = Window.getWindows().stream().filter(Window::isFocused).findFirst().orElse(null);
        if (owner != null) {
            dialog.initOwner(owner);
            dialog.initModality(Modality.WINDOW_MODAL);
        }
        TextField command = new TextField(command(arguments));
        command.setPrefColumnCount(40);
        command.setId("rerun-with-command");
        Label commandLabel = new Label(commandLabel(tool));
        commandLabel.setLabelFor(command);
        TextArea properties = new TextArea(properties(arguments));
        properties.setPrefRowCount(6);
        properties.setPrefColumnCount(40);
        properties.setPromptText(message("RerunWith.properties.prompt"));
        properties.setId("rerun-with-properties");
        Label propertiesLabel = new Label(message("RerunWith.properties", tool));
        propertiesLabel.setLabelFor(properties);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setHalignment(HPos.LEFT);
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        fields.setFillWidth(true);
        grid.getColumnConstraints().addAll(labels, fields);
        RowConstraints line = new RowConstraints();
        RowConstraints hint = new RowConstraints();
        RowConstraints area = new RowConstraints();
        area.setVgrow(Priority.ALWAYS);
        area.setValignment(VPos.TOP);
        grid.getRowConstraints().addAll(line, hint, area);
        // Why OK waits, under the line it waits for.
        Label empty = new Label(message("RerunWith.empty", tool));
        empty.getStyleClass().add("rerun-with-hint");
        empty.setId("rerun-with-empty");
        grid.addRow(0, commandLabel, command);
        grid.add(empty, 1, 1);
        grid.addRow(2, propertiesLabel, properties);

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(grid);
        pane.getStyleClass().add("rerun-with");
        pane.getStylesheets().add(Objects.requireNonNull(RerunWith.class.getResource("build.css")).toExternalForm());
        ButtonType reset = new ButtonType(message("RerunWith.reset"), ButtonBar.ButtonData.LEFT);
        pane.getButtonTypes().addAll(reset, ButtonType.OK, ButtonType.CANCEL);
        // Reset puts back what the build ran, and the dialog stays.
        pane.lookupButton(reset).addEventFilter(ActionEvent.ACTION, event -> {
            command.setText(command(arguments));
            properties.setText(properties(arguments));
            event.consume();
        });
        Node ok = pane.lookupButton(ButtonType.OK);
        command.textProperty().subscribe(text -> {
            boolean runs = runs(tool, text);
            ok.setDisable(!runs);
            empty.setVisible(!runs);
            empty.setManaged(!runs);
        });
        Platform.runLater(() -> {
            command.requestFocus();
            command.end();
        });
        ButtonType answer = dialog.showAndWait().orElse(ButtonType.CANCEL);
        return Objects.equals(answer, ButtonType.OK) ? arguments(command.getText(), properties.getText()) : null;
    }

    /** How {@code tool} calls what it runs: its goals, its tasks, its targets. */
    private static String commandLabel(String tool) {
        return message("RerunWith.command", tool);
    }

    /** The message {@code key} as {@code tool} has it - {@code key.maven}, {@code key.gradle} -, or else as any tool does. */
    static String message(String key, String tool) {
        if (tool != null) {
            try {
                return message(key + "." + tool.toLowerCase(Locale.ROOT));
            } catch (MissingResourceException ex) {
                // A tool this dialog has no word of its own for.
            }
        }
        return message(key);
    }

    private static String message(String key) {
        return NbBundle.getMessage(RerunWith.class, key);
    }
}
