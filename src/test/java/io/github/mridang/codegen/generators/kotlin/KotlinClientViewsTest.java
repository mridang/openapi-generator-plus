package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;

class KotlinClientViewsTest {

    private static Map<String, Object> view(Map<String, Object> data) {
        return KotlinClientViews.of(data, text -> "line:" + text);
    }

    private static Object first(Object list) {
        return Objects.requireNonNull(((List<?>) list).get(0));
    }

    @Test
    void aFlagThatIsSetIsOneBlockAndOneThatIsNotIsNone() {
        final Map<String, Object> out = view(Map.of("hasDigestAuth", true, "hasBasicAuth", false));
        assertEquals(List.of(true), out.get("hasDigestAuth"));
        assertEquals(List.of(), out.get("hasBasicAuth"));
        assertEquals(List.of(), out.get("hasApiKeyAuth"));
    }

    @Test
    void theLicenseCarriesItsUrlOnlyWhenThereIsOne() {
        assertEquals(List.of(), view(Map.of()).get("licenses"));
        assertEquals(
                List.of(Map.of("name", "MIT", "urls", List.of())), view(Map.of("licenseName", "MIT")).get("licenses"));
        assertEquals(
                List.of(Map.of("name", "MIT", "urls", List.of("https://x"))),
                view(Map.of("licenseName", "MIT", "licenseUrl", "https://x")).get("licenses"));
    }

    @Test
    void authorsAreSeparatedAfterTheFirst() {
        final Map<String, Object> out = view(Map.of(
                "hasAuthors", true, "authorList", List.of(Map.of("name", "Ada"), Map.of("name", "Grace"))));
        final Map<?, ?> authors = (Map<?, ?>) first(Objects.requireNonNull(out.get("authors")));
        final List<?> names = (List<?>) Objects.requireNonNull(authors.get("names"));
        assertEquals("", ((Map<?, ?>) names.get(0)).get("separator"));
        assertEquals(", ", ((Map<?, ?>) names.get(1)).get("separator"));
        assertEquals(List.of(), view(Map.of("hasAuthors", false)).get("authors"));
    }

    @Test
    void theLicenseLineDependsOnWhetherTheLicenseIsSpdx() {
        assertEquals("// SPDX-License-Identifier: MIT",
                view(Map.of("licenseIsSpdx", true, "licenseIdLine", "MIT")).get("licenseComment"));
        assertEquals("// License: Own terms", view(Map.of("licenseIdLine", "Own terms")).get("licenseComment"));
    }

    @Test
    void theContactIsWrittenAsAKotlinString() {
        final Map<String, Object> out = view(Map.of("infoContactName", "The \"team\""));
        assertEquals(
                List.of(Map.of("name", "The \\\"team\\\"", "urls", List.of())), out.get("contacts"));
    }

    @Test
    void theSourceDirectoriesFollowTheTestsAndTheExamples() {
        assertEquals(List.of(), view(Map.of()).get("sourceDirectories"));
        assertEquals(
                List.of(Map.of("path", "src/examples/kotlin", "separator", "")),
                view(Map.of("generateExamples", true)).get("sourceDirectories"));
        assertEquals(
                3, ((List<?>) Objects.requireNonNull(view(Map.of("generateExamples", true, "generateTests", true))
                        .get("sourceDirectories"))).size());
    }

    @Test
    void theTestSourceLiteralsListTheExamplesOnlyWhenTheyAreGenerated() {
        assertEquals("\"\\\"src/test/kotlin\\\"\", \"\\\"src/spec/kotlin\\\"\"", view(Map.of()).get("testSourceLiterals"));
        assertEquals(
                "\"\\\"src/test/kotlin\\\"\", \"\\\"src/spec/kotlin\\\"\", \"\\\"src/examples/kotlin\\\"\"",
                view(Map.of("generateExamples", true)).get("testSourceLiterals"));
    }

    @Test
    void schemesAreSeparatedAndTheFirstIsAlsoOnItsOwn() {
        final Map<String, Object> out =
                view(Map.of("clientSchemes", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))));
        final List<?> schemes = (List<?>) Objects.requireNonNull(out.get("schemes"));
        assertEquals(",", ((Map<?, ?>) schemes.get(1)).get("separator"));
        assertEquals(List.of(schemes.get(0)), out.get("firstSchemes"));
    }

    @Test
    void schemeDescriptionsAreWrittenOnOneLine() {
        final Map<String, Object> out = view(Map.of(
                "hasSecuritySchemeDescriptions", true,
                "securitySchemeDescriptions", List.of(Map.of("schemeId", "a", "description", "d"))));
        assertEquals(
                List.of(Map.of("rows", List.of(Map.of("schemeId", "a", "text", "line:d")))),
                out.get("schemeDescriptions"));
    }

    @Test
    void schemeVariablesAppearOnlyWhenTheSchemesReadSome() {
        assertEquals(List.of(), view(Map.of()).get("schemeVariables"));
        assertEquals(
                List.of(Map.of("rows", List.of(Map.of("envName", "A")))),
                view(Map.of("hasSecuritySchemeEnvVars", true, "securitySchemeEnvVars", List.of(Map.of("envName", "A"))))
                        .get("schemeVariables"));
    }

    @Test
    void theFirstApiKeyHeaderKeepsItsDeclaredName() {
        final Map<String, Object> out = view(Map.of(
                "apiKeyHeaderNames",
                List.of(Map.of("nameLiteral", "X-Key", "nameLowerLiteral", "x-key"),
                        Map.of("nameLiteral", "B", "nameLowerLiteral", "b"))));
        assertEquals(List.of(Map.of("literal", "x-key", "nameLiteral", "X-Key")), out.get("firstApiKeyHeaders"));
    }

    @Test
    void onlyTheFirstErrorSchemaIsTested() {
        final Map<String, Object> out = view(Map.of(
                "hasErrorSchemas", true,
                "errorSchemas", List.of(Map.of("className", "A"), Map.of("className", "B"))));
        assertEquals(List.of(Map.of("className", "A")), out.get("firstErrorSchemas"));
    }

    @Test
    void aServerWithoutDescriptionNameOrVariablesTakesTheNullBlocks() {
        final Map<String, Object> row =
                KotlinClientViews.servers(List.of(Map.of("serverUrl", "https://x"))).get(0);
        assertEquals(List.of(), row.get("descriptions"));
        assertEquals("null", row.get("descriptionArgument"));
        assertEquals("null", row.get("nameArgument"));
        assertEquals(List.of(), row.get("variableMaps"));
        assertEquals("emptyMap()", row.get("emptyVariableMap"));
        assertEquals("", row.get("separator"));
    }

    @Test
    void aServerVariableWithADescriptionIsQuoted() {
        final Map<String, Object> row = KotlinClientViews.servers(List.of(
                        Map.of(
                                "serverUrl", "https://x",
                                "hasVariables", true,
                                "serverVariables", List.of(Map.of("varName", "v", "varDescription", "d"))),
                        Map.of("serverUrl", "https://y")))
                .get(0);
        assertEquals(",", row.get("separator"));
        final Map<?, ?> map = (Map<?, ?>) first(Objects.requireNonNull(row.get("variableMaps")));
        final Map<?, ?> variable = (Map<?, ?>) first(Objects.requireNonNull(map.get("variables")));
        assertEquals("\"d\"", variable.get("descriptionArgument"));
    }

    @Test
    void anOperationWithoutScopesSaysNone() {
        assertEquals("none", KotlinClientViews.scoped(new CodegenOperation()).get("scope"));
    }

    @Test
    void theInterfaceListsTheFunctionsOfAnOperation() {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "find";
        op.vendorExtensions.put("op", Map.of("httpInfoName", "findWithHttpInfo", "streamMethodName", "findStream"));
        final Map<?, ?> buffered = (Map<?, ?>) first(Objects.requireNonNull(
                KotlinClientViews.methods(Map.of(), List.of(op)).get("methods")));
        assertEquals(List.of("find", "findWithHttpInfo"), buffered.get("listedMethods"));
        op.vendorExtensions.put("decided", new DecidedOperationView(op, Map.of("streamOnly", true)::get));
        final Map<?, ?> streamed = (Map<?, ?>) first(Objects.requireNonNull(
                KotlinClientViews.methods(Map.of(), List.of(op)).get("methods")));
        assertEquals(List.of("findStream"), streamed.get("listedMethods"));
    }

    @Test
    void aCallImportsItsBodyOnlyWhenTheBodyIsAModel() {
        final CodegenOperation op = new CodegenOperation();
        assertEquals(List.of(), KotlinClientViews.call(op, null).get("bodyModels"));
        op.bodyParam = new CodegenParameter();
        op.bodyParam.isModel = true;
        op.bodyParam.dataType = "Pet";
        assertEquals(List.of("Pet"), KotlinClientViews.call(op, null).get("bodyModels"));
    }

    @Test
    void aCallPrintsItsResultOnlyWhenItReturnsOne() {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "ping";
        final Map<String, Object> group = Map.of("clientPropertyName", "health");
        assertEquals(List.of("runBlocking { client.health.ping() }"),
                KotlinClientViews.call(op, group).get("voidCallLines"));
        op.returnType = "Pet";
        assertEquals(List.of(), KotlinClientViews.call(op, group).get("voidCallLines"));
        assertEquals(List.of(true), KotlinClientViews.call(op, null).get("returning"));
    }

    @Test
    void aUrlPagedCallHasNoCursorType() {
        final CodegenOperation op = new CodegenOperation();
        op.vendorExtensions.put("op", Map.of("pagination", Map.of("isUrlPaged", true, "itemModel", "Pet")));
        final Map<String, Object> out = KotlinClientViews.call(op, Map.of("clientPropertyName", "pet"));
        assertEquals("Unit", out.get("pageKeyType"));
        assertEquals(List.of("Pet"), out.get("itemModels"));
        assertEquals("pet", out.get("property"));
    }

    @Test
    void thePageKeyTypeIsUnitForAUrlPagedCallAndTheCursorTypeOtherwise() {
        final CodegenOperation url = new CodegenOperation();
        url.vendorExtensions.put("op", Map.of("pagination", Map.of("isUrlPaged", true, "cursorType", "String")));
        assertEquals("Unit", KotlinClientViews.call(url, null).get("pageKeyType"));
        final CodegenOperation cursor = new CodegenOperation();
        cursor.vendorExtensions.put("op", Map.of("pagination", Map.of("isUrlPaged", false, "cursorType", "String")));
        assertEquals("String", KotlinClientViews.call(cursor, null).get("pageKeyType"));
        final CodegenOperation unpaged = new CodegenOperation();
        unpaged.vendorExtensions.put("op", Map.of("pagination", Map.of("isUrlPaged", false)));
        assertEquals("", KotlinClientViews.call(unpaged, null).get("pageKeyType"));
    }

    @Test
    void anExampleIsShownOnlyWhenThereIsAnExampleOperation() {
        final Map<String, Object> data = new HashMap<>();
        data.put("clientClassName", "Client");
        assertEquals(List.of("Client"), view(data).get("closedClientName"));
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", new CodegenOperation());
        assertEquals(1, ((List<?>) Objects.requireNonNull(view(data).get("examples"))).size());
    }

    @Test
    void theModelExampleCopiesTheFirstPropertyOfTheFirstModel() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        final ModelMap entry = new ModelMap();
        entry.setModel(model);
        assertEquals(List.of(), KotlinClientViews.modelCopies(List.of(entry)));
        model.vars.add(new CodegenProperty());
        assertEquals(1, KotlinClientViews.modelCopies(List.of(entry)).size());
        model.isEnum = true;
        assertEquals(List.of(), KotlinClientViews.modelCopies(List.of(entry)));
    }

    @Test
    void theSensitiveWordsBecomeOneOrChainOfContainsTests() {
        assertEquals("lower.contains(\"key\") || lower.contains(\"secret\") || lower.contains(\"token\")",
                KotlinClientViews.sensitiveWordTests(java.util.Set.of("token", "key", "secret")));
        assertEquals("", KotlinClientViews.sensitiveWordTests(java.util.Set.of()));
    }

    @Test
    void anOptionalTextIsWrittenAsAQuotedLiteralOnlyWhenItIsSet() {
        assertEquals("\"a\"", KotlinClientViews.quotedOrNull(true, "a"));
        assertEquals("null", KotlinClientViews.quotedOrNull(false, "a"));
    }

    @Test
    void aServerWithoutVariablesGetsAnEmptyMapLiteral() {
        final Map<String, Object> row = KotlinClientViews.servers(
                List.of(Map.of("serverUrl", "https://u", "hasVariables", false))).get(0);
        assertEquals("emptyMap()", row.get("emptyVariableMap"));
    }

    @Test
    void aServerWithVariablesGetsNoEmptyMapLiteral() {
        final Map<String, Object> row = KotlinClientViews.servers(
                List.of(Map.of("serverUrl", "https://u", "hasVariables", true, "serverVariables", List.of()))).get(0);
        assertEquals("", row.get("emptyVariableMap"));
    }

    @Test
    void aDescribedServerGetsItsDescriptionLiteral() {
        final Map<String, Object> row = KotlinClientViews.servers(
                List.of(Map.of("serverUrl", "https://u", "serverDescription", "d"))).get(0);
        assertEquals("\"d\"", row.get("descriptionArgument"));
    }

    @Test
    void anUndescribedServerGetsTheNullDescription() {
        final Map<String, Object> row = KotlinClientViews.servers(List.of(Map.of("serverUrl", "https://u"))).get(0);
        assertEquals("null", row.get("descriptionArgument"));
    }

    @Test
    void aNamedServerGetsItsNameLiteral() {
        final Map<String, Object> row = KotlinClientViews.servers(
                List.of(Map.of("serverUrl", "https://u", "serverName", "n"))).get(0);
        assertEquals("\"n\"", row.get("nameArgument"));
    }

    @Test
    void theDigestImportAndParagraphArePrintedOnlyWithADigestScheme() {
        final Map<String, Object> set = view(Map.of("hasDigestAuth", true, "invokerPackage", "pkg"));
        assertEquals(List.of("import pkg.auth.DigestAuthenticator"), set.get("digestAuthenticatorImportLines"));
        assertEquals(List.of("HTTP Digest schemes get a DigestAuthenticator built from a username and a password:"
                + " the first request goes without credentials, and the SDK answers the server's 401 challenge and"
                + " replays the request once. The Negotiate scheme is not supported, because it needs a native"
                + " Kerberos library."), set.get("digestParagraphs"));
        final Map<String, Object> unset = view(Map.of("invokerPackage", "pkg"));
        assertEquals(List.of(), unset.get("digestAuthenticatorImportLines"));
        assertEquals(List.of(), unset.get("digestParagraphs"));
    }

    @Test
    void theDeviceParagraphIsPrintedOnlyWithADeviceScheme() {
        assertEquals(List.of("The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator:"
                + " call requestDeviceAuthorization() to get the user code and verification URI to show to the user,"
                + " then pollForToken() to wait for the approval."),
                view(Map.of("hasOAuth2DeviceAuthorization", true)).get("deviceAuthorizationParagraphs"));
        assertEquals(List.of(), view(Map.of()).get("deviceAuthorizationParagraphs"));
    }

    @Test
    void theClientNameIsPrintedOnlyWhenNoExampleIsGenerated() {
        assertEquals(List.of("Client"), view(Map.of("clientClassName", "Client")).get("closedClientName"));
        assertEquals(List.of(), view(Map.of("hasExampleOperation", true, "clientClassName", "Client"))
                .get("closedClientName"));
    }

    @Test
    void anUnnamedServerGetsTheNullName() {
        final Map<String, Object> row = KotlinClientViews.servers(List.of(Map.of("serverUrl", "https://u"))).get(0);
        assertEquals("null", row.get("nameArgument"));
    }
}
