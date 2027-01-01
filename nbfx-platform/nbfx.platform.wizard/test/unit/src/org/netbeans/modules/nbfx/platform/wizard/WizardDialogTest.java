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
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.wizard.Wizard;
import org.netbeans.api.nbfx.wizard.WizardMessage;
import org.netbeans.api.nbfx.wizard.WizardPanel;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The wizard dialog: its buttons, its message and its steps as the pages of a wizard change.
 * The dialog is shown and not waited for, so the JavaFX thread of the test is never held by it.
 */
public class WizardDialogTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void finishFollowsWhatIsTyped() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NamePage page = new NamePage("Name and Location", "");
            WizardDialog dialog = new WizardDialog(new Pages("New", () -> List.of(page)), null);
            dialog.dialog().show();

            assertEquals("Name and Location", dialog.titleLabel().getText());
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());
            assertTrue("the only page has no next", dialog.button(WizardDialog.NEXT).isDisable());
            assertTrue(dialog.button(WizardDialog.BACK).isDisable());
            assertEquals("Provide a name.", dialog.messageLabel().getText());
            assertTrue(dialog.messageLabel().getStyleClass().contains("wizard-message-info"));

            page.name.setText("9lives");
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());
            assertEquals("Not a name.", dialog.messageLabel().getText());
            assertTrue(dialog.messageLabel().getStyleClass().contains("wizard-message-error"));
            assertFalse(dialog.messageLabel().getStyleClass().contains("wizard-message-info"));

            page.name.setText("lower");
            assertFalse("a warning does not stop the wizard", dialog.button(WizardDialog.FINISH).isDisable());
            assertTrue(dialog.messageLabel().getStyleClass().contains("wizard-message-warning"));
            assertTrue("Enter finishes", dialog.button(WizardDialog.FINISH).isDefaultButton());

            page.name.setText("Main");
            assertFalse(dialog.button(WizardDialog.FINISH).isDisable());
            assertEquals("", dialog.messageLabel().getText());
            assertFalse(dialog.messageLabel().getStyleClass().contains("wizard-message-warning"));

            page.name.setText("");
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());
            assertFalse(dialog.button(WizardDialog.FINISH).isDefaultButton());
            assertEquals("a page is asked for its component once", 1, page.created.get());
        });
    }

    @Test
    public void aPageThatSaysNothingIsAskedWhenItIsShown() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            // A wizard written for the first version of the contract.
            boolean[] valid = {false};
            WizardPanel first = new WizardPanel() {
                @Override
                public String getTitle() {
                    return "First";
                }

                @Override
                public Node getComponent() {
                    return new Label("first");
                }
            };
            WizardPanel second = new WizardPanel() {
                @Override
                public String getTitle() {
                    return "Second";
                }

                @Override
                public Node getComponent() {
                    return new Label("second");
                }

                @Override
                public boolean isValid() {
                    return valid[0];
                }
            };
            WizardDialog dialog = new WizardDialog(new Pages("Old", () -> List.of(first, second)), null);
            dialog.dialog().show();

            assertFalse(dialog.button(WizardDialog.NEXT).isDisable());
            assertTrue("Enter goes on", dialog.button(WizardDialog.NEXT).isDefaultButton());
            // A page not seen yet does not hold Finish back, as before.
            assertFalse(dialog.button(WizardDialog.FINISH).isDisable());
            assertEquals(List.of("1. First", "2. Second"), texts(dialog.stepLabels()));

            dialog.button(WizardDialog.NEXT).fire();
            assertEquals("Second", dialog.titleLabel().getText());
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());
            assertFalse(dialog.button(WizardDialog.BACK).isDisable());
            assertTrue(dialog.dialog().isShowing());

            valid[0] = true;
            dialog.button(WizardDialog.BACK).fire();
            dialog.button(WizardDialog.NEXT).fire();
            assertFalse(dialog.button(WizardDialog.FINISH).isDisable());
        });
    }

    @Test
    public void thePagesThatFollowDependOnWhatAPageChose() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ChoicePage chooser = new ChoicePage();
            NamePage javaClass = new NamePage("New Java Class", "NewClass");
            NamePage folder = new NamePage("New Folder", "folder");
            Wizard wizard = new Pages("New File", () -> {
                String chosen = chooser.choice.getValue();
                if (chosen == null) {
                    return List.of(chooser);
                }
                return List.of(chooser, chosen.equals("Java Class") ? javaClass : folder);
            }) {
                @Override
                public List<String> getSteps() {
                    return getPages().size() == 1
                            ? List.of(chooser.getTitle(), "...")
                            : List.of(chooser.getTitle(), "Name and Location");
                }
            };
            WizardDialog dialog = new WizardDialog(wizard, null);
            dialog.dialog().show();

            assertEquals(List.of("1. Choose File Type", "2. ..."), texts(dialog.stepLabels()));
            assertTrue(dialog.stepLabels().get(0).getStyleClass().contains("wizard-step-current"));
            assertFalse(dialog.stepLabels().get(1).getStyleClass().contains("wizard-step-current"));
            assertTrue(dialog.button(WizardDialog.NEXT).isDisable());
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());

            chooser.choice.setValue("Java Class");
            assertEquals(List.of("1. Choose File Type", "2. Name and Location"), texts(dialog.stepLabels()));
            assertFalse(dialog.button(WizardDialog.NEXT).isDisable());
            assertTrue("a page that only chooses does not finish", dialog.button(WizardDialog.FINISH).isDisable());
            assertTrue(dialog.button(WizardDialog.NEXT).isDefaultButton());

            dialog.button(WizardDialog.NEXT).fire();
            assertEquals("New Java Class", dialog.titleLabel().getText());
            assertTrue(dialog.stepLabels().get(1).getStyleClass().contains("wizard-step-current"));
            assertFalse(dialog.button(WizardDialog.FINISH).isDisable());
            assertTrue(dialog.button(WizardDialog.NEXT).isDisable());

            // Back, another choice, and the page that follows is the other one.
            dialog.button(WizardDialog.BACK).fire();
            assertEquals("Choose File Type", dialog.titleLabel().getText());
            chooser.choice.setValue("Folder");
            dialog.button(WizardDialog.NEXT).fire();
            assertEquals("New Folder", dialog.titleLabel().getText());
            // The page left behind is not part of the wizard, and what it holds does not count.
            javaClass.name.setText("");
            assertFalse(dialog.button(WizardDialog.FINISH).isDisable());
            folder.name.setText("");
            assertTrue(dialog.button(WizardDialog.FINISH).isDisable());
        });
    }

    @Test
    public void theWizardRunsWhenFinishClosedItAndNotOtherwise() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            AtomicInteger finished = new AtomicInteger();
            NamePage page = new NamePage("Name", "Main");
            Wizard wizard = new Pages("New", () -> List.of(page)) {
                @Override
                public void finish() {
                    finished.incrementAndGet();
                }
            };
            WizardDialog cancelled = new WizardDialog(wizard, null);
            cancelled.dialog().show();
            cancelled.button(WizardDialog.CANCEL).fire();
            cancelled.finishIfAsked();
            assertFalse(cancelled.dialog().isShowing());
            assertEquals(0, finished.get());

            WizardDialog done = new WizardDialog(wizard, null);
            done.dialog().show();
            done.button(WizardDialog.FINISH).fire();
            done.finishIfAsked();
            assertFalse(done.dialog().isShowing());
            assertEquals(1, finished.get());
        });
    }

    @Test
    public void theTextOfTheFieldThePageNamesIsSelected() throws InterruptedException {
        NamePage page = new NamePage("Name", "NewClass");
        WizardDialog dialog = JavaFxTestSupport.onFx(() -> {
            WizardDialog shown = new WizardDialog(new Pages("New", () -> List.of(page)), null);
            shown.dialog().show();
            return shown;
        });
        JavaFxTestSupport.flush();
        JavaFxTestSupport.onFx(() -> {
            assertEquals("NewClass", page.name.getSelectedText());
            assertSame(page.name, dialog.dialog().getDialogPane().getScene().getFocusOwner());
        });
    }

    private static List<String> texts(List<Label> labels) {
        List<String> texts = new ArrayList<>();
        for (Label label : labels) {
            texts.add(label.getText());
        }
        return texts;
    }

    /** A wizard of the pages a supplier gives each time it is asked. */
    private static class Pages implements Wizard {

        private final String name;
        private final java.util.function.Supplier<List<WizardPanel>> pages;

        Pages(String name, java.util.function.Supplier<List<WizardPanel>> pages) {
            this.name = name;
            this.pages = pages;
        }

        @Override
        public String getId() {
            return name;
        }

        @Override
        public String getDisplayName() {
            return name;
        }

        @Override
        public List<WizardPanel> getPages() {
            return pages.get();
        }

        @Override
        public void finish() {
        }
    }

    /** A page with a name: valid when it is a Java identifier, with a warning for a small first letter. */
    private static final class NamePage implements WizardPanel {

        final TextField name;
        final AtomicInteger created = new AtomicInteger();
        private final String title;

        NamePage(String title, String proposed) {
            this.title = title;
            this.name = new TextField(proposed);
        }

        @Override
        public String getTitle() {
            return title;
        }

        @Override
        public Node getComponent() {
            created.incrementAndGet();
            return name;
        }

        @Override
        public boolean isValid() {
            String text = name.getText();
            return !text.isEmpty() && Character.isJavaIdentifierStart(text.charAt(0));
        }

        @Override
        public WizardMessage getMessage() {
            String text = name.getText();
            if (text.isEmpty()) {
                return WizardMessage.info("Provide a name.");
            }
            if (!isValid()) {
                return WizardMessage.error("Not a name.");
            }
            return Character.isLowerCase(text.charAt(0)) ? WizardMessage.warning("A small letter.") : null;
        }

        @Override
        public void setChangeListener(Runnable listener) {
            name.textProperty().addListener((observable, old, now) -> listener.run());
        }

        @Override
        public Node getInitialFocus() {
            return name;
        }
    }

    /** A page that chooses what follows it, and finishes nothing itself. */
    private static final class ChoicePage implements WizardPanel {

        final ComboBox<String> choice = new ComboBox<>();

        ChoicePage() {
            choice.getItems().addAll("Java Class", "Folder");
        }

        @Override
        public String getTitle() {
            return "Choose File Type";
        }

        @Override
        public Node getComponent() {
            return choice;
        }

        @Override
        public boolean isValid() {
            return choice.getValue() != null;
        }

        @Override
        public boolean isFinishable() {
            return false;
        }

        @Override
        public void setChangeListener(Runnable listener) {
            choice.valueProperty().addListener((observable, old, now) -> listener.run());
        }
    }
}
