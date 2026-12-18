package io.github.romanti3172.fasthtmlparser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The structured data of a page (schema.org and the like): the items it describes, such as a product with its
 * offers, a breadcrumb list, an article or an organization, as {@link HtmlDocument#jsonLd()} read them.
 * <p>
 * {@link #items()} are the items at the top of the blocks: an array and a {@code "@graph"} are opened, so a page with
 * {@code {"@graph":[{"@type":"WebPage"},{"@type":"Product"}]}} gives two items. The items inside them (the offers of
 * a product, its brand) are read with {@link StructuredItem#getItems} or found anywhere with {@link #findAll}.
 * <p>
 * A block that is not JSON even after the usual mistakes are put right (raw line breaks and {@code \'} in strings,
 * trailing commas and semicolons, comments, CDATA, several objects one after another) is left out and named in
 * {@link #errors()}; nothing is thrown.
 *
 * <pre>{@code
 * StructuredData data = HtmlDocument.parse(html, url).jsonLd();
 * StructuredItem product = data.find("Product");
 * if (product != null) {
 *     StructuredItem offer = product.getItem("offers");
 *     System.out.println(product.getString("name") + ": " + (offer == null ? null : offer.getDecimal("price")));
 * }
 * }</pre>
 */
public final class StructuredData {
    private static final int MAX_DEPTH = 64;

    /** No items and no errors: what a null document gives. */
    public static final StructuredData EMPTY = new StructuredData(Collections.emptyList(), Collections.emptyList(), null);

    private final List<StructuredItem> items;
    private final List<StructuredDataError> errors;
    final Links.Url base;
    private volatile Map<String, StructuredItem> ids;

    StructuredData(List<StructuredItem> items, List<StructuredDataError> errors, Links.Url base) {
        this.items = Collections.unmodifiableList(items);
        this.errors = Collections.unmodifiableList(errors);
        this.base = base;
        for (StructuredItem item : items) item.owner = this;
    }

    /** The items at the top of the blocks, in the order of the page. */
    public List<StructuredItem> items() {
        return items;
    }

    /** The blocks that could not be read. */
    public List<StructuredDataError> errors() {
        return errors;
    }

    /**
     * Every item of the type, at the top or inside another one (a {@code Product} in the {@code mainEntity} of a
     * {@code WebPage}, the {@code Offer} items of a product), in the order of the page. The type is compared without
     * the schema.org prefix and the case: {@code "product"} finds {@code "https://schema.org/Product"}, but not
     * {@code "ProductGroup"}.
     */
    public List<StructuredItem> findAll(String type) {
        if (type == null) throw new NullPointerException("type");
        type = StructuredItem.shortType(type);
        List<StructuredItem> found = new ArrayList<>();
        for (StructuredItem item : items) walk(item.value(), item, 0, found, type);
        return found;
    }

    /** The first item of the type, at the top or inside another one; null when there is none. See {@link #findAll}. */
    public StructuredItem find(String type) {
        List<StructuredItem> all = findAll(type);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * The item with this {@code "@id"}, at the top or inside another one, as it is written (no address is made
     * absolute). A reference (an object with only {@code "@id"}) does not count. Null when there is none.
     */
    public StructuredItem findById(String id) {
        if (id == null) throw new NullPointerException("id");
        Map<String, StructuredItem> map = ids;
        if (map == null) {
            map = new HashMap<>();
            for (StructuredItem item : items) index(item.value(), item, 0, map);
            ids = map;
        }
        return map.get(id);
    }

    private static void walk(JsonValue element, StructuredItem top, int depth, List<StructuredItem> found, String type) {
        if (depth > MAX_DEPTH) return;
        if (element.isArray()) {
            for (int i = 0; i < element.size(); i++) walk(element.at(i), top, depth + 1, found, type);
            return;
        }
        if (!element.isObject()) return;

        if (StructuredItem.hasType(element, type)) found.add(depth == 0 ? top : top.nested(element));
        for (int i = 0; i < element.size(); i++) {
            if (skipped(element.name(i))) continue;
            walk(element.at(i), top, depth + 1, found, type);
        }
    }

    private static void index(JsonValue element, StructuredItem top, int depth, Map<String, StructuredItem> ids) {
        if (depth > MAX_DEPTH) return;
        if (element.isArray()) {
            for (int i = 0; i < element.size(); i++) index(element.at(i), top, depth + 1, ids);
            return;
        }
        if (!element.isObject()) return;

        String id = StructuredItem.idOf(element);
        if (id != null && !StructuredItem.isReference(element) && !ids.containsKey(id)) {
            ids.put(id, depth == 0 ? top : top.nested(element));
        }
        for (int i = 0; i < element.size(); i++) {
            if (skipped(element.name(i))) continue;
            index(element.at(i), top, depth + 1, ids);
        }
    }

    // "@graph" was opened into items of its own; "@context" holds no items
    private static boolean skipped(String name) {
        return name.equals("@context") || name.equals("@graph");
    }
}
