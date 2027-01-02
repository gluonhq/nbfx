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
package org.netbeans.api.nbfx.codetemplates;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.openide.filesystems.FileObject;

/**
 * What a language knows of its code templates and the editor does not: where one fits, and
 * what its parameters are in the code around - the name of an array that is in scope, a type
 * and the import it needs. Registered in the global Lookup; the first that
 * {@linkplain #supports supports} a file is asked. Where there is none, a template fits
 * anywhere and its parameters start with the values it says.
 */
public interface CodeTemplateResolver {

    /** Whether this resolver is the one of {@code file}. */
    boolean supports(FileObject file);

    /**
     * Whether {@code template} fits where its abbreviation is typed. Asked as the key is
     * pressed, and answered at once: when it cannot be told in time, it fits.
     *
     * @param file     the file
     * @param text     its text, with the abbreviation in it
     * @param offset   where the abbreviation starts
     * @param template the template
     * @return whether it is expanded there
     */
    boolean fits(FileObject file, String text, int offset, CodeTemplate template);

    /**
     * What the parameters of a template are in the code around, once it is in the text. Asked
     * again when one of them changes, since one may follow another: the type of an element
     * follows the array that is named.
     *
     * @param request the template in its text
     * @return the values found, in time; one that fails or finds nothing gives {@link Resolution#NONE}
     */
    CompletableFuture<Resolution> resolve(Request request);

    /**
     * A template in its text.
     *
     * @param file       the file
     * @param text       its text, with the template expanded in it
     * @param start      where the text of the template starts
     * @param end        where it ends
     * @param parameters its parameters, each where it is first written, with the value it has
     */
    record Request(FileObject file, String text, int start, int end, List<Placed> parameters) {

        /** Creates a request. */
        public Request {
            parameters = List.copyOf(parameters);
        }
    }

    /**
     * A parameter in the text.
     *
     * @param parameter the parameter, with its hints
     * @param offset    where it is first written
     * @param value     the value it has there
     */
    record Placed(CodeTemplateText.Parameter parameter, int offset, String value) {
    }

    /**
     * What was found.
     *
     * @param values  the values of the parameters found, by name; one that is not named keeps its own
     * @param imports the types the values need imported, by qualified name
     */
    record Resolution(Map<String, String> values, List<String> imports) {

        /** Nothing found. */
        public static final Resolution NONE = new Resolution(Map.of(), List.of());

        /** Creates a resolution. */
        public Resolution {
            values = Map.copyOf(values);
            imports = List.copyOf(imports);
        }
    }
}
