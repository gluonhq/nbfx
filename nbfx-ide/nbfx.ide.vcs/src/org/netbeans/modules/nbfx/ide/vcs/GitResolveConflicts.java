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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.Node;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.modules.nbfx.ide.diff.MergeChoice;
import org.netbeans.modules.nbfx.ide.diff.MergeRange;
import org.netbeans.modules.nbfx.ide.diff.MergeSource;
import org.netbeans.modules.nbfx.ide.diff.MergeView;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsFileStatus;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Resolve Conflicts, as in NetBeans: the merge editor on a file git could not merge - its two
 * sides and the result ({@link MergeView}), read from the file as git left it
 * ({@link GitConflicts}). Saving writes the result as the file, and once no conflict is left
 * the file is added, which is how git is told that it is resolved; saved half way, it stays in
 * conflict with those that are left.
 * <p>
 * The file is read from disk: one that is being edited and is not saved is saved first by the
 * user, who is told so. One with no conflict marked in its text - resolved by hand, or in
 * conflict in another way: deleted on a side - has nothing to show, and that is said too.
 *
 * @since 1.13
 */
final class GitResolveConflicts {

    private static final RequestProcessor RP = new RequestProcessor("nbfx-git-conflicts", 1);

    private GitResolveConflicts() {
    }

    /**
     * Whether {@code file} is a file in conflict, as its repository was last read: what Resolve
     * Conflicts is enabled by. Answers at once; of a repository not read yet, that it is not.
     */
    static boolean inConflict(FileObject file) {
        File onDisk = file == null || !file.isData() ? null : FileUtil.toFile(file);
        return onDisk != null && GitStatusCache.getDefault().statusOf(onDisk.toPath())
                .map(VcsFileStatus::conflicted).orElse(false);
    }

    /** As {@link #open(FileObject, Path)}, of a file whose working tree is not known here. */
    static void open(FileObject file) {
        open(file, null);
    }

    /**
     * Opens the merge editor on {@code file}, or says why not. The conflicts are read from the
     * file: one with edits that are not saved is asked to be saved first, as before any other
     * action of git on it, and nothing is opened unless it is. Must run on the JavaFX
     * Application Thread.
     *
     * @param root the root of the working tree of the file, or {@code null} where it is not
     *        known: a file that is not saved is then only said to be
     */
    static void open(FileObject file, Path root) {
        File onDisk = file == null || !file.isData() ? null : FileUtil.toFile(file);
        if (onDisk == null) {
            return;
        }
        if (root != null) {
            // Through the repository: by whatever path the file was opened, and typed in a diff too.
            if (!GitUnsaved.saved(message("Git.resolve.menu"), "Git.unsaved.resolve", root, List.of(onDisk.toPath()),
                    (title, why) -> say("Git.resolve.failed", file.getNameExt(), why))) {
                return;
            }
        } else {
            OpenSources sources = Lookup.getDefault().lookup(OpenSources.class);
            if (sources != null && sources.modifiedFiles().contains(file)) {
                say("Git.resolve.unsaved", file.getNameExt());
                return;
            }
        }
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        Node icon = content != null && content.opensDocuments() ? GitIcons.view(GitIcons.RESOLVE_CONFLICTS) : null;
        RP.post(() -> {
            Source source;
            try {
                source = read(file, onDisk);
            } catch (IOException | RuntimeException ex) {
                say("Git.resolve.failed", file.getNameExt(), ex.getMessage() == null ? ex.toString() : ex.getMessage());
                return;
            }
            if (source == null) {
                String none = NbBundle.getMessage(GitResolveConflicts.class, "Git.resolve.none", file.getNameExt());
                say("Git.resolve.none", file.getNameExt());
                // A merge of it that is open shows conflicts the file has no more: told so.
                Platform.runLater(() -> MergeView.over(onDisk.toPath(), none));
                return;
            }
            Platform.runLater(() -> {
                if (!MergeView.open(onDisk.toPath(), file.getNameExt(), icon, source)) {
                    say("Git.resolve.failed", file.getNameExt(), message("Git.resolve.noArea"));
                }
            });
        });
    }

    /**
     * The merge of {@code file} as it is on disk, or {@code null} when no conflict is marked in
     * it. Reads the disk: not for the FX thread.
     *
     * @throws IOException when it is in no working tree, or is no text that can be read
     */
    static Source read(FileObject file, File onDisk) throws IOException {
        GitHistoryView.Scope scope = GitHistoryView.scopeOf(onDisk, null);
        if (scope == null) {
            throw new IOException(message("Git.resolve.noRepository"));
        }
        Charset charset = GitDiff.workingCharset(onDisk.toPath());
        String text = text(onDisk, charset);
        GitConflicts.Parsed parsed = GitConflicts.parse(text);
        return parsed.conflicts().isEmpty() ? null : new Source(file, onDisk, scope.root(), scope.path(), charset, parsed, text);
    }

    private static String text(File onDisk, Charset charset) throws IOException {
        GitContent content = GitContentReader.workingTree(onDisk.toPath(), charset, GitDiff.MOST_BYTES);
        if (content instanceof GitContent.Text read) {
            return read.text();
        }
        // Each for what it is: who reads it knows what to do about it.
        throw new IOException(switch (content) {
            case GitContent.Failed failed -> failed.message();
            case GitContent.TooLarge large -> NbBundle.getMessage(GitResolveConflicts.class, "Git.resolve.tooLarge",
                    large.limit() / (1024 * 1024));
            case GitContent.Missing missing -> message("Git.resolve.missing");
            case GitContent.Binary binary -> message("Git.resolve.binary");
            case GitContent.Malformed malformed -> NbBundle.getMessage(GitResolveConflicts.class,
                    "Git.resolve.malformed", malformed.charset());
            default -> message("Git.resolve.noText");
        });
    }

    /** A file in conflict, as the merge editor asks of it. */
    static final class Source implements MergeSource {

        private final FileObject file;
        private final File onDisk;
        private final Path root;
        private final String path;
        private final Charset charset;
        private final GitConflicts.Parsed parsed;
        /** The file as it was read or written last: what it is on disk, unless changed elsewhere since. */
        private String known;

        Source(FileObject file, File onDisk, Path root, String path, Charset charset, GitConflicts.Parsed parsed,
                String text) {
            this.file = file;
            this.onDisk = onDisk;
            this.root = root;
            this.path = path;
            this.charset = charset;
            this.parsed = parsed;
            this.known = text;
        }

        @Override
        public String fileName() {
            return file.getNameExt();
        }

        /** As git calls this side in the file - {@code HEAD}, as a rule - or what it is where it does not say. */
        @Override
        public String leftTitle() {
            String name = parsed.conflicts().getFirst().oursName();
            return name.isEmpty() ? message("Git.resolve.ours") : name;
        }

        @Override
        public String rightTitle() {
            String name = parsed.conflicts().getFirst().theirsName();
            return name.isEmpty() ? message("Git.resolve.theirs") : name;
        }

        @Override
        public String left() {
            return parsed.ours();
        }

        @Override
        public String right() {
            return parsed.theirs();
        }

        @Override
        public List<MergeRange> leftRanges() {
            return ranges(parsed.oursRanges());
        }

        @Override
        public List<MergeRange> rightRanges() {
            return ranges(parsed.theirsRanges());
        }

        @Override
        public String result(List<MergeChoice> choices) {
            return parsed.resolved(takes(choices));
        }

        @Override
        public List<MergeRange> resultRanges(List<MergeChoice> choices) {
            return ranges(parsed.resolvedRanges(takes(choices)));
        }

        /**
         * Writes {@code result} as the file, and with no conflict left has git add it, after
         * what its repository was asked before. Not over a file that was changed elsewhere since
         * it was read: what was written there would be lost unsaid.
         */
        @Override
        public void save(String result, boolean resolved, Consumer<String> later) throws IOException {
            if (!text(onDisk, charset).equals(known)) {
                throw new IOException(NbBundle.getMessage(GitResolveConflicts.class, "Git.resolve.changed",
                        file.getNameExt()));
            }
            // Through the file object: its editors are told, and show it as it is now.
            try (OutputStream out = file.getOutputStream()) {
                out.write(result.getBytes(charset));
            }
            known = result;
            GitTurns.post(root, () -> {
                try {
                    if (resolved) {
                        GitClient.Result added = GitClient.result(root, Map.of(), "--literal-pathspecs", "add", "--",
                                path);
                        if (added.exitCode() != 0) {
                            // Written, and not marked as resolved: said as that, where it was saved from too.
                            String why = NbBundle.getMessage(GitResolveConflicts.class, "Git.resolve.notAdded",
                                    file.getNameExt(), added.output().strip());
                            sayText(why);
                            later.accept(why);
                        }
                    }
                } finally {
                    // In conflict no more, or changed all the same: what marks the file is told,
                    // whatever became of telling who saved it.
                    GitStatusCache.getDefault().refresh(root);
                }
            });
        }

        @Override
        public FileObject subject() {
            return file;
        }

        /** Whether the file is, as {@code newer} read it, what this read or wrote last. */
        @Override
        public boolean upToDateWith(MergeSource newer) {
            return newer instanceof Source other && other.known.equals(known);
        }

        private static List<MergeRange> ranges(List<GitConflicts.Range> ranges) {
            return ranges.stream().map(range -> new MergeRange(range.line(), range.lines())).toList();
        }

        private static List<GitConflicts.Take> takes(List<MergeChoice> choices) {
            return choices.stream().map(choice -> switch (choice) {
                case NONE -> GitConflicts.Take.NONE;
                case LEFT -> GitConflicts.Take.OURS;
                case RIGHT -> GitConflicts.Take.THEIRS;
                case BOTH -> GitConflicts.Take.BOTH;
                case BOTH_RIGHT_FIRST -> GitConflicts.Take.BOTH_THEIRS_FIRST;
            }).toList();
        }
    }

    private static void say(String key, Object... told) {
        sayText(NbBundle.getMessage(GitResolveConflicts.class, key, told));
    }

    private static void sayText(String text) {
        StatusMessageService status = Lookup.getDefault().lookup(StatusMessageService.class);
        if (status != null) {
            status.setMessage(text);
        }
    }

    private static String message(String key) {
        return NbBundle.getMessage(GitResolveConflicts.class, key);
    }
}
