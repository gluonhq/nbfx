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

import org.openide.util.NbBundle;
import org.openide.filesystems.FileUtil;
import org.openide.filesystems.FileObject;
import org.netbeans.modules.editor.settings.storage.api.EditorSettingsStorage;
import java.util.Objects;
import java.util.MissingResourceException;
import java.util.Map;
import java.util.HashMap;
import java.io.IOException;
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

    /** The settings of NetBeans that keep the code templates, by this name. */
    private static final String STORAGE = "CodeTemplates";
    /** Where the settings of the editors are, a folder for each MIME type. */
    private static final String EDITORS = "Editors";

    /**
     * What keeps the code templates of each MIME type itself.
     */
    interface Store {

        /** The templates of {@code mimeType} itself, by abbreviation. */
        Map<String, CodeTemplateDescription> load(String mimeType) throws IOException;

        /** Keeps {@code templates} as all the templates of {@code mimeType} itself. */
        void save(String mimeType, Map<String, CodeTemplateDescription> templates) throws IOException;

        /** The MIME types that have templates. */
        List<String> mimeTypes();

        /** The name of the language of {@code mimeType}, or {@code null}. */
        String languageName(String mimeType);
    }

    private final Function<String, List<CodeTemplateDescription>> descriptions;
    private final Supplier<Preferences> preferences;
    private final Store store;

    /** Creates the service over the settings of NetBeans. */
    public CodeTemplatesService() {
        this(CodeTemplatesService::ofNetBeans,
                () -> MimeLookup.getLookup(MimePath.EMPTY).lookup(Preferences.class), new Settings());
    }

    /**
     * Creates the service.
     *
     * @param descriptions gives the templates of a MIME type
     * @param preferences  gives the preferences of all languages, or {@code null}
     */
    CodeTemplatesService(Function<String, List<CodeTemplateDescription>> descriptions,
            Supplier<Preferences> preferences) {
        this(descriptions, preferences, null);
    }

    /**
     * Creates the service.
     *
     * @param descriptions gives the templates of a MIME type, with those of the types it is made of
     * @param preferences  gives the preferences of all languages, or {@code null}
     * @param store        keeps the templates of each MIME type itself; {@code null} for none
     */
    CodeTemplatesService(Function<String, List<CodeTemplateDescription>> descriptions,
            Supplier<Preferences> preferences, Store store) {
        this.descriptions = descriptions;
        this.preferences = preferences;
        this.store = store;
    }

    /** The settings of NetBeans as what keeps the templates. */
    private static final class Settings implements Store {

        private static EditorSettingsStorage<String, CodeTemplateDescription> storage() {
            return EditorSettingsStorage.<String, CodeTemplateDescription>get(STORAGE);
        }

        @Override
        public Map<String, CodeTemplateDescription> load(String mimeType) throws IOException {
            return storage().load(MimePath.parse(mimeType), null, false);
        }

        @Override
        public void save(String mimeType, Map<String, CodeTemplateDescription> templates) throws IOException {
            // What differs from what the modules give is what is written, in the user directory.
            storage().save(MimePath.parse(mimeType), null, false, templates);
        }

        @Override
        public List<String> mimeTypes() {
            List<String> types = new ArrayList<>();
            FileObject editors = FileUtil.getConfigFile(EDITORS);
            if (editors == null) {
                return types;
            }
            for (FileObject type : editors.getChildren()) {
                for (FileObject subtype : type.isFolder() ? type.getChildren() : new FileObject[0]) {
                    String mimeType = type.getNameExt() + "/" + subtype.getNameExt();
                    if (subtype.isFolder() && subtype.getFileObject(STORAGE) != null && MimePath.validate(mimeType)) {
                        types.add(mimeType);
                    }
                }
            }
            return types;
        }

        @Override
        public String languageName(String mimeType) {
            FileObject folder = FileUtil.getConfigFile(EDITORS + "/" + mimeType);
            if (folder == null) {
                return null;
            }
            if (folder.getAttribute("displayName") instanceof String name && !name.isBlank()) {
                return name;
            }
            // As NetBeans names a language: by its MIME type in the bundle its folder names.
            if (folder.getAttribute("SystemFileSystem.localizingBundle") instanceof String bundle) {
                try {
                    return NbBundle.getBundle(bundle).getString(mimeType);
                } catch (MissingResourceException ex) {
                    return null;
                }
            }
            return null;
        }
    }

    /**
     * The templates of a MIME type with those of the types it is made of, its own over theirs,
     * as the settings of NetBeans put them together - read where they are kept and not from
     * those settings, which do not see what is saved here until the application is started again.
     */
    private static List<CodeTemplateDescription> ofNetBeans(String mimeType) {
        if (!MimePath.validate(mimeType)) {
            return List.of();
        }
        EditorSettingsStorage<String, CodeTemplateDescription> storage = Settings.storage();
        List<MimePath> paths = MimePath.parse(mimeType).getIncludedPaths();
        Map<String, CodeTemplateDescription> all = new HashMap<>();
        for (int i = paths.size() - 1; i >= 0; i--) {
            try {
                all.putAll(storage.load(paths.get(i), null, false));
            } catch (IOException ex) {
                LOG.log(Level.WARNING, "The code templates of " + paths.get(i).getPath() + " could not be read", ex);
            }
        }
        return List.copyOf(all.values());
    }

    @Override
    public List<String> mimeTypes() {
        if (store == null) {
            return List.of();
        }
        List<String> types = new ArrayList<>(store.mimeTypes());
        types.sort(Comparator.comparing((String type) -> languageName(type), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Comparator.naturalOrder()));
        return List.copyOf(types);
    }

    @Override
    public String languageName(String mimeType) {
        String name = store == null ? null : store.languageName(mimeType);
        return name == null || name.isBlank() ? mimeType : name;
    }

    @Override
    public List<CodeTemplate> templatesOf(String mimeType) {
        if (store == null) {
            return templates(mimeType);
        }
        try {
            return sorted(store.load(mimeType).values());
        } catch (IOException ex) {
            LOG.log(Level.WARNING, "The code templates of " + mimeType + " could not be read", ex);
            return List.of();
        }
    }

    @Override
    public void save(String mimeType, List<CodeTemplate> templates) throws IOException {
        if (store == null) {
            throw new IOException("Code templates are not kept here");
        }
        Map<String, CodeTemplateDescription> had = store.load(mimeType);
        Map<String, CodeTemplateDescription> kept = new HashMap<>();
        for (CodeTemplate template : templates) {
            CodeTemplateDescription was = had.get(template.abbreviation());
            if (was != null && same(was, template)) {
                kept.put(template.abbreviation(), was);
            } else {
                // One that was there keeps what tells it from another of its abbreviation.
                kept.put(template.abbreviation(), new CodeTemplateDescription(template.abbreviation(),
                        template.description().isBlank() ? null : template.description(), template.text(),
                        template.contexts(), was == null ? null : was.getUniqueId(), mimeType));
            }
        }
        store.save(mimeType, kept);
    }

    private static boolean same(CodeTemplateDescription was, CodeTemplate template) {
        return Objects.equals(was.getParametrizedText(), template.text())
                && Objects.requireNonNullElse(was.getDescription(), "").equals(template.description())
                && Objects.requireNonNullElse(was.getContexts(), List.<String>of()).equals(template.contexts());
    }

    @Override
    public void setExpandKey(ExpandKey key) {
        prefer(EXPAND_KEY, switch (key) {
            case TAB -> "TAB";
            case ENTER -> "ENTER";
            case SPACE -> "SPACE";
            case SHIFT_SPACE -> "S-SPACE";
        });
    }

    @Override
    public void setOnExpand(OnExpand action) {
        prefer(ON_EXPAND, switch (action) {
            case REFORMAT -> "FORMAT";
            case REINDENT -> "INDENT";
            case NOTHING -> "NOOP";
        });
    }

    private void prefer(String key, String value) {
        try {
            Preferences all = preferences.get();
            if (all != null) {
                all.put(key, value);
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "The preferences of the code templates could not be written", ex);
        }
    }

    @Override
    public List<CodeTemplate> templates(String mimeType) {
        if (mimeType == null || mimeType.isEmpty()) {
            return List.of();
        }
        return sorted(descriptions.apply(mimeType));
    }

    private static List<CodeTemplate> sorted(Iterable<CodeTemplateDescription> descriptions) {
        List<CodeTemplate> templates = new ArrayList<>();
        for (CodeTemplateDescription description : descriptions) {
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
