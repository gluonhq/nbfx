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
package org.netbeans.modules.nbfx.platform.editor.codetemplates;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.api.nbfx.progress.Cancellation;
import org.netbeans.api.nbfx.completion.CompletionContext;
import org.netbeans.api.nbfx.completion.CompletionItem;
import org.netbeans.api.nbfx.completion.CompletionProvider;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;
import org.openide.util.lookup.ServiceProvider;

/**
 * The code templates in the code completion: those of the language of the file whose
 * abbreviation starts with what is typed, and that fit there, each with what it is for or the
 * text it expands to. Chosen, one is expanded as its key expands it. With nothing typed none
 * is listed: they are asked for by their abbreviation.
 */
@ServiceProvider(service = CompletionProvider.class)
public final class CodeTemplateCompletionProvider implements CompletionProvider {

    /** After the keywords of a language, which are {@code 100} for Java: what is of the code comes first. */
    static final int PRIORITY = 110;
    /** The most of a text shown beside an abbreviation. */
    private static final int SHOWN = 60;

    private final CodeTemplates templates;
    private final Function<FileObject, CodeTemplateResolver> resolvers;

    /** Creates the provider of the code templates of the global Lookup. */
    public CodeTemplateCompletionProvider() {
        this(null, CodeTemplateSupport::resolverFor);
    }

    /**
     * Creates the provider.
     *
     * @param templates the code templates; {@code null} for those of the global Lookup
     * @param resolvers gives what knows the language of a file, or {@code null}
     */
    CodeTemplateCompletionProvider(CodeTemplates templates, Function<FileObject, CodeTemplateResolver> resolvers) {
        this.templates = templates;
        this.resolvers = resolvers;
    }

    private CodeTemplates templates() {
        return templates != null ? templates : Lookup.getDefault().lookup(CodeTemplates.class);
    }

    @Override
    public boolean supports(CompletionContext context) {
        CodeTemplates all = templates();
        return all != null && context.fileObject() != null && !context.prefix().isEmpty()
                && !all.templates(context.fileObject().getMIMEType()).isEmpty();
    }

    @Override
    public CompletableFuture<List<CompletionItem>> query(CompletionContext context, Cancellation cancellation) {
        // Where one fits is asked of javac for Java: not on the thread that asks.
        return CompletableFuture.supplyAsync(() -> items(context, cancellation));
    }

    private List<CompletionItem> items(CompletionContext context, Cancellation cancellation) {
        CodeTemplates all = templates();
        String prefix = context.prefix();
        if (all == null || prefix.isEmpty()) {
            return List.of();
        }
        FileObject file = context.fileObject();
        CodeTemplateResolver knows = resolvers.apply(file);
        List<CompletionItem> items = new ArrayList<>();
        for (CodeTemplate template : all.templates(file.getMIMEType())) {
            if (cancellation.isCancelled()) {
                return List.of();
            }
            if (template.abbreviation().startsWith(prefix) && (knows == null
                    || knows.fits(file, context.documentText(), context.anchorOffset(), template))) {
                items.add(new Item(template, shown(template)));
            }
        }
        return items;
    }

    /** What is shown beside the abbreviation of {@code template}: what it is for, or the text it expands to, on a line. */
    static String shown(CodeTemplate template) {
        String text = template.description().isBlank()
                ? template.parsed().preview("|")
                // As NetBeans marks them up, for a list that draws it: read here as text.
                : template.description().replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&amp;", "&");
        text = text.strip().replaceAll("\\s+", " ");
        return text.length() > SHOWN ? text.substring(0, SHOWN - 1) + "\u2026" : text;
    }

    /**
     * A code template as a proposal.
     *
     * @param codeTemplate the template
     * @param rightText    what is shown beside its abbreviation
     */
    record Item(CodeTemplate codeTemplate, String rightText) implements CompletionItem {

        @Override
        public String label() {
            return codeTemplate.abbreviation();
        }

        /** What is inserted where the template cannot be expanded: its abbreviation. */
        @Override
        public String insertText() {
            return codeTemplate.abbreviation();
        }

        @Override
        public int sortPriority() {
            return PRIORITY;
        }
    }
}
