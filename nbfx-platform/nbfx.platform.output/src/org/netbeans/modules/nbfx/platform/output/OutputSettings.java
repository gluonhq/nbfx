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
package org.netbeans.modules.nbfx.platform.output;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.prefs.Preferences;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.paint.Color;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.openide.util.Lookup;
import org.openide.util.NbPreferences;

/**
 * The look every console shares, as in NetBeans, where Wrap Text and Larger / Smaller Font apply to
 * the whole Output window: the font and its size, the line wrapping, the lines a console keeps and the
 * colours the user picked in place of those of the theme, kept in the {@code nbfx/output} preferences.
 * The colours picked are those of one theme: each theme has its own, so that a colour picked to be
 * read on a light theme is not the colour of the text on a dark one.
 * The Output page of the Options window is where all of them are set.
 * Used on the JavaFX Application Thread.
 */
final class OutputSettings {

    static final double DEFAULT_FONT_SIZE = 13;
    static final double MIN_FONT_SIZE = 8;
    static final double MAX_FONT_SIZE = 40;
    /** The lines a console keeps, unless the preferences say otherwise: the output of a long build, and not of an endless one. */
    static final int DEFAULT_LINE_LIMIT = 50_000;
    static final int MIN_LINE_LIMIT = 100;
    static final int MAX_LINE_LIMIT = 1_000_000;
    /** The logical font the consoles are in unless the user picks a family. */
    static final String DEFAULT_FONT_FAMILY = "Monospaced";

    /**
     * The theme tokens of the colours of the text the user may set a colour of their own for, in
     * the order the Options window lists them: the kinds of text, and links.
     */
    static final List<String> COLOUR_TOKENS = List.of(
            "-nbfx-output-text", "-nbfx-output-error", "-nbfx-output-warning", "-nbfx-output-success",
            "-nbfx-output-muted", "-nbfx-output-input", ConsoleTextModel.LINK_TOKEN);

    /** The preferences node, by the {@code nbfx.<capability>.<key>} convention: {@code nbfx/output/fontSize}. */
    static final String NODE = "nbfx/output";
    private static final String KEY_FONT_SIZE = "fontSize";
    private static final String KEY_WRAP = "wrapText";
    private static final String KEY_LINE_LIMIT = "lineLimit";
    private static final String KEY_FONT_FAMILY = "fontFamily";
    /**
     * Before the theme and the name of a colour: {@code nbfx/output/colour.dark.error}, the
     * colour of errors picked for the theme {@code dark}.
     */
    private static final String KEY_COLOUR = "colour.";

    private static OutputSettings instance;

    private final DoubleProperty fontSize = new SimpleDoubleProperty(this, "fontSize", DEFAULT_FONT_SIZE);
    private final BooleanProperty wrapText = new SimpleBooleanProperty(this, "wrapText");
    private final IntegerProperty lineLimit = new SimpleIntegerProperty(this, "lineLimit", DEFAULT_LINE_LIMIT);
    private final StringProperty fontFamily = new SimpleStringProperty(this, "fontFamily", DEFAULT_FONT_FAMILY);
    private final ReadOnlyObjectWrapper<Map<String, Color>> colours
            = new ReadOnlyObjectWrapper<>(this, "colours", Map.of());
    /** The id of the theme the colours are of; empty with no theme. */
    private final StringProperty theme = new SimpleStringProperty(this, "theme", "");
    /** The colours picked for each theme that was the theme since the start, by its id. */
    private final Map<String, Map<String, Color>> byTheme = new HashMap<>();
    /** Where the colours are kept; {@code null} for settings that are not saved. */
    private Preferences saved;

    /** Settings that are not saved, for tests. */
    OutputSettings() {
    }

    /** Settings whose colours, and nothing else, are kept in {@code saved}, for tests. */
    OutputSettings(Preferences saved) {
        this.saved = saved;
        colours.set(coloursOf(""));
    }

    /** The settings of the Output window, read from the preferences and saved as they change. */
    static synchronized OutputSettings getDefault() {
        if (instance == null) {
            OutputSettings settings = new OutputSettings();
            Preferences prefs = NbPreferences.root().node(NODE);
            settings.fontSize.set(clamp(prefs.getDouble(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)));
            settings.wrapText.set(prefs.getBoolean(KEY_WRAP, false));
            settings.lineLimit.set(clampLines(prefs.getInt(KEY_LINE_LIMIT, DEFAULT_LINE_LIMIT)));
            settings.fontFamily.set(family(prefs.get(KEY_FONT_FAMILY, DEFAULT_FONT_FAMILY)));
            settings.saved = prefs;
            // The colours are those of the theme of the application, and follow it.
            ThemeManager themes = Lookup.getDefault().lookup(ThemeManager.class);
            if (themes != null) {
                Theme active = themes.theme().getValue();
                settings.theme.set(active == null ? "" : active.id());
                themes.theme().addListener((obs, was, now) -> settings.setTheme(now == null ? "" : now.id()));
            }
            settings.colours.set(settings.coloursOf(settings.theme.get()));
            settings.fontSize.addListener((obs, was, now) -> prefs.putDouble(KEY_FONT_SIZE, now.doubleValue()));
            settings.wrapText.addListener((obs, was, now) -> prefs.putBoolean(KEY_WRAP, now));
            settings.lineLimit.addListener((obs, was, now) -> prefs.putInt(KEY_LINE_LIMIT, now.intValue()));
            settings.fontFamily.addListener((obs, was, now) -> prefs.put(KEY_FONT_FAMILY, family(now)));
            instance = settings;
        }
        return instance;
    }

    /** The size of the console font, in pixels. */
    DoubleProperty fontSizeProperty() {
        return fontSize;
    }

    /** Whether long lines wrap at the edge of the view. */
    BooleanProperty wrapTextProperty() {
        return wrapText;
    }

    /**
     * The most lines a console keeps and shows: with more, the oldest go. {@code nbfx/output/lineLimit}
     * in the preferences, at least {@link #MIN_LINE_LIMIT} there and in the Options window; a test may set less.
     */
    IntegerProperty lineLimitProperty() {
        return lineLimit;
    }

    /** The family of the console font: one of the system, or the logical {@link #DEFAULT_FONT_FAMILY}. */
    StringProperty fontFamilyProperty() {
        return fontFamily;
    }

    /** The id of the theme the {@linkplain #coloursProperty() colours} are of: the theme of the application; empty with none. */
    ReadOnlyStringProperty themeProperty() {
        return theme;
    }

    /**
     * The theme is now the one with the id {@code id}: the colours are those picked for it.
     * The theme of the application is followed without this, which is for it and for tests.
     */
    void setTheme(String id) {
        String now = id == null ? "" : id;
        if (!now.equals(theme.get())) {
            // The colours first: who is told of the theme finds its colours.
            colours.set(coloursOf(now));
            theme.set(now);
        }
    }

    /** The colours picked for the theme {@code id}: as kept, the first time they are asked for. */
    private Map<String, Color> coloursOf(String id) {
        return byTheme.computeIfAbsent(id, key -> {
            Map<String, Color> read = new LinkedHashMap<>();
            if (saved != null) {
                for (String token : COLOUR_TOKENS) {
                    Color colour = colour(saved.get(key(key, token), null));
                    if (colour != null) {
                        read.put(token, colour);
                    }
                }
            }
            return Map.copyOf(read);
        });
    }

    /** {@code colour.dark.error} for {@code -nbfx-output-error} in the theme {@code dark}; {@code colour.error} with no theme. */
    private static String key(String theme, String token) {
        return KEY_COLOUR + (theme.isEmpty() ? "" : theme + ".") + name(token);
    }

    /**
     * The colours the user picked for the {@linkplain #themeProperty() theme}, by the theme token
     * each takes the place of - one of {@link #COLOUR_TOKENS}. A colour that is not here is the
     * theme's. The map is not modifiable: {@link #setColours} replaces it, and another theme
     * brings its own.
     */
    ReadOnlyObjectProperty<Map<String, Color>> coloursProperty() {
        return colours.getReadOnlyProperty();
    }

    /**
     * Replaces the colours the user picked for the {@linkplain #themeProperty() theme}; what is
     * not a colour of the text is left out. The same colours again change nothing: no console is
     * drawn again for them.
     */
    void setColours(Map<String, Color> picked) {
        Map<String, Color> kept = new LinkedHashMap<>();
        for (String token : COLOUR_TOKENS) {
            Color colour = picked.get(token);
            if (colour != null) {
                kept.put(token, colour);
            }
        }
        if (kept.equals(colours.get())) {
            return;
        }
        Map<String, Color> now = Map.copyOf(kept);
        String of = theme.get();
        byTheme.put(of, now);
        if (saved != null) {
            for (String token : COLOUR_TOKENS) {
                Color colour = now.get(token);
                if (colour == null) {
                    saved.remove(key(of, token));
                } else {
                    saved.put(key(of, token), hex(colour));
                }
            }
        }
        colours.set(now);
    }

    /**
     * The inline style that gives a console the colours the user picked: each is set as the value
     * of its theme token, for the console and all in it, so everything drawn in the colour of a
     * kind of text follows. Empty with the colours of the theme.
     */
    String colourStyle() {
        StringBuilder css = new StringBuilder();
        for (String token : COLOUR_TOKENS) {
            Color colour = colours.get().get(token);
            if (colour != null) {
                css.append(token).append(": ").append(hex(colour)).append("; ");
            }
        }
        return css.toString().trim();
    }

    /** {@code #RRGGBB}: the colours of the text are opaque. */
    static String hex(Color colour) {
        return String.format(Locale.ROOT, "#%02X%02X%02X", Math.round(colour.getRed() * 255),
                Math.round(colour.getGreen() * 255), Math.round(colour.getBlue() * 255));
    }

    /** The colour {@code value} is, or {@code null} when it is none. */
    private static Color colour(String value) {
        if (value == null) {
            return null;
        }
        try {
            Color colour = Color.web(value);
            return Color.color(colour.getRed(), colour.getGreen(), colour.getBlue());
        } catch (IllegalArgumentException notAColour) {
            return null;
        }
    }

    /** {@code error} for {@code -nbfx-output-error}. */
    private static String name(String token) {
        return token.substring("-nbfx-output-".length());
    }

    /** A family as it can be written in a style: the default for none. */
    static String family(String family) {
        String name = family == null ? "" : family.replace("\"", "").replace("\\", "").replace(";", "").trim();
        return name.isEmpty() ? DEFAULT_FONT_FAMILY : name;
    }

    static int clampLines(int lines) {
        return Math.max(MIN_LINE_LIMIT, Math.min(MAX_LINE_LIMIT, lines));
    }

    /** One pixel larger, up to {@link #MAX_FONT_SIZE}. */
    void largerFont() {
        fontSize.set(clamp(fontSize.get() + 1));
    }

    /** One pixel smaller, down to {@link #MIN_FONT_SIZE}. */
    void smallerFont() {
        fontSize.set(clamp(fontSize.get() - 1));
    }

    private static double clamp(double size) {
        return Math.max(MIN_FONT_SIZE, Math.min(MAX_FONT_SIZE, size));
    }
}
