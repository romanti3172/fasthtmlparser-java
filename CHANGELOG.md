# Changelog

Releases before this file are described in the GitHub releases and tags of the repository.

## Unreleased

Bringing the port up to z3l.FastHtmlParser 1.9 (to be released as 1.10.0 with the .NET version and the other ports).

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

### Fixed

- A link `#` resolved against the page (`href()`, `src()`, `sanitize()`) is the page's address without its fragment
  followed by `#`, as `System.Uri` gives it; it was the page's address with the page's own fragment.

- `href()`, `src()` and the form action resolve a few more relative links as .NET's `System.Uri` does: a path with a
  space keeps `(`, `)`, `!`, `'`, `*`, `[`, `]` and its escapes (`%28`, `%2F`) as written (they were re-escaped or
  decoded), and a link that Go-style URL parsing refuses but .NET resolves against the page (a control char in it,
  or a `:` in its first segment without a scheme before it, as in `java script:x` or `1a:b`) is now made absolute
  instead of being returned as written.
