package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.operation.OperationProse;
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
import java.util.function.Predicate;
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


    @Nullable
    private static String text(@Nullable Object value) {
        return OptionalBlock.isSet(value) ? String.valueOf(value) : null;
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
        return OptionalBlock.isSet(decided().opStreamOnly());
    }

    private boolean isUrlPaged() {
        return OptionalBlock.isSet(decided().pagingUrlPaged());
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
    public boolean contentTypeOptions() {
        return OptionalBlock.isSet(op.vendorExtensions.get("hasMultipleConsumes"));
    }

    /** One item when the call options include the options of every stream. */
    public boolean streamOptions() {
        return OptionalBlock.isSet(decisions().get("streamOnly"));
    }

    /** One item when the call options include the reconnection options of an event stream. */
    public boolean reconnectionOptions() {
        return OptionalBlock.isSet(decisions().get("streamOnly")) && OptionalBlock.isSet(decisions().get("streamsSse"));
    }

    /** The type each item of the stream is decoded as, when the stream is typed. */
    @javax.annotation.Nullable
    public String typedDecoders() {
        return OptionalBlock.isSet(decisions().get("streamTyped"))
                ? Objects.toString(decisions().get("streamItem"), "") : null;
    }

    /** The values of this view by name, as blocks of one item or none. */
    public java.util.Map<String, List<Object>> opt() {
        return io.github.mridang.codegen.generators.DecidedFlags.value(this);
    }

    /** One item when the items of the stream are delivered as text. */
    public boolean textDecoders() {
        return !OptionalBlock.isSet(decisions().get("streamTyped"));
    }

    /** One item when the transport returns the response as an unread stream. */
    public boolean streamedCalls() {
        return OptionalBlock.isSet(decisions().get("streamsBinary"));
    }

    /** One item when the transport returns the response read into memory. */
    public boolean bufferedCalls() {
        return !OptionalBlock.isSet(decisions().get("streamsBinary"));
    }

    /** One item when the success body is decoded by the status that arrived. */
    public boolean statusDecoding() {
        return OptionalBlock.isSet(decisions().get("hasMultiple2xx"));
    }

    /** One item when the success body has one schema. */
    public boolean plainDecoding() {
        return !OptionalBlock.isSet(decisions().get("hasMultiple2xx"));
    }

    private Map<?, ?> pagination() {
        final Object pagination = decisions().get("pagination");
        return pagination instanceof Map ? (Map<?, ?>) pagination : Map.of();
    }

    /** The body type and the property that says whether another page exists, when the page has one. */
    public List<Map<String, String>> pageFlags() {
        return OptionalBlock.isSet(pagination().get("hasHasMore"))
                ? List.of(Map.of("type", Objects.toString(op.returnType, ""),
                        "property", Objects.toString(pagination().get("hasMorePropertyName"), "")))
                : List.of();
    }

    /** One item when a page does not say whether another page exists. */
    public boolean unflaggedPages() {
        return !OptionalBlock.isSet(pagination().get("hasHasMore"));
    }

    /** One item when the operation returns a value. */
    public boolean valueResults() {
        return op.returnType != null;
    }

    /** The assignment the quickstart makes of the call: the value and the error, or the error alone. */
    public String resultAssignment() {
        return valueResults() ? "result, err :=" : "err =";
    }

    /** The word nil the page list prints when no page flag says whether another page exists. */
    public String unflaggedNil() {
        return unflaggedPages() ? "nil" : "";
    }

    /** The methods that hand over the request and the unread response, for the list the client test checks. */
    private String companionMethodNames() {
        return "\"" + decisions().get("asRequestName") + "\", "
                + (OptionalBlock.isSet(decisions().get("hasStreamingResponse"))
                        ? "\"" + decisions().get("streamingResponseName") + "\", " : "");
    }

    /** The method names of an operation in the list the client test checks, beside the name of its stream method. */
    public String plainMethodNames() {
        return plainMethodsFlag() ? "\"" + op.operationId + "\", \"" + decisions().get("httpInfoName") + "\", "
                + companionMethodNames() : "\"" + decisions().get("asRequestName") + "\", ";
    }

    /** The name of the private method that checks the arguments of the operation and describes its call. */
    public String paramsName() {
        final String method = Objects.toString(decisions().get("helperName"), "");
        return method.isEmpty() ? "" : method.substring(0, 1).toLowerCase(java.util.Locale.ROOT)
                + method.substring(1) + "Params";
    }

    /** The blank the skills print for a discarded value: the value's place, or nothing when there is none. */
    public String resultDiscard() {
        return valueResults() ? "_, " : "";
    }

    /** The line the quickstart prints the outcome with: the value, or the word done when there is none. */
    public String resultPrint() {
        return valueResults() ? "fmt.Println(result)" : "fmt.Println(\"done\")";
    }

    /** The name of the stream method, when the operation only streams. */
    public List<String> streamMethods() {
        return OptionalBlock.of(OptionalBlock.isSet(decisions().get("streamOnly"))
                ? Objects.toString(decisions().get("streamMethodName"), "") : null);
    }

    /** One item when the operation has the plain method and its WithHTTPInfo variant. */
    public boolean plainMethodsFlag() {
        return !OptionalBlock.isSet(decisions().get("streamOnly"));
    }

    /** The OAuth scopes the operation names as the document's summary, or the word none when it names none. */
    public String scopeText() {
        return OptionalBlock.isSet(decisions().get("hasScopeSummary"))
                ? Objects.toString(decisions().get("scopeSummary"), "") : "none";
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
    public List<Boolean> snippetModelImportLines() {
        return OptionalBlock.when(modelBody());
    }

    /** One item when a usage snippet of the operation imports the options structs. */
    public List<Boolean> snippetOptionsImportLines() {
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
                    "typeText", (Boolean.TRUE.equals(arg.get("nullable")) ? "*" : "")
                            + (modelBody() ? "models." : "") + Objects.toString(arg.get("dataType"), ""));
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

    /** The result type inside the ApiResult wrapper: the return type, or any when there is none. */
    public String resultType() {
        return op.returnType != null ? op.returnType : "any";
    }

    /** The return types of a signature: the pointer or the value, each with the comma that follows it. */
    public String signatureReturns() {
        return (pointerReturns() != null ? "*" + pointerReturns() + ", " : "")
                + (valueReturns().isEmpty() ? "" : valueReturns().getFirst() + ", ");
    }

    /** The zero values an error return starts with: nil for a pointer, empty for a value. */
    public String zeroPrefix() {
        return (pointerReturns() != null ? "nil, " : "") + (valueReturns().isEmpty() ? "" : "empty, ");
    }

    /** The zero value a body-returning call gives with its error: empty for a value, nil for a pointer. */
    public String zeroValue() {
        return (emptyZeros() ? "empty" : "") + (nilZeros() ? "nil" : "");
    }

    /** The star that dereferences the decoded body when the method returns a value. */
    public String dereference() {
        return emptyZeros() ? "*" : "";
    }

    /** The transport call the operation makes: the streamed or the buffered one, with the open parenthesis. */
    public String callHead() {
        return (streamedCalls() ? "streamed, err := a.invokeApiForStream(" : "")
                + (bufferedCalls() ? "response, err := a.invokeApi(" : "");
    }

    /** The call that reads the options of a call; the retries are fixed at none when the document turns them off. */
    public String settingsCall() {
        return "newCallSettings(callOptions" + (decided().callNeverRetries() ? ", WithMaxRetries(0)" : "") + ")";
    }

    /** The authentication argument of the call: the noAuth sentinel, or nil for the client's own. */
    public String authArgument() {
        return (noAuth() ? "noAuth" : "") + (clientAuth() ? "nil" : "");
    }

    /** The content type the request names when the caller chooses it. */
    public String contentTypeHead() {
        return chosenContentTypes() ? "requestContentTypeValue" : "";
    }

    /** The decoder argument of a stream: the typed item decoder, or the text decoder. */
    public String decoderArgument() {
        return (typedDecoders() != null ? "decodeItem[" + typedDecoders() + "]" : "")
                + (textDecoders() ? "decodeText" : "");
    }

    /** The call that decodes a successful body: by the status that arrived, or plainly. */
    public String decodeCall() {
        return (statusDecoding() ? "decodeSuccess(response.StatusCode, []byte(response.Body), &data)" : "")
                + (plainDecoding() ? "deserialize([]byte(response.Body), &data)" : "");
    }

    /** The call options that the operation's content type and stream add to the list of every operation. */
    public String callOptionsNote() {
        return (contentTypeOptions() ? ", WithRequestContentType" : "")
                + (streamOptions() ? ", WithIdleTimeout and WithMaxEventBytes" : "")
                + (reconnectionOptions()
                        ? ", and for the reconnections WithMaxReconnects, WithReconnectDelay and WithLastEventID" : "");
    }

    /** The return type, when the method returns a pointer to it. */
    @javax.annotation.Nullable
    public String pointerReturns() {
        return byValue() ? null : op.returnType;
    }

    /** The return type, when the method returns it by value. */
    public List<String> valueReturns() {
        return OptionalBlock.of(byValue() ? op.returnType : null);
    }

    /** One item when the zero value the method returns with an error is the empty value of the type. */
    public boolean emptyZeros() {
        return byValue();
    }

    /** One item when the zero value the method returns with an error is nil. */
    public boolean nilZeros() {
        return !byValue();
    }

    private boolean unauthenticated() {
        return !op.hasAuthMethods && OptionalBlock.isSet(decisions().get("securityNone"));
    }

    /** One item when the operation is declared to take no authentication. */
    public boolean noAuth() {
        return unauthenticated();
    }

    /** One item when the operation takes the authentication of the client. */
    public boolean clientAuth() {
        return !unauthenticated();
    }

    /** One item when the caller chooses the content type of the request. */
    public boolean chosenContentTypes() {
        return OptionalBlock.isSet(op.vendorExtensions.get("hasMultipleConsumes"));
    }

    /** The content type of the request, when the operation fixes it. */
    public List<String> fixedContentTypes() {
        return OptionalBlock.isSet(op.vendorExtensions.get("hasMultipleConsumes")) ? List.of()
                : List.of(Objects.toString(decisions().get("effectiveConsumes"), ""));
    }

    /** The sentence that describes the paging method: the summary of the operation, or what the method does. */
    public String pageSummary() {
        final String summary = text(op.summary);
        return summary != null ? summary
                : "lists " + Objects.toString(op.operationId, "")
                        + " one page at a time";
    }

    /** One item when the operation only streams. */
    public boolean streaming() {
        return isStream();
    }

    /** One item when the operation only streams, for the method its interface declares. */
    public List<Boolean> streamInterfaceLines() {
        return OptionalBlock.when(isStream());
    }

    /** One item when the operation is an ordinary call. */
    public boolean unary() {
        return !isStream();
    }


    /** One item when the operation is deprecated. */
    public boolean deprecations() {
        return decided().opDeprecated();
    }

    /** One item when the response is an unread byte stream. */
    public boolean binaryStreams() {
        return OptionalBlock.isSet(decided().opStreamsBinary());
    }


    /** One item when the operation streams JSON lines, which its call returns through the decoder. */
    public List<Boolean> jsonLinesReturnLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opStreamsJsonLines()));
    }

    /** The data value that ends the event stream, when one is configured. */
    public List<String> sseTerminators() {
        return OptionalBlock.of(sseTerminator);
    }

    /** One item when no data value ends the event stream, so the call returns without a terminator. */
    public List<Boolean> sseUnterminatedLines() {
        return OptionalBlock.when(sseTerminator == null);
    }

    /** The line that scopes the operation's scope summary, when the operation names scopes. */
    public List<Boolean> scopeNoteLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasScopeSummary()));
    }

    /** The separator line that comes before the examples of the operation, when it has any. */
    public List<Boolean> operationExamplesLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasOperationExamples()));
    }

    /** The separator line that comes before the extensions of the operation, when it has any. */
    public List<Boolean> exposedExtensionsLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasExposedExtensions()));
    }

    /** The summary of the operation, when it has one. */
    public List<String> summaries() {
        return OptionalBlock.of(text(op.summary));
    }

    private List<?> metadataRows(String key) {
        final Object decorators = op.vendorExtensions.get("op");
        final Object rows = decorators instanceof Map ? ((Map<?, ?>) decorators).get(key) : null;
        return rows instanceof List ? (List<?>) rows : List.of();
    }

    /** Whether this method is the one that declares the metadata of its operation (D1140). */
    public boolean declaresMetadata() {
        return !metadataRows("metadataDeclarations").isEmpty();
    }

    /** Whether the operation has a metadata block in its documentation. */
    public boolean metadataDoc() {
        return !metadataRows("metadataDocLines").isEmpty();
    }

    /** The lines of the metadata block of the documentation, each on one line of a comment. */
    public List<String> metadataDocLines() {
        final List<String> out = new ArrayList<>();
        for (final Object line : metadataRows("metadataDocLines")) {
            out.add(doc.singleLine(String.valueOf(line)));
        }
        return out;
    }

    /** The notes of the operation as a comment, when it has them. */
    public List<String> notesComments() {
        final String notes = text(op.notes);
        return OptionalBlock.of(notes == null ? null : doc.comment(notes));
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
                rows.add(Map.of("paramName", p.paramName, "line", doc.line(description) + OperationProse.parameterNote(p)));
            }
        }
        return rows;
    }

    /** The described path parameters, then the described body, each with its one-line description. */
    public List<Map<String, Object>> argumentDocs() {
        return parameterDocs(arguments());
    }

    /** The named examples of the path parameters and of the body, each on one line. */
    public List<Map<String, Object>> argumentExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final CodegenParameter p : arguments()) {
            for (final Map<String, Object> example : exampleRows(p.vendorExtensions.get("pluralExamples"), doc)) {
                example.put("paramName", p.paramName);
                examples.add(example);
            }
        }
        return examples;
    }

    /** The named examples of one parameter: the label and the value of each. */
    static List<Map<String, Object>> exampleRows(@Nullable Object declared, DocText doc) {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Map<String, Object> example : rows(declared)) {
            final Map<String, Object> row = new HashMap<>();
            row.put("label", doc.line(DocExamples.label(example)));
            row.put("value", doc.line(Objects.toString(example.get("value"), "")));
            examples.add(row);
        }
        return examples;
    }

    private List<CodegenParameter> arguments() {
        final List<CodegenParameter> parameters = new ArrayList<>(op.pathParams);
        final Object body = decided().opBodyParameter();
        if (body instanceof CodegenParameter codegenParameter) {
            parameters.add(codegenParameter);
        }
        return parameters;
    }

    private boolean takes(final Predicate<DecidedArgumentSlot> kind) {
        for (final Map<String, Object> slot : rows(decided().opSignatureArgs())) {
            if (kind.test((DecidedArgumentSlot) Objects.requireNonNull(slot.get("decidedSlot")))) {
                return true;
            }
        }
        return false;
    }

    /** The description of the per-call settings, which Go passes apart from the parameters. */
    public String callOptionsDoc() {
        return OperationProse.options(false);
    }

    /** The comment that describes the server argument, when the signature takes one. */
    public List<String> serverDocLines() {
        return OptionalBlock.of(takes(DecidedArgumentSlot::slotServer)
                ? "param server: " + OperationProse.server("nil") : null);
    }

    /** The comment that marks a deprecated operation on the interface of its group. */
    public List<String> interfaceDeprecations() {
        return OptionalBlock.of(deprecations() ? "Deprecated: " + decided().opDeprecationDoc() : null);
    }

    /**
     * The comment that describes the options argument of the signature: the fields it holds, or that
     * it holds no parameters. Nothing is printed when the signature takes no options.
     */
    public List<String> optionsDocLines() {
        if (!takes(DecidedArgumentSlot::slotOptions)) {
            return List.of();
        }
        return OptionalBlock.of("param options: " + (OptionalBlock.isSet(decided().opHasOptionsParam())
                ? OperationProse.PARAMETERS : OperationProse.NO_PARAMETERS));
    }


    /** The examples of the operation, each with its description as a comment when it has one. */
    public List<Map<String, Object>> examples() {
        final List<Map<String, Object>> examples = rows(decided().opOperationExamples());
        for (final Map<String, Object> example : examples) {
            example.put("descriptionComments", OptionalBlock.of(OptionalBlock.isSet(example.get("hasDescription"))
                    ? doc.comment(Objects.toString(example.get("description"), "")) : null));
        }
        return examples;
    }



    /** The declared error responses, each in the list that matches whether it has a body schema. */
    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> responses = rows(decided().opErrorResponses());
        for (final Map<String, Object> response : responses) {
            final boolean schema = OptionalBlock.isSet(response.get("hasSchema"));
            response.put("declaration", schema
                    ? Objects.toString(response.get("schemaClassName"), "") + ", whose Body is a "
                            + Objects.toString(response.get("schemaName"), "")
                    : Objects.toString(response.get("statusClassName"), ""));
        }
        return responses;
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
    public boolean returningNothingFlag() {
        return returned() == null;
    }

    /** The type whose zero value needs a variable, when the result is returned by value. */
    @javax.annotation.Nullable
    public String emptyValues() {
        return Boolean.TRUE.equals(op.vendorExtensions.get("returnByValue")) ? op.returnType : null;
    }

    /** The type that is decoded from the response body, when the body is buffered and decoded. */
    @javax.annotation.Nullable
    public String decodedResults() {
        return OptionalBlock.isSet(decided().opStreamsBinary()) ? null : returned();
    }

    /** One item when the body is buffered and the operation returns nothing. */
    public boolean emptyResults() {
        return !OptionalBlock.isSet(decided().opStreamsBinary()) && returned() == null;
    }

    /** One item when the request is sent by the method that fetches one page of a URL-paged list. */
    public boolean urlPagedFlag() {
        return isUrlPaged();
    }

    /** One item when the request is sent by the WithHTTPInfo method itself. */
    public List<Boolean> directlySentLines() {
        return OptionalBlock.when(!isUrlPaged());
    }


    private List<Map<String, Object>> successResponses(boolean ranges) {
        final List<Map<String, Object>> responses = rows(decided().opSuccessResponses());
        responses.removeIf(response -> OptionalBlock.isSet(response.get("isRange")) != ranges);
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
    public boolean serverOverridesFlag() {
        return op.servers != null && !op.servers.isEmpty();
    }

    /** One item when a required parameter is carried on the options. */
    public boolean requiredOptionsFlag() {
        return OptionalBlock.isSet(op.vendorExtensions.get("hasRequiredOptionsParam"));
    }

    private static Map<String, Object> guard(CodegenParameter p, boolean nullableText, boolean text,
            boolean file, boolean array) {
        final Map<String, Object> guard = new HashMap<>();
        guard.put("missingName", Objects.toString(p.vendorExtensions.get("missingName"), ""));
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
        return p.required && OptionalBlock.isSet(decided(p).emptyTextGuard());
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
    public boolean cookiesFlag() {
        return !op.cookieParams.isEmpty();
    }


    /** The name of the argument that is the request body, when one is (an ordered body is not, D287). */
    @javax.annotation.Nullable
    public String argumentBodies() {
        return !decided().opFormFields() && !op.getHasFormParams() && op.bodyParam != null
                && !PositionalParts.isOrdered(op.bodyParam) ? op.bodyParam.paramName : null;
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Go expression of each leading
     * position's encoding and of the later positions'. Empty when the body is not ordered.
     */
    public List<Map<String, Object>> orderedTable() {
        if (!PositionalParts.isOrdered(op.bodyParam) || decided().opFormFields() || op.getHasFormParams()) {
            return List.of();
        }
        return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(op.bodyParam,
                described -> partEncodingExpression(described), "&", "nil"));
    }

    /** The partEncoding literal of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "" : GoModelDescriptor.DESCRIPTOR.stringBody(contentType.toString());
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("{\"" + GoModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "\", \""
                        + GoModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\"}");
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
                named.add("\"" + GoModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\": "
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

    /** One item when the operation sends no body. */
    public List<Boolean> absentBodyLines() {
        return OptionalBlock.when(!decided().opFormFields() && !op.getHasFormParams() && op.bodyParam == null);
    }

    /** One item when the operation declares one media type or none, so the request keeps the exact type. */
    public List<Boolean> exactContentTypeLines() {
        return OptionalBlock.when(!OptionalBlock.isSet(decided().opHasMediaRangeConsumes()));
    }

    /** One item when the operation declares a media range, so the request type is matched against it. */
    public List<Boolean> mediaRangeContentTypeLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().opHasMediaRangeConsumes()));
    }

    /** One item when a page is the list the body holds, so its items are read from the body itself. */
    public List<Boolean> bodyItemsLines() {
        return OptionalBlock.when(OptionalBlock.isSet(decided().pagingItemsFromBody()));
    }

    /** One item when a page holds its items in a field of the body, which a function reads. */
    public List<Boolean> pageItemsLines() {
        return OptionalBlock.when(!OptionalBlock.isSet(decided().pagingItemsFromBody()));
    }

    /** One item when the request body is sent as raw bytes. */
    public List<Boolean> rawBodyLines() {
        return OptionalBlock.when(!op.getHasFormParams() && op.bodyParam != null
                && decided(op.bodyParam).paramBinary());
    }

    /** One item when the caller chooses among several request content types. */
    public boolean contentTypeSelections() {
        return OptionalBlock.isSet(op.vendorExtensions.get("hasMultipleConsumes"));
    }

    /** The declared request media types, each with the separator that follows it. */
    public List<Map<String, Object>> consumes() {
        final List<Map<String, Object>> consumes = new ArrayList<>();
        if (op.consumes != null) {
            op.consumes.forEach(declared -> consumes.add(new HashMap<>(declared)));
        }
        return separated(consumes);
    }



    /** The prefixes of the declared media ranges, each with the separator that follows it. */
    public List<Map<String, Object>> mediaRangePrefixes() {
        return separated(rows(decided().opMediaRangePrefixes()));
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(op, this);
    }
}
