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

    /** The names the scheme module imports from typing ahead of Optional, each with its comma, or none. */
    public String typingImports() {
        return (OptionalBlock.isSet(context.get("isBearer")) ? "Callable, " : "")
                + (OptionalBlock.isSet(context.get("hasOAuth2MetadataUrl")) ? "ClassVar, " : "");
    }

    private List<?> list(String key) {
        final Object value = context.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(context);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(context);
    }



    /** The constructor parameters, each marked by whether an environment variable can supply it. */
    public List<Map<String, Object>> parameters() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("constructorParams")) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((key, value) -> row.put(String.valueOf(key), value));
            final boolean env = OptionalBlock.isSet(row.get("hasEnv"));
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
