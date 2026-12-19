// The article of a page: fasthtmlparser's article() against Readability4J (Mozilla's Readability.js ported to Kotlin
// on jsoup), on the 130 test pages of Mozilla Readability (github.com/mozilla/readability, test/test-pages: clone it
// and give the folder as the first argument or in FHP_READABILITY_PAGES). Each library parses the page itself, so each
// time is parse + extract. Memory is what the call allocates (from the JVM's per-thread allocation counter).
// Crux (com.chimbori.crux 5.x) is not here: it reads the metadata of a page but no longer extracts its article.
//
//   mvn install -DskipTests                                                   (in the repository root)
//   mvn -q compile exec:java -Dexec.mainClass=bench.ReadabilityBench [-Dexec.args="<test-pages> <seconds>"]
package bench;

import io.github.romanti3172.fasthtmlparser.HtmlDocument;
import io.github.romanti3172.fasthtmlparser.ReadableArticle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.dankito.readability4j.Article;
import net.dankito.readability4j.Readability4J;

public final class ReadabilityBench {
    static final String URL = "http://fakehost/test/page.html";

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : System.getenv("FHP_READABILITY_PAGES");
        if (root == null) throw new IllegalArgumentException("the test-pages folder of mozilla/readability: an argument or FHP_READABILITY_PAGES");
        double seconds = args.length > 1 ? Double.parseDouble(args[1]) : 2;

        List<String[]> all = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(Path.of(root))) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().collect(Collectors.toList())) {
                all.add(new String[] {dir.getFileName().toString(), new String(Files.readAllBytes(dir.resolve("source.html")), StandardCharsets.UTF_8)});
            }
        }
        long totalChars = all.stream().mapToLong(p -> p[1].length()).sum();

        Map<String, Function<String, String>> extractors = new LinkedHashMap<>();
        extractors.put("fasthtmlparser", p -> {
            ReadableArticle a = HtmlDocument.parse(p, URL).article();
            return a == null ? "" : a.content();
        });
        extractors.put("Readability4J", p -> {
            Article a = new Readability4J(URL, p).parse();
            return a.getContent() == null ? "" : a.getContent();
        });

        // every page gives an article to both
        for (String[] page : all) {
            for (Map.Entry<String, Function<String, String>> e : extractors.entrySet()) {
                if (e.getValue().apply(page[1]).isEmpty()) System.out.println(e.getKey() + ": no article on " + page[0]);
            }
        }

        // the whole set as one call, and some pages of different sizes
        Function<Function<String, String>, Function<String, String>> everyPage = f -> ignored -> {
            int n = 0;
            for (String[] page : all) n += f.apply(page[1]).length();
            return String.valueOf(n);
        };
        List<String[]> pages = new ArrayList<>();
        pages.add(new String[] {"all 130 pages, " + (totalChars / 1024 / 1024) + "." + (totalChars * 10 / 1024 / 1024 % 10) + " MB", null});
        for (String name : new String[] {"wikipedia", "nytimes-1", "medium-1", "bbc-1", "ars-1"}) {
            for (String[] page : all) {
                if (page[0].equals(name)) pages.add(new String[] {name + ", " + page[1].length() / 1024 + " KB", page[1]});
            }
        }

        System.out.println("Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vm.name")
            + "); median time per call (parse + article), and the memory allocated per call\n");
        System.out.println("| Page | " + extractors.keySet().stream().map(k -> k + " | memory").collect(Collectors.joining(" | ")) + " |");
        System.out.println("|---|" + extractors.keySet().stream().map(k -> "---:|---:").collect(Collectors.joining("|")) + "|");
        for (String[] page : pages) {
            List<String> cells = new ArrayList<>();
            for (Function<String, String> extract : extractors.values()) {
                Function<String, String> f = page[1] == null ? everyPage.apply(extract) : extract;
                String input = page[1] == null ? "" : page[1];
                cells.add(Bench.fmt(Bench.measure(() -> f.apply(input), seconds)));
                cells.add(MarkdownBench.bytes(MarkdownBench.allocated(f, input)));
            }
            System.out.println("| " + page[0] + " | " + String.join(" | ", cells) + " |");
        }

        // isProbablyReadable, the quick test before article()
        Function<String, String> readable = ignored -> {
            int n = 0;
            for (String[] page : all) if (HtmlDocument.parse(page[1]).isProbablyReadable()) n++;
            return String.valueOf(n);
        };
        Function<String, String> parseOnly = ignored -> {
            int n = 0;
            for (String[] page : all) n += HtmlDocument.parse(page[1]).size();
            return String.valueOf(n);
        };
        System.out.println("\nall 130 pages: fasthtmlparser parse only " + Bench.fmt(Bench.measure(() -> parseOnly.apply(""), seconds))
            + ", parse + isProbablyReadable() " + Bench.fmt(Bench.measure(() -> readable.apply(""), seconds))
            + " (" + readable.apply("") + " readable)");
    }
}
