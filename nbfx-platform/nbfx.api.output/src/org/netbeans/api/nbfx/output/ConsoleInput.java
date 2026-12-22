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
 * Where what the user types in a console goes: the standard input of the process filling it, or
 * whatever else reads from its user. An activity that reads input gives one when its run starts,
 * with {@link ConsolePanel#startRun(Runnable, ConsoleInput)}; the Output window then lets the
 * user type and paste into the console until that run is finished.
 * <p>
 * The methods are called on the user interface thread and must not wait: an activity that is
 * not reading may not take what is written for a long time.
 *
 * @since 1.3
 */
@FunctionalInterface
public interface ConsoleInput {

    /**
     * Takes what the user entered: a line, with the line break that ends it. The Output window
     * shows the line in the console itself, as {@link OutputKind#INPUT}.
     *
     * @param text the text, never {@code null} or empty
     */
    void write(String text);

    /**
     * The user has no more input: the end of the input stream, what Ctrl+D is to a terminal.
     * The default implementation does nothing.
     */
    default void end() {
    }
}
