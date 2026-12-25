package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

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
        context.put("fileOptIns", OptionalBlock.of(OptionalBlock.isSet(context.get("usesUuid"))
                ? "@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)" : null));
        context.put("copies", OptionalBlock.when(OptionalBlock.isSet(context.get("hasCopy"))));
    }

    static void parameter(Map<String, Object> row, UnaryOperator<String> comment) {
        final boolean deprecated = OptionalBlock.isSet(row.get("deprecated"));
        final boolean exampled = OptionalBlock.isSet(row.get("hasPluralExamples"));
        final Object description = row.get("description");
        final String text = OptionalBlock.isSet(description) ? comment.apply(String.valueOf(description)) : null;
        row.put("deprecatedDocs", OptionalBlock.of(deprecated ? text : null));
        row.put("bareDeprecatedDocs", OptionalBlock.of(
                deprecated && text == null ? "/** @deprecated This parameter is deprecated. */" : null));
        row.put("deprecations",
                OptionalBlock.of(deprecated ? "@Deprecated(\"This parameter is deprecated.\")" : null));
        row.put("exampleDocs", OptionalBlock.when(!deprecated && exampled));
        row.put("exampleDescriptions", OptionalBlock.of(!deprecated && exampled ? text : null));
        row.put("plainDocs", OptionalBlock.of(!deprecated && !exampled ? text : null));
        row.put("nullMark", nullMark(OptionalBlock.isSet(row.get("requiredNullable"))));
        final Object value = row.get("defaultValue");
        final boolean defaulted = OptionalBlock.isSet(row.get("isBodyParam")) && OptionalBlock.isSet(value);
        final boolean string = OptionalBlock.isSet(row.get("isString"));
        row.put("initializer", initializer(defaulted, string, value));
    }

    /**
     * The nullable mark of a parameter's type.
     *
     * @param nullable whether the parameter is required and nullable
     * @return the mark, or nothing
     */
    static String nullMark(boolean nullable) {
        return nullable ? "?" : "";
    }

    /**
     * The initializer of an optional body parameter: its default as a literal, or null when it has none.
     *
     * @param defaulted whether the parameter has a default
     * @param string whether the default is a string, which is quoted
     * @param value the default, as the codegen literal
     * @return the initializer expression
     */
    static String initializer(boolean defaulted, boolean string, @Nullable Object value) {
        if (!defaulted) {
            return "null";
        }
        return string ? "\"" + value + "\"" : String.valueOf(value);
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
        context.put("integralPatterns", OptionalBlock.of(
                headers.usesIntegral() ? "private val INTEGER = Regex(\"[+-]?[0-9]+\")" : null));
        context.put("fractionalPatterns", OptionalBlock.of(headers.usesFractional()
                ? "private val DECIMAL = Regex(\"[+-]?([0-9]+(\\\\.[0-9]*)?|\\\\.[0-9]+)([eE][+-]?[0-9]+)?\")" : null));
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
        final String text = described ? comment.apply(header.description())
                : "The `" + header.headerNameDoc() + "` response header; null when the response does not carry it.";
        row.put("header", header);
        row.put("exampleDocs", OptionalBlock.when(exampled));
        row.put("exampleDescriptions", OptionalBlock.of(exampled ? text : null));
        row.put("plainDocs", OptionalBlock.of(!exampled ? text : null));
        final String parser = header.parser();
        final boolean lines = header.isSetCookie();
        final boolean array = !lines && header.isArray();
        final boolean scalar = !lines && !header.isArray();
        row.put("textLines", OptionalBlock.of(textLine(header, lines, scalar && parser == null)));
        row.put("textListReads", OptionalBlock.when(array && parser == null));
        row.put("parsedListReads", OptionalBlock.of(array ? parser : null));
        row.put("parsedReads", OptionalBlock.of(scalar ? parser : null));
        return row;
    }

    /** The argument that reads a header as its lines or as its text, null for a header read in another way. */
    @Nullable
    private static String textLine(DecidedResponseHeaders.Header header, boolean lines, boolean text) {
        final String wire = "\"" + header.wireLiteral() + "\"";
        if (lines) {
            return header.varName() + " = headers.getAll(" + wire + ").takeIf { it.isNotEmpty() },";
        }
        return text ? header.varName() + " = header(headers, " + wire + ")," : null;
    }
}
