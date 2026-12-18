package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The features built on the parser, compared with what z3l.FastHtmlParser (.NET) makes of the same pages
 * (tools/conformance/Features.cs; the format is described in tools/conformance/README.md). Tags are named by their
 * index in document order. Two sets of pages: the parser's conformance pages (testdata/conformance/input, expected in
 * testdata/features/expected-conformance) and the pages made from the .NET feature tests (testdata/features/input,
 * expected in testdata/features/expected).
 */
class FeatureConformanceTest {
    /** The input dir and the expected dir of each set. */
    static final Path[][] SETS = {
        {Path.of("testdata", "conformance", "input"), Path.of("testdata", "features", "expected-conformance")},
        {Path.of("testdata", "features", "input"), Path.of("testdata", "features", "expected")},
    };

    /** The fields of a feature dump this port has so far. */
    static final List<String> FIELDS = Arrays.asList("attributes", "forms", "formOf");

    static List<Path[]> pages() throws IOException {
        List<Path[]> pages = new ArrayList<>();
        for (Path[] set : SETS) {
            try (Stream<Path> files = Files.list(set[1])) {
                for (Path expected : files.filter(f -> f.toString().endsWith(".json")).sorted().collect(Collectors.toList())) {
                    String name = expected.getFileName().toString();
                    pages.add(new Path[] {set[0].resolve(name.substring(0, name.length() - 5) + ".html"), expected});
                }
            }
        }
        return pages;
    }

    @Test
    void allPagesPresent() throws IOException {
        // 121 conformance pages and 492 feature pages
        assertEquals(613, pages().size());
    }

    @TestFactory
    @SuppressWarnings("unchecked")
    Stream<DynamicTest> attributesAndForms() throws IOException {
        return pages().stream().map(page -> DynamicTest.dynamicTest(page[1].getFileName().toString(), () -> {
            String source = Files.readString(page[0], StandardCharsets.UTF_8);
            Map<String, Object> want = (Map<String, Object>) MiniJson.parse(Files.readString(page[1], StandardCharsets.UTF_8));
            Map<String, Object> got = dump(HtmlDocument.parse(source, ConformanceTest.PAGE_URL));
            List<String> problems = new ArrayList<>();
            for (String field : FIELDS) {
                if (!want.containsKey(field)) {
                    problems.add(field + ": missing in the expected data");
                } else if (!got.get(field).equals(want.get(field))) {
                    problems.add(field + ":\n  java: " + clip(got.get(field)) + "\n  .net: " + clip(want.get(field)));
                }
            }
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    /** The parts of a page converted besides the whole page, as Features.cs picks them. */
    static final String SCOPES = "article, main, table, ul, ol, blockquote, pre, dl, form, p";

    /** Markdown(): every field byte for byte (page, without links and images, links only, no page URL, scopes). */
    @TestFactory
    @SuppressWarnings("unchecked")
    Stream<DynamicTest> markdown() throws IOException {
        return pages().stream().map(page -> DynamicTest.dynamicTest(page[1].getFileName().toString(), () -> {
            String source = Files.readString(page[0], StandardCharsets.UTF_8);
            Map<String, Object> want = (Map<String, Object>) ((Map<String, Object>) MiniJson.parse(
                Files.readString(page[1], StandardCharsets.UTF_8))).get("markdown");
            Map<String, Object> got = markdownDump(HtmlDocument.parse(source, ConformanceTest.PAGE_URL), source);
            List<String> problems = new ArrayList<>();
            for (String field : Arrays.asList("page", "pageNoLinksNoImages", "pageLinksOnly", "text", "scopes")) {
                if (want == null || !want.containsKey(field)) {
                    problems.add("markdown." + field + ": missing in the expected data");
                } else if (!java.util.Objects.equals(got.get(field), want.get(field))) {
                    problems.add("markdown." + field + ":\n" + firstDifference(String.valueOf(got.get(field)), String.valueOf(want.get(field))));
                }
            }
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    static Map<String, Object> markdownDump(HtmlDocument doc, String source) {
        MarkdownOptions noLinks = new MarkdownOptions().links(false).images(false);
        List<Object> scopes = new ArrayList<>();
        List<HtmlNode> parts = doc.css(SCOPES);
        for (HtmlNode t : parts.subList(0, Math.min(6, parts.size()))) {
            scopes.add(Arrays.asList((long) t.index(), t.markdown(), t.markdown(noLinks)));
        }
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("page", doc.markdown());
        d.put("pageNoLinksNoImages", doc.markdown(noLinks));
        d.put("pageLinksOnly", doc.markdown(new MarkdownOptions().images(false)));
        d.put("text", Html.toMarkdown(source));
        d.put("scopes", scopes);
        return d;
    }

    /** Sanitize(): every field byte for byte (default options, SanitizeA, SanitizeB, no page URL, scopes). */
    @TestFactory
    @SuppressWarnings("unchecked")
    Stream<DynamicTest> sanitize() throws IOException {
        return pages().stream().map(page -> DynamicTest.dynamicTest(page[1].getFileName().toString(), () -> {
            String source = Files.readString(page[0], StandardCharsets.UTF_8);
            Map<String, Object> want = (Map<String, Object>) ((Map<String, Object>) MiniJson.parse(
                Files.readString(page[1], StandardCharsets.UTF_8))).get("sanitize");
            Map<String, Object> got = sanitizeDump(HtmlDocument.parse(source, ConformanceTest.PAGE_URL), source);
            List<String> problems = new ArrayList<>();
            for (String field : Arrays.asList("page", "pageA", "pageB", "text", "scopes")) {
                if (want == null || !want.containsKey(field)) {
                    problems.add("sanitize." + field + ": missing in the expected data");
                } else if (!java.util.Objects.equals(got.get(field), want.get(field))) {
                    problems.add("sanitize." + field + ":\n" + firstDifference(String.valueOf(got.get(field)), String.valueOf(want.get(field))));
                }
            }
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    /** SanitizeA() of Features.cs: every switch of SanitizeOptions is used by A or B. */
    static SanitizeOptions sanitizeA() {
        SanitizeOptions options = new SanitizeOptions().linkRel("nofollow noopener");
        options.allowedAttributes().remove("style");
        options.allowedTags().add("iframe");
        options.removedWithContent().remove("iframe");
        options.allowedSchemes().add("ftp");
        options.allowedCssProperties().remove("color");
        return options;
    }

    /** SanitizeB() of Features.cs. */
    static SanitizeOptions sanitizeB() {
        return new SanitizeOptions().allowDataAttributes(true).allowDataImages(true).absoluteUrls(false);
    }

    static Map<String, Object> sanitizeDump(HtmlDocument doc, String source) {
        List<Object> scopes = new ArrayList<>();
        List<HtmlNode> parts = doc.css(SCOPES);
        for (HtmlNode t : parts.subList(0, Math.min(6, parts.size()))) {
            scopes.add(Arrays.asList((long) t.index(), t.sanitize()));
        }
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("page", doc.sanitize());
        d.put("pageA", doc.sanitize(sanitizeA()));
        d.put("pageB", doc.sanitize(sanitizeB()));
        d.put("text", Html.sanitize(source));
        d.put("scopes", scopes);
        return d;
    }

    /**
     * JsonLd(): every field (items with their types, id, position, value and what each getter gives for each
     * property; the positions of the errors; findAll and findById for every type and id of the page). Compared as
     * JSON values: the order of properties is kept and numbers are compared by their text.
     */
    @TestFactory
    Stream<DynamicTest> jsonLd() throws IOException {
        return pages().stream().map(page -> DynamicTest.dynamicTest(page[1].getFileName().toString(), () -> {
            String source = Files.readString(page[0], StandardCharsets.UTF_8);
            JsonValue want = JsonValue.parse(Files.readString(page[1], StandardCharsets.UTF_8)).get("jsonLd");
            JsonValue got = jsonLdDump(HtmlDocument.parse(source, ConformanceTest.PAGE_URL).jsonLd(), byteOffsets(source));
            List<String> problems = new ArrayList<>();
            for (String field : Arrays.asList("items", "errors", "findAll", "findById")) {
                if (want == null || want.get(field) == null) {
                    problems.add("jsonLd." + field + ": missing in the expected data");
                    continue;
                }
                JsonValue w = want.get(field);
                JsonValue g = got.get(field);
                if (field.equals("items") && w.size() == g.size()) {
                    for (int i = 0; i < w.size(); i++) {
                        if (!w.at(i).equals(g.at(i))) {
                            for (Map.Entry<String, JsonValue> e : w.at(i).properties()) {
                                if (!e.getValue().equals(g.at(i).get(e.getKey()))) {
                                    problems.add("jsonLd.items[" + i + "]." + e.getKey() + ":\n" + firstDifference(String.valueOf(g.at(i).get(e.getKey())), e.getValue().toString()));
                                }
                            }
                        }
                    }
                } else if (!w.equals(g)) {
                    problems.add("jsonLd." + field + ":\n" + firstDifference(g.toString(), w.toString()));
                }
            }
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    /** IsProbablyReadable() and Article(): every field byte for byte. */
    @TestFactory
    @SuppressWarnings("unchecked")
    Stream<DynamicTest> article() throws IOException {
        return pages().stream().map(page -> DynamicTest.dynamicTest(page[1].getFileName().toString(), () -> {
            String source = Files.readString(page[0], StandardCharsets.UTF_8);
            Map<String, Object> want = (Map<String, Object>) MiniJson.parse(Files.readString(page[1], StandardCharsets.UTF_8));
            List<String> problems = articleProblems(HtmlDocument.parse(source, ConformanceTest.PAGE_URL), want);
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    static final List<String> ARTICLE_FIELDS = Arrays.asList(
        "title", "byline", "excerpt", "siteName", "publishedTime", "image", "language", "content", "textContent", "length");

    /**
     * What differs from the probablyReadable and article of a feature dump. The data was made on Windows, where .NET's
     * TextContent ends lines with "\r\n" (Features.cs writes them as "\n"): its length counts 2 for each, this port's 1.
     */
    @SuppressWarnings("unchecked")
    static List<String> articleProblems(HtmlDocument doc, Map<String, Object> want) {
        List<String> problems = new ArrayList<>();
        if (!want.containsKey("probablyReadable") || !want.containsKey("article")) {
            problems.add("probablyReadable / article: missing in the expected data");
            return problems;
        }
        boolean readable = doc.isProbablyReadable();
        if (!want.get("probablyReadable").equals(readable)) problems.add("probablyReadable: java " + readable);

        ReadableArticle article = doc.article();
        Map<String, Object> w = (Map<String, Object>) want.get("article");
        if (w == null || article == null) {
            if (w != null || article != null) problems.add("article: java " + article + ", .net " + (w == null ? null : w.get("title")));
            return problems;
        }
        Map<String, Object> got = new LinkedHashMap<>();
        got.put("title", article.title());
        got.put("byline", article.byline());
        got.put("excerpt", article.excerpt());
        got.put("siteName", article.siteName());
        got.put("publishedTime", article.publishedTime());
        got.put("image", article.image());
        got.put("language", article.language());
        got.put("content", article.content());
        got.put("textContent", article.textContent());
        got.put("length", (long) article.length());
        String wantText = (String) w.get("textContent");
        long newlines = wantText == null ? 0 : wantText.chars().filter(c -> c == '\n').count();
        for (String field : ARTICLE_FIELDS) {
            Object wantValue = w.get(field);
            if (field.equals("length") && wantValue != null) wantValue = (Long) wantValue - newlines;
            if (!java.util.Objects.equals(got.get(field), wantValue)) {
                problems.add("article." + field + ":\n" + firstDifference(String.valueOf(got.get(field)), String.valueOf(wantValue)));
            }
        }
        return problems;
    }

    /** The UTF-8 offset of every char index of the source, as Features.cs writes positions. */
    static int[] byteOffsets(String source) {
        int[] offsets = new int[source.length() + 1];
        int bytes = 0;
        for (int i = 0; i < source.length(); i++) {
            offsets[i] = bytes;
            char c = source.charAt(i);
            if (c < 0x80) bytes += 1;
            else if (c < 0x800) bytes += 2;
            else if (Character.isHighSurrogate(c) && i + 1 < source.length() && Character.isLowSurrogate(source.charAt(i + 1))) {
                offsets[++i] = bytes + 2;
                bytes += 4;
            } else bytes += 3;
        }
        offsets[source.length()] = bytes;
        return offsets;
    }

    /** What Features.cs writes for JsonLd(), as a JSON value. */
    static JsonValue jsonLdDump(StructuredData data, int[] bytes) {
        List<JsonValue> items = new ArrayList<>();
        for (StructuredItem item : data.items()) {
            List<String> names = new ArrayList<>();
            List<JsonValue> getters = new ArrayList<>();
            for (Map.Entry<String, JsonValue> property : item.value().properties()) {
                String name = property.getKey();
                if (names.contains(name)) continue; // a repeated property: the getters read the last one
                names.add(name);
                java.math.BigDecimal decimal = item.getDecimal(name);
                List<JsonValue> found = new ArrayList<>();
                for (StructuredItem i : item.getItems(name)) found.add(shortItem(i));
                getters.add(obj(
                    "string", str(item.getString(name)),
                    "strings", strings(item.getStrings(name)),
                    "decimal", str(decimal == null ? null : decimal.toPlainString()),
                    "url", str(item.getUrl(name)),
                    "urls", strings(item.getUrls(name)),
                    "items", JsonValue.array(found)));
            }
            items.add(obj(
                "types", strings(item.types()),
                "id", str(item.id()),
                "position", JsonValue.number(String.valueOf(bytes[item.position()])),
                "value", item.value(),
                "getters", JsonValue.object(names, getters)));
        }

        List<JsonValue> errors = new ArrayList<>();
        for (StructuredDataError e : data.errors()) errors.add(JsonValue.number(String.valueOf(bytes[e.position()])));

        java.util.TreeSet<String> types = new java.util.TreeSet<>();
        java.util.TreeSet<String> ids = new java.util.TreeSet<>();
        for (StructuredItem item : data.items()) collect(item.value(), types, ids, 0);
        List<String> typeNames = new ArrayList<>(types);
        List<JsonValue> found = new ArrayList<>();
        for (String type : typeNames) {
            List<JsonValue> list = new ArrayList<>();
            for (StructuredItem i : data.findAll(type)) list.add(shortItem(i));
            found.add(JsonValue.array(list));
        }
        List<String> idNames = new ArrayList<>(ids);
        List<JsonValue> byId = new ArrayList<>();
        for (String id : idNames) {
            StructuredItem i = data.findById(id);
            byId.add(i == null ? JsonValue.NULL : shortItem(i));
        }
        return obj("items", JsonValue.array(items), "errors", JsonValue.array(errors),
            "findAll", JsonValue.object(typeNames, found), "findById", JsonValue.object(idNames, byId));
    }

    static JsonValue shortItem(StructuredItem item) {
        return obj("types", strings(item.types()), "id", str(item.id()), "value", item.value());
    }

    static void collect(JsonValue value, java.util.Set<String> types, java.util.Set<String> ids, int depth) {
        if (depth > 64) return;
        if (value.isArray()) {
            for (JsonValue v : value.items()) collect(v, types, ids, depth + 1);
            return;
        }
        if (!value.isObject()) return;
        for (Map.Entry<String, JsonValue> p : value.properties()) {
            if (p.getKey().equals("@type")) {
                if (p.getValue().isString()) types.add(p.getValue().asString());
                else if (p.getValue().isArray()) {
                    for (JsonValue t : p.getValue().items()) if (t.isString()) types.add(t.asString());
                }
            } else if (p.getKey().equals("@id") && p.getValue().isString()) {
                ids.add(p.getValue().asString());
            } else {
                collect(p.getValue(), types, ids, depth + 1);
            }
        }
    }

    static JsonValue str(String s) {
        return s == null ? JsonValue.NULL : JsonValue.string(s);
    }

    static JsonValue strings(List<String> list) {
        List<JsonValue> values = new ArrayList<>();
        for (String s : list) values.add(JsonValue.string(s));
        return JsonValue.array(values);
    }

    static JsonValue obj(Object... pairs) {
        List<String> names = new ArrayList<>();
        List<JsonValue> values = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            names.add((String) pairs[i]);
            values.add((JsonValue) pairs[i + 1]);
        }
        return JsonValue.object(names, values);
    }

    /** Where two texts part, with some context. */
    static String firstDifference(String got, String want) {
        int i = 0;
        while (i < got.length() && i < want.length() && got.charAt(i) == want.charAt(i)) i++;
        int from = Math.max(0, i - 120);
        return "  at " + i + "\n  java: " + got.substring(from, Math.min(got.length(), i + 120)).replace("\n", "\u23CE")
            + "\n  .net: " + want.substring(from, Math.min(want.length(), i + 120)).replace("\n", "\u23CE");
    }

    /** What Features.cs writes, in the shape MiniJson reads it. */
    static Map<String, Object> dump(HtmlDocument doc) {
        List<Object> attributes = new ArrayList<>();
        for (int i = 0; i < doc.size(); i++) {
            List<TagAttribute> list = doc.node(i).attributes();
            if (list.isEmpty()) continue;
            List<Object> row = new ArrayList<>();
            for (TagAttribute a : list) row.add(Arrays.asList(a.name(), a.value(), a.body(), a.hasValue()));
            attributes.add(Arrays.asList((long) i, row));
        }

        List<Object> forms = new ArrayList<>();
        for (HtmlForm form : doc.forms()) {
            List<Object> controls = new ArrayList<>();
            List<Object> bySubmitter = new ArrayList<>();
            for (HtmlNode c : form.controls()) {
                controls.add((long) c.index());
                bySubmitter.add(Arrays.asList((long) c.index(), pairs(form.fields(c))));
            }
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("tag", (long) form.node().index());
            f.put("action", form.action());
            f.put("method", form.method());
            f.put("enctype", form.enctype());
            f.put("controls", controls);
            f.put("fields", pairs(form.fields()));
            f.put("fieldsBySubmitter", bySubmitter);
            forms.add(f);
        }

        List<Object> formOf = new ArrayList<>();
        for (int i = 0; i < doc.size(); i++) {
            HtmlForm f = doc.node(i).form();
            if (f != null) formOf.add(Arrays.asList((long) i, (long) f.node().index()));
        }

        Map<String, Object> d = new LinkedHashMap<>();
        d.put("attributes", attributes);
        d.put("forms", forms);
        d.put("formOf", formOf);
        return d;
    }

    static List<Object> pairs(List<Map.Entry<String, String>> fields) {
        List<Object> list = new ArrayList<>();
        for (Map.Entry<String, String> f : fields) list.add(Arrays.asList(f.getKey(), f.getValue()));
        return list;
    }

    static String clip(Object v) {
        String s = String.valueOf(v);
        return s.length() > 2000 ? s.substring(0, 2000) + "..." : s;
    }

    /** The totals compared, for the record. */
    @Test
    @SuppressWarnings("unchecked")
    void counts() throws IOException {
        long attributes = 0;
        long forms = 0;
        long formOf = 0;
        long jsonLdItems = 0;
        long jsonLdErrors = 0;
        long articles = 0;
        long readable = 0;
        for (Path[] page : pages()) {
            Map<String, Object> want = (Map<String, Object>) MiniJson.parse(Files.readString(page[1], StandardCharsets.UTF_8));
            attributes += ((List<Object>) want.get("attributes")).size();
            forms += ((List<Object>) want.get("forms")).size();
            formOf += ((List<Object>) want.get("formOf")).size();
            Map<String, Object> jsonLd = (Map<String, Object>) want.get("jsonLd");
            jsonLdItems += ((List<Object>) jsonLd.get("items")).size();
            jsonLdErrors += ((List<Object>) jsonLd.get("errors")).size();
            if (want.get("article") != null) articles++;
            if (Boolean.TRUE.equals(want.get("probablyReadable"))) readable++;
        }
        System.out.println("feature conformance: " + pages().size() + " pages, " + attributes + " tags with attributes, "
            + forms + " forms, " + formOf + " tags with a form, " + jsonLdItems + " JSON-LD items, " + jsonLdErrors + " JSON-LD errors, " + articles + " articles, " + readable + " probably readable");
        assertTrue(attributes > 10000 && forms > 100 && formOf > 500 && jsonLdItems > 50 && jsonLdErrors > 5 && articles > 300 && readable > 10);
    }
}
