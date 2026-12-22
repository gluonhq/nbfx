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
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import org.netbeans.api.nbfx.output.ConsoleInput;
import org.netbeans.api.nbfx.output.ConsolePanel;
import org.netbeans.api.nbfx.output.ConsoleRun;
import org.netbeans.api.nbfx.output.OutputKind;
import org.netbeans.api.nbfx.output.OutputLink;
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
 * <p>
 * <b>What is kept has a limit</b>, in lines ({@link #setLineLimit}): past it the oldest lines
 * go, a tenth of the limit at a time. <b>What reaches the view comes in batches</b>: an append
 * asks for one delivery on the JavaFX Application Thread, unless one is on its way, and a
 * delivery hands over all the text the view does not have yet. A writer faster than the view
 * makes the batches larger, not more; when the lines the view has not got yet were dropped
 * meanwhile, the view is cleared and gets the text that is kept.
 */
final class ConsoleModel implements ConsolePanel {

    /** Receives the text of a console, a stretch of one kind and style at a time; {@code link} is what it leads to, or {@code null}. */
    @FunctionalInterface
    interface Appender {
        void append(String text, OutputKind kind, AnsiStyle style, OutputLink link);
    }

    /**
     * The stretch of the text that follows the one before it, appended as {@code kind} in
     * {@code style}, leading to {@code link} when it is one.
     */
    private static final class Stretch {
        private int length;
        private final OutputKind kind;
        private final AnsiStyle style;
        private final OutputLink link;

        Stretch(int length, OutputKind kind, AnsiStyle style, OutputLink link) {
            this.length = length;
            this.kind = kind;
            this.style = style;
            this.link = link;
        }
    }

    /** A stretch on its way to the view, with its text. */
    private record Piece(String text, OutputKind kind, AnsiStyle style, OutputLink link) {
    }

    /**
     * Guards the text and the hooks. Fair: a writer that never waits takes the lock again at
     * once, and the JavaFX Application Thread, which needs it for a delivery, would wait for
     * the writer to end.
     */
    private final ReentrantLock lock = new ReentrantLock(true);
    private final String id;
    private final String name;
    /** The text that is kept: the last lines of what was appended since the console was cleared. */
    private final StringBuilder text = new StringBuilder();
    /** The kind and style of each stretch of {@link #text}, in order: what a view needs to draw it. */
    private final List<Stretch> stretches = new ArrayList<>();
    /** Reads the escape sequences of what is appended; guarded by the lock, as the text is. */
    private final AnsiParser ansi = new AnsiParser();
    /** The most lines kept; see {@link #setLineLimit}. */
    private int lineLimit = OutputSettings.DEFAULT_LINE_LIMIT;
    /** The line breaks of {@link #text}. */
    private int lineBreaks;
    /** How many characters appended since the console was cleared are not kept any more. */
    private long dropped;
    /** How many characters appended since the console was cleared the view has. */
    private long delivered;
    /** Where {@link #delivered} is in {@link #stretches}: the index of its stretch and the characters of it the view has. */
    private int deliveredStretch;
    private int deliveredInStretch;
    /** Whether the console was cleared and the view not yet. */
    private boolean cleared;
    /** Whether a delivery is on its way to the JavaFX Application Thread. */
    private boolean scheduled;
    private Appender appender;
    private Runnable clearer;
    private Runnable shower;
    private Runnable delivery;
    private final ObjectProperty<Runnable> rerun = new SimpleObjectProperty<>(this, "rerun");
    private final ObjectProperty<Runnable> rerunWith = new SimpleObjectProperty<>(this, "rerunWith");
    private final ObjectProperty<Runnable> toolSettings = new SimpleObjectProperty<>(this, "toolSettings");
    private final ObjectProperty<Run> run = new SimpleObjectProperty<>(this, "run");
    /** Brings the Output window on screen; see {@link #show()}. */
    private final Consumer<ConsoleModel> revealer;

    /**
     * The run filling the console: its identity is what tells it from the run before, whose end
     * may be reported after this one started.
     */
    final class Run implements ConsoleRun {

        private final Runnable stop;
        private final ConsoleInput input;

        private Run(Runnable stop, ConsoleInput input) {
            this.stop = stop;
            this.input = input;
        }

        /** What takes the user's input for the activity, or {@code null} when it reads none. */
        ConsoleInput input() {
            return input;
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
    public void append(String delta, OutputKind kind) {
        append(delta, kind, null);
    }

    @Override
    public void append(String delta, OutputKind kind, OutputLink link) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        OutputKind as = kind == null ? OutputKind.NORMAL : kind;
        lock.lock();
        try {
            int before = text.length();
            ansi.feed(delta, (shown, style) -> {
                text.append(shown);
                Stretch last = stretches.isEmpty() ? null : stretches.get(stretches.size() - 1);
                if (last != null && last.kind == as && last.link == link && last.style.equals(style)) {
                    last.length += shown.length();
                } else {
                    stretches.add(new Stretch(shown.length(), as, style, link));
                }
                for (int i = 0; i < shown.length(); i++) {
                    if (shown.charAt(i) == '\n') {
                        lineBreaks++;
                    }
                }
            });
            if (text.length() == before) {
                // Nothing but escape sequences.
                return;
            }
            dropOldLines();
            if (scheduled) {
                return;
            }
            scheduled = true;
        } finally {
            lock.unlock();
        }
        FxThread.run(this::deliver);
    }

    @Override
    public void clear() {
        lock.lock();
        try {
            text.setLength(0);
            stretches.clear();
            ansi.reset();
            lineBreaks = 0;
            dropped = 0;
            delivered = 0;
            deliveredStretch = 0;
            deliveredInStretch = 0;
            cleared = true;
            if (scheduled) {
                return;
            }
            scheduled = true;
        } finally {
            lock.unlock();
        }
        FxThread.run(this::deliver);
    }

    /**
     * Sets the most lines the console keeps: with more, the oldest go, once they are a tenth of
     * the limit too many - dropping them is not done line by line.
     *
     * @param limit the number of lines, at least 1
     */
    void setLineLimit(int limit) {
        lock.lock();
        try {
            lineLimit = Math.max(1, limit);
            dropOldLines();
            if (delivered >= dropped || scheduled) {
                return;
            }
            scheduled = true;
        } finally {
            lock.unlock();
        }
        FxThread.run(this::deliver);
    }

    /** How many lines too many are let be before the oldest go: a tenth of {@code limit}. */
    static int slack(int limit) {
        return limit / 10;
    }

    /** Drops the oldest lines, when there are more than the limit and its slack. Called with the lock held. */
    private void dropOldLines() {
        if (lineBreaks <= lineLimit + slack(lineLimit)) {
            return;
        }
        int cut = 0;
        for (int line = lineBreaks - lineLimit; line > 0; line--) {
            cut = text.indexOf("\n", cut) + 1;
        }
        lineBreaks = lineLimit;
        text.delete(0, cut);
        dropped += cut;
        int whole = 0;
        int left = cut;
        while (left > 0) {
            Stretch first = stretches.get(whole);
            if (first.length > left) {
                first.length -= left;
                break;
            }
            left -= first.length;
            whole++;
        }
        stretches.subList(0, whole).clear();
        // Where the view is, in what is left; nowhere when it did not get what was dropped.
        deliveredStretch = 0;
        deliveredInStretch = 0;
        long ahead = delivered - dropped;
        while (ahead > 0) {
            Stretch stretch = stretches.get(deliveredStretch);
            if (ahead <= stretch.length) {
                deliveredInStretch = (int) ahead;
                break;
            }
            ahead -= stretch.length;
            deliveredStretch++;
        }
    }

    /** The text the view does not have yet, which it has from now on. Called with the lock held. */
    private List<Piece> undelivered() {
        List<Piece> pieces = new ArrayList<>();
        int at = (int) (delivered - dropped);
        while (deliveredStretch < stretches.size()) {
            Stretch stretch = stretches.get(deliveredStretch);
            int more = stretch.length - deliveredInStretch;
            if (more > 0) {
                pieces.add(new Piece(text.substring(at, at + more), stretch.kind, stretch.style, stretch.link));
                at += more;
                deliveredInStretch = stretch.length;
            }
            if (deliveredStretch == stretches.size() - 1) {
                // The last one may get more.
                break;
            }
            deliveredStretch++;
            deliveredInStretch = 0;
        }
        delivered = dropped + at;
        return pieces;
    }

    /** Hands the view what it does not have, cleared first when it has to be. Runs on the JavaFX Application Thread. */
    private void deliver() {
        Appender target;
        Runnable clear;
        Runnable after;
        List<Piece> pieces;
        boolean reset;
        lock.lock();
        try {
            scheduled = false;
            target = appender;
            if (target == null) {
                // A view attaching later gets the text that is kept.
                return;
            }
            // The view did not get lines that were dropped: it starts again from those kept.
            reset = cleared || delivered < dropped;
            cleared = false;
            if (reset) {
                delivered = dropped;
                deliveredStretch = 0;
                deliveredInStretch = 0;
            }
            pieces = undelivered();
            clear = clearer;
            after = delivery;
        } finally {
            lock.unlock();
        }
        if (reset) {
            clear.run();
        }
        for (Piece piece : pieces) {
            target.append(piece.text(), piece.kind(), piece.style(), piece.link());
        }
        if (reset || !pieces.isEmpty()) {
            after.run();
        }
    }

    @Override
    public void show() {
        FxThread.run(() -> {
            // First the window, which may only now create the view and attach it to this console.
            revealer.accept(this);
            Runnable target;
            lock.lock();
            try {
                target = shower;
            } finally {
                lock.unlock();
            }
            if (target != null) {
                target.run();
            }
        });
    }

    @Override
    public String text() {
        lock.lock();
        try {
            return text.toString();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void setRerun(Runnable action) {
        FxThread.run(() -> rerun.set(action));
    }

    @Override
    public void setRerunWith(Runnable action) {
        FxThread.run(() -> rerunWith.set(action));
    }

    @Override
    public void setToolSettings(Runnable action) {
        FxThread.run(() -> toolSettings.set(action));
    }

    @Override
    public ConsoleRun startRun(Runnable stop) {
        return startRun(stop, null);
    }

    @Override
    public ConsoleRun startRun(Runnable stop, ConsoleInput input) {
        Run started = new Run(stop, input);
        FxThread.run(() -> run.set(started));
        return started;
    }

    /** How to run the activity again, or {@code null}. Read on the JavaFX Application Thread. */
    ObjectProperty<Runnable> rerunProperty() {
        return rerun;
    }

    /** How to run the activity again with other parameters, or {@code null}. Read on the JavaFX Application Thread. */
    ObjectProperty<Runnable> rerunWithProperty() {
        return rerunWith;
    }

    /** How to show the settings of the tool behind the console, or {@code null}. Read on the JavaFX Application Thread. */
    ObjectProperty<Runnable> toolSettingsProperty() {
        return toolSettings;
    }

    /** The run filling the console, {@code null} when nothing runs. Read on the JavaFX Application Thread. */
    ObjectProperty<Run> runProperty() {
        return run;
    }

    /** Forgets how to run again and what runs: the console was closed. Called on the JavaFX Application Thread. */
    void release() {
        rerun.set(null);
        rerunWith.set(null);
        toolSettings.set(null);
        run.set(null);
    }

    /** {@link #attach(Appender, Runnable, Runnable, Runnable)}, with nothing to do after a delivery. */
    void attach(Appender appender, Runnable clearer, Runnable shower) {
        attach(appender, clearer, shower, () -> {
        });
    }

    /**
     * Installs the view hooks and flushes the text kept so far. Called on the FX thread. Appends
     * and clears made before this call but still on their way to the FX thread are part of what
     * is flushed here, and are not delivered a second time.
     *
     * @param appender receives the text, a stretch at a time
     * @param clearer  empties the view
     * @param shower   brings the view to the front
     * @param delivery called after each delivery - a batch of stretches, or a clear -: where the
     *                 view does once what it need not do for every stretch
     */
    void attach(Appender appender, Runnable clearer, Runnable shower, Runnable delivery) {
        lock.lock();
        try {
            this.appender = appender;
            this.clearer = clearer;
            this.shower = shower;
            this.delivery = delivery;
            cleared = false;
            delivered = dropped;
            deliveredStretch = 0;
            deliveredInStretch = 0;
            for (Piece piece : undelivered()) {
                appender.append(piece.text(), piece.kind(), piece.style(), piece.link());
            }
            delivery.run();
        } finally {
            lock.unlock();
        }
    }

    /** Removes the view hooks: the console keeps accumulating, nothing shows it. */
    void detach() {
        lock.lock();
        try {
            appender = null;
            clearer = null;
            shower = null;
            delivery = null;
        } finally {
            lock.unlock();
        }
    }
}
