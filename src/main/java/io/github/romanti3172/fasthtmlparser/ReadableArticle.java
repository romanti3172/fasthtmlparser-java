package io.github.romanti3172.fasthtmlparser;

/**
 * The main content of a page, as {@link HtmlDocument#article()} found it: the text of the article without the menus,
 * sidebars, comments, ads and footers around it, and what the page says about it (title, author, date, site, image).
 * <pre>{@code
 * ReadableArticle article = HtmlDocument.parse(html, url).article();
 * if (article != null) {
 *     System.out.println(article.title());
 *     System.out.println(article.markdown());   // the article for a language model
 * }
 * }</pre>
 */
public final class ReadableArticle {
    private final String content;
    private final String pageUrl;
    private volatile String text;
    private volatile String markdown;

    final String title;
    final String byline;
    final String excerpt;
    final String siteName;
    final String publishedTime;
    final String image;
    final String language;

    ReadableArticle(String content, String pageUrl, String title, String byline, String excerpt, String siteName,
        String publishedTime, String image, String language) {
        this.content = content;
        this.pageUrl = pageUrl;
        this.title = title;
        this.byline = byline;
        this.excerpt = excerpt;
        this.siteName = siteName;
        this.publishedTime = publishedTime;
        this.image = image;
        this.language = language;
    }

    /**
     * The title: from the page's metadata (JSON-LD, Open Graph, Twitter, Dublin Core), otherwise its
     * {@code <title>} without the site name, or its only {@code <h1>}. Null when the page has none.
     */
    public String title() {
        return title;
    }

    /** The author: from the metadata, otherwise from a byline in the page ("By John Smith"). Null when not found. */
    public String byline() {
        return byline;
    }

    /** A short description: from the metadata, otherwise the first paragraph of the article. */
    public String excerpt() {
        return excerpt;
    }

    /** The name of the site ({@code og:site_name}, the publisher in JSON-LD). Null when not found. */
    public String siteName() {
        return siteName;
    }

    /**
     * The publication time as the page gives it ({@code datePublished}, {@code article:published_time}), usually
     * ISO 8601 ({@code java.time.OffsetDateTime.parse} reads most of them). Null when not found.
     */
    public String publishedTime() {
        return publishedTime;
    }

    /**
     * The main image ({@code og:image}, {@code twitter:image}, the image in JSON-LD), absolute when the page has a
     * URL; only an http or https address. Null when not found.
     */
    public String image() {
        return image;
    }

    /** The language of the page ({@code <html lang>}). Null when not given. */
    public String language() {
        return language;
    }

    /**
     * The article as clean HTML: paragraphs, headings, lists, tables, links, images, quotes and code, without
     * scripts, styles, classes, ids, forms and the parts that are not the article. Links and images are absolute
     * when the page has a URL. It is safe to show: it is written by the sanitizer ({@link HtmlDocument#sanitize()}).
     */
    public String content() {
        return content;
    }

    /** The text of the article, with its paragraphs and lines (lines end with "\n"). */
    public String textContent() {
        String t = text;
        if (t == null) text = t = Html.toTextLineBreaks(content);
        return t;
    }

    /** The article as Markdown: headings, lists, links, images, tables, code blocks and quotes. */
    public String markdown() {
        String m = markdown;
        if (m == null) markdown = m = HtmlDocument.parse(content, pageUrl).markdown();
        return m;
    }

    /** The length of {@link #textContent()} in UTF-16 code units. */
    public int length() {
        return textContent().length();
    }

    @Override
    public String toString() {
        return "ReadableArticle[" + title + ", " + length() + " chars]";
    }
}
