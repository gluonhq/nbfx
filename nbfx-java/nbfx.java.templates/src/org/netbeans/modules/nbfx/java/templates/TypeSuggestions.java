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
package org.netbeans.modules.nbfx.java.templates;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.geometry.Side;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import org.netbeans.modules.nbfx.java.templates.JavaTypes.Found;
import org.openide.filesystems.FileObject;
import org.openide.util.NbBundle;

/**
 * Suggests types under a field as their name is typed: the user writes the start of a simple
 * name and chooses the type, which is written with its package. It is what stands here for
 * the Browse button of NetBeans, which opens a dialog to find the type in.
 * <p>
 * In a field of several types, with a comma between them, it is the last that is suggested for.
 */
final class TypeSuggestions {

    /** How many are shown: more than these, the user types on. */
    static final int LIMIT = 12;
    /** A name is looked for from this many letters on. */
    private static final int FROM = 2;

    private final TextField field;
    private final boolean interfaces;
    private final boolean many;
    private final Supplier<FileObject> root;
    private final JavaTypes types;
    private final Executor background;
    private final ContextMenu menu = new ContextMenu();
    private List<Found> shown = List.of();
    /** Counts what was asked, so that an answer that comes late is not shown. */
    private int asked;
    /** Set while the field is written here, and not by the user. */
    private boolean writing;

    private TypeSuggestions(TextField field, boolean interfaces, boolean many, Supplier<FileObject> root,
            JavaTypes types, Executor background) {
        this.field = field;
        this.interfaces = interfaces;
        this.many = many;
        this.root = root;
        this.types = types;
        this.background = background;
    }

    /**
     * Suggests under {@code field} the classes, or with {@code interfaces} the interfaces,
     * that the sources of {@code root} can use, found by {@code types} on {@code background}.
     *
     * @param many whether the field takes several types, with a comma between them
     */
    static TypeSuggestions attach(TextField field, boolean interfaces, boolean many, Supplier<FileObject> root,
            JavaTypes types, Executor background) {
        TypeSuggestions suggestions = new TypeSuggestions(field, interfaces, many, root, types, background);
        field.textProperty().addListener((observable, old, now) -> suggestions.typed());
        field.focusedProperty().addListener((observable, old, now) -> {
            if (!now) {
                suggestions.menu.hide();
            }
        });
        return suggestions;
    }

    /** What is suggested now, for a test to see. */
    List<Found> shown() {
        return shown;
    }

    /** Writes {@code found} in the place of what was typed of it, as when it is chosen. */
    void choose(Found found) {
        String text = text();
        writing = true;
        try {
            field.setText(text.substring(0, startOfLast(text)) + found.qualifiedName());
            field.positionCaret(field.getText().length());
        } finally {
            writing = false;
        }
        show(List.of());
    }

    private void typed() {
        if (writing) {
            return;
        }
        String text = text();
        String last = text.substring(startOfLast(text)).trim();
        int request = ++asked;
        // A name written with its package is one the user knows.
        if (last.length() < FROM || last.indexOf('.') >= 0 || !JavaNames.isTypeName(last)) {
            show(List.of());
            return;
        }
        FileObject in = root.get();
        background.execute(() -> {
            List<Found> found = types.find(in, last, interfaces, LIMIT);
            Runnable show = () -> {
                if (request == asked) {
                    show(found);
                }
            };
            if (Platform.isFxApplicationThread()) {
                show.run();
            } else {
                Platform.runLater(show);
            }
        });
    }

    private void show(List<Found> found) {
        shown = found;
        if (found.isEmpty()) {
            menu.hide();
            return;
        }
        List<MenuItem> items = new ArrayList<>();
        for (Found each : found) {
            MenuItem item = new MenuItem(each.in().isEmpty()
                    ? each.simpleName()
                    : NbBundle.getMessage(TypeSuggestions.class, "JavaFile.suggestion", each.simpleName(), each.in()));
            // A name is a name: an underscore in it is no mnemonic.
            item.setMnemonicParsing(false);
            item.setOnAction(event -> choose(each));
            items.add(item);
        }
        menu.getItems().setAll(items);
        if (field.getScene() != null && field.getScene().getWindow() != null
                && field.getScene().getWindow().isShowing() && field.isFocused() && !menu.isShowing()) {
            menu.show(field, Side.BOTTOM, 0, 0);
        }
    }

    private String text() {
        return field.getText() == null ? "" : field.getText();
    }

    /** Where the type being typed starts: after the last comma, and the spaces after it. */
    private int startOfLast(String text) {
        int start = many ? text.lastIndexOf(',') + 1 : 0;
        while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        return start;
    }
}
