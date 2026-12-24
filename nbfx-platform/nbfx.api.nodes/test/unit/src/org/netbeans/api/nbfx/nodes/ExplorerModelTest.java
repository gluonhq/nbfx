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
package org.netbeans.api.nbfx.nodes;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** The explorer model works headlessly: nodes, child snapshots, listeners and selection context. */
public class ExplorerModelTest {

    @Test
    public void nodeDefaultsAreLeafAndLookupBacked() {
        NodeModel leaf = new NodeModel() {
            @Override
            public String id() {
                return "leaf";
            }

            @Override
            public String displayName() {
                return "Leaf";
            }
        };
        assertEquals("leaf", leaf.id());
        assertEquals("Leaf", leaf.displayName());
        assertNull(leaf.icon());
        assertTrue(leaf.children().children().isEmpty());
        assertSame(Lookup.EMPTY, leaf.getLookup());
        assertSame(ChildrenModel.empty(), leaf.children());
    }

    @Test
    public void simpleNodeCarriesMetadataChildrenAndLookup() {
        SimpleNodeModel child = new SimpleNodeModel("child", "Child");
        Lookup lookup = Lookups.fixed("selection");
        ResourceRef icon = ResourceRef.of("test", "icons/node.png");
        SimpleNodeModel parent = new SimpleNodeModel("parent", "Parent", icon,
                new SimpleChildrenModel(List.of(child)), lookup);

        assertEquals("parent", parent.id());
        assertEquals("Parent", parent.displayName());
        assertEquals(icon, parent.icon());
        assertEquals(List.of(child), parent.children().children());
        assertSame(lookup, parent.getLookup());
        assertEquals("child", child.id());
        assertTrue(child.children().children().isEmpty());
        SimpleNodeModel emptyNode = new SimpleNodeModel("empty", "Empty", null, null, null);
        assertSame(ChildrenModel.empty(), emptyNode.children());
        assertSame(Lookup.EMPTY, emptyNode.getLookup());
        assertThrows(NullPointerException.class,
                () -> new SimpleNodeModel(null, "Display"));
        assertThrows(NullPointerException.class,
                () -> new SimpleNodeModel("id", null));
        assertThrows(IllegalArgumentException.class,
                () -> new SimpleNodeModel(" ", "Display"));
        assertThrows(IllegalArgumentException.class,
                () -> new SimpleNodeModel("id", " "));
    }

    @Test
    public void childrenNotifyOncePerChangeAndAreImmutable() {
        SimpleNodeModel first = new SimpleNodeModel("first", "First");
        SimpleNodeModel second = new SimpleNodeModel("second", "Second");
        SimpleChildrenModel model = new SimpleChildrenModel(List.of(first));
        AtomicInteger changes = new AtomicInteger();
        Runnable listener = changes::incrementAndGet;
        model.addChangeListener(listener);

        List<NodeModel> snapshot = model.children();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(second));
        model.setChildren(List.of(first));
        assertEquals(0, changes.get());
        model.setChildren(List.of(first, second));
        assertEquals(1, changes.get());
        assertEquals(List.of(first, second), model.children());
        assertThrows(UnsupportedOperationException.class,
                () -> model.children().add(new SimpleNodeModel("third", "Third")));

        model.removeChangeListener(listener);
        model.setChildren(List.of(second));
        assertEquals(1, changes.get());
        assertThrows(NullPointerException.class, () -> model.addChangeListener(null));
        assertThrows(NullPointerException.class, () -> new SimpleChildrenModel(null));
        List<NodeModel> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> model.setChildren(withNull));
    }

    @Test
    public void failingListenerIsLoggedAndDoesNotStopOthers() {
        SimpleNodeModel first = new SimpleNodeModel("first", "First");
        SimpleNodeModel second = new SimpleNodeModel("second", "Second");
        SimpleChildrenModel model = new SimpleChildrenModel();
        AtomicInteger changes = new AtomicInteger();
        model.addChangeListener(() -> {
            throw new IllegalStateException("broken observer");
        });
        model.addChangeListener(changes::incrementAndGet);
        model.setChildren(List.of(first));
        assertEquals(1, changes.get());
        model.setChildren(List.of(second));
        assertEquals(2, changes.get());
    }

    @Test
    public void childFactoryBuildsAHeadlessTree() {
        SimpleNodeModel leaf = new SimpleNodeModel("leaf", "Leaf");
        ChildFactory leaves = parent -> new SimpleChildrenModel(List.of(leaf));
        SimpleNodeModel root = new SimpleNodeModel("root", "Root", null, null, null);
        SimpleNodeModel branch = new SimpleNodeModel("branch", "Branch", null, leaves.create(root), null);
        SimpleNodeModel tree = new SimpleNodeModel("tree", "Tree", null,
                new SimpleChildrenModel(List.of(branch)), null);

        assertEquals(List.of(branch), tree.children().children());
        assertEquals(List.of(leaf), branch.children().children());
        assertSame(leaves.create(root).children().get(0), leaf);
    }

    @Test
    public void explorerContextCopiesSelectionAndRequiresLookup() {
        SimpleNodeModel first = new SimpleNodeModel("first", "First");
        SimpleNodeModel second = new SimpleNodeModel("second", "Second");
        Lookup merged = Lookups.fixed(first.getLookup(), second.getLookup());
        ExplorerContext context = new ExplorerContext(List.of(first, second), merged, second);

        assertEquals(List.of(first, second), context.selected());
        assertSame(merged, context.mergedLookup());
        assertSame(second, context.focusOwner());
        assertThrows(UnsupportedOperationException.class, () -> context.selected().add(first));
        assertThrows(NullPointerException.class,
                () -> new ExplorerContext(null, Lookup.EMPTY, null));
        assertThrows(NullPointerException.class,
                () -> new ExplorerContext(List.of(), null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new ExplorerContext(List.of(first, first), merged, first));
        assertThrows(IllegalArgumentException.class,
                () -> new ExplorerContext(List.of(first,
                        new SimpleNodeModel("first", "First duplicate")), merged, first));
        List<NodeModel> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class,
                () -> new ExplorerContext(withNull, Lookup.EMPTY, null));
        NodeModel nullId = new NodeModel() {
            @Override
            public String id() {
                return null;
            }

            @Override
            public String displayName() {
                return "No id";
            }
        };
        assertThrows(NullPointerException.class,
                () -> new ExplorerContext(List.of(nullId), Lookup.EMPTY, null));
        ExplorerContext empty = ExplorerContext.empty();
        assertTrue(empty.selected().isEmpty());
        assertSame(Lookup.EMPTY, empty.mergedLookup());
        assertNull(empty.focusOwner());
        assertFalse(empty.selected().contains(first));
    }
}
