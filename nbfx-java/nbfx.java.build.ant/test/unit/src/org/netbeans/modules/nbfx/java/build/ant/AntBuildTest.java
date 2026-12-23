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
package org.netbeans.modules.nbfx.java.build.ant;

import org.netbeans.modules.nbfx.project.ui.api.BuildOutput;
import org.netbeans.modules.nbfx.project.ui.api.BuildProgress;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Verifies that an Ant build runs in-process and streams its output. */
public class AntBuildTest {

    @Test
    public void runsAntInProcess() throws Exception {
        Path dir = Files.createTempDirectory("nbfx-ant");
        Files.writeString(dir.resolve("build.xml"),
                "<project default='hello'>"
                + "<target name='hello'><echo message='HELLO_ANT'/></target>"
                + "</project>");

        StringBuilder out = new StringBuilder();
        BuildOutput output = new BuildOutput() {
            @Override
            public void clear() {
            }

            @Override
            public void show() {
            }

            @Override
            public void append(String text) {
                out.append(text);
            }
        };
        BuildProgress progress = new BuildProgress() {
            @Override
            public void start(String name, Runnable cancel) {
            }

            @Override
            public void finish() {
            }
        };

        new AntBuild(dir, new String[] {"hello"}, output, progress).start();
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline && out.indexOf("BUILD SUCCESSFUL") < 0) {
            Thread.sleep(50);
        }
        assertTrue(out.toString(), out.indexOf("HELLO_ANT") >= 0);
        assertTrue(out.toString(), out.indexOf("BUILD SUCCESSFUL") >= 0);
    }

    /** Target names are muted, an echo is plain unless it is logged as an error, and a failed build is an error. */
    @Test
    public void marksTheKindsOfItsOutput() throws Exception {
        Path dir = Files.createTempDirectory("nbfx-ant");
        Files.writeString(dir.resolve("build.xml"),
                "<project default='ok'>"
                + "<target name='ok'><echo message='PLAIN'/><echo level='error' message='ECHOED_ERROR'/></target>"
                + "<target name='broken'><fail message='BROKEN'/></target>"
                + "</project>");

        String passed = run(dir, "ok", "BUILD SUCCESSFUL");
        assertTrue(passed, passed.contains("MUTED[ok:]"));
        assertTrue(passed, passed.contains("NORMAL[PLAIN]"));
        assertTrue(passed, passed.contains("ERROR[ECHOED_ERROR]"));
        assertTrue(passed, passed.contains("SUCCESS[BUILD SUCCESSFUL]"));

        String failed = run(dir, "broken", "BUILD FAILED");
        assertTrue(failed, failed.contains("MUTED[broken:]"));
        assertTrue(failed, failed.contains("ERROR[BUILD FAILED: BROKEN]"));
    }

    /** Runs {@code target} and returns its output, each piece as {@code KIND[text]}, once {@code until} shows. */
    /** With the arguments the user wrote: a property is set, the targets run, and another option of the ant command is ignored, aloud. */
    @Test
    public void runsTheTargetsAndPropertiesOfItsArguments() throws Exception {
        Path dir = Files.createTempDirectory("nbfx-ant");
        Files.writeString(dir.resolve("build.xml"),
                "<project default='hello'>"
                + "<property name='who' value='nobody'/>"
                + "<target name='hello'><echo message='HELLO ${who}'/></target>"
                + "<target name='bye'><echo message='BYE ${who}'/></target>"
                + "</project>");

        String both = run(dir, "BUILD SUCCESSFUL", "-Dwho=Duke=1", "-verbose", "hello", "bye");
        assertTrue(both, both.contains("NORMAL[HELLO Duke=1]"));
        assertTrue(both, both.contains("NORMAL[BYE Duke=1]"));
        assertTrue(both, both.contains("WARNING[Ignored: -verbose"));

        String none = run(dir, "BUILD SUCCESSFUL", new String[] {"-Dwho=Duke"});
        assertTrue("without a target, the default one: " + none, none.contains("NORMAL[HELLO Duke]"));
        String apart = run(dir, "BUILD SUCCESSFUL", "-Dwho", "Duke", "bye");
        assertTrue("the value of a property may follow it: " + apart, apart.contains("NORMAL[BYE Duke]"));
        assertFalse(apart, apart.contains("HELLO"));
    }

    /**
     * What follows an option as its value is not a target: the build file an option names is the
     * one that runs, and an option the build cannot honour here stops it before it runs anything.
     */
    @Test
    public void anOptionAndItsValueAreNotTargets() throws Exception {
        Path dir = Files.createTempDirectory("nbfx-ant");
        Files.writeString(dir.resolve("build.xml"),
                "<project default='hello'>"
                + "<target name='hello'><echo message='HELLO'/></target>"
                + "<target name='libs'><echo message='LIBS'/></target>"
                + "</project>");
        Files.writeString(dir.resolve("other.xml"),
                "<project default='other'>"
                + "<target name='other'><echo message='OTHER'/></target>"
                + "<target name='hello'><echo message='HELLO THERE'/></target>"
                + "</project>");

        String other = run(dir, "BUILD SUCCESSFUL", "-f", "other.xml", "hello");
        assertTrue(other, other.contains("NORMAL[HELLO THERE]"));
        String byDefault = run(dir, "BUILD SUCCESSFUL", "-buildfile", "other.xml");
        assertTrue(byDefault, byDefault.contains("NORMAL[OTHER]"));

        // "libs" is the value of -lib, and a target of the build file as well: it does not run.
        String lib = run(dir, "BUILD FAILED", "-lib", "libs", "hello");
        assertTrue(lib, lib.contains("the option -lib is not supported"));
        assertFalse(lib, lib.contains("LIBS"));
        assertFalse("nothing runs: " + lib, lib.contains("HELLO"));

        String missing = run(dir, "BUILD FAILED", "-f", "missing.xml", "hello");
        assertTrue(missing, missing.contains("missing.xml does not exist"));
        assertFalse(missing, missing.contains("HELLO"));
        String noFile = run(dir, "BUILD FAILED", "hello", "-f");
        assertTrue(noFile, noFile.contains("no build file after -f"));
        assertFalse(noFile, noFile.contains("HELLO"));
    }

    private static String run(Path dir, String target, String until) throws Exception {
        return run(dir, until, new String[] {target});
    }

    private static String run(Path dir, String until, String... arguments) throws Exception {
        StringBuffer out = new StringBuffer();
        BuildOutput output = new BuildOutput() {
            @Override
            public void clear() {
            }

            @Override
            public void show() {
            }

            @Override
            public void append(String text) {
                append(text, Kind.NORMAL);
            }

            @Override
            public void append(String text, Kind kind) {
                out.append(kind).append('[').append(text.strip()).append(']');
            }
        };
        BuildProgress progress = new BuildProgress() {
            @Override
            public void start(String name, Runnable cancel) {
            }

            @Override
            public void finish() {
            }
        };
        new AntBuild(dir, arguments, output, progress).start();
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline && out.indexOf(until) < 0) {
            Thread.sleep(50);
        }
        return out.toString();
    }
}
