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
package org.netbeans.modules.nbfx.java.gradle.api;

import org.netbeans.modules.nbfx.project.ui.api.BuildExecution;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput.Kind;
import org.netbeans.modules.nbfx.project.ui.api.BuildProgress;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.gradle.tooling.BuildLauncher;
import org.gradle.tooling.CancellationTokenSource;
import org.gradle.tooling.GradleConnector;
import org.gradle.tooling.ProjectConnection;

/**
 * One in-process Gradle build driven by the Gradle Tooling API: connects to the project (using the
 * wrapper distribution when present, else a default Gradle version), runs the requested tasks on a
 * background thread, and streams their output into a {@link BuildOutput} - the standard output as
 * the kinds {@link GradleOutput} gives its lines, the standard error as errors. Cancellation uses the
 * Tooling API's {@link CancellationTokenSource}.
 *
 * @since 1.0
 */
final class GradleBuild implements BuildExecution {

    private static final String DEFAULT_GRADLE_VERSION = "9.8.0";

    private final Path dir;
    private final String[] tasks;
    private final BuildOutput output;
    private final BuildProgress progress;
    private final AtomicReference<CancellationTokenSource> token = new AtomicReference<>();

    GradleBuild(Path dir, String[] tasks, BuildOutput output, BuildProgress progress) {
        this.dir = dir;
        this.tasks = tasks;
        this.output = output;
        this.progress = progress;
    }

    void start() {
        progress.start("gradle", this::cancel);
        Thread thread = new Thread(this::run, "nbfx-gradle-build");
        thread.setDaemon(true);
        thread.start();
    }

    private void run() {
        try {
            output.append("Connecting to Gradle...\n", Kind.MUTED);
            GradleConnector connector = GradleConnector.newConnector().forProjectDirectory(dir.toFile());
            configureDistribution(connector);
            CancellationTokenSource source = GradleConnector.newCancellationTokenSource();
            token.set(source);
            try (ProjectConnection connection = connector.connect()) {
                output.append("Connected. Running: " + String.join(" ", tasks) + "\n", Kind.MUTED);
                BuildLauncher launcher = connection.newBuild();
                if (java.util.Arrays.stream(tasks).anyMatch(argument -> argument.startsWith("-"))) {
                    // A command line with options: Gradle reads the tasks among them.
                    launcher.withArguments(tasks);
                } else {
                    launcher.forTasks(tasks);
                }
                launcher.setStandardOutput(outputStream(GradleOutput::lineKind));
                launcher.setStandardError(outputStream(line -> Kind.ERROR));
                // Not coloured: through the Tooling API, colours come with Gradle's rich console, which
                // draws its progress over itself by moving the cursor - for a terminal, not for a
                // console that only appends. The lines are coloured by their kind instead.
                launcher.setColorOutput(false);
                launcher.withCancellationToken(source.token());
                launcher.run();
            }
            output.append("\nBUILD SUCCESSFUL\n", Kind.SUCCESS);
        } catch (Throwable ex) {
            output.append("\nBUILD FAILED: " + ex + "\n", Kind.ERROR);
            java.util.logging.Logger.getLogger(GradleBuild.class.getName())
                    .log(java.util.logging.Level.WARNING, "Gradle build failed", ex);
        } finally {
            token.set(null);
            progress.finish();
        }
    }

    @Override
    public void cancel() {
        CancellationTokenSource source = token.get();
        if (source != null) {
            source.cancel();
        }
    }

    private void configureDistribution(GradleConnector connector) {
        URI distribution = wrapperDistribution();
        if (distribution != null) {
            connector.useDistribution(distribution);
        } else {
            connector.useGradleVersion(DEFAULT_GRADLE_VERSION);
        }
    }

    /** The distribution URL declared by the project's Gradle wrapper, or {@code null}. */
    private URI wrapperDistribution() {
        Path properties = dir.resolve("gradle/wrapper/gradle-wrapper.properties");
        if (!Files.isRegularFile(properties)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(properties)) {
            Properties props = new Properties();
            props.load(in);
            String url = props.getProperty("distributionUrl");
            return url == null || url.isBlank() ? null : URI.create(url.replace("\\", ""));
        } catch (IOException | IllegalArgumentException ex) {
            return null;
        }
    }

    /** An output stream that reassembles lines and forwards them to the {@link BuildOutput}, each as the kind {@code kinds} gives it. */
    private OutputStream outputStream(Function<String, Kind> kinds) {
        return new OutputStream() {
            private final StringBuilder line = new StringBuilder();

            @Override
            public synchronized void write(int b) {
                if (b == '\n') {
                    flushLine();
                } else if (b != '\r') {
                    line.append((char) b);
                }
            }

            @Override
            public synchronized void flush() {
                flushLine();
            }

            @Override
            public synchronized void close() {
                flushLine();
            }

            private void flushLine() {
                if (line.length() > 0) {
                    output.append(line + "\n", kinds.apply(line.toString()));
                    line.setLength(0);
                }
            }
        };
    }
}
