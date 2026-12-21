package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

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

    /** The keys a stream operation takes on top of the per-call settings, as the signature lists them. */
    private static final String SSE_KEYS = ", :max_reconnects, :reconnect_delay, :last_event_id";
    /** The same keys as the options documentation names them. */
    private static final String SSE_KEYS_DOC = ", `:max_reconnects`, `:reconnect_delay`, `:last_event_id`";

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
    private final String moduleName;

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
        this.moduleName = moduleName;
        this.optionsModule = moduleName + ".Api.Options." + decorators.get("optionsClassName");
    }

    private static List<Boolean> when(@Nullable Object flag) {
        return OptionalBlock.when(isSet(flag));
    }

    static String escaped(@Nullable Object value) {
        return value == null ? "" : com.samskivert.mustache.Escapers.HTML.escape(value.toString());
    }

    private static String text(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(op, view, this);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(op, view, this);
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




    /** The name of the function that raises on an error: the operation id and a bang. */
    public String bangName() {
        return op.operationId + "!";
    }

    /** The name of the stream function that raises on an error: the stream function name and a bang. */
    public String streamBangName() {
        return text(decorators.get("streamMethodName")) + "!";
    }

    public List<String> notes() {
        return OptionalBlock.of(isSet(op.notes) ? op.notes : null);
    }



    public List<Object> bodyParameters() {
        final Object body = view.opBodyParameter();
        return OptionalBlock.of(isSet(body) ? body : null);
    }

    public boolean optionsDocs() {
        return optionsName != null;
    }

    public boolean optionalParameterNotes() {
        return hasOptionsParams;
    }

    public boolean serverOverrides() {
        return op.servers != null && !op.servers.isEmpty();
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


    public List<String> fixedContentTypes() {
        return OptionalBlock.of(isSet(view.opHasMultipleConsumes()) ? null : consumes());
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



    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Object responses = view.opErrorResponses();
        for (final Object entry : responses instanceof List ? (List<?>) responses : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean schema = isSet(response.get("hasSchema"));
            final Map<String, Object> row = new HashMap<>();
            row.put("status", text(response.get("status")));
            row.put("className", text(response.get(schema ? "schemaClassName" : "statusClassName")));
            row.put("schemaNote", schema ? ", whose `typed_error_body/1` is a `" + escaped(moduleName) + ".Models."
                    + text(response.get("schemaName")) + "`" : "");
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




    public boolean binaryStreams() {
        return isSet(decorators.get("streamsAny"));
    }

    public String callOptions() {
        return isSet(view.opOptionsArgOptional()) || isSet(view.opOptionsParamRequired()) ? "options" : "nil";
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

    public boolean noAuths() {
        return !isSet(view.opHasSecuritySchemes()) && isSet(view.opSecurityNone());
    }

    public boolean clientAuths() {
        return !isSet(view.opHasSecuritySchemes()) && !isSet(view.opSecurityNone());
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

    public boolean formBodies() {
        return formBody();
    }

    public boolean noBodies() {
        return !formBody() && bodyParameter() == null;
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

    public boolean rawBodyDispatches() {
        return formBody();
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

    @javax.annotation.Nullable
    public String singleReturns() {
        return !isSet(decorators.get("streamsAny")) && !isSet(view.opHasMultiple2xx())
                && isSet(op.returnType) ? op.returnType : null;
    }

    /** The values of this view by name, as blocks of one item or none. */
    public java.util.Map<String, List<Object>> opt() {
        return io.github.mridang.codegen.generators.DecidedFlags.value(this);
    }

    public boolean noReturns() {
        return isSet(decorators.get("streamsAny"))
                || (!isSet(view.opHasMultiple2xx()) && !isSet(op.returnType));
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







    /** The property that says another page follows, when the operation pages by one. */
    @javax.annotation.Nullable
    public String hasMoreProperties() {
        return isSet(view.pagingHasHasMore()) ? escaped(pagination.get("hasMorePropertyName")) : null;
    }



    @javax.annotation.Nullable
    public String itemsProperties() {
        return isSet(view.pagingItemsFromBody()) ? null : escaped(pagination.get("itemsPropertyName"));
    }

    /** How a pages function reads its Options struct, when the operation takes one. */
    public List<Map<String, Object>> pageOptions() {
        if (optionsName == null) {
            return List.of();
        }
        return List.of(Map.of("name", optionsName,
                "exDefaults", OptionalBlock.of(optionsRequired ? null : optionsModule)));
    }



    public List<String> typedItems() {
        return OptionalBlock.of(isSet(view.opStreamTyped()) ? text(decorators.get("streamItem")) : null);
    }

    /** The clause that ends an offset or page list at the flag, none when the operation has no such flag. */
    public String hasMoreClause() {
        final String property = hasMoreProperties();
        return property == null ? "" : "or when its `" + property + "` is false";
    }

    /** The function that tells whether another page follows: nil when the operation has no such property. */
    public String hasMoreFunction() {
        if (!isSet(view.pagingHasHasMore())) {
            return "nil";
        }
        final String property = hasMoreProperties();
        return isSet(property) ? "fn page -> page." + property + " end" : "";
    }

    /** The decoder of the typed items of a stream that reads the data variable; nil when they are not typed. */
    public String typedDataDecoder() {
        return typedDecoder("data");
    }

    /** The decoder of the typed items of a stream that reads the line variable; nil when they are not typed. */
    public String typedLineDecoder() {
        return typedDecoder("line");
    }

    private String typedDecoder(String variable) {
        if (!isSet(view.opStreamTyped())) {
            return "nil";
        }
        final List<String> items = typedItems();
        return items.isEmpty() ? "" : "fn " + variable + " -> " + escaped(moduleName) + ".ObjectSerializer.deserialize("
                + variable + ", \"" + items.get(0) + "\") end";
    }

    /** The data that ends an event stream, quoted; nil when the stream has no terminator. */
    public String terminator() {
        if (noTerminator()) {
            return "nil";
        }
        final List<String> ends = terminators();
        return ends.isEmpty() ? "" : "\"" + ends.get(0) + "\"";
    }



    public List<String> terminators() {
        return OptionalBlock.of(isSet(properties.get("hasSseTerminator")) ? text(properties.get("sseTerminator")) : null);
    }

    public boolean noTerminator() {
        return !isSet(properties.get("hasSseTerminator"));
    }

    public String hasBody() {
        return String.valueOf(bodyParameter() != null || op.getHasFormParams());
    }

    /** The single_use_body option of a stream request: false when no body is sent, else the test of the body. */
    public String singleUseBody() {
        final CodegenParameter body = bodyParameter();
        return body == null ? "false" : escaped(moduleName) + ".BodySource.single_use?(" + body.paramName + ")";
    }

    /** The keyword keys a stream operation validates, in the order its signature lists them. */
    public String streamValidateKeys() {
        final StringBuilder keys = new StringBuilder(
                ":timeout, :headers, :max_retries, :raw_query, :cancellation_token, :idle_timeout, :max_event_bytes");
        if (isSet(view.opStreamsSse())) {
            keys.append(SSE_KEYS);
        }
        if (serverOverrides()) {
            keys.append(", :server");
        }
        if (isSet(view.opHasMultipleConsumes())) {
            keys.append(", :content_type");
        }
        return keys.toString();
    }

    /** The end of the opts documentation of a stream operation: the stream settings and the optional per-call ones. */
    public String streamOptionsDoc() {
        final StringBuilder doc = new StringBuilder("`:idle_timeout`");
        if (isSet(view.opStreamsSse())) {
            doc.append(SSE_KEYS_DOC);
        }
        doc.append(", `:max_event_bytes`.");
        if (serverOverrides()) {
            doc.append(" Supports `:server` (per-call server override).");
        }
        if (isSet(view.opHasMultipleConsumes())) {
            doc.append(" Supports `:content_type`.");
        }
        return doc.toString();
    }

    /** The decoder option of a JSON Lines stream, with the record separator option when it reads records. */
    public String jsonLinesDecoder() {
        return typedLineDecoder() + (isSet(view.opStreamRecordSeparated()) ? ",\n      record_separated: true" : "");
    }

    /** The keyword keys a request that is not a stream validates: the per-call settings and the ones it takes. */
    public String validateKeys() {
        final StringBuilder keys = new StringBuilder(":timeout, :headers, :max_retries, :raw_query, :cancellation_token");
        if (binaryStreams()) {
            keys.append(", :idle_timeout");
        }
        if (serverOverrides()) {
            keys.append(", :server");
        }
        if (isSet(view.opHasMultipleConsumes())) {
            keys.append(", :content_type");
        }
        return keys.toString();
    }

    /** The optional parameters named in the options documentation, none when the operation has none. */
    public String optionalParamsDoc() {
        return optionalParameterNotes() ? ", the optional parameters (query, header, form, cookie)" : "";
    }

    /** The sentences the opts documentation adds after the per-call settings: the server and the content types. */
    public String optsDoc() {
        final StringBuilder doc = new StringBuilder();
        if (serverOverrides()) {
            doc.append(" Supports `:server` (per-call server override).");
        }
        for (final Map<String, Object> choice : contentTypeChoices()) {
            final java.util.StringJoiner declared = new java.util.StringJoiner(", ");
            for (final Object row : (List<?>) java.util.Objects.requireNonNull(choice.get("exDeclared"))) {
                declared.add("`" + ((Map<?, ?>) row).get("mediaType") + "`");
            }
            doc.append(" Supports `:content_type` (select the request content-type among the declared types ")
                    .append(declared).append("; defaults to `").append(choice.get("defaultType")).append("`).");
        }
        return doc.toString();
    }

    /** The result descriptor of the operation: nil, its one type, or one tuple per success status. */
    public String responseSpec() {
        if (noReturns()) {
            return "nil";
        }
        final String single = singleReturns();
        if (single != null) {
            return "\"" + single + "\"";
        }
        final List<Map<String, Object>> multiple = multipleReturns();
        if (multiple.isEmpty()) {
            return "";
        }
        final java.util.StringJoiner responses = new java.util.StringJoiner(", ", "[", "]");
        for (final Object entry : (List<?>) java.util.Objects.requireNonNull(multiple.get(0).get("responses"))) {
            final Map<?, ?> row = (Map<?, ?>) entry;
            responses.add("{\"" + row.get("code") + "\", \"" + row.get("type") + "\"}");
        }
        return "{\"" + multiple.get(0).get("type") + "\", " + responses + "}";
    }

    /** The error map of the operation: the empty map, or one entry per status that has an error schema. */
    public String errorModulesLiteral() {
        final List<Map<String, Object>> modules = errorModules();
        if (modules.isEmpty()) {
            return "%{}";
        }
        final StringBuilder map = new StringBuilder("%{\n");
        for (final Object entry : (List<?>) java.util.Objects.requireNonNull(modules.get(0).get("exRows"))) {
            final Map<?, ?> row = (Map<?, ?>) entry;
            map.append("        \"").append(row.get("status")).append("\" => ").append(escaped(moduleName))
                    .append(".Errors.").append(row.get("schemaClassName")).append(row.get("sep")).append('\n');
        }
        return map.append("      }").toString();
    }

    /** The function that picks the items of a paged response: the body itself, or one of its properties. */
    public String pagingItemsFunction() {
        if (isSet(view.pagingItemsFromBody())) {
            return "fn page -> page end";
        }
        final String items = itemsProperties();
        return isSet(items) ? "fn page -> page." + items + " end" : "";
    }

    /** The prose that says what the success response of a stream is; none for a call that is not a stream. */
    public String streamResultDoc() {
        final StringBuilder doc = new StringBuilder();
        if (isSet(view.opStreamsSse())) {
            doc.append("a server-sent events feed: the result is an `Enumerable` of `").append(escaped(moduleName))
                    .append(".ServerSentEvent` structs");
        }
        if (isSet(view.opStreamsJsonLines())) {
            doc.append("JSON Lines: the result is an `Enumerable` of the decoded items, one per line");
        }
        return doc.toString();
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

        public boolean exQueryComments() {
            return !param.isBodyParam && !param.isPathParam && param.isQueryParam;
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
        public java.util.Map<String, List<Boolean>> unless() {
            return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
        }

        /** One item when the parameter is an argument of the function itself. */
        public List<Boolean> exArguments() {
            return OptionalBlock.when(param.isBodyParam || param.isPathParam);
        }

        private boolean exEmptyArguments() {
            return !param.isBodyParam && param.isPathParam && param.isString;
        }

        private boolean exOptions() {
            return !param.isBodyParam && !param.isPathParam;
        }

        /**
         * The Elixir condition that refuses a missing parameter: nil or an empty string when it is an
         * argument of the function, nil or an empty string inside the Options struct otherwise.
         */
        public String condition() {
            final String name = param.paramName;
            final StringBuilder out = new StringBuilder();
            if (!exArguments().isEmpty()) {
                out.append("is_nil(").append(name).append(')');
                if (exEmptyArguments()) {
                    out.append(" or ").append(name).append(" == \"\"");
                }
            }
            if (exOptions()) {
                out.append("is_nil(options)");
                if (!exValueChecks().isEmpty()) {
                    out.append(" or is_nil(options.").append(name).append(')');
                }
                out.append(" or options.").append(name).append(" == \"\"");
            }
            return out.toString();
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
