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
        for (Path[] page : pages()) {
            Map<String, Object> want = (Map<String, Object>) MiniJson.parse(Files.readString(page[1], StandardCharsets.UTF_8));
            attributes += ((List<Object>) want.get("attributes")).size();
            forms += ((List<Object>) want.get("forms")).size();
            formOf += ((List<Object>) want.get("formOf")).size();
        }
        System.out.println("feature conformance: " + pages().size() + " pages, " + attributes + " tags with attributes, "
            + forms + " forms, " + formOf + " tags with a form");
        assertTrue(attributes > 10000 && forms > 100 && formOf > 500);
    }
}
