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
package org.netbeans.modules.nbfx.ide.build;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ArgumentsTest {

    @Test
    public void wordsAreApartByBlanks() {
        assertEquals(List.of("clean", "install", "-DskipTests"), Arguments.parse("  clean install\t-DskipTests "));
        assertEquals(List.of(), Arguments.parse("   "));
        assertEquals(List.of(), Arguments.parse(null));
    }

    @Test
    public void quotesKeepTheBlanksOfAWord() {
        assertEquals(List.of("-Dname=Duke of Java", "run"), Arguments.parse("-Dname=\"Duke of Java\" run"));
        assertEquals(List.of("test", "--tests", "a b"), Arguments.parse("test --tests 'a b'"));
        assertEquals("an empty word is one", List.of("-m", ""), Arguments.parse("-m \"\""));
        assertEquals("a quote left open ends with the line", List.of("a b"), Arguments.parse("\"a b"));
        assertEquals("a Windows path is as it is", List.of("-f", "C:\\work\\pom.xml"), Arguments.parse("-f C:\\work\\pom.xml"));
    }

    @Test
    public void aLineIsReadBackAsItsWords() {
        for (List<String> words : List.of(
                List.of("clean", "install"),
                List.of("-Dname=Duke of Java", "run"),
                List.of("say", "it's"),
                List.of("say", "\"hi\""),
                List.of("both", "it's \"here\" now"),
                List.of("", "empty"))) {
            assertEquals(words, Arguments.parse(Arguments.format(words)));
        }
        assertEquals("clean \"-Dname=Duke of Java\"", Arguments.format(List.of("clean", "-Dname=Duke of Java")));
    }
}
