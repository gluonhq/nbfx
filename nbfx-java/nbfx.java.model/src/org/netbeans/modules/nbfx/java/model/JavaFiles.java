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

import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileStateInvalidException;
import org.openide.filesystems.FileUtil;

/** What tells the Java files that are sources from the ones that only have their name. */
public final class JavaFiles {

    private JavaFiles() {
    }

    /**
     * Whether {@code file} is a Java source to analyse: a {@code .java} file that is not one of
     * the configuration. Those are the templates the Template Manager opens, whose text is what
     * FreeMarker reads ({@code <#if package??>}, {@code class ${name}}) and no Java until a file
     * is created from it: parsed, every such line is an error. They are still coloured as Java.
     *
     * @param file the file, which may be {@code null}
     * @return whether the features that parse Java apply to it
     */
    public static boolean isSource(FileObject file) {
        return file != null && "java".equalsIgnoreCase(file.getExt()) && !isOfConfiguration(file);
    }

    /** Whether {@code file} is one of the configuration (the system filesystem). */
    public static boolean isOfConfiguration(FileObject file) {
        if (file == null) {
            return false;
        }
        try {
            if (file.getFileSystem().isDefault()) {
                return true;
            }
        } catch (FileStateInvalidException ex) {
            return false;
        }
        // Asked of the configuration too, by the path: what the configuration gives as its
        // filesystem and what a file of it names as its own need not be one object.
        return file.equals(FileUtil.getConfigFile(file.getPath()));
    }
}
