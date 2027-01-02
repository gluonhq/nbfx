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
package org.netbeans.api.nbfx.wizard;

import java.util.Objects;

/**
 * What a {@link WizardPanel} has to say about its input, shown in a line under the page: why
 * it is not valid, a warning about input that is, or a hint.
 *
 * @param kind what the message is
 * @param text the message, a sentence for the user
 * @since 1.2
 */
public record WizardMessage(Kind kind, String text) {

    /** What a message is, which says how it is shown. */
    public enum Kind {
        /** Why the input is not valid. */
        ERROR,
        /** Something to think twice about in input that is valid. */
        WARNING,
        /** A hint: what is still to be filled in. */
        INFO
    }

    /** Creates a message. */
    public WizardMessage {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(text, "text");
    }

    /** Why the input is not valid. */
    public static WizardMessage error(String text) {
        return new WizardMessage(Kind.ERROR, text);
    }

    /** Something to think twice about in input that is valid. */
    public static WizardMessage warning(String text) {
        return new WizardMessage(Kind.WARNING, text);
    }

    /** A hint, as what is still to be filled in. */
    public static WizardMessage info(String text) {
        return new WizardMessage(Kind.INFO, text);
    }
}
