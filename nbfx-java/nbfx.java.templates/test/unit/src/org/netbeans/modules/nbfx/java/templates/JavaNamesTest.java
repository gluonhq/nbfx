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

import java.util.List;
import org.junit.Test;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The names of Java New File accepts, and the packages it finds under a source root. */
public class JavaNamesTest {

    @Test
    public void aTypeIsNamedWithAnIdentifierThatIsNoWordOfTheLanguage() {
        assertTrue(JavaNames.isTypeName("NewClass"));
        assertTrue(JavaNames.isTypeName("_x1"));
        assertFalse(JavaNames.isTypeName(""));
        assertFalse(JavaNames.isTypeName("9lives"));
        assertFalse(JavaNames.isTypeName("New Class"));
        assertFalse(JavaNames.isTypeName("a.B"));
        assertFalse(JavaNames.isTypeName("class"));
    }

    @Test
    public void aPackageIsNamedWithSuchNamesAndDots() {
        assertTrue(JavaNames.isPackageName("org"));
        assertTrue(JavaNames.isPackageName("org.example.ui"));
        assertFalse(JavaNames.isPackageName(""));
        assertFalse(JavaNames.isPackageName(".org"));
        assertFalse(JavaNames.isPackageName("org."));
        assertFalse(JavaNames.isPackageName("org..example"));
        assertFalse(JavaNames.isPackageName("org.new.ui"));
        assertFalse(JavaNames.isPackageName("org/example"));
    }

    @Test
    public void aModuleIsNamedAfterItsProject() {
        assertEquals("demo", JavaNames.moduleName("demo"));
        assertEquals("My.App.ui", JavaNames.moduleName("My App - ui"));
        assertEquals("app", JavaNames.moduleName("2app"));
        assertEquals("module", JavaNames.moduleName("---"));
    }

    @Test
    public void thePackagesAreTheFoldersWithFilesAndTheOnesWithNoFolderInside() throws Exception {
        FileObject root = FileUtil.createMemoryFileSystem().getRoot().createFolder("java");
        FileUtil.createData(root, "org/example/ui/Main.java");
        FileUtil.createData(root, "org/example/App.java");
        FileUtil.createFolder(root, "org/example/empty");
        FileUtil.createData(root, "org/example/ui/META-INF/services/x");

        // org has folders and no file: it is on the way to packages, and is not listed as one.
        assertEquals(List.of("", "org.example", "org.example.empty", "org.example.ui"), JavaNames.packages(root));
    }

    @Test
    public void aSourceLevelIsANumberHoweverItIsWritten() {
        assertEquals(17, JavaNames.sourceLevel("17"));
        assertEquals(8, JavaNames.sourceLevel("1.8"));
        assertEquals(0, JavaNames.sourceLevel(null));
        assertEquals(0, JavaNames.sourceLevel("latest"));
    }

    @Test
    public void aTypeWithoutAPackageIsOfJavaLangOrOfThePackageItIsUsedIn() {
        assertEquals("java.util.List", JavaNames.qualified("java.util.List", "org.example"));
        assertEquals("java.lang.Runnable", JavaNames.qualified("Runnable", "org.example"));
        assertEquals("org.example.Shape", JavaNames.qualified("Shape", "org.example"));
        assertEquals("Shape", JavaNames.qualified("Shape", ""));
    }
}
