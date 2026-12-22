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

import java.nio.file.Path;
import java.util.List;

/**
 * Service provider interface for the build/run commands of a project type, mirroring the original
 * {@code org.netbeans.spi.project.ActionProvider}: a project type declares the commands it supports
 * and how to run them, instead of the build runner hard-coding the tool.
 *
 * <p>Register implementations with {@code @ServiceProvider(service = BuildActionProvider.class)}.
 * The {@code projectTypeId} matches the id of the project's {@link ProjectKindProvider}.</p>
 *
 * @since 1.0
 */
public interface BuildActionProvider {

    /** The project-kind id this provider serves (see {@link ProjectKindProvider#id()}). */
    String projectTypeId();

    /**
     * The commands this provider supports, from the constants in {@link BuildCommands}. Mirrors
     * {@code ActionProvider.getSupportedActions()}.
     */
    String[] getSupportedActions();

    /**
     * Whether {@code command} can be invoked. Mirrors {@code ActionProvider.isActionEnabled()};
     * defaults to {@code true} for any supported command.
     */
    default boolean isActionEnabled(String command) {
        return true;
    }

    /**
     * The command line to run {@code command} in {@code dir}, or {@code null} when this provider does
     * not support it. Used as the fallback when {@link #start} returns {@code null}.
     */
    List<String> commandLine(Path dir, String command);

    /**
     * Starts {@code command} in-process, streaming output to {@code output} and reporting progress to
     * {@code progress}. Returns a handle to cancel the running build, or {@code null} to fall back to
     * {@link #commandLine(Path, String)} (the CLI runner).
     */
    default BuildExecution start(Path dir, String command, BuildOutput output, BuildProgress progress) {
        return null;
    }

    /**
     * What a line the tool of {@link #commandLine} wrote to its output stream is, so the CLI runner
     * can show it in its colour: the tool's own way of naming a step or reporting its result. The
     * lines of the error stream are errors without asking. Defaults to
     * {@link BuildOutput.Kind#NORMAL}. Called on the thread reading the process.
     *
     * @param line a line of the tool's output, without its line break and without the escape
     *             sequences of a tool that colours its output
     * @return the kind of the line, never {@code null}
     * @since 1.1
     */
    default BuildOutput.Kind lineKind(String line) {
        return BuildOutput.Kind.NORMAL;
    }
}
