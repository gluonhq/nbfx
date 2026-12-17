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
package org.netbeans.modules.nbfx.ide.vcs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import javafx.geometry.HPos;
import javafx.geometry.Side;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import org.openide.util.NbBundle;

/**
 * The way to what a history is of, in the bar of the history: the repository and each folder
 * down to it a link that opens the history of that one, and at its end the name of the file or
 * folder the history is of, which is no link - it is the one shown. Folders may be left out of
 * it: those between a project and its sources, which every file of the project is under.
 * <p>
 * It takes the room that is left in the bar, down to its {@linkplain #computeMinWidth least}:
 * the dots and the name at its end, or what there is of a long name. With less room than the way
 * is long, the folders give way from the repository on, whole ones, and what is left out is said
 * by three dots before the rest: the folders next to what is shown are the ones gone to most.
 * The name at its end is the last to give way, and is cut when it has not the room of its own.
 * Must be made and used on the JavaFX Application Thread.
 */
final class GitHistoryPathWay extends Pane {

    /** The most the name at the end asks for when the bar has not the room for all of it. */
    static final double NAME_MIN_WIDTH = 120;

    /**
     * Said in place of the folders left out, and what opens the menu of them: a link as the
     * folders are, gone to with the keyboard and chosen with it.
     */
    private final Hyperlink more = new Hyperlink("…");
    /** A link and what parts it from the next, for each folder, and the name at the end. */
    private final List<Node> parts = new ArrayList<>();
    private final List<Hyperlink> links = new ArrayList<>();
    /** Every folder on the way, from the repository on, by its way in it; the repository is empty. */
    private final List<String> folders = new ArrayList<>();
    /** The way of the folder each link opens. */
    private final Map<Hyperlink, String> opens = new LinkedHashMap<>();
    private final String repository;
    private final Consumer<String> opener;
    private final ContextMenu leftOut = new ContextMenu();

    /**
     * @param repository what the repository is called: its first link
     * @param path the way in the repository, with {@code /} between its folders; not empty
     * @param opener handed the way of the link chosen: empty for the repository
     */
    GitHistoryPathWay(String repository, String path, Consumer<String> opener) {
        this(repository, path, opener, Set.of());
    }

    /**
     * As the constructor above, with folders that are on the way and are not shown.
     *
     * @param omitted the ways, in the repository, of the folders that have no link
     */
    GitHistoryPathWay(String repository, String path, Consumer<String> opener, Set<String> omitted) {
        this.opener = Objects.requireNonNull(opener);
        this.repository = repository;
        getStyleClass().add("git-history-path-way");
        more.getStyleClass().add("git-history-path-more");
        // The click that hides the menu is not one on the link under it too.
        leftOut.setConsumeAutoHidingEvents(true);
        more.setOnAction(event -> {
            // Chosen once, it is not shown as a link followed.
            more.setVisited(false);
            showLeftOut(more, Side.BOTTOM, 0, 0);
        });
        // Until the way is laid out with less room than it is long, nothing is left out.
        more.setVisible(false);
        List<String> names = new ArrayList<>();
        for (String name : path.split("/")) {
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        StringBuilder way = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            String to = way.toString();
            way.append(i == 0 ? "" : "/").append(names.get(i));
            folders.add(to);
            if (i > 0 && omitted.contains(to)) {
                continue;
            }
            parts.add(link(i == 0 ? repository : names.get(i - 1), to, i == 0 ? repository : to, opener));
            Label parting = new Label("/");
            parting.getStyleClass().add("git-history-path-separator");
            parts.add(parting);
        }
        Label name = new Label(names.isEmpty() ? "" : names.get(names.size() - 1));
        name.getStyleClass().add("git-history-path-name");
        // Names are user data: an underscore in one is no mnemonic.
        name.setMnemonicParsing(false);
        parts.add(name);
        getChildren().add(more);
        getChildren().addAll(parts);
        // The folders that have no link in the way - left out of it, or with no room - are one
        // step away all the same: in the menu of the way.
        setOnContextMenuRequested(event -> {
            leftOut.hide();
            if (fillLeftOut()) {
                // Of the window, and not of this node: a click on the way would not hide it then.
                leftOut.show(getScene().getWindow(), event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
    }

    /** Puts in the menu the folders that no link in sight opens; false with none. */
    private boolean fillLeftOut() {
        List<String> hidden = notShown();
        leftOut.getItems().setAll(hidden.stream().map(folder -> {
            MenuItem item = new MenuItem(NbBundle.getMessage(GitHistoryPathWay.class, "Git.history.path.open",
                    folder.isEmpty() ? this.repository : folder));
            item.setMnemonicParsing(false);
            item.setOnAction(chosen -> this.opener.accept(folder));
            return item;
        }).toList());
        return !hidden.isEmpty();
    }

    private void showLeftOut(Node anchor, Side side, double dx, double dy) {
        if (leftOut.isShowing()) {
            // Chosen again: a click on what it is shown from does not hide it by itself.
            leftOut.hide();
        } else if (fillLeftOut()) {
            leftOut.show(anchor, side, dx, dy);
        }
    }

    /** The dots: there, and gone to with the keyboard, while folders are left out. For tests. */
    Hyperlink dots() {
        return more;
    }

    /** The menu of the folders left out. For tests. */
    ContextMenu leftOutMenu() {
        return leftOut;
    }

    /** The folders on the way that no link in sight opens, from the repository on. */
    List<String> notShown() {
        List<String> shown = new ArrayList<>();
        opens.forEach((link, way) -> {
            if (link.isVisible()) {
                shown.add(way);
            }
        });
        return folders.stream().filter(folder -> !shown.contains(folder)).toList();
    }

    /** What the dots tell who points at them, or does not see them; {@code null} with none left out. */
    String dotsTold() {
        return more.isVisible() ? more.getAccessibleText() : null;
    }

    private Hyperlink link(String text, String way, String told, Consumer<String> opener) {
        Hyperlink link = new Hyperlink(text);
        link.setMnemonicParsing(false);
        String tip = NbBundle.getMessage(GitHistoryPathWay.class, "Git.history.path.open", told);
        link.setTooltip(new Tooltip(tip));
        link.setAccessibleText(tip);
        link.setOnAction(event -> {
            // Chosen once, it is not shown as a link followed.
            link.setVisited(false);
            opener.accept(way);
        });
        links.add(link);
        opens.put(link, way);
        return link;
    }

    /** The links, from the repository on. */
    List<Hyperlink> links() {
        return List.copyOf(links);
    }

    /** What is read of the way as it is laid out, each part by a space from the next. */
    String shown() {
        List<String> texts = new ArrayList<>();
        for (Node child : getChildren()) {
            if (child.isVisible()) {
                texts.add(child instanceof Hyperlink link ? link.getText() : ((Label) child).getText());
            }
        }
        return String.join(" ", texts);
    }

    /**
     * The least it is given in a bar that has less room than its items ask for: the dots that
     * say folders are left out and the name at its end - what the history is of, which the bar
     * would otherwise leave no room at all while the filter beside it still has its own. A long
     * name asks for no more than {@link #NAME_MIN_WIDTH}, and is cut; a way with nothing to
     * leave out asks for no dots.
     */
    @Override
    protected double computeMinWidth(double height) {
        if (parts.isEmpty()) {
            return 0;
        }
        double name = Math.min(widthOf(parts.get(parts.size() - 1)), NAME_MIN_WIDTH);
        double dots = parts.size() > 1 ? widthOf(more) : 0;
        return snappedLeftInset() + dots + name + snappedRightInset();
    }

    @Override
    protected double computePrefWidth(double height) {
        double width = snappedLeftInset() + snappedRightInset();
        for (Node part : parts) {
            width += widthOf(part);
        }
        return width;
    }

    @Override
    protected double computeMinHeight(double width) {
        return computePrefHeight(width);
    }

    @Override
    protected double computePrefHeight(double width) {
        double height = 0;
        for (Node child : getChildren()) {
            height = Math.max(height, snapSizeY(child.prefHeight(-1)));
        }
        return snappedTopInset() + height + snappedBottomInset();
    }

    private double widthOf(Node part) {
        return snapSizeX(part.prefWidth(-1));
    }

    @Override
    protected void layoutChildren() {
        double left = snappedLeftInset();
        double top = snappedTopInset();
        double width = Math.max(0, getWidth() - left - snappedRightInset());
        double height = Math.max(0, getHeight() - top - snappedBottomInset());
        double needed = 0;
        for (Node part : parts) {
            needed += widthOf(part);
        }
        // The first part that is shown: a link, or the name at the end.
        int first = 0;
        boolean cut = needed > width + 0.5;
        if (cut) {
            first = parts.size() - 1;
            double room = width - widthOf(more);
            double taken = widthOf(parts.get(first));
            while (first >= 2 && taken + widthOf(parts.get(first - 1)) + widthOf(parts.get(first - 2)) <= room) {
                taken += widthOf(parts.get(first - 1)) + widthOf(parts.get(first - 2));
                first -= 2;
            }
        }
        double x = left;
        more.setVisible(cut);
        if (cut) {
            double dots = Math.min(widthOf(more), width);
            layoutInArea(more, x, top, dots, height, 0, HPos.LEFT, VPos.CENTER);
            x += dots;
        }
        for (int i = 0; i < parts.size(); i++) {
            Node part = parts.get(i);
            // One that is not shown is not gone to with the keyboard either.
            part.setVisible(i >= first);
            if (i >= first) {
                double room = Math.max(0, Math.min(widthOf(part), left + width - x));
                layoutInArea(part, x, top, room, height, 0, HPos.LEFT, VPos.CENTER);
                x += room;
            }
        }
        // The dots say that folders are left out, and which, to who points at them and to who
        // does not see them.
        String told = cut ? NbBundle.getMessage(GitHistoryPathWay.class, "Git.history.path.more",
                String.join(", ", notShown().stream().map(folder -> folder.isEmpty() ? repository : folder).toList()))
                : null;
        if (!Objects.equals(told, more.getAccessibleText())) {
            more.setAccessibleText(told);
            more.setTooltip(told == null ? null : new Tooltip(told));
        }
    }
}
