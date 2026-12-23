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

/**
 * How a stretch of console text asked to be drawn, by the SGR sequences ("Select Graphic
 * Rendition", {@code ESC [ ... m}) written before it: its colours and whether it is bold, faint,
 * italic, underlined, struck through or with its colours swapped. A colour is {@link #DEFAULT},
 * one of the 256 of the palette by its index, or a red-green-blue value made with {@link #rgb}.
 * <p>
 * The first 16 colours of the palette are the theme's, the tokens {@link #token} names, where
 * they are text on the console; the rest are the values every terminal gives them. Where a colour
 * is asked for behind the text, the theme's are not used: they are made to read on the console,
 * not on each other, so both colours are then {@linkplain #standardRgb the values of a terminal}.
 */
record AnsiStyle(int foreground, int background, boolean bold, boolean faint, boolean italic,
        boolean underline, boolean strikethrough, boolean inverse) {

    /** No colour asked for: that of the kind of the text, or of the console behind it. */
    static final int DEFAULT = -1;

    /** Text as it is without any sequence. */
    static final AnsiStyle NONE = new AnsiStyle(DEFAULT, DEFAULT, false, false, false, false, false, false);

    /** Marks a colour that is a red-green-blue value, not an index. */
    private static final int RGB = 0x1000000;

    private static final String[] NAMES = {
        "black", "red", "green", "yellow", "blue", "magenta", "cyan", "white"
    };

    /** The first 16 colours as a terminal has them (xterm's), which no theme changes. */
    private static final int[] STANDARD = {
        0x000000, 0xCD0000, 0x00CD00, 0xCDCD00, 0x0000EE, 0xCD00CD, 0x00CDCD, 0xE5E5E5,
        0x7F7F7F, 0xFF0000, 0x00FF00, 0xFFFF00, 0x5C5CFF, 0xFF00FF, 0x00FFFF, 0xFFFFFF
    };

    /** Whether a colour is asked for behind the text. */
    boolean hasBackground() {
        return background != DEFAULT;
    }

    /**
     * {@code colour}, which is not {@link #DEFAULT}, as {@code 0xRRGGBB} whatever the theme: the
     * value a terminal has for one of the first 16, and {@link #rgbOf} for the others.
     */
    static int standardRgb(int colour) {
        return isThemed(colour) ? STANDARD[colour] : rgbOf(colour);
    }

    /** Black or white, as {@code 0xRRGGBB}: the one that reads better on {@code rgb}. */
    static int readableOn(int rgb) {
        double luminance = 0.2126 * linear(rgb >> 16 & 0xFF) + 0.7152 * linear(rgb >> 8 & 0xFF)
                + 0.0722 * linear(rgb & 0xFF);
        // The contrast with white, over the contrast with black.
        return 1.05 / (luminance + 0.05) >= (luminance + 0.05) / 0.05 ? 0xFFFFFF : 0x000000;
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    /** {@code rgb}, {@code 0xRRGGBB}, as a CSS value. */
    static String hex(int rgb) {
        return String.format("#%06X", rgb);
    }

    /** The colour of the given red, green and blue, each 0 to 255. */
    static int rgb(int red, int green, int blue) {
        return RGB | (red & 0xFF) << 16 | (green & 0xFF) << 8 | (blue & 0xFF);
    }

    /** Whether {@code colour} is one of the 16 the theme has a token for. */
    static boolean isThemed(int colour) {
        return colour >= 0 && colour < 16;
    }

    /** The theme token of colour {@code index}, 0 to 15: the eight colours and their bright ones. */
    static String token(int index) {
        return "-nbfx-output-ansi-" + (index < 8 ? "" : "bright-") + NAMES[index % 8];
    }

    /**
     * The red, green and blue of a colour that is not the theme's, as {@code 0xRRGGBB}: its own
     * value, or what its index is in the palette of 256 - a cube of 6 by 6 by 6 colours from 16,
     * and 24 greys from 232.
     */
    static int rgbOf(int colour) {
        if ((colour & RGB) != 0) {
            return colour & 0xFFFFFF;
        }
        if (colour >= 232) {
            int grey = 8 + 10 * (colour - 232);
            return grey << 16 | grey << 8 | grey;
        }
        int index = colour - 16;
        return level(index / 36) << 16 | level(index / 6 % 6) << 8 | level(index % 6);
    }

    private static int level(int step) {
        return step == 0 ? 0 : 55 + 40 * step;
    }

    /** {@code colour}, which is not {@link #DEFAULT}, as a CSS value: a theme token or {@code #RRGGBB}. */
    static String css(int colour) {
        return isThemed(colour) ? token(colour) : hex(rgbOf(colour));
    }
}
