package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the main content of a page by the method of Mozilla's Readability (the reader view of Firefox), on the tag
 * list as the parser recorded it: nothing is removed or moved, what Readability removes is marked. A port of
 * z3l.FastHtmlParser's ArticleExtractor (ArticleExtractor.cs and ArticleExtractor.Metadata.cs).
 *
 * <ol>
 * <li>Scripts, styles, forms controls, menus, hidden elements and, by their class and id, the parts that are unlikely
 * to be content (sidebars, comments, footers, ads) are marked as left out.</li>
 * <li>The text of every element is counted once, in one pass: its length, commas and the text of its links.</li>
 * <li>Each paragraph (p, pre, td, a div with no blocks in it, the loose text of a div) of 25 chars and more gives
 * points to its parent, half of them to the grandparent and less to the next three ancestors; an ancestor starts with
 * points for its tag and its class and id. The points of an element are lowered by the share of link text.</li>
 * <li>The element with most points, moved up the tree where its ancestors are as good, is the article, together with
 * those of its siblings that are good enough.</li>
 * <li>In the article, the parts that look like lists of links, forms, share buttons or ads are left out, and the rest
 * is written by the sanitizer with the attributes of content only.</li>
 * <li>When the article has less than 500 chars of text, it is looked for again with fewer rules, and the longest one
 * is taken.</li>
 * </ol>
 */
final class ArticleExtractor {
    private static final int FLAG_STRIP_UNLIKELYS = 1;
    private static final int FLAG_WEIGHT_CLASSES = 2;
    private static final int FLAG_CLEAN_CONDITIONALLY = 4;
    private static final int CHAR_THRESHOLD = 500;
    private static final int TOP_CANDIDATES = 5;

    // A byline, a title heading, an ad label are short: an element with more markup than this is none of them, and its
    // text is not read (on deeply nested markup reading it for every element would take quadratic time).
    private static final int SHORT_ELEMENT_CHARS = 4096;

    private static final int HTML = Tag.HTML.ordinal();
    private static final int HEAD = Tag.HEAD.ordinal();
    private static final int BODY = Tag.BODY.ordinal();
    private static final int TITLE = Tag.TITLE.ordinal();
    private static final int META = Tag.META.ordinal();
    private static final int DIV = Tag.DIV.ordinal();
    private static final int P = Tag.P.ordinal();
    private static final int PRE = Tag.PRE.ordinal();
    private static final int CODE = Tag.CODE.ordinal();
    private static final int ARTICLE = Tag.ARTICLE.ordinal();
    private static final int SECTION = Tag.SECTION.ordinal();
    private static final int BR = Tag.BR.ordinal();
    private static final int LI = Tag.LI.ordinal();
    private static final int UL = Tag.UL.ordinal();
    private static final int OL = Tag.OL.ordinal();
    private static final int A = Tag.A.ordinal();
    private static final int IMG = Tag.IMG.ordinal();
    private static final int TABLE = Tag.TABLE.ordinal();
    private static final int TR = Tag.TR.ordinal();
    private static final int TD = Tag.TD.ordinal();
    private static final int TH = Tag.TH.ordinal();
    private static final int THEAD = Tag.THEAD.ordinal();
    private static final int TFOOT = Tag.TFOOT.ordinal();
    private static final int COLGROUP = Tag.COLGROUP.ordinal();
    private static final int COL = Tag.COL.ordinal();
    private static final int CAPTION = Tag.CAPTION.ordinal();
    private static final int FIGURE = Tag.FIGURE.ordinal();
    private static final int H1 = Tag.H1.ordinal();
    private static final int H2 = Tag.H2.ordinal();
    private static final int H3 = Tag.H3.ordinal();
    private static final int H4 = Tag.H4.ordinal();
    private static final int H5 = Tag.H5.ordinal();
    private static final int H6 = Tag.H6.ordinal();
    private static final int INPUT = Tag.INPUT.ordinal();
    private static final int SELECT = Tag.SELECT.ordinal();
    private static final int TEXTAREA = Tag.TEXTAREA.ordinal();
    private static final int BUTTON = Tag.BUTTON.ordinal();
    private static final int IFRAME = Tag.IFRAME.ordinal();
    private static final int OBJECT = Tag.OBJECT.ordinal();
    private static final int EMBED = Tag.EMBED.ordinal();
    private static final int SCRIPT = Tag.SCRIPT.ordinal();
    private static final int STYLE = Tag.STYLE.ordinal();
    private static final int NOSCRIPT = Tag.NOSCRIPT.ordinal();
    private static final int TEMPLATE = Tag.TEMPLATE.ordinal();
    private static final int ASIDE = Tag.ASIDE.ordinal();
    private static final int FOOTER = Tag.FOOTER.ordinal();
    private static final int FORM = Tag.FORM.ordinal();
    private static final int FIELDSET = Tag.FIELDSET.ordinal();
    private static final int BLOCKQUOTE = Tag.BLOCKQUOTE.ordinal();
    private static final int ADDRESS = Tag.ADDRESS.ordinal();
    private static final int DL = Tag.DL.ordinal();
    private static final int DD = Tag.DD.ordinal();
    private static final int DT = Tag.DT.ordinal();
    private static final int MAIN = Tag.MAIN.ordinal();
    private static final int COMMENT = Tag.COMMENT.ordinal();
    private static final int DOCTYPE = Tag.DOCTYPE.ordinal();
    private static final int XML_DECLARATION = Tag.XML_DECLARATION.ordinal();

    private final HtmlDocument document;
    private final HtmlNode[] data;
    private final String source;
    private final int count;

    // read once from the attributes
    private final String[] classes;
    private final String[] ids;
    private final byte[] attributes;
    private static final int HIDDEN = 1;
    private static final int UNLIKELY_ROLE = 2;
    private static final int AUTHOR_MARK = 4;
    private static final int HASH_LINK = 8;
    private static final int PRESENTATION = 16;
    private static final int ITEMPROP_NAME = 32;
    private static final int MODAL_DIALOG = 64;
    private static final int NOT_DATA_TABLE = 1;
    private static final int HAS_SUMMARY = 2;
    private final byte[] tableHints;

    // the tag of an element is in a <table> or in <code> / <pre>
    private final byte[] ancestors;
    private static final int IN_TABLE = 1;
    private static final int IN_CODE = 2;
    private static final int IN_FIGURE = 4;

    // the patterns matched on the class and id of each element, worked out once: 2 bits per pattern (known, matched)
    private final int[] matched;
    private static final int M_UNLIKELY = 0;
    private static final int M_MAYBE_CANDIDATE = 1;
    private static final int M_BYLINE = 2;
    private static final int M_SHARE = 3;
    private static final int M_NEGATIVE_CLASS = 4;
    private static final int M_POSITIVE_CLASS = 5;
    private static final int M_NEGATIVE_ID = 6;
    private static final int M_POSITIVE_ID = 7;

    private Metadata metadata;
    private boolean[] dataTables; // of the current attempt
    private String pageByline; // the byline found in the page by the first attempt that found one

    /** What the page says about its article: JSON-LD first, then the meta tags. */
    private static final class Metadata {
        String title;
        String byline;
        String excerpt;
        String siteName;
        String publishedTime;
        String image;
    }

    private ArticleExtractor(HtmlDocument document) {
        this.document = document;
        this.data = document.nodes;
        this.source = document.source();
        this.count = data.length;
        this.classes = new String[count];
        this.ids = new String[count];
        this.attributes = new byte[count];
        this.ancestors = new byte[count];
        this.tableHints = new byte[count];
        this.matched = new int[count];
        readAttributes();
    }

    static ReadableArticle extract(HtmlDocument document) {
        if (document.nodes.length == 0) return null;
        return new ArticleExtractor(document).run();
    }

    private static boolean isElement(HtmlNode node) {
        int key = node.key;
        if (key >= 0) return key != COMMENT && key != DOCTYPE && key != XML_DECLARATION;
        String name = node.custom;
        return name != null && !name.isEmpty() && name.charAt(0) != '!' && name.charAt(0) != '?';
    }

    private static boolean isContainer(HtmlNode node) {
        return node.innerStart > 0 && node.innerEnd > 0;
    }

    /** Readability's isProbablyReaderable: enough shown paragraphs of text outside the parts that look like sidebars. */
    static boolean isProbablyReadable(HtmlDocument document, int minContentLength, double minScore) {
        HtmlNode[] data = document.nodes;
        int count = data.length;
        boolean[] withBr = new boolean[count];
        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            if (node.key == BR && node.parentIndex >= 0 && data[node.parentIndex].key == DIV) withBr[node.parentIndex] = true;
        }

        double score = 0;
        // The text of each candidate is read from its own markup: paragraphs nested in each other would read the
        // same text again and again. Past this many chars read the page counts as not readable.
        long budget = 4L * document.source().length() + 65536;
        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            int key = node.key;
            if (!(key == P || key == PRE || key == ARTICLE || withBr[i])) continue;

            if (hasAttribute(node, "hidden")) continue;
            if (equalsOrdinalIgnoreCase(Chars.trimSpace(node.attr("aria-hidden")), "true")
                && !node.attr("class").contains("fallback-image")) continue;
            if (isHiddenStyle(node.attr("style"))) continue;

            String match = node.attr("class") + " " + node.attr("id");
            if (containsAny(match, UNLIKELY_WORDS) && !containsAny(match, MAYBE_CANDIDATE_WORDS)) continue;

            if (key == P) {
                boolean inItem = false;
                for (int a = node.parentIndex; a >= 0 && !inItem; a = data[a].parentIndex) inItem = data[a].key == LI;
                if (inItem) continue;
            }

            // textContent.trim(): the whitespace inside counts
            budget -= node.end - node.start;
            if (budget < 0) return false;
            int length = rawTextLength(document, i);
            if (length < minContentLength) continue;

            score += Math.sqrt(length - minContentLength);
            if (score > minScore) return true;
        }
        return false;
    }

    private static boolean hasAttribute(HtmlNode node, String name) {
        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (regionEqualsOrdinalIgnoreCase(scanner.src, scanner.nameStart, scanner.nameLength, name)) return true;
        }
        return false;
    }

    // ----- one attempt -----

    /** The counts of one element (C#'s Stats struct, as arrays: one entry per tag). */
    private static final class Stats {
        final int[] own;
        final int[] text;
        final int[] commas;
        final int[] link;          // the text of links, a "#" link counted at 0.3
        final int[] inlineText;    // the text that no block inside the element holds
        final int[] inlineCommas;
        final int[] inlineLink;
        final int[] p;
        final int[] img;
        final int[] li;
        final int[] input;
        final int[] embed;
        final int[] tr;
        final int[] td;
        final int[] th;
        final int[] tables;
        final int[] headingText;
        final int[] listText;
        final int[] textishText;
        final int[] words;         // non-whitespace chars of the element's own text
        final int[] allWords;      // the same of all its text
        final int[] elements;      // child elements that are not left out
        final int[] maxCells;      // the most cells of a row in it
        final boolean[] blockInside;
        final boolean[] anyBlock;
        final boolean[] dataHints;
        final boolean[] video;
        final boolean[] dataTableInside;
        final boolean[] reached;   // an element the pass went through (not inside a left-out one)

        Stats(int n) {
            own = new int[n];
            text = new int[n];
            commas = new int[n];
            link = new int[n];
            inlineText = new int[n];
            inlineCommas = new int[n];
            inlineLink = new int[n];
            p = new int[n];
            img = new int[n];
            li = new int[n];
            input = new int[n];
            embed = new int[n];
            tr = new int[n];
            td = new int[n];
            th = new int[n];
            tables = new int[n];
            headingText = new int[n];
            listText = new int[n];
            textishText = new int[n];
            words = new int[n];
            allWords = new int[n];
            elements = new int[n];
            maxCells = new int[n];
            blockInside = new boolean[n];
            anyBlock = new boolean[n];
            dataHints = new boolean[n];
            video = new boolean[n];
            dataTableInside = new boolean[n];
            reached = new boolean[n];
        }

        double linkDensity(int i) {
            return text[i] == 0 ? 0 : (double) link[i] / text[i];
        }
    }

    private static final class Attempt {
        String content = "";
        int textLength;
    }

    private ReadableArticle run() {
        metadata = readMetadata();
        String title = metadata.title != null ? metadata.title : articleTitle();

        Attempt best = null;
        int flags = FLAG_STRIP_UNLIKELYS | FLAG_WEIGHT_CLASSES | FLAG_CLEAN_CONDITIONALLY;
        while (true) {
            Attempt attempt = grab(flags, title);
            if (best == null || attempt.textLength > best.textLength) best = attempt;
            if (attempt.textLength >= CHAR_THRESHOLD) break;

            if ((flags & FLAG_STRIP_UNLIKELYS) != 0) flags &= ~FLAG_STRIP_UNLIKELYS;
            else if ((flags & FLAG_WEIGHT_CLASSES) != 0) flags &= ~FLAG_WEIGHT_CLASSES;
            else if ((flags & FLAG_CLEAN_CONDITIONALLY) != 0) flags &= ~FLAG_CLEAN_CONDITIONALLY;
            else break;
        }

        if (best.textLength == 0) return null;

        String excerpt = metadata.excerpt;
        if (isNullOrWhiteSpace(excerpt)) {
            HtmlNode p = HtmlDocument.parse(best.content).findByName(Tag.P);
            excerpt = p == null ? null : p.text();
        }

        String url = document.url();
        return new ReadableArticle(best.content, url.isEmpty() ? null : url,
            nullIfEmpty(title),
            nullIfEmpty(metadata.byline != null ? metadata.byline : pageByline),
            nullIfEmpty(excerpt),
            nullIfEmpty(metadata.siteName),
            nullIfEmpty(metadata.publishedTime),
            nullIfEmpty(metadata.image),
            nullIfEmpty(language()));
    }

    private Attempt grab(int flags, String title) {
        Attempt attempt = new Attempt();
        boolean[] excluded = exclude(flags, title);
        Stats stats = count(excluded);

        double[] score = new double[count];
        boolean[] initialized = new boolean[count];
        int top = topCandidate(flags, stats, score, initialized);
        List<Integer> siblings = top >= 0 ? siblings(top, stats, score, initialized) : fallback(stats);

        boolean[] clean = clean(flags, excluded, stats);

        int capacity = 0;
        for (int s : siblings) capacity += data[s].end - data[s].start + 1;

        // Readability's renames: a div with no blocks in it is a paragraph, an h1 in the article an h2, and a part of the
        // article that is not a common block (a td, a form, a span) a div.
        String[] renames = new String[count];
        for (int i = 0; i < count; i++) {
            if (!stats.reached[i]) continue;
            int key = data[i].key;
            if (key == DIV && !stats.anyBlock[i]) renames[i] = "p";
            else if (key == H1) renames[i] = "h2";
        }
        for (int s : siblings) {
            int key = data[s].key;
            boolean common = key == DIV || key == ARTICLE || key == SECTION || key == P || key == OL || key == UL
                || key == PRE || key == BLOCKQUOTE || key == TABLE || key == FIGURE || key == MAIN || key == H1 || key == H2
                || key == H3 || key == H4 || key == H5 || key == H6 || key == BODY || key == HTML;
            if (!common) renames[s] = "div";
        }

        Sanitizer writer = new Sanitizer(document, contentPolicy(), capacity / 2);
        for (int s : siblings) {
            if (clean[s]) continue;
            HtmlNode node = data[s];
            writer.write(s, node.start, node.end, clean, renames);
        }
        attempt.content = writer.result();

        String text = Html.toText(attempt.content);
        attempt.textLength = text == null ? 0 : text.length();
        return attempt;
    }

    // ----- the attributes -----

    private void readAttributes() {
        String source = this.source;
        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            int parent = node.parentIndex;
            int inherited = parent >= 0 ? ancestors[parent] : 0;
            int pk = parent >= 0 ? data[parent].key : -1;
            if (pk == TABLE) inherited |= IN_TABLE;
            if (pk == CODE || pk == PRE) inherited |= IN_CODE;
            if (pk == FIGURE) inherited |= IN_FIGURE;
            ancestors[i] = (byte) inherited;

            if (!isElement(node)) continue;

            Attrs.Scanner scanner = new Attrs.Scanner(node);
            int flags = 0;
            boolean modal = false;
            boolean dialog = false;
            while (scanner.next()) {
                int ns = scanner.nameStart;
                int nl = scanner.nameLength;
                String value = scanner.valueStart >= 0 ? source.substring(scanner.valueStart, scanner.valueStart + scanner.valueLength) : "";
                if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "class")) {
                    if (classes[i] == null) classes[i] = decode(value);
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "id")) {
                    if (ids[i] == null) ids[i] = decode(value);
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "hidden")) {
                    flags |= HIDDEN;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "aria-hidden")) {
                    if (equalsOrdinalIgnoreCase(Chars.trimSpace(value), "true")) flags |= HIDDEN;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "style")) {
                    if (isHiddenStyle(decode(value))) flags |= HIDDEN;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "role")) {
                    String role = Chars.trimSpace(value);
                    for (String unlikely : UNLIKELY_ROLES) {
                        if (equalsOrdinalIgnoreCase(role, unlikely)) flags |= UNLIKELY_ROLE;
                    }
                    if (equalsOrdinalIgnoreCase(role, "presentation")) flags |= PRESENTATION;
                    if (equalsOrdinalIgnoreCase(role, "dialog")) dialog = true;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "aria-modal")) {
                    modal = equalsOrdinalIgnoreCase(Chars.trimSpace(value), "true");
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "summary")) {
                    if (!Chars.trimSpace(value).isEmpty()) tableHints[i] |= HAS_SUMMARY;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "datatable")) {
                    if (Chars.trimSpace(value).equals("0")) tableHints[i] |= NOT_DATA_TABLE;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "rel")) {
                    if (equalsOrdinalIgnoreCase(Chars.trimSpace(value), "author")) flags |= AUTHOR_MARK;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "itemprop")) {
                    if (Chars.indexFold(value, "author", 0) >= 0) flags |= AUTHOR_MARK;
                    if (Chars.indexFold(value, "name", 0) >= 0) flags |= ITEMPROP_NAME;
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "href")) {
                    String trimmed = trimStart(value);
                    if (!trimmed.isEmpty() && trimmed.charAt(0) == '#') flags |= HASH_LINK;
                }
            }
            if (modal && dialog) flags |= MODAL_DIALOG;
            attributes[i] = (byte) flags;
        }
    }

    private static String decode(String raw) {
        return Decode.needsDecoding(raw) ? Decode.decode(raw, true) : raw;
    }

    private static final String[] UNLIKELY_ROLES = {"menu", "menubar", "complementary", "navigation", "alert", "alertdialog", "dialog"};

    private String matchString(int i) {
        String c = classes[i];
        String id = ids[i];
        return c == null ? (id == null ? "" : id) : id == null ? c : c + " " + id;
    }

    private int classWeight(int i, int flags) {
        if ((flags & FLAG_WEIGHT_CLASSES) == 0) return 0;

        int weight = 0;
        String c = classes[i];
        if (c != null && !c.isEmpty()) {
            if (matches(i, M_NEGATIVE_CLASS)) weight -= 25;
            if (matches(i, M_POSITIVE_CLASS)) weight += 25;
        }
        String id = ids[i];
        if (id != null && !id.isEmpty()) {
            if (matches(i, M_NEGATIVE_ID)) weight -= 25;
            if (matches(i, M_POSITIVE_ID)) weight += 25;
        }
        return weight;
    }

    /** Whether the pattern matches the class and id of element i (or its class, or its id), worked out once. */
    private boolean matches(int i, int pattern) {
        int bits = matched[i] >>> (2 * pattern);
        if ((bits & 1) != 0) return (bits & 2) != 0;
        boolean result;
        switch (pattern) {
            case M_UNLIKELY:
                result = containsAny(matchString(i), UNLIKELY_WORDS);
                break;
            case M_MAYBE_CANDIDATE:
                result = containsAny(matchString(i), MAYBE_CANDIDATE_WORDS);
                break;
            case M_BYLINE:
                result = containsAny(matchString(i), BYLINE_WORDS);
                break;
            case M_SHARE:
                result = lowerAscii(matchString(i)).contains("share") && SHARE.matcher(matchString(i)).find();
                break;
            case M_NEGATIVE_CLASS:
                result = isNegative(classes[i]);
                break;
            case M_POSITIVE_CLASS:
                result = containsAny(classes[i], POSITIVE_WORDS);
                break;
            case M_NEGATIVE_ID:
                result = isNegative(ids[i]);
                break;
            default:
                result = containsAny(ids[i], POSITIVE_WORDS);
                break;
        }
        matched[i] |= (result ? 3 : 1) << (2 * pattern);
        return result;
    }

    // ----- what is left out -----

    private static final boolean[] REMOVED_TAGS = flags(
        Tag.SCRIPT, Tag.STYLE, Tag.NOSCRIPT, Tag.TEMPLATE, Tag.TITLE, Tag.META, Tag.LINK,
        Tag.BASE, Tag.SVG, Tag.IFRAME, Tag.OBJECT, Tag.EMBED, Tag.APPLET,
        Tag.CANVAS, Tag.AUDIO, Tag.VIDEO, Tag.BUTTON, Tag.SELECT, Tag.TEXTAREA, Tag.INPUT,
        Tag.OPTION, Tag.OPTGROUP, Tag.DATALIST, Tag.DIALOG,
        Tag.FRAMESET, Tag.FRAME, Tag.NOEMBED, Tag.NOFRAMES, Tag.PARAM, Tag.SOURCE,
        Tag.TRACK, Tag.MAP, Tag.AREA);

    /** The tags left out of this attempt, with what is inside them; the byline found in the page is kept in pageByline. */
    private boolean[] exclude(int flags, String title) {
        boolean[] excluded = new boolean[count];
        boolean strip = (flags & FLAG_STRIP_UNLIKELYS) != 0;
        boolean lookForByline = metadata.byline == null && pageByline == null;
        boolean lookForTitle = title != null && !title.isEmpty();

        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            int parent = node.parentIndex;
            if (parent >= 0 && excluded[parent] || !isElement(node)) {
                excluded[i] = true;
                continue;
            }

            int key = node.key;
            if (key >= 0 && REMOVED_TAGS[key] || (attributes[i] & HIDDEN) != 0) {
                excluded[i] = true;
                continue;
            }
            if ((attributes[i] & MODAL_DIALOG) != 0) {
                excluded[i] = true;
                continue;
            }
            if (key == HTML || key == HEAD) continue;

            if (lookForByline && node.end - node.start <= SHORT_ELEMENT_CHARS
                && ((attributes[i] & AUTHOR_MARK) != 0 || (classes[i] != null || ids[i] != null) && matches(i, M_BYLINE))) {
                // Readability measures textContent with its whitespace, only trimmed: a block laid out over
                // many indented lines is no byline
                int rawLength = rawTextLength(document, i);
                String text = rawLength > 0 && rawLength < 100 ? node.text() : null;
                if (text != null && !text.isEmpty()) {
                    // a part of it marked as the name is the more exact byline
                    int end = node.end;
                    for (int k = i + 1; k < count && data[k].start <= end; k++) {
                        if ((attributes[k] & ITEMPROP_NAME) != 0) {
                            String itemName = data[k].text();
                            if (!itemName.isEmpty()) {
                                text = itemName;
                                break;
                            }
                        }
                    }
                    pageByline = text; // found once: Readability keeps it for the next attempts
                    lookForByline = false;
                    excluded[i] = true;
                    continue;
                }
            }

            if (lookForTitle && (key == H1 || key == H2) && node.end - node.start <= SHORT_ELEMENT_CHARS) {
                String heading = node.text();
                if (!heading.isEmpty() && textSimilarity(title, heading) > 0.75) {
                    lookForTitle = false;
                    excluded[i] = true;
                    continue;
                }
            }

            if (strip && key != BODY) {
                if ((attributes[i] & UNLIKELY_ROLE) != 0) {
                    excluded[i] = true;
                    continue;
                }

                if (key != A && (ancestors[i] & (IN_TABLE | IN_CODE)) == 0 && (classes[i] != null || ids[i] != null)) {
                    if (matches(i, M_UNLIKELY) && !matches(i, M_MAYBE_CANDIDATE)) {
                        excluded[i] = true;
                        continue;
                    }
                }
            }
        }
        return excluded;
    }

    // ----- the text -----

    /**
     * The char of the character reference at s[i] ('&amp;'), and the index of its last char in at[0]; '&amp;' when
     * there is none.
     */
    private static char decodeAt(String s, int i, int limit, int[] at) {
        String decoded = Decode.decodeReference(s, i + 1, at);
        if (decoded == null || i + 1 + at[0] > limit) {
            at[0] = i;
            return '&';
        }
        at[0] += i;
        return decoded.charAt(0);
    }

    /** Whether s[i] ('&lt;') starts markup: a letter, '/', '!' or '?' follows it (before limit). */
    private static boolean isMarkupStart(String s, int i, int limit) {
        if (i + 1 >= limit) return false;
        char next = s.charAt(i + 1);
        return (next >= 'a' && next <= 'z') || (next >= 'A' && next <= 'Z') || next == '/' || next == '!' || next == '?';
    }

    /** The state of rawTextLength while it counts: chars, the first and the last non-whitespace one. */
    private static final class RawCount {
        int n;
        int first = -1;
        int last;
        boolean stop;

        void count(String s, int from, int to) {
            int[] at = new int[1];
            for (int i = from; i < to; i++) {
                char c = s.charAt(i);
                if (c == '<' && isMarkupStart(s, i, to)) {
                    int close = s.indexOf('>', i + 1);
                    if (close < 0 || close >= to) return;
                    i = close;
                    continue;
                }
                if (c == '&') {
                    c = decodeAt(s, i, to, at);
                    i = at[0];
                }
                if (!Chars.isUnicodeSpace(c)) {
                    if (first < 0) first = n;
                    last = n + 1;
                }
                n++;
            }
        }
    }

    /**
     * The length of the text of an element as the DOM's textContent.trim() gives it: every char counts, whitespace
     * too, a character reference as one; scripts, styles and comments give nothing.
     */
    private static int rawTextLength(HtmlDocument document, int index) {
        HtmlNode[] data = document.nodes;
        int count = data.length;
        HtmlNode node = data[index];
        if (node.innerStart <= 0 || node.innerEnd <= 0) return 0;

        String source = document.source();
        int end = Math.min(node.innerEnd + 1, source.length());
        RawCount rc = new RawCount();
        int pos = node.innerStart;

        for (int k = index + 1; k < count; k++) {
            HtmlNode child = data[k];
            if (child.start >= end) break;
            if (child.start > pos) rc.count(source, pos, child.start);

            int ck = child.key;
            boolean hidden = !isElement(child) || ck == SCRIPT || ck == STYLE || ck == NOSCRIPT || ck == TEMPLATE;
            if (hidden) {
                pos = Math.max(pos, child.end + 1);
                int childEnd = child.end;
                while (k + 1 < count && data[k + 1].start <= childEnd) k++;
            } else {
                pos = Math.max(pos, isContainer(child) ? child.innerStart : child.end + 1);
            }
        }
        if (end > pos) rc.count(source, pos, end);
        return rc.first < 0 ? 0 : rc.last - rc.first;
    }

    /**
     * The text of every element that is not left out, counted in one pass: each piece of text between two tags
     * belongs to the innermost element open there, and then to all its ancestors.
     */
    private Stats count(boolean[] excluded) {
        Stats stats = new Stats(count);
        int[] stack = new int[64];
        int top = 0;
        int pos = 0;
        String source = this.source;
        int[] at = new int[1];

        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            int tagStart = node.start;

            while (top > 0 && data[stack[top - 1]].end < tagStart) {
                int open = stack[--top];
                HtmlNode openNode = data[open];
                gap(source, pos, openNode.innerEnd + 1, stats, open, at);
                pos = Math.max(pos, openNode.end + 1);
            }
            if (top > 0) gap(source, pos, tagStart, stats, stack[top - 1], at);

            boolean container = isContainer(node);
            pos = container ? node.innerStart : node.end + 1;

            if (excluded[i]) {
                int key = node.key;
                if (top > 0 && isElement(node) && key >= 0) {
                    int owner = stack[top - 1];
                    if (key == INPUT || key == SELECT || key == TEXTAREA || key == BUTTON) {
                        stats.input[owner]++;
                    } else if (key == IFRAME || key == OBJECT || key == EMBED) {
                        if (isVideo(source, node)) stats.video[owner] = true;
                        else stats.embed[owner]++;
                    }
                }

                int nodeEnd = node.end;
                pos = Math.max(pos, nodeEnd + 1);
                while (i + 1 < count && data[i + 1].start <= nodeEnd) i++;
                continue;
            }

            stats.reached[i] = true;
            if (container && !(node.key >= 0 && Parser.VOID_TAGS[node.key])) {
                if (top == stack.length) stack = Arrays.copyOf(stack, top * 2);
                stack[top++] = i;
            }
        }

        while (top > 0) {
            int open = stack[--top];
            HtmlNode openNode = data[open];
            gap(source, pos, openNode.innerEnd + 1, stats, open, at);
            pos = Math.max(pos, openNode.end + 1);
        }

        // From the last tag to the first: every element is done before its parent.
        for (int i = count - 1; i >= 0; i--) {
            if (!stats.reached[i]) continue;

            HtmlNode node = data[i];
            int key = node.key;
            stats.text[i] += stats.own[i];
            stats.inlineText[i] += stats.own[i];
            stats.allWords[i] += stats.words[i];
            if (key == A) stats.link[i] = (attributes[i] & HASH_LINK) != 0 ? (int) (stats.text[i] * 0.3) : stats.text[i];

            int parent = node.parentIndex;
            if (parent < 0 || !stats.reached[parent]) continue;

            int p = parent;
            stats.text[p] += stats.text[i];
            stats.allWords[p] += stats.allWords[i];
            stats.commas[p] += stats.commas[i];
            stats.link[p] += stats.link[i];
            stats.p[p] += stats.p[i] + (key == P ? 1 : 0);
            stats.img[p] += stats.img[i] + (key == IMG ? 1 : 0);
            stats.li[p] += stats.li[i] + (key == LI ? 1 : 0);
            stats.input[p] += stats.input[i];
            stats.embed[p] += stats.embed[i];
            stats.tr[p] += stats.tr[i] + (key == TR ? 1 : 0);
            stats.td[p] += stats.td[i] + (key == TD ? 1 : 0);
            stats.th[p] += stats.th[i] + (key == TH ? 1 : 0);
            stats.tables[p] += stats.tables[i] + (key == TABLE ? 1 : 0);
            stats.dataHints[p] |= stats.dataHints[i] || key == THEAD || key == TFOOT || key == COLGROUP || key == COL || key == TH
                || key == CAPTION && stats.text[i] > 0;
            stats.headingText[p] += stats.headingText[i] + (key >= H1 && key <= H6 ? stats.text[i] : 0);
            stats.listText[p] += key == UL || key == OL ? stats.text[i] : stats.listText[i];
            stats.textishText[p] += stats.textishText[i] + (key >= 0 && TEXTISH_TAGS[key] ? stats.text[i] : 0);
            stats.video[p] |= stats.video[i];
            stats.elements[p]++;
            stats.maxCells[p] = Math.max(stats.maxCells[p], key == TR ? stats.td[i] + stats.th[i] : stats.maxCells[i]);
            stats.dataTableInside[p] |= stats.dataTableInside[i] || key == TABLE && isDataTable(i, stats);

            boolean block = key >= 0 && BLOCK_TAGS[key];
            stats.blockInside[p] |= stats.blockInside[i] || key >= 0 && DIV_TO_P_TAGS[key];
            stats.anyBlock[p] |= stats.anyBlock[i] || key >= 0 && (BLOCK_TAGS[key] || DIV_TO_P_TAGS[key]);
            if (!block) {
                stats.inlineText[p] += stats.inlineText[i];
                stats.inlineCommas[p] += stats.inlineCommas[i];
                stats.inlineLink[p] += key == A ? stats.link[i] : stats.inlineLink[i];
            }
        }
        return stats;
    }

    /** Counts the text of source[from..to): whitespace runs as one char, a character reference as one. */
    private static void gap(String source, int from, int to, Stats stats, int owner, int[] at) {
        if (to > source.length()) to = source.length();
        if (to <= from) return;

        int length = 0;
        int commas = 0;
        int words = 0;
        boolean space = false;
        for (int i = from; i < to; i++) {
            char c = source.charAt(i);
            if (c == '<' && isMarkupStart(source, i, to)) {
                int close = source.indexOf('>', i + 1);
                if (close < 0 || close >= to) break;
                i = close;
                continue;
            }
            if (c == '&') {
                c = decodeAt(source, i, to, at);
                i = at[0];
            }
            if (Chars.isUnicodeSpace(c)) {
                if (!space) length++;
                space = true;
                continue;
            }
            space = false;
            length++;
            words++;
            if (c == ',' || c == '،' || c == '﹐' || c == '︐' || c == '︑' || c == '⹁'
                || c == '⸴' || c == '⸲' || c == '，') {
                commas++;
            }
        }
        stats.own[owner] += length;
        stats.words[owner] += words;
        stats.commas[owner] += commas;
        stats.inlineCommas[owner] += commas;
    }

    // The tags whose presence makes a div a container rather than a paragraph (Readability's DIV_TO_P_ELEMS).
    private static final boolean[] DIV_TO_P_TAGS = flags(
        Tag.BLOCKQUOTE, Tag.DL, Tag.DIV, Tag.IMG, Tag.OL, Tag.P, Tag.PRE, Tag.TABLE, Tag.UL);

    // The tags that end a run of loose text in a div.
    private static final boolean[] BLOCK_TAGS = flags(
        Tag.ADDRESS, Tag.ARTICLE, Tag.ASIDE, Tag.BLOCKQUOTE, Tag.DETAILS, Tag.DIALOG, Tag.DD,
        Tag.DIV, Tag.DL, Tag.DT, Tag.FIELDSET, Tag.FIGCAPTION, Tag.FIGURE, Tag.FOOTER,
        Tag.FORM, Tag.H1, Tag.H2, Tag.H3, Tag.H4, Tag.H5, Tag.H6, Tag.HEADER,
        Tag.HGROUP, Tag.HR, Tag.LI, Tag.MAIN, Tag.NAV, Tag.OL, Tag.P, Tag.PRE,
        Tag.SECTION, Tag.TABLE, Tag.UL, Tag.TR, Tag.TD, Tag.TH, Tag.TBODY, Tag.THEAD,
        Tag.TFOOT, Tag.CAPTION, Tag.IMG, Tag.BODY, Tag.HTML);

    // Readability's "textish" tags of _getTextDensity: span, li, td and DIV_TO_P_ELEMS.
    private static final boolean[] TEXTISH_TAGS = flags(
        Tag.SPAN, Tag.LI, Tag.TD, Tag.BLOCKQUOTE, Tag.DL, Tag.DIV, Tag.IMG, Tag.OL, Tag.P,
        Tag.PRE, Tag.TABLE, Tag.UL);

    private static boolean isVideo(String source, HtmlNode node) {
        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.valueStart >= 0
                && VIDEOS.matcher(source).region(scanner.valueStart, scanner.valueStart + scanner.valueLength).find()) return true;
        }
        if (node.key == OBJECT && node.innerStart > 0 && node.innerEnd >= node.innerStart) {
            return VIDEOS.matcher(source).region(node.innerStart, node.innerEnd + 1).find();
        }
        return false;
    }

    private static boolean[] flags(Tag... tags) {
        boolean[] flags = new boolean[Tag.VALUES.length];
        for (Tag tag : tags) flags[tag.ordinal()] = true;
        return flags;
    }

    // ----- the candidates -----

    private int topCandidate(int flags, Stats stats, double[] score, boolean[] initialized) {
        boolean[] merged = new boolean[count];

        for (int i = 0; i < count; i++) {
            if (!stats.reached[i]) continue;

            HtmlNode node = data[i];
            int key = node.key;
            if (merged[i]) continue;
            boolean paragraph = key == P || key == PRE || key == TD || key == SECTION
                || key == H2 || key == H3 || key == H4 || key == H5 || key == H6
                || key == DIV && !stats.blockInside[i];

            // A div with only a <p> in it and no text of its own is that paragraph (Readability puts the p in its place).
            if (key == DIV && stats.elements[i] == 1 && stats.words[i] == 0 && stats.linkDensity(i) < 0.25) {
                int only = onlyChild(i, stats);
                if (only >= 0 && data[only].key == P) {
                    merged[only] = true;
                    paragraph = true;
                }
            }

            if (paragraph) {
                if (stats.text[i] >= 25 && node.parentIndex >= 0) {
                    score(node.parentIndex, 1 + stats.commas[i] + 1 + Math.min(stats.text[i] / 100, 3), flags, score, initialized);
                }
            } else if (key == DIV && stats.inlineText[i] >= 25) {
                // the loose text of a div with blocks in it: Readability puts it in a <p> of its own
                score(i, 1 + stats.inlineCommas[i] + 1 + Math.min(stats.inlineText[i] / 100, 3), flags, score, initialized);
            }
        }

        // the points of an element are lowered by the share of the text of its links
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (!initialized[i]) continue;
            score[i] *= 1 - stats.linkDensity(i);
            candidates.add(i);
        }
        if (candidates.isEmpty()) return -1;

        // as .NET's double.CompareTo: 0.0 and -0.0 are equal
        candidates.sort((a, b) -> {
            double x = score[b];
            double y = score[a];
            int c = x < y ? -1 : x > y ? 1 : 0;
            return c != 0 ? c : Integer.compare(a, b);
        });
        int top = candidates.get(0);
        int topKey = data[top].key;
        if (topKey == BODY || topKey == HTML) return -1;

        // When three of the other good candidates are inside one ancestor of the best one, that ancestor is the article.
        List<Integer> alternatives = new ArrayList<>();
        for (int k = 1; k < Math.min(TOP_CANDIDATES, candidates.size()); k++) {
            if (score[candidates.get(k)] / score[top] >= 0.75) alternatives.add(candidates.get(k));
        }
        if (alternatives.size() >= 3) {
            for (int ancestor = parent(top); ancestor >= 0 && !isBody(ancestor); ancestor = parent(ancestor)) {
                int inside = 0;
                for (int a : alternatives) {
                    if (isAncestor(ancestor, a)) inside++;
                }
                if (inside >= 3) {
                    top = ancestor;
                    break;
                }
            }
        }
        if (!initialized[top]) initialize(top, flags, score, initialized);

        // Up the tree while the parent has more points; an ancestor with much less ends the search.
        int parentOfTop = parent(top);
        double lastScore = score[top];
        double threshold = lastScore / 3;
        while (parentOfTop >= 0 && !isBody(parentOfTop)) {
            if (!initialized[parentOfTop]) {
                parentOfTop = parent(parentOfTop);
                continue;
            }
            double parentScore = score[parentOfTop];
            if (parentScore < threshold) break;
            if (parentScore > lastScore) {
                top = parentOfTop;
                break;
            }
            lastScore = parentScore;
            parentOfTop = parent(parentOfTop);
        }

        // An only child is its parent's content.
        for (int parent = parent(top); parent >= 0 && !isBody(parent) && stats.elements[parent] == 1; parent = parent(top)) {
            top = parent;
        }
        if (!initialized[top]) initialize(top, flags, score, initialized);
        return top;
    }

    private void score(int start, int points, int flags, double[] score, boolean[] initialized) {
        int ancestor = start;
        for (int level = 0; level < 5 && ancestor >= 0; level++, ancestor = parent(ancestor)) {
            // Readability skips the root element: its parent is the document
            if (data[ancestor].key == HTML) continue;

            if (!initialized[ancestor]) initialize(ancestor, flags, score, initialized);
            double divider = level == 0 ? 1 : level == 1 ? 2 : level * 3;
            score[ancestor] += points / divider;
        }
    }

    private void initialize(int i, int flags, double[] score, boolean[] initialized) {
        initialized[i] = true;
        int key = data[i].key;
        double initial;
        if (key == DIV) initial = 5;
        else if (key == PRE || key == TD || key == BLOCKQUOTE) initial = 3;
        else if (key == ADDRESS || key == OL || key == UL || key == DL || key == DD || key == DT || key == LI || key == FORM) initial = -3;
        else if (key == H1 || key == H2 || key == H3 || key == H4 || key == H5 || key == H6 || key == TH) initial = -5;
        else initial = 0;
        score[i] = initial;
        score[i] += classWeight(i, flags);
    }

    private int parent(int i) {
        return data[i].parentIndex;
    }

    private boolean isBody(int i) {
        int key = data[i].key;
        return key == BODY || key == HTML;
    }

    private boolean isAncestor(int ancestor, int i) {
        for (int p = parent(i); p >= 0; p = parent(p)) {
            if (p == ancestor) return true;
        }
        return false;
    }

    private int onlyChild(int parent, Stats stats) {
        int end = data[parent].end;
        for (int i = parent + 1; i < count && data[i].start <= end; i++) {
            if (data[i].parentIndex == parent && stats.reached[i]) return i;
        }
        return -1;
    }

    /** The elements of an element, in order, that are not left out. */
    private List<Integer> children(int parent, Stats stats) {
        List<Integer> children = new ArrayList<>();
        int end = parent >= 0 ? data[parent].end : Integer.MAX_VALUE;
        for (int i = parent + 1; i < count; i++) {
            HtmlNode node = data[i];
            if (node.start > end) break;
            if (node.parentIndex == parent && stats.reached[i]) children.add(i);
        }
        return children;
    }

    /** The best one and those of its siblings that are good enough. */
    private List<Integer> siblings(int top, Stats stats, double[] score, boolean[] initialized) {
        int parent = parent(top);
        if (parent < 0) {
            List<Integer> one = new ArrayList<>();
            one.add(top);
            return one;
        }

        List<Integer> result = new ArrayList<>();
        double threshold = Math.max(10, score[top] * 0.2);
        String topClass = classes[top];

        for (int sibling : children(parent, stats)) {
            if (sibling == top) {
                result.add(sibling);
                continue;
            }

            double bonus = 0;
            if (topClass != null && !topClass.isEmpty() && topClass.equals(classes[sibling])) bonus += score[top] * 0.2;

            if (initialized[sibling] && score[sibling] + bonus >= threshold) {
                result.add(sibling);
            } else if (data[sibling].key == P) {
                double density = stats.linkDensity(sibling);
                int text = stats.text[sibling];
                if (text > 80 && density < 0.25) {
                    result.add(sibling);
                } else if (text < 80 && text > 0 && density == 0) {
                    String t = data[sibling].text();
                    if (t.contains(". ") || t.endsWith(".")) result.add(sibling);
                }
            }
        }
        return result;
    }

    /** No candidate: the body is the article (or the whole page, when it has no body). */
    private List<Integer> fallback(Stats stats) {
        for (int i = 0; i < count; i++) {
            if (data[i].key == BODY && stats.reached[i]) {
                List<Integer> one = new ArrayList<>();
                one.add(i);
                return one;
            }
        }
        return children(-1, stats);
    }

    // ----- cleaning the article -----

    /** The parts of the article that are left out of it: lists of links, forms, share buttons and the like. */
    private boolean[] clean(int flags, boolean[] excluded, Stats stats) {
        boolean[] clean = excluded.clone();
        boolean conditionally = (flags & FLAG_CLEAN_CONDITIONALLY) != 0;

        dataTables = new boolean[count];
        for (int i = 0; i < count; i++) {
            if (stats.reached[i] && data[i].key == TABLE) dataTables[i] = isDataTable(i, stats);
        }

        for (int i = 0; i < count; i++) {
            if (!stats.reached[i] || clean[i]) continue;

            int parent = parent(i);
            if (parent >= 0 && clean[parent]) {
                clean[i] = true;
                continue;
            }

            int key = data[i].key;

            // headings that look like the parts of a page around the article
            if ((key == H1 || key == H2) && classWeight(i, flags) < 0) {
                clean[i] = true;
                continue;
            }

            if ((classes[i] != null || ids[i] != null) && stats.text[i] < 500 && matches(i, M_SHARE)) {
                clean[i] = true;
                continue;
            }

            // what Readability's _clean removes from the article
            if (key == ASIDE || key == FOOTER) {
                clean[i] = true;
                continue;
            }

            // an empty paragraph
            if ((key == P || key == DIV && !stats.anyBlock[i]) && stats.allWords[i] == 0 && stats.img[i] == 0
                && stats.embed[i] == 0 && !stats.video[i]) {
                clean[i] = true;
                continue;
            }

            if (conditionally && (key == FORM || key == FIELDSET || key == TABLE || key == UL || key == DIV)) {
                clean[i] = shouldClean(i, key, flags, stats);
            }
        }
        return clean;
    }

    /** Readability's _cleanConditionally: whether an element of the article is more likely not a part of it. */
    private boolean shouldClean(int i, int key, int flags, Stats s) {
        int text = s.text[i];
        boolean isList = key == UL || key == OL || text > 0 && (double) s.listText[i] / text > 0.9;

        if (key == TABLE && dataTables[i]) return false;
        if ((ancestors[i] & IN_TABLE) != 0 && inDataTable(i)) return false;
        if ((ancestors[i] & IN_CODE) != 0) return false;
        if (s.dataTableInside[i]) return false;

        int weight = classWeight(i, flags);
        if (weight < 0) return true;
        if (s.commas[i] >= 10) return false;
        if (s.video[i]) return false;

        if (text < 40 && data[i].end - data[i].start <= SHORT_ELEMENT_CHARS) {
            String t = data[i].text();
            if (AD_WORDS.matcher(t).find() || LOADING_WORDS.matcher(t).find()) return true;
        }

        int p = s.p[i];
        int img = s.img[i];
        int li = s.li[i] - 100;
        int input = s.input[i];
        int embed = s.embed[i];
        double linkDensity = s.linkDensity(i);
        double headingDensity = text == 0 ? 0 : (double) s.headingText[i] / text;
        double textDensity = text == 0 ? 0 : (double) s.textishText[i] / text;
        boolean inFigure = (ancestors[i] & IN_FIGURE) != 0;

        boolean remove = (!inFigure && img > 1 && (double) p / img < 0.5)
            || (!isList && li > p)
            || (input > p / 3)
            || (!isList && !inFigure && headingDensity < 0.9 && text < 25 && (img == 0 || img > 2) && linkDensity > 0)
            || (!isList && weight < 25 && linkDensity > 0.2)
            || (weight >= 25 && linkDensity > 0.5)
            || (embed == 1 && text < 75 || embed > 1)
            || (img == 0 && textDensity == 0);

        // a list of images stays: every item holds one image
        if (remove && isList && s.li[i] == img && img > 0) return false;
        return remove;
    }

    /** Readability's _markDataTables: a table of data, not of the layout of the page. */
    private boolean isDataTable(int i, Stats s) {
        if ((attributes[i] & PRESENTATION) != 0 || (tableHints[i] & NOT_DATA_TABLE) != 0) return false;
        if ((tableHints[i] & HAS_SUMMARY) != 0 || s.dataHints[i]) return true;
        if (s.tables[i] > 0) return false; // a table with tables in it is the layout of a page

        int rows = s.tr[i];
        int columns = s.maxCells[i];
        if (rows == 1 || columns == 1) return false;
        if (rows >= 10 || columns > 4) return true;
        return rows * columns > 10;
    }

    private boolean inDataTable(int i) {
        for (int p = parent(i); p >= 0; p = parent(p)) {
            if (dataTables[p]) return true;
        }
        return false;
    }

    // What the article keeps: the tags and attributes of content, no classes, ids or styles.
    private static volatile Sanitizer.Policy contentPolicy;

    private static Sanitizer.Policy contentPolicy() {
        Sanitizer.Policy policy = contentPolicy;
        if (policy == null) {
            SanitizeOptions options = new SanitizeOptions();
            // the text of a formula stays, as text
            options.removedWithContent().remove("math");
            options.allowedTags().clear();
            options.allowedTags().addAll(Arrays.asList(
                "a", "abbr", "address", "article", "b", "bdi", "bdo", "big", "blockquote", "br", "caption", "center", "cite",
                "code", "col", "colgroup", "data", "dd", "del", "details", "dfn", "div", "dl", "dt", "em", "figcaption",
                "figure", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "i", "img", "ins", "kbd", "li", "main", "mark",
                "ol", "p", "picture", "pre", "q", "rp", "rt", "ruby", "s", "samp", "section", "small", "source", "span",
                "strike", "strong", "sub", "summary", "sup", "table", "tbody", "td", "tfoot", "th", "thead", "time", "tr",
                "tt", "u", "ul", "var", "wbr"));
            options.allowedAttributes().clear();
            options.allowedAttributes().addAll(Arrays.asList(
                "abbr", "alt", "cite", "colspan", "datetime", "dir", "headers", "height", "href", "lang", "open", "reversed",
                "rowspan", "scope", "sizes", "span", "src", "srcset", "start", "title", "type", "value", "width"));
            policy = new Sanitizer.Policy(options);
            policy.lazyImages = true;
            contentPolicy = policy;
        }
        return policy;
    }

    private String language() {
        for (int i = 0; i < count; i++) {
            if (data[i].key == HTML) return Chars.trimSpace(data[i].attr("lang"));
        }
        return null;
    }

    private static String nullIfEmpty(String value) {
        if (value == null) return null;
        value = Chars.trimSpace(value);
        return value.isEmpty() ? null : value;
    }

    /** How much of b is in a, by words: 1 when every word of b is in a. */
    private static double textSimilarity(String a, String b) {
        Set<String> tokensA = new HashSet<>(words(Attrs.lowerName(a)));
        List<String> tokensB = words(Attrs.lowerName(b));
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0;

        List<String> unique = new ArrayList<>();
        for (String t : tokensB) if (!tokensA.contains(t)) unique.add(t);
        double distance = (double) String.join(" ", unique).length() / String.join(" ", tokensB).length();
        return 1 - distance;
    }

    /** .NET's \w: a letter, a non-spacing mark, a decimal digit or a connector, char by char (a surrogate is none). */
    private static boolean isWordChar(char c) {
        switch (Character.getType(c)) {
            case Character.UPPERCASE_LETTER:
            case Character.LOWERCASE_LETTER:
            case Character.TITLECASE_LETTER:
            case Character.MODIFIER_LETTER:
            case Character.OTHER_LETTER:
            case Character.NON_SPACING_MARK:
            case Character.DECIMAL_DIGIT_NUMBER:
            case Character.CONNECTOR_PUNCTUATION:
                return true;
            default:
                return false;
        }
    }

    /** The runs of word chars: Regex.Split(text, @"\W+") without the empty parts. */
    private static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean word = i < text.length() && isWordChar(text.charAt(i));
            if (word && start < 0) start = i;
            else if (!word && start >= 0) {
                words.add(text.substring(start, i));
                start = -1;
            }
        }
        return words;
    }

    // ----- string helpers as .NET has them -----

    static boolean isNullOrWhiteSpace(String s) {
        if (s == null) return true;
        for (int i = 0; i < s.length(); i++) if (!Chars.isUnicodeSpace(s.charAt(i))) return false;
        return true;
    }

    private static String trimStart(String s) {
        int i = 0;
        while (i < s.length() && Chars.isUnicodeSpace(s.charAt(i))) i++;
        return s.substring(i);
    }

    /** OrdinalIgnoreCase: char by char, by the simple upper case. */
    private static boolean equalsOrdinalIgnoreCase(String a, String b) {
        return a.length() == b.length() && regionEqualsOrdinalIgnoreCase(a, 0, a.length(), b);
    }

    private static boolean regionEqualsOrdinalIgnoreCase(String s, int from, int length, String b) {
        if (length != b.length()) return false;
        for (int k = 0; k < length; k++) {
            char x = s.charAt(from + k);
            char y = b.charAt(k);
            if (x != y && Character.toUpperCase(x) != Character.toUpperCase(y)) return false;
        }
        return true;
    }

    /** Runs of whitespace (.NET's \s, char.IsWhiteSpace) replaced by the replacement. */
    static String replaceSpaces(String s, String replacement) {
        StringBuilder b = null;
        int i = 0;
        int n = s.length();
        int copied = 0;
        while (i < n) {
            if (!Chars.isUnicodeSpace(s.charAt(i))) {
                i++;
                continue;
            }
            int j = i;
            while (j < n && Chars.isUnicodeSpace(s.charAt(j))) j++;
            if (b == null) b = new StringBuilder(n);
            b.append(s, copied, i).append(replacement);
            copied = j;
            i = j;
        }
        if (b == null) return s;
        return b.append(s, copied, n).toString();
    }

    /** The words of a text: Regex.Split(text.Trim(), @"\s+") without the empty parts. */
    private static int wordCount(String text) {
        int words = 0;
        boolean in = false;
        for (int i = 0; i < text.length(); i++) {
            boolean space = Chars.isUnicodeSpace(text.charAt(i));
            if (!space && !in) words++;
            in = !space;
        }
        return words;
    }

    // ----- the metadata -----

    private Metadata readMetadata() {
        Metadata jsonLd = readJsonLd();
        Map<String, String> values = new HashMap<>();

        for (int i = 0; i < count; i++) {
            HtmlNode node = data[i];
            if (node.key != META) continue;

            String name = null;
            String property = null;
            String content = null;
            Attrs.Scanner scanner = new Attrs.Scanner(node);
            while (scanner.next()) {
                if (scanner.valueStart < 0) continue;
                int ns = scanner.nameStart;
                int nl = scanner.nameLength;
                String value = source.substring(scanner.valueStart, scanner.valueStart + scanner.valueLength);
                if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "name")) {
                    if (name == null) name = decode(value);
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "property")) {
                    if (property == null) property = decode(value);
                } else if (regionEqualsOrdinalIgnoreCase(source, ns, nl, "content")) {
                    if (content == null) content = decode(value);
                }
            }
            if (isNullOrWhiteSpace(content)) continue;
            content = Chars.trimSpace(content);

            boolean matched = false;
            if (property != null) {
                Matcher m = META_PROPERTY.matcher(property);
                while (m.find()) {
                    String key = Attrs.lowerName(replaceSpaces(m.group(), ""));
                    values.put(key, content); // the last one counts, as in Readability
                    matched = true;
                }
            }
            if (!matched && name != null && META_NAME.matcher(name).find()) {
                String key = Attrs.lowerName(replaceSpaces(name, "")).replace('.', ':');
                values.put(key, content);
            }
        }

        Metadata metadata = new Metadata();
        metadata.title = jsonLd.title != null ? jsonLd.title : get(values, "dc:title", "dcterm:title", "og:title",
            "weibo:article:title", "weibo:webpage:title", "title", "twitter:title", "parsely-title");
        metadata.byline = jsonLd.byline != null ? jsonLd.byline : get(values, "dc:creator", "dcterm:creator", "author", "parsely-author");
        metadata.excerpt = jsonLd.excerpt != null ? jsonLd.excerpt : get(values, "dc:description", "dcterm:description",
            "og:description", "weibo:article:description", "weibo:webpage:description", "description", "twitter:description");
        metadata.siteName = jsonLd.siteName != null ? jsonLd.siteName : get(values, "og:site_name");
        metadata.publishedTime = jsonLd.publishedTime != null ? jsonLd.publishedTime
            : get(values, "article:published_time", "parsely-pub-date", "dc:date", "dcterm:date");
        metadata.image = jsonLd.image != null ? jsonLd.image : get(values, "og:image", "twitter:image", "twitter:image:src",
            "og:image:url", "og:image:secure_url");

        // article:author is often the address of the author's page, which is no name
        if (metadata.byline == null) {
            String author = get(values, "article:author");
            if (author != null && !author.contains("://")) metadata.byline = author;
        }

        metadata.title = tidy(metadata.title);
        metadata.byline = tidy(metadata.byline);
        metadata.excerpt = tidy(metadata.excerpt);
        metadata.siteName = tidy(metadata.siteName);
        metadata.publishedTime = tidy(metadata.publishedTime);
        metadata.image = metadata.image == null ? null : webAddress(resolve(Chars.trimSpace(metadata.image)));
        return metadata;
    }

    private static String get(Map<String, String> values, String... keys) {
        for (String key : keys) {
            String value = values.get(key);
            if (value != null && !isNullOrWhiteSpace(value)) return value;
        }
        return null;
    }

    private static String tidy(String value) {
        if (value == null) return null;
        // the values may hold entities written twice ("&amp;amp;") and line breaks
        value = Chars.trimSpace(replaceSpaces(Decode.decode(value, false), " "));
        return value.isEmpty() ? null : value;
    }

    /** The address when it is an http or https one (made absolute, or relative on a page without an address); null otherwise. */
    private static String webAddress(String url) {
        if (url.isEmpty()) return null;
        if (!Links.isAbsoluteLink(url)) {
            // relative: it has no scheme of its own, unless a ':' comes before any '/', '?' or '#'
            int colon = url.indexOf(':');
            int stop = -1;
            for (int i = 0; i < url.length(); i++) {
                char c = url.charAt(i);
                if (c == '/' || c == '?' || c == '#') {
                    stop = i;
                    break;
                }
            }
            return colon >= 0 && (stop < 0 || colon < stop) ? null : url;
        }
        int colon = url.indexOf(':');
        String scheme = colon < 0 ? "" : Chars.trimSpace(url.substring(0, colon));
        return Chars.equalFold(scheme, "http") || Chars.equalFold(scheme, "https") ? url : null;
    }

    /** A URL from the metadata made absolute against the page, when the page has an address. */
    private String resolve(String url) {
        Links.Url base = document.base;
        if (base == null) return url;
        if (Links.isAbsoluteLink(url) && !Chars.startsWithFold(Chars.trimSpace(url), 0, "file:")) return url;
        return Links.resolveRelative(url, base);
    }

    // ----- JSON-LD -----

    /**
     * The metadata of the first item of an article type in the JSON-LD of the page. The blocks are read by
     * {@link JsonLdReader} (arrays and "@graph" opened, broken blocks put right where it can be done); the fields are
     * taken as Readability takes them. {"@id"} references are not followed on purpose: on real pages the publisher
     * they lead to is the company rather than the site, and the "primaryimage" may be any picture of the text, while
     * og:site_name and og:image, which come next, are what the site meant.
     */
    private Metadata readJsonLd() {
        for (StructuredItem item : JsonLdReader.read(document).items()) {
            for (String type : item.types()) {
                if (isArticleType(type)) return readArticle(item.value());
            }
        }
        return new Metadata();
    }

    private static boolean isArticleType(String type) {
        if (type == null || type.isEmpty()) return false;
        int slash = type.lastIndexOf('/');
        if (slash >= 0) type = type.substring(slash + 1); // "http://example.org/vocab/NewsArticle"
        return ARTICLE_TYPES.contains(type);
    }

    private static final Set<String> ARTICLE_TYPES = new HashSet<>(Arrays.asList(
        "Article", "AdvertiserContentArticle", "NewsArticle", "AnalysisNewsArticle", "AskPublicNewsArticle",
        "BackgroundNewsArticle", "OpinionNewsArticle", "ReportageNewsArticle", "ReviewNewsArticle", "Report",
        "SatiricalArticle", "ScholarlyArticle", "MedicalScholarlyArticle", "SocialMediaPosting", "BlogPosting",
        "LiveBlogPosting", "DiscussionForumPosting", "TechArticle", "APIReference", "Recipe", "HowTo"));

    private Metadata readArticle(JsonValue article) {
        Metadata metadata = new Metadata();

        // strings as written: entities are decoded once, by tidy, as for the meta tags
        String name = string(article, "name");
        String headline = string(article, "headline");
        if (name != null && headline != null && !name.equals(headline)) {
            // both: the name, unless only the headline is like the title of the page
            String pageTitle = articleTitle();
            metadata.title = pageTitle != null && textSimilarity(headline, pageTitle) > 0.75 && textSimilarity(name, pageTitle) <= 0.75
                ? headline
                : name;
        } else {
            metadata.title = headline != null ? headline : name;
        }

        JsonValue author = article.get("author");
        if (author != null) metadata.byline = names(author);

        metadata.excerpt = string(article, "description");
        JsonValue publisher = article.get("publisher");
        if (publisher != null && publisher.isObject()) metadata.siteName = string(publisher, "name");
        metadata.publishedTime = string(article, "datePublished");
        JsonValue image = article.get("image");
        if (image != null) metadata.image = imageUrl(image);
        return metadata;
    }

    private static String string(JsonValue element, String property) {
        JsonValue value = element.get(property);
        if (value == null || !value.isString()) return null;
        String text = value.asString();
        return text != null && !isNullOrWhiteSpace(text) ? Chars.trimSpace(text) : null;
    }

    /** "name" of an object, the names of an array of them joined with ", ", or a plain string. */
    private static String names(JsonValue author) {
        if (author.isString()) return author.asString();
        if (author.isObject()) return string(author, "name");
        if (author.isArray()) {
            List<String> names = new ArrayList<>();
            for (JsonValue item : author.items()) {
                String one = names(item);
                if (one != null && !one.isEmpty()) names.add(Chars.trimSpace(one));
            }
            return names.isEmpty() ? null : String.join(", ", names);
        }
        return null;
    }

    private static String imageUrl(JsonValue image) {
        if (image.isString()) return image.asString();
        if (image.isObject()) {
            String url = string(image, "url");
            return url != null ? url : string(image, "contentUrl");
        }
        if (image.isArray()) {
            for (JsonValue item : image.items()) {
                String url = imageUrl(item);
                if (url != null && !url.isEmpty()) return url;
            }
        }
        return null;
    }

    // ----- the title -----

    private String pageTitle() {
        for (int i = 0; i < count; i++) {
            if (data[i].key == TITLE) {
                String text = data[i].text();
                return isNullOrWhiteSpace(text) ? null : Chars.trimSpace(text);
            }
        }
        return null;
    }

    /**
     * Readability's _getArticleTitle: the &lt;title&gt; without the name of the site ("Title | Site", "Site: Title"),
     * or the only &lt;h1&gt; when the title is too short or too long.
     */
    private String articleTitle() {
        String original = pageTitle();
        if (original == null) return heading();

        String title = original;
        boolean hierarchical = false;

        if (SEPARATOR.matcher(title).find()) {
            hierarchical = HIERARCHICAL.matcher(title).find();
            // before the last separator; if that is too short, after the first one
            title = BEFORE_LAST_SEPARATOR.matcher(original).replaceAll("$1");
            if (wordCount(title) < 3) title = AFTER_FIRST_SEPARATOR.matcher(original).replaceAll("$1");
        } else if (title.contains(": ")) {
            boolean heading = false;
            String trimmed = Chars.trimSpace(title);
            for (int i = 0; i < count && !heading; i++) {
                int key = data[i].key;
                if ((key == H1 || key == H2) && Chars.trimSpace(data[i].text()).equals(trimmed)) heading = true;
            }
            if (!heading) {
                title = original.substring(original.lastIndexOf(':') + 1);
                if (wordCount(title) < 3) {
                    title = original.substring(original.indexOf(':') + 1);
                } else if (wordCount(original.substring(0, original.indexOf(':'))) > 5) {
                    title = original;
                }
            }
        } else if (title.length() > 150 || title.length() < 15) {
            String h1 = heading();
            if (h1 != null) title = h1;
        }

        title = replaceSpaces(Chars.trimSpace(title), " ");
        int words = wordCount(title);
        if (words <= 4 && (!hierarchical || words != wordCount(SEPARATOR_CHARS.matcher(original).replaceAll("")) - 1)) {
            title = original;
        }
        return title;
    }

    /** The text of the only &lt;h1&gt; of the page; null when it has none or more than one. */
    private String heading() {
        String found = null;
        for (int i = 0; i < count; i++) {
            if (data[i].key != H1) continue;
            if (found != null) return null;
            found = data[i].text();
        }
        return isNullOrWhiteSpace(found) ? null : Chars.trimSpace(found);
    }

    // ----- Readability's patterns -----
    // .NET's IgnoreCase | CultureInvariant: ASCII letters by their case, the Kelvin sign as a 'k', the other letters
    // as written (their cases spelled out where a pattern has them); '.' and '$' as .NET reads them (UNIX_LINES);
    // \s is char.IsWhiteSpace and \w a letter, a non-spacing mark, a digit or a connector.

    private static final int IGNORE_CASE = Pattern.CASE_INSENSITIVE | Pattern.UNIX_LINES;
    private static final String S = "[\\t\\n\\u000B\\f\\r \\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]";
    private static final String W = "\\p{L}\\p{Mn}\\p{Nd}\\p{Pc}";
    private static final String K = "[k\\u212A]";






    // Readability's patterns that are words to look for, case ignored (searched by containsAny)
    private static final String[] UNLIKELY_WORDS = {
        "-ad-", "ai2html", "banner", "breadcrumbs", "combx", "comment", "community", "cover-wrap", "disqus", "extra",
        "footer", "gdpr", "header", "legends", "menu", "related", "remark", "replies", "rss", "shoutbox", "sidebar",
        "skyscraper", "social", "sponsor", "supplemental", "ad-break", "agegate", "pagination", "pager", "popup", "yom-remote"};
    private static final String[] MAYBE_CANDIDATE_WORDS = {"and", "article", "body", "column", "content", "main", "mathjax", "shadow"};
    private static final String[] POSITIVE_WORDS = {
        "article", "body", "content", "entry", "hentry", "h-entry", "main", "page", "pagination", "post", "text", "blog", "story"};
    // and "^hid$| hid$| hid |^hid ", see isNegative
    private static final String[] NEGATIVE_WORDS = {
        "-ad-", "hidden", "banner", "combx", "comment", "com-", "contact", "footer", "gdpr", "masthead", "media", "meta",
        "outbrain", "promo", "related", "scroll", "share", "shoutbox", "sidebar", "skyscraper", "sponsor", "shopping", "tags", "widget"};
    private static final String[] BYLINE_WORDS = {"byline", "author", "dateline", "writtenby", "p-author"};

    /**
     * Whether s holds one of the words (lower-case ASCII): the regular expression "word1|word2|..." with .NET's
     * IgnoreCase | CultureInvariant, which takes ASCII letters in either case and the Kelvin sign as a 'k'.
     */
    private static boolean containsAny(String s, String[] words) {
        String lowered = lowerAscii(s);
        for (String word : words) {
            if (lowered.contains(word)) return true;
        }
        return false;
    }

    /** Readability's negative pattern on a class or an id. */
    private static boolean isNegative(String s) {
        if (containsAny(s, NEGATIVE_WORDS)) return true;
        String l = lowerAscii(s);
        if (!l.contains("hid")) return false;
        // ^hid$| hid$| hid |^hid ($: the end, or before a final "\n")
        String e = l.endsWith("\n") ? l.substring(0, l.length() - 1) : l;
        return l.equals("hid") || e.equals("hid") || l.endsWith(" hid") || e.endsWith(" hid") || l.contains(" hid ") || l.startsWith("hid ");
    }

    /** display: none or visibility: hidden (the words looked for first: most styles have neither). */
    private static boolean isHiddenStyle(String style) {
        if (style.isEmpty()) return false;
        String l = lowerAscii(style);
        return (l.contains("display") || l.contains("visibility")) && HIDDEN_STYLE.matcher(style).find();
    }

    private static String lowerAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || c == '\u212A') {
                char[] chars = s.toCharArray();
                for (int k = i; k < chars.length; k++) {
                    char x = chars[k];
                    if (x >= 'A' && x <= 'Z') chars[k] = (char) (x + 32);
                    else if (x == '\u212A') chars[k] = 'k';
                }
                return new String(chars);
            }
        }
        return s;
    }

    // (\b|_)(share|sharedaddy)(\b|_): .NET's \b also takes U+200C and U+200D as word chars
    private static final Pattern SHARE = Pattern.compile(
        "(?:(?<![" + W + "\\u200C\\u200D])|_)(?:share|sharedaddy)(?:(?![" + W + "\\u200C\\u200D])|_)", IGNORE_CASE);

    private static final Pattern HIDDEN_STYLE = Pattern.compile(
        "display" + S + "*:" + S + "*none|visibility" + S + "*:" + S + "*hidden", IGNORE_CASE);

    private static final Pattern VIDEOS = Pattern.compile(
        "\\/\\/(www\\.)?((dailymotion|youtube|youtube-nocoo" + K + "ie|player\\.vimeo|v\\.qq|bilibili|live.bilibili)\\.com|"
            + "(archive|upload\\.wi" + K + "imedia)\\.org|player\\.twitch\\.tv)", IGNORE_CASE);

    private static final Pattern AD_WORDS = Pattern.compile(
        "^(ad(vertising|vertisement)?|pub(licit[éÉ])?|werb(ung)?|广告|"
            + "[Рр][Ее][Кк][Лл][Аа][Мм][Аа]|Anuncio)$", IGNORE_CASE);

    private static final Pattern LOADING_WORDS = Pattern.compile(
        "^((loading|正在加载|[Зз][Аа][Гг][Рр][Уу][Зз]"
            + "[Кк][Аа]|chargement|cargando)(…|\\.\\.\\.)?)$", IGNORE_CASE);

    // A name that ends there: "og:image" is not the start of "og:image:type" (whose "image/jpeg" took the place of
    // the image's address). The start is free, as in Readability: "og:article:author" gives "article:author".
    private static final Pattern META_PROPERTY = Pattern.compile(
        S + "*(article|dc|dcterm|og|twitter)" + S + "*:" + S + "*(author|creator|description|published_time|title|site_name|"
            + "image|image:src|image:url|image:secure_url)(?![" + W + ":.-])" + S + "*", IGNORE_CASE);

    private static final Pattern META_NAME = Pattern.compile(
        "^" + S + "*(?:(dc|dcterm|og|twitter|parsely|weibo:(article|webpage))" + S + "*[-\\.:]" + S + "*)?"
            + "(author|creator|pub-date|description|title|site_name|date|image|image:src)" + S + "*$", IGNORE_CASE);

    private static final Pattern SEPARATOR = Pattern.compile(" [\\|\\-–—\\\\\\/>»] ", Pattern.UNIX_LINES);
    private static final Pattern HIERARCHICAL = Pattern.compile(" [\\\\\\/>»] ", Pattern.UNIX_LINES);
    private static final Pattern BEFORE_LAST_SEPARATOR = Pattern.compile("(.*)[\\|\\-–—\\\\\\/>»] .*", Pattern.UNIX_LINES);
    private static final Pattern AFTER_FIRST_SEPARATOR = Pattern.compile("[^\\|\\-–—\\\\\\/>»]*[\\|\\-–—\\\\\\/>»](.*)", Pattern.UNIX_LINES);
    private static final Pattern SEPARATOR_CHARS = Pattern.compile("[\\|\\-–—\\\\\\/>»]+", Pattern.UNIX_LINES);
}
