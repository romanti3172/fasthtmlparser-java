// HTML to Markdown: fasthtmlparser's markdown() against flexmark-html2md-converter (the most used Java HTML to Markdown
// converter) and CopyDown (a Java port of Turndown, on jsoup). Every library parses the page itself, so each time is
// parse + convert. Memory is what the call allocates (bytes per call, from the JVM's per-thread allocation counter).
//
//   mvn install -DskipTests                                          (in the repository root)
//   mvn -q compile exec:java -Dexec.mainClass=bench.MarkdownBench    (in this folder)
package bench;

import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter;
import io.github.furstenheim.CopyDown;
import io.github.romanti3172.fasthtmlparser.HtmlDocument;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class MarkdownBench {
    static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    /** Bytes allocated per call, averaged over calls after the warm-up of measure(). */
    static double allocated(Function<String, String> convert, String page) {
        long thread = Thread.currentThread().getId();
        int calls = 0;
        long before = THREADS.getThreadAllocatedBytes(thread);
        long until = System.nanoTime() + 300_000_000L;
        do {
            Bench.sink = convert.apply(page);
            calls++;
        } while (System.nanoTime() < until || calls < 5);
        return (THREADS.getThreadAllocatedBytes(thread) - before) / (double) calls;
    }

    static String bytes(double b) {
        if (b >= 1 << 20) return String.format(Locale.ROOT, "%.1f MB", b / (1 << 20));
        return String.format(Locale.ROOT, "%,d KB", Math.round(b / 1024));
    }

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

        FlexmarkHtmlConverter flexmark = FlexmarkHtmlConverter.builder().build();
        CopyDown copyDown = new CopyDown();
        Map<String, Function<String, String>> converters = new LinkedHashMap<>();
        // with the page URL: the links are made absolute, which the others do not do
        converters.put("fasthtmlparser", null);
        converters.put("flexmark-html2md", flexmark::convert);
        converters.put("CopyDown (jsoup)", copyDown::convert);

        // every converter gives Markdown with the text of the page
        for (String[] page : pages) {
            converters.put("fasthtmlparser", p -> HtmlDocument.parse(p, page[2]).markdown());
            for (Map.Entry<String, Function<String, String>> c : converters.entrySet()) {
                String md = c.getValue().apply(page[1]);
                if (md == null || !md.contains(page[0].startsWith("quotes") ? "Einstein" : page[0].startsWith("tables") ? "Larry" : page[0].startsWith("laptops") ? "Packard" : "Light in the"))
                    throw new AssertionError(c.getKey() + " on " + page[0] + ": the text is missing");
            }
        }

        System.out.println("Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vm.name")
            + "); median time per call (parse + convert), and the memory allocated per call\n");
        System.out.println("| Page | " + converters.keySet().stream().map(k -> k + " | memory").collect(Collectors.joining(" | ")) + " |");
        System.out.println("|---|" + converters.keySet().stream().map(k -> "---:|---:").collect(Collectors.joining("|")) + "|");
        for (String[] page : pages) {
            converters.put("fasthtmlparser", p -> HtmlDocument.parse(p, page[2]).markdown());
            List<String> cells = new ArrayList<>();
            for (Function<String, String> convert : converters.values()) {
                cells.add(Bench.fmt(Bench.measure(() -> convert.apply(page[1]), seconds)));
                cells.add(bytes(allocated(convert, page[1])));
            }
            System.out.println("| " + page[0] + " | " + String.join(" | ", cells) + " |");
        }
    }
}
