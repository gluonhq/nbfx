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

import org.netbeans.api.nbfx.wizard.WizardPanel;

/**
 * The page of New File that asks for the name and the place of what a template creates: the
 * last page of the wizard, after the one that chooses the template.
 */
public interface NewFilePage extends WizardPanel {

    /**
     * The creation of what the page describes as it is now. Called on the JavaFX thread when
     * the user presses Finish on a valid page; the task it gives is run off that thread.
     */
    NewFileTask createTask();
}
