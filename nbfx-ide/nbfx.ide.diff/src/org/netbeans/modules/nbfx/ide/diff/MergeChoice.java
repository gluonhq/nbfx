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

/** How a conflict is taken into the result of a merge ({@link MergeSource}). */
public enum MergeChoice {

    /** Not resolved yet: as it is in the file. */
    NONE,
    /** As the left side has it. */
    LEFT,
    /** As the right side has it. */
    RIGHT,
    /** The lines of the left side, and then those of the right. */
    BOTH,
    /** The lines of the right side, and then those of the left. */
    BOTH_RIGHT_FIRST
}
