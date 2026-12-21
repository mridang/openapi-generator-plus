package io.github.mridang.codegen.generators.php;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

@SuppressWarnings("NullAway")
class PhpSupportViewTest {

    private static final DocText TEXT = new DocText(PhpModelDescriptor.DESCRIPTOR);

    private static Map<String, Object> view(Object... entries) {
        Map<String, Object> data = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            data.put((String) entries[i], entries[i + 1]);
        }
        return PhpSupportView.of(data, TEXT, text -> "json:" + text);
    }

    private static Map<String, Object> withClient(String key, Object value) {
        Map<String, Object> data = new HashMap<>();
        data.put(key, value);
        return view("decided", DecidedClient.of(data));
    }

    private static int size(Map<String, Object> view, String key) {
        return ((List<?>) view.get(key)).size();
    }

    private static Map<?, ?> first(Map<?, ?> view, String key) {
        return (Map<?, ?>) ((List<?>) view.get(key)).get(0);
    }

    @Test
    void digestBlocksFollowTheDocument() {
        assertEquals(1, size(withClient("hasDigestAuth", true), "digests"));
        assertEquals(0, size(withClient("hasDigestAuth", false), "digests"));
    }

    @Test
    void theApiKeyRedirectTestNeedsAHeaderName() {
        assertEquals(1, size(withClient("hasApiKeyHeaderNames", true), "apiKeyRedirects"));
    }

    @Test
    void theDeviceTestsNeedTheFlow() {
        assertEquals(1, size(withClient("hasOAuth2DeviceAuthorization", true), "deviceAuthorizations"));
    }

    @Test
    void withoutAClientViewNoClientBlockIsPrinted() {
        assertEquals(0, size(view(), "digests"));
    }

    @Test
    void aSchemeThatIsDeclaredIsAListOfOne() {
        Map<String, Object> view = view("apiKeyScheme", Map.of("className", "KeyAuth"));
        assertEquals("KeyAuth", first(view, "apiKeySchemes").get("className"));
        assertEquals(0, size(view, "bearerSchemes"));
    }

    @Test
    void aSchemeSaysWhetherItHasScopes() {
        Map<String, Object> view = view("oauthPasswordScheme", Map.of("hasScopes", true),
                "oauthAuthCodeScheme", Map.of("hasScopes", false));
        assertEquals(List.of(true), first(view, "passwordSchemes").get("scoped"));
        assertEquals(List.of(), first(view, "authCodeSchemes").get("scoped"));
    }

    @Test
    void theMetadataTestListsTheSchemesThatDeclareAUrl() {
        Map<String, Object> view = view("oauth2MetadataUrlSchemes", List.of(Map.of("a", 1)));
        assertEquals(List.of(Map.of("a", 1)), first(view, "metadataTests").get("schemes"));
        assertEquals(0, size(view("oauth2MetadataUrlSchemes", List.of()), "metadataTests"));
    }

    @Test
    void theErrorSchemaTestUsesTheFirstSchema() {
        Map<String, Object> view = view("hasErrorSchemas", true,
                "errorSchemas", List.of(Map.of("className", "A"), Map.of("className", "B")));
        assertEquals(List.of(Map.of("className", "A")), view.get("firstErrorSchemas"));
        assertEquals(0, size(view(), "firstErrorSchemas"));
    }

    @Test
    void anExampleThatReturnsAValuePrintsIt() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "getPet";
        op.returnType = "Pet";
        Map<String, Object> view = view("hasExampleOperation", true, "exampleOperation", op,
                "exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        Map<?, ?> call = first(view, "exampleCalls");
        assertEquals("pets", call.get("group"));
        assertEquals("getPet", call.get("operationId"));
        assertEquals(List.of(true), call.get("results"));
        assertEquals(List.of(), call.get("voids"));
    }

    @Test
    void anExampleThatReturnsNothingIsOnlyCalled() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "ping";
        Map<String, Object> view = view("hasExampleOperation", true, "exampleOperation", op);
        assertEquals(List.of(true), first(view, "exampleCalls").get("voids"));
    }

    @Test
    void withoutAnExampleTheClientIsOnlyClosed() {
        assertEquals(1, size(view(), "noExampleCalls"));
        assertEquals(0, size(view(), "exampleCalls"));
    }

    @Test
    void theExamplesBlockFollowsTheOption() {
        assertEquals(1, size(view("generateExamples", true), "examples"));
    }

    @Test
    void theTestToolingFollowsTheOptions() {
        Map<String, Object> view = view("emitUnitTests", true, "generateTests", false);
        assertEquals(1, size(view, "unitTests"));
        assertEquals("", view.get("noUnitTestsList"));
        assertEquals(" []", view("emitUnitTests", false).get("noUnitTestsList"));
        assertEquals(0, size(view, "integrationTests"));
    }

    @Test
    void theDescriptionIsEscapedForJson() {
        assertEquals(List.of("json:A \"b\""), view("appDescription", "A \"b\"").get("descriptions"));
        assertEquals(1, size(view(), "defaultDescriptions"));
    }

    @Test
    void theRoundTripLeavesTuplesOut() {
        CodegenModel tuple = new CodegenModel();
        tuple.vendorExtensions.put("isTuple", true);
        CodegenModel pet = new CodegenModel();
        pet.classname = "Pet";
        Map<String, Object> view = view("roundTripModels",
                List.of(Map.of("model", tuple, "classname", "Pair"), Map.of("model", pet)));
        assertEquals(List.of("Pet"), view.get("roundTripClasses"));
    }

    @Test
    void aClientWithSchemeCredentialsFallsBackToTheFirstOne() {
        assertEquals("$authenticator ?? (array_values($schemeAuthenticators)[0] ?? null)",
                withClient("hasClientSchemes", true).get("hostAuthenticator"));
        assertEquals("$authenticator, ...array_values($schemeAuthenticators)",
                withClient("hasClientSchemes", true).get("credentialList"));
    }

    @Test
    void aClientWithoutSchemeCredentialsUsesOnlyTheAuthenticator() {
        assertEquals("$authenticator", view().get("hostAuthenticator"));
        assertEquals("$authenticator", view().get("credentialList"));
    }

    @Test
    void theClientTestsCallThroughTheFirstGroup() {
        Map<String, Object> view = view("apiInfo", Map.of("apis", List.of(
                Map.of("operations", Map.of("classname", "PetApi")),
                Map.of("operations", Map.of("classname", "StoreApi")))));
        assertEquals(List.of(Map.of("classname", "PetApi")), view.get("firstGroups"));
        assertEquals(0, size(view(), "firstGroups"));
    }

    @Test
    void theSchemeTestsUseTheFirstSchemeCredential() {
        Map<String, Object> view = view("hasSchemeCredentials", true,
                "schemeCredentials", List.of(Map.of("param", "a"), Map.of("param", "b")));
        assertEquals(List.of(Map.of("param", "a")), view.get("firstSchemeCredentials"));
        assertEquals(1, size(view, "wrapperTests"));
    }

    @Test
    void theValidatorKnowsWhetherAnyModelHasAChecK() {
        assertEquals(1, size(view(), "unconstrained"));
        assertEquals(1, size(view("hasConstraintModels", true), "constrained"));
    }

    private static Map<?, ?> server(Map<String, Object> config) {
        return first(view("serverConfigs", List.of(config)), "servers");
    }

    @Test
    void aBareServerHasNoDescriptionNameOrVariables() {
        Map<?, ?> server = server(Map.of("serverIndex", 0, "serverUrl", "https://a"));
        assertEquals("https://a", server.get("urlLiteral"));
        assertEquals("null", server.get("serverDescriptionLiteral"));
        assertEquals("null", server.get("serverNameLiteral"));
        assertEquals("[]", server.get("emptyVariables"));
    }

    @Test
    void aServerWithVariablesPrintsNoEmptyList() {
        Map<?, ?> server = server(
                Map.of("serverIndex", 0, "serverUrl", "https://a", "hasVariables", true));
        assertEquals("", server.get("emptyVariables"));
    }

    @Test
    void aDescribedNamedServerStatesBoth() {
        Map<?, ?> server = server(Map.of("serverDescription", "it's", "serverName", "prod"));
        assertEquals("'it\\'s'", server.get("serverDescriptionLiteral"));
        assertEquals(List.of("it's"), server.get("descriptionDocs"));
        assertEquals("'prod'", server.get("serverNameLiteral"));
    }

    @Test
    void aVariableListsItsAllowedValues() {
        Map<?, ?> server = server(Map.of("hasVariables", true, "serverVariables", List.of(
                Map.of("varName", "env", "varDefault", "a", "hasEnumValues", true,
                        "varEnumValues", List.of("a", "b"), "varDescription", "which"))));
        Map<?, ?> variable = first(first(server, "variableSets"), "variables");
        assertEquals("['a', 'b']", variable.get("enumValuesLiteral"));
        assertEquals("'which'", variable.get("descriptionLiteral"));
    }

    @Test
    void anOpenVariableHasNoAllowedValuesAndNoDescription() {
        Map<?, ?> server = server(Map.of("hasVariables", true, "serverVariables", List.of(
                Map.of("varName", "env", "varDefault", "a", "hasEnumValues", false))));
        Map<?, ?> variable = first(first(server, "variableSets"), "variables");
        assertEquals("[]", variable.get("enumValuesLiteral"));
        assertEquals("null", variable.get("descriptionLiteral"));
    }
}
