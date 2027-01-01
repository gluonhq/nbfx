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

import java.util.List;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The templates used last: the latest first, none twice, kept from one reading to the next. */
public class NewFileRecentsTest {

    @Test
    public void theLatestIsFirstAndNoneIsThereTwice() {
        Preferences node = NbPreferences.root().node("NewFileRecentsTest/" + System.nanoTime());
        NewFileRecents recents = new NewFileRecents(node);
        assertTrue(recents.ids().isEmpty());

        recents.used("Templates/Classes/Class.java");
        recents.used("Templates/Other/CascadeStyleSheet.css");
        recents.used("Templates/Classes/Class.java");

        assertEquals(List.of("Templates/Classes/Class.java", "Templates/Other/CascadeStyleSheet.css"), recents.ids());
        assertEquals("kept in the settings", recents.ids(), new NewFileRecents(node).ids());
    }

    @Test
    public void noMoreAreKeptThanTheLimit() {
        NewFileRecents recents = new NewFileRecents(
                NbPreferences.root().node("NewFileRecentsTest/" + System.nanoTime()));
        for (int i = 0; i < NewFileRecents.LIMIT + 5; i++) {
            recents.used("Templates/Other/t" + i);
        }

        assertEquals(NewFileRecents.LIMIT, recents.ids().size());
        assertEquals("Templates/Other/t" + (NewFileRecents.LIMIT + 4), recents.ids().getFirst());
    }
}
