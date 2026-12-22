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
package org.netbeans.api.nbfx.output;

/**
 * What a stretch of console text leads to: the place in a file that a compiler error or the
 * frame of a stack trace names, or anything else its writer knows how to show. The writer gives
 * it with the text, in {@link ConsolePanel#append(String, OutputKind, OutputLink)}: the Output
 * window draws that text as a link and does not look for links itself.
 * <p>
 * A console keeps its links as long as it keeps their text, so a link should hold what names
 * its target - a path, a line - and not the objects of a project, which it would keep alive.
 *
 * @since 1.2
 */
@FunctionalInterface
public interface OutputLink {

    /**
     * Shows what the text leads to. Called on the user interface thread when the user follows
     * the link - a click on it, or Enter with the caret in it -, as many times as they do.
     */
    void open();
}
