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
package org.netbeans.modules.nbfx.project.ui.api;

/**
 * Where what the user types in the output of a build goes: the standard input of what the build
 * runs. A build that reads input gives one with
 * {@link BuildProgress#start(String, Runnable, BuildInput)}; like {@link BuildOutput}, it keeps
 * the build executors from depending on the output module.
 * <p>
 * The methods are called on the user interface thread and must not wait.
 *
 * @since 1.2
 */
@FunctionalInterface
public interface BuildInput {

    /**
     * Takes what the user entered: a line, with the line break that ends it.
     *
     * @param text the text, never {@code null} or empty
     */
    void write(String text);

    /** The user has no more input: the end of the input stream. The default implementation does nothing. */
    default void end() {
    }
}
