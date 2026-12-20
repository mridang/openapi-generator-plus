package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        return new PythonOperationView(op, decorators, properties, text -> "'" + text + "'", text -> "l:" + text);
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
        assertEquals(YES, view().standard());
        assertEquals(NO, view().streamOnly());
        decorators.put("streamOnly", true);
        assertEquals(NO, view().standard());
        assertEquals(YES, view().streamOnly());
    }

    @Test
    void theStreamFlagsChooseTheBlocksAndInvokers() {
        assertEquals("json_lines", view().streamInvoker());
        assertEquals("result", view().resultInvoker());
        assertEquals(YES, view().decoded());
        decorators.put("streamsSse", true);
        decorators.put("streamsBinary", true);
        assertEquals(YES, view().sse());
        assertEquals(NO, view().jsonLines());
        assertEquals("sse", view().streamInvoker());
        assertEquals("stream", view().resultInvoker());
        assertEquals(NO, view().decoded());
        assertEquals(NO, view().sseTerminators());
        properties.put("hasSseTerminator", true);
        assertEquals(YES, view().sseTerminators());
    }

    @Test
    void typedAndSeparatedStreams() {
        decorators.put("streamTyped", true);
        decorators.put("streamRecordSeparated", true);
        decorators.put("hasPagesMethod", true);
        assertEquals(YES, view().streamTyped());
        assertEquals(YES, view().recordSeparated());
        assertEquals(YES, view().paginated());
    }

    @Test
    void severalSuccessesAreDecodedUnlessTheResponseIsAStream() {
        decorators.put("hasMultiple2xx", true);
        assertEquals(YES, view().multipleSuccesses());
        decorators.put("streamsBinary", true);
        assertEquals(NO, view().multipleSuccesses());
    }

    @Test
    void successResponsesMatchARangeOrOneStatus() {
        decorators.put("successResponses", List.of(Map.of("isRange", true), Map.of("isRange", false)));
        assertEquals(YES, view().successResponses().get(0).get("pyRanges"));
        assertEquals(NO, view().successResponses().get(0).get("pyExacts"));
        assertEquals(YES, view().successResponses().get(1).get("pyExacts"));
    }

    @Test
    void aReturnTypeChoosesTheReturningBlocks() {
        assertEquals(YES, view().returningNothing());
        op.returnType = "Pet";
        assertEquals(YES, view().returning());
        assertEquals(NO, view().returningNothing());
    }

    @Test
    void optionalDocumentationBlocks() {
        op.isDeprecated = true;
        decorators.put("hasScopeSummary", true);
        decorators.put("hasErrorSchemaResponses", true);
        decorators.put("hasExposedExtensions", true);
        decorators.put("hasOperationExamples", true);
        assertEquals(YES, view().deprecations());
        assertEquals(YES, view().scopeNotes());
        assertEquals(YES, view().typedErrors());
        assertEquals(YES, view().extensionGaps());
        assertEquals(YES, view().exampleGaps());
        assertEquals(List.of(), view().notes());
        assertEquals(List.of(), view().responseSummaries());
    }

    @Test
    void theBodyIsAnOptionalBlockAndAnArgument() {
        assertEquals(List.of(), view().bodies());
        assertEquals(List.of(true), view().noBody());
        assertEquals(List.of(), view().bodyNames());
        assertEquals(NO, view().rawBodies());
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "pet";
        op.bodyParam.isBinary = true;
        assertEquals(List.of(op.bodyParam), view().bodies());
        assertEquals(List.of("pet"), view().bodyNames());
        assertEquals(List.of(), view().noBody());
        assertEquals(YES, view().rawBodies());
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
        assertEquals(NO, view().serverSelected());
        op.servers = List.of(new CodegenServer());
        assertEquals(YES, view().serverSelected());
    }

    @Test
    void cookiesAndFormFields() {
        assertEquals(NO, view().when().getOrDefault("getHasCookieParams", List.of()));
        assertEquals(YES, view().unless().getOrDefault("getHasFormParams", List.of()));
        op.cookieParams.add(new CodegenParameter());
        op.formParams.add(new CodegenParameter());
        assertEquals(YES, view().when().getOrDefault("getHasCookieParams", List.of()));
        assertEquals(YES, view().when().getOrDefault("getHasFormParams", List.of()));
        assertEquals(NO, view().unless().getOrDefault("getHasFormParams", List.of()));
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
        assertEquals(YES, view().fixedContentType());
        op.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals(YES, view().contentTypeChoice());
        assertEquals(YES, view().exactMediaTypes());
        decorators.put("hasMediaRangeConsumes", true);
        decorators.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/")));
        assertEquals(YES, view().mediaRanges());
        assertEquals("image/", view().mediaRangePrefixes().get(0).get("prefix"));
    }

    @Test
    void theAuthenticatorIsOneOfFourForms() {
        assertEquals(YES, view().unnamedSchemes());
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeLiteral", "a")));
        assertEquals(YES, view().singleSchemes());
        assertEquals("a", view().schemeOrder().get(0).get("schemeLiteral"));
        decorators.put("hasAllOfGroup", true);
        decorators.put(
                "securityAlternatives",
                List.of(Map.of("schemeIds", List.of(Map.of("schemeLiteral", "a"), Map.of("schemeLiteral", "b")))));
        assertEquals(YES, view().combinedSchemes());
        assertEquals(
                List.of(Map.of("schemeLiteral", "a", "separator", " "), Map.of("schemeLiteral", "b", "separator", "")),
                view().securityAlternatives().get(0).get("schemeIds"));
        decorators.put("securityNone", true);
        assertEquals(YES, view().anonymous());
        assertEquals(NO, view().combinedSchemes());
        assertEquals(NO, view().singleSchemes());
        assertEquals(NO, view().unnamedSchemes());
    }

    @Test
    void literalsOfTheOperationIdAndPath() {
        op.operationId = "get_pet";
        op.path = "/pets";
        assertEquals("'get_pet'", view().operationIdLiteral());
        op.operationIdOriginal = "getPet";
        assertEquals("'getPet'", view().operationIdLiteral());
        assertEquals("'/pets'", view().pathLiteral());
    }

    @Test
    void examplesSayWhetherTheyAreDescribed() {
        decorators.put("operationExamples", List.of(Map.of("hasDescription", true), Map.of()));
        assertEquals(YES, view().examples().get(0).get("pyDescribed"));
        assertEquals(NO, view().examples().get(1).get("pyDescribed"));
    }

    @Test
    void theOptionsAreRequiredOrDefaulted() {
        assertEquals(YES, view().optionsDefaulted());
        decorators.put("optionsParamRequired", true);
        assertEquals(YES, view().optionsRequired());
    }

    @Test
    void thePaginationKindChoosesTheBlocks() {
        assertEquals(YES, view().valuePaged());
        assertEquals(YES, view().noHasMore());
        assertEquals(YES, view().itemsFromProperty());
        decorators.put(
                "pagination",
                Map.of("isToken", true, "isId", true, "isOffset", true, "isPage", true, "isLink", true,
                        "isBody", true, "isUrlPaged", true, "hasHasMore", true, "itemsFromBody", true));
        assertEquals(YES, view().tokenPaged());
        assertEquals(YES, view().idPaged());
        assertEquals(YES, view().offsetPaged());
        assertEquals(YES, view().pagePaged());
        assertEquals(YES, view().linkPaged());
        assertEquals(YES, view().bodyPaged());
        assertEquals(YES, view().urlPaged());
        assertEquals(YES, view().hasMore());
        assertEquals(YES, view().itemsFromBody());
        assertEquals(NO, view().valuePaged());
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
}
