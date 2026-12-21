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
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import org.netbeans.api.nbfx.editor.EditorContext;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.editor.OpenSources;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The files open in an editor with changes that are not saved. Git knows nothing of those: where
 * an action changes such a file on disk, its editor can neither write what was typed over it nor
 * take what git wrote, and is locked until it is closed, with what was typed lost. They are saved
 * before such an action, when the user says so, and git is left to say what it does with them.
 */
final class GitUnsaved {

    private static final Logger LOG = Logger.getLogger(GitUnsaved.class.getName());

    private GitUnsaved() {
    }

    /**
     * Whether nothing that is not saved is left among the files at {@code concerned}, or in the
     * folders there: asks whether to save what there is, and saves it. On the FX thread.
     *
     * @param title the action, as its dialogs are titled
     * @param root the root of the working tree
     * @param concerned the files that the action may change, or the folders of those
     * @param failed told the title, and why a file could not be saved
     */
    static boolean saved(String title, Path root, Collection<Path> concerned, BiConsumer<String, String> failed) {
        return saved(title, "Git.unsaved.question", root, concerned, failed);
    }

    /** As the other, asked with the text of {@code questionKey}: for what reads the files, and does not change them. */
    static boolean saved(String title, String questionKey, Path root, Collection<Path> concerned,
            BiConsumer<String, String> failed) {
        List<String> unsaved = List.copyOf(among(root, concerned).values());
        if (unsaved.isEmpty()) {
            return true;
        }
        if (!GitBrowserActions.confirmed(title, NbBundle.getMessage(GitUnsaved.class, questionKey,
                GitBrowserActions.Chosen.listed(unsaved)),
                new ButtonType(NbBundle.getMessage(GitUnsaved.class, "Git.unsaved.save"), ButtonData.OK_DONE))) {
            return false;
        }
        try {
            save(root, concerned);
            return true;
        } catch (IOException | RuntimeException ex) {
            LOG.log(Level.INFO, "A file could not be saved", ex);
            failed.accept(title, ex.getMessage() == null ? ex.toString() : ex.getMessage());
            return false;
        }
    }

    /** The files that are not saved, each with how git names it, whatever links lead to it; any thread. */
    static Map<FileObject, String> among(Path root, Collection<Path> concerned) {
        OpenSources open = Lookup.getDefault().lookup(OpenSources.class);
        Set<FileObject> modified = open == null || concerned.isEmpty() ? Set.of() : open.modifiedFiles();
        if (modified.isEmpty()) {
            return Map.of();
        }
        List<String> within = concerned.stream().map(path -> GitClient.named(root, path)).filter(Objects::nonNull).toList();
        Map<String, FileObject> files = new TreeMap<>();
        for (FileObject file : modified) {
            File onDisk = FileUtil.toFile(file);
            String named = onDisk == null ? null : GitClient.named(root, onDisk.toPath());
            if (within.stream().anyMatch(of -> GitClient.within(of, named))) {
                files.put(named, file);
            }
        }
        Map<FileObject, String> named = new LinkedHashMap<>();
        files.forEach((name, file) -> named.put(file, name));
        return named;
    }

    /**
     * Saves the {@link #among files} there are by now, as their tabs do; one that was edited in a
     * diff alone with that diff.
     *
     * @throws IOException of the first that cannot be saved
     */
    /** Whether {@code document}, a tab of no file, says it is of one of {@code files}, or of a folder one is in. */
    private static boolean isOf(EditorDocument document, Set<FileObject> files) {
        for (FileObject subject : document.getLookup().lookupAll(FileObject.class)) {
            if (files.stream().anyMatch(file -> file.equals(subject) || FileUtil.isParentOf(subject, file))) {
                return true;
            }
        }
        return false;
    }

    private static void save(Path root, Collection<Path> concerned) throws IOException {
        EditorContext context = Lookup.getDefault().lookup(EditorContext.class);
        List<EditorDocument> documents = context == null ? List.of() : List.copyOf(context.getDocuments());
        // Looked for once for each kind of tab: of two tabs of a file, the second is not changed
        // any more once the first is saved.
        Set<FileObject> files = among(root, concerned).keySet();
        for (EditorDocument document : documents) {
            if (document.isModified() && document.getFileObject() != null && files.contains(document.getFileObject())) {
                document.save();
            }
        }
        // What is left was edited in a tab that is of no file, as a diff is: that one, and not
        // one that git does not change - a file not yet named, a preview. A diff edits the text
        // of its file, the one a tab of that file has (EditorService.createDocument): what it
        // has changed is among the files that are, and saved with a tab of the file it is not left.
        Set<FileObject> others = among(root, concerned).keySet();
        for (EditorDocument document : documents) {
            if (document.getFileObject() == null && document.isModified() && isOf(document, others)) {
                document.save();
            }
        }
        for (String left : among(root, concerned).values()) {
            throw new IOException(NbBundle.getMessage(GitUnsaved.class, "Git.unsaved.left", left));
        }
    }
}
