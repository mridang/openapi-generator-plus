package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the logicless templates that write one file per security scheme or per error schema read, as
 * {@code pyOne}: the optional blocks of the file, each a list of no items or one, and the lists with
 * their separators. It reads the file's context when the template asks.
 */
public final class PythonSchemeFileView {

    private final Map<String, Object> context;

    PythonSchemeFileView(Map<String, Object> context) {
        this.context = context;
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(PythonParameterView.present(context.get(key)));
    }

    private List<?> list(String key) {
        final Object value = context.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    public List<Boolean> bearer() {
        return when("isBearer");
    }

    public List<Boolean> metadataUrl() {
        return when("hasOAuth2MetadataUrl");
    }

    public List<Boolean> deprecated() {
        return when("schemeDeprecated");
    }

    /** The constructor parameters, each marked by whether an environment variable can supply it. */
    public List<Map<String, Object>> parameters() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("constructorParams")) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((key, value) -> row.put(String.valueOf(key), value));
            final boolean env = PythonParameterView.present(row.get("hasEnv"));
            row.put("pyEnv", OptionalBlock.when(env));
            row.put("pyNoEnv", OptionalBlock.when(!env));
            out.add(row);
        }
        return out;
    }

    /** The arguments of the call to the base class, each with the separator that follows it. */
    public List<Map<String, String>> superArguments() {
        return texts(list("superArgs"));
    }

    /** Whether the parent of an error class lives in a module of its own, to import. */
    public List<Boolean> parentImport() {
        return OptionalBlock.when(!PythonParameterView.present(context.get("parentIsApi")));
    }

    /** Whether the error class takes the status code, its parent covering more than one status. */
    public List<Boolean> family() {
        return when("parentIsFamily");
    }

    /** The statuses an error schema is declared under, each with the separator that follows it. */
    public List<Map<String, String>> statuses() {
        return texts(list("statuses"));
    }

    static List<Map<String, String>> texts(List<?> items) {
        final List<Map<String, String>> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            out.add(Map.of("text", String.valueOf(items.get(i)), "separator", i == items.size() - 1 ? "" : ", "));
        }
        return out;
    }
}
