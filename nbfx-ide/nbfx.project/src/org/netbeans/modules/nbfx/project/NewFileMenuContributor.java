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
package org.netbeans.modules.nbfx.project;

import java.util.List;
import javafx.scene.control.MenuItem;
import org.netbeans.api.nbfx.actions.FileContextMenuContributor;
import org.netbeans.api.nbfx.wizard.WizardDisplayer;
import org.netbeans.modules.nbfx.project.newfile.NewFileRecents;
import org.netbeans.modules.nbfx.project.newfile.NewFileTemplates;
import org.netbeans.modules.nbfx.project.ui.api.NewFilePlace;
import org.openide.filesystems.FileObject;
import org.openide.util.lookup.ServiceProvider;

/**
 * Gives the trees their New menu: a tree asks what creates in a folder and is given the menu,
 * and knows nothing of templates or of wizards.
 */
@ServiceProvider(service = FileContextMenuContributor.class)
public final class NewFileMenuContributor implements FileContextMenuContributor {

    @Override
    public List<MenuItem> itemsFor(FileObject file) {
        return List.of();
    }

    @Override
    public List<MenuItem> itemsToCreateIn(FileObject folder) {
        NewFilePlace place = new NewFilePlace(NewFileTemplates.projectOf(folder), folder);
        return List.of(NewFileMenu.create(place, () -> {
            NewFileWizard.Services services = NewFileWizard.defaultServices();
            if (services.registry() == null) {
                return List.of();
            }
            return NewFileMenu.entries(services.registry(), services.providers(),
                    template -> NewFileTemplates.isOfferedIn(template, place.project())
                            && NewFileTemplates.appliesTo(template, place, services.providers()),
                    NewFileRecents.getDefault().ids(), NewFileTemplates.privilegedIn(place.project()));
        }, template -> {
            WizardDisplayer displayer = WizardDisplayer.getDefault();
            if (displayer != null) {
                displayer.show(new NewFileWizard(place, template));
            }
        }));
    }
}
