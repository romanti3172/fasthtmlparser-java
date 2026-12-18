package io.github.romanti3172.fasthtmlparser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * A parsed HTML or XML page: a flat list of tags in document order. Each tag holds only positions in the source; text,
 * attributes and entities are read lazily, when they are asked for, and the values are substrings of the page.
 * Documents are read-only and can be shared between threads.
 *
 * <pre>{@code
 * HtmlDocument doc = HtmlDocument.parse(html, "https://example.com/catalog/");
 * for (HtmlNode pod : doc.css("article.product_pod")) {
 *     String title = pod.cssFirst("h3 a").attr("title");
 *     String price = pod.findByNameClass(Tag.P, "price_color").text();
 * }
 * doc.xpathValue("//dt[.='Price']/following-sibling::dd[1]");
 * }</pre>
 */
public final class HtmlDocument implements Iterable<HtmlNode> {
    private final String source;
    private final String url;
    final HtmlNode[] nodes;
    // 0: not looked up, 1: no pre, listing or plaintext in the page, 2: there is one (see hasPre). A race only
    // computes the same answer twice.
    private volatile int hasPre;
    private final List<HtmlNode> nodeList;
    /** the page URL parsed once, for resolving relative links */
    final Links.Url base;
    /** sibling links and positions, built by the first selector that needs them */
    volatile CssQuery.Tree cssTree;

    private HtmlDocument(String source, String url) {
        this.source = source;
        this.url = url;
        this.base = url.isEmpty() ? null : Links.absoluteUrl(url);
        this.nodes = Parser.parseTags(this, source);
        this.nodeList = Collections.unmodifiableList(Arrays.asList(nodes));
    }

    /** Parses an HTML or XML page. */
    public static HtmlDocument parse(String html) {
        return new HtmlDocument(html, "");
    }

    /**
     * Parses an HTML or XML page with its URL: relative links ({@link HtmlNode#href()}, {@link HtmlNode#src()})
     * are resolved against it.
     */
    public static HtmlDocument parse(String html, String url) {
        return new HtmlDocument(html, url == null ? "" : url);
    }

    /** Parses a page given as UTF-8 bytes (a leading byte order mark is skipped). */
    public static HtmlDocument parse(byte[] utf8) {
        return parse(utf8, "");
    }

    /** Parses a page given as UTF-8 bytes, with its URL for resolving relative links. */
    public static HtmlDocument parse(byte[] utf8, String url) {
        int skip = utf8.length >= 3 && (utf8[0] & 0xff) == 0xef && (utf8[1] & 0xff) == 0xbb && (utf8[2] & 0xff) == 0xbf ? 3 : 0;
        return parse(new String(utf8, skip, utf8.length - skip, StandardCharsets.UTF_8), url);
    }

    /** The page source. */
    public String source() {
        return source;
    }

    /** The page URL given to {@code parse}, or "". */
    public String url() {
        return url;
    }

    /** Every tag (comments included) in document order, as a read-only list. */
    public List<HtmlNode> nodes() {
        return nodeList;
    }

    /** The number of tags (comments included). */
    /** Whether the page has a pre, listing or plaintext, looked up once: most pages have none, and then text() does
     * not look for one around each tag. */
    boolean hasPre() {
        int v = hasPre;
        if (v == 0) {
            v = 1;
            for (HtmlNode n : nodes) {
                if (n.key == Tag.PRE.ordinal() || n.key == Tag.LISTING.ordinal() || n.key == Tag.PLAINTEXT.ordinal()) {
                    v = 2;
                    break;
                }
            }
            hasPre = v;
        }
        return v == 2;
    }

    public int size() {
        return nodes.length;
    }

    /** The tag at index i in document order, or null when there is none. */
    public HtmlNode node(int i) {
        return i >= 0 && i < nodes.length ? nodes[i] : null;
    }

    @Override
    public Iterator<HtmlNode> iterator() {
        return nodeList.iterator();
    }

    // ----- search -----

    /** The first tag in the document that matches the query, or null. */
    public HtmlNode find(Query q) {
        return find(nodes, 0, source.length(), q);
    }

    /** All tags in the document that match the query. */
    public List<HtmlNode> findAll(Query q) {
        return findAll(nodes, 0, source.length(), q);
    }

    /** The tags that match a CSS selector (as querySelectorAll). Throws {@link CssSelectorException} on an invalid selector. */
    public List<HtmlNode> css(String selector) {
        return CssQuery.cached(selector).all(this);
    }

    /** The first tag that matches a CSS selector, or null. */
    public HtmlNode cssFirst(String selector) {
        return CssQuery.cached(selector).first(this);
    }

    /**
     * The tags an XPath expression selects. Throws {@link XPathException} on an invalid expression or one that gives
     * a number, string or boolean (use {@link #xpathValue(String)}).
     */
    public List<HtmlNode> xpath(String expression) {
        return XPathQuery.cached(expression).nodes(this);
    }

    /** The first tag an XPath expression selects, or null. */
    public HtmlNode xpathFirst(String expression) {
        List<HtmlNode> list = xpath(expression);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * The values an XPath expression selects: decoded attributes, text(), visible text of tags, or the result of
     * count(), string(), ... as one value.
     */
    public List<String> xpathValues(String expression) {
        return XPathQuery.cached(expression).values(this);
    }

    /** The first value an XPath expression selects, or "". */
    public String xpathValue(String expression) {
        String v = XPathQuery.cached(expression).value(this);
        return v == null ? "" : v;
    }

    static HtmlNode find(HtmlNode[] nodes, int first, int end, Query q) {
        for (int i = first; i < nodes.length; i++) {
            HtmlNode n = nodes[i];
            if (n.end > end) break;
            if (q.matches(n)) return n;
        }
        return null;
    }

    static List<HtmlNode> findAll(HtmlNode[] nodes, int first, int end, Query q) {
        List<HtmlNode> out = new ArrayList<>();
        for (int i = first; i < nodes.length; i++) {
            HtmlNode n = nodes[i];
            if (n.end > end) break;
            if (q.matches(n)) out.add(n);
        }
        return out;
    }

    /** All forms of the document, in document order. */
    public List<HtmlForm> forms() {
        return HtmlForm.toForms(findAll(Query.by(Tag.FORM)));
    }

    /**
     * The whole page as Markdown: headings, lists, links, images, tables, code blocks, quotes and emphasis
     * (CommonMark with the GitHub tables, strikethrough and task lists).
     * <ul>
     * <li>Only what a browser shows is text: head, script, style, noscript, template, comments, svg and form controls
     * are left out.</li>
     * <li>Whitespace is collapsed as a browser collapses it; lines end with LF, and the result has no line break at
     * its start or end.</li>
     * <li>Text is escaped only where Markdown would read it as its own: {@code snake_case}, {@code 2 * 3} and
     * {@code [1]} stay as they are, {@code *text*} or a line that starts with {@code #} or {@code 1.} get a backslash.</li>
     * <li>Links and images are absolute when the page was parsed with its URL, as {@link HtmlNode#href()} gives them;
     * a link without an address, with {@code #} or with a script is written as its text.</li>
     * <li>A table of data is written as a table ({@code colspan} and {@code rowspan} as empty cells, an empty heading
     * row when it has none); a table used for the layout of a page as the blocks in its cells.</li>
     * </ul>
     * The conversion reads the tags as the parser recorded them and makes no object per tag; its time grows linearly
     * with the size of the page on any markup.
     */
    public String markdown() {
        return Markdown.convert(this, MarkdownOptions.DEFAULT);
    }

    /** {@link #markdown()} with options: {@code doc.markdown(new MarkdownOptions().links(false).images(false))}. */
    public String markdown(MarkdownOptions options) {
        return Markdown.convert(this, options);
    }

    /**
     * The page made safe to put in another page (comments, posts, e-mails, scraped content): only the allowed tags,
     * attributes, URL schemes and CSS properties are kept, see {@link SanitizeOptions}.
     * <ul>
     * <li>The result is written anew, never copied: kept tags by their lower-case names with their kept attributes in
     * double quotes, text and attribute values decoded and escaped, every opened element closed. Comments, end tags
     * without a start and broken markup give nothing.</li>
     * <li>Scripts, event handlers ({@code on*}), {@code javascript:} and other URLs with a scheme that is not allowed,
     * CSS with {@code url()} or {@code expression()}, {@code svg}, {@code math}, {@code style}, {@code template} and
     * the other tags whose content a browser does not read as HTML are never written.</li>
     * <li>A tag that is not allowed is left out and its text stays; script, style, form controls, frames, media and
     * the like are left out with their content ({@link SanitizeOptions#removedWithContent()}).</li>
     * <li>With a page URL ({@code HtmlDocument.parse(html, url)}) relative links and images are made absolute.</li>
     * </ul>
     * One pass over the tags as the parser recorded them; the time grows linearly with the size of the HTML.
     */
    public String sanitize() {
        return Sanitizer.sanitize(this, null);
    }

    /** {@link #sanitize()} with options: {@code doc.sanitize(new SanitizeOptions().linkRel("nofollow noopener"))}. */
    public String sanitize(SanitizeOptions options) {
        return Sanitizer.sanitize(this, options);
    }

    /**
     * The JSON-LD of the page: the items of its {@code <script type="application/ld+json">} blocks (the products,
     * offers, breadcrumbs, articles, organizations... it describes for search engines), with the blocks that could
     * not be read in {@link StructuredData#errors()}. Parse the page with its URL to get absolute addresses from
     * {@link StructuredItem#getUrl}.
     * <pre>{@code
     * StructuredData data = HtmlDocument.parse(html, "https://shop.example.com/p/1").jsonLd();
     * for (StructuredItem product : data.findAll("Product")) {
     *     StructuredItem offer = product.getItem("offers");
     *     System.out.println(product.getString("name") + ": " + offer.getDecimal("price") + " " + offer.getString("priceCurrency"));
     * }
     * }</pre>
     * Each source of structured data has a call of its own that gives only its items, all in one form
     * ({@link StructuredItem}); microdata and Open Graph will come as calls next to this one.
     */
    public StructuredData jsonLd() {
        return JsonLdReader.read(this);
    }

    /**
     * The main content of the page by the method of Mozilla's Readability (the reader view of Firefox): the article
     * without the menus, sidebars, comments, ads and footers around it, with its title, author, date, excerpt, site
     * and image (from JSON-LD, the meta tags, or the page itself). Null for a page in which no text was found.
     * <pre>{@code
     * HtmlDocument doc = HtmlDocument.parse(html, "https://example.com/news/1");
     * ReadableArticle article = doc.isProbablyReadable() ? doc.article() : null;
     * if (article != null) {
     *     System.out.println(article.title() + " by " + article.byline() + ", " + article.publishedTime());
     *     Files.writeString(Path.of("article.md"), article.markdown());
     * }
     * }</pre>
     * The page is not changed: the parts that are not the article are marked in the tag list, its text is counted in
     * one pass, and the article is written as clean HTML by the sanitizer ({@link ReadableArticle#content()}), from
     * which {@link ReadableArticle#markdown()} and {@link ReadableArticle#textContent()} are made. Parse the page with
     * its URL to get absolute links and images.
     */
    public ReadableArticle article() {
        return ArticleExtractor.extract(this);
    }

    /**
     * A quick test of whether the page has an article to take: enough paragraphs of text that are shown and are not in
     * parts that look like sidebars or comments (Readability's isProbablyReaderable), with a paragraph of 140 chars and
     * a score of 20. Much faster than {@link #article()}: use it to pass over lists, search results and other pages
     * without an article.
     */
    public boolean isProbablyReadable() {
        return ArticleExtractor.isProbablyReadable(this, 140, 20);
    }

    /**
     * {@link #isProbablyReadable()} with its limits: a paragraph counts when it has at least minContentLength chars of
     * text, and the page is readable when the paragraphs give more than minScore; each one gives the square root of
     * its length less minContentLength.
     */
    public boolean isProbablyReadable(int minContentLength, double minScore) {
        return ArticleExtractor.isProbablyReadable(this, minContentLength, minScore);
    }

    // What a plain relative link is put after to make it absolute: "https://example.com" for "/a/b" and
    // "https://example.com/dir/" for "a/b" (null when that does not hold). Made once per document, by resolving two
    // links in the usual way; a race only makes the same strings twice.
    private volatile String[] pagePrefixes;

    /** {site, folder} for links that are a plain path (see Markdown.resolveUrl); only for a page with a URL. */
    String[] pagePrefixes() {
        String[] p = pagePrefixes;
        if (p == null) {
            p = new String[] {pagePrefix("/x"), pagePrefix("x")};
            pagePrefixes = p;
        }
        return p;
    }

    private String pagePrefix(String link) {
        String resolved = Links.correctLink(link, url, base);
        return resolved.endsWith(link) ? resolved.substring(0, resolved.length() - link.length()) : null;
    }

    // <shortcuts document>
    // Generated by tools/Gen.java; do not edit by hand.

    /** Returns the first tag with the id in the document, or null. */
    public HtmlNode findById(String id) {
        if (id.isEmpty()) return null;
        return find(Query.any().id(id));
    }

    /** Returns the first tag with the name in the document, or null. */
    public HtmlNode findByName(Tag name) {
        return find(Query.by(name));
    }

    /** Returns the first tag with the name in the document, or null. */
    public HtmlNode findByName(String name) {
        return find(Query.by(name));
    }

    /** Returns the first tag with the name and the inner HTML in the document, or null. */
    public HtmlNode findByNameBody(Tag name, String body) {
        return find(Query.by(name).body(body));
    }

    /** Returns the first tag with the name and the inner HTML in the document, or null. */
    public HtmlNode findByNameBody(String name, String body) {
        return find(Query.by(name).body(body));
    }

    /** Returns the first tag with the name and the decoded attribute value in the document, or null. */
    public HtmlNode findByNameAttribute(Tag name, String attribute, String value) {
        return find(Query.by(name).attr(attribute, value));
    }

    /** Returns the first tag with the name and the decoded attribute value in the document, or null. */
    public HtmlNode findByNameAttribute(String name, String attribute, String value) {
        return find(Query.by(name).attr(attribute, value));
    }

    /** Returns the first tag with the name and the class in the document, or null. */
    public HtmlNode findByNameClass(Tag name, String cls) {
        return find(Query.by(name).hasClass(cls));
    }

    /** Returns the first tag with the name and the class in the document, or null. */
    public HtmlNode findByNameClass(String name, String cls) {
        return find(Query.by(name).hasClass(cls));
    }

    /** Returns the first tag with the name, the class and the inner HTML in the document, or null. */
    public HtmlNode findByNameClassBody(Tag name, String cls, String body) {
        return find(Query.by(name).hasClass(cls).body(body));
    }

    /** Returns the first tag with the name, the class and the inner HTML in the document, or null. */
    public HtmlNode findByNameClassBody(String name, String cls, String body) {
        return find(Query.by(name).hasClass(cls).body(body));
    }

    /** Returns the first tag with the name, and the class and visible text when they are not empty in the document, or null. */
    public HtmlNode findByNameClassText(Tag name, String cls, String text) {
        return find(Query.optText(Query.optClass(Query.by(name), cls), text));
    }

    /** Returns the first tag with the name, and the class and visible text when they are not empty in the document, or null. */
    public HtmlNode findByNameClassText(String name, String cls, String text) {
        return find(Query.optText(Query.optClass(Query.by(name), cls), text));
    }

    /** Returns the first tag with the name, and the id and visible text when they are not empty in the document, or null. */
    public HtmlNode findByNameIdText(Tag name, String id, String text) {
        return find(Query.optText(Query.optId(Query.by(name), id), text));
    }

    /** Returns the first tag with the name, and the id and visible text when they are not empty in the document, or null. */
    public HtmlNode findByNameIdText(String name, String id, String text) {
        return find(Query.optText(Query.optId(Query.by(name), id), text));
    }

    /** Returns the first tag with the name and the visible text in the document, or null. */
    public HtmlNode findByNameText(Tag name, String text) {
        return find(Query.by(name).text(text));
    }

    /** Returns the first tag with the name and the visible text in the document, or null. */
    public HtmlNode findByNameText(String name, String text) {
        return find(Query.by(name).text(text));
    }

    /** Returns the first tag with the name and the id in the document, or null. */
    public HtmlNode findByNameId(Tag name, String id) {
        return find(Query.by(name).id(id));
    }

    /** Returns the first tag with the name and the id in the document, or null. */
    public HtmlNode findByNameId(String name, String id) {
        return find(Query.by(name).id(id));
    }

    /** Returns the first tag with the name whose id starts with the prefix in the document, or null. */
    public HtmlNode findByNameIdStartsWith(Tag name, String idPrefix) {
        return find(Query.by(name).idStartsWith(idPrefix));
    }

    /** Returns the first tag with the name whose id starts with the prefix in the document, or null. */
    public HtmlNode findByNameIdStartsWith(String name, String idPrefix) {
        return find(Query.by(name).idStartsWith(idPrefix));
    }

    /** Returns the first tag with the name whose inner HTML starts with the prefix in the document, or null. */
    public HtmlNode findByNameBodyStartsWith(Tag name, String bodyPrefix) {
        return find(Query.by(name).bodyStartsWith(bodyPrefix));
    }

    /** Returns the first tag with the name whose inner HTML starts with the prefix in the document, or null. */
    public HtmlNode findByNameBodyStartsWith(String name, String bodyPrefix) {
        return find(Query.by(name).bodyStartsWith(bodyPrefix));
    }

    /** Returns the first tag with the name whose visible text starts with the prefix in the document, or null. */
    public HtmlNode findByNameTextStartsWith(Tag name, String textPrefix) {
        if (textPrefix.isEmpty()) return null;
        return find(Query.by(name).textStartsWith(textPrefix));
    }

    /** Returns the first tag with the name whose visible text starts with the prefix in the document, or null. */
    public HtmlNode findByNameTextStartsWith(String name, String textPrefix) {
        if (textPrefix.isEmpty()) return null;
        return find(Query.by(name).textStartsWith(textPrefix));
    }

    /** Returns the first tag with the name and the class whose visible text starts with the prefix in the document, or null. */
    public HtmlNode findByNameClassTextStartsWith(Tag name, String cls, String textPrefix) {
        if (textPrefix.isEmpty()) return null;
        return find(Query.by(name).hasClass(cls).textStartsWith(textPrefix));
    }

    /** Returns the first tag with the name and the class whose visible text starts with the prefix in the document, or null. */
    public HtmlNode findByNameClassTextStartsWith(String name, String cls, String textPrefix) {
        if (textPrefix.isEmpty()) return null;
        return find(Query.by(name).hasClass(cls).textStartsWith(textPrefix));
    }

    /** Returns the first tag with the name and the itemprop in the document, or null. */
    public HtmlNode findByNameItemprop(Tag name, String itemprop) {
        return find(Query.by(name).attr(Attr.ITEMPROP, itemprop));
    }

    /** Returns the first tag with the name and the itemprop in the document, or null. */
    public HtmlNode findByNameItemprop(String name, String itemprop) {
        return find(Query.by(name).attr(Attr.ITEMPROP, itemprop));
    }

    /** Returns all tags with the name in the document. */
    public List<HtmlNode> findAllByName(Tag name) {
        return findAll(Query.by(name));
    }

    /** Returns all tags with the name in the document. */
    public List<HtmlNode> findAllByName(String name) {
        return findAll(Query.by(name));
    }

    /** Returns all tags with the name and the decoded attribute value in the document. */
    public List<HtmlNode> findAllByNameAttribute(Tag name, String attribute, String value) {
        return findAll(Query.by(name).attr(attribute, value));
    }

    /** Returns all tags with the name and the decoded attribute value in the document. */
    public List<HtmlNode> findAllByNameAttribute(String name, String attribute, String value) {
        return findAll(Query.by(name).attr(attribute, value));
    }

    /** Returns all tags with the name and the class in the document. */
    public List<HtmlNode> findAllByNameClass(Tag name, String cls) {
        return findAll(Query.by(name).hasClass(cls));
    }

    /** Returns all tags with the name and the class in the document. */
    public List<HtmlNode> findAllByNameClass(String name, String cls) {
        return findAll(Query.by(name).hasClass(cls));
    }

    /** Returns all tags with the name and the id in the document. */
    public List<HtmlNode> findAllByNameId(Tag name, String id) {
        return findAll(Query.by(name).id(id));
    }

    /** Returns all tags with the name and the id in the document. */
    public List<HtmlNode> findAllByNameId(String name, String id) {
        return findAll(Query.by(name).id(id));
    }

    /** Returns all tags with the name whose id starts with the prefix in the document. */
    public List<HtmlNode> findAllByNameIdStartsWith(Tag name, String idPrefix) {
        return findAll(Query.by(name).idStartsWith(idPrefix));
    }

    /** Returns all tags with the name whose id starts with the prefix in the document. */
    public List<HtmlNode> findAllByNameIdStartsWith(String name, String idPrefix) {
        return findAll(Query.by(name).idStartsWith(idPrefix));
    }

    /** Returns all tags with the name and the itemprop in the document. */
    public List<HtmlNode> findAllByNameItemprop(Tag name, String itemprop) {
        return findAll(Query.by(name).attr(Attr.ITEMPROP, itemprop));
    }

    /** Returns all tags with the name and the itemprop in the document. */
    public List<HtmlNode> findAllByNameItemprop(String name, String itemprop) {
        return findAll(Query.by(name).attr(Attr.ITEMPROP, itemprop));
    }

    /** Returns all tags with the name whose inner HTML starts with the prefix in the document. */
    public List<HtmlNode> findAllByNameBodyStartsWith(Tag name, String bodyPrefix) {
        return findAll(Query.by(name).bodyStartsWith(bodyPrefix));
    }

    /** Returns all tags with the name whose inner HTML starts with the prefix in the document. */
    public List<HtmlNode> findAllByNameBodyStartsWith(String name, String bodyPrefix) {
        return findAll(Query.by(name).bodyStartsWith(bodyPrefix));
    }
    // </shortcuts document>
}
