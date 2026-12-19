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
package org.netbeans.api.nbfx.views;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a legacy window/dock layout tree. The tree uses the persisted {@code DockTree} text form,
 * for example {@code H[0.3000](P:NAVIGATOR,P:MAIN)}. The processor writes
 * {@code NbFx/WindowLayouts/<id>} with the tree text.
 * <p>
 * New compositions select a {@link org.netbeans.api.nbfx.layout.LayoutSpec} through
 * {@code Product.layoutId()} or use the neutral layout; the legacy {@code NbFx/WindowLayouts}
 * registry is consulted only as a compatibility fallback when no layout resolves or composes.
 * Declaring a legacy {@code default} therefore does not replace the neutral layout while it
 * resolves; products needing a custom first-run layout supply a registered layout and layout id.
 *
 * @since 1.0
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
@Repeatable(WindowLayoutRegistrations.class)
public @interface WindowLayoutRegistration {

    /** Stable legacy fallback layout id; the platform fallback uses {@code default}. */
    String id() default "default";

    /** The dock tree in the persisted text form. */
    String tree();
}
