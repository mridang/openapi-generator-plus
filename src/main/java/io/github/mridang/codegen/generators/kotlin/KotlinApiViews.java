package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

/**
 * Prepares what the Kotlin API templates print. Those templates are logicless: every choice is made
 * here, as a value or as a list the template loops over, and all text of the target language stays in
 * the templates.
 */
final class KotlinApiViews {

    private static final Pattern SNAKE_BOUNDARY = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;
    private final UnaryOperator<String> literal;

    /**
     * @param comment escapes prose for a doc comment
     * @param line escapes prose for one line of a doc comment
     * @param literal escapes raw text for the body of a string literal
     */
    KotlinApiViews(UnaryOperator<String> comment, UnaryOperator<String> line, UnaryOperator<String> literal) {
        this.comment = comment;
        this.line = line;
        this.literal = literal;
    }


    /**
     * The view of one operation, printed by the API class, its interface and their partials.
     *
     * @param op the operation, after its decorators were populated
     * @param classname the API class the operation is declared in, which owns the server types
     * @param call the decided call of the operation
     * @param sseTerminator the data of the event that ends a stream, empty when there is none
     * @return the values and lists, by the name the templates use
     */
    Map<String, Object> operation(CodegenOperation op, String classname, DecidedOperationView call, String sseTerminator) {
        final Object decorators = op.vendorExtensions.get("op");
        final Map<?, ?> view = decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
        final Map<String, Object> out = new LinkedHashMap<>();
        final boolean selects = call.callSelectsContentType();
        out.put("metadataName", metadataName(Objects.toString(op.operationId, "")));
        out.put("metadataDocLines", metadataDocLines(view.get("metadataDocLines")));
        out.put("selects", OptionalBlock.when(selects));
        out.put("selectsDocs", OptionalBlock.of(selects
                ? "@param requestContentType one of the declared request content-types; when null the first declared"
                        + " type is used (defaults to the first declared content-type)" : null));
        out.put("selectsArguments", OptionalBlock.of(selects ? "requestContentType," : null));
        out.put("maxRetriesValue", maxRetriesValue(call.callNeverRetries(),
                String.valueOf(op.vendorExtensions.get("kotlinOptionsAccess"))));
        out.put("contentTypeArgument", contentTypeArgument(selects, String.valueOf(view.get("effectiveConsumes"))));
        out.put("optionsDocLine", OptionalBlock.of(call.callHasOptions() ? call.opOptionsDoc() : null));
        out.put("deprecatedDocs",
                OptionalBlock.of(op.isDeprecated ? "@deprecated " + DecidedOperationView.of(op).opDeprecationDoc() : null));
        out.put("deprecatedAnnotations", OptionalBlock.of(
                op.isDeprecated ? "@Deprecated(\"" + DecidedOperationView.of(op).opDeprecationLiteral() + "\")" : null));
        out.put("returns", OptionalBlock.when(call.callReturns()));
        out.put("returnDocs", OptionalBlock.of(call.callReturns() ? "@return " + op.returnType : null));
        out.put("returnPrefix", returnPrefix(call.callReturns()));
        out.put("requestContentParameter", requestContentParameter(selects));
        out.put("requestContentNamed", requestContentNamed(selects));
        out.put("callEnd", callEnd(call.callReturns()));
        out.put("invoker", invoker(call.callStreamsBinary(), call.callReturns()));
        out.put("typeArguments", OptionalBlock.of(!call.callStreamsBinary() && call.callReturns()
                ? java.util.Objects.toString(op.returnType, "") : null));
        out.put("contentTypeParameter", contentTypeParameter(selects));
        out.put("contentTypeCallArgument", contentTypeCallArgument(selects));
        out.put("nameArguments", OptionalBlock.of(call.callStreamsBinary() || call.callStreamOnly()
                ? null : "operation = \"" + view.get("callName") + "\","));
        final String describedName = describedName(java.util.Objects.toString(view.get("helperName"), ""));
        final String describedCall = describedCall(describedName, call.callSignature(), selects);
        final boolean events = call.callStreamOnly();
        out.put("describedName", describedName);
        out.put("describedCall", describedCall);
        out.put("sentName", events ? view.get("streamMethodName") : op.operationId);
        out.put("streamOptionsParameter", events ? ", streamOptions: StreamOptions?" : "");
        out.put("streamOptionsDefault", events ? ", streamOptions: StreamOptions? = null" : "");
        out.put("streamOptionsNamed", events ? ", streamOptions = streamOptions" : "");
        out.put("buildArguments", events ? describedCall + ", streamOptions" : describedCall);
        stream(out, call, sseTerminator, java.util.Objects.toString(op.vendorExtensions.get("kotlinStreamItem"), ""));
        authentication(out, call, view.get("scopedCalls"));
        final boolean servers = op.servers != null && !op.servers.isEmpty();
        out.put("serverOverrides", OptionalBlock.when(servers));
        out.put("serverDocs", OptionalBlock.of(servers
                ? "@param server " + OperationProse.server("null") : null));
        out.put("notes", OptionalBlock.of(OptionalBlock.isSet(op.notes) ? comment.apply(op.notes) : null));
        out.put("scopeDocs", OptionalBlock.of(
                OptionalBlock.isSet(call.callScopeSummary()) ? String.valueOf(view.get("scopesNote")) : null));
        out.put("signature", arguments(call.callSignature(), classname, call.callPagination()));
        out.put("signatureNoServer", arguments(call.callSignatureNoServer(), classname, call.callPagination()));
        out.put("pathParams", parameters(op.pathParams));
        out.put("body", parameters(op.bodyParam == null ? List.of() : List.of(op.bodyParam)));
        out.put("produces", mediaTypes(op.produces));
        out.put("consumes", mediaTypes(op.consumes));
        out.put("mediaRanges", OptionalBlock.when(call.callMediaRanges()));
        out.put("exactContentTypeLines", OptionalBlock.of(!call.callMediaRanges()
                ? "requestContentType in declaredConsumes -> requestContentType" : null));
        out.put("mediaRangePrefixes", separated(call.callMediaRangePrefixes()));
        out.put("cookieHeader", OptionalBlock.when(op.getHasCookieParams()));
        out.put("form", OptionalBlock.when(op.getHasFormParams()));
        final List<?> examples = list(call.callExamples());
        out.put("examplesLead", OptionalBlock.of(examples.isEmpty() ? null : "*"));
        out.put("examples", examples(examples));
        final List<?> extensions = list(call.callExposedExtensions());
        out.put("extensionsLead", OptionalBlock.of(extensions.isEmpty() ? null : "*"));
        out.put("errors", thrown(list(call.callErrorResponses())));
        out.put("typedErrors", OptionalBlock.when(call.callErrorsBuilt()));
        out.put("errorSchemas", errorSchemas(list(call.callErrorBuilders())));
        out.put("multipleSuccesses", OptionalBlock.when(call.callMultipleSuccesses()));
        out.put("successes", successes(list(call.callSuccessResponses())));
        out.put("streamOnly", OptionalBlock.when(call.callStreamOnly()));
        out.put("buffered", OptionalBlock.when(!call.callStreamOnly()));
        out.put("paged", OptionalBlock.when(call.callPaged()));
        out.put("externalDocs", externalDocs(op.externalDocs == null ? null : op.externalDocs.getDescription(),
                op.externalDocs == null ? null : op.externalDocs.getUrl(), op.externalDocs != null));
        pagination(out, call.callPagination());
        return out;
    }

    /** The name of the constant that holds the metadata of the operation (D1140). */
    private static String metadataName(String operationId) {
        return SNAKE_BOUNDARY.matcher(operationId).replaceAll("_").toUpperCase(Locale.ROOT) + "_METADATA";
    }

    /** The metadata block of the documentation as a KDoc list, with the blank line that opens it. */
    private List<String> metadataDocLines(@Nullable Object lines) {
        final List<String> out = new ArrayList<>();
        for (final Object item : list(lines)) {
            if (out.isEmpty()) {
                out.add("*");
            }
            out.add("* - " + line.apply(Objects.toString(item)));
        }
        return out;
    }

    private static void stream(Map<String, Object> out, DecidedOperationView call, String sseTerminator, String streamItem) {
        final boolean sse = call.callStreamsSse();
        out.put("terminatorArgument", OptionalBlock.of(terminatorArgument(sse, sseTerminator)));
        out.put("recordSeparated", OptionalBlock.of(
                !sse && call.callStreamRecordSeparated() ? "recordSeparated = true," : null));
        out.put("decoder", decoder(call.callStreamTyped(), streamItem));
    }

    /**
     * The retry count of a call: the caller's own, or 0 when the document turns the retries off (D1102).
     *
     * @param never whether the document turns the retries off
     * @param access how the options are read, which may be absent
     * @return the Kotlin expression
     */
    static String maxRetriesValue(boolean never, String access) {
        return never ? "0" : "options" + access + "maxRetries";
    }

    /**
     * The call head of an operation: the stream call for a binary stream, the unit call for an operation
     * that returns nothing and the plain result call, whose type argument the template prints, otherwise.
     *
     * @param streamsBinary whether the operation streams binary content
     * @param returns whether the operation returns a value
     * @return the name of the invoker
     */
    static String invoker(boolean streamsBinary, boolean returns) {
        if (streamsBinary) {
            return "invokeForStream";
        }
        return returns ? "invokeForResult" : "invokeForResult<Unit>";
    }

    /**
     * The private function that checks the arguments of an operation and describes its call.
     *
     * @param helperName the name the private members of the operation are built from
     * @return the function name
     */
    static String describedName(String helperName) {
        return helperName + "Described";
    }

    /**
     * The expression that describes a call from the arguments of a method.
     *
     * @param name the describing function
     * @param arguments the arguments of the operation, in order
     * @param selects whether the caller picks the content type at run time
     * @return the Kotlin call
     */
    static String describedCall(String name, List<DecidedOperationView.Argument> arguments, boolean selects) {
        final List<String> passed = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : arguments) {
            passed.add(String.valueOf(argument.get("paramName")));
        }
        if (selects) {
            passed.add("requestContentType");
        }
        return name + "(" + String.join(", ", passed) + ")";
    }

    /**
     * What the page fetch of a list adds to its described call: the page that a next link named.
     *
     * @param urlPaged whether the operation is paged by URL
     * @return the Kotlin call, or nothing
     */
    static String pageCall(boolean urlPaged) {
        return urlPaged ? ".atPage(pageUrl)" : "";
    }

    /**
     * The closing line of a call that wraps its result: a returning call unwraps the data, a unit call closes.
     *
     * @param returns whether the operation returns a value
     * @return the closing text of the call's argument list, with the unwrap that follows it when it returns
     */
    static String callEnd(boolean returns) {
        return returns ? ").let { result ->" : ")";
    }

    /**
     * The word that returns the call's value, printed before the call.
     *
     * @param returns whether the operation returns a value
     * @return {@code "return "} or nothing
     */
    static String returnPrefix(boolean returns) {
        return returns ? "return " : "";
    }

    /**
     * The decoder argument of a stream: a typed decoder for each item, or null to hand the lines over as text.
     *
     * @param typed whether the stream carries typed items
     * @param streamItem the Kotlin type of one item, printed when the stream is typed
     * @return the Kotlin argument text
     */
    static String decoder(boolean typed, String streamItem) {
        return typed ? "{ objectSerializer.deserialize<" + streamItem + ">(it) }" : "null";
    }

    /**
     * The terminator argument of an event stream: null when the stream ends with no terminator, the text otherwise.
     *
     * @param sse whether the stream is an event stream
     * @param sseTerminator the data that ends the stream, empty when there is none
     * @return the Kotlin argument text, or null when the stream is not an event stream
     */
    @Nullable
    static String terminatorArgument(boolean sse, String sseTerminator) {
        if (!sse) {
            return null;
        }
        return sseTerminator.isEmpty() ? "terminator = null," : "terminator = \"" + sseTerminator + "\",";
    }

    /**
     * The request content-type parameter appended to a signature when the caller picks the type.
     *
     * @param selects whether the caller picks the content type at run time
     * @return the parameter text, or nothing
     */
    static String contentTypeParameter(boolean selects) {
        return selects ? ", requestContentType: String?" : "";
    }

    /**
     * The request content-type argument passed on to the inner call when the caller picks the type.
     *
     * @param selects whether the caller picks the content type at run time
     * @return the argument text, or nothing
     */
    static String contentTypeCallArgument(boolean selects) {
        return selects ? ", requestContentType" : "";
    }

    /**
     * The request content-type parameter of an interface method, with its default, when the caller picks the type.
     *
     * @param selects whether the caller picks the content type at run time
     * @return the parameter text, or nothing
     */
    static String requestContentParameter(boolean selects) {
        return selects ? ", requestContentType: String? = null" : "";
    }

    /**
     * The request content-type argument passed by name to the inner call when the caller picks the type.
     *
     * @param selects whether the caller picks the content type at run time
     * @return the argument text, or nothing
     */
    static String requestContentNamed(boolean selects) {
        return selects ? ", requestContentType = requestContentType" : "";
    }

    /**
     * The conversion appended to the next URL of a paged body when that URL is a URI rather than a string.
     *
     * @param nextUrlIsUri whether the next URL is a URI
     * @return the conversion, or nothing
     */
    static String nextUrlSuffix(boolean nextUrlIsUri) {
        return nextUrlIsUri ? "?.toString()" : "";
    }

    /**
     * The doc line tail of a parameter: its required label, and the deprecation note when it is deprecated.
     *
     * @param label the required or optional label, empty when there is none
     * @param deprecated whether the parameter is deprecated
     * @return the tail of the {@code @param} line
     */
    static String paramDocTail(@Nullable Object label, boolean deprecated) {
        return labelText(label) + (deprecated ? " (deprecated)" : "");
    }

    /**
     * The required or optional label of a parameter as KDoc text.
     *
     * @param label the required or optional label, empty when there is none
     * @return the escaped label text
     */
    static String labelText(@Nullable Object label) {
        return io.github.mridang.codegen.generators.model.DocText.Escape.KDOC.apply(java.util.Objects.toString(label, ""));
    }

    /**
     * The status condition of a success response: a range of 2xx codes, or one status code.
     *
     * @param range whether the response declares a range
     * @param statusCode the one status code, printed when there is no range
     * @return the Kotlin condition text
     */
    static String successCondition(boolean range, @Nullable Object statusCode) {
        return range ? "status in 200..299" : "status == " + String.valueOf(statusCode);
    }

    /**
     * The content type argument of a request: the variable that holds the chosen type, or the declared type quoted.
     *
     * @param selects whether the caller picks the content type at run time
     * @param contentType the declared content type
     * @return the Kotlin argument text
     */
    static String contentTypeArgument(boolean selects, String contentType) {
        return selects ? "effectiveRequestContentType" : "\"" + contentType + "\"";
    }

    /**
     * The argument that selects the authenticator of an operation: no auth, the default one, one named scheme or a
     * combination of schemes, with the scopes of the schemes that name any.
     *
     * @param out the view of the operation, which receives the argument as authArgument
     * @param call the decided operation
     * @param scopedCalls the scoped calls of the operation, empty or one item
     */
    private void authentication(Map<String, Object> out, DecidedOperationView call, @Nullable Object scopedCalls) {
        final boolean names = call.callNamesSchemes();
        final String scopes = scopesArgument(scopedCalls);
        if (!names) {
            out.put("authArgument", call.callAnonymous() ? "NoAuth" : "null");
        } else if (!call.callCombinesSchemes()) {
            out.put("authArgument", "schemeAuthenticator(" + schemeIds(schemes(call.callSchemeOrder())) + scopes + ")");
        } else {
            final List<String> requirements = new ArrayList<>();
            for (final Object requirement : list(call.callSecurityAlternatives())) {
                requirements.add(separator(requirements.size())
                        + "arrayOf(" + schemeIds(schemes(((Map<?, ?>) requirement).get("schemeIds"))) + ")");
            }
            out.put("authArgument", "requirementAuthenticator(" + String.join("", requirements) + scopes + ")");
        }
    }

    /**
     * The ids of schemes as the arguments of a call, each quoted and separated from the one before it.
     *
     * @param schemes the schemes, as built by {@link #schemes}
     * @return the argument text
     */
    static String schemeIds(List<Map<String, Object>> schemes) {
        final List<String> ids = new ArrayList<>();
        for (final Map<String, Object> scheme : schemes) {
            ids.add(scheme.get("separator") + "\"" + scheme.get("id") + "\"");
        }
        return String.join("", ids);
    }

    /**
     * The named scopes of an operation, as the scopes argument of an authenticator call.
     *
     * @param scopedCalls the scoped calls, empty or one item holding the schemes that name scopes
     * @return the argument text, empty when no scheme names a scope
     */
    static String scopesArgument(@Nullable Object scopedCalls) {
        final List<String> calls = new ArrayList<>();
        for (final Object call : list(scopedCalls)) {
            final List<String> schemes = new ArrayList<>();
            for (final Object scheme : list(((Map<?, ?>) call).get("schemes"))) {
                final Map<?, ?> named = (Map<?, ?>) scheme;
                final List<String> scopes = new ArrayList<>();
                for (final Object scope : list(named.get("scopes"))) {
                    final Map<?, ?> entry = (Map<?, ?>) scope;
                    scopes.add("\"" + entry.get("literal") + "\"" + entry.get("separator"));
                }
                schemes.add("\"" + named.get("schemeLiteral") + "\" to listOf(" + String.join("", scopes) + ")"
                        + named.get("separator"));
            }
            calls.add(", scopes = mapOf(" + String.join("", schemes) + ")");
        }
        return String.join("", calls);
    }

    private List<Map<String, Object>> schemes(@Nullable Object schemes) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object scheme : list(schemes)) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("id", literal.apply(String.valueOf(((Map<?, ?>) scheme).get("schemeId"))));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> arguments(
            List<DecidedOperationView.Argument> arguments, String classname, @Nullable Object pagination) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : arguments) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("argument", argument);
            item.put("typeOwner", argument.argServer() ? classname + "." : "");
            item.put("pagePosition", argument.argOptions() ? pagePosition(pagination) : "");
            out.add(item);
        }
        return out;
    }

    /** The end of the options a page is requested with: the position of the page, and the parenthesis of the copy. */
    private static String pagePosition(@Nullable Object pagination) {
        if (!(pagination instanceof Map<?, ?> paged)) {
            return "";
        }
        final String position = OptionalBlock.isSet(paged.get("isOffset")) ? "pageOffset"
                : OptionalBlock.isSet(paged.get("isPage")) ? "pageNumber" : "pageCursor";
        return pagePosition(paged.get("requestParamName"), position);
    }

    /**
     * The arguments of the copied options of one page: its position, and the request URL of the call for
     * the first page only.
     *
     * @param parameter the option that holds the position
     * @param position the variable that holds the position of the page
     * @return the arguments and the parenthesis that closes the copy
     */
    static String pagePosition(@Nullable Object parameter, String position) {
        return parameter + " = " + position + ", requestUrl = pageOptions.requestUrl.takeIf { " + position
                + " == pageOptions." + parameter + " })";
    }

    private List<Map<String, Object>> parameters(List<CodegenParameter> params) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenParameter param : params) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("parameter", param);
            item.put("doc", docLine(param.description));
            item.put("requiredDocWithDefault", paramDocTail(param.vendorExtensions.get("requiredLabelWithDefault"), param.isDeprecated));
            item.put("requiredDoc", paramDocTail(param.vendorExtensions.get("requiredLabel"), param.isDeprecated));
            item.put("requiredLabelWithDefaultText", labelText(param.vendorExtensions.get("requiredLabelWithDefault")));
            item.put("requiredLabelText", labelText(param.vendorExtensions.get("requiredLabel")));
            item.put("ktExamples", exampleLines(param.vendorExtensions.get("pluralExamples")));
            out.add(item);
        }
        return out;
    }

    /**
     * The named examples of a parameter, each as one KDoc line: the summary and the value, where a comment
     * delimiter of the document neither ends nor opens a comment.
     *
     * @param examples the named examples, or null
     * @return one line per example
     */
    static List<String> exampleLines(@Nullable Object examples) {
        final List<String> lines = new ArrayList<>();
        for (final Object entry : list(examples)) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            lines.add("Example — " + kdoc(DocExamples.label(example)) + ": `" + kdoc(example.get("value")) + "`");
        }
        return lines;
    }

    /** Raw text of the document as KDoc prints it, empty when the document has none. */
    static String kdoc(@Nullable Object text) {
        return DocText.Escape.KDOC.apply(Objects.toString(text, ""));
    }

    private String docLine(@Nullable String description) {
        return line.apply(DocText.Unescape.DOUBLE_QUOTED.apply(description == null ? "" : description));
    }

    private static List<Map<String, Object>> mediaTypes(@Nullable List<Map<String, String>> types) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, String> type : types == null ? List.<Map<String, String>>of() : types) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("mediaType", type.get("mediaType"));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> separated(@Nullable Object prefixes) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object prefix : list(prefixes)) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("separator", separator(out.size()));
            item.put("prefix", ((Map<?, ?>) prefix).get("prefix"));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> examples(List<?> examples) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : examples) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("example", example);
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> thrown(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean schema = OptionalBlock.isSet(response.get("hasSchema"));
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("status", response.get("status"));
            item.put("className", response.get(schema ? "schemaClassName" : "statusClassName"));
            item.put("schemaBodies", OptionalBlock.of(schema ? String.valueOf(response.get("schemaName")) : null));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> errorSchemas(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("status", response.get("status"));
            item.put("builderClassName", response.get("builderClassName"));
            item.put("descriptionLiteral", response.get("descriptionLiteral"));
            item.put("separator", OptionalBlock.isSet(response.get("isLast")) ? "" : ",");
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> successes(List<?> responses) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : responses) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean range = OptionalBlock.isSet(response.get("isRange"));
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("condition", successCondition(range, response.get("statusCode")));
            item.put("type", response.get("returnType"));
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> externalDocs(@Nullable Object description, @Nullable Object url, boolean declared) {
        if (!declared) {
            return List.of();
        }
        final String text = description == null ? "" : description.toString();
        final Map<String, Object> item = new LinkedHashMap<>();
        item.put("text", comment.apply(text));
        item.put("line", docLine(text));
        item.put("url", url);
        return List.of(item);
    }

    private static void pagination(Map<String, Object> out, @Nullable Object pagination) {
        final Map<?, ?> paged = pagination instanceof Map ? (Map<?, ?>) pagination : Map.of();
        out.put("token", OptionalBlock.when(OptionalBlock.isSet(paged.get("isToken"))));
        out.put("id", OptionalBlock.when(OptionalBlock.isSet(paged.get("isId"))));
        out.put("offset", OptionalBlock.when(OptionalBlock.isSet(paged.get("isOffset"))));
        out.put("page", OptionalBlock.when(OptionalBlock.isSet(paged.get("isPage"))));
        out.put("link", OptionalBlock.when(OptionalBlock.isSet(paged.get("isLink"))));
        out.put("nextUrl", OptionalBlock.when(OptionalBlock.isSet(paged.get("isBody"))));
        out.put("urlPaged", OptionalBlock.when(OptionalBlock.isSet(paged.get("isUrlPaged"))));
        out.put("pageCall", pageCall(OptionalBlock.isSet(paged.get("isUrlPaged"))));
        out.put("cursorPaged", OptionalBlock.when(!OptionalBlock.isSet(paged.get("isUrlPaged"))));
        out.put("moreFlagPropertyNames", OptionalBlock.of(OptionalBlock.isSet(paged.get("hasHasMore"))
                ? java.util.Objects.toString(paged.get("hasMorePropertyName"), "") : null));
        out.put("pageItems",
                OptionalBlock.isSet(paged.get("itemsFromBody")) ? "page" : "page." + paged.get("itemsPropertyName"));
        out.put("nextUrlSuffix", nextUrlSuffix(OptionalBlock.isSet(paged.get("nextUrlIsUri"))));
    }

    /**
     * The view of one API class: its documentation, its imports and its server types.
     *
     * @param result the processed operations of the class, as the templates see them
     * @param operations the {@code operations} map inside it
     * @return the values and lists, by the name the templates use
     */
    Map<String, Object> group(Map<String, Object> result, Map<String, Object> operations, String invokerPackage) {
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("groups", List.of(operations));
        out.put("streamImports", streamImports(result, invokerPackage));
        out.put("securityNoneImports", OptionalBlock.of(OptionalBlock.isSet(result.get("hasAnySecurityNoneOp"))
                ? "import " + invokerPackage + ".auth.NoAuth" : null));
        out.put("tagSummary", prose(lookup(result, operations, "tagSummary")));
        out.put("tagDescription", prose(lookup(result, operations, "tagDescription")));
        out.put("tagParent", prose(lookup(result, operations, "tagParent")));
        final Object docs = lookup(result, operations, "tagExternalDocs");
        final Map<?, ?> external = docs instanceof Map ? (Map<?, ?>) docs : Map.of();
        out.put("tagExternalDocs", externalDocs(external.get("description"), external.get("url"), docs instanceof Map));
        out.put("serverTypeDefs", serverTypes(list(lookup(result, operations, "serverTypeDefs"))));
        return out;
    }

    /**
     * The imports of the stream types an API class uses, in the order the class lists them.
     *
     * @param result the processed operations of the class, which say which types it uses
     * @param invokerPackage the package of the client
     * @return one import line per type the class uses
     */
    private static List<String> streamImports(Map<String, Object> result, String invokerPackage) {
        final List<String> lines = new ArrayList<>();
        for (final String[] stream : List.of(
                new String[] {"hasBodySource", "BodySource"},
                new String[] {"hasByteStream", "ByteStream"},
                new String[] {"hasJsonLinesStream", "JsonLinesStream"},
                new String[] {"hasPagedOps", "Paginator"},
                new String[] {"hasSseStream", "SseStream"},
                new String[] {"hasEventStream", "StreamOptions"})) {
            if (OptionalBlock.isSet(result.get(stream[0]))) {
                lines.add("import " + invokerPackage + "." + stream[1]);
            }
        }
        return lines;
    }

    @Nullable
    private static Object lookup(Map<String, Object> result, Map<String, Object> operations, String key) {
        return operations.containsKey(key) ? operations.get(key) : result.get(key);
    }

    private List<String> prose(@Nullable Object text) {
        return OptionalBlock.of(OptionalBlock.isSet(text) ? comment.apply(String.valueOf(text)) : null);
    }

    private List<Map<String, Object>> serverTypes(List<?> definitions) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object definition : definitions) {
            final Map<?, ?> type = (Map<?, ?>) definition;
            final List<Map<String, Object>> enums = new ArrayList<>();
            final List<Map<String, Object>> variants = new ArrayList<>();
            for (final Object entry : list(type.get("variants"))) {
                final Map<?, ?> variant = (Map<?, ?>) entry;
                final List<Map<String, Object>> variables = new ArrayList<>();
                for (final Object found : list(variant.get("serverVariables"))) {
                    final Map<?, ?> variable = (Map<?, ?>) found;
                    if (OptionalBlock.isSet(variable.get("hasEnumValues"))) {
                        enums.add(enumType(variable));
                    }
                    final Map<String, Object> item = new LinkedHashMap<>();
                    item.put("separator", separator(variables.size()));
                    item.put("variable", variable);
                    item.put("nameLiteral", literal.apply(String.valueOf(variable.get("name"))));
                    variables.add(item);
                }
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("variant", variant);
                item.put("descriptions", OptionalBlock.of(
                        OptionalBlock.isSet(variant.get("hasDescription")) ? variant.get("descriptionDoc") : null));
                item.put("classes", OptionalBlock.when(OptionalBlock.isSet(variant.get("hasVariables"))));
                item.put("objects", OptionalBlock.when(!OptionalBlock.isSet(variant.get("hasVariables"))));
                item.put("urlLiteral", literal.apply(String.valueOf(variant.get("url"))));
                item.put("variables", variables);
                variants.add(item);
            }
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("definition", type);
            item.put("enums", enums);
            item.put("variants", variants);
            out.add(item);
        }
        return out;
    }

    private static Map<String, Object> enumType(Map<?, ?> variable) {
        final List<?> declared = list(variable.get("enumValues"));
        final List<Map<String, Object>> values = new ArrayList<>();
        for (int i = 0; i < declared.size(); i++) {
            final Map<String, Object> value = new LinkedHashMap<>();
            value.put("value", declared.get(i));
            value.put("terminator", i == declared.size() - 1 ? ";" : ",");
            values.add(value);
        }
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("enumTypeName", variable.get("enumTypeName"));
        out.put("values", values);
        return out;
    }

    /**
     * Gives every server of an operation the view of that operation, so a partial reads it wherever it
     * stands.
     *
     * @param op the operation
     * @param view its view
     */
    static void share(CodegenOperation op, Map<String, Object> view) {
        op.vendorExtensions.put("kt", view);
        if (op.servers != null) {
            for (final CodegenServer server : op.servers) {
                server.vendorExtensions.put("kt", view);
            }
        }
    }

    private static String separator(int position) {
        return position == 0 ? "" : ", ";
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }
}
