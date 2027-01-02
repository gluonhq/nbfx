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
package org.netbeans.modules.nbfx.project.newfile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.netbeans.api.nbfx.templates.Template;
import org.netbeans.api.nbfx.templates.TemplateCreator;
import org.netbeans.api.nbfx.templates.TemplateRequest;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/** Templates and a creator for the tests of New File, with no configuration behind them. */
public final class NewFileFixtures {

    private NewFileFixtures() {
    }

    /** A template of a file with {@code id}, of the {@code kinds}. */
    public static Template file(String id, String displayName, String... kinds) {
        return new Template(id, displayName, "", "", Set.of(kinds), true, "", false);
    }

    /** The folder template. */
    public static Template folder() {
        return new Template("Templates/Other/Folder", "Folder", "", "", Set.of("simple-files"), false, "", true);
    }

    /** Types {@code text} in the filter of {@code chooser}, for a test of another package. */
    public static void filter(TemplateChooserPage chooser, String text) {
        chooser.filterField().setText(text);
    }

    /** The projects {@code chooser} lists, for a test of another package. */
    public static List<FileObject> projects(TemplateChooserPage chooser) {
        return List.copyOf(chooser.projectBox().getItems());
    }

    /** The project the box of {@code chooser} shows: the one of its selected row. */
    public static FileObject shownProject(TemplateChooserPage chooser) {
        return chooser.projectBox().getSelectionModel().getSelectedItem();
    }

    /** A creator that creates an empty file, or the folder, and keeps the requests it was given. */
    public static final class Creator implements TemplateCreator {

        /** The requests, in the order they came. */
        public final List<TemplateRequest> requests = new ArrayList<>();

        @Override
        public List<FileObject> create(TemplateRequest request) throws IOException {
            requests.add(request);
            Template template = request.template();
            if (template.folder()) {
                return List.of(FileUtil.createFolder(request.folder(), request.name()));
            }
            return List.of(request.folder().createData(
                    NewFileNames.fileName(request.name(), template.extension())));
        }
    }
}
