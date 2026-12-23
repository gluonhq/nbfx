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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javafx.collections.ListChangeListener;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.project.OpenProject;
import org.netbeans.api.nbfx.project.ProjectRegistry;
import org.openide.util.Lookup;

/**
 * The actions the build runner gives the consoles - <em>Re-run</em>, <em>Re-run with Different
 * Parameters</em>, the settings of the build tool -, and their end: a console outlives
 * the build that filled it, and its re-run action whatever started the build, so closing a project
 * takes the re-run actions of the builds under its folder away, and with them what they hold.
 */
final class Reruns {

    /** The folder each console's actions build in, and the build they are of; the consoles are not kept alive by it. */
    private static final Map<ConsolePanel, Build> FOLDERS = new WeakHashMap<>();

    /** A build that filled a console: the folder, and what tells it from the next build of the console. */
    private record Build(Path folder, Object id) {
    }
    private static boolean listening;

    private Reruns() {
    }

    /**
     * Gives {@code console} the actions of a build in {@code dir} that starts: {@code rerun}
     * runs it again, {@code settings} shows the settings of its tool, and it has none to run it
     * with other parameters until {@link #setRerunWith} gives one.
     *
     * @return what names this build of the console, for {@link #setRerunWith}
     */
    static Object set(ConsolePanel console, Path dir, Runnable rerun, Runnable settings) {
        Object id = new Object();
        synchronized (FOLDERS) {
            FOLDERS.put(console, new Build(dir.toAbsolutePath().normalize(), id));
            listen();
        }
        console.setRerun(rerun);
        console.setRerunWith(null);
        console.setToolSettings(settings);
        return id;
    }

    /**
     * Gives {@code console} the action running the build {@code id} with other parameters, unless
     * the console has started another build or lost its actions since: the arguments of a build
     * are found while it runs, and may come late.
     */
    static void setRerunWith(ConsolePanel console, Object id, Runnable rerunWith) {
        synchronized (FOLDERS) {
            Build build = FOLDERS.get(console);
            if (build == null || build.id() != id) {
                return;
            }
            console.setRerunWith(rerunWith);
        }
    }

    /** Takes the actions away from every console whose build is in or under {@code root}. */
    static void forget(Path root) {
        Path folder = root.toAbsolutePath().normalize();
        List<ConsolePanel> consoles = new ArrayList<>();
        synchronized (FOLDERS) {
            FOLDERS.entrySet().removeIf(entry -> {
                if (entry.getValue().folder().startsWith(folder)) {
                    consoles.add(entry.getKey());
                    return true;
                }
                return false;
            });
        }
        consoles.forEach(console -> {
            console.setRerun(null);
            console.setRerunWith(null);
            console.setToolSettings(null);
        });
    }

    /** Follows the open projects, once there is a registry of them. */
    private static void listen() {
        if (listening) {
            return;
        }
        ProjectRegistry registry = Lookup.getDefault().lookup(ProjectRegistry.class);
        if (registry == null) {
            return;
        }
        listening = true;
        registry.getOpenProjects().addListener((ListChangeListener<OpenProject>) change -> {
            while (change.next()) {
                for (OpenProject closed : change.getRemoved()) {
                    forget(Path.of(closed.getPath()));
                }
            }
        });
    }
}
