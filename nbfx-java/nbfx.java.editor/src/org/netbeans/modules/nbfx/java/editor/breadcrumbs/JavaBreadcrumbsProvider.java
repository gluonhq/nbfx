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
package org.netbeans.modules.nbfx.java.editor.breadcrumbs;
import org.netbeans.modules.nbfx.java.model.JavaFiles;
import org.netbeans.spi.nbfx.editor.CachingBreadcrumbsProvider;

import org.netbeans.api.nbfx.progress.Cancellation;
import org.netbeans.api.nbfx.breadcrumbs.BreadcrumbElement;
import org.netbeans.api.nbfx.breadcrumbs.BreadcrumbsContext;
import org.netbeans.api.nbfx.breadcrumbs.BreadcrumbsProvider;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.lookup.ServiceProvider;

import java.util.List;

/**
 * Breadcrumbs provider for Java source files.
 *
 * <p>Delegates the parse and tree construction to {@link JavaBreadcrumbsScanner};
 * caching and caret descent come from {@link CachingBreadcrumbsProvider}.</p>
 */
@ServiceProvider(service = BreadcrumbsProvider.class)
public final class JavaBreadcrumbsProvider extends CachingBreadcrumbsProvider {

    public JavaBreadcrumbsProvider() {
        super("java");
    }

    @Override
    public List<BreadcrumbElement> scan(BreadcrumbsContext context, Cancellation cancellation) {
        FileObject file = context.fileObject();
        if (JavaFiles.isOfConfiguration(file)
                || FileUtil.toFile(file) == null && FileUtil.getArchiveFile(file) == null) {
            // On no disk and in no archive - the text of an earlier revision in a diff: it belongs
            // to no project, so there is no class path to parse it with.
            return List.of();
        }
        return JavaBreadcrumbsScanner.scan(context, cancellation);
    }
}
