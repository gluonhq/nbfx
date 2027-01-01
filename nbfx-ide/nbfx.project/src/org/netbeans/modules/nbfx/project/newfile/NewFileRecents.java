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

import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;
import org.openide.util.NbPreferences;

/**
 * The templates New File was last finished with, the latest first: what the New menu of the
 * trees puts forward. They are kept in the settings of the IDE, by the id of the template, and
 * a template that is no longer there is simply not found by who reads them.
 */
public final class NewFileRecents {

    /** How many are kept: more than a menu shows, since not all apply to every project. */
    static final int LIMIT = 20;
    private static final String KEY = "recentTemplates";
    /** Ids are paths of the configuration, which have no line break. */
    private static final String SEPARATOR = "\n";

    private final Preferences preferences;

    /** Creates the list kept in {@code preferences}. */
    public NewFileRecents(Preferences preferences) {
        this.preferences = preferences;
    }

    /** The list of the settings of the IDE. */
    public static NewFileRecents getDefault() {
        return Holder.INSTANCE;
    }

    /** The ids of the templates used last, the latest first. */
    public List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (String id : preferences.get(KEY, "").split(SEPARATOR)) {
            if (!id.isBlank() && !ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** Puts the template {@code id} first, as the one used last. */
    public void used(String id) {
        List<String> ids = ids();
        ids.remove(id);
        ids.addFirst(id);
        preferences.put(KEY, String.join(SEPARATOR, ids.subList(0, Math.min(LIMIT, ids.size()))));
    }

    private static final class Holder {
        static final NewFileRecents INSTANCE = new NewFileRecents(NbPreferences.forModule(NewFileRecents.class));
    }
}
