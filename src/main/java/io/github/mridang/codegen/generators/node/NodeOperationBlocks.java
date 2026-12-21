package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.swagger.v3.core.util.Json;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.model.OperationsMap;

/**
 * The lists and values the logicless templates of an API file read. An operation gets them as
 * {@code vendorExtensions.nodeView}, a parameter under the same name, and the file as top-level keys.
 */
final class NodeOperationBlocks {

    static final String KEY = "nodeView";

    private final DocText doc;
    private final UnaryOperator<String> literal;
    private final UnaryOperator<String> escape;
    private final String terminator;

    /**
     * @param doc the doc comment rules of the language
     * @param literal how a text is written as a TypeScript string literal
     * @param escape how a value is escaped where it is printed raw inside a comment
     * @param terminator the data of the event that ends a stream, empty when there is none
     */
    NodeOperationBlocks(DocText doc, UnaryOperator<String> literal, UnaryOperator<String> escape,
            String terminator) {
        this.terminator = terminator;
        this.doc = doc;
        this.literal = literal;
        this.escape = escape;
    }

    private static boolean on(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return OptionalBlock.isSet(value);
    }

    private static List<Boolean> when(@Nullable Object value) {
        return OptionalBlock.when(on(value));
    }

    private static List<Boolean> unless(@Nullable Object value) {
        return OptionalBlock.when(!on(value));
    }

    private static String text(@Nullable Object value) {
        return NodeTemplateBlocks.string(value);
    }

    /** The items, each with the text that separates it from the next one. */
    static List<Map<String, Object>> separated(List<?> items, String separator) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            final Map<String, Object> row = new HashMap<>();
            row.put("item", items.get(i));
            row.put("separator", i + 1 < items.size() ? separator : "");
            rows.add(row);
        }
        return rows;
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static Map<?, ?> decorators(CodegenOperation op) {
        final Object found = op.vendorExtensions.get("op");
        return found instanceof Map ? (Map<?, ?>) found : Map.of();
    }

    /**
     * Puts the lists of one API file on its data and the lists of each operation on the operation.
     *
     * @param objs the data of the file
     */
    @SuppressWarnings("unchecked")
    void file(OperationsMap objs) {
        final Map<String, Object> group = (Map<String, Object>) objs.get("operations");
        objs.put("operationGroups", OptionalBlock.of(group));
        for (final String[] flag : new String[][] {
                {"hasPagedOperation", "pagedBlocks"}, {"hasBinaryUpload", "binaryUploadBlocks"},
                {"hasBinaryStream", "binaryStreamBlocks"}, {"hasJsonLinesStream", "jsonLinesBlocks"},
                {"hasSseStream", "sseBlocks"}, {"hasStreamOptions", "streamOptionsBlocks"},
                {"hasAnySecurityNoneOp", "noAuthBlocks"}, {"usesObjectSerializer", "objectSerializerBlocks"},
                {"usesValueSerializer", "valueSerializerBlocks"}, {"hasDeepInputBody", "deepInputBlocks"},
                {"hasTemporalImport", "temporalBlocks"}, {"hasBrandImports", "brandBlocks"},
                {"imports", "modelImportBlocks"}, {"errorSchemaImports", "errorImportBlocks"}}) {
            objs.put(flag[1], when(objs.get(flag[0])));
        }
        objs.put("brandImportItems", separated(list(objs.get("brandImports")), ", "));
        objs.put("modelImportItems", separated(list(objs.get("imports")), ", "));
        objs.put("errorImportItems", separated(list(objs.get("errorSchemaImports")), ", "));
        final List<Map<String, Object>> enums = new ArrayList<>();
        if (group == null) {
            objs.put("enumDeclarations", enums);
            return;
        }
        for (final Map.Entry<String, String> line : Map.of("tagSummary", "tagSummaryLines",
                "tagDescription", "tagDescriptionLines", "tagParent", "tagParentLines").entrySet()) {
            objs.put(line.getValue(), NodeTemplateBlocks.text(found(objs, group, line.getKey()), doc::line));
        }
        final Object external = found(objs, group, "tagExternalDocs");
        final List<Map<String, Object>> externalRows = new ArrayList<>();
        for (final Object docs : external instanceof List ? (List<?>) external : list(OptionalBlock.of(external))) {
            final Map<String, Object> read = docs instanceof Map
                    ? (Map<String, Object>) docs : Json.mapper().convertValue(docs, Map.class);
            externalRows.add(Map.of("url", text(read.get("url")),
                    "descriptionLine", doc.line(text(read.get("description")))));
        }
        objs.put("tagExternalDocLines", externalRows);
        for (final Object definition : list(found(objs, group, "serverTypeDefs"))) {
            serverType((Map<String, Object>) definition);
        }
        final boolean hasEnums = on(objs.get("hasEnums"));
        for (final Object entry : list(group.get("operation"))) {
            final CodegenOperation op = (CodegenOperation) entry;
            operation(op);
            if (hasEnums && on(decorators(op).get("declaresEnums"))) {
                for (final CodegenParameter parameter : op.allParams) {
                    if (parameter.isEnum) {
                        enums.add(enumDeclaration(op, parameter));
                    }
                }
            }
        }
        objs.put("enumDeclarations", enums);
        objs.put("enumLeadBlocks", OptionalBlock.when(hasEnums));
    }

    @Nullable
    private static Object found(Map<String, Object> objs, Map<String, Object> group, String key) {
        return group.containsKey(key) ? group.get(key) : objs.get(key);
    }

    private Map<String, Object> enumDeclaration(CodegenOperation op, CodegenParameter parameter) {
        final Map<String, Object> row = new HashMap<>();
        row.put("operationIdCamelCase", op.operationIdCamelCase);
        row.put("enumName", parameter.enumName);
        final List<?> declared = parameter.allowableValues == null
                ? List.of() : list(parameter.allowableValues.get("enumVars"));
        final List<Map<String, Object>> members = new ArrayList<>();
        for (int i = 0; i < declared.size(); i++) {
            final Map<?, ?> value = (Map<?, ?>) declared.get(i);
            final Map<String, Object> member = new HashMap<>();
            member.put("name", value.get("name"));
            member.put("value", value.get("value"));
            member.put("separator", i + 1 < declared.size() ? "," : "");
            member.put("docLines", NodeTemplateBlocks.text(value.get("enumDescription"),
                    described -> doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(described))));
            members.add(member);
        }
        row.put("members", members);
        return row;
    }

    /** Puts the lists of one server type, its variants and their variables on their rows. */
    @SuppressWarnings("unchecked")
    void serverType(Map<String, Object> definition) {
        for (final Object entry : list(definition.get("variants"))) {
            final Map<String, Object> variant = (Map<String, Object>) entry;
            variant.put("descriptionLines", on(variant.get("hasDescription"))
                    ? OptionalBlock.of(doc.line(text(variant.get("description")))) : List.of());
            final List<?> variables = list(variant.get("serverVariables"));
            variant.put("variableItems", separated(variables, ", "));
            final List<Map<String, Object>> entries = separated(variables, ",");
            variant.put("resolvedBlocks", variables.isEmpty() ? List.of() : List.of(Map.of("entries", entries)));
            variant.put("fixedUrlBlocks", OptionalBlock.when(variables.isEmpty()));
            for (final Object variable : variables) {
                final Map<String, Object> row = (Map<String, Object>) variable;
                row.put("enumCheckBlocks", when(row.get("hasEnumValues")));
            }
        }
    }

    /** Puts the lists of one operation and of its parameters on them. */
    void operation(CodegenOperation op) {
        final Map<?, ?> decided = decorators(op);
        final Map<String, Object> view = new HashMap<>();
        view.put("streamOnlyBlocks", when(decided.get("streamOnly")));
        view.put("requestBlocks", unless(decided.get("streamOnly")));
        view.put("pagesBlocks", when(decided.get("hasPagesMethod")));
        view.put("summaryLines", NodeTemplateBlocks.text(op.summary, UnaryOperator.identity()));
        view.put("notesLines", NodeTemplateBlocks.text(op.notes, UnaryOperator.identity()));
        view.put("scopeBlocks", when(decided.get("hasScopeSummary")));
        final List<String> summaries = new ArrayList<>();
        list(decided.get("responseSummaries")).forEach(summary -> summaries.add(doc.line(text(summary))));
        view.put("responseSummaryLines", summaries);
        view.put("deprecatedBlocks", OptionalBlock.when(op.isDeprecated));
        view.put("deprecationLine", deprecationLine(op.isDeprecated));
        view.put("returnsBlocks", OptionalBlock.when(op.returnType != null));
        view.put("voidBlocks", OptionalBlock.when(op.returnType == null));
        view.put("returnTypeLines", NodeTemplateBlocks.text(op.returnType, UnaryOperator.identity()));
        view.put("externalDocLines", op.externalDocs == null ? List.of() : List.of(Map.of(
                "url", op.externalDocs.getUrl() == null ? "" : escape.apply(op.externalDocs.getUrl()),
                "descriptionLine", doc.line(text(op.externalDocs.getDescription())))));
        documentation(op, decided, view);
        request(op, decided, view);
        stream(decided, view);
        paging(decided, view);
        arguments(op, decided, view);
        view.put("operationIdLiteral", literal.apply(
                op.operationIdOriginal == null ? text(op.operationId) : op.operationIdOriginal));
        view.put("pathLiteral", literal.apply(text(op.path)));
        op.vendorExtensions.put(KEY, view);
    }

    private void documentation(CodegenOperation op, Map<?, ?> decided, Map<String, Object> view) {
        view.put("exampleLeadBlocks", when(decided.get("hasOperationExamples")));
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(decided.get("operationExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            final Map<String, Object> row = new HashMap<>();
            row.put("headingLine", doc.line(text(example.get("heading")) + " example: " + text(example.get("summary"))));
            row.put("descriptionLines", on(example.get("hasDescription"))
                    ? OptionalBlock.of(doc.line(text(example.get("description")))) : List.of());
            row.put("valueLine", doc.line(text(example.get("value"))));
            examples.add(row);
        }
        view.put("exampleLines", examples);
        view.put("extensionLeadBlocks", when(decided.get("hasExposedExtensions")));
        final List<Map<String, Object>> extensions = new ArrayList<>();
        for (final Object entry : list(decided.get("exposedExtensions"))) {
            final Map<?, ?> extension = (Map<?, ?>) entry;
            extensions.add(Map.of("nameLine", doc.line(text(extension.get("name"))),
                    "valueLine", doc.line(text(extension.get("value")))));
        }
        view.put("extensionLines", extensions);
        final List<Map<String, Object>> throwsLines = new ArrayList<>();
        for (final Object entry : list(decided.get("errorResponses"))) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean typed = Boolean.TRUE.equals(response.get("hasSchema"));
            throwsLines.add(Map.of(
                    "className", text(response.get(typed ? "schemaClassName" : "statusClassName")),
                    "status", text(response.get("status")),
                    "schemaBodies", OptionalBlock.of(typed ? text(response.get("schemaName")) : null)));
        }
        view.put("throwsLines", throwsLines);
        final List<Map<String, Object>> leading = new ArrayList<>();
        op.pathParams.forEach(p -> leading.add(parameterDoc(p, "")));
        if (op.bodyParam != null) {
            leading.add(parameterDoc(op.bodyParam, ""));
        }
        view.put("leadingParamLines", leading);
        view.put("optionsDocBlocks", when(decided.get("hasOptionsParam")));
        final List<Map<String, Object>> options = new ArrayList<>();
        for (final List<CodegenParameter> params
                : List.of(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            params.forEach(p -> options.add(parameterDoc(p, "options.")));
        }
        view.put("optionParamLines", options);
    }

    private Map<String, Object> parameterDoc(CodegenParameter parameter, String prefix) {
        final Map<String, Object> row = new HashMap<>();
        row.put("prefix", prefix);
        row.put("name", parameter.paramName);
        row.put("descriptionLine", doc.line(text(parameter.description)));
        row.put("label", text(parameter.vendorExtensions.get("requiredLabel")));
        row.put("deprecatedNote", deprecatedNote(parameter.isDeprecated));
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(parameter.vendorExtensions.get("pluralExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            examples.add(Map.of("prefix", prefix, "name", parameter.paramName,
                    "line", doc.line(example.get("summary") + " - " + example.get("value"))));
        }
        row.put("exampleLines", examples);
        return row;
    }

    /**
     * The text that opens an operation declaration in the API interface: the deprecation doc line
     * when the operation is deprecated, then the two-space indent of the member.
     *
     * @param deprecated whether the operation is deprecated
     * @return the doc line with its line break and the indent, or only the indent
     */
    static String deprecationLine(boolean deprecated) {
        return (deprecated ? "  /** @deprecated This operation is deprecated. */\n" : "") + "  ";
    }

    /**
     * The note that a parameter's doc line adds when the parameter is deprecated.
     *
     * @param deprecated whether the parameter is deprecated
     * @return the note, or empty
     */
    static String deprecatedNote(boolean deprecated) {
        return deprecated ? " (deprecated)" : "";
    }

    private void request(CodegenOperation op, Map<?, ?> decided, Map<String, Object> view) {
        for (final List<CodegenParameter> params : List.of(op.pathParams, op.queryParams, op.headerParams,
                op.cookieParams, op.formParams)) {
            params.forEach(NodeOperationBlocks::parameter);
        }
        view.put("bodyGuards", op.bodyParam != null && op.bodyParam.required
                ? List.of(Map.of("name", op.bodyParam.paramName)) : List.of());
        view.put("fixedPathBlocks", unless(op.pathParams));
        view.put("replacedPathBlocks", when(op.pathParams));
        view.put("serverBlocks", when(op.servers));
        view.put("cookieBlocks", OptionalBlock.when(!op.cookieParams.isEmpty()));
        view.put("formBlocks", OptionalBlock.when(op.getHasFormParams()));
        view.put("selectorBlocks", when(decided.get("hasContentTypeSelector")));
        final List<CodegenParameter> binary = new ArrayList<>();
        for (final CodegenParameter p : op.formParams) {
            final Object parameter = p.vendorExtensions.get("decided");
            if (parameter instanceof DecidedParameter && ((DecidedParameter) parameter).paramBinary()) {
                binary.add(p);
            }
        }
        view.put("binaryFormParams", binary);
        final List<Object> contentTypes = new ArrayList<>();
        for (final Object option : list(decided.get("contentTypeOptions"))) {
            contentTypes.add(((Map<?, ?>) option).get("mediaType"));
        }
        view.put("contentTypeItems", separated(contentTypes, ", "));
        final List<Object> contentTypeDocs = new ArrayList<>();
        for (final Object option : list(decided.get("contentTypeOptions"))) {
            contentTypeDocs.add(((Map<?, ?>) option).get("mediaTypeDoc"));
        }
        view.put("contentTypeDocItems", separated(contentTypeDocs, ", "));
        final List<Object> prefixes = new ArrayList<>();
        for (final Object range : list(decided.get("mediaRangePrefixes"))) {
            prefixes.add(((Map<?, ?>) range).get("prefix"));
        }
        view.put("mediaRangeItems", separated(prefixes, ", "));
        view.put("exactTypeBlocks", unless(decided.get("hasMediaRangeConsumes")));
        view.put("mediaRangeBlocks", when(decided.get("hasMediaRangeConsumes")));
        final List<Object> produced = new ArrayList<>();
        for (final Map<String, String> media : op.produces == null ? List.<Map<String, String>>of() : op.produces) {
            produced.add(media.get("mediaType"));
        }
        view.put("producesItems", separated(produced, ", "));
        if (op.getHasFormParams() || op.bodyParam == null) {
            view.put("bodyTypeLiterals", List.of());
        } else {
            final List<String> types = new ArrayList<>();
            if (op.bodyParam.isModel) {
                types.add(literal.apply(op.bodyParam.baseType));
            }
            if (op.bodyParam.isArray && op.bodyParam.items != null && op.bodyParam.items.isModel) {
                types.add(literal.apply(op.bodyParam.items.complexType));
            }
            view.put("bodyTypeLiterals", types);
        }
        final boolean decodes = on(decided.get("hasErrorSchemaResponses"));
        view.put("noErrorDecoderBlocks", OptionalBlock.when(!decodes));
        final List<Map<String, Object>> decoders = new ArrayList<>();
        for (final Object entry : decodes ? list(decided.get("errorSchemaResponses")) : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            decoders.add(Map.of("status", text(response.get("status")),
                    "className", text(response.get("schemaClassName")),
                    "separator", on(response.get("isLast")) ? "" : ","));
        }
        view.put("errorDecoderBlocks", decodes ? List.of(Map.of("decoders", decoders)) : List.of());
        view.put("multipleSuccessBlocks", when(decided.get("hasMultiple2xx")));
    }

    /** Puts the lists of one parameter on it. */
    static void parameter(CodegenParameter parameter) {
        final Object found = parameter.vendorExtensions.get("decided");
        final DecidedParameter decided = found instanceof DecidedParameter ? (DecidedParameter) found : null;
        final Map<String, Object> view = new HashMap<>();
        final boolean guardsText = decided != null && on(decided.emptyTextGuard());
        final boolean nullable = decided != null && parameter.isQueryParam && decided.queryRequiredNullable();
        view.put("emptyTextBlocks", OptionalBlock.when(guardsText));
        view.put("guardBlocks", OptionalBlock.when(parameter.required && !nullable));
        view.put("nullableGuardBlocks", OptionalBlock.when(parameter.required && nullable && guardsText));
        if (decided != null && parameter.isQueryParam) {
            view.put("deepObjectBlocks", OptionalBlock.when(decided.queryDeepObject()));
            view.put("contentBlocks", OptionalBlock.when(decided.queryContent()));
            view.put("requiredNullableBlocks", OptionalBlock.when(decided.queryRequiredNullable()));
            view.put("styledAllowEmptyBlocks", OptionalBlock.when(decided.queryStyledAllowEmpty()));
            view.put("styledBlocks", OptionalBlock.when(decided.queryStyled()));
        }
        if (decided != null && parameter.isCookieParam) {
            view.put("styledCookieBlocks", OptionalBlock.when(decided.cookieStyle()));
            view.put("plainCookieBlocks", OptionalBlock.when(!decided.cookieStyle()));
        }
        parameter.vendorExtensions.put(KEY, view);
    }

    private void stream(Map<?, ?> decided, Map<String, Object> view) {
        final boolean sse = on(decided.get("streamsSse"));
        view.put("streamInvoker", sse ? "invokeApiForSse"
                : on(decided.get("streamsJsonLines")) ? "invokeApiForJsonLines" : "");
        view.put("resultInvoker", on(decided.get("streamsBinary")) ? "invokeApiForStream" : "invokeApiForResult");
        view.put("bufferedBlocks", unless(decided.get("streamsBinary")));
        view.put("sseArgumentBlocks", OptionalBlock.when(sse));
        view.put("jsonLinesArgumentBlocks", OptionalBlock.when(!sse));
        view.put("recordSeparated", Boolean.toString(on(decided.get("streamRecordSeparated"))));
        view.put("terminator", terminator);
    }

    /**
     * The argument texts of the request and stream calls. Each one is the single text that the choice
     * leaves: the server prefix of the path, the page URL, the options of a paged request, the item
     * decoder, the terminator, the has-more and items functions of a paginator. The template prints
     * them as they are.
     */
    private void arguments(CodegenOperation op, Map<?, ?> decided, Map<String, Object> view) {
        final Object found = decided.get("pagination");
        final Map<?, ?> pagination = found instanceof Map ? (Map<?, ?>) found : Map.of();
        final boolean paged = on(pagination.get("isUrlPaged"));
        final String path = on(op.servers)
                ? "serverUrl && (serverUrl.startsWith('http://') || serverUrl.startsWith('https://')) ? serverUrl + path : path"
                : "path";
        view.put("pathArgument", path);
        view.put("requestPathArgument", paged ? "pageUrl ?? " + path : path);
        view.put("requestOptionsArgument", paged
                ? "pageUrl !== undefined && requestOptions !== undefined ? { ...requestOptions, rawQuery: undefined } : requestOptions"
                : "requestOptions");
        view.put("hasMoreArgument", on(pagination.get("hasHasMore"))
                ? "(page) => page." + text(pagination.get("hasMorePropertyName")) + ","
                : "undefined,");
        view.put("itemsArgument", on(pagination.get("itemsFromBody"))
                ? "(page) => page,"
                : "(page) => page." + text(pagination.get("itemsPropertyName")) + ",");
        final boolean model = on(decided.get("streamIsModel"));
        final boolean typed = on(decided.get("streamTyped"));
        final String item = text(decided.get("streamItem"));
        view.put("streamItemDecoder", model
                ? "(json: unknown) => ObjectSerializer.deserialize(json, " + item + ")!"
                : typed ? "(json: unknown) => json as " + item : "null");
        view.put("terminatorArgument", terminator.isEmpty() ? "null" : "'" + terminator + "'");
    }

    private static void paging(Map<?, ?> decided, Map<String, Object> view) {
        final Object found = decided.get("pagination");
        final Map<?, ?> pagination = found instanceof Map ? (Map<?, ?>) found : Map.of();
        view.put("urlPagedBlocks", when(pagination.get("isUrlPaged")));
        view.put("singleRequestBlocks", unless(pagination.get("isUrlPaged")));
        view.put("tokenBlocks", when(pagination.get("isToken")));
        view.put("idBlocks", when(pagination.get("isId")));
        view.put("offsetBlocks", when(pagination.get("isOffset")));
        view.put("pageBlocks", when(pagination.get("isPage")));
        view.put("linkBlocks", when(pagination.get("isLink")));
        view.put("nextUrlBlocks", when(pagination.get("isBody")));
        view.put("hasMoreClause", hasMoreClause(on(pagination.get("hasHasMore")),
                text(pagination.get("hasMorePropertyName"))));
    }

    /**
     * The clause the reference doc adds when a paginator reads a flag for the end of the list.
     *
     * @param hasMore whether the response carries a has-more flag
     * @param propertyName the name of that flag in the response
     * @return the clause, or empty when there is no flag
     */
    static String hasMoreClause(boolean hasMore, String propertyName) {
        return hasMore ? " or when its `" + propertyName + "` is false" : "";
    }
}
