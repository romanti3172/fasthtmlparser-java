package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads JSON values one after another, accepting and refusing what System.Text.Json's Utf8JsonReader does with the
 * options of the .NET JSON-LD reader: trailing commas allowed, comments skipped, at most 64 nested arrays and
 * objects, several values one after another ({@code {...}{...}}), no NaN or Infinity. A lone surrogate in a string
 * becomes U+FFFD, as encoding the text to UTF-8 makes it in .NET.
 */
final class JsonReader {
    static final int MAX_DEPTH = 64;

    private final String s;
    private final int length;
    private int p;
    private int depth;
    private final StringBuilder buffer = new StringBuilder();

    JsonReader(String s) {
        this.s = s;
        this.length = s.length();
    }

    /** The next value at the top; null at the end of the text. Throws IllegalArgumentException on a mistake. */
    JsonValue next() {
        skip();
        if (p >= length) return null;
        return value();
    }

    /** The values read until the end of the text or the mistake: true when there was none. */
    static boolean readAll(String text, List<JsonValue> values, String[] error) {
        JsonReader reader = new JsonReader(text);
        try {
            for (JsonValue v = reader.next(); v != null; v = reader.next()) values.add(v);
            return true;
        } catch (IllegalArgumentException e) {
            error[0] = e.getMessage();
            return false;
        }
    }

    private IllegalArgumentException fail(String what) {
        int line = 0;
        int lineStart = 0;
        for (int i = 0; i < p && i < length; i++) {
            if (s.charAt(i) == '\n') {
                line++;
                lineStart = i + 1;
            }
        }
        return new IllegalArgumentException(what + " LineNumber: " + line + " | PositionInLine: " + (p - lineStart) + ".");
    }

    private String found() {
        return p >= length ? "the end of the data" : "'" + s.charAt(p) + "'";
    }

    /** Skips whitespace and comments. */
    private void skip() {
        while (p < length) {
            char c = s.charAt(p);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                p++;
            } else if (c == '/') {
                comment();
            } else {
                return;
            }
        }
    }

    private void spaces() {
        while (p < length) {
            char c = s.charAt(p);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            p++;
        }
    }

    private void comment() {
        if (p + 1 >= length) throw fail("Unexpected end of data while reading a comment.");
        char next = s.charAt(p + 1);
        if (next == '/') {
            p += 2;
            while (p < length) {
                char c = s.charAt(p);
                if (c == '\n' || c == '\r') return;
                if (c == '\u2028' || c == '\u2029') throw fail("Found invalid line or paragraph separator character while reading a comment.");
                p++;
            }
        } else if (next == '*') {
            int end = s.indexOf("*/", p + 2);
            if (end < 0) {
                p = length;
                throw fail("Expected end of comment, but instead reached end of data.");
            }
            p = end + 2;
        } else {
            throw fail("'" + next + "' is invalid after '/' at the beginning of the comment. Expected either '/' or '*'.");
        }
    }

    private JsonValue value() {
        if (p >= length) throw fail("Expected a value, but instead reached the end of the data.");
        char c = s.charAt(p);
        switch (c) {
            case '{':
                return object();
            case '[':
                return array();
            case '"':
                return JsonValue.string(string());
            case 't':
                literal("true");
                return JsonValue.TRUE;
            case 'f':
                literal("false");
                return JsonValue.FALSE;
            case 'n':
                literal("null");
                return JsonValue.NULL;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) return number();
                throw fail(found() + " is an invalid start of a value.");
        }
    }

    private void literal(String word) {
        if (!s.startsWith(word, p)) throw fail("'" + s.charAt(p) + "' is an invalid JSON literal. Expected the literal '" + word + "'.");
        p += word.length();
    }

    private JsonValue number() {
        int start = p;
        if (s.charAt(p) == '-') p++;
        if (p >= length || !digit(s.charAt(p))) throw fail(found() + " is invalid within a number, immediately after a sign character ('+' or '-'). Expected a digit ('0'-'9').");
        if (s.charAt(p) == '0') {
            p++;
        } else {
            while (p < length && digit(s.charAt(p))) p++;
        }
        if (p < length && s.charAt(p) == '.') {
            p++;
            if (p >= length || !digit(s.charAt(p))) throw fail(found() + " is invalid within a number, immediately after a decimal point ('.'). Expected a digit ('0'-'9').");
            while (p < length && digit(s.charAt(p))) p++;
        }
        if (p < length && (s.charAt(p) == 'e' || s.charAt(p) == 'E')) {
            p++;
            if (p < length && (s.charAt(p) == '+' || s.charAt(p) == '-')) p++;
            if (p >= length || !digit(s.charAt(p))) throw fail(found() + " is invalid within a number, immediately after the exponent. Expected a digit ('0'-'9').");
            while (p < length && digit(s.charAt(p))) p++;
        }
        if (p < length) {
            char c = s.charAt(p);
            if (c != ',' && c != '}' && c != ']' && c != ' ' && c != '\n' && c != '\r' && c != '\t' && c != '/') {
                throw fail("'" + c + "' is invalid at the end of a number. Expected a delimiter.");
            }
        }
        return JsonValue.number(s.substring(start, p));
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    /** The string at p (on the opening quote), with its escapes resolved. */
    private String string() {
        int start = ++p;
        // the plain run: no escapes and no surrogates
        while (p < length) {
            char c = s.charAt(p);
            if (c == '"') {
                return s.substring(start, p++);
            }
            if (c == '\\' || c < 0x20 || Character.isSurrogate(c)) break;
            p++;
        }
        StringBuilder b = buffer;
        b.setLength(0);
        boolean escapedSurrogate = false;
        b.append(s, start, p);
        while (p < length) {
            char c = s.charAt(p);
            if (c == '"') {
                p++;
                return escapedSurrogate ? pairedOnly(b) : b.toString();
            }
            if (c < 0x20) throw fail("'0x" + String.format("%02X", (int) c) + "' is invalid within a JSON string. The string should be correctly escaped.");
            if (c == '\\') {
                if (p + 1 >= length) break;
                char e = s.charAt(p + 1);
                switch (e) {
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u': {
                        int v = 0;
                        for (int i = 0; i < 4; i++) {
                            int h = p + 2 + i < length ? hex(s.charAt(p + 2 + i)) : -1;
                            if (h < 0) {
                                p += 2 + i;
                                throw fail(found() + " is not a hex digit following '\\u' within a JSON string. The string should be correctly escaped.");
                            }
                            v = v * 16 + h;
                        }
                        b.append((char) v);
                        if (Character.isSurrogate((char) v)) escapedSurrogate = true;
                        p += 4;
                        break;
                    }
                    default:
                        p++;
                        throw fail("'" + e + "' is an invalid escapable character within a JSON string. The string should be correctly escaped.");
                }
                p += 2;
                continue;
            }
            if (Character.isHighSurrogate(c) && p + 1 < length && Character.isLowSurrogate(s.charAt(p + 1))) {
                b.append(c).append(s.charAt(p + 1));
                p += 2;
                continue;
            }
            b.append(Character.isSurrogate(c) ? '\uFFFD' : c);
            p++;
        }
        p = length;
        throw fail("Expected end of string, but instead reached end of data.");
    }

    /** The text with a surrogate that is not one of a pair made U+FFFD. */
    private static String pairedOnly(StringBuilder b) {
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < b.length() && Character.isLowSurrogate(b.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                b.setCharAt(i, '\uFFFD');
            }
        }
        return b.toString();
    }

    private void open() {
        if (depth >= MAX_DEPTH) throw fail("The maximum configured depth of " + MAX_DEPTH + " has been exceeded. Cannot read next JSON object.");
        depth++;
        p++;
    }

    private JsonValue array() {
        open();
        List<JsonValue> items = new ArrayList<>();
        skip();
        if (p < length && s.charAt(p) == ']') {
            p++;
            depth--;
            return JsonValue.array(items);
        }
        while (true) {
            items.add(value());
            skip();
            if (p >= length) throw fail("Expected depth to be zero at the end of the JSON payload. There is an open JSON object or array that should be closed.");
            char c = s.charAt(p);
            if (c == ']') {
                p++;
                depth--;
                return JsonValue.array(items);
            }
            if (c != ',') throw fail(found() + " is invalid after a value. Expected either ',', '}', or ']'.");
            p++;
            skip();
            if (p < length && s.charAt(p) == ']') {
                p++;
                depth--;
                return JsonValue.array(items);
            }
        }
    }

    private JsonValue object() {
        open();
        List<String> names = new ArrayList<>();
        List<JsonValue> values = new ArrayList<>();
        skip();
        if (p < length && s.charAt(p) == '}') {
            p++;
            depth--;
            return JsonValue.object(names, values);
        }
        while (true) {
            if (p >= length) throw fail("Expected depth to be zero at the end of the JSON payload. There is an open JSON object or array that should be closed.");
            if (s.charAt(p) != '"') throw fail(found() + " is an invalid start of a property name. Expected a '\"'.");
            names.add(string());
            // no comments between the name and the colon, as in Utf8JsonReader
            spaces();
            if (p >= length || s.charAt(p) != ':') throw fail(found() + " is invalid after a property name. Expected a ':'.");
            p++;
            skip();
            values.add(value());
            skip();
            if (p >= length) throw fail("Expected depth to be zero at the end of the JSON payload. There is an open JSON object or array that should be closed.");
            char c = s.charAt(p);
            if (c == '}') {
                p++;
                depth--;
                return JsonValue.object(names, values);
            }
            if (c != ',') throw fail(found() + " is invalid after a value. Expected either ',', '}', or ']'.");
            p++;
            skip();
            if (p < length && s.charAt(p) == '}') {
                p++;
                depth--;
                return JsonValue.object(names, values);
            }
        }
    }
}
