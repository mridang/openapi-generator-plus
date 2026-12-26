package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

class PythonOperationViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenOperation op = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();
    private final Map<String, Object> properties = new HashMap<>();

    private PythonOperationView view() {
        return new PythonOperationView(op, decorators, properties, text -> "l:" + text);
    }

    @Test
    void separatorsFollowEveryItemButTheLast() {
        assertEquals(
                List.of(Map.of("a", "x", "separator", ", "), Map.of("a", "y", "separator", "")),
                PythonOperationView.separated(List.of(Map.of("a", "x"), Map.of("a", "y")), ", "));
        assertEquals(List.of(), PythonOperationView.separated(null, ", "));
    }

    @Test
    void anOperationIsEitherStandardOrStreamOnly() {
        assertEquals(YES, view().when().getOrDefault("standard", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("streamOnly", java.util.List.of()));
        decorators.put("streamOnly", true);
        assertEquals(NO, view().when().getOrDefault("standard", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("streamOnly", java.util.List.of()));
    }

    @Test
    void onlyAStreamOperationBuildsItsRequestWithTheStreamSettings() {
        assertEquals(List.of(), view().streamOptionsParameters());
        assertEquals("call", view().buildRequestArguments());
        decorators.put("streamOnly", true);
        assertEquals(List.of("stream_options: Optional[StreamOptions] = None"), view().streamOptionsParameters());
        assertEquals("call, stream_options", view().buildRequestArguments());
    }

    @Test
    void theStreamFlagsChooseTheBlocksAndInvokers() {
        assertEquals("json_lines", view().streamInvoker());
        assertEquals("result", view().resultInvoker());
        assertEquals(YES, view().when().getOrDefault("decoded", java.util.List.of()));
        decorators.put("streamsSse", true);
        decorators.put("streamsBinary", true);
        assertEquals(YES, view().when().getOrDefault("sseFlag", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("jsonLinesFlag", java.util.List.of()));
        assertEquals("sse", view().streamInvoker());
        assertEquals("stream", view().resultInvoker());
        assertEquals(NO, view().when().getOrDefault("decoded", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("sseTerminatorsFlag", java.util.List.of()));
        properties.put("hasSseTerminator", true);
        assertEquals(YES, view().when().getOrDefault("sseTerminatorsFlag", java.util.List.of()));
    }

    @Test
    void aTypedStreamASeparatedStreamAndAPagedOperationOpenTheirOwnBlocks() {
        decorators.put("streamTyped", true);
        decorators.put("streamRecordSeparated", true);
        decorators.put("hasPagesMethod", true);
        assertEquals(YES, view().when().getOrDefault("streamTyped", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("recordSeparatedFlag", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("paginated", java.util.List.of()));
    }

    @Test
    void severalSuccessesAreDecodedUnlessTheResponseIsAStream() {
        decorators.put("hasMultiple2xx", true);
        assertEquals(YES, view().when().getOrDefault("multipleSuccessesFlag", java.util.List.of()));
        decorators.put("streamsBinary", true);
        assertEquals(NO, view().when().getOrDefault("multipleSuccessesFlag", java.util.List.of()));
    }

    @Test
    void successResponsesMatchARangeOrOneStatus() {
        decorators.put(
                "successResponses",
                List.of(Map.of("isRange", true), Map.of("isRange", false, "statusCode", "201")));
        assertEquals("200 <= status_code < 300", view().successResponses().get(0).get("statusTest"));
        assertEquals("status_code == 201", view().successResponses().get(1).get("statusTest"));
    }

    @Test
    void theWordsOfAStreamAndOfAnAnonymousCallAreDecided() {
        assertEquals("", view().sseText());
        assertEquals("", view().jsonLinesText());
        assertEquals("None", view().authenticatorArgument());
        op.vendorExtensions.put("hasMultipleConsumes", false);
        decorators.put("effectiveConsumes", "application/json");
        assertEquals("'application/json'", view().contentTypeArgument());
        decorators.put("streamsSse", true);
        decorators.put("streamsJsonLines", true);
        decorators.put("securityNone", true);
        assertEquals("JSON Lines items", view().jsonLinesText());
        assertEquals("server-sent events", view().sseText());
        assertEquals("NO_AUTH", view().authenticatorArgument());
        op.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals("content_type", view().contentTypeArgument());
    }

    @Test
    void aReturnTypeChoosesTheReturningBlocks() {
        assertEquals("None", view().returnTypeArgument());
        op.returnType = "Pet";
        assertEquals(YES, view().when().getOrDefault("returningFlag", java.util.List.of()));
        assertEquals("'Pet'", view().returnTypeArgument());
    }

    @Test
    void optionalDocumentationBlocks() {
        op.isDeprecated = true;
        decorators.put("hasScopeSummary", true);
        decorators.put("hasErrorSchemaResponses", true);
        decorators.put("hasExposedExtensions", true);
        decorators.put("hasOperationExamples", true);
        assertEquals(true, view().deprecations());
        assertEquals(YES, view().when().getOrDefault("scopeNotesFlag", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("typedErrors", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("extensionGaps", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("exampleGaps", java.util.List.of()));
        assertEquals(List.of(), view().notes());
        assertEquals(List.of(), view().responseSummaries());
    }

    @Test
    void theBodyIsAnOptionalBlockAndAnArgument() {
        assertEquals(List.of(), view().bodies());
        assertEquals(List.of("body = None"), view().bodyAssignmentLines());
        assertEquals(NO, view().rawBodyArgument());
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "pet";
        op.bodyParam.isBinary = true;
        assertEquals(List.of(op.bodyParam), view().bodies());
        assertEquals(List.of("body = pet"), view().bodyAssignmentLines());
        assertEquals(YES, view().rawBodyArgument());
        op.formParams.add(new CodegenParameter());
        assertEquals(List.of(), view().bodyAssignmentLines());
        assertEquals(YES, view().formBodyBlocks());
    }

    @Test
    void theRetryCountIsPassedOnlyWhenTheDocumentTurnsRetriesOff() {
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decorators::get));
        assertEquals(List.of(), view().maxRetriesArgument());
        op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals(List.of("0"), view().maxRetriesArgument());
    }

    @Test
    void theRawBodyArgumentIsPrintedOnlyForABinaryBody() {
        assertEquals(NO, view().rawBodyArgument());
        op.bodyParam = new CodegenParameter();
        op.bodyParam.isBinary = true;
        assertEquals(YES, view().rawBodyArgument());
    }

    @Test
    void theRequestContentTypeIsPrintedOnlyWithAChoice() {
        assertEquals(NO, view().contentTypeParameter());
        assertEquals(NO, view().requestContentTypeArgument());
        assertEquals(List.of(), view().contentTypeDocLines());
        op.vendorExtensions.put("hasMultipleConsumes", true);
        op.consumes = List.of(Map.of("mediaType", "a"), Map.of("mediaType", "b"));
        assertEquals(YES, view().contentTypeParameter());
        assertEquals(YES, view().requestContentTypeArgument());
        assertEquals(1, view().contentTypeDocLines().size());
        assertEquals(true, view().contentTypeDocLines().get(0).startsWith(":param request_content_type:"));
    }

    @Test
    void theServerArgumentIsPrintedOnlyWhenAServerIsSelected() {
        op.servers = List.of();
        assertEquals(NO, view().serverArgument());
        assertEquals(List.of(), view().serverDocLines());
        op.servers = List.of(new CodegenServer());
        assertEquals(YES, view().serverArgument());
        assertEquals(List.of(":param server: The server to send the request to, or None for the default."),
                view().serverDocLines());
    }

    @Test
    void theReturnDocTypeIsPrintedOnlyWhenThereIsAReturnType() {
        assertEquals(List.of(), view().returnDocTypes());
        op.returnType = "Pet";
        assertEquals(List.of("Pet"), view().returnDocTypes());
    }

    @Test
    void theDecodedReturnTypeIsPassedOnlyWhenTheBodyIsDecoded() {
        assertEquals(List.of("None"), view().decodedReturnTypeArgument());
        decorators.put("streamsBinary", true);
        assertEquals(List.of(), view().decodedReturnTypeArgument());
    }

    @Test
    void theSuccessDecodingIsPassedOnlyForSeveralSuccesses() {
        assertEquals(NO, view().decodeSuccessArgument());
        decorators.put("hasMultiple2xx", true);
        assertEquals(YES, view().decodeSuccessArgument());
    }

    @Test
    void theStreamItemAndSeparatorArgumentsFollowTheStreamFlags() {
        assertEquals(List.of(), view().streamItemArgument());
        assertEquals(NO, view().recordSeparatedArgument());
        decorators.put("streamTyped", true);
        decorators.put("streamItem", "Pet");
        decorators.put("streamRecordSeparated", true);
        assertEquals(List.of("Pet"), view().streamItemArgument());
        assertEquals(YES, view().recordSeparatedArgument());
    }

    @Test
    void theSseTerminatorIsPassedOnlyWhenTheStreamHasOne() {
        assertEquals(List.of(), view().sseTerminatorArgument());
        decorators.put("streamsSse", true);
        properties.put("hasSseTerminator", true);
        properties.put("sseTerminator", "data: end");
        assertEquals(List.of("data: end"), view().sseTerminatorArgument());
    }

    @Test
    void theTypedErrorImportFollowsTheErrorSchemas() {
        assertEquals(NO, view().typedErrorImport());
        decorators.put("hasErrorSchemaResponses", true);
        assertEquals(YES, view().typedErrorImport());
    }

    @Test
    void theScopeNoteIsOneLineOnlyWhenTheOperationHasScopes() {
        assertEquals(List.of(), view().scopeNoteLines());
        decorators.put("hasScopeSummary", true);
        decorators.put("scopesNote", "Needs read");
        assertEquals(List.of("Needs read"), view().scopeNoteLines());
    }

    @Test
    void theRequiredAndDefaultedOptionsAreTheSameBlocksAsBefore() {
        decorators.put("optionsClassName", "ListOptions");
        assertEquals(List.of("ListOptions"), view().pageOptionsDefault());
        assertEquals(NO, view().pageOptionsRequired());
        decorators.put("optionsParamRequired", true);
        assertEquals(YES, view().pageOptionsRequired());
        assertEquals(List.of(), view().pageOptionsDefault());
    }

    @Test
    void thePageLambdasNameTheirPropertyOnlyWhenPaged() {
        assertEquals(List.of(), view().pageHasMoreLambda());
        assertEquals(YES, view().absentHasMoreArgument());
        assertEquals(NO, view().itemsFromBodyArgument());
        decorators.put("pagination", Map.of("hasHasMore", true, "hasMorePropertyName", "more",
                "itemsPropertyName", "items"));
        assertEquals(List.of("lambda page: page.more,"), view().pageHasMoreLambda());
        assertEquals(NO, view().absentHasMoreArgument());
        assertEquals(List.of("lambda page: page.items,"), view().itemsFromPropertyLambda());
    }

    @Test
    void thePageItemsComeFromTheBodyOnlyWhenSaidSo() {
        decorators.put("pagination", Map.of("itemsFromBody", true));
        assertEquals(YES, view().itemsFromBodyArgument());
        assertEquals(List.of(), view().itemsFromPropertyLambda());
    }

    @Test
    void theExampleAndExtensionSpacingFollowTheirGaps() {
        assertEquals(NO, view().exampleSpacing());
        assertEquals(NO, view().extensionSpacing());
        decorators.put("hasOperationExamples", true);
        decorators.put("hasExposedExtensions", true);
        assertEquals(YES, view().exampleSpacing());
        assertEquals(YES, view().extensionSpacing());
    }

    @Test
    void externalDocumentationIsFoldedOntoOneLine() {
        assertEquals(List.of(), view().seeAlso());
        op.externalDocs = new ExternalDocumentation().description("more").url("https://x");
        assertEquals(List.of(Map.of("description", "l:more", "url", "https://x")), view().seeAlso());
    }

    @Test
    void serversAddTheSelector() {
        op.servers = List.of();
        assertEquals(NO, view().when().getOrDefault("serverSelected", java.util.List.of()));
        op.servers = List.of(new CodegenServer());
        assertEquals(YES, view().when().getOrDefault("serverSelected", java.util.List.of()));
    }

    @Test
    void cookiesAndFormFields() {
        assertEquals(NO, view().when().getOrDefault("getHasCookieParams", List.of()));
        assertEquals(NO, view().when().getOrDefault("getHasFormParams", List.of()));
        op.cookieParams.add(new CodegenParameter());
        op.formParams.add(new CodegenParameter());
        assertEquals(YES, view().when().getOrDefault("getHasCookieParams", List.of()));
        assertEquals(YES, view().when().getOrDefault("getHasFormParams", List.of()));
        assertEquals(YES, view().when().getOrDefault("getHasFormParams", List.of()));
    }

    @Test
    void mediaTypesAreListedWithSeparators() {
        op.produces = List.of(Map.of("mediaType", "a"), Map.of("mediaType", "b"));
        op.consumes = List.of(Map.of("mediaType", "c"));
        assertEquals(", ", view().produces().get(0).get("separator"));
        assertEquals("", view().consumes().get(0).get("separator"));
    }

    @Test
    void theContentTypeIsChosenOrFixed() {
        decorators.put("effectiveConsumes", "text/plain");
        assertEquals("'text/plain'", view().contentTypeArgument());
        op.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals(YES, view().when().getOrDefault("contentTypeChoice", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("exactMediaTypes", java.util.List.of()));
        decorators.put("hasMediaRangeConsumes", true);
        decorators.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/")));
        assertEquals(YES, view().when().getOrDefault("mediaRangesFlag", java.util.List.of()));
        assertEquals("image/", view().mediaRangePrefixes().get(0).get("prefix"));
    }

    @Test
    void theAuthenticatorIsOneOfFourForms() {
        assertEquals("None", view().authenticatorArgument());
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeLiteral", "a"), Map.of("schemeLiteral", "b")));
        assertEquals("self._scheme_authenticator(\"a\", \"b\")", view().authenticatorArgument());
        decorators.put("hasAllOfGroup", true);
        decorators.put(
                "securityAlternatives",
                List.of(Map.of("schemeIds", List.of(Map.of("schemeLiteral", "a"), Map.of("schemeLiteral", "b"))),
                        Map.of("schemeIds", List.of(Map.of("schemeLiteral", "c")))));
        assertEquals("self._requirement_authenticator((\"a\", \"b\",), (\"c\",))", view().authenticatorArgument());
        decorators.put("securityNone", true);
        assertEquals("NO_AUTH", view().authenticatorArgument());
    }

    @Test
    void theScopesAnOperationAsksForFollowTheSchemes() {
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeLiteral", "a")));
        decorators.put("scopedCalls", List.of(Map.of("schemes", List.of(
                Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w"))),
                Map.of("schemeLiteral", "b", "scopes", List.of())))));
        assertEquals("self._scheme_authenticator(\"a\", scopes={ \"a\": (\"r\",\"w\",), \"b\": (),  })",
                view().authenticatorArgument());
    }

    @Test
    void literalsOfTheOperationIdAndPath() {
        op.operationId = "get_pet";
        op.path = "/pets";
        final DecidedOperationView decided = new DecidedOperationView(op, decorators::get)
                .withLiteralSpelling(PythonModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("get_pet", decided.opIdLiteral());
        op.operationIdOriginal = "getPet";
        assertEquals("getPet", decided.opIdLiteral());
        assertEquals("/pets", decided.opUrlTemplate());
        op.path = "/a\tb\"c'd";
        assertEquals("/a\\tb\"c\\'d", decided.opUrlTemplate());
    }

    @Test
    void examplesSayWhetherTheyAreDescribed() {
        decorators.put("operationExamples", List.of(Map.of("hasDescription", true), Map.of()));
        assertEquals(YES, view().examples().get(0).get("pyDescribed"));
        assertEquals(NO, view().examples().get(1).get("pyDescribed"));
    }

    @Test
    void theOptionsAreRequiredOrDefaulted() {
        assertEquals(YES, view().when().getOrDefault("optionsDefaulted", java.util.List.of()));
        decorators.put("optionsParamRequired", true);
        assertEquals(YES, view().when().getOrDefault("optionsRequired", java.util.List.of()));
    }

    @Test
    void theHasMoreClauseNamesTheFlagOnlyWhenThePageHasOne() {
        assertEquals("", view().hasMoreClause());
        decorators.put("pagination", Map.of("hasHasMore", true, "hasMorePropertyName", "more"));
        assertEquals(" or when its ``more`` is false", view().hasMoreClause());
        decorators.put("pagination", Map.of("hasMorePropertyName", "more"));
        assertEquals("", view().hasMoreClause());
    }

    @Test
    void thePaginationKindChoosesTheBlocks() {
        assertEquals(YES, view().when().getOrDefault("valuePaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("noHasMore", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("itemsFromProperty", java.util.List.of()));
        decorators.put(
                "pagination",
                Map.of("isToken", true, "isId", true, "isOffset", true, "isPage", true, "isLink", true,
                        "isBody", true, "isUrlPaged", true, "hasHasMore", true, "itemsFromBody", true));
        assertEquals(YES, view().when().getOrDefault("tokenPaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("idPaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("offsetPaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("pagePaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("linkPaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("bodyPaged", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("urlPagedFlag", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("hasMore", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("itemsFromBody", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("valuePaged", java.util.List.of()));
    }

    @Test
    void anOrderedBodyHasItsPythonTable() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_PREFIX,
                List.of(Map.of("contentType", "text/plain", "headers", List.of(Map.of("name", "X-A", "value", "b")))));
        op.bodyParam = body;

        final Map<String, Object> row = view().orderedTable().get(0);

        assertEquals("parts", row.get("argName"));
        assertEquals("ValueSerializer.part_encoding('text/plain', [('X-A', 'b')])", row.get("prefixText"));
        assertEquals("None", row.get("itemText"));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = PythonOperationView.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(
                expression.startsWith("ValueSerializer.nested_encoding({'b': "), expression);
        org.junit.jupiter.api.Assertions.assertEquals("None", PythonOperationView.nestedExpression(null));
    }

    @Test
    void anExampleIsWrittenAsLinesOfTheDocstring() {
        decorators.put("operationExamples", List.of(
                Map.of("heading", "Request body", "summary", "A \\N path", "value", "C:\\Users\\me\\"),
                Map.of("heading", "Response 200", "summary", "x\"\"\"y", "value", "\"\"\"")));
        assertEquals("Request body example: A \\\\N path", view().examples().get(0).get("headingLine"));
        assertEquals("# >>> C:\\\\Users\\\\me\\\\", view().examples().get(0).get("valueLine"));
        assertEquals("Response 200 example: x\\\"\\\"\\\"y", view().examples().get(1).get("headingLine"));
        assertEquals("# >>> \\\"\\\"\\\"", view().examples().get(1).get("valueLine"));
    }

    @Test
    void anExposedExtensionIsOneLineOfTheDocstring() {
        assertEquals(List.of(), view().extensionLines());
        decorators.put("exposedExtensions", List.of(Map.of("name", "x-path", "value", "C:\\Users \"\"\"")));
        assertEquals(List.of("Extension x-path: C:\\\\Users \\\"\\\"\\\""), view().extensionLines());
    }

    @Test
    void theDictConversionsAreTheLinesTheOperationWasGiven() {
        assertEquals(List.of(), view().dictConversions());

        op.vendorExtensions.put("dictConversions", List.of("pet = as_model(Pet, pet)"));

        assertEquals(List.of("pet = as_model(Pet, pet)"), view().dictConversions());
    }
}
