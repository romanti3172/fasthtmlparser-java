package io.github.romanti3172.fasthtmlparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The cases of the .NET FormTests and the Attributes tests of CoreApiTests. */
class FormsTest {
    static String show(List<Map.Entry<String, String>> fields) {
        return fields.stream().map(f -> f.getKey() + "=" + f.getValue()).collect(Collectors.joining(" "));
    }

    static String formFields(String html) {
        return show(HtmlDocument.parse(html).find(Query.by(Tag.FORM)).form().fields());
    }

    @Test
    void attributesAllInSourceOrder() {
        HtmlDocument doc = HtmlDocument.parse("<A HREF=\"/x?a=1&amp;b=2\" Data-Id=5 title='It&#39;s' disabled ID=1 id=2 empty=\"\">x</A>");
        List<TagAttribute> attributes = doc.find(Query.by(Tag.A)).attributes();

        assertEquals(Arrays.asList("href", "data-id", "title", "disabled", "id", "empty"),
            attributes.stream().map(TagAttribute::name).collect(Collectors.toList()));
        assertEquals(Arrays.asList("/x?a=1&b=2", "5", "It's", "", "1", ""),
            attributes.stream().map(TagAttribute::value).collect(Collectors.toList()));

        assertEquals("/x?a=1&amp;b=2", attributes.get(0).body());
        assertFalse(attributes.get(3).hasValue());
        assertEquals("", attributes.get(3).body());
        assertTrue(attributes.get(5).hasValue());
        assertEquals("data-id=\"5\" disabled", attributes.get(1) + " " + attributes.get(3));
        assertEquals(attributes, doc.find(Query.by(Tag.A)).attributes());
    }

    @Test
    void attributesEmptyForNonElements() {
        HtmlDocument doc = HtmlDocument.parse("<!DOCTYPE html><!-- <b id=1> --><p>x</p>");

        assertEquals(0, doc.find(Query.by(Tag.DOCTYPE)).attributes().size());
        assertEquals(0, doc.find(Query.by(Tag.COMMENT)).attributes().size());
        assertEquals(0, doc.find(Query.by(Tag.P)).attributes().size());
    }

    @Test
    void formActionMethodEnctype() {
        HtmlDocument doc = HtmlDocument.parse(
            "<form id=\"f\" action=\"/login?next=%2F&amp;x=1\" method=\"POST\"><input name=\"a\" value=\"1\"></form>\n"
                + "<form><input name=\"b\"></form>",
            "https://example.com/account/page");

        List<HtmlForm> forms = doc.forms();
        assertEquals(2, forms.size());

        assertEquals("https://example.com/login?next=%2F&x=1", forms.get(0).action());
        assertEquals("post", forms.get(0).method());
        assertEquals("application/x-www-form-urlencoded", forms.get(0).enctype());
        assertEquals("POST https://example.com/login?next=%2F&x=1", forms.get(0).toString());

        assertEquals("https://example.com/account/page", forms.get(1).action());
        assertEquals("get", forms.get(1).method());

        // a control gives its form
        assertSame(forms.get(0).node(), doc.find(Query.by(Tag.INPUT)).form().node());
        assertEquals(forms.get(0), doc.find(Query.by(Tag.INPUT)).form());
        assertNull(HtmlDocument.parse("<body><p>x</p></body>").find(Query.by(Tag.P)).form());

        // the forms inside a tag
        assertEquals(0, doc.find(Query.by(Tag.FORM)).forms().size());
        assertEquals(1, HtmlDocument.parse("<div><form></form></div>").find(Query.by(Tag.DIV)).forms().size());
    }

    @Test
    void enctypeAndMethodValues() {
        HtmlDocument doc = HtmlDocument.parse("<form method=' Dialog ' enctype='MULTIPART/form-data'></form>"
            + "<form method=put enctype='text/plain'></form>");
        List<HtmlForm> forms = doc.forms();
        assertEquals("dialog", forms.get(0).method());
        assertEquals("multipart/form-data", forms.get(0).enctype());
        assertEquals("get", forms.get(1).method());
        assertEquals("text/plain", forms.get(1).enctype());
    }

    @Test
    void fieldsAspNetPostback() {
        HtmlDocument doc = HtmlDocument.parse(
            "<form method=\"post\" action=\"./Default.aspx\" id=\"form1\">\n"
                + "  <input type=\"hidden\" name=\"__VIEWSTATE\" id=\"__VIEWSTATE\" value=\"/wEPDwUK&#43;LTk=\" />\n"
                + "  <input type=\"hidden\" name=\"__EVENTVALIDATION\" value=\"abc\" />\n"
                + "  <input type=\"text\" name=\"txtSearch\" value=\"phone\" />\n"
                + "  <input type=\"submit\" name=\"btnSearch\" value=\"Search\" />\n"
                + "  <input type=\"submit\" name=\"btnClear\" value=\"Clear\" />\n"
                + "</form>",
            "https://example.com/app/Default.aspx");

        HtmlForm form = doc.find(Query.by(Tag.FORM)).form();
        assertEquals("https://example.com/app/Default.aspx", form.action());
        assertEquals("__VIEWSTATE=/wEPDwUK+LTk= __EVENTVALIDATION=abc txtSearch=phone", show(form.fields()));

        HtmlNode button = doc.find(Query.by(Tag.INPUT).attr("name", "btnSearch"));
        List<Map.Entry<String, String>> fields = form.fields(button);
        assertEquals("__VIEWSTATE=/wEPDwUK+LTk= __EVENTVALIDATION=abc txtSearch=phone btnSearch=Search", show(fields));
        assertEquals("__VIEWSTATE=%2FwEPDwUK%2BLTk%3D&__EVENTVALIDATION=abc&txtSearch=phone&btnSearch=Search",
            HtmlForm.encode(fields));
    }

    @Test
    void fieldsRules() {
        HtmlDocument doc = HtmlDocument.parse(
            "<form id=\"f\">\n"
                + "  <input name=\"noValue\"><input value=\"no name\"><input name=\"off\" disabled value=\"x\">\n"
                + "  <input type=\"checkbox\" name=\"c1\" checked><input type=\"checkbox\" name=\"c2\" value=\"yes\" checked>\n"
                + "  <input type=\"checkbox\" name=\"c3\" value=\"no\">\n"
                + "  <input type=\"radio\" name=\"r\" value=\"1\" checked><input type=\"radio\" name=\"r\" value=\"2\" checked>\n"
                + "  <select name=\"s1\"><option disabled>a<option value=\"b\">B</select>\n"
                + "  <select name=\"s2\"><option>a<option selected>  b  c  <option selected>d</select>\n"
                + "  <select name=\"s3\" multiple><option selected>a<option>b<option selected value=\"c\">C</select>\n"
                + "  <select name=\"s4\" size=\"3\"><option>a</select>\n"
                + "  <select name=\"s5\"><optgroup disabled><option selected>a</optgroup></select>\n"
                + "  <textarea name=\"t\">\n"
                + "line1\n"
                + "line2 &amp; more</textarea>\n"
                + "  <fieldset disabled><legend><input name=\"inLegend\" value=\"1\"></legend><input name=\"inFieldset\" value=\"2\"></fieldset>\n"
                + "  <input type=\"file\" name=\"file\"><input type=\"reset\" name=\"reset\"><button name=\"b\">B</button>\n"
                + "</form>\n"
                + "<input name=\"outside\" value=\"o\" form=\"f\"><input name=\"other\" value=\"x\" form=\"missing\">");

        assertEquals("noValue= c1=on c2=yes r=2 s1=b s2=d s3=a s3=c t=line1\r\nline2 & more inLegend=1 outside=o",
            show(doc.find(Query.by(Tag.FORM)).form().fields()));
        assertNull(doc.find(Query.by(Tag.INPUT).attr("name", "other")).form());
    }

    // Where AngleSharp 1.x differs from the HTML standard and browsers (the .NET tests check these against the standard).
    @Test
    void fieldsAsTheStandardSays() {
        // value sanitization: text fields drop line breaks; email and url also trim whitespace
        assertEquals("e=a@b.c u=http://x/ t=ab", formFields(
            "<form><input type=\"email\" name=\"e\" value=\"  a@b.c  \"><input type=\"url\" name=\"u\" value=\" http://x/ \"><input name=\"t\" value=\"a&#10;b\"></form>"));

        // line breaks are sent as CR LF in every value, not only in a textarea
        assertEquals("h=l1\r\nl2", formFields("<form><input type=\"hidden\" name=\"h\" value=\"l1&#10;l2\"></form>"));

        // a control outside the form with form="id" belongs to it
        assertEquals("in=1 out=2 ta=x", formFields(
            "<form id=\"f\"><input name=\"in\" value=\"1\"></form><input name=\"out\" value=\"2\" form=\"f\"><textarea name=\"ta\" form=\"f\">x</textarea>"));

        // an empty name is left out; so is an <input type=button>, which is never a submitter
        assertEquals("n=5", formFields(
            "<form><input name=\"\" value=\"nameless\"><input type=\"button\" name=\"x\" value=\"X\"><input name=\"n\" value=\"5\"></form>"));
    }

    // The snippets the .NET tests compare with AngleSharp's form submission; the results here are AngleSharp's.
    // Each case: the form, its fields, then Fields(submitter) for each button, input type=submit and input type=image.
    static final String[][] SNIPPETS = {
        {"<form method=\"post\"><input name=\"a\" value=\"1\"><input type=\"hidden\" name=\"h\" value=\"x&amp;y\"><input name=\"sp\" value=\"a b+c\"></form>",
            "a=1 h=x&y sp=a b+c"},
        {"<form method=\"post\"><input type=\"checkbox\" name=\"c\" checked><input type=\"checkbox\" name=\"c\" value=\"2\" checked><input type=\"checkbox\" name=\"d\"></form>",
            "c=on c=2"},
        {"<form method=\"post\"><input type=\"radio\" name=\"r\" value=\"1\" checked><input type=\"radio\" name=\"r\" value=\"2\"><input type=\"radio\" name=\"q\" value=\"x\" checked><input type=\"radio\" name=\"q\" value=\"y\" checked></form>",
            "r=1 q=y"},
        {"<form method=\"post\"><select name=\"s\"><option>one<option>two</select><select name=\"t\"><option value=\"1\">x<option value=\"2\" selected>y</select></form>",
            "s=one t=2"},
        {"<form method=\"post\"><select name=\"m\" multiple><option selected>a<option>b<option selected>c</select><select name=\"e\"></select></form>",
            "m=a m=c"},
        {"<form method=\"post\"><select name=\"d\"><option disabled>a<option>b</select><select name=\"g\"><optgroup label=\"x\" disabled><option>a</optgroup><option>b</select></form>",
            "d=b g=b"},
        {"<form method=\"post\"><select name=\"z\" size=\"4\"><option>a<option>b</select><select name=\"w\"><option selected disabled>a<option>b</select></form>",
            ""},
        {"<form method=\"post\"><textarea name=\"t\">  first&lt;b&gt;</textarea><textarea name=\"u\">\nx\r\ny</textarea></form>",
            "t=  first<b> u=x\r\ny"},
        {"<form method=\"post\"><fieldset disabled><input name=\"a\" value=\"1\"><legend><input name=\"b\" value=\"2\"></legend></fieldset><fieldset><input name=\"c\" disabled value=\"3\"><input name=\"d\" value=\"4\"></fieldset></form>",
            "b=2 d=4"},
        {"<form method=\"post\"><fieldset disabled><legend>t</legend><legend><input name=\"second\" value=\"1\"></legend></fieldset></form>",
            ""},
        {"<form method=\"post\"><input name=\"a\" value=\"1\" form=\"nowhere\"><input name=\"b\" value=\"2\"></form>",
            "b=2"},
        {"<form method=\"post\"><input type=\"submit\" name=\"s\" value=\"Go\"><input type=\"image\" name=\"i\"><input type=\"file\" name=\"f\"><button name=\"b\" value=\"v\">B</button><input type=\"reset\" name=\"r\" value=\"R\"></form>",
            "", "s=Go", "i.x=0 i.y=0", "b=v"},
        {"<form method=\"post\"><input type=\"weird\" name=\"w\" value=\"v\"><input name=\"ünï\" value=\"значение\"><input type=\"number\" name=\"n\" value=\"5\"></form>",
            "w=v ünï=значение n=5"},
    };

    @Test
    void fieldsSnippets() {
        for (String[] c : SNIPPETS) {
            HtmlDocument doc = HtmlDocument.parse("<!DOCTYPE html><html><body>" + c[0] + "</body></html>", "https://example.com/");
            HtmlForm form = doc.find(Query.by(Tag.FORM)).form();
            assertEquals(c[1], show(form.fields()), c[0]);

            List<HtmlNode> buttons = new ArrayList<>();
            for (HtmlNode n : form.controls()) {
                String type = n.attr("type");
                if (n.tag() == Tag.BUTTON || type.equals("submit") || type.equals("image")) buttons.add(n);
            }
            assertEquals(c.length - 2, buttons.size(), c[0]);
            for (int i = 0; i < buttons.size(); i++) {
                HtmlNode b = buttons.get(i);
                assertEquals(c[i + 2], show(b.form().fields(b)), c[0] + ", submitter " + i);
            }
        }
    }

    @Test
    void fieldsLoginPage() throws Exception {
        HtmlDocument doc = HtmlDocument.parse(ApiTest.fixture("quotes/login.html"), "https://quotes.toscrape.com/login");
        List<Map.Entry<String, String>> fields = doc.find(Query.by(Tag.FORM)).form().fields();
        assertEquals(3, fields.size(), show(fields));
        assertEquals("csrf_token", fields.get(0).getKey());
        assertTrue(fields.get(0).getValue().length() > 10);
        assertEquals("username= password=", show(fields.subList(1, 3)));
    }
}
