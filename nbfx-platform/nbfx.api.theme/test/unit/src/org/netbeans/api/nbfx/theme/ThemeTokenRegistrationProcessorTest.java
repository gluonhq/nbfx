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
package org.netbeans.api.nbfx.theme;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ServiceLoader;
import javax.annotation.processing.Processor;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The token registration processor ships in the API module with its annotation. */
public class ThemeTokenRegistrationProcessorTest {

    private static final String PROCESSOR =
            "org.netbeans.modules.nbfx.api.theme.processors.ThemeTokenRegistrationProcessor";
    private static final String SOURCE = """
            package demo;
            import org.netbeans.api.nbfx.theme.ThemeTokenRegistration;
            @ThemeTokenRegistration(id = "demotokens", resource = "tokens.css", order = 5)
            public class DemoTokens {
            }
            """;

    @Test
    public void processorIsDiscoverableFromApiTheme() {
        boolean found = ServiceLoader.load(Processor.class).stream()
                .anyMatch(provider -> PROCESSOR.equals(provider.type().getName()));
        assertTrue("ThemeTokenRegistrationProcessor service metadata missing", found);
    }

    @Test
    public void processorGeneratesLayerEntry() throws Exception {
        Path dir = Files.createTempDirectory("nbfx-theme-processor-test");
        Path source = dir.resolve("demo/DemoTokens.java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, SOURCE, StandardCharsets.UTF_8);
        Path out = dir.resolve("out");
        Files.createDirectories(out);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull("no system Java compiler", compiler);
        String classpath = System.getProperty("java.class.path");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StringWriter output = new StringWriter();
        boolean success;
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(
                    List.of(source));
            success = Boolean.TRUE.equals(compiler.getTask(output, fileManager, diagnostics,
                    List.of("-classpath", classpath, "-processorpath", classpath,
                            "-sourcepath", dir.toString(), "-processor", PROCESSOR,
                            "-d", out.toString()),
                    null, units).call());
        }
        assertTrue("compile failed: " + output + diagnostics.getDiagnostics(), success);
        Path layer = out.resolve("META-INF/generated-layer.xml");
        assertTrue("generated layer missing", Files.exists(layer));
        String xml = Files.readString(layer);
        assertTrue(xml, xml.contains("name=\"ThemeTokens\""));
        assertTrue(xml, xml.contains("name=\"demotokens\""));
        assertTrue(xml, xml.contains("owner\" stringvalue=\"demo.DemoTokens\""));
        assertTrue(xml, xml.contains("resource\" stringvalue=\"tokens.css\""));
        assertTrue(xml, xml.contains("intvalue=\"5\" name=\"order\""));
        assertFalse(xml, xml.contains("instanceCreate"));
    }
}
