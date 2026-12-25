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

    @Test
    void theDocumentCanFixTheRetriesOfACallAtNone() {
        final String settings = "options.map(|o| o.call_options()).unwrap_or_default()";
        assertEquals(settings, view.callSettings());
        op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals("crate::api::base_api::CallOptions { max_retries: Some(0), .." + settings + " }",
                view.callSettings());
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
        assertEquals(NO, view.when().getOrDefault("opStreamOnly", List.of()));
        decisions.put("streamOnly", true);
        assertEquals(YES, view.when().getOrDefault("opStreamOnly", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamOnly", List.of()));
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
        assertEquals(List.of(Map.of("paramName", "a", "descriptionDoc", "The a (required)")), view.parameterDocs());
    }

    @Test
    void theNamedExamplesCarryTheirParameter() {
        final CodegenParameter parameter = parameter("a", true);
        parameter.vendorExtensions.put("pluralExamples", List.of(Map.of("description", "first")));
        parameter.isPathParam = true;
        final CodegenParameter option = parameter("b", false);
        option.vendorExtensions.put("pluralExamples", List.of(Map.of("description", "on the options member")));
        op.allParams = List.of(parameter, option);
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
        assertEquals(NO, view.when().getOrDefault("opHasMediaRangeConsumes", List.of()));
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
        assertEquals(List.of("result?;"), view.returnsNothingLines());
        op.returnType = "Pet";
        assertEquals("Pet", view.returnTypeName());
        assertEquals(List.of(), view.returnsNothingLines());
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
        assertEquals(NO, view.when().getOrDefault("callNamesSchemes", List.of()));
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
        assertEquals(NO, view.when().getOrDefault("opRequiredMultipartBody", List.of()));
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
        assertEquals(NO, view.when().getOrDefault("opHasErrorSchemaResponses", List.of()));
        decisions.put("hasErrorSchemaResponses", true);
        assertEquals(YES, view.when().getOrDefault("opHasErrorSchemaResponses", List.of()));
    }

    @Test
    void theKindOfStream() {
        assertEquals(NO, view.when().getOrDefault("opStreamsBinary", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamsJsonLines", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamsSse", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamTyped", List.of()));
        assertEquals(NO, view.when().getOrDefault("opStreamTyped", List.of()));
        decisions.put("streamsBinary", true);
        decisions.put("streamsJsonLines", true);
        decisions.put("streamsSse", true);
        decisions.put("streamTyped", true);
        assertEquals(YES, view.when().getOrDefault("opStreamsBinary", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamsJsonLines", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamsSse", List.of()));
        assertEquals(YES, view.when().getOrDefault("opStreamTyped", List.of()));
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
    void aBytesArmDecodesTheBase64TextOfItsBody() {
        final var bytes = new io.github.mridang.codegen.generators.operation.SuccessResponses.Member("Vec<u8>",
                io.github.mridang.codegen.generators.model.TypeNode.Scalar.of(
                        io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BYTES,
                        io.github.mridang.codegen.generators.model.TypeNode.Wire.JSON_STRING), java.util.Set.of());
        op.vendorExtensions.put("op", Map.of("successResponses", List.of(
                Map.of("statusCode", "200", "returnType", "Vec<u8>", "member", bytes),
                Map.of("statusCode", "202", "returnType", "Receipt"))));
        assertEquals("deserialize_bytes", view.statusArms().get(0).get("deserializer"));
        assertEquals("deserialize::<Receipt>", view.statusArms().get(1).get("deserializer"));
    }

    @Test
    @SuppressWarnings("deprecation") // The method stays for its callers although no template reads it.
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
        assertEquals(NO, view.when().getOrDefault("pagingItemsFromBody", List.of()));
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
    void thePaginatorConstructorNamesTheLinkOrTheBodyPaging() {
        assertEquals("", view.paginatorConstructor());
        paging("isLink");
        assertEquals("of_link", view.paginatorConstructor());
        paging("isBody");
        assertEquals("of_next_url", view.paginatorConstructor());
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
        assertEquals(NO, view.when().getOrDefault("opHasScopeSummary", List.of()));
        decisions.put("hasScopeSummary", true);
        assertEquals(YES, view.when().getOrDefault("opHasScopeSummary", List.of()));
    }

    @Test
    void onlyAModelBodyIsImportedByAnExample() {
        assertEquals(List.of(), view.sentModels());
        assertEquals(List.of(), view.declaredBodyTypes());
        final CodegenParameter body = parameter("body", true);
        op.bodyParam = body;
        assertEquals(List.of(), view.declaredBodyTypes());
        body.isModel = true;
        body.dataType = "Pet";
        assertEquals(List.of(body), view.sentModels());
        assertEquals(List.of("Pet"), view.declaredBodyTypes());
    }

    @Test
    void theSlotsThatNeedAnImportNameTheirPath() {
        decisions.put("signatureArgs", List.of(
                Map.of("dataType", "PetServer", "decidedSlot", new DecidedArgumentSlot("server")),
                Map.of("dataType", "PetOptions", "decidedSlot", new DecidedArgumentSlot("options"))));
        assertEquals(List.of("api::PetServer", "api::options::PetOptions"), view.slotImports());
    }

    @Test
    void theExampleMatchesOnAValueOrTheUnit() {
        assertEquals(List.of("Ok(()) => println!(\"Done\"),"), view.doneArmLines());
        assertEquals(List.of(), view.foundArmLines());
        op.returnType = "Pet";
        assertEquals(List.of("Ok(value) => println!(\"Found: {value:?}\"),"), view.foundArmLines());
        assertEquals(List.of(), view.doneArmLines());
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

    @Test
    void theOperationDocLinesAreOnlyPrintedWhenSet() {
        assertEquals(List.of(), view.summaryLines());
        op.summary = "Lists";
        assertEquals(1, view.summaryLines().size());
        assertTrue(view.summaryLines().get(0).startsWith("/// "));
        assertEquals(List.of(), view.scopeNoteLines());
        decisions.put("hasScopeSummary", true);
        decisions.put("scopesNote", "Scope");
        assertEquals(1, view.scopeNoteLines().size());
        assertTrue(view.scopeNoteLines().get(0).startsWith("/// "));
        assertEquals(List.of(), view.operationExamplesSeparatorLines());
        decisions.put("hasOperationExamples", true);
        assertEquals(List.of("///"), view.operationExamplesSeparatorLines());
        assertEquals(List.of(), view.exposedExtensionsSeparatorLines());
        decisions.put("hasExposedExtensions", true);
        assertEquals(List.of("///"), view.exposedExtensionsSeparatorLines());
    }

    @Test
    void theDeprecationAttributesFollowTheOperation() {
        assertEquals(List.of(), view.deprecationLines());
        assertEquals(List.of(), view.allowDeprecatedLines());
        op.isDeprecated = true;
        assertEquals(List.of("#[deprecated(note = \"This operation is deprecated.\")]"), view.deprecationLines());
        assertEquals(List.of("#[allow(deprecated)]"), view.allowDeprecatedLines());
    }

    @Test
    void theContentTypeTextsFollowTheMediaTypes() {
        assertEquals(List.of("None,"), view.singleContentTypeNoneLines());
        assertEquals(List.of(), view.contentTypeParameterLines());
        assertEquals(List.of(), view.contentTypeArgumentLines());
        assertEquals(List.of(), view.contentTypeOwnedLines());
        assertEquals(List.of(), view.contentTypeCloneLines());
        assertEquals(List.of(), view.contentTypeDerefArgumentLines());
        decisions.put("hasMultipleConsumes", true);
        assertEquals(List.of(), view.singleContentTypeNoneLines());
        assertEquals(List.of("request_content_type: Option<&str>,"), view.contentTypeParameterLines());
        assertEquals(List.of("request_content_type,"), view.contentTypeArgumentLines());
        assertEquals(List.of("let request_content_type: Option<String> = request_content_type.map(str::to_string);"),
                view.contentTypeOwnedLines());
        assertEquals(List.of("let request_content_type = request_content_type.clone();"), view.contentTypeCloneLines());
        assertEquals(List.of("request_content_type.as_deref(),"), view.contentTypeDerefArgumentLines());
    }

    @Test
    @SuppressWarnings("deprecation") // The method stays for its callers although no template reads it.
    void theUrlPagedTextsFollowTheUrlPaging() {
        assertEquals(List.of(), view.urlPagedNoneLines());
        assertEquals(List.of(), view.pageUrlParameterLines());
        decisions.put("pagination", Map.of("isUrlPaged", true));
        assertEquals(List.of("None,"), view.urlPagedNoneLines());
        assertEquals(List.of("page_url: Option<&str>,"), view.pageUrlParameterLines());
    }

    @Test
    void theStreamSettingsAreWrittenForAStreamOnlyOperation() {
        assertEquals(List.of(), view.streamOptionsParameterLines());
        assertEquals(List.of(), view.streamOptionsForwardLines());
        assertEquals("None", view.streamOptionsArgument());
        decisions.put("streamOnly", true);
        assertEquals(List.of("stream_options: Option<&StreamOptions>,"), view.streamOptionsParameterLines());
        assertEquals(List.of("stream_options,"), view.streamOptionsForwardLines());
        assertEquals("stream_options", view.streamOptionsArgument());
    }

    @Test
    void theEmptyResultCallIsWrittenForAnOperationWithoutAValue() {
        assertEquals(List.of("self.base.invoke_api_for_empty_result(call.params()).await"), view.emptyResultCallLines());
        op.returnType = "Pet";
        assertEquals(List.of(), view.emptyResultCallLines());
    }

    @Test
    void thePlainResultCallIsWrittenForAnOperationWithAValue() {
        assertEquals(List.of(), view.plainResultCallLines());
        op.returnType = "Pet";
        assertEquals(List.of("self.base.invoke_api_for_result::<Pet>(call.params()).await"), view.plainResultCallLines());
    }

    @Test
    void thePagingDocLineIsWrittenForABodyPagedOperation() {
        assertEquals(List.of(), view.pagingBodyDocLines());
        assertEquals(List.of(), view.nextUrlClosureLines());
        decisions.put("pagination", Map.of("isBody", true));
        assertEquals(1, view.pagingBodyDocLines().size());
        assertEquals(1, view.nextUrlClosureLines().size());
    }

    @Test
    void thePagingClosuresFollowTheKindOfPaging() {
        assertEquals(List.of(), view.pagingTokenClosureLines());
        assertEquals(List.of(), view.pagingIdClosureLines());
        assertEquals(List.of(), view.pagingOffsetClosureLines());
        assertEquals(List.of(), view.pagingPageClosureLines());
        assertEquals(List.of(), view.moreClosureLines());
        assertEquals(1, view.alwaysMoreClosureLines().size());
        assertEquals(1, view.itemsFromPropertyClosureLines().size());
        assertEquals(List.of(), view.itemsFromBodyClosureLines());
        decisions.put("pagination", Map.of("isToken", true, "isId", true, "isOffset", true, "isPage", true));
        assertEquals(1, view.pagingTokenClosureLines().size());
        assertEquals(1, view.pagingIdClosureLines().size());
        assertEquals(1, view.pagingOffsetClosureLines().size());
        assertEquals(1, view.pagingPageClosureLines().size());
        assertEquals(1, view.alwaysMoreClosureLines().size());
    }

    @Test
    void theHasMoreClosureNeedsTheHasMoreFlag() {
        decisions.put("pagination", Map.of("hasHasMore", true));
        assertEquals(1, view.moreClosureLines().size());
        assertEquals(List.of(), view.alwaysMoreClosureLines());
    }

    @Test
    void theItemsOfAnOperationComeFromTheBodyOrAProperty() {
        decisions.put("pagination", Map.of("itemsFromBody", true));
        assertEquals(1, view.itemsFromBodyClosureLines().size());
        assertEquals(List.of(), view.itemsFromPropertyClosureLines());
    }

    @Test
    void theBufferedCallIsWrittenUnlessTheOperationIsStreamOnly() {
        assertTrue(view.bufferedCall());
        assertEquals(1, view.bufferedSignatureLines().size());
        decisions.put("streamOnly", true);
        assertEquals(false, view.bufferedCall());
        assertEquals(List.of(), view.bufferedSignatureLines());
    }

    @Test
    void theStreamOnlyMethodNameIsWrittenForAStreamOnlyOperation() {
        assertEquals(List.of(), view.streamOnlyMethodName());
        decisions.put("streamOnly", true);
        op.vendorExtensions.put("op", Map.of("streamMethodName", "stream_pets"));
        assertEquals(List.of("stream_pets"), view.streamOnlyMethodName());
    }

    @Test
    void theMediaRangeAndErrorSchemaLinesFollowTheOperation() {
        assertEquals(List.of("if !DECLARED_CONSUMES.contains(&request_content_type) {"), view.mediaRangeCheckLines());
        assertEquals(List.of("error_schemas: &[],"), view.emptyErrorSchemaLines());
        decisions.put("hasMediaRangeConsumes", true);
        decisions.put("hasErrorSchemaResponses", true);
        assertEquals(List.of(), view.mediaRangeCheckLines());
        assertEquals(List.of(), view.emptyErrorSchemaLines());
    }

    @Test
    @SuppressWarnings("deprecation") // The method stays for its callers although no template reads it.
    void theCredentialLinesFollowTheSecuritySchemes() {
        assertEquals(List.of("None,"), view.absentCredentialLines());
        assertEquals(List.of(), view.credentialLines());
        decisions.put("hasSecuritySchemes", true);
        assertEquals(List.of("credential.clone(),"), view.credentialLines());
        assertEquals(List.of(), view.absentCredentialLines());
    }

    @Test
    void theOptionalOptionsCheckIsWrittenUnlessTheBodyIsRequired() {
        assertEquals(List.of("if let Some(opts) = options {"), view.optionalOpenLines());
        assertEquals(List.of("}"), view.optionalCloseLines());
        decisions.put("requiredMultipartBody", true);
        assertEquals(List.of(), view.optionalOpenLines());
        assertEquals(List.of(), view.optionalCloseLines());
    }
}
