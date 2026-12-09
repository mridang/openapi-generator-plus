package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen.SchemeAuthSpec;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Validates the literal and constant-name rendering that the Ruby templates and
 * authenticator wrappers use for spec text, so a legal header, query or enum
 * value never breaks the generated source.
 */
class BetterRubyCodegenTest {

    @Test
    void aPropertyNamedAsADryStructOrObjectMemberIsEscapedWithItsWireNameKept() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("_attributes", codegen.toVarName("attributes"));
        assertEquals("_send", codegen.toVarName("send"));
        assertEquals("name", codegen.toVarName("name"));
    }

    @Test
    void aKeywordThatIsALegalReaderStaysPlainAsAPropertyName() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("and", codegen.toVarName("and"));
        assertEquals("return", codegen.toVarName("return"));
        assertEquals("_class", codegen.toVarName("class"));
    }

    @Test
    void aBooleanEnumConstantTakesATrailingUnderscore() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("TRUE_", codegen.toEnumVarName("true", "String"));
        assertEquals("FALSE_", codegen.toEnumVarName("false", "String"));
    }

    @Test
    void aModelFileIsTheSnakeCaseOfItsClassName() {
        assertEquals("pet_status", new BetterRubyCodegen().toModelFilename("PetStatus"));
    }

    @Test
    void anEnumOfAnEscapedPropertyIsNamedFromItsWireNameSoItIsAValidConstant() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        final org.openapitools.codegen.CodegenProperty prop =
                new org.openapitools.codegen.CodegenProperty();
        prop.name = "_method";
        prop.baseName = "method";
        assertEquals("MethodEnum", codegen.toEnumName(prop));
    }

    @Test
    void anEnumOfAnEscapedInheritedMemberIsNamedInPascalCase() {
        final org.openapitools.codegen.CodegenProperty prop =
                new org.openapitools.codegen.CodegenProperty();
        prop.name = "_to_h";
        prop.baseName = "to_h";
        assertEquals("ToHEnum", new BetterRubyCodegen().toEnumName(prop));
    }

    @Test
    void anEnumOfAFieldThatStartsWithAnUnderscoreIsAConstant() {
        final org.openapitools.codegen.CodegenProperty prop =
                new org.openapitools.codegen.CodegenProperty();
        prop.name = "__refvalue";
        prop.baseName = "__refvalue";
        assertEquals("RefvalueEnum", new BetterRubyCodegen().toEnumName(prop));
    }

    @Test
    void quoteInAnApiKeyNameIsEscaped() {
        assertEquals("'X-Api\\'Key'", BetterRubyCodegen.toRubyStringLiteral("X-Api'Key"));
    }

    @Test
    void backslashInAnApiKeyNameIsEscaped() {
        assertEquals("'a\\\\b'", BetterRubyCodegen.toRubyStringLiteral("a\\b"));
    }

    @Test
    void interpolationSigilsStayLiteralInSingleQuotes() {
        assertEquals("'#{x} $eq'", BetterRubyCodegen.toRubyStringLiteral("#{x} $eq"));
    }

    @Test
    void controlCharacterSwitchesToADoubleQuotedLiteralThatEscapesInterpolation() {
        assertEquals("\"a\\tb\\#{x}\"", BetterRubyCodegen.toRubyStringLiteral("a\tb#{x}"));
    }

    @Test
    void otherControlCharactersUseABracedUnicodeEscape() {
        assertEquals("\"a\\u{1}b\"", BetterRubyCodegen.toRubyStringLiteral("a\u0001b"));
    }

    @Test
    void escapingForASingleQuotedLiteralRoundTrips() {
        final String raw = "it's a\\b";
        assertEquals(raw, BetterRubyCodegen.unescapeSingleQuoted(BetterRubyCodegen.escapeSingleQuoted(raw)));
    }

    @Test
    void aWordWithABraceInADocCommentIsSetInCodeFont() {
        assertEquals(
                "id of <tt>#{petId}</tt> and <tt>{x}.</tt>",
                BetterRubyCodegen.escapeYardLinkBraces("id of #{petId} and {x}."));
    }

    @Test
    void aDocCommentWithoutBracesIsUnchanged() {
        assertEquals(
                "plain 'text' & more", BetterRubyCodegen.escapeYardLinkBraces("plain 'text' & more"));
    }

    @Test
    void constantNamesAreUpperCaseIdentifiers() {
        assertEquals("A_B", BetterRubyCodegen.toRubyConstantName("a-b"));
        assertEquals("O_CLOCK", BetterRubyCodegen.toRubyConstantName("o'clock"));
    }

    @Test
    void aDigitLeadingConstantNameGetsALetterPrefix() {
        assertEquals("N2FA", BetterRubyCodegen.toRubyConstantName("2fa"));
    }

    @Test
    void aValueWithNoIdentifierCharactersTakesTheEmptyName() {
        assertEquals("EMPTY", BetterRubyCodegen.toRubyConstantName("@@"));
    }

    @Test
    void aParameterNamedLikeAnInjectedArgumentGetsASuffix() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("options_param", codegen.toParamName("options"));
        assertEquals("server_param", codegen.toParamName("server"));
        assertEquals("path_param", codegen.toParamName("path"));
        assertEquals("request_content_type_param", codegen.toParamName("requestContentType"));
    }

    @Test
    void anOrdinaryParameterNameKeepsItsName() {
        assertEquals("pet_id", new BetterRubyCodegen().toParamName("petId"));
    }

    @Test
    void aParameterNamedLikeAPerCallOptionGetsASuffix() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("timeout_param", codegen.toParamName("timeout"));
        assertEquals("headers_param", codegen.toParamName("headers"));
        assertEquals("max_retries_param", codegen.toParamName("maxRetries"));
        assertEquals("raw_query_param", codegen.toParamName("rawQuery"));
    }

    @Test
    void manifestMetadataOptionsReachTheTemplatesAsQuoteSafeLiterals() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.additionalProperties().put("authors", "Ada L., Bob O'Neil");
        codegen.additionalProperties().put("repositoryUrl", "https://example.test/o'r");
        codegen.additionalProperties().put("homepageUrl", "  ");
        codegen.processOpts();

        final Map<String, Object> props = codegen.additionalProperties();
        assertEquals(
                List.of(Map.of("name", "Ada L."), Map.of("name", "Bob O\\'Neil")),
                props.get("authorList"));
        assertEquals("https://example.test/o\\'r", props.get("repositoryUrlLiteral"));
        assertFalse(props.containsKey("homepageUrl"));
        assertFalse(props.containsKey("documentationUrl"));
    }

    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterRubyCodegen().mintsOptionsForEveryOperation());
    }

    private static final String PAGED_REQUIRED_SPEC =
            String.join(
                    "\n",
                    "openapi: 3.0.3",
                    "info: {title: Paged, version: '1'}",
                    "paths:",
                    "  /items:",
                    "    get:",
                    "      operationId: listItems",
                    "      x-fern-pagination: {cursor: $request.cursor, next_cursor: $response.next, results: $response.rows}",
                    "      parameters:",
                    "        - {name: owner, in: query, required: true, schema: {type: string}}",
                    "        - {name: cursor, in: query, required: false, schema: {type: string}}",
                    "      responses:",
                    "        '200': {description: ok, content: {application/json: {schema: {type: object, properties: {rows: {type: array, items: {type: string}}, next: {type: string}}}}}}",
                    "");

    /** The copy of a paged options object names each required keyword at its call, so Steep sees it. */
    @Test
    void aPagedOptionsCopyNamesEveryRequiredKeywordAtTheCall(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, PAGED_REQUIRED_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertTrue(anyLineIs(out, "owner: @owner,"), "copy_with names the required owner keyword");
        assertFalse(anyLineIs(out, "members = {"), "copy_with no longer splats a members hash");
    }

    /** A union is a module, so a model built from an allOf of a union names no superclass. */
    @Test
    void anAllOfOfAUnionNamesNoSuperclass(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    Cat: {type: object, properties: {kind: {type: string}}}\n"
                        + "    Dog: {type: object, properties: {kind: {type: string}}}\n"
                        + "    Pet:\n      oneOf:\n        - $ref: '#/components/schemas/Cat'\n"
                        + "        - $ref: '#/components/schemas/Dog'\n"
                        + "      discriminator:\n        propertyName: kind\n"
                        + "        mapping:\n          cat: '#/components/schemas/Cat'\n"
                        + "          dog: '#/components/schemas/Dog'\n"
                        + "    Single:\n      allOf:\n        - $ref: '#/components/schemas/Pet'\n");
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertFalse(anyLineIs(out, "class Single < Pet"), "the struct does not inherit from a module");
    }

    /** A model with no properties types its empty maps, and a const default names the nested enum. */
    @Test
    void anEmptyModelTypesItsMapsAndAConstDefaultNamesTheNestedEnum(@TempDir Path tmp)
            throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    Either: {oneOf: [{type: string}, {type: integer}]}\n"
                        + "    Bare: {$ref: '#/components/schemas/Either', description: d}\n"
                        + "    Holder:\n      type: object\n      required: [tag]\n      properties:\n"
                        + "        tag:\n          anyOf:\n"
                        + "            - {type: string, const: fixed, default: fixed}\n"
                        + "            - {type: 'null'}\n");
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertTrue(anyLineIs(out, "ATTRIBUTE_MAP = {}.freeze #: Hash[Symbol, String]"), "typed map");
        assertFalse(anyLineIs(out, "attribute :tag, Types::Any.default(HolderTagEnum::FIXED)"),
                "the default names the enum by its class, not the model name glued to it");
    }

    private static boolean anyLineIs(Path out, String text) throws IOException {
        try (Stream<Path> files = Files.walk(out)) {
            for (final Path file : files.filter(Files::isRegularFile).collect(Collectors.toList())) {
                for (final String line : Files.readAllLines(file)) {
                    if (line.trim().equals(text)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String renderScheme(SchemeAuthSpec spec, OpenAPI openApi, Path outputDir) {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.setOutputDir(outputDir.toString());
        codegen.processOpts();
        codegen.processOpenAPI(openApi);
        return codegen.renderSchemeAuthenticator(spec);
    }

    private static OpenAPI apiWith(Map<String, SecurityScheme> schemes) {
        final OpenAPI openApi = new OpenAPI();
        openApi.setInfo(new io.swagger.v3.oas.models.info.Info().title("Acme SDK").version("1"));
        openApi.setComponents(new Components().securitySchemes(schemes));
        return openApi;
    }

    @Test
    void aBearerSchemeNamesItsOwnVariableAndTakesAProviderAfterIt(@TempDir Path outputDir) {
        final SecurityScheme bearer = new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer");
        final SchemeAuthSpec spec =
                new SchemeAuthSpec(
                        "serviceToken", "ServiceToken", "", "BearerAuthenticator", false,
                        List.of("host", "token"), null, null, null, null, null, null, null);
        final String source = renderScheme(spec, apiWith(Map.of("serviceToken", bearer)), outputDir);
        assertTrue(source.contains("def initialize(host, token = nil, token_provider: nil, env: ENV)"), source);
        assertTrue(source.contains("token_env: 'ACME_TOKEN'"), source);
        assertTrue(source.contains("env: env"), source);
    }

    @Test
    void twoSchemesWithTheSameFieldReadVariablesNamedAfterTheirScheme(@TempDir Path outputDir) {
        final SecurityScheme basic = new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic");
        final OpenAPI openApi = apiWith(Map.of("shopBasic", basic, "adminBasic", basic));
        final SchemeAuthSpec spec =
                new SchemeAuthSpec(
                        "adminBasic", "AdminBasic", "", "BasicAuthenticator", false,
                        List.of("host", "username", "password"), null, null, null, null, null, null, null);
        final String source = renderScheme(spec, openApi, outputDir);
        assertTrue(source.contains("def initialize(host, username = nil, password = nil, env: ENV)"), source);
        assertTrue(source.contains("username_env: 'ACME_ADMIN_BASIC_USERNAME'"), source);
        assertTrue(source.contains("password_env: 'ACME_ADMIN_BASIC_PASSWORD'"), source);
    }

    @Test
    void anApiKeySchemeNamesItsOwnVariable(@TempDir Path outputDir) {
        final SecurityScheme key =
                new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-Api-Key");
        final SchemeAuthSpec spec =
                new SchemeAuthSpec(
                        "apiKeyHeader", "ApiKeyHeader", "", "ApiKeyAuthenticator", false,
                        List.of("host", "apiKey"), "X-Api-Key", "HEADER", null, null, null, null, null);
        final String source = renderScheme(spec, apiWith(Map.of("apiKeyHeader", key)), outputDir);
        assertTrue(source.contains("def initialize(host, api_key = nil, env: ENV)"), source);
        assertTrue(source.contains("api_key_env: 'ACME_API_KEY'"), source);
    }

    @Test
    void anOAuthSchemeResolvesEachCredentialBeforeItCallsTheBase(@TempDir Path outputDir) {
        final SecurityScheme oauth =
                new SecurityScheme()
                        .type(SecurityScheme.Type.OAUTH2)
                        .flows(
                                new io.swagger.v3.oas.models.security.OAuthFlows()
                                        .clientCredentials(
                                                new io.swagger.v3.oas.models.security.OAuthFlow()
                                                        .tokenUrl("https://auth.example.test/token")));
        final SchemeAuthSpec spec =
                new SchemeAuthSpec(
                        "machineAuth", "MachineAuth", "ClientCredentials",
                        "OAuth2ClientCredentialsAuthenticator", true,
                        List.of("host", "clientId", "clientSecret"), null, null,
                        "https://auth.example.test/token", null, null, null, null);
        final String source = renderScheme(spec, apiWith(Map.of("machineAuth", oauth)), outputDir);
        assertTrue(source.contains("def initialize(host, client_id = nil, client_secret = nil, env: ENV)"), source);
        assertTrue(
                source.contains("client_id = require_credential(client_id, 'ACME_CLIENT_ID', 'client_id', env)"),
                source);
        assertTrue(
                source.contains(
                        "client_secret = require_credential(client_secret, 'ACME_CLIENT_SECRET', 'client_secret', env)"),
                source);
    }

    @Test
    void theClientTakesOneKeywordCredentialPerSchemeNamedAfterIt(@TempDir Path outputDir) {
        final SecurityScheme http = new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer");
        final java.util.LinkedHashMap<String, SecurityScheme> schemes = new java.util.LinkedHashMap<>();
        schemes.put("petStoreBearer", http);
        schemes.put("admin-basic", http);
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.setOutputDir(outputDir.toString());
        codegen.processOpts();
        codegen.processOpenAPI(apiWith(schemes));

        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> client =
                (List<Map<String, Object>>) codegen.additionalProperties().get("clientSchemes");
        assertNotNull(client);
        assertEquals(
                List.of("petStoreBearer=pet_store_bearer", "admin-basic=admin_basic"),
                client.stream()
                        .map(e -> e.get("schemeId") + "=" + e.get("argName"))
                        .collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aCredentialNamedLikeAKeywordOrAnotherArgumentGetsASuffix() {
        final List<Map<String, Object>> schemes = new java.util.ArrayList<>();
        for (final String id : List.of("end", "authenticator", "transportOptions", "a-b", "a_b")) {
            schemes.add(new java.util.HashMap<>(Map.of("schemeId", id)));
        }

        BetterRubyCodegen.nameCredentialArguments(schemes, "end"::equals);

        assertEquals(
                List.of(
                        "end_credential",
                        "authenticator_credential",
                        "transport_options_credential",
                        "a_b",
                        "a_b_credential"),
                schemes.stream().map(e -> e.get("argName")).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void anOptionsObjectNeverCarriesAnAuthenticator(@TempDir Path outputDir) {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "addThing";
        op.hasAuthMethods = true;
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.setOutputDir(outputDir.toString());
        codegen.processOpts();

        final String source = codegen.generateOptionsFileContent(op, List.of(), "AddThingOptions");

        assertFalse(source.contains("auth"), source);
        assertTrue(source.contains("attr_reader :timeout, :headers, :max_retries, :raw_query"), source);
    }

  @Test
  void anArrayOfAnInlineEnumIsTypedAsAnArrayOfTheModelsEnum() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    modes.setDefault(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ObjectSchema defaults =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    defaults.addProperty("modes", modes);
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertFalse(property.isEnum);
    org.junit.jupiter.api.Assertions.assertEquals(
        "Array<Defaults::ModesEnum>", property.dataType);
    org.junit.jupiter.api.Assertions.assertTrue(
        property.defaultValue.startsWith("[Defaults::ModesEnum::"), property.defaultValue);
  }

  @Test
  void anInlineEnumArrayKeepsTheScalarTypeOfItsMembers() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    final io.swagger.v3.oas.models.media.ObjectSchema defaults =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    defaults.addProperty("modes", modes);
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertEquals(
        "String", property.vendorExtensions.get("enumMemberType"));
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final String union = java.util.Objects.requireNonNull(
        RubyModelDescriptor.DESCRIPTOR.defaultForm(ModelDescriptor.DefaultForm.UNION));
    org.junit.jupiter.api.Assertions.assertEquals("'high'", union.replace("{1}", "'high'"));
    org.junit.jupiter.api.Assertions.assertEquals("7", union.replace("{1}", "7"));
  }

  @Test
  void theFaradayStubIsEmittedWhetherOrNotTestsAre(@TempDir Path outputDir) {
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    codegen.setOutputDir(outputDir.toString());
    codegen.additionalProperties().put("generateTests", false);
    codegen.processOpts();

    org.junit.jupiter.api.Assertions.assertTrue(
        codegen.supportingFiles().stream()
            .anyMatch(f -> "faraday_rbs.mustache".equals(f.getTemplateFile())),
        "a client without generated tests still ships sig/faraday.rbs");
  }

  @Test
  void keywordEnumConstantsAreNotUnderscorePrefixed() {
    assertEquals("CLASS", new BetterRubyCodegen().toEnumVarName("class", "String"));
  }

    @Test
    void aModelNameThatContainsObjectKeepsItsNameInRbs() {
        assertEquals(
                "AuditLogObjectChangeResponse",
                BetterRubyCodegen.replaceWord("AuditLogObjectChangeResponse", "Object", "untyped"));
        assertEquals(
                "ResolvedObjectsResponse",
                BetterRubyCodegen.replaceWord("ResolvedObjectsResponse", "Object", "untyped"));
    }

    @Test
    void aWholeObjectTypeInAGenericBecomesUntyped() {
        assertEquals(
                "Hash[String, untyped]",
                BetterRubyCodegen.replaceWord("Hash[String, Object]", "Object", "untyped"));
    }

    @Test
    void anEmptyMapDefaultIsBoundToALocalAnnotatedWithItsType() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(new OpenAPI());
        final io.swagger.v3.oas.models.media.MapSchema map =
                new io.swagger.v3.oas.models.media.MapSchema();
        map.setAdditionalProperties(new io.swagger.v3.oas.models.media.IntegerSchema());
        map.setDefault(Map.of());

        final org.openapitools.codegen.CodegenProperty property =
                codegen.fromProperty("counters", map, true, false);

        assertEquals("counters_default.freeze", property.defaultValue);
        assertEquals(
                "counters_default = {} #: Hash[String, Integer]",
                property.vendorExtensions.get("defaultPrelude"));
    }

    @Test
    void anEmptyArrayDefaultIsBoundToALocalAnnotatedWithItsType() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(new OpenAPI());
        final io.swagger.v3.oas.models.media.ArraySchema array =
                new io.swagger.v3.oas.models.media.ArraySchema();
        array.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        array.setDefault(List.of());

        final org.openapitools.codegen.CodegenProperty property =
                codegen.fromProperty("tags", array, true, false);

        assertEquals("tags_default.freeze", property.defaultValue);
        assertEquals(
                "tags_default = [] #: Array[String]",
                property.vendorExtensions.get("defaultPrelude"));
    }

    @Test
    void aNonEmptyMapDefaultIsWrittenInlineWithoutAPrelude() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(new OpenAPI());
        final io.swagger.v3.oas.models.media.MapSchema map =
                new io.swagger.v3.oas.models.media.MapSchema();
        map.setAdditionalProperties(new io.swagger.v3.oas.models.media.IntegerSchema());
        map.setDefault(Map.of("a", 1));

        final org.openapitools.codegen.CodegenProperty property =
                codegen.fromProperty("counters", map, true, false);

        assertEquals("{ 'a' => 1 }.freeze", property.defaultValue);
        assertEquals(null, property.vendorExtensions.get("defaultPrelude"));
    }

    private static BetterRubyCodegen codegenWithModels() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(new OpenAPI());
        return codegen;
    }

    private static final String MODEL_PATH = "lib/petstore/client/models/pet.rb";

    private static final String MODEL_TEXT =
            "# frozen_string_literal: true\n"
                    + "\n"
                    + "# Generated by: https://openapi-generator.tech\n"
                    + "require 'bigdecimal'\n"
                    + "require 'date'\n"
                    + "require 'dry-struct'\n"
                    + "require 'iso8601'\n"
                    + "require 'time'\n"
                    + "require 'tod'\n"
                    + "require_relative '../types'\n"
                    + "require_relative 'availability'\n"
                    + "require 'petstore/client/models/vehicle'\n"
                    + "\n"
                    + "# :nodoc:\n"
                    + "module Petstore::Client\n"
                    + "  module Models\n"
                    + "    class Pet < Dry::Struct\n"
                    + "      attribute :name, Types::String\n"
                    + "    end\n"
                    + "  end\n"
                    + "end\n";

    @Test
    void aModelFileIsClaimedForImportDerivation() {
        assertNotNull(codegenWithModels().importDelimiters(MODEL_PATH));
    }

    @Test
    void anApiFileIsNotClaimedForImportDerivation() {
        assertEquals(
                null,
                codegenWithModels().importDelimiters("lib/petstore/client/api/pet_api.rb"));
    }

    @Test
    void aTestFileIsNotClaimedForImportDerivation() {
        assertEquals(null, codegenWithModels().importDelimiters("test/models/pet_test.rb"));
    }

    @Test
    void aSignatureFileIsNotClaimedForImportDerivation() {
        assertEquals(
                null, codegenWithModels().importDelimiters("sig/petstore/client/models/pet.rbs"));
    }

    @Test
    void aLibraryRequireIsFormattedWithRequire() {
        assertEquals("require 'bigdecimal'", codegenWithModels().formatImportLine("bigdecimal"));
    }

    @Test
    void aDotRelativePathIsFormattedWithRequireRelative() {
        assertEquals(
                "require_relative '../types'", codegenWithModels().formatImportLine("../types"));
    }

    @Test
    void presentImportsReadsEveryRequireOfTheBlock() {
        assertEquals(
                Set.of(
                        "bigdecimal",
                        "date",
                        "dry-struct",
                        "iso8601",
                        "time",
                        "tod",
                        "../types",
                        "./availability",
                        "petstore/client/models/vehicle"),
                codegenWithModels().presentImports(MODEL_PATH, MODEL_TEXT));
    }

    @Test
    void anUnusedLibraryRequireIsDroppedFromTheBlock() {
        final String rewritten = rewriteDerived(MODEL_PATH, MODEL_TEXT);

        assertFalse(rewritten.contains("require 'bigdecimal'"));
    }

    @Test
    void aRequireThatTheFileNeedsIsAddedToTheBlock() {
        final String text =
                MODEL_TEXT.replace("require 'bigdecimal'\n", "")
                        .replace(
                                "attribute :name, Types::String",
                                "attribute :name, Types::String\n                  attribute :ip, Types::Any.default(IPAddr.new('::1'))");

        final String rewritten = rewriteDerived(MODEL_PATH, text);

        assertTrue(rewritten.contains("require 'ipaddr'\n"));
    }

    @Test
    void theRewrittenBlockKeepsTheWrittenOrderAndTheRestOfTheFileIsUnchanged() {
        final String expected =
                "# frozen_string_literal: true\n"
                        + "\n"
                        + "# Generated by: https://openapi-generator.tech\n"
                        + "require 'date'\n"
                        + "require 'dry-struct'\n"
                        + "require 'iso8601'\n"
                        + "require 'time'\n"
                        + "require 'tod'\n"
                        + "require_relative '../types'\n"
                        + "require_relative 'availability'\n"
                        + "require 'petstore/client/models/vehicle'\n"
                        + "\n"
                        + "# :nodoc:\n"
                        + "module Petstore::Client\n"
                        + "  module Models\n"
                        + "    class Pet < Dry::Struct\n"
                        + "      attribute :name, Types::String\n"
                        + "    end\n"
                        + "  end\n"
                        + "end\n";

        assertEquals(expected, rewriteDerived(MODEL_PATH, MODEL_TEXT));
    }

    @Test
    void aSiblingRequireIsKeptEvenWhenTheFileDoesNotNameIt() {
        assertTrue(rewriteDerived(MODEL_PATH, MODEL_TEXT).contains("require_relative 'availability'"));
    }

    /** Derives the imports of a claimed file the way the post-process pass does, then rewrites it. */
    private static String rewriteDerived(String path, String text) {
        final BetterRubyCodegen codegen = codegenWithModels();
        final ImportDeriver deriver =
                new ImportDeriver(
                        Map.of(),
                        RubyModelDescriptor.DESCRIPTOR.importFor(),
                        codegen.neverDropImports(),
                        Objects.requireNonNull(codegen.importDelimiters(path)));
        return codegen.rewriteImportBlock(path, text, deriver.derive(text));
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    final ModelDescriptor ruby = RubyModelDescriptor.DESCRIPTOR;
    assertEquals("Integer", ruby.scalarText(ScalarKind.INT32));
    assertEquals("Integer", ruby.scalarText(ScalarKind.INT64));
    assertEquals("Float", ruby.scalarText(ScalarKind.FLOAT64));
    assertEquals("bool", ruby.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.BOOL));
    assertEquals("String", ruby.scalarText(ScalarKind.STRING));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

    /* Ruby style puts an underscore after every third digit of a whole number of five or more digits. */
    @Test
    void aWholeNumberIsGroupedByThrees() {
        assertEquals("9_000_000_000", BetterRubyCodegen.rubyNumberLiteral("9000000000"));
    }

    /* A long literal is grouped in one pass; a regex per group recursed and overflowed the stack. */
    @Test
    void aLongWholeNumberIsGroupedWithoutOverflowing() {
        String digits = "7".repeat(100_000);

        assertEquals(100_000 + 33_333, BetterRubyCodegen.rubyNumberLiteral(digits).length());
    }
  @Test

  void anArrayOfArraysOfAnInlineEnumKeepsTheScalarMemberTypeAndNamesTheClassAtTheLeaf() {
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    model.classname = "Document";
    final Map<String, Object> values = Map.of("values", List.of("email"));
    final org.openapitools.codegen.CodegenProperty leaf = new org.openapitools.codegen.CodegenProperty();
    leaf.dataType = "String";
    leaf.allowableValues = values;
    final org.openapitools.codegen.CodegenProperty inner = new org.openapitools.codegen.CodegenProperty();
    inner.isArray = true;
    inner.isContainer = true;
    inner.dataType = "Array<String>";
    inner.items = leaf;
    inner.allowableValues = values;
    final org.openapitools.codegen.CodegenProperty outer = new org.openapitools.codegen.CodegenProperty();
    outer.isArray = true;
    outer.isContainer = true;
    outer.isEnum = true;
    outer.enumName = "Signers";
    outer.dataType = "Array<String>";
    outer.items = inner;
    codegen.postProcessModelProperty(model, outer);
    assertEquals("String", outer.vendorExtensions.get("enumMemberType"));
    assertEquals(
        "Document::Signers", outer.items.items.vendorExtensions.get("docEnumClass"));
    assertEquals("Array<Array<Document::Signers>>", outer.dataType);
  }

  @Test
  @DisplayName("a model named like a Ruby class the signatures use takes the Model suffix")
  void aModelNamedLikeARubyClassGetsThePrefix() {
    final BetterRubyCodegen codegen = new BetterRubyCodegen();
    assertEquals("ArrayModel", codegen.toModelName("Array"));
    assertEquals("HashModel", codegen.toModelName("Hash"));
    assertEquals("File", codegen.toModelName("File"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("a free-form map value is untyped in the RBS signature")
  void aFreeFormMapValueIsUntyped() {
    assertEquals("untyped", new BetterRubyCodegen().docUntypedValueType());
  }

  @Test
  @DisplayName("a property named raise is escaped so it does not shadow Kernel#raise")
  void aPropertyNamedRaiseIsEscaped() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("raise", new io.swagger.v3.oas.models.media.StringSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterRubyCodegen().fromModel("Guard", schema);
    assertEquals("_raise", model.vars.get(0).name);
  }

    @Test
    void anEnumDefaultThatIsAQuotedLiteralWithADotKeepsItsWholeValue() {
        final org.openapitools.codegen.CodegenProperty prop = new org.openapitools.codegen.CodegenProperty();
        prop.isEnum = true;
        prop.defaultValue = "'chatkit.thread_item'";
        new BetterRubyCodegen().fixEnumDefaultValue(prop, new org.openapitools.codegen.CodegenModel());
        org.junit.jupiter.api.Assertions.assertEquals("'chatkit.thread_item'", prop.defaultValue);
    }
}
