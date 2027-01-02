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

import java.util.function.IntSupplier;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.SelectionSegment;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import javafx.application.Platform;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.netbeans.spi.nbfx.editor.CompletionImportSupport;
import org.netbeans.api.nbfx.editor.SourceUtils;
import org.openide.filesystems.FileObject;
import org.openide.util.Lookup;

/**
 * Gives the keys of a code area to a {@link TemplateExpander}, and does to the area what it
 * says. The keys it takes are not the area's: Tab is no tab then, nor what is typed in a
 * parameter typed by the area, which would write it in one place only.
 */
public final class CodeTemplateSupport {

    /** The property of a code area that has its expander. */
    private static final Object EXPANDER = new Object();

    private CodeTemplateSupport() {
    }

    /**
     * Expands {@code template} in {@code codeArea} over {@code start} to its caret, as the code
     * completion does with the one chosen in its list, over what was typed of its abbreviation.
     *
     * @return whether it was: the area has code templates and can be changed
     */
    public static boolean expand(CodeArea codeArea, CodeTemplate template, int start) {
        return codeArea.getProperties().get(EXPANDER) instanceof TemplateExpander expander
                && expander.expand(template, start);
    }

    /** What knows the language of {@code file}: the first registered that says it does; {@code null} for none. */
    static CodeTemplateResolver resolverFor(FileObject file) {
        return resolverOf(file);
    }

    /**
     * Has code templates expanded in {@code codeArea}.
     *
     * @param file            the file edited, for its MIME type; {@code null} for none
     * @param codeArea        the code area
     * @param model           its text
     * @param indentationStep the spaces of a step of indentation
     */
    public static void install(FileObject file, CodeArea codeArea, CodeTextModel model, IntSupplier indentationStep) {
        TemplateExpander.Editor editor = new TemplateExpander.Editor() {
            @Override
            public String mimeType() {
                return file == null ? "" : file.getMIMEType();
            }

            @Override
            public FileObject file() {
                return file;
            }

            @Override
            public TemplateExpander.Inserted addImport(String qualifiedName) {
                // The imports are of who completes them, which is of the language of the file.
                CompletionImportSupport imports = Lookup.getDefault().lookup(CompletionImportSupport.class);
                if (imports == null) {
                    return null;
                }
                return imports.computeImport(text(), qualifiedName).map(edit -> {
                    TextPos at = SourceUtils.toTextPos(model, edit.offset());
                    codeArea.replaceText(at, at, edit.text());
                    return new TemplateExpander.Inserted(edit.offset(), edit.text().length());
                }).orElse(null);
            }

            @Override
            public boolean editable() {
                return codeArea.isEditable();
            }

            @Override
            public String text() {
                return SourceUtils.getFullText(model);
            }

            @Override
            public int anchor() {
                SelectionSegment selection = codeArea.getSelection();
                TextPos anchor = selection == null ? codeArea.getCaretPosition() : selection.getAnchor();
                return anchor == null ? 0 : SourceUtils.toGlobalOffset(model, anchor);
            }

            @Override
            public int caret() {
                TextPos caret = codeArea.getCaretPosition();
                return caret == null ? 0 : SourceUtils.toGlobalOffset(model, caret);
            }

            @Override
            public int indentationStep() {
                return indentationStep.getAsInt();
            }

            @Override
            public void replace(int start, int end, String text) {
                codeArea.replaceText(SourceUtils.toTextPos(model, start), SourceUtils.toTextPos(model, end), text);
            }

            @Override
            public void select(int anchor, int caret) {
                if (anchor == caret) {
                    codeArea.select(SourceUtils.toTextPos(model, caret));
                } else {
                    codeArea.select(SourceUtils.toTextPos(model, anchor), SourceUtils.toTextPos(model, caret));
                }
            }
        };
        TemplateExpander expander = new TemplateExpander(editor, Lookup.getDefault().lookup(CodeTemplates.class),
                CodeTemplateSupport::resolverOf, Platform::runLater);
        codeArea.getProperties().put(EXPANDER, expander);
        // What is typed after a key that was taken is of that key: the space of Space, say.
        boolean[] taken = {false};
        codeArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            taken[0] = false;
            if (event.isConsumed() || event.isShortcutDown() || event.isAltDown() || event.isControlDown()) {
                return;
            }
            TemplateExpander.Key key = keyOf(event.getCode());
            if (key != null && expander.pressed(key, event.isShiftDown())) {
                taken[0] = true;
                event.consume();
            }
        });
        codeArea.addEventFilter(KeyEvent.KEY_TYPED, event -> {
            if (event.isConsumed()) {
                return;
            }
            if (taken[0]) {
                event.consume();
                return;
            }
            String character = event.getCharacter();
            if (event.isShortcutDown() || event.isControlDown() || event.isAltDown() && !isText(character)
                    || !isText(character)) {
                return;
            }
            if (expander.typed(character)) {
                event.consume();
            }
        });
        model.addListener(change -> {
            if (change.isEdit()) {
                expander.changedByAnother();
            }
        });
    }

    /** What knows the language of {@code file}: the first registered that says it does. */
    private static CodeTemplateResolver resolverOf(FileObject file) {
        if (file == null) {
            return null;
        }
        for (CodeTemplateResolver resolver : Lookup.getDefault().lookupAll(CodeTemplateResolver.class)) {
            if (resolver.supports(file)) {
                return resolver;
            }
        }
        return null;
    }

    private static TemplateExpander.Key keyOf(KeyCode code) {
        return switch (code) {
            case TAB -> TemplateExpander.Key.TAB;
            case ENTER -> TemplateExpander.Key.ENTER;
            case SPACE -> TemplateExpander.Key.SPACE;
            case ESCAPE -> TemplateExpander.Key.ESCAPE;
            case BACK_SPACE -> TemplateExpander.Key.BACK_SPACE;
            case DELETE -> TemplateExpander.Key.DELETE;
            default -> null;
        };
    }

    /** Whether {@code character} is one that is written: not what a key as Escape or Enter types. */
    private static boolean isText(String character) {
        return character != null && character.length() >= 1 && character.charAt(0) >= ' ' && character.charAt(0) != 127;
    }
}
