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
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import javafx.scene.Node;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.FileIconProvider;
import org.netbeans.modules.nbfx.ide.diff.DiffEntry;
import org.netbeans.modules.nbfx.ide.diff.DiffMode;
import org.netbeans.modules.nbfx.ide.diff.DiffPair;
import org.netbeans.modules.nbfx.ide.diff.DiffProvider;
import org.netbeans.modules.nbfx.ide.diff.DiffSource;
import org.netbeans.modules.nbfx.ide.diff.DiffView;
import org.netbeans.modules.nbfx.ide.vcs.model.VcsChangeKind;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * Git &#9656; Diff &#9656; Diff To Tracked and Diff To...: what differs between a revision - the
 * branch that the one checked out tracks, or one that is asked for - and the working tree, in a
 * file or in the files of a folder. The revision is on the left, as the commit it named when the
 * diff was opened; the file on disk is on the right, to edit there, as in {@link GitDiff}.
 * <p>
 * The files are those git keeps, in the commit or now, and those that are new and not added yet,
 * but for what is ignored. A file that was moved is one file, compared with what it was where it
 * was: once git keeps it where it is, as it tells one that is not added by its name. The diff is not
 * opened again with the next session: what its revision names may be another commit by then.
 *
 * @since 1.2
 */
final class GitRevisionDiff {

    /**
     * A file that differs.
     *
     * @param path its path in the repository, with {@code /} between its folders
     * @param kind how the working tree has it changed from the revision
     */
    record Change(String path, VcsChangeKind kind) {
    }

    /**
     * A file a diff shows.
     *
     * @param from where the revision has it: {@code path}, or where it was moved from
     */
    record Listed(String path, String from, VcsChangeKind kind) {
    }

    private GitRevisionDiff() {
    }

    /**
     * What the diff of the folder or the file at {@code scope} - empty for the root - lists
     * between the commit {@code id} and the working tree, by path: what {@link #changes} tells,
     * a file that was moved as one, and those git does not keep yet. One moved out of the folder
     * is of it too, as in {@link GitDiff#changedWithin}.
     *
     * @throws IOException with what git said, when it failed
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static List<Listed> listed(Path root, String id, String scope, BooleanSupplier cancelled) throws IOException {
        // Of the whole tree: told of the folder alone, git has a file moved into it as a new one.
        String[] fields = said(root, cancelled, "diff", "--name-status", "-z", "--find-renames", id, "--");
        Map<String, Listed> files = new TreeMap<>();
        Set<String> movedFrom = new HashSet<>();
        for (int i = 0; i + 1 < fields.length; i += 2) {
            // The two paths of one that was moved: where it was, and where it is.
            String letter = fields[i];
            boolean moved = letter.startsWith("R");
            String from = fields[i + 1];
            String path = moved ? fields[++i + 1] : from;
            if (within(path, scope) || moved && within(from, scope)) {
                files.put(path, new Listed(path, from, moved ? VcsChangeKind.RENAMED : kind(letter)));
            }
            if (moved) {
                movedFrom.add(from);
            }
        }
        for (String path : scope.isEmpty() ? said(root, cancelled, "ls-files", "--others", "--exclude-standard", "-z")
                : said(root, cancelled, "ls-files", "--others", "--exclude-standard", "-z", "--", scope)) {
            // Not a repository in this one, which is told as a folder.
            if (!path.isEmpty() && !path.endsWith("/")) {
                // In the revision, and taken out of the index since: there still, and not gone.
                boolean kept = files.containsKey(path) || movedFrom.contains(path);
                files.put(path, new Listed(path, path, kept ? VcsChangeKind.MODIFIED : VcsChangeKind.UNTRACKED));
            }
        }
        return List.copyOf(files.values());
    }

    private static boolean within(String path, String scope) {
        return scope.isEmpty() || path.equals(scope) || path.startsWith(scope + "/");
    }

    /** What git says, a field for each NUL. */
    private static String[] said(Path root, BooleanSupplier cancelled, String... args) throws IOException {
        List<String> literal = new ArrayList<>(List.of("--literal-pathspecs"));
        literal.addAll(List.of(args));
        GitClient.Result said = git(root, cancelled, literal.toArray(String[]::new));
        if (said.exitCode() != 0) {
            throw new IOException(said.output().strip());
        }
        return said.output().split("\0");
    }

    /**
     * The id of the commit {@code revision} names, as the output of a command that succeeded; of
     * what names none, or could be taken for an option, a failure that says so.
     */
    static GitClient.Result resolve(Path root, String revision) {
        return resolve(root, revision, () -> false);
    }

    /**
     * As {@link #resolve(Path, String)}, given up when {@code cancelled} says it is no longer wanted.
     *
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static GitClient.Result resolve(Path root, String revision, BooleanSupplier cancelled) {
        if (!GitRevert.valid(revision)) {
            return new GitClient.Result(1, NbBundle.getMessage(GitRevisionDiff.class, "Git.checkout.invalid",
                    revision == null ? "" : revision.strip()));
        }
        GitClient.Result id = git(root, cancelled, "rev-parse", "--quiet", "--verify",
                revision.strip() + "^{commit}");
        return id.exitCode() == 0 ? new GitClient.Result(0, id.output().strip())
                : new GitClient.Result(1, NbBundle.getMessage(GitRevisionDiff.class, "Git.checkout.invalid",
                        revision.strip()));
    }

    /**
     * Opens the diff of the file or the folder at {@code path} of the repository at {@code root}
     * between the commit {@code id} and the working tree. Must run on the FX thread.
     *
     * @param single whether it is of one file
     * @param name the name in the title of the tab
     * @param revision the commit as it was asked for: a branch, a tag, or what else named it
     * @param id the id of that commit
     * @return whether it was opened: not where there is no editor area to open it in
     */
    static boolean open(Path root, String path, boolean single, String name, String revision, String id) {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        Node icon = content != null && content.opensDocuments() ? GitIcons.view(GitIcons.DIFF) : null;
        // Another diff than that of the same file with the last commit, and than that with another revision.
        return DiffView.open(List.of(root.resolve(path), id),
                NbBundle.getMessage(GitRevisionDiff.class, "Git.diff.to.name", name, revision), icon,
                new Provider(root, path, single, revision, id), null, null);
    }

    /**
     * The files git keeps that differ between the commit {@code id} and the working tree, in the
     * folder at {@code scope} - empty for the root - or the file there, by path. With {@code null}
     * for the commit, those that differ between the index and the working tree.
     *
     * @throws IOException with what git said, when it failed
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static List<Change> changes(Path root, String id, String scope, BooleanSupplier cancelled) throws IOException {
        List<String> args = new ArrayList<>(List.of("--literal-pathspecs", "diff", "--name-status", "-z",
                "--no-renames"));
        if (id != null) {
            args.add(id);
        }
        args.add("--");
        if (!scope.isEmpty()) {
            args.add(scope);
        }
        GitClient.Result said = git(root, cancelled, args.toArray(String[]::new));
        if (said.exitCode() != 0) {
            throw new IOException(said.output().strip());
        }
        // A letter and a path, each ended by a NUL.
        String[] fields = said.output().split("\0");
        List<Change> changes = new ArrayList<>();
        for (int i = 0; i + 1 < fields.length; i += 2) {
            changes.add(new Change(fields[i + 1], kind(fields[i])));
        }
        changes.sort(Comparator.comparing(Change::path));
        return changes;
    }

    private static VcsChangeKind kind(String letter) {
        return switch (letter.isEmpty() ? ' ' : letter.charAt(0)) {
            case 'A' -> VcsChangeKind.ADDED;
            case 'D' -> VcsChangeKind.DELETED;
            case 'T' -> VcsChangeKind.TYPE_CHANGED;
            case 'U' -> VcsChangeKind.CONFLICTED;
            default -> VcsChangeKind.MODIFIED;
        };
    }

    /**
     * Reads the two sides of the file at {@code path}: as the commit {@code id} has it, headed by
     * {@code revision}, and as it is on disk. Reads the disk and runs git: not for the FX thread.
     *
     * @param added whether the commit is known to have none of it
     * @throws CancellationException when {@code cancelled} answered {@code true}
     */
    static DiffPair pair(Path root, String path, String revision, String id, boolean added,
            BooleanSupplier cancelled) {
        return pair(root, path, path, revision, id, added, cancelled);
    }

    /** As the other, of a file that the commit has at {@code committed}. */
    private static DiffPair pair(Path root, String path, String committed, String revision, String id, boolean added,
            BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        String name = path.substring(path.lastIndexOf('/') + 1);
        Charset working = GitDiff.workingCharset(root.resolve(path));
        GitContent from = added ? new GitContent.Missing() : GitContentReader.revision(root, id, committed,
                GitClient.storedCharset(root, committed, working, id, cancelled), GitDiff.MOST_BYTES, cancelled);
        GitContent to = GitContentReader.workingTree(root.resolve(path), working, GitDiff.MOST_BYTES, cancelled);
        DiffSource left = GitDiff.source(revision, name, from).withPath(committed);
        DiffSource right = GitDiff.workingTree(NbBundle.getMessage(GitRevisionDiff.class, "Git.diff.workingTree"),
                root, name, path, to);
        return new DiffPair(left, right, GitDiff.modeNote(root, from, to, true, cancelled));
    }

    private static GitClient.Result git(Path root, BooleanSupplier cancelled, String... args) {
        return GitClient.result(root, Map.of("LC_ALL", "C"), cancelled, args);
    }

    /** What the diff tab of one file, or of a folder, shows against a revision. */
    static final class Provider implements DiffProvider {

        private final Path root;
        private final String scope;
        private final boolean single;
        private final String revision;
        private final String id;

        Provider(Path root, String scope, boolean single, String revision, String id) {
            this.root = root;
            this.scope = scope;
            this.single = single;
            this.revision = revision;
            this.id = id;
        }

        /** One way to compare: the revision with the working tree. */
        @Override
        public List<DiffMode> modes() {
            return List.of();
        }

        @Override
        public boolean listed() {
            return !single;
        }

        @Override
        public FileObject subject() {
            return VcsSubjects.nearest(root, scope);
        }

        @Override
        public List<DiffEntry> entries(DiffMode chosen, BooleanSupplier cancelled) throws IOException {
            List<Listed> files = GitRevisionDiff.listed(root, id, scope, cancelled);
            if (single) {
                // The file asked for, changed or not: the same on both sides then.
                // One that was moved from there is gone from there.
                return List.of(entry(files.stream().filter(file -> file.path().equals(scope)).findFirst()
                        .orElse(new Listed(scope, scope, files.isEmpty() ? null : VcsChangeKind.DELETED))));
            }
            return files.stream().map(this::entry).toList();
        }

        private DiffEntry entry(Listed file) {
            String path = file.path();
            VcsChangeKind kind = file.kind();
            String name = path.substring(path.lastIndexOf('/') + 1);
            return new DiffEntry(name, path, kind == null ? "" : GitStatusPane.label(kind), GitDiff.entryKind(kind),
                    () -> fileIcon(path),
                    cancelled -> pair(root, path, file.from(), revision, id,
                            kind == VcsChangeKind.ADDED || kind == VcsChangeKind.UNTRACKED, cancelled));
        }

        /** The icon of the file on disk; none for one that is gone. */
        private Node fileIcon(String path) {
            File onDisk = root.resolve(path).toFile();
            FileObject file = onDisk.isFile() ? FileUtil.toFileObject(onDisk) : null;
            FileIconProvider icons = Lookup.getDefault().lookup(FileIconProvider.class);
            return file == null || icons == null ? null : icons.createIcon(file);
        }
    }
}
