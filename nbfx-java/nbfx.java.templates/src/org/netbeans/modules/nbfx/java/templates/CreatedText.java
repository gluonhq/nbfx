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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.function.UnaryOperator;
import org.netbeans.api.queries.FileEncodingQuery;
import org.openide.filesystems.FileObject;

/**
 * What a page does to the text of a file it has just created from a template, where the
 * template leaves something the page knows is not wanted.
 */
final class CreatedText {

    private CreatedText() {
    }

    /** Writes {@code file} again with its text as {@code change} gives it, if that is another. */
    static void rewrite(FileObject file, UnaryOperator<String> change) throws IOException {
        Charset encoding = FileEncodingQuery.getEncoding(file);
        String text = file.asText(encoding.name());
        String changed = change.apply(text);
        if (!changed.equals(text)) {
            try (OutputStream out = file.getOutputStream()) {
                out.write(changed.getBytes(encoding));
            }
        }
    }

    /**
     * {@code text} without the empty lines it starts with. The Java templates of NetBeans
     * have one between the licence and the package, which is the first line of the file where
     * the licence is empty, as it is by default here.
     */
    static String withoutLeadingLines(String text) {
        return text.replaceFirst("^(\\h*\\R)+", "");
    }

    /**
     * {@code text} without the imports of a type with no package, which are no Java: the
     * templates of NetBeans import what a type extends when it is not of its package, and take
     * a type of the default package for one that is not.
     */
    static String withoutImportsOfNoPackage(String text) {
        return text.replaceAll("(?m)^import \\w+;\\R(\\h*\\R)?", "");
    }

    /** {@code text} with one empty line where it has several together. */
    static String withSingleEmptyLines(String text) {
        return text.replaceAll("(\\h*\\R){3,}", "\n\n");
    }
}
