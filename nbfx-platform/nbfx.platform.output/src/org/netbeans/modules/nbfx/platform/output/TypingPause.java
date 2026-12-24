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

import java.util.function.IntSupplier;
import javafx.animation.PauseTransition;
import javafx.util.Duration;

/**
 * Does what typing in the field of a bar asks for - looking for it, filtering by it - at once
 * in an output of a usual length, and in a long one only when the typing pauses: every line is
 * looked at for it, on the JavaFX thread, and a key should not wait for that of the key before.
 * Used on the JavaFX Application Thread.
 */
final class TypingPause {

    /** With more lines than this, what is typed is acted on when the typing pauses. */
    static final int LONG_OUTPUT = 5_000;
    /** How long the typing has to pause, in a long output. */
    static final Duration PAUSE = Duration.millis(200);

    private final IntSupplier lines;
    private final Runnable action;
    private final PauseTransition pause = new PauseTransition(PAUSE);
    private boolean waiting;

    /**
     * @param lines  the lines the output has now
     * @param action what the typing asks for
     */
    TypingPause(IntSupplier lines, Runnable action) {
        this.lines = lines;
        this.action = action;
        pause.setOnFinished(e -> now());
    }

    /** Something was typed: acted on now, or once nothing more is for a moment. */
    void typed() {
        if (lines.getAsInt() > LONG_OUTPUT) {
            waiting = true;
            pause.playFromStart();
        } else {
            now();
        }
    }

    /** Acts now on what was typed. */
    void now() {
        cancel();
        action.run();
    }

    /** Acts now if something typed still waits: for what needs its result, as going to a match. */
    void settle() {
        if (waiting) {
            now();
        }
    }

    /** Forgets what was typed and waits: the bar is going. */
    void cancel() {
        waiting = false;
        pause.stop();
    }

    /** Whether something typed waits to be acted on. */
    boolean isWaiting() {
        return waiting;
    }
}
