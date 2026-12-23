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

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.image.Image;
import org.netbeans.api.nbfx.shell.ShellBranding;
import org.netbeans.api.nbfx.shell.ShellContext;

/** Recording branding fixture: static identity plus all behavioral hooks. */
final class RecordingBranding implements ShellBranding {

    static final String ICON = "org/netbeans/modules/nbfx/platform/shell/element.png";
    static final String BRAND_STYLESHEET =
            "org/netbeans/modules/nbfx/platform/shell/brand.css";

    private final String applicationName;
    private final String title;
    final SimpleStringProperty liveTitle;
    private final Image icon;
    final AtomicInteger disposed = new AtomicInteger();

    RecordingBranding(String applicationName, String title, String liveTitle) {
        this.applicationName = applicationName;
        this.title = title;
        this.liveTitle = new SimpleStringProperty(liveTitle);
        this.icon = new Image(Objects.requireNonNull(
                RecordingBranding.class.getResource("/" + ICON)).toExternalForm());
    }

    @Override
    public String applicationName() {
        return applicationName;
    }

    @Override
    public String title(ShellContext context) {
        return title;
    }

    @Override
    public javafx.beans.value.ObservableValue<String> titleProperty(ShellContext context) {
        return liveTitle;
    }

    @Override
    public List<Image> icons() {
        return List.of(icon);
    }

    @Override
    public double minimumWidth() {
        return 640;
    }

    @Override
    public double minimumHeight() {
        return 480;
    }

    @Override
    public List<String> rootStyleClasses() {
        return List.of("brand-root");
    }

    @Override
    public List<String> sceneStylesheets() {
        return List.of(Objects.requireNonNull(
                RecordingBranding.class.getResource("/" + BRAND_STYLESHEET)).toExternalForm());
    }

    @Override
    public String emptyEditorText() {
        return "Open a note";
    }

    @Override
    public void dispose() {
        disposed.incrementAndGet();
    }
}
