package io.github.romanti3172.fasthtmlparser;

import java.util.Objects;

/**
 * An attribute of a tag, as {@link HtmlNode#attributes()} returns it: the name in lower case and the value decoded,
 * as a browser reads them.
 */
public final class TagAttribute {
    private final String name;
    private final String value;
    private final HtmlDocument document;
    /** -1: no value */
    private final int valueStart;
    private final int valueLength;

    TagAttribute(String name, String value, HtmlDocument document, int valueStart, int valueLength) {
        this.name = name;
        this.value = value;
        this.document = document;
        this.valueStart = valueStart;
        this.valueLength = valueLength;
    }

    /** The name in lower case ({@code DATA-ID} → {@code data-id}). */
    public String name() {
        return name;
    }

    /**
     * The value with character references decoded ({@code title="It&#39;s"} → {@code It's}), as
     * {@link HtmlNode#attr(String)} returns it; "" for an attribute without a value ({@code <input disabled>}).
     */
    public String value() {
        return value;
    }

    /** The value exactly as written in the source, as {@link HtmlNode#attrRaw(String)} returns it. Made on each call. */
    public String body() {
        return hasValue() ? document.source().substring(valueStart, valueStart + valueLength) : "";
    }

    /** Whether the attribute has a value: false for {@code <input disabled>}, true for {@code disabled=""}. */
    public boolean hasValue() {
        return document != null && valueStart >= 0;
    }

    /** {@code name="value"}, or the name alone for an attribute without a value. */
    @Override
    public String toString() {
        return hasValue() ? name + "=\"" + value + "\"" : name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TagAttribute)) return false;
        TagAttribute a = (TagAttribute) o;
        return valueStart == a.valueStart && valueLength == a.valueLength && document == a.document
            && name.equals(a.name) && value.equals(a.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, value, valueStart, valueLength);
    }
}
