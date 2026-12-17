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
    private final PythonSdkView view = new PythonSdkView(data, text -> "'" + text + "'", text -> "q:" + text);

    @Test
    void nothingIsPrintedForAnEmptySdk() {
        assertEquals(NO, view.tests());
        assertEquals(NO, view.basicAuth());
        assertEquals(NO, view.digestAuth());
        assertEquals(NO, view.apiKeyAuth());
        assertEquals(NO, view.anyOAuth2());
        assertEquals(NO, view.oauth2ClientCredentials());
        assertEquals(NO, view.oauth2Password());
        assertEquals(NO, view.oauth2PasswordOnly());
        assertEquals(NO, view.oauth2AuthorizationCode());
        assertEquals(NO, view.oauth2Implicit());
        assertEquals(NO, view.oauth2DeviceAuthorization());
        assertEquals(NO, view.openIdConnect());
        assertEquals(NO, view.apiKeyHeaders());
        assertEquals(YES, view.noApiKeyHeaders());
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
        assertEquals(YES, view.tests());
        assertEquals(YES, view.basicAuth());
        assertEquals(YES, view.digestAuth());
        assertEquals(YES, view.apiKeyAuth());
        assertEquals(YES, view.anyOAuth2());
        assertEquals(YES, view.oauth2ClientCredentials());
        assertEquals(YES, view.oauth2Password());
        assertEquals(YES, view.oauth2AuthorizationCode());
        assertEquals(YES, view.oauth2Implicit());
        assertEquals(YES, view.oauth2DeviceAuthorization());
        assertEquals(YES, view.openIdConnect());
        assertEquals(YES, view.apiKeyHeaders());
        assertEquals(NO, view.noApiKeyHeaders());
    }

    @Test
    void thePasswordGrantStandsAloneOnlyWithoutClientCredentials() {
        data.put("hasOAuth2Password", true);
        assertEquals(YES, view.oauth2PasswordOnly());
        data.put("hasOAuth2ClientCredentials", true);
        assertEquals(NO, view.oauth2PasswordOnly());
    }

    @Test
    void anExampleCallNamesItsOperationAndGroup() {
        assertEquals(YES, view.noExampleCall());
        assertEquals(NO, view.exampleCall());
        assertEquals(List.of(), view.exampleOperations());
        assertEquals(List.of(), view.exampleGroups());
        final CodegenOperation operation = new CodegenOperation();
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        assertEquals(NO, view.noExampleCall());
        assertEquals(YES, view.exampleCall());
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
    void apiKeyHeaderLiteralsSkipNamesThatAreMissing() {
        data.put("apiKeyHeaderNames", List.of(Map.of("nameLower", "x-key"), Map.of("nameLower", ""), Map.of()));
        assertEquals(List.of("'x-key'"), view.apiKeyHeaderLiterals());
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
    void theManifestDescriptionFallsBackToTheProjectName() {
        data.put("projectName", "pets");
        assertEquals(List.of(), view.manifestDescriptions());
        assertEquals(List.of("q:pets"), view.manifestProjectNames());
        data.put("appDescription", "a shop");
        assertEquals(List.of("q:a shop"), view.manifestDescriptions());
        assertEquals(List.of(), view.manifestProjectNames());
    }

    @Test
    void theLicenseIsSpdxOrAFile() {
        assertEquals(NO, view.spdxLicense());
        assertEquals(YES, view.fileLicense());
        data.put("licenseIsSpdx", true);
        assertEquals(YES, view.spdxLicense());
        assertEquals(NO, view.fileLicense());
    }

    @Test
    void authorsAndProjectLinksAreOptional() {
        assertEquals(NO, view.authors());
        assertEquals(NO, view.projectUrls());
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
        assertEquals(YES, view.authors());
        assertEquals(YES, view.projectUrls());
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
        assertEquals(YES, server.get("pyDescriptionMissing"));
        assertEquals(YES, server.get("pyNameMissing"));
        assertEquals(NO, server.get("pyDescribed"));
        assertEquals(NO, server.get("pyWithVariables"));
        assertEquals(YES, server.get("pyWithoutVariables"));
        assertEquals(List.of(), server.get("pyVariables"));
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
        assertEquals(YES, view.serverVariables());
        final Map<String, Object> server = view.servers().get(0);
        assertEquals(List.of("'main'"), server.get("pyName"));
        assertEquals(YES, server.get("pyDescribed"));
        final Map<?, ?> variable = (Map<?, ?>) ((List<?>) server.get("pyVariables")).get(0);
        assertEquals("'dev'", variable.get("pyDefault"));
        assertEquals(List.of("'the env'"), variable.get("pyDescription"));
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
        assertEquals(YES, row.get("pyBearer"));
        assertEquals(YES, row.get("pyBasicOff"));
        assertEquals(YES, row.get("pyApiKeyOff"));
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
        assertEquals(YES, call.get("pyCallSettingsOnly"));
        assertEquals(NO, call.get("pyStreamOnly"));
        assertEquals(YES, call.get("pyNotStreamOnly"));
        assertEquals(NO, call.get("pyScoped"));
        assertEquals(YES, call.get("pyUnscoped"));
        assertEquals(List.of(), view.groups().get(1).get("pyOperations"));
    }

    @Test
    void theSchemeCredentialsAreListedWithTheirPosition() {
        assertEquals(NO, view.schemesNote());
        assertEquals(List.of(), view.firstSchemes());
        data.put("hasClientSchemes", true);
        data.put("clientSchemes", List.of(Map.of("paramName", "a"), Map.of("paramName", "b")));
        assertEquals(YES, view.clientSchemes());
        assertEquals(YES, view.schemesNote());
        assertEquals(YES, view.schemes().get(0).get("pyMore"));
        assertEquals(NO, view.schemes().get(1).get("pyMore"));
        assertEquals(List.of(Map.of("paramName", "a")), view.firstSchemes());
    }

    @Test
    void signingAndTheRecursionLimitAreOptional() {
        assertEquals(NO, view.httpSignatures());
        assertEquals(List.of(), view.recursionLimits());
        data.put("hasHttpSignatureMethods", true);
        data.put("recursionLimit", 5000);
        assertEquals(YES, view.httpSignatures());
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
}
