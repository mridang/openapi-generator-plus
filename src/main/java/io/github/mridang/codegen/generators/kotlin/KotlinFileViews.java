package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        context.put("ktDeprecations", OptionalBlock.when(KotlinApiViews.present(context.get("schemeDeprecated"))));
        context.put("ktThrowing", OptionalBlock.when(KotlinApiViews.present(context.get("hasEnvVars"))));
        context.put("ktMetadataUrls", OptionalBlock.when(KotlinApiViews.present(context.get("hasOAuth2MetadataUrl"))));
        final List<Map<String, Object>> parameters = new ArrayList<>();
        for (final Object item : list(context.get("constructorParams"))) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((key, value) -> row.put(String.valueOf(key), value));
            final Object kind = row.get("kind");
            for (final String name : List.of("host", "credential", "provider")) {
                row.put(name, OptionalBlock.when(name.equals(kind)));
            }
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
        context.put("ktFamilies", OptionalBlock.when(KotlinApiViews.present(context.get("parentIsFamily"))));
        final List<Map<String, Object>> statuses = new ArrayList<>();
        for (final Object status : list(context.get("statuses"))) {
            statuses.add(Map.of("status", status, "separator", separator(statuses.size())));
        }
        context.put("ktStatuses", statuses);
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String separator(int before) {
        return before == 0 ? "" : ", ";
    }
}
