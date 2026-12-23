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

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.openide.util.Lookup;

/**
 * Applies the product metadata to the main window. Missing stylesheets or icons are reported and
 * skipped, so a stale packaging resource does not prevent startup.
 */
final class ProductAppearance {

    private static final Logger LOG = Logger.getLogger(ProductAppearance.class.getName());

    private ProductAppearance() {
    }

    static void applyRoot(Product product, Parent root) {
        for (String styleClass : product.style().rootStyleClasses()) {
            if (!styleClass.isBlank() && !root.getStyleClass().contains(styleClass)) {
                root.getStyleClass().add(styleClass);
            }
        }
    }

    static void applyScene(Product product, Scene scene, Lookup lookup) {
        for (String stylesheet : productStylesheets(product, lookup)) {
            if (!scene.getStylesheets().contains(stylesheet)) {
                scene.getStylesheets().add(stylesheet);
            }
        }
    }

    /** Resolved product stylesheets in declaration order; missing resources are logged and skipped. */
    static List<String> productStylesheets(Product product, Lookup lookup) {
        if (product == null) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (ResourceRef ref : product.style().stylesheets()) {
            URL url = ModuleResources.resolve(ref, lookup);
            if (url != null) {
                result.add(url.toExternalForm());
            }
        }
        return List.copyOf(result);
    }

    static void applyStage(Product product, Stage stage, Lookup lookup) {
        stage.setTitle(product.identity().name());
        List<Image> images = new ArrayList<>();
        for (ResourceRef ref : product.icons().windowIcons()) {
            URL url = ModuleResources.resolve(ref, lookup);
            if (url == null) {
                continue;
            }
            try {
                images.add(new Image(url.toExternalForm()));
            } catch (RuntimeException ex) {
                LOG.log(Level.WARNING, "Cannot load product window icon "
                        + ModuleResources.describe(ref), ex);
            }
        }
        if (!images.isEmpty()) {
            stage.getIcons().setAll(images);
        }
    }
}
