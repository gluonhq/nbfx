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

import java.io.IOException;

/**
 * Starts processes: the service a build, a run or a debug session launches its tool or its
 * program with, found in the global Lookup. It reads what the process writes for as long as it
 * runs - a process whose output nobody reads stops once the buffer of the system is full -
 * and gives it, as text, to the {@link ExecutionOutput} of the caller.
 * <p>
 * The process has pipes for its streams and no terminal: a program that asks whether it writes
 * to one is told it does not.
 *
 * @since 1.0
 */
public interface ExecutionService {

    /**
     * Starts the process {@code descriptor} describes. It can be called from any thread, and
     * does not wait for the process.
     *
     * @param output takes what the process writes, on threads of the service
     * @return the running process
     * @throws IOException when the process cannot be started: no such executable or directory
     */
    ExecutionHandle start(ExecutionDescriptor descriptor, ExecutionOutput output) throws IOException;
}
