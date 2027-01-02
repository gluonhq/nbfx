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
package org.netbeans.modules.nbfx.project.templates;

import javafx.scene.Node;
import org.netbeans.api.nbfx.editor.FileIconProvider;
import org.netbeans.modules.nbfx.project.newfile.TemplateIcons;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.lookup.ServiceProvider;

/**
 * The icon of a template opened in the editor: the one of the Template Manager, whatever kind of
 * file it is, so that the tab of {@code FXMLController.java} the template is told from the tab
 * of a class of that name. It goes before the provider of the file types, which it asks for
 * every other file.
 */
@ServiceProvider(service = FileIconProvider.class, position = 100)
public final class TemplateFileIconProvider implements FileIconProvider {

    @Override
    public Node createIcon(FileObject file) {
        if (file == null) {
            return null;
        }
        if (TemplateStore.isTemplateFile(file)) {
            return TemplateIcons.templateFile();
        }
        for (FileIconProvider other : Lookup.getDefault().lookupAll(FileIconProvider.class)) {
            if (other != this && !(other instanceof TemplateFileIconProvider)) {
                Node icon = other.createIcon(file);
                if (icon != null) {
                    return icon;
                }
            }
        }
        return null;
    }
}
