package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.elixir.ElixirTemplateView.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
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
 * The blocks of one operation in the logicless API template. Every accessor that guards text returns a
 * list of no items or one item, and every accessor that fills text returns decided values.
 */
public final class ElixirOperationBlocks {

    private final CodegenOperation op;
    private final DecidedOperationView view;
    private final Map<?, ?> decorators;
    private final Map<?, ?> pagination;
    private final String classname;
    private final Map<String, Object> properties;
    private final UnaryOperator<String> docLine;
    @Nullable
    private final String optionsName;
    private final boolean optionsRequired;
    private final boolean hasOptionsParams;
    private final String optionsModule;

    ElixirOperationBlocks(CodegenOperation op, DecidedOperationView view, String classname, String moduleName,
            Map<String, Object> properties, UnaryOperator<String> docLine,
            @Nullable String optionsName, boolean optionsRequired, boolean hasOptionsParams) {
        this.op = op;
        this.view = view;
        final Object ops = op.vendorExtensions.get("op");
        this.decorators = ops instanceof Map ? (Map<?, ?>) ops : Map.of();
        final Object paging = decorators.get("pagination");
        this.pagination = paging instanceof Map ? (Map<?, ?>) paging : Map.of();
        this.classname = classname;
        this.properties = properties;
        this.docLine = docLine;
        this.optionsName = optionsName;
        this.optionsRequired = optionsRequired;
        this.hasOptionsParams = hasOptionsParams;
        this.optionsModule = moduleName + ".Api.Options." + decorators.get("optionsClassName");
    }

    private static List<Boolean> when(@Nullable Object flag) {
        return OptionalBlock.when(isSet(flag));
    }

    private static List<Boolean> unless(@Nullable Object flag) {
        return OptionalBlock.when(!isSet(flag));
    }

    static String escaped(@Nullable Object value) {
        return value == null ? "" : com.samskivert.mustache.Escapers.HTML.escape(value.toString());
    }

    private static String text(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }

    /** Whether the operation has a function that reads it page by page. */
    public List<Boolean> pagesMethods() {
        return OptionalBlock.when(ElixirTemplateView.isSet(view.opHasPagesMethod()));
    }

    /** The exposed specification extensions of the operation, none when it has none. */
    public List<?> exOpExposedExtensions() {
        return listOf(view.opExposedExtensions());
    }

    /** The lines that document the responses of the operation, none when there are none. */
    public List<?> exOpResponseSummaryDocs() {
        return listOf(view.opResponseSummaryDocs());
    }

    private static List<?> listOf(@javax.annotation.Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    public List<Boolean> calls() {
        return unless(view.opStreamOnly());
    }

    public List<Boolean> streams() {
        return when(view.opStreamOnly());
    }

    public List<Boolean> pageMethods() {
        return when(view.opHasPagesMethod());
    }

    public List<String> notes() {
        return OptionalBlock.of(isSet(op.notes) ? op.notes : null);
    }

    public List<Boolean> scopeNotes() {
        return when(view.opHasScopeSummary());
    }

    public List<Boolean> deprecations() {
        return OptionalBlock.when(view.opDeprecated());
    }

    public List<Object> bodyParameters() {
        final Object body = view.opBodyParameter();
        return OptionalBlock.of(isSet(body) ? body : null);
    }

    public List<Boolean> optionsDocs() {
        return OptionalBlock.when(optionsName != null);
    }

    public List<Boolean> optionalParameterNotes() {
        return OptionalBlock.when(hasOptionsParams);
    }

    public List<Boolean> serverOverrides() {
        return OptionalBlock.when(op.servers != null && !op.servers.isEmpty());
    }

    public List<Map<String, Object>> contentTypeChoices() {
        if (!isSet(view.opHasMultipleConsumes())) {
            return List.of();
        }
        final List<Map<String, String>> declared = new ArrayList<>();
        final List<Map<String, String>> media = op.consumes == null ? List.of() : op.consumes;
        for (int i = 0; i < media.size(); i++) {
            declared.add(Map.of("mediaType", text(media.get(i).get("mediaType")),
                    "raw", text(media.get(i).get("mediaType")), "sep", i + 1 < media.size() ? ", " : ""));
        }
        return List.of(Map.of("exDeclared", declared, "defaultType", consumes()));
    }

    private String consumes() {
        return String.valueOf(decorators.get("effectiveConsumes"));
    }

    public List<Boolean> contentTypeKeys() {
        return when(view.opHasMultipleConsumes());
    }

    public List<String> fixedContentTypes() {
        return OptionalBlock.of(isSet(view.opHasMultipleConsumes()) ? null : consumes());
    }

    public List<Boolean> operationExampleGaps() {
        return when(view.opHasOperationExamples());
    }

    public List<Map<String, Object>> operationExamples() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Object examples = view.opOperationExamples();
        final List<?> list = examples instanceof List ? (List<?>) examples : List.of();
        for (int i = 0; i < list.size(); i++) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> row = new HashMap<>((Map<String, Object>) list.get(i));
            row.put("exDescriptions", when(row.get("hasDescription")));
            row.put("exBreaks", OptionalBlock.when(i + 1 < list.size()));
            rows.add(row);
        }
        return rows;
    }

    public List<Boolean> exposedExtensionGaps() {
        return when(view.opHasExposedExtensions());
    }

    public List<Boolean> errorSections() {
        return when(view.opHasErrorResponses());
    }

    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Object responses = view.opErrorResponses();
        for (final Object entry : responses instanceof List ? (List<?>) responses : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean schema = isSet(response.get("hasSchema"));
            final Map<String, Object> row = new HashMap<>();
            row.put("status", text(response.get("status")));
            row.put("className", text(response.get(schema ? "schemaClassName" : "statusClassName")));
            row.put("exSchemaNames", OptionalBlock.of(schema ? text(response.get("schemaName")) : null));
            rows.add(row);
        }
        return rows;
    }

    public List<Map<String, String>> externalDocs() {
        if (op.externalDocs == null) {
            return List.of();
        }
        return List.of(Map.of("linkText", docLine.apply(text(op.externalDocs.getDescription())),
                "url", text(op.externalDocs.getUrl())));
    }

    public String returnSpec() {
        return text(view.opReturnSignatureType()) + (isSet(view.opReturns()) ? "" : "nil");
    }

    public String returnDoc() {
        return text(op.returnType) + (isSet(view.opReturns()) ? "" : "nil");
    }

    public List<Boolean> emptyBodyClauses() {
        return when(view.opReturns());
    }

    public List<Boolean> plainOkClauses() {
        return unless(view.opReturns());
    }

    public List<Boolean> urlPaged() {
        return when(view.pagingUrlPaged());
    }

    public List<Boolean> binaryStreams() {
        return when(decorators.get("streamsAny"));
    }

    public String callOptions() {
        return isSet(view.opOptionsArgOptional()) || isSet(view.opOptionsParamRequired()) ? "options" : "nil";
    }

    public List<Boolean> securedCalls() {
        return when(view.opHasSecuritySchemes());
    }

    public List<Map<String, Object>> requirementAuths() {
        if (!isSet(view.opHasSecuritySchemes()) || !isSet(view.opHasAllOfGroup())) {
            return List.of();
        }
        final Object declared = view.opSecurityAlternatives();
        final List<?> alternatives = declared instanceof List ? (List<?>) declared : List.of();
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < alternatives.size(); i++) {
            final Object ids = ((Map<?, ?>) alternatives.get(i)).get("schemeIds");
            rows.add(Map.of("exSchemes", schemeRows(ids), "sep", i + 1 < alternatives.size() ? ", " : ""));
        }
        return List.of(Map.of("exAlternatives", rows));
    }

    public List<Map<String, Object>> schemeAuths() {
        if (!isSet(view.opHasSecuritySchemes()) || isSet(view.opHasAllOfGroup())) {
            return List.of();
        }
        return List.of(Map.of("exSchemes", schemeRows(view.opSecuritySchemeOrder())));
    }

    private static List<Map<String, String>> schemeRows(@Nullable Object schemes) {
        final List<?> list = schemes instanceof List ? (List<?>) schemes : List.of();
        final List<Map<String, String>> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            rows.add(Map.of("schemeId", text(((Map<?, ?>) list.get(i)).get("schemeId")),
                    "sep", i + 1 < list.size() ? ", " : ""));
        }
        return rows;
    }

    public List<Boolean> noAuths() {
        return OptionalBlock.when(!isSet(view.opHasSecuritySchemes()) && isSet(view.opSecurityNone()));
    }

    public List<Boolean> clientAuths() {
        return OptionalBlock.when(!isSet(view.opHasSecuritySchemes()) && !isSet(view.opSecurityNone()));
    }

    /** The checks that refuse a call without a required parameter, in the order they run. */
    public List<Guard> guards() {
        final List<CodegenParameter> ordered = new ArrayList<>(op.pathParams);
        if (op.bodyParam != null) {
            ordered.add(op.bodyParam);
        }
        ordered.addAll(op.queryParams);
        ordered.addAll(op.headerParams);
        ordered.addAll(op.cookieParams);
        ordered.addAll(op.formParams);
        final List<Guard> guards = new ArrayList<>();
        for (final CodegenParameter param : ordered) {
            if (param.required) {
                guards.add(new Guard(param, text(op.operationId), classname));
            }
        }
        return guards;
    }

    public List<Boolean> cookies() {
        return OptionalBlock.when(op.getHasCookieParams());
    }

    private boolean formBody() {
        return view.opFormFields();
    }

    @Nullable
    private CodegenParameter bodyParameter() {
        final Object body = view.opBodyParameter();
        if (!isSet(body)) {
            return null;
        }
        return body instanceof CodegenParameter ? (CodegenParameter) body : op.bodyParam;
    }

    public List<Boolean> formBodies() {
        return OptionalBlock.when(formBody());
    }

    public List<Boolean> noBodies() {
        return OptionalBlock.when(!formBody() && bodyParameter() == null);
    }

    public List<CodegenParameter> binaryBodies() {
        final CodegenParameter body = bodyParameter();
        return OptionalBlock.of(!formBody() && body != null && body.isBinary ? body : null);
    }

    public List<CodegenParameter> modelBodies() {
        final CodegenParameter body = bodyParameter();
        return OptionalBlock.of(!formBody() && body != null && !body.isBinary && body.isModel ? body : null);
    }

    public List<CodegenParameter> plainBodies() {
        final CodegenParameter body = bodyParameter();
        return OptionalBlock.of(!formBody() && body != null && !body.isBinary && !body.isModel
                && !PositionalParts.isOrdered(body) ? body : null);
    }

    /**
     * The arguments of the ordered multipart body (D287): the items, the encoding of each leading position and of the
     * later positions. Empty when the body is not ordered.
     */
    public List<String> orderedBodies() {
        final CodegenParameter body = bodyParameter();
        if (formBody() || body == null || !PositionalParts.isOrdered(body)) {
            return List.of();
        }
        final List<String> prefix = new ArrayList<>();
        for (Map<String, Object> described : PositionalParts.prefixOf(body)) {
            prefix.add(encodingExpression(described));
        }
        final Map<String, Object> later = PositionalParts.itemOf(body);
        return List.of(body.paramName + ", [" + String.join(", ", prefix) + "], "
                + (later == null ? "nil" : encodingExpression(later)));
    }

    /** The {content_type, headers} tuple of one described part encoding, with its literals escaped. */
    private static String encodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "nil" : "\"" + escapeElixirLiteral(contentType.toString()) + "\"";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("{\"" + escapeElixirLiteral(String.valueOf(header.get("name"))) + "\", \""
                        + escapeElixirLiteral(String.valueOf(header.get("value"))) + "\"}");
            }
        }
        final Object nested = described.get(PositionalParts.NESTED);
        return "{" + type + ", [" + String.join(", ", pairs) + "]" + (nested == null ? "" : ", " + nestedExpression(nested))
                + "}";
    }

    /**
     * The Elixir map of a described nested encoding (OpenAPI 3.2, #69): its named properties, its leading and later
     * positions.
     *
     * @param nested the described nested encoding, or null
     * @return the map literal, or {@code "nil"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "nil";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("\"" + escapeElixirLiteral(String.valueOf(entry.getKey())) + "\" => "
                        + encodingExpression(asStringMap(entry.getValue())));
            }
        }
        final List<String> prefix = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_PREFIX) instanceof List) {
            for (Object position : (List<?>) described.get(PositionalParts.NESTED_PREFIX)) {
                prefix.add(encodingExpression(asStringMap(position)));
            }
        }
        final Object item = described.get(PositionalParts.NESTED_ITEM);
        return "%{named: %{" + String.join(", ", named) + "}, prefix: [" + String.join(", ", prefix) + "], item: "
                + (item == null ? "nil" : encodingExpression(asStringMap(item))) + "}";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** Escapes a value for a double-quoted Elixir string literal. */
    private static String escapeElixirLiteral(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("#{", "\\#{");
    }

    public List<Boolean> contentTypeSelections() {
        return when(view.opHasMultipleConsumes());
    }

    public List<Boolean> exactContentTypes() {
        return unless(view.opHasMediaRangeConsumes());
    }

    public List<Map<String, Object>> mediaRanges() {
        if (!isSet(view.opHasMediaRangeConsumes())) {
            return List.of();
        }
        final Object declared = view.opMediaRangePrefixes();
        final List<?> list = declared instanceof List ? (List<?>) declared : List.of();
        final List<Map<String, String>> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            rows.add(Map.of("prefix", text(((Map<?, ?>) list.get(i)).get("prefix")),
                    "sep", i + 1 < list.size() ? ", " : ""));
        }
        return List.of(Map.of("exPrefixes", rows));
    }

    public List<Boolean> rawBodyDispatches() {
        return OptionalBlock.when(formBody());
    }

    public List<CodegenParameter> singleFileParameters() {
        final List<CodegenParameter> files = new ArrayList<>();
        for (final CodegenParameter param : op.formParams) {
            final Object decided = param.vendorExtensions.get("decided");
            if (decided instanceof DecidedParameter && ((DecidedParameter) decided).paramFile() && !param.isArray) {
                files.add(param);
            }
        }
        return files;
    }

    public List<Map<String, String>> produces() {
        final List<Map<String, String>> media = op.produces == null ? List.of() : op.produces;
        final List<Map<String, String>> rows = new ArrayList<>();
        for (int i = 0; i < media.size(); i++) {
            rows.add(Map.of("mediaType", text(media.get(i).get("mediaType")),
                    "sep", i + 1 < media.size() ? ", " : ""));
        }
        return rows;
    }

    public String contentTypeVariable() {
        return isSet(view.opHasMultipleConsumes()) ? "content_type" : "";
    }

    public List<String> singleReturns() {
        return OptionalBlock.of(!isSet(decorators.get("streamsAny")) && !isSet(view.opHasMultiple2xx())
                && isSet(op.returnType) ? op.returnType : null);
    }

    public List<Boolean> noReturns() {
        return OptionalBlock.when(isSet(decorators.get("streamsAny"))
                || (!isSet(view.opHasMultiple2xx()) && !isSet(op.returnType)));
    }

    public List<Map<String, Object>> multipleReturns() {
        if (isSet(decorators.get("streamsAny")) || !isSet(view.opHasMultiple2xx())) {
            return List.of();
        }
        final Object declared = view.opSuccessResponses();
        final List<Map<String, String>> rows = new ArrayList<>();
        for (final Object entry : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            rows.add(Map.of("code", escaped(response.get("statusCode")), "type", text(response.get("returnType")),
                    "sep", isSet(response.get("isLast")) ? "" : ", "));
        }
        return List.of(Map.of("type", text(op.returnType), "responses", rows));
    }

    public String operationLiteral() {
        final Object asWritten = view.opIdAsWritten();
        return BetterElixirCodegen.toStringLiteralBody(
                asWritten != null && isSet(asWritten) ? asWritten.toString() : op.operationId);
    }

    public String pathLiteral() {
        return BetterElixirCodegen.toStringLiteralBody(op.path);
    }

    public List<Boolean> noErrorModules() {
        return unless(view.opHasErrorSchemaResponses());
    }

    public List<Map<String, Object>> errorModules() {
        if (!isSet(view.opHasErrorSchemaResponses())) {
            return List.of();
        }
        final Object declared = view.opErrorSchemaResponses();
        final List<Map<String, String>> rows = new ArrayList<>();
        for (final Object entry : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            rows.add(Map.of("status", text(response.get("status")),
                    "schemaClassName", text(response.get("schemaClassName")),
                    "sep", isSet(response.get("isLast")) ? "" : ","));
        }
        return List.of(Map.of("exRows", rows));
    }

    public List<Boolean> tokenPaged() {
        return when(view.pagingToken());
    }

    public List<Boolean> idPaged() {
        return when(view.pagingId());
    }

    public List<Boolean> offsetPaged() {
        return when(view.pagingOffset());
    }

    public List<Boolean> numberPaged() {
        return when(view.pagingPage());
    }

    public List<Boolean> linkPaged() {
        return when(view.pagingLink());
    }

    public List<Boolean> bodyPaged() {
        return when(view.pagingBody());
    }

    /** The property that says another page follows, when the operation pages by one. */
    public List<String> hasMoreProperties() {
        return OptionalBlock.of(isSet(view.pagingHasHasMore()) ? escaped(pagination.get("hasMorePropertyName")) : null);
    }

    public List<Boolean> noHasMoreProperty() {
        return unless(view.pagingHasHasMore());
    }

    public List<Boolean> itemsFromBody() {
        return when(view.pagingItemsFromBody());
    }

    public List<String> itemsProperties() {
        return OptionalBlock.of(isSet(view.pagingItemsFromBody()) ? null : escaped(pagination.get("itemsPropertyName")));
    }

    /** How a pages function reads its Options struct, when the operation takes one. */
    public List<Map<String, Object>> pageOptions() {
        if (optionsName == null) {
            return List.of();
        }
        return List.of(Map.of("name", optionsName,
                "exDefaults", OptionalBlock.of(optionsRequired ? null : optionsModule)));
    }

    public List<Boolean> sseStreams() {
        return when(view.opStreamsSse());
    }

    public List<Boolean> jsonLinesStreams() {
        return when(view.opStreamsJsonLines());
    }

    public List<String> typedItems() {
        return OptionalBlock.of(isSet(view.opStreamTyped()) ? text(decorators.get("streamItem")) : null);
    }

    public List<Boolean> untypedItems() {
        return unless(view.opStreamTyped());
    }

    public List<Boolean> recordSeparators() {
        return when(view.opStreamRecordSeparated());
    }

    public List<String> terminators() {
        return OptionalBlock.of(isSet(properties.get("hasSseTerminator")) ? text(properties.get("sseTerminator")) : null);
    }

    public List<Boolean> noTerminator() {
        return unless(properties.get("hasSseTerminator"));
    }

    public String hasBody() {
        return String.valueOf(bodyParameter() != null || op.getHasFormParams());
    }

    public List<CodegenParameter> singleUseBodies() {
        return OptionalBlock.of(bodyParameter());
    }

    public List<Boolean> reusableBodies() {
        return OptionalBlock.when(bodyParameter() == null);
    }

    /** One refusal of a missing required parameter. */
    public static final class Guard {
        private final CodegenParameter param;
        private final String operationId;
        private final String classname;

        Guard(CodegenParameter param, String operationId, String classname) {
            this.param = param;
            this.operationId = operationId;
            this.classname = classname;
        }

        public String name() {
            return param.paramName;
        }

        public String operationId() {
            return operationId;
        }

        public String apiModule() {
            return classname;
        }

        public List<Boolean> exQueryComments() {
            return OptionalBlock.when(!param.isBodyParam && !param.isPathParam && param.isQueryParam);
        }

        /** One item when the parameter is an argument of the function itself. */
        public List<Boolean> exArguments() {
            return OptionalBlock.when(param.isBodyParam || param.isPathParam);
        }

        public List<Boolean> exEmptyArguments() {
            return OptionalBlock.when(!param.isBodyParam && param.isPathParam && param.isString);
        }

        public List<Boolean> exOptions() {
            return OptionalBlock.when(!param.isBodyParam && !param.isPathParam);
        }

        /** One item unless nil is a value the parameter may hold. */
        public List<Boolean> exValueChecks() {
            final Object view = param.vendorExtensions.get("decided");
            final boolean nullable = param.isQueryParam && view instanceof DecidedParameter
                    && ((DecidedParameter) view).queryRequiredNullable();
            return OptionalBlock.when(!nullable);
        }
    }
}
