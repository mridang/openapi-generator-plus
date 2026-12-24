package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What the logicless templates that write one file per security scheme or per error schema read, as
 * {@code pyOne}: the optional blocks of the file, each a list of no items or one, and the lists with
 * their separators. It reads the file's context when the template asks.
 */
public final class PythonSchemeFileView {

    /** The argument that carries the key of an API key scheme. */
    private static final String API_KEY = "api_key";

    private final Map<String, Object> context;

    PythonSchemeFileView(Map<String, Object> context) {
        this.context = context;
    }

    /** The names the scheme module imports from typing ahead of Optional, each with its comma, or none. */
    public String typingImports() {
        return (OptionalBlock.isSet(context.get("isBearer")) || takesApiKey() ? "Callable, " : "")
                + (OptionalBlock.isSet(context.get("hasOAuth2MetadataUrl")) ? "ClassVar, " : "");
    }

    private List<?> list(String key) {
        final Object value = context.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        final Map<String, Object> flags = new HashMap<>(context);
        flags.put("isApiKey", takesApiKey());
        return io.github.mridang.codegen.generators.DecidedFlags.when(flags);
    }



    /** The import of the parent of an error schema when the parent is not the SDK's own base, as one line or none. */
    public List<String> parentImportLines() {
        return OptionalBlock.of(OptionalBlock.isSet(context.get("parentIsApi")) ? null
                : "from " + text("packageName") + ".errors." + text("parentFilename") + " import "
                        + text("parentClassName"));
    }

    /** The status code parameter of an error schema whose parent is a family base, as one item or none. */
    public List<Boolean> statusCodeParameter() {
        return OptionalBlock.when(OptionalBlock.isSet(context.get("parentIsFamily")));
    }

    /** The status code argument of an error schema whose parent is a family base, as one item or none. */
    public List<Boolean> statusCodeArgument() {
        return OptionalBlock.when(OptionalBlock.isSet(context.get("parentIsFamily")));
    }

    /** The name of a deprecated security scheme, as one item or none. */
    public List<Object> deprecatedSchemeNames() {
        return OptionalBlock.of(OptionalBlock.isSet(context.get("schemeDeprecated")) ? context.get("schemeName") : null);
    }

    /** The token provider parameter of a bearer scheme, as one item or none. */
    public List<Boolean> tokenProviderArgument() {
        return OptionalBlock.when(OptionalBlock.isSet(context.get("isBearer")));
    }

    private boolean takesApiKey() {
        return list("superArgs").contains(API_KEY);
    }

    /** The text of a value of the context, or empty text when it has none. */
    private String text(String key) {
        return Objects.toString(context.get(key), "");
    }

    /**
     * The constructor parameters, each marked by whether an environment variable can supply it. An API key
     * scheme also takes the function that returns its key.
     */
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
        if (takesApiKey()) {
            out.add(Map.of(
                    "name", "api_key_provider",
                    "type", "Optional[Callable[[], str]] = None",
                    "pyEnv", OptionalBlock.when(false),
                    "pyNoEnv", OptionalBlock.when(true)));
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
