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
package org.netbeans.modules.nbfx.java.templates;

import java.util.ArrayList;
import java.util.List;
import javax.lang.model.SourceVersion;
import org.openide.filesystems.FileObject;

/** The names of Java that New File checks, and the packages it lists. */
final class JavaNames {

    private JavaNames() {
    }

    /** Whether {@code name} can name a class: an identifier that is not a word of the language. */
    static boolean isTypeName(String name) {
        return SourceVersion.isIdentifier(name) && !SourceVersion.isKeyword(name);
    }

    /** Whether {@code name} can name a package: type names with a dot between them. */
    static boolean isPackageName(String name) {
        if (name.isEmpty()) {
            return false;
        }
        for (String part : name.split("\\.", -1)) {
            if (!isTypeName(part)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The name of a module for a project called {@code project}: its letters and digits, with
     * a dot where it has anything else, and nothing a module name cannot start a part with.
     */
    static String moduleName(String project) {
        List<String> parts = new ArrayList<>();
        for (String part : project.split("[^\\p{Alnum}_]+")) {
            String clean = part;
            while (!clean.isEmpty() && !Character.isJavaIdentifierStart(clean.charAt(0))) {
                clean = clean.substring(1);
            }
            if (!clean.isEmpty() && !SourceVersion.isKeyword(clean)) {
                parts.add(clean);
            }
        }
        return parts.isEmpty() ? "module" : String.join(".", parts);
    }

    /**
     * The packages under the source root {@code root}, sorted: the folders that have files, and
     * the ones that have no folder inside, as the Projects view lists them. The root itself is
     * the default package, the empty name, and is always there.
     */
    static List<String> packages(FileObject root) {
        List<String> found = new ArrayList<>();
        found.add("");
        collect(root, "", found);
        found.sort(null);
        return found;
    }

    private static void collect(FileObject folder, String name, List<String> found) {
        boolean files = false;
        boolean folders = false;
        for (FileObject child : folder.getChildren()) {
            if (child.isFolder()) {
                // A folder that cannot name a package is one of resources, and holds none.
                if (isTypeName(child.getNameExt())) {
                    folders = true;
                    collect(child, name.isEmpty() ? child.getNameExt() : name + '.' + child.getNameExt(), found);
                }
            } else {
                files = true;
            }
        }
        if (!name.isEmpty() && (files || !folders)) {
            found.add(name);
        }
    }

    /**
     * The source level {@code declared}, as a project gives it - {@code 17}, {@code 1.8} -, as
     * a number: 17, 8; or 0 when there is none or it is not one.
     */
    static int sourceLevel(String declared) {
        if (declared == null) {
            return 0;
        }
        String level = declared.trim();
        if (level.startsWith("1.")) {
            level = level.substring(2);
        }
        try {
            return Integer.parseInt(level);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /**
     * The type {@code name}, to extend or implement from the package {@code in}, with its
     * package: a name written with one is taken as it is; one without is of {@code java.lang}
     * when that has it, and of {@code in} if not, as the language reads it.
     */
    static String qualified(String name, String in) {
        if (name.indexOf('.') >= 0) {
            return name;
        }
        try {
            Class.forName("java.lang." + name, false, null);
            return "java.lang." + name;
        } catch (ClassNotFoundException | LinkageError ex) {
            return in.isEmpty() ? name : in + '.' + name;
        }
    }
}
