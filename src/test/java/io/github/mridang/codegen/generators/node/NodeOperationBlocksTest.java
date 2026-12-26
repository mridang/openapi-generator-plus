package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;
import org.openapitools.codegen.model.OperationsMap;

class NodeOperationBlocksTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static NodeOperationBlocks blocks(String terminator) {
        return new NodeOperationBlocks(new DocText(NodeModelDescriptor.DESCRIPTOR), v -> "'" + v + "'", terminator);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> view(CodegenOperation op, Map<String, Object> decided) {
        op.path = "/items";
        op.vendorExtensions.put("op", decided);
        blocks("").operation(op);
        return (Map<String, Object>) Objects.requireNonNull(op.vendorExtensions.get("nodeView"));
    }

    private static CodegenParameter parameter(String name) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        return parameter;
    }

    @Test
    void separatorIsOnEveryItemButTheLast() {
        assertEquals(List.of(Map.of("item", "a", "separator", ", "), Map.of("item", "b", "separator", "")),
                NodeOperationBlocks.separated(List.of("a", "b"), ", "));
    }

    @Test
    void aStreamOnlyOperationHasNoRequestMethods() {
        final Map<String, Object> view = view(new CodegenOperation(), Map.of("streamOnly", true));
        assertEquals(YES, view.get("streamOnlyBlocks"));
        assertEquals(NO, view.get("requestBlocks"));
    }

    @Test
    void theReturnTypeChoosesBetweenAResultAndNoResult() {
        final CodegenOperation op = new CodegenOperation();
        assertEquals(YES, view(op, Map.of()).get("voidBlocks"));
        op.returnType = "Item";
        assertEquals(List.of("Item"), view(op, Map.of()).get("returnTypeLines"));
        assertEquals(YES, view(op, Map.of()).get("returnsBlocks"));
    }

    @Test
    void errorResponsesAreDocumentedByBodyOrStatus() {
        final Map<String, Object> view = view(new CodegenOperation(), Map.of("errorResponses", List.of(
                Map.of("hasSchema", true, "schemaClassName", "ProblemError", "status", "400", "schemaName", "Problem"),
                Map.of("statusClassName", "NotFoundError", "status", "404"))));
        assertEquals(List.of(
                Map.of("className", "ProblemError", "status", "400", "schemaBodies", List.of("Problem")),
                Map.of("className", "NotFoundError", "status", "404", "schemaBodies", List.of())),
                view.get("throwsLines"));
    }

    @Test
    void declaredErrorBodiesAreDecodedByStatus() {
        assertEquals(List.of("undefined,"), view(new CodegenOperation(), Map.of()).get("absentErrorDecoderLines"));
        final Map<String, Object> view = view(new CodegenOperation(), Map.of("hasErrorBuilders", true,
                "errorBuilders", List.of(
                        Map.of("status", "400", "builderClassName", "A", "descriptionLiteral", "null"),
                        Map.of("status", "404", "builderClassName", "B", "descriptionLiteral", "'Gone'", "isLast", true))));
        assertEquals(List.of(), view.get("absentErrorDecoderLines"));
        assertEquals(List.of(Map.of("decoders", List.of(
                Map.of("status", "400", "className", "A", "description", "null", "separator", ","),
                Map.of("status", "404", "className", "B", "description", "'Gone'", "separator", "")))), view.get("errorDecoderBlocks"));
    }

    @Test
    void parameterDocumentationCarriesLabelDeprecationAndExamples() {
        final CodegenOperation op = new CodegenOperation();
        final CodegenParameter query = parameter("kind");
        query.isDeprecated = true;
        query.vendorExtensions.put("requiredLabel", " (optional)");
        query.vendorExtensions.put("pluralExamples", List.of(Map.of("summary", "small", "value", "s")));
        op.queryParams.add(query);
        assertEquals(List.of(Map.of("prefix", "options.", "name", "kind", "descriptionLine", "",
                "label", " (optional)", "deprecatedNote", " (deprecated)",
                "exampleLines", List.of())), view(op, Map.of()).get("optionParamLines"));
    }

    @Test
    void theDeprecationMarksFollowTheFlags() {
        assertEquals(" (deprecated)", NodeOperationBlocks.deprecatedNote(true));
        assertEquals("", NodeOperationBlocks.deprecatedNote(false));
        final CodegenOperation op = new CodegenOperation();
        op.isDeprecated = true;
        assertEquals(List.of(true), view(op, Map.of()).get("deprecatedBlocks"));
        op.isDeprecated = false;
        assertEquals(List.of(), view(op, Map.of()).get("deprecatedBlocks"));
    }

    @Test
    void requestBodyTypesNameTheModels() {
        final CodegenOperation op = new CodegenOperation();
        op.bodyParam = parameter("item");
        op.bodyParam.isModel = true;
        op.bodyParam.baseType = "Item";
        assertEquals(List.of("'Item'"), view(op, Map.of()).get("bodyTypeLiterals"));
    }

    @Test
    void onlyARequiredBodyIsGuarded() {
        final CodegenOperation op = new CodegenOperation();
        op.bodyParam = parameter("item");
        assertEquals(List.of(), view(op, Map.of()).get("bodyGuards"));
        op.bodyParam.required = true;
        op.bodyParam.vendorExtensions.put("missingMessage", "no item");
        assertEquals(List.of(Map.of("name", "item", "missingMessage", "no item")), view(op, Map.of()).get("bodyGuards"));
    }

    @Test
    void theOperationIdLiteralPrefersTheWrittenId() {
        final CodegenOperation op = new CodegenOperation();
        final DecidedOperationView decided = new DecidedOperationView(op, name -> null)
                .withLiteralSpelling(NodeModelDescriptor.DESCRIPTOR::stringBody);
        op.operationId = "listItems";
        assertEquals("listItems", decided.opIdLiteral());
        op.operationIdOriginal = "list-items";
        assertEquals("list-items", decided.opIdLiteral());
    }

    @Test
    void thePathIsEscapedForASingleQuotedLiteral() {
        final CodegenOperation op = new CodegenOperation();
        final DecidedOperationView decided = new DecidedOperationView(op, name -> null)
                .withLiteralSpelling(NodeModelDescriptor.DESCRIPTOR::stringBody);
        op.path = "/a'b`${c}\t\"";
        assertEquals("/a\\'b`${c}\\t\"", decided.opUrlTemplate());
    }

    @Test
    void pagingChoosesOneKindOfPaginator() {
        final Map<String, Object> view = view(new CodegenOperation(),
                Map.of("pagination", Map.of("isOffset", true, "hasHasMore", true, "hasMorePropertyName", "more")));
        assertEquals(YES, view.get("offsetBlocks"));
        assertEquals(NO, view.get("tokenBlocks"));
        assertEquals(" or when its `more` is false", view.get("hasMoreClause"));
        assertEquals("(page) => page.more,", view.get("hasMoreArgument"));
        assertEquals(YES, view.get("singleRequestBlocks"));
    }

    @Test
    void thePropertyNamesOfAPaginatorArePrintedAsTheyAre() {
        final Map<String, Object> view = view(new CodegenOperation(), Map.of("pagination", Map.of(
                "isOffset", true, "hasHasMore", true, "hasMorePropertyName", "a&b",
                "itemsPropertyName", "<x>")));
        assertEquals(" or when its `a&b` is false", view.get("hasMoreClause"));
        assertEquals("(page) => page.a&b,", view.get("hasMoreArgument"));
        assertEquals("(page) => page.<x>,", view.get("itemsArgument"));
    }

    @Test
    void theHasMoreClauseNamesTheFlagOnlyWhenThePaginatorHasOne() {
        assertEquals(" or when its `more` is false", NodeOperationBlocks.hasMoreClause(true, "more"));
        assertEquals("", NodeOperationBlocks.hasMoreClause(false, "more"));
    }

    @Test
    void aPaginatorWithoutAHasMoreFlagPassesUndefined() {
        assertEquals("undefined,", view(new CodegenOperation(),
                Map.of("pagination", Map.of("isOffset", true))).get("hasMoreArgument"));
    }

    @Test
    void theItemsFunctionTakesTheBodyOrTheNamedProperty() {
        assertEquals("(page) => page,", view(new CodegenOperation(),
                Map.of("pagination", Map.of("isLink", true, "itemsFromBody", true))).get("itemsArgument"));
        assertEquals("(page) => page.items,", view(new CodegenOperation(),
                Map.of("pagination", Map.of("isLink", true, "itemsPropertyName", "items"))).get("itemsArgument"));
    }

    @Test
    void theStreamItemDecoderIsModelTypedOrNull() {
        assertEquals("(json: unknown) => ObjectSerializer.deserialize(json, Pet)!",
                view(new CodegenOperation(), Map.of("streamIsModel", true, "streamItem", "Pet"))
                        .get("streamItemDecoder"));
        assertEquals("(json: unknown) => json as string",
                view(new CodegenOperation(), Map.of("streamTyped", true, "streamItem", "string"))
                        .get("streamItemDecoder"));
        assertEquals("null", view(new CodegenOperation(), Map.of()).get("streamItemDecoder"));
        assertEquals("invokeForJsonLines",
                view(new CodegenOperation(), Map.of("streamsJsonLines", true)).get("streamInvoker"));
    }

    @Test
    void anOperationNamesItsCallAndTheOptionsItTakes() {
        final CodegenOperation op = new CodegenOperation();
        op.nickname = "listItems";
        final Map<String, Object> plain = view(op, Map.of("helperName", "listItems"));
        assertEquals("#listItemsCall", plain.get("callName"));
        assertEquals("listItems", plain.get("methodName"));
        assertEquals("", plain.get("optionsAlias"));
        final Map<String, Object> stream = view(op, Map.of("helperName", "listItemsStream", "streamOnly", true,
                "streamMethodName", "listItemsStream", "streamsJsonLines", true, "streamRecordSeparated", true));
        assertEquals("#listItemsStreamCall", stream.get("callName"));
        assertEquals("listItemsStream", stream.get("methodName"));
        assertEquals(": streamOptions", stream.get("optionsAlias"));
        assertEquals("true", stream.get("recordSeparated"));
    }

    @Test
    void anOperationWhoseDocumentTurnsRetriesOffIsSentOnce() {
        final CodegenOperation once = new CodegenOperation();
        once.vendorExtensions.put("decided", new DecidedOperationView(once, key -> null));
        once.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals(": { ...requestOptions, maxRetries: 0 }", view(once, Map.of()).get("optionsAlias"));
        assertEquals(": { ...streamOptions, maxRetries: 0 }", view(once, Map.of("streamOnly", true)).get("optionsAlias"));
    }

    @Test
    void onlyABufferedResultIsPassedADecoder() {
        assertEquals(",", view(new CodegenOperation(), Map.of()).get("decoderComma"));
        final Map<String, Object> binary = view(new CodegenOperation(), Map.of("streamsBinary", true));
        assertEquals("", binary.get("decoderComma"));
        assertEquals("invokeForStream", binary.get("resultInvoker"));
    }

    @Test
    void aServerPrefixesThePathOnlyWhenTheOperationHasOne() {
        final CodegenOperation withServer = new CodegenOperation();
        withServer.servers = List.of(new CodegenServer());
        assertEquals("serverUrl && (serverUrl.startsWith('http://') || serverUrl.startsWith('https://'))"
                + " ? serverUrl + path : path", view(withServer, Map.of()).get("pathArgument"));
        assertEquals("path", view(new CodegenOperation(), Map.of()).get("pathArgument"));
        assertEquals("path", view(new CodegenOperation(), Map.of()).get("pathProperty"));
        assertEquals("path: " + view(withServer, Map.of()).get("pathArgument"),
                view(withServer, Map.of()).get("pathProperty"));
    }

    @Test
    void aParameterIsGuardedWhenItIsRequired() {
        final CodegenParameter header = parameter("trace");
        header.isHeaderParam = true;
        NodeOperationBlocks.parameter(header);
        assertEquals(NO, ((Map<?, ?>) Objects.requireNonNull(header.vendorExtensions.get("nodeView"))).get("guardBlocks"));
        header.required = true;
        NodeOperationBlocks.parameter(header);
        assertEquals(YES, ((Map<?, ?>) Objects.requireNonNull(header.vendorExtensions.get("nodeView"))).get("guardBlocks"));
    }

    @Test
    void aServerVariantWithoutVariablesReturnsItsUrl() {
        final Map<String, Object> variant = new HashMap<>(Map.of("serverVariables", new ArrayList<>()));
        blocks("").serverType(new HashMap<>(Map.of("variants", List.of(variant))));
        assertEquals(YES, variant.get("fixedUrlBlocks"));
        assertEquals(List.of(), variant.get("resolvedBlocks"));
    }

    @Test
    void theConfiguredTerminatorIsOffered() {
        final CodegenOperation op = new CodegenOperation();
        op.path = "/items";
        blocks("[DONE]").operation(op);
        final Map<?, ?> view = (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("nodeView"));
        assertEquals("'[DONE]'", view.get("terminatorArgument"));
    }

    @Test
    void aStreamWithoutATerminatorPassesNull() {
        assertEquals("null", view(new CodegenOperation(), Map.of()).get("terminatorArgument"));
    }

    @Test
    void theFileListsFollowTheImports() {
        final OperationsMap objs = new OperationsMap();
        objs.put("hasSseStream", true);
        objs.put("brandImports", List.of("UUID", "Email"));
        blocks("").file(objs);
        assertEquals(YES, objs.get("sseBlocks"));
        assertEquals(NO, objs.get("pagedBlocks"));
        assertEquals(NodeOperationBlocks.separated(List.of("UUID", "Email"), ", "), objs.get("brandImportItems"));
    }

    @Test
    void theNoAuthSymbolIsImportedOnlyForAnAnonymousOperation() {
        final OperationsMap anonymous = new OperationsMap();
        anonymous.put("hasAnySecurityNoneOp", true);
        blocks("").file(anonymous);
        assertEquals(List.of("NO_AUTH"), anonymous.get("anonymousAuthBlocks"));
        final OperationsMap authenticated = new OperationsMap();
        blocks("").file(authenticated);
        assertEquals(List.of(), authenticated.get("anonymousAuthBlocks"));
    }
}
