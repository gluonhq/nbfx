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
package org.netbeans.api.nbfx.terminal;

import java.nio.file.Path;

/**
 * The terminals of the application, found in the global Lookup: a command line in a folder,
 * inside the application. An application without the service has no terminals; one with it may
 * still have none on a system where it cannot open them, and {@linkplain #isSupported() says so}.
 * <p>
 * Every method is safe to call from any thread, and none waits.
 *
 * @since 1.0
 */
public interface TerminalService {

    /**
     * Whether the application has terminals on this system. Where it has none,
     * {@link #open(Path)} does nothing: a caller with another way - the terminal of the system -
     * takes it.
     */
    boolean isSupported();

    /**
     * Opens a new terminal in {@code directory}, with the shell of the user, and brings it to
     * the front with the keyboard in it. Every call opens another terminal: those open already
     * stay as they are.
     *
     * @param directory the folder the shell starts in; one that is not a folder gives the home
     *                  folder of the user
     * @throws NullPointerException when {@code directory} is {@code null}
     */
    void open(Path directory);
}
