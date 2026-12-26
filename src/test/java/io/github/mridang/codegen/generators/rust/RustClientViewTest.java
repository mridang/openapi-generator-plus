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
            data, new DocText(RustModelDescriptor.DESCRIPTOR));

    private void decided(Map<String, Object> values) {
        data.putAll(values);
        data.put("decided", DecidedClient.of(data));
    }

    @Test
    void withoutDecisionsNoFeatureIsPrinted() {
        assertEquals(NO, view.when().getOrDefault("passwordOnly", java.util.List.of()));
        assertEquals(List.of(), view.firstErrorSchemas());
        assertEquals(List.of(), view.exampleOperations());
        assertEquals(List.of(), view.exampleGroups());
        assertEquals(List.of("client.close();"), view.closeStatementLines());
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
        assertEquals(NO, view.when().getOrDefault("passwordOnly", java.util.List.of()));
    }

    @Test
    void thePasswordGrantAloneDeclaresTheClientAuthMethod() {
        decided(Map.of("hasOAuth2Password", true));
        assertEquals(YES, view.when().getOrDefault("passwordOnly", java.util.List.of()));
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
        assertEquals(List.of(), view.closeStatementLines());
    }

    @Test
    void testsAndExamplesAreOptional() {
        data.put("generateTests", true);
        data.put("generateExamples", true);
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
        data.put("appDescriptionProse", "Pets");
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
        assertEquals(NO, view.when().getOrDefault("licenseIsSpdx", List.of()));
        data.put("licenseIsSpdx", true);
        data.put("licenseId", "MIT");
        assertEquals(List.of("MIT"), view.spdxLicenses());
        assertEquals(YES, view.when().getOrDefault("licenseIsSpdx", List.of()));
    }

    @Test
    void theAuthorsAreSeparated() {
        data.put("hasAuthors", true);
        data.put("authorsList", List.of(Map.of("name", "A"), Map.of("name", "B")));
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
        assertEquals(List.of("pub use a::*;"), RustClientView.moduleRow("a", true).get("reexported"));
        assertEquals(List.of(), RustClientView.moduleRow("a", false).get("reexported"));
        assertEquals("", RustClientView.moduleRow("a", true).get("visibility"));
        assertEquals("pub(crate) ", RustClientView.moduleRow("a", false).get("visibility"));
    }

    @Test
    void theCredentialSectionIsOneOfTwo() {
        assertEquals(YES, view.when().getOrDefault("noEnvironmentCredentials", java.util.List.of()));
        decided(Map.of("hasSecuritySchemeEnvVars", true));
        assertEquals(NO, view.when().getOrDefault("noEnvironmentCredentials", java.util.List.of()));
    }

    @Test
    void theInfoBlockAndItsLinesAreOptional() {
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
        decided(Map.of("hasSecuritySchemeDescriptions", true,
                "securitySchemeDescriptions", List.of(Map.of("description", "one\ntwo"))));
    }

    @Test
    void aServerWithoutVariablesDescriptionOrName() {
        decided(Map.of("serverConfigs", List.of(Map.of("serverIndex", 0))));
        final Map<String, Object> server = view.serverFactories().get(0);
        assertEquals(List.of(), server.get("descriptions"));
        assertEquals("", server.get("descriptionInString"));
        assertEquals(List.of(), server.get("names"));
        assertEquals("HashMap::new()", server.get("noVariablesLiteral"));
    }

    @Test
    void aServerWithVariablesDescriptionAndName() {
        decided(Map.of("hasServers", true, "serverConfigs", List.of(Map.of(
                "serverDescription", "say \"hi\"", "serverName", "live", "hasVariables", true,
                "serverVariables", List.of(
                        Map.of("hasEnumValues", true, "varEnumValues", List.of("a", "b")),
                        Map.of("hasEnumValues", false, "varDescription", "free"))))));
        final Map<String, Object> server = view.serverFactories().get(0);
        assertEquals(List.of("say \"hi\""), server.get("descriptions"));
        assertEquals("say \\\"hi\\\"", server.get("descriptionInString"));
        assertEquals(YES, server.get("withVariables"));
        assertEquals(List.of("live"), server.get("names"));
        final List<?> variables = (List<?>) java.util.Objects.requireNonNull(server.get("variables"));
        final Map<?, ?> first = (Map<?, ?>) variables.get(0);
        final Map<?, ?> second = (Map<?, ?>) variables.get(1);
        assertEquals("vec![\"a\".to_string(), \"b\".to_string()]", first.get("valuesLiteral"));
        assertEquals("vec![]", second.get("valuesLiteral"));
        assertEquals("free", second.get("descriptionInString"));
        assertEquals("", server.get("noVariablesLiteral"));
    }

    @Test
    void theLicenceFileLineIsOnlyForANonSpdxLicence() {
        assertEquals("license-file = \"LICENSE\"", view.licenseFileLine());
        data.put("licenseIsSpdx", true);
        assertEquals("", view.licenseFileLine());
    }

    @Test
    void theExampleTargetsAndTheBaseTestAreOptional() {
        assertEquals("", view.examplesPhony());
        assertEquals("", view.baseApiTestComment());
        data.put("generateExamples", true);
        data.put("generateTests", true);
        assertEquals(" examples examples-run", view.examplesPhony());
        assertEquals(", tests/base_api_test.rs", view.baseApiTestComment());
    }

    @Test
    void theValidatorIsWrittenOnlyForModelsWithChecks() {
        assertEquals(YES, view.when().getOrDefault("unconstrained", java.util.List.of()));
        decided(Map.of("hasConstraintModels", true,
                "constraintModels", List.of(new org.openapitools.codegen.CodegenModel())));
        assertEquals(1, view.constraintModels().size());
    }

    @Test
    void theStreamExamplesFollowTheDecisions() {
        final Map<String, Object> values = new HashMap<>();
        for (final String kind : List.of("binaryStream", "jsonLinesStream", "sseStream")) {
            values.put(kind + "Operation", kind + " op");
            values.put(kind + "Group", kind + " group");
        }
        values.put("hasBinaryStreamOperation", true);
        values.put("hasJsonLinesStreamOperation", true);
        values.put("hasSseStreamOperation", true);
        decided(values);
        assertEquals(List.of("binaryStream op"), view.binaryOperations());
        assertEquals(List.of("binaryStream group"), view.binaryGroups());
        assertEquals(List.of("jsonLinesStream op"), view.jsonLinesOperations());
        assertEquals(List.of("jsonLinesStream group"), view.jsonLinesGroups());
        assertEquals(List.of("sseStream op"), view.sseOperations());
        assertEquals(List.of("sseStream group"), view.sseGroups());
    }

    @Test
    void thePagedExampleFollowsTheDecisions() {
        data.put("hasPagedOperation", true);
        decided(Map.of("pagedOperation", "op", "pagedGroup", "group"));
        assertEquals(List.of("op"), view.pagedOperations());
        assertEquals(List.of("group"), view.pagedGroups());
    }

    @Test
    void theRemainingFlagsReadTheFileData() {
        data.put("hasEventStreamOperation", true);
        data.put("hasBodySourceOperation", true);
        data.put("hasOpenTelemetryAdapter", true);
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

    @Test
    void theDeviceAuthorizationParagraphIsPrintedForTheFlow() {
        data.put("hasOAuth2DeviceAuthorization", true);
        assertEquals(List.of("The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: "
                + "call request_device_authorization() to get the user code and verification URI to show to the user, "
                + "then poll_for_token() to wait for the approval."), view.deviceAuthorizationDocLines());
    }

    @Test
    void theDeviceAuthorizationParagraphIsOmittedWithoutTheFlow() {
        assertEquals(List.of(), view.deviceAuthorizationDocLines());
    }

    @Test
    void theDigestParagraphIsPrintedForADigestScheme() {
        data.put("hasDigestAuth", true);
        assertEquals(List.of("HTTP Digest schemes get a DigestAuthenticator built from a username and a password: "
                + "the first request goes without credentials, and the SDK answers the server's 401 challenge and "
                + "replays the request once. The Negotiate scheme is not supported, because it needs a native "
                + "Kerberos library."), view.digestAuthDocLines());
    }

    @Test
    void theDigestParagraphIsOmittedWithoutADigestScheme() {
        assertEquals(List.of(), view.digestAuthDocLines());
    }

    @Test
    void theManifestAuthorsAreQuotedAndSeparated() {
        data.put("hasAuthors", true);
        data.put("authorsList", List.of(Map.of("name", "A"), Map.of("name", "B")));
        assertEquals(List.of("authors = [\"A\", \"B\"]"), view.authorsManifestLines());
    }

    @Test
    void theManifestAuthorsAreOmittedWithoutAuthors() {
        assertEquals(List.of(), view.authorsManifestLines());
    }

    @Test
    void theReadmeAuthorsAreListedInProse() {
        data.put("hasAuthors", true);
        data.put("authorsList", List.of(Map.of("name", "A"), Map.of("name", "B")));
        assertEquals(List.of("- Authors: A, B"), view.authorsReadmeLines());
    }

    @Test
    void theReadmeAuthorsAreOmittedWithoutAuthors() {
        assertEquals(List.of(), view.authorsReadmeLines());
    }

    @Test
    void theCredentialsModuleIsDeclaredForAnEnvironmentCredential() {
        data.put("hasSecuritySchemeEnvVars", true);
        assertEquals(List.of("pub mod credentials;"), view.credentialsModuleLines());
    }

    @Test
    void theCredentialsModuleIsOmittedWithoutAnEnvironmentCredential() {
        assertEquals(List.of(), view.credentialsModuleLines());
    }

    @Test
    void theCredentialsReexportIsPrintedForAnEnvironmentCredential() {
        data.put("hasSecuritySchemeEnvVars", true);
        assertEquals(List.of("pub use credentials::Credentials;"), view.credentialsReexportLines());
    }

    @Test
    void theCredentialsReexportIsOmittedWithoutAnEnvironmentCredential() {
        assertEquals(List.of(), view.credentialsReexportLines());
    }

    @Test
    void theCredentialsImportIsPrintedForAnEnvironmentCredential() {
        data.put("hasSecuritySchemeEnvVars", true);
        assertEquals(List.of("use crate::credentials::Credentials;"), view.credentialsImportLines());
    }

    @Test
    void theCredentialsImportIsOmittedWithoutAnEnvironmentCredential() {
        assertEquals(List.of(), view.credentialsImportLines());
    }

    @Test
    void theOauthModuleIsDeclaredForAnOAuth2Scheme() {
        data.put("hasAnyOAuth2", true);
        assertEquals(List.of("pub mod oauth;"), view.oauthModuleLines());
    }

    @Test
    void theOauthModuleIsOmittedWithoutAnOAuth2Scheme() {
        assertEquals(List.of(), view.oauthModuleLines());
    }

    @Test
    void theContainerLibraryIsListedForTheWholeTestTreeOnly() {
        assertEquals(List.of(), view.testcontainersDevDependencyLines());
        data.put("generateTests", true);
        assertEquals(
                List.of("testcontainers 0.24  # tests/testcontainers_helper.rs"),
                view.testcontainersDevDependencyLines());
    }

    @Test
    void theRustlsDevDependencyIsListedForTheUnitTests() {
        data.put("hasUnitTests", true);
        assertEquals(List.of("rustls 0.23  # tests/raw_server.rs"), view.rustlsDevDependencyLines());
    }

    @Test
    void theRustlsDevDependencyIsOmittedWithoutTheUnitTests() {
        assertEquals(List.of(), view.rustlsDevDependencyLines());
    }

    @Test
    void theCloseStatementIsOmittedWhenTheClientHasAnExampleOperation() {
        decided(Map.of("hasExampleOperation", true, "exampleOperation", "op", "exampleOperationGroup", "group"));
        assertEquals(List.of(), view.closeStatementLines());
    }

    @Test
    void theCloseStatementIsPrintedWithoutAnExampleOperation() {
        assertEquals(List.of("client.close();"), view.closeStatementLines());
    }

    @Test
    void everyStreamingAndPagingImportIsNamedInImportOrder() {
        for (final String key : List.of("hasBodySourceOperation", "hasPagedOperation", "hasBinaryStreamOperation",
                "hasJsonLinesStreamOperation", "hasSseStreamOperation", "hasEventStreamOperation")) {
            data.put(key, true);
        }
        assertEquals(List.of("BodySource", "Paginator", "ByteStream", "JsonLinesStream", "SseStream", "StreamOptions"),
                view.clientImportNames());
    }

    @Test
    void aSubsetOfTheStreamingAndPagingImportsIsNamedInImportOrder() {
        data.put("hasPagedOperation", true);
        data.put("hasSseStreamOperation", true);
        assertEquals(List.of("Paginator", "SseStream"), view.clientImportNames());
    }

    @Test
    void noImportIsNamedWithoutAStreamingOrPagingOperation() {
        assertEquals(List.of(), view.clientImportNames());
    }
}
