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
package org.netbeans.modules.nbfx.ide.project.customizer;

import static org.junit.Assert.assertEquals;
import java.util.List;
import javafx.scene.Node;
import org.junit.Test;
import org.netbeans.api.project.Project;

/** The categories of the properties of a project: one for each id, that of the project type before the type-agnostic one. */
public class CustomizersTest {

    private record Panel(String id, String type, String displayName) implements CustomizerPanel {

        @Override
        public String projectTypeId() {
            return type;
        }

        @Override
        public Node createPanel(Project project) {
            return null;
        }
    }

    @Test
    public void thePanelOfAProjectTypeTakesThePlaceOfTheTypeAgnosticOne() {
        Panel general = new Panel("general", null, "General");
        Panel mavenGeneral = new Panel("general", "maven", "General (Maven)");
        Panel sources = new Panel("sources", null, "Sources");
        Panel run = new Panel("run", "maven", "Run");

        assertEquals("the type-agnostic one first, as today: the other stays, where it was",
                List.of(sources, mavenGeneral, run), Customizers.distinct(List.of(general, sources, mavenGeneral, run)));
        assertEquals("the project type's first: it stays all the same",
                List.of(mavenGeneral, sources, run), Customizers.distinct(List.of(mavenGeneral, sources, general, run)));

        // Of two of the same sort, the later one.
        Panel otherGeneral = new Panel("general", null, "General again");
        assertEquals(List.of(sources, otherGeneral), Customizers.distinct(List.of(general, sources, otherGeneral)));
        Panel otherMaven = new Panel("general", "maven", "General (Maven) again");
        assertEquals(List.of(otherMaven), Customizers.distinct(List.of(mavenGeneral, general, otherMaven)));
        assertEquals(List.of(), Customizers.distinct(List.of()));
    }
}
