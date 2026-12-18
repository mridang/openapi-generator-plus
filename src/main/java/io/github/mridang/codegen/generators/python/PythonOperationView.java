package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * What the logicless api templates read of one operation, as {@code vendorExtensions.py}: which
 * blocks the operation gets (each a list of no items or one), its lists with their separators and
 * the values printed in the blocks. It reads the operation and its decorators when a template asks.
 */
public final class PythonOperationView {

    private final CodegenOperation operation;
    private final Map<String, Object> decorators;
    private final Map<String, Object> properties;
    private final UnaryOperator<String> literal;
    private final UnaryOperator<String> singleLine;

    PythonOperationView(
            CodegenOperation operation,
            Map<String, Object> decorators,
            Map<String, Object> properties,
            UnaryOperator<String> literal,
            UnaryOperator<String> singleLine) {
        this.operation = operation;
        this.decorators = decorators;
        this.properties = properties;
        this.literal = literal;
        this.singleLine = singleLine;
    }

    /** The entries of a list of maps, each copied with {@code separator}, which is empty on the last one. */
    static List<Map<String, Object>> separated(@Nullable Object list, String separator) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof List) {
            final List<?> entries = (List<?>) list;
            for (int i = 0; i < entries.size(); i++) {
                final Map<String, Object> row = new HashMap<>();
                ((Map<?, ?>) entries.get(i)).forEach((key, value) -> row.put(String.valueOf(key), value));
                row.put("separator", i == entries.size() - 1 ? "" : separator);
                out.add(row);
            }
        }
        return out;
    }

    private boolean flag(String key) {
        return PythonParameterView.present(decorators.get(key));
    }

    private boolean extension(String key) {
        return PythonParameterView.present(operation.vendorExtensions.get(key));
    }

    private boolean paged(String key) {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map && PythonParameterView.present(((Map<?, ?>) pagination).get(key));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private boolean returnsValue() {
        return operation.returnType != null && !operation.returnType.isEmpty();
    }

    public List<Boolean> standard() {
        return when(!flag("streamOnly"));
    }

    public List<Boolean> streamOnly() {
        return when(flag("streamOnly"));
    }

    public List<Boolean> paginated() {
        return when(flag("hasPagesMethod"));
    }

    public List<Boolean> sse() {
        return when(flag("streamsSse"));
    }

    public List<Boolean> jsonLines() {
        return when(flag("streamsJsonLines"));
    }

    public List<Boolean> streamTyped() {
        return when(flag("streamTyped"));
    }

    public List<Boolean> recordSeparated() {
        return when(flag("streamRecordSeparated"));
    }

    public List<Boolean> sseTerminators() {
        return when(flag("streamsSse") && PythonParameterView.present(properties.get("hasSseTerminator")));
    }

    /** The suffix of the base method that opens the stream. */
    public String streamInvoker() {
        return flag("streamsSse") ? "sse" : "json_lines";
    }

    /** The suffix of the base method that sends a call which is not a stream of items. */
    public String resultInvoker() {
        return flag("streamsBinary") ? "stream" : "result";
    }

    public List<Boolean> decoded() {
        return when(!flag("streamsBinary"));
    }

    public List<Boolean> multipleSuccesses() {
        return when(!flag("streamsBinary") && flag("hasMultiple2xx"));
    }

    /** The 2xx responses, each saying whether it matches a range or one status. */
    public List<Map<String, Object>> successResponses() {
        final List<Map<String, Object>> rows = separated(decorators.get("successResponses"), "");
        for (final Map<String, Object> row : rows) {
            final boolean range = PythonParameterView.present(row.get("isRange"));
            row.put("pyRanges", when(range));
            row.put("pyExacts", when(!range));
        }
        return rows;
    }

    public List<Boolean> returning() {
        return when(returnsValue());
    }

    public List<Boolean> returningNothing() {
        return when(!returnsValue());
    }

    public List<Boolean> deprecations() {
        return when(operation.isDeprecated);
    }

    public List<Boolean> typedErrors() {
        return when(flag("hasErrorSchemaResponses"));
    }

    public List<Boolean> scopeNotes() {
        return when(flag("hasScopeSummary"));
    }

    public List<String> notes() {
        final Object view = operation.vendorExtensions.get("decided");
        final String notes = view instanceof DecidedOperationView ? ((DecidedOperationView) view).opNotesDoc() : null;
        return OptionalBlock.of(notes == null || notes.isEmpty() ? null : notes);
    }

    public List<?> responseSummaries() {
        final Object view = operation.vendorExtensions.get("decided");
        final Object summaries =
                view instanceof DecidedOperationView ? ((DecidedOperationView) view).opResponseSummaryDocs() : null;
        return summaries instanceof List ? (List<?>) summaries : List.of();
    }

    /** The request body parameter, as no item or one. */
    public List<CodegenParameter> bodies() {
        return operation.bodyParam == null ? List.of() : List.of(operation.bodyParam);
    }

    public List<Boolean> rawBodies() {
        return when(operation.bodyParam != null && operation.bodyParam.isBinary);
    }

    /** What is sent as the body of a call without form fields. */
    public List<String> bodyNames() {
        return OptionalBlock.of(operation.bodyParam == null ? null : operation.bodyParam.paramName);
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Python expression of each leading
     * position's encoding (with the separator before it) and of the later positions'. Empty when none.
     */
    public List<Map<String, Object>> orderedTable() {
        if (!io.github.mridang.codegen.generators.operation.PositionalParts.isOrdered(operation.bodyParam)) {
            return List.of();
        }
        final List<Map<String, Object>> prefix = new ArrayList<>();
        for (Map<String, Object> described : io.github.mridang.codegen.generators.operation.PositionalParts
                .prefixOf(operation.bodyParam)) {
            prefix.add(Map.of("lead", prefix.isEmpty() ? "" : ", ", "expr", partEncodingExpression(described)));
        }
        final List<Map<String, Object>> item = new ArrayList<>();
        final Map<String, Object> later = io.github.mridang.codegen.generators.operation.PositionalParts
                .itemOf(operation.bodyParam);
        if (later != null) {
            item.add(Map.of("expr", partEncodingExpression(later)));
        }
        return List.of(Map.of("argName", operation.bodyParam.paramName, "prefix", prefix, "item", item));
    }

    /**
     * The Python expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the {@code ValueSerializer.nested_encoding} call, or {@code "None"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "None";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + escapePythonLiteral(String.valueOf(entry.getKey())) + "': "
                        + partEncodingExpression(asStringMap(entry.getValue())));
            }
        }
        final List<String> prefix = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_PREFIX) instanceof List) {
            for (Object position : (List<?>) described.get(PositionalParts.NESTED_PREFIX)) {
                prefix.add(partEncodingExpression(asStringMap(position)));
            }
        }
        final Object item = described.get(PositionalParts.NESTED_ITEM);
        return "ValueSerializer.nested_encoding({" + String.join(", ", named) + "}, ["
                + String.join(", ", prefix) + "], " + (item == null ? "None" : partEncodingExpression(asStringMap(item)))
                + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The ValueSerializer.part_encoding call of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "None" : "'" + escapePythonLiteral(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("('" + escapePythonLiteral(String.valueOf(header.get("name"))) + "', '"
                        + escapePythonLiteral(String.valueOf(header.get("value"))) + "')");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(described.get(PositionalParts.NESTED));
        return "ValueSerializer.part_encoding(" + type + ", [" + String.join(", ", pairs) + "]" + nested + ")";
    }

    /** Escapes a value for a single-quoted Python string literal. */
    private static String escapePythonLiteral(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    public List<Boolean> noBody() {
        return OptionalBlock.when(operation.bodyParam == null);
    }

    /** The link to the external documentation, as no item or one. */
    public List<Map<String, String>> seeAlso() {
        if (operation.externalDocs == null) {
            return List.of();
        }
        final Map<String, String> link = new HashMap<>();
        final String description = operation.externalDocs.getDescription();
        final String url = operation.externalDocs.getUrl();
        link.put("description", singleLine.apply(description == null ? "" : description));
        link.put("url", url == null ? "" : url);
        return List.of(link);
    }

    public List<Boolean> serverSelected() {
        return when(operation.servers != null && !operation.servers.isEmpty());
    }

    public List<Boolean> cookies() {
        return when(operation.getHasCookieParams());
    }

    public List<Boolean> formBody() {
        return when(operation.getHasFormParams());
    }

    public List<Boolean> plainBody() {
        return when(!operation.getHasFormParams());
    }

    public List<Map<String, Object>> produces() {
        return separated(operation.produces, ", ");
    }

    public List<Map<String, Object>> consumes() {
        return separated(operation.consumes, ", ");
    }

    public List<Boolean> contentTypeChoice() {
        return when(extension("hasMultipleConsumes"));
    }

    public List<Boolean> fixedContentType() {
        return when(!extension("hasMultipleConsumes"));
    }

    public List<Boolean> mediaRanges() {
        return when(flag("hasMediaRangeConsumes"));
    }

    public List<Boolean> exactMediaTypes() {
        return when(!flag("hasMediaRangeConsumes"));
    }

    public List<Map<String, Object>> mediaRangePrefixes() {
        return separated(decorators.get("mediaRangePrefixes"), ", ");
    }

    public List<Boolean> anonymous() {
        return when(flag("securityNone"));
    }

    public List<Boolean> combinedSchemes() {
        return when(!flag("securityNone") && flag("hasSecuritySchemes") && flag("hasAllOfGroup"));
    }

    public List<Boolean> singleSchemes() {
        return when(!flag("securityNone") && flag("hasSecuritySchemes") && !flag("hasAllOfGroup"));
    }

    public List<Boolean> unnamedSchemes() {
        return when(!flag("securityNone") && !flag("hasSecuritySchemes"));
    }

    public List<Map<String, Object>> schemeOrder() {
        return separated(decorators.get("securitySchemeOrder"), ", ");
    }

    public List<Map<String, Object>> securityAlternatives() {
        final List<Map<String, Object>> rows = separated(decorators.get("securityAlternatives"), ", ");
        for (final Map<String, Object> row : rows) {
            row.put("schemeIds", separated(row.get("schemeIds"), " "));
        }
        return rows;
    }

    /** The operation id of the document, as a string literal. */
    public String operationIdLiteral() {
        final String original = operation.operationIdOriginal;
        return literal.apply(original == null || original.isEmpty() ? operation.operationId : original);
    }

    /** The path template of the operation, as a string literal. */
    public String pathLiteral() {
        return literal.apply(operation.path);
    }

    public List<Boolean> exampleGaps() {
        return when(flag("hasOperationExamples"));
    }

    /** The examples of the operation, each saying whether it has a description. */
    public List<Map<String, Object>> examples() {
        final List<Map<String, Object>> rows = separated(decorators.get("operationExamples"), "");
        for (final Map<String, Object> row : rows) {
            row.put("pyDescribed", when(PythonParameterView.present(row.get("hasDescription"))));
        }
        return rows;
    }

    public List<Boolean> extensionGaps() {
        return when(flag("hasExposedExtensions"));
    }

    public List<Boolean> optionsRequired() {
        return when(flag("optionsParamRequired"));
    }

    public List<Boolean> optionsDefaulted() {
        return when(!flag("optionsParamRequired"));
    }

    public List<Boolean> urlPaged() {
        return when(paged("isUrlPaged"));
    }

    public List<Boolean> valuePaged() {
        return when(!paged("isUrlPaged"));
    }

    public List<Boolean> tokenPaged() {
        return when(paged("isToken"));
    }

    public List<Boolean> idPaged() {
        return when(paged("isId"));
    }

    public List<Boolean> offsetPaged() {
        return when(paged("isOffset"));
    }

    public List<Boolean> pagePaged() {
        return when(paged("isPage"));
    }

    public List<Boolean> linkPaged() {
        return when(paged("isLink"));
    }

    public List<Boolean> bodyPaged() {
        return when(paged("isBody"));
    }

    public List<Boolean> hasMore() {
        return when(paged("hasHasMore"));
    }

    public List<Boolean> noHasMore() {
        return when(!paged("hasHasMore"));
    }

    public List<Boolean> itemsFromBody() {
        return when(paged("itemsFromBody"));
    }

    public List<Boolean> itemsFromProperty() {
        return when(!paged("itemsFromBody"));
    }
}
