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
        assertEquals(YES, view.unless().getOrDefault("opStreamOnly", List.of()));
        decisions.put("streamOnly", true);
        assertEquals(YES, view.when().getOrDefault("opStreamOnly", List.of()));
        assertEquals(NO, view.unless().getOrDefault("opStreamOnly", List.of()));
    }

    @Test
    void theOperationTextsAreOptional() {
        assertEquals(false, view.summaries());
        assertEquals(List.of(), view.notes());
        assertEquals(List.of(), view.externalDocs());
        op.summary = "Lists";
        op.notes = "one\ntwo";
        op.externalDocs = new ExternalDocumentation().url("https://example.com").description("Docs");
        assertEquals(true, view.summaries());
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
        assertEquals(NO, view.when().getOrDefault("opHasScopeSummary", List.of()));
        assertEquals(false, view.deprecations());
        assertEquals(NO, view.when().getOrDefault("opHasOperationExamples", List.of()));
        assertEquals(NO, view.when().getOrDefault("opHasExposedExtensions", List.of()));
        decisions.put("hasScopeSummary", true);
        decisions.put("hasOperationExamples", true);
        decisions.put("hasExposedExtensions", true);
        op.isDeprecated = true;
        assertEquals(YES, view.when().getOrDefault("opHasScopeSummary", List.of()));
        assertEquals(true, view.deprecations());
        assertEquals(YES, view.when().getOrDefault("opHasOperationExamples", List.of()));
        assertEquals(YES, view.when().getOrDefault("opHasExposedExtensions", List.of()));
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
        assertEquals(YES, view.when().getOrDefault("singleConsumes", java.util.List.of()));
        decisions.put("hasMultipleConsumes", true);
        assertEquals(YES, view.when().getOrDefault("multipleConsumes", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("singleConsumes", java.util.List.of()));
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
        assertEquals(YES, view.unless().getOrDefault("opHasMediaRangeConsumes", List.of()));
        decisions.put("hasMediaRangeConsumes", true);
        decisions.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/")));
        assertEquals(YES, view.when().getOrDefault("opHasMediaRangeConsumes", List.of()));
        assertEquals(List.of(Map.of("prefix", "image/", "separator", "")), view.mediaRangePrefixes());
    }

    @Test
    void anErrorResponseIsDocumentedWithOrWithoutItsSchema() {
        assertEquals(NO, view.when().getOrDefault("opHasErrorResponses", List.of()));
        decisions.put("hasErrorResponses", true);
        decisions.put("errorResponses", List.of(Map.of("hasSchema", true), Map.of("hasSchema", false)));
        assertEquals(YES, view.when().getOrDefault("opHasErrorResponses", List.of()));
    }

    @Test
    void anErrorRowDocumentsItsErrorWithTheBodyWhenItHasASchema() {
        decisions.put("hasErrorResponses", true);
        decisions.put(
                "errorResponses",
                List.of(
                        Map.of("hasSchema", true, "statusClassName", "NotFound", "schemaClassName", "NotFoundError",
                                "schemaName", "Problem"),
                        Map.of("hasSchema", false, "statusClassName", "Gone")));
        assertEquals(
                "[`NotFoundError`](crate::errors::NotFoundError), a NotFound with a [`Problem`](crate::models::Problem)"
                        + " body",
                view.errorResponses().get(0).get("docLink"));
        assertEquals("[`Gone`](crate::errors::Gone)", view.errorResponses().get(1).get("docLink"));
    }

    @Test
    void thePageClauseNamesTheHasMoreFlagOnlyWhenThePageHasOne() {
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("hasMorePropertyName", "more")));
        assertEquals("", view.hasMoreClause());
        paging("hasHasMore");
        assertEquals(" or when `more` is false", view.hasMoreClause());
    }

    @Test
    void theResultTypeIsTheUnitTypeWithoutAReturnValue() {
        assertEquals("", view.returnTypeName());
        assertEquals(YES, view.when().getOrDefault("returnsNothing", java.util.List.of()));
        op.returnType = "Pet";
        assertEquals("Pet", view.returnTypeName());
        assertEquals(YES, view.when().getOrDefault("returnsValue", java.util.List.of()));
    }

    @Test
    void theResultPayloadIsTheReturnedTypeOrTheUnitType() {
        assertEquals("()", view.resultPayload());
        op.returnType = "Pet";
        assertEquals("Pet", view.resultPayload());
    }

    @Test
    void theContentTypeArgumentFollowsTheConsumesChoice() {
        assertEquals("None,", view.contentTypeArgument());
        decisions.put("hasMultipleConsumes", true);
        assertEquals("request_content_type,", view.contentTypeArgument());
    }

    @Test
    void theExampleArgumentsFollowTheConsumesChoice() {
        assertEquals("", view.exampleNoneArgument());
        assertEquals("", view.exampleContentTypeArgument());
        decisions.put("hasMultipleConsumes", true);
        assertEquals(", None", view.exampleNoneArgument());
        assertEquals(", request_content_type", view.exampleContentTypeArgument());
    }

    @Test
    void theScopeSummaryIsStatedOrNone() {
        assertEquals("none", view.scopeSummaryText());
    }

    @Test
    void theDefaultContentTypeClauseFollowsTheConsumesChoice() {
        assertEquals("and this operation declares no alternative to select. */", view.defaultContentTypeClause());
        decisions.put("hasMultipleConsumes", true);
        assertEquals("when the caller passes no `request_content_type`. */", view.defaultContentTypeClause());
    }

    @Test
    void theAuthenticationLines() {
        assertEquals(YES, view.unless().getOrDefault("callNamesSchemes", List.of()));
        assertEquals(YES, view.when().getOrDefault("securityInherited", java.util.List.of()));
        decisions.put("securityNone", true);
        assertEquals(YES, view.when().getOrDefault("securityNone", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("securityInherited", java.util.List.of()));
        decisions.put("hasSecuritySchemes", true);
        assertEquals(YES, view.when().getOrDefault("callNamesSchemes", List.of()));
        assertEquals(NO, view.when().getOrDefault("securityNone", java.util.List.of()));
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
        assertEquals(NO, view.when().getOrDefault("serverOverride", java.util.List.of()));
        op.servers = List.of();
        assertEquals(NO, view.when().getOrDefault("serverOverride", java.util.List.of()));
    }

    @Test
    void cookiesAreBuiltOnlyWhenThereAreSome() {
        assertEquals(NO, view.when().getOrDefault("getHasCookieParams", List.of()));
        op.cookieParams = List.of(parameter("c", false));
        assertEquals(YES, view.when().getOrDefault("getHasCookieParams", List.of()));
    }

    @Test
    void theKindOfFormBody() {
        assertEquals(NO, view.when().getOrDefault("multipartBody", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("urlencodedBody", java.util.List.of()));
        op.formParams = List.of(parameter("f", false));
        assertEquals(YES, view.when().getOrDefault("urlencodedBody", java.util.List.of()));
        op.isMultipart = true;
        assertEquals(YES, view.when().getOrDefault("multipartBody", java.util.List.of()));
    }

    @Test
    void aMultipartBodyIsRequiredOrNot() {
        assertEquals(YES, view.unless().getOrDefault("opRequiredMultipartBody", List.of()));
        decisions.put("requiredMultipartBody", true);
        assertEquals(YES, view.when().getOrDefault("opRequiredMultipartBody", List.of()));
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
        assertEquals(YES, view.when().getOrDefault("noBodyFlag", java.util.List.of()));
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
        assertEquals(NO, view.when().getOrDefault("noBodyFlag", java.util.List.of()));
    }

    @Test
    void theOperationIdIsWrittenAsTheDocumentHasIt() {
        op.operationId = "list_pets";
        final DecidedOperationView decided = new DecidedOperationView(op, decisions::get)
                .withLiteralSpelling(RustModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("list_pets", decided.opIdLiteral());
        op.operationIdOriginal = "list\"Pets";
        assertEquals("list\\\"Pets", decided.opIdLiteral());
    }

    @Test
    void thePathIsEscapedForAStringLiteral() {
        op.path = "/a\\b";
        final DecidedOperationView decided = new DecidedOperationView(op, decisions::get)
                .withLiteralSpelling(RustModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("/a\\\\b", decided.opUrlTemplate());
        op.path = "/a\tb'c";
        assertEquals("/a\\tb'c", decided.opUrlTemplate());
    }

    @Test
    void theSourceIsTheStreamedBodyOrNone() {
        assertEquals("None", view.sourceArgument());
        decisions.put("uploadsBodySource", true);
        assertEquals("request_source", view.sourceArgument());
        decisions.clear();
        op.isMultipart = true;
        decisions.put("hasMultipleConsumes", true);
        assertEquals("request_source", view.sourceArgument());
    }

    @Test
    void theErrorSchemaTable() {
        assertEquals(YES, view.unless().getOrDefault("opHasErrorSchemaResponses", List.of()));
        decisions.put("hasErrorSchemaResponses", true);
        assertEquals(YES, view.when().getOrDefault("opHasErrorSchemaResponses", List.of()));
    }

    @Test
    void theKindOfStream() {
        assertEquals(NO, view.when().getOrDefault("opStreamsBinary", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamsJsonLines", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamsSse", List.of()));
        assertEquals(YES, view.unless().getOrDefault("opStreamTyped", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamTyped", List.of()));
        decisions.put("streamsBinary", true);
        decisions.put("streamsJsonLines", true);
        decisions.put("streamsSse", true);
        decisions.put("streamTyped", true);
        assertEquals(YES, view.when().getOrDefault("opStreamsBinary", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamsJsonLines", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamsSse", List.of()));
        assertEquals(NO, view.unless().getOrDefault("opStreamTyped", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamTyped", List.of()));
    }

    @Test
    void howTheResponseIsDecoded() {
        assertEquals(YES, view.when().getOrDefault("emptyResult", java.util.List.of()));
        op.returnType = "Pet";
        assertEquals(YES, view.when().getOrDefault("plainResult", java.util.List.of()));
        decisions.put("hasMultiple2xx", true);
        assertEquals(YES, view.when().getOrDefault("statusUnionResult", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("plainResult", java.util.List.of()));
        decisions.put("streamsBinary", true);
        assertEquals(NO, view.when().getOrDefault("statusUnionResult", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("emptyResult", java.util.List.of()));
    }

    @Test
    void aStatusArmMatchesARangeOrOneStatus() {
        op.vendorExtensions.put("op", Map.of("successResponses",
                List.of(Map.of("isRange", true), Map.of("isRange", false, "statusCode", "404"))));
        assertEquals("200..=299", view.statusArms().get(0).get("pattern"));
        assertEquals("404", view.statusArms().get(1).get("pattern"));
    }

    @Test
    void theRequestParametersAreMutableOnlyForAUrlPagedCursor() {
        assertEquals("params", view.paramsBinding());
        paging("isToken");
        assertEquals("params", view.paramsBinding());
        paging("isUrlPaged");
        assertEquals("mut params", view.paramsBinding());
    }

    private void paging(String key) {
        decisions.put("pagination", Map.of(key, true));
    }

    @Test
    void theKindOfPagination() {
        paging("isToken");
        assertEquals(YES, view.when().getOrDefault("pagingToken", List.of()));
        assertEquals(YES, view.when().getOrDefault("cursorPaged", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("alwaysMore", java.util.List.of()));
        paging("isId");
        assertEquals(YES, view.when().getOrDefault("pagingId", List.of()));
        paging("isOffset");
        assertEquals(YES, view.when().getOrDefault("pagingOffset", List.of()));
        paging("isPage");
        assertEquals(YES, view.when().getOrDefault("pagingPage", List.of()));
        paging("isLink");
        assertEquals(YES, view.when().getOrDefault("pagingLink", List.of()));
        paging("isBody");
        assertEquals(YES, view.when().getOrDefault("pagingBody", List.of()));
        paging("isUrlPaged");
        assertEquals(YES, view.when().getOrDefault("urlPagedFlag", java.util.List.of()));
    }

    @Test
    void theListEndsOnTheHasMoreFlagWhenThereIsOne() {
        decisions.put("hasPagesMethod", true);
        assertEquals(YES, view.when().getOrDefault("opHasPagesMethod", List.of()));
        assertEquals(NO, view.when().getOrDefault("pagingHasHasMore", List.of()));
        paging("hasHasMore");
        assertEquals(YES, view.when().getOrDefault("pagingHasHasMore", List.of()));
        assertEquals(YES, view.when().getOrDefault("readsHasMoreFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("alwaysMore", java.util.List.of()));
    }

    @Test
    void theItemsAreTheBodyOrAProperty() {
        assertEquals(YES, view.unless().getOrDefault("pagingItemsFromBody", List.of()));
        paging("itemsFromBody");
        assertEquals(YES, view.when().getOrDefault("pagingItemsFromBody", List.of()));
    }

    @Test
    void aStringCursorIsCloned() {
        assertEquals(NO, view.when().getOrDefault("clonedCursor", java.util.List.of()));
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("cursorIsString", true)));
        assertEquals(YES, view.when().getOrDefault("clonedCursor", java.util.List.of()));
    }

    @Test
    void theCursorCloneSuffixIsSetOnlyForAStringCursor() {
        assertEquals("", view.cursorCloneSuffix());
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("cursorIsString", true)));
        assertEquals(".clone()", view.cursorCloneSuffix());
    }

    @Test
    void thePaginatorPageKeyIsTheUnitTypeForAUrlPageOrTheCursorType() {
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("paginatorCursor", "String")));
        assertEquals("String", view.paginatorPageKey());
        paging("isUrlPaged");
        assertEquals("()", view.paginatorPageKey());
    }

    @Test
    void thePaginatorConstructorNamesTheFactoryOfThePagingStyle() {
        assertEquals("of_cursor", view.paginatorConstructor());
        paging("isOffset");
        assertEquals("of_offset", view.paginatorConstructor());
        paging("isPage");
        assertEquals("of_page", view.paginatorConstructor());
        paging("isLink");
        assertEquals("of_link", view.paginatorConstructor());
        paging("isBody");
        assertEquals("of_next_url", view.paginatorConstructor());
    }

    @Test
    void aFakePaginatorIsBuiltWithTheCursorFactoryOrTheLinkFactory() {
        assertEquals("of_cursor(None, ", view.fakePaginatorHead());
        assertEquals("|_| Vec::new(), |_| None, |_| false, String::new()", view.fakePaginatorTail());
        paging("isUrlPaged");
        assertEquals("of_link(String::new(), ", view.fakePaginatorHead());
        assertEquals("|_| Vec::new(), String::new()", view.fakePaginatorTail());
    }

    @Test
    void theSourceArgumentIsTheStreamedBodyOrNone() {
        assertEquals("None", view.sourceArgument());
        decisions.put("uploadsBodySource", true);
        assertEquals("request_source", view.sourceArgument());
    }

    @Test
    void theUntypedStreamFlagIsTrueUnlessTheItemsAreTyped() {
        assertEquals("true", view.untypedStreamFlag());
        decisions.put("streamTyped", true);
        assertEquals("false", view.untypedStreamFlag());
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
        assertEquals(YES, view.unless().getOrDefault("opHasScopeSummary", List.of()));
        decisions.put("hasScopeSummary", true);
        assertEquals(NO, view.unless().getOrDefault("opHasScopeSummary", List.of()));
    }

    @Test
    void onlyAModelBodyIsImportedByAnExample() {
        assertEquals(List.of(), view.sentModels());
        assertEquals(List.of(), view.opt().getOrDefault("declaredBodyModels", java.util.List.of()));
        final CodegenParameter body = parameter("body", true);
        op.bodyParam = body;
        assertEquals(List.of(), view.opt().getOrDefault("declaredBodyModels", java.util.List.of()));
        body.isModel = true;
        assertEquals(List.of(body), view.sentModels());
        assertEquals(List.of(body), view.opt().getOrDefault("declaredBodyModels", java.util.List.of()));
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
        assertEquals(YES, view.when().getOrDefault("untypedResult", java.util.List.of()));
        op.returnType = "Pet";
        assertEquals(YES, view.when().getOrDefault("typedResult", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("untypedResult", java.util.List.of()));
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
