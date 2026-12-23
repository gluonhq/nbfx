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

import java.io.PrintWriter;
import java.io.Writer;
import java.util.Objects;

/**
 * A {@link PrintWriter} onto a {@link ConsolePanel}: what is printed is appended to the console
 * as text of one {@linkplain #kind() kind}. It is for what writes to a stream or a writer and
 * knows nothing of consoles - the logger of a tool, a stack trace, a pump of the output of a
 * process -, and for printing a line as a {@linkplain #println(String, OutputLink) link}. A
 * console gives its writers, with {@link ConsolePanel#writer()} and
 * {@link ConsolePanel#writer(OutputKind)}; each call gives a new one, and writers of several
 * kinds can be used on a console at once.
 * <p>
 * Nothing is kept back: every write is appended at once, in the order of the calls, so
 * {@link #flush()} has nothing to do. A line ends with a line feed on every platform, whatever
 * the line separator of the system, and the writer appends no carriage return: those written
 * to it - by {@code printf("%n")} where the line separator has one, or by a tool that ends its
 * lines so - are dropped here, whatever the console, so that a console never has to. The text
 * of a {@linkplain #print(String, OutputLink) link} is appended as it is given. The writer never
 * fails: {@link #checkError()} is always {@code false}.
 * <p>
 * {@link #close()} leaves the console as it is - the console is not the writer's to close - and
 * the writer still writes after it. A writer holds its console: one kept after the console was
 * closed in the Output window still appends to it, as anyone holding the console does.
 * <p>
 * Safe to use from any thread, as the console is. Each write is one call to the console, so
 * what two threads print at once may be interleaved between the calls: a {@code println} of
 * some text is its text and then the end of its line, and {@code printf} may be more. Of the
 * methods of this class only {@link #println(String, OutputLink)} is more than one call: its
 * link and the end of its line are not parted by anything else printed to this writer, but may
 * be by what another writer of the console, or the console itself, is given at the same time.
 *
 * @since 1.5
 */
public final class OutputWriter extends PrintWriter {

    private final ConsolePanel console;
    private final OutputKind kind;

    /** A writer appending to {@code console} as {@code kind}; {@code null} is {@link OutputKind#NORMAL}. */
    OutputWriter(ConsolePanel console, OutputKind kind) {
        super(new Sink(Objects.requireNonNull(console, "console"), kind == null ? OutputKind.NORMAL : kind));
        this.console = console;
        this.kind = kind == null ? OutputKind.NORMAL : kind;
    }

    /** What the text of this writer is, which gives it its colour. */
    public OutputKind kind() {
        return kind;
    }

    /**
     * Prints {@code text} as a link, as {@link ConsolePanel#append(String, OutputKind, OutputLink)}
     * appends it: text of one line, which the Output window draws as a link and
     * {@linkplain OutputLink#open() opens} when the user follows it.
     *
     * @param text the text of the link; {@code null} prints {@code "null"}, as {@link #print(String)}
     * @param link what the text leads to; {@code null} for text that leads nowhere
     */
    public void print(String text, OutputLink link) {
        synchronized (lock) {
            console.append(String.valueOf(text), kind, link);
        }
    }

    /**
     * {@linkplain #print(String, OutputLink) Prints} {@code text} as a link and ends the line;
     * the end of the line is not part of the link. Nothing else printed to this writer comes
     * between the two; what is given to the console some other way may.
     *
     * @param text the text of the link
     * @param link what the text leads to; {@code null} for text that leads nowhere
     */
    public void println(String text, OutputLink link) {
        synchronized (lock) {
            print(text, link);
            println();
        }
    }

    /** Ends the line with a line feed, whatever the line separator of the system. */
    @Override
    public void println() {
        write('\n');
    }

    /** Does nothing: the console is not closed, and the writer still writes. */
    @Override
    public void close() {
    }

    /** Appends what it is given as it comes, without its carriage returns. */
    private static final class Sink extends Writer {

        private final ConsolePanel console;
        private final OutputKind kind;

        Sink(ConsolePanel console, OutputKind kind) {
            this.console = console;
            this.kind = kind;
        }

        @Override
        public void write(char[] chars, int offset, int length) {
            append(new String(chars, offset, length));
        }

        @Override
        public void write(String text, int offset, int length) {
            append(text.substring(offset, offset + length));
        }

        @Override
        public void write(int c) {
            append(String.valueOf((char) c));
        }

        private void append(String text) {
            String shown = text.indexOf('\r') < 0 ? text : text.replace("\r", "");
            if (!shown.isEmpty()) {
                console.append(shown, kind);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
