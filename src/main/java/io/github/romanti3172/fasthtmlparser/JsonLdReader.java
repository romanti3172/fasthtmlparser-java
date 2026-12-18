package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.List;

/**
 * The JSON-LD blocks of a page ({@code <script type="application/ld+json">}) read into items. A block is read as it
 * is first; when that fails, the mistakes sites make are put right and it is read again.
 */
final class JsonLdReader {
    private static final int MAX_ARRAY_DEPTH = 8;

    private JsonLdReader() {
    }

    static StructuredData read(HtmlDocument document) {
        String source = document.source();
        int script = Tag.SCRIPT.ordinal();
        List<StructuredItem> items = new ArrayList<>();
        List<StructuredDataError> errors = new ArrayList<>();

        for (HtmlNode node : document.nodes) {
            if (node.key != script || node.innerStart <= 0 || node.innerEnd < node.innerStart) continue;
            if (!isJsonLd(node.attr("type"))) continue;

            String text = clean(source.substring(node.innerStart, node.innerEnd + 1));
            if (text.isEmpty()) continue;

            String[] error = new String[1];
            List<JsonValue> values = readValues(text, error, false);
            if (error[0] != null) errors.add(new StructuredDataError(StructuredDataSource.JSON_LD, node.start, error[0]));
            for (JsonValue value : values) add(value, node.start, items, 0);
        }
        return new StructuredData(items, errors, document.base);
    }

    /** "application/ld+json", in any case, with spaces or with parameters after a ';'. */
    static boolean isJsonLd(String type) {
        if (type == null || type.isEmpty()) return false;
        int semicolon = type.indexOf(';');
        if (semicolon >= 0) type = type.substring(0, semicolon);
        return Chars.trimSpace(type).equalsIgnoreCase("application/ld+json");
    }

    /** The block without what wraps the JSON: spaces, {@code <!-- -->}, CDATA, a trailing ';' or ','. */
    static String clean(String text) {
        while (true) {
            int length = text.length();
            text = Chars.trimSpace(text);
            if (text.startsWith("<!--")) text = text.substring(4);
            if (text.endsWith("-->")) text = text.substring(0, text.length() - 3);
            if (text.startsWith("<![CDATA[")) text = text.substring(9);
            if (text.endsWith("]]>")) text = text.substring(0, text.length() - 3);
            // "//<![CDATA[" and "//]]>" are comments, which the reader skips
            int end = text.length();
            while (end > 0) {
                char c = text.charAt(end - 1);
                if (c != ' ' && c != '\t' && c != '\r' && c != '\n' && c != ';' && c != ',') break;
                end--;
            }
            text = text.substring(0, end);
            if (text.length() == length) return text;
        }
    }

    /** The values of the block; when it cannot be read, those read before the mistake and its message in error[0]. */
    static List<JsonValue> readValues(String text, String[] error, boolean decoded) {
        List<JsonValue> values = new ArrayList<>();
        if (JsonReader.readAll(text, values, error)) return values;

        // raw line breaks and tabs in strings, \' and other escapes JSON does not have
        List<JsonValue> partial = values;
        String repaired = repair(text);
        if (repaired != null) {
            List<JsonValue> second = new ArrayList<>();
            if (JsonReader.readAll(repaired, second, new String[1])) {
                error[0] = null;
                return second;
            }
            if (second.size() > partial.size()) partial = second;
        }

        // {...},{...}: objects with commas between them, as if in an array
        if (text.charAt(0) == '{') {
            List<JsonValue> third = new ArrayList<>();
            if (JsonReader.readAll("[" + (repaired != null ? repaired : text) + "]", third, new String[1])) {
                error[0] = null;
                return third;
            }
        }

        // the whole block escaped as HTML: {&quot;@type&quot;:&quot;Product&quot;}
        if (!decoded && partial.isEmpty() && (text.contains("&quot;") || text.contains("&#34;"))) {
            String[] decodedError = new String[1];
            List<JsonValue> fourth = readValues(clean(Decode.decode(text, false)), decodedError, true);
            if (decodedError[0] == null) {
                error[0] = null;
                return fourth;
            }
            if (!fourth.isEmpty()) partial = fourth;
        }
        return partial;
    }

    /**
     * The text with what breaks JSON inside strings put right: control chars (a line break, a tab) escaped,
     * {@code \'} made a plain quote, a backslash before a char that is no escape made a backslash of its own. Null when
     * there was nothing to change.
     */
    static String repair(String text) {
        StringBuilder b = new StringBuilder(text.length() + 16);
        boolean inString = false;
        boolean changed = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (!inString) {
                if (c == '"') inString = true;
                b.append(c);
                continue;
            }
            if (c == '"') {
                inString = false;
                b.append(c);
            } else if (c == '\\') {
                char next = i + 1 < n ? text.charAt(i + 1) : '\0';
                if (next == '"' || next == '\\' || next == '/' || next == 'b' || next == 'f' || next == 'n' || next == 'r' || next == 't') {
                    b.append(c).append(next);
                    i++;
                } else if (next == 'u' && i + 5 < n && isHex(text, i + 2, 4)) {
                    b.append(text, i, i + 6);
                    i += 5;
                } else if (next == '\'') {
                    b.append('\'');
                    i++;
                    changed = true;
                } else {
                    b.append("\\\\");
                    changed = true;
                }
            } else if (c < ' ') {
                switch (c) {
                    case '\n': b.append("\\n"); break;
                    case '\r': b.append("\\r"); break;
                    case '\t': b.append("\\t"); break;
                    default: b.append(String.format("\\u%04x", (int) c)); break;
                }
                changed = true;
            } else {
                b.append(c);
            }
        }
        return changed ? b.toString() : null;
    }

    private static boolean isHex(String s, int from, int count) {
        for (int i = from; i < from + count; i++) {
            if (!Chars.isHexChar(s.charAt(i))) return false;
        }
        return true;
    }

    /** The items of a value: an object (or the items of its "@graph"), the objects of an array. */
    private static void add(JsonValue value, int position, List<StructuredItem> items, int depth) {
        if (value.isArray()) {
            if (depth >= MAX_ARRAY_DEPTH) return;
            for (int i = 0; i < value.size(); i++) add(value.at(i), position, items, depth + 1);
            return;
        }
        if (!value.isObject()) return;

        JsonValue graph = value.get("@graph");
        if (graph != null) {
            // the object itself only when it is an item too: {"@context":...,"@graph":[...]} is not
            if (value.get("@type") != null) items.add(new StructuredItem(value, StructuredDataSource.JSON_LD, position));
            if (depth < MAX_ARRAY_DEPTH) add(graph, position, items, depth + 1);
            return;
        }
        for (int i = 0; i < value.size(); i++) {
            if (!value.name(i).equals("@context")) {
                items.add(new StructuredItem(value, StructuredDataSource.JSON_LD, position));
                return;
            }
        }
    }
}
