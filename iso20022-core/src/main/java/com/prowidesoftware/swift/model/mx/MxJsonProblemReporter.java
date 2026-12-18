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

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.prowidesoftware.swift.model.mx.MxJsonProblem.Kind;
import com.prowidesoftware.swift.model.mx.adapters.ElementJsonAdapter;
import jakarta.xml.bind.annotation.XmlAnyElement;
import jakarta.xml.bind.annotation.XmlMixed;
import jakarta.xml.bind.annotation.XmlType;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.w3c.dom.Element;

/**
 * Reads the model objects and lists of an MX message reporting the JSON content that does not fit the model, instead of
 * dropping it or failing.
 *
 * <p>The default Gson adapter of a model class ignores the unknown properties and aborts on the first value it cannot
 * convert. Here every property is converted on its own, so a failure affects that property only. The values are still
 * converted by the adapters registered in {@link AbstractMX}.
 *
 * <p>Each value is read exactly once: the object is created empty by the default adapter and its fields are then set one
 * by one. Validating the values first and delegating the whole object afterwards would read each level twice, which
 * grows exponentially with the depth of the message.
 *
 * <p>The adapters are shared by all threads, so the state of each call is kept in a {@link ThreadLocal}.
 *
 * @since 10.4.2
 */
final class MxJsonProblemReporter implements TypeAdapterFactory {

    private static final String MODEL_PACKAGE = "com.prowidesoftware.swift.model.mx.";
    private static final ThreadLocal<Report> CURRENT = new ThreadLocal<>();

    /**
     * Result of a conversion when the value was reported and the field must be left unset.
     */
    private static final Object UNSET = new Object();

    private static final Set<String> MESSAGE_METADATA = new HashSet<>(Arrays.asList("@xmlns", "identifier"));
    private static final String HEADER_NAMESPACE = "namespace";

    /**
     * Properties read by the date and time adapters, which ignore any other.
     */
    private static final Map<Class<?>, Set<String>> DATE_PROPERTIES = new HashMap<>();

    private static final String FRACTIONAL_SECOND = "fractionalSecond";
    private static final Set<String> LEGACY_DATE_TIME_PROPERTIES = new HashSet<>(
            Arrays.asList("year", "month", "day", "hour", "minute", "second", FRACTIONAL_SECOND, "timezone"));

    static {
        dateProperties(Year.class, "year");
        dateProperties(YearMonth.class, "year", "month");
        dateProperties(LocalDate.class, "year", "month", "day");
        dateProperties(
                OffsetTime.class,
                "time",
                "time.hour",
                "time.minute",
                "time.second",
                "time.nano",
                "offset",
                "offset.totalSeconds");
        dateProperties(
                OffsetDateTime.class,
                "dateTime",
                "dateTime.date",
                "dateTime.date.year",
                "dateTime.date.month",
                "dateTime.date.day",
                "dateTime.time",
                "dateTime.time.hour",
                "dateTime.time.minute",
                "dateTime.time.second",
                "dateTime.time.nano",
                "offset",
                "offset.totalSeconds");
    }

    private static void dateProperties(final Class<?> type, final String... properties) {
        DATE_PROPERTIES.put(type, new HashSet<>(Arrays.asList(properties)));
    }

    /**
     * Runs a read that uses a Gson instance with this factory, adding the problems found to the given list.
     */
    static <T> T reporting(final List<MxJsonProblem> problems, final Supplier<T> read) {
        CURRENT.set(new Report(problems));
        try {
            return read.get();
        } finally {
            CURRENT.remove();
        }
    }

    @Override
    public <T> TypeAdapter<T> create(final Gson gson, final TypeToken<T> type) {
        final Class<? super T> raw = type.getRawType();
        if (Collection.class.isAssignableFrom(raw)) {
            return new ListAdapter<>(gson, type, gson.getDelegateAdapter(this, type));
        }
        if (isModelObject(raw)) {
            return new ObjectAdapter<>(gson, raw, gson.getDelegateAdapter(this, type));
        }
        return null;
    }

    private static boolean isModelObject(final Class<?> raw) {
        // AbstractMX and the AppHdr interface have their own adapters, that end up reading the actual class
        return raw.getName().startsWith(MODEL_PACKAGE)
                && !raw.isEnum()
                && !raw.isInterface()
                && raw != AbstractMX.class;
    }

    /**
     * Converts a single value with its adapter, reporting it when it does not fit the expected type.
     *
     * @return the converted value, or {@link #UNSET} if it could not be converted
     */
    private static Object convert(final Gson gson, final Type type, final JsonElement json) {
        final Report report = CURRENT.get();
        final TypeToken<?> token = TypeToken.get(type);
        final Class<?> raw = token.getRawType();
        final Object value;
        try {
            value = gson.getAdapter(token).fromJsonTree(json);
        } catch (RuntimeException e) {
            // besides the Gson exceptions, the date adapters fail with DateTimeException or NullPointerException
            report.add(Kind.INVALID_VALUE, json, type);
            return UNSET;
        }
        if (json.isJsonNull()) {
            return value;
        }
        if (value == null) {
            // the enum adapter and some of the date adapters return null when they cannot convert the value
            if (raw.isEnum()) {
                report.addInvalidCode(json, raw);
            } else {
                report.add(Kind.INVALID_VALUE, json, type);
            }
        } else if (value instanceof Boolean && !isBoolean(json)) {
            // Gson converts any other text to false
            report.add(Kind.INVALID_VALUE, json, type);
        } else if (value instanceof Integer && !isInteger(json)) {
            // Gson drops the decimals and the digits that do not fit
            report.add(Kind.INVALID_VALUE, json, type);
        } else if (raw == byte[].class && json.isJsonArray()) {
            reportDecimals(report, json.getAsJsonArray());
        } else if (DATE_PROPERTIES.containsKey(raw)) {
            final JsonObject date = json.getAsJsonObject();
            final boolean legacy = raw == OffsetDateTime.class && !date.has("dateTime");
            reportDateProperties(
                    report, date, "", legacy ? LEGACY_DATE_TIME_PROPERTIES : DATE_PROPERTIES.get(raw), raw);
        }
        return value;
    }

    private static boolean isBoolean(final JsonElement json) {
        final String text = json.getAsString();
        return "true".equalsIgnoreCase(text) || "false".equalsIgnoreCase(text);
    }

    private static boolean isInteger(final JsonElement json) {
        try {
            new BigDecimal(json.getAsString()).intValueExact();
            return true;
        } catch (ArithmeticException | NumberFormatException e) {
            return false;
        }
    }

    /**
     * Reports the items of binary content that are not a whole number, since Gson drops their decimals. The items that
     * do not fit in a byte make the whole value fail and are reported with it.
     */
    private static void reportDecimals(final Report report, final JsonArray bytes) {
        int index = 0;
        for (JsonElement item : bytes) {
            final int mark = report.enterIndex(index++);
            if (item.isJsonPrimitive() && !isInteger(item)) {
                report.add(Kind.INVALID_VALUE, item, byte.class);
            }
            report.exit(mark);
        }
    }

    /**
     * Reports what the date adapters ignore when they can read the value: unknown properties and decimals.
     */
    private static void reportDateProperties(
            final Report report,
            final JsonObject json,
            final String parent,
            final Set<String> known,
            final Class<?> type) {
        for (Map.Entry<String, JsonElement> property : json.entrySet()) {
            final String name = parent + property.getKey();
            final int mark = report.enterProperty(property.getKey());
            if (!known.contains(name)) {
                if (!isUndefinedLegacyField(name, property.getValue())) {
                    report.add(Kind.UNKNOWN_PROPERTY, property.getValue(), type);
                }
            } else if (property.getValue().isJsonObject()) {
                reportDateProperties(report, property.getValue().getAsJsonObject(), name + ".", known, type);
            } else if (property.getValue().isJsonPrimitive()
                    && !FRACTIONAL_SECOND.equals(name)
                    && !isInteger(property.getValue())) {
                report.add(Kind.INVALID_VALUE, property.getValue(), Integer.class);
            }
            report.exit(mark);
        }
    }

    /**
     * The JSON written from an XMLGregorianCalendar has all the calendar fields, the ones that do not apply to the type
     * with the undefined value. For example a date has the hour, minute, second and timezone undefined. The adapters
     * ignore them and there is no content to lose.
     */
    private static boolean isUndefinedLegacyField(final String name, final JsonElement value) {
        return LEGACY_DATE_TIME_PROPERTIES.contains(name)
                && value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isNumber()
                && String.valueOf(Integer.MIN_VALUE).equals(value.getAsString());
    }

    /**
     * Converts the content of an xsd:any field, which is the text of an XML element.
     */
    private static Object convertWildcard(final Field field, final JsonElement json) {
        if (json.isJsonNull()) {
            return null;
        }
        final boolean mixed = field.isAnnotationPresent(XmlMixed.class);
        if (!Collection.class.isAssignableFrom(field.getType())) {
            return convertWildcardItem(json, mixed);
        }
        final Report report = CURRENT.get();
        if (!json.isJsonArray()) {
            report.add(Kind.INVALID_VALUE, json, field.getGenericType());
            return UNSET;
        }
        final List<Object> items = new ArrayList<>();
        int index = 0;
        for (JsonElement item : json.getAsJsonArray()) {
            final int mark = report.enterIndex(index++);
            final Object value = item.isJsonNull() ? null : convertWildcardItem(item, mixed);
            if (value != UNSET) {
                items.add(value);
            }
            report.exit(mark);
        }
        return items;
    }

    private static Object convertWildcardItem(final JsonElement json, final boolean mixed) {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            try {
                final Element element = ElementJsonAdapter.toElement(json.getAsString());
                if (element != null) {
                    return element;
                }
            } catch (JsonParseException e) {
                // not XML, handled below
            }
            if (mixed) {
                // text between the elements
                return json.getAsString();
            }
        }
        CURRENT.get().add(Kind.INVALID_VALUE, json, Element.class);
        return UNSET;
    }

    private static String typeName(final Type type) {
        if (type instanceof ParameterizedType) {
            final ParameterizedType parameterized = (ParameterizedType) type;
            return typeName(parameterized.getRawType()) + "<"
                    + typeName(parameterized.getActualTypeArguments()[0]) + ">";
        }
        if (!(type instanceof Class)) {
            return type.getTypeName();
        }
        final Class<?> raw = (Class<?>) type;
        final XmlType xmlType = raw.getAnnotation(XmlType.class);
        // the XML type of the messages and headers is always "Document" and "AppHdr"
        if (xmlType == null
                || xmlType.name().isEmpty()
                || "##default".equals(xmlType.name())
                || AbstractMX.class.isAssignableFrom(raw)
                || AppHdr.class.isAssignableFrom(raw)) {
            return raw.getSimpleName();
        }
        return xmlType.name();
    }

    private static final class ObjectAdapter<T> extends TypeAdapter<T> {
        private final Gson gson;
        private final Class<?> type;
        private final TypeAdapter<T> delegate;
        private final Map<String, Field> fields;

        ObjectAdapter(final Gson gson, final Class<?> type, final TypeAdapter<T> delegate) {
            this.gson = gson;
            this.type = type;
            this.delegate = delegate;
            this.fields = fields(type);
        }

        private static Map<String, Field> fields(final Class<?> type) {
            final Map<String, Field> fields = new HashMap<>();
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    // same fields that Gson reads
                    if (!Modifier.isStatic(field.getModifiers())
                            && !Modifier.isTransient(field.getModifiers())
                            && !field.isSynthetic()) {
                        field.setAccessible(true);
                        // a field of a subclass hides the one with the same name in its superclass
                        fields.putIfAbsent(field.getName(), field);
                    }
                }
            }
            return fields;
        }

        @Override
        public T read(final JsonReader in) throws IOException {
            final JsonElement json = gson.getAdapter(JsonElement.class).read(in);
            if (json.isJsonNull()) {
                return null;
            }
            if (!json.isJsonObject()) {
                throw new JsonSyntaxException("Expected a JSON object for " + type.getName());
            }
            final Report report = CURRENT.get();
            final T target = delegate.fromJsonTree(new JsonObject());
            for (Map.Entry<String, JsonElement> property :
                    json.getAsJsonObject().entrySet()) {
                final int mark = report.enterProperty(property.getKey());
                final Field field = fields.get(property.getKey());
                if (field != null) {
                    set(target, field, property.getValue());
                } else {
                    readUnmapped(report, property.getKey(), property.getValue());
                }
                report.exit(mark);
            }
            return target;
        }

        private void set(final T target, final Field field, final JsonElement json) {
            final Object value = field.isAnnotationPresent(XmlAnyElement.class)
                    ? convertWildcard(field, json)
                    : convert(gson, field.getGenericType(), json);
            if (value == UNSET || (value == null && field.getType().isPrimitive())) {
                return;
            }
            try {
                field.set(target, value);
            } catch (IllegalAccessException e) {
                throw new JsonParseException("Cannot set " + field, e);
            }
        }

        private void readUnmapped(final Report report, final String name, final JsonElement json) {
            if (AbstractMX.class.isAssignableFrom(type) && MESSAGE_METADATA.contains(name)) {
                return;
            }
            if (AppHdr.class.isAssignableFrom(type) && HEADER_NAMESPACE.equals(name)) {
                if (AppHdrType.of(json.getAsString()) == null) {
                    // the header was read as a legacy one
                    report.add(Kind.INVALID_VALUE, json, AppHdr.class);
                }
                return;
            }
            report.add(Kind.UNKNOWN_PROPERTY, json, type);
        }

        @Override
        public void write(final JsonWriter out, final T value) throws IOException {
            delegate.write(out, value);
        }
    }

    private static final class ListAdapter<T> extends TypeAdapter<T> {
        private final Gson gson;
        private final Type itemType;
        private final TypeAdapter<T> delegate;

        ListAdapter(final Gson gson, final TypeToken<T> type, final TypeAdapter<T> delegate) {
            this.gson = gson;
            this.itemType = type.getType() instanceof ParameterizedType
                    ? ((ParameterizedType) type.getType()).getActualTypeArguments()[0]
                    : Object.class;
            this.delegate = delegate;
        }

        @Override
        @SuppressWarnings("unchecked")
        public T read(final JsonReader in) throws IOException {
            final JsonElement json = gson.getAdapter(JsonElement.class).read(in);
            if (json.isJsonNull()) {
                return null;
            }
            if (!json.isJsonArray()) {
                throw new JsonSyntaxException("Expected a JSON array of " + itemType.getTypeName());
            }
            final Report report = CURRENT.get();
            final T target = delegate.fromJsonTree(new JsonArray());
            int index = 0;
            for (JsonElement item : json.getAsJsonArray()) {
                final int mark = report.enterIndex(index++);
                final Object value = convert(gson, itemType, item);
                // a null is never a valid item: it comes from a JSON null or from a value already reported
                if (value != UNSET && value != null) {
                    ((Collection<Object>) target).add(value);
                }
                report.exit(mark);
            }
            return target;
        }

        @Override
        public void write(final JsonWriter out, final T value) throws IOException {
            delegate.write(out, value);
        }
    }

    /**
     * Problems of a single read and the path of the value being converted.
     */
    private static final class Report {
        private final List<MxJsonProblem> problems;
        private final StringBuilder path = new StringBuilder("$");

        Report(final List<MxJsonProblem> problems) {
            this.problems = problems;
        }

        /**
         * @return the mark to pass to {@link #exit(int)}
         */
        int enterProperty(final String name) {
            final int mark = path.length();
            if (isIdentifier(name)) {
                path.append('.').append(name);
            } else {
                path.append("['")
                        .append(name.replace("\\", "\\\\").replace("'", "\\'"))
                        .append("']");
            }
            return mark;
        }

        int enterIndex(final int index) {
            final int mark = path.length();
            path.append('[').append(index).append(']');
            return mark;
        }

        void exit(final int mark) {
            path.setLength(mark);
        }

        void add(final Kind kind, final JsonElement json, final Type type) {
            add(kind, json, type, Collections.emptyList());
        }

        void addInvalidCode(final JsonElement json, final Class<?> codeList) {
            final List<String> allowed = new ArrayList<>();
            for (Object constant : codeList.getEnumConstants()) {
                allowed.add(((Enum<?>) constant).name());
            }
            add(Kind.INVALID_CODE, json, codeList, allowed);
        }

        private void add(final Kind kind, final JsonElement json, final Type type, final List<String> allowed) {
            problems.add(new MxJsonProblem(kind, path.toString(), json.toString(), typeName(type), allowed));
        }

        private static boolean isIdentifier(final String name) {
            if (name.isEmpty() || Character.isDigit(name.charAt(0))) {
                return false;
            }
            for (int i = 0; i < name.length(); i++) {
                final char c = name.charAt(i);
                if (c != '_' && !Character.isLetterOrDigit(c)) {
                    return false;
                }
            }
            return true;
        }
    }
}
