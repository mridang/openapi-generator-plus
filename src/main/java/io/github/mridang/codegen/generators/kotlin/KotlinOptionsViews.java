package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Prepares what the two logicless per-operation templates print: the Options class and the typed
 * response headers.
 */
final class KotlinOptionsViews {

    private KotlinOptionsViews() {}

    /**
     * Completes the context of an Options class with the lists its template loops over.
     *
     * @param context the decided context of the class, changed in place
     * @param comment escapes prose for a doc comment
     */
    static void options(Map<String, Object> context, UnaryOperator<String> comment) {
        for (final String key : List.of("requiredParams", "optionalParams")) {
            final Object rows = context.get(key);
            if (rows instanceof List) {
                for (final Object row : (List<?>) rows) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> parameter = (Map<String, Object>) row;
                    parameter(parameter, comment);
                }
            }
        }
        context.put("uuidOptIns", OptionalBlock.when(KotlinApiViews.present(context.get("usesUuid"))));
        context.put("copies", OptionalBlock.when(KotlinApiViews.present(context.get("hasCopy"))));
    }

    static void parameter(Map<String, Object> row, UnaryOperator<String> comment) {
        final boolean deprecated = KotlinApiViews.present(row.get("deprecated"));
        final boolean exampled = KotlinApiViews.present(row.get("hasPluralExamples"));
        final Object description = row.get("description");
        final String text = KotlinApiViews.present(description) ? comment.apply(String.valueOf(description)) : null;
        row.put("deprecatedDocs", OptionalBlock.of(deprecated ? text : null));
        row.put("bareDeprecatedDocs", OptionalBlock.when(deprecated && text == null));
        row.put("deprecations", OptionalBlock.when(deprecated));
        row.put("exampleDocs", OptionalBlock.when(!deprecated && exampled));
        row.put("exampleDescriptions", OptionalBlock.of(!deprecated && exampled ? text : null));
        row.put("plainDocs", OptionalBlock.of(!deprecated && !exampled ? text : null));
        row.put("nullMarks", OptionalBlock.when(KotlinApiViews.present(row.get("requiredNullable"))));
        final Object value = row.get("defaultValue");
        final boolean defaulted = KotlinApiViews.present(row.get("isBodyParam")) && KotlinApiViews.present(value);
        final boolean string = KotlinApiViews.present(row.get("isString"));
        row.put("stringDefaults", OptionalBlock.of(defaulted && string ? value : null));
        row.put("literalDefaults", OptionalBlock.of(defaulted && !string ? value : null));
        row.put("nullDefaults", OptionalBlock.when(!defaulted));
    }

    /**
     * Completes the context of a typed response headers class with the lists its template loops over.
     *
     * @param headers the decided headers
     * @param context the context of the class, changed in place
     * @param comment escapes prose for a doc comment
     */
    static void responseHeaders(
            DecidedResponseHeaders headers, Map<String, Object> context, UnaryOperator<String> comment) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            rows.add(header(header, comment));
        }
        context.put("headerRows", rows);
        context.put("integralPatterns", OptionalBlock.when(headers.usesIntegral()));
        context.put("fractionalPatterns", OptionalBlock.when(headers.usesFractional()));
        context.put("scalarReaders", OptionalBlock.when(headers.hasScalar()));
        context.put("parserErrors", OptionalBlock.when(headers.usesParser()));
        context.put("integerParsers", OptionalBlock.when(headers.usesInteger()));
        context.put("longParsers", OptionalBlock.when(headers.usesLong()));
        context.put("doubleParsers", OptionalBlock.when(headers.usesDouble()));
        context.put("floatParsers", OptionalBlock.when(headers.usesFloat()));
        context.put("decimalParsers", OptionalBlock.when(headers.usesDecimal()));
        context.put("dateTimeParsers", OptionalBlock.when(headers.usesDateTime()));
        context.put("booleanParsers", OptionalBlock.when(headers.usesBoolean()));
    }

    static Map<String, Object> header(DecidedResponseHeaders.Header header, UnaryOperator<String> comment) {
        final Map<String, Object> row = new LinkedHashMap<>();
        final boolean described = header.hasDescription();
        final boolean exampled = header.hasExample();
        final String text = described ? comment.apply(header.description()) : null;
        row.put("header", header);
        row.put("exampleDocs", OptionalBlock.when(exampled));
        row.put("exampleDescriptions", OptionalBlock.of(exampled ? text : null));
        row.put("exampleFallbacks", OptionalBlock.when(exampled && !described));
        row.put("plainDocs", OptionalBlock.of(!exampled ? text : null));
        row.put("plainFallbacks", OptionalBlock.when(!exampled && !described));
        final String parser = header.parser();
        final boolean lines = header.isSetCookie();
        final boolean array = !lines && header.isArray();
        final boolean scalar = !lines && !header.isArray();
        row.put("lineReads", OptionalBlock.when(lines));
        row.put("textListReads", OptionalBlock.when(array && parser == null));
        row.put("parsedListReads", OptionalBlock.of(array ? parser : null));
        row.put("textReads", OptionalBlock.when(scalar && parser == null));
        row.put("parsedReads", OptionalBlock.of(scalar ? parser : null));
        return row;
    }
}
