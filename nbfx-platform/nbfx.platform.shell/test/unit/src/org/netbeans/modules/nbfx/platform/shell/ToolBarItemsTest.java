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
package org.netbeans.modules.nbfx.platform.shell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** What the user changed of the tool bars, and what comes of it when what is registered changes. */
public class ToolBarItemsTest {

    /** What is kept between two starts of the application. */
    private final Map<String, String> kept = new HashMap<>();
    private final Set<String> gone = new HashSet<>();

    /** The bars as the application starts with {@code registered} for the bar {@code git}. */
    private ToolBarItems start(String... registered) {
        ToolBarItems items = new ToolBarItems(List.of(new ToolBarItems.Bar("git", "Git", List.of(registered)),
                new ToolBarItems.Bar("edit", "Edit", List.of("undo", "redo"))), (bar, id) -> !gone.contains(id));
        items.keep(Map.of(), Map.copyOf(kept), (bar, text) -> {
            if (text == null) {
                kept.remove(bar);
            } else {
                kept.put(bar, text);
            }
        }, own -> { });
        return items;
    }

    @Test
    public void whatTheUserPutsOnABarIsThereTheNextTimeAndOfThatBarOnly() {
        ToolBarItems items = start("diff", "|", "push");
        List<String> told = new ArrayList<>();
        items.addListener(told::add);
        assertEquals(List.of("diff", "|", "push"), items.items("git"));
        items.set("git", List.of("push", "stash", "|", "diff"));
        assertEquals(List.of("git"), told);

        assertEquals(List.of("push", "stash", "|", "diff"), start("diff", "|", "push").items("git"));
        assertEquals(List.of("undo", "redo"), start("diff", "|", "push").items("edit"));
        assertEquals(Set.of("git"), kept.keySet());
    }

    @Test
    public void aCommandRegisteredLaterIsShownNextToThoseItIsRegisteredNextTo() {
        start("diff", "|", "push").set("git", List.of("push", "stash", "|", "diff"));
        assertEquals("after diff, where it is now", List.of("push", "stash", "|", "diff", "annotate"),
                start("diff", "annotate", "|", "push").items("git"));
        assertEquals("the first", List.of("annotate", "push", "stash", "|", "diff"),
                start("annotate", "diff", "|", "push").items("git"));
        assertEquals("with the separator before it", List.of("push", "|", "pull", "stash", "|", "diff"),
                start("diff", "|", "push", "|", "pull").items("git"));
    }

    @Test
    public void oneTakenAwayStaysAwayAlsoWhenOthersAreRegistered() {
        start("diff", "push").set("git", List.of("push"));
        assertEquals(List.of("push", "pull"), start("diff", "push", "pull").items("git"));
    }

    @Test
    public void oneThatIsGoneIsPassedOverAndIsInItsPlaceWhenItIsBack() {
        start("diff", "push").set("git", List.of("diff", "|", "stash", "|", "push"));
        gone.add("stash");
        ToolBarItems without = start("diff", "push");
        assertEquals(List.of("diff", "|", "push"), without.items("git"));
        // Also when the bar is changed while it is gone.
        without.set("git", List.of("diff", "|", "push", "pull"));
        assertEquals(List.of("diff", "|", "push", "pull"), without.items("git"));
        gone.clear();
        assertEquals(List.of("diff", "|", "stash", "push", "pull"), start("diff", "push").items("git"));
    }

    @Test
    public void oneTakenAwayOfAModuleThatIsGoneStaysAwayWhenItIsBack() {
        start("diff", "push").set("git", List.of("push"));
        // Its module gone, it is not registered either; and the bar is changed.
        gone.add("diff");
        start("push").set("git", List.of("push", "stash"));
        gone.clear();
        assertEquals(List.of("push", "stash"), start("diff", "push").items("git"));
    }

    @Test
    public void oneRegisteredForTheBarNoLongerGoesUnlessTheUserPutItThere() {
        start("diff", "push").set("git", List.of("push", "diff", "stash"));
        ToolBarItems items = start("push");
        assertEquals(List.of("push", "stash"), items.items("git"));
        items.set("git", List.of("push", "diff"));
        assertEquals(List.of("push", "diff"), start("push").items("git"));
    }

    @Test
    public void nothingIsKeptOfABarThatHasWhatIsRegistered() {
        ToolBarItems items = start("diff", "|", "push");
        items.set("git", List.of("diff"));
        items.set("git", List.of("diff", "|", "push"));
        assertEquals(Map.of(), kept);
        items.set("git", List.of());
        assertEquals("a bar can have nothing", List.of(), start("diff", "|", "push").items("git"));
        items.reset("git");
        assertEquals(Map.of(), kept);
        assertEquals(List.of("diff", "|", "push"), items.items("git"));
    }

    @Test
    public void putBackAsItIsRegisteredNothingIsKeptAlsoWithOneRegisteredThatIsNotThere() {
        gone.add("annotate");
        ToolBarItems items = start("diff", "|", "annotate", "|", "push");
        assertEquals(List.of("diff", "|", "push"), items.items("git"));
        items.set("git", List.of("push", "|", "diff"));
        assertEquals(Set.of("git"), kept.keySet());
        items.set("git", List.of("diff", "|", "push"));
        assertEquals("as it is registered, of what is there", Set.of(), kept.keySet());
        gone.clear();
        assertEquals(List.of("diff", "|", "annotate", "|", "push"),
                start("diff", "|", "annotate", "|", "push").items("git"));
    }

    @Test
    public void separatorsThatPartNothingAreNotShown() {
        assertEquals(List.of("a", "|", "b"), ToolBarItems.parted(List.of("|", "a", "|", "|", "b", "|")));
        assertEquals(List.of(), ToolBarItems.parted(List.of("|")));
    }

    @Test
    public void whatCannotBeReadAndWhatIsOfABarThatIsNotThereIsLeftAside() {
        kept.put("git", "nothing");
        kept.put("other", "a\n\nb");
        assertEquals(List.of("diff"), start("diff").items("git"));
        assertEquals(Set.of("git", "other"), kept.keySet());
    }
}
