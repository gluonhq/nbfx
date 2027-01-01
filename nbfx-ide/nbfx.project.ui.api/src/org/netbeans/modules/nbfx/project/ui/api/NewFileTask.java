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
package org.netbeans.modules.nbfx.project.ui.api;

import java.io.IOException;
import java.util.List;
import org.openide.filesystems.FileObject;

/**
 * What a {@link NewFilePage} creates, with the input the page had when the task was made. It
 * reads and writes files, so New File runs it off the JavaFX thread; it touches no control.
 */
@FunctionalInterface
public interface NewFileTask {

    /**
     * Creates the files or the folder.
     *
     * @return what was created, the first the one to open and select; never empty
     * @throws IOException with the reason, for the user, when nothing could be created
     */
    List<FileObject> create() throws IOException;
}
