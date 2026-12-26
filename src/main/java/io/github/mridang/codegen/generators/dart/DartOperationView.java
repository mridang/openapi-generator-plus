package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.auth.AuthenticatorCall;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.PositionalParts;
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
 * What the Dart api templates print for one operation. The templates are logicless: every choice is made
 * here, as a value or as a list of no items or one item that the template loops over.
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "a template view, read when the template asks")
public final class DartOperationView {

    private static final AuthenticatorCall AUTHENTICATOR = new AuthenticatorCall("schemeAuthenticator(const [%s]%s)",
            "requirementAuthenticator(const <List<String>>[%s]%s)", ", scopes: const { %s }", "%s: [%s]",
            DartModelDescriptor.DESCRIPTOR::stringLiteral, "'");

    private final CodegenOperation op;
    private final Map<String, Object> options;

    /**
     * Creates the view.
     *
     * @param op the operation
     * @param options the additional properties of the generator
     */
    public DartOperationView(CodegenOperation op, Map<String, Object> options) {
        this.op = op;
        this.options = options;
    }

    private DecidedOperationView decided() {
        return (DecidedOperationView) Objects.requireNonNull(op.vendorExtensions.get("decided"));
    }

    /** The clause that ends an offset or page list at the flag of the page, empty when the page has none. */
    public String hasMoreClause() {
        final Object pagination = deco().get("pagination");
        final Object property = pagination instanceof Map ? ((Map<?, ?>) pagination).get("hasMoreProperty") : null;
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(
                OptionalBlock.isSet(decided().pagingHasHasMore()), property, " or when its `%s` is false");
    }

    /** The name of the property that says whether a further page follows, as a list of one item when the page has that flag. */
    public List<String> pagingHasMoreName() {
        final Object pagination = deco().get("pagination");
        return OptionalBlock.isSet(decided().pagingHasHasMore())
                ? List.of(Objects.toString(pagination instanceof Map ? ((Map<?, ?>) pagination).get("hasMorePropertyName") : null, ""))
                : List.of();
    }

    /** The expression that reads the items of one page: the page itself when it is the list, else its items property. */
    public String pageItems() {
        final Object pagination = deco().get("pagination");
        return OptionalBlock.isSet(decided().pagingItemsFromBody())
                ? "page"
                : "page." + Objects.toString(pagination instanceof Map ? ((Map<?, ?>) pagination).get("itemsPropertyName") : null, "");
    }

    private Map<?, ?> deco() {
        final Object deco = op.vendorExtensions.get("op");
        return deco instanceof Map ? (Map<?, ?>) deco : Map.of();
    }


    static String doc(@Nullable Object text) {
        return BetterDartCodegen.toDartDocProse(
                DocText.Unescape.DOUBLE_QUOTED.apply(Objects.toString(text, "")));
    }

    static List<String> docBlock(@Nullable Object text) {
        return OptionalBlock.isSet(text) ? List.of(doc(text)) : List.of();
    }



    /** The deprecation annotation, as a line of its own, when the operation is deprecated. */
    public List<String> deprecationLines() {
        return OptionalBlock.of(op.isDeprecated ? "@Deprecated('" + decided().opDeprecationLiteral() + "')" : null);
    }




    /** The type the call completes with. */
    public String resultType() {
        final String type = op.returnType;
        return type == null || type.isEmpty() ? "void" : type;
    }

    /** The declared return type, empty when there is none. */
    public String returnTypeName() {
        return Objects.toString(op.returnType, "");
    }

    /** The declared return type as a line of its own, empty when the operation streams bytes. */
    public List<String> returnTypeLines() {
        return OptionalBlock.isSet(decided().opStreamsBinary()) ? List.of() : List.of(returnTypeName());
    }

    /** Printed when the operation returns a value. */
    public boolean returning() {
        return OptionalBlock.isSet(op.returnType);
    }

    /** The statement that awaits the full result of an operation that returns nothing, empty when it returns a value. */
    public List<String> discardedCallLines() {
        return OptionalBlock.isSet(op.returnType)
                ? List.of()
                : List.of("await " + Objects.toString(deco().get("httpInfoName"), "") + "(" + argumentNames()
                        + contentTypeArgument() + ");");
    }

    private List<Map<?, ?>> arguments() {
        final List<Map<?, ?>> out = new ArrayList<>();
        final Object args = decided().opSignatureArgs();
        if (args instanceof List) {
            for (final Object arg : (List<?>) args) {
                out.add((Map<?, ?>) arg);
            }
        }
        return out;
    }

    private static DecidedArgumentSlot slot(Map<?, ?> argument) {
        return Objects.requireNonNull((DecidedArgumentSlot) argument.get("decidedSlot"));
    }

    private List<String> forms(String form) {
        final List<String> out = new ArrayList<>();
        arguments().forEach(a -> out.add(Objects.toString(slot(a).slotText().get(form), "")));
        return out;
    }

    /** The parameters of the signature, separated. */
    public String parameters() {
        return String.join(", ", forms("parameter"));
    }

    /** The names of the arguments, separated, as a call passes them on. */
    public String argumentNames() {
        return String.join(", ", signatureNames());
    }

    private List<String> signatureNames() {
        final List<String> out = new ArrayList<>();
        arguments().forEach(a -> out.add(Objects.toString(a.get("paramName"), "")));
        return out;
    }

    /** The arguments a page fetch passes on, ahead of the page URL. */
    public List<String> leadingPageArguments() {
        return forms("pageArgument");
    }

    /**
     * The arguments of the call that fetches one page of a cursor, offset or page-number list: the Options
     * object is replaced by the one for the page, so each entry says whether it is that object.
     */
    public List<Map<String, Object>> fetchArguments() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<?, ?> a : arguments()) {
            final boolean isOptions = slot(a).slotOptions();
            final Map<String, Object> entry = new HashMap<>();
            entry.put("separator", out.isEmpty() ? "" : ", ");
            entry.put("pageOptions", OptionalBlock.when(isOptions));
            entry.put("plainNames", isOptions ? List.of() : List.of(Objects.toString(a.get("paramName"), "")));
            out.add(entry);
        }
        return out;
    }

    /** Printed when the signature has an Options argument. */
    public boolean optionsArgument() {
        return arguments().stream().anyMatch(a -> slot(a).slotOptions());
    }

    /** The type of the Options argument, when the caller may leave it out. */
    public List<String> defaultedOptionsTypes() {
        final List<String> out = new ArrayList<>();
        if (!OptionalBlock.isSet(decided().opOptionsParamRequired())) {
            arguments().stream()
                    .filter(a -> slot(a).slotOptions())
                    .forEach(a -> out.add(Objects.toString(a.get("dataType"), "")));
        }
        return out;
    }



    /** The name of the constant that holds the metadata of the operation (D1140). */
    public String metadataName() {
        return "_" + op.operationId + "Metadata";
    }

    /** The metadata block of the documentation, none when there is nothing to say. */
    public List<Map<String, Object>> metadataDocBlocks() {
        final Object lines = deco().get("metadataDocLines");
        final List<String> out = new ArrayList<>();
        for (final Object line : lines instanceof List ? (List<?>) lines : List.of()) {
            out.add(doc(line));
        }
        return out.isEmpty() ? List.of() : List.of(Map.of("lines", out));
    }

    /** The summary as documentation lines. */
    public List<String> summaryDocs() {
        return docBlock(op.summary);
    }

    /** The summary of the method that returns the full result, as documentation lines. */
    public List<String> httpInfoSummaryDocs() {
        return docBlock(OperationProse.withHttpInfo(op.summary, op.operationId));
    }

    /** The notes as documentation lines. */
    public List<String> notesDocs() {
        return docBlock(op.notes);
    }

    /** The note on the scopes of the operation. */
    public List<String> scopeNotes() {
        return OptionalBlock.isSet(decided().opHasScopeSummary())
                ? List.of(Objects.toString(deco().get("scopesNote"), ""))
                : List.of();
    }

    /** The summaries of the responses as documentation lines. */
    public List<String> responseSummaryDocs() {
        final Object summaries = decided().opResponseSummaries();
        final List<String> out = new ArrayList<>();
        if (summaries instanceof List) {
            ((List<?>) summaries).forEach(s -> out.add(doc(s)));
        } else if (OptionalBlock.isSet(summaries)) {
            out.add(doc(summaries));
        }
        return out;
    }

    /** The described parameters, each with its name and its description as documentation lines. */
    public List<Map<String, String>> parameterDocs() {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final CodegenParameter p : op.allParams) {
            if (OptionalBlock.isSet(p.description)) {
                out.add(Map.of("paramName", p.paramName, "text", doc(p.description) + OperationProse.parameterNote(p)));
            }
        }
        return out;
    }

    static String field(Object holder, String name) {
        if (holder instanceof Map) {
            return Objects.toString(((Map<?, ?>) holder).get(name), "");
        }
        try {
            return Objects.toString(holder.getClass().getField(name).get(holder), "");
        } catch (ReflectiveOperationException e) {
            try {
                return Objects.toString(holder.getClass().getMethod(name).invoke(holder), "");
            } catch (ReflectiveOperationException inner) {
                throw new IllegalStateException(inner);
            }
        }
    }

    /**
     * The named examples of the parameters the signature takes, with their texts as documentation lines. A
     * parameter of the Options class documents its examples there.
     */
    public List<Map<String, String>> namedExampleDocs() {
        final List<Map<String, String>> out = new ArrayList<>();
        final List<String> signature = signatureNames();
        for (final CodegenParameter p : op.allParams) {
            if (!(p.vendorExtensions.get("decided") instanceof DecidedParameter decidedParameter)
                    || !signature.contains(p.paramName)) {
                continue;
            }
            final Object examples = decidedParameter.namedExamples();
            if (examples instanceof List) {
                for (final Object example : (List<?>) examples) {
                    out.add(Map.of(
                            "paramName", p.paramName,
                            "summary", doc(field(example, "summary")),
                            "prose", doc(field(example, "description")),
                            "value", BetterDartCodegen.toDartDocLines(field(example, "value"))));
                }
            }
        }
        return out;
    }

    /** The link to the external documentation of the operation. */
    public List<Map<String, String>> externalDocs() {
        if (op.externalDocs == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", Objects.toString(op.externalDocs.getUrl(), ""),
                "text", doc(op.externalDocs.getDescription())));
    }


    /** The examples of the whole operation, with their texts as documentation lines. */
    public List<Map<String, Object>> operationExampleDocs() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object examples = decided().opOperationExamples();
        if (examples instanceof List) {
            for (final Object example : (List<?>) examples) {
                final Map<?, ?> row = (Map<?, ?>) example;
                out.add(Map.of(
                        "heading", Objects.toString(row.get("heading"), ""),
                        "summary", doc(row.get("summary")),
                        "descriptions", OptionalBlock.isSet(row.get("hasDescription"))
                                ? List.of(doc(row.get("description"))) : List.of(),
                        "value", BetterDartCodegen.toDartDocLines(Objects.toString(row.get("value"), ""))));
            }
        }
        return out;
    }


    /** The exposed extensions, with their texts as documentation lines. */
    public List<Map<String, String>> exposedExtensionDocs() {
        final List<Map<String, String>> out = new ArrayList<>();
        final Object extensions = decided().opExposedExtensions();
        if (extensions instanceof List) {
            for (final Object extension : (List<?>) extensions) {
                out.add(Map.of(
                        "name", BetterDartCodegen.toDartDocProse(field(extension, "name")),
                        "value", BetterDartCodegen.toDartDocProse(field(extension, "value"))));
            }
        }
        return out;
    }

    /** The error responses the documentation names, each with the class that is thrown. */
    public List<Map<String, Object>> thrownDocs() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object responses = decided().opErrorResponses();
        if (responses instanceof List) {
            for (final Object response : (List<?>) responses) {
                final Map<?, ?> row = (Map<?, ?>) response;
                final boolean schema = OptionalBlock.isSet(row.get("hasSchema"));
                out.add(Map.of(
                        "status", Objects.toString(row.get("status"), ""),
                        "className", Objects.toString(row.get(schema ? "schemaClassName" : "statusClassName"), ""),
                        "schemaBodies", schema
                                ? List.of(Objects.toString(row.get("schemaName"), "")) : List.of()));
            }
        }
        return out;
    }

    /** The media types the operation accepts, each with the separator that follows it. */
    public List<Map<String, String>> acceptedTypes() {
        return separated(op.produces, "mediaType");
    }

    /** The media types the operation declares for its request, each with the separator that follows it. */
    public List<Map<String, String>> declaredTypes() {
        return separated(op.consumes, "mediaType");
    }

    static List<Map<String, String>> separated(@Nullable Object value, String key) {
        final List<Map<String, String>> out = new ArrayList<>();
        if (value instanceof List) {
            final List<?> rows = (List<?>) value;
            for (int i = 0; i < rows.size(); i++) {
                out.add(Map.of(
                        key, field(Objects.requireNonNull(rows.get(i)), key),
                        "separator", i == rows.size() - 1 ? "" : ", "));
            }
        }
        return out;
    }

    /** Printed when the request body is sent as raw bytes. */
    public boolean rawBody() {
        final Object body = op.bodyParam == null ? null : op.bodyParam.vendorExtensions.get("decided");
        return body instanceof DecidedParameter decidedParameter && OptionalBlock.isSet(decidedParameter.paramBinary());
    }

    /** The raw flag of a request body sent as bytes, as a line of its own, empty otherwise. */
    public List<String> rawBodyLines() {
        return rawBody() ? List.of("rawBody: true,") : List.of();
    }

    /** The record separator flag of a stream, as a line of its own, empty when the stream is not record separated. */
    public List<String> recordSeparatedLines() {
        return OptionalBlock.isSet(decided().opStreamRecordSeparated()) ? List.of("recordSeparated: true,") : List.of();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided(), this);
    }

    /** Printed when the operation is not stream only, so it has a method that completes with the full result. */
    public boolean bufferedCall() {
        return !OptionalBlock.isSet(decided().opStreamOnly());
    }

    /** Printed when the request content type is checked against the declared types, which a media range is not. */
    public boolean declaredTypeCheck() {
        return !OptionalBlock.isSet(decided().opHasMediaRangeConsumes());
    }

    /** What the call passes as its authenticator. */
    public String authArgument() {
        if (schemeSecured()) {
            return "auth";
        }
        return OptionalBlock.isSet(decided().opSecurityNone()) ? "noAuth" : "null";
    }


    /** The method of the base class that opens the typed stream. */
    public String streamInvoker() {
        return OptionalBlock.isSet(decided().opStreamsSse()) ? "invokeForSse" : "invokeForJsonLines";
    }

    private boolean streamOnly() {
        return OptionalBlock.isSet(decided().opStreamOnly());
    }

    private boolean urlPaged() {
        return OptionalBlock.isSet(decided().pagingUrlPaged());
    }

    /** The public method the call belongs to: the stream method when the operation has no other. */
    public String methodName() {
        return streamOnly() ? Objects.toString(deco().get("streamMethodName"), "") : Objects.toString(op.operationId, "");
    }

    /** The private method that checks the arguments of the operation and describes its call. */
    public String callName() {
        return "_" + Objects.toString(deco().get("helperName"), "") + "Call";
    }

    /** The parameters of the private methods: those of the operation, all of them positional, then the URL of the page. */
    public List<String> leadingParameters() {
        return callList(forms("parameter"), "String? requestContentType", "StreamOptions? streamOptions", "String? pageUrl");
    }

    /** The arguments a public method passes to the private methods: its own, and no page URL. */
    public List<String> leadingArgumentNames() {
        return callList(signatureNames(), "requestContentType", "streamOptions", "null");
    }

    /** The arguments of the call whose result is decoded, which is the page at the URL when there is one. */
    public String resultArguments() {
        return String.join(", ", callList(signatureNames(), "requestContentType", "streamOptions", "pageUrl"));
    }

    private List<String> callList(List<String> own, String contentType, String streamOptions, String pageUrl) {
        final List<String> out = new ArrayList<>(own);
        if (OptionalBlock.isSet(decided().opHasMultipleConsumes())) {
            out.add(contentType);
        }
        if (streamOnly()) {
            out.add(streamOptions);
        }
        if (urlPaged()) {
            out.add(pageUrl);
        }
        return out;
    }

    /** The parameters of the methods that build the request or hand over the unread response: those of the operation. */
    public String requestParameters() {
        return parameters() + (streamOnly() ? ", [" + streamParameters() + "]" : contentTypeParameter());
    }

    /** Whether the stream of the operation is one of server-sent events, as Dart writes it. */
    public String eventStream() {
        return Boolean.toString(OptionalBlock.isSet(decided().opStreamsSse()));
    }

    /** The parameters inside the stream method's optional list: the request content type when the operation declares several, then the stream options. */
    public String streamParameters() {
        return (OptionalBlock.isSet(decided().opHasMultipleConsumes()) ? "String? requestContentType, " : "")
                + "StreamOptions? streamOptions";
    }

    /** The optional content type parameter of a method that returns the full result, empty when the operation declares one type. */
    public String contentTypeParameter() {
        return OptionalBlock.isSet(decided().opHasMultipleConsumes()) ? ", [String? requestContentType]" : "";
    }

    /** The Dart expression of the content type the call sends: the caller's choice when the operation declares several, else the first type. */
    public String contentTypeExpression() {
        final String effective = Objects.toString(deco().get("effectiveConsumes"), "");
        return OptionalBlock.isSet(decided().opHasMultipleConsumes())
                ? "requestContentType ?? '" + effective + "'"
                : "'" + effective + "'";
    }

    /** The content type argument a method passes on to the full-result method, empty when the operation declares one type. */
    public String contentTypeArgument() {
        return OptionalBlock.isSet(decided().opHasMultipleConsumes()) ? ", requestContentType" : "";
    }

    /** The doc lines of the server and the options argument, without the one the signature does not have. */
    public List<String> optionsDocLines() {
        final List<String> out = new ArrayList<>();
        if (serverSelection()) {
            out.add("`server` " + OperationProse.server("null"));
        }
        if (optionsArgument()) {
            out.add("`options` " + optionsDoc());
        }
        return out;
    }

    /** The expression that holds the options of a page fetch, empty when the signature has no options argument. */
    public List<String> pageOptionsExpressions() {
        if (!optionsArgument()) {
            return List.of();
        }
        final StringBuilder expression = new StringBuilder("options");
        for (final String type : defaultedOptionsTypes()) {
            expression.append(" ?? const ").append(type).append("()");
        }
        return List.of(expression.toString());
    }

    /** The doc text of the options argument: the per-call settings, and the parameters when the operation has optional ones. */
    public String optionsDoc() {
        return decided().opOptionsDoc();
    }

    /** The base-class call that performs a non-stream operation: the binary stream helper, or the typed result helper. */
    public String invokeCall() {
        return OptionalBlock.isSet(decided().opStreamsBinary())
                ? "invokeForStream"
                : "invokeForResult<" + resultType() + ">";
    }

    /** The retry count argument of the call: the one of its options, or 0 when the document turns retries off. */
    public String maxRetriesArgument() {
        return decided().callNeverRetries()
                ? "0"
                : "options" + Objects.toString(deco().get("optionsSafeAccess"), "") + ".maxRetries";
    }

    /** The rawQuery argument of the call: a page fetch that has its own URL sends no query of its own. */
    public String rawQueryArgument() {
        return (urlPaged() ? "pageUrl != null ? null : " : "") + optionsValue("rawQuery");
    }

    /** The requestUrl argument of the call: a page fetch that has its own URL goes there instead. */
    public String requestUrlArgument() {
        return (urlPaged() ? "pageUrl ?? " : "") + optionsValue("requestUrl");
    }

    private String optionsValue(String name) {
        return "options" + Objects.toString(deco().get("optionsSafeAccess"), "") + "." + name;
    }

    /** The decoder of a stream of models that have one of their own. */
    public List<String> ownItemDecoders() {
        final Object decode = deco().get("streamItemDecode");
        return OptionalBlock.isSet(decided().opStreamTyped()) && OptionalBlock.isSet(deco().get("streamItemIsModel")) && OptionalBlock.isSet(decode)
                ? List.of(Objects.toString(decode)) : List.of();
    }

    /** Printed when the stream items are models that decode through their factory. */
    public boolean factoryItemDecoder() {
        return OptionalBlock.isSet(decided().opStreamTyped()) && OptionalBlock.isSet(deco().get("streamItemIsModel"))
                && !OptionalBlock.isSet(deco().get("streamItemDecode"));
    }

    /** Printed when the stream items are not models. */
    public boolean rawItemDecoder() {
        return OptionalBlock.isSet(decided().opStreamTyped()) && !OptionalBlock.isSet(deco().get("streamItemIsModel"));
    }

    /** The model a stream decodes through its factory, as a list of one item, empty otherwise. */
    public List<String> factoryItemTypes() {
        return factoryItemDecoder() ? List.of(Objects.toString(deco().get("streamItem"), "")) : List.of();
    }

    /** The item type of a stream that is not of models, as a list of one item, empty otherwise. */
    public List<String> rawItemTypes() {
        return rawItemDecoder() ? List.of(Objects.toString(deco().get("streamItem"), "")) : List.of();
    }

    /** The event that ends a server-sent event stream, when one is configured. */
    public List<String> terminators() {
        return OptionalBlock.isSet(decided().opStreamsSse()) && OptionalBlock.isSet(options.get("hasSseTerminator"))
                ? List.of(Objects.toString(options.get("sseTerminator"), "")) : List.of();
    }




    /** Printed when each success status decodes as its own type. */
    public boolean decodedByStatus() {
        return !OptionalBlock.isSet(decided().opStreamsBinary()) && OptionalBlock.isSet(decided().opHasMultiple2xx());
    }

    /** The statement that decodes the one success type, when there is one. */
    public List<String> returnDeserializers() {
        return !OptionalBlock.isSet(decided().opStreamsBinary()) && !OptionalBlock.isSet(decided().opHasMultiple2xx())
                && OptionalBlock.isSet(op.returnType)
                ? List.of(Objects.toString(deco().get("returnDeserialize"), "")) : List.of();
    }

    /** The success responses, each saying whether it covers the whole range or one status. */
    public List<Map<String, Object>> successRows() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object rows = decided().opSuccessResponses();
        if (rows instanceof List) {
            for (final Object item : (List<?>) rows) {
                final Map<?, ?> row = (Map<?, ?>) item;
                final boolean range = OptionalBlock.isSet(row.get("isRange"));
                out.add(Map.of(
                        "statusTest", range
                                ? "statusCode >= 200 && statusCode < 300"
                                : "statusCode == " + Objects.toString(row.get("statusCode"), ""),
                        "decodeText", Objects.toString(row.get("decodeText"), "")));
            }
        }
        return out;
    }










    /** Printed when the next URL of a page is typed as a Uri. */
    public boolean nextUrlIsUri() {
        final Object pagination = deco().get("pagination");
        return pagination instanceof Map && OptionalBlock.isSet(((Map<?, ?>) pagination).get("nextUrlIsUri"));
    }

    /** The accessor that turns a next URL typed as a Uri into the text the page fetch takes, empty otherwise. */
    public String nextUrlAccessor() {
        return nextUrlIsUri() ? "?.toString()" : "";
    }

    /** Printed when the operation declares security schemes. */
    public boolean schemeSecured() {
        return OptionalBlock.isSet(decided().opHasSecuritySchemes());
    }

    /** The lookup of the credential of a secured operation, with the scopes it asks for. */
    public String authenticatorCall() {
        return AUTHENTICATOR.of(decided());
    }

    /** Printed when the operation has servers of its own to choose from. */
    public boolean serverSelection() {
        return op.servers != null && !op.servers.isEmpty();
    }

    /** Printed when the operation has cookie parameters. */
    public boolean cookiesFlag() {
        return op.cookieParams != null && !op.cookieParams.isEmpty();
    }

    /** Printed when the request body is built from form fields. */
    public boolean formFlag() {
        return op.getHasFormParams();
    }

    /** The names of the form fields that are sent as raw bytes. */
    public List<String> binaryFormFields() {
        final List<String> out = new ArrayList<>();
        for (final CodegenParameter p : op.formParams) {
            final Object parameter = p.vendorExtensions.get("decided");
            if (parameter instanceof DecidedParameter decidedParameter && OptionalBlock.isSet(decidedParameter.paramBinary())) {
                out.add(p.paramName);
            }
        }
        return out;
    }

    /** The name of the body argument, when the body is one argument (an ordered multipart body is not, D287). */
    public List<String> bodyNames() {
        return !op.getHasFormParams() && op.bodyParam != null && !PositionalParts.isOrdered(op.bodyParam)
                ? List.of(op.bodyParam.paramName) : List.of();
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Dart expression of each leading
     * position's encoding (with the separator before it) and of the later positions'. Empty when none.
     */
    public List<Map<String, Object>> orderedTable() {
        if (!PositionalParts.isOrdered(op.bodyParam)) {
            return List.of();
        }
        return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(op.bodyParam,
                described -> partEncodingExpression(described), "", "null"));
    }

    /**
     * The Dart expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the {@code NestedEncoding} constructor call, or {@code "null"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "null";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + DartModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "': "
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
        return "NestedEncoding(<String, PartEncoding>{" + String.join(", ", named) + "}, <PartEncoding>["
                + String.join(", ", prefix) + "], " + (item == null ? "null" : partEncodingExpression(asStringMap(item)))
                + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The PartEncoding constructor call of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "null" : "'" + DartModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("'" + DartModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "': '"
                        + DartModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "'");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(described.get(PositionalParts.NESTED));
        return "PartEncoding(" + type + ", <String, String>{" + String.join(", ", pairs) + "}" + nested + ")";
    }

    /** Printed when the operation sends no body. */
    public boolean noBodyFlag() {
        return !op.getHasFormParams() && op.bodyParam == null;
    }

    /** The null request body, as a list of one item, when the operation sends no body. */
    public List<String> nullBodyLines() {
        return noBodyFlag() ? List.of("null") : List.of();
    }

    /** The form body as the request body, as a list of one item, when the operation declares one content type. */
    public List<String> formRequestBodyLines() {
        return OptionalBlock.isSet(decided().opHasMultipleConsumes()) ? List.of() : List.of("formBody");
    }

    /** A blank doc line before the operation examples, as a list of one item when the operation has examples. */
    public List<Boolean> operationExampleGap() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasOperationExamples()));
    }

    /** A blank doc line before the extensions, as a list of one item when the operation exposes extensions. */
    public List<Boolean> exposedExtensionGap() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasExposedExtensions()));
    }



    /** The prefixes of the declared media ranges, each with the separator that follows it. */
    public List<Map<String, String>> mediaRangePrefixes() {
        return separated(decided().opMediaRangePrefixes(), "prefix");
    }

    /**
     * How one query parameter is written: exactly one of the three lists has an item.
     *
     * @param requiredNullable whether the parameter is required and may be null
     * @param allowEmptyValue whether the parameter may be sent empty
     * @param deepObject whether the parameter is styled as a deep object
     * @return the lists the template loops over
     */
    static Map<String, List<Boolean>> query(boolean requiredNullable, boolean allowEmptyValue, boolean deepObject) {
        return Map.of(
                "requiredNullable", OptionalBlock.when(requiredNullable),
                "allowEmpty", OptionalBlock.when(!requiredNullable && allowEmptyValue),
                "deepObject", OptionalBlock.when(!requiredNullable && !allowEmptyValue && deepObject),
                "plain", OptionalBlock.when(!requiredNullable && !allowEmptyValue && !deepObject));
    }

    /**
     * Puts on each query parameter of the operation how it is written.
     *
     * @param op the operation, with its parameters decided
     */
    static void decideQueryParameters(CodegenOperation op) {
        for (final CodegenParameter p : op.queryParams) {
            final DecidedParameter parameter = (DecidedParameter) Objects.requireNonNull(p.vendorExtensions.get("decided"));
            if (parameter.queryString()) {
                p.vendorExtensions.put("dartQuery", Map.of());
                continue;
            }
            p.vendorExtensions.put("dartQuery", query(
                    OptionalBlock.isSet(parameter.queryRequiredNullable()), p.isAllowEmptyValue, OptionalBlock.isSet(parameter.queryDeepObject())));
        }
    }
}
