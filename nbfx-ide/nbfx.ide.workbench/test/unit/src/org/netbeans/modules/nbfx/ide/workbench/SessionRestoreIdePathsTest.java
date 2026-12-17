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
package org.netbeans.modules.nbfx.ide.workbench;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import junit.framework.Test;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.junit.NbModuleSuite;
import org.netbeans.junit.NbTestCase;
import org.openide.util.NbPreferences;

/**
 * The IDE restores its versioned window session even when the last session had no projects, its
 * project folders are gone, or the project restore is aborted.
 */
public class SessionRestoreIdePathsTest extends NbTestCase {

    private Preferences sessionPrefs;

    public SessionRestoreIdePathsTest(String name) {
        super(name);
    }

    public static Test suite() {
        return NbModuleSuite.createConfiguration(SessionRestoreIdePathsTest.class)
                .clusters(".*")
                // every module but the GraalVM-only autoload, which cannot be enabled on a plain JDK
                .enableModules("(?!org\\.netbeans\\.libs\\.graalsdk\\.system).*")
                .gui(false)
                .suite();
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        sessionPrefs = NbPreferences.root().node("org/netbeans/modules/nbfx/session");
        clearProjectState();
    }

    @Override
    protected void tearDown() throws Exception {
        clearProjectState();
        super.tearDown();
    }

    public void testStockSessionWithoutProjectsRestoresWindowSession() throws Exception {
        sessionPrefs.remove("project.open");
        sessionPrefs.remove("project.selected");
        RecordingApp app = new RecordingApp();

        call(app, "restoreSessionProjects");

        assertEquals("window session restore was not called", 1, app.restores.size());
        assertNotNull(app.restores.getFirst());
    }

    public void testMissingProjectFoldersStillRestoreWindowSession() throws Exception {
        File missing = new File(getWorkDir(), "gone-" + System.nanoTime());
        sessionPrefs.put("project.open", missing.getPath());
        sessionPrefs.put("project.selected", missing.getPath());
        sessionPrefs.put("project.recent", missing.getPath());
        RecordingApp app = new RecordingApp();

        call(app, "restoreSessionProjects");

        assertEquals("window session restore was not called", 1, app.restores.size());
        assertFalse("a missing project must be pruned from recents",
                sessionPrefs.get("project.recent", "").contains(missing.getPath()));
    }

    public void testAbortedProjectRestoreStillRestoresWindowSession() throws Exception {
        RecordingApp app = new RecordingApp();
        setField(app, "restoringSession", true);
        pendingProjects(app).add("/pending/project");
        setField(app, "sessionSelected", "/pending/project");

        call(app, "abortSessionRestore");

        assertEquals("window session restore was not called", 1, app.restores.size());
        assertEquals(false, getField(app, "restoringSession"));
        assertTrue(pendingProjects(app).isEmpty());
        assertNull(getField(app, "sessionSelected"));

        call(app, "abortSessionRestore");
        assertEquals("aborting without an active restore must not restore again",
                1, app.restores.size());
    }

    private void clearProjectState() {
        sessionPrefs.remove("project.open");
        sessionPrefs.remove("project.selected");
        sessionPrefs.remove("project.recent");
    }

    private static Object call(JavaFXLaunchApp app, String name) throws Exception {
        java.lang.reflect.Method method = JavaFXLaunchApp.class.getDeclaredMethod(name);
        method.setAccessible(true);
        try {
            return method.invoke(app);
        } catch (java.lang.reflect.InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw ex;
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<String> pendingProjects(JavaFXLaunchApp app) throws Exception {
        return (Set<String>) getField(app, "pendingSessionProjects");
    }

    private static Object getField(JavaFXLaunchApp app, String name) throws Exception {
        Field field = JavaFXLaunchApp.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(app);
    }

    private static void setField(JavaFXLaunchApp app, String name, Object value) throws Exception {
        Field field = JavaFXLaunchApp.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(app, value);
    }

    /** Records the product window-session restore instead of touching the JavaFX shell. */
    private static final class RecordingApp extends JavaFXLaunchApp {

        final List<Consumer<EditorDocument>> restores = new ArrayList<>();

        @Override
        protected void restoreProductWindowSession(Consumer<EditorDocument> done) {
            restores.add(done);
        }
    }
}
