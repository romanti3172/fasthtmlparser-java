package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * sanitize() on hostile markup: linear time, nothing throws, a second pass changes nothing (the sanitizer cases of the
 * .NET ArticleAndSanitizerHardeningTests). Before .NET 1.8.1 the sanitizer looked through all the open elements at
 * every block: 6 s for 100,000 nested divs (1 MB).
 */
class SanitizerHardeningTest {
    private static final int MANY = 100_000;

    static Map<String, Supplier<String>> hostile() {
        Map<String, Supplier<String>> m = new LinkedHashMap<>();
        m.put("deep divs", () -> "<div>".repeat(MANY) + "text, with commas" + "</div>".repeat(MANY));
        m.put("deep divs with line breaks", () -> "<div>x<br>".repeat(MANY / 4) + "</div>".repeat(MANY / 4));
        m.put("deep headings", () -> "<title>A title of the page here</title>" + "<h2>".repeat(MANY) + "x" + "</h2>".repeat(MANY));
        m.put("deep bylines", () -> "<div class=\"author\">".repeat(MANY) + "x" + "</div>".repeat(MANY));
        m.put("deep articles", () -> "<article>".repeat(MANY / 4) + "text of an article, long enough to count. ".repeat(10) + "</article>".repeat(MANY / 4));
        m.put("deep spans", () -> "<span>".repeat(MANY) + "x");
        m.put("unclosed paragraphs", () -> "<p>a".repeat(MANY));
        m.put("unclosed list items", () -> "<ul>" + "<li>a".repeat(MANY));
        m.put("unclosed cells", () -> "<table><tr><td>a".repeat(MANY / 4));
        m.put("cells out of tables", () -> "<p><td><div>a".repeat(MANY / 4));
        m.put("many paragraphs", () -> "<div>" + "<div class=\"x\"><p>Some text, with commas, long enough to count as a paragraph.</p></div>".repeat(MANY / 4) + "</div>");
        m.put("unclosed fonts", () -> "<font>".repeat(MANY) + "<p>x".repeat(MANY / 10));
        m.put("paragraphs in buttons", () -> "<p>a<button>".repeat(MANY / 4) + "<div>b");
        return m;
    }

    @TestFactory
    Stream<DynamicTest> hostileMarkup_IsSanitizedInLinearTime() {
        return hostile().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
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
                Future<String> running = executor.submit(() -> doc.sanitize());
                String sanitized;
                try {
                    sanitized = running.get(10, TimeUnit.SECONDS);
                } catch (TimeoutException t) {
                    running.cancel(true);
                    fail("not done in 10 s: " + name);
                    return;
                }
                assertEquals(sanitized, Html.sanitize(sanitized), name);
            } finally {
                executor.shutdownNow();
            }
        }));
    }

    @Test
    void deepDivs_TakeMillisecondsNotSeconds() {
        // 100,000 nested divs, 1 MB: 6 s before the .NET fix, some milliseconds after it
        HtmlDocument doc = HtmlDocument.parse("<div>".repeat(MANY) + "x" + "</div>".repeat(MANY));
        doc.sanitize(); // warm up
        long start = System.nanoTime();
        String result = doc.sanitize();
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertTrue(ms < 2000, ms + " ms");
        assertTrue(result.contains("x"));
    }
}
