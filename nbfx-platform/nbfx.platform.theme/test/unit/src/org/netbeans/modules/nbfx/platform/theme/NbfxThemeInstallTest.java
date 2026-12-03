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

import java.util.AbstractList;
import java.util.Collection;
import java.util.concurrent.CountDownLatch;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.InvalidationListener;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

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

    /** Windows that count the listeners on them, and that cannot be gone through once broken. */
    private static final class CountedWindows extends AbstractList<Window> implements ObservableList<Window> {
        private final ObservableList<Window> delegate = FXCollections.observableArrayList();
        int listeners;
        boolean broken;

        @Override
        public Window get(int index) {
            return delegate.get(index);
        }

        @Override
        public int size() {
            if (broken) {
                throw new IllegalStateException("no windows today");
            }
            return delegate.size();
        }

        @Override
        public void addListener(ListChangeListener<? super Window> listener) {
            listeners++;
            delegate.addListener(listener);
        }

        @Override
        public void removeListener(ListChangeListener<? super Window> listener) {
            listeners--;
            delegate.removeListener(listener);
        }

        @Override
        public void addListener(InvalidationListener listener) {
            delegate.addListener(listener);
        }

        @Override
        public void removeListener(InvalidationListener listener) {
            delegate.removeListener(listener);
        }

        @Override
        public boolean addAll(Window... elements) {
            return delegate.addAll(elements);
        }

        @Override
        public boolean setAll(Window... elements) {
            return delegate.setAll(elements);
        }

        @Override
        public boolean setAll(Collection<? extends Window> col) {
            return delegate.setAll(col);
        }

        @Override
        public boolean removeAll(Window... elements) {
            return delegate.removeAll(elements);
        }

        @Override
        public boolean retainAll(Window... elements) {
            return delegate.retainAll(elements);
        }

        @Override
        public void remove(int from, int to) {
            delegate.remove(from, to);
        }
    }

    @After
    public void tearDown() throws InterruptedException {
        NbfxTheme.dispose();
        JavaFxTestSupport.hideWindows();
        NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
    }

    /** The mode under which the first notification applies the theme to the windows there are. */
    private static void followTheSystem() {
        NbPreferences.forModule(NbfxTheme.class).put("themeMode", ThemeMode.SYSTEM.name());
    }

    /** The mode under which the first notification does nothing. */
    private static void stayLight() {
        NbPreferences.forModule(NbfxTheme.class).put("themeMode", ThemeMode.LIGHT.name());
    }

    @Test
    public void installsOnceThoughTheFirstNotificationAppliesTheThemeAndAsksAgain() throws Exception {
        followTheSystem();
        CountedScheme scheme = new CountedScheme();
        Scene scene = shown();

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

        assertEquals("a window shown later is themed", theme, shown().getProperties().get(NbfxTheme.THEME_URL_KEY));
    }

    @Test
    public void aFirstNotificationThatThrowsLeavesNoListenerBehind() throws Exception {
        // The theme follows the system, so the first notification applies it to the windows: which fail.
        followTheSystem();
        CountedScheme scheme = new CountedScheme();
        CountedWindows windows = new CountedWindows();
        windows.broken = true;

        IllegalStateException failure = JavaFxTestSupport.onFx(
                () -> assertThrows(IllegalStateException.class, () -> NbfxTheme.install(scheme, windows)));

        assertEquals("no windows today", failure.getMessage());
        assertEquals("the scheme listener is taken back", 0, scheme.listeners);
        assertEquals("the windows were not reached", 0, windows.listeners);

        windows.broken = false;
        JavaFxTestSupport.onFx(() -> NbfxTheme.install(scheme, windows));
        assertEquals("the next call installs", 1, scheme.listeners);
        assertEquals(1, windows.listeners);
    }

    @Test
    public void aFailureHalfWayLeavesNothingBehindAndTheNextCallInstalls() throws Exception {
        // Past the first notification, the windows are listened to, and then cannot be gone through.
        stayLight();
        CountedScheme scheme = new CountedScheme();
        CountedWindows windows = new CountedWindows();
        windows.broken = true;

        IllegalStateException failure = JavaFxTestSupport.onFx(
                () -> assertThrows(IllegalStateException.class, () -> NbfxTheme.install(scheme, windows)));

        assertEquals("no windows today", failure.getMessage());
        assertEquals("the scheme listener is taken back", 0, scheme.listeners);
        assertEquals("the window listener is taken back", 0, windows.listeners);

        windows.broken = false;
        JavaFxTestSupport.onFx(() -> NbfxTheme.install(scheme, windows));
        assertEquals("the next call installs", 1, scheme.listeners);
        assertEquals(1, windows.listeners);

        NbfxTheme.dispose();
        assertEquals("disposed, the listeners are gone", 0, scheme.listeners);
        assertEquals(0, windows.listeners);
    }

    @Test
    public void installedOffTheFxThreadTheWindowsAreThemedLaterAndNotForAnInstallationSinceDisposed() throws Exception {
        stayLight();
        assertFalse(Platform.isFxApplicationThread());
        CountedScheme first = new CountedScheme();
        CountedWindows firstWindows = new CountedWindows();
        CountedScheme second = new CountedScheme();
        CountedWindows secondWindows = new CountedWindows();

        // The FX thread is held, so that what an installation defers to it waits.
        CountDownLatch held = new CountDownLatch(1);
        JavaFxTestSupport.onFx(() -> Platform.runLater(() -> {
            try {
                held.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }));
        NbfxTheme.install(first, firstWindows);
        assertEquals("the scheme is listened to at once", 1, first.listeners);
        assertEquals("the windows wait for the FX thread", 0, firstWindows.listeners);
        NbfxTheme.dispose();
        NbfxTheme.install(second, secondWindows);
        held.countDown();
        JavaFxTestSupport.onFx(() -> { });

        assertEquals("the first installation's deferred step did nothing, it was disposed", 0, firstWindows.listeners);
        assertEquals("the second installation themes its windows", 1, secondWindows.listeners);
        assertEquals(0, first.listeners);
        assertEquals(1, second.listeners);

        NbfxTheme.dispose();
        assertEquals(0, secondWindows.listeners);
        assertEquals(0, second.listeners);
    }

    /** A stage shown, with a scene of its own. */
    private static Scene shown() throws InterruptedException {
        return JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new StackPane(), 200, 100));
            stage.show();
            return stage.getScene();
        });
    }
}
