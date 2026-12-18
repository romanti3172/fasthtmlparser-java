package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * jsonLd() and the item model, ported from the .NET JsonLdTests: the blocks of a page as the shops write them, the
 * mistakes in them that are put right, and the getters. Also the JSON reader against what System.Text.Json accepts.
 */
class JsonLdTest {
    private static StructuredData read(String html) {
        return HtmlDocument.parse(html).jsonLd();
    }

    private static StructuredData read(String html, String url) {
        return HtmlDocument.parse(html, url).jsonLd();
    }

    private static String page(String... blocks) {
        StringBuilder b = new StringBuilder("<html><head>");
        for (String block : blocks) b.append("<script type=\"application/ld+json\">").append(block).append("</script>");
        return b.append("</head><body></body></html>").toString();
    }

    private static List<String> firstTypes(List<StructuredItem> items) {
        return items.stream().map(i -> i.types().get(0)).collect(Collectors.toList());
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertNotNull(actual, expected);
        assertEquals(0, new BigDecimal(expected).compareTo(actual), expected + " vs " + actual);
    }

    // ----- what the shops write -----

    @Test
    void productWithAnOffer() {
        StructuredData data = read(page("{\"@context\":\"https://schema.org\",\"@type\":\"Product\",\"name\":\"X\",\"offers\":{\"@type\":\"Offer\",\"price\":\"21699\",\"priceCurrency\":\"RUB\"}}"));

        assertEquals(1, data.items().size());
        assertEquals(0, data.errors().size());
        StructuredItem product = data.items().get(0);
        assertEquals(StructuredDataSource.JSON_LD, product.source());
        assertEquals(List.of("Product"), product.types());
        assertTrue(product.is("Product"));
        assertTrue(product.is("product"));
        assertTrue(product.is("https://schema.org/Product"));
        assertFalse(product.is("Offer"));
        assertEquals("X", product.getString("name"));

        StructuredItem offer = product.getItem("offers");
        assertTrue(offer.is("Offer"));
        assertDecimal("21699", offer.getDecimal("price"));
        assertEquals("21699", offer.getString("price"));
        assertEquals("RUB", offer.getString("priceCurrency"));
        assertSame(product, data.find("Product"));
        assertDecimal("21699", data.find("Offer").getDecimal("price"));
    }

    @Test
    void graphIsOpened() {
        StructuredData data = read(page("""
            {"@context":"https://schema.org/","@graph":[{"@type":"BreadcrumbList","itemListElement":[{"@type":"ListItem","position":1,"name":"Главная","item":"https://www.mvideo.ru/"}]},
            {"@type":"Product","name":"Смартфон Apple iPhone 16 128GB Black (без RuStore)","sku":"30074323","brand":{"@type":"Brand","name":"Apple"},
            "offers":{"@type":"Offer","url":"https://www.mvideo.ru/products/30074323","price":69999,"priceCurrency":"RUB","availability":"https://schema.org/InStock"}}]}
            """));

        assertEquals(List.of("BreadcrumbList", "Product"), firstTypes(data.items()));
        StructuredItem product = data.find("Product");
        assertEquals("Apple", product.getItem("brand").getString("name"));
        assertEquals("30074323", product.getString("sku"));
        assertDecimal("69999", product.getItem("offers").getDecimal("price"));
        assertEquals("69999", product.getItem("offers").getString("price"));
        assertEquals("https://schema.org/InStock", product.getItem("offers").getString("availability"));
        assertEquals("Главная", data.find("ListItem").getString("name"));
    }

    @Test
    void arrayAtTheTopAndVariants() {
        StructuredData data = read(page("""
            [{"@context":"https://schema.org","@type":"ProductGroup","@id":"https://www.nike.com/t/air-force-1#group","name":"Air Force 1 Low Men's Shoes","productGroupID":"XVPIszaq",
            "hasVariant":[{"@type":"Product","name":"Size 6","size":"6","offers":{"@type":"Offer","price":73.97,"priceCurrency":"USD"}},
            {"@type":"Product","name":"Size 6.5","size":"6.5","offers":{"@type":"Offer","price":"73.97","priceCurrency":"USD","availability":"https://schema.org/OutOfStock"}}]}]
            """));

        assertEquals(1, data.items().size());
        assertEquals("https://www.nike.com/t/air-force-1#group", data.items().get(0).id());
        assertFalse(data.items().get(0).is("Product"));

        List<StructuredItem> variants = data.findAll("Product");
        assertEquals(2, variants.size());
        assertEquals(List.of("6", "6.5"), variants.stream().map(v -> v.getString("size")).collect(Collectors.toList()));
        assertDecimal("73.97", variants.get(0).getItem("offers").getDecimal("price"));
        assertDecimal("73.97", variants.get(1).getItem("offers").getDecimal("price"));
        assertEquals(2, data.items().get(0).getItems("hasVariant").size());
        assertSame(data.items().get(0), data.findById("https://www.nike.com/t/air-force-1#group"));
    }

    @Test
    void trailingCommaAfterTheBlock() {
        StructuredData data = read("""
            <script type="application/ld+json">
            {"@context":"https://schema.org","@type":"BreadcrumbList","itemListElement":[
            {"@type":"ListItem","position":1,"item":{"@id":"https://kaspi.kz/shop/","name":"Kaspi Магазин"}},
            {"@type":"ListItem","position":2,"item":{"@id":"https://kaspi.kz/shop/c/smartphones%20and%20gadgets","name":"Телефоны и гаджеты"}},
            {"@type":"ListItem","position":3,"item":{"@id":"https://kaspi.kz/shop/c/smartphones","name":"Смартфоны"}}]},
            </script>
            """);

        assertEquals(0, data.errors().size());
        List<StructuredItem> crumbs = data.find("BreadcrumbList").getItems("itemListElement");
        // "item" has a name of its own: a crumb, not a reference to follow
        assertEquals(List.of("Kaspi Магазин", "Телефоны и гаджеты", "Смартфоны"),
            crumbs.stream().map(c -> c.getItem("item").getString("name")).collect(Collectors.toList()));
        assertEquals(List.of("1", "2", "3"), crumbs.stream().map(c -> c.getString("position")).collect(Collectors.toList()));
        assertEquals("https://kaspi.kz/shop/c/smartphones", crumbs.get(2).getUrl("item"));
    }

    @Test
    void relativeAddressesAreMadeAbsolute() {
        String block = """
            {"@context":"https://schema.org","@type":"BreadcrumbList","itemListElement":[
            {"@type":"ListItem","position":1,"name":"Главная","item":"/"},
            {"@type":"ListItem","position":2,"name":"Электроника","item":"/c/el"},
            {"@type":"ListItem","position":3,"item":{"@id":"/c/phones","name":"Смартфоны"}}]}
            """;
        List<StructuredItem> crumbs = read(page(block), "https://shop.example.com/p/iphone-16").find("BreadcrumbList").getItems("itemListElement");
        assertEquals(List.of("https://shop.example.com/", "https://shop.example.com/c/el", "https://shop.example.com/c/phones"),
            crumbs.stream().map(c -> c.getUrl("item")).collect(Collectors.toList()));

        // without the address of the page they stay as written
        crumbs = read(page(block)).find("BreadcrumbList").getItems("itemListElement");
        assertEquals("/c/el", crumbs.get(1).getUrl("item"));
    }

    @Test
    void imagesAsStringsArraysAndObjects() {
        StructuredItem product = read(page("""
            {"@type":"Product","name":"x",
             "image":["/i/1.jpg",{"@type":"ImageObject","url":"https://cdn.example.com/2.jpg"},{"@type":"ImageObject","contentUrl":"3.jpg"}],
             "logo":{"@type":"ImageObject","url":"/logo.png"}}
            """), "https://example.com/p/1").items().get(0);

        assertEquals("https://example.com/i/1.jpg", product.getUrl("image"));
        assertEquals(List.of("https://example.com/i/1.jpg", "https://cdn.example.com/2.jpg", "https://example.com/p/3.jpg"), product.getUrls("image"));
        assertEquals("https://example.com/logo.png", product.getUrl("logo"));
        assertNull(product.getUrl("video"));
        assertEquals(0, product.getUrls("video").size());
    }

    @Test
    void urlsAsSystemUriWritesThem() {
        StructuredItem item = read(page("{\"@type\":\"Thing\",\"a\":\"100% x\",\"b\":\"A\\\\B\\\\x?c\\\\d\",\"c\":\"\\ufffdx\"}"),
            "https://example.com/catalog/page-1.html").items().get(0);
        assertEquals("https://example.com/catalog/100%25 x", item.getUrl("a"));
        assertEquals("https://example.com/catalog/A/B/x?c\\d", item.getUrl("b"));
        assertEquals("https://example.com/catalog/%EF%BF%BDx", item.getUrl("c"));
        // href() resolves them the same way
        HtmlDocument doc = HtmlDocument.parse("<a href=\"a\\b%zz y\">x</a>", "https://example.com/catalog/page-1.html");
        assertEquals("https://example.com/catalog/a/b%25zz y", doc.cssFirst("a").href());
    }

    @Test
    void htmlEntitiesInStringsAreDecoded() {
        StructuredItem product = read(page("{\"@type\":\"Product\",\"name\":\"Сметана 15%, 250&nbsp;г\",\"brand\":\"Tom &amp; Jerry\",\"description\":\"AT&T  \"}")).items().get(0);

        assertEquals("Сметана 15%, 250\u00a0г", product.getString("name"));
        assertEquals("Tom & Jerry", product.getString("brand"));
        assertEquals("AT&T", product.getString("description"));
        // the value itself is as the page wrote it
        assertEquals("Tom &amp; Jerry", product.value().get("brand").asString());
    }

    @Test
    void referencesByIdAreFollowed() {
        StructuredData data = read(page("""
            {"@context":"https://schema.org","@graph":[
             {"@type":"WebPage","@id":"https://example.com/p/#webpage","name":"Page","breadcrumb":{"@id":"https://example.com/p/#breadcrumb"},"isPartOf":{"@id":"https://example.com/#website"}},
             {"@type":"BreadcrumbList","@id":"https://example.com/p/#breadcrumb","itemListElement":[{"@type":"ListItem","position":1,"name":"Home"}]},
             {"@type":"WebSite","@id":"https://example.com/#website","name":"Example","publisher":{"@id":"https://example.com/#org"}},
             {"@type":"Organization","@id":"https://example.com/#org","name":"Example Inc.","logo":{"@type":"ImageObject","@id":"https://example.com/#logo","url":"https://example.com/logo.png"}}]}
            """));

        StructuredItem webPage = data.find("WebPage");
        assertSame(data.find("BreadcrumbList"), webPage.getItem("breadcrumb"));
        assertEquals("Example Inc.", webPage.getItem("isPartOf").getItem("publisher").getString("name"));
        // an id that is nowhere on the page: the reference itself
        StructuredItem missing = read(page("{\"@type\":\"WebPage\",\"breadcrumb\":{\"@id\":\"#none\"}}")).items().get(0).getItem("breadcrumb");
        assertEquals("#none", missing.id());
        assertEquals(0, missing.types().size());
        // nested items are found by id too; references are not items
        assertEquals("https://example.com/logo.png", data.findById("https://example.com/#logo").getUrl("url"));
        assertTrue(data.findById("https://example.com/p/#breadcrumb").is("BreadcrumbList"));
        assertNull(data.findById("#none"));
    }

    @Test
    void getUrlOfAReferenceIsTheAddressOfTheItem() {
        StructuredData data = read(page("""
            {"@context":"https://schema.org","@graph":[
             {"@type":"Article","@id":"https://example.com/p/#article","image":{"@id":"https://example.com/p/#primaryimage"},"thumbnailUrl":"https://example.com/t.jpg"},
             {"@type":"ImageObject","@id":"https://example.com/p/#primaryimage","url":"https://example.com/photo.jpg","contentUrl":"https://example.com/photo.jpg"}]}
            """));

        StructuredItem article = data.find("Article");
        assertEquals("https://example.com/photo.jpg", article.getUrl("image"));
        assertEquals(List.of("https://example.com/photo.jpg"), article.getUrls("image"));
        // an id that is nowhere on the page: the id itself, as before
        assertEquals("https://example.com/#none", read(page("{\"@type\":\"Article\",\"image\":{\"@id\":\"https://example.com/#none\"}}")).items().get(0).getUrl("image"));
    }

    @Test
    void blocksOfThePageInOrderWithPositions() {
        String first = "<script type=\"application/ld+json\">{\"@type\":\"Organization\",\"name\":\"A\"}</script>";
        String second = "<script type=\"application/ld+json\">[{\"@type\":\"WebSite\"},{\"@type\":\"Product\",\"name\":\"B\"}]</script>";
        String html = "<html><head><title>t</title>" + first + "<script>var x = {\"@type\":\"Product\"};</script>"
            + "<script type=\"application/json\">{\"@type\":\"Product\"}</script></head><body><p>text</p>" + second + "</body></html>";

        StructuredData data = read(html);
        assertEquals(List.of("Organization", "WebSite", "Product"), firstTypes(data.items()));
        assertEquals(html.indexOf(first), data.items().get(0).position());
        assertEquals(html.indexOf(second), data.items().get(1).position());
        assertEquals(data.items().get(1).position(), data.items().get(2).position());
    }

    @Test
    void typeAttributeVariants() {
        for (String type : new String[] {"application/ld+json", "APPLICATION/LD+JSON", " application/ld+json ", "application/ld+json; charset=utf-8"}) {
            assertEquals(1, read("<script type=\"" + type + "\">{\"@type\":\"Thing\"}</script>").items().size(), type);
        }
        for (String type : new String[] {"application/json", "text/javascript", "application/ld+json2", ""}) {
            assertEquals(0, read("<script type=\"" + type + "\">{\"@type\":\"Thing\"}</script>").items().size(), type);
        }
        assertEquals(0, read("<script>{\"@type\":\"Thing\"}</script>").items().size());
    }

    @Test
    void types() {
        StructuredItem item = read(page("{\"@type\":[\"http://schema.org/Product\",\"schema:Thing\",\"https://example.com/vocab/Widget\",\"\",\" \"]}")).items().get(0);
        assertEquals(List.of("Product", "Thing", "https://example.com/vocab/Widget"), item.types());
        assertTrue(item.is("thing"));
        assertEquals("Product, Thing, https://example.com/vocab/Widget", item.toString());

        StructuredItem untyped = read(page("{\"name\":\"no type\"}")).items().get(0);
        assertEquals(0, untyped.types().size());
        assertEquals("no type", untyped.getString("name"));

        // findAll compares the whole type
        StructuredData data = read(page("{\"@type\":\"NewsArticle\",\"author\":{\"@type\":\"Person\",\"name\":\"A\"}}"));
        assertNull(data.find("Article"));
        assertEquals("A", data.find("person").getString("name"));
    }

    @Test
    void contextOnlyIsNoItem() {
        StructuredData data = read(page("{\"@context\":\"https://schema.org\"}", "{\"@context\":\"https://schema.org\",\"@graph\":[]}", "[]", "{}", "42", "\"text\""));
        assertEquals(0, data.items().size());
        assertEquals(0, data.errors().size());
        assertEquals(0, read("<script type=\"application/ld+json\"></script><script type=\"application/ld+json\">  </script>").items().size());
    }

    @Test
    void graphRootWithATypeOfItsOwnIsAnItemToo() {
        StructuredData data = read(page("{\"@type\":\"WebPage\",\"name\":\"page\",\"@graph\":[{\"@type\":\"Product\",\"name\":\"p\"}]}"));
        assertEquals(List.of("WebPage", "Product"), firstTypes(data.items()));
        assertEquals(1, data.findAll("Product").size(), "the graph is not walked twice");
    }

    // ----- mistakes put right -----

    @Test
    void rawLineBreaksAndTabsInStrings() {
        StructuredData data = read(page("{\"@type\":\"Product\",\"name\":\"Line one\nline two\",\"description\":\"a\tb\r\nc\u0001\"}"));
        assertEquals(0, data.errors().size());
        assertEquals("Line one\nline two", data.items().get(0).getString("name"));
        assertEquals("a\tb\r\nc\u0001", data.items().get(0).getString("description"));
    }

    @Test
    void badEscapesInStrings() {
        StructuredItem item = read(page("{\"@type\":\"Product\",\"name\":\"Men\\'s shoes\",\"sku\":\"A\\B\\x\",\"ok\":\"A\\\"\\\\\\/\",\"half\":\"\\u12\"}")).items().get(0);
        assertEquals("Men's shoes", item.getString("name"));
        assertEquals("A\\B\\x", item.getString("sku"));
        assertEquals("A\"\\/", item.getString("ok"));
        assertEquals("\\u12", item.getString("half"));
    }

    @Test
    void wrappersCommentsAndTrailingCommas() {
        for (String block : new String[] {
            "<![CDATA[{\"@type\":\"Thing\",\"name\":\"a\"}]]>",
            "//<![CDATA[\n{\"@type\":\"Thing\",\"name\":\"a\"}\n//]]>",
            "<!--{\"@type\":\"Thing\",\"name\":\"a\"}-->",
            "{\"@type\":\"Thing\",\"name\":\"a\"};",
            " {\"@type\":\"Thing\",\"name\":\"a\",} ; ",
            "/* made by a plugin */ {\"@type\":\"Thing\", // a comment\n  \"name\":\"a\"}",
            "[{\"@type\":\"Thing\",\"name\":\"a\"},]",
        }) {
            StructuredData data = read(page(block));
            assertEquals(0, data.errors().size(), block);
            assertEquals(1, data.items().size(), block);
            assertEquals("a", data.items().get(0).getString("name"), block);
        }
    }

    @Test
    void severalObjectsInOneBlock() {
        for (String block : new String[] {
            "{\"@type\":\"Organization\"}{\"@type\":\"Product\"}",
            "{\"@type\":\"Organization\"} {\"@type\":\"Product\"}",
            "{\"@type\":\"Organization\"},{\"@type\":\"Product\"}",
            "{\"@type\":\"Organization\",\"name\":\"a\nb\"},\n{\"@type\":\"Product\"}",
        }) {
            StructuredData data = read(page(block));
            assertEquals(0, data.errors().size(), block);
            assertEquals(List.of("Organization", "Product"), firstTypes(data.items()), block);
        }
    }

    @Test
    void blockEscapedAsHtml() {
        StructuredData data = read(page("{&quot;@type&quot;:&quot;Product&quot;,&quot;name&quot;:&quot;Tom &amp;amp; Jerry&quot;}", "{&#34;@type&#34;:&#34;Thing&#34;}"));
        assertEquals(0, data.errors().size());
        assertEquals("Tom & Jerry", data.find("Product").getString("name"));
        assertNotNull(data.find("Thing"));

        // mangled beyond that (seen on a page of the Telegraph): an error
        assertEquals(1, read(page("{ & #34;@type&# 34;: & #34;Thing&# 34;}")).errors().size());
    }

    @Test
    void brokenBlockIsAnErrorAndTheOthersAreRead() {
        String html = page("{\"@type\":\"Organization\",\"name\":\"A\"}", "{\"@type\":\"Product\",\"name\":\"B\" \"price\":1}", "undefined", "{\"@type\":\"Thing\"}");
        StructuredData data = read(html);

        assertEquals(List.of("Organization", "Thing"), firstTypes(data.items()));
        assertEquals(2, data.errors().size());
        assertTrue(data.errors().stream().allMatch(e -> e.source() == StructuredDataSource.JSON_LD && !e.message().isEmpty()));
        List<Integer> scripts = new ArrayList<>();
        for (int i = html.indexOf("<script"); i >= 0; i = html.indexOf("<script", i + 1)) scripts.add(i);
        assertEquals(List.of(scripts.get(1), scripts.get(2)), data.errors().stream().map(StructuredDataError::position).collect(Collectors.toList()));
        assertTrue(data.errors().get(0).toString().startsWith("JSON_LD at "));

        // what was read before the mistake is kept
        data = read(page("{\"@type\":\"Organization\"}{\"@type\":\"Product\" \"name\":\"x\"}"));
        assertEquals(1, data.items().size());
        assertEquals("Organization", data.items().get(0).types().get(0));
        assertEquals(1, data.errors().size());
    }

    @Test
    void hostileBlocksDoNotThrowOrHang() {
        long start = System.nanoTime();
        String[] blocks = {
            "[".repeat(100_000),
            "{\"a\":".repeat(70) + "1" + "}".repeat(70),
            "{\"a\":\"" + "\\".repeat(99_999) + "\"}",
            "\"" + "x".repeat(1_000_000),
            "{".repeat(50_000) + "}".repeat(50_000),
            "[".repeat(7) + "{\"@type\":\"Deep\"}" + "]".repeat(7),
        };
        StructuredData data = read(page(blocks));
        assertTrue(System.nanoTime() - start < 10_000_000_000L);
        assertEquals(1, data.items().size());
        assertEquals("Deep", data.items().get(0).types().get(0));
        assertEquals(5, data.errors().size());

        // deep but legal: found within the limits, not walked past them
        StructuredData deep = read(page("{\"a\":".repeat(60) + "{\"@type\":\"Thing\"}" + "}".repeat(60)));
        assertEquals(0, deep.errors().size());
        assertEquals(1, deep.findAll("Thing").size());
    }

    // ----- values -----

    @Test
    void stringsFromAnyValue() {
        StructuredItem item = read(page("""
            {"@type":"Thing","s":"  a  ","n":1.50,"t":true,"f":false,"z":null,"e":"","w":"   ","arr":["", "first", "second"],
             "nums":[1, "2", null, {"@value":"3"}, {"x":1}, [4]],"v":{"@value":"value","@language":"ru"},"o":{"name":"x"}}
            """)).items().get(0);

        assertEquals("a", item.getString("s"));
        assertEquals("1.50", item.getString("n"));
        assertEquals("true", item.getString("t"));
        assertEquals("false", item.getString("f"));
        assertNull(item.getString("z"));
        assertNull(item.getString("e"));
        assertNull(item.getString("w"));
        assertEquals("first", item.getString("arr"));
        assertEquals(List.of("first", "second"), item.getStrings("arr"));
        assertEquals(List.of("1", "2", "3", "4"), item.getStrings("nums"));
        assertEquals(List.of("a"), item.getStrings("s"));
        assertEquals(0, item.getStrings("missing").size());
        assertEquals("value", item.getString("v"));
        assertNull(item.getString("o"));
        assertNull(item.getString("missing"));
        assertTrue(item.has("z"));
        assertFalse(item.has("missing"));
        assertEquals(0, item.getItems("s").size());
        assertEquals(1, item.getItems("o").size());
        assertEquals(2, item.getItems("nums").size());
        assertNull(item.getItem("missing"));
    }

    @Test
    void numbers() {
        StructuredItem item = read(page("""
            {"@type":"Offer","a":2599000,"b":"86.99","c":"1 990","d":"1 990,50","e":"1,990.50","f":"1.990,50","g":"1,990","h":"12,5",
             "i":"1,000,000","j":"1.000.000","k":"-5","l":"$86.99","m":"","n":"abc","o":["", "7"],"p":{"@value":"8.5"},"q":true,"r":"1'990","s":"+3","t":1e3,"u":"0.0"}
            """)).items().get(0);

        assertDecimal("2599000", item.getDecimal("a"));
        assertDecimal("86.99", item.getDecimal("b"));
        assertDecimal("1990", item.getDecimal("c"));
        assertDecimal("1990.5", item.getDecimal("d"));
        assertDecimal("1990.5", item.getDecimal("e"));
        assertDecimal("1990.5", item.getDecimal("f"));
        assertDecimal("1990", item.getDecimal("g"));
        assertDecimal("12.5", item.getDecimal("h"));
        assertDecimal("1000000", item.getDecimal("i"));
        assertDecimal("1000000", item.getDecimal("j"));
        assertDecimal("-5", item.getDecimal("k"));
        assertNull(item.getDecimal("l"));
        assertNull(item.getDecimal("m"));
        assertNull(item.getDecimal("n"));
        assertDecimal("7", item.getDecimal("o"));
        assertDecimal("8.5", item.getDecimal("p"));
        assertNull(item.getDecimal("q"));
        assertDecimal("1990", item.getDecimal("r"));
        assertDecimal("3", item.getDecimal("s"));
        assertDecimal("1000", item.getDecimal("t"));
        assertDecimal("0", item.getDecimal("u"));
        assertNull(item.getDecimal("missing"));
        // as .NET's decimal writes them: the decimals as written, no exponent
        assertEquals("1990.50", item.getDecimal("d").toPlainString());
        assertEquals("1000", item.getDecimal("t").toPlainString());
        assertEquals("0.0", item.getDecimal("u").toPlainString());
    }

    @Test
    void numbersAsDotNetDecimalHoldsThem() {
        assertEquals("79228162514264337593543950335", StructuredItem.toDecimal(new BigDecimal("79228162514264337593543950335"), true).toPlainString());
        assertNull(StructuredItem.toDecimal(new BigDecimal("79228162514264337593543950336"), true));
        assertNull(StructuredItem.toDecimal(new BigDecimal("1e400"), true));
        assertEquals("0.0000000000000000000000000000", StructuredItem.toDecimal(new BigDecimal("1e-30"), true).toPlainString());
        assertEquals("0.1234567890123456789012345679", StructuredItem.toDecimal(new BigDecimal("0.12345678901234567890123456789"), true).toPlainString());
        assertEquals("15.0", StructuredItem.toDecimal(new BigDecimal("1.50e1"), true).toPlainString());
        // past 28 decimals: half to even, but System.Text.Json rounds half up when the 30th digit is the first one dropped
        assertEquals("1.0000000000000000000000000003", StructuredItem.toDecimal(new BigDecimal("1.00000000000000000000000000025"), true).toPlainString());
        assertEquals("1.0000000000000000000000000002", StructuredItem.parseNumber("1.00000000000000000000000000025").toPlainString());
        assertEquals("0.1000000000000000000000000002", StructuredItem.toDecimal(new BigDecimal("0.10000000000000000000000000025"), true).toPlainString());
        assertEquals("973.5000700000000000000080000", StructuredItem.toDecimal(new BigDecimal("973.50007000000000000000800005000"), true).toPlainString());
        assertNull(StructuredItem.parseNumber("."));
        assertNull(StructuredItem.parseNumber("-"));
        assertEquals("0.5", StructuredItem.parseNumber(".5").toPlainString());
        assertEquals("5", StructuredItem.parseNumber("5.").toPlainString());
        assertNull(StructuredItem.parseNumber("1e5"));
    }

    // ----- the JSON reader: what System.Text.Json accepts with the options of the .NET reader -----

    private static int count(String json) {
        List<JsonValue> values = new ArrayList<>();
        return JsonReader.readAll(json, values, new String[1]) ? values.size() : -1;
    }

    @Test
    void readerAcceptsWhatSystemTextJsonAccepts() {
        String[][] accepted = {
            {"{}", "1"}, {"[]", "1"}, {"  ", "0"}, {"", "0"}, {"/* only */", "0"}, {"// only", "0"},
            {"[1,]", "1"}, {"{\"a\":1,}", "1"}, {"[1, /* c */ ]", "1"}, {"{\"a\": /* c */ 1}", "1"}, {"[1 /* c */, 2]", "1"},
            {"{}{}", "2"}, {"{} {}", "2"}, {"1 2", "2"}, {"\"a\"\"b\"", "2"}, {"true false null", "3"}, {"[]1", "2"},
            {"-0", "1"}, {"0.5e-3", "1"}, {"1E+2", "1"}, {"\"\\u00e9\\uD83C\\uDF84\"", "1"},
            {"{\"a\":1,\"a\":2}", "1"}, {"1/* c */", "1"}, {"1\n// c\n2", "2"},
        };
        for (String[] a : accepted) assertEquals(Integer.parseInt(a[1]), count(a[0]), a[0]);

        String[] refused = {
            "[1,,]", "[,]", "{,}", "[,1]", "1,", ",", "{\"a\" /* c */ : 1}", "{'a':1}", "{a:1}", "[01]", "[1.]", "[.5]", "[+1]",
            "[1e]", "[NaN]", "[Infinity]", "[-Infinity]", "[tru]", "\"a\tb\"", "\"\\x\"", "\"\\u12\"", "\"abc", "[1}", "{\"a\":1]",
            "/* open", "/ x", "// a\u2028b", "1{}", "1\"a\"", "[1 2]", "{\"a\"}", "{\"a\":}", "[", "{", "\ufeff{}", "[1]]",
        };
        for (String r : refused) assertEquals(-1, count(r), r);

        assertEquals(1, count("[".repeat(64) + "]".repeat(64)));
        assertEquals(-1, count("[".repeat(65) + "]".repeat(65)));
        assertEquals(1, count("{\"a\":".repeat(63) + "[]" + "}".repeat(63)));
    }

    @Test
    void jsonValues() {
        JsonValue v = JsonValue.parse("{\"a\":1.50,\"b\":[true,null,\"x\\n\"],\"a\":-2e3, /* c */ \"c\":{},}");
        assertEquals(JsonValue.Kind.OBJECT, v.kind());
        assertEquals(4, v.size());
        assertEquals("-2e3", v.get("a").numberText());
        assertEquals(List.of("a", "b", "a", "c"), v.properties().stream().map(e -> e.getKey()).collect(Collectors.toList()));
        assertEquals("{\"a\":1.50,\"b\":[true,null,\"x\\n\"],\"a\":-2e3,\"c\":{}}", v.toString());
        assertEquals(new BigDecimal("1.50"), v.properties().get(0).getValue().asDecimal());
        assertEquals(3, v.get("b").items().size());
        assertNull(v.get("missing"));
        assertEquals("\uFFFDx", JsonValue.parse("\"\\ud800x\"").asString());
        assertEquals(JsonValue.parse("[1, 2]"), JsonValue.parse("[1,2]"));
        assertFalse(JsonValue.parse("[1.0]").equals(JsonValue.parse("[1]")));
        assertThrows(IllegalArgumentException.class, () -> JsonValue.parse("{} {}"));
        assertThrows(IllegalArgumentException.class, () -> JsonValue.parse(""));
        assertThrows(IllegalArgumentException.class, () -> JsonValue.parse("[1,,]"));
    }

    // ----- the document -----

    @Test
    void emptyDocuments() {
        StructuredData data = Html.jsonLd(null, null);
        assertSame(StructuredData.EMPTY, data);
        assertSame(StructuredData.EMPTY, Html.jsonLd("", "https://example.com/"));
        assertEquals(0, data.items().size());
        assertEquals(0, data.errors().size());
        assertNull(data.find("Product"));
        assertNull(data.findById("x"));
        assertEquals(0, read("").items().size());
        assertEquals(0, read("<p>no data</p>").items().size());
    }

    @Test
    void htmlJsonLdIsJsonLdOfTheParsedPage() {
        String url = "https://example.com/p/1";
        String html = page("{\"@type\":\"Product\",\"name\":\"X\",\"image\":\"/1.jpg\",\"offers\":{\"@type\":\"Offer\",\"price\":\"10\"}}");
        StructuredData data = Html.jsonLd(html, url);
        assertEquals(read(html, url).items().get(0).value(), data.items().get(0).value());
        assertEquals("https://example.com/1.jpg", data.find("Product").getUrl("image"));
        assertDecimal("10", data.find("Offer").getDecimal("price"));
    }

    @Test
    void nonAsciiAndSurrogates() {
        StructuredItem item = read(page("{\"@type\":\"Thing\",\"name\":\"Ёлка \uD83C\uDF84 \\ud83c\\udf84\",\"bad\":\"\uD800x\"}")).items().get(0);
        assertEquals("Ёлка \uD83C\uDF84 \uD83C\uDF84", item.getString("name"));
        assertEquals("\uFFFDx", item.getString("bad"));
    }

    @Test
    void pagesDoNotThrow() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path dir : List.of(Path.of("testdata", "conformance", "input"), Path.of("testdata", "features", "input"))) {
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(f -> f.toString().endsWith(".html")).forEach(files::add);
            }
        }
        int items = 0;
        for (Path f : files) {
            StructuredData data = read(Files.readString(f, StandardCharsets.UTF_8), "https://example.com/p/1");
            for (StructuredItem item : data.items()) {
                assertTrue(item.value().isObject(), f.toString());
                items++;
            }
        }
        assertTrue(items > 50, Arrays.asList(files.size(), items).toString());
    }
}
