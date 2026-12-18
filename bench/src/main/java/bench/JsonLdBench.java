// JSON-LD of a page: from the HTML string to the JSON of its <script type="application/ld+json"> blocks.
// fasthtmlparser's jsonLd() against the usual Java way: jsoup finds the blocks and Jackson reads them (comments and
// trailing commas allowed, the block trimmed and CDATA taken off, no other repairs and no items out of "@graph": they
// do less than jsonLd()), and a regular expression with Jackson. Memory is what the call allocates (bytes per call,
// from the JVM's per-thread allocation counter).
//
// The pages are third-party and not in the repository: put pages named jsonld-*.html in bench/local (or name the
// folder with -Dpages=...). Without them the books page with a product block stands in.
//
//   mvn install -DskipTests                                          (in the repository root)
//   mvn -q compile exec:java -Dexec.mainClass=bench.JsonLdBench      (in this folder)
package bench;

import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.romanti3172.fasthtmlparser.HtmlDocument;
import io.github.romanti3172.fasthtmlparser.StructuredData;
import io.github.romanti3172.fasthtmlparser.StructuredItem;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

public final class JsonLdBench {
    private static final String URL = "https://example.com/p/1";
    private static final ObjectMapper JACKSON = JsonMapper.builder()
        .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_TRAILING_COMMA).build();
    private static final Pattern SCRIPT = Pattern.compile(
        "<script[^>]*\\btype=[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    static int fast(String html) {
        return HtmlDocument.parse(html, URL).jsonLd().items().size();
    }

    static List<JsonNode> jsoupJackson(String html) {
        List<JsonNode> values = new ArrayList<>();
        for (Element script : Jsoup.parse(html, URL).select("script[type=application/ld+json]")) values.add(json(script.data()));
        return values;
    }

    static List<JsonNode> regexJackson(String html) {
        List<JsonNode> values = new ArrayList<>();
        Matcher m = SCRIPT.matcher(html);
        while (m.find()) values.add(json(m.group(1)));
        return values;
    }

    private static JsonNode json(String text) {
        text = text.trim();
        if (text.startsWith("<![CDATA[")) text = text.substring(9);
        if (text.endsWith("]]>")) text = text.substring(0, text.length() - 3);
        try {
            return JACKSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static void main(String[] args) throws Exception {
        double seconds = args.length > 0 ? Double.parseDouble(args[0]) : 2;
        Path dir = Path.of(System.getProperty("pages", "local"));
        List<String[]> pages = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                for (Path f : files.filter(f -> f.getFileName().toString().startsWith("jsonld-") && f.toString().endsWith(".html")).sorted().collect(Collectors.toList())) {
                    String html = Files.readString(f, StandardCharsets.UTF_8);
                    String name = f.getFileName().toString();
                    pages.add(new String[] {name.substring(7, name.length() - 5) + ", " + Math.round(html.getBytes(StandardCharsets.UTF_8).length / 1024.0) + " KB", html});
                }
            }
        }
        if (pages.isEmpty()) {
            String books = Bench.read("books/index.html").replace("</head>", "<script type=\"application/ld+json\">{\"@context\":\"https://schema.org\",\"@type\":\"Product\","
                + "\"name\":\"A Light in the Attic\",\"offers\":{\"@type\":\"Offer\",\"price\":\"51.77\",\"priceCurrency\":\"GBP\"}}</script></head>");
            pages.add(new String[] {"books + JSON-LD, 51 KB", books});
        }

        Map<String, Function<String, Object>> readers = new LinkedHashMap<>();
        readers.put("fasthtmlparser", JsonLdBench::fast);
        readers.put("jsoup + Jackson", JsonLdBench::jsoupJackson);
        readers.put("regex + Jackson", JsonLdBench::regexJackson);

        // all have to read the same blocks: an error is not a faster result
        for (String[] page : pages) {
            StructuredData data = HtmlDocument.parse(page[1], URL).jsonLd();
            long blocks = data.items().stream().map(StructuredItem::position).distinct().count();
            int jsoup = jsoupJackson(page[1]).size();
            int regex = regexJackson(page[1]).size();
            if (!data.errors().isEmpty() || blocks == 0 || jsoup != blocks || regex != blocks) {
                throw new AssertionError(page[0] + ": " + blocks + " blocks here (" + data.errors().size() + " errors), " + jsoup + " / " + regex + " by the others");
            }
        }

        System.out.println("Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vm.name")
            + "); median time per call (HTML to the JSON of its blocks), and the memory allocated per call\n");
        System.out.println("| Page | " + readers.keySet().stream().map(k -> k + " | memory").collect(Collectors.joining(" | ")) + " |");
        System.out.println("|---|" + readers.keySet().stream().map(k -> "---:|---:").collect(Collectors.joining("|")) + "|");
        for (String[] page : pages) {
            List<String> cells = new ArrayList<>();
            for (Function<String, Object> read : readers.values()) {
                cells.add(Bench.fmt(Bench.measure(() -> read.apply(page[1]), seconds)));
                cells.add(MarkdownBench.bytes(MarkdownBench.allocated(p -> String.valueOf(read.apply(p) != null), page[1])));
            }
            System.out.println("| " + page[0] + " | " + String.join(" | ", cells) + " |");
        }
    }
}
