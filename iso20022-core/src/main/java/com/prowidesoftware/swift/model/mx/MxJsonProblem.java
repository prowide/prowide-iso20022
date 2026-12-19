/*
 * Copyright 2006 Prowide
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.prowidesoftware.swift.model.mx;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A piece of JSON content that {@link AbstractMX#fromJson(String, List)} could not load into the message model.
 *
 * @since 10.4.2
 */
public final class MxJsonProblem {

    /**
     * Reason why the JSON content does not fit the model.
     *
     * @since 10.4.2
     */
    public enum Kind {
        /**
         * The value is not one of the codes allowed by the code list of the element.
         */
        INVALID_CODE,
        /**
         * The property does not exist in the model type that contains it.
         */
        UNKNOWN_PROPERTY,
        /**
         * The value has the wrong JSON type, such as a text where an object is expected, or it is a malformed date,
         * number, boolean or XML content.
         */
        INVALID_VALUE
    }

    private final Kind kind;
    private final String jsonPath;
    private final String value;
    private final String modelType;
    private final List<String> allowedValues;

    MxJsonProblem(
            final Kind kind,
            final String jsonPath,
            final String value,
            final String modelType,
            final List<String> allowedValues) {
        this.kind = Objects.requireNonNull(kind);
        this.jsonPath = Objects.requireNonNull(jsonPath);
        this.value = Objects.requireNonNull(value);
        this.modelType = Objects.requireNonNull(modelType);
        this.allowedValues = Collections.unmodifiableList(allowedValues);
    }

    /**
     * @return the reason why the content does not fit the model
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * The location of the content in the JSON, for example
     * {@code $.rtrAcct.rptOrErr.acctRpt[0].acctOrErr.acct.mulBal[0].sts}. Array indexes start at zero. Property names
     * that are not plain identifiers are written in bracket notation, for example {@code $.rtrAcct['my-field']}.
     *
     * @return the JSON path of the content
     */
    public String getJsonPath() {
        return jsonPath;
    }

    /**
     * The content as compact JSON text, so a text value is enclosed in quotes, for example {@code "DONE"}.
     *
     * @return the content that does not fit the model
     */
    public String getValue() {
        return value;
    }

    /**
     * The model type involved, which depends on the kind of problem:
     * <ul>
     *     <li>{@link Kind#INVALID_CODE}: the code list, for example {@code BalanceStatus1Code}</li>
     *     <li>{@link Kind#INVALID_VALUE}: the expected type, for example {@code BigDecimal}</li>
     *     <li>{@link Kind#UNKNOWN_PROPERTY}: the type that contains the property, for example
     *     {@code CashBalance13}</li>
     * </ul>
     *
     * @return the name of the model type
     */
    public String getModelType() {
        return modelType;
    }

    /**
     * The values accepted in the JSON, only for {@link Kind#INVALID_CODE}.
     *
     * <p>These are the names of the Java enum constants, which is what {@link AbstractMX#toJson()} writes. In a few
     * code lists the name differs from the ISO code used in the XML: the ISO code {@code A144}, for example, is
     * {@code A_144} in the JSON.
     *
     * @return an unmodifiable list, empty when the kind is not {@link Kind#INVALID_CODE}
     */
    public List<String> getAllowedValues() {
        return allowedValues;
    }

    /**
     * @return the problem description in a single line
     */
    @Override
    public String toString() {
        final StringBuilder sb = new StringBuilder();
        sb.append(kind).append(" at ").append(jsonPath).append(": ").append(value);
        sb.append(kind == Kind.UNKNOWN_PROPERTY ? " in type " : " for type ").append(modelType);
        if (!allowedValues.isEmpty()) {
            sb.append(", allowed values ").append(allowedValues);
        }
        return sb.toString();
    }
}
