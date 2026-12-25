package io.github.mridang.codegen.generators.swift;

import org.openapitools.codegen.CodegenParameter;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class SwiftOperationViewTest {

    private final CodegenOperation operation = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();
    private final SwiftOperationView view;

    SwiftOperationViewTest() {
        operation.vendorExtensions.put("op", decorators);
        view = new SwiftOperationView(operation);
    }

    @Test
    void aValueIsTruthyWhenATemplateSectionWouldOpenOnIt() {
        assertFalse(OptionalBlock.isSet(null));
        assertFalse(OptionalBlock.isSet(false));
        assertFalse(OptionalBlock.isSet(""));
        assertFalse(OptionalBlock.isSet(List.of()));
        assertTrue(OptionalBlock.isSet(true));
        assertTrue(OptionalBlock.isSet("x"));
        assertTrue(OptionalBlock.isSet(List.of(1)));
    }

    @Test
    void aDeprecatedOperationHasOneDeprecation() {
        assertEquals(false, view.deprecations());
        operation.isDeprecated = true;
        assertEquals(true, view.deprecations());
    }

    @Test
    void anOperationIsEitherAStreamOrACall() {
        assertEquals(0, view.when().getOrDefault("streamOnly", List.of()).size());
        assertEquals(true, view.calls());
        decorators.put("streamOnly", true);
        assertEquals(1, view.when().getOrDefault("streamOnly", List.of()).size());
        assertEquals(false, view.calls());
    }

    @Test
    void thePagedMethodIsOneItemOnlyWhenThereIsOne() {
        assertEquals(0, view.when().getOrDefault("hasPagesMethod", List.of()).size());
        decorators.put("hasPagesMethod", true);
        assertEquals(1, view.when().getOrDefault("hasPagesMethod", List.of()).size());
    }

    @Test
    void theContentTypeChoiceIsOneItemOnlyWhenTheCallerChooses() {
        assertEquals(0, view.when().getOrDefault("hasMultipleConsumes", List.of()).size());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(1, view.when().getOrDefault("hasMultipleConsumes", List.of()).size());
    }

    @Test
    void theErrorHeadingIsOneItemOnlyWithErrorResponses() {
        assertEquals(0, view.when().getOrDefault("hasErrorResponses", List.of()).size());
        decorators.put("hasErrorResponses", true);
        assertEquals(1, view.when().getOrDefault("hasErrorResponses", List.of()).size());
    }

    @Test
    void theReturnTypeIsABlockThatIsEmptyForNoReturn() {
        assertEquals(List.of(), view.returns());
        operation.returnType = "";
        assertEquals(List.of(), view.returns());
        operation.returnType = "Pet";
        assertEquals(List.of("Pet"), view.returns());
    }

    @Test
    void everyRequiredArgumentButTheLastIsFollowedByAComma() {
        decorators.put("signatureArgsRequired", List.of(Map.of("paramName", "a"), Map.of("paramName", "b")));
        List<SwiftOperationView.Item> items = view.requiredSignature();
        assertEquals("a", items.get(0).get("paramName"));
        assertEquals(", ", items.get(0).get("separator"));
        assertEquals("", items.get(1).get("separator"));
    }

    @Test
    void theAuthArgumentIsTheSentinelOrAnAuthenticatorWithItsScopes() {
        assertEquals("nil", view.authText());
        decorators.put("securityNone", true);
        assertEquals("BaseApi.noAuthSentinel", view.authText());
        decorators.remove("securityNone");
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeId", "api_key")));
        assertEquals("schemeAuthenticator([\"api_key\"])", view.authText());
        decorators.put("scopedCalls", List.of(Map.of("schemes", List.of(Map.of(
                "schemeLiteral", "api_key", "separator", "",
                "scopes", List.of(Map.of("literal", "read", "separator", "")))))));
        assertEquals("schemeAuthenticator([\"api_key\"], scopes: [\"api_key\": [\"read\"]])", view.authText());
    }

    @Test
    void theContentTypeIsTheChosenOneOrTheFixedOne() {
        decorators.put("effectiveConsumes", "application/json");
        assertEquals("\"application/json\"", view.contentTypeArgument());
        decorators.put("hasMultipleConsumes", true);
        assertEquals("effectiveRequestContentType", view.contentTypeArgument());
    }

    @Test
    void theAuthenticatorFollowsTheSecurityDecision() {
        assertEquals(true, view.nilAuths());
        decorators.put("securityNone", true);
        assertEquals(true, view.noAuths());
        assertEquals(false, view.nilAuths());
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")));
        assertEquals(List.of("\"a\", \"b\""), view.schemeAuths());
        decorators.put("hasAllOfGroup", true);
        decorators.put("securityAlternatives", List.of(
                Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                Map.of("schemeIds", List.of(Map.of("schemeId", "c")))));
        assertEquals(List.of(), view.schemeAuths());
        assertEquals(
                List.of(Map.of("alternatives", List.of(
                        Map.of("ids", "\"a\", \"b\"", "separator", ", "),
                        Map.of("ids", "\"c\"", "separator", "")))),
                view.requirementAuths());
    }

    @Test
    void theRequestBodyIsOneOfFourForms() {
        assertEquals(1, view.when().getOrDefault("bodylessRequests", java.util.List.of()).size());
        operation.bodyParam = new org.openapitools.codegen.CodegenParameter();
        operation.bodyParam.paramName = "pet";
        assertEquals(List.of("pet"), view.bodyRequests());
        assertEquals(0, view.when().getOrDefault("bodylessRequests", java.util.List.of()).size());
        operation.formParams.add(new org.openapitools.codegen.CodegenParameter());
        assertEquals(1, view.when().getOrDefault("formRequests", java.util.List.of()).size());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(1, view.when().getOrDefault("formOrBinaryRequests", java.util.List.of()).size());
        assertEquals(0, view.when().getOrDefault("formRequests", java.util.List.of()).size());
    }

    @Test
    void aUrlPagedOperationRequestsThePageUrl() {
        assertEquals(1, view.when().getOrDefault("plainRequests", java.util.List.of()).size());
        assertEquals(0, view.when().getOrDefault("pageRequests", java.util.List.of()).size());
        decorators.put("pagination", Map.of("isUrlPaged", true));
        assertEquals(1, view.when().getOrDefault("pageRequests", java.util.List.of()).size());
        assertEquals(0, view.when().getOrDefault("plainRequests", java.util.List.of()).size());
    }

    @Test
    void thePathIsAVariableWhenItIsRewritten() {
        assertEquals("let", view.pathKeyword());
        operation.pathParams.add(new org.openapitools.codegen.CodegenParameter());
        assertEquals("var", view.pathKeyword());
    }

    @Test
    void onlyTheLastErrorSchemaHasNoComma() {
        decorators.put("errorSchemaResponses", List.of(
                Map.of("status", "400", "schemaClassName", "Bad", "isLast", false),
                Map.of("status", "404", "schemaClassName", "Missing", "isLast", true)));
        assertEquals(",", view.errorSchemas().get(0).get("lineSeparator"));
        assertEquals("", view.errorSchemas().get(1).get("lineSeparator"));
    }

    @Test
    void theSummaryAndNotesAreBlocksThatMayBeEmpty() {
        assertEquals(List.of(), view.summaries());
        assertEquals(List.of(), view.notes());
        operation.summary = "s";
        operation.notes = "n";
        assertEquals(List.of("s"), view.summaries());
        assertEquals(List.of("n"), view.notes());
    }

    @Test
    void onlyPathAndBodyArgumentsAreDocumentedByName() {
        org.openapitools.codegen.CodegenParameter path = new org.openapitools.codegen.CodegenParameter();
        path.paramName = "id";
        path.isPathParam = true;
        org.openapitools.codegen.CodegenParameter query = new org.openapitools.codegen.CodegenParameter();
        query.paramName = "q";
        operation.allParams.add(path);
        operation.allParams.add(query);
        assertEquals(1, view.argumentDocs().size());
        assertEquals("The id path parameter.", view.argumentDocs().get(0).get("doc"));
    }

    @Test
    void anUndescribedBodyIsDocumentedAsTheRequestBody() {
        org.openapitools.codegen.CodegenParameter body = new org.openapitools.codegen.CodegenParameter();
        body.paramName = "pet";
        body.isBodyParam = true;
        operation.allParams.add(body);
        assertEquals("The request body.", view.argumentDocs().get(0).get("doc"));
    }

    @Test
    void aRequestContentTypeIsAParameterOnlyWhenTheCallerChoosesIt() {
        assertEquals("", view.requestContentTypeParameter());
        assertEquals("", view.requestContentTypeArgument());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(", requestContentType: String? = nil", view.requestContentTypeParameter());
        assertEquals(", requestContentType: requestContentType", view.requestContentTypeArgument());
    }

    @Test
    void aProtocolRequirementCarriesTheContentTypeOnlyWhenTheCallerChoosesIt() {
        assertEquals("", view.requestContentTypeRequirement());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(", requestContentType: String?", view.requestContentTypeRequirement());
    }

    @Test
    void theExtensionPassesNilForTheContentTypeOnlyWhenTheCallerChoosesIt() {
        assertEquals("", view.requestContentTypeNil());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(", requestContentType: nil", view.requestContentTypeNil());
    }

    @Test
    void aReturnClauseNamesTheReturnTypeOnlyWhenThereIsOne() {
        assertEquals("", view.returnClause());
        operation.returnType = "Pet";
        assertEquals(" -> Pet", view.returnClause());
    }

    @Test
    void aVoidOperationHasNoReturnType() {
        assertEquals(true, view.voids());
        operation.returnType = "Pet";
        assertEquals(false, view.voids());
        assertEquals(List.of("Pet"), view.plainReturns());
        decorators.put("returnsTuple", true);
        assertEquals(List.of("Pet"), view.tupleReturns());
        assertEquals(List.of(), view.plainReturns());
    }

    @Test
    void theStreamDecoderFollowsTheItemType() {
        assertEquals(1, view.when().getOrDefault("untypedStreams", java.util.List.of()).size());
        decorators.put("streamTyped", true);
        decorators.put("streamItem", "Pair");
        assertEquals("Pair", view.typedStreams());
        decorators.put("streamsTuple", true);
        assertEquals("Pair", view.tupleStreams());
        assertNull(view.typedStreams());
    }

    @Test
    void theStreamDecoderIsTheClosureOfItsItemKind() {
        assertEquals("{ (text: String) -> String in text }", view.streamDecoder());
        decorators.put("streamTyped", true);
        decorators.put("streamItem", "Pair");
        assertEquals("{ try BaseApi.decodeStreamItem($0, as: Pair.self) }", view.streamDecoder());
        decorators.put("streamsTuple", true);
        assertEquals("{ try BaseApi.decodeStreamItem($0, as: PairTupleBox.self).value }", view.streamDecoder());
    }

    @Test
    void oneStyleOfPagingIsChosen() {
        decorators.put("pagination", Map.of("isToken", true, "itemsPropertyName", "items"));
        assertEquals(true, view.tokenPaging());
        assertEquals(false, view.idPaging());
        assertEquals(false, view.offsetPaging());
        assertEquals(false, view.numberPaging());
        assertEquals(false, view.linkPaging());
        assertEquals(false, view.bodyPaging());
        assertEquals(List.of("items"), view.propertyItems());
    }

    @Test
    void anOptionalOptionsArgumentIsDefaulted() {
        decorators.put("optionsClassName", "FooOptions");
        assertEquals("FooOptions", view.defaultedOptions());
        decorators.put("optionsParamRequired", true);
        assertNull(view.defaultedOptions());
        assertEquals(1, view.when().getOrDefault("optionsParamRequired", List.of()).size());
    }

    @Test
    void aSuccessResponseSaysWhetherItIsATuple() {
        decorators.put("successUnionType", "Pets");
        decorators.put("successResponses", List.of(Map.of("statusCode", "200", "returnType", "P", "swiftTuple", true)));
        assertEquals("PTupleBox", view.successResponses().get(0).get("decodedType"));
        assertEquals("?.value", view.successResponses().get(0).get("tupleValue"));
        assertEquals("{ $0.value }.map { Pets($0) }", view.successResponses().get(0).get("unionMap"));
    }

    @Test
    void aSuccessResponseThatIsNotATupleIsDecodedAsItsOwnType() {
        decorators.put("successUnionType", "Pets");
        decorators.put("successResponses", List.of(Map.of("statusCode", "200", "returnType", "P")));
        assertEquals("P", view.successResponses().get(0).get("decodedType"));
        assertEquals("", view.successResponses().get(0).get("tupleValue"));
        assertEquals("{ Pets($0) }", view.successResponses().get(0).get("unionMap"));
    }

    @Test
    void anOrderedBodyIsPassedAsItsSwiftOrderedParts() {
        final org.openapitools.codegen.CodegenParameter body = new org.openapitools.codegen.CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("contentType", "image/png", "headers", List.of(Map.of("name", "X-A", "value", "b"))));
        operation.bodyParam = body;

        assertEquals(List.of("ValueSerializer.orderedParts(parts, prefix: [], item: "
                + "ValueSerializer.PartEncoding(contentType: \"image/png\", headers: [(name: \"X-A\", value: \"b\")]))"),
                view.bodyRequests());
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsInitializer() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertEquals(
                "ValueSerializer.NestedEncoding(named: [\"b\": ValueSerializer.PartEncoding(contentType: \"text/plain\", "
                        + "headers: [])], prefix: [], item: nil)",
                SwiftOperationView.nestedExpression(java.util.Map.of("named", named)));
        org.junit.jupiter.api.Assertions.assertEquals("nil", SwiftOperationView.nestedExpression(null));
    }

    @Test
    void thePageOptionsOperandIsTheOptionsOrTheDefaultedOnes() {
        decorators.put("optionsParamRequired", true);
        assertEquals("(options)", view.pageOptionsOperand());
        decorators.put("optionsParamRequired", false);
        decorators.put("optionsClassName", "Opts");
        assertEquals("(options ?? Opts())", view.pageOptionsOperand());
    }

    @Test
    void thePageClauseNamesTheHasMoreFlagOnlyWhenThePageHasOne() {
        decorators.put("pagination", Map.of("isOffset", true, "hasMorePropertyName", "more"));
        assertEquals("", view.hasMoreClause());
        decorators.put("pagination", Map.of("isOffset", true, "hasHasMore", true, "hasMorePropertyName", "more"));
        assertEquals(" or when its `more` is false", view.hasMoreClause());
    }

    @Test
    void thePageItemsClosureReadsThePageOrItsItemsProperty() {
        decorators.put("pagination", Map.of("itemsPropertyName", "items"));
        assertEquals("{ $0.items }", view.pageItemsClosure());
        decorators.put("pagination", Map.of("itemsFromBody", true));
        assertEquals("{ $0 }", view.pageItemsClosure());
    }

    @Test
    void theRawBodyArgumentIsWrittenOnlyForABinaryBody() {
        assertEquals(List.of(), view.rawBodies());
        operation.bodyParam = new CodegenParameter();
        operation.bodyParam.isBinary = true;
        assertEquals(List.of(true), view.rawBodies());
    }

    @Test
    void theRetryCountIsTheOneOfTheOptionsUnlessTheDocumentTurnsRetriesOff() {
        decorators.put("hasOptionsObject", true);
        assertEquals("options?.maxRetries", view.optionsArguments().get(0).get("maxRetries"));
        operation.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals("0", view.optionsArguments().get(0).get("maxRetries"));
    }

    @Test
    void theRawQueryArgumentReadsThePageRequestOnlyWhenItIsOne() {
        decorators.put("hasOptionsObject", true);
        decorators.put("optionsParamRequired", true);
        assertEquals("options.rawQuery", view.optionsArguments().get(0).get("rawQuery"));
        decorators.put("pagination", Map.of("isUrlPaged", true));
        assertEquals("pageURL != nil ? nil : options.rawQuery", view.optionsArguments().get(0).get("rawQuery"));
    }

    @Test
    void theRequestUrlArgumentIsTheUrlOfThePageBeforeTheOneOfTheOptions() {
        decorators.put("hasOptionsObject", true);
        assertEquals("options?.requestUrl", view.optionsArguments().get(0).get("requestUrl"));
        assertEquals("", view.pageUrlParameter());
        assertEquals("", view.pageUrlArgument());
        decorators.put("pagination", Map.of("isUrlPaged", true));
        assertEquals("pageURL ?? options?.requestUrl", view.optionsArguments().get(0).get("requestUrl"));
        assertEquals(", pageURL: String? = nil", view.pageUrlParameter());
        assertEquals(", pageURL: pageURL", view.pageUrlArgument());
    }

    @Test
    void theMethodThatDescribesACallIsNamedAfterTheOperationOrItsStreamTwin() {
        operation.operationId = "getPet";
        assertEquals("getPetParams", view.paramsName());
        decorators.put("helperName", "GetPetStream");
        assertEquals("getPetStreamParams", view.paramsName());
    }

    @Test
    void theStreamSettingsArePassedOnlyByAnOperationThatOnlyStreams() {
        operation.vendorExtensions.put("decided", new io.github.mridang.codegen.generators.operation.DecidedOperationView(operation, decorators::get));
        assertEquals("", view.streamOptionsParameter() + view.streamOptionsRequirement()
                + view.streamOptionsNil() + view.streamOptionsArgument());
        decorators.put("streamOnly", true);
        assertEquals("streamOptions: StreamOptions? = nil", view.streamOptionsParameter());
        assertEquals("streamOptions: StreamOptions?", view.streamOptionsRequirement());
        assertEquals("streamOptions: nil", view.streamOptionsNil());
        assertEquals(", streamOptions: streamOptions", view.streamOptionsArgument());
    }
}
