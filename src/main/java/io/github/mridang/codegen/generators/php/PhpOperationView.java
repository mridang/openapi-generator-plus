package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.RetrySwitch;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the logicless PHP API templates print for an operation and for each of its parameters, read as
 * {@code vendorExtensions.phpView}. Every decision is made here: a value is spelled, and a part that may
 * be left out is a list of no items or one item. The code and the doc text stay in the templates.
 */
public final class PhpOperationView {

    /** Where the upper-case name of a constant takes an underscore in a camel-case operation id. */
    private static final java.util.regex.Pattern SNAKE_BOUNDARY =
            java.util.regex.Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");

    static final String KEY = "phpView";

    private final CodegenOperation op;
    private final Map<?, ?> decorators;
    private final DocText text;

    private PhpOperationView(CodegenOperation op, DocText text) {
        this.op = op;
        this.decorators = op.vendorExtensions.get("op") instanceof Map
                ? (Map<?, ?>) op.vendorExtensions.get("op")
                : Map.of();
        this.text = text;
    }

    /**
     * Attaches the view to the operation and to each of its parameters, after the shared pass has
     * decorated them and the PHP signature and return types are printed.
     *
     * @param op the operation
     * @param text the doc comment rules of PHP
     * @param sseTerminator the event that ends a stream of server-sent events, or null for none
     * @param last whether this is the last operation of its API class
     */
    static void attach(CodegenOperation op, DocText text, @Nullable String sseTerminator, boolean last) {
        final PhpOperationView view = new PhpOperationView(op, text);
        final Map<String, Object> out = new HashMap<>();
        view.describe(out);
        view.tags(out);
        view.methods(out, sseTerminator);
        view.request(out);
        view.pages(out);
        out.put("separators", OptionalBlock.when(!last));
        op.vendorExtensions.put(KEY, out);
        view.parameters();
    }


    private boolean flag(String key) {
        return OptionalBlock.isSet(decorators.get(key));
    }

    private List<?> list(String key) {
        final Object value = decorators.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String field(Map<?, ?> row, String key) {
        return Objects.toString(row.get(key), "");
    }

    private static List<String> filled(@Nullable String value) {
        return OptionalBlock.of(value == null || value.isEmpty() ? null : value);
    }

    private boolean returns() {
        return op.returnType != null && !op.returnType.isEmpty();
    }

    private void describe(Map<String, Object> out) {
        out.put("summary", DocText.Unescape.DOUBLE_QUOTED.apply(Objects.toString(op.summary, "")));
        out.put("httpInfoSummary",
                DocText.Unescape.DOUBLE_QUOTED.apply(OperationProse.withHttpInfo(op.summary, op.operationId)));
        out.put("notes", op.notes == null || op.notes.isEmpty() ? List.of() : List.of(text.comment(op.notes)));
        out.put("metadataName",
                SNAKE_BOUNDARY.matcher(Objects.toString(op.operationId, "")).replaceAll("_").toUpperCase(Locale.ROOT) + "_OPERATION");
        final List<String> metadata = new ArrayList<>();
        for (final Object line : list("metadataDocLines")) {
            metadata.add(text.comment(String.valueOf(line)));
        }
        out.put("metadataDocLines", metadata);
        out.put("scopeNotes", OptionalBlock.of(
                flag("hasScopeSummary") ? Objects.toString(decorators.get("scopesNote"), "") : null));
        final List<String> summaries = new ArrayList<>();
        for (final Object summary : list("responseSummaries")) {
            summaries.add(text.comment(String.valueOf(summary)));
        }
        out.put("responseSummaries", summaries);
        final boolean examples = flag("hasOperationExamples");
        out.put("exampleHeads", OptionalBlock.when(examples));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object element : examples ? list("operationExamples") : List.of()) {
            final Map<?, ?> example = (Map<?, ?>) element;
            final Map<String, Object> row = new HashMap<>();
            row.put("heading", text.comment(field(example, "heading")));
            row.put("summaries", filled(text.comment(field(example, "summary"))));
            row.put("descriptions", OptionalBlock.isSet(example.get("hasDescription"))
                    ? List.of(text.comment(field(example, "description")))
                    : List.of());
            row.put("value", text.comment(field(example, "value")));
            rows.add(row);
        }
        out.put("examples", rows);
        final boolean exposed = flag("hasExposedExtensions");
        out.put("extensionHeads", OptionalBlock.when(exposed));
        final List<String> extensions = new ArrayList<>();
        for (final Object element : exposed ? list("exposedExtensions") : List.of()) {
            final Map<?, ?> extension = (Map<?, ?>) element;
            extensions.add(text.comment(field(extension, "name") + ": " + field(extension, "value")));
        }
        out.put("extensions", extensions);
        out.put("deprecations", OptionalBlock.when(op.isDeprecated));
        final List<Map<String, String>> docs = new ArrayList<>();
        if (op.externalDocs != null) {
            docs.add(Map.of(
                    "url", text.comment(op.externalDocs.getUrl()),
                    "label", text.comment(op.externalDocs.getDescription())));
        }
        out.put("externalDocs", docs);
    }

    private void tags(Map<String, Object> out) {
        for (final boolean contract : new boolean[] {false, true}) {
            final List<Map<String, Object>> method = new ArrayList<>();
            final List<Map<String, Object>> info = new ArrayList<>();
            for (final CodegenParameter p : op.pathParams) {
                final boolean bare = OptionalBlock.isSet(p.vendorExtensions.get("needsPhpDoc"));
                method.add(parameterTag(p, contract, "", bare, true));
                info.add(parameterTag(p, contract, "", bare, false));
            }
            final CodegenParameter body = op.bodyParam;
            if (body != null) {
                final boolean bare = contract ? OptionalBlock.isSet(body.vendorExtensions.get("needsPhpDoc")) : body.isArray;
                final String orNull = body.required ? "" : "|null";
                method.add(parameterTag(body, contract, orNull, bare, true));
                info.add(parameterTag(body, contract, orNull, bare, false));
            }
            if (op.servers != null && !op.servers.isEmpty()) {
                final Map<String, Object> server = Map.of("tags", List.of(true),
                        "type", Objects.toString(decorators.get("serverClassName"), ""), "orNull", "|null", "name", "server",
                        "descriptions", List.of(OperationProse.server("null")), "deprecatedNote", "", "examples", List.of());
                method.add(server);
                info.add(server);
            }
            out.put(contract ? "interfaceMethodTags" : "methodTags", method);
            out.put(contract ? "interfaceInfoTags" : "infoTags", info);
        }
        final boolean declared = flag("hasOptionsParam");
        out.put("optionsTags", OptionalBlock.of(declared
                ? Map.of("className", Objects.toString(decorators.get("optionsClassName"), ""),
                        "orNull", flag("optionsParamRequired") ? "" : "|null")
                : null));
        out.put("perCallOptionsTags", OptionalBlock.of(!declared && (op.hasAuthMethods || flag("optionsMinted"))
                ? Objects.toString(decorators.get("optionsClassName"), "")
                : null));
        out.put("contentTypeTags", OptionalBlock.of(flag("hasMultipleConsumes")
                ? Objects.toString(decorators.get("effectiveConsumes"), "")
                : null));
        out.put("streamOptionsTags", OptionalBlock.when(flag("streamOnly")));
        out.put("returnTags", OptionalBlock.of(returns()
                ? Objects.toString(op.vendorExtensions.get("phpDocReturnType"), "")
                : null));
    }

    /**
     * The {@code @param} tag of a parameter and, on the method itself, the {@code @example} tags of its
     * named examples. A parameter with neither a description nor a type that needs saying has no tag.
     */
    private Map<String, Object> parameterTag(
            CodegenParameter p, boolean contract, String orNull, boolean bare, boolean method) {
        final boolean described = p.description != null && !p.description.isEmpty();
        final Map<String, Object> row = new HashMap<>();
        row.put("tags", OptionalBlock.when(described || bare));
        row.put("type", Objects.toString(p.vendorExtensions.get(contract ? "phpDocType" : "docType"), ""));
        row.put("orNull", orNull);
        row.put("name", Objects.toString(p.paramName, ""));
        row.put("descriptions", described
                ? List.of(text.line(DocText.Unescape.DOUBLE_QUOTED.apply(p.description)))
                : List.of());
        row.put("deprecatedNote", described ? OperationProse.parameterNote(p) : "");
        final List<String> examples = new ArrayList<>();
        final Object named = p.vendorExtensions.get("pluralExamples");
        if (method && named instanceof List) {
            for (final Object element : (List<?>) named) {
                final Map<?, ?> example = (Map<?, ?>) element;
                examples.add(text.comment(field(example, "value") + " " + DocExamples.label(example)));
            }
        }
        row.put("examples", examples);
        return row;
    }

    private void methods(Map<String, Object> out, @Nullable String sseTerminator) {
        final boolean streamOnly = returns() && flag("streamOnly");
        out.put("streamMethods", OptionalBlock.when(streamOnly));
        final Object scopes = decorators.get("scopeSummary");
        final boolean scoped = flag("scopeSummary");
        out.put("scopeCell", scoped ? Objects.toString(scopes, "") : "none");
        out.put("listedStreams", OptionalBlock.of(flag("streamOnly")
                ? Objects.toString(decorators.get("streamMethodName"), "")
                : null));
        out.put("listedPlains", OptionalBlock.when(!flag("streamOnly")));
        out.put("resultMethods", OptionalBlock.when(returns() && !streamOnly));
        out.put("voidMethods", OptionalBlock.when(!returns()));
        out.put("returningMethods", OptionalBlock.when(returns()));
        out.put("methodName", flag("streamOnly")
                ? Objects.toString(decorators.get("streamMethodName"), "")
                : Objects.toString(op.operationId, ""));
        out.put("streamOptionsParameter", flag("streamOnly") ? ", ?StreamOptions $streamOptions = null" : "");
        final Object nativeReturn = op.vendorExtensions.get("phpNativeReturnType");
        out.put("nativeReturnSuffix", nativeReturn == null ? "" : ": " + nativeReturn);

        final List<String> parameters = new ArrayList<>();
        final List<String> forwarded = new ArrayList<>();
        final StringBuilder forwardedBefore = new StringBuilder();
        final StringBuilder pageParameters = new StringBuilder();
        for (final Object element : list("signatureArgs")) {
            final Map<?, ?> argument = (Map<?, ?>) element;
            parameters.add(field(argument, "phpParameter"));
            forwarded.add("$" + field(argument, "paramName"));
            forwardedBefore.append('$').append(field(argument, "paramName")).append(", ");
            pageParameters.append(field(argument, "phpPageParameter")).append(", ");
        }
        out.put("parameters", String.join(", ", parameters));
        out.put("arguments", String.join(", ", forwarded));
        out.put("leadingArguments", forwardedBefore.toString());
        out.put("leadingPageParameters", pageParameters.toString());

        final boolean multipleConsumes = flag("hasMultipleConsumes");
        final String callName = callName();
        final String call = "$this->" + callName + "(" + String.join(", ", forwarded)
                + (multipleConsumes ? ", $requestContentType" : "") + ")";
        out.put("callName", callName);
        out.put("callExpression", call);
        out.put("sentCall", OptionalBlock.isSet(pagination().get("isUrlPaged")) ? "$call" : call);
        out.put("contentTypeFallback", multipleConsumes ? "$requestContentType ?? " : "");
        out.put("contentTypeForward", multipleConsumes ? ", $requestContentType" : "");
        out.put("contentTypeParameter", multipleConsumes ? ", ?string $requestContentType = null" : "");
        out.put("optionsArrow", flag("hasOptionsParam") && flag("optionsParamRequired") ? "->" : "?->");
        out.put("maxRetriesArgument", RetrySwitch.isOff(op.vendorExtensions) ? "0" : "$options" + out.get("optionsArrow") + "maxRetries");
        final boolean anonymous = flag("securityNone");
        out.put("authArgument", anonymous ? "NoAuth::instance()" : "null");
        out.put("authenticatedNotes", OptionalBlock.when(!anonymous));
        out.put("anonymousNotes", OptionalBlock.when(anonymous));
        out.put("produces", mediaTypes(op.produces));
        final boolean rawBody = op.bodyParam != null && op.bodyParam.isBinary;
        out.put("rawBodies", OptionalBlock.when(rawBody));
        out.put("rawBodyLiteral", String.valueOf(rawBody));

        final boolean sse = flag("streamsSse");
        out.put("requestStreamArguments",
                flag("streamOnly") ? ", " + sse + ", $streamOptions" : "");
        out.put("streamInvoker", sse ? "invokeApiForSse" : flag("streamsJsonLines") ? "invokeApiForJsonLines" : "");
        out.put("itemTypeArgument", itemTypeArgument());
        final boolean terminated = sseTerminator != null && !sseTerminator.isEmpty();
        out.put("serverSentEvents", OptionalBlock.when(sse));
        out.put("terminatorArgument", terminated ? "'" + sseTerminator + "'" : "null");
        out.put("recordSeparators", OptionalBlock.when(!sse && flag("streamRecordSeparated")));

        final boolean binary = flag("streamsBinary");
        out.put("resultInvoker", binary ? "invokeApiForStream" : "invokeApiForResult");
        out.put("returnTypes", !returns() || binary ? List.of() : List.of(returnTypeSpelling(op)));
        for (final Object element : list("successResponses")) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> row = (Map<String, Object>) element;
            final boolean bytes = row.get("member") instanceof SuccessResponses.Member member && member.isBytes();
            row.put("deserializedType", bytes ? "byte" : Objects.toString(row.get("returnType"), ""));
        }
        out.put("successMaps", OptionalBlock.when(!binary && flag("hasMultiple2xx")));
        out.put("errorMaps", OptionalBlock.when(flag("hasErrorSchemaResponses")));
    }

    /**
     * The item type argument of a stream: the quoted item class when the stream is typed, nothing when it
     * is typed but names no item, and {@code null} when it is untyped.
     */
    private String itemTypeArgument() {
        if (!flag("streamTyped")) {
            return "null";
        }
        final Object item = decorators.get("streamItem");
        return item == null ? "" : "'" + item + "'";
    }

    /** How the success type of an operation is named to the deserializer. */
    static String returnTypeSpelling(CodegenOperation op) {
        final CodegenProperty property = op.returnProperty;
        if (OptionalBlock.isSet(op.returnContainer)) {
            final String items = property == null || property.items == null ? "" : deserializedAs(property.items);
            return "'" + op.returnType + "<" + items + ">'";
        }
        if (property == null) {
            return "'" + op.returnType + "'";
        }
        if (property.isModel) {
            return op.returnType + "::class";
        }
        return "'" + (property.isByteArray ? "byte" : op.returnType) + "'";
    }

    /** How the deserializer names one level of a container, with the levels below it. */
    static String deserializedAs(CodegenProperty property) {
        if (property.isArray || property.isMap) {
            return property.dataType + "<" + (property.items == null ? "" : deserializedAs(property.items)) + ">";
        }
        return Objects.toString(property.isPrimitiveType ? property.dataType : property.complexType, "");
    }

    private static List<Map<String, String>> mediaTypes(@Nullable List<Map<String, String>> declared) {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final Map<String, String> entry : declared == null ? List.<Map<String, String>>of() : declared) {
            out.add(Map.of("separator", out.isEmpty() ? "" : ", ",
                    "mediaType", Objects.toString(entry.get("mediaType"), "")));
        }
        return out;
    }

    private static String missingMessage(final CodegenParameter p) {
        return Objects.toString(p.vendorExtensions.get("missingMessage"), "");
    }

    private void request(Map<String, Object> out) {
        final List<Map<String, String>> guards = new ArrayList<>();
        for (final CodegenParameter p : op.pathParams) {
            if (guarded(p)) {
                guards.add(Map.of("variable", "$" + p.paramName, "missingMessage", missingMessage(p)));
            }
        }
        final List<Map<String, Object>> optionGuards = new ArrayList<>();
        for (final List<CodegenParameter> parameters
                : List.of(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            for (final CodegenParameter p : parameters) {
                /* Every required one has a place, guarded or not: it is followed by an empty line. */
                if (p.required) {
                    optionGuards.add(Map.of("guards", OptionalBlock.of(guarded(p)
                            ? Map.of("variable", "$options->" + p.paramName,
                                    "missingMessage", missingMessage(p))
                            : null)));
                }
            }
        }
        out.put("emptyGuards", guards);
        out.put("optionGuards", optionGuards);
        out.put("serverOverrides", OptionalBlock.when(op.servers != null && !op.servers.isEmpty()));
        out.put("cookies", OptionalBlock.when(op.getHasCookieParams()));
        final boolean form = op.getHasFormParams();
        out.put("forms", OptionalBlock.when(form));
        final boolean ordered = !form && PositionalParts.isOrdered(op.bodyParam);
        out.put("bodies", OptionalBlock.of(!form && op.bodyParam != null && !ordered ? op.bodyParam.paramName : null));
        out.put("orderedTable", orderedTable(ordered ? op.bodyParam : null));
        out.put("bodiless", OptionalBlock.when(!form && op.bodyParam == null));

        final boolean selects = flag("hasMultipleConsumes");
        final boolean ranges = selects && flag("hasMediaRangeConsumes");
        out.put("contentTypeSelections", OptionalBlock.when(selects));
        out.put("rangeChecks", OptionalBlock.when(ranges));
        out.put("exactChecks", OptionalBlock.when(selects && !ranges));
        out.put("consumes", mediaTypes(op.consumes));
        final List<Map<String, String>> prefixes = new ArrayList<>();
        for (final Object element : list("mediaRangePrefixes")) {
            prefixes.add(Map.of("separator", prefixes.isEmpty() ? "" : ", ",
                    "prefix", field((Map<?, ?>) element, "prefix")));
        }
        out.put("rangePrefixes", prefixes);
    }

    private static boolean guarded(CodegenParameter p) {
        return p.required && !p.isUuid && OptionalBlock.isSet(p.vendorExtensions.get("phpStringTyped"));
    }

    private Map<?, ?> pagination() {
        final Object value = decorators.get("pagination");
        return value instanceof Map ? (Map<?, ?>) value : Map.of();
    }

    /**
     * The name of the private method that checks the arguments of the operation and describes its call. PHP
     * compares method names without case, so a suffix alone could give it the name of another operation.
     */
    private String callName() {
        final String method = Objects.toString(decorators.get("helperName"), Objects.toString(op.operationId, ""));
        return method.isEmpty() ? "" : "callOf" + method.substring(0, 1).toUpperCase(Locale.ROOT) + method.substring(1);
    }

    /**
     * An argument as the fetch of one page passes it on. The first page takes the options as the caller gave
     * them, because a request URL names the first page only (D966), and every later one a copy with its cursor.
     */
    private static String forwarded(Map<?, ?> argument, String kind, Map<?, ?> pagination) {
        final String later = field(argument, "phpForward" + kind);
        final String start = field(pagination, "requestParamName");
        return !OptionalBlock.isSet(argument.get("isOptions")) || start.isEmpty()
                ? later
                : "$page" + kind + " === $pageOptions->" + start + " ? $pageOptions : " + later;
    }

    private void pages(Map<String, Object> out) {
        final Map<?, ?> pagination = pagination();
        out.put("paged", OptionalBlock.when(returns() && flag("hasPagesMethod")));
        final boolean urlPaged = OptionalBlock.isSet(pagination.get("isUrlPaged"));
        out.put("urlPaged", OptionalBlock.when(urlPaged));
        for (final String style : List.of("Token", "Id", "Offset", "Page", "Link", "Body")) {
            out.put("paged" + style, OptionalBlock.when(OptionalBlock.isSet(pagination.get("is" + style))));
        }
        final boolean more = OptionalBlock.isSet(pagination.get("hasHasMore"));
        final String hasMoreProperty = Objects.toString(pagination.get("hasMorePropertyName"), "");
        out.put("pagerHasMoreArgument", more
                ? "static fn (" + Objects.toString(op.vendorExtensions.get("phpNativeReturnType"), "")
                        + " $page): ?bool => $page->" + hasMoreProperty + ","
                : "null,");
        out.put("listEndClause", more ? " or when its `" + hasMoreProperty + "` is false" : "");
        final boolean fromBody = OptionalBlock.isSet(pagination.get("itemsFromBody"));
        out.put("itemsFromBody", OptionalBlock.when(fromBody));
        out.put("itemsFromProperty", OptionalBlock.when(!fromBody));

        final List<String> parameters = new ArrayList<>();
        final Map<String, List<String>> forwards = new HashMap<>();
        final StringBuilder leadingUrl = new StringBuilder();
        List<?> optionsDefaults = List.of();
        List<Boolean> optionsPassed = List.of();
        for (final Object element : list("signatureArgs")) {
            final Map<?, ?> argument = (Map<?, ?>) element;
            parameters.add(field(argument, "phpPagedParameter"));
            for (final String kind : List.of("Cursor", "Offset", "Number")) {
                forwards.computeIfAbsent(kind, k -> new ArrayList<>()).add(forwarded(argument, kind, pagination));
            }
            leadingUrl.append(field(argument, "phpForwardUrl")).append(", ");
            if (OptionalBlock.isSet(argument.get("isOptions"))) {
                final boolean optional = OptionalBlock.isSet(argument.get("nullable"));
                optionsDefaults = OptionalBlock.of(optional ? field(argument, "dataType") : null);
                optionsPassed = OptionalBlock.when(!optional);
            }
        }
        out.put("pagedParameters", String.join(", ", parameters));
        for (final String kind : List.of("Cursor", "Offset", "Number")) {
            out.put("forward" + kind, String.join(", ", forwards.getOrDefault(kind, List.of())));
        }
        out.put("leadingUrlArguments", leadingUrl.toString());
        out.put("pageOptionsDefaults", optionsDefaults);
        out.put("pageOptionsPassed", optionsPassed);
    }

    private void parameters() {
        for (final CodegenParameter p : op.pathParams) {
            final DecidedParameter d = decided(p);
            final Map<String, Object> out = new HashMap<>();
            out.put("content", OptionalBlock.when(d.queryContent()));
            out.put("styled", OptionalBlock.when(!d.queryContent()));
            out.put("encoded", OptionalBlock.when(d.queryContent() && !d.pathAllowReserved()));
            out.put("reserved", OptionalBlock.when(d.pathAllowReserved()));
            out.put("reservedContent", OptionalBlock.when(d.pathAllowReserved() && d.queryContent()));
            out.put("pagedDescriptions", p.description == null || p.description.isEmpty()
                    ? List.of()
                    : List.of(text.line(DocText.Unescape.DOUBLE_QUOTED.apply(p.description))));
            p.vendorExtensions.put(KEY, out);
        }
        final boolean optionsRequired = flag("optionsParamRequired");
        for (final CodegenParameter p : op.queryParams) {
            final DecidedParameter d = decided(p);
            final Map<String, Object> out = new HashMap<>();
            out.put("allowReserved", OptionalBlock.when(d.allowReserved()));
            out.put("content", OptionalBlock.when(d.queryContent()));
            out.put("deepAlways", OptionalBlock.when(d.queryDeepObject() && d.valueAlwaysSet()));
            out.put("deepGuarded", OptionalBlock.when(d.queryDeepObject() && !d.valueAlwaysSet()));
            out.put("requiredNullable", OptionalBlock.when(d.queryRequiredNullable()));
            out.put("allowEmptyRequiredOptions", OptionalBlock.when(d.queryStyledAllowEmpty() && optionsRequired));
            out.put("allowEmptyNullableOptions", OptionalBlock.when(d.queryStyledAllowEmpty() && !optionsRequired));
            out.put("styledRequired", OptionalBlock.when(d.queryStyled() && p.required));
            out.put("styledOptional", OptionalBlock.when(d.queryStyled() && !p.required));
            p.vendorExtensions.put(KEY, out);
        }
        for (final CodegenParameter p : op.headerParams) {
            final boolean content = decided(p).queryContent();
            final Map<String, Object> out = new HashMap<>();
            out.put("requiredContent", OptionalBlock.when(p.required && content));
            out.put("requiredStyled", OptionalBlock.when(p.required && !content));
            out.put("optionalContent", OptionalBlock.when(!p.required && content));
            out.put("optionalStyled", OptionalBlock.when(!p.required && !content));
            p.vendorExtensions.put(KEY, out);
        }
        for (final CodegenParameter p : op.cookieParams) {
            final DecidedParameter d = decided(p);
            final boolean pairs = d.cookieStyle();
            final boolean content = !pairs && d.queryContent();
            final boolean styled = !pairs && !d.queryContent();
            final Map<String, Object> out = new HashMap<>();
            out.put("requiredPairs", OptionalBlock.when(p.required && pairs));
            out.put("requiredContent", OptionalBlock.when(p.required && content));
            out.put("requiredStyled", OptionalBlock.when(p.required && styled));
            out.put("optionalPairs", OptionalBlock.when(!p.required && pairs));
            out.put("optionalContent", OptionalBlock.when(!p.required && content));
            out.put("optionalStyled", OptionalBlock.when(!p.required && styled));
            p.vendorExtensions.put(KEY, out);
        }
        for (final CodegenParameter p : op.formParams) {
            final DecidedParameter d = decided(p);
            final boolean styled = OptionalBlock.isSet(d.formStyled());
            final boolean part = OptionalBlock.isSet(d.partEncoded());
            final boolean plain = !styled && !part;
            final Map<String, Object> out = new HashMap<>();
            out.put("allowReserved", OptionalBlock.when(OptionalBlock.isSet(d.formAllowReserved())));
            out.put("requiredStyled", OptionalBlock.when(p.required && styled));
            out.put("requiredPart", OptionalBlock.when(p.required && part));
            out.put("requiredPlain", OptionalBlock.when(p.required && plain));
            out.put("optionalOpenings", OptionalBlock.when(!p.required));
            out.put("optionalStyled", OptionalBlock.when(!p.required && styled));
            out.put("optionalPart", OptionalBlock.when(!p.required && part));
            out.put("optionalPlain", OptionalBlock.when(!p.required && plain));
            final List<Map<String, String>> headers = new ArrayList<>();
            final Object declared = d.partHeaders();
            for (final Object element : declared instanceof List ? (List<?>) declared : List.of()) {
                final Map<?, ?> header = (Map<?, ?>) element;
                headers.add(Map.of(
                        "separator", headers.isEmpty() ? "" : ", ",
                        "name", PhpModelDescriptor.DESCRIPTOR.escapeString(field(header, "name")),
                        "value", PhpModelDescriptor.DESCRIPTOR.escapeString(field(header, "value"))));
            }
            out.put("partTypeExpression", partTypeExpression(p, d));
            out.put("partHeadersExpression", partHeadersExpression(p, headers));
            out.put("partNestedLiteral", nestedExpression(d.partNested()));
            p.vendorExtensions.put(KEY, out);
        }
    }

    /**
     * The PHP expression of a part's Content-Type (D297): the type the caller chose among those the encoding
     * lists, checked by the runtime, or else the declared type as a string literal (or null).
     */
    private static String partTypeExpression(final CodegenParameter part, final DecidedParameter decided) {
        final Object option = part.vendorExtensions.get("partTypeOption");
        if (option instanceof CodegenParameter codegenParameter) {
            final List<String> allowed = new ArrayList<>();
            for (final String type : decided.partChoices()) {
                allowed.add("'" + PhpModelDescriptor.DESCRIPTOR.escapeString(type) + "'");
            }
            return "ValueSerializer::partContentType('"
                    + PhpModelDescriptor.DESCRIPTOR.escapeString(part.baseName) + "', $options->"
                    + codegenParameter.paramName + ", [" + String.join(", ", allowed) + "])";
        }
        final String declaredType = Objects.toString(decided.partContentType(), "");
        return declaredType.isEmpty()
                ? "null"
                : "'" + PhpModelDescriptor.DESCRIPTOR.escapeString(declaredType) + "'";
    }

    /**
     * The PHP expression of a part's headers (D298): the fixed headers as an array literal, wrapped with the
     * headers the caller supplies when the schema leaves any open. Unset supplied headers are left out.
     */
    private static String partHeadersExpression(final CodegenParameter part, final List<Map<String, String>> fixed) {
        final StringBuilder literal = new StringBuilder("[");
        for (final Map<String, String> header : fixed) {
            literal.append(header.get("separator")).append('\'').append(header.get("name")).append("' => '")
                    .append(header.get("value")).append('\'');
        }
        literal.append(']');
        final List<String> supplied = new ArrayList<>();
        final Object rows = part.vendorExtensions.get("partHeaderOptions");
        for (final Object row : rows instanceof List ? (List<?>) rows : List.of()) {
            final Map<?, ?> entry = (Map<?, ?>) row;
            final CodegenParameter option = java.util.Objects.requireNonNull((CodegenParameter) entry.get("param"));
            supplied.add("'" + PhpModelDescriptor.DESCRIPTOR.escapeString(String.valueOf(entry.get("name")))
                    + "' => $options->" + option.paramName);
        }
        if (supplied.isEmpty()) {
            return literal.toString();
        }
        return "ValueSerializer::partHeaders('" + PhpModelDescriptor.DESCRIPTOR.escapeString(part.baseName)
                + "', " + literal + ", [" + String.join(", ", supplied) + "])";
    }

    private static DecidedParameter decided(CodegenParameter p) {
        return Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided"));
    }

    /**
     * The ordered multipart body (D287) for the prelude: its argument name, the PHP expression of each leading
     * position's encoding (with the separator before it) and of the later positions'. Empty when none.
     */
    private static List<Map<String, Object>> orderedTable(@Nullable final CodegenParameter body) {
        if (body == null) {
            return List.of();
        }
        return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(body,
                described -> partEncodingExpression(described), "", "null"));
    }

    /**
     * The PHP expression of a described nested encoding (#69): its named parts, its leading and later positions.
     *
     * @param nested the described nested encoding, or null
     * @return the nested encoding array, or {@code "null"}
     */
    public static String nestedExpression(@Nullable final Object nested) {
        if (!(nested instanceof Map)) {
            return "null";
        }
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + PhpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "' => "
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
        return "['named' => [" + String.join(", ", named) + "], 'prefix' => [" + String.join(", ", prefix)
                + "], 'item' => " + (item == null ? "null" : partEncodingExpression(asStringMap(item))) + "]";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(@Nullable final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The PHP array of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "null" : "'" + PhpModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("'" + PhpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "' => '"
                        + PhpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "'");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", 'nested' => " + nestedExpression(described.get(PositionalParts.NESTED));
        return "['contentType' => " + type + ", 'headers' => [" + String.join(", ", pairs) + "]" + nested + "]";
    }
}
