package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Writes the allowed part of a document anew, in one pass over the tag list: a port of z3l.FastHtmlParser's
 * SanitizerWriter and SanitizerPolicy.
 *
 * <p>Nothing of the input is copied as it is: a kept tag is written by its lower-case name with its kept attributes
 * in double quotes (their values decoded, checked and escaped), every text is decoded and escaped, comments and what
 * is left of markup in the text (end tags, a tag cut off) are dropped, and every element that is opened is closed
 * where the parser ended it. A browser therefore reads the result as it was written, whatever the parser made of the
 * input: the result has only allowed tags, and no text in it can start markup.
 */
final class Sanitizer {

    // ----- entry points -----

    /** The whole document, sanitized. */
    static String sanitize(HtmlDocument document, SanitizeOptions options) {
        // A page that starts with "<?xml" is parsed as XML, without the rules by which HTML closes tags (a <p> before
        // a <div>). A browser reads the result as HTML, and there "<?xml ...>" is a comment: so is "<!xml ...>",
        // which keeps the parser in HTML.
        String source = document.source();
        int start = 0;
        while (start < source.length() && (Chars.isUnicodeSpace(source.charAt(start)) || source.charAt(start) == 0xFEFF)) start++;
        if (source.regionMatches(true, start, "<?xml", 0, 5)) {
            String html = source.substring(0, start + 1) + "!" + source.substring(start + 2);
            return sanitize(HtmlDocument.parse(html, document.url()), options);
        }

        Sanitizer writer = new Sanitizer(document, Policy.of(options), source.length());
        writer.write(0, 0, Integer.MAX_VALUE, null, null);
        return writer.result();
    }

    /** The tag with its content, sanitized. */
    static String sanitize(HtmlNode tag, SanitizeOptions options) {
        Sanitizer writer = new Sanitizer(tag.document(), Policy.of(options), tag.end - tag.start + 1);
        writer.write(tag.index(), tag.start, tag.end, null, null);
        return writer.result();
    }

    // ----- the policy -----

    /**
     * {@link SanitizeOptions} read once per call: the known tags as flags by {@link Tag}, the sets looked up by a
     * range of the source. Made anew for each call, so a change of the options is seen by the next one.
     */
    static final class Policy {
        // Never written, whatever the options say: a browser does not read their content as HTML (raw text, foreign
        // content, a template), or they change how the rest of the page is read (base, meta, link).
        private static final Tag[] FORBIDDEN = {
            Tag.SCRIPT, Tag.STYLE, Tag.TEMPLATE, Tag.NOSCRIPT, Tag.NOEMBED, Tag.NOFRAMES,
            Tag.XMP, Tag.PLAINTEXT, Tag.BASE, Tag.META, Tag.LINK, Tag.FRAME, Tag.FRAMESET,
            Tag.SVG, Tag.MATH, Tag.COMMENT, Tag.DOCTYPE, Tag.XML_DECLARATION, Tag.LISTING,
        };

        private static final SanitizeOptions DEFAULT_OPTIONS = new SanitizeOptions();
        private static volatile Policy defaultPolicy;

        final boolean[] allowed = new boolean[Tag.VALUES.length];
        final boolean[] removed = new boolean[Tag.VALUES.length];
        final FoldSet allowedTags;
        final FoldSet removedTags;
        final FoldSet attributes;
        final FoldSet urlAttributes;
        final FoldSet schemes;
        final FoldSet cssProperties;
        final boolean dataAttributes;
        final boolean dataImages;
        final boolean absoluteUrls;
        final String linkRel;

        // Used by the article extractor: lazy images get their real address, see lazySource.
        boolean lazyImages;

        /** The policy of the options; the default options' one is made once. */
        static Policy of(SanitizeOptions options) {
            if (options != null) return new Policy(options);
            Policy p = defaultPolicy;
            if (p == null) defaultPolicy = p = new Policy(DEFAULT_OPTIONS);
            return p;
        }

        Policy(SanitizeOptions options) {
            allowedTags = new FoldSet(options.allowedTags());
            removedTags = new FoldSet(options.removedWithContent());
            attributes = new FoldSet(options.allowedAttributes());
            urlAttributes = new FoldSet(options.urlAttributes());
            schemes = new FoldSet(options.allowedSchemes());
            cssProperties = new FoldSet(options.allowedCssProperties());
            dataAttributes = options.allowDataAttributes();
            dataImages = options.allowDataImages();
            absoluteUrls = options.absoluteUrls();
            String rel = options.linkRel();
            rel = rel == null ? "" : Chars.trimSpace(rel);
            linkRel = rel.isEmpty() ? null : rel;

            for (String name : options.allowedTags()) {
                int tag = Parser.lookupTag(name);
                if (tag >= 0) allowed[tag] = true;
            }
            for (String name : options.removedWithContent()) {
                int tag = Parser.lookupTag(name);
                if (tag >= 0) removed[tag] = true;
            }
            for (Tag tag : FORBIDDEN) allowed[tag.ordinal()] = false;
        }

        /** Whether a custom tag (a name not in {@link Tag}) is kept: it is in the set and is a plain name. */
        boolean allowsCustom(String name) {
            if (!allowedTags.contains(name)) return false;
            for (int i = 0; i < name.length(); i++) {
                char c = name.charAt(i);
                if (!(isAsciiLetterOrDigit(c) || c == '-')) return false;
            }
            return !name.isEmpty() && isAsciiLetter(name.charAt(0));
        }
    }

    /**
     * A set of strings looked up by a range of a string, case ignored as .NET's OrdinalIgnoreCase does (every char
     * by its upper case), without making a string for the lookup.
     */
    static final class FoldSet {
        private final String[] table;
        private final int mask;

        FoldSet(Set<String> values) {
            int size = Integer.highestOneBit(Math.max(8, values.size() * 2)) << 1;
            table = new String[size];
            mask = size - 1;
            for (String v : values) {
                StringBuilder b = new StringBuilder(v.length());
                for (int i = 0; i < v.length(); i++) b.append(fold(v.charAt(i)));
                String folded = b.toString();
                if (contains(folded, 0, folded.length())) continue;
                int slot = hash(folded, 0, folded.length());
                while (table[slot] != null) slot = (slot + 1) & mask;
                table[slot] = folded;
            }
        }

        static char fold(char c) {
            if (c < 128) return c >= 'a' && c <= 'z' ? (char) (c - 32) : c;
            return Character.toUpperCase(c);
        }

        private int hash(String s, int from, int to) {
            int h = 0;
            for (int i = from; i < to; i++) h = h * 31 + fold(s.charAt(i));
            return (h ^ (h >>> 15)) & mask;
        }

        boolean contains(String s) {
            return contains(s, 0, s.length());
        }

        boolean contains(String s, int from, int to) {
            int length = to - from;
            for (int slot = hash(s, from, to); ; slot = (slot + 1) & mask) {
                String v = table[slot];
                if (v == null) return false;
                if (v.length() != length) continue;
                int k = 0;
                while (k < length && fold(s.charAt(from + k)) == v.charAt(k)) k++;
                if (k == length) return true;
            }
        }
    }

    // ----- the writer -----

    // How many open elements endImplied looks through for the one to end. The parser nests at most 512 deep;
    // the bound keeps markup nested deeper than that, or open elements that are not nested (thousands of
    // unclosed <font>), from making the pass quadratic.
    private static final int MAX_IMPLIED_SCAN = 1024;

    private static final int TABLE = Tag.TABLE.ordinal();
    private static final int A = Tag.A.ordinal();
    private static final int IMG = Tag.IMG.ordinal();
    private static final int COMMENT = Tag.COMMENT.ordinal();
    private static final int DOCTYPE = Tag.DOCTYPE.ordinal();
    private static final int XML_DECLARATION = Tag.XML_DECLARATION.ordinal();
    private static final boolean[] TABLE_PARTS = new boolean[Tag.VALUES.length];

    static {
        for (Tag t : new Tag[] {Tag.TR, Tag.TD, Tag.TH, Tag.TBODY, Tag.THEAD, Tag.TFOOT, Tag.CAPTION, Tag.COL, Tag.COLGROUP}) {
            TABLE_PARTS[t.ordinal()] = true;
        }
    }

    private final HtmlDocument document;
    private final HtmlNode[] data;
    private final String source;
    private final Policy policy;

    private char[] buf;
    private int len;

    // the open elements that are written
    private int[] fEnd = new int[32];
    private int[] fInnerEnd = new int[32];
    private int[] fKey = new int[32];
    private String[] fName = new String[32];
    private boolean[] fClosed = new boolean[32]; // its end tag is already written: a tag the browser ends there was written inside it
    private int frameCount;
    private int openTables;     // written <table> elements that are open: the parts of a table are kept only in one
    private final int[] openByKey = new int[Tag.VALUES.length]; // per Tag, the written elements that are open and not ended early

    private final int[] consumed = new int[1];
    private char[] scratch = new char[256];
    private final int[] written = new int[32]; // where the names of the attributes of the open tag start in the result

    Sanitizer(HtmlDocument document, Policy policy, int capacity) {
        this.document = document;
        this.data = document.nodes;
        this.source = document.source();
        this.policy = policy;
        int size = Math.max(256, Math.min(capacity, 1 << 20));
        char[] cached = BUFFER.get();
        if (cached != null && cached.length >= size) {
            BUFFER.set(null);
            this.buf = cached;
        } else {
            this.buf = new char[size];
        }
    }

    // The result buffer of the last call on this thread, reused (as .NET rents it from ArrayPool): up to 2 MB.
    private static final ThreadLocal<char[]> BUFFER = new ThreadLocal<>();

    /** The result; the buffer is handed back for the next call on this thread, the writer is done. */
    String result() {
        String result = len == 0 ? "" : new String(buf, 0, len);
        if (buf.length <= 1 << 20) {
            char[] cached = BUFFER.get();
            if (cached == null || cached.length < buf.length) BUFFER.set(buf);
        }
        buf = new char[0];
        len = 0;
        return result;
    }

    /**
     * {@code source[start..end]}: first is the first tag that starts in it. Tags marked in excluded are left out with
     * their content; a kept tag with a name in renames is written by that name (it must be an allowed one).
     */
    void write(int first, int start, int end, boolean[] excluded, String[] renames) {
        HtmlNode[] data = this.data;
        int count = data.length;
        if (end >= source.length()) end = source.length() - 1;
        if (start > end) return;

        int baseFrames = frameCount;
        int pos = start;

        for (int i = first; i < count; i++) {
            HtmlNode node = data[i];
            int tagStart = node.start;
            if (tagStart > end) break;

            while (frameCount > baseFrames && fEnd[frameCount - 1] < tagStart) pos = close(pos);
            text(pos, tagStart);

            boolean container = node.innerStart > 0 && node.innerEnd > 0;
            pos = container ? node.innerStart : node.end + 1;

            int key = node.key;
            boolean skip;
            if ((excluded != null && excluded[i]) || !isElement(node)) {
                skip = true;
            } else if ((key >= 0 ? policy.allowed[key] : policy.allowsCustom(node.custom)) && (openTables > 0 || key < 0 || !TABLE_PARTS[key])) {
                String renamed = renames == null ? null : renames[i];
                String name = renamed != null ? renamed : key >= 0 ? Parser.TAG_NAMES[key] : node.custom;
                int nameKey = key;
                if (key >= 0 && renamed != null) {
                    int r = Parser.lookupTag(renamed);
                    if (r >= 0) nameKey = r;
                }
                endImplied(nameKey, baseFrames);
                openTag(name, key, node);

                if (key >= 0 && Parser.VOID_TAGS[key]) {
                    skip = true; // nothing is written inside a void element
                } else if (container) {
                    push(node.end, node.innerEnd, name, nameKey);
                    if (nameKey == TABLE) openTables++;
                    skip = false;
                } else {
                    // not closed and with no content (<p> at the end of the page, <div/>): closed right away
                    endTag(name);
                    skip = true;
                }
            } else {
                // left out; its content stays unless it is one of the tags removed with it
                skip = key >= 0 ? policy.removed[key] : policy.removedTags.contains(node.custom);
            }

            if (skip) {
                int nodeEnd = node.end;
                pos = Math.max(pos, nodeEnd + 1);
                while (i + 1 < count && data[i + 1].start <= nodeEnd) i++;
            }
        }

        while (frameCount > baseFrames) pos = close(pos);
        text(pos, end + 1);
    }

    /** An element: not a comment, doctype, XML declaration or other "!..." / "?..." markup. */
    private static boolean isElement(HtmlNode node) {
        int key = node.key;
        if (key >= 0) return key != COMMENT && key != DOCTYPE && key != XML_DECLARATION;
        String name = node.custom;
        return !name.isEmpty() && name.charAt(0) != '!' && name.charAt(0) != '?';
    }

    /**
     * Writes the end tags that a browser puts before a tag of key: a block ends an open &lt;p&gt;, an &lt;li&gt; the
     * open &lt;li&gt;, with the elements inside them. The parser ended them already, unless a tag between them that
     * stops the rule (a &lt;td&gt; out of a table, a &lt;button&gt;) is left out of the result: then they are ended
     * here, as a browser that reads the result will end them.
     */
    private void endImplied(int key, int baseFrames) {
        if (key < 0) return;
        if (Parser.CLOSES_P[key] && Parser.P_RULE.anyOpen(openByKey)) endImplied(Parser.P_RULE, baseFrames);
        Parser.ImpliedEndRule rule = Parser.IMPLIED_END_RULES[key];
        if (rule != null && rule.anyOpen(openByKey)) endImplied(rule, baseFrames);
    }

    private void endImplied(Parser.ImpliedEndRule rule, int baseFrames) {
        int last = Math.max(baseFrames, frameCount - MAX_IMPLIED_SCAN);
        for (int j = frameCount - 1; j >= last; j--) {
            int fk = fKey[j];
            if (fClosed[j] || fk < 0) continue;
            if (rule.targets[fk]) {
                for (int k = frameCount - 1; k >= j; k--) {
                    if (fClosed[k]) continue;
                    fClosed[k] = true;
                    if (fKey[k] >= 0) openByKey[fKey[k]]--;
                    if (fKey[k] == TABLE) openTables--;
                    endTag(fName[k]);
                }
                return;
            }
            if (rule.stops[fk]) return;
        }
    }

    private void push(int end, int innerEnd, String name, int key) {
        if (frameCount == fEnd.length) {
            int n = frameCount * 2;
            fEnd = java.util.Arrays.copyOf(fEnd, n);
            fInnerEnd = java.util.Arrays.copyOf(fInnerEnd, n);
            fKey = java.util.Arrays.copyOf(fKey, n);
            fName = java.util.Arrays.copyOf(fName, n);
            fClosed = java.util.Arrays.copyOf(fClosed, n);
        }
        int f = frameCount++;
        fEnd[f] = end;
        fInnerEnd[f] = innerEnd;
        fKey[f] = key;
        fName[f] = name;
        fClosed[f] = false;
        if (key >= 0) openByKey[key]++;
    }

    private int close(int pos) {
        int f = --frameCount;
        text(pos, fInnerEnd[f] + 1);
        if (!fClosed[f]) {
            if (fKey[f] >= 0) openByKey[fKey[f]]--;
            if (fKey[f] == TABLE) openTables--;
            endTag(fName[f]);
        }
        fName[f] = null;
        return Math.max(pos, fEnd[f] + 1);
    }

    private void endTag(String name) {
        append('<');
        append('/');
        append(name);
        append('>');
    }

    // ----- text -----

    /**
     * {@code source[from..to)} as text: what is left of markup in it (end tags, a tag the parser did not record, a tag
     * cut off at the end) is dropped, character references are decoded, and '&amp;', '&lt;', '&gt;' and U+00A0 are
     * written as references.
     */
    private void text(int from, int to) {
        String s = source;
        if (to > s.length()) to = s.length();
        if (to <= from) return;

        ensureCapacity(to - from + 16);
        // the text is read from a copy in a char array: much faster to scan than the string
        int n = to - from;
        char[] t = scratch;
        if (t.length < n) scratch = t = new char[Math.max(n, t.length * 2)];
        s.getChars(from, to, t, 0);
        int i = from;
        while (i < to) {
            int special = i - from;
            while (special < n) {
                char c = t[special];
                if (c <= '>' ? c == '<' || c == '&' || c == '>' || c == '\r' : c == '\u00A0') break;
                special++;
            }
            special += from;
            if (special > i) {
                ensureCapacity(special - i);
                System.arraycopy(t, i - from, buf, len, special - i);
                len += special - i;
                i = special;
            }
            if (i >= to) return;

            char c = t[i - from];
            if (c == '<') {
                if (Parser.isMarkupStart(s, i, to)) {
                    int close = s.indexOf('>', i + 1);
                    if (close < 0 || close >= to) return; // an unfinished tag: the rest is markup
                    i = close + 1;
                    continue;
                }
                append("&lt;");
            } else if (c == '&') {
                String decoded = decodeReference(s, i + 1, to, consumed);
                if (decoded != null) {
                    for (int k = 0; k < decoded.length(); k++) appendEscaped(decoded.charAt(k));
                    i += consumed[0] + 1;
                    continue;
                }
                append("&amp;");
            } else if (c == '>') {
                append("&gt;");
            } else if (c == '\r') {
                // a browser reads CR LF and a lone CR as LF
                if (i + 1 >= to || s.charAt(i + 1) != '\n') append('\n');
            } else {
                append("&nbsp;");
            }
            i++;
        }
    }

    /** A character reference in s[at, limit) (at is right after '&amp;'): its text, or null. */
    private static String decodeReference(String s, int at, int limit, int[] consumed) {
        String decoded = Decode.decodeReference(s, at, consumed);
        if (decoded == null || at + consumed[0] <= limit) return decoded;
        // the reference reaches past the text: read it from the text alone
        return Decode.decodeReference(s.substring(at, limit), 0, consumed);
    }

    private void appendEscaped(char c) {
        switch (c) {
            case '&': append("&amp;"); break;
            case '<': append("&lt;"); break;
            case '>': append("&gt;"); break;
            case '"': append("&quot;"); break;
            case '\u00A0': append("&nbsp;"); break;
            case '\0': append('\uFFFD'); break;
            default: append(c); break;
        }
    }

    // ----- tags and attributes -----

    private void openTag(String name, int key, HtmlNode node) {
        append('<');
        append(name);

        String src = source;
        Attrs.Scanner scanner = new Attrs.Scanner(node);

        boolean isLink = key == A;
        boolean isImage = key == IMG;
        boolean hasHref = false;

        // The names written, to write each one once: a browser keeps the first of the same name.
        int writtenCount = 0;

        String lazySource = isImage && policy.lazyImages ? lazySource(node) : null;

        while (scanner.next()) {
            int nameStart = scanner.nameStart;
            int nameEnd = nameStart + scanner.nameLength;
            int valueStart = scanner.valueStart;
            if (!isAttributeName(src, nameStart, nameEnd)) continue;
            int nameLength = nameEnd - nameStart;
            if (nameLength >= 2 && (src.charAt(nameStart) | 0x20) == 'o' && (src.charAt(nameStart + 1) | 0x20) == 'n') continue; // event handlers
            if (is(src, nameStart, nameEnd, "srcdoc")) continue;
            if (isLink && policy.linkRel != null && is(src, nameStart, nameEnd, "rel")) continue;

            boolean dataAttribute = nameLength > 5 && src.regionMatches(true, nameStart, "data-", 0, 5);
            if (!(dataAttribute && policy.dataAttributes) && !policy.attributes.contains(src, nameStart, nameEnd)) continue;

            if (seen(src, nameStart, nameEnd, writtenCount)) continue;

            String rawValue = valueStart >= 0 ? src.substring(valueStart, valueStart + scanner.valueLength) : "";
            String value;
            if (isImage && lazySource != null && is(src, nameStart, nameEnd, "src")) {
                value = checkUrl(lazySource, true);
                if (value == null) continue;
            } else if (is(src, nameStart, nameEnd, "style")) {
                value = valueStart < 0 ? null : sanitizeStyle(decode(rawValue));
                if (value == null || value.isEmpty()) continue;
            } else if (policy.urlAttributes.contains(src, nameStart, nameEnd)) {
                if (valueStart < 0) continue;
                value = is(src, nameStart, nameEnd, "srcset")
                    ? checkSrcset(decode(rawValue))
                    : checkUrl(decode(rawValue), isImage && is(src, nameStart, nameEnd, "src"));
                if (value == null) continue;
                if (isLink && is(src, nameStart, nameEnd, "href")) hasHref = true;
            } else {
                value = valueStart < 0 ? null : decode(rawValue);
            }

            if (writtenCount < written.length) written[writtenCount++] = len + 1;
            writeAttribute(src, nameStart, nameEnd, value);
        }

        if (lazySource != null && !seen("src", 0, 3, writtenCount)) {
            String lazy = checkUrl(lazySource, true);
            if (lazy != null) writeAttribute("src", 0, 3, lazy);
        }

        if (isLink && hasHref && policy.linkRel != null) writeAttribute("rel", 0, 3, policy.linkRel);

        append('>');
    }

    private static boolean is(String s, int from, int to, String name) {
        return to - from == name.length() && s.regionMatches(true, from, name, 0, name.length());
    }

    /**
     * Whether an attribute of this name is already written in this tag: {@link #written} holds where the name of
     * each one starts in the result (names are written in lower case).
     */
    private boolean seen(String s, int from, int to, int count) {
        int length = to - from;
        for (int k = 0; k < count; k++) {
            int p = written[k];
            if (p + length > len) continue;
            int m = 0;
            while (m < length && Character.toLowerCase(s.charAt(from + m)) == buf[p + m]) m++;
            if (m == length && (p + length == len || buf[p + length] == '=' || buf[p + length] == ' ')) return true;
        }
        return false;
    }

    private void writeAttribute(String s, int from, int to, String value) {
        append(' ');
        ensureCapacity(to - from);
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            buf[len++] = c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
        }

        if (value == null) return;

        append('=');
        append('"');
        ensureCapacity(value.length() + 8);
        int run = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '&' || c == '<' || c == '>' || c == '"' || c == '\u00A0' || c == '\0') {
                if (i > run) append(value, run, i);
                appendEscaped(c);
                run = i + 1;
            }
        }
        if (value.length() > run) append(value, run, value.length());
        append('"');
    }

    private static boolean isAttributeName(String s, int from, int to) {
        if (to <= from || !isAsciiLetter(s.charAt(from))) return false;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (!(isAsciiLetterOrDigit(c) || c == '-' || c == '_' || c == ':' || c == '.')) return false;
        }
        return true;
    }

    private static String decode(String raw) {
        return Decode.needsDecoding(raw) ? Decode.decode(raw, true) : raw;
    }

    private static final String[] LAZY_ATTRIBUTES = {"data-src", "data-original", "data-lazy-src", "data-lazy", "data-url", "data-hi-res-src"};
    private static final String[] PLACEHOLDERS = {"blank", "placeholder", "loading", "lazy", "spacer", "pixel"};

    /**
     * The address of a lazy image (data-src, data-original, ...) when its src is missing or a placeholder (a data:
     * URL, a "blank" or "loading" picture). Null when the image has its own.
     */
    private String lazySource(HtmlNode node) {
        String src = source;
        Attrs.Scanner scanner = new Attrs.Scanner(node);
        String own = null;
        String lazy = null;
        while (scanner.next()) {
            if (scanner.valueStart < 0 || scanner.valueLength == 0) continue;
            int nameStart = scanner.nameStart;
            int nameEnd = nameStart + scanner.nameLength;
            String value = src.substring(scanner.valueStart, scanner.valueStart + scanner.valueLength);
            if (is(src, nameStart, nameEnd, "src")) {
                if (own == null) own = decode(value);
            } else if (lazy == null) {
                for (String name : LAZY_ATTRIBUTES) {
                    if (is(src, nameStart, nameEnd, name)) {
                        String decoded = Chars.trimSpace(decode(value));
                        if (!decoded.isEmpty() && !startsWithIgnoreCase(decoded, "data:")) lazy = decoded;
                        break;
                    }
                }
            }
        }

        if (lazy == null) return null;
        String s = own == null ? "" : Chars.trimSpace(own);
        if (s.isEmpty()) return lazy;

        if (startsWithIgnoreCase(s, "data:")) return lazy;
        for (String p : PLACEHOLDERS) {
            if (containsIgnoreCase(s, p)) return lazy;
        }
        return null;
    }

    // ----- URLs -----

    private static final int RELATIVE = 0;
    private static final int PRESENT = 1;
    private static final int INVALID = 2;

    /**
     * The URL to write, or null to leave the attribute out: a URL with a scheme must have an allowed one; a relative
     * URL is kept, made absolute when the options ask for it and the page has an address.
     */
    private String checkUrl(String decoded, boolean imageSource) {
        // As a browser reads a URL: no leading and trailing C0 controls and spaces, no tabs and line breaks anywhere.
        int start = 0;
        int end = decoded.length();
        while (start < end && decoded.charAt(start) <= ' ') start++;
        while (end > start && decoded.charAt(end - 1) <= ' ') end--;
        String value;
        boolean breaks = false;
        for (int i = start; i < end; i++) {
            char c = decoded.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r') {
                breaks = true;
                break;
            }
        }
        if (breaks) {
            StringBuilder b = new StringBuilder(end - start);
            for (int i = start; i < end; i++) {
                char c = decoded.charAt(i);
                if (c != '\t' && c != '\n' && c != '\r') b.append(c);
            }
            value = b.toString();
        } else {
            value = start == 0 && end == decoded.length() ? decoded : decoded.substring(start, end);
        }

        if (value.isEmpty()) return value;

        int colon = schemeEnd(value);
        int kind = colon >= 0 ? PRESENT : colon == -2 ? INVALID : RELATIVE;
        switch (kind) {
            case INVALID:
                return null;
            case PRESENT:
                if (policy.schemes.contains(value, 0, colon)) return value;
                if (imageSource && policy.dataImages && colon == 4 && value.regionMatches(true, 0, "data", 0, 4) && isDataImage(value)) return value;
                return null;
            default:
                return policy.absoluteUrls ? absolute(value) : value;
        }
    }

    /**
     * A scheme is letters, digits, '+', '-' and '.' after a letter, up to a ':' that comes before any '/', '?' or '#'.
     * A ':' there after anything else makes the URL invalid here (left out), so no browser can read a scheme in it.
     * Returns the position of the ':' of the scheme, -1 for a relative URL, -2 for an invalid one.
     */
    private static int schemeEnd(String url) {
        boolean plain = isAsciiLetter(url.charAt(0));
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == ':') return plain && i > 0 ? i : -2;
            if (c == '/' || c == '?' || c == '#') return -1;
            if (!(isAsciiLetterOrDigit(c) || c == '+' || c == '-' || c == '.')) plain = false;
        }
        return -1;
    }

    private static final String[] DATA_IMAGE_TYPES = {
        "image/png", "image/gif", "image/jpeg", "image/jpg", "image/webp", "image/avif", "image/bmp", "image/x-icon",
        "image/vnd.microsoft.icon",
    };

    private static boolean isDataImage(String url) {
        for (String type : DATA_IMAGE_TYPES) {
            int after = 5 + type.length();
            if (url.length() > after && url.regionMatches(true, 5, type, 0, type.length())
                && (url.charAt(after) == ';' || url.charAt(after) == ',')) {
                return true;
            }
        }
        return false;
    }

    private String absolute(String relative) {
        Links.Url base = document.base;
        if (base == null) return relative;
        String absolute = null;
        // Most links of a page are plain paths ("/catalogue/page-2.html", "item.html?id=5"): resolved, they are the
        // address of the site or of the folder of the page followed by the link as it is (see Markdown.resolveUrl).
        // So are those with "../" before a plain path: the prefix of each count of them is made once per call.
        int up = 0;
        while (relative.startsWith("../", up * 3)) up++;
        String rest = up == 0 ? relative : relative.substring(up * 3);
        if (!rest.isEmpty() && (up == 0 || rest.charAt(0) != '/') && Markdown.isPlainPath(rest)) {
            String prefix;
            if (up == 0) {
                String[] prefixes = document.pagePrefixes();
                prefix = relative.charAt(0) == '/' ? prefixes[0] : prefixes[1];
            } else {
                prefix = upPrefix(up, base);
            }
            if (prefix != null) absolute = prefix + rest;
        }
        if (absolute == null) absolute = Links.resolveRelative(relative, base);
        // made from the page's own address, so its scheme is the page's: still checked, as every other one is
        int colon = absolute.isEmpty() ? -1 : schemeEnd(absolute);
        return colon >= 0 && policy.schemes.contains(absolute, 0, colon) ? absolute : relative;
    }

    private String[] upPrefixes;

    /** What a plain path after count "../" is put after; null when that does not hold. */
    private String upPrefix(int count, Links.Url base) {
        if (count > 8) return null;
        if (upPrefixes == null) upPrefixes = new String[9];
        String prefix = upPrefixes[count];
        if (prefix == null) {
            String link = "../".repeat(count) + "x";
            String resolved = Links.resolveRelative(link, base);
            prefix = resolved.endsWith("/x") ? resolved.substring(0, resolved.length() - 1) : "";
            upPrefixes[count] = prefix;
        }
        return prefix.isEmpty() ? null : prefix;
    }

    /** The candidates of a srcset with an allowed URL, joined with ", "; null when none is left. */
    private String checkSrcset(String s) {
        List<String> parts = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            while (i < n && (Chars.isUnicodeSpace(s.charAt(i)) || s.charAt(i) == ',')) i++;
            if (i >= n) break;

            int urlStart = i;
            while (i < n && !Chars.isUnicodeSpace(s.charAt(i))) i++;
            int urlEnd = i;
            String descriptor = "";
            if (s.charAt(urlEnd - 1) == ',') {
                while (urlEnd > urlStart && s.charAt(urlEnd - 1) == ',') urlEnd--;
            } else {
                int descriptorStart = i;
                while (i < n && s.charAt(i) != ',') i++;
                descriptor = Chars.trimSpace(s.substring(descriptorStart, i));
            }

            if (urlEnd == urlStart) continue;
            // a data: URL holds commas: its candidate cannot be split from the next one safely
            if (s.regionMatches(true, urlStart, "data:", 0, 5) && urlEnd - urlStart >= 5) {
                return parts.isEmpty() ? null : String.join(", ", parts);
            }

            String checked = checkUrl(s.substring(urlStart, urlEnd), false);
            if (checked != null && !checked.isEmpty()) parts.add(descriptor.isEmpty() ? checked : checked + " " + descriptor);
        }
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    // ----- CSS -----

    /**
     * The declarations of a style attribute with an allowed property and a plain value, as "name: value; ...". A
     * value is plain when it has no backslash (no CSS escapes), no comment, no '&lt;', no ';' in quotes, its quotes
     * are paired, and it calls no function that loads or runs something (url, image, expression, ...).
     */
    private String sanitizeStyle(String css) {
        if (css.isEmpty()) return null;

        StringBuilder result = null;
        int from = 0;
        while (from <= css.length()) {
            int semicolon = css.indexOf(';', from);
            if (semicolon < 0) semicolon = css.length();
            int colon = css.indexOf(':', from);
            if (colon >= 0 && colon < semicolon && colon > from) {
                String name = Chars.trimSpace(css.substring(from, colon));
                String value = Chars.trimSpace(css.substring(colon + 1, semicolon));
                if (!name.isEmpty() && !value.isEmpty() && isCssName(name) && policy.cssProperties.contains(name) && isPlainCssValue(value)) {
                    if (result == null) {
                        result = new StringBuilder();
                    } else {
                        result.append("; ");
                    }
                    result.append(Chars.lower(name)).append(": ").append(value);
                }
            }
            from = semicolon + 1;
        }
        return result == null ? null : result.toString();
    }

    private static boolean isCssName(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(isAsciiLetter(c) || c == '-')) return false;
        }
        return true;
    }

    private static final String[] FORBIDDEN_CSS = {
        "url", "image", "expression", "element(", "paint(", "binding", "behavior", "javascript", "vbscript", "src(",
    };

    private static boolean isPlainCssValue(String value) {
        int singles = 0;
        int doubles = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (isAsciiLetterOrDigit(c) || c == ' ' || c == '#' || c == '%' || c == '.' || c == ',' || c == '(' || c == ')'
                || c == '-' || c == '+' || c == '!' || c == '/' || c == '_') {
                continue;
            }
            if (c == '\'') {
                singles++;
                continue;
            }
            if (c == '"') {
                doubles++;
                continue;
            }
            if (c > 127 && Character.isLetter(c)) continue; // a font name in another script
            return false;
        }
        if ((singles & 1) != 0 || (doubles & 1) != 0) return false;
        if (value.contains("/*")) return false;

        for (String function : FORBIDDEN_CSS) {
            if (containsIgnoreCase(value, function)) return false;
        }
        return true;
    }

    // ----- chars -----

    private static boolean isAsciiLetter(char c) {
        return (c | 0x20) >= 'a' && (c | 0x20) <= 'z';
    }

    private static boolean isAsciiLetterOrDigit(char c) {
        return isAsciiLetter(c) || (c >= '0' && c <= '9');
    }

    private static boolean startsWithIgnoreCase(String s, String prefix) {
        return containsAt(s, 0, prefix);
    }

    /** Whether s contains sub, case ignored as .NET's OrdinalIgnoreCase does. */
    private static boolean containsIgnoreCase(String s, String sub) {
        for (int i = 0; i + sub.length() <= s.length(); i++) {
            if (containsAt(s, i, sub)) return true;
        }
        return false;
    }

    private static boolean containsAt(String s, int at, String sub) {
        if (at + sub.length() > s.length()) return false;
        for (int k = 0; k < sub.length(); k++) {
            if (FoldSet.fold(s.charAt(at + k)) != FoldSet.fold(sub.charAt(k))) return false;
        }
        return true;
    }

    // ----- the buffer -----

    private void ensureCapacity(int more) {
        if (len + more <= buf.length) return;
        buf = java.util.Arrays.copyOf(buf, Math.max(buf.length * 2, len + more));
    }

    private void append(char c) {
        if (len == buf.length) ensureCapacity(1);
        buf[len++] = c;
    }

    private void append(String s) {
        int n = s.length();
        ensureCapacity(n);
        s.getChars(0, n, buf, len);
        len += n;
    }

    private void append(String s, int from, int to) {
        ensureCapacity(to - from);
        s.getChars(from, to, buf, len);
        len += to - from;
    }

    /** Writes raw markup the caller made (for the article extractor's wrapper). */
    void appendRaw(String markup) {
        append(markup);
    }
}
