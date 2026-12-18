package io.github.romanti3172.fasthtmlparser;

/**
 * Where on the page a {@link StructuredItem} was written. Every source gives its items in one form, that of JSON-LD
 * (see {@link StructuredItem#value()}), so code that reads them does not depend on the source. This version reads
 * JSON-LD; microdata and Open Graph come later with calls of their own, and {@code jsonLd()} keeps giving JSON-LD only.
 */
public enum StructuredDataSource {
    /** A {@code <script type="application/ld+json">} block. */
    JSON_LD,

    /** Microdata: {@code itemscope}, {@code itemtype} and {@code itemprop} attributes. Not read yet. */
    MICRODATA,

    /** Open Graph and the like: {@code <meta property="og:...">} tags. Not read yet. */
    OPEN_GRAPH
}
