package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.operation.OperationProse;
import static io.github.mridang.codegen.generators.ruby.RubyClientValues.list;
import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.auth.AuthenticatorCall;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * The values the logicless Ruby API templates read, for one API class and each of its operations.
 * Every decision of those templates is made here: an optional part is a list of no items or one,
 * a choice is two such lists of which one is empty, and a separator sits on its row.
 */
final class RubyOperationValues {

    private static final AuthenticatorCall AUTHENTICATOR = new AuthenticatorCall("scheme_authenticator(%s%s)",
            "requirement_authenticator(%s%s)", ", scopes: { %s }", "%s => [%s]",
            RubyModelDescriptor.DESCRIPTOR::stringLiteral, "'");

    private final DocText doc;

    RubyOperationValues(final DocText doc) {
        this.doc = doc;
    }

    private static List<Boolean> when(final boolean printed) {
        return OptionalBlock.when(printed);
    }

    private List<String> comments(@Nullable final Object value) {
        return OptionalBlock.of(isSet(value) ? doc.comment(String.valueOf(value)) : null);
    }

    private String line(@Nullable final Object value) {
        return value == null ? "" : doc.line(String.valueOf(value));
    }

    private String comment(@Nullable final Object value) {
        return value == null ? "" : doc.comment(String.valueOf(value));
    }

    /**
     * Adds the values of the classes that declare the servers of the operations, and of the
     * documentation of the API class.
     *
     * @param operations the operations of one API class, extended
     */
    void putGroup(final Map<String, Object> operations) {
        operations.put("rubyTagSummaries", lines(operations.get("tagSummary")));
        operations.put("rubyTagDescriptions", lines(operations.get("tagDescription")));
        operations.put("rubyTagParents", OptionalBlock.of(isSet(operations.get("tagParent"))
                ? line(operations.get("tagParent"))
                : null));
        final Object docs = operations.get("tagExternalDocs");
        List<Map<String, Object>> links = List.of();
        if (docs instanceof Map) {
            links = List.of(link(((Map<?, ?>) docs).get("url"), ((Map<?, ?>) docs).get("description")));
        }
        operations.put("rubyTagLinks", links);
        for (final Object typeDef : list(operations.get("serverTypeDefs"))) {
            for (final Object variant : list(((Map<?, ?>) typeDef).get("variants"))) {
                putVariant(asMap(variant));
            }
        }
    }

    private List<String> lines(@Nullable final Object value) {
        return OptionalBlock.of(isSet(value) ? line(value) : null);
    }

    private Map<String, Object> link(@Nullable final Object url, @Nullable final Object description) {
        final Map<String, Object> link = new HashMap<>();
        link.put("url", url == null ? "" : url);
        link.put("explanation", line(description));
        return link;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(final Object value) {
        return (Map<String, Object>) value;
    }

    void putVariant(final Map<String, Object> variant) {
        final boolean described = isSet(variant.get("hasDescription"));
        variant.put("rubyDescriptions", OptionalBlock.of(described ? line(variant.get("description")) : null));
        variant.put("rubyUndescribed", when(!described));
        final boolean variables = isSet(variant.get("hasVariables"));
        variant.put("rubyVariableBlocks", when(variables));
        variant.put("rubyFixedUrls", when(!variables));
        final List<?> vars = list(variant.get("serverVariables"));
        for (int i = 0; i < vars.size(); i++) {
            final Map<String, Object> variable = asMap(vars.get(i));
            final boolean last = i == vars.size() - 1;
            variable.put("rubyListSeparator", last ? "" : ", ");
            variable.put("rubyLineSeparator", last ? "" : ",");
            variable.put("rubyEnumBlocks", when(isSet(variable.get("hasEnumValues"))));
            final List<?> values = list(variable.get("enumValues"));
            for (int j = 0; j < values.size(); j++) {
                asMap(values.get(j)).put("rubyListSeparator", j == values.size() - 1 ? "" : ", ");
            }
        }
    }

    /**
     * Adds the values of one operation under {@code rubyOp}, and the values of each of its
     * parameters under {@code rubyP}.
     *
     * @param op the operation, with its decided views attached
     * @param properties the properties of the generation
     */
    void putOperation(final CodegenOperation op, final Map<String, Object> properties) {
        final DecidedOperationView call = (DecidedOperationView) op.vendorExtensions.get("decided");
        if (call == null) {
            return;
        }
        final Map<?, ?> decorators = op.vendorExtensions.get("op") instanceof Map
                ? (Map<?, ?>) op.vendorExtensions.get("op") : Map.of();
        final Map<String, Object> view = new HashMap<>();
        putDocs(view, op, call, decorators);
        putSignature(view, op, call, decorators, properties);
        putRequest(view, op, call, decorators);
        putTail(view, op, call, decorators, properties);
        putPages(view, call, decorators);
        op.vendorExtensions.put("rubyOp", view);
        for (final List<CodegenParameter> parameters : List.of(
                op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            for (final CodegenParameter parameter : parameters) {
                parameter.vendorExtensions.put("rubyP", parameter(parameter, Objects.toString(properties.get("moduleName"), "")));
            }
        }
        if (op.bodyParam != null) {
            op.bodyParam.vendorExtensions.put("rubyP", parameterDoc(op.bodyParam));
        }
    }

    private void putDocs(final Map<String, Object> view, final CodegenOperation op, final DecidedOperationView call,
            final Map<?, ?> decorators) {
        view.put("summary", comment(op.summary));
        view.put("httpInfoSummary", comment(OperationProse.withHttpInfo(op.summary, op.operationId)));
        view.put("serverDocs", OptionalBlock.of(op.servers != null && !op.servers.isEmpty()
                ? OperationProse.server("nil") : null));
        view.put("notes", comments(op.notes));
        view.put("scopeNotes", OptionalBlock.of(isSet(call.callScopeSummary()) ? decorators.get("scopesNote") : null));
        final List<String> summaries = new ArrayList<>();
        for (final Object summary : list(call.callResponseSummaries())) {
            summaries.add(comment(summary));
        }
        view.put("responseSummaries", summaries);
        view.put("metadataName", op.operationId.toUpperCase(java.util.Locale.ROOT) + "_METADATA");
        final List<String> metadata = new ArrayList<>();
        for (final Object entry : list(decorators.get("metadataDocLines"))) {
            metadata.add(comment(entry));
        }
        view.put("metadataDocBlocks", metadata.isEmpty() ? List.of() : List.of(Map.of("lines", metadata)));
        view.put("deprecations", when(call.callDeprecated()));
        final ExternalDocumentation docs = op.externalDocs;
        view.put("links", docs == null ? List.of() : List.of(link(docs.getUrl(), docs.getDescription())));
        view.put("exampleBreaks", when(isSet(decorators.get("hasOperationExamples"))));
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(call.callExamples())) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            final Map<String, Object> row = new HashMap<>();
            row.put("heading", line(example.get("heading")));
            row.put("summary", line(example.get("summary")));
            row.put("descriptions", OptionalBlock.of(isSet(example.get("hasDescription"))
                    ? line(example.get("description")) : null));
            row.put("value", line(example.get("value")));
            examples.add(row);
        }
        view.put("examples", examples);
        view.put("extensionBreaks", when(isSet(decorators.get("hasExposedExtensions"))));
        final List<Map<String, Object>> extensions = new ArrayList<>();
        for (final Object entry : list(call.callExposedExtensions())) {
            final Map<?, ?> extension = (Map<?, ?>) entry;
            extensions.add(Map.of("name", line(extension.get("name")), "value", line(extension.get("value"))));
        }
        view.put("extensions", extensions);
        view.put("bodies", OptionalBlock.of(op.bodyParam));
        view.put("requiredBodies", OptionalBlock.of(op.bodyParam != null && op.bodyParam.required ? op.bodyParam : null));
    }

    private void putSignature(final Map<String, Object> view, final CodegenOperation op, final DecidedOperationView call,
            final Map<?, ?> decorators, final Map<String, Object> properties) {
        final boolean choice = op.vendorExtensions.get("hasMultipleConsumes") != null;
        final boolean server = op.servers != null && !op.servers.isEmpty();
        putRbsParameters(view, call, decorators, properties, choice, server);
        putMethodForms(view, call, choice, server);
        view.put("choiceBlocks", when(choice));
        final String effective = String.valueOf(decorators.get("effectiveConsumes") == null ? ""
                : decorators.get("effectiveConsumes"));
        view.put("contentTypeArg", choice ? "resolved_content_type" : "'" + effective + "'");
        view.put("serverBlocks", when(server));
        final List<Map<String, Object>> arguments = new ArrayList<>();
        final List<DecidedOperationView.Argument> signature = call.callSignatureNoServer();
        for (int i = 0; i < signature.size(); i++) {
            final DecidedOperationView.Argument argument = signature.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("argument", argument);
            row.put("lead", i == 0 ? "" : ", ");
            row.put("cursors", when(argument.argOptions()));
            row.put("plains", when(!argument.argOptions()));
            arguments.add(row);
        }
        view.put("arguments", arguments);
        final List<Map<String, Object>> options = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : call.callSignature()) {
            if (argument.argOptions()) {
                options.add(optionsRow(argument, isSet(decorators.get("hasOptionsParam"))));
            }
        }
        view.put("options", options);
        final List<Map<String, Object>> pagedOptions = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : signature) {
            if (argument.argOptions()) {
                pagedOptions.add(optionsRow(argument, isSet(decorators.get("hasOptionsParam"))));
            }
        }
        view.put("pagedOptions", pagedOptions);
    }

    private static Map<String, Object> optionsRow(final DecidedOperationView.Argument argument, final boolean parameters) {
        final Map<String, Object> row = new HashMap<>();
        row.put("type", argument.get("dataType"));
        final boolean optional = Boolean.TRUE.equals(argument.get("nullable"));
        row.put("optionals", when(optional));
        row.put("optionDoc", OperationProse.options(parameters));
        return row;
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Ruby expression of each leading
     * position's encoding (with the separator before it) and of the later positions'. Empty when none.
     */
    private static List<Map<String, Object>> orderedTable(@Nullable final CodegenParameter body) {
        if (body == null) {
            return List.of();
        }
        return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(body,
                described -> partEncodingExpression(described), "", "nil"));
    }

    /** The ValueSerializer.part_encoding call of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "nil" : "'" + RubyModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("['" + RubyModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "', '"
                        + RubyModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "']");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(described.get(PositionalParts.NESTED));
        return "ValueSerializer.part_encoding(" + type + ", [" + String.join(", ", pairs) + "]" + nested + ")";
    }

    /**
     * The Ruby expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the {@code ValueSerializer.nested_encoding} call, or {@code "nil"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "nil";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + RubyModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "' => "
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
                + String.join(", ", prefix) + "], " + (item == null ? "nil" : partEncodingExpression(asStringMap(item)))
                + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    private void putRequest(final Map<String, Object> view, final CodegenOperation op, final DecidedOperationView call,
            final Map<?, ?> decorators) {
        view.put("cookieBlocks", when(!op.cookieParams.isEmpty()));
        view.put("formBlocks", when(!op.formParams.isEmpty()));
        final boolean ordered = op.formParams.isEmpty() && PositionalParts.isOrdered(op.bodyParam);
        view.put("unionBodies", OptionalBlock.of(op.formParams.isEmpty() && !ordered ? op.bodyParam : null));
        view.put("orderedTable", orderedTable(ordered ? op.bodyParam : null));
        view.put("nilBodyLines", OptionalBlock.of(op.formParams.isEmpty() && op.bodyParam == null
                ? "request_body = nil"
                : null));
        view.put("rawBodies", when(op.formParams.isEmpty() && op.bodyParam != null && op.bodyParam.isBinary));
        // The retry count that wins over the options of the call: 0 when the document turns retries off (D1102).
        view.put("maxRetriesArgument", OptionalBlock.of(call.callNeverRetries() ? "0" : null));
        view.put("rangeBlocks", when(call.callMediaRanges()));
        view.put("noRangeBlocks", when(!call.callMediaRanges()));
        view.put("effectiveConsumes", decorators.get("effectiveConsumes") == null ? "" : decorators.get("effectiveConsumes"));
        view.put("consumes", mediaTypes(op.consumes));
        view.put("produces", mediaTypes(op.produces));
        final List<Map<String, Object>> prefixes = new ArrayList<>();
        final List<?> ranges = list(call.callMediaRangePrefixes());
        for (int i = 0; i < ranges.size(); i++) {
            prefixes.add(Map.of("prefix", ((Map<?, ?>) ranges.get(i)).get("prefix"),
                    "separator", i == ranges.size() - 1 ? "" : ", "));
        }
        view.put("prefixes", prefixes);
    }

    private static List<Map<String, Object>> mediaTypes(@Nullable final List<Map<String, String>> media) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (media == null) {
            return rows;
        }
        for (int i = 0; i < media.size(); i++) {
            rows.add(Map.of("mediaType", String.valueOf(media.get(i).get("mediaType")),
                    "separator", i == media.size() - 1 ? "" : ", "));
        }
        return rows;
    }

    /**
     * Puts the parameter list of each RBS method form of the operation as one printed text: the call and
     * page methods, and the stream method (which adds its stream options) and the URL page method (which
     * adds the page URL). The selector of the content type and the server keyword are decided here too.
     */
    private static void putRbsParameters(final Map<String, Object> view, final DecidedOperationView call,
            final Map<?, ?> decorators, final Map<String, Object> properties, final boolean choice,
            final boolean server) {
        final List<String> parts = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : call.callSignatureNoServer()) {
            parts.add(rbsArgument(argument.get("rubyRbs"), argument.get("paramName")));
        }
        final String arguments = String.join(", ", parts);
        final String selector = choice ? ", ?request_content_type: String?" : "";
        final String keyword = server ? ", ?server: " + decorators.get("serverClassName") + "?" : "";
        final String module = String.valueOf(properties.get("moduleName"));
        view.put("rbsCallArgs", arguments + selector + keyword);
        view.put("rbsStreamArgs", arguments + ", ?::" + module + "::StreamOptions? stream_options" + selector + keyword);
        view.put("rbsPageUrlArgs", arguments + selector + keyword + ", ?page_url: String?");
    }

    /**
     * The text of each method form the call template prints: the stream method, the method and its direct
     * request, the URL-paged request and its page method, and the argument list of each call to a request.
     * The content type selector and the server keyword are decided here as well.
     */
    private static void putMethodForms(final Map<String, Object> view, final DecidedOperationView call,
            final boolean choice, final boolean server) {
        final List<String> declared = new ArrayList<>();
        final List<String> passed = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : call.callSignatureNoServer()) {
            declared.add(parameterText(argument));
            passed.add(Objects.toString(argument.get("paramName"), ""));
        }
        final String params = String.join(", ", declared);
        final String names = String.join(", ", passed);
        final String selector = choice ? ", request_content_type: nil" : "";
        final String keyword = server ? ", server: nil" : "";
        final String selectorArg = choice ? ", request_content_type: request_content_type" : "";
        final String keywordArg = server ? ", server: server" : "";
        view.put("streamDeclParams", params + ", stream_options = nil" + selector + keyword);
        view.put("callDeclParams", params + selector + keyword);
        view.put("urlPagedDeclParams", params + selector);
        view.put("pageDeclParams", params + selector + ", page_url: nil");
        view.put("callArgs", names + selectorArg + keywordArg);
        view.put("pageCallArgs", names + selectorArg);
        view.put("pagedContentArg", selectorArg);
    }

    /** One argument as a method signature declares it, from its decided slot. */
    private static String parameterText(final DecidedOperationView.Argument argument) {
        final Object slot = argument.get("decidedSlot");
        return slot instanceof DecidedArgumentSlot decidedArgumentSlot
                ? Objects.toString(decidedArgumentSlot.slotText().get("parameter"), "") : "";
    }

    /**
     * One argument of a signature as the signature file writes it: its options type or its value type, each
     * marked optional when nullable, or no text when the argument has neither.
     */
    static String rbsArgument(@Nullable final Object rubyRbs, @Nullable final Object paramName) {
        if (!(rubyRbs instanceof Map)) {
            return "";
        }
        final Map<?, ?> rbs = (Map<?, ?>) rubyRbs;
        final String mark = isSet(rbs.get("optionalMarks")) ? "?" : "";
        final List<?> options = RubyClientValues.list(rbs.get("optionsBlocks"));
        if (!options.isEmpty()) {
            return mark + "Options::" + options.getFirst() + mark + " options";
        }
        final List<?> values = RubyClientValues.list(rbs.get("valueBlocks"));
        if (!values.isEmpty()) {
            return values.getFirst() + mark + " " + Objects.toString(paramName, "");
        }
        return "";
    }

    private void putTail(final Map<String, Object> view, final CodegenOperation op, final DecidedOperationView call,
            final Map<?, ?> decorators, final Map<String, Object> properties) {
        view.put("streamOnlyBlocks", when(call.callStreamOnly()));
        view.put("callBlocks", when(!call.callStreamOnly()));
        view.put("returningBlocks", when(call.callReturns()));
        view.put("silentBlocks", when(!call.callReturns()));
        view.put("decodedBlocks", when(!call.callStreamsBinary()));
        view.put("sseBlocks", when(call.callStreamsSse()));
        view.put("streamInvoke", call.callStreamsSse() ? "invoke_api_for_sse" : "invoke_api_for_json_lines");
        view.put("recordSeparators", when(call.callStreamRecordSeparated()));
        final boolean typed = call.callStreamTyped() && !decorators.isEmpty();
        view.put("itemLiteral", typed ? "'" + decorators.get("streamItem") + "'" : "nil");
        final boolean terminated = Boolean.TRUE.equals(properties.get("hasSseTerminator"));
        view.put("terminatorLiteral", terminated ? "'" + properties.get("sseTerminator") + "'" : "nil");
        putAuthenticator(view, call, properties);
        putSuccess(view, op, call);
        view.put("typedErrorBlocks", when(call.callErrorsBuilt()));
        final List<Map<String, Object>> errors = new ArrayList<>();
        final List<?> schemas = list(call.callErrorBuilders());
        for (int i = 0; i < schemas.size(); i++) {
            final Map<?, ?> schema = (Map<?, ?>) schemas.get(i);
            errors.add(Map.of("status", schema.get("status"), "builderClassName", schema.get("builderClassName"),
                    "descriptionLiteral", schema.get("descriptionLiteral"),
                    "separator", isSet(schema.get("isLast")) ? "" : ","));
        }
        view.put("errorSchemas", errors);
        view.put("invokeMethod", call.callStreamsBinary() ? "invoke_api_for_stream" : "invoke_api_for_result");
        view.put("requestDeclParams", view.get(call.callStreamOnly() ? "streamDeclParams" : "callDeclParams"));
        view.put("requestStreamArg", call.callStreamOnly() ? ", stream_options" : "");
        view.put("describeName", describeName(Objects.toString(decorators.get("helperName"), "")));
        view.put("returnDoc", op.isResponseFile ? "StringIO"
                : call.callReturns() ? (op.returnType == null ? "" : op.returnType) : "nil");
    }

    /**
     * The name of the private method that checks the arguments of an operation and describes its call. The
     * suffix is long on purpose: a public method of another operation never has it.
     *
     * @param method the name of the operation's method, or of its stream method for the stream of a mixed operation
     * @return the name, or nothing for an operation with no name
     */
    static String describeName(final String method) {
        return method.isEmpty() ? "" : method + "_call_description";
    }

    private static void putAuthenticator(final Map<String, Object> view, final DecidedOperationView call,
            final Map<?, ?> properties) {
        final String module = Objects.toString(properties.get("moduleName"), "");
        view.put("authenticatorArgument", call.callNamesSchemes() ? AUTHENTICATOR.of(call)
                : call.callAnonymous() ? "::" + module + "::Api::BaseApi::NO_AUTH" : "nil");
    }

    private static void putSuccess(final Map<String, Object> view, final CodegenOperation op, final DecidedOperationView call) {
        boolean byStatus = false;
        String type = null;
        final List<String> pairs = new ArrayList<>();
        if (call.callMultipleSuccesses()) {
            final List<?> responses = list(call.callSuccessResponses());
            for (int i = 0; i < responses.size(); i++) {
                final Map<?, ?> success = (Map<?, ?>) responses.get(i);
                final boolean range = Boolean.TRUE.equals(success.get("isRange"));
                final String separator = i == responses.size() - 1 ? "" : ", ";
                final Object code = success.get("statusCode");
                final String status = code == null ? "" : range ? "'" + code + "'" : String.valueOf(code);
                final boolean bytes = success.get("member") instanceof SuccessResponses.Member member && member.isBytes();
                pairs.add(status + " => '" + (bytes ? BetterRubyCodegen.BYTE_RETURN_TYPE : success.get("returnType")) + "'" + separator);
            }
            byStatus = true;
        } else if (op.vendorExtensions.get("deserializeReturnType") != null) {
            type = String.valueOf(op.vendorExtensions.get("deserializeReturnType"));
        } else if (call.callReturns()) {
            type = op.returnType;
        }
        view.put("decodedType", byStatus ? "{ " + String.join("", pairs) + " }"
                : type == null ? "nil" : "'" + type + "'");
    }

    /**
     * The clause that ends an offset or page list at the flag of the page.
     *
     * @param pagination the pagination of the operation
     * @return the clause, empty when the page has no flag
     */
    static String hasMoreClause(final Map<?, ?> pagination) {
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(
                isSet(pagination.get("hasHasMore")), pagination.get("hasMorePropertyName"),
                " or when the +%s+ flag is false");
    }

    private static void putPages(final Map<String, Object> view, final DecidedOperationView call, final Map<?, ?> decorators) {
        view.put("pagedBlocks", when(call.callPaged()));
        final Map<?, ?> pagination = decorators.get("pagination") instanceof Map
                ? (Map<?, ?>) decorators.get("pagination") : Map.of();
        final boolean urlPaged = isSet(pagination.get("isUrlPaged"));
        view.put("urlPagedBlocks", when(urlPaged));
        view.put("describeArgs", view.get(urlPaged ? "pageCallArgs" : "callArgs"));
        view.put("directBlocks", when(!urlPaged));
        view.put("tokenBlocks", when(isSet(pagination.get("isToken"))));
        view.put("idBlocks", when(isSet(pagination.get("isId"))));
        view.put("offsetBlocks", when(isSet(pagination.get("isOffset"))));
        view.put("pageBlocks", when(isSet(pagination.get("isPage"))));
        view.put("linkBlocks", when(isSet(pagination.get("isLink"))));
        view.put("nextUrlBlocks", when(isSet(pagination.get("isBody"))));
        view.put("paginatorHasMoreLines", OptionalBlock.of(isSet(pagination.get("hasHasMore"))
                ? "has_more: :" + Objects.toString(pagination.get("hasMorePropertyName"), "") + ".to_proc,"
                : null));
        view.put("hasMoreClause", hasMoreClause(pagination));
        view.put("bodyItemBlocks", when(isSet(pagination.get("itemsFromBody"))));
        view.put("propertyItemBlocks", when(!isSet(pagination.get("itemsFromBody"))));
    }

    /**
     * Adds the documentation of one field of an Options class to its row.
     *
     * @param row the row of the field, extended
     */
    void putOptionRow(final Map<String, Object> row) {
        final List<String> descriptions = comments(row.get("description"));
        row.put("rubyDeprecations", when(isSet(row.get("deprecated"))));
        final StringBuilder doc = new StringBuilder();
        for (final String description : descriptions) {
            doc.append(' ').append(description);
        }
        if (isSet(row.get("deprecated"))) {
            doc.append(" (deprecated)");
        }
        row.put("paramDoc", doc.toString());
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(row.get("pluralExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            examples.add(Map.of("summary", line(DocExamples.label(example)), "value", line(example.get("value"))));
        }
        row.put("rubyExamples", examples);
    }

    /**
     * The suffix that freezes a response header value: a list is frozen, a scalar is not.
     *
     * @param array whether the header is a list
     * @return the suffix, or the empty string
     */
    static String freezeSuffix(final boolean array) {
        return array ? "&.freeze" : "";
    }

    /**
     * The rows of the response headers an operation declares, as the class and its signature read
     * them.
     *
     * @param headers the declared headers
     * @return one row per header
     */
    List<Map<String, Object>> headers(final List<DecidedResponseHeaders.Header> headers) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            final DecidedResponseHeaders.Header header = headers.get(i);
            final boolean last = i == headers.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            row.put("varName", header.varName());
            row.put("wireLiteral", header.wireLiteral());
            row.put("headerNameDoc", header.headerNameDoc());
            row.put("kind", header.kind());
            row.put("parser", header.parser() == null ? "" : header.parser());
            row.put("fieldType", header.fieldType());
            row.put("docType", header.docType());
            row.put("descriptions", OptionalBlock.of(header.hasDescription() ? comment(header.description()) : null));
            row.put("examples", OptionalBlock.of(header.hasExample() ? line(header.example()) : null));
            row.put("freezeSuffix", freezeSuffix(header.isArray()));
            row.put("cookieLists", when(header.isArray() && header.isSetCookie()));
            row.put("splitLists", when(header.isArray() && !header.isSetCookie()));
            row.put("scalars", when(!header.isArray()));
            row.put("listSeparator", last ? "" : ", ");
            row.put("lineSeparator", last ? "" : ",");
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> parameterDoc(final CodegenParameter parameter) {
        final Map<String, Object> view = new HashMap<>();
        view.put("descriptions", comments(parameter.description));
        view.put("deprecatedNote", OperationProse.parameterNote(parameter));
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(parameter.vendorExtensions.get("pluralExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            examples.add(Map.of("summary", line(DocExamples.label(example)), "value", line(example.get("value"))));
        }
        view.put("examples", examples);
        return view;
    }

    /**
     * The expression that reads one parameter from the options and wraps its encoding around it, as a call
     * prints it. The base64 and UUID encodings are mutually exclusive, and both close with one parenthesis.
     *
     * @param paramName the name of the option
     * @param module the module name of the generated gem
     * @param base64 whether the value is base64 encoded
     * @param uuid whether the value is validated as a UUID
     * @param safeNav whether the option is read with a safe navigation operator
     * @return the expression
     */
    static String valueExpression(final String paramName, final String module, final boolean base64,
            final boolean uuid, final boolean safeNav) {
        return encodedValue("options" + (safeNav ? "&" : "") + "." + paramName, module, base64, uuid);
    }

    /**
     * Wraps a value read by the given expression in its base64 or UUID encoding, as a call prints it.
     *
     * @param read the expression that reads the value
     * @param module the module name of the generated gem
     * @param base64 whether the value is base64 encoded
     * @param uuid whether the value is validated as a UUID
     * @return the expression
     */
    static String encodedValue(final String read, final String module, final boolean base64, final boolean uuid) {
        final String prefix = "::" + module + "::";
        return (base64 ? prefix + "ObjectSerializer.encode_base64_param(" : "")
                + (uuid ? prefix + "ObjectSerializer.validate_uuid(" : "")
                + read
                + (base64 || uuid ? ")" : "");
    }

    /**
     * The expression that writes one cookie parameter: a content cookie is percent-encoded from its
     * serialized value, and a styled cookie is serialized with its style.
     *
     * @param parameter the cookie parameter
     * @param module the module name of the generated gem
     * @param decided the decided parameter, with its content flag
     * @param style the style of the parameter, or the empty string
     * @return the expression
     */
    static String cookieValue(final CodegenParameter parameter, final String module, final DecidedParameter decided,
            final String style) {
        final String prefix = "::" + module + "::";
        final String option = "options." + Objects.toString(parameter.paramName, "");
        if (decided.queryContent()) {
            return prefix + "ValueSerializer.encode_content_cookie(" + prefix + "ObjectSerializer.serialize("
                    + option + "))";
        }
        return prefix + "ValueSerializer.serialize_styled('"
                + Objects.toString(parameter.vendorExtensions.get("wireLiteral"), "") + "', " + option
                + ", :cookie, '" + DecidedParameter.schemaTagOf(parameter) + "', nil, '" + style + "', "
                + parameter.isExplode + ").to_s";
    }

    /**
     * The expression that fills one path placeholder: a content value is serialized and percent-encoded, and a
     * styled value is serialized with its style, inside the reserved-character wrapper when the spec allows it.
     *
     * @param parameter the path parameter
     * @param module the module name of the generated gem
     * @param decided the decided parameter
     * @param base64 whether the value is base64 encoded
     * @param uuid whether the value is validated as a UUID
     * @return the expression
     */
    static String pathExpression(final CodegenParameter parameter, final String module,
            final DecidedParameter decided, final boolean base64, final boolean uuid) {
        final String prefix = "::" + module + "::";
        final String name = Objects.toString(parameter.paramName, "");
        if (decided.queryContent()) {
            return prefix + "ValueSerializer.encode_path_segment(" + prefix + "ObjectSerializer.serialize(" + name
                    + "))";
        }
        final boolean reserved = decided.pathAllowReserved();
        return (reserved ? prefix + "ValueSerializer.allow_reserved_in_path(" : "")
                + prefix + "ValueSerializer.serialize_styled('"
                + Objects.toString(parameter.vendorExtensions.get("wireLiteral"), "") + "', "
                + encodedValue(name, module, base64, uuid) + ", :path, '"
                + DecidedParameter.schemaTagOf(parameter) + "', nil, '" + Objects.toString(parameter.style, "")
                + "', " + parameter.isExplode + ").to_s"
                + (reserved ? ")" : "");
    }

    /**
     * The expression that fills one form field: its value, inside the reserved-character wrapper when the spec
     * allows it, and inside the multipart part encoding when the field is one part.
     *
     * @param parameter the form parameter
     * @param module the module name of the generated gem
     * @param decided the decided parameter
     * @param value the expression that reads and encodes the value
     * @param reserved whether reserved characters are allowed
     * @return the expression
     */
    static String formValueExpression(final CodegenParameter parameter, final String module,
            final DecidedParameter decided, final String value, final boolean reserved) {
        final String prefix = "::" + module + "::ValueSerializer.";
        final String read = reserved ? prefix + "maybe_allow_reserved(" + value + ", true)" : value;
        if (!OptionalBlock.isSet(decided.partEncoded())) {
            return read;
        }
        final String name = Objects.toString(parameter.baseName, "");
        final Object type = decided.partContentType();
        final List<?> declared = list(decided.partHeaders());
        final List<String> pairs = new ArrayList<>();
        for (final Object entry : declared) {
            final Map<?, ?> header = (Map<?, ?>) entry;
            pairs.add("['" + header.get("name") + "', '" + header.get("value") + "']");
        }
        final DecidedParameter typeOption = decided.partTypeOption();
        final String contentType;
        if (typeOption == null) {
            contentType = OptionalBlock.isSet(type) ? "'" + type + "'" : "nil";
        } else {
            final List<String> allowed = new ArrayList<>();
            for (final String choice : decided.partChoices()) {
                allowed.add("'" + choice + "'");
            }
            contentType = prefix + "part_content_type('" + name + "', options&." + typeOption.getterName() + ", ["
                    + String.join(", ", allowed) + "])";
        }
        final StringBuilder headers = new StringBuilder("[" + String.join(", ", pairs) + "]");
        if (!decided.partHeaderOptions().isEmpty()) {
            headers.insert(0, prefix + "part_headers('" + name + "', ");
            for (final DecidedParameter.PartHeaderOption header : decided.partHeaderOptions()) {
                headers.append(", ['").append(header.name()).append("', options&.")
                        .append(header.option().getterName()).append(']');
            }
            headers.append(')');
        }
        return prefix + "encoded_part(" + read + ", " + contentType + ", " + headers + ", "
                + nestedExpression(decided.partNested()) + ")";
    }

    Map<String, Object> parameter(final CodegenParameter parameter, final String module) {
        final DecidedParameter decided = (DecidedParameter) parameter.vendorExtensions.get("decided");
        final Map<String, Object> view = parameterDoc(parameter);
        if (decided == null) {
            view.put("valueExpression", "options." + Objects.toString(parameter.paramName, ""));
            view.put("cookieValue", "");
            return view;
        }
        view.put("requiredBlocks", when(parameter.required));
        view.put("requiredStringBlocks", when(parameter.required && parameter.isString));
        view.put("valueMissingBlocks", when(!decided.queryRequiredNullable()));
        view.put("requiredNullableQueries", when(decided.queryRequiredNullable()));
        view.put("styledAllowEmptyQueries", when(decided.queryStyledAllowEmpty()));
        view.put("deepObjectQueries", when(decided.queryDeepObject()));
        view.put("contentQueries", when(decided.queryContent()));
        view.put("styledQueries", when(decided.queryStyled()));
        view.put("allowReserved", String.valueOf(decided.allowReserved()));
        final String format = decided.paramCollectionFormat();
        final boolean formatted = format != null && !format.isEmpty();
        view.put("collectionFormatLiteral", formatted ? ":" + parameter.collectionFormat : "nil");
        view.put("style", parameter.style == null ? "" : parameter.style);
        final boolean path = parameter.isPathParam;
        final boolean base64 = path ? parameter.isByteArray : decided.paramByteArray();
        final boolean uuid = !base64 && parameter.isUuid;
        final boolean safeNav = parameter.isFormParam && parameter.required;
        view.put("valueExpression", valueExpression(Objects.toString(parameter.paramName, ""), module, base64, uuid,
                safeNav));
        view.put("cookieValue", cookieValue(parameter, module, decided, Objects.toString(parameter.style, "")));
        view.put("contentValues", when(decided.queryContent()));
        view.put("styledValues", when(!decided.queryContent()));
        view.put("pathExpression", pathExpression(parameter, module, decided, base64, uuid));
        view.put("placeholder", "{" + parameter.vendorExtensions.get("wireLiteral") + "}");
        final boolean cookieStyle = isSet(decided.cookieStyle());
        view.put("styledCookies", when(cookieStyle));
        view.put("plainCookies", when(!cookieStyle));
        final boolean styledForm = OptionalBlock.isSet(decided.formStyled());
        view.put("requiredStyledForms", when(parameter.required && styledForm));
        view.put("requiredPlainForms", when(parameter.required && !styledForm));
        view.put("optionalStyledForms", when(!parameter.required && styledForm));
        view.put("optionalPlainForms", when(!parameter.required && !styledForm));
        final boolean formReserved = Boolean.TRUE.equals(decided.formAllowReserved());
        view.put("formAllowReserved", String.valueOf(formReserved));
        view.put("formValueExpression", formValueExpression(parameter, module, decided,
                Objects.toString(view.get("valueExpression"), ""), formReserved));
        return view;
    }
}
