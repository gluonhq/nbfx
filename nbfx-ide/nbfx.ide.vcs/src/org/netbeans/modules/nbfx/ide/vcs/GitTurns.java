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
package org.netbeans.modules.nbfx.ide.vcs;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Whose turn it is to change a repository: git takes one command that writes at a time, and the
 * actions of the Repository Browser, of the menus and of the tool bar ({@link GitBrowserActions})
 * and those of the History ({@link GitCommitActions}) each know only of their own. Here they
 * wait for one another, off the FX thread: a Pull and a Revert Commit do not run together.
 * <p>
 * A repository is told by the real path of its working tree: reached by a link, it is the same.
 *
 * @since 1.11
 */
final class GitTurns {

    private static final Map<Path, ReentrantLock> TURNS = new ConcurrentHashMap<>();

    private GitTurns() {
    }

    /**
     * What the repository with the working tree at {@code root} is told apart by: its real path,
     * or, when the disk does not give it, the path as it is written, in full.
     */
    static Path key(Path root) {
        try {
            return root.toRealPath();
        } catch (IOException | RuntimeException notThere) {
            return root.toAbsolutePath().normalize();
        }
    }

    /**
     * Runs {@code command} when no other is run here for the repository at {@code root}, and
     * waits until then. Not on the FX thread.
     */
    static <T> T inTurn(Path root, Supplier<T> command) {
        ReentrantLock turn = TURNS.computeIfAbsent(key(root), path -> new ReentrantLock());
        turn.lock();
        try {
            return command.get();
        } finally {
            turn.unlock();
        }
    }
}
