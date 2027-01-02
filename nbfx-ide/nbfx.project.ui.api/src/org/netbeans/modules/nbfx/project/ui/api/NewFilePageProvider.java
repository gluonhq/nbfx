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

import org.netbeans.api.nbfx.templates.Template;

/**
 * Gives New File the page of the templates it knows how to ask for: a language module gives the
 * page of its files - for Java, the one with the source root and the package. A template no
 * provider handles has the page of New File itself, which asks for a name and a folder, when it
 * needs no more than that.
 *
 * <p>Register implementations via {@code @ServiceProvider(service = NewFilePageProvider.class)}.</p>
 */
public interface NewFilePageProvider {

    /**
     * Whether this provider has a page for {@code template}. Asked for every template when
     * they are listed, from any thread: it looks at the template and nothing else.
     */
    boolean handles(Template template);

    /**
     * The page for {@code template}, which this provider {@linkplain #handles handles}, to
     * create in {@code place}. Called on the JavaFX thread.
     */
    NewFilePage createPage(Template template, NewFilePlace place);

    /**
     * Whether {@code template}, which this provider {@linkplain #handles handles}, is one to
     * put forward for {@code place}: the New menu of a folder lists a template only where it
     * is, so that a Java class is not offered among the resources, nor what goes with the
     * resources among the sources. The chooser lists it all the same, and the page puts it
     * where it goes. Everywhere by default. It looks at the project and the folder, and
     * creates nothing.
     *
     * @since 1.6
     */
    default boolean appliesTo(Template template, NewFilePlace place) {
        return true;
    }
}
