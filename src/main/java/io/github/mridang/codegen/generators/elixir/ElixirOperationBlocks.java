package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.auth.AuthenticatorCall;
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

    private static final AuthenticatorCall AUTHENTICATOR = new AuthenticatorCall("scheme_auth(api, [%s]%s)",
            "requirement_auth(api, [%s]%s)", ", %{ %s }", "%s => [%s]", ElixirModelDescriptor.DESCRIPTOR::stringLiteral, "\"");

    /** The keys a stream operation takes on top of the per-call settings, as the signature lists them. */
    private static final String SSE_KEYS = ", :max_reconnects, :reconnect_delay, :last_event_id";
    /** The same keys as the options documentation names them. */
    private static final String SSE_KEYS_DOC = ", `:max_reconnects`, `:reconnect_delay`, `:last_event_id`";

    /** The per-call settings that every operation takes, as the signature lists them. */
    private static final String CALL_KEYS = ":timeout, :headers, :omit_headers, :max_retries, :raw_query, :raw_body, "
            + ":request_url, :cancellation_token, :should_retry";

    private final CodegenOperation op;
    private final DecidedOperationView view;
    private final Map<?, ?> decorators;
    private final Map<?, ?> pagination;
    private final Map<String, Object> properties;
    private final UnaryOperator<String> docLine;
    @Nullable
    private final String optionsName;
    private final boolean optionsRequired;
    private final String optionsModule;
    private final String moduleName;

    ElixirOperationBlocks(CodegenOperation op, DecidedOperationView view, String moduleName,
            Map<String, Object> properties, UnaryOperator<String> docLine,
            @Nullable String optionsName, boolean optionsRequired) {
        this.op = op;
        this.view = view;
        final Object ops = op.vendorExtensions.get("op");
        this.decorators = ops instanceof Map ? (Map<?, ?>) ops : Map.of();
        final Object paging = decorators.get("pagination");
        this.pagination = paging instanceof Map ? (Map<?, ?>) paging : Map.of();
        this.properties = properties;
        this.docLine = docLine;
        this.optionsName = optionsName;
        this.optionsRequired = optionsRequired;
        this.moduleName = moduleName;
        this.optionsModule = moduleName + ".Api.Options." + decorators.get("optionsClassName");
    }

    private static String text(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(op, view, this);
    }

    /** The name of the module attribute that holds the metadata of the operation (D1140). */
    public String metadataName() {
        return op.operationId + "_metadata";
    }

    /** The metadata block of the documentation, escaped for a heredoc; none when there is nothing to say. */
    public List<Map<String, Object>> metadataDocBlocks() {
        final Object lines = decorators.get("metadataDocLines");
        final List<String> out = new ArrayList<>();
        for (final Object line : lines instanceof List ? (List<?>) lines : List.of()) {
            out.add(docLine.apply(text(line)));
        }
        return out.isEmpty() ? List.of() : List.of(Map.of("lines", out));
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

    /** Whether the operation is a buffered call, which every operation is that is not a stream. */
    public boolean bufferedCall() {
        return !isSet(view.opStreamOnly());
    }

    /** The line that says in the documentation that the operation is deprecated, none when it is not. */
    public List<String> deprecatedDocLines() {
        return OptionalBlock.of(isSet(view.opDeprecated()) ? "**Deprecated**: " + view.opDeprecationDoc() : null);
    }

    /** The attribute that marks the operation as deprecated, none when it is not deprecated. */
    public List<String> deprecatedAttributeLines() {
        return OptionalBlock.of(isSet(view.opDeprecated()) ? "@deprecated \"" + view.opDeprecationLiteral() + "\"" : null);
    }

    /** The scope note of the operation, none when it declares no scope summary. */
    public List<String> scopeSummaryLines() {
        return OptionalBlock.of(isSet(view.opHasScopeSummary()) ? text(decorators.get("scopesNote")) : null);
    }

    /** One blank line when the operation has examples, which separates them from the text before. */
    public List<Boolean> examplesSpacer() {
        return OptionalBlock.when(isSet(view.opHasOperationExamples()));
    }

    /** One blank line when the operation has exposed extensions, which separates them from the text before. */
    public List<Boolean> extensionsSpacer() {
        return OptionalBlock.when(isSet(view.opHasExposedExtensions()));
    }

    /** The value that the request body starts with when the operation has form fields or no body, none otherwise. */
    public List<String> emptyRequestBodies() {
        return OptionalBlock.of(formBodies() ? "[]" : noBodies() ? "nil" : null);
    }

    /**
     * The name of the private function that checks the arguments of the operation and describes its call. The
     * stream method of a mixed operation shares the operation id of its buffered method, so the name is made
     * from the helper name.
     */
    public String callParamsName() {
        return text(decorators.get("helperName")) + "_call_params";
    }

    /** The name of the function that builds the request and raises on an error. */
    public String asRequestBangName() {
        return text(decorators.get("asRequestName")) + "!";
    }

    /**
     * The settings the request of the operation is built with: the {@code opts} themselves, or for a stream the
     * checked settings of its first request, which carry the headers a stream adds.
     */
    public String asRequestOptions() {
        final String stream = isSet(view.opStreamsSse()) ? "SseStream"
                : isSet(view.opStreamsJsonLines()) ? "JsonLinesStream" : "";
        return stream.isEmpty() ? "opts" : text(moduleName) + "." + stream
                + ".first_request_options(Keyword.validate!(opts, [" + streamValidateKeys() + "]))";
    }

    /** The name of the function that returns the unread response and raises on an error. */
    public String streamingResponseBangName() {
        return text(decorators.get("streamingResponseName")) + "!";
    }

    /** One text the function writes for its arguments, by name; empty when the operation has no such text. */
    private String elixirText(String name) {
        final Object texts = op.vendorExtensions.get("elixirText");
        return texts instanceof Map ? text(((Map<?, ?>) texts).get(name)) : "";
    }

    /**
     * The name of the private function that opens the response of a streamed call.
     *
     * @deprecated no template reads it: a stream opens the call that the private call function describes (D964)
     */
    @Deprecated
    @SuppressWarnings("InlineMeSuggester")
    public String streamOpenName() {
        return op.operationId + "_open";
    }

    /**
     * The head of the private function that opens a stream, none for a call that is not a stream.
     *
     * @deprecated no template reads it: a stream opens the call that the private call function describes (D964)
     */
    @Deprecated
    @SuppressWarnings("InlineMeSuggester")
    public List<String> streamOpenHeads() {
        return OptionalBlock.of(isSet(view.opStreamOnly())
                ? "defp " + streamOpenName() + "(%__MODULE__{} = api" + elixirText("argNames") + ", opts) do" : null);
    }

    /** The clause that returns the decoded result of a call that declares no result, none when it declares one. */
    public List<String> plainResultClauses() {
        return OptionalBlock.of(isSet(view.opReturns()) ? null : "{:ok, result} -> {:ok, result.data}");
    }

    /** The check that a declared content type is one of the declared ones, none when it has media ranges. */
    public List<String> plainContentTypeChecks() {
        return OptionalBlock.of(isSet(view.opHasMediaRangeConsumes()) ? null
                : "if selected in declared_content_types do");
    }

    public List<Object> bodyParameters() {
        final Object body = view.opBodyParameter();
        return OptionalBlock.of(isSet(body) ? body : null);
    }

    public boolean optionsDocs() {
        return optionsName != null;
    }

    /** @deprecated The options argument is described by {@code OperationProse} (D1065). */
    @Deprecated
    public boolean optionalParameterNotes() {
        return isSet(view.opHasOptionsParam());
    }

    /** @deprecated The options argument is described by {@code OperationProse} (D1065). */
    @Deprecated
    public String optionalParamsDoc() {
        return isSet(view.opHasOptionsParam()) ? ", the optional parameters (query, header, form, cookie)" : "";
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
            row.put("schemaNote", schema ? ", whose `typed_error_body/1` is a `" + text(moduleName) + ".Models."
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

    /** What the per-call settings are piped into: no retry when the document turns the retries off, else nothing. */
    public String retrySwitch() {
        return view.callNeverRetries() ? " |> Keyword.put(:max_retries, 0)" : "";
    }

    public String callOptions() {
        return isSet(view.opOptionsArgOptional()) || isSet(view.opOptionsParamRequired()) ? "options" : "nil";
    }

    /** The lookup of the authenticator of an operation that names the schemes it accepts. */
    public String authenticatorCall() {
        return AUTHENTICATOR.of(view);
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
                guards.add(new Guard(param));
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
        return body instanceof CodegenParameter codegenParameter ? codegenParameter : op.bodyParam;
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
        final String type = contentType == null ? "nil" : "\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "\"";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("{\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "\", \""
                        + ElixirModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\"}");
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
                named.add("\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\" => "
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
            if (decided instanceof DecidedParameter decidedParameter && decidedParameter.paramFile() && !param.isArray) {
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
            rows.add(Map.of("code", text(response.get("statusCode")), "type", text(response.get("returnType"))));
        }
        return List.of(Map.of("type", text(op.returnType), "responses", rows));
    }

    public List<Map<String, Object>> errorModules() {
        if (!isSet(view.opHasErrorBuilders())) {
            return List.of();
        }
        final Object declared = view.opErrorBuilders();
        final List<Map<String, String>> rows = new ArrayList<>();
        for (final Object entry : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            rows.add(Map.of("status", text(response.get("status")),
                    "builderClassName", text(response.get("builderClassName")),
                    "descriptionLiteral", text(response.get("descriptionLiteral")),
                    "sep", isSet(response.get("isLast")) ? "" : ","));
        }
        return List.of(Map.of("exRows", rows));
    }

    /** The property that says another page follows, when the operation pages by one. */
    @javax.annotation.Nullable
    public String hasMoreProperties() {
        return isSet(view.pagingHasHasMore()) ? text(pagination.get("hasMorePropertyName")) : null;
    }

    @javax.annotation.Nullable
    public String itemsProperties() {
        return isSet(view.pagingItemsFromBody()) ? null : text(pagination.get("itemsPropertyName"));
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
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(property != null, property, "or when its `%s` is false");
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
        return items.isEmpty() ? "" : "fn " + variable + " -> " + text(moduleName) + ".ObjectSerializer.deserialize("
                + variable + ", \"" + items.getFirst() + "\") end";
    }

    /** The data that ends an event stream, quoted; nil when the stream has no terminator. */
    public String terminator() {
        if (noTerminator()) {
            return "nil";
        }
        final List<String> ends = terminators();
        return ends.isEmpty() ? "" : "\"" + ends.getFirst() + "\"";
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
        return body == null ? "false" : text(moduleName) + ".BodySource.single_use?(" + body.paramName + ")";
    }

    /** The keyword keys a stream operation validates, in the order its signature lists them. */
    public String streamValidateKeys() {
        final StringBuilder keys = new StringBuilder(CALL_KEYS + ", :idle_timeout, :max_event_bytes");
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

    /** The keyword keys a request that is not a stream validates: the per-call settings and the ones it takes. */
    public String validateKeys() {
        final StringBuilder keys = new StringBuilder(CALL_KEYS);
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
        for (final Object entry : (List<?>) java.util.Objects.requireNonNull(multiple.getFirst().get("responses"))) {
            final Map<?, ?> row = (Map<?, ?>) entry;
            responses.add("{\"" + row.get("code") + "\", \"" + row.get("type") + "\"}");
        }
        return "{\"" + multiple.getFirst().get("type") + "\", " + responses + "}";
    }

    /** The empty error map of an operation where no status has an error schema, none otherwise. */
    public List<String> emptyErrorMaps() {
        return OptionalBlock.of(errorModules().isEmpty() ? "%{}" : null);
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
            doc.append("a server-sent events feed: the result is an `Enumerable` of `").append(text(moduleName))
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

        Guard(CodegenParameter param) {
            this.param = param;
        }

        /** The refusal of a call without the parameter, as the inside of a string literal. */
        public String missingMessage() {
            return text(param.vendorExtensions.get("missingMessage"));
        }

        public boolean exQueryComments() {
            return !param.isBodyParam && !param.isPathParam && param.isQueryParam;
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** Whether the parameter is an argument of the function itself. */
        private boolean exArgument() {
            return param.isBodyParam || param.isPathParam;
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
            if (exArgument()) {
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
            final boolean nullable = param.isQueryParam && view instanceof DecidedParameter decidedParameter
                    && decidedParameter.queryRequiredNullable();
            return OptionalBlock.when(!nullable);
        }
    }
}
