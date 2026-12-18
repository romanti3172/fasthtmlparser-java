package io.github.romanti3172.fasthtmlparser;

import java.util.Arrays;

/**
 * HTML → Markdown (CommonMark with the GitHub tables, strikethrough and task lists) in one pass over the tag list,
 * a port of z3l.FastHtmlParser's MarkdownConverter.
 *
 * <p>The tags are read as the parser recorded them, in document order; the text is what the source has between them.
 * Elements that end with something (a block, a list item, {@code **}) are kept on a stack of frames, by their position
 * in the source; all others (span, font, custom tags) need nothing: their end tags are skipped as markup in the text.
 * What is written before a piece of content (a line break, a blank line, the indent of a list, its marker, {@code **})
 * is only noted and written when the content comes, so empty elements give nothing and no line ends with a space.
 * The time and the size of the result grow linearly with the page on any markup.
 */
final class Markdown {

    // ----- what a tag is in Markdown -----

    static final int INLINE = 0;        // span, font, label, custom tags, ...: only its content counts
    static final int SKIP = 1;          // script, style, head, svg, select, ...: nothing of it is text of the page
    static final int BLOCK = 2;         // div, p, section, ...: a paragraph of its own
    static final int HEADING = 3;       // h1-h6
    // inline pairs, in this order (see the wrappers)
    static final int STRONG = 4;
    static final int EM = 5;
    static final int DEL = 6;
    static final int SUB = 7;
    static final int SUP = 8;
    static final int QUOTE = 9;
    static final int LINK = 10;
    static final int IMAGE = 11;
    static final int CODE = 12;         // code, kbd, samp, tt
    static final int PRE = 13;          // pre, listing, xmp, plaintext
    static final int BR = 14;
    static final int HR = 15;
    static final int LIST = 16;         // ul, menu, dir
    static final int ORDERED_LIST = 17;
    static final int LIST_ITEM = 18;
    static final int BLOCKQUOTE = 19;
    static final int TERM = 20;         // dt
    static final int DEFINITION = 21;   // dd
    static final int TABLE = 22;
    static final int TABLE_ROW = 23;
    static final int TABLE_CELL = 24;   // td, th
    static final int TABLE_PART = 25;   // thead, tbody, tfoot
    static final int CAPTION = 26;
    static final int INPUT = 27;

    /** The kind of every {@link Tag}, by its ordinal. */
    static final byte[] KINDS = buildKinds();

    private static byte[] buildKinds() {
        byte[] kinds = new byte[Tag.VALUES.length]; // INLINE
        set(kinds, SKIP,
            // not shown by a browser
            Tag.HEAD, Tag.TITLE, Tag.SCRIPT, Tag.STYLE, Tag.NOSCRIPT, Tag.TEMPLATE,
            Tag.NOFRAMES, Tag.NOEMBED, Tag.COMMENT, Tag.DOCTYPE, Tag.XML_DECLARATION,
            Tag.META, Tag.LINK, Tag.BASE, Tag.BASEFONT, Tag.BGSOUND, Tag.PARAM,
            Tag.SOURCE, Tag.TRACK, Tag.COL, Tag.COLGROUP, Tag.DATALIST, Tag.WBR,
            Tag.AREA, Tag.MAP, Tag.FRAME, Tag.FRAMESET, Tag.NEXTID, Tag.SPACER,
            // shown, but not as text: pictures, players, form controls
            Tag.SVG, Tag.CANVAS, Tag.IFRAME, Tag.EMBED, Tag.OBJECT, Tag.APPLET,
            Tag.AUDIO, Tag.VIDEO, Tag.SELECT, Tag.OPTION, Tag.OPTGROUP, Tag.TEXTAREA,
            Tag.KEYGEN, Tag.ISINDEX, Tag.PROGRESS, Tag.METER);
        set(kinds, BLOCK,
            Tag.HTML, Tag.BODY, Tag.P, Tag.DIV, Tag.SECTION, Tag.ARTICLE, Tag.ASIDE,
            Tag.NAV, Tag.HEADER, Tag.FOOTER, Tag.MAIN, Tag.ADDRESS, Tag.FIGURE,
            Tag.FIGCAPTION, Tag.FORM, Tag.FIELDSET, Tag.LEGEND, Tag.DETAILS, Tag.SUMMARY,
            Tag.DIALOG, Tag.DL, Tag.HGROUP, Tag.SEARCH, Tag.CENTER, Tag.MARQUEE,
            Tag.MULTICOL);
        set(kinds, HEADING, Tag.H1, Tag.H2, Tag.H3, Tag.H4, Tag.H5, Tag.H6);
        set(kinds, STRONG, Tag.STRONG, Tag.B);
        set(kinds, EM, Tag.EM, Tag.I, Tag.CITE, Tag.DFN, Tag.VAR);
        set(kinds, DEL, Tag.DEL, Tag.S, Tag.STRIKE);
        set(kinds, SUB, Tag.SUB);
        set(kinds, SUP, Tag.SUP);
        set(kinds, QUOTE, Tag.Q);
        set(kinds, LINK, Tag.A);
        set(kinds, IMAGE, Tag.IMG);
        set(kinds, CODE, Tag.CODE, Tag.KBD, Tag.SAMP, Tag.TT);
        set(kinds, PRE, Tag.PRE, Tag.LISTING, Tag.XMP, Tag.PLAINTEXT);
        set(kinds, BR, Tag.BR);
        set(kinds, HR, Tag.HR);
        set(kinds, LIST, Tag.UL, Tag.MENU, Tag.DIR);
        set(kinds, ORDERED_LIST, Tag.OL);
        set(kinds, LIST_ITEM, Tag.LI);
        set(kinds, BLOCKQUOTE, Tag.BLOCKQUOTE);
        set(kinds, TERM, Tag.DT);
        set(kinds, DEFINITION, Tag.DD);
        set(kinds, TABLE, Tag.TABLE);
        set(kinds, TABLE_ROW, Tag.TR);
        set(kinds, TABLE_CELL, Tag.TD, Tag.TH);
        set(kinds, TABLE_PART, Tag.THEAD, Tag.TBODY, Tag.TFOOT);
        set(kinds, CAPTION, Tag.CAPTION);
        set(kinds, INPUT, Tag.INPUT);
        return kinds;
    }

    private static void set(byte[] kinds, int kind, Tag... tags) {
        for (Tag t : tags) kinds[t.ordinal()] = (byte) kind;
    }

    // ----- entry points -----

    /** The whole document as Markdown. */
    static String convert(HtmlDocument document, MarkdownOptions options) {
        return convert(document, 0, -1, 0, Integer.MAX_VALUE, options);
    }

    /** A tag as Markdown: the tag itself with its content. */
    static String convert(HtmlNode tag, MarkdownOptions options) {
        return convert(tag.document(), tag.index(), tag.index(), tag.start, tag.end, options);
    }

    /** The Markdown of source[start..end]; first is the first tag that starts in it, root the tag asked for, or -1. */
    private static String convert(HtmlDocument document, int first, int root, int start, int end, MarkdownOptions options) {
        String source = document.source();
        if (end >= source.length()) end = source.length() - 1;
        if (start > end) return "";

        Markdown converter = new Markdown(document, source, options == null ? MarkdownOptions.DEFAULT : options, end - start + 1);
        converter.run(first, root, start, end);
        return converter.len == 0 ? "" : new String(converter.buf, 0, converter.len);
    }

    // ----- the page -----

    private final HtmlDocument document;
    private final HtmlNode[] data;
    private final String source;
    private final boolean links;
    private final boolean images;
    private boolean pageRead;
    private String pageSite;    // "https://example.com": what a link that starts with "/" is put after
    private String pageFolder;  // "https://example.com/dir/": the same for a link that starts with a name

    // the result, and text taken out of markup on its way there (a piece of text, the content of <code> or <pre>)
    private char[] buf;
    private int len;
    private char[] scratch = new char[0];

    // the open elements
    private int[] fEnd = new int[32];       // the last char of the element
    private int[] fInnerEnd = new int[32];  // the last char of its content
    private int[] fKind = new int[32];
    private int[] fA = new int[32];         // what its kind needs: a list its next number (-1: bullets),
    private int[] fB = new int[32];         // the list around it,
    private int[] fC = new int[32];         // its marker
    private int frameCount;
    private int listFrame = -1;             // the innermost open list, or -1
    private int lastListEnd = -1;           // the length of the result when the last list ended
    private int lastListDepth;              // the prefixes around that list
    private boolean lastListOrdered;
    private boolean lastListOther;          // it had the other marker

    // what is written before the next content
    private int brk;
    private int breakDepth = Integer.MAX_VALUE; // how many of the prefixes the blank line keeps
    private boolean pendingSpace;           // whitespace seen: one space before the next text
    private boolean lineEmpty = true;       // nothing is written on the line (in the table cell) yet
    private boolean blockStart = true;      // the next char is where Markdown looks for "#", "-", "1." and the like
    private int headingPending;             // the level of a heading whose "## " is not written yet
    private int headingStart;               // where the text of the heading starts in the result
    private boolean inHeading;

    // the prefixes of the lines: lists and quotes
    private final int[] pWidth = new int[MAX_PREFIX_DEPTH];     // of a list item: its indent; 0: a quote, "> "
    private final int[] pMarker = new int[MAX_PREFIX_DEPTH];    // the marker written on the first line; 0 when written
    private final boolean[] pOther = new boolean[MAX_PREFIX_DEPTH]; // "*" and "1)" in place of "-" and "1."
    private int prefixCount;
    private int prefixWidth;                // the chars they put before every line
    private int markerPending;              // markers not written yet
    private int cellPrefixBase;             // the prefixes from here on are of lists inside the open table cell

    // The open inline pairs, outermost first. A pair starts with the first content inside it and ends with its element,
    // or before a block ends (then it starts again with the next content): the written ones are always the outer ones.
    private final int[] wKind = new int[8];
    private final boolean[] wOpened = new boolean[8];
    private int wrapCount;
    private int wrapsOpened;
    private int wrapsToOpen;
    private int active;                     // a bit per kind: <b><b>x</b></b> is one pair
    private int lastClose;                  // the "**", "*" or "~~" written last, to join it with the same one after it
    private int lastClosePosition;
    private int linkDepth;                  // inside the text of a link or of an image: brackets are escaped
    private int bracket = -2;               // where the last plain ']' is in the result
    private int closeRisk;                  // 1: the "**", "*" or "~~" written last comes after a punctuation char
    private int closePosition;              // where that marker ends in the result
    private char closeMarker;               // its char
    private String linkUrl;                 // of the open link
    private String linkPrefix;              // what its address is put after, see resolveUrl
    private int titleStart;                 // its title in the source
    private int titleLength;
    private String resolvedPrefix;          // the prefix of the last resolveUrl

    // One table at a time: a table with a table inside is not written as a table.
    private int tEnd;                       // the last char of the table
    private int tColumns;                   // of its widest row
    private int tRows;                      // rows written
    private int tColumn;                    // in the open row: where the next cell goes
    private int tRowEnd;                    // the last char of the open row
    private boolean tRowOpen;
    private boolean tHeaderRow;             // the first row is the heading row
    private boolean tSpans;                 // a cell has a colspan or a rowspan
    private boolean inTable;
    private boolean gap;                    // in a table, outside its cells: nothing there is text of the table
    private int cellDepth;                  // 1 inside a cell
    private int[] covered = new int[0];     // per column, the rows below the current one that a rowspan covers
    private int coveredCount;

    // The cells that may still be written without content, to make the rows of a table even. A row of 1000 columns
    // (colspan="1000") above 50,000 short rows would otherwise make megabytes of "|  |" out of a small page.
    private long padBudget;

    private Markdown(HtmlDocument document, String source, MarkdownOptions options, int length) {
        this.document = document;
        this.data = document.nodes;
        this.source = source;
        this.links = options.links();
        this.images = options.images();
        this.buf = new char[Math.max(256, length / 2)];
        // cells written only to make the rows of a table even, see scanTable
        this.padBudget = 4L * length + 4096;
    }

    // ----- the open elements -----

    private static final int MAX_LIST_NUMBER = 999_999_999; // CommonMark: at most nine digits

    private void push(HtmlNode node, int kind, int a, int b, int c) {
        if (frameCount == fEnd.length) {
            int n = frameCount * 2;
            fEnd = Arrays.copyOf(fEnd, n);
            fInnerEnd = Arrays.copyOf(fInnerEnd, n);
            fKind = Arrays.copyOf(fKind, n);
            fA = Arrays.copyOf(fA, n);
            fB = Arrays.copyOf(fB, n);
            fC = Arrays.copyOf(fC, n);
        }
        int f = frameCount++;
        fEnd[f] = node.end;
        fInnerEnd[f] = node.innerEnd;
        fKind[f] = kind;
        fA[f] = a;
        fB[f] = b;
        fC[f] = c;
    }

    private void push(HtmlNode node, int kind) {
        push(node, kind, 0, 0, 0);
    }

    private void run(int first, int root, int start, int end) {
        HtmlNode[] data = this.data;
        int count = data.length;
        int pos = start; // the source is written up to here

        for (int i = first; i < count; i++) {
            HtmlNode node = data[i];
            int tagStart = node.start;
            if (tagStart > end) break;

            while (frameCount > 0 && fEnd[frameCount - 1] < tagStart) pos = closeFrame(pos);
            text(pos, tagStart);

            // a tag without an end (<br>, <img>, a comment) has no content
            boolean container = node.innerStart > 0 && node.innerEnd > 0;
            pos = container ? node.innerStart : node.end + 1;

            int key = node.key;
            if (key < 0) continue; // a custom tag: only its content counts

            int kind = KINDS[key];
            if (kind == INLINE) continue;

            if (inTable && tRowOpen && cellDepth == 0 && tagStart > tRowEnd) endRow();

            if (openTag(i, node, kind, container, i == root)) {
                // written as a whole, or left out: the tags inside it are passed over
                int nodeEnd = node.end;
                pos = nodeEnd + 1;
                while (i + 1 < count && data[i + 1].start <= nodeEnd) i++;
            }
        }

        while (frameCount > 0) pos = closeFrame(pos);
        text(pos, end + 1);
    }

    /** Returns true when the element is done with: its content is not to be read as tags and text. */
    private boolean openTag(int index, HtmlNode node, int kind, boolean container, boolean isRoot) {
        if (gap) {
            // Between the cells of a table only the parts of the table count, and what is wrapped around them (<b>, <a>).
            switch (kind) {
                case TABLE:
                case TABLE_ROW:
                case TABLE_CELL:
                case TABLE_PART:
                case CAPTION:
                case STRONG:
                case EM:
                case DEL:
                case SUB:
                case SUP:
                case QUOTE:
                case LINK:
                    break;
                case SKIP:
                case CODE:
                case PRE:
                    return true;
                default:
                    return false;
            }
        }

        switch (kind) {
            case SKIP:
                return !isRoot; // asked for directly (title.markdown()), it still gives its text

            case BLOCK:
                setBreak(BLANK);
                if (container) push(node, BLOCK);
                return false;

            case HEADING:
                setBreak(BLANK);
                if (!container) return false;
                if (inHeading || cellDepth > 0) {
                    push(node, BLOCK);
                    return false;
                }
                inHeading = true;
                headingPending = node.key - Tag.H1.ordinal() + 1;
                push(node, HEADING);
                return false;

            case STRONG:
            case EM:
            case DEL:
            case SUB:
            case SUP:
            case QUOTE:
                if (container && activate(kind)) push(node, kind);
                return false;

            case LINK:
                // a link inside a link is its text
                if (container && links && (active & bit(LINK)) == 0 && readLink(node) && activate(LINK)) push(node, LINK);
                return false;

            case IMAGE:
                if (images) writeImage(node);
                return false;

            case CODE:
                if (!container) return false;
                writeCode(node);
                return true;

            case PRE:
                if (!container) return false;
                if (inHeading || cellDepth > 0) {
                    // one line there: a code span, set apart as a block is
                    setBreak(BLANK);
                    writeCode(node);
                    setBreak(BLANK);
                } else {
                    writePre(index, node);
                }
                return true;

            case BR:
                setBreak(HARD);
                return false;

            case HR:
                setBreak(BLANK);
                if (inHeading || cellDepth > 0) return false; // no rule in one line: what it separates is set apart
                startLine();
                write("---");
                lineEmpty = false;
                blockStart = false;
                setBreak(BLANK);
                return false;

            case LIST:
            case ORDERED_LIST: {
                // a list in a list item follows its text on the next line; any other list is a block of its own
                setBreak(prefixCount > 0 && pWidth[prefixCount - 1] != 0 ? LINE : BLANK);
                if (!container) return false;

                // Two lists of one kind with nothing between them would be read as one list:
                // the second one gets the other marker ("*" for "-", "1)" for "1.").
                boolean ordered = kind == ORDERED_LIST;
                boolean other = lastListEnd == len && lastListOrdered == ordered && lastListDepth == prefixCount && !lastListOther;

                push(node, LIST, ordered ? readStart(node) : -1, listFrame, other ? 1 : 0);
                listFrame = frameCount - 1;
                return false;
            }

            case LIST_ITEM: {
                setBreak(LINE);
                lastListEnd = -1;
                if (!container) return false;

                int marker = MARKER_BULLET;
                int width = 2;
                boolean other = false;
                if (listFrame >= 0) {
                    other = fC[listFrame] != 0;
                    int number = fA[listFrame];
                    if (number >= 0) {
                        marker = MARKER_NUMBER + number;
                        width = digits(number) + 2;
                        if (number < MAX_LIST_NUMBER) fA[listFrame] = number + 1;
                    }
                }

                if (!canIndent(width)) {
                    push(node, LIST_ITEM);
                    return false;
                }

                pushPrefix(width, marker, other);
                push(node, LIST_ITEM, 1, 0, 0);
                return false;
            }

            case BLOCKQUOTE:
                setBreak(BLANK);
                if (!container) return false;
                if (!canIndent(2) || inHeading || cellDepth > 0) {
                    push(node, BLOCK);
                    return false;
                }
                pushPrefix(0, 0, false);
                push(node, BLOCKQUOTE);
                return false;

            case TERM:
                setBreak(BLANK);
                if (container) push(node, TERM);
                return false;

            case DEFINITION:
                setBreak(LINE);
                if (!container) return false;
                if (!canIndent(2)) {
                    push(node, LIST_ITEM);
                    return false;
                }
                pushPrefix(2, MARKER_DEFINITION, false);
                push(node, LIST_ITEM, 1, 0, 0);
                return false;

            case INPUT:
                writeCheckbox(node);
                return false;

            case TABLE:
                openTable(index, node, container);
                return false;

            case TABLE_ROW:
                openRow(node, container);
                return false;

            case TABLE_CELL:
                openCell(node, container);
                return false;

            case CAPTION:
                return openCaption(node, container);

            default: // thead, tbody, tfoot
                return false;
        }
    }

    /** Ends the innermost open element; returns the position after it. */
    private int closeFrame(int pos) {
        int f = --frameCount;
        int kind = fKind[f];
        text(pos, fInnerEnd[f] + 1);

        switch (kind) {
            case BLOCK:
                setBreak(BLANK);
                break;

            case HEADING: {
                boolean written = headingPending == 0;
                inHeading = false;
                headingPending = 0;
                pendingSpace = false;
                setBreak(BLANK);
                if (written) escapeHeadingEnd();
                break;
            }

            case STRONG:
            case EM:
            case DEL:
            case SUB:
            case SUP:
            case QUOTE:
            case LINK:
                deactivate(kind);
                break;

            case LIST:
                listFrame = fB[f];
                lastListEnd = len;
                lastListOrdered = fA[f] >= 0;
                lastListOther = fC[f] != 0;
                lastListDepth = prefixCount;
                setBreak(BLANK);
                break;

            case LIST_ITEM:
                // A blank line asked for at the end of an item (</p></li>, </ul></li>) is not one between the items.
                if (fA[f] != 0 && popPrefix() && brk > LINE) brk = LINE;
                lastListEnd = -1; // a list in the next item is not a neighbour of the one that ended in this item
                setBreak(LINE);
                break;

            case BLOCKQUOTE:
                popPrefix();
                setBreak(BLANK);
                break;

            case TERM:
                setBreak(LINE);
                break;

            case TABLE:
                closeTable();
                break;

            case TABLE_CELL:
                closeCell(fA[f], fB[f]);
                break;

            case CAPTION:
                setBreak(BLANK);
                gap = true;
                break;

            default:
                break;
        }

        return fEnd[f] + 1;
    }

    // ----- text -----

    private void ensureScratch(int length) {
        if (scratch.length < length) scratch = new char[Math.max(length, scratch.length * 2)];
    }

    /** Writes the source text [from, to): what is between two tags. */
    private void text(int from, int to) {
        if (to <= from || gap) return;

        if (nextMarkup(from) < to) {
            int length = clean(from, to);
            writeText(new String(scratch, 0, length), 0, length);
            return;
        }
        writeText(source, from, to);
    }

    // The next '<' and '&' at or after the last position asked for (source.length(): none). Texts are read in the
    // order of the page, so each search starts past the last one found: the searches read the page once in all.
    private int nextLt = -1;
    private int nextAmp = -1;
    private int searchedFrom;

    /** The position of the first '<' or '&amp;' at or after from. */
    private int nextMarkup(int from) {
        if (from < searchedFrom) {
            // a text before the last one (not in the order of the page): search again
            nextLt = -1;
            nextAmp = -1;
        }
        searchedFrom = from;
        if (nextLt < from) {
            nextLt = source.indexOf('<', from);
            if (nextLt < 0) nextLt = source.length();
        }
        if (nextAmp < from) {
            nextAmp = source.indexOf('&', from);
            if (nextAmp < 0) nextAmp = source.length();
        }
        return Math.min(nextLt, nextAmp);
    }

    /**
     * The text of source[from, to) in scratch without what is left of the markup in it (end tags, a tag cut off by the
     * next one) and with its character references decoded. Returns its length.
     */
    private int clean(int from, int to) {
        ensureScratch(to - from); // decoding never makes the text longer
        char[] destination = scratch;
        String s = source;
        int length = 0;
        int[] consumed = new int[1];

        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c == '<') {
                if (Parser.isMarkupStart(s, i, to)) {
                    int close = s.indexOf('>', i + 1);
                    if (close < 0 || close >= to) break; // an unfinished tag: the rest is markup
                    i = close;
                    continue;
                }
            } else if (c == '&') {
                String decoded = decodeReference(s, i + 1, to, consumed);
                if (decoded != null) {
                    for (int k = 0; k < decoded.length(); k++) destination[length++] = decoded.charAt(k);
                    i += consumed[0];
                    continue;
                }
            }
            destination[length++] = c;
        }
        return length;
    }

    /** A character reference in s[at, limit) (at is right after '&amp;'): its text, or null. */
    private static String decodeReference(String s, int at, int limit, int[] consumed) {
        String decoded = Decode.decodeReference(s, at, consumed);
        if (decoded == null || at + consumed[0] <= limit) return decoded;
        // the reference reaches past the text: read it from the text alone
        String text = s.substring(at, limit);
        return Decode.decodeReference(text, 0, consumed);
    }

    /**
     * The text of source[from..to) in scratch: tags, comments and invisible content removed, character references
     * decoded. Whitespace is collapsed and trimmed, or with preserve kept as written (line breaks as LF, &lt;br&gt; as a
     * line break). raw: the content is text only, nothing in it is a tag or a character reference.
     */
    private int collectText(int from, int to, boolean preserve, boolean raw) {
        if (to <= from) return 0;

        String s = source;
        ensureScratch(to - from);
        char[] destination = scratch;
        int length = 0;
        boolean space = false;
        int[] consumed = new int[1];

        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c == '<' && !raw && Parser.isMarkupStart(s, i, to)) {
                if (preserve && isLineBreakTag(s, i, to)) destination[length++] = '\n';

                int last = skipMarkup(s, i, to);
                if (last < 0) break;
                i = last;
                continue;
            }

            String decoded = null;
            if (c == '&' && !raw) {
                decoded = decodeReference(s, i + 1, to, consumed);
                if (decoded != null) {
                    c = decoded.charAt(0);
                    i += consumed[0];
                }
            }
            char second = decoded != null && decoded.length() == 2 ? decoded.charAt(1) : '\0';

            if (preserve) {
                if (c == '\r') {
                    // CR LF and a lone CR are line breaks, as a browser reads the page
                    if (i + 1 < to && s.charAt(i + 1) == '\n') continue;
                    c = '\n';
                }
                destination[length++] = c;
            } else if (c <= ' ' || Chars.isUnicodeSpace(c)) {
                space = length > 0;
                continue;
            } else {
                if (space) {
                    destination[length++] = ' ';
                    space = false;
                }
                destination[length++] = c;
            }

            if (second != '\0') destination[length++] = second;
        }

        return length;
    }

    /**
     * s[i] is '&lt;' inside the text s[.., limit). Returns the index of the last char of what is not text there: a
     * comment, a tag, or a tag together with invisible content (script, style, ...) up to its end tag. -1: an unfinished
     * tag, the rest is markup.
     */
    private static int skipMarkup(String s, int i, int limit) {
        if (Chars.startsWithAt(s, i + 1, "!--", limit)) return Parser.findCommentEnd(s, i + 4, limit);

        int tagEnd = s.indexOf('>', i + 1);
        if (tagEnd < 0 || tagEnd >= limit) return -1;

        String endTag = Text.invisibleContentEnd(s, i + 1, tagEnd);
        if (endTag != null) return Parser.findRawTextEnd(s, tagEnd + 1, endTag, limit) - 1;
        return tagEnd;
    }

    /** Whether the tag at i is a &lt;br&gt;. */
    private static boolean isLineBreakTag(String s, int i, int limit) {
        if (i + 3 >= limit) return false;
        char c = s.charAt(i + 3);
        return (s.charAt(i + 1) | 0x20) == 'b' && (s.charAt(i + 2) | 0x20) == 'r'
            && (c == '>' || c == '/' || Chars.isUnicodeSpace(c));
    }

    // ----- attributes -----

    /** The value of the first attribute with that name as written, or "". */
    private String attribute(HtmlNode node, String name) {
        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.nameLength == name.length() && source.regionMatches(true, scanner.nameStart, name, 0, name.length())) {
                return scanner.rawValue();
            }
        }
        return "";
    }

    private boolean nameIs(Attrs.Scanner scanner, String name) {
        return scanner.nameLength == name.length() && source.regionMatches(true, scanner.nameStart, name, 0, name.length());
    }

    private static String decoded(String raw) {
        return Decode.needsDecoding(raw) ? Decode.decode(raw, true) : raw;
    }

    /** The number an ordered list starts with. */
    private int readStart(HtmlNode node) {
        String value = Chars.trimSpace(attribute(node, "start"));
        if (value.isEmpty() || value.length() > 9) return 1;

        int start = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return 1;
            start = start * 10 + (c - '0');
        }
        return start;
    }

    // ----- links and images -----

    /** Reads href and title of an &lt;a&gt;; false when it is not a link to write (no address, a script). */
    private boolean readLink(HtmlNode node) {
        String href = "";
        boolean hasHref = false;
        boolean hasTitle = false;
        int tStart = 0;
        int tLength = 0;

        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.nameLength == 4) {
                if (hasHref || !nameIs(scanner, "href")) continue;
                hasHref = true;
                if (scanner.valueStart >= 0) href = scanner.rawValue();
            } else if (scanner.nameLength == 5) {
                if (hasTitle || !nameIs(scanner, "title")) continue;
                hasTitle = true;
                if (scanner.valueStart >= 0) {
                    tStart = scanner.valueStart;
                    tLength = scanner.valueLength;
                }
            }
        }

        if (!hasHref) return false;

        String url = resolveUrl(href);
        if (!isUsableUrl(url)) return false;

        linkUrl = url;
        linkPrefix = resolvedPrefix;
        titleStart = tStart;
        titleLength = tLength;
        return true;
    }

    /**
     * The address as {@code href()} gives it: character references decoded and, when the page has a URL, made
     * absolute: resolvedPrefix, if there is one, followed by what is returned. "" for an empty address and for "#".
     */
    private String resolveUrl(String raw) {
        resolvedPrefix = null;
        raw = Chars.trimSpace(raw);
        if (raw.isEmpty() || raw.equals("#")) return "";

        boolean decode = Decode.needsDecoding(raw);
        if (!decode && (raw.regionMatches(true, 0, "http://", 0, 7) || raw.regionMatches(true, 0, "https://", 0, 8))) {
            return raw; // already what it would be resolved to
        }

        if (!pageRead) readPage();
        if (document.base == null) return decode ? Decode.decode(raw, true) : raw;

        // Most links of a page are plain paths ("/catalogue/page-2.html", "item.html?id=5"): resolved, they are
        // the address of the site or of the folder of the page followed by the link as it is written.
        // Nothing is made for them; any other link is resolved as href() resolves it.
        if (!decode && isPlainPath(raw)) {
            String prefix = raw.charAt(0) == '/' ? pageSite : pageFolder;
            if (prefix != null) {
                resolvedPrefix = prefix;
                return raw;
            }
        }

        return Links.correctLink(raw, document.url(), document.base);
    }

    private void readPage() {
        pageRead = true;
        if (document.base != null) {
            String[] prefixes = document.pagePrefixes();
            pageSite = prefixes[0];
            pageFolder = prefixes[1];
        }
    }

    private static final boolean[] PLAIN_PATH_CHARS = asciiSet(
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~/?=&#+,;");

    private static final boolean[] LANGUAGE_CHARS = asciiSet(
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+-#._");

    private static boolean[] asciiSet(String chars) {
        boolean[] set = new boolean[128];
        for (int i = 0; i < chars.length(); i++) set[chars.charAt(i)] = true;
        return set;
    }

    private static boolean onlyOf(String s, int from, int to, boolean[] set) {
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c >= 128 || !set[c]) return false;
        }
        return true;
    }

    /**
     * A link that is made absolute by putting it after the address of the site or of the folder of the page:
     * a path of plain chars with nothing to resolve in it (no "." or ".." names, no "//", no percent-escapes),
     * that starts with "/" or with a name.
     */
    private static boolean isPlainPath(String link) {
        char first = link.charAt(0);
        if (first == '/' ? link.length() > 1 && link.charAt(1) == '/' : !Chars.isAlnum(first)) return false;
        if (!onlyOf(link, 0, link.length(), PLAIN_PATH_CHARS)) return false;

        // a name that is or ends with a dot, an empty name, an empty query or fragment
        char last = link.charAt(link.length() - 1);
        return !link.contains("/.") && !link.contains("./") && !link.contains("//") && last != '.' && last != '?'
            && last != '#' && !link.contains(".?") && !link.contains(".#");
    }

    /** An address worth writing: not a script and not a file packed into the page. */
    private static boolean isUsableUrl(String url) {
        if (url.isEmpty()) return false;

        // every scheme left out has a ':' among its first chars
        int colon = url.indexOf(':');
        if (colon < 0 || colon >= 12) return true;

        String scheme = url.substring(0, colon);
        return !scheme.equalsIgnoreCase("javascript") && !scheme.equalsIgnoreCase("vbscript") && !scheme.equalsIgnoreCase("data");
    }

    private void writeImage(HtmlNode node) {
        String src = "";
        String lazy = "";
        String alt = "";
        String title = "";
        int lazyRank = 0;

        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.valueStart < 0 || scanner.valueLength == 0) continue;

            switch (scanner.nameLength) {
                case 3:
                    if (src.isEmpty() && nameIs(scanner, "src")) src = scanner.rawValue();
                    else if (alt.isEmpty() && nameIs(scanner, "alt")) alt = scanner.rawValue();
                    break;

                case 5:
                    if (title.isEmpty() && nameIs(scanner, "title")) title = scanner.rawValue();
                    break;

                // Images loaded by a script when they scroll into view: the real address is in one of these,
                // and src, if there is one, is a placeholder.
                case 8:
                    if (lazyRank < 3 && nameIs(scanner, "data-src")) {
                        lazy = scanner.rawValue();
                        lazyRank = 3;
                    }
                    break;

                case 13:
                    if (lazyRank < 2 && nameIs(scanner, "data-lazy-src")) {
                        lazy = scanner.rawValue();
                        lazyRank = 2;
                    } else if (lazyRank < 1 && nameIs(scanner, "data-original")) {
                        lazy = scanner.rawValue();
                        lazyRank = 1;
                    }
                    break;

                default:
                    break;
            }
        }

        String url = resolveUrl(lazy);
        if (!isUsableUrl(url)) {
            url = resolveUrl(src);
            if (!isUsableUrl(url)) return;
        }
        String prefix = resolvedPrefix;

        beginContent('!');
        write("![");
        lineEmpty = false;
        blockStart = false;

        String text = Chars.trimSpace(decoded(alt));
        if (!text.isEmpty()) {
            linkDepth++;
            writeText(text, 0, text.length());
            linkDepth--;
            pendingSpace = false;
        }

        write("](");
        writeUrl(prefix, url);
        if (!title.isEmpty()) writeTitle(title);
        write(')');
    }

    /** A checkbox that starts a list item makes it a task: {@code - [x] done}. */
    private void writeCheckbox(HtmlNode node) {
        if (prefixCount == 0) return;
        int last = pMarker[prefixCount - 1];
        if (last == 0 || last == MARKER_DEFINITION) return;

        boolean isCheckbox = false;
        boolean isChecked = false;
        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.nameLength == 4 && scanner.valueStart >= 0 && nameIs(scanner, "type")) {
                isCheckbox = Chars.trimSpace(scanner.rawValue()).equalsIgnoreCase("checkbox");
            } else if (scanner.nameLength == 7 && nameIs(scanner, "checked")) {
                isChecked = true;
            }
        }

        if (!isCheckbox) return;

        beginContent('['); // the marker of the item
        write(isChecked ? "[x]" : "[ ]");
        lineEmpty = false;
        blockStart = false;
        pendingSpace = true;
    }

    // ----- code -----

    /** &lt;code&gt;, &lt;kbd&gt;, &lt;samp&gt;, &lt;tt&gt;: a code span. */
    private void writeCode(HtmlNode node) {
        int length = collectText(node.innerStart, node.innerEnd + 1, false, false);
        if (length == 0) return;

        char[] code = scratch;

        // the fence is one backtick longer than the longest run of them in the code
        int fence = longestRun(code, 0, length, '`') + 1;
        boolean pad = code[0] == '`' || code[length - 1] == '`';

        beginContent('`');
        ensure(length * 2 + fence * 2 + 2);
        writeRepeat('`', fence);
        if (pad) write(' ');

        if (cellDepth > 0 && contains(code, 0, length, '|')) {
            // a table is split into cells before its code spans are read
            for (int i = 0; i < length; i++) {
                char c = code[i];
                if (c == '|') buf[len++] = '\\';
                buf[len++] = c;
            }
        } else {
            System.arraycopy(code, 0, buf, len, length);
            len += length;
        }

        if (pad) write(' ');
        writeRepeat('`', fence);
        lineEmpty = false;
        blockStart = false;
    }

    /** &lt;pre&gt;: a fenced code block, with the language of {@code class="language-…"}. */
    private void writePre(int index, HtmlNode node) {
        // the content of <xmp> is text as written, with its tags and character references
        int length = collectText(node.innerStart, node.innerEnd + 1, true, Parser.isRawText(node.key));
        char[] code = scratch;
        int from = 0;
        int to = length;

        // a line break right after <pre> is not part of its text
        if (to > 0 && code[0] == '\n') from = 1;
        while (to > from && Chars.isUnicodeSpace(code[to - 1])) to--;
        if (to == from) return;

        String language = readLanguage(index, node);

        setBreak(BLANK);
        startLine();

        int fence = Math.max(3, longestRun(code, from, to, '`') + 1);
        writeRepeat('`', fence);
        write(language);

        while (true) {
            int lineEnd = from;
            while (lineEnd < to && code[lineEnd] != '\n') lineEnd++;

            newLine(lineEnd == from);
            write(code, from, lineEnd - from);

            if (lineEnd >= to) break;
            from = lineEnd + 1;
        }

        newLine(false);
        writeRepeat('`', fence);
        lineEmpty = false;
        blockStart = false;
        setBreak(BLANK);
    }

    /** The language of a code block: {@code class="language-x"} or {@code lang-x} on the &lt;pre&gt; or on its &lt;code&gt;. */
    private String readLanguage(int index, HtmlNode node) {
        String language = languageOf(attribute(node, "class"));
        if (!language.isEmpty() || index + 1 >= data.length) return language;

        HtmlNode child = data[index + 1];
        return child.start < node.end && child.key == Tag.CODE.ordinal() ? languageOf(attribute(child, "class")) : "";
    }

    private static String languageOf(String classes) {
        int i = 0;
        int n = classes.length();
        while (i < n) {
            while (i < n && Chars.isUnicodeSpace(classes.charAt(i))) i++;
            int start = i;
            while (i < n && !Chars.isUnicodeSpace(classes.charAt(i))) i++;
            int length = i - start;
            if (length == 0) continue;

            int prefix = classes.regionMatches(true, start, "language-", 0, 9) ? 9
                : classes.regionMatches(true, start, "lang-", 0, 5) ? 5 : 0;
            if (prefix == 0 || length == prefix || length > prefix + 32) continue;

            if (!onlyOf(classes, start + prefix, i, LANGUAGE_CHARS)) continue;
            return classes.substring(start + prefix, i);
        }
        return "";
    }

    private static int longestRun(char[] text, int from, int to, char c) {
        int longest = 0;
        int i = from;
        while (i < to) {
            if (text[i] != c) {
                i++;
                continue;
            }
            int run = 1;
            while (i + run < to && text[i + run] == c) run++;
            if (run > longest) longest = run;
            i += run;
        }
        return longest;
    }

    private static boolean contains(char[] text, int from, int to, char c) {
        for (int i = from; i < to; i++) if (text[i] == c) return true;
        return false;
    }

    private static int digits(int number) {
        int digits = 1;
        while (number >= 10) {
            number /= 10;
            digits++;
        }
        return digits;
    }

    // ----- output -----

    private void ensure(int extra) {
        if (buf.length - len < extra) buf = Arrays.copyOf(buf, Math.max(buf.length * 2, len + extra));
    }

    private void write(char c) {
        ensure(1);
        buf[len++] = c;
    }

    private void write(String text) {
        int n = text.length();
        ensure(n);
        text.getChars(0, n, buf, len);
        len += n;
    }

    private void write(char[] text, int from, int count) {
        ensure(count);
        System.arraycopy(text, from, buf, len, count);
        len += count;
    }

    private void writeRepeat(char c, int count) {
        ensure(count);
        Arrays.fill(buf, len, len + count, c);
        len += count;
    }

    // ----- breaks -----

    // What separates the next content from what is written, in rising order.
    private static final int NONE = 0;
    private static final int HARD = 1;     // <br>: a line break inside a paragraph
    private static final int LINE = 2;     // the next line: a list item, a table row
    private static final int BLANK = 3;    // a blank line: the next block

    /** Asks for a break before the next content. Nothing is written until that content comes. */
    private void setBreak(int level) {
        // Not between the cells of a table, and not before the first content of a list item: "- " and its text are one line.
        if (gap || markerPending > 0) return;

        if (inHeading) {
            // a heading is one line
            if (headingPending == 0) pendingSpace = true;
            return;
        }

        // "**" and "[…](…)" do not reach over blocks: they end here and start again with the next text
        if (level >= LINE && wrapsOpened > 0) closeWrappers();

        // <br><br> is a paragraph; where a block starts or ends anyway, a <br> adds nothing
        if (level == HARD && brk != NONE) level = brk == HARD ? BLANK : brk;

        if (level > brk) brk = level;
        if (prefixCount < breakDepth) breakDepth = prefixCount;
        pendingSpace = false;
    }

    /** Before any content that is not text; next is its first char. */
    private void beginContent(char next) {
        if ((brk | markerPending | headingPending | wrapsToOpen | closeRisk) != 0 || pendingSpace) beginContentSlow(next);
    }

    /** Writes what was put off until some content comes: the break, the prefixes, a space, the inline pairs. */
    private void beginContentSlow(char next) {
        if ((brk | markerPending | headingPending) != 0) {
            flushBlockStart();
        } else if (pendingSpace) {
            if (!lineEmpty) write(' ');
            pendingSpace = false;
        }

        if (closeRisk != 0) {
            // "**" after a punctuation char ends the emphasis only before whitespace or punctuation ("right-flanking"):
            // in "**Note:**text" it would stay two asterisks. An empty comment after it is such punctuation.
            if (closePosition == len && !isSpace(next) && !isPunctuation(next)) write(EMPTY_COMMENT);
            closeRisk = 0;
        }

        if (wrapsToOpen != 0) openWrappers(next);
    }

    // What makes "**" before or after it count as emphasis where the text alone would not; nothing of it is shown.
    private static final String EMPTY_COMMENT = "<!---->";

    /** The same for what is not inline: a rule, a code block, a table row. */
    private void startLine() {
        if ((brk | markerPending | headingPending) != 0) flushBlockStart();
        pendingSpace = false;
    }

    private void flushBlockStart() {
        int level = brk;
        brk = NONE;
        pendingSpace = false;

        if (cellDepth > 0) {
            // A table cell is one line: a break in it is <br>, and of a list only the markers are left.
            if (level != NONE && !lineEmpty) write("<br>");
            writeMarkers(cellPrefixBase);
            lineEmpty = true;
            breakDepth = Integer.MAX_VALUE;
            return;
        }

        if (len > 0) {
            switch (level) {
                case HARD:
                    write("  \n");
                    break;
                case LINE:
                    write('\n');
                    break;
                case BLANK:
                    write('\n');
                    writeBlankLine();
                    write('\n');
                    break;
                default:
                    break;
            }
        }

        if (len == 0 || level != NONE) {
            writePrefix();
            lineEmpty = true;
            blockStart = true;
        } else {
            writeMarkers(0); // no new line (a list in a heading)
        }

        if (headingPending != 0) {
            writeRepeat('#', headingPending);
            write(' ');
            headingPending = 0;
            headingStart = len;
            blockStart = false;
        }

        breakDepth = Integer.MAX_VALUE;
    }

    /** A line break inside a block that is written as a whole (a code block, a table). */
    private void newLine(boolean blank) {
        write('\n');
        int start = len;
        writePrefix();
        if (blank) {
            while (len > start && buf[len - 1] == ' ') len--;
        }
    }

    /** "## C #" would lose its "#": a run of '#' at the end, after a space, closes the heading. */
    private void escapeHeadingEnd() {
        int last = len - 1;
        if (last < headingStart || buf[last] != '#') return;

        int run = last;
        while (run > headingStart && buf[run - 1] == '#') run--;
        if (run > headingStart && buf[run - 1] != ' ') return;

        ensure(1);
        System.arraycopy(buf, run, buf, run + 1, len - run);
        buf[run] = '\\';
        len++;
    }

    // ----- prefixes: what every line of a list item or of a quote starts with -----

    // Deeper lists and quotes are not indented any more: every line of a page starts with at most this much,
    // whatever the page nests (32 lists numbered from 999,999,999 would put 352 chars before every line).
    private static final int MAX_PREFIX_DEPTH = 32;
    private static final int MAX_PREFIX_WIDTH = 64;

    private static final int MARKER_BULLET = 1;
    private static final int MARKER_DEFINITION = 2;
    private static final int MARKER_NUMBER = 3; // + the number

    /** Whether one more prefix of that width (2 for a quote) may be put before the lines. */
    private boolean canIndent(int width) {
        return prefixCount < MAX_PREFIX_DEPTH && prefixWidth + width <= MAX_PREFIX_WIDTH;
    }

    private void pushPrefix(int width, int marker, boolean other) {
        int p = prefixCount++;
        pWidth[p] = width;
        pMarker[p] = marker;
        pOther[p] = other;
        prefixWidth += width == 0 ? 2 : width;
        if (marker != 0) markerPending++;
    }

    /** Returns false when the marker was never written: the item had no content. */
    private boolean popPrefix() {
        int p = --prefixCount;
        prefixWidth -= pWidth[p] == 0 ? 2 : pWidth[p];
        if (pMarker[p] == 0) return true;

        markerPending--;
        return false;
    }

    private void writePrefix() {
        for (int p = 0; p < prefixCount; p++) {
            if (pMarker[p] != 0) writeMarker(p);
            else if (pWidth[p] == 0) write("> ");
            else writeRepeat(' ', pWidth[p]);
        }
    }

    private void writeMarkers(int from) {
        for (int p = from; p < prefixCount; p++) {
            if (pMarker[p] != 0) writeMarker(p);
        }
    }

    private void writeMarker(int p) {
        int marker = pMarker[p];
        switch (marker) {
            case MARKER_BULLET:
                write(pOther[p] ? "* " : "- ");
                break;

            case MARKER_DEFINITION:
                write(": ");
                break;

            default: {
                int number = marker - MARKER_NUMBER;
                int digits = digits(number);
                ensure(digits);
                for (int k = len + digits - 1; k >= len; k--) {
                    buf[k] = (char) ('0' + number % 10);
                    number /= 10;
                }
                len += digits;
                write(pOther[p] ? ") " : ". ");
                break;
            }
        }

        pMarker[p] = 0;
        markerPending--;
    }

    /** The blank line between two blocks: a quote goes on over it ("&gt;"), an indent is not needed. */
    private void writeBlankLine() {
        int depth = Math.min(breakDepth, prefixCount);
        int start = len;
        for (int p = 0; p < depth; p++) {
            if (pWidth[p] == 0) write("> ");
            else writeRepeat(' ', pWidth[p]);
        }
        while (len > start && buf[len - 1] == ' ') len--;
    }

    // ----- inline pairs: ** * ~~ <sub> <sup> " and links -----

    private static int bit(int kind) {
        return 1 << (kind - STRONG);
    }

    private boolean activate(int kind) {
        int bit = bit(kind);
        if ((active & bit) != 0) return false;

        active |= bit;
        wKind[wrapCount] = kind;
        wOpened[wrapCount] = false;
        wrapCount++;
        wrapsToOpen++;
        return true;
    }

    private void deactivate(int kind) {
        boolean opened = wOpened[--wrapCount];
        active &= ~bit(kind);

        if (opened) {
            wrapsOpened--;
            writeClose(kind); // right after the last text: a space seen since then goes after it
        } else {
            wrapsToOpen--;
        }
    }

    /** Starts the pairs that are not written yet; next is the first char of the content after them. */
    private void openWrappers(char next) {
        boolean inRun = false; // the last thing written is "*" or "**" of this call: the next one goes on the same run

        for (int w = 0; w < wrapCount; w++) {
            if (wOpened[w]) continue;

            wOpened[w] = true;
            wrapsOpened++;

            int kind = wKind[w];
            if (kind != STRONG && kind != EM && kind != DEL) {
                writeOpen(kind);
                inRun = false;
                continue;
            }

            String marker = kind == STRONG ? "**" : kind == EM ? "*" : "~~";
            boolean star = kind != DEL;
            if (star && inRun) {
                write(marker);
                continue;
            }

            // the char after the run of markers that starts here: "**" and "*" in a row are one run
            int after = w + 1;
            if (star) {
                while (after < wrapCount && (wKind[after] == STRONG || wKind[after] == EM)) after++;
            }

            inRun = openPair(kind, marker, after < wrapCount ? firstChar(wKind[after]) : next) && star;
        }

        wrapsToOpen = 0;
    }

    /** The first char of what starts a pair. */
    private static char firstChar(int kind) {
        switch (kind) {
            case STRONG:
            case EM:
                return '*';
            case DEL:
                return '~';
            case QUOTE:
                return '"';
            case LINK:
                return '[';
            default:
                return '<';
        }
    }

    private void closeWrappers() {
        for (int w = wrapCount - 1; w >= 0; w--) {
            if (!wOpened[w]) continue;

            wOpened[w] = false;
            wrapsToOpen++;
            writeClose(wKind[w]);
        }
        wrapsOpened = 0;
    }

    private void writeOpen(int kind) {
        switch (kind) {
            case SUB:
                write("<sub>");
                break;

            case SUP:
                write("<sup>");
                break;

            case QUOTE:
                write('"');
                break;

            default: // a link
                // "Look!" right before a link would make an image of it
                if (len > 0 && buf[len - 1] == '!') {
                    buf[len - 1] = '\\';
                    write('!');
                }
                write('[');
                linkDepth++;
                break;
        }
    }

    private void writeClose(int kind) {
        switch (kind) {
            case STRONG:
                closePair(kind, "**");
                break;

            case EM:
                closePair(kind, "*");
                break;

            case DEL:
                closePair(kind, "~~");
                break;

            case SUB:
                write("</sub>");
                break;

            case SUP:
                write("</sup>");
                break;

            case QUOTE:
                write('"');
                break;

            default: // a link
                linkDepth--;
                write("](");
                writeUrl(linkPrefix, linkUrl);
                if (titleLength > 0) writeTitle(source.substring(titleStart, titleStart + titleLength));
                write(')');
                break;
        }
    }

    /**
     * Starts "**", "*" or "~~"; after is the char that follows the run of markers it starts.
     * Returns false when nothing is written: the pair goes on from the same one that has just ended.
     */
    private boolean openPair(int kind, String marker, char after) {
        // <b>a</b><b>b</b>: "**a****b**" is not read as two bold words; the two are written as one, "**ab**"
        if (lastClose == kind && lastClosePosition == len - marker.length()) {
            len -= marker.length();
            lastClose = INLINE;
            return false;
        }

        // "**" before a punctuation char starts emphasis only after whitespace or punctuation ("left-flanking"):
        // in "text**(x)**" it would stay two asterisks. An empty comment before it is such punctuation.
        if (!lineEmpty && len > 0 && isPunctuation(after)) {
            char before = buf[len - 1];
            if (!isSpace(before) && !isNetPunctuation(before) && !isNetSymbol(before)) write(EMPTY_COMMENT);
        }

        write(marker);
        return true;
    }

    private void closePair(int kind, String marker) {
        // What decides whether the run of markers this one is part of ends the emphasis is the char before the run.
        boolean sameRun = closePosition == len && closeMarker == marker.charAt(0);
        boolean risk = sameRun ? closeRisk != 0 : len > 0 && isPunctuation(buf[len - 1]);

        lastClose = kind;
        lastClosePosition = len;
        write(marker);

        closePosition = len;
        closeMarker = marker.charAt(0);
        closeRisk = risk ? 1 : 0;
    }

    /** The address of a link, prefix and url in a row: without spaces, and with parentheses only when they pair up. */
    private void writeUrl(String prefix, String url) {
        // the parentheses of the whole address
        int open = 0;
        if (prefix != null) open = countParentheses(prefix, open);
        if (open >= 0) open = countParentheses(url, open);
        boolean paired = open == 0;

        if (prefix != null) writeUrlPart(prefix, paired);
        writeUrlPart(url, paired);
    }

    /** How many "(" are open after url; -1 when a ")" has none. */
    private static int countParentheses(String url, int open) {
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '(') open++;
            else if (c == ')' && --open < 0) return -1;
        }
        return open;
    }

    private void writeUrlPart(String url, boolean paired) {
        int n = url.length();
        ensure(n * 3);
        char[] buffer = buf;
        int length = len;

        for (int i = 0; i < n; i++) {
            char c = url.charAt(i);
            switch (c) {
                case ' ':
                    buffer[length++] = '%';
                    buffer[length++] = '2';
                    buffer[length++] = '0';
                    break;
                case '<':
                    buffer[length++] = '%';
                    buffer[length++] = '3';
                    buffer[length++] = 'C';
                    break;
                case '>':
                    buffer[length++] = '%';
                    buffer[length++] = '3';
                    buffer[length++] = 'E';
                    break;
                case '\\':
                    buffer[length++] = '%';
                    buffer[length++] = '5';
                    buffer[length++] = 'C';
                    break;
                case '(':
                    if (paired) {
                        buffer[length++] = c;
                    } else {
                        buffer[length++] = '%';
                        buffer[length++] = '2';
                        buffer[length++] = '8';
                    }
                    break;
                case ')':
                    if (paired) {
                        buffer[length++] = c;
                    } else {
                        buffer[length++] = '%';
                        buffer[length++] = '2';
                        buffer[length++] = '9';
                    }
                    break;
                default:
                    if (c > ' ') buffer[length++] = c; // tabs and line breaks are not part of an address
                    break;
            }
        }

        len = length;
    }

    /** The title of a link or of an image: {@code  "title"} after its address. */
    private void writeTitle(String raw) {
        String title = Chars.trimSpace(decoded(raw));
        if (title.isEmpty()) return;

        ensure(title.length() * 2 + 3);
        char[] buffer = buf;
        int length = len;

        buffer[length++] = ' ';
        buffer[length++] = '"';
        for (int i = 0; i < title.length(); i++) {
            char c = title.charAt(i);
            if (c == '"' || c == '\\') buffer[length++] = '\\';
            buffer[length++] = c < ' ' ? ' ' : c; // one line
        }
        buffer[length++] = '"';

        len = length;
    }

    // ----- text -----

    // The chars that may need a backslash wherever they stand. '#', '-', '+', '>', '=' and digits only start
    // something at the start of a block: see escapeBlockStart.
    private static final boolean[] SPECIAL = asciiSet("\\`*_[]<&|~");

    private static boolean isIndent(char c) {
        return c == ' ' || c == '\n' || c == '\t' || c == '\r';
    }

    /**
     * Writes text t[from, to) (no markup, references decoded): whitespace collapsed to single spaces, and a backslash
     * before every char that Markdown would read as its own where it stands. Chars that are safe there are left alone:
     * "snake_case", "a * b", "2 &lt; 3", "AT&amp;T", "[1]".
     */
    private void writeText(String t, int from, int to) {
        ensure((to - from) * 2 + 16); // at most one backslash per char

        for (int i = from; i < to; i++) {
            char c = t.charAt(i);
            if (c <= ' ' || (c >= '\u0080' && Chars.isUnicodeSpace(c))) {
                pendingSpace = true;

                // The indent of the source (a line break and a run of spaces between two tags) is passed over at once.
                if (i + 1 < to && t.charAt(i + 1) <= ' ') {
                    int k = i + 1;
                    while (k < to && isIndent(t.charAt(k))) k++;
                    if (k == to) return;
                    i = k - 1;
                }
                continue;
            }

            if ((brk | markerPending | headingPending | wrapsToOpen | closeRisk) != 0) {
                beginContentSlow(c);
                ensure((to - i) * 2 + 16);
            } else if (pendingSpace) {
                if (!lineEmpty) buf[len++] = ' ';
                pendingSpace = false;
            }

            if (c < 128) {
                if (blockStart) {
                    int last = escapeBlockStart(t, i, to);
                    if (last >= 0) {
                        i = last;
                        lineEmpty = false;
                        blockStart = false;
                        continue;
                    }
                }

                // "[text]" is plain text until "(", "[" or ":" comes right after it
                if (bracket == len - 1 && (c == '(' || c == '[' || c == ':')) {
                    buf[len - 1] = '\\';
                    buf[len++] = ']';
                }

                if (SPECIAL[c]) {
                    escape(t, i, to, c);
                    lineEmpty = false;
                    blockStart = false;
                    continue;
                }
            }

            buf[len++] = c;
            lineEmpty = false;
            blockStart = false;
        }
    }

    /** Writes one of the SPECIAL chars, with a backslash where it would not be plain text. */
    private void escape(String t, int i, int to, char c) {
        char next = i + 1 < to ? t.charAt(i + 1) : '\0'; // '\0': not known, the text goes on in another tag
        char previous = len > 0 ? buf[len - 1] : '\n';
        boolean escape;

        switch (c) {
            case '\\':
                // a backslash is plain text unless it stands before something it could escape
                escape = next == '\0' || (next < 128 && (isNetPunctuation(next) || isNetSymbol(next)));
                break;

            case '*':
                // emphasis needs a "*" that touches a word: "2 * 3" is plain text
                escape = lineEmpty || previous != ' ' || next == '\0' || !isSpace(next);
                break;

            case '_':
                // inside a word "_" is plain text: snake_case
                escape = !Character.isLetterOrDigit(previous) || !Character.isLetterOrDigit(next);
                break;

            case '[':
                // in a list item "[ ]" and "[x]" would be read as the checkbox of a task
                escape = linkDepth > 0 || (prefixCount > 0 && isTaskBox(t, i, to));
                break;

            case ']':
                escape = linkDepth > 0;
                if (!escape) bracket = len;
                break;

            case '<':
                // a tag or an autolink: "2 < 3" is plain text
                escape = next == '\0' || (next >= 'a' && next <= 'z') || (next >= 'A' && next <= 'Z')
                    || next == '/' || next == '!' || next == '?';
                break;

            case '&':
                escape = isReference(t, i, to);
                break;

            case '|':
                escape = cellDepth > 0;
                break;

            case '~':
                // strikethrough is "~~": "~5 minutes" is plain text
                escape = next == '~' || previous == '~';
                break;

            default: // '`'
                escape = true;
                break;
        }

        if (escape) buf[len++] = '\\';
        buf[len++] = c;
    }

    /**
     * The first char of a block: what would start a heading, a list, a quote, a rule or a table there gets a backslash.
     * Returns the index of the last char written when more than the backslash was written, otherwise -1.
     */
    private int escapeBlockStart(String t, int i, int to) {
        char c = t.charAt(i);
        char next = i + 1 < to ? t.charAt(i + 1) : '\0';

        switch (c) {
            case '#': {
                // "# heading": up to six '#' and a space
                int end = i + 1;
                while (end < to && t.charAt(end) == '#') end++;
                if (end - i <= 6 && (end == to || isSpace(t.charAt(end)))) buf[len++] = '\\';
                break;
            }

            case '>':
                buf[len++] = '\\';
                break;

            case '+':
                if (next == '\0' || isSpace(next)) buf[len++] = '\\';
                break;

            case '-':
                if (next == '\0' || isSpace(next) || isRuleLine(t, i, to)) buf[len++] = '\\';
                break;

            case '=':
            case '|':
            case ':':
                if (isRuleLine(t, i, to)) buf[len++] = '\\';
                break;

            default:
                if (c >= '0' && c <= '9') {
                    // "1. item", "1) item": up to nine digits
                    int end = i + 1;
                    while (end < to && end - i < 9 && t.charAt(end) >= '0' && t.charAt(end) <= '9') end++;
                    if (end < to && (t.charAt(end) == '.' || t.charAt(end) == ')') && (end + 1 == to || isSpace(t.charAt(end + 1)))) {
                        t.getChars(i, end, buf, len);
                        len += end - i;
                        buf[len++] = '\\';
                        buf[len++] = t.charAt(end);
                        return end;
                    }
                }
                break;
        }

        return -1;
    }

    /**
     * Whether the text from i on has only what a rule ("---"), a heading underline ("===") or the second line of a
     * table ("--- | ---") is made of.
     */
    private static boolean isRuleLine(String t, int i, int to) {
        for (; i < to; i++) {
            char c = t.charAt(i);
            if (c != '-' && c != '=' && c != '_' && c != '*' && c != '|' && c != ':' && c != ' ' && c != '\t') return false;
        }
        return true;
    }

    /** Whether the '[' at i starts "[ ]" or "[x]". */
    private static boolean isTaskBox(String t, int i, int to) {
        int end = i + 1;
        if (end < to && (t.charAt(end) == 'x' || t.charAt(end) == 'X')) {
            end++;
        } else {
            while (end < to && isSpace(t.charAt(end))) end++; // written as one space
            if (end == i + 1) return false;
        }
        return end < to && t.charAt(end) == ']';
    }

    /** Whether the '&amp;' at i starts what looks like a character reference: "&amp;copy;", "&amp;#169;". */
    private static boolean isReference(String t, int i, int to) {
        int start = i + 1;
        if (start < to && t.charAt(start) == '#') start++;

        int end = start;
        while (end < to && end - start < 32 && Chars.isAlnum(t.charAt(end))) end++;
        return end > start && end < to && t.charAt(end) == ';';
    }

    private static boolean isSpace(char c) {
        return c <= ' ' || Chars.isUnicodeSpace(c);
    }

    /** .NET char.IsPunctuation: the Unicode punctuation categories. */
    static boolean isNetPunctuation(char c) {
        switch (Character.getType(c)) {
            case Character.CONNECTOR_PUNCTUATION:
            case Character.DASH_PUNCTUATION:
            case Character.START_PUNCTUATION:
            case Character.END_PUNCTUATION:
            case Character.INITIAL_QUOTE_PUNCTUATION:
            case Character.FINAL_QUOTE_PUNCTUATION:
            case Character.OTHER_PUNCTUATION:
                return true;
            default:
                return false;
        }
    }

    /** .NET char.IsSymbol: the Unicode symbol categories. */
    static boolean isNetSymbol(char c) {
        switch (Character.getType(c)) {
            case Character.MATH_SYMBOL:
            case Character.CURRENCY_SYMBOL:
            case Character.MODIFIER_SYMBOL:
            case Character.OTHER_SYMBOL:
                return true;
            default:
                return false;
        }
    }

    /** A punctuation char for the rules of emphasis: Unicode punctuation and symbols (an emoji is one). */
    private static boolean isPunctuation(char c) {
        return isNetPunctuation(c) || isNetSymbol(c) || Character.isSurrogate(c);
    }

    // ----- tables: a table of data is written as a GitHub table, any other one as the blocks in its cells -----

    private void openTable(int index, HtmlNode node, boolean container) {
        if (inTable) return;

        setBreak(BLANK);
        if (!container) return;

        if (inHeading || cellDepth > 0 || !scanTable(index, node)) {
            push(node, BLOCK);
            return;
        }

        inTable = true;
        gap = true;
        push(node, TABLE);
    }

    private void closeTable() {
        if (tRowOpen) endRow();

        inTable = false;
        gap = false;
        clearCovered();
        setBreak(BLANK);
    }

    private void openRow(HtmlNode node, boolean container) {
        if (!inTable) {
            setBreak(BLANK);
            if (container) push(node, BLOCK);
            return;
        }

        if (cellDepth > 0) return;
        if (tRowOpen) endRow();
        beginRow(container ? node.end : tEnd);
    }

    private void openCell(HtmlNode node, boolean container) {
        if (!inTable) {
            setBreak(BLANK);
            if (container) push(node, BLOCK);
            return;
        }

        if (cellDepth > 0) {
            pendingSpace = true;
            return;
        }

        if (!tRowOpen) beginRow(tEnd); // a cell outside any <tr>

        int colspan = 1;
        int rowspan = 1;
        if (tSpans) {
            long spans = readSpans(node);
            colspan = (int) (spans >>> 32);
            rowspan = (int) spans;
        }

        // the columns a cell of a row above reaches down to
        int free = firstFree(tColumn);
        for (; tColumn < free; tColumn++) write("  |");

        write(' ');
        cellDepth = 1;
        gap = false;
        cellPrefixBase = prefixCount;
        lineEmpty = true;
        blockStart = false;
        pendingSpace = false;
        brk = NONE;

        if (container) push(node, TABLE_CELL, colspan, rowspan, 0);
        else closeCell(colspan, rowspan);
    }

    private void closeCell(int colspan, int rowspan) {
        if (wrapsOpened > 0) closeWrappers();
        pendingSpace = false;
        brk = NONE;
        breakDepth = Integer.MAX_VALUE;

        write(" |");
        for (int c = 1; c < colspan; c++) write("  |");

        if (rowspan > 1) cover(tColumn, colspan, rowspan);
        tColumn += colspan;

        cellDepth = 0;
        gap = true;
        lineEmpty = false;
    }

    /** &lt;caption&gt;: a paragraph before the table. */
    private boolean openCaption(HtmlNode node, boolean container) {
        if (!inTable) {
            setBreak(BLANK);
            if (container) push(node, BLOCK);
            return false;
        }

        if (!container) return false;
        if (cellDepth > 0 || tRowOpen || tRows > 0) return true; // no place for it after the rows

        gap = false;
        push(node, CAPTION);
        return false;
    }

    private void beginRow(int rowEnd) {
        if (tRows == 0 && !tHeaderRow) {
            // a Markdown table starts with a heading row: an empty one when the table has none
            startLine();
            writeCells(tColumns, "  |");
            newLine(false);
            writeCells(tColumns, " --- |");
            brk = LINE;
        }

        startLine();
        write('|');
        tRowOpen = true;
        tRowEnd = rowEnd;
        tColumn = 0;
        lineEmpty = false;
        blockStart = false;
    }

    private void endRow() {
        // every row has all the columns
        for (; tColumn < tColumns; tColumn++) write("  |");

        tRowOpen = false;
        uncoverRow(0);

        if (tRows == 0 && tHeaderRow) {
            newLine(false);
            writeCells(tColumns, " --- |");
        }

        tRows++;
        brk = LINE;
    }

    private void writeCells(int count, String cell) {
        ensure(1 + count * cell.length());
        buf[len++] = '|';
        for (int c = 0; c < count; c++) {
            cell.getChars(0, cell.length(), buf, len);
            len += cell.length();
        }
    }

    // ----- rowspan -----

    /** The first column from column on that no cell of a row above covers. */
    private int firstFree(int column) {
        while (column < coveredCount && covered[column] > 0) column++;
        return column;
    }

    /** A cell at column also takes the place of cells in the rows below. */
    private void cover(int column, int colspan, int rowspan) {
        int end = column + colspan;
        if (end > covered.length) covered = Arrays.copyOf(covered, Math.max(end, covered.length * 2));

        if (end > coveredCount) {
            Arrays.fill(covered, coveredCount, end, 0);
            coveredCount = end;
        }

        for (int c = column; c < end; c++) covered[c] = rowspan;
    }

    /**
     * Ends a row for the cells that reach down from it and from the rows above. Returns the width of the row:
     * width, or more if a cell from above covers a column further to the right.
     */
    private int uncoverRow(int width) {
        for (int c = 0; c < coveredCount; c++) {
            if (covered[c] <= 0) continue;

            if (c >= width) width = c + 1;
            covered[c]--;
        }
        return width;
    }

    private void clearCovered() {
        Arrays.fill(covered, 0, coveredCount, 0);
        coveredCount = 0;
    }

    /** colspan in the high half, rowspan in the low half. */
    private long readSpans(HtmlNode node) {
        int colspan = 1;
        int rowspan = 1;

        Attrs.Scanner scanner = new Attrs.Scanner(node);
        while (scanner.next()) {
            if (scanner.nameLength != 7 || scanner.valueStart < 0) continue;

            // the limits of the HTML standard
            if (nameIs(scanner, "colspan")) colspan = parseSpan(scanner.valueStart, scanner.valueLength, 1000);
            else if (nameIs(scanner, "rowspan")) rowspan = parseSpan(scanner.valueStart, scanner.valueLength, 65534);
        }
        return ((long) colspan << 32) | rowspan;
    }

    private int parseSpan(int start, int length, int max) {
        int end = start + length;
        int i = start;
        while (i < end && Chars.isUnicodeSpace(source.charAt(i))) i++;

        int span = 0;
        for (; i < end; i++) {
            char c = source.charAt(i);
            if (c < '0' || c > '9') break;
            span = span * 10 + (c - '0');
            if (span > max) return max;
        }
        return span == 0 ? 1 : span;
    }

    // ----- what kind of table -----

    private static final class TableScan {
        int rows;
        int columns;
        int cells;
        int column;
        int rowEnd;
        int rowCells;
        boolean rowOpen;
        boolean rowInHead;
        boolean rowAllHeadings;
        boolean headerRow;
        boolean blocks;
        boolean spans;
    }

    /**
     * Reads the table once before it is written: how many columns it has, whether its first row is a heading row,
     * and whether it is a table of data at all. Returns false for a table that is written as plain blocks:
     * one with a table inside or with a single column (a page layout), one row of blocks, {@code role="presentation"}.
     * The rows and cells are counted exactly as they are written afterwards.
     */
    private boolean scanTable(int index, HtmlNode table) {
        HtmlNode[] data = this.data;
        int count = data.length;
        int end = table.end;
        int cellEnd = -1;
        TableScan scan = new TableScan();
        int thead = Tag.THEAD.ordinal();
        int th = Tag.TH.ordinal();

        for (int j = index + 1; j < count; j++) {
            HtmlNode node = data[j];
            if (node.start > end) break;

            int key = node.key;
            if (key < 0) continue;

            int kind = KINDS[key];
            if (kind == INLINE) continue;

            if (scan.rowOpen && node.start > scan.rowEnd && node.start > cellEnd && !endScanRow(scan)) {
                clearCovered();
                return false;
            }

            switch (kind) {
                case TABLE:
                    clearCovered();
                    return false;

                case SKIP:
                    while (j + 1 < count && data[j + 1].start <= node.end) j++;
                    break;

                case TABLE_ROW:
                    if (node.start < cellEnd) break;
                    if (scan.rowOpen && !endScanRow(scan)) {
                        clearCovered();
                        return false;
                    }

                    beginScanRow(scan, node.innerStart > 0 && node.innerEnd > 0 ? node.end : end);
                    scan.rowInHead = node.parentIndex >= 0 && data[node.parentIndex].key == thead;
                    break;

                case TABLE_CELL: {
                    if (node.start < cellEnd) break;
                    if (!scan.rowOpen) beginScanRow(scan, end);

                    int colspan = 1;
                    int rowspan = 1;
                    if (Chars.indexFold(source, "span", node.start, Attrs.openTagEnd(node)) >= 0) {
                        long spans = readSpans(node);
                        colspan = (int) (spans >>> 32);
                        rowspan = (int) spans;
                        if (colspan > 1 || rowspan > 1) scan.spans = true;
                    }

                    scan.column = firstFree(scan.column);
                    if (rowspan > 1) cover(scan.column, colspan, rowspan);
                    scan.column += colspan;

                    scan.cells++;
                    scan.rowCells++;
                    if (key != th) scan.rowAllHeadings = false;
                    cellEnd = node.end;
                    break;
                }

                case BLOCK:
                case HEADING:
                case PRE:
                case HR:
                case LIST:
                case ORDERED_LIST:
                case LIST_ITEM:
                case BLOCKQUOTE:
                case TERM:
                case DEFINITION:
                    if (node.start < cellEnd) scan.blocks = true;
                    break;

                default:
                    break;
            }
        }

        boolean fits = !scan.rowOpen || endScanRow(scan);
        clearCovered();

        if (!fits || scan.columns < 2 || (scan.rows == 1 && !scan.headerRow && scan.blocks)) return false;

        String role = Chars.trimSpace(attribute(table, "role"));
        if (role.equalsIgnoreCase("presentation") || role.equalsIgnoreCase("none")) return false;

        padBudget -= paddingCost(scan);

        tEnd = end;
        tColumns = scan.columns;
        tRows = 0;
        tColumn = 0;
        tRowEnd = 0;
        tRowOpen = false;
        tHeaderRow = scan.headerRow;
        tSpans = scan.spans;
        return true;
    }

    private static void beginScanRow(TableScan scan, int rowEnd) {
        scan.rowOpen = true;
        scan.rowEnd = rowEnd;
        scan.column = 0;
        scan.rowCells = 0;
        scan.rowInHead = false;
        scan.rowAllHeadings = true;
    }

    /**
     * Ends a row of the scan. False when the table already needs more padding than the page may get: the empty cells
     * only grow from row to row, so it is written as blocks, and the scan stops here. Ending a row costs as many
     * steps as the row is wide, which is never more than its cells and empty cells: stopping at the budget keeps
     * the scan linear.
     */
    private boolean endScanRow(TableScan scan) {
        int width = uncoverRow(scan.column);
        if (width > scan.columns) scan.columns = width;

        // the heading row: the row of a <thead>, or a first row of <th> only
        if (scan.rows == 0) scan.headerRow = scan.rowInHead || (scan.rowCells > 0 && scan.rowAllHeadings);

        scan.rows++;
        scan.rowOpen = false;
        return paddingCost(scan) <= padBudget;
    }

    /** The chars the empty cells of the table and its delimiter row add to the Markdown. */
    private static long paddingCost(TableScan scan) {
        long empty = (long) scan.rows * scan.columns - scan.cells;
        return empty * 3 + scan.columns * 12L;
    }
}
