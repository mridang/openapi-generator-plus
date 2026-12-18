package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * What the Go api templates print for one operation, as values and prepared lists. The templates read
 * it as {@code vendorExtensions.go} and only loop: a part that is printed or not is a list of one item
 * or none, and a choice between two texts is two lists of which one is empty.
 */
public final class GoOperationView {

    private final CodegenOperation op;
    private final DocText doc;
    private final @Nullable String sseTerminator;

    GoOperationView(CodegenOperation op, DocText doc, @Nullable String sseTerminator) {
        this.op = op;
        this.doc = doc;
        this.sseTerminator = sseTerminator;
    }

    private DecidedOperationView decided() {
        return (DecidedOperationView) Objects.requireNonNull(op.vendorExtensions.get("decided"), op.operationId);
    }

    /** Whether a decided value counts as set. */
    static boolean set(@Nullable Object value) {
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    @Nullable
    private static String text(@Nullable Object value) {
        return set(value) ? String.valueOf(value) : null;
    }

    private static List<Map<String, Object>> rows(@Nullable Object value) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (value instanceof List) {
            for (final Object item : (List<?>) value) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> row = (Map<String, Object>) item;
                rows.add(new HashMap<>(row));
            }
        }
        return rows;
    }

    private static <T extends Map<String, Object>> List<T> separated(List<T> rows) {
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).put("separator", i + 1 < rows.size() ? ", " : "");
        }
        return rows;
    }

    private boolean isStream() {
        return set(decided().opStreamOnly());
    }

    private boolean isUrlPaged() {
        return set(decided().pagingUrlPaged());
    }

    @Nullable
    private String returned() {
        return text(decided().opReturns());
    }

    private Map<?, ?> decisions() {
        final Object decorators = op.vendorExtensions.get("op");
        return decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
    }

    /** One item when the call options include the request content type. */
    public List<Boolean> contentTypeOptions() {
        return OptionalBlock.when(set(op.vendorExtensions.get("hasMultipleConsumes")));
    }

    /** One item when the call options include the options of every stream. */
    public List<Boolean> streamOptions() {
        return OptionalBlock.when(set(decisions().get("streamOnly")));
    }

    /** One item when the call options include the reconnection options of an event stream. */
    public List<Boolean> reconnectionOptions() {
        return OptionalBlock.when(set(decisions().get("streamOnly")) && set(decisions().get("streamsSse")));
    }

    /** The type each item of the stream is decoded as, when the stream is typed. */
    public List<String> typedDecoders() {
        return OptionalBlock.of(set(decisions().get("streamTyped"))
                ? Objects.toString(decisions().get("streamItem"), "") : null);
    }

    /** One item when the items of the stream are delivered as text. */
    public List<Boolean> textDecoders() {
        return OptionalBlock.when(!set(decisions().get("streamTyped")));
    }

    /** One item when the transport returns the response as an unread stream. */
    public List<Boolean> streamedCalls() {
        return OptionalBlock.when(set(decisions().get("streamsBinary")));
    }

    /** One item when the transport returns the response read into memory. */
    public List<Boolean> bufferedCalls() {
        return OptionalBlock.when(!set(decisions().get("streamsBinary")));
    }

    /** One item when the success body is decoded by the status that arrived. */
    public List<Boolean> statusDecoding() {
        return OptionalBlock.when(set(decisions().get("hasMultiple2xx")));
    }

    /** One item when the success body has one schema. */
    public List<Boolean> plainDecoding() {
        return OptionalBlock.when(!set(decisions().get("hasMultiple2xx")));
    }

    private Map<?, ?> pagination() {
        final Object pagination = decisions().get("pagination");
        return pagination instanceof Map ? (Map<?, ?>) pagination : Map.of();
    }

    /** The body type and the property that says whether another page exists, when the page has one. */
    public List<Map<String, String>> pageFlags() {
        return set(pagination().get("hasHasMore"))
                ? List.of(Map.of("type", Objects.toString(op.returnType, ""),
                        "property", Objects.toString(pagination().get("hasMorePropertyName"), "")))
                : List.of();
    }

    /** One item when a page does not say whether another page exists. */
    public List<Boolean> unflaggedPages() {
        return OptionalBlock.when(!set(pagination().get("hasHasMore")));
    }

    /** One item when the operation returns a value. */
    public List<Boolean> valueResults() {
        return OptionalBlock.when(op.returnType != null);
    }

    /** One item when the operation returns only an error. */
    public List<Boolean> voidResults() {
        return OptionalBlock.when(op.returnType == null);
    }

    /** The name of the stream method, when the operation only streams. */
    public List<String> streamMethods() {
        return OptionalBlock.of(set(decisions().get("streamOnly"))
                ? Objects.toString(decisions().get("streamMethodName"), "") : null);
    }

    /** One item when the operation has the plain method and its WithHTTPInfo variant. */
    public List<Boolean> plainMethods() {
        return OptionalBlock.when(!set(decisions().get("streamOnly")));
    }

    /** The OAuth scopes of the operation, when its security requirement names some. */
    public List<String> scopes() {
        return OptionalBlock.of(set(decisions().get("hasScopeSummary"))
                ? Objects.toString(decisions().get("scopeSummary"), "") : null);
    }

    /** One item when the security requirement of the operation names no scope. */
    public List<Boolean> scopeless() {
        return OptionalBlock.when(!set(decisions().get("hasScopeSummary")));
    }

    private List<Map<?, ?>> signature() {
        final List<Map<?, ?>> arguments = new ArrayList<>();
        final Object declared = decisions().get("signatureArgs");
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            arguments.add((Map<?, ?>) item);
        }
        return arguments;
    }

    private boolean modelBody() {
        return op.bodyParam != null && op.bodyParam.isModel;
    }

    /** One item when a usage snippet of the operation imports the models. */
    public List<Boolean> snippetModelImports() {
        return OptionalBlock.when(modelBody());
    }

    /** One item when a usage snippet of the operation imports the options structs. */
    public List<Boolean> snippetOptionsImports() {
        return OptionalBlock.when(signature().stream().anyMatch(arg -> "options".equals(arg.get("kind"))));
    }

    /**
     * The parameters a usage snippet declares for the operation, as a caller outside the SDK writes
     * their types; each row holds the list its kind of parameter is printed from.
     */
    public List<Map<String, Object>> snippetParameters() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Map<?, ?> arg : signature()) {
            final String kind = String.valueOf(arg.get("kind"));
            final Map<String, Object> named = Map.of(
                    "name", Objects.toString(arg.get("paramName"), ""),
                    "type", Objects.toString(arg.get("dataType"), ""),
                    "pointers", OptionalBlock.when(Boolean.TRUE.equals(arg.get("nullable"))),
                    "modelPrefixes", OptionalBlock.when(modelBody()));
            final Map<String, Object> row = new HashMap<>();
            row.put("paths", "path".equals(kind) ? List.of(named) : List.of());
            row.put("bodies", "body".equals(kind) ? List.of(named) : List.of());
            row.put("options", "options".equals(kind) ? List.of(named) : List.of());
            row.put("servers", List.of("path", "body", "options").contains(kind) ? List.of() : List.of(named));
            rows.add(row);
        }
        return rows;
    }

    private boolean byValue() {
        return Boolean.TRUE.equals(op.vendorExtensions.get("returnByValue"));
    }

    /** The return type, when the method returns a pointer to it. */
    public List<String> pointerReturns() {
        return OptionalBlock.of(byValue() ? null : op.returnType);
    }

    /** The return type, when the method returns it by value. */
    public List<String> valueReturns() {
        return OptionalBlock.of(byValue() ? op.returnType : null);
    }

    /** One item when the zero value the method returns with an error is the empty value of the type. */
    public List<Boolean> emptyZeros() {
        return OptionalBlock.when(byValue());
    }

    /** One item when the zero value the method returns with an error is nil. */
    public List<Boolean> nilZeros() {
        return OptionalBlock.when(!byValue());
    }

    private boolean unauthenticated() {
        return !op.hasAuthMethods && set(decisions().get("securityNone"));
    }

    /** One item when the operation is declared to take no authentication. */
    public List<Boolean> noAuth() {
        return OptionalBlock.when(unauthenticated());
    }

    /** One item when the operation takes the authentication of the client. */
    public List<Boolean> clientAuth() {
        return OptionalBlock.when(!unauthenticated());
    }

    /** One item when the caller chooses the content type of the request. */
    public List<Boolean> chosenContentTypes() {
        return OptionalBlock.when(set(op.vendorExtensions.get("hasMultipleConsumes")));
    }

    /** The content type of the request, when the operation fixes it. */
    public List<String> fixedContentTypes() {
        return set(op.vendorExtensions.get("hasMultipleConsumes")) ? List.of()
                : List.of(Objects.toString(decisions().get("effectiveConsumes"), ""));
    }

    /** One item when the operation has no summary to describe its paging method with. */
    public List<Boolean> unsummarised() {
        return OptionalBlock.when(text(op.summary) == null);
    }

    /** One item when the operation only streams. */
    public List<Boolean> streaming() {
        return OptionalBlock.when(isStream());
    }

    /** One item when the operation is an ordinary call. */
    public List<Boolean> unary() {
        return OptionalBlock.when(!isStream());
    }

    /** One item when the operation has a method that pages through it. */
    public List<Boolean> pagesMethods() {
        return OptionalBlock.when(set(decided().opHasPagesMethod()));
    }

    /** One item when the operation is deprecated. */
    public List<Boolean> deprecations() {
        return OptionalBlock.when(decided().opDeprecated());
    }

    /** One item when the response is an unread byte stream. */
    public List<Boolean> binaryStreams() {
        return OptionalBlock.when(set(decided().opStreamsBinary()));
    }

    /** One item when the operation streams server-sent events. */
    public List<Boolean> sseStreams() {
        return OptionalBlock.when(set(decided().opStreamsSse()));
    }

    /** One item when the operation streams JSON lines. */
    public List<Boolean> jsonLinesStreams() {
        return OptionalBlock.when(set(decided().opStreamsJsonLines()));
    }

    /** The data value that ends the event stream, when one is configured. */
    public List<String> sseTerminators() {
        return OptionalBlock.of(sseTerminator);
    }

    /** One item when no data value ends the event stream. */
    public List<Boolean> sseUnterminated() {
        return OptionalBlock.when(sseTerminator == null);
    }

    /** The summary of the operation, when it has one. */
    public List<String> summaries() {
        return OptionalBlock.of(text(op.summary));
    }

    /** The notes of the operation as a comment, when it has them. */
    public List<String> notesComments() {
        final String notes = text(op.notes);
        return OptionalBlock.of(notes == null ? null : doc.comment(notes));
    }

    /** One item when the operation declares scopes to mention. */
    public List<Boolean> scopeNotes() {
        return OptionalBlock.when(set(decided().opHasScopeSummary()));
    }

    /** The summaries of the responses, each as a comment. */
    public List<String> responseSummaryComments() {
        final List<String> comments = new ArrayList<>();
        final Object summaries = decided().opResponseSummaries();
        if (summaries instanceof List) {
            for (final Object summary : (List<?>) summaries) {
                comments.add(doc.comment(String.valueOf(summary)));
            }
        }
        return comments;
    }

    /** The external documentation of the operation, when it declares some. */
    public List<Map<String, Object>> externalDocs() {
        return externalDocs(op.externalDocs, doc);
    }

    static List<Map<String, Object>> externalDocs(@Nullable ExternalDocumentation docs, DocText doc) {
        if (docs == null) {
            return List.of();
        }
        final Map<String, Object> row = new HashMap<>();
        row.put("url", Objects.toString(docs.getUrl(), ""));
        row.put("line", doc.line(Objects.toString(docs.getDescription(), "")));
        return List.of(row);
    }

    private List<Map<String, Object>> parameterDocs(List<CodegenParameter> parameters) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final CodegenParameter p : parameters) {
            final String description = text(p.description);
            if (description != null) {
                rows.add(Map.of("paramName", p.paramName, "line", doc.line(description)));
            }
        }
        return rows;
    }

    /** The described path parameters, then the described body, each with its one-line description. */
    public List<Map<String, Object>> argumentDocs() {
        final List<CodegenParameter> parameters = new ArrayList<>(op.pathParams);
        final Object body = decided().opBodyParameter();
        if (body instanceof CodegenParameter) {
            parameters.add((CodegenParameter) body);
        }
        return parameterDocs(parameters);
    }

    private boolean takesOptions() {
        for (final Map<String, Object> slot : rows(decided().opSignatureArgs())) {
            if (((DecidedArgumentSlot) Objects.requireNonNull(slot.get("decidedSlot"))).slotOptions()) {
                return true;
            }
        }
        return false;
    }

    /** One item when the signature takes options that hold parameters. */
    public List<Boolean> optionsDocs() {
        return OptionalBlock.when(takesOptions() && set(decided().opHasOptionsParam()));
    }

    /** One item when the signature takes options that hold no parameters. */
    public List<Boolean> emptyOptionsDocs() {
        return OptionalBlock.when(takesOptions() && !set(decided().opHasOptionsParam()));
    }

    /** One item when the operation has examples of its own. */
    public List<Boolean> exampleSeparators() {
        return OptionalBlock.when(set(decided().opHasOperationExamples()));
    }

    /** The examples of the operation, each with its description as a comment when it has one. */
    public List<Map<String, Object>> examples() {
        final List<Map<String, Object>> examples = rows(decided().opOperationExamples());
        for (final Map<String, Object> example : examples) {
            example.put("descriptionComments", OptionalBlock.of(set(example.get("hasDescription"))
                    ? doc.comment(Objects.toString(example.get("description"), "")) : null));
        }
        return examples;
    }

    /** One item when the operation exposes vendor extensions. */
    public List<Boolean> extensionSeparators() {
        return OptionalBlock.when(set(decided().opHasExposedExtensions()));
    }

    /** One item when the operation declares error responses. */
    public List<Boolean> errorSections() {
        return OptionalBlock.when(set(decided().opHasErrorResponses()));
    }

    /** The declared error responses, each in the list that matches whether it has a body schema. */
    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> responses = rows(decided().opErrorResponses());
        for (final Map<String, Object> response : responses) {
            final boolean schema = set(response.get("hasSchema"));
            response.put("schemaErrors", OptionalBlock.when(schema));
            response.put("statusErrors", OptionalBlock.when(!schema));
        }
        return responses;
    }

    /** One item when some error responses decode into a schema. */
    public List<Boolean> errorFactories() {
        return OptionalBlock.when(set(decided().opHasErrorSchemaResponses()));
    }

    /** The media types the operation accepts, each with the separator that follows it. */
    public List<Map<String, Object>> accepts() {
        final List<Map<String, Object>> accepts = new ArrayList<>();
        if (op.produces != null) {
            for (final Map<String, String> produced : op.produces) {
                accepts.add(new HashMap<>(Map.of("mediaType", produced.get("mediaType"))));
            }
        }
        return separated(accepts);
    }

    /** The security schemes of the operation, each with the separator that follows it. */
    public List<Map<String, Object>> schemes() {
        final List<Map<String, Object>> schemes = new ArrayList<>();
        if (op.authMethods != null) {
            op.authMethods.forEach(scheme -> schemes.add(new HashMap<>(Map.of("name", scheme.name))));
        }
        return separated(schemes);
    }

    /** The alternative groups of security schemes, each scheme with the separator that follows it. */
    public List<Map<String, Object>> schemeGroups() {
        final List<Map<String, Object>> groups = rows(decided().opSecurityAlternatives());
        for (final Map<String, Object> group : groups) {
            group.put("schemeIds", separated(rows(group.get("schemeIds"))));
        }
        return groups;
    }

    /** The type the operation returns, when it returns one. */
    public List<String> returning() {
        return OptionalBlock.of(returned());
    }

    /** One item when the operation returns nothing. */
    public List<Boolean> returningNothing() {
        return OptionalBlock.when(returned() == null);
    }

    /** The type whose zero value needs a variable, when the result is returned by value. */
    public List<String> emptyValues() {
        return OptionalBlock.of(Boolean.TRUE.equals(op.vendorExtensions.get("returnByValue")) ? op.returnType : null);
    }

    /** The type that is decoded from the response body, when the body is buffered and decoded. */
    public List<String> decodedResults() {
        return OptionalBlock.of(set(decided().opStreamsBinary()) ? null : returned());
    }

    /** One item when the body is buffered and the operation returns nothing. */
    public List<Boolean> emptyResults() {
        return OptionalBlock.when(!set(decided().opStreamsBinary()) && returned() == null);
    }

    /** One item when the request is sent by the method that fetches one page of a URL-paged list. */
    public List<Boolean> urlPaged() {
        return OptionalBlock.when(isUrlPaged());
    }

    /** One item when the request is sent by the WithHTTPInfo method itself. */
    public List<Boolean> directlySent() {
        return OptionalBlock.when(!isUrlPaged());
    }

    /** One item when several success responses have different schemas. */
    public List<Boolean> successUnions() {
        return OptionalBlock.when(set(decided().opHasMultiple2xx()));
    }

    private List<Map<String, Object>> successResponses(boolean ranges) {
        final List<Map<String, Object>> responses = rows(decided().opSuccessResponses());
        responses.removeIf(response -> set(response.get("isRange")) != ranges);
        return responses;
    }

    /** The success responses declared for one status code. */
    public List<Map<String, Object>> exactSuccesses() {
        return successResponses(false);
    }

    /** The success responses declared for the whole 2xx range. */
    public List<Map<String, Object>> rangeSuccesses() {
        return successResponses(true);
    }

    /** One item when the operation takes a server override. */
    public List<Boolean> serverOverrides() {
        return OptionalBlock.when(op.servers != null && !op.servers.isEmpty());
    }

    /** One item when a required parameter is carried on the options. */
    public List<Boolean> requiredOptions() {
        return OptionalBlock.when(set(op.vendorExtensions.get("hasRequiredOptionsParam")));
    }

    private static Map<String, Object> guard(CodegenParameter p, boolean nullableText, boolean text,
            boolean file, boolean array) {
        final Map<String, Object> guard = new HashMap<>();
        guard.put("paramName", p.paramName);
        guard.put("field", p.nameInPascalCase);
        guard.put("nullableTexts", OptionalBlock.when(nullableText));
        guard.put("texts", OptionalBlock.when(text));
        guard.put("files", OptionalBlock.when(file));
        guard.put("arrays", OptionalBlock.when(array));
        return guard;
    }

    private static DecidedParameter decided(CodegenParameter p) {
        return (DecidedParameter) Objects.requireNonNull(p.vendorExtensions.get("decided"), p.paramName);
    }

    private static boolean emptyText(CodegenParameter p) {
        return p.required && set(decided(p).emptyTextGuard());
    }

    /** The checks that refuse a required parameter the caller left empty, in the order they run. */
    public List<Map<String, Object>> requiredGuards() {
        final List<Map<String, Object>> guards = new ArrayList<>();
        for (final CodegenParameter p : op.queryParams) {
            if (emptyText(p)) {
                final boolean nullable = decided(p).queryRequiredNullable();
                guards.add(guard(p, nullable, !nullable, false, false));
            }
        }
        for (final CodegenParameter p : op.headerParams) {
            if (emptyText(p)) {
                guards.add(guard(p, false, true, false, false));
            }
        }
        for (final CodegenParameter p : op.formParams) {
            if (emptyText(p)) {
                guards.add(guard(p, false, true, false, false));
            }
            if (p.required && !p.isString) {
                final boolean file = decided(p).paramFile();
                if (file || p.isArray) {
                    guards.add(guard(p, false, false, file, !file));
                }
            }
        }
        for (final CodegenParameter p : op.cookieParams) {
            if (emptyText(p)) {
                guards.add(guard(p, false, true, false, false));
            }
        }
        return guards;
    }

    /** One item when the operation has cookie parameters. */
    public List<Boolean> cookies() {
        return OptionalBlock.when(!op.cookieParams.isEmpty());
    }

    /** One item when the request body is a map of form fields. */
    public List<Boolean> formBodies() {
        return OptionalBlock.when(decided().opFormFields());
    }

    /** The name of the argument that is the request body, when one is (an ordered body is not, D287). */
    public List<String> argumentBodies() {
        return OptionalBlock.of(!decided().opFormFields() && !op.getHasFormParams() && op.bodyParam != null
                && !PositionalParts.isOrdered(op.bodyParam) ? op.bodyParam.paramName : null);
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Go expression of each leading
     * position's encoding and of the later positions'. Empty when the body is not ordered.
     */
    public List<Map<String, Object>> orderedTable() {
        if (!PositionalParts.isOrdered(op.bodyParam) || decided().opFormFields() || op.getHasFormParams()) {
            return List.of();
        }
        final List<Map<String, Object>> prefix = new ArrayList<>();
        for (Map<String, Object> described : PositionalParts.prefixOf(op.bodyParam)) {
            prefix.add(Map.of("lead", prefix.isEmpty() ? "" : ", ", "expr", partEncodingExpression(described)));
        }
        final List<Map<String, Object>> item = new ArrayList<>();
        final Map<String, Object> later = PositionalParts.itemOf(op.bodyParam);
        if (later != null) {
            item.add(Map.of("expr", partEncodingExpression(later)));
        }
        return List.of(Map.of("argName", op.bodyParam.paramName, "prefix", prefix, "item", item));
    }

    /** The partEncoding literal of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "" : escapeGoLiteral(contentType.toString());
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("{\"" + escapeGoLiteral(String.valueOf(header.get("name"))) + "\", \""
                        + escapeGoLiteral(String.valueOf(header.get("value"))) + "\"}");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", nested: " + nestedExpression(described.get(PositionalParts.NESTED));
        return "partEncoding{contentType: \"" + type + "\", headers: [][2]string{" + String.join(", ", pairs) + "}"
                + nested + "}";
    }

    /**
     * The Go expression of a described nested encoding (OpenAPI 3.2, #69): its named properties, its leading and
     * later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the nestedEncoding literal, or {@code "nil"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "nil";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("\"" + escapeGoLiteral(String.valueOf(entry.getKey())) + "\": "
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
        return "&nestedEncoding{named: map[string]partEncoding{" + String.join(", ", named) + "}, prefix: []partEncoding{"
                + String.join(", ", prefix) + "}, item: " + (item == null ? "nil" : "&" + partEncodingExpression(asStringMap(item)))
                + "}";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** Escapes a value for a double-quoted Go string literal. */
    private static String escapeGoLiteral(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** One item when the operation sends no body. */
    public List<Boolean> absentBodies() {
        return OptionalBlock.when(!decided().opFormFields() && !op.getHasFormParams() && op.bodyParam == null);
    }

    /** One item when the request body is sent as raw bytes. */
    public List<Boolean> rawBodies() {
        return OptionalBlock.when(!op.getHasFormParams() && op.bodyParam != null
                && decided(op.bodyParam).paramBinary());
    }

    /** One item when the caller chooses among several request content types. */
    public List<Boolean> contentTypeSelections() {
        return OptionalBlock.when(set(op.vendorExtensions.get("hasMultipleConsumes")));
    }

    /** The declared request media types, each with the separator that follows it. */
    public List<Map<String, Object>> consumes() {
        final List<Map<String, Object>> consumes = new ArrayList<>();
        if (op.consumes != null) {
            op.consumes.forEach(declared -> consumes.add(new HashMap<>(declared)));
        }
        return separated(consumes);
    }

    /** One item when a declared request media type is a range. */
    public List<Boolean> mediaRangeSelections() {
        return OptionalBlock.when(set(decided().opHasMediaRangeConsumes()));
    }

    /** One item when every declared request media type is concrete. */
    public List<Boolean> exactSelections() {
        return OptionalBlock.when(!set(decided().opHasMediaRangeConsumes()));
    }

    /** The prefixes of the declared media ranges, each with the separator that follows it. */
    public List<Map<String, Object>> mediaRangePrefixes() {
        return separated(rows(decided().opMediaRangePrefixes()));
    }

    /** One item when a form operation may be sent under a content type that is not multipart. */
    public List<Boolean> rawFileSelections() {
        return OptionalBlock.when(op.getHasFormParams());
    }

    private List<Boolean> paging(@Nullable Object kind) {
        return OptionalBlock.when(set(kind));
    }

    /** One item when the list is paged by a token. */
    public List<Boolean> tokenPaging() {
        return paging(decided().pagingToken());
    }

    /** One item when the list is paged by the id of the last item. */
    public List<Boolean> idPaging() {
        return paging(decided().pagingId());
    }

    /** One item when the list is paged by an offset. */
    public List<Boolean> offsetPaging() {
        return paging(decided().pagingOffset());
    }

    /** One item when the list is paged by a page number. */
    public List<Boolean> pagePaging() {
        return paging(decided().pagingPage());
    }

    /** One item when the list is paged by the Link header. */
    public List<Boolean> linkPaging() {
        return paging(decided().pagingLink());
    }

    /** One item when the list is paged by a URL in the body. */
    public List<Boolean> bodyPaging() {
        return paging(decided().pagingBody());
    }

    /** One item when the body of a Link-paged list is the items. */
    public List<Boolean> itemsFromBody() {
        return paging(decided().pagingItemsFromBody());
    }

    /** One item when the items of a Link-paged list are a property of the body. */
    public List<Boolean> itemsFromProperty() {
        return OptionalBlock.when(!set(decided().pagingItemsFromBody()));
    }
}
