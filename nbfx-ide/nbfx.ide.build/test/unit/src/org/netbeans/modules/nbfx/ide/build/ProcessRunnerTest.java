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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;

/**
 * Verifies what the process runner does for a process that talks to its user: the question it
 * writes without ending the line is shown while it waits, and what is written to the run is what
 * it reads.
 */
public class ProcessRunnerTest {

    /** A build output that keeps what is appended, and can be waited on for a text. */
    private static final class Output implements BuildOutput {

        private final StringBuilder text = new StringBuilder();

        @Override
        public void clear() {
        }

        @Override
        public void show() {
        }

        @Override
        public synchronized void append(String delta) {
            text.append(delta);
            notifyAll();
        }

        synchronized String text() {
            return text.toString();
        }

        /** Waits until the output has {@code expected}; whether it does. */
        synchronized boolean awaitText(String expected) throws InterruptedException {
            long end = System.currentTimeMillis() + 20_000;
            while (text.indexOf(expected) < 0) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) {
                    return false;
                }
                wait(left);
            }
            return true;
        }
    }

    private static void assumeShell() {
        assumeTrue("needs sh", new File("/bin/sh").canExecute());
    }

    private static CountDownLatch run(String script, Output output, ProcessRunner.Control control) {
        CountDownLatch finished = new CountDownLatch(1);
        Path dir = Path.of(System.getProperty("java.io.tmpdir"));
        ProcessRunner.run(() -> List.of(new BuildProcess(List.of("/bin/sh", "-c", script), dir)), output,
                line -> BuildOutput.Kind.NORMAL, control, finished::countDown);
        return finished;
    }

    @Test
    public void aProcessReadsWhatIsWrittenToItsRun() throws Exception {
        assumeShell();
        Output output = new Output();
        ProcessRunner.Control control = new ProcessRunner.Control();
        CountDownLatch finished = run("printf '%s: ' Name; read name; echo \"Hello $name\"; printf '%s: ' Again; read again; echo \"Bye $again\"",
                output, control);

        // The question is there while the process waits for its answer: its line is not ended.
        // Its command line, which the output starts with, does not have the question as it is asked.
        assertTrue(output.awaitText("Name: "));
        assertTrue(output.text(), output.text().endsWith("\nName: "));
        control.write("Duke\n");
        assertTrue(output.awaitText("Name: Hello Duke\nAgain: "));
        assertTrue(output.text(), output.text().endsWith("Again: "));
        control.write("Du");
        control.write("chess\n");
        assertTrue(output.awaitText("Again: Bye Duchess\n"));
        assertTrue(finished.await(20, TimeUnit.SECONDS));
        assertTrue(output.text(), output.text().endsWith("Bye Duchess\n\n[exit 0]\n"));

        // The run is over: what is written now goes nowhere, and nothing fails.
        control.write("late\n");
        control.end();
    }

    /** A process that takes what is written to it, when it is let to. */
    private static final class Reader extends Process {

        final ByteArrayOutputStream read = new ByteArrayOutputStream();
        final CountDownLatch reading = new CountDownLatch(1);
        final CountDownLatch asked = new CountDownLatch(1);
        volatile boolean closed;

        @Override
        public OutputStream getOutputStream() {
            return new OutputStream() {
                @Override
                public void write(int b) throws IOException {
                    write(new byte[] {(byte) b}, 0, 1);
                }

                @Override
                public void write(byte[] bytes, int offset, int length) throws IOException {
                    asked.countDown();
                    try {
                        reading.await();
                    } catch (InterruptedException ex) {
                        throw new IOException(ex);
                    }
                    synchronized (read) {
                        read.write(bytes, offset, length);
                    }
                }

                @Override
                public void close() {
                    closed = true;
                }
            };
        }

        String text() {
            synchronized (read) {
                return read.toString(StandardCharsets.UTF_8);
            }
        }

        @Override
        public InputStream getInputStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public int exitValue() {
            return 0;
        }

        @Override
        public void destroy() {
        }
    }

    /**
     * What is typed for a step of a build is that step's: when it ends before reading it, what
     * waits to be written, and the end of the input, are lost, and not given to the next step.
     */
    @Test
    public void whatWaitsForAProcessIsNotWrittenToTheNext() throws Exception {
        ProcessRunner.Control control = new ProcessRunner.Control();
        Reader first = new Reader();
        Reader second = new Reader();
        second.reading.countDown();

        control.running(first);
        // The first step is not reading: this waits in its input, and the rest behind it.
        control.write("taken\n");
        assertTrue(first.asked.await(20, TimeUnit.SECONDS));
        control.write("for the first\n");
        control.end();
        // Between the two steps there is no one to write to.
        control.running(null);
        control.write("for no one\n");
        control.end();
        control.running(second);
        first.reading.countDown();

        control.write("for the second\n");
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (second.text().isEmpty() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertEquals("for the second\n", second.text());
        assertFalse("the end of the input of the first step is not the second's", second.closed);
        assertEquals("taken\n", first.text());
        assertFalse(first.closed);

        control.end();
        until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!second.closed && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertTrue(second.closed);
    }

    @Test
    public void theEndOfTheInputEndsWhatReadsIt() throws Exception {
        assumeShell();
        Output output = new Output();
        ProcessRunner.Control control = new ProcessRunner.Control();
        CountDownLatch finished = run("echo ready; cat; echo done", output, control);
        assertTrue(output.awaitText("\nready\n"));
        control.write("one\n");
        assertTrue(output.awaitText("\none\n"));
        control.end();
        assertTrue(output.awaitText("\ndone\n"));
        assertTrue(finished.await(20, TimeUnit.SECONDS));
    }

    @Test
    public void linesEndAsTheirWriterEndsThem() throws Exception {
        assumeShell();
        Output output = new Output();
        CountDownLatch finished = run("printf 'one\\r\\ntwo\\rthree\\n\\nlast'", output, new ProcessRunner.Control());
        assertTrue(finished.await(20, TimeUnit.SECONDS));
        String text = output.text();
        assertEquals(text, "one\ntwo\nthree\n\nlast\n\n[exit 0]\n", text.substring(text.indexOf('\n') + 1));
    }
}
