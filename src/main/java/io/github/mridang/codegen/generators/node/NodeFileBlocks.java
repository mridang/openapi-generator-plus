package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** The lists the logicless templates of an options class and of a response headers class read. */
final class NodeFileBlocks {

    private NodeFileBlocks() {}

    private static List<Boolean> when(@Nullable Object value) {
        return OptionalBlock.when(OptionalBlock.isSet(value));
    }

    /**
     * The mark that makes a declared field optional.
     *
     * @param optional whether the field may be left out
     * @return {@code ?} when the field is optional, else empty
     */
    static String optionalMark(boolean optional) {
        return optional ? "?" : "";
    }

    /**
     * The suffix that adds null to the type of a declared field.
     *
     * @param nullable whether the field may be null
     * @return the text {@code | null} when the field is nullable, else empty
     */
    static String nullableSuffix(boolean nullable) {
        return nullable ? " | null" : "";
    }

    /**
     * Puts the lists of an options class on its context and on its rows.
     *
     * @param context the context of the class
     * @param rows one row per field
     * @param doc the doc comment rules of the language
     */
    static void options(Map<String, Object> context, List<Map<String, Object>> rows, DocText doc) {
        context.put("temporalBlocks", when(context.get("hasTemporalImport")));
        context.put("brandBlocks", when(context.get("hasBrandImports")));
        context.put("bodySourceBlocks", when(context.get("hasBodySourceImport")));
        context.put("modelGapBlocks", when(context.get("hasModelImports")));
        for (final Map<String, Object> row : rows) {
            final boolean examples = OptionalBlock.isSet(row.get("hasPluralExamples"));
            final boolean deprecated = OptionalBlock.isSet(row.get("deprecated"));
            final List<String> description = NodeTemplateBlocks.text(row.get("description"), doc::comment);
            final List<Map<String, Object>> exampleDocs = new ArrayList<>();
            if (examples) {
                final List<String> lines = new ArrayList<>();
                for (final Object entry : (List<?>) row.getOrDefault("pluralExamples", List.of())) {
                    final Map<?, ?> example = (Map<?, ?>) entry;
                    lines.add(doc.line(DocExamples.label(example) + " - " + example.get("value")));
                }
                exampleDocs.add(Map.of("descriptions", description, "lines", lines,
                        "deprecatedBlocks", OptionalBlock.when(deprecated)));
            }
            row.put("exampleDocs", exampleDocs);
            row.put("deprecatedDescriptions", !examples && deprecated ? description : List.of());
            row.put("bareDeprecatedBlocks", OptionalBlock.when(!examples && deprecated && description.isEmpty()));
            row.put("plainDescriptions", !examples && !deprecated ? description : List.of());
            row.put("optionalMark", optionalMark(!OptionalBlock.isSet(row.get("required"))));
            row.put("nullableSuffix", nullableSuffix(OptionalBlock.isSet(row.get("isNullable"))));
        }
    }

    /**
     * Puts the lists of a response headers class on its context.
     *
     * @param context the context of the class
     * @param headers the decided headers of the operation
     * @param doc the doc comment rules of the language
     */
    static void responseHeaders(Map<String, Object> context, DecidedResponseHeaders headers, DocText doc) {
        context.put("parserBlocks", OptionalBlock.when(headers.usesParser()));
        context.put("integerBlocks", OptionalBlock.when(headers.usesInteger()));
        context.put("int64Blocks", OptionalBlock.when(headers.usesInt64()));
        context.put("doubleBlocks", OptionalBlock.when(headers.usesDouble()));
        context.put("booleanBlocks", OptionalBlock.when(headers.usesBoolean()));
        context.put("dateTimeBlocks", OptionalBlock.when(headers.usesDateTime()));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            rows.add(headerRow(header, doc));
        }
        context.put("headerRows", rows);
    }

    private static Map<String, Object> headerRow(DecidedResponseHeaders.Header header, DocText doc) {
        final Map<String, Object> row = new HashMap<>();
        row.put("wireLiteral", header.wireLiteral());
        row.put("headerNameDoc", header.headerNameDoc());
        row.put("fieldName", header.fieldName());
        row.put("fieldType", header.fieldType());
        row.put("kind", header.kind());
        row.put("parser", header.hasParser() ? header.parser() : "");
        final List<String> description = header.hasDescription()
                ? List.of(doc.comment(header.description())) : List.of();
        final boolean example = header.hasExample();
        final boolean described = header.hasDescription();
        row.put("exampleDocs", example ? List.of(Map.of(
                "descriptions", description,
                "bareBlocks", OptionalBlock.when(!described),
                "exampleLine", doc.line(header.example()))) : List.of());
        row.put("describedDocs", example ? List.of() : description);
        row.put("bareDocs", OptionalBlock.when(!example && !described));
        final boolean array = header.isArray();
        final boolean cookie = array && header.isSetCookie();
        final boolean split = array && !header.isSetCookie();
        final boolean parsed = header.hasParser();
        row.put("parsedCookieBlocks", OptionalBlock.when(cookie && parsed));
        row.put("textCookieBlocks", OptionalBlock.when(cookie && !parsed));
        row.put("parsedListBlocks", OptionalBlock.when(split && parsed));
        row.put("textListBlocks", OptionalBlock.when(split && !parsed));
        row.put("parsedScalarBlocks", OptionalBlock.when(!array && parsed));
        row.put("textScalarBlocks", OptionalBlock.when(!array && !parsed));
        return row;
    }
}
