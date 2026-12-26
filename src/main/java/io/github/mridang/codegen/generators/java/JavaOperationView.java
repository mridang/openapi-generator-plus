package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.operation.OperationProse;
import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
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

    private static final java.util.regex.Pattern SNAKE_BOUNDARY =
            java.util.regex.Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");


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

    private DecidedOperationView call() {
        return (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
    }

    private Map<?, ?> decorators() {
        final Object op = operation.vendorExtensions.get("op");
        return op instanceof Map ? (Map<?, ?>) op : Map.of();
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

    /** The scopes note of the operation, as one line of documentation, when it names the scopes it needs. */
    public List<String> scopesNoteLines() {
        return OptionalBlock.isSet(decorators().get("hasScopeSummary"))
                ? List.of(Objects.toString(decorators().get("scopesNote"), ""))
                : List.of();
    }

    /** The return type as the {@code @return} tag names it, when the operation returns a value. */
    public List<String> returnTagTypes() {
        return OptionalBlock.of(returning() ? Objects.toString(operation.returnType, "") : null);
    }

    /** The result as the {@code @return} tag names it, when the operation returns a value. */
    public List<String> returnTagResults() {
        return OptionalBlock.of(returning() ? resultDoc() : null);
    }

    /** One item when the operation returns a value. */
    public boolean returning() {
        return call().callReturns();
    }

    /** The word that opens a call whose value is returned: {@code return }, or nothing when there is none. */
    public String returnKeyword() {
        return returning() ? "return " : "";
    }

    /** The text that opens a call wrapped in {@code requireBody}, when the operation returns a value. */
    public String requireBodyOpen() {
        return returning() ? "return requireBody(" : "";
    }

    /** The text that closes a call wrapped in {@code requireBody}, naming the operation, or nothing. */
    public String requireBodyClose() {
        return returning() ? ", \"" + operation.operationId + "\")" : "";
    }

    /** The method that runs a call answering with server-sent events or with JSON lines. */
    public String sseInvokerName() {
        return call().callStreamsSse() ? "invokeForSse" : "invokeForJsonLines";
    }

    /** The method that runs a call answering with a binary stream or with a decoded result. */
    public String binaryInvokerName() {
        return call().callStreamsBinary() ? "invokeForStream" : "invokeForResult";
    }

    /** The result as the documentation names it: its type in code, or {@code no body} when there is none. */
    public String resultDoc() {
        return returning() ? "{@code " + operation.returnType + "}" : "no body";
    }

    /** The name of the variable that holds the ordered parts of the body, or empty when the body is not ordered. */
    public String orderedName() {
        final List<Map<String, Object>> ordered = positionalBody();
        return ordered.isEmpty()
                ? ""
                : Objects.toString(ordered.getFirst().get("argName"), "") + "Ordered";
    }

    /** The argument that passes the request body: the form, the ordered parts, the body parameter, or null. */
    public String bodyArgument() {
        final String positional = orderedName();
        final String direct = directBody().isEmpty()
                ? ""
                : Objects.toString(directBody().getFirst().paramName, "");
        return (operation.getHasFormParams() ? "formBody" : "")
                + positional
                + direct
                + (noBodyFlag() ? "null" : "");
    }

    /** The argument that passes the request content type: the caller's choice, or the fixed type in quotes. */
    public String contentTypeArgument() {
        return (selectableContentType() ? "effectiveRequestContentType" : "")
                + (fixedContentTypeFlag()
                        ? "\"" + Objects.toString(decorators().get("effectiveConsumes"), "") + "\""
                        : "");
    }

    /** The timeout argument of a call: the call's own timeout, or null when the client's setting applies. */
    public String timeoutArgument() {
        return call().callPassesSettings() ? "callTimeout" : "null";
    }

    /** The retry argument of a call: the call's own count, or null when the client's setting applies, or 0 when the document turns retries off. */
    public String maxRetriesArgument() {
        if (call().callPassesSettings()) {
            return "callMaxRetries";
        }
        return call().callNeverRetries() ? "0" : "null";
    }

    /** The retry count a call reads from its options, or 0 when the document turns its retries off. */
    public String maxRetriesValue() {
        if (call().callNeverRetries()) {
            return "0";
        }
        return call().callOptionsOptional() ? "options != null ? options.maxRetries() : null" : "options.maxRetries()";
    }

    /** The retry decision argument of a call: the caller's own, or null when the SDK's rule applies. */
    public String shouldRetryArgument() {
        return call().callPassesSettings() ? "callShouldRetry" : "null";
    }

    /** The raw query argument of a call: the call's own query, or null when the client's setting applies. */
    public String rawQueryArgument() {
        return call().callPassesSettings() ? "callRawQuery" : "null";
    }

    /** The raw body argument of a call: the call's own fields, or null when it has no options. */
    public String rawBodyArgument() {
        return call().callPassesSettings() ? "callRawBody" : "null";
    }

    /** The argument that names the default headers a call leaves out, or null when it has no options. */
    public String omitHeadersArgument() {
        return call().callPassesSettings() ? "callOmitHeaders" : "null";
    }

    /** The argument that passes the URL a call is sent to instead of its own, or null when it has no options. */
    public String requestUrlArgument() {
        return call().callPassesSettings() ? "callRequestUrl" : "null";
    }

    /** The name of the private method that checks the arguments of the operation and describes its call. */
    public String describedName() {
        final String name = Objects.toString(decorators().get("helperName"), "");
        return name.isEmpty() ? "" : name + "Described";
    }

    /** The parameter that chooses the request content type, in the methods that build, stream and describe the call. */
    public String contentTypeParameter() {
        return selectsContentType() ? ", @Nullable String requestContentType" : "";
    }

    /** The expression that describes the call from the arguments of a method, the chosen content type included. */
    public String describedCall() {
        return described(", requestContentType");
    }

    /** The expression that describes the call of a stream method, which leaves the content type at its default. */
    public String describedStreamCall() {
        return described(", null");
    }

    /**
     * The last parameter of the method that builds the request: the stream settings of a stream
     * operation, or the chosen content type of an operation that offers a choice.
     */
    public String requestParameter() {
        return call().callStreamOnly() ? ", @Nullable StreamOptions streamOptions" : contentTypeParameter();
    }

    /** The arguments that build the request: the described call and the stream settings, null when there are none. */
    public String buildArguments() {
        return call().callStreamOnly() ? describedStreamCall() + ", streamOptions" : describedCall() + ", null";
    }

    private String described(String chosenContentType) {
        return describedName() + "(" + signature().stream()
                .map(argument -> Objects.toString(argument.get("paramName"), ""))
                .collect(java.util.stream.Collectors.joining(", "))
                + (selectsContentType() ? chosenContentType : "") + ")";
    }

    /** The lambda result of a body-paged call that reads the next URL, null when the page has none. */
    public String nextUrlValue() {
        final Object paged = decorators().get("pagination");
        final String property = paged instanceof Map
                ? Objects.toString(((Map<?, ?>) paged).get("nextUrlPropertyName"), "")
                : "";
        return "page." + property + " == null ? null : page." + property + ".toString()";
    }

    /** The name of the item type of a call that streams typed items. */
    public String streamItemName() {
        return operation.operationId + "ItemType";
    }

    /** The item type argument of a call: the named item type when the call streams typed items, or null. */
    public String streamItemArgument() {
        return call().callStreamTyped() ? streamItemName() : "null";
    }

    /** The terminating event argument of a stream: its quoted literal, or null when none is configured. */
    public String terminatorArgument() {
        return sseTerminator.isEmpty() ? "null" : "\"" + sseTerminator + "\"";
    }

    /** The signature arguments before the page URL of a paged call, each followed by its comma and space. */
    public String pageLeadArguments() {
        return signature().stream()
                .map(argument -> Objects.toString(argument.get("paramName"), "") + ", ")
                .collect(java.util.stream.Collectors.joining());
    }

    /** The parameters before the page URL of a paged call, each as a type and name followed by a comma. */
    public String pageSignature() {
        final StringBuilder out = new StringBuilder();
        for (final Led argument : signature()) {
            final Object slot = argument.get("decidedSlot");
            final String nullable = slot instanceof DecidedArgumentSlot decidedArgumentSlot
                    ? Objects.toString(decidedArgumentSlot.slotText().get("nullableMark"), "")
                    : "";
            out.append(nullable)
                    .append(Objects.toString(argument.get("dataType"), ""))
                    .append(' ')
                    .append(Objects.toString(argument.get("paramName"), ""))
                    .append(", ");
        }
        return out.toString();
    }

    /** The name of the type reference a call decodes its result with. */
    public String resultTypeReferenceName() {
        return operation.operationId + "TypeRef";
    }

    /**
     * The argument that resolves the credential of a call: {@code NO_AUTH} for an anonymous call,
     * the resolved requirement or scheme credentials, {@code null} when the client's setting
     * applies, or nothing when no flag matches.
     */
    public String authArgument() {
        if (call().callAnonymous()) {
            return "NO_AUTH";
        }
        if (requirementAuthFlag()) {
            return "resolveRequirementAuth(" + scopedCallsText() + securityAlternativesText() + ")";
        }
        if (schemeAuthFlag()) {
            return "resolveSchemeAuth(" + scopedCallsText() + schemeOrderText() + ")";
        }
        return defaultAuth() ? "null" : "";
    }

    /** The scopes each scheme of the call is resolved for, as {@code java.util.Map.of} entries. */
    private String scopedCallsText() {
        final StringBuilder out = new StringBuilder();
        for (final Object call : listOf(decorators().get("scopedCalls"))) {
            out.append("java.util.Map.of(");
            for (final Object scheme : listOf(((Map<?, ?>) call).get("schemes"))) {
                final Map<?, ?> row = (Map<?, ?>) scheme;
                out.append('"').append(Objects.toString(row.get("schemeLiteral"), ""))
                        .append("\", java.util.List.of(");
                for (final Object scope : listOf(row.get("scopes"))) {
                    final Map<?, ?> item = (Map<?, ?>) scope;
                    out.append('"').append(Objects.toString(item.get("literal"), ""))
                            .append('"').append(Objects.toString(item.get("separator"), ""));
                }
                out.append(')').append(Objects.toString(row.get("separator"), ""));
            }
            out.append("), ");
        }
        return out.toString();
    }

    /** The alternatives of the call, each a {@code String[]} of the scheme ids it needs. */
    private String securityAlternativesText() {
        final StringBuilder out = new StringBuilder();
        for (final Map<String, Object> alternative : securityAlternatives()) {
            out.append(Objects.toString(alternative.get("lead"), "")).append("new String[] { ");
            for (final Object scheme : listOf(alternative.get("alternativeSchemes"))) {
                final Map<?, ?> row = (Map<?, ?>) scheme;
                out.append(Objects.toString(row.get("lead"), ""))
                        .append('"').append(Objects.toString(row.get("schemeId"), "")).append('"');
            }
            out.append(" }");
        }
        return out.toString();
    }

    /** The accepted scheme ids of the call as quoted literals, comma separated. */
    private String schemeOrderText() {
        final StringBuilder out = new StringBuilder();
        for (final Map<String, Object> scheme : schemeOrder()) {
            out.append(Objects.toString(scheme.get("lead"), ""))
                    .append('"').append(Objects.toString(scheme.get("schemeId"), "")).append('"');
        }
        return out.toString();
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(call(), operation, this);
    }

    /** The annotation line of a deprecated operation, or no item when it is not deprecated. */
    public List<String> deprecationLines() {
        return line(operation.isDeprecated, "@Deprecated");
    }

    /** The {@code @deprecated} documentation line of a deprecated operation, or no item when it is not. */
    public List<String> deprecatedDocLines() {
        return line(operation.isDeprecated, "@deprecated " + DecidedOperationView.of(operation).opDeprecationDoc());
    }

    /** One line of text when the condition holds, or no item. */
    private static List<String> line(boolean printed, String text) {
        return OptionalBlock.of(printed ? text : null);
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
        return some(operation.servers) ? OptionalBlock.of(operation.servers.getFirst()) : List.of();
    }

    private boolean hasDeclaredOptions() {
        return some(operation.queryParams) || some(operation.headerParams)
                || some(operation.formParams) || some(operation.cookieParams);
    }

    /** One item when the operation declares a parameter that travels on the options object. */
    public boolean declaredOptions() {
        return hasDeclaredOptions();
    }

    /** One item when the options object exists only for the per-call settings. */
    public boolean settingsOptions() {
        return !hasDeclaredOptions() && OptionalBlock.isSet(decorators().get("optionsForEveryOperation"));
    }

    /** The description of the server parameter. */
    public String serverDoc() {
        return OperationProse.server("{@code null}");
    }

    /** The description of the options parameter when the operation declares parameters that travel on it. */
    public String declaredOptionsDoc() {
        return OperationProse.options(true);
    }

    /** The description of the options parameter when it carries only the per-call settings. */
    public String settingsOptionsDoc() {
        return OperationProse.options(false);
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
            item.put("exampleDescriptions", when(OptionalBlock.isSet(row.get("hasDescription"))));
            out.add(item);
        }
        return out;
    }

    /** The name of the constant that holds the metadata of the operation (D1140). */
    public String metadataName() {
        return SNAKE_BOUNDARY.matcher(operation.operationId).replaceAll("_").toUpperCase(java.util.Locale.ROOT)
                + "_METADATA";
    }

    /** The metadata block of the documentation, escaped for Javadoc; the first line opens a paragraph. */
    public List<String> metadataDocLines() {
        final List<String> out = new ArrayList<>();
        final Object lines = decorators().get("metadataDocLines");
        for (final Object line : lines instanceof List ? (List<?>) lines : List.of()) {
            out.add((out.isEmpty() ? "<p>" : "<br>") + docText.comment(Objects.toString(line)));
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
        return OptionalBlock.isSet(call().callContentTypeChoice());
    }

    private boolean paging(String flag) {
        final Object paged = decorators().get("pagination");
        return paged instanceof Map && OptionalBlock.isSet(((Map<?, ?>) paged).get(flag));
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
    List<Map<String, Object>> schemeOrder() {
        return schemeIds(decorators().get("securitySchemeOrder"));
    }

    private static List<Map<String, Object>> schemeIds(@Nullable Object ids) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (ids instanceof List) {
            for (final Object row : (List<?>) ids) {
                final Object id = ((Map<?, ?>) row).get("schemeId");
                out.add(Map.of("lead", out.isEmpty() ? "" : ", ",
                        "schemeId", JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(id, ""))));
            }
        }
        return out;
    }

    /** The accepted requirements, each with the scheme ids it needs as string literal text. */
    List<Map<String, Object>> securityAlternatives() {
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

    /** One item when the operation keeps the type of its decoded result. */
    public boolean resultTypeReferences() {
        return call().callReturns() && !call().callStreamsBinary() && !call().callStreamOnly();
    }

    /** The request body parameter, when the operation sends it as it is. */
    List<CodegenParameter> directBody() {
        return operation.getHasFormParams() || isOrdered() ? List.of() : OptionalBlock.of(operation.bodyParam);
    }

    /**
     * The ordered multipart body, when the operation sends one (D287): its argument name, the Java expressions of
     * the leading positions' encodings joined with commas ({@code prefixText}) and of the later positions'
     * encoding ({@code itemText}, {@code null} when none).
     */
    public List<Map<String, Object>> positionalBody() {
        if (!isOrdered()) {
            return List.of();
        }
        return List.of(PositionalParts.orderedRow(operation.bodyParam,
                described -> partEncodingExpression(described), "", "null"));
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
                        + JavaModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\", "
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
                : "\"" + JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(contentType, "")) + "\"";
        final List<String> entries = new ArrayList<>();
        if (part.get("headers") instanceof List) {
            for (final Object row : (List<?>) part.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                entries.add("java.util.Map.entry(\""
                        + JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(header.get("name"), ""))
                        + "\", \""
                        + JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(header.get("value"), ""))
                        + "\")");
            }
        }
        final String nested = part.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(part.get(PositionalParts.NESTED));
        return "ValueSerializer.partEncoding(" + type + ", java.util.List.of(" + String.join(", ", entries) + ")"
                + nested + ")";
    }

    /** One item when the operation sends no body. */
    public boolean noBodyFlag() {
        return !operation.getHasFormParams() && operation.bodyParam == null;
    }

    /** One item when the caller chooses the request content type. */
    public boolean selectableContentType() {
        return selectsContentType();
    }

    /** One item when the request content type is fixed. */
    public boolean fixedContentTypeFlag() {
        return !selectsContentType();
    }

    /** One item when the chosen content type is checked against media ranges. */
    public boolean mediaRangeCheck() {
        return selectsContentType() && call().callMediaRanges();
    }

    /** The check that the chosen content type is one of the declared types, when it is checked against them alone. */
    public List<String> exactContentTypeCheckLines() {
        return line(selectsContentType() && !call().callMediaRanges(),
                "if (!declaredContentTypes.contains(requestContentType)) {");
    }

    /** One item when a requirement of the operation needs several schemes at once. */
    public boolean requirementAuthFlag() {
        return !call().callAnonymous() && call().callNamesSchemes() && call().callCombinesSchemes();
    }

    /** One item when the operation accepts single schemes in order. */
    public boolean schemeAuthFlag() {
        return !call().callAnonymous() && call().callNamesSchemes() && !call().callCombinesSchemes();
    }

    /** One item when the operation names no scheme and is not anonymous. */
    public boolean defaultAuth() {
        return !call().callAnonymous() && !call().callNamesSchemes();
    }

    /** One item when the options object must be given. */
    public boolean mandatoryOptions() {
        return !call().callOptionsOptional() && call().callOptionsRequired();
    }

    /** One item when the operation gets the overload without its optional body. */
    public boolean optionalBodyOnly() {
        return OptionalBlock.isSet(operation.vendorExtensions.get("hasOptionalBodyOnly"));
    }

    /** The error responses with a class of their own, each with the separator that follows it. */
    public List<Map<String, Object>> errorFactories() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("errorBuilders")) {
            final Map<String, Object> item = new HashMap<>(row);
            // A static method of a subclass with the same signature would hide the one of ApiException.
            item.put("builderMethod", OptionalBlock.isSet(row.get("hasSchema")) ? "schemaFactory" : "describedFactory");
            item.put("trail", OptionalBlock.isSet(row.get("isLast")) ? "" : ",");
            out.add(item);
        }
        return out;
    }

    /** The argument that passes the result type: the kept type of a decoded value, or null when it holds nothing. */
    private String resultTypeArgument() {
        return call().callReturns() ? resultTypeReferenceName() : "null";
    }

    /** The argument that passes the decoder: the one that picks its schema by status, or null for one schema. */
    private String successDecoderArgument() {
        return call().callMultipleSuccesses() ? "successDecoder" : "null";
    }

    /** The result type argument, when a decoded answer passes it; a binary stream passes neither argument. */
    public List<String> resultTypeLines() {
        return OptionalBlock.of(call().callStreamsBinary() ? null : resultTypeArgument());
    }

    /** The decoder argument, when a decoded answer passes it; a binary stream passes neither argument. */
    public List<String> decoderLines() {
        return OptionalBlock.of(call().callStreamsBinary() ? null : successDecoderArgument());
    }

    /** The success responses, each under the kind of branch that decodes it. */
    public List<Map<String, Object>> successBranches() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("successResponses")) {
            final String kind = OptionalBlock.isSet(row.get("isRange")) ? "rangeBranch" : "statusBranch";
            out.add(Map.of(kind, List.of(row)));
        }
        return out;
    }

    /** One item when the next page is a URL the answer names. */
    public boolean urlPagedFlag() {
        return paging("isUrlPaged");
    }

    /**
     * The statement that sends a call to the page that a link names, with its raw query reset, in the
     * method that fetches the pages of a list.
     */
    public List<String> rawQueryResetLines() {
        return line(urlPagedInfoMethod(), "call = call.atPage(pageUrl);");
    }

    /** The call buffers its answer: it is not a call that only opens a stream. */
    public boolean bufferedCall() {
        return !call().callStreamOnly();
    }

    /** The call answers with JSON lines, not with server-sent events. */
    public boolean jsonLinesCall() {
        return !call().callStreamsSse();
    }

    /** The {@code null} argument that passes no typed error factories, when the call has none. */
    public List<String> untypedErrorLines() {
        return line(!call().callErrorsBuilt(), "null,");
    }

    /** One item when the info method delegates to the method that takes a page URL. */
    public boolean urlPagedInfoMethod() {
        return !selectsContentType() && paging("isUrlPaged");
    }

    /** One item when the info method sends the request itself. */
    public boolean plainInfoMethod() {
        return !selectsContentType() && !paging("isUrlPaged");
    }

    /** One item for a list paged by a token. */
    public boolean tokenPagingFlag() {
        return paging("isToken");
    }

    /** One item for a list paged by the id of an item. */
    public boolean idPagingFlag() {
        return paging("isId");
    }

    /** One item for a list paged by offset that says whether more follows. */
    public boolean offsetPagingWithMore() {
        return paging("isOffset") && paging("hasHasMore");
    }

    /** One item for a list paged by offset that ends only on an empty page. */
    public boolean offsetPagingWithoutMore() {
        return paging("isOffset") && !paging("hasHasMore");
    }

    /** One item for a list paged by number that says whether more follows. */
    public boolean numberPagingWithMore() {
        return paging("isPage") && paging("hasHasMore");
    }

    /** One item for a list paged by number that ends only on an empty page. */
    public boolean numberPagingWithoutMore() {
        return paging("isPage") && !paging("hasHasMore");
    }

    /** One item for a list paged by the Link header. */
    public boolean linkPagingFlag() {
        return paging("isLink");
    }

    /** One item for a list paged by the Link header whose body is the items. */
    public boolean linkPagingOfBody() {
        return paging("isLink") && paging("itemsFromBody");
    }

    /** One item for a list paged by the Link header whose items are a property. */
    public boolean linkPagingOfProperty() {
        return paging("isLink") && !paging("itemsFromBody");
    }

    /** One item for a list paged by a URL in the body. */
    public boolean bodyPagingFlag() {
        return paging("isBody");
    }

    /** One item for a list paged by a URL in the body that is typed as a URI. */
    public boolean bodyPagingByUri() {
        return paging("isBody") && paging("nextUrlIsUri");
    }

    /** One item for a list paged by a URL in the body that is typed as text. */
    public boolean bodyPagingByText() {
        return paging("isBody") && !paging("nextUrlIsUri");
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
            return switch (name) {
                case "lead" -> lead;
                case "serverQualifiers" ->
                        OptionalBlock.when(OptionalBlock.isSet(values.get("isServer")));
                case "optionsArguments" ->
                        OptionalBlock.when(OptionalBlock.isSet(values.get("isOptions")));
                default -> values.get(name);
            };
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
            return switch (name) {
                case "paramName" -> parameter.paramName;
                case "vendorExtensions" -> parameter.vendorExtensions;
                case "deprecatedNote" -> parameter.isDeprecated ? " (deprecated)" : "";
                default -> null;
            };
        }
    }
}
