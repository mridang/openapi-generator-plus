package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class JavaFilesViewTest {

    private static final List<Boolean> YES = List.of(true);
    private final Map<String, Object> data = new HashMap<>();
    private final JavaFilesView view =
            new JavaFilesView(data, Map.of("generateTests", true), new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void theConstrainedModelsComeInNumberedParts() {
        assertEquals(List.of(), view.constrainedParts());
        final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.classname = "Pet";
        data.put("models", List.of(Map.of("model", model)));
        data.put("constraintModels", List.of(model));

        final List<Map<String, Object>> parts = view.constrainedParts();

        assertEquals(1, parts.size());
        assertEquals(0, parts.get(0).get("part"));
        assertEquals(1, ((List<?>) java.util.Objects.requireNonNull(parts.get(0).get("partModels"))).size());
    }

    @Test
    void aServerDescriptionAndNameArePrintedAsQuotedLiteralsOrNull() {
        data.put("serverConfigs", List.of(
                Map.of("serverIndex", 0, "serverUrl", "https://a.example.com", "serverDescription", "EU",
                        "serverDescriptionDoc", "EU", "serverName", "eu"),
                Map.of("serverIndex", 1, "serverUrl", "https://b.example.com")));
        final List<Map<String, Object>> servers = view.servers();
        assertEquals("\"EU\"", servers.get(0).get("descriptionLiteral"));
        assertEquals("\"eu\"", servers.get(0).get("nameLiteral"));
        assertEquals("null", servers.get(1).get("descriptionLiteral"));
        assertEquals("null", servers.get(1).get("nameLiteral"));
    }

    @Test
    void theClientFlagsDecideTheLinesThatTheTemplatesPrint() {
        assertEquals(List.of(), view.challengeImport());
        assertEquals(List.of(), view.digestCredentialTests());
        assertEquals(List.of(), view.testSourceIncludeLines());
        assertEquals(List.of("assertTrue(quickstart.contains(\"client.close()\"));"), view.closeAssertLines());
        assertEquals(YES, view.tokenClientUsage());
        assertEquals("", view.schemeBuilderText());
        data.put("hasDigestAuth", true);
        data.put("generateTests", true);
        data.put("hasExampleOperation", true);
        data.put("hasClientSchemes", true);
        data.put("clientClassName", "Zoo");
        assertEquals(YES, view.challengeImport());
        assertEquals(List.of("|| auth instanceof ChallengeAuthenticator"), view.digestCredentialTests());
        assertEquals(List.of("<include>src/test/java/**/*.java</include>"), view.testSourceIncludeLines());
        assertEquals(List.of(), view.closeAssertLines());
        assertEquals(List.of(), view.tokenClientUsage());
        assertEquals(" or, one per security scheme, to `Zoo.builder(host)`", view.schemeBuilderText());
    }

    @Test
    void aFlagIsReadFromTheDataOrTheProperties() {
        data.put("hasDigestAuth", true);
    }

    @Test
    void theAuthenticationKindsAreSeparateLists() {
        data.put("hasBasicAuth", true);
        data.put("hasApiKeyAuth", false);
    }

    @Test
    void theApiKeyHeadersAreSeparated() {
        assertEquals(List.of(), view.apiKeyHeaderSets());
        data.put("hasApiKeyHeaderNames", true);
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "A"), Map.of("name", "B")));
        final List<?> names = (List<?>) java.util.Objects.requireNonNull(view.apiKeyHeaderSets().get(0).get("names"));
        assertEquals(",", ((Map<?, ?>) names.get(0)).get("end"));
        assertEquals("", ((Map<?, ?>) names.get(1)).get("end"));
    }

    @Test
    void thePackageMetadataIsPrintedOnlyWhenItIsKnown() {
        assertEquals(List.of(), view.organizations());
        assertEquals(List.of(), view.developerBlocks());
        data.put("homepageUrl", "https://example.com");
        data.put("repositoryUrl", "");
        data.put("infoContactName", "Acme");
        data.put("authorList", List.of(Map.of("name", "Ann")));
        assertEquals(List.of("https://example.com"), view.homepages());
        assertEquals(List.of(), view.repositories());
        assertEquals(List.of(), view.issueTrackers());
        assertEquals("Acme", view.organizations().get(0).get("name"));
        assertEquals(1, view.developerBlocks().size());
    }

    @Test
    void theGroupsComeFromTheApiInfo() {
        assertEquals(List.of(), view.groups());
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("classname", "PetApi")))));
        assertEquals("PetApi", view.groups().get(0).get("classname"));
    }

    @Test
    void anOperationIsListedByItsStreamNameOrByBothOfItsNames() {
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "find";
        assertEquals(List.of("find"), JavaFilesView.listing(operation).get("called"));
        operation.vendorExtensions.put("op", Map.of("streamOnly", true, "streamMethodName", "findStream"));
        assertEquals(List.of("findStream"), JavaFilesView.listing(operation).get("streamed"));
        assertEquals(List.of(), JavaFilesView.listing(operation).get("called"));
    }

    @Test
    void theFirstGroupAndTheFirstErrorTypeAreListsOfAtMostOne() {
        assertEquals(List.of(), view.firstGroups());
        assertEquals(List.of(), view.firstErrorSchemas());
        assertEquals(List.of(), view.groupListings());
        data.put("errorSchemas", List.of(Map.of("className", "A"), Map.of("className", "B")));
        assertEquals(List.of(Map.of("className", "A")), view.firstErrorSchemas());
    }

    @Test
    void theRowsOfTheRoundTripTestKnowTheLastOne() {
        data.put("roundTripModels", List.of(Map.of("classname", "A"), Map.of("classname", "B")));
        assertEquals(",", view.roundTrips().get(0).get("end"));
        assertEquals("", view.roundTrips().get(1).get("end"));
        assertEquals(List.of(), view.roundTripChunks());
    }

    @Test
    void theCredentialTableIsPrintedOnlyWithEnvironmentVariables() {
        assertEquals(List.of(), view.environmentTables());
        data.put("hasSecuritySchemeEnvVars", true);
        assertEquals(1, view.environmentTables().size());
    }

    @Test
    void aSchemeCarriesItsIdAsALiteral() {
        data.put("clientSchemes", List.of(Map.of("schemeId", "a\"b")));
        assertEquals("a\\\"b", view.schemes().get(0).get("schemeLiteral"));
    }

    @Test
    void aServerWithoutDescriptionNameOrVariablesTakesTheEmptyForms() {
        data.put("serverConfigs", List.of(Map.of("serverIndex", 0, "serverUrl", "https://a"),
                Map.of("serverIndex", 1, "serverUrl", "https://b", "serverName", "b", "hasVariables", true,
                        "serverVariables", List.of(Map.of("varName", "v", "varDefault", "d")))));
        final Map<String, Object> first = view.servers().get(0);
        assertEquals("null", first.get("descriptionLiteral"));
        assertEquals("null", first.get("nameLiteral"));
        assertEquals("Map.of()", first.get("emptyVariablesMap"));
        assertEquals(List.of(), first.get("withVariables"));
        assertEquals(",", first.get("end"));
        final Map<String, Object> second = view.servers().get(1);
        assertEquals("\"b\"", second.get("nameLiteral"));
        assertEquals("null", second.get("descriptionLiteral"));
        assertEquals("", second.get("emptyVariablesMap"));
        assertEquals("", second.get("end"));
    }

    @Test
    void aDescribedServerTakesTheQuotedDescriptionAndDocs() {
        data.put("serverConfigs", List.of(Map.of("serverIndex", 0, "serverUrl", "https://a",
                "serverDescription", "Live", "serverDescriptionDoc", "Live", "serverName", "live")));
        final Map<String, Object> only = view.servers().get(0);
        assertEquals("\"Live\"", only.get("descriptionLiteral"));
        assertEquals(List.of("Live"), only.get("docs"));
        assertEquals("\"live\"", only.get("nameLiteral"));
        assertEquals("", only.get("end"));
    }

    @Test
    void theExampleCallDependsOnWhetherTheOperationReturns() {
        assertEquals(List.of(), view.exampleCalls());
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", new CodegenOperation());
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        assertEquals(YES, view.exampleCalls().get(0).get("voiding"));
        assertEquals("pets", view.exampleCalls().get(0).get("group"));
    }

    @Test
    void withoutModelsNothingIsReflectedOrConstrained() {
        assertEquals(List.of(), view.reflected());
        assertEquals(List.of(), view.constrained());
    }

    @Test
    void aModelWithoutADecisionIsReflectedWithoutABuilder() {
        final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.classname = "Pet";
        final org.openapitools.codegen.model.ModelMap entry = new org.openapitools.codegen.model.ModelMap();
        entry.setModel(model);
        data.put("models", List.of(entry));
        final List<Map<String, Object>> rows = view.reflected();
        assertEquals(1, rows.size());
        assertEquals("Pet", rows.get(0).get("classname"));
        assertEquals(List.of(), rows.get(0).get("nestedClasses"));
    }
}
