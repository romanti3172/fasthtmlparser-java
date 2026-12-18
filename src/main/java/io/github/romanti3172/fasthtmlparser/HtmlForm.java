package io.github.romanti3172.fasthtmlparser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A {@code <form>} and what a browser would send when it is submitted: {@link #action()}, {@link #method()},
 * {@link #enctype()} and the {@link #fields(HtmlNode) fields}. Get one with {@link HtmlNode#form()} or
 * {@link HtmlDocument#forms()}.
 */
public final class HtmlForm {
    private static final int FORM = Tag.FORM.ordinal();
    private static final int INPUT = Tag.INPUT.ordinal();
    private static final int SELECT = Tag.SELECT.ordinal();
    private static final int TEXTAREA = Tag.TEXTAREA.ordinal();
    private static final int BUTTON = Tag.BUTTON.ordinal();
    private static final int OPTGROUP = Tag.OPTGROUP.ordinal();
    private static final int FIELDSET = Tag.FIELDSET.ordinal();
    private static final int LEGEND = Tag.LEGEND.ordinal();

    private final HtmlNode node;

    HtmlForm(HtmlNode node) {
        this.node = node;
    }

    /** The {@code <form>} tag. */
    public HtmlNode node() {
        return node;
    }

    /**
     * The URL the form is sent to: the action attribute decoded and made absolute against the page URL, or the page
     * URL when the form has no action.
     */
    public String action() {
        HtmlDocument doc = node.document();
        return Links.correctLink(Attrs.attrRaw(node, Attr.ACTION), doc.url(), doc.base);
    }

    /** "get" (the default), "post" or "dialog". */
    public String method() {
        switch (lowerTrimmed(node, Attr.METHOD)) {
            case "post":
                return "post";
            case "dialog":
                return "dialog";
            default:
                return "get";
        }
    }

    /** "application/x-www-form-urlencoded" (the default), "multipart/form-data" or "text/plain". */
    public String enctype() {
        switch (lowerTrimmed(node, Attr.ENCTYPE)) {
            case "multipart/form-data":
                return "multipart/form-data";
            case "text/plain":
                return "text/plain";
            default:
                return "application/x-www-form-urlencoded";
        }
    }

    /**
     * The controls of the form in document order: the input, select, textarea and button tags inside it, and those
     * outside it that name it with {@code form="id"}.
     */
    public List<HtmlNode> controls() {
        List<HtmlNode> controls = new ArrayList<>();
        for (HtmlNode n : node.document().nodes) {
            if (isControl(n) && owner(n) == node) controls.add(n);
        }
        return controls;
    }

    /** {@link #fields(HtmlNode)} without a submitter. */
    public List<Map.Entry<String, String>> fields() {
        return fields(null);
    }

    /**
     * The name / value pairs a browser sends when the form is submitted, in document order (see {@link #encode(List)}
     * for a request body). As in a browser:
     * <ul>
     * <li>controls without a name and disabled ones ({@code disabled}, or inside {@code <fieldset disabled>}) are left out;</li>
     * <li>a checkbox or radio button is sent only when checked, with its value or "on"; of the radio buttons with one
     * name only the last checked one is;</li>
     * <li>a select sends its selected options; one without {@code multiple} sends its last selected option, or the
     * first option that is not disabled when none is selected; an option without a value sends its text;</li>
     * <li>a textarea sends its text; line breaks are sent as CR LF;</li>
     * <li>submit buttons are sent only as the submitter: pass the button that is "clicked" (an ASP.NET postback often
     * needs it), or null; an image button sends {@code name.x=0} and {@code name.y=0};</li>
     * <li>file inputs are left out.</li>
     * </ul>
     */
    public List<Map.Entry<String, String>> fields(HtmlNode submitter) {
        List<HtmlNode> controls = controls();
        List<Map.Entry<String, String>> fields = new ArrayList<>(controls.size());

        // radio buttons with one name: only the last checked one is checked
        Map<String, HtmlNode> checkedRadios = new HashMap<>();
        for (HtmlNode c : controls) {
            if (c.key == INPUT && inputType(c).equals("radio") && Attrs.hasAttribute(c, Attr.CHECKED)) {
                checkedRadios.put(c.attr(Attr.NAME), c);
            }
        }

        for (HtmlNode c : controls) {
            if (isDisabled(c)) continue;
            String name = c.attr(Attr.NAME);

            if (c.key == INPUT) {
                String type = inputType(c);
                switch (type) {
                    case "image":
                        if (c != submitter) break;
                        add(fields, name.isEmpty() ? "x" : name + ".x", "0");
                        add(fields, name.isEmpty() ? "y" : name + ".y", "0");
                        break;
                    case "submit":
                        if (c == submitter && !name.isEmpty()) add(fields, name, c.attr(Attr.VALUE));
                        break;
                    case "reset":
                    case "button":
                    case "file":
                        break;
                    case "checkbox":
                    case "radio":
                        if (name.isEmpty() || !Attrs.hasAttribute(c, Attr.CHECKED)) break;
                        if (type.equals("radio") && checkedRadios.get(name) != c) break;
                        add(fields, name, Attrs.hasAttribute(c, Attr.VALUE) ? c.attr(Attr.VALUE) : "on");
                        break;
                    default:
                        if (!name.isEmpty()) add(fields, name, inputValue(c, type));
                        break;
                }
            } else if (c.key == BUTTON) {
                if (c == submitter && !name.isEmpty() && buttonType(c).equals("submit")) add(fields, name, c.attr(Attr.VALUE));
            } else if (c.key == SELECT) {
                if (!name.isEmpty()) addSelected(fields, c, name);
            } else if (c.key == TEXTAREA) {
                if (!name.isEmpty()) add(fields, name, textareaValue(c));
            }
        }
        return fields;
    }

    /**
     * The fields as an application/x-www-form-urlencoded body ("a=1&amp;b=x+y"), in their order, UTF-8: the body a
     * browser sends for a form with that enctype.
     */
    public static String encode(List<Map.Entry<String, String>> fields) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> f : fields) {
            if (b.length() > 0) b.append('&');
            b.append(URLEncoder.encode(f.getKey(), StandardCharsets.UTF_8)).append('=')
                .append(URLEncoder.encode(f.getValue(), StandardCharsets.UTF_8));
        }
        return b.toString();
    }

    /** The method in upper case and the action: "POST https://example.com/login". */
    @Override
    public String toString() {
        return Chars.upper(method()) + " " + action();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof HtmlForm && ((HtmlForm) o).node == node;
    }

    @Override
    public int hashCode() {
        return node.hashCode();
    }

    // ----- the form of a tag -----

    /** The form of a tag (see {@link HtmlNode#form()}). */
    static HtmlForm of(HtmlNode n) {
        if (n.key == FORM) return new HtmlForm(n);
        HtmlNode owner = owner(n);
        return owner == null ? null : new HtmlForm(owner);
    }

    static List<HtmlForm> toForms(List<HtmlNode> tags) {
        List<HtmlForm> forms = new ArrayList<>(tags.size());
        for (HtmlNode t : tags) forms.add(new HtmlForm(t));
        return forms;
    }

    /** The form owner of a tag, as a browser finds it: the form attribute first, then the nearest enclosing form. */
    static HtmlNode owner(HtmlNode n) {
        if (isControl(n) && Attrs.hasAttribute(n, Attr.FORM)) {
            String id = n.attr(Attr.FORM);
            if (id.isEmpty()) return null;
            HtmlNode target = n.document().find(Query.any().id(id));
            return target != null && target.key == FORM ? target : null;
        }
        return n.parentMatching(Query.by(Tag.FORM));
    }

    private static boolean isControl(HtmlNode n) {
        return n.key == INPUT || n.key == SELECT || n.key == TEXTAREA || n.key == BUTTON;
    }

    /** The decoded value of the attribute, trimmed and in lower case. */
    private static String lowerTrimmed(HtmlNode n, String attribute) {
        return Chars.lower(Chars.trimSpace(n.attr(attribute)));
    }

    private static String inputType(HtmlNode input) {
        return lowerTrimmed(input, Attr.TYPE);
    }

    private static String buttonType(HtmlNode button) {
        String type = lowerTrimmed(button, Attr.TYPE);
        return type.equals("reset") || type.equals("button") ? type : "submit";
    }

    /** The value of an input as a browser sanitizes it: text fields drop line breaks, url and email also trim. */
    private static String inputValue(HtmlNode input, String type) {
        String value = input.attr(Attr.VALUE);
        switch (type) {
            case "":
            case "text":
            case "search":
            case "tel":
            case "password":
                return stripLineBreaks(value);
            case "url":
            case "email":
                return trimAsciiWhitespace(stripLineBreaks(value));
            case "hidden":
            case "checkbox":
            case "radio":
            case "number":
            case "range":
            case "color":
            case "date":
            case "month":
            case "week":
            case "time":
            case "datetime-local":
                return value;
            default:
                // an unknown type is a text field
                return stripLineBreaks(value);
        }
    }

    private static String stripLineBreaks(String s) {
        if (s.indexOf('\r') < 0 && s.indexOf('\n') < 0) return s;
        return s.replace("\r", "").replace("\n", "");
    }

    /** Trims space, \t, \n, \f and \r. */
    private static String trimAsciiWhitespace(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && isAsciiWhitespace(s.charAt(start))) start++;
        while (end > start && isAsciiWhitespace(s.charAt(end - 1))) end--;
        return s.substring(start, end);
    }

    private static boolean isAsciiWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    /** The text of a textarea: character references decoded, a line break right after the start tag dropped. */
    private static String textareaValue(HtmlNode textarea) {
        // the content as written (body() trims it); the decoder makes line breaks LF
        if (textarea.innerStart <= 0 || textarea.innerEnd <= 0 || textarea.innerEnd + 1 < textarea.innerStart) return "";
        String text = Decode.decode(textarea.document().source().substring(textarea.innerStart, textarea.innerEnd + 1), false);
        return text.startsWith("\n") ? text.substring(1) : text;
    }

    private static void addSelected(List<Map.Entry<String, String>> fields, HtmlNode select, String name) {
        List<HtmlNode> options = select.findAll(Query.by(Tag.OPTION));

        if (Attrs.hasAttribute(select, Attr.MULTIPLE)) {
            for (HtmlNode o : options) {
                if (Attrs.hasAttribute(o, Attr.SELECTED) && !isDisabledOption(o)) add(fields, name, optionValue(o));
            }
            return;
        }

        // one option at most: the last selected one; with none, a drop-down (display size 1) selects the first enabled one
        HtmlNode chosen = null;
        for (HtmlNode o : options) {
            if (Attrs.hasAttribute(o, Attr.SELECTED)) chosen = o;
        }
        if (chosen == null && displaySize(select) == 1) {
            for (HtmlNode o : options) {
                if (!isDisabledOption(o)) {
                    chosen = o;
                    break;
                }
            }
        }
        if (chosen != null && !isDisabledOption(chosen)) add(fields, name, optionValue(chosen));
    }

    /** The size attribute when it is a positive integer (as .NET int.TryParse reads it), otherwise 1. */
    private static int displaySize(HtmlNode select) {
        String s = Chars.trimSpace(select.attr(Attr.SIZE));
        int i = 0;
        boolean negative = false;
        if (!s.isEmpty() && (s.charAt(0) == '+' || s.charAt(0) == '-')) {
            negative = s.charAt(0) == '-';
            i = 1;
        }
        if (i >= s.length()) return 1;
        long value = 0;
        for (; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return 1;
            value = value * 10 + (c - '0');
            if (value > Integer.MAX_VALUE + 1L) return 1;
        }
        if (negative || value == 0 || value > Integer.MAX_VALUE) return 1;
        return (int) value;
    }

    private static String optionValue(HtmlNode option) {
        return Attrs.hasAttribute(option, Attr.VALUE) ? option.attr(Attr.VALUE) : option.text();
    }

    private static boolean isDisabledOption(HtmlNode option) {
        if (Attrs.hasAttribute(option, Attr.DISABLED)) return true;
        HtmlNode parent = option.parent();
        return parent != null && parent.key == OPTGROUP && Attrs.hasAttribute(parent, Attr.DISABLED);
    }

    /** disabled, or inside a {@code <fieldset disabled>} but not inside the first {@code <legend>} of that fieldset. */
    private static boolean isDisabled(HtmlNode control) {
        if (Attrs.hasAttribute(control, Attr.DISABLED)) return true;
        HtmlNode child = control;
        for (HtmlNode parent = control.parent(); parent != null; child = parent, parent = parent.parent()) {
            if (parent.key != FIELDSET || !Attrs.hasAttribute(parent, Attr.DISABLED)) continue;
            HtmlNode legend = null;
            for (HtmlNode c : parent.children()) {
                if (c.key == LEGEND) {
                    legend = c;
                    break;
                }
            }
            if (legend != child) return true;
        }
        return false;
    }

    /** Adds a name / value pair with line breaks as CR LF, as a browser sends them. */
    private static void add(List<Map.Entry<String, String>> fields, String name, String value) {
        fields.add(new AbstractMap.SimpleImmutableEntry<>(normalizeLineBreaks(name), normalizeLineBreaks(value)));
    }

    private static String normalizeLineBreaks(String s) {
        if (s.indexOf('\r') < 0 && s.indexOf('\n') < 0) return s;
        return s.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n");
    }
}
