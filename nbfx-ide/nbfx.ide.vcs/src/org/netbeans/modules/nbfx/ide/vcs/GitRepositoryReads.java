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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javafx.application.Platform;
import org.openide.util.RequestProcessor;

/**
 * The reads of a repository that the Git menus and the Git tool bar share: what branch is checked
 * out, what it tracks and what remotes there are, for the entries to be told apart by and for the
 * actions to be done with. A repository is read off the FX thread, and whoever asks for one that
 * is waiting to be read shares that read; two repositories are read side by side. What was last
 * read of a repository is kept, to show until it is read again.
 *
 * @since 1.7
 */
final class GitRepositoryReads {

    /** What reads a repository: git, or a test. */
    @FunctionalInterface
    interface Reader {

        GitRepositoryInfo read(Path root) throws IOException;
    }

    private static final GitRepositoryReads DEFAULT = new GitRepositoryReads(GitRefs::read);
    /** Few: a read is four short commands, and no more than a repository or two are asked about at once. */
    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-reads", 2);

    private final Reader reader;
    private final Map<Path, GitRepositoryInfo> last = new ConcurrentHashMap<>();
    /** Who waits for the read of a repository that has not started. */
    private final Map<Path, List<Ask>> waiting = new HashMap<>();

    private record Ask(Consumer<GitRepositoryInfo> then, Consumer<Exception> failed) {
    }

    GitRepositoryReads(Reader reader) {
        this.reader = reader;
    }

    static GitRepositoryReads getDefault() {
        return DEFAULT;
    }

    /** What was last read of the repository in {@code root}, or {@code null}: not read, or not to be read. */
    GitRepositoryInfo last(Path root) {
        return root == null ? null : last.get(root);
    }

    /**
     * Reads the repository in {@code root}, off the FX thread, and tells it on that thread:
     * {@code then} what was read, or {@code failed} why it was not. Asked while a read of that
     * repository waits to start, it is told by that one; asked once it started, by one more, as
     * what is asked for may be what changed meanwhile. Callable from any thread.
     */
    void read(Path root, Consumer<GitRepositoryInfo> then, Consumer<Exception> failed) {
        Ask ask = new Ask(then, failed);
        synchronized (waiting) {
            List<Ask> asks = waiting.get(root);
            if (asks != null) {
                asks.add(ask);
                return;
            }
            asks = new ArrayList<>();
            asks.add(ask);
            waiting.put(root, asks);
        }
        RP.post(() -> readNow(root));
    }

    private void readNow(Path root) {
        List<Ask> asks;
        synchronized (waiting) {
            asks = waiting.remove(root);
        }
        try {
            GitRepositoryInfo read = reader.read(root);
            last.put(root, read);
            Platform.runLater(() -> asks.forEach(ask -> ask.then().accept(read)));
        } catch (IOException | RuntimeException ex) {
            // No repository any more, or not one git reads: nothing is known of it.
            last.remove(root);
            Platform.runLater(() -> asks.forEach(ask -> ask.failed().accept(ex)));
        }
    }
}
