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
package org.netbeans.modules.nbfx.platform.wizard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;
import org.netbeans.api.nbfx.wizard.Wizard;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.api.nbfx.wizard.WizardPanel;
import org.openide.util.NbBundle;

/**
 * Runs a {@link Wizard} in a dialog: its steps at the left, the page of the current one beside
 * them with what it has to say about its input under it, and Back / Next / Finish / Cancel,
 * the way the NetBeans wizard framework does.
 * <p>
 * Next and Finish follow the page: they are worked out when it is shown and whenever it
 * {@linkplain WizardPanel#setChangeListener says its input changed}, and with them the pages of
 * the wizard, which may depend on that input.
 *
 * @since 1.0
 */
public final class WizardDialog {

    static final ButtonType BACK = new ButtonType(
            NbBundle.getMessage(WizardDialog.class, "Wizard.back"), ButtonBar.ButtonData.BACK_PREVIOUS);
    static final ButtonType NEXT = new ButtonType(
            NbBundle.getMessage(WizardDialog.class, "Wizard.next"), ButtonBar.ButtonData.NEXT_FORWARD);
    static final ButtonType FINISH = new ButtonType(
            NbBundle.getMessage(WizardDialog.class, "Wizard.finish"), ButtonBar.ButtonData.FINISH);
    static final ButtonType CANCEL = ButtonType.CANCEL;
    private static final String STYLESHEET = Objects.requireNonNull(
            WizardDialog.class.getResource("wizard.css")).toExternalForm();
    private static final String CURRENT_STEP = "wizard-step-current";

    private final Wizard wizard;
    private final Dialog<ButtonType> dialog = new Dialog<>();
    private final Label title = new Label();
    private final StackPane content = new StackPane();
    private final Label message = new Label();
    private final VBox steps = new VBox();
    /** The component of each page that was shown: a page is asked for it once. */
    private final Map<WizardPanel, Node> components = new IdentityHashMap<>();
    /** The pages that were told what to run when their input changes. */
    private final Set<WizardPanel> listened = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<WizardPanel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    private List<WizardPanel> pages = List.of();
    private int index;

    /**
     * Creates the dialog of {@code wizard}, owned by {@code owner} when there is one, with its
     * first page. Must run on the FX thread.
     */
    WizardDialog(Wizard wizard, Window owner) {
        this.wizard = wizard;
        dialog.setTitle(wizard.getDisplayName());
        dialog.setResizable(true);
        if (owner != null) {
            dialog.initOwner(owner);
            dialog.initModality(Modality.WINDOW_MODAL);
        }
        DialogPane pane = dialog.getDialogPane();
        // The theme module adds the common control styles and the theme to every window as it
        // is shown, so only the wizard's own rules are loaded here.
        pane.getStylesheets().add(STYLESHEET);
        pane.getButtonTypes().addAll(BACK, NEXT, FINISH, CANCEL);

        title.getStyleClass().add("wizard-page-title");
        content.setMinSize(440, 260);
        message.getStyleClass().add("wizard-message");
        message.setWrapText(true);
        message.setMinHeight(Label.USE_PREF_SIZE);
        BorderPane page = new BorderPane(content);
        page.setTop(title);
        page.setBottom(message);
        BorderPane.setMargin(title, new Insets(0, 0, 8, 0));
        BorderPane.setMargin(message, new Insets(8, 0, 0, 0));

        Label stepsTitle = new Label(NbBundle.getMessage(WizardDialog.class, "Wizard.steps"));
        stepsTitle.getStyleClass().add("wizard-steps-title");
        steps.getStyleClass().add("wizard-steps-list");
        steps.setAccessibleRole(AccessibleRole.LIST_VIEW);
        steps.setAccessibleText(stepsTitle.getText());
        VBox stepsPane = new VBox(stepsTitle, steps);
        stepsPane.getStyleClass().add("wizard-steps");
        stepsPane.setMinWidth(150);

        BorderPane root = new BorderPane(page);
        root.setLeft(stepsPane);
        BorderPane.setMargin(stepsPane, new Insets(0, 16, 0, 0));
        pane.setContent(root);

        button(BACK).addEventFilter(ActionEvent.ACTION, event -> {
            if (index > 0) {
                index--;
                showPage();
            }
            event.consume();
        });
        button(NEXT).addEventFilter(ActionEvent.ACTION, event -> {
            // The pages are the ones worked out when the page last said it changed.
            if (index < pages.size() - 1 && pages.get(index).isValid()) {
                index++;
                showPage();
            }
            event.consume();
        });
        showPage();
    }

    /** Shows {@code wizard} and, if the user presses Finish, runs it. Must run on the FX thread. */
    public static void show(Wizard wizard) {
        List<WizardPanel> pages = wizard.getPages();
        if (pages == null || pages.isEmpty()) {
            return;
        }
        Window owner = Window.getWindows().stream().filter(Window::isFocused).findFirst().orElse(null);
        WizardDialog shown = new WizardDialog(wizard, owner);
        shown.dialog.showAndWait();
        shown.finishIfAsked();
    }

    /** The dialog, for a test to show without waiting for it. */
    Dialog<ButtonType> dialog() {
        return dialog;
    }

    /** Runs the wizard when the dialog was closed with Finish. */
    void finishIfAsked() {
        if (dialog.getResult() == FINISH) {
            wizard.finish();
        }
    }

    Button button(ButtonType type) {
        Node node = dialog.getDialogPane().lookupButton(type);
        return node instanceof Button button ? button : new Button();
    }

    /** The labels of the steps, in order. */
    List<Label> stepLabels() {
        List<Label> labels = new ArrayList<>();
        for (Node step : steps.getChildren()) {
            labels.add((Label) step);
        }
        return labels;
    }

    Label messageLabel() {
        return message;
    }

    Label titleLabel() {
        return title;
    }

    /** Puts the page at the index in the dialog, with the focus where it asks for it. */
    private void showPage() {
        update();
        WizardPanel page = pages.get(index);
        visited.add(page);
        title.setText(page.getTitle());
        content.getChildren().setAll(components.computeIfAbsent(page, WizardPanel::getComponent));
        // The buttons once more, now that the page counts as seen.
        update();
        Node focus = page.getInitialFocus();
        if (focus != null) {
            // Once the page is laid out in the window, or the request is lost.
            Platform.runLater(() -> {
                focus.requestFocus();
                if (focus instanceof TextInputControl text) {
                    text.selectAll();
                }
            });
        }
    }

    /** What a page runs when its input changed, from whatever thread. */
    private void changed() {
        if (Platform.isFxApplicationThread()) {
            update();
        } else {
            Platform.runLater(this::update);
        }
    }

    /** Asks the wizard for its pages and steps and the page shown for its state, and shows them. */
    private void update() {
        List<WizardPanel> now = wizard.getPages();
        if (now != null && !now.isEmpty()) {
            pages = List.copyOf(now);
        }
        index = Math.min(index, pages.size() - 1);
        for (WizardPanel page : pages) {
            if (listened.add(page)) {
                page.setChangeListener(this::changed);
            }
        }
        WizardPanel page = pages.get(index);
        boolean valid = page.isValid();
        Button back = button(BACK);
        Button next = button(NEXT);
        Button finish = button(FINISH);
        back.setDisable(index == 0);
        next.setDisable(index >= pages.size() - 1 || !valid);
        finish.setDisable(!page.isFinishable() || !allValid());
        // Enter does what moves the wizard on: Next while there is a next page, Finish at the
        // last, as in NetBeans.
        next.setDefaultButton(!next.isDisable());
        finish.setDefaultButton(next.isDisable() && !finish.isDisable());
        showMessage(page.getMessage());
        showSteps();
    }

    /** Whether the pages seen so far that are still part of the wizard are valid. */
    private boolean allValid() {
        for (WizardPanel page : pages) {
            if (visited.contains(page) && !page.isValid()) {
                return false;
            }
        }
        return true;
    }

    private void showMessage(WizardMessage said) {
        message.getStyleClass().removeAll("wizard-message-error", "wizard-message-warning", "wizard-message-info");
        if (said == null || said.text().isBlank()) {
            message.setText("");
            return;
        }
        message.setText(said.text());
        message.getStyleClass().add(switch (said.kind()) {
            case ERROR -> "wizard-message-error";
            case WARNING -> "wizard-message-warning";
            case INFO -> "wizard-message-info";
        });
    }

    private void showSteps() {
        List<String> names = wizard.getSteps();
        if (names == null) {
            names = List.of();
        }
        List<Node> labels = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Label step = new Label(NbBundle.getMessage(WizardDialog.class, "Wizard.step", i + 1, names.get(i)));
            step.getStyleClass().add("wizard-step");
            if (i == index) {
                step.getStyleClass().add(CURRENT_STEP);
                step.setAccessibleText(NbBundle.getMessage(WizardDialog.class, "Wizard.step.current",
                        i + 1, names.get(i)));
            }
            step.setAccessibleRole(AccessibleRole.LIST_ITEM);
            labels.add(step);
        }
        steps.getChildren().setAll(labels);
    }
}
