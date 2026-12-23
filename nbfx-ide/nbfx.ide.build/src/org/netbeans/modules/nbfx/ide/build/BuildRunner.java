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

import org.netbeans.api.nbfx.progress.Progress;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;
import org.netbeans.api.nbfx.output.OutputConsole;
import org.netbeans.api.nbfx.output.ConsoleInput;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.modules.nbfx.project.ui.api.BuildActionProvider;
import org.netbeans.modules.nbfx.project.ui.api.BuildExecution;
import org.netbeans.modules.nbfx.project.ui.api.BuildInput;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;
import org.netbeans.modules.nbfx.project.ui.api.BuildProgress;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * Runs a build action for a project directory. It first asks the project-type
 * {@link BuildActionProvider} to run the command in-process (streaming to the Fx console); when the
 * provider does not support in-process execution, it falls back to the CLI runner. Shared by the
 * Build menu command and the navigator context menu.
 *
 * @since 1.0
 */
public final class BuildRunner {

    private static final Logger LOG = Logger.getLogger(BuildRunner.class.getName());

    private BuildRunner() {
    }

    /**
     * How an in-process build is started once its console and progress exist; see
     * {@link #run(Path, String, Starter)}.
     *
     * @since 1.0
     */
    @FunctionalInterface
    public interface Starter {

        /** Starts the build, streaming to {@code output} and reporting to {@code progress}; {@code null} when it cannot. */
        BuildExecution start(BuildOutput output, BuildProgress progress);
    }

    /**
     * Runs an in-process build that is not one of the {@code BuildCommands} - a Maven goal picked
     * in the Navigator - in the console {@code consoleName}, cleared and shown first, with
     * cancellable progress: what {@link #run(Path, String, String)} does for a command, without the
     * CLI fallback.
     * <p>
     * The console keeps {@code starter} for its <em>Re-run</em> action until the console or the
     * project of {@code dir} is closed, so the starter should hold what names the build - the
     * folder, the goals - and not the project's own objects.
     *
     * @since 1.0
     */
    public static void run(Path dir, String consoleName, Starter starter) {
        if (dir == null) {
            return;
        }
        OutputConsole output = Lookup.getDefault().lookup(OutputConsole.class);
        if (output == null) {
            LOG.warning("No OutputConsole service; build output cannot be shown");
            return;
        }
        ConsolePanel console = output.console(consoleId(dir, consoleName), consoleName);
        console.clear();
        console.show();
        Reruns.set(console, dir, () -> run(dir, consoleName, starter));
        Progress progress = Lookup.getDefault().lookup(Progress.class);
        try {
            if (starter.start(output(console, dir), progress(progress, consoleName, console)) == null) {
                console.append(NbBundle.getMessage(BuildRunner.class, "BuildCommand.noTool") + "\n");
            }
        } catch (RuntimeException | LinkageError t) {
            LOG.log(Level.WARNING, "In-process build failed", t);
            console.append("\n[in-process build failed: " + t + "]\n");
        }
    }

    public static void run(Path dir, String command, String consoleName) {
        if (dir == null) {
            return;
        }
        OutputConsole output = Lookup.getDefault().lookup(OutputConsole.class);
        if (output == null) {
            LOG.warning("No OutputConsole service; build output cannot be shown");
            return;
        }
        ConsolePanel console = output.console(consoleId(dir, consoleName), consoleName);
        console.clear();
        console.show();
        // Re-run asks for the project's build action again: it holds the folder and the command only.
        Reruns.set(console, dir, () -> run(dir, command, consoleName));

        Progress progress = Lookup.getDefault().lookup(Progress.class);
        BuildActionProvider provider = BuildActions.providerFor(dir);
        LOG.info(() -> "Build " + command + " in " + dir + " via "
                + (provider == null ? "CLI" : provider.getClass().getName()));
        if (provider != null) {
            try {
                BuildExecution execution = provider.start(dir, command,
                        output(console, dir), progress(progress, consoleName, console));
                if (execution != null) {
                    return;
                }
                LOG.info(() -> provider.getClass().getName() + " has no in-process executor; using CLI");
            } catch (Throwable t) {
                LOG.log(Level.WARNING, "In-process build failed; falling back to CLI", t);
                console.append("\n[in-process build failed: " + t + "]\n");
            }
        }
        runCli(dir, command, consoleName, console, progress);
    }

    /**
     * What identifies the console of a build: its folder with its name, so that the same command
     * on two projects called alike fills two consoles, and on one project the same console again.
     */
    static String consoleId(Path dir, String consoleName) {
        return dir.toAbsolutePath().normalize() + "\n" + consoleName;
    }

    /**
     * The console the builds named {@code consoleName} in {@code dir} write to, or {@code null}
     * without the output service: for whoever follows the output of a build it starts here.
     */
    public static ConsolePanel console(Path dir, String consoleName) {
        OutputConsole output = Lookup.getDefault().lookup(OutputConsole.class);
        return output == null ? null : output.console(consoleId(dir, consoleName), consoleName);
    }

    /**
     * The CLI fallback: run the command as the command line its project type gives for it, or
     * else as that of the tool the folder's marker files name. It is resolved on the thread that
     * runs it, not here on the user interface thread: a project type may read the project for it.
     */
    private static void runCli(Path dir, String command, String consoleName, ConsolePanel console, Progress progress) {
        BuildActionProvider provider = BuildActions.providerFor(dir);
        ProcessRunner.Control control = new ProcessRunner.Control();
        Progress.Handle handle = progress == null ? null : progress.start(consoleName, control::stop);
        ConsoleRun run = console.startRun(control::stop, input(control));
        // The project type knows how its tool names its steps and reports its result.
        Function<String, BuildOutput.Kind> kinds = provider == null ? text -> BuildOutput.Kind.NORMAL : provider::lineKind;
        ProcessRunner.run(() -> processes(dir, command, provider), output(console, dir), kinds, control, () -> {
            run.finish();
            if (handle != null) {
                handle.finish();
            }
        });
    }

    /**
     * The process that runs {@code command} in {@code dir}: the command line of {@code provider},
     * the project type, which knows the project's own settings for the command; without a
     * provider, or for a command it has no command line for, the plain command line of the tool
     * the folder's marker files name. {@code null} when neither has one.
     */
    static List<BuildProcess> processes(Path dir, String command, BuildActionProvider provider) {
        List<String> commandLine = provider == null ? null : provider.commandLine(dir, command);
        if (commandLine == null) {
            commandLine = BuildTool.detect(dir).commandLine(dir, command);
        }
        return commandLine == null ? null : List.of(new BuildProcess(commandLine, dir));
    }

    /** What the console of a build gives the user's input to: {@code input}, or {@code null} for a build that reads none. */
    private static ConsoleInput input(BuildInput input) {
        if (input == null) {
            return null;
        }
        return new ConsoleInput() {
            @Override
            public void write(String text) {
                input.write(text);
            }

            @Override
            public void end() {
                input.end();
            }
        };
    }

    private static OutputKind outputKind(BuildOutput.Kind kind) {
        return switch (kind) {
            case ERROR -> OutputKind.ERROR;
            case WARNING -> OutputKind.WARNING;
            case SUCCESS -> OutputKind.SUCCESS;
            case MUTED -> OutputKind.MUTED;
            case NORMAL -> OutputKind.NORMAL;
        };
    }

    /**
     * The output of a build in {@code dir}, into {@code console}: the places in source files it
     * names - a compiler error, the frame of a stack trace - are {@linkplain SourceLinks links}.
     */
    private static BuildOutput output(ConsolePanel console, Path dir) {
        return new BuildOutput() {
            @Override
            public void clear() {
                console.clear();
            }

            @Override
            public void show() {
                console.show();
            }

            @Override
            public void append(String text) {
                SourceLinks.append(console, dir, text, OutputKind.NORMAL);
            }

            @Override
            public void append(String text, Kind kind) {
                SourceLinks.append(console, dir, text, outputKind(kind));
            }
        };
    }

    /**
     * The progress of an in-process build, which is also the build's run in {@code console}: the
     * build can be stopped from the Output window with the cancel action it first reports, the one
     * its progress handle has, from that first report to its finish. A build reports its progress
     * more than once - a new message - without becoming another run, and finishing ends this
     * build's run only: the console may be running the next build by then.
     */
    static BuildProgress progress(Progress progress, String name, ConsolePanel console) {
        return new BuildProgress() {
            private ConsoleRun run;
            private Progress.Handle handle;

            @Override
            public void start(String displayName, Runnable cancel) {
                start(displayName, cancel, null);
            }

            @Override
            public synchronized void start(String displayName, Runnable cancel, BuildInput input) {
                if (run != null) {
                    if (handle != null) {
                        handle.setMessage(displayName);
                    }
                    return;
                }
                run = console.startRun(cancel, input(input));
                if (progress != null) {
                    handle = progress.start(displayName, cancel);
                }
            }

            @Override
            public synchronized void finish() {
                if (run != null) {
                    run.finish();
                    run = null;
                }
                if (handle != null) {
                    handle.finish();
                    handle = null;
                }
            }
        };
    }
}
