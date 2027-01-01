# fasthtmlparser for Java

[![CI](https://github.com/romanti3172/fasthtmlparser-java/actions/workflows/ci.yml/badge.svg)](https://github.com/romanti3172/fasthtmlparser-java/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.romanti3172/fasthtmlparser)](https://central.sonatype.com/artifact/io.github.romanti3172/fasthtmlparser)

Java port of [z3l.FastHtmlParser](https://github.com/romanti3172/z3l.FastHtmlParser): a fast HTML / XML parser for
scraping, with **XPath 1.0** and **CSS selectors**. It is built for extracting data, not for building a DOM: a page
becomes a flat list of tags that hold only positions in the source. Text, attributes and entities are read when you
ask for them, and the values are substrings of the page.

**[fasthtmlparser.com](https://fasthtmlparser.com)** · [Documentation](https://fasthtmlparser.com/docs) · [Benchmarks](#benchmarks) · [License](#license)

## Features

- **CSS selectors and XPath 1.0**: `doc.css(...)`, `doc.xpath(...)`, compiled and cached.
- **Text as a reader sees it**, attributes decoded, links made absolute.
- **Forms** as a browser submits them: `form.fields(null)`.
- **HTML to Markdown** with tables, lists and code blocks: `doc.markdown()`.
- **Article extraction** by the method of Mozilla's Readability: `doc.article()`.
- **HTML sanitizer** for untrusted markup: `doc.sanitize()`.
- **JSON-LD**: the schema.org products, prices and articles of a page: `doc.jsonLd()`.
- **The same results** as the .NET original and the ports to [other languages](https://fasthtmlparser.com/#languages), checked on the same test pages.

## Install

```xml
<dependency>
  <groupId>io.github.romanti3172</groupId>
  <artifactId>fasthtmlparser</artifactId>
  <version>1.10.0</version>
</dependency>
```

```kotlin
implementation("io.github.romanti3172:fasthtmlparser:1.10.0")
```

No dependencies. Java 17 or later. Module name `io.github.romanti3172.fasthtmlparser`.

## Quick start

```java
import io.github.romanti3172.fasthtmlparser.*;

String html = "<article class='book'><h3><a href='b/1'>A Light in the Attic</a></h3><p class='price'>£51.77</p></article>";
HtmlDocument doc = HtmlDocument.parse(html, "https://example.com/");

for (HtmlNode book : doc.css("article.book")) {
    HtmlNode link = book.cssFirst("h3 a");
    System.out.println(link.text() + " " + link.href() + " " + book.cssFirst("p.price").text());
}
System.out.println(doc.markdown());
```

## Documentation

- [Documentation](https://fasthtmlparser.com/docs) and [guides](https://fasthtmlparser.com/guides): HTML to Markdown, article
  extraction, JSON-LD.
- Try it without installing: [the tag tree, CSS and XPath of any page](https://fasthtmlparser.com/#try), [a page as Markdown for RAG](https://fasthtmlparser.com/html-to-markdown-for-rag).
- Below: [the API in one page](#the-api-in-one-page), [forms](#forms), [markdown](#markdown), [sanitizing HTML](#sanitizing-html), [structured data (JSON-LD)](#structured-data-json-ld), [article extraction](#article-extraction),
  [benchmarks](#benchmarks).

## The API in one page

```java
import io.github.romanti3172.fasthtmlparser.*;

HtmlDocument doc = HtmlDocument.parse(page, "https://example.com/catalog/"); // or parse(page); byte[] is read as UTF-8

// CSS selectors, as querySelectorAll / querySelector / matches
for (HtmlNode pod : doc.css("article.product_pod")) {
    String title = pod.cssFirst("h3 a").attr("title");
    String price = pod.cssFirst("p.price_color").text();
}
doc.cssFirst("ul#menu > li:last-child a").attr("href");
doc.css("tr:has(> td.price)");
card.css("> span"); // the children of card

// XPath 1.0
doc.xpath("//div[@class='card']//span[@class='price']");
doc.xpathValues("//a[contains(@href, '/product/')]/@href");
doc.xpathValue("//dt[.='Price']/following-sibling::dd[1]");
doc.xpathValue("count(//table//tr)"); // "12"

// compile once, reuse on any number of pages and threads
XPathQuery titles = XPathQuery.compile("//article//h3/a/@title");
titles.values(doc);

// search by name, class, id, attribute, text
for (HtmlNode pod : doc.findAll(Query.by(Tag.ARTICLE).hasClass("product_pod"))) {
    pod.find(Query.by(Tag.P).hasClass("price_color")).text();
}

// one-call shortcuts (findByName*, findAllByName*, isName*, parentByName, nextSiblingByName, attribute*, ...)
HtmlNode pod = doc.findByNameClass(Tag.ARTICLE, "product_pod");
pod.findByNameItemprop(Tag.SPAN, "price").text();
doc.findByNameText(Tag.DT, "Price").nextSiblingByName(Tag.DD).text();
doc.findByNameClass("my-widget", "x"); // any name works as a string

// reading a tag
tag.text();             // visible text, entities decoded
tag.textLineBreaks();   // <br> and block elements → new line, <p> and headings → paragraph
tag.attr(Attr.DATA_SRC); // decoded value; attrRaw(): as written; hasAttr(), attrs()
for (TagAttribute a : tag.attributes()) { a.name(); a.value(); } // all, as a browser reads them
tag.href();             // absolute URL, resolved against the page URL; src() for src
tag.hrefMailTo();       // the address of a mailto: link; hrefTelephone() for tel:
tag.source();           // the opening tag without '<' and '>'
tag.name(); tag.tag(); tag.depth(); tag.index(); tag.start(); tag.end();

// navigation
tag.parent(); tag.children(); tag.nextSibling(); tag.previousSibling(); tag.next(); tag.previous();
tag.parentMatching(Query.by(Tag.TABLE));
tag.textAfterUntil(Query.by(Tag.BR)); // the source between the tag and the next <br>
```

`attributes()` gives every attribute in source order as a browser reads it: names in lower case, values decoded, of
duplicate names only the first (`<a id=1 ID=2>` has one id, `1`); `body()` is the value as written, `hasValue()` false
for `<input disabled>`. `attrs()` gives the names and values exactly as written.

Queries: `Query.by(Tag.DIV)`, `Query.by("custom-tag")` or `Query.any()`, then `.hasClass`, `.id`, `.attr`, `.text`,
`.idStartsWith`, `.textStartsWith`, `.body`, `.bodyStartsWith`, `.source`. Queries are immutable. `Tag` (an enum) and
`Attr` (string constants) cover about 250 tag and 230 attribute names (HTML, SVG, MathML, RSS, Atom, sitemap); any
other name works as a string. Every method that takes a tag name takes a `Tag` or a `String`.

A missing tag is `null`, as in jsoup; a missing value is `""`. The string methods (`css`, `xpath`, ...) compile and
cache the query and throw `CssSelectorException` / `XPathException` (both `IllegalArgumentException`s) on an invalid
one; `xpath()` on an expression that gives a number or string throws an `XPathException` (use `xpathValue`).
`Html.toText`, `Html.toTextLineBreaks` and `Html.decode` work on HTML fragments.

Documents are read-only and can be shared between threads; parsing on many threads at once is safe (the parser keeps
its buffers per thread). `CssQuery` and `XPathQuery` are immutable.

CSS: type, `*`, `#id`, `.class`, attribute selectors with all operators and the `i` / `s` flags, the four combinators,
selector lists, `:first-child`, `:last-child`, `:only-child`, `:*-of-type`, `:nth-child(An+B [of S])` and its
relatives, `:not()`, `:is()`, `:where()`, `:has()`, `:empty`, `:root`, `:scope`, `:link`, `:checked`, `:disabled`,
`:enabled`, `:required`, `:optional`, `:contains("text")`. XPath: all axes except namespace, predicates, `|`, the
operators and all XPath 1.0 functions, plus `ends-with()`, `lower-case()`, `upper-case()`. HTML rules apply: names are
case-insensitive, the string-value of an element is its visible text, attribute values and text are decoded.

Parsing follows what a browser makes of the page where it matters for scraping: HTML5 optional end tags (`<li>`, `<p>`,
`<td>`, `<tr>`, `<option>` without end tags give the same elements as a browser), raw text in `<script>`, `<style>`,
`<textarea>`, `<title>`, comments as HTML5 reads them, void elements, nesting flattened past 512 levels, all 2125
named entities, CR LF read as LF. XML documents (RSS, Atom, sitemaps) are parsed by XML rules. Not done: full HTML5
tree construction (no implied `<tbody>` or `<html>`), and documents are read-only.

## Forms

`form()` gives the form of a tag (the `<form>` itself, the form a control belongs to, or null), `forms()` all forms of
the document or inside a tag. `fields()` returns what a browser sends when the form is submitted.

```java
HtmlForm form = doc.find(Query.by(Tag.FORM).id("form1")).form();

form.action();  // absolute URL
form.method();  // "get" / "post" / "dialog"
form.enctype(); // "application/x-www-form-urlencoded" / "multipart/form-data" / "text/plain"
form.fields();  // [__VIEWSTATE=..., __EVENTVALIDATION=..., txtSearch=phone]

// an ASP.NET postback: send the clicked button too
HtmlNode button = doc.find(Query.by(Tag.INPUT).attr("name", "btnSearch"));
String body = HtmlForm.encode(form.fields(button)); // "__VIEWSTATE=...&txtSearch=phone&btnSearch=Search"
HttpRequest.newBuilder(URI.create(form.action()))
    .header("Content-Type", "application/x-www-form-urlencoded")
    .POST(HttpRequest.BodyPublishers.ofString(body));
```

As in a browser: controls without a name and disabled ones (also inside `<fieldset disabled>`) are left out, a checkbox
or radio button is sent only when checked (with its value or `on`), a `select` sends its selected option or the first
enabled one, an option without `value` sends its text, a `textarea` its text, controls outside the form with
`form="id"` belong to it, line breaks are sent as CR LF, and submit buttons are sent only as the submitter (an image
button as `name.x=0`, `name.y=0`). File inputs are left out. `controls()` lists the controls of the form.

## Markdown

`markdown()` gives a page, or any part of it, as Markdown (CommonMark with the GitHub tables, strikethrough and task
lists): for a language model, a search index, a note to keep. The output is the same, byte for byte, as `Markdown()` of
the .NET version.

```java
HtmlDocument doc = HtmlDocument.parse(html, "https://example.com/blog/post");

String page = doc.markdown();                                  // the whole page
String article = doc.findByName(Tag.ARTICLE).markdown();       // one part of it
String specs = doc.cssFirst("table.specs").markdown();         // "| Name | Value |\n| --- | --- |\n| ..."

// only the text and its structure: less to read for a language model
String text = doc.findByName(Tag.MAIN).markdown(new MarkdownOptions().links(false).images(false));

Html.toMarkdown("<h2>Title</h2><p>Some <b>bold</b> text</p>");  // "## Title\n\nSome **bold** text"
```

- Headings, paragraphs, line breaks, emphasis, strikethrough, quotes, rules, nested lists (numbered from their `start`,
  task lists with checkboxes), definition lists, code spans, code blocks with their language (`class="language-…"`),
  links and images with their titles.
- A table of data becomes a GitHub table: `colspan` and `rowspan` keep the columns in place, and a table without
  a heading row gets an empty one. A table that only lays out a page (a table inside it, a single column,
  `role="presentation"`) is written as the blocks in its cells.
- Only what a browser shows: `head`, `script`, `style`, `noscript`, `template`, comments, `svg` and form controls
  are left out.
- Links and images are absolute when the document was parsed with its URL, the same addresses as `href()` and `src()`
  give. An image that a script loads on scroll is taken from `data-src`; a link without an address or with a script
  is written as its text.
- Text gets a backslash only where Markdown would read it as its own: `snake_case`, `2 * 3`, `[1]` and `AT&T` stay as
  they are; `*text*`, or a line that starts with `#`, `-` or `1.`, is escaped.
- The Markdown renders as the page reads. Emphasis that Markdown would not take for emphasis (`**Note:**text`,
  `文**「字」**文`) gets an empty comment next to it, two lists in a row get different markers, a link around
  several blocks becomes a link in each of them.
- One pass over the parsed tags, no object per tag, linear time on any markup (deep nesting, huge `colspan`, thousands
  of unclosed tags). Lines end with LF; the result has no line break at its start or end.

API: `HtmlDocument.markdown()`, `HtmlNode.markdown()` (the tag with its content), each also with `MarkdownOptions`
(`links(false)` keeps only the text of links, `images(false)` leaves images out), and `Html.toMarkdown(html)` for a
fragment (null for null or empty input; links stay as written).

HTML to Markdown, parse and convert (`bench/MarkdownBench`, Java 21, median time per call and the memory allocated
per call), against [flexmark-html2md-converter](https://github.com/vsch/flexmark-java) and
[CopyDown](https://github.com/furstenheim/copy-down) (a port of Turndown, on jsoup). fasthtmlparser parses with the
page URL and makes the links absolute, which the others do not do:

| Page | fasthtmlparser | memory | flexmark-html2md | memory | CopyDown (jsoup) | memory |
|---|---:|---:|---:|---:|---:|---:|
| quotes, 11 KB | **79 μs** | **53 KB** | 1.04 ms | 400 KB | 3.27 ms | 3.9 MB |
| tables, 22 KB | **90 μs** | **66 KB** | 1.31 ms | 749 KB | 4.05 ms | 5.8 MB |
| laptops, 38 KB | **146 μs** | **103 KB** | 1.86 ms | 918 KB | 6.00 ms | 7.8 MB |
| books, 51 KB | **227 μs** | **128 KB** | 3.58 ms | 1.4 MB | 16.32 ms | 10.7 MB |
| books x10, 510 KB | **2.27 ms** | **1.2 MB** | 36.75 ms | 13.5 MB | 731.87 ms | 192.8 MB |

## Sanitizing HTML

`sanitize()` makes untrusted HTML (comments, posts, e-mails, scraped pages) safe to put in a page. The output is the
same, byte for byte, as `Sanitize()` of the .NET version.

```java
String safe = Html.sanitize("<p onclick=\"steal()\">Hi <script>alert(1)</script></p>");   // "<p>Hi </p>"

SanitizeOptions options = new SanitizeOptions().linkRel("nofollow noopener");   // every link gets this rel
options.allowedAttributes().remove("style");
options.allowedTags().add("iframe");                                             // video embeds
options.removedWithContent().remove("iframe");
String comment = HtmlDocument.parse(html, "https://example.com/post/1").sanitize(options);   // relative links made absolute
String part = doc.cssFirst("article").sanitize();                                // one part of a page
```

- Only the allowed tags, attributes, URL schemes (`http`, `https`, `mailto`, `tel`, relative) and CSS properties
  with plain values are kept; every set of `SanitizeOptions` can be changed in place and ignores case. A tag that is
  not allowed is left out and its text stays; `script`, `style`, form controls, frames and media go with their content.
- Never kept, whatever the options say: event handlers, `srcdoc`, `script`, `style`, `template`, `noscript`, `svg`,
  `math` and the other tags whose content a browser does not read as HTML. Hidden schemes (`JaVaScRiPt:`,
  `jav&#x09;ascript:`, entities, control chars) are found; CSS with `url(`, `expression` or escapes is dropped.
- The result is written anew: lower-case tags, attributes in double quotes, every text and value escaped, every
  element closed and the end tags a browser would imply written where it would imply them. On random broken markup
  jsoup (an HTML5 parser that builds the tree as browsers do) finds only allowed elements and attributes in the
  result, and sanitizing it again changes nothing (`SanitizerTest`).
- One pass over the parsed tags, linear time on any markup (100,000 nested `div`s, thousands of unclosed tags).

API: `HtmlDocument.sanitize()`, `HtmlNode.sanitize()` (the tag with its content; the tag itself only when it is
allowed), each also with `SanitizeOptions`, and `Html.sanitize(html)` for a fragment (null for null, "" for "";
relative links stay as written). `SanitizeOptions`: the sets `allowedTags()`, `allowedAttributes()`,
`urlAttributes()`, `allowedSchemes()`, `allowedCssProperties()`, `removedWithContent()` (defaults in
`SanitizeOptions.DEFAULT_TAGS` and the like), and `allowDataAttributes(boolean)`, `allowDataImages(boolean)`
(`data:image/png` and the like in `img src`), `absoluteUrls(boolean)` (default true), `linkRel(String)`.

HTML sanitizer, parse and sanitize with the default options (`bench/SanitizeBench`, Java 21, median time per call
and the memory allocated per call), against the [OWASP Java HTML Sanitizer](https://github.com/OWASP/java-html-sanitizer)
(`Sanitizers.FORMATTING`, `BLOCKS`, `LINKS`, `IMAGES`, `TABLES`) and jsoup's `Jsoup.clean` with `Safelist.relaxed()`.
fasthtmlparser and jsoup are given the page URL and make the links absolute:

| Page | fasthtmlparser | memory | OWASP sanitizer | memory | jsoup clean | memory |
|---|---:|---:|---:|---:|---:|---:|
| quotes, 11 KB | **103 μs** | **72 KB** | 320 μs | 239 KB | 743 μs | 328 KB |
| tables, 22 KB | **143 μs** | **71 KB** | 492 μs | 432 KB | 1.01 ms | 399 KB |
| laptops, 38 KB | **225 μs** | **145 KB** | 686 μs | 682 KB | 1.70 ms | 674 KB |
| books, 51 KB | **338 μs** | **173 KB** | 894 μs | 614 KB | 2.19 ms | 849 KB |
| books x10, 510 KB | **3.31 ms** | **1.6 MB** | 8.72 ms | 6.0 MB | 20.82 ms | 8.1 MB |

## Structured data (JSON-LD)

`jsonLd()` reads the `<script type="application/ld+json">` blocks of a page: the products, offers, breadcrumbs,
articles and organizations it describes for search engines. The items, values, getters, errors and searches are the
same as `JsonLd()` of the .NET version.

```java
StructuredData data = HtmlDocument.parse(html, "https://shop.example.com/p/1").jsonLd();

StructuredItem product = data.find("Product");          // at the top, in "@graph" or inside another item
if (product != null) {
    StructuredItem offer = product.getItem("offers");
    System.out.println(product.getString("name") + ": " + offer.getDecimal("price") + " " + offer.getString("priceCurrency"));
    System.out.println(product.getUrl("image"));         // absolute with the page URL, from a string or an ImageObject
}
for (StructuredItem crumb : data.find("BreadcrumbList").getItems("itemListElement")) {
    System.out.println(crumb.getString("name"));
}
```

- `items()` are the items at the top of the blocks (arrays and `"@graph"` opened); `find` / `findAll` find a type at
  any depth (without the schema.org prefix, in any case), `findById` and `getItems` follow `{"@id"}` references.
- The getters take the different ways sites write one thing: `1990` and `"1990"` (and `"1 990,50"`, `"1,990.50"`)
  give the same `getDecimal` (a `BigDecimal` as .NET's `decimal` holds it), a value or an array of them, `&amp;` in
  strings decoded; `getUrl` / `getUrls` take a string or the `url` / `contentUrl` of an `ImageObject`.
- A block that is not JSON is read again with the usual mistakes put right (raw line breaks and bad escapes in
  strings, trailing commas, comments, CDATA, several objects in one block, the whole block escaped as HTML); what still
  fails is in `errors()` with its position; nothing is thrown.
- The items have the form of JSON-LD whatever the source (`StructuredDataSource`): microdata and Open Graph will come
  as calls of their own.

API: `HtmlDocument.jsonLd()` and `Html.jsonLd(html, url)` give a `StructuredData`: `items()`, `errors()`,
`findAll(type)`, `find(type)`, `findById(id)`, `StructuredData.EMPTY`. A `StructuredItem` has `types()`, `id()`,
`source()`, `position()` (the index of `<script` in the page), `value()`, `is(type)`, `has(property)`, `getString`,
`getStrings`, `getDecimal`, `getUrl`, `getUrls`, `getItem`, `getItems`. A `StructuredDataError` has `source()`,
`position()` and `message()`.

The library has no dependencies, so it reads JSON itself: `value()` is a `JsonValue` (`kind()`, `asString()`,
`numberText()` as written, `asDecimal()`, `items()`, `properties()` in the order of the text with repeated names kept,
`get(name)` the last one, `toString()` compact JSON), and `JsonValue.parse(text)` reads one. The reader accepts and
refuses what System.Text.Json does with the options of the .NET version (comments, trailing commas, at most 64 levels,
several values one after another, no NaN): checked on 40,000 mutated blocks against .NET. One intended difference: an
escaped lone surrogate (`"\ud800"`) reads as U+FFFD, where the .NET getters throw.

JSON-LD of a page, from the HTML to the JSON of its blocks (`bench/JsonLdBench`, Java 21, median time per call and the
memory allocated per call), against the usual Java way: jsoup finds the blocks and Jackson reads them, and a regular
expression with Jackson. They only trim the block and take off CDATA (Jackson allows comments and trailing commas);
`jsonLd()` also repairs, opens `"@graph"` and makes the items.

| JSON-LD of a page | fasthtmlparser | memory | jsoup + Jackson | memory | regex + Jackson | memory |
|---|---:|---:|---:|---:|---:|---:|
| BBC News, 375 KB | **644 μs** | 115 KB | 5.97 ms | 2.2 MB | 3.58 ms | 4 KB |
| Nike product page, 797 KB | **1.61 ms** | 315 KB | 10.90 ms | 5.9 MB | 7.44 ms | 123 KB |
| New York Times, 923 KB | **1.53 ms** | 130 KB | 10.30 ms | 10.0 MB | 8.62 ms | 44 KB |
| Wikipedia, 1016 KB | **2.16 ms** | 717 KB | 22.40 ms | 4.3 MB | 9.18 ms | 7 KB |
| The Guardian, 1134 KB | **1.81 ms** | 95 KB | 12.05 ms | 8.8 MB | 9.90 ms | 8 KB |

The regular expression allocates little but scans the whole page for every block and repairs nothing; the full
output, with four more pages, is in `bench-results.md`.

## Article extraction

`article()` finds the main content of a page, by the method of Mozilla's Readability (the reader view of Firefox):
the article without the menus, sidebars, comments, ads and footers around it, with its metadata. The result is the
same as `Article()` of the .NET version.

```java
HtmlDocument doc = HtmlDocument.parse(html, "https://example.com/news/2026/11/foxes");

if (doc.isProbablyReadable()) {                         // the quick test passes over lists and search pages
    ReadableArticle article = doc.article();            // null when no text is found
    if (article != null) {
        System.out.println(article.title() + " by " + article.byline() + ", " + article.publishedTime());
        String markdown = article.markdown();           // for a language model
        String clean = article.content();               // clean HTML, safe to show
    }
}
```

- `title()`, `byline()`, `excerpt()`, `siteName()`, `publishedTime()`, `image()` from JSON-LD, Open Graph, Twitter and
  Dublin Core metadata, or from the page itself (`<title>` without the site name, a byline, the first paragraph);
  `language()` from `<html lang>`. A missing value is null.
- `content()` is the article as clean HTML, written by `sanitize()`: paragraphs, headings, lists, tables of data,
  links, images (lazy ones from `data-src`) and code, absolute with the page URL; `markdown()` and `textContent()` are
  made from it, `length()` is the length of the text.
- The page is not changed: what Readability removes is marked in the tag list and the text is counted in one pass;
  linear time on any markup. On the 130 test pages of Mozilla Readability the text of the article matches the expected
  one at 0.99 (mean F1 by words), and 498 of 502 metadata fields are the same.

API: `HtmlDocument.article()`, `HtmlDocument.isProbablyReadable()` and `isProbablyReadable(minContentLength,
minScore)` (a paragraph counts from 140 chars, the page is readable past a score of 20), `Html.article(html, url)`,
`Html.isProbablyReadable(html)` (the .NET `Readability.Parse` / `Readability.IsProbablyReadable`).

Article of a page, from the HTML to the clean article and its metadata (`bench/ReadabilityBench`, Java 21, median time
per call and the memory allocated per call) against Readability4J, Readability.js ported to Kotlin on jsoup:

| Article of a page | fasthtmlparser | memory | Readability4J | memory |
|---|---:|---:|---:|---:|
| Ars Technica, 54 KB | **620 μs** | 282 KB | 7.14 ms (12x) | 1.6 MB |
| Medium, 116 KB | **1.65 ms** | 612 KB | 26.38 ms (16x) | 7.2 MB |
| Wikipedia, 238 KB | **5.42 ms** | 2.7 MB | 61.58 ms (11x) | 19.2 MB |
| BBC, 257 KB | **1.71 ms** | 654 KB | 20.40 ms (12x) | 6.0 MB |
| New York Times, 301 KB | **2.12 ms** | 1.0 MB | 26.36 ms (12x) | 7.2 MB |
| all 130 test pages, 24.4 MB | **239 ms** | 84 MB | 2,579 ms (11x) | 902 MB |

`isProbablyReadable()` of all 130 pages takes 57 ms with the parse (the parse alone 48 ms). The full output is in
`bench-results.md`.

## Same results as the .NET version

The conformance tests compare the port with z3l.FastHtmlParser 1.4.1 (.NET) on 121 pages: the test fixtures, the
broken-markup snippets of the .NET cross-check tests, extra edge cases (entities, raw text, comments, XML, custom
elements, 600-deep nesting, Unicode whitespace, links of every kind, line breaks), and every fixture with
`</li> </p> </td> </tr>` left out, plus three copies of each with random end tags dropped, names upper-cased and the
page cut off, and copies saved with CR LF and with a lone CR.

- `ConformanceTest`, every tag (over 15,000): names, parents, depths, positions, visible text, text with line
  breaks, 10 attribute values, the opening tag source, next / previous tag and sibling, children, the resolved href
  and src, mailto: and tel: values, and the text after the tag must be identical.
- The same class, 569 queries: every string of the .NET XPath and CSS tests plus extra ones for the axes, functions and
  selectors. Whether each one compiles must be the same (119 are invalid); the 228 XPath and 222 CSS queries that
  compile are run on every page, on the document and from three tags of the page, and every CSS selector is also
  matched against every tag. Selected tags and values must be identical.
- `FeatureConformanceTest`, the features built on the parser, against z3l.FastHtmlParser 1.9.2 on 613 pages (the 121
  above and 492 made from the .NET feature tests): `attributes()` of every tag (13,310 tags with attributes), every
  form (204) with its action, method, enctype, controls, fields and the fields with each control as the submitter,
  and `form()` of every tag (873 tags with a form); `markdown()` of every page with the page URL, without links and
  images, with links only, of the source alone (`Html.toMarkdown`) and of up to six parts of the page (articles,
  tables, lists, quotes, code blocks, forms, paragraphs) with and without links; `sanitize()` of every page with the
  default options and with the two option sets of the conformance tool (every switch of `SanitizeOptions`), of the
  source alone (`Html.sanitize`) and of up to six parts of the page; `jsonLd()` of every page (60 items with their
  types, id, position and value compared as JSON with numbers as text, every getter of every property, the positions
  of the 8 blocks that cannot be read, `findAll` of every type and `findById` of every id on the page);
  `isProbablyReadable()` and `article()` of every page (345 articles, every field byte for byte). The data is in
  `testdata/features`.
- `ArticleTest`: `article()` of the 130 test pages of Mozilla Readability, every field byte for byte against .NET
  (`testdata/features/expected-articles`; the pages stay in github.com/mozilla/readability: clone it and set
  `FHP_READABILITY_PAGES` to its `test/test-pages`, as CI does), the cases of the .NET article tests, and hostile
  markup read in linear time.
- `MarkdownTest` and `MarkdownHardeningTest`: the cases of the .NET Markdown tests, the saved Markdown of the 14
  fixture pages, and hostile markup (100,000 nested quotes, lists, bold, tables; huge `colspan` / `rowspan`) converted
  in linear time.
- `SanitizerTest` and `SanitizerHardeningTest`: the cases of the .NET sanitizer tests (XSS vectors, URLs, CSS,
  options), random broken markup read back by jsoup, idempotence on every conformance page, and hostile markup
  sanitized in linear time.
- `JsonLdTest`: the cases of the .NET JSON-LD tests (the blocks of shops and news sites, repairs, references, numbers,
  hostile blocks read within a time limit), the JSON reader's accepted and refused texts, and the rounding of .NET's `decimal`.

All pass, with one documented exception: on the page nested 600 levels deep, where the .NET result depends on the
order of an unstable sort.

Positions (`start()`, `end()`) are UTF-16 indexes into the source, as in Java strings and in .NET. Intended
differences: `textLineBreaks()` joins lines with `"\n"` on every OS (.NET uses `Environment.NewLine`; the article's
`textContent()` and `length()` are the same as .NET's on every OS), and a missing
value is `""` where .NET returns null. Links resolved against the page are written as .NET's `System.Uri` writes them
(host in lower case, no default port, readable escapes); absolute links are returned as written.

The expected output in `testdata/conformance` is produced by `tools/conformance`, a small .NET program that references
the z3l.FastHtmlParser package; it is shared with the other ports.

## Benchmarks

`cd bench && mvn -q compile exec:java` (Java 21, AMD Ryzen 7 3800X, Windows; median time per call after a one-second
warm-up). validator.nu builds a W3C DOM with the HTML5 tree construction algorithm. Before timing, the benchmark
checks that every library extracts exactly the same records.

Parse a page:

| Page | fasthtmlparser | jsoup | Jericho | HtmlCleaner | validator.nu |
|---|---:|---:|---:|---:|---:|
| quotes, 11 KB | **20 μs** | 132 μs | 105 μs | 940 μs | 1.03 ms |
| laptops, 38 KB | **62 μs** | 474 μs | 419 μs | 3.00 ms | 3.11 ms |
| books, 51 KB | **73 μs** | 496 μs | 387 μs | 3.83 ms | 3.88 ms |
| books x10, 510 KB | **677 μs** | 5.22 ms | 3.90 ms | 36.08 ms | 37.01 ms |
| books without `</li>` `</p>` | **69 μs** | 466 μs | 372 μs | 4.03 ms | 3.74 ms |

Scrape a page: parse and extract the records. Books: 20 × title, price, rating; quotes: 10 × text, author, tags.

| Task | fasthtmlparser `find` | CSS | XPath | jsoup CSS | jsoup `selectXpath` | jsoup + javax.xml XPath | HtmlCleaner |
|---|---:|---:|---:|---:|---:|---:|---:|
| books | **96 μs** | 107 μs | 118 μs | 707 μs | 49.10 ms | 11.90 ms | 3.88 ms |
| quotes | **33 μs** | 35 μs | | 195 μs | | | |

The full output is in `bench-results.md`.

## Development

```
mvn verify                                               # tests, jar, sources and javadoc
java tools/Gen.java ../z3l.FastHtmlParser/src/z3l.FastHtmlParser   # tag, attribute and entity tables, shortcuts
cd bench && mvn -q compile exec:java                     # benchmarks (after mvn install -DskipTests)
cd bench && mvn -q compile exec:java -Dexec.mainClass=bench.MarkdownBench   # HTML to Markdown
cd bench && mvn -q compile exec:java -Dexec.mainClass=bench.SanitizeBench   # HTML sanitizer
cd bench && mvn -q compile exec:java -Dexec.mainClass=bench.JsonLdBench     # JSON-LD (pages in bench/local)
```

Releases: bump `version` in `pom.xml`, commit, and push a tag `v<version>`. The `Publish` workflow checks that the
version is new, runs the tests again, signs the artifacts and publishes them to Maven Central.

- `Parser.java`: the scanner and the HTML5 optional-end-tag rules (port of `ParsingCore.cs`)
- `Attrs.java`, `Decode.java`, `Text.java`, `TextLines.java`: attributes, character references, visible text, text with line breaks
- `HtmlDocument.java`, `HtmlNode.java`, `Query.java`: search, navigation and the generated shortcuts; `Links.java`: href / src
- `CssQuery.java`: CSS selectors; `XPathQuery.java`: XPath 1.0; `Markdown.java`: HTML to Markdown (port of `MarkdownConverter`);
  `Sanitizer.java`: the HTML sanitizer (port of `SanitizerWriter` and `SanitizerPolicy`); `JsonLdReader.java`,
  `StructuredData.java`, `StructuredItem.java`: JSON-LD; `JsonReader.java`, `JsonValue.java`: the JSON reader
- `Tag.java`, `Attr.java`, `Entities.java`: generated by `tools/Gen.java` from the C# sources
- `bench/`: benchmarks in their own Maven project, so the library has no dependencies

## License

**Source-available.** Free for individuals and for companies with fewer than 100 people and under about USD 1 million
annual revenue, commercial use included. Larger organizations pay once: USD 1,000 for every z3l library, all versions
([commercial license](https://github.com/romanti3172/z3l.FastHtmlParser/blob/main/COMMERCIAL-LICENSE.md),
[pricing](https://fasthtmlparser.com/#pricing)).

The free part is the [PolyForm Small Business License 1.0.0](https://polyformproject.org/licenses/small-business/1.0.0)
(SPDX `PolyForm-Small-Business-1.0.0`) with additional permissions: see [LICENSE.md](LICENSE.md). It is not an
OSI open-source license.
