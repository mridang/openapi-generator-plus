package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private static boolean is(@javax.annotation.Nullable Object value) {
        return RustTexts.given(value);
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

    public List<Boolean> streamOnly() {
        return when(is(decided().opStreamOnly()));
    }

    public List<Boolean> buffered() {
        return when(!is(decided().opStreamOnly()));
    }

    public List<Boolean> summaries() {
        return when(is(op.summary));
    }

    public List<String> notes() {
        return OptionalBlock.of(is(op.notes) ? docText.comment(op.notes) : null);
    }

    public List<Boolean> noScopeNotes() {
        return when(!is(decided().opHasScopeSummary()));
    }

    /** The body parameter the operation sends, when it is a model an example has to import. */
    public List<Object> sentModels() {
        final Object body = decided().opBodyParameter();
        return OptionalBlock.of(body instanceof CodegenParameter && ((CodegenParameter) body).isModel ? body : null);
    }

    /** The declared body parameter, when it is a model an example has to import. */
    public List<CodegenParameter> declaredBodyModels() {
        return OptionalBlock.of(op.bodyParam != null && op.bodyParam.isModel ? op.bodyParam : null);
    }

    /** The signature slots that need an import, in signature order, each marked with its kind. */
    public List<Map<String, Object>> slotImports() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object slot : RustTexts.items(decided().opSignatureArgs())) {
            final Object view = slot instanceof Map ? ((Map<?, ?>) slot).get("decidedSlot") : slot;
            if (!(view instanceof DecidedArgumentSlot)) {
                continue;
            }
            final Map<String, Object> row = RustTexts.copy(slot);
            row.put("options", when(((DecidedArgumentSlot) view).slotOptions()));
            row.put("server", when(((DecidedArgumentSlot) view).slotServer()));
            rows.add(row);
        }
        return rows;
    }

    public List<Boolean> typedResult() {
        return when(is(op.returnType));
    }

    public List<Boolean> untypedResult() {
        return when(!is(op.returnType));
    }

    public List<Boolean> scopeNotes() {
        return when(is(decided().opHasScopeSummary()));
    }

    public List<String> responseSummaries() {
        final List<String> summaries = new ArrayList<>();
        RustTexts.items(decided().opResponseSummaries())
                .forEach(summary -> summaries.add(docText.comment(RustTexts.text(summary))));
        return summaries;
    }

    public List<Boolean> deprecations() {
        return when(op.isDeprecated);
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
                        "descriptionDoc", docText.comment(parameter.description)));
            }
        }
        return docs;
    }

    /** The named examples of all parameters, in parameter order. */
    public List<Map<String, Object>> parameterExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final CodegenParameter parameter : op.allParams) {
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

    public List<Boolean> exampleBreaks() {
        return when(is(decided().opHasOperationExamples()));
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

    public List<Boolean> extensionBreaks() {
        return when(is(decided().opHasExposedExtensions()));
    }

    public List<Boolean> multipleConsumes() {
        return when(multipleConsumesValue());
    }

    public List<Boolean> singleConsumes() {
        return when(!multipleConsumesValue());
    }

    public List<Map<String, Object>> consumes() {
        return RustTexts.separated(op.consumes);
    }

    public List<Map<String, Object>> produces() {
        return RustTexts.separated(op.produces);
    }

    public List<Boolean> mediaRangeConsumes() {
        return when(is(decided().opHasMediaRangeConsumes()));
    }

    public List<Boolean> exactConsumes() {
        return when(!is(decided().opHasMediaRangeConsumes()));
    }

    public List<Map<String, Object>> mediaRangePrefixes() {
        return RustTexts.separated(decided().opMediaRangePrefixes());
    }

    public List<Boolean> errorSection() {
        return when(is(decided().opHasErrorResponses()));
    }

    public List<Map<String, Object>> errorResponses() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object response : RustTexts.items(decided().opErrorResponses())) {
            final Map<String, Object> row = RustTexts.copy(response);
            row.put("withSchema", when(is(row.get("hasSchema"))));
            row.put("withoutSchema", when(!is(row.get("hasSchema"))));
            rows.add(row);
        }
        return rows;
    }

    /** The type a call of the operation resolves to, when it returns a value. */
    public List<String> resultTypes() {
        final String type = decided().opReturns();
        return OptionalBlock.of(type == null || type.isEmpty() ? null : type);
    }

    /** The return type as the request records it, empty when the operation returns nothing. */
    public String returnTypeName() {
        return RustTexts.text(decided().opReturns());
    }

    public List<Boolean> returnsValue() {
        return when(returns());
    }

    public List<Boolean> returnsNothing() {
        return when(!returns());
    }

    public List<Boolean> urlPaged() {
        return when(urlPagedValue());
    }

    public List<Boolean> cursorPaged() {
        return when(!urlPagedValue());
    }

    public List<Boolean> authenticated() {
        return when(is(decided().opAuthMethods()));
    }

    public List<Boolean> unauthenticated() {
        return when(!is(decided().opAuthMethods()));
    }

    public List<Boolean> securityNone() {
        return when(!is(decided().opAuthMethods()) && is(decided().opSecurityNone()));
    }

    public List<Boolean> securityInherited() {
        return when(!is(decided().opAuthMethods()) && !is(decided().opSecurityNone()));
    }

    public List<Map<String, Object>> securityAlternatives() {
        final List<Map<String, Object>> alternatives = RustTexts.separated(decided().opSecurityAlternatives());
        alternatives.forEach(row -> row.put("schemes", RustTexts.separated(row.get("schemes"))));
        return alternatives;
    }

    public List<Boolean> serverOverride() {
        return when(is(op.servers));
    }

    public List<Boolean> cookies() {
        return when(op.getHasCookieParams());
    }

    private boolean form() {
        return decided().opFormFields();
    }

    public List<Boolean> multipartBody() {
        return when(form() && op.isMultipart);
    }

    /**
     * The expression that builds the ordered multipart parts of an ordered body (D287): each item is converted by its
     * schema type and wrapped in the encoding of its position. Empty when the body is not ordered.
     */
    public List<String> orderedBody() {
        final CodegenParameter body = op.bodyParam;
        if (!PositionalParts.isOrdered(body) || op.getHasFormParams() || body == null || body.items == null) {
            return List.of();
        }
        final CodegenProperty items = body.items;
        final String part;
        if (items.isBinary) {
            part = "MultipartValue::File(item.clone().into())";
        } else if (!items.isModel && !items.isMap && !items.isArray && !items.isFreeFormObject) {
            part = "MultipartValue::Text(object_serializer::stringify(item))";
        } else {
            part = "MultipartValue::Json(object_serializer::serialize(item)?)";
        }
        final List<String> prefix = new ArrayList<>();
        for (Map<String, Object> described : PositionalParts.prefixOf(body)) {
            prefix.add(partEncodingExpression(described));
        }
        final Map<String, Object> later = PositionalParts.itemOf(body);
        return List.of(body.paramName + ".iter().enumerate().map(|(index, item)| -> Result<MultipartValue, "
                + "ConfigurationException> { Ok(ordered_multipart_part(" + part + ", index, &["
                + String.join(", ", prefix) + "], " + (later == null ? "None" : "Some(&"
                + partEncodingExpression(later) + ")") + ")) }).collect::<Result<Vec<_>, _>>()?");
    }

    /** The PartEncoding literal of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "None" : "Some(\"" + escapeRustLiteral(contentType.toString()) + "\")";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("(\"" + escapeRustLiteral(String.valueOf(header.get("name"))) + "\", \""
                        + escapeRustLiteral(String.valueOf(header.get("value"))) + "\")");
            }
        }
        return "PartEncoding { content_type: " + type + ", headers: &[" + String.join(", ", pairs) + "] }";
    }

    /** Escapes a value for a double-quoted Rust string literal. */
    private static String escapeRustLiteral(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public List<Boolean> urlencodedBody() {
        return when(form() && !op.isMultipart);
    }

    public List<Boolean> requiredMultipartBody() {
        return when(is(decided().opRequiredMultipartBody()));
    }

    public List<Boolean> optionalMultipartBody() {
        return when(!is(decided().opRequiredMultipartBody()));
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
        if (form() || !(decidedBody instanceof CodegenParameter)) {
            return List.of();
        }
        final CodegenParameter body = (CodegenParameter) decidedBody;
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

    public List<Boolean> noBody() {
        return when(!form() && !is(decided().opBodyParameter()));
    }

    /** The operation id as the document writes it, inside a string literal. */
    public String operationIdInString() {
        final String written = decided().opIdAsWritten();
        return RustTexts.inString(is(written) ? written : op.operationId);
    }

    public String pathInString() {
        return RustTexts.inString(op.path);
    }

    private boolean streamedBody() {
        return is(decided().opUploadsBodySource()) || (op.isMultipart && multipleConsumesValue());
    }

    public List<Boolean> streamedSource() {
        return when(streamedBody());
    }

    public List<Boolean> noSource() {
        return when(!streamedBody());
    }

    public List<Boolean> errorSchemas() {
        return when(is(decided().opHasErrorSchemaResponses()));
    }

    public List<Boolean> noErrorSchemas() {
        return when(!is(decided().opHasErrorSchemaResponses()));
    }

    public List<Boolean> streamsBinary() {
        return when(is(decided().opStreamsBinary()));
    }

    public List<Boolean> streamsJsonLines() {
        return when(is(decided().opStreamsJsonLines()));
    }

    public List<Boolean> streamsSse() {
        return when(is(decided().opStreamsSse()));
    }

    public List<Boolean> rawItems() {
        return when(!is(decided().opStreamTyped()));
    }

    public List<Boolean> typedItems() {
        return when(is(decided().opStreamTyped()));
    }

    private boolean decodes() {
        return !is(decided().opStreamOnly()) && !is(decided().opStreamsBinary());
    }

    public List<Boolean> statusUnionResult() {
        return when(decodes() && returns() && is(decided().opHasMultiple2xx()));
    }

    public List<Boolean> plainResult() {
        return when(decodes() && returns() && !is(decided().opHasMultiple2xx()));
    }

    public List<Boolean> emptyResult() {
        return when(decodes() && !returns());
    }

    public List<Map<String, Object>> statusArms() {
        final List<Map<String, Object>> arms = new ArrayList<>();
        for (final Object response : RustTexts.items(decorators().get("successResponses"))) {
            final Map<String, Object> row = RustTexts.copy(response);
            row.put("range", when(is(row.get("isRange"))));
            row.put("exact", when(!is(row.get("isRange"))));
            arms.add(row);
        }
        return arms;
    }

    public List<Boolean> pagesMethod() {
        return when(is(decided().opHasPagesMethod()));
    }

    public List<Boolean> pagingToken() {
        return when(is(decided().pagingToken()));
    }

    public List<Boolean> pagingId() {
        return when(is(decided().pagingId()));
    }

    public List<Boolean> pagingOffset() {
        return when(is(decided().pagingOffset()));
    }

    public List<Boolean> pagingPage() {
        return when(is(decided().pagingPage()));
    }

    public List<Boolean> pagingLink() {
        return when(is(decided().pagingLink()));
    }

    public List<Boolean> pagingBody() {
        return when(is(decided().pagingBody()));
    }

    public List<Boolean> hasMore() {
        return when(is(decided().pagingHasHasMore()));
    }

    public List<Boolean> readsHasMore() {
        return when(!is(decided().pagingToken()) && is(decided().pagingHasHasMore()));
    }

    public List<Boolean> alwaysMore() {
        return when(is(decided().pagingToken()) || !is(decided().pagingHasHasMore()));
    }

    public List<Boolean> itemsFromBody() {
        return when(is(decided().pagingItemsFromBody()));
    }

    public List<Boolean> itemsFromProperty() {
        return when(!is(decided().pagingItemsFromBody()));
    }

    /** A cursor that is a string is cloned out of the options. */
    public List<Boolean> clonedCursor() {
        return when(is(RustTexts.copy(decorators().get("pagination")).get("cursorIsString")));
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
        return view instanceof DecidedArgumentSlot && ((DecidedArgumentSlot) view).slotOptions();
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
}
