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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The changes that are not committed as a patch, and a patch applied to the working tree. That
 * of a commit is {@link GitCommits#patch}.
 */
final class GitPatches {

    private GitPatches() {
    }

    /**
     * Writes to {@code file} what differs between the last commit and the files on disk, the new
     * ones as well, as a patch {@link #apply} takes. Neither the files nor what is staged
     * is touched: the new ones are told in an index of its own.
     *
     * @param named what it is of, files and folders as git names them
     * @param changed the files that changed there, each as git names it
     */
    static GitClient.Result export(Path root, List<String> named, List<String> changed, Path file) {
        Path folder = null;
        Path index = null;
        try {
            folder = Files.createTempDirectory("nbfx-git-index");
            index = folder.resolve("index");
            GitClient.Result own = GitClient.result(root, Map.of("LC_ALL", "C"), "rev-parse", "--git-path", "index");
            if (own.exitCode() != 0) {
                return own;
            }
            // Without its line end, and no more of it: a folder may be called anything.
            Path used = root.resolve(own.output().replaceFirst("\\R$", ""));
            if (Files.exists(used)) {
                Files.copy(used, index);
            }
            Map<String, String> environment = Map.of("LC_ALL", "C", "GIT_INDEX_FILE", index.toString());
            GitClient.Result staged = GitClient.stage(root, environment, changed);
            if (staged.exitCode() != 0) {
                return staged;
            }
            // Written by git itself, whatever the text of the files is in; and as it is by
            // itself, whatever the user has diffs look like.
            List<String> command = new ArrayList<>(List.of("--literal-pathspecs", "diff", "--cached", "--binary",
                    "--no-color", "--no-ext-diff", "--no-textconv", "--no-relative", "--submodule=short", "--src-prefix=a/",
                    "--dst-prefix=b/", "--output=" + file.toAbsolutePath(), "--"));
            command.addAll(named);
            return GitClient.result(root, environment, command.toArray(String[]::new));
        } catch (IOException ex) {
            return new GitClient.Result(1, ex.getMessage() == null ? ex.toString() : ex.getMessage());
        } finally {
            delete(index);
            delete(folder);
        }
    }

    private static void delete(Path path) {
        try {
            if (path != null) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ex) {
            java.util.logging.Logger.getLogger(GitPatches.class.getName()).log(java.util.logging.Level.FINE,
                    "A temporary file was not deleted", ex);
        }
    }

    /**
     * Applies the patch in {@code file} to the files of the working tree, and stages and commits
     * nothing: all of it, or nothing where a part does not fit.
     */
    static GitClient.Result apply(Path root, Path file) {
        return GitClient.result(root, Map.of("LC_ALL", "C"), "apply", "--whitespace=nowarn",
                file.toAbsolutePath().toString());
    }
}
