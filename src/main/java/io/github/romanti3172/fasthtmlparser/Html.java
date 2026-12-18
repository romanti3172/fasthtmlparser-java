package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.List;

/** Helpers for HTML fragments and lists of tags. */
public final class Html {
    private Html() {
    }

    /** The visible text of an HTML fragment, as {@link HtmlNode#text()} gives it for a tag's content. */
    public static String toText(String html) {
        return Text.clearTags(html);
    }

    /** The text of an HTML fragment with the visible line structure kept, as {@link HtmlNode#textLineBreaks()}. */
    public static String toTextLineBreaks(String html) {
        return TextLines.clearTagsLineBreaks(html);
    }

    /**
     * Converts HTML to Markdown: headings, lists, links, images, tables, code blocks, quotes and emphasis; see
     * {@link HtmlDocument#markdown()}. Null for null or empty input. To make the links absolute, parse the page with
     * its URL and convert the document: {@code HtmlDocument.parse(html, url).markdown()}.
     */
    public static String toMarkdown(String html) {
        return toMarkdown(html, null);
    }

    /** {@link #toMarkdown(String)} with options. */
    public static String toMarkdown(String html, MarkdownOptions options) {
        return html == null || html.isEmpty() ? null : HtmlDocument.parse(html).markdown(options);
    }

    /**
     * Untrusted HTML made safe to put in a page: only the allowed tags, attributes, URL schemes and CSS properties
     * are kept; see {@link HtmlDocument#sanitize()} and {@link SanitizeOptions}. Null for null input, "" for "". To
     * make relative links absolute, parse the page with its URL and sanitize the document:
     * {@code HtmlDocument.parse(html, url).sanitize()}.
     */
    public static String sanitize(String html) {
        return sanitize(html, null);
    }

    /** {@link #sanitize(String)} with options. */
    public static String sanitize(String html, SanitizeOptions options) {
        return html == null ? null : html.isEmpty() ? "" : HtmlDocument.parse(html).sanitize(options);
    }

    /**
     * The JSON-LD of a page given as HTML, with the page URL for absolute addresses (null or "" for none):
     * {@code HtmlDocument.parse(html, url).jsonLd()}. {@link StructuredData#EMPTY} for null or "".
     */
    public static StructuredData jsonLd(String html, String url) {
        return html == null || html.isEmpty() ? StructuredData.EMPTY : HtmlDocument.parse(html, url).jsonLd();
    }

    /**
     * The article of a page given as HTML, with the page URL for absolute links and images (null or "" for none):
     * {@code HtmlDocument.parse(html, url).article()}, see {@link HtmlDocument#article()}. Null for null or "" and for
     * a page in which no text was found.
     */
    public static ReadableArticle article(String html, String url) {
        return html == null || html.isEmpty() ? null : HtmlDocument.parse(html, url).article();
    }

    /** {@link HtmlDocument#isProbablyReadable()} of a page given as HTML; false for null or "". */
    public static boolean isProbablyReadable(String html) {
        return html != null && !html.isEmpty() && HtmlDocument.parse(html).isProbablyReadable();
    }

    /** {@link HtmlDocument#isProbablyReadable(int, double)} of a page given as HTML; false for null or "". */
    public static boolean isProbablyReadable(String html, int minContentLength, double minScore) {
        return html != null && !html.isEmpty() && HtmlDocument.parse(html).isProbablyReadable(minContentLength, minScore);
    }

    /** Decodes the HTML character references in text ({@code &amp;amp;}, {@code &amp;#169;}, ...); CR LF and a lone CR become LF. */
    public static String decode(String text) {
        return Decode.decode(text, false);
    }

    /** The tags of the list at the level of the first one (the outermost tags of a findAll result). */
    public static List<HtmlNode> firstLevel(List<HtmlNode> nodes) {
        return level(nodes, null);
    }

    /** The tags of the list with the name, at the level of the first tag of the list. */
    public static List<HtmlNode> firstLevelByName(List<HtmlNode> nodes, Tag name) {
        return level(nodes, Query.by(name));
    }

    /** The tags of the list with the name, at the level of the first tag of the list. */
    public static List<HtmlNode> firstLevelByName(List<HtmlNode> nodes, String name) {
        return level(nodes, Query.by(name));
    }

    /** The tags of the list with the name and the class, at the level of the first tag of the list. */
    public static List<HtmlNode> firstLevelByNameClass(List<HtmlNode> nodes, Tag name, String cls) {
        return level(nodes, Query.by(name).hasClass(cls));
    }

    /** The tags of the list with the name and the class, at the level of the first tag of the list. */
    public static List<HtmlNode> firstLevelByNameClass(List<HtmlNode> nodes, String name, String cls) {
        return level(nodes, Query.by(name).hasClass(cls));
    }

    private static List<HtmlNode> level(List<HtmlNode> nodes, Query q) {
        List<HtmlNode> out = new ArrayList<>();
        if (nodes.isEmpty()) return out;
        int depth = nodes.get(0).depth();
        for (HtmlNode n : nodes) if (n.depth() == depth && (q == null || q.matches(n))) out.add(n);
        return out;
    }
}
