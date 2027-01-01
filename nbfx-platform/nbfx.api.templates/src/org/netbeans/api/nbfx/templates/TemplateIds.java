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

/**
 * The ids of the templates every application has, whatever its modules: the
 * {@linkplain Template#id() paths} to find them by.
 *
 * @since 1.0
 */
public final class TemplateIds {

    /** The folder all templates are registered under in the configuration. */
    public static final String ROOT = "Templates";

    /** An empty folder. */
    public static final String FOLDER = "Templates/Other/Folder";

    /** An empty file, of any name and extension. */
    public static final String EMPTY_FILE = "Templates/Other/file";

    private TemplateIds() {
    }
}
