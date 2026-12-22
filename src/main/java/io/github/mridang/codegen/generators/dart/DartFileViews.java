package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Prepares what the logicless Dart templates of an Options class and of a response headers class print:
 * values, and lists of no items or one item for the parts that are optional.
 */
public final class DartFileViews {

    private DartFileViews() {}

    /**
     * Adds the printed parts of an Options class to its template context.
     *
     * @param context the context, with its parameter rows
     */
    static void options(Map<String, Object> context) {
        context.put("dartBodySourceImports", OptionalBlock.when(present(context, "hasBodySourceImport")));
        context.put("dartModelImportBlocks", OptionalBlock.when(present(context, "hasDartImports")));
        context.put("dartAuthFields", OptionalBlock.when(present(context, "hasAuthField")));
        context.put("dartCursorCopies", OptionalBlock.when(present(context, "hasCursorCopy")));
        final Object params = context.get("params");
        if (params instanceof List) {
            for (final Object row : (List<?>) params) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> param = (Map<String, Object>) row;
                optionsParameter(param);
            }
        }
    }

    static void optionsParameter(Map<String, Object> param) {
        param.put("dartDescriptions", DartOperationView.docBlock(param.get("description")));
        final List<Map<String, String>> examples = new ArrayList<>();
        final Object plural = param.get("pluralExamples");
        if (plural instanceof List) {
            for (final Object example : (List<?>) plural) {
                examples.add(Map.of(
                        "summary", DartOperationView.doc(DartOperationView.field(Objects.requireNonNull(example), "summary")),
                        "prose", DartOperationView.doc(DartOperationView.field(example, "description")),
                        "value", BetterDartCodegen.toDartDocLines(DartOperationView.field(example, "value"))));
            }
        }
        param.put("dartExamples", examples);
        param.put("dartDeprecations", OptionalBlock.when(present(param, "deprecated")));
        final boolean required = present(param, "required");
        final Map<String, Object> field = new HashMap<>();
        field.put("suffix", !required || present(param, "requiredNullable") ? "?" : "");
        param.put("dartFields", List.of(field));
        param.put("dartRequired", OptionalBlock.when(required));
        param.put("dartOptional", OptionalBlock.when(!required));
        param.put("dartCopiedValue", present(param, "isCursor") ? "cursor" : Objects.toString(param.get("name"), ""));
    }

    private static boolean present(Map<String, Object> map, String key) {
        return OptionalBlock.isSet(map.get(key));
    }

    /**
     * Adds the printed parts of a response headers class to its template context.
     *
     * @param headers the decided headers of the operation
     * @param context the template context
     */
    static void responseHeaders(DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("dartDateTime", OptionalBlock.when(headers.usesDateTime()));
        context.put("dartScalar", OptionalBlock.when(headers.hasScalar()));
        context.put("dartSetCookie", OptionalBlock.when(headers.hasSetCookie()));
        context.put("dartSplitList", OptionalBlock.when(headers.hasSplitList()));
        context.put("dartInteger", OptionalBlock.when(headers.usesInteger()));
        context.put("dartDouble", OptionalBlock.when(headers.usesDouble()));
        context.put("dartBoolean", OptionalBlock.when(headers.usesBoolean()));
        final List<Map<String, Object>> rows = new ArrayList<>();
        headers.headers().forEach(header -> rows.add(header(header)));
        context.put("dartHeaders", rows);
    }

    static Map<String, Object> header(DecidedResponseHeaders.Header header) {
        final Map<String, Object> row = new HashMap<>();
        row.put("wireName", header.wireName());
        row.put("wireLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(header.wireName()));
        row.put("varName", header.varName());
        row.put("fieldType", header.fieldType());
        row.put("descriptions", header.hasDescription()
                ? List.of(DartOperationView.doc(header.description())) : List.of());
        row.put("undescribed", OptionalBlock.when(!header.hasDescription()));
        row.put("examples", header.hasExample()
                ? List.of(BetterDartCodegen.toDartDocLines(header.example())) : List.of());
        final boolean one = !header.isSetCookie() && !header.isArray();
        final boolean many = !header.isSetCookie() && header.isArray();
        final boolean parsed = header.hasParser();
        row.put("cookieLines", OptionalBlock.when(header.isSetCookie()));
        row.put("parsedList", OptionalBlock.when(many && parsed));
        row.put("textList", OptionalBlock.when(many && !parsed));
        row.put("parsedValue", OptionalBlock.when(one && parsed));
        row.put("textValue", OptionalBlock.when(one && !parsed));
        row.put("parser", Objects.toString(header.parser(), ""));
        row.put("longArgument", header.isLong() ? ", 'long'" : "");
        return row;
    }
}
