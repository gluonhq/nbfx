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
package org.netbeans.modules.nbfx.platform.output;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;

/**
 * A long and fast output: a writer that never waits, into a console that is on screen. The
 * JavaFX Application Thread goes on answering while it is written, and what the console keeps
 * and shows at the end is the last lines of it.
 */
public class OutputLoadTest {

    /** Forty times the lines a console keeps: a few seconds of a writer that never waits. */
    private static final int LINES = 40 * OutputSettings.DEFAULT_LINE_LIMIT;
    /**
     * The longest the JavaFX thread may take to run what is asked of it while the output is
     * written. A frozen window is one that answers when the whole output is written; here it
     * answers between two deliveries, each some hundred milliseconds at most with a writer this
     * fast. The bound is far from that, for a slow machine.
     */
    private static final long MAX_PAUSE_MILLIS = 2_000;

    @Test
    public void aLongFastOutputLeavesTheFxThreadAnswering() throws Exception {
        AtomicReference<Stage> stage = new AtomicReference<>();
        AtomicReference<ConsolePane> pane = new AtomicReference<>();
        ConsoleRegistry output = new ConsoleRegistry();
        ConsolePanel run = output.console("Run");
        // A delivery that fails does so on the JavaFX thread, where no test would see it.
        AtomicReference<Throwable> failed = new AtomicReference<>();
        AtomicReference<Thread.UncaughtExceptionHandler> handler = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            handler.set(Thread.currentThread().getUncaughtExceptionHandler());
            Thread.currentThread().setUncaughtExceptionHandler((thread, thrown) -> failed.compareAndSet(null, thrown));
            OutputView view = new OutputView(output, new OutputSettings());
            Scene scene = new Scene(view, 800, 400);
            Lookup.getDefault().lookup(ThemeManager.class).attach(scene);
            Stage window = new Stage();
            window.setScene(scene);
            window.show();
            stage.set(window);
            pane.set((ConsolePane) view.tabs().getTabs().get(0).getContent());
        });
        try {
            Thread writer = new Thread(() -> {
                for (int i = 0; i < LINES; i++) {
                    // As a build writes: a coloured tag, text, and now and then an error.
                    run.append("[\u001B[1;34mINFO\u001B[m] Compiling module " + i + " of the project\n");
                    if (i % 50 == 0) {
                        run.append("error: something is wrong at line " + i + "\n", OutputKind.ERROR);
                    }
                }
            }, "output-load-writer");
            AtomicLong longest = new AtomicLong();
            long started = System.nanoTime();
            writer.start();
            int asked = 0;
            while (writer.isAlive()) {
                CountDownLatch answered = new CountDownLatch(1);
                long at = System.nanoTime();
                Platform.runLater(answered::countDown);
                assertTrue("the JavaFX thread did not answer in 30 s", answered.await(30, TimeUnit.SECONDS));
                longest.accumulateAndGet((System.nanoTime() - at) / 1_000_000, Math::max);
                asked++;
                Thread.sleep(5);
            }
            writer.join();
            long writing = (System.nanoTime() - started) / 1_000_000;
            // What is still on its way.
            JavaFxTestSupport.flush();
            JavaFxTestSupport.flush();
            System.out.println("[output load] " + LINES + " lines in " + writing + " ms; the JavaFX thread answered "
                    + asked + " times, " + longest.get() + " ms at most");

            assertTrue("the JavaFX thread took " + longest.get() + " ms to answer", longest.get() < MAX_PAUSE_MILLIS);
            assertTrue("asked " + asked + " times only", asked >= 3);
            if (failed.get() != null) {
                throw new AssertionError("a delivery failed on the JavaFX thread", failed.get());
            }

            String text = run.text();
            assertTrue(text.endsWith("[INFO] Compiling module " + (LINES - 1) + " of the project\n"));
            int kept = text.split("\n").length;
            int limit = OutputSettings.DEFAULT_LINE_LIMIT;
            assertTrue(kept + " lines kept", kept >= limit && kept <= limit + ConsoleModel.slack(limit));
            JavaFxTestSupport.onFx(() -> {
                int shown = pane.get().textArea().getParagraphCount() - 1;
                assertTrue(shown + " lines shown", shown >= limit && shown <= limit + ConsoleModel.slack(limit));
                String last = pane.get().textArea().getPlainText(shown - 1);
                assertEquals("[INFO] Compiling module " + (LINES - 1) + " of the project", last);
                assertEquals("the console follows the output", pane.get().textModel().end(),
                        pane.get().textArea().getCaretPosition());
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                Thread.currentThread().setUncaughtExceptionHandler(handler.get());
                stage.get().hide();
            });
        }
    }
}
