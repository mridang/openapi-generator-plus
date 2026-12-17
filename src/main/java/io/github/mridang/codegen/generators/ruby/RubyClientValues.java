package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/**
 * The values the logicless Ruby templates of the client, its tests and its examples read. Each
 * optional part of those templates is a list of no items or one, decided here.
 */
final class RubyClientValues {

    private RubyClientValues() {}

    /**
     * Adds the values of the supporting files.
     *
     * @param data the data of the supporting files, extended
     * @param read reads a property of the generation by name
     */
    static void put(final Map<String, Object> data, final Function<String, Object> read) {
        data.put("rubyDigestBlocks", OptionalBlock.when(truthy(read.apply("hasDigestAuth"))));
        data.put("rubyDeviceBlocks", OptionalBlock.when(truthy(read.apply("hasOAuth2DeviceAuthorization"))));
        final List<?> headers = list(read.apply("apiKeyHeaderNames"));
        data.put("rubyApiKeyHeaders", headers);
        data.put("rubyApiKeyHeaderBlocks", OptionalBlock.when(!headers.isEmpty()));
        data.put("rubyNoApiKeyHeaderBlocks", OptionalBlock.when(headers.isEmpty()));
        final List<String> lowered = new ArrayList<>();
        for (final Object header : headers) {
            lowered.add(String.valueOf(((Map<?, ?>) header).get("nameLower")));
        }
        final List<Map<String, Object>> words = new ArrayList<>();
        for (int i = 0; i < lowered.size(); i++) {
            words.add(Map.of("word", lowered.get(i), "gap", i == lowered.size() - 1 ? "" : " "));
        }
        data.put("rubyApiKeyHeaderWords", OptionalBlock.of(words.isEmpty() ? null : Map.of("words", words)));
        final List<?> errors = list(read.apply("errorSchemas"));
        data.put("rubyFirstErrorSchemas", errors.isEmpty() ? List.of() : List.of(errors.get(0)));
        putExample(data, read);
    }

    private static void putExample(final Map<String, Object> data, final Function<String, Object> read) {
        final Object operation = read.apply("exampleOperation");
        final Object group = read.apply("exampleOperationGroup");
        List<Map<String, Object>> returning = List.of();
        List<Map<String, Object>> silent = List.of();
        final boolean present = truthy(read.apply("hasExampleOperation")) && operation != null;
        if (present) {
            final Map<String, Object> call = new HashMap<>();
            call.put("exampleGroup", group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : "");
            final Object returnType;
            if (operation instanceof CodegenOperation) {
                call.put("exampleMethod", ((CodegenOperation) operation).operationId);
                returnType = ((CodegenOperation) operation).returnType;
            } else {
                call.put("exampleMethod", ((Map<?, ?>) operation).get("operationId"));
                returnType = ((Map<?, ?>) operation).get("returnType");
            }
            if (truthy(returnType)) {
                returning = List.of(call);
            } else {
                silent = List.of(call);
            }
        }
        data.put("rubyReturningExamples", returning);
        data.put("rubySilentExamples", silent);
        data.put("rubyNoExampleBlocks", OptionalBlock.when(!present));
    }

    /**
     * Adds the values of one scheme authenticator and of its signature file.
     *
     * @param context the context the two templates are rendered with, read and extended
     */
    static void putScheme(final Map<String, Object> context) {
        final boolean oauth = truthy(context.get("isOAuth"));
        context.put("rubyOAuthSchemes", OptionalBlock.when(oauth));
        context.put("rubyPlainSchemes", OptionalBlock.when(!oauth));
        context.put("rubyDeprecatedSchemes", OptionalBlock.when(truthy(context.get("schemeDeprecated"))));
        context.put("rubyMetadataUrls", OptionalBlock.when(truthy(context.get("hasOAuth2MetadataUrl"))));
        context.put("rubyResolutionBreaks", OptionalBlock.when(!list(context.get("resolutions")).isEmpty()));
        context.put("rubySuperArguments", separated(list(context.get("superArgs"))));
    }

    /**
     * The items of a list, each with the separator that follows it: a comma after every item but
     * the last.
     *
     * @param items the items
     * @return one row per item, with {@code text} and {@code separator}
     */
    static List<Map<String, Object>> separated(final List<?> items) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            rows.add(Map.of("text", items.get(i), "separator", i == items.size() - 1 ? "" : ","));
        }
        return rows;
    }

    static List<?> list(@Nullable final Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** Whether a mustache section on the value would have been printed. */
    static boolean truthy(@Nullable final Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }
}
