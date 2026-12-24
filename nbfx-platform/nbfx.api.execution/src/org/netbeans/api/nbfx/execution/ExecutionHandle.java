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
package org.netbeans.api.nbfx.execution;

import java.util.function.IntConsumer;

/**
 * A process started by the {@link ExecutionService}: to write to it, to stop it and to learn
 * how it ended. The methods can be called from any thread.
 * <p>
 * A process has ended, for its handle, once it exited and all it wrote was given to the
 * {@link ExecutionOutput} it was started with: nothing of its output comes after its end.
 *
 * @since 1.0
 */
public interface ExecutionHandle {

    /** The identifier the system gives the process. */
    long pid();

    /** Whether the process has not ended yet. */
    boolean isRunning();

    /**
     * Writes {@code text} to the standard input of the process, in the encoding a process of
     * this system reads its input in. It does not wait for the process, which may not be
     * reading: the text is written in the background, in the order of the calls, and is lost
     * when the process ends or closes its input before reading it.
     */
    void write(String text);

    /** Closes the standard input of the process, after what was written: what reads it is at its end. */
    void closeInput();

    /**
     * Stops the process and the processes it started - a build tool starts the compiler, the
     * tests, the application. It asks them to end and does not wait for it; a process that has
     * ended is left alone.
     */
    void stop();

    /**
     * Waits for the process to end.
     *
     * @return its exit value
     * @throws InterruptedException when the thread is interrupted while waiting; the process goes on
     */
    int waitFor() throws InterruptedException;

    /**
     * Calls {@code listener} with the exit value of the process once it has ended: on a thread
     * of the service, or at once on this thread when it ended already.
     */
    void onExit(IntConsumer listener);
}
