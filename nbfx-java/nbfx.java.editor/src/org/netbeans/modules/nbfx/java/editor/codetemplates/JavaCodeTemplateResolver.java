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
package org.netbeans.modules.nbfx.java.editor.codetemplates;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.java.source.CancellableTask;
import org.netbeans.api.java.source.CompilationController;
import org.netbeans.api.java.source.JavaSource;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver;
import org.netbeans.modules.nbfx.java.editor.processor.semantics.JavaSourceContext;
import org.netbeans.modules.nbfx.java.model.JavaFiles;
import org.openide.filesystems.FileObject;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.ServiceProvider;

/**
 * The code templates of Java: a template fits where the tree at its abbreviation is one of the
 * kinds it names ({@code sout} in a block, {@code psvm} among the members of a class), and its
 * parameters are what their hints say of the code around. Both from javac, on the text as the
 * editor has it; see {@link JavaTemplateAnalysis}.
 */
@ServiceProvider(service = CodeTemplateResolver.class)
public final class JavaCodeTemplateResolver implements CodeTemplateResolver {

    private static final Logger LOG = Logger.getLogger(JavaCodeTemplateResolver.class.getName());
    /** Its own thread: the key is waited for on the thread of the interface, for no longer than {@link #FITS_MILLIS}. */
    private static final RequestProcessor WORKER = new RequestProcessor("nbfx-code-templates", 1, false, false);
    /** How long a key waits to be told where it is: past it the template is expanded. */
    private static final long FITS_MILLIS = 400;
    /** How long after it is asked a template is looked into: what is typed meanwhile asks again. */
    private static final int RESOLVE_DELAY_MILLIS = 150;

    /** The last context told, and of what. */
    private record Told(FileObject file, String text, int offset, String context) {
    }

    private volatile Told lastTold;
    private RequestProcessor.Task pending;
    private CompletableFuture<Resolution> pendingResult;

    @Override
    public boolean supports(FileObject file) {
        return JavaFiles.isSource(file);
    }

    @Override
    public boolean fits(FileObject file, String text, int offset, CodeTemplate template) {
        Told told = lastTold;
        if (told != null && told.offset == offset && told.file == file && told.text.equals(text)) {
            // Asked of each template that could be meant, as the code completion does: told once.
            return fitsIn(template, told.context);
        }
        CompletableFuture<String[]> context = new CompletableFuture<>();
        WORKER.post(() -> {
            try {
                String[] found = {null};
                boolean ran = run(file, text, JavaSource.Phase.PARSED,
                        analysis -> found[0] = analysis.contextAt(offset));
                context.complete(ran ? found : null);
            } catch (IOException | RuntimeException ex) {
                LOG.log(Level.FINE, "The context of a code template could not be told", ex);
                context.complete(null);
            }
        });
        String[] found;
        try {
            found = context.get(FITS_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return true;
        } catch (ExecutionException | TimeoutException ex) {
            return true;
        }
        // Not told: it fits, as where no language says.
        if (found == null) {
            return true;
        }
        lastTold = new Told(file, text, offset, found[0]);
        return fitsIn(template, found[0]);
    }

    /** Whether {@code template} fits in {@code context}, as NetBeans has it. */
    static boolean fitsIn(CodeTemplate template, String context) {
        if (context == null) {
            return false;
        }
        if (template.contexts().isEmpty()) {
            return !context.equals("STRING_LITERAL");
        }
        return template.contexts().contains(context);
    }

    @Override
    public synchronized CompletableFuture<Resolution> resolve(Request request) {
        if (pending != null && pending.cancel() && pendingResult != null) {
            // Not started, and asked again: of a text that is no more.
            pendingResult.complete(Resolution.NONE);
        }
        CompletableFuture<Resolution> result = new CompletableFuture<>();
        pendingResult = result;
        pending = WORKER.post(() -> {
            try {
                Resolution[] found = {Resolution.NONE};
                run(request.file(), request.text(), JavaSource.Phase.RESOLVED,
                        analysis -> found[0] = analysis.resolve(request));
                result.complete(found[0]);
            } catch (IOException | RuntimeException ex) {
                LOG.log(Level.FINE, "The parameters of a code template could not be resolved", ex);
                result.complete(Resolution.NONE);
            }
        }, RESOLVE_DELAY_MILLIS);
        return result;
    }

    private interface Asked {
        void of(JavaTemplateAnalysis analysis);
    }

    private static boolean run(FileObject file, String text, JavaSource.Phase phase, Asked asked) throws IOException {
        CancellableTask<CompilationController> task = new CancellableTask<>() {
            @Override
            public void run(CompilationController controller) throws Exception {
                controller.toPhase(phase);
                asked.of(new JavaTemplateAnalysis(controller.getTrees(), controller.getCompilationUnit(),
                        controller.getElements(), controller.getTypes(), text));
            }

            @Override
            public void cancel() {
            }
        };
        return new JavaSourceContext(file).runSemanticTask(text, task, true);
    }
}
