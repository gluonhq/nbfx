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
package org.netbeans.modules.nbfx.test.fx;

import java.util.List;
import java.util.Objects;
import java.util.ServiceConfigurationError;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.stage.Window;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

/**
 * Starts the headless JavaFX toolkit once per test JVM and runs tasks on the JavaFX thread.
 * <p>
 * Test-only support for the nbfx-qa cluster. The module is not in the product cluster config and is
 * not shipped.
 */
public final class JavaFxTestSupport {

    private static final AtomicBoolean FX_STARTED = new AtomicBoolean();
    private static final AtomicBoolean THEME_FAILED = new AtomicBoolean();
    /** How many tests have asked for windows without the theme and not ended yet: themed at 0. */
    private static final AtomicInteger UNTHEMED = new AtomicInteger();

    private JavaFxTestSupport() {
    }

    /**
     * Runs {@code task} on the JavaFX thread and returns its result.
     *
     * @param <T>  the result type
     * @param task the task
     * @return the task's result
     * @throws InterruptedException when the test thread is interrupted
     */
    public static <T> T onFx(Supplier<T> task) throws InterruptedException {
        ensureFxStarted();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                result.set(task.get());
            } catch (Throwable t) {
                error.set(t);
            } finally {
                done.countDown();
            }
        });
        if (!done.await(30, TimeUnit.SECONDS)) {
            throw new AssertionError("timed out waiting for the JavaFX thread");
        }
        Throwable failure = error.get();
        if (failure instanceof AssertionError assertion) {
            throw assertion;
        }
        if (failure != null) {
            throw new AssertionError(failure);
        }
        return result.get();
    }

    /**
     * Runs {@code task} on the JavaFX thread.
     *
     * @param task the task
     * @throws InterruptedException when the test thread is interrupted
     */
    public static void onFx(Runnable task) throws InterruptedException {
        onFx(() -> {
            task.run();
            return null;
        });
    }

    /**
     * Waits until every task already queued on the JavaFX thread has finished. Call it from an
     * {@link org.junit.After} method or before changing process-wide test state such as the default
     * lookup, so deferred tasks from one test cannot run concurrently with the next. Does nothing
     * when no test has started the toolkit yet.
     *
     * @throws InterruptedException when the test thread is interrupted
     */
    public static void flush() throws InterruptedException {
        if (!FX_STARTED.get()) {
            return;
        }
        onFx(() -> { });
    }

    /**
     * Hides every window that is still showing. Call it after a test that leaves a stage open: a
     * window that is showing when the test JVM exits may still be repainted while the toolkit
     * shuts down, and the renderer then rejects the job with a logged exception. Does nothing when
     * no test has started the toolkit yet.
     *
     * @throws InterruptedException when the test thread is interrupted
     */
    public static void hideWindows() throws InterruptedException {
        if (!FX_STARTED.get()) {
            return;
        }
        onFx(() -> List.copyOf(Window.getWindows()).forEach(Window::hide));
    }

    /**
     * Gives {@code scene} the theme, for a scene that a test lays out without showing it in a
     * window: one shown in a window has it without asking. Called on the JavaFX thread. Does
     * nothing where the test has no theme on its class path.
     *
     * @param <S>   the type of the scene
     * @param scene the scene
     * @return {@code scene}
     */
    public static <S extends Scene> S themed(S scene) {
        try {
            Themed.attach(scene);
        } catch (LinkageError noThemeApi) {
            // As for a window: nothing to give it.
        }
        return scene;
    }

    /** Says once that the theme could not be given: every window after it would say the same. */
    private static void themeFailed(Throwable failure) {
        if (THEME_FAILED.compareAndSet(false, true)) {
            Logger.getLogger(JavaFxTestSupport.class.getName())
                    .log(Level.WARNING, "The windows of tests are shown without the theme", failure);
        }
    }

    /**
     * Leaves the windows shown from now on without the theme, until what is returned is closed:
     * for a test of what gives a window its theme, or of a window that is to have none. It is
     * for the whole test JVM - every window shown meanwhile, by whatever test - so it is closed
     * by the test that asked, however that ends: in a {@code try} with it as its resource, or
     * taken in a {@code @Before} method and closed in the {@code @After} one.
     *
     * @return what gives windows the theme again when closed; closing it again does nothing
     */
    public static Unthemed windowsUnthemed() {
        UNTHEMED.incrementAndGet();
        AtomicBoolean open = new AtomicBoolean(true);
        return () -> {
            if (open.compareAndSet(true, false)) {
                UNTHEMED.decrementAndGet();
            }
        };
    }

    /** The time in which the windows of tests are shown without the theme; see {@link #windowsUnthemed()}. */
    @FunctionalInterface
    public interface Unthemed extends AutoCloseable {

        /** Ends it: windows shown from now on have the theme, unless another test asked too. */
        @Override
        void close();
    }

    private static void ensureFxStarted() throws InterruptedException {
        if (FX_STARTED.compareAndSet(false, true)) {
            CountDownLatch latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new AssertionError("timed out starting the JavaFX toolkit");
            }
            // Tests show and hide stages: hiding the last one must not shut the toolkit down, or
            // whatever a later test posts to the FX thread is dropped and the test times out.
            Platform.setImplicitExit(false);
            onFx(JavaFxTestSupport::themeWindows);
        }
    }

    /**
     * Gives every window a test shows the theme, as the application gives it to its windows: the
     * stylesheets of the modules only name the colours of the theme, and a scene without it logs
     * a warning for each colour of each node it cannot resolve - thousands for one editor. A
     * test that wants a theme of its own attaches it as before, over this one.
     * <p>
     * Where the test has no theme on its class path - the test of a module that has no use for
     * one - windows are left as they are.
     */
    private static void themeWindows() {
        try {
            Themed.follow(Window.getWindows());
        } catch (LinkageError noThemeApi) {
            // Neither the theme API nor a lookup here: nothing to give the windows.
        }
    }

    /** Apart, so that a test without the theme API on its class path never loads it. */
    private static final class Themed {

        /** The services registered on the class path, once they were needed; used on the JavaFX thread. */
        private static Lookup registered;

        private static void follow(ObservableList<Window> windows) {
            // Asked for here, where their absence is expected, and not when a window is shown.
            Objects.requireNonNull(ThemeManager.class.getName());
            Objects.requireNonNull(Lookups.class.getName());
            windows.forEach(Themed::theme);
            windows.addListener((ListChangeListener<Window>) change -> {
                while (change.next()) {
                    change.getAddedSubList().forEach(Themed::theme);
                }
            });
        }

        /** Themes the scene of {@code window}, the one it has and the ones it is given. */
        private static void theme(Window window) {
            if (window.getProperties().putIfAbsent(Themed.class, Boolean.TRUE) != null) {
                return;
            }
            window.sceneProperty().subscribe(scene -> {
                if (scene != null && UNTHEMED.get() == 0) {
                    attach(scene);
                }
            });
        }

        /** A theme service that cannot be made or fails is said, and the test goes on without it. */
        private static void attach(Scene scene) {
            try {
                ThemeManager manager = manager();
                if (manager != null) {
                    manager.attach(scene);
                }
            } catch (RuntimeException | ServiceConfigurationError failure) {
                themeFailed(failure);
            }
        }

        /**
         * The theme manager: the one of the default lookup, or - a test may have put services of
         * its own in the place of that - the one registered on the class path.
         */
        private static ThemeManager manager() {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            if (manager == null) {
                if (registered == null) {
                    // Looked for once: it is asked for at each scene of such a test.
                    registered = Lookups.metaInfServices(JavaFxTestSupport.class.getClassLoader());
                }
                manager = registered.lookup(ThemeManager.class);
            }
            return manager;
        }
    }
}
