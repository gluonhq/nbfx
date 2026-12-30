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

import org.netbeans.api.nbfx.shell.ShellIconProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.modules.nbfx.ide.actions.IdeActionIds;

/**
 * The IDE's icon resources, kept out of the generic builders. A contributed command that carries
 * its own icon takes precedence; this is the transitional home for the launcher's command icons.
 */
final class IdeShellIconProvider implements ShellIconProvider {

    /** The process-wide provider, so every window shares the decoded-image cache. */
    static final IdeShellIconProvider INSTANCE = new IdeShellIconProvider();

    private static final Logger LOG = Logger.getLogger(IdeShellIconProvider.class.getName());

    private IdeShellIconProvider() {
    }

    /** Maps a command id to its icon resource (relative to this class' package). */
    private static final Map<String, String> ICONS = new HashMap<>();
    static {
        ICONS.put(IdeActionIds.NEW_PROJECT, "newProject24.png");
        ICONS.put(IdeActionIds.OPEN_PROJECT, "openProject24.png");
        ICONS.put(ActionIds.SAVE, "save.png");
        ICONS.put(ActionIds.SAVE_ALL, "saveAll24.png");
        ICONS.put(ActionIds.CUT, "cut.png");
        ICONS.put(ActionIds.COPY, "copy.png");
        ICONS.put(ActionIds.PASTE, "paste.png");
        ICONS.put(ActionIds.FIND, "find.png");
        ICONS.put(ActionIds.UNDO, "undo24.png");
        ICONS.put(ActionIds.REDO, "redo24.png");
        ICONS.put(IdeActionIds.SELECT_PROJECTS, "projectTab.png");
        ICONS.put(IdeActionIds.SELECT_FILES, "filesTab.png");
        ICONS.put(ActionIds.SELECT_EDITOR, "editorTab.png");
        ICONS.put(IdeActionIds.SELECT_IN_PROJECTS, "projectTab.png");
        ICONS.put(IdeActionIds.SELECT_IN_FILES, "filesTab.png");
        ICONS.put(IdeActionIds.BUILD, "build.png");
        ICONS.put(IdeActionIds.CLEAN_BUILD, "cleanBuild.png");
        ICONS.put(IdeActionIds.CLEAN, "clean24.png");
        ICONS.put(IdeActionIds.TEST, "test.png");
        ICONS.put(IdeActionIds.RUN, "run.png");
        ICONS.put(IdeActionIds.DEBUG_FILE, "debug.png");
        // Each drawn as an SVG, with two images made from it: one of 64 pixels for the tool bars
        // ("rsvg-convert -w 64 -h 64"), and one of 16 ("-16.png") for the menus, as the system
        // menu bar of macOS does not scale them. See #229 for the rest.
        ICONS.put(IdeActionIds.NEW_FILE, "icons/new_file.png");
        ICONS.put(IdeActionIds.CLOSE_PROJECT, "icons/close_project.png");
        ICONS.put(IdeActionIds.CLOSE_ALL_PROJECTS, "icons/close_all_projects.png");
        ICONS.put(IdeActionIds.NEXT_PROJECT, "icons/next_project.png");
        ICONS.put(IdeActionIds.PREVIOUS_PROJECT, "icons/previous_project.png");
        ICONS.put(IdeActionIds.SAVE_PROJECT, "icons/save_project.png");
        ICONS.put(IdeActionIds.FILE_FIND, "icons/find_in_folders.png");
        ICONS.put(IdeActionIds.FIND_USAGES, "icons/find_usages.png");
        ICONS.put(IdeActionIds.FIND_IN_PROJECTS, "icons/find_in_projects.png");
        ICONS.put(IdeActionIds.REPLACE_IN_PROJECTS, "icons/replace_in_projects.png");
        ICONS.put(IdeActionIds.INSPECT_MEMBERS, "icons/inspect_members.png");
        ICONS.put(IdeActionIds.INSPECT_FILE_MEMBERS, "icons/inspect_file_members.png");
        ICONS.put(IdeActionIds.GO_TO_SOURCE, "icons/go_to_source.png");
        ICONS.put(IdeActionIds.GO_TO_DECLARATION, "icons/go_to_declaration.png");
        ICONS.put(IdeActionIds.GO_TO_SUPER_IMPLEMENTATION, "icons/go_to_super_implementation.png");
        ICONS.put(IdeActionIds.GO_TO_IMPLEMENTATION, "icons/go_to_implementation.png");
        ICONS.put(IdeActionIds.JAVADOC, "icons/javadoc.png");
        ICONS.put(IdeActionIds.TOGGLE_BREAKPOINT, "icons/toggle_breakpoint.png");
        ICONS.put(IdeActionIds.DEBUG_CONTINUE, "icons/debug_continue.png");
        ICONS.put(IdeActionIds.DEBUG_STEP_OVER, "icons/debug_step_over.png");
        ICONS.put(IdeActionIds.DEBUG_STEP_INTO, "icons/debug_step_into.png");
        ICONS.put(IdeActionIds.DEBUG_STEP_OUT, "icons/debug_step_out.png");
        ICONS.put(IdeActionIds.DEBUG_STOP, "icons/debug_stop.png");
        ICONS.put(IdeActionIds.SELECT_PLUGINS, "icons/plugins.png");
        ICONS.put(IdeActionIds.TEMPLATE_MANAGER, "icons/templates.png");
        ICONS.put(ActionIds.FIND_NEXT, "icons/find_next.png");
        ICONS.put(ActionIds.FIND_PREVIOUS, "icons/find_previous.png");
        ICONS.put(ActionIds.FIND_SELECTION, "icons/find_selection.png");
        ICONS.put(ActionIds.REPLACE, "icons/replace.png");
        ICONS.put(ActionIds.TOGGLE_SEARCH_HIGHLIGHT, "icons/toggle_highlight.png");
        ICONS.put(ActionIds.SHIFT_LINE_LEFT, "icons/shift_line_left.png");
        ICONS.put(ActionIds.SHIFT_LINE_RIGHT, "icons/shift_line_right.png");
        ICONS.put(ActionIds.COMMENT_LINES, "icons/comment.png");
        ICONS.put(ActionIds.UNCOMMENT_LINES, "icons/uncomment.png");
        ICONS.put(ActionIds.CLOSE_DOCUMENT, "icons/close_document.png");
        ICONS.put(ActionIds.CLOSE_ALL_DOCUMENTS, "icons/close_all_documents.png");
        ICONS.put(ActionIds.CLOSE_OTHER_DOCUMENTS, "icons/close_other_documents.png");
        ICONS.put(ActionIds.RESET_WINDOWS, "icons/reset_windows.png");
        ICONS.put(ActionIds.MAXIMIZE_PANE, "icons/maximize_pane.png");
        ICONS.put(ActionIds.MINIMIZE_PANE, "icons/minimize_pane.png");
        ICONS.put(ActionIds.RESTORE_MINIMIZED, "icons/restore_minimized.png");
        ICONS.put(ActionIds.CLOSE_WINDOW, "icons/close_window.png");
        ICONS.put(ActionIds.HIDE_WINDOW, "icons/hide_window.png");
        ICONS.put(ActionIds.NEXT_WINDOW, "icons/next_window.png");
        ICONS.put(ActionIds.PREVIOUS_WINDOW, "icons/previous_window.png");
        ICONS.put(ActionIds.CLOSE_OTHER_WINDOWS, "icons/close_other_windows.png");
        ICONS.put(ActionIds.SELECT_OPTIONS, "icons/options.png");
        ICONS.put(ActionIds.SELECT_PROPERTIES, "icons/properties.png");
        ICONS.put(ActionIds.SHOW_PROGRESS, "icons/progress.png");
        ICONS.put(ActionIds.OUTPUT_FILTER, "icons/output_filter.png");
        ICONS.put(ActionIds.OUTPUT_WRAP_TEXT, "icons/output_wrap.png");
        ICONS.put(ActionIds.OUTPUT_LARGER_FONT, "icons/output_larger_font.png");
        ICONS.put(ActionIds.OUTPUT_SMALLER_FONT, "icons/output_smaller_font.png");
        ICONS.put(ActionIds.OUTPUT_SAVE_AS, "icons/output_save_as.png");
        ICONS.put(ActionIds.OUTPUT_CLEAR, "icons/output_clear.png");
        ICONS.put(ActionIds.OUTPUT_CLOSE, "icons/output_close.png");
        // These bring the one of the menus, which is too small.
        ICONS.put(ActionIds.SELECT_OUTPUT, "icons/output.png");
        ICONS.put(IdeActionIds.SELECT_NAVIGATOR, "icons/navigator.png");
        ICONS.put(IdeActionIds.SELECT_USAGES, "icons/usages.png");
        ICONS.put(IdeActionIds.SELECT_SEARCH_RESULTS, "icons/search_results.png");
    }

    private final Map<String, Image> imageCache = new HashMap<>();

    @Override
    public Node icon(String commandId, double size) {
        String resource = ICONS.get(commandId);
        if (resource == null) {
            return null;
        }
        String name = size <= ShellIconProvider.MENU_SIZE
                ? resource.replaceFirst("\\.png$", "-16.png")
                : resource;
        Image image = fullImage(name);
        if (image == null) {
            return null;
        }
        ImageView view = new ImageView(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        return view;
    }

    /**
     * Loads (and caches) the full-resolution source image for the given resource name, falling back
     * to the 16&times;16 variant for icons that only ship in that size (menu-only commands).
     */
    private Image fullImage(String resourceName) {
        return imageCache.computeIfAbsent(resourceName, name -> {
            var url = IdeShellIconProvider.class.getResource(name);
            if (url == null) {
                String smallResource = name.replaceFirst("(?<!-16)\\.png$", "-16.png");
                url = IdeShellIconProvider.class.getResource(smallResource);
            }
            if (url == null) {
                LOG.warning("Icon resource not found: " + name);
                return null;
            }
            return new Image(url.toExternalForm());
        });
    }
}
