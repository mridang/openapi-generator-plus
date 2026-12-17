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
        assertEquals(NO, view.anyOauth2());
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
        assertEquals(YES, view.anyOauth2());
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
        assertEquals("Generated API client for petstore", view.manifestDescription());
        data.put("appDescription", "Pets");
        assertEquals("<Pets>", view.manifestDescription());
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
}
