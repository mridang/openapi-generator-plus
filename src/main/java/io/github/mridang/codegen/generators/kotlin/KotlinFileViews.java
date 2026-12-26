package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/** Prepares what the logicless Kotlin templates of an authenticator and of an error schema print. */
final class KotlinFileViews {

    private KotlinFileViews() {}

    /**
     * Adds the lists of a per-scheme authenticator to its context.
     *
     * @param context the context of the authenticator, with its decided values
     */
    static void authenticator(Map<String, Object> context) {
        context.put("ktDeprecations", OptionalBlock.when(OptionalBlock.isSet(context.get("schemeDeprecated"))));
        context.put("ktThrowing", OptionalBlock.of(OptionalBlock.isSet(context.get("hasEnvVars"))
                ? "@throws IllegalArgumentException if a credential is neither passed nor set in its variable" : null));
        context.put("ktRevocationUrls", OptionalBlock.when(OptionalBlock.isSet(context.get("hasRevocationUrl"))));
        context.put("ktMetadataUrls", OptionalBlock.when(OptionalBlock.isSet(context.get("hasOAuth2MetadataUrl"))));
        final List<Map<String, Object>> parameters = new ArrayList<>();
        for (final Object item : list(context.get("constructorParams"))) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((key, value) -> row.put(String.valueOf(key), value));
            row.put("declaredType", declaredType(row.get("kind")));
            row.put("doc", parameterDoc(row));
            row.put("separator", separator(parameters.size()));
            parameters.add(row);
        }
        context.put("ktParameters", parameters);
        final List<Map<String, Object>> arguments = new ArrayList<>();
        for (final Object item : list(context.get("superArgs"))) {
            arguments.add(Map.of("text", item, "separator", separator(arguments.size())));
        }
        context.put("ktSuperArguments", arguments);
    }

    /**
     * Adds the lists of the exception of an error schema to its context.
     *
     * @param context the context of the exception, with its decided values
     */
    static void errorSchema(Map<String, Object> context) {
        final boolean family = OptionalBlock.isSet(context.get("parentIsFamily"));
        context.put("ktStatusDocs",
                OptionalBlock.of(family ? "@param statusCode the HTTP status code of the response" : null));
        context.put("ktStatusParameters", OptionalBlock.of(family ? "statusCode: Int," : null));
        context.put("ktStatusArguments", OptionalBlock.of(family ? "statusCode," : null));
        context.put("superStatusArgument", family ? "statusCode, " : "");
        final List<Map<String, Object>> statuses = new ArrayList<>();
        for (final Object status : list(context.get("statuses"))) {
            statuses.add(Map.of("status", status, "separator", separator(statuses.size())));
        }
        context.put("ktStatuses", statuses);
    }

    /**
     * The declared type of a constructor parameter of an authenticator, by the kind of the parameter.
     *
     * @param kind the kind of the parameter: host, credential or provider
     * @return the type with its default, or nothing for any other kind
     */
    static String declaredType(@Nullable Object kind) {
        if ("host".equals(kind)) {
            return "String";
        }
        if ("credential".equals(kind)) {
            return "String? = null";
        }
        if ("provider".equals(kind)) {
            return "(suspend () -> String)? = null";
        }
        return "";
    }

    /**
     * The doc text of a constructor parameter of an authenticator, after its name, by the kind of the parameter.
     *
     * @param row the parameter, with its kind, name and the variable it is read from
     * @return the text, or nothing for any other kind
     */
    static String parameterDoc(Map<String, Object> row) {
        final Object kind = row.get("kind");
        if ("host".equals(kind)) {
            return "the base URL of the API";
        }
        if ("credential".equals(kind)) {
            return "the " + Objects.toString(row.get("name"), "") + " credential; left out, it is read once from `"
                    + Objects.toString(row.get("variable"), "") + "` (an empty value counts as unset)";
        }
        if ("provider".equals(kind)) {
            return "returns the current credential on every request, used when neither the argument nor the "
                    + "environment variable is set";
        }
        return "";
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String separator(int before) {
        return before == 0 ? "" : ", ";
    }
}
