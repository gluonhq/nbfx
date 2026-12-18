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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * What is on each tool bar: what is registered, with what the user changed. The bars of the main
 * window are filled from it, and those of the detached windows follow it.
 *
 * <p>Of a bar the user changed are kept the commands it has, and those that were registered for
 * it then. So a command that is registered later is told from one that was taken away, and is
 * shown next to those it is registered next to; and one that is no longer there is passed over,
 * and is in its place again if it comes back.
 *
 * <p>The items of a bar are the ids of its commands, and {@link #SEPARATOR}. FX thread.
 *
 * @since 1.0
 */
final class ToolBarItems {

    /** Stands for a separator among the items of a bar. */
    static final String SEPARATOR = "|";

    /**
     * A tool bar.
     *
     * @param registered what is registered for it
     */
    record Bar(String id, String name, List<String> registered) {

        Bar {
            registered = List.copyOf(registered);
        }
    }

    /**
     * What the user changed of a bar.
     *
     * @param registered the commands registered for it then
     * @param items what is on it
     */
    private record Change(List<String> registered, List<String> items) {
    }

    private final Map<String, Bar> bars = new LinkedHashMap<>();
    private final Map<String, Change> changes = new LinkedHashMap<>();
    private final List<Consumer<String>> listeners = new ArrayList<>();
    private final BiPredicate<String, String> there;
    private BiConsumer<String, String> keeper = (bar, change) -> { };

    /**
     * @param bars those the user can customize
     * @param there whether a bar can have a command: asked with the id of each
     */
    ToolBarItems(Collection<Bar> bars, BiPredicate<String, String> there) {
        bars.forEach(bar -> this.bars.put(bar.id(), bar));
        this.there = Objects.requireNonNull(there);
    }

    List<Bar> bars() {
        return List.copyOf(bars.values());
    }

    boolean has(String bar) {
        return bars.containsKey(bar);
    }

    /** Has {@code listener} told of each bar whose items change. */
    void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    void removeListener(Consumer<String> listener) {
        listeners.remove(listener);
    }

    /** What is shown on {@code bar}: without what is not there, nor separators that part nothing. */
    List<String> items(String bar) {
        return parted(all(bar).stream().filter(item -> isSeparator(item) || there.test(bar, item)).toList());
    }

    /** What is on {@code bar} when the user has changed nothing. */
    List<String> registered(String bar) {
        return parted(bars.get(bar).registered().stream()
                .filter(item -> isSeparator(item) || there.test(bar, item)).toList());
    }

    /** Puts {@code items} on {@code bar}, in their order. What is not there keeps its place among them. */
    void set(String bar, List<String> items) {
        List<String> before = all(bar);
        List<String> after = new ArrayList<>(parted(items));
        for (int i = 0; i < before.size(); i++) {
            String item = before.get(i);
            if (!isSeparator(item) && !there.test(bar, item) && !after.contains(item)) {
                place(after, before, i);
            }
        }
        List<String> registered = bars.get(bar).registered();
        if (after.equals(registered)) {
            reset(bar);
            return;
        }
        Set<String> known = new LinkedHashSet<>(commands(registered));
        Change last = changes.get(bar);
        if (last != null) {
            // What was registered by what is not there now: taken away, it stays so when that is back.
            last.registered().stream().filter(item -> !there.test(bar, item)).forEach(known::add);
        }
        changes.put(bar, new Change(List.copyOf(known), List.copyOf(after)));
        changed(bar);
    }

    /** Puts on {@code bar} what is registered for it, and nothing else. */
    void reset(String bar) {
        if (changes.remove(bar) != null) {
            changed(bar);
        }
    }

    private void changed(String bar) {
        keeper.accept(bar, format(changes.get(bar)));
        tell(bar);
    }

    private void tell(String bar) {
        List.copyOf(listeners).forEach(listener -> listener.accept(bar));
    }

    /**
     * Takes up what was kept of each bar, and has {@code keeper} keep what changes from now on:
     * the id of the bar with its change, or with {@code null} when it has none any longer. What
     * was kept of a bar that is not there is left as it is.
     */
    void keep(Map<String, String> kept, BiConsumer<String, String> keeper) {
        kept.forEach((bar, text) -> {
            Change change = has(bar) ? parse(text) : null;
            if (change != null) {
                changes.put(bar, change);
                tell(bar);
            }
        });
        this.keeper = Objects.requireNonNull(keeper);
    }

    private static String format(Change change) {
        return change == null ? null
                : String.join("\n", change.registered()) + "\n\n" + String.join("\n", change.items());
    }

    private static Change parse(String text) {
        int end = text.indexOf("\n\n");
        return end < 0 ? null : new Change(lines(text.substring(0, end)), lines(text.substring(end + 2)));
    }

    private static List<String> lines(String text) {
        return text.lines().filter(line -> !line.isBlank()).toList();
    }

    /** The items of {@code bar}, also those that are not there now. */
    private List<String> all(String bar) {
        List<String> registered = bars.get(bar).registered();
        Change change = changes.get(bar);
        if (change == null) {
            return registered;
        }
        List<String> items = new ArrayList<>(change.items());
        // Registered for this bar no longer, though it is there: it was not the user who put it on.
        items.removeIf(item -> !isSeparator(item) && change.registered().contains(item)
                && !registered.contains(item) && there.test(bar, item));
        for (int i = 0; i < registered.size(); i++) {
            String item = registered.get(i);
            if (!isSeparator(item) && !change.registered().contains(item) && !items.contains(item)) {
                place(items, registered, i);
            }
        }
        return items;
    }

    /** Puts the item of {@code order} at {@code index} in {@code items}, after the nearest before it that is there. */
    private static void place(List<String> items, List<String> order, int index) {
        int at = 0;
        for (int i = index - 1; i >= 0 && at == 0; i--) {
            if (!isSeparator(order.get(i))) {
                at = items.indexOf(order.get(i)) + 1;
            }
        }
        if (at > 0 && isSeparator(order.get(index - 1))) {
            if (at == items.size() || !isSeparator(items.get(at))) {
                items.add(at, SEPARATOR);
            }
            at++;
        }
        items.add(at, order.get(index));
    }

    /** {@code items} without the separators at either end, and with one where there are several. */
    static List<String> parted(List<String> items) {
        List<String> parted = new ArrayList<>();
        boolean separator = false;
        for (String item : items) {
            if (isSeparator(item)) {
                separator = !parted.isEmpty();
            } else {
                if (separator) {
                    parted.add(SEPARATOR);
                    separator = false;
                }
                parted.add(item);
            }
        }
        return List.copyOf(parted);
    }

    private static List<String> commands(List<String> items) {
        return items.stream().filter(item -> !isSeparator(item)).toList();
    }

    static boolean isSeparator(String item) {
        return SEPARATOR.equals(item);
    }
}
