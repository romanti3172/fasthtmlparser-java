package io.github.romanti3172.fasthtmlparser;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One item of the structured data of a page: a product, an offer, a breadcrumb list, an article, a person... with
 * its properties as the page wrote them.
 * <p>
 * {@link #value()} is the item in the form of JSON-LD, whatever the source: an object with {@code "@type"}, maybe
 * {@code "@id"}, and its properties, where an item inside it is an object and a property given more than once is an
 * array.
 * <p>
 * Sites write the same thing in different ways: a price as {@code 1990} or {@code "1990"}, one image as a string and
 * several as an array, a brand as {@code "Apple"} or {@code {"@type":"Brand","name":"Apple"}}. The get methods take
 * each of these: a number and a string give the same {@link #getString} and {@link #getDecimal}, an array gives its
 * first value, and {@link #getItems} follows an {@code {"@id":...}} reference to the item with that id. Read through
 * them rather than through {@link #value()}.
 */
public final class StructuredItem {
    private static final String[] SCHEMA_PREFIXES =
        {"https://schema.org/", "http://schema.org/", "https://www.schema.org/", "http://www.schema.org/", "schema:"};
    private static final String[] URL_PROPERTIES = {"url", "contentUrl", "@id"};

    private final JsonValue value;
    private final StructuredDataSource source;
    private final int position;
    private final List<String> types;
    private final String id;
    StructuredData owner;

    StructuredItem(JsonValue value, StructuredDataSource source, int position) {
        this.value = value;
        this.source = source;
        this.position = position;
        this.types = typesOf(value);
        this.id = idOf(value);
    }

    /**
     * The types ({@code "@type"}) without the schema.org prefix: {@code "https://schema.org/Product"} gives
     * {@code "Product"}. Empty when the item has none. A type of another vocabulary is kept whole.
     */
    public List<String> types() {
        return types;
    }

    /** The {@code "@id"} as it is written (often an address or {@code "#product"}); null when there is none. */
    public String id() {
        return id;
    }

    /** Where the item was written. */
    public StructuredDataSource source() {
        return source;
    }

    /**
     * Where its block starts in the page: the index of the char of {@code <script}. An item inside another one has
     * the position of that one.
     */
    public int position() {
        return position;
    }

    /** The item as a JSON object, in the form of JSON-LD. */
    public JsonValue value() {
        return value;
    }

    /**
     * Whether the item is of the type, compared without the schema.org prefix and the case. Only the type itself: a
     * {@code NewsArticle} is not an {@code Article} here.
     */
    public boolean is(String type) {
        if (type == null) throw new NullPointerException("type");
        type = shortType(type);
        for (String t : types) {
            if (t.equalsIgnoreCase(type)) return true;
        }
        return false;
    }

    /** Whether the item has the property, whatever its value. */
    public boolean has(String property) {
        return value.isObject() && value.get(property) != null;
    }

    /**
     * The value of the property as text: a string trimmed and with HTML entities decoded (sites put {@code &amp;amp;}
     * and {@code &amp;nbsp;} into JSON), a number as it is written, true or false; the first one of an array; the
     * {@code "@value"} of a value object. Null when the property is missing, empty or an item.
     */
    public String getString(String property) {
        JsonValue v = get(property);
        return v == null ? null : text(v);
    }

    /** Every value of the property as text (see {@link #getString}): one for a single value, those of an array, none when missing. */
    public List<String> getStrings(String property) {
        JsonValue v = get(property);
        if (v == null) return Collections.emptyList();
        if (!v.isArray()) {
            String one = text(v);
            return one == null ? Collections.emptyList() : Collections.singletonList(one);
        }
        List<String> list = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            String text = text(v.at(i));
            if (text != null) list.add(text);
        }
        return Collections.unmodifiableList(list);
    }

    /**
     * The value of the property as a number: a JSON number, or a string such as {@code "1990"}, {@code "1 990,50"} or
     * {@code "1,990.50"} (spaces and the thousands separator are dropped). The first one of an array. Null when the
     * property is missing or is not a number. The number is what .NET's decimal holds: up to 28 decimals and 96 bits.
     */
    public BigDecimal getDecimal(String property) {
        JsonValue v = get(property);
        return v == null ? null : number(v);
    }

    /**
     * The value of the property as an address, made absolute against the address of the page when it has one: a
     * string, or the {@code "url"}, {@code "contentUrl"} or {@code "@id"} of an item (an {@code ImageObject}). The
     * first one of an array. Null when missing.
     */
    public String getUrl(String property) {
        JsonValue v = get(property);
        return v == null ? null : url(v);
    }

    /** Every address of the property (see {@link #getUrl}), such as all the images of a product. */
    public List<String> getUrls(String property) {
        JsonValue v = get(property);
        if (v == null) return Collections.emptyList();
        if (!v.isArray()) {
            String one = url(v);
            return one == null ? Collections.emptyList() : Collections.singletonList(one);
        }
        List<String> list = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            String url = url(v.at(i));
            if (url != null) list.add(url);
        }
        return Collections.unmodifiableList(list);
    }

    /** The first item of the property (see {@link #getItems}); null when there is none. */
    public StructuredItem getItem(String property) {
        List<StructuredItem> items = getItems(property);
        return items.isEmpty() ? null : items.get(0);
    }

    /**
     * The items of the property: one for an object, those of an array. A reference ({@code {"@id":"#offer"}}) gives
     * the item with that id on the page when there is one. Strings and numbers are not items: read them with
     * {@link #getString}.
     */
    public List<StructuredItem> getItems(String property) {
        JsonValue v = get(property);
        if (v == null) return Collections.emptyList();
        if (v.isObject()) return Collections.singletonList(item(v));
        if (!v.isArray()) return Collections.emptyList();
        List<StructuredItem> list = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            if (v.at(i).isObject()) list.add(item(v.at(i)));
        }
        return Collections.unmodifiableList(list);
    }

    /** The types and the id, for the debugger. */
    @Override
    public String toString() {
        return (types.isEmpty() ? "(no type)" : String.join(", ", types)) + (id == null ? "" : " " + id);
    }

    StructuredItem nested(JsonValue v) {
        StructuredItem item = new StructuredItem(v, source, position);
        item.owner = owner;
        return item;
    }

    private StructuredItem item(JsonValue v) {
        if (isReference(v) && owner != null) {
            String ref = idOf(v);
            StructuredItem target = ref == null ? null : owner.findById(ref);
            if (target != null) return target;
        }
        return nested(v);
    }

    private JsonValue get(String property) {
        if (property == null) throw new NullPointerException("property");
        return value.isObject() ? value.get(property) : null;
    }

    // ----- values -----

    private static String text(JsonValue v) {
        switch (v.kind()) {
            case STRING: {
                String text = v.asString();
                if (text.isEmpty()) return null;
                if (text.indexOf('&') >= 0) text = Decode.decode(text, false);
                text = Chars.trimSpace(text);
                return text.isEmpty() ? null : text;
            }
            case NUMBER:
                return v.numberText();
            case TRUE:
                return "true";
            case FALSE:
                return "false";
            case ARRAY:
                for (int i = 0; i < v.size(); i++) {
                    String first = text(v.at(i));
                    if (first != null) return first;
                }
                return null;
            case OBJECT: {
                JsonValue inner = v.get("@value");
                return inner != null && !inner.isObject() ? text(inner) : null;
            }
            default:
                return null;
        }
    }

    private static BigDecimal number(JsonValue v) {
        switch (v.kind()) {
            case NUMBER:
                return toDecimal(new BigDecimal(v.numberText()), true);
            case STRING:
                return parseNumber(text(v));
            case ARRAY:
                for (int i = 0; i < v.size(); i++) {
                    BigDecimal first = number(v.at(i));
                    if (first != null) return first;
                }
                return null;
            case OBJECT: {
                JsonValue inner = v.get("@value");
                return inner != null && !inner.isObject() ? number(inner) : null;
            }
            default:
                return null;
        }
    }

    private static final BigInteger DECIMAL_LIMIT = BigInteger.ONE.shiftLeft(96);

    /**
     * The number as .NET's decimal holds it: 96 bits and at most 28 decimals; null when it is too large for one. Past
     * that it is rounded as .NET rounds: half to even, but the JSON reader (Utf8Parser) rounds half up when the first
     * digit dropped is the 30th one of the number.
     */
    static BigDecimal toDecimal(BigDecimal number, boolean json) {
        if (number.signum() != 0 && number.precision() - number.scale() > 29) return null;
        if (number.scale() < 0) number = number.setScale(0);
        int scale = Math.min(number.scale(), 28);
        BigDecimal result = rounded(number, scale, json);
        while (result.unscaledValue().abs().compareTo(DECIMAL_LIMIT) >= 0) {
            if (scale == 0) return null;
            scale--;
            result = rounded(number, scale, json);
        }
        return result;
    }

    private static BigDecimal rounded(BigDecimal number, int scale, boolean json) {
        if (scale == number.scale()) return number;
        int kept = number.precision() - (number.scale() - scale);
        return number.setScale(scale, json && kept == 29 ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN);
    }

    /** "1990", "1 990,50", "1,990.50", "1.990,50", "-5": the separator that comes last is the decimal one. */
    static BigDecimal parseNumber(String text) {
        if (text == null || text.isEmpty()) return null;

        char[] buffer = new char[text.length()];
        int length = 0;
        int dots = 0;
        int commas = 0;
        int lastDot = -1;
        int lastComma = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Chars.isUnicodeSpace(c) || c == '\'' || c == '\u2019') continue; // 1 990, 1'990, U+00A0, U+202F
            if (c == '.') {
                dots++;
                lastDot = length;
            } else if (c == ',') {
                commas++;
                lastComma = length;
            } else if (!(c >= '0' && c <= '9') && !(length == 0 && (c == '-' || c == '+'))) {
                return null;
            }
            buffer[length++] = c;
        }

        // the decimal separator, or -1 when there is none
        int point;
        if (dots > 0 && commas > 0) point = Math.max(lastDot, lastComma);
        else if (commas == 1) point = length - lastComma - 1 == 3 ? -1 : lastComma; // "1,990" is a thousand
        else if (dots == 1) point = lastDot;
        else point = -1;                                                            // "1,000,000", "1.000.000"

        StringBuilder b = new StringBuilder(length);
        boolean digits = false;
        for (int i = 0; i < length; i++) {
            char c = buffer[i];
            if (c == '.' || c == ',') {
                if (i != point) continue;
                c = '.';
            } else if (c >= '0' && c <= '9') {
                digits = true;
            }
            b.append(c);
        }
        // what decimal.TryParse takes with a leading sign and a decimal point: "5", "+5", "5.", ".5"
        if (!digits) return null;
        try {
            return toDecimal(new BigDecimal(b.toString()), false);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String url(JsonValue v) {
        String url;
        switch (v.kind()) {
            case STRING:
                url = text(v);
                break;
            case OBJECT:
                url = objectUrl(v);
                break;
            case ARRAY:
                url = null;
                for (int i = 0; i < v.size() && url == null; i++) {
                    JsonValue item = v.at(i);
                    if (item.isString()) url = text(item);
                    else if (item.isObject()) url = objectUrl(item);
                }
                break;
            default:
                url = null;
        }
        return url == null ? null : resolve(url);
    }

    private String objectUrl(JsonValue item) {
        // {"@id":"#primaryimage"}: the address of the ImageObject with that id, not the id itself
        if (isReference(item) && owner != null) {
            String ref = idOf(item);
            StructuredItem target = ref == null ? null : owner.findById(ref);
            if (target != null) item = target.value;
        }
        for (String name : URL_PROPERTIES) {
            JsonValue inner = item.get(name);
            String found = inner == null ? null : text(inner);
            if (found != null) return found;
        }
        return null;
    }

    private String resolve(String url) {
        Links.Url base = owner == null ? null : owner.base;
        if (base == null) return url;
        if (Links.isAbsoluteLink(url) && !Chars.startsWithFold(url, 0, "file:")) return url;
        return Links.resolveRelative(url, base);
    }

    // ----- types and ids -----

    static String shortType(String type) {
        type = Chars.trimSpace(type);
        for (String prefix : SCHEMA_PREFIXES) {
            if (Chars.startsWithFold(type, 0, prefix)) return type.substring(prefix.length());
        }
        return type;
    }

    private static List<String> typesOf(JsonValue v) {
        JsonValue type = v.isObject() ? v.get("@type") : null;
        if (type == null) return Collections.emptyList();
        if (type.isString()) {
            String one = shortType(type.asString());
            return one.isEmpty() ? Collections.emptyList() : Collections.singletonList(one);
        }
        if (!type.isArray()) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        for (int i = 0; i < type.size(); i++) {
            JsonValue t = type.at(i);
            if (t.isString()) {
                String one = shortType(t.asString());
                if (!one.isEmpty()) list.add(one);
            }
        }
        return Collections.unmodifiableList(list);
    }

    /** Whether the object has the type (given short); compared without the prefix and the case. */
    static boolean hasType(JsonValue v, String type) {
        JsonValue types = v.get("@type");
        if (types == null) return false;
        if (types.isString()) return shortType(types.asString()).equalsIgnoreCase(type);
        if (!types.isArray()) return false;
        for (int i = 0; i < types.size(); i++) {
            JsonValue t = types.at(i);
            if (t.isString() && shortType(t.asString()).equalsIgnoreCase(type)) return true;
        }
        return false;
    }

    static String idOf(JsonValue v) {
        JsonValue id = v.isObject() ? v.get("@id") : null;
        if (id == null || !id.isString()) return null;
        String text = Chars.trimSpace(id.asString());
        return text.isEmpty() ? null : text;
    }

    /** An object that only points to an item: {@code {"@id":"#product"}}. */
    static boolean isReference(JsonValue v) {
        if (!v.isObject() || v.size() == 0) return false;
        for (int i = 0; i < v.size(); i++) {
            if (!v.name(i).equals("@id")) return false;
        }
        return true;
    }
}
