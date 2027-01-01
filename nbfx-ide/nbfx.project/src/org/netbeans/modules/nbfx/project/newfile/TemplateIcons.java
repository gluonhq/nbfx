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
package org.netbeans.modules.nbfx.project.newfile;

import java.util.Locale;
import java.util.Map;
import javafx.scene.image.ImageView;
import org.netbeans.api.nbfx.icons.ThemedImageView;
import org.netbeans.api.nbfx.icons.ToolIcons;
import org.netbeans.api.nbfx.templates.Template;

/**
 * The icons of Choose File Type: one for each kind of file, {@code icons/<name>.svg} rendered at
 * 64 pixels ({@code .png}), with a drawing for a dark theme ({@code _dark}) where the light one
 * would not be seen on it.
 * <p>
 * The layers of NetBeans name an icon for some templates and leave the others to the Swing loader
 * of their file type, and what they name is a 16 pixel bitmap. So the icon is found by name
 * here: by the name of the icon the layer gives, or without one by the extension of the template,
 * and a template with neither has the empty page. Where NetBeans has an SVG of the icon
 * (Apache 2.0) it is that one; the others are redrawn on the page of NetBeans' own, on the
 * 16 pixel grid of the originals.
 */
public final class TemplateIcons {

    /** The magnifying glass of the filter: {@code find.svg} of NetBeans. */
    static final String FIND = "find";
    /** The empty page: what a template with no icon of its kind has. */
    static final String FILE = "newFile";

    /** The templates whose kind neither their icon nor their extension tells. */
    private static final Map<String, String> BY_ID = Map.of(
            "Templates/Other/Project.xml", "ant");

    /** The icons the layers name, by the name of their file, where ours has another name. */
    private static final Map<String, String> BY_ICON = Map.of(
            "style_sheet_16", "style_sheet",
            "duke", "hint",
            "dtdObject", "xmlObject",
            "xslObject", "xmlObject");

    private static final Map<String, String> BY_EXTENSION = Map.ofEntries(
            Map.entry("java", "class"),
            Map.entry("kt", "kotlin"),
            Map.entry("xml", "xmlObject"),
            Map.entry("xsd", "xmlObject"),
            Map.entry("dtd", "xmlObject"),
            Map.entry("xsl", "xmlObject"),
            Map.entry("ent", "entObject"),
            Map.entry("html", "html"),
            Map.entry("xhtml", "html"),
            Map.entry("css", "style_sheet"),
            Map.entry("properties", "propertiesObject"),
            Map.entry("sql", "sql"),
            Map.entry("md", "markdown"),
            Map.entry("yml", "yaml"),
            Map.entry("yaml", "yaml"),
            Map.entry("toml", "toml"),
            Map.entry("env", "env"),
            Map.entry("flex", "jflex"),
            Map.entry("hint", "hint"),
            Map.entry("json", "json"),
            Map.entry("fxml", "fxml"));

    private TemplateIcons() {
    }

    /**
     * The name of the icon of {@code template}: the one of its kind of file, or {@link #FILE}.
     * A folder has none here: its icon is the shared one.
     */
    static String nameOf(Template template) {
        String byId = BY_ID.get(template.id());
        if (byId != null) {
            return byId;
        }
        String named = baseName(template.icon());
        named = BY_ICON.getOrDefault(named, named);
        if (has(named)) {
            return named;
        }
        String byExtension = BY_EXTENSION.get(extension(template.id()));
        return byExtension != null ? byExtension : FILE;
    }

    /** A new view of the icon of {@code template}, at the size of a row. */
    public static ImageView view(Template template) {
        if (template.folder() || "defaultFolder".equals(baseName(template.icon()))) {
            return folder();
        }
        return view(nameOf(template));
    }

    /** A new view of the icon of a template opened as the file it is, which its tab has. */
    public static ImageView templateFile() {
        return view("template");
    }

    /** A new view of the shared icon of a folder, which a category has. */
    static ImageView folder() {
        return ToolIcons.view(ToolIcons.FOLDER);
    }

    /** A new view of the icon {@code icons/<name>.png}, which follows the theme where it has a dark drawing. */
    static ImageView view(String name) {
        ThemedImageView view = new ThemedImageView();
        view.setIcon(TemplateIcons.class, resource(name));
        view.setFitWidth(ToolIcons.SIZE);
        view.setFitHeight(ToolIcons.SIZE);
        view.setPreserveRatio(true);
        return view;
    }

    static boolean has(String name) {
        return !name.isEmpty() && TemplateIcons.class.getResource(resource(name)) != null;
    }

    private static String resource(String name) {
        return "icons/" + name + ".png";
    }

    /** The name of the file at {@code address}, without its folders and its extension. */
    private static String baseName(String address) {
        String name = address.substring(address.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String extension(String id) {
        String name = id.substring(id.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
