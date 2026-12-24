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
package org.netbeans.api.nbfx.output;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

/** The writers of a console append what is printed to it, and the contract has its defaults. */
public class OutputWriterTest {

    /** One call to a console. */
    private record Appended(String text, OutputKind kind, OutputLink link) {
    }

    /** A console that implements every method of the contract. */
    private static final class Console implements ConsolePanel {

        final List<Appended> appended = new ArrayList<>();

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public void append(String text) {
            append(text, OutputKind.NORMAL, null);
        }

        @Override
        public void append(String text, OutputKind kind) {
            append(text, kind, null);
        }

        @Override
        public void append(String text, OutputKind kind, OutputLink link) {
            appended.add(new Appended(text, kind, link));
        }

        @Override
        public void clear() {
            appended.clear();
        }

        @Override
        public void show() {
        }

        @Override
        public String text() {
            StringBuilder text = new StringBuilder();
            appended.forEach(each -> text.append(each.text()));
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
    }

    /** A console of the first version of the contract: plain text and runs. */
    private static final class PlainConsole implements ConsolePanel {

        final StringBuilder plain = new StringBuilder();
        Runnable stop;

        @Override
        public String getName() {
            return "plain";
        }

        @Override
        public void append(String text) {
            plain.append(text);
        }

        @Override
        public void clear() {
            plain.setLength(0);
        }

        @Override
        public void show() {
        }

        @Override
        public String text() {
            return plain.toString();
        }

        @Override
        public void setRerun(Runnable rerun) {
        }

        @Override
        public ConsoleRun startRun(Runnable stop) {
            this.stop = stop;
            return () -> this.stop = null;
        }
    }

    @Test
    public void whatIsPrintedIsAppendedAtOnceAsTheKindOfTheWriter() {
        Console console = new Console();
        OutputWriter out = console.writer();
        OutputWriter err = console.writer(OutputKind.ERROR);
        assertNotSame("a writer each call", out, console.writer());
        assertEquals(OutputKind.NORMAL, out.kind());
        assertEquals(OutputKind.ERROR, err.kind());
        assertEquals("no kind is the normal one", OutputKind.NORMAL, console.writer(null).kind());

        out.print("one");
        assertEquals("with no flush", "one", console.text());
        err.print(2);
        out.print('!');
        out.write("abcdef", 1, 3);
        out.write(new char[] {'x', 'y', 'z'}, 1, 2);
        out.append("-").append("tail", 0, 2);
        assertEquals("one2!bcdyz-ta", console.text());
        assertEquals(new Appended("2", OutputKind.ERROR, null), console.appended.get(1));
        assertEquals(new Appended("!", OutputKind.NORMAL, null), console.appended.get(2));

        // Nothing is appended for nothing.
        int calls = console.appended.size();
        out.print("");
        out.write(new char[0]);
        out.flush();
        assertEquals(calls, console.appended.size());
        assertFalse(out.checkError());
    }

    @Test
    public void aLineEndsWithALineFeedOnEveryPlatform() {
        Console console = new Console();
        OutputWriter out = console.writer(OutputKind.WARNING);
        out.println("first");
        out.println();
        out.println(3);
        out.printf("%s and %d", "four", 5);
        out.println();
        assertEquals("first\n\n3\nfour and 5\n", console.text());
        console.appended.forEach(each -> assertEquals(OutputKind.WARNING, each.kind()));

        new IllegalStateException("boom").printStackTrace(console.writer(OutputKind.ERROR));
        String[] lines = console.text().split("\n");
        assertEquals("java.lang.IllegalStateException: boom", lines[4]);
        assertFalse("no carriage return", console.text().contains("\r"));
    }

    /** The writer appends no carriage return, whatever the console is: a console does not have to drop them. */
    @Test
    public void noCarriageReturnIsAppended() {
        PlainConsole console = new PlainConsole();
        OutputWriter writer = console.writer();

        writer.print("one\r\ntwo\r");
        writer.write('\r');
        writer.write("\r\n".toCharArray());
        writer.printf("three%n");
        writer.println("four");
        writer.write("\r\r");

        assertEquals("one\ntwo\nthree\nfour\n", console.text());
    }

    @Test
    public void aLinkIsPrintedWithItsTextAndTheEndOfTheLineIsNotPartOfIt() {
        Console console = new Console();
        OutputWriter err = console.writer(OutputKind.ERROR);
        OutputLink link = () -> {
        };
        err.print("at ");
        err.println("Foo.java:3", link);
        err.print("plain", null);
        assertEquals(List.of(
                new Appended("at ", OutputKind.ERROR, null),
                new Appended("Foo.java:3", OutputKind.ERROR, link),
                new Appended("\n", OutputKind.ERROR, null),
                new Appended("plain", OutputKind.ERROR, null)), console.appended);
    }

    @Test
    public void closingAWriterLeavesTheConsoleAndTheWriterAsTheyAre() {
        Console console = new Console();
        OutputWriter out = console.writer();
        out.print("before ");
        out.close();
        out.print("after");
        assertEquals("before after", console.text());
        assertFalse(out.checkError());
    }

    /** What a console does not implement falls back on what it does: the text is never lost. */
    @Test
    public void theDefaultsOfTheContractKeepTheText() {
        PlainConsole console = new PlainConsole();
        console.append("a", OutputKind.ERROR);
        console.append("b", OutputKind.SUCCESS, () -> {
        });
        console.writer(OutputKind.MUTED).println("c");
        assertEquals("abc\n", console.text());

        // No action is kept, and a run with input is a run.
        console.setRerunWith(() -> {
        });
        console.setToolSettings(() -> {
        });
        Runnable stop = () -> {
        };
        ConsoleRun run = console.startRun(stop, text -> {
        });
        assertSame(stop, console.stop);
        run.finish();
        assertNull(console.stop);
    }
}
