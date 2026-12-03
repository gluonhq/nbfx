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

import java.util.ArrayList;
import java.util.List;
import javafx.application.ColorScheme;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** What {@link NbfxTheme#install()} leaves behind: once installed, and nothing when it fails. */
public class NbfxThemeInstallTest {

    /** A scheme that counts the listeners on it. */
    private static final class CountedScheme extends SimpleObjectProperty<ColorScheme> {
        int listeners;

        CountedScheme() {
            super(ColorScheme.LIGHT);
        }

        @Override
        public void addListener(ChangeListener<? super ColorScheme> listener) {
            listeners++;
            super.addListener(listener);
        }

        @Override
        public void removeListener(ChangeListener<? super ColorScheme> listener) {
            listeners--;
            super.removeListener(listener);
        }
    }

    @Before
    public void followTheSystem() {
        // The mode under which the first notification applies the theme to the scenes there are.
        NbPreferences.forModule(NbfxTheme.class).put("themeMode", ThemeMode.SYSTEM.name());
    }

    @After
    public void tearDown() throws InterruptedException {
        NbfxTheme.dispose();
        JavaFxTestSupport.hideWindows();
        NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
    }

    @Test
    public void installsOnceThoughTheFirstNotificationAppliesTheThemeAndAsksAgain() throws Exception {
        CountedScheme scheme = new CountedScheme();
        Scene scene = JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(), 200, 100));
            stage.show();
            return stage.getScene();
        });

        JavaFxTestSupport.onFx(() -> NbfxTheme.install(scheme, Window.getWindows()));

        assertEquals("one listener, though applying the theme asked to install again", 1, scheme.listeners);
        String theme = (String) scene.getProperties().get(NbfxTheme.THEME_URL_KEY);
        assertNotNull("the window there was is themed", theme);
        assertEquals("the theme is on the scene once", 1, scene.getStylesheets().stream().filter(theme::equals).count());
        for (String sheet : ThemeTokenRegistry.stylesheets()) {
            assertEquals(sheet + " is on the scene once", 1, scene.getStylesheets().stream().filter(sheet::equals).count());
        }

        JavaFxTestSupport.onFx(() -> NbfxTheme.install(scheme, Window.getWindows()));
        assertEquals("installed again adds nothing", 1, scheme.listeners);

        Scene later = JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(), 200, 100));
            stage.show();
            return stage.getScene();
        });
        assertEquals("a window shown later is themed", theme, later.getProperties().get(NbfxTheme.THEME_URL_KEY));
    }

    @Test
    public void aFailureHalfWayLeavesNothingBehindAndTheNextCallInstalls() throws Exception {
        CountedScheme scheme = new CountedScheme();
        // Windows that cannot be gone through: the failure comes after the scheme is listened to.
        ObservableList<Window> broken = FXCollections.observableList(new ArrayList<>() {
            @Override
            public int size() {
                throw new IllegalStateException("no windows today");
            }
        });

        IllegalStateException failure = JavaFxTestSupport.onFx(
                () -> assertThrows(IllegalStateException.class, () -> NbfxTheme.install(scheme, broken)));
        assertEquals("no windows today", failure.getMessage());
        assertEquals("the scheme listener is taken back", 0, scheme.listeners);

        List<Window> none = new ArrayList<>();
        JavaFxTestSupport.onFx(() -> NbfxTheme.install(scheme, FXCollections.observableList(none)));
        assertEquals("the next call installs", 1, scheme.listeners);

        NbfxTheme.dispose();
        assertEquals("disposed, the listener is gone", 0, scheme.listeners);
        assertTrue(none.isEmpty());
        assertFalse(scene().getProperties().containsKey(NbfxTheme.THEME_URL_KEY));
    }

    /** A scene shown after the theme was disposed: themed by nobody. */
    private static Scene scene() throws InterruptedException {
        return JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(), 200, 100));
            stage.show();
            return stage.getScene();
        });
    }
}
