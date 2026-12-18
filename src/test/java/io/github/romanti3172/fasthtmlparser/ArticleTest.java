package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * article(): the main content of a page and its metadata, as Mozilla's Readability finds them (the .NET ArticleTests,
 * the Article cases of ArticleAndSanitizerHardeningTests and SanitizerAndReadabilityPackageTests), and the 130 test
 * pages of Mozilla Readability against what .NET gives for them.
 */
class ArticleTest {
    private static final String PARAGRAPH =
        "The quick brown fox jumps over the lazy dog, again and again, while the reporters watch, take notes, and ask "
            + "whether the dog will ever wake up, which, as everyone knows, it never does before noon.";

    private static String page(String head, String body) {
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">" + head + "</head><body>" + body + "</body></html>";
    }

    private static final String NEWS_BODY =
        "<nav class=\"menu\"><ul><li><a href=\"/\">Home</a></li><li><a href=\"/news\">News</a></li><li><a href=\"/sport\">Sport</a></li></ul></nav>"
            + "<div class=\"sidebar\"><h3>Popular</h3><ul><li><a href=\"/a\">Another story people read</a></li><li><a href=\"/b\">And one more story</a></li></ul></div>"
            + "<div id=\"main\"><article class=\"post\">"
            + "<h1>Foxes and dogs: a story of a long morning</h1>"
            + "<p class=\"byline\">By <a rel=\"author\" href=\"/authors/jane\">Jane Doe</a></p>"
            + "<p>" + PARAGRAPH + "</p>"
            + "<p style=\"color:red\" onclick=\"track()\">A second paragraph, with <a href=\"/more\">a link</a> and <b>bold</b> text, "
            + "long enough to count as a paragraph of the story and not as a caption, as the rules say.</p>"
            + "<img data-src=\"/img/fox.jpg\" src=\"data:image/gif;base64,R0lGODlhAQABAAAAACw=\" alt=\"A fox\">"
            + "<script>var tracking = 1;</script>"
            + "<p>" + PARAGRAPH + " " + PARAGRAPH + "</p>"
            + "<div class=\"share-buttons\"><a href=\"https://twitter.com/share\">Tweet</a> <a href=\"https://facebook.com/share\">Share</a></div>"
            + "<p hidden>A hidden paragraph that a reader does not see, so it is not a part of the article that is shown.</p>"
            + "</article></div>"
            + "<div id=\"comments\"><h3>Comments</h3><p>First! What a great story about a fox, I loved every word of it, really.</p></div>"
            + "<footer class=\"footer\"><p>Copyright 2026 Example News. All rights reserved. Terms of use and privacy policy.</p></footer>";

    @Test
    void theArticle_IsTheStory_WithoutTheRestOfThePage() {
        ReadableArticle article = HtmlDocument.parse(page("<title>Foxes and dogs: a story of a long morning | Example News</title>", NEWS_BODY),
            "https://news.example.com/2026/11/foxes").article();

        assertNotNull(article);
        String text = article.textContent();
        assertTrue(text.contains("The quick brown fox jumps over the lazy dog"), text);
        assertTrue(text.contains("A second paragraph"), text);
        for (String notArticle : new String[] {"Home", "Popular", "First!", "Copyright", "tracking", "hidden paragraph", "Tweet"}) {
            assertFalse(text.contains(notArticle), notArticle + " in: " + text);
        }

        // clean HTML: no scripts, handlers, styles, classes; the links and the lazy image absolute
        String content = article.content();
        assertFalse(Pattern.compile("onclick|style=|class=|<script", Pattern.CASE_INSENSITIVE).matcher(content).find(), content);
        assertTrue(content.contains("<a href=\"https://news.example.com/more\">a link</a>"), content);
        assertTrue(content.contains("<img src=\"https://news.example.com/img/fox.jpg\" alt=\"A fox\">"), content);
        assertTrue(article.markdown().contains("[a link](https://news.example.com/more)"), article.markdown());
        assertTrue(article.markdown().contains("![A fox](https://news.example.com/img/fox.jpg)"), article.markdown());

        assertEquals("Foxes and dogs: a story of a long morning", article.title());
        assertEquals("By Jane Doe", article.byline()); // the text of the byline element, as Readability takes it
        assertEquals("en", article.language());
        assertEquals(article.textContent().length(), article.length());
        assertTrue(article.excerpt().startsWith("The quick brown fox"), article.excerpt());
    }

    @Test
    void metadata_FromJsonLd_ComesFirst() {
        String jsonLd =
            "<script type=\"application/ld+json\">{\"@context\":\"https://schema.org\",\"@graph\":[{\"@type\":\"WebSite\",\"name\":\"Site\"},"
                + "{\"@type\":\"NewsArticle\",\"headline\":\"Foxes and dogs\",\"author\":[{\"@type\":\"Person\",\"name\":\"Jane Doe\"},{\"name\":\"John Roe\"}],"
                + "\"datePublished\":\"2026-11-20T08:00:00Z\",\"description\":\"What the fox did.\",\"publisher\":{\"name\":\"Example News\"},"
                + "\"image\":{\"@type\":\"ImageObject\",\"url\":\"/img/lead.jpg\"}}]}</script>";
        String meta =
            "<meta property=\"og:title\" content=\"OG title\"><meta property=\"og:site_name\" content=\"OG site\">"
                + "<meta name=\"author\" content=\"Meta Author\"><meta property=\"og:image\" content=\"https://cdn.example.com/og.jpg\">";

        ReadableArticle article = HtmlDocument.parse(page("<title>Page title</title>" + jsonLd + meta, NEWS_BODY),
            "https://news.example.com/2026/11/foxes").article();

        assertNotNull(article);
        assertEquals("Foxes and dogs", article.title());
        assertEquals("Jane Doe, John Roe", article.byline());
        assertEquals("What the fox did.", article.excerpt());
        assertEquals("Example News", article.siteName());
        assertEquals("2026-11-20T08:00:00Z", article.publishedTime());
        assertEquals("https://news.example.com/img/lead.jpg", article.image());
    }

    @Test
    void metadata_FromJsonLd_References_LeaveItToTheMetaTags_Yoast() {
        // Yoast gives the author, the publisher and the image as {"@id"} references into the graph. They are not
        // followed, as in Readability: the publisher is the company, not the site, and the "primaryimage" may be any
        // picture of the text, so og:site_name and og:image win
        String jsonLd =
            "<script type=\"application/ld+json\">{\"@context\":\"https://schema.org\",\"@graph\":["
                + "{\"@type\":\"Article\",\"@id\":\"https://news.example.com/foxes/#article\",\"headline\":\"Foxes and dogs\","
                + "\"author\":{\"@id\":\"https://news.example.com/#/schema/person/jane\"},\"publisher\":{\"@id\":\"https://news.example.com/#organization\"},"
                + "\"image\":{\"@id\":\"https://news.example.com/foxes/#primaryimage\"},\"datePublished\":\"2026-11-20T08:00:00+00:00\"},"
                + "{\"@type\":\"ImageObject\",\"@id\":\"https://news.example.com/foxes/#primaryimage\",\"url\":\"https://news.example.com/img/lead.jpg\"},"
                + "{\"@type\":\"Organization\",\"@id\":\"https://news.example.com/#organization\",\"name\":\"Example News\"},"
                + "{\"@type\":\"Person\",\"@id\":\"https://news.example.com/#/schema/person/jane\",\"name\":\"Jane Doe\"}]}</script>";
        String meta = "<meta property=\"og:site_name\" content=\"OG site\"><meta property=\"og:image\" content=\"https://cdn.example.com/og.jpg\">";

        ReadableArticle article = HtmlDocument.parse(page("<title>Page title</title>" + jsonLd + meta, NEWS_BODY), "https://news.example.com/foxes/").article();

        assertNotNull(article);
        assertEquals("Foxes and dogs", article.title());
        assertEquals("2026-11-20T08:00:00+00:00", article.publishedTime());
        assertEquals("OG site", article.siteName());
        assertEquals("https://cdn.example.com/og.jpg", article.image());
    }

    @Test
    void metadata_FromJsonLd_AsSitesWriteIt() {
        // a raw line break in a string and a trailing semicolon: not JSON, read anyway
        String jsonLd = "<script type=\"application/ld+json\">\n{\"@type\":\"NewsArticle\",\"headline\":\"Foxes and dogs\","
            + "\"description\":\"What the fox\ndid.\",\"author\":\"Jane Doe\"};\n</script>";

        ReadableArticle article = HtmlDocument.parse(page("<title>Page title</title>" + jsonLd, NEWS_BODY), "https://news.example.com/x").article();

        assertNotNull(article);
        assertEquals("Foxes and dogs", article.title());
        assertEquals("What the fox did.", article.excerpt());
        assertEquals("Jane Doe", article.byline());
    }

    @Test
    void image_IsTheImage_NotItsTypeOrSize() {
        // og:image:type came after og:image and took its place: "image/jpeg" as the address of the image
        String meta = "<meta property=\"og:image\" content=\"https://cdn.example.com/lead.webp\">"
            + "<meta property=\"og:image:width\" content=\"1920\"><meta property=\"og:image:type\" content=\"image/jpeg\">"
            + "<meta property=\"og:title:alt\" content=\"not the title\"><meta property=\"og:title\" content=\"The title\">";
        ReadableArticle article = HtmlDocument.parse(page(meta, NEWS_BODY), "https://news.example.com/x").article();

        assertNotNull(article);
        assertEquals("https://cdn.example.com/lead.webp", article.image());
        assertEquals("The title", article.title());
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "data:image/svg+xml,<svg onload=alert(1)>", "vbscript:x"})
    void image_IsAWebAddressOnly(String image) {
        String meta = "<meta property=\"og:image\" content=\"" + image + "\">";
        assertNull(HtmlDocument.parse(page(meta, NEWS_BODY), "https://news.example.com/x").article().image());
        assertNull(HtmlDocument.parse(page(meta, NEWS_BODY)).article().image());
        assertEquals("/img/a.png", HtmlDocument.parse(page("<meta property=\"og:image\" content=\"/img/a.png\">", NEWS_BODY)).article().image());
    }

    @Test
    void metadata_FromMetaTags_WhenThereIsNoJsonLd() {
        String meta =
            "<meta property=\"og:title\" content=\"The &amp; title\"><meta property=\"og:site_name\" content=\"Example News\">"
                + "<meta name=\"author\" content=\"Meta Author\"><meta property=\"article:published_time\" content=\"2026-11-21\">"
                + "<meta name=\"description\" content=\"A description.\"><meta name=\"twitter:image\" content=\"/t.jpg\">"
                + "<script type=\"application/ld+json\">{ broken json</script>";

        ReadableArticle article = HtmlDocument.parse(page("<title>Page title</title>" + meta, NEWS_BODY), "https://news.example.com/x").article();

        assertNotNull(article);
        assertEquals("The & title", article.title());
        assertEquals("Meta Author", article.byline());
        assertEquals("A description.", article.excerpt());
        assertEquals("Example News", article.siteName());
        assertEquals("2026-11-21", article.publishedTime());
        assertEquals("https://news.example.com/t.jpg", article.image());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
        "A long article title about foxes | Example News#A long article title about foxes",
        "Example News - A long article title about foxes and dogs#A long article title about foxes and dogs",
        "Example News: A long article title about foxes#A long article title about foxes",
        "Short | Site#Short | Site",
    })
    void title_WithoutTheSiteName(String title, String expected) {
        ReadableArticle article = HtmlDocument.parse(page("<title>" + title + "</title>",
            "<div><p>" + PARAGRAPH + "</p><p>" + PARAGRAPH + "</p></div>")).article();

        assertNotNull(article);
        assertEquals(expected, article.title());
    }

    @Test
    void aPageWithoutText_HasNoArticle() {
        assertNull(HtmlDocument.parse("").article());
        assertNull(HtmlDocument.parse("<html><body><script>x()</script><img src=a.png></body></html>").article());
        assertNull(Html.article(null, null));
        assertNull(Html.article("", "https://example.com/"));
    }

    @Test
    void aShortPage_StillGivesItsText() {
        // less than 500 chars: Readability tries again with fewer rules and takes the longest result
        ReadableArticle article = HtmlDocument.parse(page("<title>Note</title>",
            "<div class=\"comment\"><p>Only a short note here, in a part named comment.</p></div>")).article();

        assertNotNull(article);
        assertEquals("Only a short note here, in a part named comment.", article.textContent());
    }

    @Test
    void dataTables_AreKept_LayoutListsOfLinksAreNot() {
        String rows = IntStream.rangeClosed(1, 12)
            .mapToObj(i -> "<tr><td>Fox " + i + "</td><td>" + (i * 3) + " kg</td><td>Forest</td></tr>").collect(Collectors.joining());
        String body = "<div class=\"content\"><p>" + PARAGRAPH + "</p><table><tr><th>Name</th><th>Weight</th><th>Home</th></tr>" + rows + "</table>"
            + "<p>" + PARAGRAPH + "</p><ul class=\"related\"><li><a href=\"/1\">Related one</a></li><li><a href=\"/2\">Related two</a></li></ul></div>";

        ReadableArticle article = HtmlDocument.parse(page("<title>Foxes by weight in a forest near us</title>", body)).article();

        assertNotNull(article);
        assertTrue(article.content().contains("<th>Weight</th>"), article.content());
        assertTrue(article.markdown().contains("| Fox 12 | 36 kg | Forest |"), article.markdown());
        assertFalse(article.textContent().contains("Related one"), article.content());
    }

    @Test
    void isProbablyReadable_ForAnArticle_NotForAListOfLinks() {
        assertTrue(HtmlDocument.parse(page("", NEWS_BODY)).isProbablyReadable());
        assertTrue(HtmlDocument.parse(page("", NEWS_BODY)).isProbablyReadable(100, 5));

        String links = IntStream.rangeClosed(1, 50).mapToObj(i -> "<li><a href=\"/" + i + "\">Story number " + i + "</a></li>")
            .collect(Collectors.joining());
        assertFalse(HtmlDocument.parse(page("", "<ul>" + links + "</ul>")).isProbablyReadable());
        assertFalse(HtmlDocument.parse(page("", "<p hidden>" + PARAGRAPH + PARAGRAPH + PARAGRAPH + "</p>")).isProbablyReadable());
        assertFalse(Html.isProbablyReadable(null));
        assertFalse(Html.isProbablyReadable(""));
    }

    @Test
    void htmlArticle_IsTheArticleOfTheParsedPage() {
        String html = "<html><head><title>A title of the story about foxes</title></head><body><nav><a href=/>Home</a></nav>"
            + "<article><p>The quick brown fox jumps over the lazy dog, again and again, while the reporters watch, take notes, and ask.</p>"
            + "<p>A second paragraph, long enough to count as one, with <a href=\"/more\">a link</a> in it, as the rules say.</p></article></body></html>";

        ReadableArticle article = Html.article(html, "https://example.com/news/1");
        ReadableArticle expected = HtmlDocument.parse(html, "https://example.com/news/1").article();

        assertNotNull(article);
        assertNotNull(expected);
        assertEquals(expected.content(), article.content());
        assertEquals(expected.title(), article.title());
        assertTrue(article.markdown().contains("[a link](https://example.com/more)"), article.markdown());

        assertFalse(Html.isProbablyReadable(html));
        assertTrue(Html.isProbablyReadable(html, 50, 5));
    }

    @Test
    void theTestPages_GiveAnArticleOrNothing_AndNeverThrow() throws IOException {
        int pages = 0;
        for (String dir : new String[] {"books", "quotes", "webscraper"}) {
            try (Stream<Path> files = Files.list(Path.of("testdata", dir))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".html")).sorted().collect(Collectors.toList())) {
                    ReadableArticle article = HtmlDocument.parse(Files.readString(file, StandardCharsets.UTF_8), "https://example.com/" + dir + "/").article();
                    pages++;
                    if (article == null) continue;
                    assertTrue(article.length() > 0, file.toString());
                    assertNotNull(article.markdown());
                }
            }
        }
        assertTrue(pages > 5);
    }

    // ----- hostile markup -----

    @TestFactory
    Stream<DynamicTest> hostileMarkup_IsReadInLinearTime() {
        return SanitizerHardeningTest.hostile().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            String name = e.getKey();
            HtmlDocument doc = HtmlDocument.parse("<html><body>" + e.getValue().get() + "</body></html>");

            // Milliseconds when linear, well under the limit on a slow CI runner; the test does not wait for a
            // quadratic run.
            ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r);
                t.setDaemon(true);
                return t;
            });
            try {
                Future<?> running = executor.submit(() -> {
                    ReadableArticle article = doc.article();
                    if (article != null) article.markdown();
                    return doc.isProbablyReadable();
                });
                try {
                    running.get(10, TimeUnit.SECONDS);
                } catch (TimeoutException t) {
                    running.cancel(true);
                    fail("not done in 10 s: " + name);
                }
            } finally {
                executor.shutdownNow();
            }
        }));
    }

    // ----- Mozilla's test pages -----

    /**
     * The test pages of Mozilla Readability (github.com/mozilla/readability, test/test-pages; Apache License 2.0) are
     * not in this repository: what .NET gives for them is, in testdata/features/expected-articles. To check against
     * them, clone that repository and set FHP_READABILITY_PAGES to its test/test-pages folder (CI does). Every field
     * of every page must be the same as in .NET.
     */
    @TestFactory
    Stream<DynamicTest> mozillaTestPages_GiveWhatDotNetGives() throws IOException {
        Path root = mozillaPages();
        assumeTrue(root != null, "FHP_READABILITY_PAGES is not set: see the comment of this test");
        List<Path> expected;
        try (Stream<Path> files = Files.list(Path.of("testdata", "features", "expected-articles"))) {
            expected = files.sorted().collect(Collectors.toList());
        }
        assertEquals(130, expected.size());
        return expected.stream().map(want -> DynamicTest.dynamicTest(want.getFileName().toString(), () -> {
            String name = want.getFileName().toString().replaceFirst("\\.json$", "");
            HtmlDocument doc = HtmlDocument.parse(readPage(root.resolve(name).resolve("source.html")), "http://fakehost/test/page.html");
            @SuppressWarnings("unchecked")
            Map<String, Object> w = (Map<String, Object>) MiniJson.parse(Files.readString(want, StandardCharsets.UTF_8));
            List<String> problems = FeatureConformanceTest.articleProblems(doc, w);
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }));
    }

    /** The pages as .NET's File.ReadAllText reads them: UTF-8, a bad byte as U+FFFD, without the byte order mark. */
    static String readPage(Path file) throws IOException {
        String s = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return s.startsWith("﻿") ? s.substring(1) : s;
    }

    static Path mozillaPages() {
        String root = System.getenv("FHP_READABILITY_PAGES");
        if (root == null || root.isEmpty() || !Files.isDirectory(Path.of(root))) return null;
        return Path.of(root);
    }

    /**
     * Readability's own expectations for its pages, as the .NET test checks them: the text word by word (F1, at least
     * 0.98 on average) and the metadata field by field (97 % the same). A measure of the method, not of the port.
     */
    @Test
    void mozillaTestPages_AreCloseToReadability() throws IOException {
        Path root = mozillaPages();
        assumeTrue(root != null, "FHP_READABILITY_PAGES is not set");
        double sum = 0;
        int pages = 0;
        int fields = 0;
        int same = 0;
        List<String> report = new ArrayList<>();
        List<Path> dirs;
        try (Stream<Path> list = Files.list(root)) {
            dirs = list.filter(Files::isDirectory).sorted().collect(Collectors.toList());
        }
        for (Path dir : dirs) {
            String source = readPage(dir.resolve("source.html"));
            String expected = Html.toText(readPage(dir.resolve("expected.html")));
            JsonValue metadata = JsonValue.parse(readPage(dir.resolve("expected-metadata.json")));
            ReadableArticle article = HtmlDocument.parse(source, "http://fakehost/test/page.html").article();
            double f1 = f1(article == null ? "" : Html.toText(article.content()), expected == null ? "" : expected);
            sum += f1;
            pages++;
            if (f1 < 0.8) report.add(dir.getFileName() + ": F1 " + f1);

            Map<String, String> got = new HashMap<>();
            got.put("title", article == null ? null : article.title());
            got.put("byline", article == null ? null : article.byline());
            got.put("excerpt", article == null ? null : article.excerpt());
            got.put("siteName", article == null ? null : article.siteName());
            got.put("publishedTime", article == null ? null : article.publishedTime());
            got.put("lang", article == null ? null : article.language());
            for (Map.Entry<String, String> field : got.entrySet()) {
                JsonValue want = metadata.get(field.getKey());
                if (want == null || !want.isString()) continue;
                fields++;
                String value = field.getValue() == null ? "" : field.getValue();
                if (spaces(want.asString()).equals(spaces(value))) same++;
            }
        }
        double mean = sum / pages;
        System.out.printf("%d Mozilla pages: mean F1 %.3f, metadata %d/%d%n", pages, mean, same, fields);
        assertTrue(mean >= 0.98, String.join("\n", report));
        assertTrue((double) same / fields >= 0.97);
    }

    private static String spaces(String s) {
        return ArticleExtractor.replaceSpaces(s, " ").trim();
    }

    private static double f1(String actual, String expected) {
        List<String> a = words(actual);
        List<String> e = words(expected);
        if (a.isEmpty() && e.isEmpty()) return 1;
        Map<String, Integer> bag = new HashMap<>();
        for (String w : e) bag.merge(w, 1, Integer::sum);
        int common = 0;
        for (String w : a) {
            Integer n = bag.get(w);
            if (n != null && n > 0) {
                bag.put(w, n - 1);
                common++;
            }
        }
        if (common == 0) return 0;
        double precision = (double) common / a.size();
        double recall = (double) common / e.size();
        return 2 * precision * recall / (precision + recall);
    }

    private static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for (String w : Pattern.compile("\\W+", Pattern.UNICODE_CHARACTER_CLASS).split(text.toLowerCase(java.util.Locale.ROOT))) {
            if (!w.isEmpty()) words.add(w);
        }
        return words;
    }
}
