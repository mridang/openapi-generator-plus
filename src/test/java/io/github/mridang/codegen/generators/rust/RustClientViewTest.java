package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustClientViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> data = new HashMap<>();
    private final RustClientView view = new RustClientView(
            data, new DocText(RustModelDescriptor.DESCRIPTOR), text -> "<" + text + ">");

    private void decided(Map<String, Object> values) {
        data.putAll(values);
        data.put("decided", DecidedClient.of(data));
    }

    @Test
    void withoutDecisionsNoFeatureIsPrinted() {
        assertEquals(NO, view.digestAuth());
        assertEquals(NO, view.apiKeyAuth());
        assertEquals(NO, view.basicAuth());
        assertEquals(NO, view.apiKeyHeaders());
        assertEquals(NO, view.oauthModules());
        assertEquals(NO, view.clientCredentials());
        assertEquals(NO, view.password());
        assertEquals(NO, view.passwordOnly());
        assertEquals(NO, view.authorizationCode());
        assertEquals(NO, view.implicit());
        assertEquals(NO, view.deviceAuthorization());
        assertEquals(NO, view.openIdConnect());
        assertEquals(NO, view.environmentCredentials());
        assertEquals(List.of(), view.firstErrorSchemas());
        assertEquals(List.of(), view.exampleOperations());
        assertEquals(List.of(), view.exampleGroups());
        assertEquals(YES, view.noExampleOperation());
    }

    @Test
    void theFeaturesFollowTheDecisions() {
        final Map<String, Object> values = new HashMap<>();
        for (final String key : List.of("hasDigestAuth", "hasApiKeyAuth", "hasBasicAuth", "hasApiKeyHeaderNames",
                "hasAnyOAuth2", "hasOAuth2ClientCredentials", "hasOAuth2Password", "hasOAuth2AuthorizationCode",
                "hasOAuth2Implicit", "hasOAuth2DeviceAuthorization", "hasOpenIdConnect",
                "hasSecuritySchemeEnvVars")) {
            values.put(key, true);
        }
        decided(values);
        assertEquals(YES, view.digestAuth());
        assertEquals(YES, view.apiKeyAuth());
        assertEquals(YES, view.basicAuth());
        assertEquals(YES, view.apiKeyHeaders());
        assertEquals(YES, view.oauthModules());
        assertEquals(YES, view.clientCredentials());
        assertEquals(YES, view.password());
        assertEquals(NO, view.passwordOnly());
        assertEquals(YES, view.authorizationCode());
        assertEquals(YES, view.implicit());
        assertEquals(YES, view.deviceAuthorization());
        assertEquals(YES, view.openIdConnect());
        assertEquals(YES, view.environmentCredentials());
    }

    @Test
    void thePasswordGrantAloneDeclaresTheClientAuthMethod() {
        decided(Map.of("hasOAuth2Password", true));
        assertEquals(YES, view.passwordOnly());
    }

    @Test
    void onlyTheFirstErrorSchemaIsExercised() {
        decided(Map.of("hasErrorSchemas", true, "errorSchemas", List.of("first", "second")));
        assertEquals(List.of("first"), view.firstErrorSchemas());
    }

    @Test
    void theExampleOperationAndItsGroup() {
        decided(Map.of("hasExampleOperation", true, "exampleOperation", "op", "exampleOperationGroup", "group"));
        assertEquals(List.of("op"), view.exampleOperations());
        assertEquals(List.of("group"), view.exampleGroups());
        assertEquals(NO, view.noExampleOperation());
    }

    @Test
    void testsAndExamplesAreOptional() {
        assertEquals(NO, view.tests());
        assertEquals(NO, view.examples());
        data.put("generateTests", true);
        data.put("generateExamples", true);
        assertEquals(YES, view.tests());
        assertEquals(YES, view.examples());
    }

    @Test
    void thePetGroupIsOptional() {
        assertEquals(List.of(), view.petGroups());
        data.put("petGroup", "pets");
        assertEquals(List.of("pets"), view.petGroups());
        data.put("petGroup", List.of("pets"));
        assertEquals(List.of("pets"), view.petGroups());
    }

    @Test
    void theGroupsComeFromEveryApi() {
        assertEquals(List.of(), view.groups());
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", "one"), Map.of("operations", "two"))));
        assertEquals(List.of("one", "two"), view.groups());
    }

    @Test
    void theCrateTitleIsTheApplicationNameOrThePackage() {
        data.put("packageName", "petstore");
        assertEquals("petstore", view.crateTitle());
        data.put("appName", "Pets");
        assertEquals("Pets", view.crateTitle());
    }

    @Test
    void theCrateDescriptionIsOptional() {
        assertEquals(NO, view.crateDescriptions());
        data.put("appDescriptionProse", "Pets");
        assertEquals(YES, view.crateDescriptions());
    }

    @Test
    void theVersionLine() {
        assertEquals("", view.versionLine());
        data.put("version", "1.2.3");
        assertEquals("1.2.3", view.versionLine());
    }

    @Test
    void theLicenseIsAnIdOrAFile() {
        assertEquals(List.of(), view.spdxLicenses());
        assertEquals(YES, view.licenseFile());
        data.put("licenseIsSpdx", true);
        data.put("licenseId", "MIT");
        assertEquals(List.of("MIT"), view.spdxLicenses());
        assertEquals(NO, view.licenseFile());
    }

    @Test
    void theManifestDescriptionIsQuotedOrStock() {
        data.put("packageName", "petstore");
        assertEquals(List.of(), view.manifestDescriptions());
        assertEquals(YES, view.undescribedManifest());
        data.put("appDescription", "Pets");
        assertEquals(List.of("<Pets>"), view.manifestDescriptions());
        assertEquals(NO, view.undescribedManifest());
    }

    @Test
    void theAuthorsAreSeparated() {
        assertEquals(NO, view.authorship());
        data.put("hasAuthors", true);
        data.put("authorsList", List.of(Map.of("name", "A"), Map.of("name", "B")));
        assertEquals(YES, view.authorship());
        assertEquals(", ", view.authors().get(0).get("separator"));
        assertEquals("", view.authors().get(1).get("separator"));
    }

    @Test
    void theUrlsAreOptional() {
        assertEquals(List.of(), view.repositoryUrls());
        assertEquals(List.of(), view.homepageUrls());
        assertEquals(List.of(), view.documentationUrls());
        data.put("repositoryUrl", "r");
        data.put("homepageUrl", "h");
        data.put("documentationUrl", "d");
        assertEquals(List.of("r"), view.repositoryUrls());
        assertEquals(List.of("h"), view.homepageUrls());
        assertEquals(List.of("d"), view.documentationUrls());
    }

    @Test
    void aModuleIsReexportedOrInternal() {
        assertEquals(YES, RustClientView.moduleRow("a", true).get("reexported"));
        assertEquals(NO, RustClientView.moduleRow("a", true).get("internal"));
        assertEquals(YES, RustClientView.moduleRow("a", false).get("internal"));
    }

    @Test
    void theCredentialSectionIsOneOfTwo() {
        assertEquals(YES, view.noEnvironmentCredentials());
        decided(Map.of("hasSecuritySchemeEnvVars", true));
        assertEquals(NO, view.noEnvironmentCredentials());
    }

    @Test
    void theInfoBlockAndItsLinesAreOptional() {
        assertEquals(NO, view.infoBlock());
        assertEquals(List.of(), view.summaries());
        assertEquals(List.of(), view.contactNames());
        assertEquals(List.of(), view.contactEmails());
        assertEquals(List.of(), view.contactUrls());
        assertEquals(List.of(), view.termsOfService());
        assertEquals(List.of(), view.issueTrackerUrls());
        assertEquals(List.of(), view.licenses());
        data.put("appSummary", "s");
        data.put("infoContactName", "n");
        data.put("infoContactEmail", "e");
        data.put("infoContactUrl", "u");
        data.put("infoTermsOfService", "t");
        data.put("issueTrackerUrl", "i");
        data.put("licenseName", "MIT");
        data.put("licenseUrl", "l");
        assertEquals(List.of("s"), view.summaries());
        assertEquals(List.of("n"), view.contactNames());
        assertEquals(List.of("e"), view.contactEmails());
        assertEquals(List.of("u"), view.contactUrls());
        assertEquals(List.of("t"), view.termsOfService());
        assertEquals(List.of("i"), view.issueTrackerUrls());
        assertEquals(List.of(Map.of("name", "MIT", "urls", List.of("l"))), view.licenses());
    }

    @Test
    void aSchemeDescriptionIsOneLine() {
        assertEquals(NO, view.schemeDocs());
        decided(Map.of("hasSecuritySchemeDescriptions", true,
                "securitySchemeDescriptions", List.of(Map.of("description", "one\ntwo"))));
        assertEquals(YES, view.schemeDocs());
        assertEquals("one two", view.schemeDescriptions().get(0).get("descriptionLine"));
    }

    @Test
    void aServerWithoutVariablesDescriptionOrName() {
        decided(Map.of("serverConfigs", List.of(Map.of("serverIndex", 0))));
        final Map<String, Object> server = view.serverFactories().get(0);
        assertEquals(List.of(), server.get("descriptions"));
        assertEquals("", server.get("descriptionInString"));
        assertEquals(YES, server.get("withoutVariables"));
        assertEquals(List.of(), server.get("names"));
    }

    @Test
    void aServerWithVariablesDescriptionAndName() {
        decided(Map.of("hasServers", true, "serverConfigs", List.of(Map.of(
                "serverDescription", "say \"hi\"", "serverName", "live", "hasVariables", true,
                "serverVariables", List.of(
                        Map.of("hasEnumValues", true, "varEnumValues", List.of("a", "b")),
                        Map.of("hasEnumValues", false, "varDescription", "free"))))));
        assertEquals(YES, view.servers());
        final Map<String, Object> server = view.serverFactories().get(0);
        assertEquals(List.of("say \"hi\""), server.get("descriptions"));
        assertEquals("say \\\"hi\\\"", server.get("descriptionInString"));
        assertEquals(YES, server.get("withVariables"));
        assertEquals(List.of("live"), server.get("names"));
        final List<?> variables = (List<?>) java.util.Objects.requireNonNull(server.get("variables"));
        final Map<?, ?> first = (Map<?, ?>) variables.get(0);
        final Map<?, ?> second = (Map<?, ?>) variables.get(1);
        assertEquals(YES, first.get("enumerated"));
        assertEquals(List.of(Map.of("value", "a", "separator", ", "), Map.of("value", "b", "separator", "")),
                first.get("enumItems"));
        assertEquals(YES, second.get("unrestricted"));
        assertEquals("free", second.get("descriptionInString"));
    }

    @Test
    void theValidatorIsWrittenOnlyForModelsWithChecks() {
        assertEquals(YES, view.unconstrained());
        assertEquals(NO, view.constrained());
        decided(Map.of("hasConstraintModels", true,
                "constraintModels", List.of(new org.openapitools.codegen.CodegenModel())));
        assertEquals(YES, view.constrained());
        assertEquals(1, view.constraintModels().size());
    }

    @Test
    void theStreamExamplesFollowTheDecisions() {
        assertEquals(NO, view.binaryStreams());
        assertEquals(NO, view.jsonLinesStreams());
        assertEquals(NO, view.sseStreams());
        final Map<String, Object> values = new HashMap<>();
        for (final String kind : List.of("binaryStream", "jsonLinesStream", "sseStream")) {
            values.put(kind + "Operation", kind + " op");
            values.put(kind + "Group", kind + " group");
        }
        values.put("hasBinaryStreamOperation", true);
        values.put("hasJsonLinesStreamOperation", true);
        values.put("hasSseStreamOperation", true);
        decided(values);
        assertEquals(YES, view.binaryStreams());
        assertEquals(YES, view.jsonLinesStreams());
        assertEquals(YES, view.sseStreams());
        assertEquals(List.of("binaryStream op"), view.binaryOperations());
        assertEquals(List.of("binaryStream group"), view.binaryGroups());
        assertEquals(List.of("jsonLinesStream op"), view.jsonLinesOperations());
        assertEquals(List.of("jsonLinesStream group"), view.jsonLinesGroups());
        assertEquals(List.of("sseStream op"), view.sseOperations());
        assertEquals(List.of("sseStream group"), view.sseGroups());
    }

    @Test
    void thePagedExampleFollowsTheDecisions() {
        assertEquals(NO, view.pagination());
        data.put("hasPagedOperation", true);
        decided(Map.of("pagedOperation", "op", "pagedGroup", "group"));
        assertEquals(YES, view.pagination());
        assertEquals(List.of("op"), view.pagedOperations());
        assertEquals(List.of("group"), view.pagedGroups());
    }

    @Test
    void theRemainingFlagsReadTheFileData() {
        assertEquals(NO, view.eventStreams());
        assertEquals(NO, view.bodySources());
        assertEquals(NO, view.openTelemetry());
        data.put("hasEventStreamOperation", true);
        data.put("hasBodySourceOperation", true);
        data.put("hasOpenTelemetryAdapter", true);
        assertEquals(YES, view.eventStreams());
        assertEquals(YES, view.bodySources());
        assertEquals(YES, view.openTelemetry());
    }

    @Test
    void theFirstGroupOperationModelAndScheme() {
        assertEquals(List.of(), view.firstGroups());
        assertEquals(List.of(), view.firstOperations());
        assertEquals(List.of(), view.firstModels());
        assertEquals(List.of(), view.firstSchemeEntries());
        final Map<String, Object> group = Map.of("operation", List.of("list", "get"));
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", group), Map.of("operations", "two"))));
        data.put("models", List.of(Map.of("model", "Pet"), Map.of("model", "Tag")));
        decided(Map.of("perSchemeAuthEntries", List.of("one", "two")));
        assertEquals(List.of(group), view.firstGroups());
        assertEquals(List.of("list"), view.firstOperations());
        assertEquals(List.of("Pet"), view.firstModels());
        assertEquals(List.of("one"), view.firstSchemeEntries());
    }

    @Test
    void aGroupCarriesTheFileItsApiIsWrittenTo() {
        data.put("apiInfo", Map.of("apis", List.of(
                Map.of("classFilename", "pet_api", "operations", Map.of("classname", "PetApi")))));
        assertEquals(List.of(Map.of("classFilename", "pet_api", "classname", "PetApi")), view.groups());
    }
}
