package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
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
 * markdown() on hostile, broken and random markup: it takes linear time, the result stays in proportion to the page,
 * nothing throws (the cases of the .NET MarkdownHardeningTests).
 */
class MarkdownHardeningTest {
    private static final int MANY = 100_000;

    private static String repeat(String s, int count) {
        return s.repeat(count);
    }

    /** Markup on which a naive conversion takes quadratic time, recursion as deep as the page, or megabytes of padding. */
    static Map<String, Supplier<String>> hostile() {
        Map<String, Supplier<String>> m = new LinkedHashMap<>();
        m.put("deep quotes", () -> repeat("<blockquote>", MANY) + "x" + repeat("</blockquote>", MANY));
        m.put("deep lists", () -> repeat("<ul><li>", MANY) + "x");
        m.put("deep lists with text", () -> repeat("<ol start=999999999><li>a", MANY));
        m.put("deep definitions", () -> repeat("<dl><dd>a", MANY));
        m.put("deep bold", () -> repeat("<b>", MANY) + "x" + repeat("</b>", MANY));
        m.put("deep divs", () -> repeat("<div>", MANY) + "x" + repeat("</div>", MANY));
        m.put("headings in headings", () -> repeat("<h1>", MANY) + "x");
        m.put("pairs over many blocks", () -> "<b><i><del><q><sub><sup><a href=x>" + repeat("<p>a</p>", MANY));
        m.put("unclosed links", () -> repeat("<a href=x>y", MANY));
        m.put("line breaks", () -> repeat("<br>", MANY) + "x" + repeat("<p><br>a<br></p>", MANY));
        m.put("stray end tags", () -> repeat("</div></p></b>", MANY));
        m.put("special chars", () -> repeat("&amp;*_[]`<~|\\#-+>1.", MANY));
        m.put("special chars at block starts", () -> repeat("<p># - + > 1. ===</p><li>---</li>", MANY));
        m.put("code spans", () -> repeat("<code>`</code><code>a|b</code>", MANY));
        m.put("long runs of backticks", () -> "<code>" + repeat("`", MANY) + "</code><pre>" + repeat("`", MANY) + "\n" + repeat("`\n", MANY) + "</pre>");
        m.put("pre in pre", () -> repeat("<pre>", MANY) + "x");
        m.put("a table per cell", () -> repeat("<table><tr><td>", MANY / 4) + "x");
        m.put("many rows", () -> "<table>" + repeat("<tr><td>a<td>b", MANY) + "</table>");
        m.put("wide cells", () -> repeat("<table><tr><td colspan=1000>a<td>b</table>", MANY / 10));
        m.put("wide and tall cells", () -> "<table><tr>" + repeat("<td rowspan=65534 colspan=1000>a", 50) + repeat("<tr><td>c", MANY) + "</table>");
        m.put("a tall cell in every row", () -> "<table>" + repeat("<tr><td rowspan=65534>a<td>b", MANY / 10) + "</table>");
        m.put("rows of growing width", () -> {
            StringBuilder b = new StringBuilder("<table>");
            for (int n = 1; n <= 400; n++) b.append("<tr>").append(repeat("<td>a", n));
            return b.append("</table>").toString();
        });
        m.put("lists in cells", () -> "<table><tr><td>a<td>" + repeat("<ul><li>x", MANY / 10) + "</table>");
        m.put("captions", () -> "<table>" + repeat("<caption>c</caption>", MANY) + "<tr><td>a<td>b</table>");
        m.put("images", () -> repeat("<img src='a b(c' alt='[x]' title='\"t\"'>", MANY));
        m.put("long attribute values", () -> "<a href=\"" + repeat("a(", MANY) + "\" title=\"" + repeat("\"\\", MANY) + "\">x</a>");
        return m;
    }

    @TestFactory
    Stream<DynamicTest> hostileMarkup_IsConvertedInLinearTime() {
        return hostile().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            String name = e.getKey();
            String html = e.getValue().get();
            HtmlDocument doc = HtmlDocument.parse(html);

            // Milliseconds when linear, under a second on a slow CI runner; the test does not wait for a quadratic run
            // to finish. Both conversions are timed.
            ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r);
                t.setDaemon(true);
                return t;
            });
            try {
                Future<String[]> converting = executor.submit(() -> new String[] {doc.markdown(), doc.markdown()});
                String[] result;
                try {
                    result = converting.get(5, TimeUnit.SECONDS);
                } catch (TimeoutException t) {
                    converting.cancel(true);
                    fail("not converted twice in 5 s: " + name);
                    return;
                }

                // What a page can grow by most is the prefix of nested quotes and lists, at most 64 chars before every
                // line, also before the blank line between two paragraphs: some 130 chars for "<p>x".
                assertTrue(result[0].length() <= 40L * html.length() + 4096,
                    name + ": " + html.length() + " chars of HTML gave " + result[0].length() + " of Markdown");
                assertEquals(result[0], result[1], name);
            } finally {
                executor.shutdownNow();
            }
        }));
    }

    @Test
    void deepNesting_IsIndentedUpToALimit() {
        // 40 lists in each other: the first 32 are indented by two chars each, the rest stay at that depth
        String deep = Html.toMarkdown(repeat("<ul><li>level", 40));
        String[] lines = deep.split("\n", -1);
        assertEquals(40, lines.length);
        assertEquals("- level", lines[0]);
        assertEquals(" ".repeat(62) + "- level", lines[31]);
        assertEquals(" ".repeat(64) + "level", lines[32]);
        assertEquals(" ".repeat(64) + "level", lines[39]);

        // lists numbered from 999,999,999: eleven chars each, so five of them fit
        String wide = Html.toMarkdown(repeat("<ol start=999999999><li>n", 8) + repeat("<br>line", 3));
        for (String line : wide.split("\n", -1)) assertTrue(line.length() <= 64 + 16, wide);
        assertTrue(wide.contains(" ".repeat(44) + "999999999. n"), wide);
    }

    @Test
    void hostileMarkup_KeepsItsText() {
        // what is too deep to be indented or too wide to be a table is still there
        assertTrue(Html.toMarkdown(repeat("<blockquote><ul><li>", 5000) + "the text").contains("the text"));
        assertTrue(Html.toMarkdown(repeat("<table><tr><td colspan=1000>a<td>b</table>", 5000) + "the text").contains("the text"));

        String wide = Html.toMarkdown("<table><tr>" + repeat("<td rowspan=65534 colspan=1000>a", 50) + repeat("<tr><td>cell", 1000) + "</table>");
        assertEquals(1000, wide.split("cell", -1).length - 1);
    }

    @Test
    void page_CutAnywhere_IsConverted() throws IOException {
        // a page that was not loaded to its end, cut inside a tag, an attribute, an entity, a table
        for (String[] fixture : MarkdownTest.FIXTURES) {
            String html = MarkdownTest.read(fixture[0]);
            Random random = new Random(html.length());

            for (int n = 0; n < 60; n++) {
                String cut = html.substring(0, random.nextInt(html.length()));
                String markdown = Html.toMarkdown(cut);
                if (markdown == null) markdown = "";
                assertFalse(markdown.startsWith("\n") || markdown.endsWith("\n") || markdown.endsWith(" "),
                    fixture[0] + " cut at " + cut.length());
            }
        }
    }

    private static final String[] PIECES = {
        "<div>", "</div>", "<p>", "</p>", "<h1>", "</h1>", "<h3>", "</h3>", "<blockquote>", "</blockquote>",
        "<ul>", "</ul>", "<ol>", "</ol>", "<li>", "</li>", "<dl>", "<dt>", "<dd>", "</dl>", "<pre>", "</pre>", "<hr>", "<br>",
        "<b>", "</b>", "<i>", "</i>", "<del>", "</del>", "<a href=\"/u\">", "<a href='x y(z'>", "</a>", "<code>", "</code>",
        "<span>", "</span>", "<q>", "</q>", "<sub>", "</sub>", "<img src=\"i.png\" alt=\"a]b\">", "<input type=checkbox>",
        "<table>", "</table>", "<tr>", "</tr>", "<td>", "</td>", "<th>", "<td colspan=3 rowspan=2>", "<caption>", "<thead>", "</thead>",
        "<script>", "</script>", "<!-- c -->", "<svg>", "</svg>", "<x-y>", "</x-y>", "<", ">", "</", "<a href=",
        "text", " ", "\n", "word ", "1. ", "- ", "# ", "> ", "*", "_", "`", "[x]", "(y)", "|", "~~", "\\", "&amp;", "&lt;b&gt;",
        "&#42;", "&nbsp;", "---", "é", "日本", "😀",
    };

    @Test
    void randomMarkup_IsConverted() {
        Random random = new Random(20261120);
        StringBuilder html = new StringBuilder();

        for (int n = 0; n < 4000; n++) {
            html.setLength(0);
            int length = 1 + random.nextInt(79);
            for (int i = 0; i < length; i++) html.append(PIECES[random.nextInt(PIECES.length)]);

            String source = html.toString();
            HtmlDocument doc = HtmlDocument.parse(source);
            String markdown;
            try {
                markdown = doc.markdown();
            } catch (RuntimeException e) {
                throw new AssertionError(e + " on: " + source, e);
            }

            // no line break at the ends, no line that ends with a space other than the two of a line break
            assertFalse(markdown.startsWith("\n") || markdown.endsWith("\n") || markdown.endsWith(" "), source);
            boolean inCode = markdown.contains("```"); // the lines of a code block are as they are written in the page
            for (String line : markdown.split("\n", -1)) {
                if (line.endsWith(" ") && !line.endsWith("  ") && !inCode) fail("a line ends with a space: [" + line + "]\n" + source);
                if (line.endsWith("   ") && !inCode) fail("a line ends with three spaces: [" + line + "]\n" + source);
            }

            // every tag gives the same Markdown again (nothing is left over from one conversion to the next)
            for (int i = 0; i < Math.min(5, doc.size()); i++) assertEquals(doc.node(i).markdown(), doc.node(i).markdown(), source);
        }
    }
}
