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
package org.netbeans.api.nbfx.wizard;

import java.util.List;
import javafx.scene.Node;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** What a wizard and a page answer when they say nothing of their own: the first contract, kept. */
public class WizardDefaultsTest {

    private static WizardPanel page(String title) {
        return new WizardPanel() {
            @Override
            public String getTitle() {
                return title;
            }

            @Override
            public Node getComponent() {
                return null;
            }
        };
    }

    @Test
    public void aPageOfTheFirstContractIsValidFinishableAndSilent() {
        WizardPanel page = page("Name and Location");

        assertTrue(page.isValid());
        assertTrue(page.isFinishable());
        assertNull(page.getMessage());
        assertNull(page.getInitialFocus());
        // Told what to run, it keeps nothing and runs nothing.
        page.setChangeListener(() -> {
            throw new AssertionError("not run");
        });
    }

    @Test
    public void theStepsAreTheTitlesOfThePages() {
        List<WizardPanel> pages = List.of(page("Choose File Type"), page("Name and Location"));
        Wizard wizard = new Wizard() {
            @Override
            public String getId() {
                return "new";
            }

            @Override
            public String getDisplayName() {
                return "New";
            }

            @Override
            public List<WizardPanel> getPages() {
                return pages;
            }

            @Override
            public void finish() {
            }
        };

        assertEquals(List.of("Choose File Type", "Name and Location"), wizard.getSteps());
    }

    @Test
    public void aMessageHasAKindAndAText() {
        assertEquals(WizardMessage.Kind.ERROR, WizardMessage.error("no").kind());
        assertEquals(WizardMessage.Kind.WARNING, WizardMessage.warning("hm").kind());
        assertEquals(WizardMessage.Kind.INFO, WizardMessage.info("fill").kind());
        assertEquals("fill", WizardMessage.info("fill").text());
        assertThrows(NullPointerException.class, () -> WizardMessage.error(null));
        assertThrows(NullPointerException.class, () -> new WizardMessage(null, "x"));
    }
}
