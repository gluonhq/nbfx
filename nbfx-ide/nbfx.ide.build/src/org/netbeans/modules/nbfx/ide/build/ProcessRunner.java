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

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.netbeans.modules.nbfx.project.ui.api.BuildInput;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput.Kind;
import org.openide.util.NbBundle;

/**
 * Runs the processes of a build in the background, one after the other, and streams their output
 * into the build's output: the error stream as errors, each line of the output stream as the kind the
 * caller gives it. The two streams are read apart, so a line of one may come slightly before or
 * after its neighbour of the other.
 * <p>
 * A tool told to colour its output writes escape sequences in its lines. They go to the build's
 * output as they are, for the Output window to draw; the caller is asked for the kind of a line
 * {@linkplain #plain without them}, as it knows the line by what it says.
 * <p>
 * The output is shown a line at a time, and the start of a line that is not ended yet once
 * nothing more comes for a moment: a process asking its user something writes the question and
 * waits on the same line. What the user answers goes to the standard input of the process
 * running then, through the {@link Control} of the run.
 *
 * @since 1.0
 */
final class ProcessRunner {

    /**
     * An escape sequence, by the rules of the Output window, so that what is asked the kind of
     * is the line as shown: a control one, {@code ESC [ ... m} and the like; a string up to its
     * terminator, such as the title of a window or a hyperlink; any other, of two or more
     * characters. One that its line cuts short is dropped as far as it goes: a string with no
     * terminator to the end of the line, or to the escape sequence that interrupts it.
     */
    private static final Pattern ESCAPE_SEQUENCE = Pattern.compile(
            "\u001B(?:\\[[ -?]*[@-~]?|[\\]PX^_][^\u0007\u001B\n]*(?:\u0007|\u001B\\\\)?|[ -/]*[0-~]?)");

    /** {@code line} without its escape sequences: what it says, however its writer coloured it. */
    static String plain(String line) {
        return line.indexOf('\u001B') < 0 ? line : ESCAPE_SEQUENCE.matcher(line).replaceAll("");
    }

    /** How long a line that is not ended waits for its rest before what there is of it is shown, in milliseconds. */
    private static final int PARTIAL_LINE_WAIT = 60;

    /**
     * A run that can be stopped and written to: the process running now, whether to go on to
     * the next, and the standard input of that process.
     */
    static final class Control implements BuildInput {

        private final AtomicReference<Process> current = new AtomicReference<>();
        private volatile boolean stopped;
        /** Writes to the process, which may not be reading: not on the thread of the caller. Created with the first input. */
        private ExecutorService writer;
        private boolean over;

        /** The process running now is {@code process}; {@code null} between two processes and after the last. */
        void running(Process process) {
            current.set(process);
        }

        /**
         * Writes {@code text} to the standard input of the running process, in the encoding a
         * process of this system reads its input in. Between two processes, or with the process
         * not reading any more, the text is lost.
         * <p>
         * The process is the one running as this is called, and not the one running when the
         * text gets to be written: what was typed for a step of a build that ended before it
         * read it is lost, and is not what the next step reads.
         */
        @Override
        public void write(String text) {
            Process running = current.get();
            if (running == null) {
                return;
            }
            post(() -> {
                if (current.get() != running) {
                    return;
                }
                try {
                    OutputStream input = running.getOutputStream();
                    input.write(text.getBytes(INPUT_CHARSET));
                    input.flush();
                } catch (IOException ex) {
                    // The process ended, or closed its input.
                }
            });
        }

        /**
         * Closes the standard input of the running process: what reads it is at its end. As
         * {@link #write}, it is of the process running as this is called.
         */
        @Override
        public void end() {
            Process running = current.get();
            if (running == null) {
                return;
            }
            post(() -> {
                if (current.get() == running) {
                    try {
                        running.getOutputStream().close();
                    } catch (IOException ex) {
                        // Closed already.
                    }
                }
            });
        }

        private synchronized void post(Runnable task) {
            if (over) {
                return;
            }
            if (writer == null) {
                writer = Executors.newSingleThreadExecutor(task0 -> {
                    Thread thread = new Thread(task0, "nbfx-run-in");
                    thread.setDaemon(true);
                    return thread;
                });
            }
            writer.execute(task);
        }

        /** The run is over: nothing more is written, and a write that waits is given up. */
        private synchronized void over() {
            over = true;
            if (writer != null) {
                writer.shutdownNow();
            }
        }

        /**
         * Stops the run: the running process and the processes it started - a build tool starts
         * the compiler, the tests, the application - and no further step.
         */
        void stop() {
            stopped = true;
            Process running = current.get();
            if (running != null) {
                running.descendants().forEach(ProcessHandle::destroy);
                running.destroy();
            }
        }

        boolean isStopped() {
            return stopped;
        }
    }

    /** The encoding a process of this system reads its standard input in. */
    private static final Charset INPUT_CHARSET = inputCharset();

    private static Charset inputCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding", "UTF-8"));
        } catch (IllegalArgumentException ex) {
            return StandardCharsets.UTF_8;
        }
    }

    private ProcessRunner() {
    }

    /**
     * Resolves the processes of a build and runs them, in order, on a daemon thread, streaming
     * into {@code console}, the output of the build. A step that fails ends the run, and so does {@link Control#stop()}.
     *
     * @param steps    gives the processes; called on the daemon thread, as resolving them may read
     *                 the project. {@code null} from it is "no build tool", an empty list "the
     *                 project has this command disabled": either is said in the console
     * @param kinds    the kind of a line of the output stream
     * @param control  stops the run
     * @param onFinish invoked once the run is over; may be {@code null}
     */
    static void run(Supplier<List<BuildProcess>> steps, BuildOutput console, Function<String, Kind> kinds,
            Control control, Runnable onFinish) {
        Thread thread = new Thread(() -> {
            try {
                execute(steps.get(), console, kinds, control);
            } catch (RuntimeException ex) {
                console.append("\n[failed: " + ex + "]\n", Kind.ERROR);
            } finally {
                control.over();
                if (onFinish != null) {
                    onFinish.run();
                }
            }
        }, "nbfx-run");
        thread.setDaemon(true);
        thread.start();
    }

    private static void execute(List<BuildProcess> steps, BuildOutput console,
            Function<String, Kind> kinds, Control control) {
        if (steps == null) {
            console.append(NbBundle.getMessage(ProcessRunner.class, "BuildCommand.noTool") + "\n");
            return;
        }
        if (steps.isEmpty()) {
            console.append(NbBundle.getMessage(ProcessRunner.class, "BuildCommand.disabled") + "\n");
            return;
        }
        for (BuildProcess step : steps) {
            if (control.isStopped() || execute(step, console, kinds, control) != 0) {
                return;
            }
        }
    }

    /** Runs {@code step} to its end; the exit value, or -1 when it did not start or was interrupted. */
    private static int execute(BuildProcess step, BuildOutput console, Function<String, Kind> kinds,
            Control control) {
        console.append("$ " + String.join(" ", step.commandLine()) + "\n", Kind.MUTED);
        Process process = null;
        try {
            // Shown as it was asked for; started by the file a command prompt would find for it.
            ProcessBuilder builder = new ProcessBuilder(Programs.startable(step)).directory(step.directory().toFile());
            builder.environment().putAll(step.environment());
            process = builder.start();
            control.running(process);
            if (control.isStopped()) {
                // Stopped while starting: the stop found no process to end.
                control.stop();
            }
            InputStream errors = process.getErrorStream();
            Thread errorPump = new Thread(() -> pump(errors, console, line -> Kind.ERROR), "nbfx-run-err");
            errorPump.setDaemon(true);
            errorPump.start();
            pump(process.getInputStream(), console, kinds);
            errorPump.join();
            int exit = process.waitFor();
            console.append("\n[exit " + exit + "]\n", exit == 0 ? Kind.MUTED : Kind.ERROR);
            return exit;
        } catch (IOException ex) {
            console.append("\n[failed to start: " + ex.getMessage() + "]\n", Kind.ERROR);
            return -1;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroy();
            }
            console.append("\n[interrupted]\n", Kind.ERROR);
            return -1;
        } finally {
            control.running(null);
        }
    }

    /**
     * Appends the lines of {@code stream} to {@code console} until it ends; a read error ends it
     * too. A line ends at {@code \n}, {@code \r} or {@code \r\n}. The start of a line whose
     * rest does not come within {@link #PARTIAL_LINE_WAIT} is appended as it is, with no line
     * break: the kind of each part is then that of its own text.
     */
    private static void pump(InputStream stream, BuildOutput console, Function<String, Kind> kinds) {
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            StringBuilder line = new StringBuilder();
            char[] buffer = new char[8192];
            boolean afterReturn = false;
            // Whether the start of the line being read was appended already.
            boolean started = false;
            while (true) {
                if (line.length() > 0 && !moreComes(reader)) {
                    console.append(line.toString(), kinds.apply(plain(line.toString())));
                    line.setLength(0);
                    started = true;
                }
                int read = reader.read(buffer);
                if (read < 0) {
                    break;
                }
                for (int i = 0; i < read; i++) {
                    char c = buffer[i];
                    if (c == '\n' && afterReturn) {
                        afterReturn = false;
                        continue;
                    }
                    afterReturn = c == '\r';
                    if (c == '\n' || c == '\r') {
                        console.append(line + "\n", kinds.apply(plain(line.toString())));
                        line.setLength(0);
                        started = false;
                    } else {
                        line.append(c);
                    }
                }
            }
            if (line.length() > 0 || started) {
                // The last line, which its writer did not end.
                console.append(line + "\n", kinds.apply(plain(line.toString())));
            }
        } catch (IOException ex) {
            // The process went away: what was read is shown.
        }
    }

    /** Whether {@code reader} has more to read now or within {@link #PARTIAL_LINE_WAIT}. */
    private static boolean moreComes(Reader reader) throws IOException {
        for (int waited = 0; waited < PARTIAL_LINE_WAIT; waited += 10) {
            if (reader.ready()) {
                return true;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return true;
            }
        }
        return reader.ready();
    }
}
