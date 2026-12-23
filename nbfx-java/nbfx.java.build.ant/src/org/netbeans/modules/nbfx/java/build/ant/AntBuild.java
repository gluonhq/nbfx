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
package org.netbeans.modules.nbfx.java.build.ant;

import org.netbeans.modules.nbfx.project.ui.api.BuildExecution;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput.Kind;
import org.netbeans.modules.nbfx.project.ui.api.BuildProgress;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.tools.ant.BuildEvent;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.BuildListener;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;

/**
 * One in-process Ant build: configures the {@code build.xml} project, streams Ant's messages into a
 * {@link BuildOutput} - target names muted, errors and warnings as errors, the result as a success
 * or an error - and runs the requested targets on a background thread. Cancellation sets a
 * flag that the {@link BuildListener} checks to abort.
 *
 * @since 1.0
 */
final class AntBuild implements BuildExecution {

    private final Path dir;
    private final String[] targets;
    private final BuildOutput output;
    private final BuildProgress progress;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    /** The options of the {@code ant} command that name the build file, in the argument after them. */
    private static final Set<String> BUILD_FILE_OPTIONS = Set.of("-f", "-file", "-buildfile");

    /**
     * The options of the {@code ant} command that say how much it logs, and nothing about what it
     * runs: a build here logs as it does, and goes on without them.
     */
    private static final Set<String> LOG_OPTIONS = Set.of(
            "-quiet", "-q", "-silent", "-S", "-verbose", "-v", "-debug", "-d", "-emacs", "-e");

    AntBuild(Path dir, String[] targets, BuildOutput output, BuildProgress progress) {
        this.dir = dir;
        this.targets = targets;
        this.output = output;
        this.progress = progress;
    }

    void start() {
        progress.start("ant", this::cancel);
        Thread thread = new Thread(this::run, "nbfx-ant-build");
        thread.setDaemon(true);
        thread.start();
    }

    private void run() {
        try {
            // What is not a target, when the user wrote the arguments: read before anything
            // runs, so that an option this build cannot honour stops it, and what follows an
            // option as its value is not taken for a target.
            Map<String, String> properties = new LinkedHashMap<>();
            List<String> names = new ArrayList<>();
            String file = "build.xml";
            for (int i = 0; i < targets.length; i++) {
                String argument = targets[i];
                if (!argument.startsWith("-")) {
                    names.add(argument);
                } else if (argument.startsWith("-D") && argument.length() > 2) {
                    // A property of the build: -Dname=value or, as ant has it, -Dname value.
                    int equals = argument.indexOf('=');
                    if (equals > 2) {
                        properties.put(argument.substring(2, equals), argument.substring(equals + 1));
                    } else if (equals < 0 && i + 1 < targets.length) {
                        properties.put(argument.substring(2), targets[++i]);
                    } else {
                        throw new BuildException("no value for the property of " + argument);
                    }
                } else if (BUILD_FILE_OPTIONS.contains(argument)) {
                    if (i + 1 == targets.length) {
                        throw new BuildException("no build file after " + argument);
                    }
                    file = targets[++i];
                } else if (LOG_OPTIONS.contains(argument)) {
                    output.append("Ignored: " + argument + " (the build runs inside the IDE, not as the ant command)\n",
                            Kind.WARNING);
                } else {
                    throw new BuildException("the option " + argument
                            + " is not supported: the build runs inside the IDE, not as the ant command."
                            + " Targets, -Dname=value and -f <file> are");
                }
            }
            File buildFile = dir.resolve(file).toFile();
            if (!buildFile.isFile()) {
                throw new BuildException("the build file " + buildFile + " does not exist");
            }
            Project project = new Project();
            project.setBaseDir(dir.toFile());
            project.init();
            // Ant's Main sets these before parsing; ProjectHelper.configureProject does not, and the
            // harness build files (projectized.xml) read ${ant.file} / ${ant.project.name} at load time.
            project.setUserProperty("ant.file", buildFile.getAbsolutePath());
            project.addBuildListener(new Listener(output, cancelled));
            ProjectHelper helper = ProjectHelper.getProjectHelper();
            project.addReference(ProjectHelper.PROJECTHELPER_REFERENCE, helper);
            // The properties are set before the build file is read, as ant does.
            properties.forEach(project::setUserProperty);
            helper.parse(project, buildFile);
            if (names.isEmpty() && project.getDefaultTarget() != null) {
                names.add(project.getDefaultTarget());
            }
            for (String target : names) {
                if (cancelled.get()) {
                    break;
                }
                project.executeTarget(target);
            }
            if (cancelled.get()) {
                output.append("\nBUILD CANCELLED\n", Kind.ERROR);
            } else {
                output.append("\nBUILD SUCCESSFUL\n", Kind.SUCCESS);
            }
        } catch (BuildException ex) {
            output.append("\nBUILD FAILED: " + ex.getMessage() + "\n", Kind.ERROR);
        } catch (RuntimeException ex) {
            output.append("\nBUILD ERROR: " + ex + "\n", Kind.ERROR);
        } finally {
            progress.finish();
        }
    }

    @Override
    public void cancel() {
        cancelled.set(true);
    }

    /** Forwards Ant's log messages to the output and aborts when cancelled. */
    private static final class Listener implements BuildListener {

        private final BuildOutput output;
        private final AtomicBoolean cancelled;

        Listener(BuildOutput output, AtomicBoolean cancelled) {
            this.output = output;
            this.cancelled = cancelled;
        }

        @Override
        public void buildStarted(BuildEvent event) {
        }

        @Override
        public void buildFinished(BuildEvent event) {
        }

        @Override
        public void targetStarted(BuildEvent event) {
            check();
            output.append("\n" + event.getTarget().getName() + ":\n", Kind.MUTED);
        }

        @Override
        public void targetFinished(BuildEvent event) {
            check();
        }

        @Override
        public void taskStarted(BuildEvent event) {
            check();
        }

        @Override
        public void taskFinished(BuildEvent event) {
            check();
        }

        @Override
        public void messageLogged(BuildEvent event) {
            check();
            if (event.getPriority() > Project.MSG_INFO) {
                return;
            }
            String message = event.getMessage();
            if (message != null && !message.isBlank()) {
                output.append(message + "\n", kindOf(event));
            }
        }

        /**
         * Errors and warnings in the error colour, as NetBeans, which sends both to the error
         * stream: Ant logs the error stream of what it runs (a {@code java} task) and the
         * compiler's messages as warnings. An {@code echo} is plain text whatever its level,
         * which is the warning level unless the build file says otherwise.
         */
        private static Kind kindOf(BuildEvent event) {
            if (event.getPriority() > Project.MSG_WARN) {
                return Kind.NORMAL;
            }
            boolean echo = event.getTask() != null && "echo".equals(event.getTask().getTaskName());
            return echo && event.getPriority() == Project.MSG_WARN ? Kind.NORMAL : Kind.ERROR;
        }

        private void check() {
            if (cancelled.get()) {
                throw new BuildException("Build cancelled");
            }
        }
    }
}
