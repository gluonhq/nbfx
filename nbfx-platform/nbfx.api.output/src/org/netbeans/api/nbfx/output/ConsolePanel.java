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

/**
 * A named output console: the text of a build, a run, a test or any other streaming activity, and
 * what the Output window can do about that activity - run it again, stop it. Every method is safe
 * to call from any thread.
 *
 * @since 1.0
 */
public interface ConsolePanel {

    /** The console's name, shown on its tab. */
    String getName();

    /** Appends {@code text} to the console as {@link OutputKind#NORMAL}. */
    void append(String text);

    /**
     * Appends {@code text} as {@code kind}, which gives it its colour. The default implementation
     * appends it as plain text.
     *
     * @param text the text to append
     * @param kind what the text is; {@code null} is {@link OutputKind#NORMAL}
     * @since 1.1
     */
    default void append(String text, OutputKind kind) {
        append(text);
    }

    /**
     * Appends {@code text} as {@code kind}, as a link: the Output window draws it as one and
     * {@linkplain OutputLink#open() opens} it when the user follows it. A link is text of one
     * line; what is around it on its line is appended before and after it, by other calls. The
     * default implementation appends the text without the link.
     *
     * @param text the text to append
     * @param kind what the text is; {@code null} is {@link OutputKind#NORMAL}
     * @param link what the text leads to; {@code null} for text that leads nowhere
     * @since 1.2
     */
    default void append(String text, OutputKind kind, OutputLink link) {
        append(text, kind);
    }

    /**
     * A writer onto this console, for what prints to a writer and not to a console: its text is
     * appended as {@link OutputKind#NORMAL}. Each call gives a new writer.
     *
     * @return the writer, never {@code null}
     * @since 1.5
     */
    default OutputWriter writer() {
        return writer(OutputKind.NORMAL);
    }

    /**
     * A writer onto this console whose text is appended as {@code kind}: one for the output of
     * an activity and one, of {@link OutputKind#ERROR}, for its errors. Each call gives a new
     * writer, and the writers of a console can be used at once.
     *
     * @param kind what the text of the writer is; {@code null} is {@link OutputKind#NORMAL}
     * @return the writer, never {@code null}
     * @since 1.5
     */
    default OutputWriter writer(OutputKind kind) {
        return new OutputWriter(this, kind);
    }

    /** Clears the console. */
    void clear();

    /** Brings the Output window on screen with this console in front. */
    void show();

    /**
     * The text accumulated so far. A console may keep only the last lines of a long output, as
     * many as its window is set to: the text is then those lines.
     *
     * @return the console text, never {@code null}
     */
    String text();

    /**
     * Tells the Output window how to run again what fills this console: its <em>Re-run</em> action
     * calls {@code rerun} on the user interface thread, and is disabled without one or while a
     * {@linkplain #startRun run} is going on. The console keeps {@code rerun} until it is replaced
     * or the console is closed, so it should hold what names the activity - a folder, a command -
     * and not the objects of a project, which it would keep alive.
     *
     * @param rerun starts the activity again, or {@code null} when it cannot be
     */
    void setRerun(Runnable rerun);

    /**
     * Tells the Output window how to run again what fills this console with other parameters: its
     * <em>Re-run with Different Parameters</em> action calls {@code rerunWith} on the user
     * interface thread - it asks the user for them, in the way of the tool behind the console,
     * and starts the activity -, and is disabled without one or while a {@linkplain #startRun run}
     * is going on. Kept as {@link #setRerun} keeps its action, so it should hold no more.
     * <p>
     * The default implementation does nothing: a console without the action.
     *
     * @param rerunWith asks for the parameters and starts the activity, or {@code null} when it
     *                  cannot be
     * @since 1.4
     */
    default void setRerunWith(Runnable rerunWith) {
    }

    /**
     * Tells the Output window how to show the settings of the tool behind this console - the
     * build tool of the build that fills it -: its <em>Build Tool Settings</em> action calls
     * {@code settings} on the user interface thread, and is disabled without one. Kept as
     * {@link #setRerun} keeps its action, so it should hold no more.
     * <p>
     * The default implementation does nothing: a console without the action.
     *
     * @param settings shows the settings of the tool, or {@code null} when it has none
     * @since 1.4
     */
    default void setToolSettings(Runnable settings) {
    }

    /**
     * Tells the Output window that an activity started filling this console and how to stop it:
     * its <em>Stop</em> action calls {@code stop} on the user interface thread until the returned
     * run is {@linkplain ConsoleRun#finish() finished}. A run starting while another is going on
     * takes its place; the earlier one finishing later changes nothing.
     *
     * @param stop stops the activity; {@code null} for an activity that cannot be stopped
     * @return the run, to finish when the activity ends
     */
    ConsoleRun startRun(Runnable stop);

    /**
     * {@link #startRun(Runnable)}, for an activity that reads what its user types: until the
     * returned run is finished, the Output window lets the user type and paste into this
     * console, and gives {@code input} each line entered. The default implementation starts the
     * run without input.
     *
     * @param stop  stops the activity; {@code null} for an activity that cannot be stopped
     * @param input takes what the user enters; {@code null} for an activity that reads nothing
     * @return the run, to finish when the activity ends
     * @since 1.3
     */
    default ConsoleRun startRun(Runnable stop, ConsoleInput input) {
        return startRun(stop);
    }
}
