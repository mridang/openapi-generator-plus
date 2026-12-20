package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

/**
 * Prepares what the Kotlin API templates print. Those templates are logicless: every choice is made
 * here, as a value or as a list the template loops over, and all text of the target language stays in
 * the templates.
 */
final class KotlinApiViews {

    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;
    private final UnaryOperator<String> literal;

    /**
     * @param comment escapes prose for a doc comment
     * @param line escapes prose for one line of a doc comment
     * @param literal escapes raw text for the body of a string literal
     */
    KotlinApiViews(UnaryOperator<String> comment, UnaryOperator<String> line, UnaryOperator<String> literal) {
        this.comment = comment;
        this.line = line;
        this.literal = literal;
    }

    /**
     * Whether a template section on the value would have printed.
     *
     * @param value a value of the template context
     * @return false for null, false, empty text and an empty collection
     */
    static boolean present(@Nullable Object value) {
        if (value == null || Boolean.FALSE.equals(value) || "".equals(value)) {
            return false;
        }
        return !(value instanceof List) || !((List<?>) value).isEmpty();
    }

    /**
     * The view of one operation, printed by the API class, its interface and their partials.
     *
     * @param op the operation, after its decorators were populated
     * @param call the decided call of the operation
     * @param sseTerminator the data of the event that ends a stream, empty when there is none
     * @return the values and lists, by the name the templates use
     */
    Map<String, Object> operation(CodegenOperation op, DecidedOperationView call, String sseTerminator) {
        final Object decorators = op.vendorExtensions.get("op");
        final Map<?, ?> view = decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
        final Map<String, Object> out = new LinkedHashMap<>();
        final boolean selects = call.callSelectsContentType();
        out.put("selects", OptionalBlock.when(selects));
        out.put("fixedContentType", OptionalBlock.when(!selects));
        out.put("contentType", String.valueOf(view.get("effectiveConsumes")));
        out.put("optionsDoc", OptionalBlock.when(call.callHasOptions()));
        out.put("noOptionsDoc", OptionalBlock.when(!call.callHasOptions()));
        out.put("deprecated", OptionalBlock.when(op.isDeprecated));
        out.put("returns", OptionalBlock.when(call.callReturns()));
        out.put("unit", OptionalBlock.when(!call.callReturns()));
        out.put("binary", OptionalBlock.when(call.callStreamsBinary()));
        out.put("named", OptionalBlock.when(!call.callStreamsBinary()));
        out.put("typedResult", OptionalBlock.when(!call.callStreamsBinary() && call.callReturns()));
        out.put("unitResult", OptionalBlock.when(!call.callStreamsBinary() && !call.callReturns()));
        stream(out, call, sseTerminator);
        authentication(out, call);
        out.put("servers", OptionalBlock.when(op.servers != null && !op.servers.isEmpty()));
        out.put("notes", OptionalBlock.of(present(op.notes) ? comment.apply(op.notes) : null));
        out.put("scopes", OptionalBlock.when(present(call.callScopeSummary())));
        out.put("signature", arguments(call.callSignature()));
        out.put("signatureNoServer", arguments(call.callSignatureNoServer()));
        out.put("pathParams", parameters(op.pathParams));
        out.put("body", parameters(op.bodyParam == null ? List.of() : List.of(op.bodyParam)));
        out.put("produces", mediaTypes(op.produces));
        out.put("consumes", mediaTypes(op.consumes));
        out.put("mediaRanges", OptionalBlock.when(call.callMediaRanges()));
        out.put("noMediaRanges", OptionalBlock.when(!call.callMediaRanges()));
        out.put("mediaRangePrefixes", separated(call.callMediaRangePrefixes()));
        out.put("cookies", OptionalBlock.when(op.getHasCookieParams()));
        out.put("form", OptionalBlock.when(op.getHasFormParams()));
        final List<?> examples = list(call.callExamples());
        out.put("examplesLead", OptionalBlock.when(!examples.isEmpty()));
        out.put("examples", examples(examples));
        final List<?> extensions = list(call.callExposedExtensions());
        out.put("extensionsLead", OptionalBlock.when(!extensions.isEmpty()));
        out.put("errors", thrown(list(call.callErrorResponses())));
        out.put("typedErrors", OptionalBlock.when(call.callTypedErrors()));
        out.put("errorSchemas", errorSchemas(list(call.callErrorSchemaResponses())));
        out.put("multipleSuccesses", OptionalBlock.when(call.callMultipleSuccesses()));
        out.put("successes", successes(list(call.callSuccessResponses())));
        out.put("streamOnly", OptionalBlock.when(call.callStreamOnly()));
        out.put("buffered", OptionalBlock.when(!call.callStreamOnly()));
        out.put("paged", OptionalBlock.when(call.callPaged()));
        out.put("externalDocs", externalDocs(op.externalDocs == null ? null : op.externalDocs.getDescription(),
                op.externalDocs == null ? null : op.externalDocs.getUrl(), op.externalDocs != null));
        out.put("pathLiteral", literal.apply(op.path == null ? "" : op.path));
        out.put("operationIdLiteral", literal.apply(call.callSpecOperationId()));
        pagination(out, call.callPagination());
        return out;
    }

    private static void stream(Map<String, Object> out, DecidedOperationView call, String sseTerminator) {
        final boolean sse = call.callStreamsSse();
        out.put("noTerminator", OptionalBlock.when(sse && sseTerminator.isEmpty()));
        out.put("terminators", OptionalBlock.of(sse && !sseTerminator.isEmpty() ? sseTerminator : null));
        out.put("recordSeparated", OptionalBlock.when(!sse && call.callStreamRecordSeparated()));
        out.put("typedStream", OptionalBlock.when(call.callStreamTyped()));
        out.put("untypedStream", OptionalBlock.when(!call.callStreamTyped()));
    }

    private void authentication(Map<String, Object> out, DecidedOperationView call) {
        final boolean names = call.callNamesSchemes();
        out.put("noAuth", OptionalBlock.when(!names && call.callAnonymous()));
        out.put("defaultAuth", OptionalBlock.when(!names && !call.callAnonymous()));
        out.put("schemeAuth", OptionalBlock.of(names && !call.callCombinesSchemes()
                ? Map.of("ktSchemes", schemes(call.callSchemeOrder())) : null));
        Map<String, Object> combined = null;
        if (names && call.callCombinesSchemes()) {
            final List<Map<String, Object>> requirements = new ArrayList<>();
            combined = Map.of("requirements", requirements);
            for (final Object requirement : list(call.callSecurityAlternatives())) {
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("separator", separator(requirements.size()));
                item.put("ktSchemes", schemes(((Map<?, ?>) requirement).get("schemeIds")));
                requirements.add(item);
            }
        }
        out.put("requirementAuth", OptionalBlock.of(combined));
    }

    private List<Map<String, Object>> schemes(@Nullable Object schemes) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object scheme : list(schemes)) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("id", literal.apply(String.valueOf(((Map<?, ?>) scheme).get("schemeId"))));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> arguments(List<DecidedOperationView.Argument> arguments) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : arguments) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("argument", argument);
            item.put("server", OptionalBlock.when(argument.argServer()));
            item.put("options", OptionalBlock.when(argument.argOptions()));
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> parameters(List<CodegenParameter> params) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenParameter param : params) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("parameter", param);
            item.put("doc", docLine(param.description));
            item.put("deprecations", OptionalBlock.when(param.isDeprecated));
            item.put("ktExamples", list(param.vendorExtensions.get("pluralExamples")));
            out.add(item);
        }
        return out;
    }

    private String docLine(@Nullable String description) {
        return line.apply(DocText.Unescape.DOUBLE_QUOTED.apply(description == null ? "" : description));
    }

    private static List<Map<String, Object>> mediaTypes(@Nullable List<Map<String, String>> types) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, String> type : types == null ? List.<Map<String, String>>of() : types) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("mediaType", type.get("mediaType"));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> separated(@Nullable Object prefixes) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object prefix : list(prefixes)) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("prefix", ((Map<?, ?>) prefix).get("prefix"));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> examples(List<?> examples) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : examples) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("descriptions", OptionalBlock.when(present(example.get("hasDescription"))));
            item.put("example", example);
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> thrown(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean schema = present(response.get("hasSchema"));
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("status", response.get("status"));
            item.put("className", response.get(schema ? "schemaClassName" : "statusClassName"));
            item.put("schemaBodies", OptionalBlock.of(schema ? String.valueOf(response.get("schemaName")) : null));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> errorSchemas(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("status", response.get("status"));
            item.put("schemaClassName", response.get("schemaClassName"));
            item.put("separator", present(response.get("isLast")) ? "" : ",");
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> successes(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean range = present(response.get("isRange"));
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("ranges", OptionalBlock.when(range));
            item.put("codes", OptionalBlock.of(range ? null : String.valueOf(response.get("statusCode"))));
            item.put("type", response.get("returnType"));
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> externalDocs(@Nullable Object description, @Nullable Object url, boolean declared) {
        if (!declared) {
            return List.of();
        }
        final String text = description == null ? "" : description.toString();
        final Map<String, Object> item = new LinkedHashMap<>();
        item.put("text", comment.apply(text));
        item.put("line", docLine(text));
        item.put("url", url);
        return List.of(item);
    }

    private static void pagination(Map<String, Object> out, @Nullable Object pagination) {
        final Map<?, ?> paged = pagination instanceof Map ? (Map<?, ?>) pagination : Map.of();
        out.put("token", OptionalBlock.when(present(paged.get("isToken"))));
        out.put("id", OptionalBlock.when(present(paged.get("isId"))));
        out.put("offset", OptionalBlock.when(present(paged.get("isOffset"))));
        out.put("page", OptionalBlock.when(present(paged.get("isPage"))));
        out.put("link", OptionalBlock.when(present(paged.get("isLink"))));
        out.put("nextUrl", OptionalBlock.when(present(paged.get("isBody"))));
        out.put("urlPaged", OptionalBlock.when(present(paged.get("isUrlPaged"))));
        out.put("cursorPaged", OptionalBlock.when(!present(paged.get("isUrlPaged"))));
        out.put("hasMore", OptionalBlock.when(present(paged.get("hasHasMore"))));
        out.put("itemsFromBody", OptionalBlock.when(present(paged.get("itemsFromBody"))));
        out.put("itemsFromProperty", OptionalBlock.when(!present(paged.get("itemsFromBody"))));
        out.put("nextUrlIsUri", OptionalBlock.when(present(paged.get("nextUrlIsUri"))));
    }

    /**
     * The view of one API class: its documentation, its imports and its server types.
     *
     * @param result the processed operations of the class, as the templates see them
     * @param operations the {@code operations} map inside it
     * @return the values and lists, by the name the templates use
     */
    Map<String, Object> group(Map<String, Object> result, Map<String, Object> operations) {
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("groups", List.of(operations));
        for (final String flag : List.of("hasBodySource", "hasBinaryStream", "hasJsonLinesStream", "hasPagedOps",
                "hasSseStream", "hasEventStream", "hasAnySecurityNoneOp")) {
            out.put(flag, OptionalBlock.when(present(result.get(flag))));
        }
        out.put("tagSummary", prose(lookup(result, operations, "tagSummary")));
        out.put("tagDescription", prose(lookup(result, operations, "tagDescription")));
        out.put("tagParent", prose(lookup(result, operations, "tagParent")));
        final Object docs = lookup(result, operations, "tagExternalDocs");
        final Map<?, ?> external = docs instanceof Map ? (Map<?, ?>) docs : Map.of();
        out.put("tagExternalDocs", externalDocs(external.get("description"), external.get("url"), docs instanceof Map));
        out.put("serverTypeDefs", serverTypes(list(lookup(result, operations, "serverTypeDefs"))));
        return out;
    }

    @Nullable
    private static Object lookup(Map<String, Object> result, Map<String, Object> operations, String key) {
        return operations.containsKey(key) ? operations.get(key) : result.get(key);
    }

    private List<String> prose(@Nullable Object text) {
        return OptionalBlock.of(present(text) ? comment.apply(String.valueOf(text)) : null);
    }

    private List<Map<String, Object>> serverTypes(List<?> definitions) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object definition : definitions) {
            final Map<?, ?> type = (Map<?, ?>) definition;
            final List<Map<String, Object>> enums = new ArrayList<>();
            final List<Map<String, Object>> variants = new ArrayList<>();
            for (final Object entry : list(type.get("variants"))) {
                final Map<?, ?> variant = (Map<?, ?>) entry;
                final List<Map<String, Object>> variables = new ArrayList<>();
                for (final Object found : list(variant.get("serverVariables"))) {
                    final Map<?, ?> variable = (Map<?, ?>) found;
                    if (present(variable.get("hasEnumValues"))) {
                        enums.add(enumType(variable));
                    }
                    final Map<String, Object> item = new LinkedHashMap<>();
                    item.put("separator", separator(variables.size()));
                    item.put("variable", variable);
                    item.put("nameLiteral", literal.apply(String.valueOf(variable.get("name"))));
                    variables.add(item);
                }
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("variant", variant);
                item.put("descriptions", OptionalBlock.when(present(variant.get("hasDescription"))));
                item.put("classes", OptionalBlock.when(present(variant.get("hasVariables"))));
                item.put("objects", OptionalBlock.when(!present(variant.get("hasVariables"))));
                item.put("urlLiteral", literal.apply(String.valueOf(variant.get("url"))));
                item.put("variables", variables);
                variants.add(item);
            }
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("definition", type);
            item.put("enums", enums);
            item.put("variants", variants);
            out.add(item);
        }
        return out;
    }

    private static Map<String, Object> enumType(Map<?, ?> variable) {
        final List<?> declared = list(variable.get("enumValues"));
        final List<Map<String, Object>> values = new ArrayList<>();
        for (int i = 0; i < declared.size(); i++) {
            final Map<String, Object> value = new LinkedHashMap<>();
            value.put("value", declared.get(i));
            value.put("terminator", i == declared.size() - 1 ? ";" : ",");
            values.add(value);
        }
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("enumTypeName", variable.get("enumTypeName"));
        out.put("values", values);
        return out;
    }

    /**
     * Gives every server of an operation the view of that operation, so a partial reads it wherever it
     * stands.
     *
     * @param op the operation
     * @param view its view
     */
    static void share(CodegenOperation op, Map<String, Object> view) {
        op.vendorExtensions.put("kt", view);
        if (op.servers != null) {
            for (final CodegenServer server : op.servers) {
                server.vendorExtensions.put("kt", view);
            }
        }
    }

    private static String separator(int position) {
        return position == 0 ? "" : ", ";
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }
}
