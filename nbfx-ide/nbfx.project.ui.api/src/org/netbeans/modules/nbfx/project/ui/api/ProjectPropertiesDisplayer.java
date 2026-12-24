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

import java.nio.file.Path;

/**
 * Shows the properties of a project, for who knows the project by its folder only and not the
 * module that has the dialog: the build runner, for the settings of the build tool of a console.
 * The module with the dialog registers the one implementation in the default lookup.
 *
 * @since 1.3
 */
public interface ProjectPropertiesDisplayer {

    /**
     * Shows the properties of the project at {@code dir}; does nothing when there is no project
     * there or it has no properties to show. Called on the user interface thread.
     *
     * @param dir the folder of the project
     */
    void show(Path dir);

    /**
     * Whether {@link #show} would show anything for {@code dir}: a project is there, and it has
     * properties to show. An action that shows them is offered only then, and not for a folder
     * that is no project. Defaults to {@code true}. Called on the user interface thread; it does
     * not show anything.
     *
     * @param dir the folder of the project
     * @since 1.4
     */
    default boolean canShow(Path dir) {
        return true;
    }
}
