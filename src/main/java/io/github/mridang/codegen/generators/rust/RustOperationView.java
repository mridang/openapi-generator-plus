package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the logicless API template loops over and prints for one operation, as {@code
 * vendorExtensions.rust}. A list of booleans has one item when its text is printed and none otherwise.
 */
public final class RustOperationView {

    private final CodegenOperation op;
    private final DocText docText;

    RustOperationView(CodegenOperation op, DocText docText) {
        this.op = op;
        this.docText = docText;
    }

    private DecidedOperationView decided() {
        return (DecidedOperationView) Objects.requireNonNull(op.vendorExtensions.get("decided"));
    }

    private static boolean is(@javax.annotation.Nullable Object value) {
        return OptionalBlock.isSet(value);
    }

    private Map<String, Object> decorators() {
        return RustTexts.copy(op.vendorExtensions.get("op"));
    }

    private boolean returns() {
        return is(decided().opReturns());
    }

    private boolean urlPagedValue() {
        return is(decided().pagingUrlPaged());
    }

    private boolean multipleConsumesValue() {
        return is(decided().opHasMultipleConsumes());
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
            out.add(docText.singleLine(String.valueOf(line)));
        }
        return out;
    }

    /** The name of the constant that holds the metadata of the operation. */
    public String metadataConstant() {
        return op.operationId.replace("r#", "").toUpperCase(java.util.Locale.ROOT) + "_METADATA";
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided(), op, this);
    }


    public boolean summaries() {
        return is(op.summary);
    }

    public List<String> notes() {
        return OptionalBlock.of(is(op.notes) ? docText.comment(op.notes) : null);
    }


    /** The body parameter the operation sends, when it is a model an example has to import. */
    public List<Object> sentModels() {
        final Object body = decided().opBodyParameter();
        return OptionalBlock.of(body instanceof CodegenParameter codegenParameter && codegenParameter.isModel ? body : null);
    }

    /** The declared body parameter, when it is a model an example has to import. */
    @javax.annotation.Nullable
    private CodegenParameter declaredBodyModels() {
        return op.bodyParam != null && op.bodyParam.isModel ? op.bodyParam : null;
    }

    /** The paths, inside the crate, of the types the signature slots need, in signature order. */
    public List<String> slotImports() {
        final List<String> paths = new ArrayList<>();
        for (final Object slot : RustTexts.items(decided().opSignatureArgs())) {
            final Object view = slot instanceof Map ? ((Map<?, ?>) slot).get("decidedSlot") : slot;
            if (!(view instanceof DecidedArgumentSlot decidedArgumentSlot)) {
                continue;
            }
            final String type = RustTexts.text(RustTexts.copy(slot).get("dataType"));
            if (decidedArgumentSlot.slotOptions()) {
                paths.add("api::options::" + type);
            }
            if (decidedArgumentSlot.slotServer()) {
                paths.add("api::" + type);
            }
        }
        return paths;
    }

    private boolean typedResult() {
        return is(op.returnType);
    }

    private boolean untypedResult() {
        return !is(op.returnType);
    }


    public List<String> responseSummaries() {
        final List<String> summaries = new ArrayList<>();
        RustTexts.items(decided().opResponseSummaries())
                .forEach(summary -> summaries.add(docText.comment(RustTexts.text(summary))));
        return summaries;
    }

    public boolean deprecations() {
        return op.isDeprecated;
    }

    /** The external documentation of the operation, when it names any. */
    public List<Map<String, Object>> externalDocs() {
        final List<Map<String, Object>> docs = new ArrayList<>();
        if (op.externalDocs != null) {
            docs.add(Map.of(
                    "url", RustTexts.text(op.externalDocs.getUrl()),
                    "descriptionLine", docText.line(RustTexts.text(op.externalDocs.getDescription()))));
        }
        return docs;
    }

    /** The parameters that have a description, each with it as a doc comment. */
    public List<Map<String, Object>> parameterDocs() {
        final List<Map<String, Object>> docs = new ArrayList<>();
        for (final CodegenParameter parameter : op.allParams) {
            if (is(parameter.description)) {
                docs.add(Map.of(
                        "paramName", parameter.paramName,
                        "descriptionDoc", docText.comment(parameter.description) + OperationProse.parameterNote(parameter)));
            }
        }
        return docs;
    }

    /** The named examples of the path parameters and of the body, in parameter order. */
    public List<Map<String, Object>> parameterExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final CodegenParameter parameter : op.allParams) {
            if (!parameter.isPathParam && !parameter.isBodyParam) {
                continue;
            }
            final Object decidedParameter = parameter.vendorExtensions.get("decided");
            final Object named = ((io.github.mridang.codegen.generators.operation.DecidedParameter)
                            Objects.requireNonNull(decidedParameter))
                    .namedExamples();
            for (final Object example : RustTexts.items(named)) {
                final Map<String, Object> row = RustTexts.copy(example);
                row.put("paramName", parameter.paramName);
                row.put("descriptionDoc", docText.comment(RustTexts.text(row.get("description"))));
                examples.add(row);
            }
        }
        return examples;
    }


    public List<Map<String, Object>> operationExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object example : RustTexts.items(decided().opOperationExamples())) {
            final Map<String, Object> row = RustTexts.copy(example);
            row.put(
                    "descriptions",
                    OptionalBlock.of(
                            is(row.get("hasDescription"))
                                    ? docText.comment(RustTexts.text(row.get("description")))
                                    : null));
            examples.add(row);
        }
        return examples;
    }


    public boolean multipleConsumes() {
        return multipleConsumesValue();
    }

    public boolean singleConsumes() {
        return !multipleConsumesValue();
    }

    public List<Map<String, Object>> consumes() {
        return RustTexts.separated(op.consumes);
    }

    public List<Map<String, Object>> produces() {
        return RustTexts.separated(op.produces);
    }



    public List<Map<String, Object>> mediaRangePrefixes() {
        return RustTexts.separated(decided().opMediaRangePrefixes());
    }


    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object response : RustTexts.items(decided().opErrorResponses())) {
            final Map<String, Object> row = RustTexts.copy(response);
            row.put("docLink", errorDocLink(row));
            rows.add(row);
        }
        return rows;
    }

    /** The doc text of one error row: the schema error and its body, or the status error alone. */
    static String errorDocLink(final Map<String, Object> row) {
        final String status = RustTexts.text(row.get("statusClassName"));
        if (!is(row.get("hasSchema"))) {
            return "[`" + status + "`](crate::errors::" + status + ")";
        }
        final String schemaError = RustTexts.text(row.get("schemaClassName"));
        final String schema = RustTexts.text(row.get("schemaName"));
        return "[`" + schemaError + "`](crate::errors::" + schemaError + "), a " + status + " with a [`" + schema
                + "`](crate::models::" + schema + ") body";
    }

    /** The return type as the request records it, empty when the operation returns nothing. */
    public String returnTypeName() {
        return RustTexts.text(decided().opReturns());
    }

    /** The payload of the operation's result: the type it returns, or the unit type {@code ()}. */
    public String resultPayload() {
        return returns() ? returnTypeName() : "()";
    }

    /**
     * The request Content-Type argument the shared implementation is called with: the caller's
     * choice when several are declared, and no choice (the default) otherwise.
     */
    public String contentTypeArgument() {
        return multipleConsumesValue() ? "request_content_type," : "None,";
    }

    /**
     * The clause that ends the sentence about the default request Content-Type in the shared
     * implementation's comment: the caller-chosen case when several are declared, the single case
     * otherwise.
     */
    public String defaultContentTypeClause() {
        return multipleConsumesValue()
                ? "when the caller passes no `request_content_type`. */"
                : "and this operation declares no alternative to select. */";
    }

    public boolean returnsValue() {
        return returns();
    }

    public boolean returnsNothing() {
        return !returns();
    }

    /** The statement that discards the result, printed only when the operation returns nothing. */
    public List<String> returnsNothingLines() {
        return OptionalBlock.of(returnsNothing() ? "result?;" : null);
    }

    /** The None argument an example of an operation with several request content types is given after its body. */
    public String exampleNoneArgument() {
        return multipleConsumesValue() ? ", None" : "";
    }

    /** The request content type argument an example is given, when the caller chooses it. */
    public String exampleContentTypeArgument() {
        return multipleConsumesValue() ? ", request_content_type" : "";
    }

    /** The scope summary the README states for the operation, or none. */
    public String scopeSummaryText() {
        return is(decided().opHasScopeSummary()) ? RustTexts.text(decorators().get("scopeSummary")) : "none";
    }

    public boolean urlPagedFlag() {
        return urlPagedValue();
    }

    /**
     * The binding of the request parameters: mutable when a URL-paged cursor rewrites them.
     *
     * @deprecated no template reads it: the private {@code prepared_call} function of an operation builds an
     *     {@code OperationCall}, and {@code BaseApi::send_to} points it at the URL of a page
     */
    @Deprecated
    public String paramsBinding() {
        return urlPagedValue() ? "mut params" : "params";
    }

    public boolean cursorPaged() {
        return !urlPagedValue();
    }



    public boolean securityNone() {
        return !decided().callNamesSchemes() && is(decided().opSecurityNone());
    }

    public boolean securityInherited() {
        return !decided().callNamesSchemes() && !is(decided().opSecurityNone());
    }

    public List<Map<String, Object>> securityAlternatives() {
        final List<Map<String, Object>> alternatives = RustTexts.separated(decided().opSecurityAlternatives());
        alternatives.forEach(row -> row.put("schemes", RustTexts.separated(row.get("schemes"))));
        return alternatives;
    }

    public boolean serverOverride() {
        return is(op.servers);
    }

    /** The description of the server argument, when the operation has servers of its own. */
    public List<String> serverDocs() {
        return OptionalBlock.of(serverOverride() ? OperationProse.server("`None`") : null);
    }


    private boolean form() {
        return decided().opFormFields();
    }

    public boolean multipartBody() {
        return form() && op.isMultipart;
    }

    /**
     * The value of the ordered multipart argument of the call (D287): {@code Some(...)} of the expression that builds
     * the parts of an ordered body, or {@code None} when the body is not ordered.
     */
    public String orderedMultipart() {
        final List<String> built = orderedBody();
        return built.isEmpty() ? "None" : "Some(" + built.getFirst() + ")";
    }

    /**
     * The expression that builds the ordered multipart parts of an ordered body (D287): each item is converted by its
     * schema type and wrapped in the encoding of its position. Empty when the body is not ordered.
     */
    List<String> orderedBody() {
        final CodegenParameter body = op.bodyParam;
        if (!PositionalParts.isOrdered(body) || op.getHasFormParams() || body == null || body.items == null) {
            return List.of();
        }
        final CodegenProperty items = body.items;
        final String part = itemPart(items, "item");
        final List<Map<String, Object>> described = PositionalParts.prefixOf(body);
        final List<String> prefix = new ArrayList<>();
        for (Map<String, Object> entry : described) {
            prefix.add(partEncodingExpression(entry));
        }
        final Map<String, Object> later = PositionalParts.itemOf(body);
        final boolean nested = (later != null && later.get(PositionalParts.NESTED) != null)
                || described.stream().anyMatch(entry -> entry.get(PositionalParts.NESTED) != null);
        String selected = part;
        if (nested) {
            /* A position with a nested encoding builds its own body, so the item is chosen by its position. */
            final StringBuilder arms = new StringBuilder("match index { ");
            for (int i = 0; i < described.size(); i++) {
                arms.append(i).append(" => ").append(orderedPart(described.get(i), part, items)).append(", ");
            }
            arms.append("_ => ").append(later == null ? part : orderedPart(later, part, items)).append(" }");
            selected = arms.toString();
        }
        return List.of(body.paramName + ".iter().enumerate().map(|(index, item)| -> Result<MultipartValue, "
                + "crate::errors::configuration_exception::ConfigurationException> { Ok(crate::api_client::ordered_multipart_part("
                + selected + ", index, &[" + String.join(", ", prefix) + "], " + (later == null ? "None" : "Some(&"
                + partEncodingExpression(later) + ")") + ")) }).collect::<Result<Vec<_>, _>>()?");
    }

    /** The part expression of one ordered position: its nested body when the encoding has one, else the plain part. */
    private static String orderedPart(Map<String, Object> described, String part, CodegenProperty items) {
        final Object nested = described.get(PositionalParts.NESTED);
        return nested == null ? part : nestedPartExpression(nested, "item", items == null ? null : items.items);
    }

    /**
     * The part expression of one value of a given type, which the variable {@code var} names (OpenAPI 3.2, D287).
     *
     * @param type the type of the value
     * @param var the variable that holds the value
     * @return the MultipartValue expression
     */
    static String itemPart(CodegenProperty type, String var) {
        if (type.isBinary) {
            return "MultipartValue::File(" + var + ".clone().into())";
        }
        if (!type.isModel && !type.isMap && !type.isArray && !type.isFreeFormObject) {
            return "MultipartValue::Text(object_serializer::stringify(" + var + "))";
        }
        return "MultipartValue::Json(object_serializer::serialize(" + var + ")?)";
    }

    /**
     * The MultipartValue expression of a nested part (OpenAPI 3.2, one level, #69): a named body is the JSON form of
     * the value, and a positional body is each element of the value list with the encoding of its position.
     *
     * @param nested the described nested encoding
     * @param source the variable that holds the part value
     * @param elements the type of the elements of a positional body, or null
     * @return the MultipartValue expression
     */
    static String nestedPartExpression(Object nested, String source, @Nullable final CodegenProperty elements) {
        final Map<?, ?> described = (Map<?, ?>) nested;
        if (nestedPositional(described)) {
            final String element = elements == null ? "element" : itemPart(elements, "element");
            return "MultipartValue::Nested { body: crate::api_client::NestedBody::Ordered { items: " + source + ".iter().map(|element| "
                    + "-> Result<MultipartValue, crate::errors::configuration_exception::ConfigurationException> { Ok("
                    + element + ") }).collect::<Result<Vec<_>, _>>()?, prefix: &["
                    + String.join(", ", nestedPrefixes(described)) + "], item: " + nestedItem(described) + " } }";
        }
        return "MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: object_serializer::serialize(" + source
                + ")?, named: &[" + String.join(", ", nestedNamedEntries(described)) + "] } }";
    }

    /** Whether a described nested encoding lays out its body by position rather than by name. */
    static boolean nestedPositional(Map<?, ?> described) {
        return !nestedPrefixes(described).isEmpty() || described.get(PositionalParts.NESTED_ITEM) != null;
    }

    /** The PartEncoding literals of the leading positions of a described nested encoding. */
    static List<String> nestedPrefixes(Map<?, ?> described) {
        final List<String> prefix = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_PREFIX) instanceof List) {
            for (Object position : (List<?>) described.get(PositionalParts.NESTED_PREFIX)) {
                prefix.add(partEncodingExpression(asStringMap(position)));
            }
        }
        return prefix;
    }

    /** The literal of the later positions of a described nested encoding, or {@code None}. */
    static String nestedItem(Map<?, ?> described) {
        final Object item = described.get(PositionalParts.NESTED_ITEM);
        return item == null ? "None" : "Some(&" + partEncodingExpression(asStringMap(item)) + ")";
    }

    /** The (name, PartEncoding) literals of the named properties of a described nested encoding. */
    static List<String> nestedNamedEntries(Map<?, ?> described) {
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\", "
                        + partEncodingExpression(asStringMap(entry.getValue())) + ")");
            }
        }
        return named;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asStringMap(final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The PartEncoding literal of one described part encoding, with its literals escaped. */
    static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "None" : "Some(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "\")";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "\", \""
                        + RustModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\")");
            }
        }
        return "crate::api_client::PartEncoding { content_type: " + type + ", headers: &[" + String.join(", ", pairs) + "] }";
    }

    public boolean urlencodedBody() {
        return form() && !op.isMultipart;
    }



    /** The required single file parts, which are sent raw when a binary content type is chosen. */
    public List<CodegenParameter> rawFileParts() {
        final List<CodegenParameter> parts = new ArrayList<>();
        for (final CodegenParameter parameter : op.formParams) {
            final io.github.mridang.codegen.generators.operation.DecidedParameter view =
                    (io.github.mridang.codegen.generators.operation.DecidedParameter)
                            Objects.requireNonNull(parameter.vendorExtensions.get("decided"));
            if (parameter.required && !parameter.isArray && view.paramFile()) {
                parts.add(parameter);
            }
        }
        return parts;
    }

    private List<CodegenParameter> body(boolean binary, boolean required) {
        final Object decidedBody = decided().opBodyParameter();
        if (form() || !(decidedBody instanceof CodegenParameter body)) {
            return List.of();
        }
        final boolean bodyBinary =
                ((io.github.mridang.codegen.generators.operation.DecidedParameter)
                                Objects.requireNonNull(body.vendorExtensions.get("decided")))
                        .paramBinary();
        return OptionalBlock.of(bodyBinary == binary && body.required == required ? body : null);
    }

    public List<CodegenParameter> optionalBinaryBody() {
        return body(true, false);
    }

    public List<CodegenParameter> requiredBinaryBody() {
        return body(true, true);
    }

    public List<CodegenParameter> optionalSerializedBody() {
        return body(false, false);
    }

    public List<CodegenParameter> requiredSerializedBody() {
        return body(false, true);
    }

    public boolean noBodyFlag() {
        return !form() && !is(decided().opBodyParameter());
    }

    private boolean streamedBody() {
        return is(decided().opUploadsBodySource()) || (op.isMultipart && multipleConsumesValue());
    }








    private boolean decodes() {
        return !is(decided().opStreamOnly()) && !is(decided().opStreamsBinary());
    }

    public boolean statusUnionResult() {
        return decodes() && returns() && is(decided().opHasMultiple2xx());
    }

    public boolean plainResult() {
        return decodes() && returns() && !is(decided().opHasMultiple2xx());
    }

    public boolean emptyResult() {
        return decodes() && !returns();
    }

    public List<Map<String, Object>> statusArms() {
        final List<Map<String, Object>> arms = new ArrayList<>();
        for (final Object response : RustTexts.items(decorators().get("successResponses"))) {
            final Map<String, Object> row = RustTexts.copy(response);
            final boolean bytes = row.get("member") instanceof SuccessResponses.Member member && member.isBytes();
            row.put("deserializer",
                    bytes ? "deserialize_bytes" : "deserialize::<" + RustTexts.text(row.get("returnType")) + ">");
            row.put("pattern", is(row.get("isRange")) ? "200..=299" : RustTexts.text(row.get("statusCode")));
            arms.add(row);
        }
        return arms;
    }









    /** The clause that ends an offset or page list at the flag of the page, empty when the page has none. */
    public String hasMoreClause() {
        return io.github.mridang.codegen.generators.operation.DecidedPagination.hasMoreNote(
                is(decided().pagingHasHasMore()),
                RustTexts.copy(decorators().get("pagination")).get("hasMorePropertyName"),
                " or when `%s` is false");
    }

    public boolean readsHasMoreFlag() {
        return !is(decided().pagingToken()) && is(decided().pagingHasHasMore());
    }

    public boolean alwaysMore() {
        return is(decided().pagingToken()) || !is(decided().pagingHasHasMore());
    }



    /** A cursor that is a string is cloned out of the options. */
    public boolean clonedCursor() {
        return is(RustTexts.copy(decorators().get("pagination")).get("cursorIsString"));
    }

    /** The clone a string cursor is taken with out of the options, empty for any other cursor. */
    public String cursorCloneSuffix() {
        return clonedCursor() ? ".clone()" : "";
    }

    /** The page key the paginator is typed with: the unit type for a URL page, else the cursor type. */
    public String paginatorPageKey() {
        return urlPagedValue()
                ? "()"
                : RustTexts.text(RustTexts.copy(decorators().get("pagination")).get("paginatorCursor"));
    }

    /** The constructors a paginator of a link or of a body is built with, in that order. */
    public String paginatorConstructor() {
        return (is(decided().pagingLink()) ? "of_link" : "") + (is(decided().pagingBody()) ? "of_next_url" : "");
    }

    /** The per-call settings of the call: those of the options, with no retries when the document turns them off. */
    public String callSettings() {
        final String settings = "options.map(|o| o.call_options()).unwrap_or_default()";
        return decided().callNeverRetries()
                ? "crate::api::base_api::CallOptions { max_retries: Some(0), .." + settings + " }"
                : settings;
    }

    /** The request source argument: the streamed body when there is one, else none. */
    public String sourceArgument() {
        return streamedBody() ? "request_source" : "None";
    }

    /** The untyped-stream argument of a JSON Lines or SSE call: true unless the items are typed. */
    public String untypedStreamFlag() {
        return is(decided().opStreamTyped()) ? "false" : "true";
    }

    private List<Object> optionsSlots(boolean required) {
        final List<Object> slots = new ArrayList<>();
        if (is(decided().opOptionsParamRequired()) != required) {
            return slots;
        }
        for (final Object slot : RustTexts.items(decided().opSignatureArgs())) {
            if (holdsOptions(slot)) {
                slots.add(slot);
            }
        }
        return slots;
    }

    private static boolean holdsOptions(Object slot) {
        final Object view = slot instanceof Map ? ((Map<?, ?>) slot).get("decidedSlot") : slot;
        return view instanceof DecidedArgumentSlot decidedArgumentSlot && decidedArgumentSlot.slotOptions();
    }

    public List<Object> requiredOptionsSlots() {
        return optionsSlots(true);
    }

    public List<Object> optionalOptionsSlots() {
        return optionsSlots(false);
    }

    /** The signature slots that hold the Options argument. */
    public List<Object> optionsSlots() {
        final List<Object> slots = new ArrayList<>();
        for (final Object slot : RustTexts.items(decided().opSignatureArgs())) {
            if (holdsOptions(slot)) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /** The summary of the operation as a doc line, printed when the operation has a summary. */
    public List<String> summaryLines() {
        return OptionalBlock.of(summaries() ? "/// " + decided().opSummaryDoc() : null);
    }

    /** The scope note of the operation as a doc line, printed when the operation has a scope summary. */
    public List<String> scopeNoteLines() {
        return OptionalBlock.of(is(decided().opHasScopeSummary()) ? "/// " + decided().opScopesNoteDoc() : null);
    }

    /** The empty doc line that opens the examples of the operation, printed when it has examples. */
    public List<String> operationExamplesSeparatorLines() {
        return OptionalBlock.of(is(decided().opHasOperationExamples()) ? "///" : null);
    }

    /** The empty doc line that opens the extensions of the operation, printed when it has extensions. */
    public List<String> exposedExtensionsSeparatorLines() {
        return OptionalBlock.of(is(decided().opHasExposedExtensions()) ? "///" : null);
    }

    /** The attribute of a deprecated operation. */
    public List<String> deprecationLines() {
        return OptionalBlock.of(deprecations() ? "#[deprecated(note = \"" + decided().opDeprecationLiteral() + "\")]" : null);
    }

    /** The attribute that silences the deprecation warning inside a deprecated operation. */
    public List<String> allowDeprecatedLines() {
        return OptionalBlock.of(deprecations() ? "#[allow(deprecated)]" : null);
    }

    /** The Content-Type parameter of the signature, printed when the operation declares several media types. */
    public List<String> contentTypeParameterLines() {
        return OptionalBlock.of(multipleConsumesValue() ? "request_content_type: Option<&str>," : null);
    }

    /** The Content-Type argument of the call, printed when the operation declares several media types. */
    public List<String> contentTypeArgumentLines() {
        return OptionalBlock.of(multipleConsumesValue() ? "request_content_type," : null);
    }

    /** The owned copy of the Content-Type parameter, printed when the operation declares several media types. */
    public List<String> contentTypeOwnedLines() {
        return OptionalBlock.of(multipleConsumesValue()
                ? "let request_content_type: Option<String> = request_content_type.map(str::to_string);" : null);
    }

    /** The clone of the Content-Type parameter, printed when the operation declares several media types. */
    public List<String> contentTypeCloneLines() {
        return OptionalBlock.of(multipleConsumesValue() ? "let request_content_type = request_content_type.clone();" : null);
    }

    /** The borrowed Content-Type argument of a call, printed when the operation declares several media types. */
    public List<String> contentTypeDerefArgumentLines() {
        return OptionalBlock.of(multipleConsumesValue() ? "request_content_type.as_deref()," : null);
    }

    /** The absent Content-Type argument, printed when the operation declares one media type. */
    public List<String> singleContentTypeNoneLines() {
        return OptionalBlock.of(singleConsumes() ? "None," : null);
    }

    /**
     * The absent page URL argument, printed when the operation pages by URL.
     *
     * @deprecated no template reads it: a page fetch passes its URL to {@code BaseApi::send_to}
     */
    @Deprecated
    public List<String> urlPagedNoneLines() {
        return OptionalBlock.of(urlPagedValue() ? "None," : null);
    }

    /**
     * The page URL parameter, printed when the operation pages by URL.
     *
     * @deprecated no template reads it: a page fetch passes its URL to {@code BaseApi::send_to}
     */
    @Deprecated
    public List<String> pageUrlParameterLines() {
        return OptionalBlock.of(urlPagedValue() ? "page_url: Option<&str>," : null);
    }

    private boolean streamOnly() {
        return is(decided().opStreamOnly());
    }

    /** The stream settings parameter, printed when the operation returns a stream of items. */
    public List<String> streamOptionsParameterLines() {
        return OptionalBlock.of(streamOnly() ? "stream_options: Option<&StreamOptions>," : null);
    }

    /** The stream settings argument, printed when the operation returns a stream of items. */
    public List<String> streamOptionsForwardLines() {
        return OptionalBlock.of(streamOnly() ? "stream_options," : null);
    }

    /** The stream settings a request is built with: none for an operation that takes none. */
    public String streamOptionsArgument() {
        return streamOnly() ? "stream_options" : "None";
    }

    /** The call of an operation that returns nothing, printed for that operation. */
    public List<String> emptyResultCallLines() {
        return OptionalBlock.of(emptyResult() ? "self.base.invoke_api_for_empty_result(call.params()).await" : null);
    }

    /** The doc line about the next page of a body-paged operation, printed for that operation. */
    public List<String> pagingBodyDocLines() {
        return OptionalBlock.of(is(decided().pagingBody())
                ? "/// The page after each one is the URL that its body names, followed only within the origin of the client."
                : null);
    }

    /** The return type of the operation as the paging closures print it. */
    private String pageType() {
        return RustTexts.text(op.returnType);
    }

    /** One named part of the pagination of the operation, as text. */
    private String paging(String key) {
        return RustTexts.text(RustTexts.copy(decorators().get("pagination")).get(key));
    }

    /** The paging closure that reads the next cursor from the response, printed for a token-paged operation. */
    public List<String> pagingTokenClosureLines() {
        return OptionalBlock.of(is(decided().pagingToken()) ? cursorClosure() : null);
    }

    /** The paging closure that reads the next cursor from the response, printed for an id-paged operation. */
    public List<String> pagingIdClosureLines() {
        return OptionalBlock.of(is(decided().pagingId()) ? cursorClosure() : null);
    }

    private String cursorClosure() {
        return "|page: &" + pageType() + ", _: Option<&" + paging("cursorType") + ">, _: usize| page."
                + paging("responsePropertyName") + ".cursor_of(),";
    }

    /** The paging closure of an offset-paged operation, printed for that paging. */
    public List<String> pagingOffsetClosureLines() {
        return OptionalBlock.of(is(decided().pagingOffset())
                ? "|_: &" + pageType() + ", sent: Option<&" + paging("cursorType") + ">, count: usize| if count == 0 { None }"
                        + " else { Some(sent.copied().unwrap_or(0) + count as " + paging("cursorType") + ") },"
                : null);
    }

    /** The paging closure of a page-numbered operation, printed for that paging. */
    public List<String> pagingPageClosureLines() {
        return OptionalBlock.of(is(decided().pagingPage())
                ? "|_: &" + pageType() + ", sent: Option<&" + paging("cursorType") + ">, count: usize| if count == 0 { None }"
                        + " else { Some(sent.copied().unwrap_or(1) + 1) },"
                : null);
    }

    /** The paging closure that reads the has-more flag of the response, printed when the paging reads it. */
    public List<String> moreClosureLines() {
        return OptionalBlock.of(readsHasMoreFlag()
                ? "|page: &" + pageType() + "| page." + paging("hasMorePropertyName") + ".more_of()," : null);
    }

    /** The paging closure that always asks for more pages, printed when the paging has no end flag. */
    public List<String> alwaysMoreClosureLines() {
        return OptionalBlock.of(alwaysMore() ? "|_: &" + pageType() + "| true," : null);
    }

    /** The paging closure that takes the items of the page itself, printed when the page is the list of items. */
    public List<String> itemsFromBodyClosureLines() {
        return OptionalBlock.of(is(decided().pagingItemsFromBody()) ? "|page: &" + pageType() + "| page.items_of()," : null);
    }

    /** The paging closure that takes the items from a named property of the page, printed otherwise. */
    public List<String> itemsFromPropertyClosureLines() {
        return OptionalBlock.of(!is(decided().pagingItemsFromBody())
                ? "|page: &" + pageType() + "| page." + paging("itemsPropertyName") + ".items_of()," : null);
    }

    /** The paging closure that reads the next URL from the body of the page, printed for a body-paged operation. */
    public List<String> nextUrlClosureLines() {
        return OptionalBlock.of(is(decided().pagingBody())
                ? "|page: &" + pageType() + "| page." + paging("nextUrlPropertyName") + ".url_of()," : null);
    }

    /** The result call of an operation that returns one value, printed for that operation. */
    public List<String> plainResultCallLines() {
        return OptionalBlock.of(plainResult()
                ? "self.base.invoke_api_for_result::<" + pageType() + ">(call.params()).await" : null);
    }

    /** Whether the buffered form of the operation is written: a stream-only operation has none. */
    public boolean bufferedCall() {
        return !is(decided().opStreamOnly());
    }

    /** The end of the signature of the buffered form, which returns the API result. */
    public List<String> bufferedSignatureLines() {
        return OptionalBlock.of(bufferedCall()
                ? ") -> Result<ApiResult<" + resultPayload() + ">, Box<dyn std::error::Error + Send + Sync>> {" : null);
    }

    /** The media-range check line, printed when the operation does not declare a media range. */
    public List<String> mediaRangeCheckLines() {
        return OptionalBlock.of(!is(decided().opHasMediaRangeConsumes()) ? "if !DECLARED_CONSUMES.contains(&request_content_type) {" : null);
    }

    /** The empty error schema list, printed when the operation has no error responses to map. */
    public List<String> emptyErrorSchemaLines() {
        return OptionalBlock.of(!is(decided().opHasErrorSchemaResponses()) ? "error_schemas: &[]," : null);
    }

    /**
     * The credential argument of a call, printed when the operation names its security schemes.
     *
     * @deprecated no template reads it: the credential is in the {@code auth} field of the {@code OperationCall}
     */
    @Deprecated
    public List<String> credentialLines() {
        return OptionalBlock.of(decided().callNamesSchemes() ? "credential.clone()," : null);
    }

    /**
     * The absent credential argument, printed when the operation does not name its security schemes.
     *
     * @deprecated no template reads it: the credential is in the {@code auth} field of the {@code OperationCall}
     */
    @Deprecated
    public List<String> absentCredentialLines() {
        return OptionalBlock.of(!decided().callNamesSchemes() ? "None," : null);
    }

    /** The opening of the optional Options check, printed when the request body is not required. */
    public List<String> optionalOpenLines() {
        return OptionalBlock.of(!is(decided().opRequiredMultipartBody()) ? "if let Some(opts) = options {" : null);
    }

    /** The closing of the optional Options check, printed when the request body is not required. */
    public List<String> optionalCloseLines() {
        return OptionalBlock.of(!is(decided().opRequiredMultipartBody()) ? "}" : null);
    }

    /** The model type names of the declared body of the operation, printed when an example imports the model. */
    public List<String> declaredBodyTypes() {
        final CodegenParameter body = declaredBodyModels();
        return OptionalBlock.of(body == null ? null : RustTexts.text(body.dataType));
    }

    /** The stream method name of a stream-only operation, printed for that operation. */
    public List<Object> streamOnlyMethodName() {
        final Object decorators = op.vendorExtensions.get("op");
        final Object name = decorators instanceof Map ? ((Map<?, ?>) decorators).get("streamMethodName") : null;
        return OptionalBlock.of(is(decided().opStreamOnly()) ? name : null);
    }

    /** The match arm that prints a typed result, printed when the operation returns a value. */
    public List<String> foundArmLines() {
        return OptionalBlock.of(typedResult() ? "Ok(value) => println!(\"Found: {value:?}\")," : null);
    }

    /** The match arm that prints an untyped result, printed when the operation returns nothing. */
    public List<String> doneArmLines() {
        return OptionalBlock.of(untypedResult() ? "Ok(()) => println!(\"Done\")," : null);
    }
}
