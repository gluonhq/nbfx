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
package org.netbeans.modules.nbfx.ide.debug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.StringReader;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;

/** What a debuggee writes reaches its console through a writer of the console: as it is written. */
public class DebugOutputTest {

    private static final class Console implements ConsolePanel {

        private final StringBuffer text = new StringBuffer();

        @Override
        public String getName() {
            return "debug";
        }

        @Override
        public void append(String delta) {
            text.append(delta);
        }

        @Override
        public void clear() {
            text.setLength(0);
        }

        @Override
        public void show() {
        }

        @Override
        public String text() {
            return text.toString();
        }

        @Override
        public void setRerun(Runnable rerun) {
        }

        @Override
        public ConsoleRun startRun(Runnable stop) {
            return () -> {
            };
        }

        boolean awaitText(String expected) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (!text().equals(expected) && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            return text().equals(expected);
        }
    }

    @Test
    public void theOutputOfTheDebuggeeIsInItsConsoleAsItIsWritten() throws Exception {
        Console console = new Console();
        PipedWriter debuggee = new PipedWriter();
        PipedReader output = new PipedReader(debuggee);
        Thread pump = new Thread(() -> DebugSession.pump(output, console), "test-pump");
        pump.setDaemon(true);
        pump.start();

        debuggee.write("Hello\r\nName: ");
        debuggee.flush();
        // A line that is not ended is there: the debuggee waits for its answer after it.
        assertTrue(console.text(), console.awaitText("Hello\nName: "));
        debuggee.write("Duke\n");
        debuggee.close();
        pump.join(TimeUnit.SECONDS.toMillis(20));
        assertEquals("Hello\nName: Duke\n", console.text());

        // With no console the output is read to its end all the same.
        DebugSession.pump(new StringReader("nobody reads this\n"), null);
    }
}
