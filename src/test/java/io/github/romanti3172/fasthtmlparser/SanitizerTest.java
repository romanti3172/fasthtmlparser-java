package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * sanitize(): the exact result for the usual cases and for known XSS vectors (the cases of the .NET SanitizerTests),
 * and a differential check: random broken markup is sanitized and the result is parsed by jsoup (an HTML5 parser that
 * builds the tree as browsers do); it must see only allowed elements and attributes in it, and sanitizing it again
 * changes nothing.
 */
class SanitizerTest {
    private static String s(String html) {
        return Html.sanitize(html);
    }

    private static String s(String html, SanitizeOptions options) {
        return Html.sanitize(html, options);
    }

    static final String[][] KNOWN = {
        {"<script>alert(1)</script>hello", "hello"},
        {"<img src=x onerror=alert(1)>", "<img src=\"x\">"},
        {"<a href=\"javascript:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"JaVaScRiPt:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"jav&#x09;ascript:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"jav&#x0A;ascript:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\" &#14; javascript:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"java script:alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"&#106;&#97;&#118;&#97;&#115;&#99;&#114;&#105;&#112;&#116;&#58;alert(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"vbscript:msgbox(1)\">x</a>", "<a>x</a>"},
        {"<a href=\"data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==\">x</a>", "<a>x</a>"},
        {"<svg><style><img src=x onerror=alert(1)></style></svg>", ""},
        {"<svg onload=alert(1)><circle r=1></circle></svg>after", "after"},
        {"<math><mtext><table><mglyph><style><img src=x onerror=alert(1)>", ""},
        {"<noscript><p title=\"</noscript><img src=x onerror=alert(1)>\"></noscript>", ""},
        {"<template><img src=x onerror=1></template>t", "t"},
        {"<title><img src=x onerror=alert(1)></title><style>*{}</style><xmp><script>alert(1)</script></xmp>", ""},
        {"<iframe src=\"https://evil\"></iframe><iframe srcdoc=\"<script>alert(1)</script>\"></iframe>x", "x"},
        {"<form action=\"x\"><input name=a><button>Go</button></form>after", "after"},
        {"<object data=\"x.swf\"></object><embed src=\"x.swf\">e", "e"},
        {"<base href=\"https://evil/\"><meta http-equiv=\"refresh\" content=\"0;url=javascript:alert(1)\"><link rel=stylesheet href=x>", ""},
        {"<div onmouseover=\"alert(1)\" ONCLICK=x OnFocus=y>t</div>", "<div>t</div>"},
        {"<img src=1 alt=\"x`onerror=alert(1)`\">", "<img src=\"1\" alt=\"x`onerror=alert(1)`\">"},
        {"<img src=\"a\" alt='\"><script>alert(1)</script>'>", "<img src=\"a\" alt=\"&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;\">"},
        {"<p title=\"a\nb\" title=\"second\">x</p>", "<p title=\"a\nb\">x</p>"},
        {"<!-- <img src=x onerror=alert(1)> -->c", "c"},
        // A browser reads "<![CDATA[<img ...>" as a bogus comment; the parser finds the img in it. What is kept of it
        // is checked as any other tag, so the result is still safe.
        {"<![CDATA[<img src=x onerror=alert(1)>]]>d", "<img src=\"x\">]]&gt;d"},
        {"a < b > c &amp; &lt;script&gt; &copy; &nbsp;x", "a &lt; b &gt; c &amp; &lt;script&gt; © &nbsp;x"},
        {"<b>unclosed <i>tags", "<b>unclosed <i>tags</i></b>"},
        {"<b><i>bold italic</b> rest</i>", "<b><i>bold italic</i></b> rest"},
        {"<p>one<p>two", "<p>one</p><p>two</p>"},
        {"<ul><li>a<li>b</ul>", "<ul><li>a</li><li>b</li></ul>"},
        {"<table><tr><td>1<td>2</table>", "<table><tr><td>1</td><td>2</td></tr></table>"},
        {"<font color=red face=x size=1>red</font> <center>c</center>", "<font color=\"red\" face=\"x\" size=\"1\">red</font> <center>c</center>"},
        {"<x-widget>custom</x-widget>", "custom"},
        {"<img src=\"x\" <script>", ""},
        {"text <img src=x onerror=alert(1)", "text "},
        {"</p></div>stray end tags</b>", "stray end tags"},
        {"<br/><hr/><wbr>", "<br><hr><wbr>"},
        {"<div/>x", "<div></div>x"},
    };

    @TestFactory
    Stream<DynamicTest> knownCases() {
        return Stream.of(KNOWN).map(c -> DynamicTest.dynamicTest(c[0], () -> assertEquals(c[1], s(c[0]))));
    }

    @Test
    void urls_RelativeAndAllowedSchemesStay() {
        assertEquals(
            "<a href=\"/rel/path\">r</a><a href=\"#top\">h</a><a href=\"?q=1\">q</a><a href=\"mailto:a@b.c\">m</a>"
                + "<a href=\"tel:+123\">t</a><a href=\"https://ok.com/a?b=1&amp;c=2\">ok</a>",
            s("<a href=\"/rel/path\">r</a><a href=#top>h</a><a href=?q=1>q</a><a href=\"mailto:a@b.c\">m</a>"
                + "<a href=\"tel:+123\">t</a><a href=\"https://ok.com/a?b=1&amp;c=2\">ok</a>"));
    }

    @Test
    void urls_AreMadeAbsolute_WithThePageUrl() {
        HtmlDocument doc = HtmlDocument.parse("<a href=\"../x?a=1&amp;b=2\">x</a><img src=\"i.png\" srcset=\"s.png 1x, //cdn.example.com/b.png 2x\">",
            "https://example.com/blog/post/");

        assertEquals(
            "<a href=\"https://example.com/blog/x?a=1&amp;b=2\">x</a><img src=\"https://example.com/blog/post/i.png\" "
                + "srcset=\"https://example.com/blog/post/s.png 1x, https://cdn.example.com/b.png 2x\">",
            doc.sanitize());
        assertEquals(
            "<a href=\"../x?a=1&amp;b=2\">x</a><img src=\"i.png\" srcset=\"s.png 1x, //cdn.example.com/b.png 2x\">",
            doc.sanitize(new SanitizeOptions().absoluteUrls(false)));
    }

    @Test
    void urls_AnEmptyFragmentStays() {
        // as System.Uri resolves "#": the page's address without its fragment, and the '#'
        HtmlDocument doc = HtmlDocument.parse("<a href=\"#\">x</a>", "https://example.com/a?b=1#top");
        assertEquals("<a href=\"https://example.com/a?b=1#\">x</a>", doc.sanitize());
    }

    @Test
    void srcset_LosesOnlyTheBadCandidates() {
        assertEquals("<img srcset=\"a.png 1x, b.png 3x\">", s("<img srcset=\"a.png 1x, javascript:alert(1) 2x, b.png 3x\">"));
        assertEquals("<img>", s("<img srcset=\"javascript:alert(1) 2x\">"));
    }

    @Test
    void dataImages_OnlyWhenAllowed() {
        String html = "<img src=\"data:image/png;base64,iVBORw0KGgo=\"><img src=\"data:image/svg+xml;base64,PHN2Zz4=\">";

        assertEquals("<img><img>", s(html));
        assertEquals("<img src=\"data:image/png;base64,iVBORw0KGgo=\"><img>", s(html, new SanitizeOptions().allowDataImages(true)));
    }

    @Test
    void styles_KeepOnlyPlainAllowedDeclarations() {
        assertEquals(
            "<p style=\"color: red; font-family: 'Times New Roman'\">s</p>",
            s("<p style=\"color:red;background:url(javascript:alert(1));width:expression(alert(1));font-family: 'Times New Roman';position:fixed\">s</p>"));
        assertEquals("<p>s</p>", s("<p style=\"color:\\72 ed; behavior:url(x.htc); -moz-binding:url(x)\">s</p>"));
        assertEquals("<p>s</p>", s("<p style=\"color: red /* */\">s</p>"));
        assertEquals("<p>s</p>", s("<p style=\"background-image: image-set('x.png' 1x)\">s</p>"));
        SanitizeOptions noStyle = new SanitizeOptions();
        noStyle.allowedAttributes().remove("style");
        assertEquals("<p>s</p>", s("<p style=\"color:red\">s</p>", noStyle));
    }

    @Test
    void attributes_FirstOfTheSameNameIsKept_InLowerCase() {
        assertEquals("<div id=\"a\" class=\"c\">t</div>", s("<div ID=a id=b class=c CLASS=d>t</div>"));
    }

    @Test
    void options_ChangeWhatIsKept() {
        SanitizeOptions options = new SanitizeOptions().allowDataAttributes(true).linkRel("nofollow noopener");
        options.allowedTags().add("iframe");
        options.allowedAttributes().add("allowfullscreen");
        options.allowedTags().remove("b");

        assertEquals(
            "<iframe src=\"https://www.youtube.com/embed/x\" allowfullscreen></iframe>bold<span data-id=\"7\">s</span>"
                + "<a href=\"/x\" rel=\"nofollow noopener\">l</a><a>no href</a>",
            s("<iframe src=\"https://www.youtube.com/embed/x\" allowfullscreen srcdoc=\"<b>\"></iframe><b>bold</b>"
                + "<span data-id=7 onclick=x>s</span><a href=/x rel=author>l</a><a rel=author>no href</a>", options));

        // what is removed with its content keeps its text when it is taken out of the set
        SanitizeOptions keepText = new SanitizeOptions();
        keepText.removedWithContent().remove("button");
        assertEquals("Go", s("<button>Go</button>", keepText));

        // the sets ignore case
        SanitizeOptions upper = new SanitizeOptions();
        upper.allowedTags().remove("P");
        assertEquals("x", s("<p>x</p>", upper));
    }

    @Test
    void forbiddenTags_AreNeverWritten_EvenWhenAllowed() {
        SanitizeOptions options = new SanitizeOptions();
        for (String tag : new String[] {"script", "style", "svg", "math", "template", "noscript", "xmp", "plaintext", "base", "meta", "link"}) {
            options.allowedTags().add(tag);
        }
        options.allowedAttributes().add("onclick");
        options.allowedAttributes().add("srcdoc");

        assertEquals("<p>x</p>", s("<script>alert(1)</script><style>p{}</style><svg><g></g></svg><p onclick=x srcdoc=y>x</p>", options));
    }

    @Test
    void aTag_GivesTheTagWithItsContent_ADocumentAllOfIt() {
        HtmlDocument doc = HtmlDocument.parse("<html><body><div id=a onclick=x><p>one</p><script>x</script></div><p>two</p></body></html>");

        assertEquals("<div id=\"a\"><p>one</p></div>", doc.find(Query.by(Tag.DIV)).sanitize());
        assertEquals("<div id=\"a\"><p>one</p></div><p>two</p>", doc.sanitize());
        assertNull(Html.sanitize(null));
        assertEquals("", Html.sanitize(""));
    }

    @Test
    void xmlDeclaration_TheRestIsReadAsHtml() {
        // "<?xml" would make the parser read the page as XML; the browser reads the result as HTML
        assertEquals("<p>a</p><div>b</div>", s("<?xml version=\"1.0\"?><p>a<div>b</div>"));
    }

    @TestFactory
    Stream<DynamicTest> theSanitizedFixturePages_KeepTheirText() {
        return Stream.of(MarkdownTest.FIXTURES).map(f -> DynamicTest.dynamicTest(f[0], () -> {
            HtmlDocument doc = HtmlDocument.parse(MarkdownTest.read(f[0]), f[1]);
            String sanitized = doc.sanitize();

            // what a browser shows of the page is still there; only the text of buttons and other form controls is not
            String before = doc.find(Query.by(Tag.BODY)).text();
            String after = Html.toText(sanitized);
            assertTrue(after.length() >= before.length() * 0.8, f[0] + ": " + after.length() + " of " + before.length());
            check(sanitized, SanitizeOptions.DEFAULT_TAGS, SanitizeOptions.DEFAULT_ATTRIBUTES, f[0]);
            assertEquals(sanitized, Html.sanitize(sanitized), f[0]);
        }));
    }

    // ----- the differential check -----

    private static final String[] PIECES = {
        "<p>", "</p>", "<div class=\"a\">", "</div>", "<b>", "</b>", "<i>", "</i>", "<a href=\"/x\">", "<a href=\"javascript:alert(1)\">",
        "<a href=\"jav&#x09;ascript:1\">", "<a href=\"  JAVASCRIPT:1\">", "</a>", "<img src=x onerror=alert(1)>", "<img src=\"data:text/html,x\">",
        "<script>alert(1)</script>", "<script>", "</script>", "<style>b{}</style>", "<svg><a href=javascript:1>s</a></svg>",
        "<math><mi>x</mi><style><img src=x onerror=1></style></math>", "<table>", "<tr>", "<td>", "</td>", "</table>",
        "<ul>", "<li>", "</ul>", "<!--", "-->", "<!-- c -->", "<![CDATA[", "]]>", "<noscript>", "</noscript>", "<template>",
        "</template>", "<textarea>", "</textarea>", "<title>", "</title>", "<xmp>", "</xmp>", "<iframe src=x>", "</iframe>",
        "<form>", "<input value=\"x\">", "<select><option>o</select>", "<p title=\"", "\">", "'", "\"", "<", ">", "&",
        "&lt;", "&gt;", "&amp;", "&quot;", "&#60;", "&#x3c;", "text", " ", "\n", "<span style=\"color:red;background:url(x)\">",
        "<span style=\"x:expression(1)\">", "</span>", "<p onclick=\"x\">", "<div/>", "<br/>", "<x-y>", "</x-y>", "<!doctype html>",
        "<base href=x>", "<meta charset=x>", "<plaintext>", "<object data=x>", "</object>", "<a href=\"&#106;avascript:1\">",
        "<img srcset=\"a 1x, javascript:1 2x\">", "<p/onclick=1>", "<img/src=x/onerror=1>", "<a href=x id=a id=b ID=c>",
        "<IMG SRC=x ONERROR=1>", "</", "<!", "<?xml x?>", "<h1>", "</h1>", "<blockquote>", "</blockquote>", "<code>", "</code>",
    };

    @Test
    void randomMarkup_ABrowserSeesOnlyWhatIsAllowed_AndASecondPassChangesNothing() {
        // -Dfhp.fuzz.cases=1000000 runs a longer check locally
        int cases = Integer.getInteger("fhp.fuzz.cases", 3000);
        long seed = Long.getLong("fhp.fuzz.seed", 20261122L);
        Random random = new Random(seed);
        StringBuilder html = new StringBuilder();
        for (int n = 0; n < cases; n++) {
            html.setLength(0);
            int count = 1 + random.nextInt(24);
            for (int k = 0; k < count; k++) html.append(PIECES[random.nextInt(PIECES.length)]);

            String input = html.toString();
            String once = s(input);
            check(once, SanitizeOptions.DEFAULT_TAGS, SanitizeOptions.DEFAULT_ATTRIBUTES, input);
            assertEquals(once, s(once), "not stable: " + input);
        }
    }

    /** What a browser makes of sanitized has only allowed elements and attributes and safe URLs. */
    private static void check(String sanitized, Collection<String> tags, Collection<String> attributes, String input) {
        Set<String> allowedTags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        allowedTags.addAll(tags);
        allowedTags.addAll(Arrays.asList("html", "head", "body", "#root"));
        Set<String> allowedAttributes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        allowedAttributes.addAll(attributes);

        for (Element element : org.jsoup.Jsoup.parse(sanitized).getAllElements()) {
            String name = element.normalName();
            assertTrue(allowedTags.contains(name), "<" + name + "> from: " + input + "\n=> " + sanitized);

            for (Attribute attribute : element.attributes()) {
                String key = attribute.getKey();
                assertTrue(allowedAttributes.contains(key), key + " on <" + name + "> from: " + input);
                assertFalse(key.toLowerCase(Locale.ROOT).startsWith("on"), input);

                if (List.of("href", "src", "cite", "srcset").contains(key)) {
                    StringBuilder compact = new StringBuilder();
                    for (char c : attribute.getValue().toCharArray()) if (c > ' ') compact.append(c);
                    String v = compact.toString().toLowerCase(Locale.ROOT);
                    assertFalse(v.contains("javascript:") || v.contains("vbscript:") || v.startsWith("data:"),
                        key + "=\"" + attribute.getValue() + "\" from: " + input);
                }
                if (key.equals("style")) {
                    String v = attribute.getValue().toLowerCase(Locale.ROOT);
                    assertFalse(v.contains("url") || v.contains("expression") || v.contains("\\"), "style=\"" + attribute.getValue() + "\" from: " + input);
                }
            }
        }
    }

    @Test
    void conformancePages_ASecondPassChangesNothing() throws IOException {
        // every page of both conformance sets, with each option set: sanitizing the result again changes nothing
        int pages = 0;
        for (java.nio.file.Path[] page : FeatureConformanceTest.pages()) {
            String source = java.nio.file.Files.readString(page[0], java.nio.charset.StandardCharsets.UTF_8);
            for (SanitizeOptions options : new SanitizeOptions[] {null, FeatureConformanceTest.sanitizeA(), FeatureConformanceTest.sanitizeB()}) {
                String once = Html.sanitize(source, options);
                assertEquals(once, Html.sanitize(once, options), page[0].toString());
            }
            pages++;
        }
        assertEquals(613, pages);
    }
}
