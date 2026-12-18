// HTML sanitizer: fasthtmlparser's sanitize() against the OWASP Java HTML Sanitizer (Sanitizers.FORMATTING, BLOCKS,
// LINKS, IMAGES and TABLES) and jsoup's Jsoup.clean with Safelist.relaxed(). Every library parses the page itself, so
// each time is parse + sanitize. Memory is what the call allocates (bytes per call, from the JVM's per-thread
// allocation counter).
//
//   mvn install -DskipTests                                          (in the repository root)
//   mvn -q compile exec:java -Dexec.mainClass=bench.SanitizeBench    (in this folder)
package bench;

import io.github.romanti3172.fasthtmlparser.HtmlDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.owasp.html.PolicyFactory;
import org.owasp.html.Sanitizers;

public final class SanitizeBench {
    public static void main(String[] args) throws Exception {
        String books = Bench.read("books/index.html");
        String[][] pages = {
            {"quotes, 11 KB", Bench.read("quotes/page1.html"), "https://quotes.toscrape.com/"},
            {"tables, 22 KB", Bench.read("webscraper/tables.html"), "https://webscraper.io/test-sites/tables"},
            {"laptops, 38 KB", Bench.read("webscraper/laptops.html"), "https://webscraper.io/test-sites/e-commerce/static/computers/laptops"},
            {"books, 51 KB", books, "https://books.toscrape.com/"},
            {"books x10, 510 KB", books.repeat(10), "https://books.toscrape.com/"},
        };
        double seconds = args.length > 0 ? Double.parseDouble(args[0]) : 2;

        PolicyFactory owasp = Sanitizers.FORMATTING.and(Sanitizers.BLOCKS).and(Sanitizers.LINKS).and(Sanitizers.IMAGES).and(Sanitizers.TABLES);
        Safelist relaxed = Safelist.relaxed();
        Map<String, Function<String, String>> sanitizers = new LinkedHashMap<>();
        // with the page URL: the links are made absolute (jsoup is given it too; OWASP keeps relative links as written)
        sanitizers.put("fasthtmlparser", null);
        sanitizers.put("OWASP sanitizer", owasp::sanitize);
        sanitizers.put("jsoup clean", null);

        for (String[] page : pages) {
            sanitizers.put("fasthtmlparser", p -> HtmlDocument.parse(p, page[2]).sanitize());
            sanitizers.put("jsoup clean", p -> Jsoup.clean(p, page[2], relaxed));
            String word = page[0].startsWith("quotes") ? "Einstein" : page[0].startsWith("tables") ? "Larry" : page[0].startsWith("laptops") ? "Packard" : "Light in the";
            for (Map.Entry<String, Function<String, String>> s : sanitizers.entrySet()) {
                String safe = s.getValue().apply(page[1]);
                if (safe == null || !safe.contains(word)) throw new AssertionError(s.getKey() + " on " + page[0] + ": the text is missing");
                if (safe.contains("<script")) throw new AssertionError(s.getKey() + " on " + page[0] + ": a script is left");
            }
        }

        System.out.println("Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vm.name")
            + "); median time per call (parse + sanitize), and the memory allocated per call\n");
        System.out.println("| Page | " + sanitizers.keySet().stream().map(k -> k + " | memory").collect(Collectors.joining(" | ")) + " |");
        System.out.println("|---|" + sanitizers.keySet().stream().map(k -> "---:|---:").collect(Collectors.joining("|")) + "|");
        for (String[] page : pages) {
            sanitizers.put("fasthtmlparser", p -> HtmlDocument.parse(p, page[2]).sanitize());
            sanitizers.put("jsoup clean", p -> Jsoup.clean(p, page[2], relaxed));
            List<String> cells = new ArrayList<>();
            for (Function<String, String> sanitize : sanitizers.values()) {
                cells.add(Bench.fmt(Bench.measure(() -> sanitize.apply(page[1]), seconds)));
                cells.add(MarkdownBench.bytes(MarkdownBench.allocated(sanitize, page[1])));
            }
            System.out.println("| " + page[0] + " | " + String.join(" | ", cells) + " |");
        }
    }
}
