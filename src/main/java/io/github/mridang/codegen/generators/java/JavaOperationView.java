package io.github.mridang.codegen.generators.java;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

/**
 * The lists the logicless Java templates of one operation loop over, read as {@code
 * vendorExtensions.javaOp}. Every decision about what the code and the documentation of an operation
 * print is made here; a list of no items or one item is an optional block. The answers are read when
 * the template is rendered.
 */
public final class JavaOperationView {

    /** The key the view is kept under in the vendor extensions. */
    static final String KEY = "javaOp";

    private final CodegenOperation operation;
    private final DocText docText;
    private final String sseTerminator;

    JavaOperationView(CodegenOperation operation, DocText docText, String sseTerminator) {
        this.operation = operation;
        this.docText = docText;
        this.sseTerminator = sseTerminator;
    }

    /**
     * Puts the view on the operation and on its servers, which carry vendor extensions of their own.
     *
     * @param operation the operation
     * @param docText how prose is written into a comment
     * @param sseTerminator the event that ends a stream of server-sent events, empty when none does
     */
    static void attach(CodegenOperation operation, DocText docText, String sseTerminator) {
        final JavaOperationView view = new JavaOperationView(operation, docText, sseTerminator);
        operation.vendorExtensions.put(KEY, view);
        operation.vendorExtensions.put(JavaRequestView.KEY, new JavaRequestView(operation));
        if (operation.servers != null) {
            operation.servers.forEach(server -> server.vendorExtensions.put(KEY, view));
        }
    }

    private DecidedCall call() {
        return (DecidedCall) Objects.requireNonNull(operation.vendorExtensions.get("decidedCall"));
    }

    private Map<?, ?> decorators() {
        final Object op = operation.vendorExtensions.get("op");
        return op instanceof Map ? (Map<?, ?>) op : Map.of();
    }

    static boolean truthy(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    private static boolean some(@Nullable List<?> list) {
        return list != null && !list.isEmpty();
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** The notes of the operation as documentation prose, when it has any. */
    public List<String> notes() {
        final DecidedOperationView view =
                (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
        return OptionalBlock.of(view.opNotesDoc());
    }

    /** The summaries of the declared responses as documentation prose. */
    public List<Object> responseSummaryDocs() {
        final DecidedOperationView view =
                (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
        final Object summaries = view.opResponseSummaryDocs();
        return summaries instanceof List ? new ArrayList<Object>((List<?>) summaries) : List.of();
    }

    /** One item when the documentation names the scopes the operation needs. */
    public List<Boolean> scopeNotes() {
        return when(truthy(decorators().get("hasScopeSummary")));
    }

    /** One item when the operation returns a value. */
    public List<Boolean> returning() {
        return when(call().callReturns());
    }

    /** One item when the operation returns nothing. */
    public List<Boolean> returningNothing() {
        return when(!call().callReturns());
    }

    /** One item when the operation is deprecated. */
    public List<Boolean> deprecated() {
        return when(operation.isDeprecated);
    }

    /** The external documentation of the operation, with its description escaped for Javadoc. */
    public List<Map<String, String>> externalDocumentation() {
        if (operation.externalDocs == null) {
            return List.of();
        }
        final String description = operation.externalDocs.getDescription();
        final String url = operation.externalDocs.getUrl();
        return List.of(Map.of(
                "url", url == null ? "" : url,
                "commentText",
                docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(description == null ? "" : description))));
    }

    /** The first server of the operation, when it declares servers of its own. */
    public List<CodegenServer> firstServers() {
        return some(operation.servers) ? OptionalBlock.of(operation.servers.get(0)) : List.of();
    }

    private boolean hasDeclaredOptions() {
        return some(operation.queryParams) || some(operation.headerParams)
                || some(operation.formParams) || some(operation.cookieParams);
    }

    /** One item when the operation declares a parameter that travels on the options object. */
    public List<Boolean> declaredOptions() {
        return when(hasDeclaredOptions());
    }

    /** One item when the options object exists only for the per-call settings. */
    public List<Boolean> settingsOptions() {
        return when(!hasDeclaredOptions() && truthy(decorators().get("optionsForEveryOperation")));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(String key) {
        final Object rows = decorators().get(key);
        return rows instanceof List ? (List<Map<String, Object>>) rows : List.of();
    }

    /** The examples of the operation; the first one opens a paragraph. */
    public List<Object> examples() {
        final List<Object> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("operationExamples")) {
            final Map<String, Object> item = new HashMap<>(row);
            item.put("openingExamples", when(out.isEmpty()));
            item.put("followingExamples", when(!out.isEmpty()));
            item.put("exampleDescriptions", when(truthy(row.get("hasDescription"))));
            out.add(item);
        }
        return out;
    }

    /** The exposed vendor extensions of the operation, escaped for Javadoc; the first opens a paragraph. */
    public List<Object> extensions() {
        final List<Object> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("exposedExtensions")) {
            final Map<String, Object> item = new HashMap<>();
            item.put("openingExtensions", when(out.isEmpty()));
            item.put("followingExtensions", when(!out.isEmpty()));
            item.put("name", docText.comment(Objects.toString(row.get("name"), "")));
            item.put("value", docText.comment(Objects.toString(row.get("value"), "")));
            out.add(item);
        }
        return out;
    }

    /** The path parameters as the documentation lists them. */
    public List<DocumentedParameter> pathParameterDocs() {
        final List<DocumentedParameter> out = new ArrayList<>();
        if (operation.pathParams != null) {
            operation.pathParams.forEach(p -> out.add(new DocumentedParameter(p)));
        }
        return out;
    }

    /** The request body as the documentation lists it, when there is one. */
    public List<DocumentedParameter> bodyParameterDocs() {
        return operation.bodyParam == null ? List.of() : List.of(new DocumentedParameter(operation.bodyParam));
    }


    private boolean selectsContentType() {
        return truthy(call().callContentTypeChoice());
    }

    private boolean paging(String flag) {
        final Object paged = decorators().get("pagination");
        return paged instanceof Map && truthy(((Map<?, ?>) paged).get(flag));
    }

    private List<Led> led(String key) {
        final List<Led> out = new ArrayList<>();
        for (final Object entry : rows(key)) {
            out.add(new Led((Map<?, ?>) entry, out.isEmpty() ? "" : ", "));
        }
        return out;
    }

    /** The arguments of the full signature. */
    public List<Led> signature() {
        return led("signatureArgs");
    }

    /** The arguments of the signature without the server selector. */
    public List<Led> signatureNoServer() {
        return led("signatureArgsNoServer");
    }

    /** The arguments of the signature without the server selector and the options object. */
    public List<Led> signatureNoServerNoOptions() {
        return led("signatureArgsNoServerNoOptions");
    }

    /** The arguments that pass a null server to the full form. */
    public List<Led> nullServerArguments() {
        return led("callArgsNullServer");
    }

    /** The media types of the responses, each with the separator that goes before it. */
    public List<Map<String, Object>> responseTypes() {
        return separated(operation.produces);
    }

    /** The media types of the request, each with the separator that goes before it. */
    public List<Map<String, Object>> requestTypes() {
        return separated(operation.consumes);
    }

    private static List<Map<String, Object>> separated(@Nullable List<? extends Map<String, ?>> rows) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (rows != null) {
            for (final Map<String, ?> row : rows) {
                final Map<String, Object> item = new HashMap<>(row);
                item.put("lead", out.isEmpty() ? "" : ", ");
                out.add(item);
            }
        }
        return out;
    }

    /** The accepted scheme ids as string literal text, in order. */
    public List<Map<String, Object>> schemeOrder() {
        return schemeIds(decorators().get("securitySchemeOrder"));
    }

    private static List<Map<String, Object>> schemeIds(@Nullable Object ids) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (ids instanceof List) {
            for (final Object row : (List<?>) ids) {
                final Object id = ((Map<?, ?>) row).get("schemeId");
                out.add(Map.of("lead", out.isEmpty() ? "" : ", ",
                        "schemeId", BetterJavaCodegen.escapeForJavaString(Objects.toString(id, ""))));
            }
        }
        return out;
    }

    /** The accepted requirements, each with the scheme ids it needs as string literal text. */
    public List<Map<String, Object>> securityAlternatives() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("securityAlternatives")) {
            out.add(Map.of("lead", out.isEmpty() ? "" : ", ", "alternativeSchemes", schemeIds(row.get("schemeIds"))));
        }
        return out;
    }

    /** The prefixes of the declared media ranges. */
    public List<Map<String, Object>> mediaRangePrefixes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("mediaRangePrefixes")) {
            out.add(Map.of("lead", out.isEmpty() ? "" : ", ", "prefix", Objects.toString(row.get("prefix"), "")));
        }
        return out;
    }

    /** The operation id as the document wrote it, as string literal text. */
    public String specOperationIdLiteral() {
        return BetterJavaCodegen.escapeForJavaString(call().callSpecOperationId());
    }

    /** The path template as string literal text. */
    public String pathLiteral() {
        return BetterJavaCodegen.escapeForJavaString(operation.path);
    }

    /** One item when the only method of the operation is its stream method. */
    public List<Boolean> streamOnly() {
        return when(call().callStreamOnly());
    }

    /** One item when the operation has its ordinary methods. */
    public List<Boolean> ordinary() {
        return when(!call().callStreamOnly());
    }

    /** One item when the streamed items have a declared type. */
    public List<Boolean> streamTyped() {
        return when(call().callStreamTyped());
    }

    /** One item when the streamed items have no declared type. */
    public List<Boolean> streamUntyped() {
        return when(!call().callStreamTyped());
    }

    /** One item when the operation keeps the type of its decoded result. */
    public List<Boolean> resultTypeReferences() {
        return when(call().callReturns() && !call().callStreamsBinary() && !call().callStreamOnly());
    }

    /** One item when the operation streams server-sent events. */
    public List<Boolean> serverSentEvents() {
        return when(call().callStreamsSse());
    }

    /** One item when the operation streams something other than server-sent events. */
    public List<Boolean> jsonLines() {
        return when(!call().callStreamsSse());
    }

    /** The terminating event, when one is configured. */
    public List<String> terminators() {
        return OptionalBlock.of(sseTerminator.isEmpty() ? null : sseTerminator);
    }

    /** One item when no terminating event is configured. */
    public List<Boolean> noTerminator() {
        return when(sseTerminator.isEmpty());
    }

    /** One item when the request body is the form. */
    public List<Boolean> formBody() {
        return when(operation.getHasFormParams());
    }

    /** The request body parameter, when the operation sends it as it is. */
    public List<CodegenParameter> directBody() {
        return operation.getHasFormParams() || isOrdered() ? List.of() : OptionalBlock.of(operation.bodyParam);
    }

    /**
     * The ordered multipart body, when the operation sends one (D287): its argument name, the encodings of the
     * leading positions ({@code prefix}) and the encoding of the later ones ({@code item}, empty when none).
     */
    public List<Map<String, Object>> positionalBody() {
        if (!isOrdered()) {
            return List.of();
        }
        return List.of(Map.of("argName", operation.bodyParam.paramName, "prefix", positionalPrefix(),
                "item", positionalItem()));
    }

    /** The encodings of the leading positions, each as a Java expression with the separator before it. */
    public List<Map<String, Object>> positionalPrefix() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object prefix = operation.bodyParam == null || operation.bodyParam.vendorExtensions == null
                ? null : operation.bodyParam.vendorExtensions.get(PositionalParts.POSITIONAL_PREFIX);
        if (prefix instanceof List) {
            for (final Object entry : (List<?>) prefix) {
                final Map<String, Object> item = new HashMap<>();
                item.put("lead", out.isEmpty() ? "" : ", ");
                item.put("expr", partEncodingExpression(entry));
                out.add(item);
            }
        }
        return out;
    }

    /** One item holding the Java expression of the later positions' encoding, when the document declares one. */
    public List<Map<String, Object>> positionalItem() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object item = operation.bodyParam == null || operation.bodyParam.vendorExtensions == null
                ? null : operation.bodyParam.vendorExtensions.get(PositionalParts.POSITIONAL_ITEM);
        if (item != null) {
            out.add(Map.of("expr", partEncodingExpression(item)));
        }
        return out;
    }

    private boolean isOrdered() {
        return operation.bodyParam != null && operation.bodyParam.vendorExtensions != null
                && Boolean.TRUE.equals(operation.bodyParam.vendorExtensions.get(PositionalParts.POSITIONAL));
    }

    /**
     * The Java expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the {@code ValueSerializer.nestedEncoding} call, or {@code null} when the part declares none
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "null";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (final Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("java.util.Map.entry(\""
                        + BetterJavaCodegen.escapeForJavaString(String.valueOf(entry.getKey())) + "\", "
                        + partEncodingExpression(entry.getValue()) + ")");
            }
        }
        final List<String> prefix = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_PREFIX) instanceof List) {
            for (final Object position : (List<?>) described.get(PositionalParts.NESTED_PREFIX)) {
                prefix.add(partEncodingExpression(position));
            }
        }
        final Object item = described.get(PositionalParts.NESTED_ITEM);
        return "ValueSerializer.nestedEncoding(java.util.Map.ofEntries(" + String.join(", ", named) + "), "
                + "java.util.List.of(" + String.join(", ", prefix) + "), "
                + (item == null ? "null" : partEncodingExpression(item)) + ")";
    }

    /** The {@code ValueSerializer.partEncoding} call of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(@Nullable final Object described) {
        final Map<?, ?> part = described instanceof Map ? (Map<?, ?>) described : Map.of();
        final Object contentType = part.get("contentType");
        final String type = contentType == null ? "null"
                : "\"" + BetterJavaCodegen.escapeForJavaString(Objects.toString(contentType, "")) + "\"";
        final List<String> entries = new ArrayList<>();
        if (part.get("headers") instanceof List) {
            for (final Object row : (List<?>) part.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                entries.add("java.util.Map.entry(\""
                        + BetterJavaCodegen.escapeForJavaString(Objects.toString(header.get("name"), ""))
                        + "\", \""
                        + BetterJavaCodegen.escapeForJavaString(Objects.toString(header.get("value"), ""))
                        + "\")");
            }
        }
        final String nested = part.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(part.get(PositionalParts.NESTED));
        return "ValueSerializer.partEncoding(" + type + ", java.util.List.of(" + String.join(", ", entries) + ")"
                + nested + ")";
    }

    /** One item when the operation sends no body. */
    public List<Boolean> noBody() {
        return when(!operation.getHasFormParams() && operation.bodyParam == null);
    }

    /** One item when the caller chooses the request content type. */
    public List<Boolean> selectableContentType() {
        return when(selectsContentType());
    }

    /** One item when the request content type is fixed. */
    public List<Boolean> fixedContentType() {
        return when(!selectsContentType());
    }

    /** One item when the chosen content type is checked against media ranges. */
    public List<Boolean> mediaRangeCheck() {
        return when(selectsContentType() && call().callMediaRanges());
    }

    /** One item when the chosen content type is checked against the declared types alone. */
    public List<Boolean> exactContentTypeCheck() {
        return when(selectsContentType() && !call().callMediaRanges());
    }

    /** One item when the operation is called without credentials. */
    public List<Boolean> anonymousAuth() {
        return when(call().callAnonymous());
    }

    /** One item when a requirement of the operation needs several schemes at once. */
    public List<Boolean> requirementAuth() {
        return when(!call().callAnonymous() && call().callNamesSchemes() && call().callCombinesSchemes());
    }

    /** One item when the operation accepts single schemes in order. */
    public List<Boolean> schemeAuth() {
        return when(!call().callAnonymous() && call().callNamesSchemes() && !call().callCombinesSchemes());
    }

    /** One item when the operation names no scheme and is not anonymous. */
    public List<Boolean> defaultAuth() {
        return when(!call().callAnonymous() && !call().callNamesSchemes());
    }

    /** One item when the call takes per-call settings. */
    public List<Boolean> settings() {
        return when(call().callPassesSettings());
    }

    /** One item when the call takes no per-call settings. */
    public List<Boolean> noSettings() {
        return when(!call().callPassesSettings());
    }

    /** One item when the options object may be left out. */
    public List<Boolean> optionalOptions() {
        return when(call().callOptionsOptional());
    }

    /** One item when the options object must be given. */
    public List<Boolean> mandatoryOptions() {
        return when(!call().callOptionsOptional() && call().callOptionsRequired());
    }

    /** One item when the operation gets the overload without its optional body. */
    public List<Boolean> optionalBodyOnly() {
        return when(truthy(operation.vendorExtensions.get("hasOptionalBodyOnly")));
    }

    /** One item when a declared error response has a class of its own. */
    public List<Boolean> typedErrors() {
        return when(call().callTypedErrors());
    }

    /** One item when no declared error response has a class of its own. */
    public List<Boolean> untypedErrors() {
        return when(!call().callTypedErrors());
    }

    /** The error responses with a class of their own, each with the separator that follows it. */
    public List<Map<String, Object>> errorFactories() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("errorSchemaResponses")) {
            final Map<String, Object> item = new HashMap<>(row);
            item.put("trail", truthy(row.get("isLast")) ? "" : ",");
            out.add(item);
        }
        return out;
    }

    /** One item when the answer is a byte stream. */
    public List<Boolean> binary() {
        return when(call().callStreamsBinary());
    }

    /** One item when the answer is decoded. */
    public List<Boolean> decoded() {
        return when(!call().callStreamsBinary());
    }

    /** One item when the answer is decoded as the kept result type. */
    public List<Boolean> decodedValue() {
        return when(!call().callStreamsBinary() && call().callReturns());
    }

    /** One item when the answer is decoded and holds nothing. */
    public List<Boolean> decodedNothing() {
        return when(!call().callStreamsBinary() && !call().callReturns());
    }

    /** One item when several success responses declare their own schema. */
    public List<Boolean> multipleSuccesses() {
        return when(call().callMultipleSuccesses());
    }

    /** One item when a decoded answer picks its schema by status. */
    public List<Boolean> statusDecoder() {
        return when(!call().callStreamsBinary() && call().callMultipleSuccesses());
    }

    /** One item when a decoded answer has one schema. */
    public List<Boolean> noStatusDecoder() {
        return when(!call().callStreamsBinary() && !call().callMultipleSuccesses());
    }

    /** The success responses, each under the kind of branch that decodes it. */
    public List<Map<String, Object>> successBranches() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("successResponses")) {
            final String kind = truthy(row.get("isLast")) ? "lastBranch"
                    : truthy(row.get("isRange")) ? "rangeBranch" : "statusBranch";
            out.add(Map.of(kind, List.of(row)));
        }
        return out;
    }

    /** One item when the operation gets a paged method. */
    public List<Boolean> paged() {
        return when(call().callPaged());
    }

    /** One item when the next page is a URL the answer names. */
    public List<Boolean> urlPaged() {
        return when(paging("isUrlPaged"));
    }

    /** One item when following a page URL clears the raw query of the options. */
    public List<Boolean> rawQueryReset() {
        return when(call().callOptionsOptional() || call().callOptionsRequired());
    }

    /** One item when the info method delegates to the method that takes a page URL. */
    public List<Boolean> urlPagedInfoMethod() {
        return when(!selectsContentType() && paging("isUrlPaged"));
    }

    /** One item when the info method sends the request itself. */
    public List<Boolean> plainInfoMethod() {
        return when(!selectsContentType() && !paging("isUrlPaged"));
    }

    /** One item for a list paged by a token. */
    public List<Boolean> tokenPaging() {
        return when(paging("isToken"));
    }

    /** One item for a list paged by the id of an item. */
    public List<Boolean> idPaging() {
        return when(paging("isId"));
    }

    /** One item for a list paged by offset that says whether more follows. */
    public List<Boolean> offsetPagingWithMore() {
        return when(paging("isOffset") && paging("hasHasMore"));
    }

    /** One item for a list paged by offset that ends only on an empty page. */
    public List<Boolean> offsetPagingWithoutMore() {
        return when(paging("isOffset") && !paging("hasHasMore"));
    }

    /** One item for a list paged by number that says whether more follows. */
    public List<Boolean> numberPagingWithMore() {
        return when(paging("isPage") && paging("hasHasMore"));
    }

    /** One item for a list paged by number that ends only on an empty page. */
    public List<Boolean> numberPagingWithoutMore() {
        return when(paging("isPage") && !paging("hasHasMore"));
    }

    /** One item for a list paged by the Link header. */
    public List<Boolean> linkPaging() {
        return when(paging("isLink"));
    }

    /** One item for a list paged by the Link header whose body is the items. */
    public List<Boolean> linkPagingOfBody() {
        return when(paging("isLink") && paging("itemsFromBody"));
    }

    /** One item for a list paged by the Link header whose items are a property. */
    public List<Boolean> linkPagingOfProperty() {
        return when(paging("isLink") && !paging("itemsFromBody"));
    }

    /** One item for a list paged by a URL in the body. */
    public List<Boolean> bodyPaging() {
        return when(paging("isBody"));
    }

    /** One item for a list paged by a URL in the body that is typed as a URI. */
    public List<Boolean> bodyPagingByUri() {
        return when(paging("isBody") && paging("nextUrlIsUri"));
    }

    /** One item for a list paged by a URL in the body that is typed as text. */
    public List<Boolean> bodyPagingByText() {
        return when(paging("isBody") && !paging("nextUrlIsUri"));
    }

    /** An argument with the separator that goes before it. */
    public static final class Led implements Mustache.CustomContext {
        private final Map<?, ?> values;
        private final String lead;

        Led(Map<?, ?> values, String lead) {
            this.values = values;
            this.lead = lead;
        }

        @Override
        @Nullable
        public Object get(String name) {
            switch (name) {
                case "lead":
                    return lead;
                case "serverQualifiers":
                    return OptionalBlock.when(truthy(values.get("isServer")));
                case "optionsArguments":
                    return OptionalBlock.when(truthy(values.get("isOptions")));
                default:
                    return values.get(name);
            }
        }
    }

    /** A parameter as its line of documentation reads it. */
    public static final class DocumentedParameter implements Mustache.CustomContext {
        private final CodegenParameter parameter;

        DocumentedParameter(CodegenParameter parameter) {
            this.parameter = parameter;
        }

        @Override
        @Nullable
        public Object get(String name) {
            switch (name) {
                case "paramName":
                    return parameter.paramName;
                case "vendorExtensions":
                    return parameter.vendorExtensions;
                case "deprecatedMarks":
                    return OptionalBlock.when(parameter.isDeprecated);
                default:
                    return null;
            }
        }
    }
}
