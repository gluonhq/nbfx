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
package org.netbeans.api.nbfx.codetemplates;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The text of a code template, read as NetBeans writes it: what is inserted as it is, and
 * between it the parameters, {@code ${name}} or {@code ${name hint="value" other}}. A
 * {@code $$} is a dollar. A parameter that is not closed is text.
 *
 * <p>A name written again is the same parameter: {@code for (int ${i} = 0; ${i} < 10; ${i}++)}
 * has one place to fill in, shown three times. Three names are no places to fill in:
 * {@link #CURSOR} is where the caret is left, {@link #SELECTION} is where the text that was
 * selected goes, and {@link #NO_INDENT} says that the text is not indented nor formatted.
 */
public final class CodeTemplateText {

    /** The parameter that says where the caret is left once the template is filled in. */
    public static final String CURSOR = "cursor";
    /** The parameter that stands for the text that was selected when the template was asked for. */
    public static final String SELECTION = "selection";
    /** The parameter that says the text is left as it is written, whatever the user's setting. */
    public static final String NO_INDENT = "no-indent";
    /** The hint with the value a parameter starts with. */
    public static final String DEFAULT = "default";
    /** The hint that says, when {@code false}, that a parameter is not one to type in. */
    public static final String EDITABLE = "editable";

    private final List<Part> parts;

    private CodeTemplateText(List<Part> parts) {
        this.parts = List.copyOf(parts);
    }

    /** A piece of the text of a template. */
    public sealed interface Part permits Text, Parameter {
    }

    /**
     * What is inserted as it is.
     *
     * @param text the text
     */
    public record Text(String text) implements Part {
    }

    /**
     * A parameter.
     *
     * @param name   its name
     * @param hints  what is said of it, by name; a hint with no value has {@code "true"}
     * @param master whether it is the first with its name in the text: the others follow it,
     *               and their hints are of no account
     */
    public record Parameter(String name, Map<String, String> hints, boolean master) implements Part {

        /** Creates a parameter. */
        public Parameter {
            hints = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(hints));
        }

        /** The value of the hint {@code hint}, or {@code null} when it is not said. */
        public String hint(String hint) {
            return hints.get(hint);
        }

        /** The value this parameter starts with: the one it says, or its name. */
        public String defaultValue() {
            String value = hints.get(DEFAULT);
            return value != null ? value : name;
        }

        /** Whether this is a place to type in: one that has a value, and does not say it is not. */
        public boolean editable() {
            return !reserved() && !"false".equals(hints.get(EDITABLE));
        }

        /** Whether this is one of the three names that are no places to fill in. */
        public boolean reserved() {
            return CURSOR.equals(name) || SELECTION.equals(name) || NO_INDENT.equals(name);
        }
    }

    /** Reads {@code text}, the text of a template as it is written. */
    public static CodeTemplateText parse(String text) {
        String source = text == null ? "" : text;
        List<Part> parts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        int index = 0;
        while (index < source.length()) {
            char c = source.charAt(index);
            if (c != '$' || index == source.length() - 1) {
                plain.append(c);
                index++;
            } else if (source.charAt(index + 1) == '$') {
                plain.append('$');
                index += 2;
            } else if (source.charAt(index + 1) == '{') {
                Reader reader = new Reader(source, index + 2);
                Parameter parameter = reader.parameter(names);
                if (parameter == null) {
                    // Not closed: text to the end, as it is written.
                    plain.append(source, index, source.length());
                    index = source.length();
                } else {
                    if (plain.length() > 0) {
                        parts.add(new Text(plain.toString()));
                        plain.setLength(0);
                    }
                    parts.add(parameter);
                    names.add(parameter.name());
                    index = reader.index;
                }
            } else {
                plain.append(c);
                index++;
            }
        }
        if (plain.length() > 0) {
            parts.add(new Text(plain.toString()));
        }
        return new CodeTemplateText(parts);
    }

    /** The pieces of the text, in order. */
    public List<Part> parts() {
        return parts;
    }

    /** The parameters that are places to fill in, each once, in the order they are first written. */
    public List<Parameter> parameters() {
        List<Parameter> parameters = new ArrayList<>();
        for (Part part : parts) {
            if (part instanceof Parameter parameter && parameter.master() && !parameter.reserved()) {
                parameters.add(parameter);
            }
        }
        return parameters;
    }

    /** Whether the text says it is left as it is written: it has {@link #NO_INDENT}. */
    public boolean noIndent() {
        return has(NO_INDENT);
    }

    /** Whether the text has a place for what was selected: it has {@link #SELECTION}. */
    public boolean takesSelection() {
        return has(SELECTION);
    }

    private boolean has(String name) {
        for (Part part : parts) {
            if (part instanceof Parameter parameter && parameter.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The text as it is before anything is typed: each parameter with the value it starts
     * with, nothing for what was selected, and {@code cursor} where the caret is left.
     *
     * @param cursor what stands for the caret, as {@code "|"}; empty for the text alone
     */
    public String preview(String cursor) {
        Map<String, String> values = new LinkedHashMap<>();
        for (Parameter parameter : parameters()) {
            values.put(parameter.name(), parameter.defaultValue());
        }
        StringBuilder preview = new StringBuilder();
        for (Part part : parts) {
            if (part instanceof Text text) {
                preview.append(text.text());
            } else if (part instanceof Parameter parameter) {
                if (CURSOR.equals(parameter.name())) {
                    preview.append(cursor);
                } else if (!parameter.reserved()) {
                    preview.append(values.get(parameter.name()));
                }
            }
        }
        return preview.toString();
    }

    /** Reads a parameter from after its <code>${</code>. */
    private static final class Reader {

        private final String source;
        private int index;

        Reader(String source, int index) {
            this.source = source;
            this.index = index;
        }

        /** The parameter that starts here, with {@link #index} after its brace; {@code null} when it is not closed. */
        Parameter parameter(List<String> names) {
            String name = word();
            Map<String, String> hints = new LinkedHashMap<>();
            while (true) {
                skipSpaces();
                if (index >= source.length()) {
                    return null;
                }
                if (source.charAt(index) == '}') {
                    index++;
                    return new Parameter(name, hints, !names.contains(name));
                }
                String hint = word();
                if (hint.isEmpty()) {
                    // A character no word starts with, as a quote with no name before it.
                    index++;
                    continue;
                }
                String value = "true";
                if (index < source.length() && source.charAt(index) == '=') {
                    index++;
                    value = index < source.length() && source.charAt(index) == '"' ? quoted() : word();
                    if (value == null) {
                        return null;
                    }
                }
                hints.put(hint, value);
            }
        }

        private void skipSpaces() {
            while (index < source.length() && Character.isWhitespace(source.charAt(index))) {
                index++;
            }
        }

        /** What is written up to a space, an equals sign, a quote or the closing brace. */
        private String word() {
            int start = index;
            while (index < source.length()) {
                char c = source.charAt(index);
                if (Character.isWhitespace(c) || c == '=' || c == '}' || c == '"') {
                    break;
                }
                index++;
            }
            return source.substring(start, index);
        }

        /** What is between quotes, with its escapes read; {@code null} when not closed. */
        private String quoted() {
            StringBuilder value = new StringBuilder();
            index++;
            while (index < source.length()) {
                char c = source.charAt(index++);
                if (c == '"') {
                    return value.toString();
                }
                if (c == '\\' && index < source.length()) {
                    // As NetBeans reads it: the escapes it knows, and a backslash kept before any other.
                    char escaped = source.charAt(index);
                    switch (escaped) {
                        case 'n' -> c = '\n';
                        case 'r' -> c = '\r';
                        case '"', '\'', '\\' -> c = escaped;
                        default -> {
                            value.append(c);
                            continue;
                        }
                    }
                    index++;
                }
                value.append(c);
            }
            return null;
        }
    }
}
