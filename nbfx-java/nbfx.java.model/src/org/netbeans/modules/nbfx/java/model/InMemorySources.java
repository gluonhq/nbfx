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
package org.netbeans.modules.nbfx.java.model;

import org.netbeans.api.nbfx.editor.InMemorySourceFactory;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.netbeans.api.java.classpath.ClassPath;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileSystem;
import org.openide.filesystems.FileUtil;
import org.openide.util.lookup.ServiceProvider;

/**
 * In-memory copies of source files carrying the text of an open editor instead of the content on
 * disk, so javac analyses see unsaved edits. Centralised here so the three former copies stay in sync.
 */
@ServiceProvider(service = InMemorySourceFactory.class)
public final class InMemorySources implements InMemorySourceFactory {

    public InMemorySources() {
    }

    /**
     * A memory {@link FileObject} named and placed like {@code original} under a fresh memory file
     * system, holding {@code text}. Mirrors the file's place under its source root (package folders,
     * and the root's {@code module-info.java} for module context).
     */
    public static FileObject copyOf(FileObject original, String text) throws IOException {
        FileSystem memory = FileUtil.createMemoryFileSystem();
        FileObject root = memory.getRoot();
        if ("module-info".equals(original.getName())) {
            return write(root.createData("module-info.java"), text);
        }
        ClassPath sourcePath = ClassPath.getClassPath(original, ClassPath.SOURCE);
        FileObject sourceRoot = sourcePath == null ? null : sourcePath.findOwnerRoot(original);
        if (sourceRoot != null) {
            FileObject moduleInfo = sourceRoot.getFileObject("module-info.java");
            if (moduleInfo != null && !moduleInfo.equals(original)) {
                write(root.createData("module-info.java"), moduleInfo.asText());
            }
        }
        String relative = sourceRoot == null ? null : FileUtil.getRelativePath(sourceRoot, original);
        FileObject folder = root;
        if (relative != null && relative.contains("/")) {
            folder = FileUtil.createFolder(root, relative.substring(0, relative.lastIndexOf('/')));
        }
        if (sourceRoot == null) {
            // A file of no source root - a template of the configuration, a file outside every
            // project - is not put right under the root of the memory: the single file support
            // of NetBeans (MultiSourceRootProvider) walks up from the folder of a file by the
            // package it reads in its text, and reads an empty one after a "package" that no name
            // follows ("<#if package??" in a template, "package " being typed), which the name
            // of the root matches, so that it went above it and failed with a null root.
            folder = root.createFolder(UNROOTED);
        }
        return write(folder.createData(original.getNameExt()), text);
    }

    /** The folder of the copy of a file that is under no source root. */
    static final String UNROOTED = "unrooted"; // NOI18N

    @Override
    public FileObject copy(FileObject original, String text) throws IOException {
        return copyOf(original, text);
    }

    private static FileObject write(FileObject file, String text) throws IOException {
        try (OutputStream os = file.getOutputStream()) {
            os.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }
}
