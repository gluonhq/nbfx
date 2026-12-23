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
package org.netbeans.modules.nbfx.ide.workbench;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.input.KeyCombination;
import java.lang.reflect.Proxy;
import org.junit.Test;
import org.netbeans.api.nbfx.actions.AbstractCommand;
import org.netbeans.api.nbfx.actions.ActionContext;
import org.netbeans.api.nbfx.actions.ActionRegistry;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.ContextSensitiveCommand;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.openide.util.Lookup;
import org.openide.util.lookup.AbstractLookup;
import org.openide.util.lookup.InstanceContent;
import org.openide.util.lookup.Lookups;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The IDE resolver owns the scoped commands it creates; a menu rebuild must not create a new
 * scoped command every time, and closing the chrome must dispose them.
 */
public class IdeShellCommandResolverTest {

    @Test
    public void cachesScopedCommandsAndDisposesThem() {
        TestCommand scoped = new TestCommand("edit.cut");
        TestRegistry registry = new TestRegistry();
        registry.scoped = scoped;
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry,
                new SimpleObjectProperty<>(), new SimpleBooleanProperty(false));

        assertSame(scoped, resolver.resolve("edit.cut"));
        assertSame(scoped, resolver.resolve("edit.cut"));
        assertEquals(1, registry.scopedCalls);

        resolver.close();
        assertEquals(1, scoped.disposed);
    }

    @Test
    public void fallsBackToTheRegisteredCommand() {
        TestCommand global = new TestCommand("global");
        TestRegistry registry = new TestRegistry();
        registry.register(global);
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry,
                new SimpleObjectProperty<>(), new SimpleBooleanProperty(false));

        assertSame(global, resolver.resolve("global"));
    }

    @Test
    public void resolvedContextViewFollowsTheResolversDocumentScope() {
        DocumentSensitive command = new DocumentSensitive();
        ContextRegistry registry = new ContextRegistry(command);
        SimpleObjectProperty<EditorDocument> mainScope = new SimpleObjectProperty<>();
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry, mainScope,
                new SimpleBooleanProperty(false));

        Command bound = resolver.resolve("context.document");
        assertTrue("no document in the window scope disables the command", bound.isDisabled());
        EditorDocument document = document();
        mainScope.set(document);
        assertFalse("changing the window document updates the cached command", bound.isDisabled());
        mainScope.set(null);
        assertTrue(bound.isDisabled());

        resolver.close();
    }

    @Test
    public void nullMainScopeKeepsCanonicalGlobalCommands() {
        RecordingGlobal command = new RecordingGlobal();
        ContextRegistry registry = new ContextRegistry(command);
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry, null,
                new SimpleBooleanProperty(false));
        assertSame(command, resolver.resolve("context.global"));
        resolver.close();
    }

    @Test
    public void documentBoundCommandsUseWindowDocumentWithGlobalFallback() {
        InstanceContent globalContent = new InstanceContent();
        globalContent.add("global");
        ActionContext global = new DelegatingActionContext(new AbstractLookup(globalContent));
        MockLookup.setInstances(global);
        RecordingDocument command = new RecordingDocument();
        ContextRegistry registry = new ContextRegistry(command);
        SimpleObjectProperty<EditorDocument> mainScope = new SimpleObjectProperty<>();
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry, mainScope,
                new SimpleBooleanProperty(false));
        try {
            Command bound = resolver.resolve("context.document");
            assertFalse("no document uses the global selection", bound.isDisabled());
            bound.run();
            assertEquals("global", command.seen);

            mainScope.set(document("document"));
            bound.run();
            assertEquals("document selection wins over global", "document", command.seen);

            mainScope.set(null);
            bound.run();
            assertEquals("without a document the global selection remains", "global", command.seen);
        } finally {
            resolver.close();
            MockLookup.setInstances();
        }
    }

    @Test
    public void focusDrivenCommandsFollowGlobalContextWhileEditorIsActive() {
        InstanceContent globalContent = new InstanceContent();
        globalContent.add("project-b");
        ActionContext global = new DelegatingActionContext(new AbstractLookup(globalContent));
        MockLookup.setInstances(global);
        RecordingGlobal command = new RecordingGlobal();
        ContextRegistry registry = new ContextRegistry(command);
        SimpleObjectProperty<EditorDocument> mainScope = new SimpleObjectProperty<>();
        IdeShellCommandResolver resolver = new IdeShellCommandResolver(registry, mainScope,
                new SimpleBooleanProperty(false));
        try {
            Command bound = resolver.resolve("context.global");
            bound.run();
            assertEquals("no editor uses global selection", "project-b", command.seen);

            mainScope.set(document("document-project-a"));
            bound.run();
            assertEquals("focused tree selection wins over an active editor document",
                    "project-b", command.seen);
            globalContent.remove("project-b");
            globalContent.add("project-b-selected");
            bound.run();
            assertEquals("live global changes stay followed",
                    "project-b-selected", command.seen);
        } finally {
            resolver.close();
            MockLookup.setInstances();
        }
    }

    private static EditorDocument document(Object... extras) {
        return (EditorDocument) Proxy.newProxyInstance(
                EditorDocument.class.getClassLoader(), new Class<?>[] {EditorDocument.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getLookup" -> {
                        Object[] values = new Object[extras.length + 1];
                        values[0] = proxy;
                        System.arraycopy(extras, 0, values, 1, extras.length);
                        yield Lookups.fixed(values);
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "TestDocument";
                    case "isModified", "canUndo", "canRedo", "hasSelection", "isEditable" -> false;
                    default -> null;
                });
    }

    private static final class RecordingGlobal extends ContextSensitiveCommand {

        private String seen;

        RecordingGlobal() {
            super("context.global", "Context Global", String.class);
        }

        @Override
        protected boolean isEnabled(ActionContext context) {
            return context.lookup(String.class) != null;
        }

        @Override
        public void run() {
        }

        @Override
        protected void run(ActionContext context) {
            seen = context == null ? null : context.lookup(String.class);
        }
    }

    private static final class RecordingDocument extends ContextSensitiveCommand {

        private String seen;

        RecordingDocument() {
            super("context.document", "Context Document", String.class);
        }

        @Override
        public boolean scopesToActiveDocument() {
            return true;
        }

        @Override
        protected boolean isEnabled(ActionContext context) {
            return context.lookup(String.class) != null;
        }

        @Override
        public void run() {
        }

        @Override
        protected void run(ActionContext context) {
            seen = context == null ? null : context.lookup(String.class);
        }
    }

    private static final class DelegatingActionContext extends ActionContext {

        private final Lookup delegate;

        DelegatingActionContext(Lookup delegate) {
            this.delegate = delegate;
        }

        @Override
        public <T> T lookup(Class<T> clazz) {
            return delegate.lookup(clazz);
        }

        @Override
        public <T> Result<T> lookup(Template<T> template) {
            return delegate.lookup(template);
        }
    }

    private static final class DocumentSensitive extends ContextSensitiveCommand {

        DocumentSensitive() {
            super("context.document", "Context Document", EditorDocument.class);
        }

        @Override
        public boolean scopesToActiveDocument() {
            return true;
        }

        @Override
        protected boolean isEnabled(ActionContext context) {
            return context.lookup(EditorDocument.class) != null;
        }

        @Override
        public void run() {
        }
    }

    private static final class ContextRegistry implements ActionRegistry {

        private final Command command;

        ContextRegistry(Command command) {
            this.command = command;
        }

        @Override
        public void register(Command command) {
        }

        @Override
        public Optional<Command> find(String id) {
            return command.getId().equals(id) ? Optional.of(command) : Optional.empty();
        }

        @Override
        public Collection<Command> getCommands() {
            return java.util.List.of(command);
        }
    }

    private static final class TestCommand extends AbstractCommand {

        private int disposed;

        TestCommand(String id) {
            super(id, id, (KeyCombination) null, false);
        }

        @Override
        public void run() {
        }

        @Override
        public void dispose() {
            disposed++;
        }
    }

    private static final class TestRegistry implements ActionRegistry {

        private final Map<String, Command> commands = new LinkedHashMap<>();
        private Command scoped;
        private int scopedCalls;

        @Override
        public void register(Command command) {
            commands.put(command.getId(), command);
        }

        @Override
        public Optional<Command> find(String id) {
            return Optional.ofNullable(commands.get(id));
        }

        @Override
        public Collection<Command> getCommands() {
            return commands.values();
        }

        @Override
        public Optional<Command> resolve(String id, org.openide.util.Lookup context) {
            if (scoped != null && id.equals(scoped.getId())) {
                scopedCalls++;
                return Optional.of(scoped);
            }
            return Optional.empty();
        }
    }
}
