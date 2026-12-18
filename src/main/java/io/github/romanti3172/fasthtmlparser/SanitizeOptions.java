package io.github.romanti3172.fasthtmlparser;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What {@code sanitize()} keeps of untrusted HTML: the tags, attributes, URL schemes and CSS properties that are
 * allowed. Every set starts with the defaults, ignores case and can be changed in place.
 *
 * <p>The result is written anew, never copied from the input: every kept tag is written by its lower-case name with
 * its kept attributes in double quotes, every text is escaped, and every element that is opened is closed. So a
 * browser reads the result as the sanitizer wrote it, whatever was in the input.
 *
 * <p>Whatever is in the sets, these are never written: attributes whose name starts with {@code on} (event handlers),
 * {@code srcdoc}, and the tags {@code script}, {@code style}, {@code template}, {@code noscript}, {@code noembed},
 * {@code noframes}, {@code xmp}, {@code plaintext}, {@code base}, {@code meta}, {@code link}, {@code frame},
 * {@code frameset}, {@code svg} and {@code math}: in a browser their content is not read as HTML, so escaping it does
 * not make it safe.
 *
 * <pre>{@code
 * SanitizeOptions options = new SanitizeOptions().linkRel("nofollow noopener");
 * options.allowedTags().add("iframe");             // video embeds
 * options.removedWithContent().remove("iframe");
 * options.allowedAttributes().add("allowfullscreen");
 * options.allowedAttributes().remove("style");
 * String safe = Html.sanitize(comment, options);
 * }</pre>
 */
public final class SanitizeOptions {
    /** The default tags of {@link #allowedTags()}. */
    public static final List<String> DEFAULT_TAGS = list(
        "a", "abbr", "acronym", "address", "area", "article", "aside", "b", "bdi", "bdo", "big", "blockquote", "br",
        "caption", "center", "cite", "code", "col", "colgroup", "data", "dd", "del", "details", "dfn", "dir", "div",
        "dl", "dt", "em", "figcaption", "figure", "font", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header",
        "hgroup", "hr", "i", "img", "ins", "kbd", "li", "main", "map", "mark", "menu", "nav", "ol", "p", "picture",
        "pre", "q", "rp", "rt", "ruby", "s", "samp", "section", "small", "source", "span", "strike", "strong", "sub",
        "summary", "sup", "table", "tbody", "td", "tfoot", "th", "thead", "time", "tr", "tt", "u", "ul", "var", "wbr");

    /** The default attributes of {@link #allowedAttributes()}. */
    public static final List<String> DEFAULT_ATTRIBUTES = list(
        "abbr", "align", "alt", "axis", "bgcolor", "border", "cellpadding", "cellspacing", "cite", "class", "clear",
        "color", "cols", "colspan", "compact", "coords", "datetime", "dir", "face", "headers", "height", "href",
        "hreflang", "hspace", "id", "lang", "nowrap", "open", "rel", "rev", "reversed", "rowspan", "rules", "scope",
        "shape", "size", "sizes", "span", "src", "srcset", "start", "style", "summary", "target", "title", "type",
        "usemap", "valign", "value", "vspace", "width");

    /** The default attributes of {@link #urlAttributes()}. */
    public static final List<String> DEFAULT_URL_ATTRIBUTES = list(
        "action", "background", "cite", "data", "formaction", "href", "icon", "longdesc", "manifest", "ping",
        "poster", "profile", "src", "srcset", "usemap", "xlink:href");

    /** The default schemes of {@link #allowedSchemes()}. */
    public static final List<String> DEFAULT_SCHEMES = list("http", "https", "mailto", "tel");

    /** The default properties of {@link #allowedCssProperties()}. */
    public static final List<String> DEFAULT_CSS_PROPERTIES = list(
        "background-color", "border", "border-bottom", "border-bottom-color", "border-bottom-style",
        "border-bottom-width", "border-collapse", "border-color", "border-left", "border-left-color",
        "border-left-style", "border-left-width", "border-radius", "border-right", "border-right-color",
        "border-right-style", "border-right-width", "border-spacing", "border-style", "border-top", "border-top-color",
        "border-top-style", "border-top-width", "border-width", "caption-side", "clear", "color", "direction",
        "display", "float", "font", "font-family", "font-size", "font-style", "font-variant", "font-weight", "height",
        "letter-spacing", "line-height", "list-style-position", "list-style-type", "margin", "margin-bottom",
        "margin-left", "margin-right", "margin-top", "max-height", "max-width", "min-height", "min-width", "padding",
        "padding-bottom", "padding-left", "padding-right", "padding-top", "table-layout", "text-align",
        "text-decoration", "text-indent", "text-transform", "unicode-bidi", "vertical-align", "white-space", "width",
        "word-break", "word-spacing", "word-wrap");

    /** The default tags of {@link #removedWithContent()}. */
    public static final List<String> DEFAULT_REMOVED_WITH_CONTENT = list(
        "applet", "audio", "button", "canvas", "datalist", "embed", "frame", "frameset", "iframe", "math",
        "noembed", "noframes", "noscript", "object", "plaintext", "script", "select", "style", "svg", "template",
        "textarea", "title", "video", "xmp");

    private static List<String> list(String... values) {
        return Collections.unmodifiableList(Arrays.asList(values));
    }

    private static Set<String> set(List<String> values) {
        Set<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        set.addAll(values);
        return set;
    }

    private final Set<String> allowedTags = set(DEFAULT_TAGS);
    private final Set<String> allowedAttributes = set(DEFAULT_ATTRIBUTES);
    private final Set<String> urlAttributes = set(DEFAULT_URL_ATTRIBUTES);
    private final Set<String> allowedSchemes = set(DEFAULT_SCHEMES);
    private final Set<String> allowedCssProperties = set(DEFAULT_CSS_PROPERTIES);
    private final Set<String> removedWithContent = set(DEFAULT_REMOVED_WITH_CONTENT);
    private boolean allowDataAttributes;
    private boolean allowDataImages;
    private boolean absoluteUrls = true;
    private String linkRel;

    /** The defaults: see each set and switch. */
    public SanitizeOptions() {
    }

    /**
     * Tags that are kept. A tag that is not in the set is left out, its content stays (unless the tag is in
     * {@link #removedWithContent()}). Default: the tags of text, lists, tables, links, images and the page sections
     * ({@code p}, {@code b}, {@code a}, {@code img}, {@code table}, {@code article}, ...); no forms, frames or media.
     */
    public Set<String> allowedTags() {
        return allowedTags;
    }

    /**
     * Attributes that are kept on every allowed tag. Default: {@code href}, {@code src}, {@code alt}, {@code title},
     * {@code class}, {@code id}, {@code style}, the table and list attributes, and the old presentation attributes
     * ({@code align}, {@code width}, {@code color}, ...).
     */
    public Set<String> allowedAttributes() {
        return allowedAttributes;
    }

    /**
     * Attributes that hold a URL: a value whose scheme is not in {@link #allowedSchemes()} is left out with its
     * attribute ({@code javascript:}, {@code data:}, {@code vbscript:}). {@code srcset} is checked URL by URL.
     */
    public Set<String> urlAttributes() {
        return urlAttributes;
    }

    /** URL schemes that are kept. Default: {@code http}, {@code https}, {@code mailto}, {@code tel}. A relative URL has none and is kept. */
    public Set<String> allowedSchemes() {
        return allowedSchemes;
    }

    /**
     * CSS properties kept in a {@code style} attribute (when {@code style} is allowed): colors, fonts, text alignment,
     * margins, padding, borders, sizes. A value with {@code url(}, {@code expression}, a backslash, a comment or
     * {@code <} is left out with its property.
     */
    public Set<String> allowedCssProperties() {
        return allowedCssProperties;
    }

    /**
     * Tags that are left out together with their content: script, style, form controls with their options, frames,
     * objects, media players with their fallback text, {@code title}, {@code svg}, {@code math}. Removing a tag from
     * this set keeps its content as text; an allowed tag is kept whether it is here or not.
     */
    public Set<String> removedWithContent() {
        return removedWithContent;
    }

    /** Whether {@code data-*} attributes are kept. Default: false. */
    public boolean allowDataAttributes() {
        return allowDataAttributes;
    }

    /** Keeps {@code data-*} attributes. Returns this. */
    public SanitizeOptions allowDataAttributes(boolean allow) {
        this.allowDataAttributes = allow;
        return this;
    }

    /**
     * Whether images inlined in the page are kept: a {@code data:image/...} URL (png, gif, jpeg, webp, avif, bmp,
     * ico; not svg) in {@code src} of {@code img}. Default: false.
     */
    public boolean allowDataImages() {
        return allowDataImages;
    }

    /** Keeps images inlined in the page, see {@link #allowDataImages()}. Returns this. */
    public SanitizeOptions allowDataImages(boolean allow) {
        this.allowDataImages = allow;
        return this;
    }

    /**
     * Whether relative URLs are made absolute when the document has a page URL
     * ({@code HtmlDocument.parse(html, url)}). Default: true.
     */
    public boolean absoluteUrls() {
        return absoluteUrls;
    }

    /** Makes relative URLs absolute (or keeps them as written with false). Returns this. */
    public SanitizeOptions absoluteUrls(boolean absolute) {
        this.absoluteUrls = absolute;
        return this;
    }

    /**
     * The {@code rel} every kept link ({@code a} with {@code href}) gets in place of its own, or null (the default:
     * the link's own {@code rel}, if allowed).
     */
    public String linkRel() {
        return linkRel;
    }

    /** Every kept link gets this {@code rel}: {@code "nofollow noopener"} for links in comments. Returns this. */
    public SanitizeOptions linkRel(String rel) {
        this.linkRel = rel;
        return this;
    }
}
