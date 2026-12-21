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
import java.util.function.UnaryOperator;
import org.openide.util.RequestProcessor;

/**
 * Whose turn it is to change a repository: git takes one command that writes at a time, and the
 * actions of the Repository Browser, of the menus and of the tool bar ({@link GitBrowserActions})
 * and those of the History ({@link GitCommitActions}) each know only of their own. Here they
 * have one queue for each repository, off the FX thread: a Pull and a Revert Commit do not run
 * together, each runs in the order it was asked for, and those of another repository do not
 * wait for them. What only reads - the status, the history, what a repository is in the middle
 * of - is not queued: it may see a repository half way through a command, and is read again
 * when that ends.
 * <p>
 * A repository is told by the real path of its working tree: reached by a link, it is the same.
 * The disk is asked for it off the FX thread, as the action is queued.
 *
 * @since 1.11
 */
final class GitTurns {

    /** Finds the queue of each action, in the order they were asked for: quick, and for all repositories. */
    private static final RequestProcessor ASKED = new RequestProcessor("nbfx-git-turns", 1);
    /**
     * The actions of each repository, by its real path, one after the other. One for each
     * repository worked on, as the browser had them before: its thread ends when it is idle.
     */
    private static final Map<Path, RequestProcessor> QUEUES = new ConcurrentHashMap<>();
    /** Asks the disk where a path leads, {@code null} when it does not say; or what a test has in its place. */
    static volatile UnaryOperator<Path> real = GitTurns::realPath;

    private GitTurns() {
    }

    private static Path realPath(Path root) {
        try {
            return root.toRealPath();
        } catch (IOException | RuntimeException notThere) {
            return null;
        }
    }

    /**
     * What the repository with the working tree at {@code root} is told apart by: its real path,
     * or, when the disk does not give it, the path as it is written, in full. Asks the disk: not
     * for the FX thread. Whatever asking fails with, there is a key: an action that is asked for
     * is queued, and who waits for it is not left waiting.
     */
    static Path key(Path root) {
        Path led;
        try {
            led = real.apply(root);
        } catch (RuntimeException | Error failed) {
            led = null;
        }
        try {
            return led != null ? led : root.toAbsolutePath().normalize();
        } catch (RuntimeException | Error failed) {
            return root;
        }
    }

    /**
     * Runs {@code action} off the FX thread, after those asked for before it for the repository
     * at {@code root}, and beside those of other repositories. From any thread: nothing is asked
     * of the disk on the one that calls.
     */
    static void post(Path root, Runnable action) {
        ASKED.post(() -> QUEUES.computeIfAbsent(key(root),
                led -> new RequestProcessor("nbfx-git-actions " + led.getFileName(), 1)).post(action));
    }
}
