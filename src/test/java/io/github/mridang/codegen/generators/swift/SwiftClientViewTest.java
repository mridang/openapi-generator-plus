package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftClientViewTest {

    private final Map<String, Object> data = new HashMap<>();
    private final SwiftClientView view = new SwiftClientView(data, text -> "\"" + text + "\"", text -> "[" + text + "]", text -> text.replace('\n', ' '));

    @Test
    void theSchemeBlocksFollowTheirFlags() {
        data.put("hasDigestAuth", true);
    }

    @Test
    void theServersAreSeparatedByCommas() {
        data.put("serverConfigs", List.of(Map.of("serverIndex", 0), Map.of("serverIndex", 1)));
        assertEquals(", ", view.serverConfigs().get(0).get("separator"));
        assertEquals("", view.serverConfigs().get(1).get("separator"));
    }

    @Test
    void onlyTheFirstErrorSchemaIsExercised() {
        data.put("hasErrorSchemas", true);
        data.put("errorSchemas", List.of(
                Map.of("className", "A", "parentIsFamily", true, "sampleStatus", 422), Map.of("className", "B")));
        assertEquals(1, view.firstErrorSchemas().size());
        assertEquals("statusCode: 422, ", view.firstErrorSchemas().get(0).get("statusCodeArgument"));
        data.put("errorSchemas", List.of(Map.of("className", "B")));
        assertEquals("", view.firstErrorSchemas().get(0).get("statusCodeArgument"));
    }

    @Test
    void onlyTheFirstApiKeySchemeReadsTheEnvironment() {
        data.put("perSchemeAuthEntries", List.of(
                Map.of("isFirstApiKeyScheme", false), Map.of("isFirstApiKeyScheme", true, "className", "K")));
        assertEquals(List.of(Map.of("isFirstApiKeyScheme", true, "className", "K")), view.firstApiKeySchemes());
    }

    @Test
    void thePetGroupIsOptional() {
        assertEquals(List.of(), view.petGroups());
        data.put("petGroup", "pets");
        assertEquals(List.of("pets"), view.petGroups());
    }

    @Test
    void aServerWithoutVariablesPrintsAnEmptyDictionary() {
        data.put("serverConfigs", List.of(Map.of("serverUrl", "u", "serverDescription", "main")));
        final Map<String, Object> server = view.servers().get(0);
        assertEquals("[:]", server.get("emptyVariables"));
        assertEquals(List.of("[main]"), server.get("descriptions"));
        assertEquals("\"u\"", server.get("urlLiteral"));
    }

    @Test
    void noConstraintBlockIsPrintedWithoutConstrainedModels() {
        assertEquals(List.of(), view.constraints());
        data.put("hasConstraintModels", true);
        assertEquals(1, view.constraints().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aModelWithoutAnOwnCheckPrintsNoCheckTable() {
        data.put("hasConstraintModels", true);
        final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.classname = "Holder";
        model.vendorExtensions.put("constraintProps", List.of(Map.of("name", "items", "hasNestedItemsModel", true)));
        data.put("constraintModels", List.of(model));
        final List<Map<String, Object>> models =
                java.util.Objects.requireNonNull((List<Map<String, Object>>) view.constraints().get(0).get("models"));
        assertEquals(List.of(), models.get(0).get("checkTables"));
        final List<Map<String, Object>> validations =
                java.util.Objects.requireNonNull((List<Map<String, Object>>) models.get(0).get("validations"));
        assertEquals(
                List.of("try self.items.validateConstraints(path: ConstraintValidator.join(path, \"\"))"),
                validations.get(0).get("nestedLines"));
    }

    @Test
    void theUsageExampleCallsAnOperationWhenThereIsOne() {
        assertEquals(List.of("client.close()"), view.closeOnlyCallLines());
        final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
        operation.operationId = "ping";
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "health"));
        assertEquals("health", view.exampleCalls().get(0).get("property"));
        assertEquals(
                List.of(Map.of("resultCalls", List.of(), "discard", "",
                        "voidCallLines", List.of("try await client.health.ping()"))),
                view.exampleCalls().get(0).get("calls"));
        assertEquals(List.of(), view.closeOnlyCallLines());
    }

    @Test
    void theUsageExampleNamesTheOptionsStructOfItsOperation() {
        final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
        operation.operationId = "ping";
        operation.vendorExtensions.put("op", Map.of("optionsClassName", "PingOptions"));
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "health"));
        assertEquals("PingOptions", view.exampleCalls().get(0).get("optionsClass"));
    }

    @Test
    void theUsageExampleHasNoOptionsStructNameWhenTheOperationIsNotDecorated() {
        final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
        operation.operationId = "ping";
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "health"));
        assertEquals("", view.exampleCalls().get(0).get("optionsClass"));
    }

    @Test
    void schemesAreSplitByTheirKind() {
        data.put("perSchemeAuthEntries", List.of(
                Map.of("className", "A", "isBasicScheme", true),
                Map.of("className", "B", "isBearerScheme", true, "isFirstBearerScheme", true)));
        assertEquals("A", view.basicSchemes().get(0).get("className"));
        assertEquals("B", view.bearerSchemes().get(0).get("className"));
        assertEquals("B", view.firstBearerSchemes().get(0).get("className"));
    }

    @Test
    void aSectionIsPrintedWhenItsFactHolds() {
        assertEquals(List.of(), view.sections().get("hasBasicAuth"));
        data.put("hasBasicAuth", true);
        assertEquals(List.of(true), view.sections().get("hasBasicAuth"));
    }

    @Test
    void anEmptyLineOfMetadataIsNotPrinted() {
        data.put("authors", "");
        data.put("homepageUrl", "https://example.com");
        assertEquals(List.of(), view.text().get("authors"));
        assertEquals(List.of("https://example.com"), view.text().get("homepageUrl"));
    }

    @Test
    void aStreamingCallTakesTheStreamMethod() {
        final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
        operation.vendorExtensions.put("op", Map.of(
                "streamMethodName", "feedStream",
                "signatureArgsRequired", List.of(Map.of("paramName", "id"))));
        data.put("hasSseStreamOperation", true);
        data.put("sseStreamOperation", operation);
        data.put("sseStreamGroup", Map.of("clientPropertyName", "feeds"));
        assertEquals("feedStream", view.sseStreamCalls().get(0).get("method"));
        assertEquals(List.of(), view.jsonLinesStreamCalls());
        assertEquals(List.of(), view.binaryStreamCalls());
        assertEquals(List.of(), view.pagedCalls());
    }

    @Test
    void theFirstGroupIsTheFirstApi() {
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", "a"), Map.of("operations", "b"))));
        assertEquals(List.of("a", "b"), view.groups());
        assertEquals(List.of("a"), view.firstGroups());
    }

    @Test
    void aDocumentWithoutGroupsOrModelsHasNoExamples() {
        assertEquals(List.of(), view.firstOperations());
        assertEquals(List.of(), view.firstModels());
        assertEquals(List.of(), view.scopeRows());
    }

    @Test
    void aSchemeDescriptionIsOneLine() {
        data.put("securitySchemeDescriptions", List.of(Map.of("schemeId", "k", "description", "a\nb")));
        assertEquals("a b", view.schemeDescriptions().get(0).get("description"));
    }

    @Test
    void theFirstCredentialIsTheFirstScheme() {
        assertEquals(List.of(), view.firstClientSchemes());
        data.put("clientSchemes", List.of(Map.of("argName", "a"), Map.of("argName", "b")));
        assertEquals(List.of(Map.of("argName", "a")), view.firstClientSchemes());
        assertEquals(", ", view.clientSchemes().get(0).get("separator"));
    }

    @Test
    void aSchemeWrapperCarriesItsOptionalTests() {
        data.put("perSchemeAuthEntries", List.of(Map.of(
                "className", "K",
                "envVars", List.of("first", "second"),
                "hasEmptyVariableBhv", true,
                "emptyVariableBhv", "authscheme005")));
        final Map<String, Object> wrapper = view.schemeWrappers().get(0);
        assertEquals(List.of("first"), wrapper.get("firstEnvVars"));
        assertEquals(List.of("authscheme005"), wrapper.get("emptyVariableTests"));
        assertEquals(List.of(), wrapper.get("metadataUrlTests"));
    }

    @Test
    void aClientWithManyGroupsSpreadsThemOverFurtherProtocols() {
        data.put("clientInterfaceName", "ClientProtocol");
        final List<Map<String, Object>> apis = new java.util.ArrayList<>();
        for (int i = 0; i < SwiftClientView.PROTOCOL_MAX_GROUPS * 2 + 1; i++) {
            apis.add(Map.of("operations", Map.of("classname", "G" + i)));
        }
        data.put("apiInfo", Map.of("apis", apis));
        final List<Map<String, Object>> parts = view.protocolParts();
        assertEquals(3, parts.size());
        assertEquals("ClientProtocol", parts.get(0).get("protocolName"));
        assertEquals("ClientProtocol2", parts.get(1).get("protocolName"));
        assertEquals("ClientProtocol3", parts.get(2).get("protocolName"));
        assertEquals(List.of(true), parts.get(0).get("first"));
        assertEquals(List.of(true), parts.get(1).get("later"));
        assertEquals(1, ((List<?>) java.util.Objects.requireNonNull(parts.get(2).get("groups"))).size());
        assertEquals("ClientProtocol, ClientProtocol2, ClientProtocol3", view.protocolNames());
    }

    @Test
    void aClientWithNoGroupsStillHasItsProtocol() {
        data.put("clientInterfaceName", "ClientProtocol");
        assertEquals("ClientProtocol", view.protocolNames());
    }
}
