package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

class NodeSupportBlocksTest {

    private static final NodeSupportBlocks BLOCKS = new NodeSupportBlocks(
            new DocText(NodeModelDescriptor.DESCRIPTOR), v -> "'" + v + "'");

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    @Test
    void theFirstSchemeIsTheExampleCredential() {
        final Map<String, Object> data = new HashMap<>(Map.of("hasClientSchemes", true,
                "clientSchemes", List.of(Map.of("paramName", "a"), Map.of("paramName", "b"))));
        BLOCKS.client(data);
        assertEquals(List.of(Map.of("paramName", "a")), data.get("firstClientSchemes"));
        assertEquals("a: schemeAuthenticator", data.get("firstSchemeArgument"));
    }

    @Test
    void theClientExampleArgumentFollowsTheSchemesAndTheOwnCredential() {
        final List<?> schemes = List.of(Map.of("paramName", "a"));
        assertEquals("a: schemeAuthenticator", NodeSupportBlocks.firstSchemeArgument(schemes, true));
        assertEquals("a: schemeAuthenticatorauthenticator", NodeSupportBlocks.firstSchemeArgument(schemes, false));
        assertEquals("", NodeSupportBlocks.firstSchemeArgument(List.of(), true));
        assertEquals("authenticator", NodeSupportBlocks.firstSchemeArgument(List.of(), false));
    }

    @Test
    void theClientAuthMethodIsExportedForEitherFlow() {
        final Map<String, Object> data = new HashMap<>(Map.of("hasOAuth2Password", true));
        BLOCKS.barrel(data);
        assertEquals(YES, data.get("barrelClientAuthMethodBlocks"));
        assertEquals(YES, data.get("barrelOAuth2PasswordBlocks"));
        assertEquals(NO, data.get("barrelBasicAuthBlocks"));
    }

    @Test
    void aServerWithoutVariablesIsPlain() {
        final Map<String, Object> data = new HashMap<>(Map.of("serverConfigs", List.of(
                Map.of("serverIndex", 0, "serverUrl", "https://a", "serverUrlLiteral", "https://a/\\'", "serverName", "main"))));
        BLOCKS.servers(data);
        assertEquals(List.of(Map.of("serverIndex", 0, "serverUrl", "https://a", "serverUrlLiteral", "https://a/\\'", "descriptionLines", List.of(),
                "descriptionValue", "null", "nameValue", "'main'", "plainBlocks", YES,
                "variableBlocks", List.of())), data.get("serverRows"));
    }

    @Test
    void theServerVariableImportIsNamedOnlyWhenAServerHasVariables() {
        final Map<String, Object> with = new HashMap<>(Map.of("hasAnyServerVariables", true));
        BLOCKS.servers(with);
        assertEquals(", ServerVariable", with.get("serverVariableImport"));
        final Map<String, Object> without = new HashMap<>(Map.of("hasAnyServerVariables", false));
        BLOCKS.servers(without);
        assertEquals("", without.get("serverVariableImport"));
    }

    @Test
    void aServerVariableListsItsAllowedValues() {
        final Map<String, Object> data = new HashMap<>(Map.of("serverConfigs", List.of(
                Map.of("serverIndex", 0, "serverUrl", "https://{env}", "hasVariables", true,
                        "serverVariables", List.of(Map.of("varName", "env", "varNameLiteral", "e\\'nv", "varDefault", "dev",
                                "hasEnumValues", true, "varEnumValues", List.of("dev", "prod")))))));
        BLOCKS.servers(data);
        final Map<?, ?> row = (Map<?, ?>) ((List<?>) data.getOrDefault("serverRows", List.of())).get(0);
        assertEquals(List.of(Map.of("variables", List.of(Map.of("varNameLiteral", "e\\'nv", "defaultValue", "'dev'",
                "descriptionValue", "null", "enumValues", "'dev', 'prod'", "separator", "")))),
                row.get("variableBlocks"));
    }

    @Test
    void theManifestNamesTheLicenseFileWhenNoIdentifierIsKnown() {
        final Map<String, Object> data = new HashMap<>(Map.of("npmName", "pets"));
        BLOCKS.manifest(data);
        assertEquals("SEE LICENSE IN LICENSE", data.get("manifestLicense"));
    }

    @Test
    void theManifestLicenseIsTheSpdxIdentifierOrTheLicenseFile() {
        final Map<String, Object> spdx = new HashMap<>(Map.of("licenseIsSpdx", true, "licenseId", "MIT"));
        BLOCKS.manifest(spdx);
        assertEquals("MIT", spdx.get("manifestLicense"));
        final Map<String, Object> file = new HashMap<>(Map.of("licenseIsSpdx", false, "licenseId", "MIT"));
        BLOCKS.manifest(file);
        assertEquals("SEE LICENSE IN LICENSE", file.get("manifestLicense"));
    }

    @Test
    void aSchemaErrorPassesItsStatusOnlyToAFamilyParent() {
        assertEquals("statusCode, ", NodeSupportBlocks.superStatusArgument(true));
        assertEquals("", NodeSupportBlocks.superStatusArgument(false));
    }

    @Test
    void aCheckIsOfExactlyOneKind() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Item";
        final Map<String, Object> check = new HashMap<>(Map.of("keyword", "maxLength", "message", "too long"));
        final Map<String, Object> property = new HashMap<>(Map.of("name", "id", "checks", List.of(check)));
        model.vendorExtensions.put("constraintProps", List.of(property));
        BLOCKS.constraints(new HashMap<>(Map.of("constraintModels", List.of(model))));
        assertEquals(YES, check.get("maxLengthBlocks"));
        assertEquals(NO, check.get("minLengthBlocks"));
        assertEquals("'too long'", check.get("messageLiteral"));
        assertEquals("'id'", property.get("nameLiteral"));
        assertEquals(List.of(), property.get("nestedModels"));
    }

    @Test
    void aSchemeAuthenticatorSeparatesItsParameters() {
        final Map<String, Object> context = new HashMap<>(Map.of("constructorParams", List.of(
                Map.of("name", "host", "type", "string"),
                Map.of("name", "token", "type", "string", "optional", "true"))));
        NodeSupportBlocks.schemeAuthenticator(context);
        assertEquals(List.of(
                Map.of("name", "host", "type", "string", "optionalMark", "", "separator", ", "),
                Map.of("name", "token", "type", "string", "optionalMark", "?", "separator", "")),
                context.get("parameterRows"));
        assertEquals(NO, context.get("metadataUrlBlocks"));
    }

    @Test
    void theExampleCallFollowsTheReturnType() {
        final CodegenOperation op = new CodegenOperation();
        op.nickname = "listPets";
        final Map<String, Object> data = new HashMap<>(Map.of("hasExampleOperation", true,
                "exampleOperation", op, "exampleOperationGroup", Map.of("clientPropertyName", "pets")));
        BLOCKS.tests(data);
        assertEquals(List.of(Map.of("nickname", "listPets", "clientPropertyName", "pets", "returnsBlocks", NO,
                "voidBlocks", YES)), data.get("exampleCalls"));
        assertEquals(List.of(), data.get("closeOnlyLines"));
    }

    @Test
    void theMethodsOfAGroupAreListedWithTheirVariants() {
        final CodegenOperation paged = new CodegenOperation();
        paged.nickname = "list";
        paged.vendorExtensions.put("op", Map.of("hasPagesMethod", true, "pagesMethodName", "listPages",
                "pageFetchName", "listPage", "httpInfoName", "listWithHttpInfo", "asRequestName", "listAsRequest",
                "hasStreamingResponse", true, "streamingResponseName", "listWithStreamingResponse", "pagination", Map.of("isUrlPaged", true)));
        final CodegenOperation stream = new CodegenOperation();
        stream.vendorExtensions.put("op", Map.of("streamOnly", true, "streamMethodName", "watch",
                "asRequestName", "watchAsRequest"));
        final Map<String, Object> group = new HashMap<>(Map.of("operation", List.of(paged, stream),
                "clientPropertyName", "pets", "apiInterfaceName", "PetApiInterface"));
        final Map<String, Object> data = new HashMap<>(Map.of("apiInfo",
                Map.of("apis", List.of(Map.of("operations", group)))));
        BLOCKS.tests(data);
        assertEquals(List.of("list", "listWithHttpInfo", "listAsRequest", "listWithStreamingResponse", "listPages",
                "watch", "watchAsRequest"), group.get("nodeListedMethods"));
        assertEquals(List.of("list", "listWithHttpInfo", "listAsRequest", "listWithStreamingResponse", "listPages",
                "listPage", "watch", "watchAsRequest"),
                group.get("nodeClassMethods"));
        assertEquals(List.of(Map.of("clientPropertyName", "pets", "classname", "",
                "apiInterfaceName", "PetApiInterface", "classFilename", "",
                "nickname", "list")), data.get("firstApis"));
    }
}
