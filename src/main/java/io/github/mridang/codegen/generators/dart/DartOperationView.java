package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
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

    private Map<?, ?> deco() {
        final Object deco = op.vendorExtensions.get("op");
        return deco instanceof Map ? (Map<?, ?>) deco : Map.of();
    }

    static boolean present(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return !"".equals(value);
    }

    static String doc(@Nullable Object text) {
        return BetterDartCodegen.toDartDocProse(
                DocText.Unescape.DOUBLE_QUOTED.apply(Objects.toString(text, "")));
    }

    static List<String> docBlock(@Nullable Object text) {
        return present(text) ? List.of(doc(text)) : List.of();
    }

    /** Printed when the operation is only offered as a stream. */
    public List<Boolean> streamOnly() {
        return OptionalBlock.when(present(decided().opStreamOnly()));
    }

    /** Printed when the operation is an ordinary call. */
    public List<Boolean> ordinary() {
        return OptionalBlock.when(!present(decided().opStreamOnly()));
    }

    /** Printed when the operation is deprecated. */
    public List<Boolean> deprecated() {
        return OptionalBlock.when(op.isDeprecated);
    }

    /** Printed when the operation has a paged method. */
    public List<Boolean> paged() {
        return OptionalBlock.when(present(decided().opHasPagesMethod()));
    }

    /** Printed when the caller chooses among several request content types. */
    public List<Boolean> multipleConsumes() {
        return OptionalBlock.when(present(decided().opHasMultipleConsumes()));
    }

    /** Printed when the operation has at most one request content type. */
    public List<Boolean> singleConsumes() {
        return OptionalBlock.when(!present(decided().opHasMultipleConsumes()));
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

    /** Printed when the operation returns a value. */
    public List<Boolean> returning() {
        return OptionalBlock.when(present(op.returnType));
    }

    /** Printed when the operation returns nothing. */
    public List<Boolean> returningNothing() {
        return OptionalBlock.when(!present(op.returnType));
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
        return String.join(", ", leadingArgumentNames());
    }

    /** The names of the arguments, for a call that passes a further argument after them. */
    public List<String> leadingArgumentNames() {
        final List<String> out = new ArrayList<>();
        arguments().forEach(a -> out.add(Objects.toString(a.get("paramName"), "")));
        return out;
    }

    /** The parameters of the signature, for a signature that has a further parameter after them. */
    public List<String> leadingParameters() {
        return forms("parameter");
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
    public List<Boolean> optionsArgument() {
        return OptionalBlock.when(arguments().stream().anyMatch(a -> slot(a).slotOptions()));
    }

    /** The type of the Options argument, when the caller may leave it out. */
    public List<String> defaultedOptionsTypes() {
        final List<String> out = new ArrayList<>();
        if (!present(decided().opOptionsParamRequired())) {
            arguments().stream()
                    .filter(a -> slot(a).slotOptions())
                    .forEach(a -> out.add(Objects.toString(a.get("dataType"), "")));
        }
        return out;
    }

    /** Printed when the Options object carries parameters of the operation. */
    public List<Boolean> parameterOptions() {
        return OptionalBlock.when(present(decided().opHasOptionsParam()));
    }

    /** Printed when the Options object carries only the per-call settings. */
    public List<Boolean> callOptions() {
        return OptionalBlock.when(!present(decided().opHasOptionsParam()));
    }

    /** The summary as documentation lines. */
    public List<String> summaryDocs() {
        return docBlock(op.summary);
    }

    /** The notes as documentation lines. */
    public List<String> notesDocs() {
        return docBlock(op.notes);
    }

    /** The note on the scopes of the operation. */
    public List<String> scopeNotes() {
        return present(decided().opHasScopeSummary())
                ? List.of(Objects.toString(deco().get("scopesNote"), ""))
                : List.of();
    }

    /** The summaries of the responses as documentation lines. */
    public List<String> responseSummaryDocs() {
        final Object summaries = decided().opResponseSummaries();
        final List<String> out = new ArrayList<>();
        if (summaries instanceof List) {
            ((List<?>) summaries).forEach(s -> out.add(doc(s)));
        } else if (present(summaries)) {
            out.add(doc(summaries));
        }
        return out;
    }

    /** The described parameters, each with its name and its description as documentation lines. */
    public List<Map<String, String>> parameterDocs() {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final CodegenParameter p : op.allParams) {
            if (present(p.description)) {
                out.add(Map.of("paramName", p.paramName, "text", doc(p.description)));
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

    /** The named examples of the parameters, with their texts as documentation lines. */
    public List<Map<String, String>> namedExampleDocs() {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final CodegenParameter p : op.allParams) {
            final Object decidedParameter = p.vendorExtensions.get("decided");
            if (!(decidedParameter instanceof DecidedParameter)) {
                continue;
            }
            final Object examples = ((DecidedParameter) decidedParameter).namedExamples();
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

    /** Printed when there are examples of the whole operation, ahead of them. */
    public List<Boolean> operationExamples() {
        return OptionalBlock.when(present(decided().opHasOperationExamples()));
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
                        "descriptions", present(row.get("hasDescription"))
                                ? List.of(doc(row.get("description"))) : List.of(),
                        "value", BetterDartCodegen.toDartDocLines(Objects.toString(row.get("value"), ""))));
            }
        }
        return out;
    }

    /** Printed when the operation has exposed extensions, ahead of them. */
    public List<Boolean> exposedExtensions() {
        return OptionalBlock.when(present(decided().opHasExposedExtensions()));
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
                final boolean schema = present(row.get("hasSchema"));
                out.add(Map.of(
                        "status", Objects.toString(row.get("status"), ""),
                        "className", Objects.toString(row.get(schema ? "schemaClassName" : "statusClassName"), ""),
                        "schemaBodies", schema
                                ? List.of(Objects.toString(row.get("schemaName"), "")) : List.of()));
            }
        }
        return out;
    }

    /** The operation id on the wire, escaped for a string literal. */
    public String operationIdLiteral() {
        final String written = op.operationIdOriginal;
        return BetterDartCodegen.escapeDartString(written == null || written.isEmpty() ? op.operationId : written);
    }

    /** The path template, escaped for a string literal. */
    public String urlTemplateLiteral() {
        return BetterDartCodegen.escapeDartString(Objects.toString(op.path, ""));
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
    public List<Boolean> rawBody() {
        final Object body = op.bodyParam == null ? null : op.bodyParam.vendorExtensions.get("decided");
        return OptionalBlock.when(body instanceof DecidedParameter && present(((DecidedParameter) body).paramBinary()));
    }

    /** Printed when the records of the stream are separated. */
    public List<Boolean> recordSeparated() {
        return OptionalBlock.when(present(decided().opStreamRecordSeparated()));
    }

    /** What the call passes as its authenticator. */
    public String authArgument() {
        if (op.hasAuthMethods) {
            return "auth";
        }
        return present(decided().opSecurityNone()) ? "noAuth" : "null";
    }

    /** Printed when error responses decode into schemas. */
    public List<Boolean> errorSchemas() {
        return OptionalBlock.when(present(decided().opHasErrorSchemaResponses()));
    }

    /** The method of the base class that opens the typed stream. */
    public String streamInvoker() {
        return present(decided().opStreamsSse()) ? "invokeApiForSse" : "invokeApiForJsonLines";
    }

    /** The decoder of a stream of models that have one of their own. */
    public List<String> ownItemDecoders() {
        final Object decode = deco().get("streamItemDecode");
        return present(decided().opStreamTyped()) && present(deco().get("streamItemIsModel")) && present(decode)
                ? List.of(Objects.toString(decode)) : List.of();
    }

    /** Printed when the stream items are models that decode through their factory. */
    public List<Boolean> factoryItemDecoder() {
        return OptionalBlock.when(present(decided().opStreamTyped()) && present(deco().get("streamItemIsModel"))
                && !present(deco().get("streamItemDecode")));
    }

    /** Printed when the stream items are not models. */
    public List<Boolean> rawItemDecoder() {
        return OptionalBlock.when(present(decided().opStreamTyped()) && !present(deco().get("streamItemIsModel")));
    }

    /** The event that ends a server-sent event stream, when one is configured. */
    public List<String> terminators() {
        return present(decided().opStreamsSse()) && present(options.get("hasSseTerminator"))
                ? List.of(Objects.toString(options.get("sseTerminator"), "")) : List.of();
    }

    /** Printed when the response is returned as a byte stream. */
    public List<Boolean> binary() {
        return OptionalBlock.when(present(decided().opStreamsBinary()));
    }

    /** Printed when the response is read in full. */
    public List<Boolean> buffered() {
        return OptionalBlock.when(!present(decided().opStreamsBinary()));
    }

    /** Printed when the pages of the operation are fetched by URL. */
    public List<Boolean> urlPaged() {
        return OptionalBlock.when(present(decided().pagingUrlPaged()));
    }

    /** Printed when each success status decodes as its own type. */
    public List<Boolean> decodedByStatus() {
        return OptionalBlock.when(
                !present(decided().opStreamsBinary()) && present(decided().opHasMultiple2xx()));
    }

    /** The statement that decodes the one success type, when there is one. */
    public List<String> returnDeserializers() {
        return !present(decided().opStreamsBinary()) && !present(decided().opHasMultiple2xx())
                && present(op.returnType)
                ? List.of(Objects.toString(deco().get("returnDeserialize"), "")) : List.of();
    }

    /** The success responses, each saying whether it covers the whole range or one status. */
    public List<Map<String, Object>> successRows() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object rows = decided().opSuccessResponses();
        if (rows instanceof List) {
            for (final Object item : (List<?>) rows) {
                final Map<?, ?> row = (Map<?, ?>) item;
                final boolean range = present(row.get("isRange"));
                out.add(Map.of(
                        "ranges", OptionalBlock.when(range),
                        "statusCodes", range ? List.of() : List.of(Objects.toString(row.get("statusCode"), "")),
                        "decodeText", Objects.toString(row.get("decodeText"), "")));
            }
        }
        return out;
    }

    /** Printed when the list pages by a cursor token. */
    public List<Boolean> tokenPaged() {
        return OptionalBlock.when(present(decided().pagingToken()));
    }

    /** Printed when the list pages by the id of the last item. */
    public List<Boolean> idPaged() {
        return OptionalBlock.when(present(decided().pagingId()));
    }

    /** Printed when the list pages by offset. */
    public List<Boolean> offsetPaged() {
        return OptionalBlock.when(present(decided().pagingOffset()));
    }

    /** Printed when the list pages by page number. */
    public List<Boolean> numberPaged() {
        return OptionalBlock.when(present(decided().pagingPage()));
    }

    /** Printed when the list pages by the Link header. */
    public List<Boolean> linkPaged() {
        return OptionalBlock.when(present(decided().pagingLink()));
    }

    /** Printed when the list pages by a URL in the body. */
    public List<Boolean> bodyPaged() {
        return OptionalBlock.when(present(decided().pagingBody()));
    }

    /** Printed when a page says whether more follow. */
    public List<Boolean> hasMore() {
        return OptionalBlock.when(present(decided().pagingHasHasMore()));
    }

    /** Printed when the body of a page is its list of items. */
    public List<Boolean> itemsAreBody() {
        return OptionalBlock.when(present(decided().pagingItemsFromBody()));
    }

    /** Printed when the items of a page are a property of its body. */
    public List<Boolean> itemsAreProperty() {
        return OptionalBlock.when(!present(decided().pagingItemsFromBody()));
    }

    /** Printed when the next URL of a page is typed as a Uri. */
    public List<Boolean> nextUrlIsUri() {
        final Object pagination = deco().get("pagination");
        return OptionalBlock.when(pagination instanceof Map && present(((Map<?, ?>) pagination).get("nextUrlIsUri")));
    }

    /** Printed when the operation declares security schemes. */
    public List<Boolean> schemeSecured() {
        return OptionalBlock.when(op.hasAuthMethods);
    }

    /** The requirement groups of an operation that needs several schemes at once. */
    public List<Map<String, Object>> requirementAuth() {
        if (!present(decided().opHasAllOfGroup())) {
            return List.of();
        }
        final Object value = deco().get("securityGroups");
        final List<Map<String, Object>> groups = new ArrayList<>();
        if (value instanceof List) {
            final List<?> rows = (List<?>) value;
            for (int i = 0; i < rows.size(); i++) {
                groups.add(Map.of(
                        "schemes", separated(((Map<?, ?>) rows.get(i)).get("schemes"), "name"),
                        "separator", i == rows.size() - 1 ? "" : ", "));
            }
        }
        return List.of(Map.of("groups", groups));
    }

    /** The schemes of an operation any one of which authorises it. */
    public List<Map<String, Object>> schemeAuth() {
        return present(decided().opHasAllOfGroup())
                ? List.of() : List.of(Map.of("schemes", separated(op.authMethods, "name")));
    }

    /** Printed when the operation has servers of its own to choose from. */
    public List<Boolean> serverSelection() {
        return OptionalBlock.when(op.servers != null && !op.servers.isEmpty());
    }

    /** Printed when the operation has cookie parameters. */
    public List<Boolean> cookies() {
        return OptionalBlock.when(op.cookieParams != null && !op.cookieParams.isEmpty());
    }

    /** Printed when the request body is built from form fields. */
    public List<Boolean> form() {
        return OptionalBlock.when(op.getHasFormParams());
    }

    /** The names of the form fields that are sent as raw bytes. */
    public List<String> binaryFormFields() {
        final List<String> out = new ArrayList<>();
        for (final CodegenParameter p : op.formParams) {
            final Object parameter = p.vendorExtensions.get("decided");
            if (parameter instanceof DecidedParameter && present(((DecidedParameter) parameter).paramBinary())) {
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
                named.add("'" + escapeDartLiteral(String.valueOf(entry.getKey())) + "': "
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
        final String type = contentType == null ? "null" : "'" + escapeDartLiteral(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("'" + escapeDartLiteral(String.valueOf(header.get("name"))) + "': '"
                        + escapeDartLiteral(String.valueOf(header.get("value"))) + "'");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", " + nestedExpression(described.get(PositionalParts.NESTED));
        return "PartEncoding(" + type + ", <String, String>{" + String.join(", ", pairs) + "}" + nested + ")";
    }

    /** Escapes a value for a single-quoted Dart string literal. */
    private static String escapeDartLiteral(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'").replace("$", "\\$");
    }

    /** Printed when the operation sends no body. */
    public List<Boolean> noBody() {
        return OptionalBlock.when(!op.getHasFormParams() && op.bodyParam == null);
    }

    /** Printed when a chosen content type must be one of the declared ones. */
    public List<Boolean> exactConsumes() {
        return OptionalBlock.when(!present(decided().opHasMediaRangeConsumes()));
    }

    /** Printed when a chosen content type may fall inside a declared media range. */
    public List<Boolean> mediaRangeConsumes() {
        return OptionalBlock.when(present(decided().opHasMediaRangeConsumes()));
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
            p.vendorExtensions.put("dartQuery", query(
                    present(parameter.queryRequiredNullable()), p.isAllowEmptyValue, present(parameter.queryDeepObject())));
        }
    }
}
