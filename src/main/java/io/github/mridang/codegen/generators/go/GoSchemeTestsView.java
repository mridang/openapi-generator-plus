package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * What the template of the per-scheme authenticator tests prints, as prepared lists. The template
 * reads it as {@code goSchemeTests} and only loops.
 *
 * <p>Each behaviour id names one test, so the first scheme of a kind owns a test of its own and the
 * others run as subtests of the single test that carries the id. Which block a scheme is printed in
 * is decided here, once, as a list of one item or none on the scheme's row.
 */
public final class GoSchemeTestsView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> quote;

    GoSchemeTestsView(Map<String, Object> data, UnaryOperator<String> quote) {
        this.data = data;
        this.quote = quote;
    }

    /** One item when some scheme is HTTP Basic. */
    public List<Boolean> basic() {
        return OptionalBlock.when(isSet(data.get("hasSchemeBasic")));
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, data);
    }

    /** One item when some scheme is a Bearer scheme, so the test file imports the context package. */
    public List<Boolean> bearerImportLines() {
        return OptionalBlock.when(isSet(data.get("hasSchemeBearer")));
    }

    /** One item when some scheme is an OAuth 2 or OpenID Connect scheme, so the test file imports them. */
    public List<Boolean> oauthImportLines() {
        return OptionalBlock.when(isSet(data.get("hasSchemeOAuth")));
    }

    /** One item when some scheme carries an API key. */
    public List<Boolean> apiKey() {
        return OptionalBlock.when(isSet(data.get("hasSchemeApiKey")));
    }


    /** One row per scheme under test, with the blocks it is printed in. */
    public List<Map<String, Object>> schemes() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Object declared = data.get("schemeAuthTests");
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            rows.add(row((Map<?, ?>) item));
        }
        return rows;
    }

    /** The schemes as one group, for a test that holds a subtest per scheme; none without schemes. */
    public List<Map<String, Object>> groups() {
        final List<Map<String, Object>> schemes = schemes();
        return schemes.isEmpty() ? List.of() : List.of(Map.of("schemes", schemes));
    }

    /**
     * The subtest line of a scheme in a group: the test runs the scheme's own test of a scenario.
     *
     * @param className the class name of the scheme, as the template prints it
     * @param scenario the name of the scheme's test that the subtest runs
     * @return the line without its indentation
     */
    private static String subtestLine(@Nullable Object className, String scenario) {
        final String name = Objects.toString(className, "");
        return "t.Run(\"" + name + "\", scheme" + name + scenario + ")";
    }

    private Map<String, Object> row(Map<?, ?> scheme) {
        final Map<String, Object> row = new HashMap<>();
        scheme.forEach((key, value) -> row.put(String.valueOf(key), value));
        final boolean firstBasic = isSet(scheme.get("firstBasic"));
        final boolean firstBearer = isSet(scheme.get("firstBearer"));
        final boolean firstApiKey = isSet(scheme.get("firstApiKey"));
        final boolean firstEnvScheme = isSet(scheme.get("firstEnvScheme"));
        final boolean bearer = isSet(scheme.get("isBearer"));
        final boolean apiKey = isSet(scheme.get("isApiKey"));
        final Object failsId = scheme.get("failsId");
        final Object failsNamingId = scheme.get("failsNamingId");
        row.put("basics", OptionalBlock.when(isSet(scheme.get("isBasic"))));
        row.put("bearers", OptionalBlock.when(bearer));
        row.put("apiKeys", OptionalBlock.when(apiKey));
        row.put("oauths", OptionalBlock.when(isSet(scheme.get("isOAuth"))));
        row.put("firstBasics", OptionalBlock.when(firstBasic));
        row.put("firstBearers", OptionalBlock.when(firstBearer));
        row.put("firstApiKeys", OptionalBlock.when(firstApiKey));
        row.put("firstEnvSchemes", OptionalBlock.when(firstEnvScheme));
        row.put("laterBearers", OptionalBlock.when(bearer && !firstBearer));
        row.put("laterApiKeys", OptionalBlock.when(apiKey && !firstApiKey));
        row.put("bearerBhv", (firstBearer ? "// bhv: auth004" : "") + (!firstBearer ? "// bhv: langgo116" : ""));
        row.put("neitherFirstBasicNorFirstEnv", OptionalBlock.when(!firstBasic && !firstEnvScheme));
        row.put("kindPreferenceRunLines", OptionalBlock.of(!firstBasic && !firstBearer && !firstApiKey
                ? subtestLine(scheme.get("className"), "PrefersTheArguments") : null));
        row.put("envPreferenceRunLines", OptionalBlock.of(!firstEnvScheme
                ? subtestLine(scheme.get("className"), "PrefersTheArguments") : null));
        row.put("modeFailureRunLines", OptionalBlock.of(!firstBearer
                ? subtestLine(scheme.get("className"), "FailsByMode") : null));
        row.put("unnamedFailures", OptionalBlock.when(!firstBasic && !firstBearer && !isSet(failsNamingId)));
        row.put("unidentifiedFailures", OptionalBlock.when(!isSet(failsId)));
        row.put("failsIds", failsId != null && isSet(failsId) ? List.of(failsId) : List.of());
        row.put("failsNamingIds", failsNamingId != null && isSet(failsNamingId) ? List.of(failsNamingId) : List.of());
        row.put("metadataUrls", OptionalBlock.of(isSet(scheme.get("metadataUrlTest"))
                ? quote.apply(String.valueOf(scheme.get("oauth2MetadataUrl"))) : null));
        final List<Map<String, Object>> variables = new ArrayList<>();
        final Object envVars = scheme.get("envVars");
        final List<?> declared = envVars instanceof List ? (List<?>) envVars : List.of();
        for (int i = 0; i < declared.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) declared.get(i);
            variables.add(Map.of("envName", Objects.toString(variable.get("envName"), ""),
                    "field", Objects.toString(variable.get("field"), ""),
                    "separator", i + 1 < declared.size() ? ", " : ""));
        }
        row.put("variables", variables);
        /* The constructor call after the host: a blank argument for each variable when the test reads the
         * environment, or the sample value of each field when the test passes its own. */
        row.put("blankArguments", declared.stream().map(variable -> ", \"\"").collect(Collectors.joining()));
        row.put("explicitArguments", declared.stream()
                .map(variable -> ", schemeArgValue(\"" + fieldOf(variable) + "\")")
                .collect(Collectors.joining()));
        return row;
    }

    private static String fieldOf(Object variable) {
        return Objects.toString(((Map<?, ?>) variable).get("field"), "");
    }
}
