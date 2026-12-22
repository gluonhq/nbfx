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
package org.netbeans.modules.nbfx.ide.diff;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import org.openide.filesystems.FileObject;

/**
 * What a merge tab shows ({@link MergeView}): a file two sides changed each in its way, as each
 * has it, with the conflicts between them - the same in number and order on both - and the file
 * that results as each conflict is taken from one side, from the other or from both. Who has
 * such a file - a version control system - says what the texts are and writes the result; the
 * merge tab shows them and lets the user choose.
 * <p>
 * All of it is asked on the JavaFX Application Thread, and but for {@link #save} answers at
 * once, from what the source already has: the same each time.
 */
public interface MergeSource {

    /** The name of the file, as its editors are coloured by. */
    String fileName();

    /** What the left side is called: a branch, a revision. */
    String leftTitle();

    /** What the right side is called. */
    String rightTitle();

    /** The file as the left side has it. */
    String left();

    /** The file as the right side has it. */
    String right();

    /** Where the conflicts are in {@link #left()}, in the order of the file. */
    List<MergeRange> leftRanges();

    /** Where the conflicts are in {@link #right()}: as many as in the left, in the same order. */
    List<MergeRange> rightRanges();

    /**
     * The file that results with each conflict taken as {@code choices} says.
     *
     * @param choices one for each conflict, in their order
     */
    String result(List<MergeChoice> choices);

    /** Where the conflicts are in {@link #result(List)} for the same {@code choices}. */
    List<MergeRange> resultRanges(List<MergeChoice> choices);

    /**
     * Writes {@code result} as the file.
     *
     * @param result what {@link #result(List)} gave for what the user chose
     * @param resolved whether every conflict was taken one way or another: the file has none left
     * @param later told, from any thread and after this has returned, what failed of what
     *        follows the writing - the file is written, and is not marked as resolved: the merge
     *        tab says it, and is as not saved again, for it to be tried again by saving
     * @throws IOException when it could not be written; the merge tab says so, and keeps what was chosen
     */
    void save(String result, boolean resolved, Consumer<String> later) throws IOException;

    /**
     * Whether this still stands for the file as {@code newer} read it just now: what was chosen
     * here can be written over it. Where it does not, the merge tab offers to read the file
     * again in place of what it shows, which loses what was chosen. The default is that it does.
     */
    default boolean upToDateWith(MergeSource newer) {
        return true;
    }

    /**
     * The file on disk this merge is of, or {@code null}: with its tab active, the project of
     * it is the one selected. The default is {@code null}.
     */
    default FileObject subject() {
        return null;
    }
}
