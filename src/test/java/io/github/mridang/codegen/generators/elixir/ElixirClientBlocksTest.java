package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;

class ElixirClientBlocksTest {

    private final Map<String, Object> data = new HashMap<>();
    private final ElixirClientBlocks blocks = new ElixirClientBlocks(data, new ElixirClientBlocks.Spelling(
            text -> '"' + text + '"', text -> "body:" + text, text -> "line:" + text, text -> "doc:" + text));

    private static CodegenOperation operation(String id, Map<String, Object> decided) {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = id;
        op.httpMethod = "GET";
        op.path = "/" + id;
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decided::get));
        return op;
    }

    private void groups(String... names) {
        final List<Map<String, Object>> apis = new java.util.ArrayList<>();
        for (final String name : names) {
            apis.add(Map.of("operations", Map.of("classname", name, "clientPropertyName", name.toLowerCase(java.util.Locale.ROOT),
                    "operation", List.of(operation("op" + name, Map.of())))));
        }
        data.put("apiInfo", Map.of("apis", apis));
    }

    @Test
    void groupsCarryTheSeparatorThatFollowsThem() {
        groups("A", "B");
        assertThat(blocks.groups()).extracting(row -> row.get("comma")).containsExactly(",", "");
        assertThat(blocks.firstGroups()).extracting(row -> row.get("classname")).containsExactly("A");
    }

    @Test
    void aClientWithoutGroupsHasNoFirstGroupOrCall() {
        assertThat(blocks.firstGroups()).isEmpty();
        assertThat(blocks.firstCalls()).isEmpty();
    }

    @Test
    void theFirstCallIsTheFirstOperationOfTheFirstGroup() {
        groups("A", "B");
        assertThat(blocks.firstCalls()).extracting(row -> row.get("operationId")).containsExactly("opA");
    }

    @Test
    void flagsBecomeBlocks() {
        final List<java.util.function.Supplier<List<Boolean>>> suppliers = List.of(() -> blocks.when().get("elixirConstraintHasPattern"), () -> blocks.when().get("elixirConstraintHasMultipleOf"), () -> blocks.when().get("elixirConstraintHasMinSize"), () -> blocks.when().get("elixirConstraintHasMaxSize"));
        final List<String> keys = List.of("elixirConstraintHasPattern", "elixirConstraintHasMultipleOf", "elixirConstraintHasMinSize", "elixirConstraintHasMaxSize");
        for (int i = 0; i < keys.size(); i++) {
            assertThat(suppliers.get(i).get()).as(keys.get(i)).isEmpty();
            data.put(keys.get(i), true);
            assertThat(suppliers.get(i).get()).as(keys.get(i)).containsExactly(true);
        }
    }

    @Test
    void theNegativeBlocksAreTheOppositeOfTheirFlag() {
        assertThat(blocks.when().getOrDefault("hasExampleOperation", List.of())).isEmpty();
        assertThat(blocks.when().getOrDefault("hasSecuritySchemeEnvVars", List.of())).isEmpty();
        data.put("hasExampleOperation", true);
        data.put("hasSecuritySchemeEnvVars", true);
        assertThat(blocks.when().getOrDefault("hasExampleOperation", List.of())).containsExactly(true);
        assertThat(blocks.when().getOrDefault("hasSecuritySchemeEnvVars", List.of())).containsExactly(true);
    }

    @Test
    void clientSchemesAreSeparatedAndTheFirstIsAvailableAlone() {
        data.put("clientSchemes", List.of(Map.of("snakeName", "a"), Map.of("snakeName", "b")));
        assertThat(blocks.clientSchemes()).extracting(row -> row.get("spacedComma")).containsExactly(", ", "");
        assertThat(blocks.firstClientSchemes()).extracting(row -> row.get("snakeName")).containsExactly("a");
    }

    @Test
    void apiKeyHeaderNamesAreSeparated() {
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "X"), Map.of("name", "Y")));
        assertThat(blocks.apiKeyHeaderNames()).extracting(row -> row.get("comma")).containsExactly(",", "");
    }

    @Test
    void theFirstErrorSchemaNeedsTheFlag() {
        data.put("errorSchemas", List.of("a", "b"));
        assertThat(blocks.firstErrorSchemas()).isEmpty();
        data.put("hasErrorSchemas", true);
        assertThat(blocks.firstErrorSchemas().toString()).isEqualTo(List.of("a").toString());
        assertThat(blocks.errorSchemas().toString()).isEqualTo(List.of("a", "b").toString());
    }

    @Test
    void aSchemeDescriptionIsWrittenOnOneLine() {
        data.put("securitySchemeDescriptions", List.of(Map.of("description", "d")));
        assertThat(blocks.securitySchemeDescriptions()).extracting(row -> row.get("line")).containsExactly("line:d");
    }

    @Test
    void anOperationListsItsScopesOrNone() {
        final CodegenOperation scoped = operation("s", Map.of("hasScopeSummary", true));
        scoped.vendorExtensions.put("op", Map.of("scopeSummary", "read"));
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations",
                Map.of("operation", List.of(scoped, operation("u", Map.of())))))));
        final List<Map<String, Object>> rows = blocks.scopedOperations();
        assertThat(rows.get(0)).containsEntry("exScopeText", "read");
        assertThat(rows.get(1)).containsEntry("exScopeText", "none");
    }

    @Test
    void aCallNamesItsGroupAndItsArguments() {
        final CodegenOperation op = operation("get", Map.of("signatureArgsNoServer",
                List.of(Map.of("paramName", "id"))));
        op.vendorExtensions.put("op", Map.of("streamMethodName", "get_stream"));
        data.put("exampleOperation", op);
        data.put("exampleOperationGroup", Map.of("classname", "PetApi", "clientPropertyName", "pets"));
        final Map<String, Object> call = blocks.exampleCalls().get(0);
        assertThat(call).containsEntry("classname", "PetApi").containsEntry("clientPropertyName", "pets")
                .containsEntry("streamMethodName", "get_stream");
        assertThat((List<?>) java.util.Objects.requireNonNull(call.get("exArguments"))).hasSize(1);
    }

    private String argumentText(String kind, boolean optionsRequired) {
        final CodegenOperation op = operation("get", Map.of(
                "signatureArgsNoServer", List.of(Map.<String, Object>of(
                        "paramName", "id", "decidedSlot", new DecidedArgumentSlot(kind))),
                "optionsParamRequired", optionsRequired));
        data.put("exampleOperation", op);
        data.put("exampleOperationGroup", Map.of("classname", "PetApi", "clientPropertyName", "pets"));
        final List<?> arguments = (List<?>) java.util.Objects.requireNonNull(
                blocks.exampleCalls().get(0).get("exArguments"));
        return (String) java.util.Objects.requireNonNull(((Map<?, ?>) arguments.get(0)).get("exArgumentText"));
    }

    @Test
    void aPathArgumentIsPrintedByName() {
        assertThat(argumentText("path", false)).isEqualTo("id");
    }

    @Test
    void aBodyArgumentIsPrintedByName() {
        assertThat(argumentText("body", false)).isEqualTo("id");
    }

    @Test
    void aRequiredOptionsArgumentIsPrintedAsOptions() {
        assertThat(argumentText("options", true)).isEqualTo("options");
    }

    @Test
    void aDefaultedOptionsArgumentIsPrintedWithANilDefault() {
        assertThat(argumentText("options", false)).isEqualTo("options \\\\ nil");
    }

    @Test
    void aServerArgumentIsPrintedAsNothing() {
        assertThat(argumentText("server", false)).isEmpty();
    }

    @Test
    void aCallIsMissingWhenNoOperationWasChosen() {
        assertThat(blocks.binaryStreamCalls()).isEmpty();
        assertThat(blocks.jsonLinesStreamCalls()).isEmpty();
        assertThat(blocks.sseStreamCalls()).isEmpty();
        assertThat(blocks.pagedCalls()).isEmpty();
    }

    @Test
    void onlyAFirstModelThatIsNotATupleIsCopied() {
        assertThat(blocks.copiedModels()).isEmpty();
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        final CodegenProperty name = new CodegenProperty();
        name.name = "name";
        model.vars = List.of(name);
        data.put("models", List.of(Map.of("model", model)));
        assertThat(blocks.copiedModels())
                .containsExactly(Map.of("classname", "Pet", "exFirstVars", List.of(Map.of("name", "name"))));
        model.vendorExtensions.put("isTuple", true);
        assertThat(blocks.copiedModels()).isEmpty();
    }

    @Test
    void constraintChecksCarryTheirMessageAsALiteralBody() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        model.classFilename = "pet";
        model.vendorExtensions.put("constraintProps", List.of(Map.of(
                "checks", List.of(Map.of("message", "too long")), "hasNestedModel", true)));
        data.put("constraintModels", List.of(model));
        final List<?> properties = (List<?>) java.util.Objects.requireNonNull(blocks.constraintModels().get(0).get("exConstraintProps"));
        final Map<?, ?> property = (Map<?, ?>) properties.get(0);
        assertThat(property.get("exNestedModels")).isEqualTo(List.of("validate_value(field, path <> \".\")"));
        assertThat(property.get("exNestedItemModels")).isEqualTo(List.of());
        assertThat(((Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(property.get("checks"))).get(0)).get("messageBody"))
                .isEqualTo("body:too long");
    }

    @Test
    void aServerWithoutOptionalPartsPrintsNil() {
        data.put("serverConfigs", List.of(Map.of("serverUrl", "u")));
        final Map<String, Object> row = blocks.serverConfigs().get(0);
        assertThat(row).containsEntry("urlLiteral", "\"u\"").containsEntry("exDescriptionText", "nil")
                .containsEntry("exNameText", "nil").containsEntry("exNoVariablesText", "%{}")
                .containsEntry("exVariableMaps", List.of()).containsEntry("exDescriptionDocs", List.of());
    }

    @Test
    void aServerVariableWritesItsValuesAsLiterals() {
        data.put("serverConfigs", List.of(Map.of("serverUrl", "u", "serverDescription", "d", "serverName", "n",
                "hasVariables", true, "serverVariables", List.of(Map.of("varDefault", "a", "hasEnumValues", true,
                        "varEnumValues", List.of("a", "b"), "varDescription", "which")))));
        final Map<String, Object> row = blocks.serverConfigs().get(0);
        assertThat(row).containsEntry("exDescriptionDocs", List.of("doc:d")).containsEntry("exNameText", "\"n\"")
                .containsEntry("exDescriptionText", "\"d\"").containsEntry("exNoVariablesText", "");
        final Map<?, ?> variable = (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(row.get("serverVariables"))).get(0);
        assertThat(variable.get("defaultLiteral")).isEqualTo("\"a\"");
        assertThat(variable.get("exDescriptionText")).isEqualTo("\"which\"");
        assertThat(variable.get("enumValues")).isEqualTo(List.of(
                Map.of("literal", "\"a\"", "spacedComma", ", "), Map.of("literal", "\"b\"", "spacedComma", "")));
    }

    @Test
    void theManifestDescriptionIsAQuotedLiteral() {
        data.put("appName", "Pets");
        data.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> text, text -> text,
                description -> "<" + description + ">", text -> text));
        data.put("decided", DecidedClient.of(data));
        assertThat(blocks.manifestDescriptionLiteral()).isEqualTo("\"<Generated API client for Pets>\"");
    }

    @Test
    void packageLinksAreAMapOnlyWhenThereAreSome() {
        assertThat(blocks.packageLinks()).isFalse();
        data.put("manifestLinks", List.of(Map.of("label", "\"Homepage\"", "url", "\"u\"")));
        assertThat(blocks.packageLinks()).isTrue();
        assertThat(blocks.manifestLinks()).extracting(row -> row.get("spacedComma")).containsExactly("");
        assertThat(blocks.mapOpen()).isEqualTo("%{");
    }

    @Test
    void anUnsetManifestValueIsNoBlock() {
        data.put("repositoryUrl", "");
        assertThat(blocks.repositoryUrls()).isEmpty();
        data.put("repositoryUrl", "r");
        data.put("homepageUrl", "h");
        data.put("documentationUrl", "d");
        data.put("issueTrackerUrl", "i");
        data.put("repositoryUrlLiteral", "\"r\"");
        data.put("homepageUrlLiteral", "\"h\"");
        assertThat(blocks.repositoryUrls()).containsExactly("r");
        assertThat(blocks.homepageUrls()).containsExactly("h");
        assertThat(blocks.documentationUrls()).containsExactly("d");
        assertThat(blocks.issueTrackerUrls()).containsExactly("i");
        assertThat(blocks.repositoryUrlLiterals()).containsExactly("\"r\"");
        assertThat(blocks.homepageUrlLiterals()).containsExactly("\"h\"");
    }

    @Test
    void theReadmeInformationLinesAreBlocksOfTheirValues() {
        assertThat(blocks.licenses()).isEmpty();
        data.put("appSummary", "s");
        data.put("infoContactName", "n");
        data.put("infoContactEmail", "e");
        data.put("infoContactUrl", "u");
        data.put("infoTermsOfService", "t");
        data.put("licenseName", "MIT");
        assertThat(blocks.summaries()).containsExactly("s");
        assertThat(blocks.contactNames()).containsExactly("n");
        assertThat(blocks.contactEmails()).containsExactly("e");
        assertThat(blocks.contactUrls()).containsExactly("u");
        assertThat(blocks.termsOfService()).containsExactly("t");
        assertThat(blocks.licenses()).containsExactly(Map.of("name", "MIT", "exUrls", List.of()));
    }

    @Test
    void theSchemeEntriesOfTheTestSuitesCarryTheirBlocks() {
        data.put("perSchemeAuthEntries", List.of(
                Map.of("isBasic", true, "credentials", List.of(Map.of("name", "u"), Map.of("name", "p"))),
                Map.of("deviceTest", true, "metadataUrlTest", true)));
        final List<Map<String, Object>> rows = blocks.schemeEntries();
        assertThat(rows.get(0)).containsEntry("exMetadataUrlTests", List.of()).containsEntry("comma", ",");
        assertThat(rows.get(1)).containsEntry("exMetadataUrlTests", List.of(true)).containsEntry("comma", "");
    }

    @Test
    void theBasicAndDeviceSchemesAreListsOfTheirOwn() {
        assertThat(blocks.basicSchemeEntries()).isEmpty();
        assertThat(blocks.deviceSchemeEntries()).isEmpty();
        data.put("perSchemeAuthEntries", List.of(
                Map.of("isBasic", true, "module", "Login"), Map.of("deviceTest", true, "module", "Tv")));
        assertThat(blocks.basicSchemeEntries()).extracting(row -> row.get("module")).containsExactly("Login");
        assertThat(blocks.deviceSchemeEntries()).extracting(row -> row.get("module")).containsExactly("Tv");
    }

    @Test
    void theRemainingListsAreReadFromTheData() {
        data.put("petGroup", Map.of("classname", "PetApi"));
        data.put("roundTripModels", List.of("m"));
        data.put("roundTripSchemaChunks", List.of("c"));
        data.put("securitySchemeEnvVars", List.of("v"));
        data.put("authorList", List.of(Map.of("text", "A")));
        assertThat(blocks.petGroups()).containsExactly(Map.of("classname", "PetApi"));
        assertThat(blocks.roundTripModels().toString()).isEqualTo(List.of("m").toString());
        assertThat(blocks.roundTripSchemaChunks().toString()).isEqualTo(List.of("c").toString());
        assertThat(blocks.securitySchemeEnvVars().toString()).isEqualTo(List.of("v").toString());
        assertThat(blocks.authorNames()).extracting(row -> row.get("text")).containsExactly("A");
    }

    @Test
    void theAuthorsAreNamedInOneLineOnlyWhenThereAreAny() {
        assertThat(blocks.authorLines()).isEmpty();
        data.put("hasAuthors", true);
        data.put("authorList", List.of(Map.of("text", "Ann"), Map.of("text", "Bob")));
        assertThat(blocks.authorLines()).containsExactly("- Authors: Ann, Bob");
    }

    @Test
    void theClientSchemesAreListedInBackticksOnlyWhenThereAreSome() {
        assertThat(blocks.clientSchemeNote()).isEmpty();
        data.put("hasClientSchemes", true);
        data.put("clientSchemes", List.of(Map.of("snakeName", "api_key"), Map.of("snakeName", "oauth")));
        assertThat(blocks.clientSchemeNote()).isEqualTo(" (`api_key`, `oauth`)");
    }

    @Test
    void anApiWithoutASchemeSaysSoInOneSentence() {
        assertThat(blocks.schemelessApiLines())
                .containsExactly("This API declares no security scheme, so there are no credential variables.");
        data.put("hasSecuritySchemeEnvVars", true);
        assertThat(blocks.schemelessApiLines()).isEmpty();
    }

    @Test
    void theDeviceAndDigestParagraphsAreWrittenOnlyForTheirSchemes() {
        assertThat(blocks.oauthDeviceLines()).isEmpty();
        assertThat(blocks.digestLines()).isEmpty();
        data.put("hasOAuth2DeviceAuthorization", true);
        data.put("hasDigestAuth", true);
        assertThat(blocks.oauthDeviceLines()).hasSize(1);
        assertThat(blocks.oauthDeviceLines().getFirst()).startsWith("The device authorization flow (RFC 8628)");
        assertThat(blocks.digestLines()).hasSize(1);
        assertThat(blocks.digestLines().getFirst()).startsWith("HTTP Digest schemes get a DigestAuthenticator");
    }

    @Test
    void theUsageExampleClosesTheClientOnlyWithoutAnExample() {
        data.put("moduleName", "Petstore");
        data.put("clientClassName", "Client");
        assertThat(blocks.closeWithoutExampleLines()).containsExactly(":ok = Petstore.Client.close(client)");
        data.put("hasExampleOperation", true);
        assertThat(blocks.closeWithoutExampleLines()).isEmpty();
    }
}
