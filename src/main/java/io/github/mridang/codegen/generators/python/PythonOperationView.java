package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * What the logicless api templates read of one operation, as {@code vendorExtensions.py}: which
 * blocks the operation gets (each a list of no items or one), its lists with their separators and
 * the values printed in the blocks. It reads the operation and its decorators when a template asks.
 */
public final class PythonOperationView {

    private final CodegenOperation operation;
    private final Map<String, Object> decorators;
    private final Map<String, Object> properties;
    private final UnaryOperator<String> singleLine;

    PythonOperationView(
            CodegenOperation operation,
            Map<String, Object> decorators,
            Map<String, Object> properties,
            UnaryOperator<String> singleLine) {
        this.operation = operation;
        this.decorators = decorators;
        this.properties = properties;
        this.singleLine = singleLine;
    }

    /** The entries of a list of maps, each copied with {@code separator}, which is empty on the last one. */
    static List<Map<String, Object>> separated(@Nullable Object list, String separator) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof List) {
            final List<?> entries = (List<?>) list;
            for (int i = 0; i < entries.size(); i++) {
                final Map<String, Object> row = new HashMap<>();
                ((Map<?, ?>) entries.get(i)).forEach((key, value) -> row.put(String.valueOf(key), value));
                row.put("separator", i == entries.size() - 1 ? "" : separator);
                out.add(row);
            }
        }
        return out;
    }

    private boolean flag(String key) {
        return OptionalBlock.isSet(decorators.get(key));
    }

    private boolean extension(String key) {
        return OptionalBlock.isSet(operation.vendorExtensions.get(key));
    }

    private boolean paged(String key) {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map && OptionalBlock.isSet(((Map<?, ?>) pagination).get(key));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private boolean returnsValue() {
        return operation.returnType != null && !operation.returnType.isEmpty();
    }

    public boolean standard() {
        return !flag("streamOnly");
    }

    public boolean streamOnly() {
        return flag("streamOnly");
    }

    public boolean paginated() {
        return flag("hasPagesMethod");
    }

    public boolean sseFlag() {
        return flag("streamsSse");
    }

    /** The words that name a server-sent events stream in the documentation, or none. */
    public String sseText() {
        return sseFlag() ? "server-sent events" : "";
    }

    /** The words that name a JSON Lines stream in the documentation, or none. */
    public String jsonLinesText() {
        return jsonLinesFlag() ? "JSON Lines items" : "";
    }

    public boolean jsonLinesFlag() {
        return flag("streamsJsonLines");
    }

    public boolean streamTyped() {
        return flag("streamTyped");
    }

    public boolean recordSeparatedFlag() {
        return flag("streamRecordSeparated");
    }

    public boolean sseTerminatorsFlag() {
        return flag("streamsSse") && OptionalBlock.isSet(properties.get("hasSseTerminator"));
    }

    /** The suffix of the base method that opens the stream. */
    public String streamInvoker() {
        return flag("streamsSse") ? "sse" : "json_lines";
    }

    /** The stream settings parameter of the method that builds a stream request, for a stream operation only. */
    public List<String> streamOptionsParameters() {
        return flag("streamOnly") ? List.of("stream_options: Optional[StreamOptions] = None") : List.of();
    }

    /** The arguments of the base method that builds a request: a stream operation adds its settings. */
    public String buildRequestArguments() {
        return flag("streamOnly") ? "call, stream_options" : "call";
    }

    /** The suffix of the base method that sends a call which is not a stream of items. */
    public String resultInvoker() {
        return flag("streamsBinary") ? "stream" : "result";
    }

    public boolean decoded() {
        return !flag("streamsBinary");
    }

    public boolean multipleSuccessesFlag() {
        return !flag("streamsBinary") && flag("hasMultiple2xx");
    }

    /** The 2xx responses, each saying whether it matches a range or one status. */
    public List<Map<String, Object>> successResponses() {
        final List<Map<String, Object>> rows = separated(decorators.get("successResponses"), "");
        for (final Map<String, Object> row : rows) {
            final boolean range = OptionalBlock.isSet(row.get("isRange"));
            row.put("statusTest", range ? "200 <= status_code < 300" : "status_code == " + row.get("statusCode"));
        }
        return rows;
    }

    public boolean returningFlag() {
        return returnsValue();
    }

    /** The return type argument of a decoded call: the type in quotes, or none when nothing is returned. */
    public String returnTypeArgument() {
        return returnsValue() ? "'" + operation.returnType + "'" : "None";
    }

    public boolean deprecations() {
        return operation.isDeprecated;
    }

    /** The sentence that marks a deprecated operation in the one-line text of its protocol, or none. */
    public String deprecatedSentence() {
        return operation.isDeprecated ? " " + DecidedOperationView.of(operation).opDeprecationDoc() : "";
    }

    public boolean typedErrors() {
        return flag("hasErrorBuilders");
    }

    public boolean scopeNotesFlag() {
        return flag("hasScopeSummary");
    }

    public List<String> notes() {
        final Object view = operation.vendorExtensions.get("decided");
        final String notes = view instanceof DecidedOperationView decidedOperationView ? decidedOperationView.opNotesDoc() : null;
        return OptionalBlock.of(notes == null || notes.isEmpty() ? null : notes);
    }

    public List<?> responseSummaries() {
        final Object view = operation.vendorExtensions.get("decided");
        final Object summaries =
                view instanceof DecidedOperationView decidedOperationView ? decidedOperationView.opResponseSummaryDocs() : null;
        return summaries instanceof List ? (List<?>) summaries : List.of();
    }

    /** The request body parameter, as no item or one. */
    public List<CodegenParameter> bodies() {
        return operation.bodyParam == null ? List.of() : List.of(operation.bodyParam);
    }

    public boolean rawBodiesFlag() {
        return operation.bodyParam != null && operation.bodyParam.isBinary;
    }

    /** The body assignment of a call without form fields, as one line: the body parameter, or None when there is none. */
    public List<String> bodyAssignmentLines() {
        if (operation.getHasFormParams()) {
            return List.of();
        }
        return List.of("body = " + (operation.bodyParam == null ? "None" : operation.bodyParam.paramName));
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the Python expression of each leading
     * position's encoding (with the separator before it) and of the later positions'. Empty when none.
     */
    public List<Map<String, Object>> orderedTable() {
        if (!io.github.mridang.codegen.generators.operation.PositionalParts.isOrdered(operation.bodyParam)) {
            return List.of();
        }
        return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(operation.bodyParam,
                described -> partEncodingExpression(described), "", "None"));
    }

    /**
     * The Python expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the {@code ValueSerializer.nested_encoding} call, or {@code "None"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "None";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "': "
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
                + String.join(", ", prefix) + "], " + (item == null ? "None" : partEncodingExpression(asStringMap(item)))
                + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The ValueSerializer.part_encoding call of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "None" : "'" + PythonModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("('" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "', '"
                        + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "')");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(described.get(PositionalParts.NESTED));
        return "ValueSerializer.part_encoding(" + type + ", [" + String.join(", ", pairs) + "]" + nested + ")";
    }

    /** The block that writes the form fields of a call, as one item or none. */
    public List<Boolean> formBodyBlocks() {
        return when(operation.getHasFormParams());
    }

    /** The link to the external documentation, as no item or one. */
    public List<Map<String, String>> seeAlso() {
        if (operation.externalDocs == null) {
            return List.of();
        }
        final Map<String, String> link = new HashMap<>();
        final String description = operation.externalDocs.getDescription();
        final String url = operation.externalDocs.getUrl();
        link.put("description", singleLine.apply(description == null ? "" : description));
        link.put("url", url == null ? "" : url);
        return List.of(link);
    }

    public boolean serverSelected() {
        return operation.servers != null && !operation.servers.isEmpty();
    }

    /** The server argument of a call on a server that the operation selects, as one item or none. */
    public List<Boolean> serverArgument() {
        return when(serverSelected());
    }

    /** The docstring line of the server argument, none when the operation declares no servers of its own. */
    public List<String> serverDocLines() {
        return OptionalBlock.of(serverSelected() ? ":param server: " + OperationProse.server("None") : null);
    }

    /** The request content type parameter of a call with more than one declared type, as one item or none. */
    public List<Boolean> contentTypeParameter() {
        return when(contentTypeChoice());
    }

    /** The request content type argument of a call with more than one declared type, as one item or none. */
    public List<Boolean> requestContentTypeArgument() {
        return when(contentTypeChoice());
    }

    /** The docstring line that documents the request content type of a call with more than one declared type. */
    public List<String> contentTypeDocLines() {
        if (!contentTypeChoice()) {
            return List.of();
        }
        final StringBuilder types = new StringBuilder();
        for (final Map<String, Object> consumed : consumes()) {
            types.append("``").append(text(consumed, "mediaType")).append("``").append(text(consumed, "separator"));
        }
        return List.of(":param request_content_type: overrides the request Content-Type header. Must be one of the"
                + " declared request content types (" + types + "); defaults to the first declared type when omitted.");
    }

    /** The return type of a call that returns a value, as one item or none. */
    public List<String> returnDocTypes() {
        return returnsValue() ? List.of(operation.returnType) : List.of();
    }

    /** The return type argument of a call that decodes its body, as one item or none. */
    public List<String> decodedReturnTypeArgument() {
        return OptionalBlock.of(decoded() ? returnTypeArgument() : null);
    }

    /** The decode-success argument of a call that decodes its body by status code, as one item or none. */
    public List<Boolean> decodeSuccessArgument() {
        return when(multipleSuccessesFlag());
    }

    /** The raw body argument of a call whose body is raw binary, as one item or none. */
    public List<Boolean> rawBodyArgument() {
        return when(rawBodiesFlag());
    }

    /** The retry count that wins over the options of the call, 0 when the document turns retries off (D1102). */
    public List<String> maxRetriesArgument() {
        final Object view = operation.vendorExtensions.get("decided");
        return OptionalBlock.of(
                view instanceof DecidedOperationView decided && decided.callNeverRetries() ? "0" : null);
    }

    /** The item type argument of a typed stream, as one item or none. */
    public List<String> streamItemArgument() {
        return OptionalBlock.of(streamTyped() ? Objects.toString(decorators.get("streamItem"), "") : null);
    }

    /** The record separator argument of a record separated stream, as one item or none. */
    public List<Boolean> recordSeparatedArgument() {
        return when(recordSeparatedFlag());
    }

    /** The terminator argument of a server-sent events stream, as one item or none. */
    public List<String> sseTerminatorArgument() {
        return OptionalBlock.of(sseTerminatorsFlag() ? Objects.toString(properties.get("sseTerminator"), "") : null);
    }

    /** The import of the typed error classes that a call with typed errors needs, as one item or none. */
    public List<Boolean> typedErrorImport() {
        return when(typedErrors());
    }

    /** The scope note of a call that has one, as one item or none. */
    public List<String> scopeNoteLines() {
        return OptionalBlock.of(scopeNotesFlag() ? text(decorators, "scopesNote") : null);
    }

    /** The copy of the options that a call with required options passes to its pages, as one item or none. */
    public List<Boolean> pageOptionsRequired() {
        return when(optionsRequired());
    }

    /** The default of the options that a call with optional options passes to its pages, as one item or none. */
    public List<String> pageOptionsDefault() {
        return OptionalBlock.of(optionsDefaulted() ? text(decorators, "optionsClassName") : null);
    }

    /** The lambda that reads the has-more flag of a page, as one item or none. */
    public List<String> pageHasMoreLambda() {
        return OptionalBlock.of(hasMore() ? "lambda page: page." + paginationText("hasMorePropertyName") + "," : null);
    }

    /** The None that stands for a page with no has-more flag, as one item or none. */
    public List<Boolean> absentHasMoreArgument() {
        return when(noHasMore());
    }

    /** The lambda that takes a page as its items, as one item or none. */
    public List<Boolean> itemsFromBodyArgument() {
        return when(itemsFromBody());
    }

    /** The lambda that reads the items of a page from its items property, as one item or none. */
    public List<String> itemsFromPropertyLambda() {
        return OptionalBlock.of(itemsFromProperty() ? "lambda page: page." + paginationText("itemsPropertyName") + "," : null);
    }

    /** The blank line before the examples of an operation, as one item or none. */
    public List<Boolean> exampleSpacing() {
        return when(exampleGaps());
    }

    /** The blank line before the extensions of an operation, as one item or none. */
    public List<Boolean> extensionSpacing() {
        return when(extensionGaps());
    }

    /** The value of a key of the pagination of the operation, or empty text when it has none. */
    private String paginationText(String key) {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map ? Objects.toString(((Map<?, ?>) pagination).get(key), "") : "";
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(operation, this);
    }



    public List<Map<String, Object>> produces() {
        return separated(operation.produces, ", ");
    }

    public List<Map<String, Object>> consumes() {
        return separated(operation.consumes, ", ");
    }

    public boolean contentTypeChoice() {
        return extension("hasMultipleConsumes");
    }

    /** The content type argument of a call: the name of the selector, or the declared type in quotes. */
    public String contentTypeArgument() {
        return contentTypeChoice()
                ? "content_type"
                : "'" + Objects.toString(decorators.get("effectiveConsumes"), "") + "'";
    }

    public boolean mediaRangesFlag() {
        return flag("hasMediaRangeConsumes");
    }

    public boolean exactMediaTypes() {
        return !flag("hasMediaRangeConsumes");
    }

    public List<Map<String, Object>> mediaRangePrefixes() {
        return separated(decorators.get("mediaRangePrefixes"), ", ");
    }

    /**
     * The security argument of a call: no authentication, unnamed schemes, the combined requirements or the
     * first accepted scheme, each followed by the scopes the operation asks for.
     */
    public String authenticatorArgument() {
        if (flag("securityNone")) {
            return "NO_AUTH";
        }
        if (!flag("hasSecuritySchemes")) {
            return "None";
        }
        final boolean combined = flag("hasAllOfGroup");
        final StringBuilder out = new StringBuilder(
                combined ? "self._requirement_authenticator(" : "self._scheme_authenticator(");
        if (combined) {
            for (final Map<String, Object> alternative : securityAlternatives()) {
                out.append('(');
                for (final Object id : entries(alternative.get("schemeIds"))) {
                    final Map<?, ?> row = (Map<?, ?>) id;
                    out.append('"').append(row.get("schemeLiteral")).append("\",").append(row.get("separator"));
                }
                out.append(')').append(alternative.get("separator"));
            }
        } else {
            for (final Map<String, Object> scheme : schemeOrder()) {
                out.append('"').append(scheme.get("schemeLiteral")).append('"').append(scheme.get("separator"));
            }
        }
        out.append(scopeArgument());
        return out.append(')').toString();
    }

    /** The scopes the operation asks for, as the keyword argument of an authenticator, or nothing. */
    private String scopeArgument() {
        final Object calls = decorators.get("scopedCalls");
        if (!(calls instanceof List) || ((List<?>) calls).isEmpty()) {
            return "";
        }
        final StringBuilder out = new StringBuilder(", scopes={ ");
        for (final Object scheme : entries(((Map<?, ?>) ((List<?>) calls).getFirst()).get("schemes"))) {
            final Map<?, ?> row = (Map<?, ?>) scheme;
            out.append('"').append(row.get("schemeLiteral")).append("\": (");
            for (final Object scope : entries(row.get("scopes"))) {
                out.append('"').append(((Map<?, ?>) scope).get("literal")).append("\",");
            }
            out.append("), ");
        }
        return out.append(" }").toString();
    }

    private static List<?> entries(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private List<Map<String, Object>> schemeOrder() {
        return separated(decorators.get("securitySchemeOrder"), ", ");
    }

    private List<Map<String, Object>> securityAlternatives() {
        final List<Map<String, Object>> rows = separated(decorators.get("securityAlternatives"), ", ");
        for (final Map<String, Object> row : rows) {
            row.put("schemeIds", separated(row.get("schemeIds"), " "));
        }
        return rows;
    }

    public boolean exampleGaps() {
        return flag("hasOperationExamples");
    }

    /**
     * The examples of the operation, each with its heading and value as lines of the docstring and saying whether
     * it has a description.
     */
    public List<Map<String, Object>> examples() {
        final List<Map<String, Object>> rows = separated(decorators.get("operationExamples"), "");
        for (final Map<String, Object> row : rows) {
            row.put("headingLine", docstringText(text(row, "heading") + " example: " + text(row, "summary")));
            row.put("valueLine", docstringText("# >>> " + text(row, "value")));
            row.put("pyDescribed", when(OptionalBlock.isSet(row.get("hasDescription"))));
        }
        return rows;
    }

    /** The metadata constant of the operation, as no item or one, with the deprecated flag as Python spells it. */
    public List<Map<String, Object>> metadataDeclarations() {
        final List<Map<String, Object>> rows = separated(decorators.get("metadataDeclarations"), "");
        for (final Map<String, Object> row : rows) {
            row.put("pyDeprecated", Boolean.TRUE.equals(row.get("deprecated")) ? "True" : "False");
        }
        return rows;
    }

    /** The name of the class constant that holds the metadata; a stream twin of a call shares it. */
    public String metadataName() {
        return "_" + operation.operationId + "_operation";
    }

    /** The metadata block of the docstring, one line for each part that the operation has. */
    public List<String> metadataDocLines() {
        final Object lines = decorators.get("metadataDocLines");
        final List<String> out = new ArrayList<>();
        for (final Object line : lines instanceof List ? (List<?>) lines : List.of()) {
            out.add(docstringText(String.valueOf(line)));
        }
        return out;
    }

    /** The line break in front of the closing quotes of a one-line docstring that has the metadata block. */
    public List<Boolean> metadataDocEnd() {
        return when(!metadataDocLines().isEmpty());
    }

    /** The vendor extensions the caller asked to document, each as one line of the docstring. */
    public List<String> extensionLines() {
        final List<String> lines = new ArrayList<>();
        for (final Map<String, Object> row : separated(decorators.get("exposedExtensions"), "")) {
            lines.add(docstringText("Extension " + text(row, "name") + ": " + text(row, "value")));
        }
        return lines;
    }

    /** Raw text of the document as a docstring holds it: the text a reader of {@code help()} sees is the raw text. */
    static String docstringText(String text) {
        return DocText.Escape.DOCSTRING_TEXT.apply(text);
    }

    /** The value of a row under a key as text, empty when the row has none. */
    static String text(Map<String, Object> row, String key) {
        return Objects.toString(row.get(key), "");
    }

    public boolean extensionGaps() {
        return flag("hasExposedExtensions");
    }

    public boolean optionsRequired() {
        return flag("optionsParamRequired");
    }

    public boolean optionsDefaulted() {
        return !flag("optionsParamRequired");
    }

    public boolean urlPagedFlag() {
        return paged("isUrlPaged");
    }

    public boolean valuePaged() {
        return !paged("isUrlPaged");
    }

    public boolean tokenPaged() {
        return paged("isToken");
    }

    public boolean idPaged() {
        return paged("isId");
    }

    public boolean offsetPaged() {
        return paged("isOffset");
    }

    public boolean pagePaged() {
        return paged("isPage");
    }

    public boolean linkPaged() {
        return paged("isLink");
    }

    public boolean bodyPaged() {
        return paged("isBody");
    }

    public boolean hasMore() {
        return paged("hasHasMore");
    }

    /** The clause that ends an offset or page list at the flag of the page, empty when the page has none. */
    public String hasMoreClause() {
        final Object pagination = decorators.get("pagination");
        final Object property = pagination instanceof Map ? ((Map<?, ?>) pagination).get("hasMorePropertyName") : null;
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(
                hasMore() && pagination instanceof Map, property, " or when its ``%s`` is false");
    }

    public boolean noHasMore() {
        return !paged("hasHasMore");
    }

    public boolean itemsFromBody() {
        return paged("itemsFromBody");
    }

    public boolean itemsFromProperty() {
        return !paged("itemsFromBody");
    }
    /** The statements that convert the dict form of an argument into its model (D1125). */
    public List<?> dictConversions() {
        final Object lines = operation.vendorExtensions.get("dictConversions");
        return lines instanceof List<?> list ? list : List.of();
    }

}
