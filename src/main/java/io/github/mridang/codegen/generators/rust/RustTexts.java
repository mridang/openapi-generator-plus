package io.github.mridang.codegen.generators.rust;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** The small decisions the views of the logicless Rust templates share. */
final class RustTexts {

    private RustTexts() {}

    /** Whether a value of the template data counts as given: not null, false or empty. */
    static boolean given(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof CharSequence) {
            return ((CharSequence) value).length() > 0;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return true;
    }

    static String text(@Nullable Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** The items of a value that may be a list, none when it is not one. */
    static List<Object> items(@Nullable Object value) {
        return value instanceof Collection ? new ArrayList<>((Collection<?>) value) : new ArrayList<>();
    }

    /** A copy of a row of template data that a view may add to. */
    static Map<String, Object> copy(@Nullable Object row) {
        final Map<String, Object> copy = new HashMap<>();
        if (row instanceof Map) {
            ((Map<?, ?>) row).forEach((key, value) -> copy.put(String.valueOf(key), value));
        }
        return copy;
    }

    /**
     * Rows that print one value each with a comma between them: every row is a copy that also holds
     * {@code separator}, empty on the last one.
     */
    static List<Map<String, Object>> separated(@Nullable Object rows) {
        final List<Object> items = items(rows);
        final List<Map<String, Object>> separated = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            final Map<String, Object> row = copy(items.get(i));
            row.put("separator", i + 1 < items.size() ? ", " : "");
            separated.add(row);
        }
        return separated;
    }

    /** Text as it stands inside a Rust string literal. */
    static String inString(@Nullable String text) {
        return text(text)
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }
}
