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
package org.netbeans.modules.nbfx.platform.shell;

import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.junit.Test;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.netbeans.api.nbfx.content.ContentId;
import org.netbeans.api.nbfx.content.ContentKind;
import org.netbeans.api.nbfx.content.DockPlacement;
import org.netbeans.api.nbfx.content.TransferMode;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.shell.AreaState;
import org.netbeans.api.nbfx.shell.DockDecision;
import org.netbeans.api.nbfx.shell.DockPolicy;
import org.netbeans.api.nbfx.shell.DockPolicySpec;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.DockRequest;
import org.netbeans.api.nbfx.shell.DockResult;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.TabHomeResolver;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.ViewContent;
import org.netbeans.modules.nbfx.platform.content.DefaultContentManager;
import org.openide.util.lookup.Lookups;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The public {@link WindowManager} exposes dock group and content operations by stable identity.
 */
public class WindowManagerTest {

    @Test
    public void exposesGroupAndContentOperations() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            NbfxTabPane custom = new NbfxTabPane(PaneRole.of("TEST_PRIMARY"));
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewProvider view = new FakeView("demo.view", "Demo");
                ViewContent content = new ViewContent(view);
                ContentId contentId = content.id();
                contentManager.open(content);

                Tab viewTab = new Tab(view.getTitle());
                NbfxTabPane.setViewId(viewTab, view.getId());
                NbfxTabPane.attachTab(main, viewTab);

                assertTrue(manager.groups().contains(main.groupId()));
                assertSame(main.groupId(), manager.groupOf(contentId).orElseThrow());
                assertSame(main.groupId(), manager.primary(PaneRole.MAIN).orElseThrow());
                assertSame(custom.groupId(), manager.primary(custom.role()).orElseThrow());

                DockGroupId otherGroup = other.groupId();
                manager.move(contentId, otherGroup, 0);
                assertSame(otherGroup, manager.groupOf(contentId).orElseThrow());
                assertEquals(0, other.getTabs().indexOf(viewTab));

                Tab second = new Tab("second");
                NbfxTabPane.setViewId(second, "other.view");
                NbfxTabPane.attachTab(other, second);
                assertSame(second, other.getSelectionModel().getSelectedItem());
                manager.select(contentId);
                assertSame(viewTab, other.getSelectionModel().getSelectedItem());

                manager.attach(contentId, main.groupId(), -1);
                assertSame(main.groupId(), manager.groupOf(contentId).orElseThrow());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                NbfxTabPane.unregister(custom);
            }
            return null;
        });
    }

    @Test
    public void dockedGroupsHaveUniqueStableIdentities() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane first = new NbfxTabPane(PaneRole.DOCKED);
            NbfxTabPane second = new NbfxTabPane(PaneRole.DOCKED);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("docked.identity", "Identity"));
                contentManager.open(content);
                Tab tab = new Tab("Identity");
                NbfxTabPane.setViewId(tab, "docked.identity");
                NbfxTabPane.attachTab(main, tab);

                assertTrue(!first.groupId().equals(second.groupId()));
                assertTrue(manager.groups().containsAll(List.of(first.groupId(), second.groupId())));
                manager.move(content.id(), second.groupId(), 0);
                assertEquals(second.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(tab), second.getTabs());
                assertTrue(first.getTabs().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(first);
                NbfxTabPane.unregister(second);
            }
            return null;
        });
    }

    @Test
    public void closeGroupUsesExistingTabCloseLifecycle() throws InterruptedException {
        AtomicReference<NbfxTabPane> paneRef = new AtomicReference<>();
        AtomicReference<DefaultWindowManager> managerRef = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = new NbfxTabPane(PaneRole.MAIN);
            paneRef.set(pane);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager());
            managerRef.set(manager);
            NbfxTabPane.attachTab(pane, new Tab("First"));
            NbfxTabPane.attachTab(pane, new Tab("Second"));
            manager.closeGroup(pane.groupId());
            manager.closeGroup(DockGroupId.of("nbfx:missing"));
            return null;
        });
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = paneRef.get();
            try {
                assertTrue(pane.getTabs().isEmpty());
            } finally {
                NbfxTabPane.unregister(pane);
            }
            return null;
        });
    }

    @Test
    public void dockPolicyCanReject() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager,
                        () -> List.of(request -> DockDecision.reject("dock.policy.denied")));
                ViewContent content = new ViewContent(new FakeView("policy.view", "Policy"));
                contentManager.open(content);
                Tab tab = new Tab("Policy");
                NbfxTabPane.setViewId(tab, "policy.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(request);
                assertTrue(!decision.allowed());
                assertEquals("dock.policy.denied", decision.reasonKey());
                DockResult result = manager.dock(request);
                assertTrue(!result.decision().allowed());
                assertSame(main.groupId(), manager.groupOf(content.id()).orElseThrow());

                manager.move(content.id(), other.groupId(), 0);
                assertSame("policy rejects a keyboard move", main.groupId(),
                        manager.groupOf(content.id()).orElseThrow());
                manager.attach(content.id(), other.groupId(), 0);
                assertSame("policy rejects a tab-strip attach", main.groupId(),
                        manager.groupOf(content.id()).orElseThrow());
                assertNull("policy rejects a float gesture",
                        ((DefaultWindowManager) manager).floatContentAtForGesture(
                                content.id(), 10, 10));
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void canDockAndDockIntoExistingGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("dock.view", "Dock"));
                contentManager.open(content);
                Tab tab = new Tab("Dock");
                NbfxTabPane.setViewId(tab, "dock.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(request);
                assertTrue(decision.allowed());

                DockResult result = manager.dock(request);
                assertTrue(result.decision().allowed());
                assertEquals(other.groupId(), result.group());
                assertEquals(other.groupId(), manager.groupOf(content.id()).orElseThrow());

                DockRequest missing = new DockRequest(ContentId.of("nbfx:view.missing"), null, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(missing).allowed());
                assertTrue(!manager.dock(missing).decision().allowed());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void docksBeforeAndAfterTargetContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent target = new ViewContent(new FakeView("relative.target", "Target"));
                ViewContent source = new ViewContent(new FakeView("relative.source", "Source"));
                contentManager.open(target);
                contentManager.open(source);
                Tab targetTab = new Tab("Target");
                Tab sourceTab = new Tab("Source");
                NbfxTabPane.setViewId(targetTab, "relative.target");
                NbfxTabPane.setViewId(sourceTab, "relative.source");
                NbfxTabPane.attachTab(main, targetTab);
                NbfxTabPane.attachTab(other, sourceTab);

                DockRequest before = new DockRequest(source.id(), other.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.BEFORE, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(before).allowed());
                DockResult beforeResult = manager.dock(before);
                assertTrue(beforeResult.decision().allowed());
                assertEquals(main.groupId(), beforeResult.group());
                assertEquals(List.of(sourceTab, targetTab), main.getTabs());

                DockRequest after = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.AFTER, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(after).allowed());
                DockResult afterResult = manager.dock(after);
                assertTrue(afterResult.decision().allowed());
                assertEquals(List.of(targetTab, sourceTab), main.getTabs());

                DockRequest beforeAgain = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.BEFORE, TransferMode.MOVE, Set.of());
                assertTrue(manager.dock(beforeAgain).decision().allowed());
                assertEquals(List.of(sourceTab, targetTab), main.getTabs());

                DockRequest missingTarget = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), ContentId.of("nbfx:view.missing"), DockPlacement.BEFORE,
                        TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(missingTarget).allowed());
                DockRequest selfTarget = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), source.id(), DockPlacement.AFTER, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(selfTarget).allowed());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void docksWithSplitAndEdgePlacements() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);

                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("split.view", "Split"));
                contentManager.open(content);
                Tab tab = new Tab("Split");
                NbfxTabPane.setViewId(tab, "split.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest split = new DockRequest(content.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(split);
                assertTrue(decision.allowed());
                DockResult result = manager.dock(split);
                assertTrue(result.decision().allowed());
                DockGroupId createdGroup = result.group();
                assertTrue(createdGroup != null && !createdGroup.equals(main.groupId()));
                assertEquals(createdGroup, manager.groupOf(content.id()).orElseThrow());

                DockRequest edge = new DockRequest(content.id(), createdGroup, PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(edge).allowed());
                DockResult edgeResult = manager.dock(edge);
                assertTrue(edgeResult.decision().allowed());
                assertEquals(edgeResult.group(), manager.groupOf(content.id()).orElseThrow());

                DockRequest unsupported = new DockRequest(content.id(), null, null,
                        main.groupId(), DockPlacement.NEW_WINDOW, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(unsupported).allowed());
            } finally {
                for (javafx.scene.control.TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void dockRequestFloatsContentAndHonorsPolicy() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("dock.float", "Float"));
                contentManager.open(content);
                Tab tab = new Tab("Float");
                NbfxTabPane.setViewId(tab, "dock.float");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        null, DockPlacement.FLOAT, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(request).allowed());
                DockResult result = manager.dock(request);
                assertTrue(result.decision().allowed());
                assertEquals(DockPlacement.FLOAT, result.decision().placement());
                assertEquals(result.group(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(1, manager.windows().size());

                DefaultWindowManager rejecting = new DefaultWindowManager(contentManager,
                        () -> List.of(r -> DockDecision.reject("dock.policy.denied")));
                assertTrue(!rejecting.canDock(request).allowed());
                assertTrue(!rejecting.dock(request).decision().allowed());
                assertEquals(1, manager.windows().size());
            } finally {
                if (manager != null) {
                    manager.windows().forEach(DockWindow::close);
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatsContentAndRedocksIntoGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.content", "Float"));
                contentManager.open(content);
                Tab tab = new Tab("Float");
                NbfxTabPane.setViewId(tab, "float.content");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(), floatingOptions());
                DockGroupId floatingGroup = manager.groupOf(content.id()).orElseThrow();
                assertTrue(window.window().isShowing());
                assertEquals(WindowKind.FLOATING, window.kind());
                assertEquals(LayoutNode.group(floatingGroup), window.layout());
                assertEquals(floatingGroup, manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(window), manager.windows());
                WindowState state = window.state();
                assertTrue(state.areas().getFirst().detached());
                assertEquals(floatingGroup.value(), state.areas().getFirst().areaId());
                assertTrue(window.content().root() instanceof TabPane);

                window.hide();
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());

                DockRequest request = new DockRequest(content.id(), floatingGroup, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockResult result = manager.redock(window, request);
                assertTrue(result.decision().allowed());
                assertEquals(other.groupId(), result.group());
                assertEquals(other.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void dockWindowHideShowAndCloseStayManaged() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.lifecycle", "Lifecycle"));
                contentManager.open(content);
                Tab tab = new Tab("Lifecycle");
                NbfxTabPane.setViewId(tab, "float.lifecycle");
                NbfxTabPane.attachTab(main, tab);

                ResourceRef icon = ResourceRef.of("org.netbeans.modules.nbfx.api.views",
                        "org/netbeans/api/nbfx/icons/file_view.png");
                WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, "Floating",
                        icon, null, false, 400, 300, true, false, WindowDecoration.UNDECORATED);
                DockWindow window = manager.floatContent(content.id(), options);
                javafx.stage.Stage stage = (javafx.stage.Stage) window.window();
                assertEquals(javafx.stage.StageStyle.UNDECORATED, stage.getStyle());
                assertFalse(stage.getIcons().isEmpty());
                assertTrue(stage.getIcons().getFirst().getUrl().endsWith(icon.path()));
                assertEquals("0", window.content().saveState().payload().get("selectedTab"));
                window.hide();
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());
                assertEquals(window.layout(), LayoutNode.group(manager.groupOf(content.id()).orElseThrow()));

                window.show();
                assertTrue(window.window().isShowing());
                window.close();
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
                try {
                    window.show();
                    fail("a closed window was shown again");
                } catch (IllegalStateException expected) {
                    // as documented
                }
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingPermanentPaneStaysOutWhenTabMovesWithinItsGroup() throws InterruptedException {
        NbfxTabPane[] panes = new NbfxTabPane[2];
        DockWindow[] window = new DockWindow[1];
        try {
            JavaFxTestSupport.onFx(() -> {
                NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
                NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
                panes[0] = main;
                panes[1] = navigator;
                DefaultContentManager contentManager = new DefaultContentManager();
                java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                created.put(PaneRole.MAIN.name(), main);
                created.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), created);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.primary", "Projects"));
                contentManager.open(content);
                Tab tab = new Tab("Projects");
                NbfxTabPane.setViewId(tab, "float.primary");
                NbfxTabPane.attachTab(navigator, tab);

                DockGroupId group = navigator.groupId();
                window[0] = manager.floatGroup(group, floatingOptions());
                assertTrue(window[0].window().isShowing());
                assertFalse(Docking.area().contains(navigator));

                // Reordering the only tab removes and re-adds it within the floating group.
                NbfxTabPane.moveTab(navigator, tab, 0);
                assertFalse("the floating permanent pane is not pulled back",
                        Docking.area().contains(navigator));
                assertTrue(window[0].window().isShowing());
                assertEquals(List.of(tab), navigator.getTabs());
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                assertFalse(Docking.area().contains(panes[1]));
                assertTrue(window[0].window().isShowing());

                // Closing the floating window releases the permanent pane to be shown again.
                window[0].close();
                assertFalse(window[0].window().isShowing());
                assertTrue(Docking.area().isPrimaryHidden(panes[1]));
                Docking.area().showPrimary(panes[1]);
                assertTrue(Docking.area().contains(panes[1]));
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                if (window[0] != null && window[0].window().isShowing()) {
                    window[0].close();
                }
                if (panes[1] != null) {
                    NbfxTabPane.unregister(panes[1]);
                }
                if (panes[0] != null) {
                    NbfxTabPane.unregister(panes[0]);
                }
                disposeDocking();
                return null;
            });
        }
    }

    @Test
    public void windowsEnumeratesMainBeforeFloating() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            Stage stage = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                org.netbeans.modules.nbfx.platform.workspace.DockArea<TabPane> area =
                        Docking.create(new WindowComposition(List.of(), null), panes);
                SlidingArea slides = Docking.runtime().slides();
                stage = new Stage();
                stage.setScene(new Scene(slides, 800, 600));
                stage.show();
                WindowState shellState = new WindowState(List.of(), 10, 20, 900, 700,
                        true, java.util.Map.of("view", "state"), "test.profile");
                manager = new DefaultWindowManager(contentManager, () -> List.of(), () -> shellState);
                ViewContent content = new ViewContent(new FakeView("main.window", "Main"));
                contentManager.open(content);
                Tab tab = new Tab("Main");
                NbfxTabPane.setViewId(tab, "main.window");
                NbfxTabPane.attachTab(main, tab);

                List<DockWindow> initial = manager.windows();
                assertEquals(1, initial.size());
                DockWindow mainWindow = initial.getFirst();
                assertEquals(WindowKind.MAIN, mainWindow.kind());
                assertEquals("nbfx:window.main", mainWindow.id().value());
                assertSame(stage, mainWindow.window());
                assertSame(slides, mainWindow.content().root());
                assertTrue(mainWindow.layout() instanceof LayoutNode.Split);
                WindowState state = mainWindow.state();
                assertEquals(2, state.areas().size());
                assertTrue(state.areas().stream().noneMatch(AreaState::detached));
                assertEquals(10, state.x(), 0.001);
                assertEquals(20, state.y(), 0.001);
                assertEquals(900, state.width(), 0.001);
                assertEquals(700, state.height(), 0.001);
                assertTrue(state.maximized());
                assertEquals("test.profile", state.profileId());
                assertEquals("state", state.viewState().get("view"));

                DockWindow floating = manager.floatContent(content.id(), floatingOptions());
                List<DockWindow> all = manager.windows();
                assertEquals(2, all.size());
                assertSame(mainWindow, all.getFirst());
                assertSame(floating, all.get(1));
                mainWindow.hide();
                assertFalse(stage.isShowing());
                assertEquals(2, manager.windows().size());
                mainWindow.show();
                assertTrue(stage.isShowing());
            } finally {
                if (manager != null) {
                    manager.windows().stream()
                            .filter(window -> window.kind() == WindowKind.FLOATING)
                            .forEach(DockWindow::close);
                }
                if (stage != null) {
                    stage.close();
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingCloseCanHideWithoutClosingContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("close.hide", "Hide"));
                contentManager.open(content);
                Tab tab = new Tab("Hide");
                NbfxTabPane.setViewId(tab, "close.hide");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(),
                        floatingOptions(WindowClosePolicy.HIDE));
                DockGroupId floatingGroup = manager.groupOf(content.id()).orElseThrow();
                Stage stage = (Stage) window.window();
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());
                assertEquals(floatingGroup, manager.groupOf(content.id()).orElseThrow());

                DockRequest request = new DockRequest(content.id(), floatingGroup, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(manager.redock(window, request).decision().allowed());
                assertTrue(manager.windows().isEmpty());
            } finally {
                if (manager != null) {
                    manager.windows().forEach(DockWindow::close);
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingCloseCanRedockContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("close.redock", "Redock"));
                contentManager.open(content);
                Tab tab = new Tab("Redock");
                NbfxTabPane.setViewId(tab, "close.redock");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                Stage stage = (Stage) window.window();
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                assertFalse(window.window().isShowing());
                assertEquals(main.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(tab), main.getTabs());
                assertTrue(manager.windows().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatsGroupAndRedocksToEdgePreservingGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.group", "Group"));
                contentManager.open(content);
                Tab tab = new Tab("Group");
                NbfxTabPane.setViewId(tab, "float.group");
                NbfxTabPane.attachTab(main, tab);

                DockRequest split = new DockRequest(content.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of());
                DockGroupId group = manager.dock(split).group();
                NbfxTabPane docked = (NbfxTabPane) tab.getTabPane();
                DockWindow window = manager.floatGroup(group, floatingOptions());
                assertTrue(window.window().isShowing());
                assertFalse(Docking.area().contains(docked));
                assertEquals(group, manager.groupOf(content.id()).orElseThrow());
                assertEquals(LayoutNode.group(group), window.layout());

                DockRequest edge = new DockRequest(content.id(), group, PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                DockResult result = manager.redock(window, edge);
                assertTrue(result.decision().allowed());
                assertEquals(group, result.group());
                assertTrue(Docking.area().contains(docked));
                assertEquals(group, manager.groupOf(content.id()).orElseThrow());
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
            } finally {
                for (javafx.scene.control.TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatsMainGroupAsTabsInANewWindow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.main", "Main group"));
                contentManager.open(content);
                Tab tab = new Tab("Main group");
                NbfxTabPane.setViewId(tab, "float.main");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatGroup(main.groupId(), floatingOptions());
                assertTrue("main group floats", window.window().isShowing());
                assertTrue("main pane is empty after the float", main.getTabs().isEmpty());
                assertNotSame("the main pane itself is not moved", main, window.content().root());
                assertEquals(window.content().root(), tab.getTabPane());
                window.dispose();
            } finally {
                for (javafx.scene.control.TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }


    @Test
    public void restrictedPolicyRedocksOnCloseToTabHome() throws InterruptedException {
        AtomicReference<Tab> homeTab = new AtomicReference<>();
        AtomicReference<TabPane> homePane = new AtomicReference<>();
        TabHomeResolver resolver = candidate -> candidate == homeTab.get() ? homePane.get() : null;
        MockLookup.setInstances(new DefaultWindowEnvironment(Lookups.fixed(resolver)));
        try {
            JavaFxTestSupport.onFx(() -> {
                NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
                NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
                DefaultContentManager contentManager = new DefaultContentManager();
                DockWindow window = null;
                try {
                    java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                    created.put(PaneRole.MAIN.name(), main);
                    created.put(PaneRole.NAVIGATOR.name(), navigator);
                    Docking.create(new WindowComposition(List.of(), null), created);
                    DockPolicySpec spec = new DockPolicySpec(Set.of(), Set.of(PaneRole.NAVIGATOR),
                            Set.of(), Set.of(), false, true);
                    DockPolicy policy = DockPolicy.fromSpec(spec,
                            id -> Optional.of(ContentKind.VIEW), WindowManagerTest::roleOfGroup);
                    DefaultWindowManager manager = new DefaultWindowManager(contentManager,
                            () -> List.of(policy));
                    ViewContent content = new ViewContent(new FakeView("redock.home", "Projects"));
                    contentManager.open(content);
                    Tab tab = new Tab("Projects");
                    NbfxTabPane.setViewId(tab, "redock.home");
                    NbfxTabPane.attachTab(navigator, tab);
                    homeTab.set(tab);
                    homePane.set(navigator);

                    window = manager.floatContent(content.id(),
                            floatingOptions(WindowClosePolicy.REDOCK));
                    assertTrue(window.window().isShowing());
                    assertTrue(navigator.getTabs().isEmpty());

                    window.close();
                    assertFalse(window.window().isShowing());
                    assertSame(navigator, tab.getTabPane());
                    assertEquals(List.of(tab), navigator.getTabs());
                    assertTrue(manager.windows().stream()
                            .noneMatch(w -> w.kind() == WindowKind.FLOATING));
                } finally {
                    homeTab.set(null);
                    homePane.set(null);
                    if (window != null && window.window().isShowing()) {
                        NbfxTabPane.closeFloatingPane((NbfxTabPane) window.content().root(), true);
                    }
                    NbfxTabPane.unregister(main);
                    NbfxTabPane.unregister(navigator);
                    disposeDocking();
                }
                return null;
            });
        } finally {
            MockLookup.setInstances();
        }
    }

    @Test
    public void restrictedPolicyRejectsFloatRoutes() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                created.put(PaneRole.MAIN.name(), main);
                created.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), created);
                DockPolicySpec spec = new DockPolicySpec(Set.of(), Set.of(), Set.of(), Set.of(),
                        true, false);
                DockPolicy policy = DockPolicy.fromSpec(spec,
                        id -> Optional.of(ContentKind.VIEW), WindowManagerTest::roleOfGroup);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager,
                        () -> List.of(policy));
                ViewContent content = new ViewContent(new FakeView("float.denied", "Denied"));
                contentManager.open(content);
                Tab tab = new Tab("Denied");
                NbfxTabPane.setViewId(tab, "float.denied");
                NbfxTabPane.attachTab(main, tab);

                DockDecision decision = manager.canDock(new DockRequest(content.id(),
                        main.groupId(), null, null, DockPlacement.FLOAT, TransferMode.MOVE,
                        Set.of()));
                assertFalse(decision.allowed());
                assertEquals("dock.policy.float", decision.reasonKey());
                assertThrows(IllegalArgumentException.class,
                        () -> manager.floatContent(content.id(), floatingOptions()));
                assertNull(manager.floatContentAtForGesture(content.id(), 20, 30));
                assertNotNull(main.getAccessibleText());
                assertTrue(main.getAccessibleText().contains("dock.policy.float"));
                assertThrows(IllegalArgumentException.class,
                        () -> manager.floatGroup(main.groupId(), floatingOptions()));
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingMainGroupRedocksWhenCrossAreaIsDisabled() throws InterruptedException {
        AtomicReference<Set<Tab>> homeTabs = new AtomicReference<>(Set.of());
        AtomicReference<TabPane> homePane = new AtomicReference<>();
        TabHomeResolver resolver = candidate -> homeTabs.get().contains(candidate) ? homePane.get() : null;
        MockLookup.setInstances(new DefaultWindowEnvironment(Lookups.fixed(resolver)));
        try {
            JavaFxTestSupport.onFx(() -> {
                NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
                NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
                DefaultContentManager contentManager = new DefaultContentManager();
                DockWindow window = null;
                try {
                    java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                    created.put(PaneRole.MAIN.name(), main);
                    created.put(PaneRole.NAVIGATOR.name(), navigator);
                    Docking.create(new WindowComposition(List.of(), null), created);
                    DockPolicySpec spec = new DockPolicySpec(Set.of(), Set.of(), Set.of(), Set.of(),
                            false, true);
                    DockPolicy policy = DockPolicy.fromSpec(spec,
                            id -> Optional.of(ContentKind.VIEW), WindowManagerTest::roleOfGroup);
                    DefaultWindowManager manager = new DefaultWindowManager(contentManager,
                            () -> List.of(policy));
                    ViewContent first = new ViewContent(new FakeView("float.cross.one", "One"));
                    ViewContent second = new ViewContent(new FakeView("float.cross.two", "Two"));
                    contentManager.open(first);
                    contentManager.open(second);
                    Tab firstTab = new Tab("One");
                    Tab secondTab = new Tab("Two");
                    NbfxTabPane.setViewId(firstTab, "float.cross.one");
                    NbfxTabPane.setViewId(secondTab, "float.cross.two");
                    NbfxTabPane.attachTab(main, firstTab);
                    NbfxTabPane.attachTab(main, secondTab);
                    homeTabs.set(Set.of(firstTab, secondTab));
                    homePane.set(main);

                    window = manager.floatGroup(main.groupId(),
                            floatingOptions(WindowClosePolicy.REDOCK));
                    assertTrue(window.window().isShowing());
                    assertTrue(main.getTabs().isEmpty());

                    window.close();
                    assertFalse(window.window().isShowing());
                    assertEquals(2, main.getTabs().size());
                    assertTrue(main.getTabs().containsAll(List.of(firstTab, secondTab)));
                } finally {
                    homeTabs.set(Set.of());
                    homePane.set(null);
                    if (window != null && window.window().isShowing()) {
                        NbfxTabPane.closeFloatingPane((NbfxTabPane) window.content().root(), true);
                    }
                    NbfxTabPane.unregister(main);
                    NbfxTabPane.unregister(navigator);
                    disposeDocking();
                }
                return null;
            });
        } finally {
            MockLookup.setInstances();
        }
    }

    @Test
    public void refusedMoveAndRedockAnnounceReason() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DockWindow window = null;
            try {
                java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                created.put(PaneRole.MAIN.name(), main);
                created.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), created);
                DockPolicy policy = request -> request.placement() == DockPlacement.INTO_GROUP
                        && request.targetGroup() != null
                        ? DockDecision.reject("dock.policy.denied")
                        : DockDecision.allow(request.placement());
                DefaultWindowManager manager = new DefaultWindowManager(contentManager,
                        () -> List.of(policy));
                ViewContent moving = new ViewContent(new FakeView("move.refused", "Moving"));
                contentManager.open(moving);
                Tab movingTab = new Tab("Moving");
                NbfxTabPane.setViewId(movingTab, "move.refused");
                NbfxTabPane.attachTab(main, movingTab);
                main.setAccessibleText(null);

                manager.move(moving.id(), navigator.groupId(), 0);
                assertEquals(List.of(movingTab), main.getTabs());
                assertEquals("Move rejected: dock.policy.denied.", main.getAccessibleText());

                ViewContent floating = new ViewContent(new FakeView("redock.refused", "Floating"));
                contentManager.open(floating);
                Tab floatingTab = new Tab("Floating");
                NbfxTabPane.setViewId(floatingTab, "redock.refused");
                NbfxTabPane.attachTab(main, floatingTab);
                window = manager.floatContent(floating.id(), floatingOptions());
                assertTrue(window.window().isShowing());
                NbfxTabPane floatingPane = (NbfxTabPane) window.content().root();
                floatingPane.setAccessibleText(null);
                DockRequest redock = new DockRequest(floating.id(), floatingPane.groupId(),
                        PaneRole.NAVIGATOR, navigator.groupId(), DockPlacement.INTO_GROUP,
                        TransferMode.MOVE, Set.of());
                DockResult result = manager.redock(window, redock);
                assertFalse(result.decision().allowed());
                assertEquals("dock.policy.denied", result.decision().reasonKey());
                assertTrue(window.window().isShowing());
                assertEquals("Move rejected: dock.policy.denied.", floatingPane.getAccessibleText());
            } finally {
                if (window != null && window.window().isShowing()) {
                    window.close();
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void undoingMainGroupFloatReturnsOnlyTabsStillOpen() throws InterruptedException {
        NbfxTabPane[] panes = new NbfxTabPane[2];
        DockWindow[] window = new DockWindow[1];
        Tab[] tabs = new Tab[2];
        DefaultWindowManager[] manager = new DefaultWindowManager[1];
        try {
            JavaFxTestSupport.onFx(() -> {
                NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
                NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
                panes[0] = main;
                panes[1] = navigator;
                DefaultContentManager contentManager = new DefaultContentManager();
                java.util.Map<String, NbfxTabPane> created = new java.util.LinkedHashMap<>();
                created.put(PaneRole.MAIN.name(), main);
                created.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), created);
                manager[0] = new DefaultWindowManager(contentManager);
                ViewContent first = new ViewContent(new FakeView("float.undo.one", "One"));
                ViewContent second = new ViewContent(new FakeView("float.undo.two", "Two"));
                contentManager.open(first);
                contentManager.open(second);
                Tab firstTab = new Tab("One");
                Tab secondTab = new Tab("Two");
                NbfxTabPane.setViewId(firstTab, "float.undo.one");
                NbfxTabPane.setViewId(secondTab, "float.undo.two");
                NbfxTabPane.attachTab(main, firstTab);
                NbfxTabPane.attachTab(main, secondTab);
                tabs[0] = firstTab;
                tabs[1] = secondTab;

                window[0] = manager[0].floatGroup(main.groupId(), floatingOptions());
                assertTrue(window[0].window().isShowing());
                assertTrue(main.getTabs().isEmpty());
                NbfxTabPane floating = (NbfxTabPane) window[0].content().root();
                floating.getTabs().remove(secondTab);
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                assertTrue(manager[0].canUndo());
                manager[0].undo();
                assertFalse(window[0].window().isShowing());
                assertEquals(List.of(tabs[0]), panes[0].getTabs());
                assertNull(tabs[1].getTabPane());
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                if (window[0] != null && window[0].window().isShowing()) {
                    NbfxTabPane.closeFloatingPane((NbfxTabPane) window[0].content().root(), true);
                }
                if (panes[1] != null) {
                    NbfxTabPane.unregister(panes[1]);
                }
                if (panes[0] != null) {
                    NbfxTabPane.unregister(panes[0]);
                }
                disposeDocking();
                return null;
            });
        }
    }

    private static Optional<PaneRole> roleOfGroup(DockGroupId group) {
        for (TabPane pane : NbfxTabPane.tabPanes()) {
            if (pane instanceof NbfxTabPane nbfx && nbfx.groupId().equals(group)) {
                return Optional.of(nbfx.role());
            }
        }
        return Optional.empty();
    }

    private static void disposeDocking() {
        DockRuntime runtime = Docking.runtime();
        if (runtime != null) {
            runtime.dispose();
        }
    }

    private static WindowOptions floatingOptions() {
        return floatingOptions(WindowClosePolicy.CLOSE_CONTENT);
    }

    private static WindowOptions floatingOptions(WindowClosePolicy closePolicy) {
        return new WindowOptions(WindowKind.FLOATING, null, "Floating", null, null,
                false, 400, 300, true, false, null, closePolicy);
    }

    private static final class FakeView implements ViewProvider {

        private final String id;
        private final String title;

        FakeView(String id, String title) {
            this.id = id;
            this.title = title;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public String getTitle() {
            return title;
        }

        @Override
        public Node getView() {
            return new Pane();
        }
    }
}
