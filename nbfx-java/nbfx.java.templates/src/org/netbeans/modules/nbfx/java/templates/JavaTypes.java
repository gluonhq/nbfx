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
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import org.netbeans.api.java.source.ClassIndex;
import org.netbeans.api.java.source.ClasspathInfo;
import org.netbeans.api.java.source.ElementHandle;
import org.openide.filesystems.FileObject;

/**
 * Finds the types a new type can extend or implement, by the start of their name: what the
 * page of a type suggests under its Superclass and Interfaces fields.
 */
interface JavaTypes {

    /** Finds nothing: where there is nothing to look in. */
    JavaTypes NONE = (root, prefix, interfaces, limit) -> List.of();

    /**
     * A type that was found.
     *
     * @param qualifiedName its name with its package
     */
    record Found(String qualifiedName) {

        /** Its name without its package. */
        String simpleName() {
            return qualifiedName.substring(qualifiedName.lastIndexOf('.') + 1);
        }

        /** What it is in: its package, or the type it is declared in. */
        String in() {
            int dot = qualifiedName.lastIndexOf('.');
            return dot < 0 ? "" : qualifiedName.substring(0, dot);
        }
    }

    /**
     * The types whose simple name starts with {@code prefix}, whatever its case, that the
     * sources in {@code root} can use: the classes to extend, or with {@code interfaces} the
     * interfaces; the shortest names first, and {@code limit} at most. It reads the index of
     * the Java sources: not for the JavaFX thread.
     */
    List<Found> find(FileObject root, String prefix, boolean interfaces, int limit);

    /** The types of the index of the Java support: of the sources, their libraries and the platform. */
    static JavaTypes indexed() {
        return (root, prefix, interfaces, limit) -> {
            if (root == null || prefix.isEmpty()) {
                return List.of();
            }
            Set<ElementHandle<TypeElement>> handles = ClasspathInfo.create(root).getClassIndex().getDeclaredTypes(
                    prefix, ClassIndex.NameKind.CASE_INSENSITIVE_PREFIX,
                    EnumSet.of(ClassIndex.SearchScope.SOURCE, ClassIndex.SearchScope.DEPENDENCIES));
            if (handles == null) {
                return List.of();
            }
            ElementKind wanted = interfaces ? ElementKind.INTERFACE : ElementKind.CLASS;
            List<Found> found = new ArrayList<>();
            for (ElementHandle<TypeElement> handle : handles) {
                String name = handle.getQualifiedName();
                // A type with no name of its own, or one in the default package of a library.
                if (handle.getKind() == wanted && !name.isEmpty() && JavaNames.isPackageName(name)) {
                    found.add(new Found(name));
                }
            }
            found.sort(Comparator.comparingInt((Found each) -> each.simpleName().length())
                    .thenComparing(Found::simpleName).thenComparing(Found::qualifiedName));
            return List.copyOf(found.subList(0, Math.min(limit, found.size())));
        };
    }
}
