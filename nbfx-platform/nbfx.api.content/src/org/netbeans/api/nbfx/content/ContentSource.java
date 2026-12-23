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
package org.netbeans.api.nbfx.content;

import java.util.Objects;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

/**
 * A neutral request to open content from a source. The {@link TransferKind} classifies the source
 * (files, URIs, text, content/nodes or a product-defined kind); the data lookup exposes the
 * concrete values so a {@link SourceHandler} can decide whether and how to open it. A multi-file
 * source carries every file in the lookup so one handler can create several contents.
 * <p>
 * The source does not require a file: files, URIs, text and arbitrary content/node sources all
 * travel through the same value, and handlers only depend on the data types they understand.
 *
 * @param kind the source classification
 * @param data the source data, never {@code null}
 * @since 1.7
 */
public record ContentSource(TransferKind kind, Lookup data) {

    /** Creates a content source. */
    public ContentSource {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(data, "data");
    }

    /** Creates a source over an explicit lookup. */
    public static ContentSource of(TransferKind kind, Lookup data) {
        return new ContentSource(kind, data);
    }

    /** Creates a source over {@code data} items. */
    public static ContentSource of(TransferKind kind, Object... data) {
        Objects.requireNonNull(data, "data");
        for (int i = 0; i < data.length; i++) {
            Objects.requireNonNull(data[i], "data[" + i + "]");
        }
        return new ContentSource(kind, Lookups.fixed(data));
    }
}
