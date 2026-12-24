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

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What to run as a process: its command line, where, and what it finds in its environment on
 * top of the application's own. A descriptor does not change: each {@code with} method gives
 * another one.
 *
 * @since 1.0
 */
public final class ExecutionDescriptor {

    private final List<String> commandLine;
    private final Path directory;
    private final Map<String, String> environment;
    private final boolean errorsMerged;

    private ExecutionDescriptor(List<String> commandLine, Path directory, Map<String, String> environment,
            boolean errorsMerged) {
        this.commandLine = commandLine;
        this.directory = directory;
        this.environment = environment;
        this.errorsMerged = errorsMerged;
    }

    /**
     * A process with the environment of the application, its error stream read apart from its
     * output stream.
     *
     * @param commandLine the executable and its arguments; not empty
     * @param directory   the working directory of the process
     * @throws IllegalArgumentException when {@code commandLine} is empty
     */
    public static ExecutionDescriptor of(List<String> commandLine, Path directory) {
        List<String> command = List.copyOf(commandLine);
        if (command.isEmpty()) {
            throw new IllegalArgumentException("no command");
        }
        return new ExecutionDescriptor(command, Objects.requireNonNull(directory, "directory"), Map.of(), false);
    }

    /** The executable and its arguments. */
    public List<String> commandLine() {
        return commandLine;
    }

    /** The working directory of the process. */
    public Path directory() {
        return directory;
    }

    /** The environment variables set for the process, by name, on top of those of the application. */
    public Map<String, String> environment() {
        return environment;
    }

    /**
     * Whether the process writes its errors to its output stream: they are then read with the
     * rest of its output, in the order written, and nothing comes as an error.
     */
    public boolean errorsMerged() {
        return errorsMerged;
    }

    /** This process, with {@code environment} as the variables set on top of those of the application. */
    public ExecutionDescriptor withEnvironment(Map<String, String> environment) {
        return new ExecutionDescriptor(commandLine, directory, Map.copyOf(environment), errorsMerged);
    }

    /** This process, with its errors {@linkplain #errorsMerged() written to its output stream} or not. */
    public ExecutionDescriptor withErrorsMerged(boolean errorsMerged) {
        return new ExecutionDescriptor(commandLine, directory, environment, errorsMerged);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ExecutionDescriptor that && commandLine.equals(that.commandLine)
                && directory.equals(that.directory) && environment.equals(that.environment)
                && errorsMerged == that.errorsMerged;
    }

    @Override
    public int hashCode() {
        return Objects.hash(commandLine, directory, environment, errorsMerged);
    }

    @Override
    public String toString() {
        return String.join(" ", commandLine) + " [" + directory + "]";
    }
}
