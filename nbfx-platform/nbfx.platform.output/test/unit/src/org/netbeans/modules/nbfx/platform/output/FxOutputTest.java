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

import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;

/**
 * Verifies the console registry, the accumulation of console text and the runs of a console. The
 * consoles marshal to the JavaFX Application Thread, so the tests run on it.
 */
public class FxOutputTest {

    @Test
    public void sameNameYieldsSameConsole() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry registry = new ConsoleRegistry();

            assertSame(registry.console("Build"), registry.console("Build"));
            assertEquals(1, registry.consoles().size());
            assertSame("the service hands out the registry's consoles",
                    registry.console("Build"), new ConsoleOutput(registry).console("Build"));
            return null;
        });
    }

    /** The id makes the console, the name only titles it: two consoles may be called the same. */
    @Test
    public void consolesWithTheSameNameAreToldApartByTheirId() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry registry = new ConsoleRegistry();

            ConsoleModel maven = registry.console("/maven/hellofx", "Run HelloFX");
            ConsoleModel gradle = registry.console("/gradle/hellofx", "Run HelloFX");

            assertNotSame(maven, gradle);
            assertEquals("Run HelloFX", maven.getName());
            assertEquals("Run HelloFX", gradle.getName());
            assertSame(maven, registry.console("/maven/hellofx", "Run HelloFX"));
            assertEquals(2, registry.consoles().size());

            registry.close(maven);
            assertEquals(java.util.List.of(gradle), registry.consoles());
            assertNotSame(maven, registry.console("/maven/hellofx", "Run HelloFX"));
            return null;
        });
    }

    @Test
    public void consoleAccumulatesAndClears() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleRegistry().console("Run");
            StringBuilder sink = new StringBuilder();

            console.attach((text, kind, style, link) -> sink.append(text), () -> sink.setLength(0), () -> {
            });
            console.append("hello");
            console.append(" world");
            assertEquals("hello world", sink.toString());

            console.clear();
            assertEquals("", sink.toString());
            return null;
        });
    }

    /** Asking for a console is not asking to see it: only {@code show()} brings the Output window up. */
    @Test
    public void onlyShowRevealsTheOutputWindow() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry registry = new ConsoleRegistry();
            AtomicInteger reveals = new AtomicInteger();
            AtomicInteger selections = new AtomicInteger();
            registry.setRevealer(console -> reveals.incrementAndGet());

            ConsoleModel console = registry.console("Build");
            console.append("output");
            assertEquals(0, reveals.get());

            console.attach((text, kind, style, link) -> {
            }, () -> {
            }, selections::incrementAndGet);
            console.show();
            assertEquals(1, reveals.get());
            assertEquals("the console's tab comes to the front", 1, selections.get());
            return null;
        });
    }

    @Test
    public void closedConsoleIsForgotten() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleRegistry registry = new ConsoleRegistry();
            ConsoleModel console = registry.console("Run");
            console.append("first run");
            console.setRerun(() -> {
            });
            console.startRun(() -> {
            });

            registry.close(console);

            assertTrue(registry.consoles().isEmpty());
            assertNull("a closed console lets go of its re-run action", console.rerunProperty().get());
            assertNull("and of its run", console.runProperty().get());
            ConsolePanel again = registry.console("Run");
            assertNotSame(console, again);
            assertEquals("", again.text());
            return null;
        });
    }

    /** The end of a run reported after the next run started leaves the next run going. */
    @Test
    public void aStaleRunDoesNotEndTheNextOne() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleRegistry().console("Run");
            AtomicInteger stopsOfA = new AtomicInteger();
            AtomicInteger stopsOfB = new AtomicInteger();

            ConsoleRun a = console.startRun(stopsOfA::incrementAndGet);
            ConsoleRun b = console.startRun(stopsOfB::incrementAndGet);
            a.finish();

            assertSame("B is still the console's run", b, console.runProperty().get());
            console.runProperty().get().stop();
            assertEquals(0, stopsOfA.get());
            assertEquals(1, stopsOfB.get());

            b.finish();
            assertNull(console.runProperty().get());
            b.finish();
            a.finish();
            assertNull(console.runProperty().get());
            return null;
        });
    }

    /** The same, with the end of the first run reported from another thread and still on its way. */
    @Test
    public void aStaleRunFinishingLateDoesNotEndTheNextOne() throws Exception {
        ConsoleModel console = new ConsoleModel("Run");
        ConsoleRun[] runs = new ConsoleRun[2];
        JavaFxTestSupport.onFx(() -> {
            runs[0] = console.startRun(() -> {
            });
            // Run A ends on its own thread: its finish is queued behind this FX task...
            Thread worker = new Thread(runs[0]::finish);
            worker.start();
            try {
                worker.join();
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
            // ...and the user starts run B before it gets there.
            runs[1] = console.startRun(() -> {
            });
            return null;
        });

        assertSame(runs[1], JavaFxTestSupport.onFx(() -> console.runProperty().get()));
    }

    @Test
    public void aRunWithoutAStopActionCannotBeStopped() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleRegistry().console("Run");

            console.startRun(null);

            assertFalse(console.runProperty().get().canStop());
            console.runProperty().get().stop();
            return null;
        });
    }

    /** A view attaching late gets the text with the kinds it was appended as. */
    @Test
    public void attachReplaysTheKinds() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleModel("Build");
            console.append("run:\n", OutputKind.MUTED);
            console.append("hello\n");
            console.append("BUILD SUCCESSFUL\n", OutputKind.SUCCESS);
            console.append("no kind\n", null);
            StringBuilder sink = new StringBuilder();

            console.attach((text, kind, style, link) -> sink.append(kind).append('[').append(text.strip()).append(']'), () -> {
            }, () -> {
            });

            assertEquals("MUTED[run:]NORMAL[hello]SUCCESS[BUILD SUCCESSFUL]NORMAL[no kind]", sink.toString());
            assertEquals("run:\nhello\nBUILD SUCCESSFUL\nno kind\n", console.text());
            return null;
        });
    }

    /**
     * The escape sequences of what is appended are read into the style of each stretch: the text
     * of the console is without them, for the view, for one attaching late and for a file.
     */
    @Test
    public void escapeSequencesBecomeTheStyleOfTheText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleModel("Run");
            StringBuilder live = new StringBuilder();
            console.attach((text, kind, style, link) -> live.append(kind).append(style.bold() ? "*" : "")
                    .append('[').append(text).append(']'), () -> live.setLength(0), () -> {
            });
            // The sequence is cut between two appends, and the style lasts into text of another kind.
            console.append("[\u001B[1mINFO\u001B");
            console.append("[m] done\n\u001B[1m");
            console.append("failed", OutputKind.ERROR);
            console.append("\u001B[0m\u001B[2K");

            assertEquals("NORMAL[[]NORMAL*[INFO]NORMAL[] done\n]ERROR*[failed]", live.toString());
            assertEquals("[INFO] done\nfailed", console.text());

            StringBuilder late = new StringBuilder();
            console.attach((text, kind, style, link) -> late.append(kind).append(style.bold() ? "*" : "")
                    .append('[').append(text).append(']'), () -> late.setLength(0), () -> {
            });
            assertEquals(live.toString(), late.toString());

            // A cleared console starts without the style of what was cleared.
            console.append("\u001B[1m");
            console.clear();
            console.append("plain");
            assertEquals("NORMAL[plain]", late.toString());
            return null;
        });
    }

    /** Text appended off the FX thread and still on its way when the view attaches is shown once. */
    @Test
    public void attachDoesNotRepeatPendingText() throws Exception {
        ConsoleModel console = new ConsoleModel("Run");
        StringBuilder sink = new StringBuilder();
        JavaFxTestSupport.onFx(() -> {
            // Appended from another thread while the FX thread is busy here: the delivery is queued.
            Thread writer = new Thread(() -> {
                console.append("cleared");
                console.clear();
                console.append("pending");
            });
            writer.start();
            try {
                writer.join();
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
            console.attach((text, kind, style, link) -> sink.append(text), () -> sink.setLength(0), () -> {
            });
            assertEquals("pending", sink.toString());
            return null;
        });
        // The queued deliveries have run by now.
        assertEquals("pending", JavaFxTestSupport.onFx(sink::toString));

        console.append(" more");
        assertEquals("pending more", JavaFxTestSupport.onFx(sink::toString));
    }

    /** A console keeps the last lines of what is appended, as many as its limit and a tenth more at most; a view attaching late gets those. */
    @Test
    public void theOldestLinesGoPastTheLimit() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleModel("Run");
            console.setLineLimit(20);
            for (int i = 0; i < 100; i++) {
                console.append("line ", OutputKind.MUTED);
                console.append(i + "\n", i % 2 == 0 ? OutputKind.NORMAL : OutputKind.ERROR);
            }
            String[] lines = console.text().split("\n");
            assertTrue(lines.length + " lines", lines.length >= 20 && lines.length <= 22);
            assertEquals("line 99", lines[lines.length - 1]);
            assertEquals("whole lines go", "line " + (100 - lines.length), lines[0]);

            // The kinds of what is kept are kept, for a view that attaches now.
            StringBuilder late = new StringBuilder();
            console.attach((text, kind, style, link) -> late.append(kind).append('[').append(text.strip()).append(']'), () -> {
            }, () -> {
            });
            assertTrue(late.toString(), late.toString().startsWith("MUTED[line]"));
            assertTrue(late.toString(), late.toString().endsWith("MUTED[line]ERROR[99]"));

            // A lower limit drops lines at once.
            console.setLineLimit(5);
            assertEquals("line 95\nline 96\nline 97\nline 98\nline 99\n", console.text());
            console.clear();
            console.append("after\n");
            assertEquals("after\n", console.text());
            return null;
        });
    }

    /** A link goes with its text: to a view that attaches late, and as the lines before it are dropped. It is not part of the text. */
    @Test
    public void aLinkGoesWithItsText() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ConsoleModel console = new ConsoleModel("Run");
            console.setLineLimit(20);
            OutputLink[] links = new OutputLink[100];
            for (int i = 0; i < 100; i++) {
                int line = i;
                links[i] = () -> {
                    throw new AssertionError("link " + line + " is not followed here");
                };
                console.append("at ", OutputKind.ERROR);
                console.append("Foo.java:" + i, OutputKind.ERROR, links[i]);
                console.append(" here\n", OutputKind.ERROR);
            }
            assertTrue(console.text(), console.text().endsWith("at Foo.java:99 here\n"));

            List<String> linked = new ArrayList<>();
            StringBuilder plain = new StringBuilder();
            console.attach((text, kind, style, link) -> {
                if (link == null) {
                    plain.append(text);
                } else {
                    assertEquals(OutputKind.ERROR, kind);
                    assertSame(text, links[Integer.parseInt(text.substring(text.indexOf(':') + 1))], link);
                    linked.add(text);
                }
            }, () -> {
            }, () -> {
            });
            assertTrue(linked.size() + " links", linked.size() >= 20 && linked.size() <= 22);
            assertEquals("Foo.java:99", linked.get(linked.size() - 1));
            assertTrue(plain.toString(), plain.toString().startsWith("at  here\nat "));

            // Text after a link is not part of it, nor is the same text appended with no link.
            console.append("Foo.java:99", OutputKind.ERROR);
            assertTrue(plain.toString(), plain.toString().endsWith("Foo.java:99"));
            return null;
        });
    }

    /**
     * What is appended while the JavaFX thread is busy reaches the view in one delivery, and a
     * view that did not get lines that were dropped meanwhile is cleared and gets those kept.
     */
    @Test
    public void aFastWriterMakesOneDelivery() throws Exception {
        ConsoleModel console = new ConsoleModel("Run");
        console.setLineLimit(10);
        StringBuilder sink = new StringBuilder();
        AtomicInteger stretches = new AtomicInteger();
        AtomicInteger deliveries = new AtomicInteger();
        AtomicInteger clears = new AtomicInteger();
        JavaFxTestSupport.onFx(() -> {
            console.attach((text, kind, style, link) -> {
                sink.append(text);
                stretches.incrementAndGet();
            }, () -> {
                sink.setLength(0);
                clears.incrementAndGet();
            }, () -> {
            }, deliveries::incrementAndGet);
            console.append("first\n");
            deliveries.set(0);
            stretches.set(0);
            writeFromAnotherThread(() -> {
                for (int i = 0; i < 5; i++) {
                    console.append("a" + i);
                    console.append("\n");
                }
            });
            return null;
        });
        assertEquals("first\na0\na1\na2\na3\na4\n", JavaFxTestSupport.onFx(sink::toString));
        assertEquals("ten appends of a kind and style", 1, stretches.get());
        assertEquals(1, deliveries.get());
        assertEquals(0, clears.get());

        // More lines than are kept, before the view gets any.
        JavaFxTestSupport.onFx(() -> writeFromAnotherThread(() -> {
            for (int i = 0; i < 1000; i++) {
                console.append("b" + i + "\n");
            }
        }));
        String shown = JavaFxTestSupport.onFx(sink::toString);
        assertEquals(console.text(), shown);
        assertTrue(shown, shown.endsWith("b998\nb999\n"));
        assertTrue(shown, shown.startsWith("b99"));
        assertEquals(2, deliveries.get());
        assertEquals("the view starts again from what is kept", 1, clears.get());

        // A clear and what follows it, in one delivery too.
        JavaFxTestSupport.onFx(() -> writeFromAnotherThread(() -> {
            console.append("gone\n");
            console.clear();
            console.append("new\n");
        }));
        assertEquals("new\n", JavaFxTestSupport.onFx(sink::toString));
        assertEquals(3, deliveries.get());
    }

    /** Runs {@code writer} on another thread and waits for it: called on the JavaFX thread, which is busy meanwhile. */
    private static void writeFromAnotherThread(Runnable writer) {
        Thread thread = new Thread(writer);
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }
}
