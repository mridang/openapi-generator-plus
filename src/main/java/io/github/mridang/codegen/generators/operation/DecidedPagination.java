package io.github.mridang.codegen.generators.operation;

import java.util.Objects;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * How one operation pages, as {@link PaginationDetector} decided it. It is immutable; a language supplies only
 * the text of the paginator type it prints.
 */
public final class DecidedPagination {

    /**
     * The clause that ends an offset or page list at the flag of its page, empty when the page has none.
     *
     * @param present whether the page has the flag
     * @param property the name of the flag as the documentation shows it
     * @param sentence the clause in the comment syntax of the language, with {@code %s} for the name
     * @return the clause
     */
    public static String hasMoreNote(boolean present, @Nullable Object property, String sentence) {
        return present ? sentence.replace("%s", Objects.toString(property, "")) : "";
    }

    /** How the next page of a list is asked for. */
    public enum Style {
        TOKEN, LINK, OFFSET, PAGE, ID, BODY
    }

    private final Map<String, Object> values;
    private final Style style;

    DecidedPagination(Map<String, Object> values) {
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        this.style = Style.valueOf(String.valueOf(values.get("style")).toUpperCase(Locale.ROOT));
    }

    /** The values the templates read under {@code pagination}, as a new map the caller may add to. */
    public Map<String, Object> view() {
        return new LinkedHashMap<>(values);
    }

    /** How the next page is asked for. */
    public Style style() {
        return style;
    }

    /** Whether the next page is a URL, from a {@code Link} header or from the body, so there is no cursor. */
    public boolean urlPaged() {
        return style == Style.LINK || style == Style.BODY;
    }

    /** Whether every page is requested with a query parameter of its own: a cursor, an offset or a page number. */
    public boolean sendsCursor() {
        return !urlPaged();
    }

    /** Whether the next cursor is read from the page: a token or an id. */
    public boolean readsCursor() {
        return style == Style.TOKEN || style == Style.ID;
    }

    /** Whether the end of the list is read from a {@code has_more} flag. */
    public boolean readsHasMore() {
        return style != Style.TOKEN && Boolean.TRUE.equals(values.get("hasHasMore"));
    }

    /** Whether the request parameter that starts a page is a whole number the client counts itself. */
    public boolean countsPages() {
        return style == Style.OFFSET || style == Style.PAGE;
    }

    /** The printed type of one item. */
    public String itemType() {
        return String.valueOf(values.get("itemType"));
    }

    /** The class name of the model of one item, or null when an item is not a model. */
    @Nullable
    public String itemModel() {
        return text("itemModel");
    }

    /** The wire name of the query parameter that starts a page, or null for a URL-driven list. */
    @Nullable
    public String requestParam() {
        return text("requestParam");
    }

    /** The name of that parameter as the language writes it, or null for a URL-driven list. */
    @Nullable
    public String requestParamName() {
        return text("requestParamName");
    }

    /** The printed type of that parameter, or null for a URL-driven list. */
    @Nullable
    public String cursorType() {
        return text("cursorType");
    }

    /**
     * The cursor argument of the paginator type. Which of the three it is depends only on how the list
     * pages; a language declares how it writes the two that are not the parameter's own type.
     *
     * @param countedType the type of an offset or a page number, as the language writes it
     * @param noCursorType what the language writes for a list that follows a URL
     * @return the printed type
     */
    public String cursorTypeArgument(String countedType, String noCursorType) {
        if (urlPaged()) {
            return noCursorType;
        }
        return countsPages() ? countedType : String.valueOf(cursorType());
    }

    @Nullable
    private String text(String key) {
        Object value = values.get(key);
        return value == null ? null : value.toString();
    }
}
