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
package org.netbeans.modules.nbfx.project.newfile;

import org.openide.filesystems.FileObject;

/** The names New File proposes and accepts, for what is not of a language with rules of its own. */
public final class NewFileNames {

    private NewFileNames() {
    }

    /**
     * {@code base} when no file or folder of that name, with {@code extension} when there is
     * one, is in {@code folder}; or else {@code base} with the first number that makes it so,
     * as NetBeans counts them: {@code NewClass}, {@code NewClass1}, {@code NewClass2}.
     *
     * @param folder the folder to look in, or {@code null} when it does not exist yet
     */
    public static String free(FileObject folder, String base, String extension) {
        if (folder == null) {
            return base;
        }
        String name = base;
        for (int count = 1; folder.getFileObject(fileName(name, extension)) != null; count++) {
            name = base + count;
        }
        return name;
    }

    /** {@code name} with {@code extension} after a dot, or alone when there is no extension. */
    public static String fileName(String name, String extension) {
        return extension.isEmpty() ? name : name + '.' + extension;
    }

    /**
     * The path of {@code folder} to show the user and to write what is created under it after:
     * the one of the disk, or for a folder that is not on a disk the one of its file system.
     */
    public static String displayPath(FileObject folder) {
        java.io.File file = org.openide.filesystems.FileUtil.toFile(folder);
        return file != null ? file.getAbsolutePath() : folder.getPath();
    }

    /**
     * Whether {@code path} is one or more names of folders with a {@code /} between them, and
     * none of them empty, {@code .} or {@code ..}: a place below a folder, and not above it.
     * The empty path is the folder itself.
     */
    public static boolean isRelativePath(String path) {
        if (path.isEmpty()) {
            return true;
        }
        for (String part : path.split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals("..") || part.indexOf('\\') >= 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * What is at {@code path} below {@code folder} as far as it exists: the folder at the path,
     * or the file that stands in its way, or the last folder on the way that is there.
     */
    public static FileObject deepest(FileObject folder, String path) {
        FileObject at = folder;
        if (!path.isEmpty()) {
            for (String part : path.split("/")) {
                FileObject next = at.getFileObject(part);
                if (next == null) {
                    return at;
                }
                at = next;
                if (!at.isFolder()) {
                    return at;
                }
            }
        }
        return at;
    }
}
