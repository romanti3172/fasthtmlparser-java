# Changelog

Releases before this file are described in the GitHub releases and tags of the repository.

## 1.10.0 (2026-12-19)

The port catches up with z3l.FastHtmlParser and takes its version number: from 1.10.0 the .NET library and every
port are released together, with the same features and the same results on the same conformance data.

### Added

- `HtmlNode.attributes()`: every attribute of a tag in source order, as a browser reads them: names in lower case,
  values decoded, of duplicate names only the first. Each `TagAttribute` has `name()`, `value()`, `body()` (as
  written) and `hasValue()`. `attrs()` (names and values as written) stays as it was.
- Forms: `HtmlNode.form()`, `HtmlDocument.forms()`, `HtmlNode.forms()`; `HtmlForm` has `action()`, `method()`,
  `enctype()`, `controls()` and `fields(submitter)`: the name / value pairs a browser submits, by the HTML
  form-submission rules (disabled controls and fieldsets, checkboxes and radio buttons, selects, textareas,
  `form="id"`, the submitter, image buttons, CR LF line breaks). `HtmlForm.encode(fields)` writes them as an
  application/x-www-form-urlencoded body, in document order.
- Conformance with the .NET version for these features (`FeatureConformanceTest`) on 613 pages. The conformance tool
  in `tools/conformance` is the new canonical copy from z3l.FastHtmlParser, and `testdata/features` holds the .NET
  data of all features (Markdown, Sanitize, JSON-LD and Article too, for the next stages); it is not in the jar.
- HTML to Markdown, a port of the .NET `Markdown()`: `HtmlDocument.markdown()`, `HtmlNode.markdown()` (the tag with its
  content), both also with `MarkdownOptions` (`links(false)`, `images(false)`), and `Html.toMarkdown(html)`. CommonMark
  with the GitHub tables, strikethrough and task lists: headings, emphasis, nested lists, definition lists, code spans
  and fenced code blocks with their language, quotes, tables with `colspan` / `rowspan` (layout tables as blocks),
  absolute links and lazy-loaded images, escaping only where Markdown would read the text as its own. One pass over
  the parsed tags, linear time on any markup. Byte-identical to .NET on all 613 conformance pages
  (`FeatureConformanceTest`), plus the .NET unit and hardening cases and the saved Markdown of the fixture pages.
- `bench/MarkdownBench`: HTML to Markdown against flexmark-html2md-converter and CopyDown.
- The HTML sanitizer, a port of the .NET `Sanitize()`: `HtmlDocument.sanitize()`, `HtmlNode.sanitize()` (the tag with
  its content), both also with `SanitizeOptions`, and `Html.sanitize(html)`. Only the allowed tags, attributes, URL
  schemes and CSS properties are kept (every set can be changed, `data-*` attributes, inlined images, absolute URLs and
  the `rel` of links are switches); event handlers, `srcdoc`, `script`, `style`, `template`, `svg`, `math` and the
  other tags whose content a browser does not read as HTML are never written. The result is written anew: lower-case
  tags, attributes in double quotes, every text and value escaped, every element closed. One pass over the parsed
  tags, linear time on deep nesting. Byte-identical to .NET on all 613 conformance pages with the default options and
  the two option sets of the conformance tool (`FeatureConformanceTest`); the .NET XSS cases, random broken markup
  read back by jsoup (a test-only dependency) and idempotence checks pass (`SanitizerTest`, `SanitizerHardeningTest`).
- `bench/SanitizeBench`: the sanitizer against the OWASP Java HTML Sanitizer and jsoup's `Jsoup.clean`.
- JSON-LD structured data, a port of the .NET `JsonLd()`: `HtmlDocument.jsonLd()` and `Html.jsonLd(html, url)` give a
  `StructuredData` with the items of the `<script type="application/ld+json">` blocks (arrays and `"@graph"` opened),
  the blocks that cannot be read (`errors()`), `findAll(type)` / `find(type)` at any depth and `findById(id)`. A
  `StructuredItem` has its types without the schema.org prefix, id, position and value, and getters that take the
  different ways sites write one thing: `getString`, `getStrings`, `getDecimal` (a JSON number or `"1 990,50"`, as
  .NET's `decimal` holds it), `getUrl`, `getUrls` (absolute with the page URL, from a string or an `ImageObject`),
  `getItem`, `getItems` (following `{"@id"}` references). Broken blocks are repaired as .NET repairs them (raw line
  breaks and bad escapes in strings, comments, trailing commas and semicolons, CDATA and HTML comments, several
  objects in one block, a block escaped as HTML). `StructuredDataSource` keeps room for microdata and Open Graph.
- `JsonValue` and a JSON reader of its own (the library still has no dependencies): property order and repeated
  properties kept, numbers kept as written; it accepts and refuses what System.Text.Json does with the options of the
  .NET reader, checked on 40,000 mutated texts against .NET. `JsonValue.parse(text)` reads one value.
- Conformance with .NET for `jsonLd()` on all 613 pages: every item, getter, error position and search
  (`FeatureConformanceTest`), plus the .NET JSON-LD unit cases (`JsonLdTest`).
- `bench/JsonLdBench`: JSON-LD against jsoup + Jackson and a regular expression + Jackson (Jackson is a bench-only
  dependency).
- Article extraction, a port of the .NET `Article()` and `IsProbablyReadable()` (Mozilla Readability's method):
  `HtmlDocument.article()` and `Html.article(html, url)` give a `ReadableArticle` with `title()`, `byline()`,
  `excerpt()`, `siteName()`, `publishedTime()`, `image()` (from JSON-LD, without following `{"@id"}` references, then
  the meta tags, then the page), `language()`, `content()` (clean HTML written by the sanitizer, lazy images and links
  absolute), `textContent()`, `markdown()` and `length()`; `HtmlDocument.isProbablyReadable()` (also with its two
  limits) and `Html.isProbablyReadable(html)` are the quick test. The page is not changed: removed parts are marked in
  the tag list, the text is counted in one pass, linear time on hostile markup.
- Conformance with .NET for `article()` and `isProbablyReadable()`: every field on all 613 feature pages and on the
  130 test pages of Mozilla Readability (`FeatureConformanceTest`, `ArticleTest`; CI checks out mozilla/readability at
  a pinned commit for the pages), plus the .NET article unit and hardening cases.
- `bench/ReadabilityBench`: `article()` against Readability4J (a bench-only dependency) on the Mozilla test pages.

### Fixed

- Relative links resolved against the page (`href()`, `src()`, the form action, `sanitize()`, `getUrl()`) as
  `System.Uri` does in three more cases: a `%` that starts no escape is written `%25` (the link was returned as
  written), a backslash in the path is a `/`, and an escaped U+FFFD or bidirectional control stays escaped.

- A link `#` resolved against the page (`href()`, `src()`, `sanitize()`) is the page's address without its fragment
  followed by `#`, as `System.Uri` gives it; it was the page's address with the page's own fragment.

- `href()`, `src()` and the form action resolve a few more relative links as .NET's `System.Uri` does: a path with a
  space keeps `(`, `)`, `!`, `'`, `*`, `[`, `]` and its escapes (`%28`, `%2F`) as written (they were re-escaped or
  decoded), and a link that Go-style URL parsing refuses but .NET resolves against the page (a control char in it,
  or a `:` in its first segment without a scheme before it, as in `java script:x` or `1a:b`) is now made absolute
  instead of being returned as written.
