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

import java.util.List;
import java.util.Set;
import javafx.scene.Node;
import org.junit.Test;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Content sources and source handlers are neutral, lookup-backed contracts. */
public class SourceContractTest {

    @Test
    public void sourceCarriesKindAndLookupData() {
        Lookup explicit = Lookups.fixed("a");
        ContentSource fromLookup = ContentSource.of(TransferKind.TEXT, explicit);
        assertEquals(TransferKind.TEXT, fromLookup.kind());
        assertSame(explicit, fromLookup.data());

        ContentSource files = ContentSource.of(TransferKind.FILES, "one", "two");
        assertEquals(TransferKind.FILES, files.kind());
        assertEquals(List.of("one", "two"), files.data().lookupAll(String.class).stream().toList());
        assertThrows(NullPointerException.class,
                () -> ContentSource.of(null, Lookup.EMPTY));
        assertThrows(NullPointerException.class,
                () -> ContentSource.of(TransferKind.TEXT, (Lookup) null));
        assertThrows(NullPointerException.class,
                () -> ContentSource.of(TransferKind.TEXT, "one", null));
    }

    @Test
    public void sourceHandlerDefaultsAreNonRestrictive() throws Exception {
        SourceHandler handler = new SourceHandler() {
            @Override
            public Set<TransferKind> sourceKinds() {
                return Set.of(TransferKind.URIS);
            }

            @Override
            public List<Content> open(ContentSource source) {
                return List.of();
            }
        };
        ContentSource source = ContentSource.of(TransferKind.URIS, "https://example.test");
        assertEquals(0, handler.priority());
        assertTrue(handler.canHandle(source));
        assertTrue(handler.open(source).isEmpty());
    }

    @Test
    public void contentManagerHasAnExtensibleSourceOpenEntry() {
        ContentManager manager = new ContentManager() {
            @Override
            public void open(Content content) {
            }

            @Override
            public void close(Content content) {
            }

            @Override
            public java.util.Optional<Content> find(ContentId id) {
                return java.util.Optional.empty();
            }

            @Override
            public List<Content> openContent() {
                return List.of();
            }

            @Override
            public javafx.beans.value.ObservableValue<Content> activeContent() {
                return null;
            }
        };
        assertThrows(UnsupportedOperationException.class,
                () -> manager.open(ContentSource.of(TransferKind.TEXT, "hello")));
    }

    @Test
    public void baseContentDoesNotRequireAFile() {
        Content content = new Content() {
            @Override
            public ContentId id() {
                return ContentId.of("test:virtual");
            }

            @Override
            public String instanceKey() {
                return "virtual-1";
            }

            @Override
            public ContentKind kind() {
                return ContentKind.CANVAS;
            }

            @Override
            public String title() {
                return "Virtual";
            }

            @Override
            public Node node() {
                return null;
            }

            @Override
            public Lookup getLookup() {
                return Lookup.EMPTY;
            }

            @Override
            public ContentRequirements requirements() {
                return ContentRequirements.SESSION_ONLY;
            }

            @Override
            public boolean canClose() {
                return true;
            }

            @Override
            public void close() {
            }

            @Override
            public ContentState saveState() {
                return ContentState.empty(id(), instanceKey());
            }

            @Override
            public void dispose() {
            }
        };
        assertEquals(ContentKind.CANVAS, content.kind());
    }
}
