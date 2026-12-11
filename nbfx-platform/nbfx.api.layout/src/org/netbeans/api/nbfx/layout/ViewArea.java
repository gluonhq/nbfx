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
package org.netbeans.api.nbfx.layout;

import java.util.Objects;
import java.util.Set;

/**
 * A logical layout area containing zero or more physical dock groups. The area defines policy and
 * defaults; the layout tree defines geometry.
 *
 * @param id                   stable area identity
 * @param kind                 neutral or product-defined area kind
 * @param displayName          localized display name or bundle key
 * @param defaultLocation      routing default used when no explicit placement is supplied
 * @param weight               routing weight used when no explicit divider is supplied
 * @param defaultPresentation  presentation inherited by groups unless overridden
 * @param capabilities         operations supported by the area
 * @param policyId             stable docking-policy registration id
 * @param style                scoped visual treatment
 * @param visibility           initial visibility policy
 * @param emptyPolicy          behavior when the area has no content
 * @param order                order among sibling areas
 * @since 1.0
 */
public record ViewArea(
        PaneRole id,
        ViewAreaKind kind,
        String displayName,
        DockLocation defaultLocation,
        double weight,
        PresentationId defaultPresentation,
        Set<ViewAreaCapability> capabilities,
        String policyId,
        AreaStyle style,
        ViewAreaVisibility visibility,
        EmptyAreaPolicy emptyPolicy,
        int order) {

    public ViewArea {
        id = Objects.requireNonNull(id, "id");
        kind = Objects.requireNonNull(kind, "kind");
        displayName = Objects.requireNonNull(displayName, "displayName");
        defaultLocation = Objects.requireNonNull(defaultLocation, "defaultLocation");
        defaultPresentation = Objects.requireNonNull(defaultPresentation, "defaultPresentation");
        capabilities = Set.copyOf(Objects.requireNonNull(capabilities, "capabilities"));
        policyId = Objects.requireNonNull(policyId, "policyId");
        style = Objects.requireNonNull(style, "style");
        visibility = Objects.requireNonNull(visibility, "visibility");
        emptyPolicy = Objects.requireNonNull(emptyPolicy, "emptyPolicy");
        if (displayName.isBlank()) {
            throw new IllegalArgumentException("displayName must not be blank");
        }
        if (Double.isNaN(weight) || weight < 0.0d || weight > 1.0d) {
            throw new IllegalArgumentException("weight must be between 0 and 1");
        }
        if (policyId.isBlank()) {
            throw new IllegalArgumentException("policyId must not be blank");
        }
    }

    /** Creates a builder for the required identity and display name. */
    public static Builder builder(PaneRole id, String displayName) {
        return new Builder(id, displayName);
    }

    /** Fluent builder that keeps the positional record constructor for existing callers. */
    public static final class Builder {
        private final PaneRole id;
        private final String displayName;
        private ViewAreaKind kind = ViewAreaKind.MAIN;
        private DockLocation defaultLocation = DockLocation.CENTER;
        private double weight = 1.0d;
        private PresentationId defaultPresentation = PresentationId.TABBED;
        private Set<ViewAreaCapability> capabilities = Set.of();
        private String policyId = "default";
        private AreaStyle style = AreaStyle.EMPTY;
        private ViewAreaVisibility visibility = ViewAreaVisibility.STARTUP;
        private EmptyAreaPolicy emptyPolicy = EmptyAreaPolicy.KEEP;
        private int order;

        private Builder(PaneRole id, String displayName) {
            this.id = Objects.requireNonNull(id, "id");
            this.displayName = Objects.requireNonNull(displayName, "displayName");
        }

        public Builder kind(ViewAreaKind kind) {
            this.kind = Objects.requireNonNull(kind, "kind");
            return this;
        }

        public Builder defaultLocation(DockLocation defaultLocation) {
            this.defaultLocation = Objects.requireNonNull(defaultLocation, "defaultLocation");
            return this;
        }

        public Builder weight(double weight) {
            this.weight = weight;
            return this;
        }

        public Builder defaultPresentation(PresentationId defaultPresentation) {
            this.defaultPresentation = Objects.requireNonNull(defaultPresentation, "defaultPresentation");
            return this;
        }

        public Builder capabilities(Set<ViewAreaCapability> capabilities) {
            this.capabilities = Set.copyOf(Objects.requireNonNull(capabilities, "capabilities"));
            return this;
        }

        public Builder policyId(String policyId) {
            this.policyId = Objects.requireNonNull(policyId, "policyId");
            return this;
        }

        public Builder style(AreaStyle style) {
            this.style = Objects.requireNonNull(style, "style");
            return this;
        }

        public Builder visibility(ViewAreaVisibility visibility) {
            this.visibility = Objects.requireNonNull(visibility, "visibility");
            return this;
        }

        public Builder emptyPolicy(EmptyAreaPolicy emptyPolicy) {
            this.emptyPolicy = Objects.requireNonNull(emptyPolicy, "emptyPolicy");
            return this;
        }

        public Builder order(int order) {
            this.order = order;
            return this;
        }

        public ViewArea build() {
            return new ViewArea(id, kind, displayName, defaultLocation, weight,
                    defaultPresentation, capabilities, policyId, style, visibility, emptyPolicy,
                    order);
        }
    }
}
