package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

@SuppressWarnings("NullAway")
class PythonSdkViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> data = new HashMap<>();
    private final PythonSdkView view = new PythonSdkView(data, text -> "'" + text + "'");

    @Test
    void nothingIsPrintedForAnEmptySdk() {
        assertEquals(NO, view.when().getOrDefault("oauth2PasswordOnly", java.util.List.of()));
        assertEquals("none declared in this spec", view.noApiKeyHeadersText());
    }

    @Test
    void eachFlagPrintsItsBlock() {
        for (final String key : List.of(
                "generateTests",
                "hasBasicAuth",
                "hasDigestAuth",
                "hasApiKeyAuth",
                "hasAnyOAuth2",
                "hasOAuth2ClientCredentials",
                "hasOAuth2Password",
                "hasOAuth2AuthorizationCode",
                "hasOAuth2Implicit",
                "hasOAuth2DeviceAuthorization",
                "hasOpenIdConnect",
                "hasApiKeyHeaderNames")) {
            data.put(key, true);
        }
        assertEquals("", view.noApiKeyHeadersText());
    }

    @Test
    void thePasswordGrantStandsAloneOnlyWithoutClientCredentials() {
        data.put("hasOAuth2Password", true);
        assertEquals(YES, view.when().getOrDefault("oauth2PasswordOnly", java.util.List.of()));
        data.put("hasOAuth2ClientCredentials", true);
        assertEquals(NO, view.when().getOrDefault("oauth2PasswordOnly", java.util.List.of()));
    }

    @Test
    void anExampleCallNamesItsOperationAndGroup() {
        assertEquals(List.of(), view.exampleOperations());
        assertEquals(List.of(), view.exampleGroups());
        final CodegenOperation operation = new CodegenOperation();
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        assertEquals(List.of(operation), view.exampleOperations());
        assertEquals(List.of(Map.of("clientPropertyName", "pets")), view.exampleGroups());
    }

    @Test
    void apiKeyHeaderNamesAreSeparated() {
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "A"), Map.of("name", "B")));
        assertEquals(", ", view.apiKeyHeaderNames().get(0).get("separator"));
        assertEquals("", view.apiKeyHeaderNames().get(1).get("separator"));
    }

    @Test
    void theFirstErrorSchema() {
        assertEquals(List.of(), view.firstErrorSchemas());
        data.put("errorSchemas", List.of("a", "b"));
        assertEquals(List.of(), view.firstErrorSchemas());
        data.put("hasErrorSchemas", true);
        assertEquals(List.of("a"), view.firstErrorSchemas());
    }

    @Test
    void theLicenseIsSpdxOrAFile() {
        assertEquals(YES, view.when().getOrDefault("fileLicense", java.util.List.of()));
        data.put("licenseIsSpdx", true);
        assertEquals(NO, view.when().getOrDefault("fileLicense", java.util.List.of()));
    }

    @Test
    void authorsAndProjectLinksAreOptional() {
        assertEquals(List.of(), view.repositoryUrls());
        assertEquals(List.of(), view.homepageUrls());
        assertEquals(List.of(), view.documentationUrls());
        assertEquals(List.of(), view.issueTrackerUrls());
        data.put("hasAuthors", true);
        data.put("hasProjectUrls", true);
        data.put("authorsList", List.of(Map.of("name", "A"), Map.of("name", "B")));
        data.put("repositoryUrl", "r");
        data.put("homepageUrl", "h");
        data.put("documentationUrl", "d");
        data.put("issueTrackerUrl", "i");
        assertEquals(", ", view.authorNames().get(0).get("separator"));
        assertEquals(List.of("r"), view.repositoryUrls());
        assertEquals(List.of("h"), view.homepageUrls());
        assertEquals(List.of("d"), view.documentationUrls());
        assertEquals(List.of("i"), view.issueTrackerUrls());
    }

    @Test
    void aServerWithoutOptionalValuesPrintsNone() {
        data.put("serverConfigs", List.of(Map.of("serverUrl", "https://x")));
        final Map<String, Object> server = view.servers().get(0);
        assertEquals("'https://x'", server.get("pyUrl"));
        assertEquals("None", server.get("pyDescriptionOrNone"));
        assertEquals("None", server.get("pyNameOrNone"));
        assertEquals(NO, server.get("pyDescribed"));
        assertEquals(NO, server.get("pyWithVariables"));
        assertEquals("variables={},", server.get("pyWithoutVariablesText"));
        assertEquals(List.of(), server.get("pyVariables"));
    }

    @Test
    void aServerWithOptionalValuesPrintsThem() {
        data.put("serverConfigs", List.of(Map.of("serverUrl", "https://x", "serverDescription", "d", "serverName", "n")));
        final Map<String, Object> server = view.servers().get(0);
        assertEquals("'d'", server.get("pyDescriptionOrNone"));
        assertEquals("'n'", server.get("pyNameOrNone"));
    }

    @Test
    void aServerVariableSpellsItsDefaultAndValues() {
        data.put("hasAnyServerVariables", true);
        data.put("serverConfigs", List.of(Map.of(
                "serverUrl", "https://{env}",
                "serverDescription", "main",
                "serverName", "main",
                "hasVariables", true,
                "serverVariables", List.of(Map.of(
                        "varDefault", "dev",
                        "varDescription", "the env",
                        "hasEnumValues", true,
                        "varEnumValues", List.of("dev", "prod"))))));
        final Map<String, Object> server = view.servers().get(0);
        assertEquals("'main'", server.get("pyNameOrNone"));
        assertEquals(YES, server.get("pyDescribed"));
        assertEquals(YES, server.get("pyWithVariables"));
        assertEquals("", server.get("pyWithoutVariablesText"));
        final Map<?, ?> variable = (Map<?, ?>) ((List<?>) server.get("pyVariables")).get(0);
        assertEquals("'dev'", variable.get("pyDefault"));
        assertEquals("'the env'", variable.get("pyDescriptionOrNone"));
        assertEquals(
                List.of(Map.of("literal", "'dev'", "separator", " "), Map.of("literal", "'prod'", "separator", "")),
                variable.get("pyEnumValues"));
    }

    @Test
    void aConstraintModelListsItsCheckedProperties() {
        final CodegenModel model = new CodegenModel();
        model.classFilename = "pet";
        model.classname = "Pet";
        model.vendorExtensions.put("constraintProps", List.of(Map.of(
                "name", "age", "checks", List.of(Map.of("message", "too old")), "hasNestedModel", true)));
        data.put("constraintModels", List.of(model));
        final Map<String, Object> row = view.constraintModels().get(0);
        assertEquals("Pet", row.get("classname"));
        final Map<?, ?> property = (Map<?, ?>) ((List<?>) row.get("pyProperties")).get(0);
        assertEquals("'age'", property.get("pyName"));
        assertEquals(YES, property.get("pyNested"));
        assertEquals(NO, property.get("pyNestedItems"));
        assertEquals("'too old'", ((Map<?, ?>) ((List<?>) property.get("pyChecks")).get(0)).get("pyMessage"));
    }

    @Test
    void aSchemeEntrySpellsItsKindAsBooleans() {
        data.put("perSchemeAuthEntries", List.of(Map.of(
                "isBearer", true, "envParams", List.of(Map.of("name", "a"), Map.of("name", "b")))));
        final Map<String, Object> row = view.schemeEntries().get(0);
        assertEquals("True", row.get("pyBearerText"));
        assertEquals("False", row.get("pyBasicText"));
        assertEquals("False", row.get("pyApiKeyText"));
        assertEquals(2, ((List<?>) row.get("pyEnvParams")).size());
    }

    @Test
    void theGroupsOfTheClientCarryTheirOperations() {
        assertEquals(List.of(), view.groups());
        assertEquals(List.of(), view.firstGroups());
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "list_pets";
        operation.vendorExtensions.put("op", Map.of("optionsCallSettingsOnly", true));
        data.put("apiInfo", Map.of("apis", List.of(
                Map.of("operations", Map.of("classname", "PetApi", "operation", List.of(operation))),
                Map.of("classname", "StoreApi"))));
        assertEquals(2, view.groups().size());
        assertEquals(1, view.firstGroups().size());
        final Map<String, Object> first = view.groups().get(0);
        assertEquals("PetApi", first.get("classname"));
        final Map<?, ?> call = (Map<?, ?>) ((List<?>) first.get("pyOperations")).get(0);
        assertEquals("list_pets", call.get("operationId"));
        assertEquals("True", call.get("pyCallSettingsOnlyText"));
        assertEquals(NO, call.get("pyStreamOnly"));
        assertEquals("", call.get("streamSuffix"));
        assertEquals(YES, call.get("pyNotStreamOnly"));
        assertEquals("none", call.get("scopeOrNone"));
        assertEquals(List.of(), view.groups().get(1).get("pyOperations"));
    }

    @Test
    void aStreamOnlyScopedOperationNamesItsStreamMethodAndItsScopes() {
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "watch_pets";
        final Map<String, Object> deco = new java.util.HashMap<>();
        deco.put("streamOnly", true);
        deco.put("hasScopeSummary", true);
        deco.put("scopeSummary", "read:pets");
        operation.vendorExtensions.put("op", deco);
        operation.vendorExtensions.put("decided",
                new io.github.mridang.codegen.generators.operation.DecidedOperationView(operation, deco::get));
        data.put("apiInfo", Map.of("apis", List.of(
                Map.of("operations", Map.of("classname", "PetApi", "operation", List.of(operation))))));
        final Map<?, ?> call = (Map<?, ?>) ((List<?>) view.groups().get(0).get("pyOperations")).get(0);
        assertEquals("False", call.get("pyCallSettingsOnlyText"));
        assertEquals(YES, call.get("pyStreamOnly"));
        assertEquals("_stream", call.get("streamSuffix"));
        assertEquals(NO, call.get("pyNotStreamOnly"));
        assertEquals("read:pets", call.get("scopeOrNone"));
    }

    @Test
    void theSchemeCredentialsAreListedWithTheirPosition() {
        assertEquals("", view.schemesNoteText());
        assertEquals("", view.schemesNoteRst());
        assertEquals(List.of(), view.firstSchemes());
        data.put("hasClientSchemes", true);
        data.put("clientSchemes", List.of(Map.of("paramName", "a"), Map.of("paramName", "b")));
        assertEquals(": `a`, `b`", view.schemesNoteText());
        assertEquals(" (``a``, ``b``)", view.schemesNoteRst());
        assertEquals(List.of(Map.of("paramName", "a")), view.firstSchemes());
    }

    @Test
    void signingAndTheRecursionLimitAreOptional() {
        assertEquals(List.of(), view.recursionLimits());
        data.put("hasHttpSignatureMethods", true);
        data.put("recursionLimit", 5000);
        assertEquals(List.of("5000"), view.recursionLimits());
    }

    @Test
    void theModelExportsAreSeparatedByLineBreaks() {
        final CodegenModel pet = new CodegenModel();
        pet.classname = "Pet";
        final CodegenModel pair = new CodegenModel();
        pair.classname = "Pair";
        pair.vendorExtensions.put("isTuple", true);
        data.put("models", List.of(Map.of("model", pet), Map.of("model", pair)));
        assertEquals(
                List.of(
                        Map.of("classname", "Pet", "pyMore", YES),
                        Map.of("classname", "Pair", "pyMore", NO)),
                view.modelExports());
        data.put("roundTripModels", data.get("models"));
        assertEquals(List.of("Pet"), view.roundTripNames());
    }

    @Test
    void theManifestServerAndTypecheckTextsFollowTheirFlags() {
        assertEquals("license = {file = \"LICENSE\"}", view.fileLicenseLine());
        assertEquals("", view.licenseLine());
        data.put("licenseIsSpdx", true);
        data.put("licenseId", "MIT");
        assertEquals("license = \"MIT\"", view.licenseLine());
        assertEquals("", view.fileLicenseLine());
        assertEquals("", view.serverVariableImport());
        data.put("hasAnyServerVariables", true);
        assertEquals(", ServerVariable", view.serverVariableImport());
        assertEquals("", view.typecheckTestsText());
        data.put("generateTests", true);
        assertEquals(" test/ $(if $(shell find spec -name '*.py' -print -quit 2>/dev/null),spec/)", view.typecheckTestsText());
        assertEquals(List.of(), view.httpSigningExports());
        data.put("hasHttpSignatureMethods", true);
        assertEquals(List.of(true), view.httpSigningExports());
    }

    @Test
    void theAuthImportLinesNamePackageOnlyWhenTheAuthIsDeclared() {
        data.put("packageName", "pkg");
        assertEquals(List.of(), view.httpSigningImportLines());
        assertEquals(List.of(), view.basicAuthImportLines());
        assertEquals(List.of(), view.digestAuthImportLines());
        assertEquals(List.of(), view.digestAuthenticatorImportLines());
        assertEquals(NO, view.basicAuthExportLines());
        assertEquals(NO, view.digestAuthExportLines());
        assertEquals(NO, view.challengeImportLines());
        data.put("hasHttpSignatureMethods", true);
        data.put("hasBasicAuth", true);
        data.put("hasDigestAuth", true);
        assertEquals(List.of("from pkg.signing import HttpSigningConfiguration as HttpSigningConfiguration"),
                view.httpSigningImportLines());
        assertEquals(List.of("from pkg.auth.basic_authenticator import BasicAuthenticator as BasicAuthenticator"),
                view.basicAuthImportLines());
        assertEquals(List.of("from pkg.auth.digest_authenticator import DigestAuthenticator as DigestAuthenticator"),
                view.digestAuthImportLines());
        assertEquals(List.of("from pkg.auth.digest_authenticator import DigestAuthenticator"),
                view.digestAuthenticatorImportLines());
        assertEquals(YES, view.basicAuthExportLines());
        assertEquals(YES, view.digestAuthExportLines());
        assertEquals(YES, view.challengeImportLines());
    }

    @Test
    void theCoverageRequirementFollowsGenerateTests() {
        assertEquals(NO, view.coverageRequirementLines());
        data.put("generateTests", true);
        assertEquals(YES, view.coverageRequirementLines());
    }

    @Test
    void theAuthorsAreWrittenOnlyWhenDeclared() {
        assertEquals(List.of(), view.authorsLines());
        assertEquals(List.of(), view.authorsDocLines());
        data.put("hasAuthors", true);
        data.put("authorNames", List.of(Map.of("name", "Ada", "separator", "")));
        assertEquals(1, view.authorsLines().size());
        assertEquals(true, view.authorsLines().get(0).startsWith("authors = ["));
        assertEquals(1, view.authorsDocLines().size());
        assertEquals(true, view.authorsDocLines().get(0).startsWith("- Authors: "));
    }

    @Test
    void theReadmeParagraphsFollowTheirFlags() {
        assertEquals(NO, view.deviceAuthorizationParagraphs());
        assertEquals(NO, view.digestParagraphs());
        data.put("hasOAuth2DeviceAuthorization", true);
        data.put("hasDigestAuth", true);
        assertEquals(YES, view.deviceAuthorizationParagraphs());
        assertEquals(YES, view.digestParagraphs());
    }

    @Test
    void theExampleCallIsAssertedOnlyWhenThereIsOne() {
        assertEquals(YES, view.exampleCallAbsentPass());
        assertEquals(List.of(), view.exampleCallAssertions());
        data.put("hasExampleOperation", true);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        data.put("exampleOperation", Map.of("operationId", "list"));
        assertEquals(NO, view.exampleCallAbsentPass());
        assertEquals(1, view.exampleCallAssertions().size());
        assertEquals(true, view.exampleCallAssertions().get(0).startsWith("assert 'await client."));
        assertEquals(true, view.exampleCallAssertions().get(0).endsWith("' in quickstart"));
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "search_documents";
        data.put("exampleOperation", operation);
        assertEquals(List.of("assert 'await client.pets.search_documents(' in quickstart"),
                view.exampleCallAssertions());
    }
}
