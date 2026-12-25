package io.github.mridang.codegen.generators.operation;

import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The calls of the reference page as the actions of an OpenAPI Overlay, each of which adds an
 * {@code x-codeSamples} entry to its operation (D970). Applying the overlays of several SDKs one after
 * the other gives an operation one entry per language, because an overlay appends to a list.
 */
public final class CodeSamples {

    private static final Set<String> METHODS =
            Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace", "query");

    private CodeSamples() {
    }

    /**
     * The actions of an overlay.
     *
     * @param groups the groups of the reference page
     * @param source writes the code of a call, from the row of the call with those of its operation and group
     * @return one row per call with its {@code target}, {@code label} and {@code source}, each a quoted text
     */
    public static List<Map<String, Object>> of(List<Map<String, Object>> groups, Function<Map<String, Object>, String> source) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Map<String, Object> group : groups) {
            for (final Map<String, Object> entry : rows(group.get("entries"))) {
                for (final Map<String, Object> call : rows(entry.get("calls"))) {
                    final Map<String, Object> context = new HashMap<>(group);
                    context.putAll(entry);
                    context.putAll(call);
                    rows.add(Map.of(
                            "target", quoted(target(String.valueOf(entry.get("path")), String.valueOf(entry.get("httpMethod")))),
                            "label", quoted(String.valueOf(entry.get("method"))),
                            "source", quoted(source.apply(context).stripTrailing())));
                }
            }
        }
        return rows;
    }

    /** The JSONPath of an operation: a method the path item has no field for is an additional operation. */
    static String target(String path, String method) {
        final String item = "$.paths['" + path.replace("\\", "\\\\").replace("'", "\\'") + "']";
        final String field = method.toLowerCase(Locale.ROOT);
        return METHODS.contains(field) ? item + "." + field : item + ".additionalOperations['" + method + "']";
    }

    /**
     * A text as a double-quoted YAML scalar, which a JSON string is.
     *
     * @param text the text
     * @return the quoted text
     */
    public static String quoted(String text) {
        return TextNode.valueOf(text).toString();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(@javax.annotation.Nullable Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : List.of();
    }
}
