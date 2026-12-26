package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.operation.OperationProse;
import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.RetrySwitch;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenParameter;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/**
 * What the Swift API templates print for one operation, decided for logicless templates: every
 * optional part is a list of no items or one, and every item of a list carries its own separator.
 */
public final class SwiftOperationView {

    private static final String SEPARATOR = ", ";

    private final CodegenOperation operation;
    private final Map<String, Object> decorators;
    private final UnaryOperator<String> line;
    private final Map<String, Object> properties;
    private final String classname;

    SwiftOperationView(CodegenOperation operation) {
        this(operation, UnaryOperator.identity(), Map.of(), "");
    }

    /**
     * @param operation the operation
     * @param line how text is written as one line of a doc comment
     * @param properties the properties of the generator, read when a template is rendered
     */
    @SuppressWarnings("unchecked")
    SwiftOperationView(
            CodegenOperation operation, UnaryOperator<String> line, Map<String, Object> properties, String classname) {
        this.line = line;
        this.properties = properties;
        this.operation = operation;
        this.classname = classname;
        final Object decorator = operation.vendorExtensions.get("op");
        this.decorators = decorator instanceof Map ? (Map<String, Object>) decorator : Map.of();
    }


    /** One item when the operation is deprecated. */
    public boolean deprecations() {
        return operation.isDeprecated;
    }


    /** One item when the operation answers with one result. */
    public boolean calls() {
        return !OptionalBlock.isSet(decorators.get("streamOnly"));
    }




    /** The return type, as a block of no items when the operation returns nothing. */
    public List<String> returns() {
        final String type = operation.returnType;
        return OptionalBlock.of(type == null || type.isEmpty() ? null : type);
    }

    /** The return clause of a signature: the return type after an arrow, or nothing when there is none. */
    public String returnClause() {
        final List<String> types = returns();
        return types.isEmpty() ? "" : " -> " + types.getFirst();
    }

    /** The arguments of the full signature, each with the separator that follows it. */
    public List<Item> signature() {
        final Object call = operation.vendorExtensions.get("decided");
        final List<DecidedOperationView.Argument> arguments = ((DecidedOperationView) Objects.requireNonNull(call)).callSignature();
        return items(arguments, argument -> argument::get);
    }

    /** What separates the signature from an argument that follows it: nothing when it is empty. */
    public String afterSignature() {
        return signature().isEmpty() ? "" : SEPARATOR;
    }

    /** The required arguments of the signature, each with the separator that follows it. */
    public List<Item> requiredSignature() {
        final Object required = decorators.get("signatureArgsRequired");
        final List<?> arguments = required instanceof List ? (List<?>) required : List.of();
        return items(arguments, argument -> ((Map<?, ?>) argument)::get);
    }


    private List<SwiftRequestParameter> rowsOf(List<CodegenParameter> parameters) {
        final List<SwiftRequestParameter> rows = new ArrayList<>();
        for (final CodegenParameter parameter : parameters) {
            rows.add(new SwiftRequestParameter(
                    parameter, Boolean.TRUE.equals(decorators.get("optionsParamRequired")), classname + "." + operation.operationId));
        }
        return rows;
    }

    /** The path parameters as the request template writes them. */
    public List<SwiftRequestParameter> pathParameters() {
        return rowsOf(operation.pathParams);
    }

    /** The query parameters as the request template writes them. */
    public List<SwiftRequestParameter> queryParameters() {
        return rowsOf(operation.queryParams);
    }

    /** The header parameters as the request template writes them. */
    public List<SwiftRequestParameter> headerParameters() {
        return rowsOf(operation.headerParams);
    }

    /** The form fields as the request template writes them. */
    public List<SwiftRequestParameter> formParameters() {
        return rowsOf(operation.formParams);
    }

    /** The cookie parameters as the request template writes them. */
    public List<SwiftRequestParameter> cookieParameters() {
        return rowsOf(operation.cookieParams);
    }

    /** One item when the operation sends cookies. */
    public boolean cookiesFlag() {
        return !operation.cookieParams.isEmpty();
    }

    private List<?> metadataRows(String key) {
        final Object rows = decorators.get(key);
        return rows instanceof List ? (List<?>) rows : List.of();
    }

    /** Whether this method is the one that declares the metadata of its operation (D1140). */
    public boolean declaresMetadata() {
        return !metadataRows("metadataDeclarations").isEmpty();
    }

    /** The colon that makes an empty dictionary literal, when the operation has no vendor extension. */
    public List<String> emptyExtensionMarks() {
        final boolean none = metadataRows("metadata").stream()
                .allMatch(view -> view instanceof Map<?, ?> map && map.get("extensions") instanceof List<?> rows
                        && rows.isEmpty());
        return OptionalBlock.of(none ? ":" : null);
    }

    /** Whether the operation has a metadata block in its documentation. */
    public boolean metadataDoc() {
        return !metadataRows("metadataDocLines").isEmpty();
    }

    /** The lines of the metadata block of the documentation, each on one line of a comment. */
    public List<String> metadataDocLines() {
        final List<String> out = new ArrayList<>();
        for (final Object value : metadataRows("metadataDocLines")) {
            out.add(line.apply(String.valueOf(value)));
        }
        return out;
    }

    /** The name of the constant that holds the metadata of the operation. */
    public String metadataConstant() {
        return operation.operationId.replace("`", "") + "Metadata";
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(operation, this, (java.util.function.Function<String, Object>) key -> decorators.get(key));
    }

    private boolean hasServers() {
        return operation.servers != null && !operation.servers.isEmpty();
    }

    /** One item when the caller can send the operation to another server. */
    public boolean serverOverridesFlag() {
        return hasServers();
    }

    /** Whether the path is declared as a constant or a variable. */
    public String pathKeyword() {
        return operation.pathParams.isEmpty() && !hasServers() ? "let" : "var";
    }

    /** Whether the query is declared as a constant or a variable. */
    public String queryKeyword() {
        return operation.queryParams.isEmpty() ? "let" : "var";
    }

    /** Whether the headers are declared as a constant or a variable. */
    public String headerKeyword() {
        return operation.headerParams.isEmpty() && operation.cookieParams.isEmpty() ? "let" : "var";
    }

    /** The declared request content types, each with the separator that follows it. */
    public List<Item> consumedTypes() {
        return mapItems(operation.consumes);
    }

    /** The declared response content types, each with the separator that follows it. */
    public List<Item> producedTypes() {
        return mapItems(operation.produces);
    }

    private static List<Item> mapItems(@Nullable Object rows) {
        final List<?> values = rows instanceof List ? (List<?>) rows : List.of();
        return items(values, row -> ((Map<?, ?>) row)::get);
    }

    /** One item when only a declared request content type is accepted. */
    public boolean exactContentTypes() {
        return !OptionalBlock.isSet(decorators.get("hasMediaRangeConsumes"));
    }


    /** The prefixes of the declared media ranges, each with the separator that follows it. */
    public List<Item> mediaRangePrefixes() {
        return mapItems(decorators.get("mediaRangePrefixes"));
    }

    /** The one request content type, when the caller does not choose it. */
    public List<String> fixedContentTypes() {
        return OptionalBlock.of(OptionalBlock.isSet(decorators.get("hasMultipleConsumes"))
                ? null
                : Objects.toString(decorators.get("effectiveConsumes"), ""));
    }

    /** The content type argument: the effective type when the caller chooses it, then the fixed one, if any. */
    public String contentTypeArgument() {
        final String chosen = OptionalBlock.isSet(decorators.get("hasMultipleConsumes")) ? "effectiveRequestContentType" : "";
        final List<String> fixed = fixedContentTypes();
        return chosen + (fixed.isEmpty() ? "" : "\"" + fixed.getFirst() + "\"");
    }

    /** The request content type parameter of a signature, when the caller chooses the type; nothing otherwise. */
    public String requestContentTypeParameter() {
        return OptionalBlock.isSet(decorators.get("hasMultipleConsumes")) ? ", requestContentType: String? = nil" : "";
    }

    /** The request content type argument passed on to the request, when the caller chooses the type. */
    public String requestContentTypeArgument() {
        return OptionalBlock.isSet(decorators.get("hasMultipleConsumes")) ? ", requestContentType: requestContentType" : "";
    }

    /** The request content type requirement of a protocol, when the caller chooses the type; nothing otherwise. */
    public String requestContentTypeRequirement() {
        return OptionalBlock.isSet(decorators.get("hasMultipleConsumes")) ? ", requestContentType: String?" : "";
    }

    /** The argument the extension passes for the content type it leaves out: nil when the caller chooses it. */
    public String requestContentTypeNil() {
        return OptionalBlock.isSet(decorators.get("hasMultipleConsumes")) ? ", requestContentType: nil" : "";
    }

    /** One item when the request has neither a body nor form fields. */
    public boolean bodylessRequests() {
        return !operation.getHasFormParams() && operation.bodyParam == null;
    }

    /** The name of the body argument, when the request has one and no form fields. */
    public List<String> bodyRequests() {
        if (operation.getHasFormParams() || operation.bodyParam == null) {
            return List.of();
        }
        if (PositionalParts.isOrdered(operation.bodyParam)) {
            return List.of(orderedExpression(operation.bodyParam));
        }
        return List.of(operation.bodyParam.paramName);
    }

    /** The Swift expression of an ordered multipart body (D287): its items with the encoding of each position. */
    private static String orderedExpression(CodegenParameter body) {
        final List<String> prefix = new ArrayList<>();
        for (Map<String, Object> described : PositionalParts.prefixOf(body)) {
            prefix.add(partEncodingExpression(described));
        }
        final Map<String, Object> later = PositionalParts.itemOf(body);
        return "ValueSerializer.orderedParts(" + body.paramName + ", prefix: [" + String.join(", ", prefix)
                + "], item: " + (later == null ? "nil" : partEncodingExpression(later)) + ")";
    }

    /** The PartEncoding literal of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "nil" : "\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "\"";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("(name: \"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "\", value: \""
                        + SwiftModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\")");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", nested: " + nestedExpression(described.get(PositionalParts.NESTED));
        return "ValueSerializer.PartEncoding(contentType: " + type + ", headers: [" + String.join(", ", pairs) + "]"
                + nested + ")";
    }

    /**
     * The Swift expression of a described nested encoding (OpenAPI 3.2, #69): its named properties, its leading and
     * later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the ValueSerializer.NestedEncoding initializer, or {@code "nil"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "nil";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\": "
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
        return "ValueSerializer.NestedEncoding(named: [" + (named.isEmpty() ? ":" : String.join(", ", named))
                + "], prefix: [" + String.join(", ", prefix) + "], item: "
                + (item == null ? "nil" : partEncodingExpression(asStringMap(item))) + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** One item when the request body is always the form fields. */
    public boolean formRequests() {
        return operation.getHasFormParams() && !OptionalBlock.isSet(decorators.get("hasMultipleConsumes"));
    }

    /** One item when the caller chooses between the form fields and a raw binary body. */
    public boolean formOrBinaryRequests() {
        return operation.getHasFormParams() && OptionalBlock.isSet(decorators.get("hasMultipleConsumes"));
    }

    /** The binary form fields, each with the way its options value is reached. */
    public List<Map<String, Object>> binaryFields() {
        final List<Map<String, Object>> fields = new ArrayList<>();
        for (final CodegenParameter p : operation.formParams) {
            if (p.isBinary) {
                final DecidedParameter decided = (DecidedParameter) Objects.requireNonNull(
                        p.vendorExtensions.get("decided"));
                fields.add(Map.of(
                        "name", p.paramName,
                        "optionsMember", Boolean.TRUE.equals(decided.optionsMayBeAbsent()) ? "options?." : "options."));
            }
        }
        return fields;
    }

    private boolean urlPaged() {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map && OptionalBlock.isSet(((Map<?, ?>) pagination).get("isUrlPaged"));
    }

    /**
     * One item when the request goes to the path of the operation.
     *
     * @deprecated no template reads it any more; {@link #pageUrlParameter()} and {@link #pageUrlArgument()} replaced it.
     */
    @Deprecated
    public boolean plainRequests() {
        return !urlPaged();
    }

    /** One item when the request may go to the URL a page named. */
    public boolean pageRequests() {
        return urlPaged();
    }

    private boolean auths(boolean printed) {
        return printed;
    }

    /** One item when the operation is declared to send no credentials. */
    public boolean noAuths() {
        return auths(!OptionalBlock.isSet(decorators.get("hasSecuritySchemes")) && OptionalBlock.isSet(decorators.get("securityNone")));
    }

    /** One item when the operation says nothing about credentials. */
    public boolean nilAuths() {
        return auths(!OptionalBlock.isSet(decorators.get("hasSecuritySchemes")) && !OptionalBlock.isSet(decorators.get("securityNone")));
    }

    /** The scheme names as literals, when any one of them authenticates the operation. */
    public List<String> schemeAuths() {
        return OptionalBlock.of(OptionalBlock.isSet(decorators.get("hasSecuritySchemes")) && !OptionalBlock.isSet(decorators.get("hasAllOfGroup"))
                ? schemeIds(decorators.get("securitySchemeOrder"))
                : null);
    }

    /** The auth argument: the sentinel, nil, or the authenticator with its schemes and scopes. */
    public String authText() {
        final StringBuilder out = new StringBuilder();
        if (noAuths()) {
            out.append("BaseApi.noAuthSentinel");
        }
        if (nilAuths()) {
            out.append("nil");
        }
        for (final String names : schemeAuths()) {
            out.append("schemeAuthenticator([").append(names).append("]").append(scopesArgument()).append(")");
        }
        for (final Map<String, Object> requirement : requirementAuths()) {
            out.append("requirementAuthenticator([");
            for (final Object alternative : listOf(requirement.get("alternatives"))) {
                final Map<?, ?> row = (Map<?, ?>) alternative;
                out.append("[").append(row.get("ids")).append("]").append(row.get("separator"));
            }
            out.append("]").append(scopesArgument()).append(")");
        }
        return out.toString();
    }

    /** The scopes of the operation's schemes as an argument, or none when no scheme names a scope. */
    private String scopesArgument() {
        final StringBuilder out = new StringBuilder();
        for (final Object call : listOf(decorators.get("scopedCalls"))) {
            out.append(", scopes: [");
            for (final Object scheme : listOf(((Map<?, ?>) call).get("schemes"))) {
                final Map<?, ?> row = (Map<?, ?>) scheme;
                out.append("\"").append(row.get("schemeLiteral")).append("\": [");
                for (final Object scope : listOf(row.get("scopes"))) {
                    final Map<?, ?> entry = (Map<?, ?>) scope;
                    out.append("\"").append(entry.get("literal")).append("\"").append(entry.get("separator"));
                }
                out.append("]").append(row.get("separator"));
            }
            out.append("]");
        }
        return out.toString();
    }

    /** The requirement alternatives, when one of them needs several schemes together. */
    public List<Map<String, Object>> requirementAuths() {
        if (!OptionalBlock.isSet(decorators.get("hasSecuritySchemes")) || !OptionalBlock.isSet(decorators.get("hasAllOfGroup"))) {
            return List.of();
        }
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        final List<?> rows = listOf(decorators.get("securityAlternatives"));
        for (int i = 0; i < rows.size(); i++) {
            alternatives.add(Map.of(
                    "ids", schemeIds(((Map<?, ?>) rows.get(i)).get("schemeIds")),
                    "separator", i == rows.size() - 1 ? "" : SEPARATOR));
        }
        return List.of(Map.of("alternatives", alternatives));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String schemeIds(@Nullable Object value) {
        return listOf(value).stream()
                .map(row -> "\"" + ((Map<?, ?>) row).get("schemeId") + "\"")
                .collect(Collectors.joining(SEPARATOR));
    }

    /** One item when the request body is sent as raw bytes. */
    public boolean rawBodiesFlag() {
        return operation.bodyParam != null && operation.bodyParam.isBinary;
    }

    /** How a field of the options argument is reached, when the signature has the argument. */
    public List<Map<String, Object>> optionsArguments() {
        return OptionalBlock.isSet(decorators.get("hasOptionsObject")) ? List.of(Map.of(
                "optionsMember", optionsMember(), "maxRetries", maxRetriesArgument(), "rawQuery", rawQueryArgument(),
                "requestUrl", requestUrlArgument())) : List.of();
    }

    /** How a field of the options argument is reached. */
    public String optionsMember() {
        return OptionalBlock.isSet(decorators.get("optionsParamRequired")) ? "options." : "options?.";
    }

    /** The options operand the paging closures pass on, in parentheses: the options, defaulted when the caller may leave them out. */
    public String pageOptionsOperand() {
        final String options = OptionalBlock.isSet(decorators.get("optionsParamRequired")) ? "options" : "";
        final String defaulted = defaultedOptions();
        return "(" + options + (defaulted == null ? "" : "options ?? " + defaulted + "()") + ")";
    }

    /** The closure that reads the items of a linked page: the page itself, or the property that holds them. */
    public String pageItemsClosure() {
        return bodyItems() ? "{ $0 }" : "{ $0." + propertyItems().getFirst() + " }";
    }

    /** One item when the body is sent as raw bytes, so the call names the raw body argument; none otherwise. */
    public List<Boolean> rawBodies() {
        return OptionalBlock.when(rawBodiesFlag());
    }

    /** The retry count argument: the one of the options, or 0 when the document turns retries off. */
    private String maxRetriesArgument() {
        return RetrySwitch.isOff(operation.vendorExtensions) ? "0" : optionsMember() + "maxRetries";
    }

    /** The raw query argument: the query of a page request when the request goes to a page, then the options' raw query. */
    private String rawQueryArgument() {
        return (pageRequests() ? "pageURL != nil ? nil : " : "") + optionsMember() + "rawQuery";
    }

    /** The request URL argument: the URL a page named when the request goes to a page, then the options' own. */
    private String requestUrlArgument() {
        return (pageRequests() ? "pageURL ?? " : "") + optionsMember() + "requestUrl";
    }

    /** The name of the private method that checks the arguments of the operation and describes its call. */
    public String paramsName() {
        final String method = Objects.toString(decorators.get("helperName"), operation.operationId);
        return method.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + method.substring(1) + "Params";
    }

    /** The page URL parameter of the method that describes a call, when the request may go to the URL a page named. */
    public String pageUrlParameter() {
        return pageRequests() ? ", pageURL: String? = nil" : "";
    }

    /** The page URL passed to the method that describes a call, when the request may go to the URL a page named. */
    public String pageUrlArgument() {
        return pageRequests() ? ", pageURL: pageURL" : "";
    }

    private String ofStream(String text) {
        return OptionalBlock.isSet(decorators.get("streamOnly")) ? text : "";
    }

    /** The stream settings parameter that ends a signature, for an operation that only streams; nothing otherwise. */
    public String streamOptionsParameter() {
        return ofStream(afterSignature() + "streamOptions: StreamOptions? = nil");
    }

    /** The stream settings requirement of a protocol, for an operation that only streams; nothing otherwise. */
    public String streamOptionsRequirement() {
        return ofStream(afterSignature() + "streamOptions: StreamOptions?");
    }

    /** The stream settings the extension leaves out, for an operation that only streams; nothing otherwise. */
    public String streamOptionsNil() {
        return ofStream(afterSignature() + "streamOptions: nil");
    }

    /** The stream settings passed to the method that builds a request, for an operation that only streams. */
    public String streamOptionsArgument() {
        return ofStream(", streamOptions: streamOptions");
    }


    /** The error responses that have a schema, each with what follows it in the dictionary. */
    public List<Map<String, Object>> errorSchemas() {
        final List<Map<String, Object>> schemas = new ArrayList<>();
        for (final Object row : listOf(decorators.get("errorBuilders"))) {
            final Map<?, ?> values = (Map<?, ?>) row;
            schemas.add(Map.of(
                    "status", Objects.toString(values.get("status"), ""),
                    "builderClassName", Objects.toString(values.get("builderClassName"), ""),
                    "descriptionLiteral", Objects.toString(values.get("descriptionLiteral"), ""),
                    "lineSeparator", OptionalBlock.isSet(values.get("isLast")) ? "" : ","));
        }
        return schemas;
    }


    private List<String> lineOf(@Nullable Object value) {
        return OptionalBlock.of(OptionalBlock.isSet(value) ? line.apply(String.valueOf(value)) : null);
    }

    /** The summary of the method that returns the full result, as one line of a doc comment. */
    public String httpInfoSummary() {
        return line.apply(OperationProse.withHttpInfo(operation.summary, operation.operationId));
    }

    /** The summary as one line of a doc comment, when there is one. */
    public List<String> summaries() {
        return lineOf(operation.summary);
    }

    /** The notes as one line of a doc comment, when there are any. */
    public List<String> notes() {
        return lineOf(operation.notes);
    }

    /** The note on the scopes of the operation, when it has one. */
    public List<String> scopeNotes() {
        return OptionalBlock.of(OptionalBlock.isSet(decorators.get("hasScopeSummary"))
                ? Objects.toString(decorators.get("scopesNote"), "")
                : null);
    }

    /** The summaries of the responses, each as one line of a doc comment. */
    public List<String> responseSummaries() {
        final List<String> lines = new ArrayList<>();
        for (final Object summary : listOf(decorators.get("responseSummaries"))) {
            lines.add(line.apply(String.valueOf(summary)));
        }
        return lines;
    }

    /** The external documentation of the operation, when it has any. */
    public List<Map<String, Object>> externalDocs() {
        if (operation.externalDocs == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", Objects.toString(operation.externalDocs.getUrl(), ""),
                "prose", line.apply(Objects.toString(operation.externalDocs.getDescription(), ""))));
    }


    /** The path and body arguments as they are documented, in declaration order. */
    public List<Map<String, Object>> argumentDocs() {
        final List<Map<String, Object>> docs = new ArrayList<>();
        for (final CodegenParameter p : operation.allParams) {
            if (!p.isPathParam && !p.isBodyParam) {
                continue;
            }
            final boolean described = OptionalBlock.isSet(p.description);
            final String doc = described
                    ? line.apply(DocText.Unescape.DOUBLE_QUOTED.apply(p.description))
                    : p.isPathParam ? "The " + p.paramName + " path parameter." : "The request body.";
            docs.add(Map.of("paramName", p.paramName, "doc", doc + (described ? OperationProse.parameterNote(p) : "")));
        }
        return docs;
    }

    /** The documentation of the arguments that are not parameters of the operation: its options and its server. */
    public List<String> slotDocs() {
        final List<String> docs = new ArrayList<>();
        for (final Item argument : signature()) {
            final DecidedArgumentSlot slot = (DecidedArgumentSlot) Objects.requireNonNull(argument.get("decidedSlot"));
            if (slot.slotOptions()) {
                docs.add("options: " + ((DecidedOperationView) Objects.requireNonNull(
                        operation.vendorExtensions.get("decided"))).opOptionsDoc());
            }
            if (slot.slotServer()) {
                docs.add("server: " + OperationProse.server("nil"));
            }
        }
        return docs;
    }

    /** The named examples of the path parameters and of the body, in declaration order. */
    public List<Map<String, Object>> namedExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final CodegenParameter p : operation.allParams) {
            if (!p.isPathParam && !p.isBodyParam) {
                continue;
            }
            final Object decided = p.vendorExtensions.get("decided");
            if (!(decided instanceof DecidedParameter decidedParameter)) {
                continue;
            }
            for (final Object row : listOf(decidedParameter.namedExamples())) {
                final Map<?, ?> example = (Map<?, ?>) row;
                examples.add(Map.of(
                        "paramName", p.paramName,
                        "summary", line.apply(Objects.toString(example.get("summary"), "")),
                        "prose", line.apply(Objects.toString(example.get("description"), "")),
                        "value", Objects.toString(example.get("value"), "")));
            }
        }
        return examples;
    }


    /** The examples of the operation as they are documented. */
    public List<Map<String, Object>> operationExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object row : listOf(decorators.get("operationExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) row;
            examples.add(Map.of(
                    "heading", line.apply(Objects.toString(example.get("heading"), "")),
                    "summary", line.apply(Objects.toString(example.get("summary"), "")),
                    "descriptions", OptionalBlock.of(OptionalBlock.isSet(example.get("hasDescription"))
                            ? line.apply(Objects.toString(example.get("description"), ""))
                            : null),
                    "value", line.apply(Objects.toString(example.get("value"), ""))));
        }
        return examples;
    }


    /** The exposed extensions as they are documented. */
    public List<Map<String, Object>> exposedExtensions() {
        final List<Map<String, Object>> extensions = new ArrayList<>();
        for (final Object row : listOf(decorators.get("exposedExtensions"))) {
            final Map<?, ?> extension = (Map<?, ?>) row;
            extensions.add(Map.of(
                    "name", line.apply(Objects.toString(extension.get("name"), "")),
                    "value", line.apply(Objects.toString(extension.get("value"), ""))));
        }
        return extensions;
    }

    /** One item when the operation returns nothing. */
    public boolean voids() {
        return returns().isEmpty();
    }


    /** One item when the operation answers with at most one success schema. */
    public boolean singleSuccesses() {
        return !OptionalBlock.isSet(decorators.get("hasMultiple2xx"));
    }

    /**
     * The success responses, each with the type its body is decoded as (a tuple box for a tuple), the
     * suffix that reads the tuple out of the box, and the map that turns the decoded value into the union.
     */
    public List<Map<String, Object>> successResponses() {
        final String union = Objects.toString(decorators.get("successUnionType"), "");
        final List<Map<String, Object>> responses = new ArrayList<>();
        for (final Object row : listOf(decorators.get("successResponses"))) {
            final Map<?, ?> response = (Map<?, ?>) row;
            final boolean tuple = OptionalBlock.isSet(response.get("swiftTuple"));
            responses.add(Map.of(
                    "statusCode", Objects.toString(response.get("statusCode"), ""),
                    "decodedType", Objects.toString(response.get("returnType"), "") + (tuple ? "TupleBox" : ""),
                    "tupleValue", tuple ? "?.value" : "",
                    "unionMap", (tuple ? "{ $0.value }.map " : "") + "{ " + union + "($0) }"));
        }
        return responses;
    }


    /** One item when the response body is decoded. */
    public boolean decodedResultsFlag() {
        return !OptionalBlock.isSet(decorators.get("streamsBinary"));
    }

    /** The return type, when it is a tuple. */
    public List<String> tupleReturns() {
        return OptionalBlock.isSet(decorators.get("returnsTuple")) ? returns() : List.of();
    }

    /** The return type, when it is not a tuple. */
    public List<String> plainReturns() {
        return OptionalBlock.isSet(decorators.get("returnsTuple")) ? List.of() : returns();
    }




    /** The data that ends an event stream, when one is configured. */
    public List<Object> sseTerminators() {
        return OptionalBlock.of(OptionalBlock.isSet(properties.get("hasSseTerminator")) ? properties.get("sseTerminator") : null);
    }

    /** One item when the items of a stream are text. */
    public boolean untypedStreams() {
        return !OptionalBlock.isSet(decorators.get("streamTyped"));
    }

    /** The type of the items of a stream, when they are decoded as it is. */
    @javax.annotation.Nullable
    public String typedStreams() {
        return OptionalBlock.isSet(decorators.get("streamTyped")) && !OptionalBlock.isSet(decorators.get("streamsTuple"))
                ? Objects.toString(decorators.get("streamItem"), "")
                : null;
    }

    /** The closure that decodes one item of a stream: the text, the typed item or the tuple box, or none. */
    public String streamDecoder() {
        if (untypedStreams()) {
            return "{ (text: String) -> String in text }";
        }
        final String typed = typedStreams();
        if (OptionalBlock.isSet(typed)) {
            return "{ try BaseApi.decodeStreamItem($0, as: " + typed + ".self) }";
        }
        final String tuple = tupleStreams();
        if (OptionalBlock.isSet(tuple)) {
            return "{ try BaseApi.decodeStreamItem($0, as: " + tuple + "TupleBox.self).value }";
        }
        return "";
    }

    /** The type of the items of a stream, when they are decoded through a tuple box. */
    @javax.annotation.Nullable
    public String tupleStreams() {
        return OptionalBlock.isSet(decorators.get("streamTyped")) && OptionalBlock.isSet(decorators.get("streamsTuple"))
                ? Objects.toString(decorators.get("streamItem"), "")
                : null;
    }

    private boolean pagedAs(String style) {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map && OptionalBlock.isSet(((Map<?, ?>) pagination).get(style));
    }

    /** One item when the list is paged by a token. */
    public boolean tokenPaging() {
        return pagedAs("isToken");
    }

    /** One item when the list is paged by the id of an item. */
    public boolean idPaging() {
        return pagedAs("isId");
    }

    /** One item when the list is paged by an offset. */
    public boolean offsetPaging() {
        return pagedAs("isOffset");
    }

    /** One item when the list is paged by a page number. */
    public boolean numberPaging() {
        return pagedAs("isPage");
    }

    /** One item when the list is paged by a link header. */
    public boolean linkPaging() {
        return pagedAs("isLink");
    }

    /** One item when the list is paged by a URL in the body. */
    public boolean bodyPaging() {
        return pagedAs("isBody");
    }

    /** One item when a page says whether there are more. */
    public boolean hasMores() {
        return pagedAs("hasHasMore");
    }

    /** The clause that ends an offset or page list at the flag of the page, empty when the page has none. */
    public String hasMoreClause() {
        final Object pagination = decorators.get("pagination");
        final Object property = pagination instanceof Map ? ((Map<?, ?>) pagination).get("hasMorePropertyName") : null;
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(
                hasMores(), property, " or when its `%s` is false");
    }

    /** One item when the page is the list of items itself. */
    public boolean bodyItems() {
        return pagedAs("itemsFromBody");
    }

    /** The property that holds the items, when the page is not the list itself. */
    public List<String> propertyItems() {
        final Object pagination = decorators.get("pagination");
        if (!bodyItems()) {
            return List.of(pagination instanceof Map
                    ? Objects.toString(((Map<?, ?>) pagination).get("itemsPropertyName"), "")
                    : "");
        }
        return List.of();
    }


    /** The name of the options struct, when the argument may be left out. */
    @javax.annotation.Nullable
    public String defaultedOptions() {
        return OptionalBlock.isSet(decorators.get("optionsParamRequired"))
                ? null
                : Objects.toString(decorators.get("optionsClassName"), "");
    }

    /** The doc line of the request content type, as a list of one item when the caller chooses the type. */
    public List<String> requestContentTypeDocLines() {
        if (!OptionalBlock.isSet(decorators.get("hasMultipleConsumes"))) {
            return List.of();
        }
        final List<String> types = new ArrayList<>();
        for (final Item type : consumedTypes()) {
            types.add(Objects.toString(type.get("mediaType"), ""));
        }
        return List.of("///   - requestContentType: Optional request Content-Type, chosen from the declared types ("
                + String.join(SEPARATOR, types) + "). Defaults to the first declared type ("
                + Objects.toString(decorators.get("effectiveConsumes"), "")
                + ") when nil; an unrecognized value throws `ConfigurationException.invalidArgument`.");
    }

    /** The doc line of the stream settings, as a list of one item when the operation only streams. */
    public List<String> streamOptionsDocLines() {
        return OptionalBlock.isSet(decorators.get("streamOnly"))
                ? List.of("///   - streamOptions: The stream settings (`idleTimeout`, `maxReconnects`, `reconnectDelay`, "
                        + "`lastEventId` and `maxEventBytes`), or nil for the defaults.")
                : List.of();
    }

    /** A blank doc line before the operation examples, when the operation has examples. */
    public List<String> operationExampleLines() {
        return OptionalBlock.isSet(decorators.get("hasOperationExamples")) ? List.of("///") : List.of();
    }

    /** A blank doc line before the extensions, when the operation exposes extensions. */
    public List<String> exposedExtensionLines() {
        return OptionalBlock.isSet(decorators.get("hasExposedExtensions")) ? List.of("///") : List.of();
    }

    /** The flag of a record separated stream, as a line of its own, empty when the stream is not record separated. */
    public List<String> recordSeparatedLines() {
        return OptionalBlock.isSet(decorators.get("streamRecordSeparated")) ? List.of("recordSeparated: true,") : List.of();
    }

    /** The statement that discards the result of an operation that returns nothing, empty otherwise. */
    public List<String> discardedResultLines() {
        return voids() ? List.of("_ = result") : List.of();
    }

    /** The call that returns the bytes of a binary stream, as a list of one item when the operation streams bytes. */
    public List<String> binaryStreamCalls() {
        return OptionalBlock.isSet(decorators.get("streamsBinary"))
                ? List.of("return try await invokeAPIForStream(params)")
                : List.of();
    }

    /** The call that returns nothing, as a list of one item when the operation returns nothing. */
    public List<String> emptyResultCalls() {
        return voids() ? List.of("return try await invokeAPIForEmptyResult(params)") : List.of();
    }

    /** The availability attribute of the operation, as a list of one item when the operation is deprecated. */
    public List<String> deprecationLines() {
        return deprecations()
                ? List.of("@available(*, deprecated, message: \""
                        + DecidedOperationView.of(operation).opDeprecationLiteral() + "\")")
                : List.of();
    }

    /** The guard that refuses an undeclared content type, as a list of one item when only declared types are accepted. */
    public List<String> exactContentTypeGuards() {
        return exactContentTypes()
                ? List.of("guard declaredRequestContentTypes.contains(requestContentType) else {")
                : List.of();
    }

    /** The request body of an operation that sends none, as a list of one item when it has neither a body nor form fields. */
    public List<String> bodylessRequestLines() {
        return bodylessRequests() ? List.of("let requestBody: Any? = nil") : List.of();
    }

    /** The request body of an operation that sends form fields, as a list of one item. */
    public List<String> formRequestLines() {
        return formRequests() ? List.of("let requestBody: Any? = formBody") : List.of();
    }

    /** The name of the stream method, as a list of one item when the operation only streams. */
    public List<String> streamMethodNames() {
        return OptionalBlock.of(OptionalBlock.isSet(decorators.get("streamOnly"))
                ? Objects.toString(decorators.get("streamMethodName"), "")
                : null);
    }

    /** The name of the pages method, as a list of one item when the operation has one. */
    public List<String> pagesMethodNames() {
        return OptionalBlock.of(OptionalBlock.isSet(decorators.get("hasPagesMethod"))
                ? Objects.toString(decorators.get("pagesMethodName"), "")
                : null);
    }

    static <T> List<Item> items(List<T> values, Function<T, Function<String, Object>> reader) {
        final List<Item> items = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            items.add(new Item(reader.apply(values.get(i)), i == values.size() - 1 ? "" : SEPARATOR));
        }
        return items;
    }

    /** One entry of a printed list: the entries of the value it wraps, and the separator after it. */
    public static final class Item implements Mustache.CustomContext {

        private final Function<String, Object> values;
        private final String separator;

        Item(Function<String, Object> values, String separator) {
            this.values = values;
            this.separator = separator;
        }

        @Override
        @Nullable
        public Object get(String name) {
            return "separator".equals(name) ? separator : values.apply(name);
        }
    }
}
