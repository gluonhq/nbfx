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
package org.netbeans.modules.nbfx.platform.theme;

import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * A spinner is of the theme wherever it is: a field with its number at the right, beside two
 * chevrons one over the other, drawn by the sheet of the common controls.
 */
public class ThemeSpinnerTest {

    @After
    public void tearDown() throws InterruptedException {
        NbfxTheme.dispose();
        JavaFxTestSupport.hideWindows();
        NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
    }

    @Test
    public void aSpinnerHasItsNumberAtTheRightAndTheChevronsOfTheTheme() throws Exception {
        NbPreferences.forModule(NbfxTheme.class).put("themeMode", ThemeMode.LIGHT.name());
        JavaFxTestSupport.onFx(() -> {
            Spinner<Integer> spinner = new Spinner<>(1, 8, 4);
            Stage stage = new Stage();
            Scene scene = new Scene(new VBox(spinner), 300, 100);
            stage.setScene(scene);
            stage.show();
            NbfxTheme.apply(scene);
            assertEquals("light", NbfxTheme.current());
            scene.getRoot().applyCss();
            scene.getRoot().layout();

            TextField field = spinner.getEditor();
            assertEquals(Pos.CENTER_RIGHT, field.getAlignment());
            // One over the other, at the right of the number, as wide as each other.
            Region up = (Region) spinner.lookup(".increment-arrow-button");
            Region down = (Region) spinner.lookup(".decrement-arrow-button");
            assertTrue(up.getBoundsInParent().getMinX() >= field.getBoundsInParent().getMaxX() - 0.5);
            assertEquals(up.getBoundsInParent().getMinX(), down.getBoundsInParent().getMinX(), 0.5);
            assertTrue(up.getBoundsInParent().getMaxY() <= down.getBoundsInParent().getMinY() + 0.5);
            // The chevrons, in the colour of the icons of the theme: the same drawing, one turned over.
            Region upArrow = (Region) spinner.lookup(".increment-arrow");
            Region downArrow = (Region) spinner.lookup(".decrement-arrow");
            Color icon = Color.web("#666666");
            assertEquals(icon, upArrow.getBackground().getFills().get(0).getFill());
            assertEquals(icon, downArrow.getBackground().getFills().get(0).getFill());
            assertEquals(downArrow.getShape().toString(), upArrow.getShape().toString());
            assertEquals(-1, upArrow.getScaleY(), 0);
            assertEquals(1, downArrow.getScaleY(), 0);
            stage.hide();
            return null;
        });
    }
}
