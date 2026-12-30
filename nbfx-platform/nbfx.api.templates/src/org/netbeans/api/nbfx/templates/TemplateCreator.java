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
package org.netbeans.api.nbfx.templates;

import java.io.IOException;
import java.util.List;
import org.openide.filesystems.FileObject;

/**
 * Creates files and folders from templates: the service behind the Finish of New File, found in
 * the global Lookup.
 * <p>
 * It reads and writes files, and may run the script of a template: it is called off the thread
 * of the user interface. It can be called from any thread.
 *
 * @since 1.0
 */
public interface TemplateCreator {

    /**
     * Creates what {@code request} describes. A file is written from the text of its template,
     * with what the template is told put in its place; a folder is created empty, with the
     * folders its name passes through.
     * <p>
     * Nothing that exists is written over or given another name: a request for a name that is
     * taken fails, and creates nothing.
     *
     * @return what was created, the first the one to open; never empty
     * @throws IOException when the template is not there any more, the name is taken or not a
     *                     name, or the folder cannot be written
     */
    List<FileObject> create(TemplateRequest request) throws IOException;
}
