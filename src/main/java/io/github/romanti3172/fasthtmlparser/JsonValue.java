package io.github.romanti3172.fasthtmlparser;

import java.math.BigDecimal;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A JSON value as it was read: an object with its properties in the order of the text (a property written twice is
 * kept twice), an array, a string, a number with the text it was written with, true, false or null. Immutable.
 * <p>
 * {@link StructuredItem#value()} is one; {@link #parse} reads one from text.
 */
public final class JsonValue {
    /** The kind of a JSON value. */
    public enum Kind {
        /** {@code {...}} */
        OBJECT,
        /** {@code [...]} */
        ARRAY,
        /** {@code "..."} */
        STRING,
        /** a number, kept as written */
        NUMBER,
        /** {@code true} */
        TRUE,
        /** {@code false} */
        FALSE,
        /** {@code null} */
        NULL
    }

    static final JsonValue TRUE = new JsonValue(Kind.TRUE, null, null, null);
    static final JsonValue FALSE = new JsonValue(Kind.FALSE, null, null, null);
    static final JsonValue NULL = new JsonValue(Kind.NULL, null, null, null);
    private static final JsonValue[] NO_VALUES = new JsonValue[0];
    private static final String[] NO_NAMES = new String[0];

    private final Kind kind;
    /** the string, or the text of the number */
    private final String text;
    /** the names of the properties of an object */
    private final String[] names;
    /** the values of the properties of an object, the items of an array */
    private final JsonValue[] values;

    private JsonValue(Kind kind, String text, String[] names, JsonValue[] values) {
        this.kind = kind;
        this.text = text;
        this.names = names;
        this.values = values;
    }

    static JsonValue string(String s) {
        return new JsonValue(Kind.STRING, s, null, null);
    }

    static JsonValue number(String text) {
        return new JsonValue(Kind.NUMBER, text, null, null);
    }

    static JsonValue array(List<JsonValue> items) {
        return new JsonValue(Kind.ARRAY, null, null, items.isEmpty() ? NO_VALUES : items.toArray(NO_VALUES));
    }

    static JsonValue object(List<String> names, List<JsonValue> values) {
        return names.isEmpty()
            ? new JsonValue(Kind.OBJECT, null, NO_NAMES, NO_VALUES)
            : new JsonValue(Kind.OBJECT, null, names.toArray(NO_NAMES), values.toArray(NO_VALUES));
    }

    /**
     * Reads one JSON value. Comments ({@code //} and {@code /* *}{@code /}) and trailing commas are allowed, as in
     * the JSON-LD of pages; nesting is limited to 64 arrays and objects.
     *
     * @throws IllegalArgumentException when the text is not one JSON value
     */
    public static JsonValue parse(String json) {
        JsonReader reader = new JsonReader(json);
        JsonValue value = reader.next();
        if (value == null || reader.next() != null) {
            throw new IllegalArgumentException(value == null ? "The input does not contain any JSON value." : "More than one JSON value.");
        }
        return value;
    }

    /** The kind of the value. */
    public Kind kind() {
        return kind;
    }

    /** Whether it is an object. */
    public boolean isObject() {
        return kind == Kind.OBJECT;
    }

    /** Whether it is an array. */
    public boolean isArray() {
        return kind == Kind.ARRAY;
    }

    /** Whether it is a string. */
    public boolean isString() {
        return kind == Kind.STRING;
    }

    /** Whether it is a number. */
    public boolean isNumber() {
        return kind == Kind.NUMBER;
    }

    /** The string of a string value (escapes resolved); null for any other kind. */
    public String asString() {
        return kind == Kind.STRING ? text : null;
    }

    /** The text of a number as it was written ({@code 1.50}, {@code 1e3}); null for any other kind. */
    public String numberText() {
        return kind == Kind.NUMBER ? text : null;
    }

    /** The number as a BigDecimal, exactly as written; null for any other kind. */
    public BigDecimal asDecimal() {
        return kind == Kind.NUMBER ? new BigDecimal(text) : null;
    }

    /** The number of items of an array or properties of an object; 0 for any other kind. */
    public int size() {
        return values == null ? 0 : values.length;
    }

    /** The items of an array; empty for any other kind. */
    public List<JsonValue> items() {
        return kind == Kind.ARRAY ? Collections.unmodifiableList(Arrays.asList(values)) : Collections.emptyList();
    }

    /** The properties of an object in the order of the text, a repeated one as often as it is written; empty for any other kind. */
    public List<Map.Entry<String, JsonValue>> properties() {
        if (kind != Kind.OBJECT) return Collections.emptyList();
        List<Map.Entry<String, JsonValue>> list = new ArrayList<>(names.length);
        for (int i = 0; i < names.length; i++) list.add(new AbstractMap.SimpleImmutableEntry<>(names[i], values[i]));
        return Collections.unmodifiableList(list);
    }

    /** The name of the property at the index of an object. */
    String name(int i) {
        return names[i];
    }

    /** The item of an array or the value of a property of an object at the index. */
    JsonValue at(int i) {
        return values[i];
    }

    /**
     * The value of the property of an object; the last one when it is written more than once (as System.Text.Json
     * does). Null when there is no such property or this is not an object.
     */
    public JsonValue get(String name) {
        if (kind != Kind.OBJECT) return null;
        for (int i = names.length - 1; i >= 0; i--) {
            if (names[i].equals(name)) return values[i];
        }
        return null;
    }

    /** Whether it is an object with the property. */
    public boolean has(String name) {
        return get(name) != null;
    }

    /** The value written as compact JSON: no spaces or comments, numbers as they were written. */
    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        write(b);
        return b.toString();
    }

    void write(StringBuilder b) {
        switch (kind) {
            case OBJECT:
                b.append('{');
                for (int i = 0; i < names.length; i++) {
                    if (i > 0) b.append(',');
                    quote(b, names[i]);
                    b.append(':');
                    values[i].write(b);
                }
                b.append('}');
                break;
            case ARRAY:
                b.append('[');
                for (int i = 0; i < values.length; i++) {
                    if (i > 0) b.append(',');
                    values[i].write(b);
                }
                b.append(']');
                break;
            case STRING:
                quote(b, text);
                break;
            case NUMBER:
                b.append(text);
                break;
            case TRUE:
                b.append("true");
                break;
            case FALSE:
                b.append("false");
                break;
            default:
                b.append("null");
                break;
        }
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        b.append('"');
    }

    /** Equal kind and content: the same properties in the same order, numbers compared by their text. */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof JsonValue)) return false;
        JsonValue v = (JsonValue) o;
        return kind == v.kind && java.util.Objects.equals(text, v.text) && Arrays.equals(names, v.names) && Arrays.equals(values, v.values);
    }

    @Override
    public int hashCode() {
        return kind.hashCode() * 31 + java.util.Objects.hash(text) * 17 + Arrays.hashCode(names) * 7 + Arrays.hashCode(values);
    }
}
