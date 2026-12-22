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
package org.netbeans.api.nbfx.editor;

import java.util.Objects;

/**
 * What is said of a line beside its number, in the gutter: a few words - who changed it last,
 * and in which commit - for {@link EditorDocument#setLineNotes}. The notes of a view are in a
 * column of their own, as wide as the longest of them up to what a gutter has room for; a line
 * without one has that room empty.
 *
 * @param line the line it is of, the first being 0
 * @param text what it says, in one line: a line break in it is made a space. Cut where the
 *        column ends, which is as many letters of the font of the text wide as the longest
 *        note has, so that letters wider than those are cut sooner
 * @param tooltip what it says to who points at it, at more length; or {@code null}
 * @param action what a click on it does, run on the JavaFX Application Thread; or {@code null}
 *        for a note that is only read. The gutter takes no keys: what a note does is to be
 *        had some other way too
 * @since 1.15
 */
public record LineNote(int line, String text, String tooltip, Runnable action) {

    public LineNote {
        Objects.requireNonNull(text, "text");
        text = text.replaceAll("\\R", " ");
        if (line < 0) {
            throw new IllegalArgumentException("line out of bounds: " + line);
        }
    }
}
