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
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import org.netbeans.api.editor.mimelookup.MimeLookup;
import org.netbeans.api.editor.mimelookup.MimePath;
import org.netbeans.api.editor.settings.CodeTemplateDescription;
import org.netbeans.api.editor.settings.CodeTemplateSettings;
import org.netbeans.api.nbfx.codetemplates.CodeTemplate;
import org.netbeans.api.nbfx.codetemplates.CodeTemplates;
import org.openide.util.lookup.ServiceProvider;

/**
 * The code templates as NetBeans has them: the settings of a MIME type list them, with what the
 * user changed over what the modules give, and its preferences say the key and what is done to
 * the text. Only what is read here is of NetBeans; the editor that expands them there is Swing.
 */
@ServiceProvider(service = CodeTemplates.class)
public final class CodeTemplatesService implements CodeTemplates {

    /** The preference of the key, written as NetBeans writes a key: {@code TAB}, {@code S-SPACE}. */
    static final String EXPAND_KEY = "code-template-expand-key";
    /** The preference of what is done to the text: {@code FORMAT}, {@code INDENT}, {@code NOOP}. */
    static final String ON_EXPAND = "code-template-on-expand-action";

    private static final Logger LOG = Logger.getLogger(CodeTemplatesService.class.getName());

    private final Function<String, List<CodeTemplateDescription>> descriptions;
    private final Supplier<Preferences> preferences;

    /** Creates the service over the settings of NetBeans. */
    public CodeTemplatesService() {
        this(CodeTemplatesService::ofNetBeans,
                () -> MimeLookup.getLookup(MimePath.EMPTY).lookup(Preferences.class));
    }

    /**
     * Creates the service.
     *
     * @param descriptions gives the templates of a MIME type
     * @param preferences  gives the preferences of all languages, or {@code null}
     */
    CodeTemplatesService(Function<String, List<CodeTemplateDescription>> descriptions,
            Supplier<Preferences> preferences) {
        this.descriptions = descriptions;
        this.preferences = preferences;
    }

    private static List<CodeTemplateDescription> ofNetBeans(String mimeType) {
        if (!MimePath.validate(mimeType)) {
            return List.of();
        }
        CodeTemplateSettings settings = MimeLookup.getLookup(MimePath.parse(mimeType))
                .lookup(CodeTemplateSettings.class);
        return settings == null ? List.of() : settings.getCodeTemplateDescriptions();
    }

    @Override
    public List<CodeTemplate> templates(String mimeType) {
        if (mimeType == null || mimeType.isEmpty()) {
            return List.of();
        }
        List<CodeTemplate> templates = new ArrayList<>();
        for (CodeTemplateDescription description : descriptions.apply(mimeType)) {
            String abbreviation = description.getAbbreviation();
            if (abbreviation == null || abbreviation.isEmpty()) {
                continue;
            }
            templates.add(new CodeTemplate(abbreviation, description.getDescription(),
                    description.getParametrizedText(), description.getContexts()));
        }
        templates.sort(Comparator.comparing(CodeTemplate::abbreviation));
        return List.copyOf(templates);
    }

    @Override
    public ExpandKey expandKey() {
        String key = preference(EXPAND_KEY);
        if (key == null) {
            return ExpandKey.TAB;
        }
        return switch (key) {
            case "ENTER" -> ExpandKey.ENTER;
            case "SPACE" -> ExpandKey.SPACE;
            case "S-SPACE" -> ExpandKey.SHIFT_SPACE;
            default -> ExpandKey.TAB;
        };
    }

    @Override
    public OnExpand onExpand() {
        String action = preference(ON_EXPAND);
        if (action == null) {
            return OnExpand.REFORMAT;
        }
        return switch (action) {
            case "INDENT" -> OnExpand.REINDENT;
            case "NOOP" -> OnExpand.NOTHING;
            default -> OnExpand.REFORMAT;
        };
    }

    private String preference(String key) {
        try {
            Preferences all = preferences.get();
            return all == null ? null : all.get(key, null);
        } catch (RuntimeException ex) {
            LOG.log(Level.FINE, "The preferences of the code templates could not be read", ex);
            return null;
        }
    }
}
