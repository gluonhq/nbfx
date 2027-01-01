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

import org.junit.Test;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;

/** What is taken off the text of a file a template has just written. */
public class CreatedTextTest {

    @Test
    public void theEmptyLinesAtTheStartGo() {
        assertEquals("package x;\n\nclass A {\n}\n",
                CreatedText.withoutLeadingLines("\n  \r\npackage x;\n\nclass A {\n}\n"));
        assertEquals("package x;\n", CreatedText.withoutLeadingLines("package x;\n"));
    }

    @Test
    public void anImportOfATypeWithNoPackageGoesWithTheLineAfterIt() {
        assertEquals("import java.util.List;\n\npublic class A extends Base {\n}\n",
                CreatedText.withoutImportsOfNoPackage(
                        "import Base;\n\nimport java.util.List;\nimport Sized;\n\npublic class A extends Base {\n}\n")
                        .replace("List;\npublic", "List;\n\npublic"));
        assertEquals("import a.B;\n", CreatedText.withoutImportsOfNoPackage("import a.B;\n"));
    }

    @Test
    public void severalEmptyLinesTogetherAreOne() {
        assertEquals("<?xml?>\n\n<?import a?>\n\n<A>\n</A>\n",
                CreatedText.withSingleEmptyLines("<?xml?>\n\n  \n\n<?import a?>\n\n<A>\n</A>\n"));
    }

    @Test
    public void aFileIsWrittenAgainOnlyWhenItsTextChanges() throws Exception {
        FileObject file = FileUtil.createMemoryFileSystem().getRoot().createData("A.java");
        try (java.io.OutputStream out = file.getOutputStream()) {
            out.write("\nclass A {\n}\n".getBytes());
        }

        CreatedText.rewrite(file, CreatedText::withoutLeadingLines);

        assertEquals("class A {\n}\n", file.asText());
    }
}
