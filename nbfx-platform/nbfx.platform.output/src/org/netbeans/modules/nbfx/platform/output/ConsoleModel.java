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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;
import org.netbeans.api.nbfx.output.OutputKind;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

/**
 * The model behind a console: the accumulated text plus the hooks the view installs to render it.
 * Appends may come from a background thread, so they are marshalled to the JavaFX Application
 * Thread; the text is kept even before the view exists, and flushed to it when it attaches.
 * <p>
 * The text is kept as it is shown: the escape sequences of what is appended are read here, by an
 * {@link AnsiParser}, into the style of each stretch, and are not part of {@link #text()}. The
 * parser is the console's, so a style lasts until its writer ends it, whatever the kind of the
 * text appended meanwhile.
 */
final class ConsoleModel implements ConsolePanel {

    /** Receives the text of a console, a stretch of one kind and style at a time. */
    @FunctionalInterface
    interface Appender {

        void append(String text, OutputKind kind, AnsiStyle style);
    }

    /** {@code length} characters of the text, appended as {@code kind} in {@code style}. */
    private record Stretch(int length, OutputKind kind, AnsiStyle style) {
    }

    /** A stretch on its way to the view, with its text. */
    private record Piece(String text, AnsiStyle style) {
    }

    private final String id;
    private final String name;
    private final StringBuilder text = new StringBuilder();
    /** The kind and style of each stretch of {@link #text}, in order: what a view attaching later needs to draw it. */
    private final List<Stretch> stretches = new ArrayList<>();
    /** Reads the escape sequences of what is appended; guarded by this console, as the text is. */
    private final AnsiParser ansi = new AnsiParser();
    /** How many times the console was cleared: tells the text of before a clear from the text after it. */
    private int generation;
    /** The generation and the length of the text the view received when it attached. */
    private int attachedGeneration;
    private int attachedLength;
    private Appender appender;
    private Runnable clearer;
    private Runnable shower;
    private final ObjectProperty<Runnable> rerun = new SimpleObjectProperty<>(this, "rerun");
    private final ObjectProperty<Run> run = new SimpleObjectProperty<>(this, "run");
    /** Brings the Output window on screen; see {@link #show()}. */
    private final Consumer<ConsoleModel> revealer;

    /**
     * The run filling the console: its identity is what tells it from the run before, whose end
     * may be reported after this one started.
     */
    final class Run implements ConsoleRun {

        private final Runnable stop;

        private Run(Runnable stop) {
            this.stop = stop;
        }

        /** Whether the run can be stopped. */
        boolean canStop() {
            return stop != null;
        }

        /** Stops the activity, if it can be. Called on the JavaFX Application Thread. */
        void stop() {
            if (stop != null) {
                stop.run();
            }
        }

        @Override
        public void finish() {
            FxThread.run(() -> {
                if (run.get() == this) {
                    run.set(null);
                }
            });
        }
    }

    /** A console nothing reveals: {@link #show()} only brings its tab to the front of a view that has it. */
    ConsoleModel(String name) {
        this(name, name, console -> {
        });
    }

    /**
     * @param id       what identifies the console among the consoles of its registry
     * @param name     the name on its tab
     * @param revealer brings the Output window on screen for a console; called on the JavaFX
     *                 Application Thread, before the console's tab is brought to the front
     */
    ConsoleModel(String id, String name, Consumer<ConsoleModel> revealer) {
        this.id = id;
        this.name = name;
        this.revealer = revealer;
    }

    /** What identifies the console; two consoles may share a name. */
    String getId() {
        return id;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void append(String delta) {
        append(delta, OutputKind.NORMAL);
    }

    @Override
    public synchronized void append(String delta, OutputKind kind) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        OutputKind as = kind == null ? OutputKind.NORMAL : kind;
        int at = generation;
        int offset = text.length();
        List<Piece> pieces = new ArrayList<>(1);
        ansi.feed(delta, (shown, style) -> {
            text.append(shown);
            stretches.add(new Stretch(shown.length(), as, style));
            pieces.add(new Piece(shown, style));
        });
        if (pieces.isEmpty()) {
            // Nothing but escape sequences.
            return;
        }
        FxThread.run(() -> {
            Appender target = appenderFor(at, offset);
            if (target != null) {
                for (Piece piece : pieces) {
                    target.append(piece.text(), as, piece.style());
                }
            }
        });
    }

    @Override
    public synchronized void clear() {
        text.setLength(0);
        stretches.clear();
        ansi.reset();
        int at = ++generation;
        FxThread.run(() -> {
            Runnable target = clearerFor(at);
            if (target != null) {
                target.run();
            }
        });
    }

    @Override
    public void show() {
        FxThread.run(() -> {
            // First the window, which may only now create the view and attach it to this console.
            revealer.accept(this);
            Runnable target;
            synchronized (this) {
                target = shower;
            }
            if (target != null) {
                target.run();
            }
        });
    }

    @Override
    public synchronized String text() {
        return text.toString();
    }

    @Override
    public void setRerun(Runnable action) {
        FxThread.run(() -> rerun.set(action));
    }

    @Override
    public ConsoleRun startRun(Runnable stop) {
        Run started = new Run(stop);
        FxThread.run(() -> run.set(started));
        return started;
    }

    /** How to run the activity again, or {@code null}. Read on the JavaFX Application Thread. */
    ObjectProperty<Runnable> rerunProperty() {
        return rerun;
    }

    /** The run filling the console, {@code null} when nothing runs. Read on the JavaFX Application Thread. */
    ObjectProperty<Run> runProperty() {
        return run;
    }

    /** Forgets how to run again and what runs: the console was closed. Called on the JavaFX Application Thread. */
    void release() {
        rerun.set(null);
        run.set(null);
    }

    /**
     * Installs the view hooks and flushes the text accumulated so far. Called on the FX thread.
     * Appends and clears made before this call but still on their way to the FX thread are part of
     * what is flushed here, and are not delivered a second time.
     */
    synchronized void attach(Appender appender, Runnable clearer, Runnable shower) {
        this.appender = appender;
        this.clearer = clearer;
        this.shower = shower;
        attachedGeneration = generation;
        attachedLength = text.length();
        int from = 0;
        for (Stretch stretch : stretches) {
            appender.append(text.substring(from, from + stretch.length()), stretch.kind(), stretch.style());
            from += stretch.length();
        }
    }

    /** Removes the view hooks: the console keeps accumulating, nothing shows it. */
    synchronized void detach() {
        appender = null;
        clearer = null;
        shower = null;
    }

    /** The appender, unless the text appended at {@code offset} of {@code at} was flushed by {@link #attach} or cleared since. */
    private synchronized Appender appenderFor(int at, int offset) {
        if (at != generation || (at == attachedGeneration && offset < attachedLength)) {
            return null;
        }
        return appender;
    }

    /** The clearer, unless the clear starting generation {@code at} came before {@link #attach}. */
    private synchronized Runnable clearerFor(int at) {
        return at <= attachedGeneration ? null : clearer;
    }
}
