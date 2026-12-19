package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.servers.Server;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class RustOperationViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenOperation op = new CodegenOperation();
    private final Map<String, Object> decisions = new HashMap<>();
    private final RustOperationView view;

    RustOperationViewTest() {
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decisions::get));
        view = new RustOperationView(op, new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    private static CodegenParameter parameter(String name, boolean required) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        parameter.required = required;
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "get", false));
        return parameter;
    }

    @Test
    void aStreamOnlyOperationHasNoBufferedForm() {
        assertEquals(YES, view.buffered());
        decisions.put("streamOnly", true);
        assertEquals(YES, view.streamOnly());
        assertEquals(NO, view.buffered());
    }

    @Test
    void theOperationTextsAreOptional() {
        assertEquals(NO, view.summaries());
        assertEquals(List.of(), view.notes());
        assertEquals(List.of(), view.externalDocs());
        op.summary = "Lists";
        op.notes = "one\ntwo";
        op.externalDocs = new ExternalDocumentation().url("https://example.com").description("Docs");
        assertEquals(YES, view.summaries());
        assertEquals(List.of("one\n/// two"), view.notes());
        assertEquals(List.of(Map.of("url", "https://example.com", "descriptionLine", "Docs")), view.externalDocs());
    }

    @Test
    void theResponseSummariesAreDocComments() {
        decisions.put("responseSummaries", List.of("a\nb"));
        assertEquals(List.of("a\n/// b"), view.responseSummaries());
    }

    @Test
    void theFlagBlocksFollowTheDecisions() {
        assertEquals(NO, view.scopeNotes());
        assertEquals(NO, view.deprecations());
        assertEquals(NO, view.exampleBreaks());
        assertEquals(NO, view.extensionBreaks());
        decisions.put("hasScopeSummary", true);
        decisions.put("hasOperationExamples", true);
        decisions.put("hasExposedExtensions", true);
        op.isDeprecated = true;
        assertEquals(YES, view.scopeNotes());
        assertEquals(YES, view.deprecations());
        assertEquals(YES, view.exampleBreaks());
        assertEquals(YES, view.extensionBreaks());
    }

    @Test
    void onlyDescribedParametersAreDocumented() {
        final CodegenParameter described = parameter("a", true);
        described.description = "The a";
        op.allParams = List.of(described, parameter("b", true));
        assertEquals(List.of(Map.of("paramName", "a", "descriptionDoc", "The a")), view.parameterDocs());
    }

    @Test
    void theNamedExamplesCarryTheirParameter() {
        final CodegenParameter parameter = parameter("a", true);
        parameter.vendorExtensions.put("pluralExamples", List.of(Map.of("description", "first")));
        op.allParams = List.of(parameter);
        assertEquals(
                List.of(Map.of("paramName", "a", "description", "first", "descriptionDoc", "first")),
                view.parameterExamples());
    }

    @Test
    void anOperationExampleIsDescribedOnlyWhenItHasADescription() {
        decisions.put("operationExamples",
                List.of(Map.of("hasDescription", true, "description", "d"), Map.of("hasDescription", false)));
        assertEquals(List.of("d"), view.operationExamples().get(0).get("descriptions"));
        assertEquals(List.of(), view.operationExamples().get(1).get("descriptions"));
    }

    @Test
    void theContentTypeIsChosenOnlyWhenSeveralAreDeclared() {
        assertEquals(YES, view.singleConsumes());
        decisions.put("hasMultipleConsumes", true);
        assertEquals(YES, view.multipleConsumes());
        assertEquals(NO, view.singleConsumes());
    }

    @Test
    void theMediaTypesAreSeparated() {
        op.consumes = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
        op.produces = List.of(Map.of("mediaType", "e/f"));
        assertEquals(", ", view.consumes().get(0).get("separator"));
        assertEquals("", view.produces().get(0).get("separator"));
    }

    @Test
    void aMediaRangeIsMatchedByPrefix() {
        assertEquals(YES, view.exactConsumes());
        decisions.put("hasMediaRangeConsumes", true);
        decisions.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/")));
        assertEquals(YES, view.mediaRangeConsumes());
        assertEquals(List.of(Map.of("prefix", "image/", "separator", "")), view.mediaRangePrefixes());
    }

    @Test
    void anErrorResponseIsDocumentedWithOrWithoutItsSchema() {
        assertEquals(NO, view.errorSection());
        decisions.put("hasErrorResponses", true);
        decisions.put("errorResponses", List.of(Map.of("hasSchema", true), Map.of("hasSchema", false)));
        assertEquals(YES, view.errorSection());
        assertEquals(YES, view.errorResponses().get(0).get("withSchema"));
        assertEquals(YES, view.errorResponses().get(1).get("withoutSchema"));
    }

    @Test
    void theResultTypeIsTheUnitTypeWithoutAReturnValue() {
        assertEquals(List.of(), view.resultTypes());
        assertEquals("", view.returnTypeName());
        assertEquals(YES, view.returnsNothing());
        op.returnType = "Pet";
        assertEquals(List.of("Pet"), view.resultTypes());
        assertEquals("Pet", view.returnTypeName());
        assertEquals(YES, view.returnsValue());
    }

    @Test
    void theAuthenticationLines() {
        assertEquals(YES, view.unauthenticated());
        assertEquals(YES, view.securityInherited());
        decisions.put("securityNone", true);
        assertEquals(YES, view.securityNone());
        assertEquals(NO, view.securityInherited());
        op.hasAuthMethods = true;
        assertEquals(YES, view.authenticated());
        assertEquals(NO, view.securityNone());
    }

    @Test
    void theSecurityAlternativesAreSeparatedOnBothLevels() {
        decisions.put("securityAlternatives", List.of(
                Map.of("schemes", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                Map.of("schemes", List.of(Map.of("schemeId", "c")))));
        final List<Map<String, Object>> alternatives = view.securityAlternatives();
        assertEquals(", ", alternatives.get(0).get("separator"));
        assertEquals(
                List.of(Map.of("schemeId", "a", "separator", ", "), Map.of("schemeId", "b", "separator", "")),
                alternatives.get(0).get("schemes"));
    }

    @Test
    void theServerArgumentIsUsedOnlyWhenTheOperationHasServers() {
        assertEquals(NO, view.serverOverride());
        op.servers = List.of();
        assertEquals(NO, view.serverOverride());
    }

    @Test
    void cookiesAreBuiltOnlyWhenThereAreSome() {
        assertEquals(NO, view.cookies());
        op.cookieParams = List.of(parameter("c", false));
        assertEquals(YES, view.cookies());
    }

    @Test
    void theKindOfFormBody() {
        assertEquals(NO, view.multipartBody());
        assertEquals(NO, view.urlencodedBody());
        op.formParams = List.of(parameter("f", false));
        assertEquals(YES, view.urlencodedBody());
        op.isMultipart = true;
        assertEquals(YES, view.multipartBody());
    }

    @Test
    void aMultipartBodyIsRequiredOrNot() {
        assertEquals(YES, view.optionalMultipartBody());
        decisions.put("requiredMultipartBody", true);
        assertEquals(YES, view.requiredMultipartBody());
    }

    @Test
    void theRawPartIsTheRequiredSingleFile() {
        final CodegenParameter file = parameter("f", true);
        file.isFile = true;
        final CodegenParameter optional = parameter("g", false);
        optional.isFile = true;
        op.formParams = List.of(file, optional, parameter("h", true));
        assertEquals(List.of(file), view.rawFileParts());
    }

    @Test
    void theBodyIsOneOfFourKindsOrAbsent() {
        assertEquals(YES, view.noBody());
        final CodegenParameter body = parameter("body", true);
        op.bodyParam = body;
        assertEquals(List.of(body), view.requiredSerializedBody());
        assertEquals(List.of(), view.optionalSerializedBody());
        body.required = false;
        assertEquals(List.of(body), view.optionalSerializedBody());
        body.isBinary = true;
        body.vendorExtensions.put("decided", DecidedParameter.of(body, "String", "get", false));
        assertEquals(List.of(body), view.optionalBinaryBody());
        body.required = true;
        assertEquals(List.of(body), view.requiredBinaryBody());
        assertEquals(NO, view.noBody());
    }

    @Test
    void theOperationIdIsWrittenAsTheDocumentHasIt() {
        op.operationId = "list_pets";
        assertEquals("list_pets", view.operationIdInString());
        op.operationIdOriginal = "list\"Pets";
        assertEquals("list\\\"Pets", view.operationIdInString());
    }

    @Test
    void thePathIsEscapedForAStringLiteral() {
        op.path = "/a\\b";
        assertEquals("/a\\\\b", view.pathInString());
    }

    @Test
    void theSourceIsTheStreamedBodyOrNone() {
        assertEquals(YES, view.noSource());
        decisions.put("uploadsBodySource", true);
        assertEquals(YES, view.streamedSource());
        decisions.clear();
        op.isMultipart = true;
        decisions.put("hasMultipleConsumes", true);
        assertEquals(YES, view.streamedSource());
        assertEquals(NO, view.noSource());
    }

    @Test
    void theErrorSchemaTable() {
        assertEquals(YES, view.noErrorSchemas());
        decisions.put("hasErrorSchemaResponses", true);
        assertEquals(YES, view.errorSchemas());
    }

    @Test
    void theKindOfStream() {
        assertEquals(NO, view.streamsBinary());
        assertEquals(NO, view.streamsJsonLines());
        assertEquals(NO, view.streamsSse());
        assertEquals(YES, view.rawItems());
        assertEquals(NO, view.typedItems());
        decisions.put("streamsBinary", true);
        decisions.put("streamsJsonLines", true);
        decisions.put("streamsSse", true);
        decisions.put("streamTyped", true);
        assertEquals(YES, view.streamsBinary());
        assertEquals(YES, view.streamsJsonLines());
        assertEquals(YES, view.streamsSse());
        assertEquals(NO, view.rawItems());
        assertEquals(YES, view.typedItems());
    }

    @Test
    void howTheResponseIsDecoded() {
        assertEquals(YES, view.emptyResult());
        op.returnType = "Pet";
        assertEquals(YES, view.plainResult());
        decisions.put("hasMultiple2xx", true);
        assertEquals(YES, view.statusUnionResult());
        assertEquals(NO, view.plainResult());
        decisions.put("streamsBinary", true);
        assertEquals(NO, view.statusUnionResult());
        assertEquals(NO, view.emptyResult());
    }

    @Test
    void aStatusArmMatchesARangeOrOneStatus() {
        op.vendorExtensions.put("op",
                Map.of("successResponses", List.of(Map.of("isRange", true), Map.of("isRange", false))));
        assertEquals(YES, view.statusArms().get(0).get("range"));
        assertEquals(YES, view.statusArms().get(1).get("exact"));
    }

    private void paging(String key) {
        decisions.put("pagination", Map.of(key, true));
    }

    @Test
    void theKindOfPagination() {
        paging("isToken");
        assertEquals(YES, view.pagingToken());
        assertEquals(YES, view.cursorPaged());
        assertEquals(YES, view.alwaysMore());
        paging("isId");
        assertEquals(YES, view.pagingId());
        paging("isOffset");
        assertEquals(YES, view.pagingOffset());
        paging("isPage");
        assertEquals(YES, view.pagingPage());
        paging("isLink");
        assertEquals(YES, view.pagingLink());
        paging("isBody");
        assertEquals(YES, view.pagingBody());
        paging("isUrlPaged");
        assertEquals(YES, view.urlPaged());
    }

    @Test
    void theListEndsOnTheHasMoreFlagWhenThereIsOne() {
        decisions.put("hasPagesMethod", true);
        assertEquals(YES, view.pagesMethod());
        assertEquals(NO, view.hasMore());
        paging("hasHasMore");
        assertEquals(YES, view.hasMore());
        assertEquals(YES, view.readsHasMore());
        assertEquals(NO, view.alwaysMore());
    }

    @Test
    void theItemsAreTheBodyOrAProperty() {
        assertEquals(YES, view.itemsFromProperty());
        paging("itemsFromBody");
        assertEquals(YES, view.itemsFromBody());
    }

    @Test
    void aStringCursorIsCloned() {
        assertEquals(NO, view.clonedCursor());
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("cursorIsString", true)));
        assertEquals(YES, view.clonedCursor());
    }

    @Test
    void theOptionsSlotIsSplitByWhetherItIsRequired() {
        final Map<String, Object> options = Map.of("decidedSlot", new DecidedArgumentSlot("options"));
        decisions.put("signatureArgs", List.of(Map.of("decidedSlot", new DecidedArgumentSlot("path")), options));
        assertEquals(List.of(options), view.optionsSlots());
        assertEquals(List.of(options), view.optionalOptionsSlots());
        assertEquals(List.of(), view.requiredOptionsSlots());
        decisions.put("optionsParamRequired", true);
        assertEquals(List.of(options), view.requiredOptionsSlots());
    }

    @Test
    void theScopeColumnIsFilledOrNot() {
        assertEquals(YES, view.noScopeNotes());
        decisions.put("hasScopeSummary", true);
        assertEquals(NO, view.noScopeNotes());
    }

    @Test
    void onlyAModelBodyIsImportedByAnExample() {
        assertEquals(List.of(), view.sentModels());
        assertEquals(List.of(), view.declaredBodyModels());
        final CodegenParameter body = parameter("body", true);
        op.bodyParam = body;
        assertEquals(List.of(), view.declaredBodyModels());
        body.isModel = true;
        assertEquals(List.of(body), view.sentModels());
        assertEquals(List.of(body), view.declaredBodyModels());
    }

    @Test
    void theSlotsThatNeedAnImportAreMarked() {
        decisions.put("signatureArgs", List.of(
                Map.of("decidedSlot", new DecidedArgumentSlot("server")),
                Map.of("decidedSlot", new DecidedArgumentSlot("options"))));
        assertEquals(YES, view.slotImports().get(0).get("server"));
        assertEquals(NO, view.slotImports().get(0).get("options"));
        assertEquals(YES, view.slotImports().get(1).get("options"));
    }

    @Test
    void theExampleMatchesOnAValueOrTheUnit() {
        assertEquals(YES, view.untypedResult());
        op.returnType = "Pet";
        assertEquals(YES, view.typedResult());
        assertEquals(NO, view.untypedResult());
    }

    @Test
    void anOrderedBodyBuildsItsRustPartsAndIsNotASingleBody() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("contentType", "image/png", "headers", List.of()));
        body.items = new org.openapitools.codegen.CodegenProperty();
        body.items.isString = true;
        op.bodyParam = body;

        final RustOperationView v = new RustOperationView(op, new DocText(RustModelDescriptor.DESCRIPTOR));

        assertTrue(v.orderedMultipart().startsWith("Some(parts.iter().enumerate()"));
        assertEquals("None", new RustOperationView(new org.openapitools.codegen.CodegenOperation(),
                new DocText(RustModelDescriptor.DESCRIPTOR)).orderedMultipart());
        assertEquals(1, v.orderedBody().size());
        assertTrue(v.orderedBody().get(0).contains("MultipartValue::Text(object_serializer::stringify(item))"));
        assertTrue(v.orderedBody().get(0).contains("Some(&crate::api_client::PartEncoding { content_type: Some(\"image/png\"), headers: &[] })"));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested named body is built from its JSON form and its named encodings (#69)")
    void aNestedNamedBodyIsBuiltAsItsVariant() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertEquals(
                "MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: object_serializer::serialize(item)?, "
                        + "named: &[(\"b\", crate::api_client::PartEncoding { content_type: Some(\"text/plain\"), headers: &[] })] } }",
                RustOperationView.nestedPartExpression(java.util.Map.of("named", named), "item", null));
    }
}
