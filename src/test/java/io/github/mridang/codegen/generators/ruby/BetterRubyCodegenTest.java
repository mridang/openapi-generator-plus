package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.stream.Collectors;
import java.util.stream.Stream;
import io.github.mridang.codegen.generators.model.DecidedModel;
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
    void anOptionalOptionIsDeclaredWithAQuestionMarkAndARequiredOneIsNot() {
        assertEquals("String", BetterRubyCodegen.optionAttrType("String", true));
        assertEquals("String?", BetterRubyCodegen.optionAttrType("String", false));
    }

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
        assertEquals("'X-Api\\'Key'", RubyModelDescriptor.DESCRIPTOR.stringLiteral("X-Api'Key"));
    }

    @Test
    void backslashInAnApiKeyNameIsEscaped() {
        assertEquals("'a\\\\b'", RubyModelDescriptor.DESCRIPTOR.stringLiteral("a\\b"));
    }

    @Test
    void interpolationSigilsStayLiteralInSingleQuotes() {
        assertEquals("'#{x} $eq'", RubyModelDescriptor.DESCRIPTOR.stringLiteral("#{x} $eq"));
    }

    @Test
    void controlCharacterSwitchesToADoubleQuotedLiteralThatEscapesInterpolation() {
        assertEquals("\"a\\tb\\#{x}\"", RubyModelDescriptor.DESCRIPTOR.stringLiteral("a\tb#{x}"));
    }

    @Test
    void otherControlCharactersUseAFourDigitUnicodeEscape() {
        assertEquals("\"a\\u0001b\"", RubyModelDescriptor.DESCRIPTOR.stringLiteral("a\u0001b"));
    }

    @Test
    void escapingForASingleQuotedLiteralRoundTrips() {
        final String raw = "it's a\\b";
        assertEquals(raw, io.github.mridang.codegen.generators.model.DocText.Unescape.SINGLE_QUOTED.apply(RubyModelDescriptor.DESCRIPTOR.stringBody(raw)));
    }

    @Test
    void aWordWithABraceInADocCommentIsSetInCodeFont() {
        assertEquals(
                "id of <tt>#{petId}</tt> and <tt>{x}.</tt>",
                io.github.mridang.codegen.generators.model.DocText.Escape.YARD.apply("id of #{petId} and {x}."));
    }

    @Test
    void aDocCommentWithoutBracesIsUnchanged() {
        assertEquals(
                "plain 'text' & more", io.github.mridang.codegen.generators.model.DocText.Escape.YARD.apply("plain 'text' & more"));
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
        assertEquals("raw_body_param", codegen.toParamName("rawBody"));
        assertEquals("omit_headers_param", codegen.toParamName("omitHeaders"));
        assertEquals("request_url_param", codegen.toParamName("requestUrl"));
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
        assertEquals(props.get("repositoryUrl"), props.get("homepageUrl"));
        assertFalse(props.containsKey("documentationUrl"));
    }

    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterRubyCodegen().mintsOptionsForEveryOperation());
    }

    private static final String PAGED_REQUIRED_SPEC =
            """
            openapi: 3.0.3
            info: {title: Paged, version: '1'}
            paths:
              /items:
                get:
                  operationId: listItems
                  x-fern-pagination: {cursor: $request.cursor, next_cursor: $response.next, results: $response.rows}
                  parameters:
                    - {name: owner, in: query, required: true, schema: {type: string}}
                    - {name: cursor, in: query, required: false, schema: {type: string}}
                  responses:
                    '200': {description: ok, content: {application/json: {schema: {type: object, properties: {rows: {type: array, items: {type: string}}, next: {type: string}}}}}}
            """;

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

    /** A scalar that several anyOf variants accept has no fields to merge, so the first variant holds it bare. */
    @Test
    void aScalarThatSeveralAnyOfVariantsAcceptIsNotWrapped(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                openapi: 3.0.3
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Amount: {anyOf: [{type: integer}, {type: number, format: double}]}
                """);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertTrue(
                anyLineIs(out, "return matched.first if matched.length == 1 || (matched.any? && !data.is_a?(Hash))"),
                "a composite of scalars would be written as an empty object");
    }

    /** A union is a module, so a model built from an allOf of a union names no superclass. */
    @Test
    void anAllOfOfAUnionNamesNoSuperclass(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                openapi: 3.1.0
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Cat: {type: object, properties: {kind: {type: string}}}
                    Dog: {type: object, properties: {kind: {type: string}}}
                    Pet:
                      oneOf:
                        - $ref: '#/components/schemas/Cat'
                        - $ref: '#/components/schemas/Dog'
                      discriminator:
                        propertyName: kind
                        mapping:
                          cat: '#/components/schemas/Cat'
                          dog: '#/components/schemas/Dog'
                    Single:
                      allOf:
                        - $ref: '#/components/schemas/Pet'
                """);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertFalse(anyLineIs(out, "class Single < Pet"), "the struct does not inherit from a module");
    }

    /** A default is evaluated while the class body loads, so the enum branch a union default names is required first. */
    @Test
    void aUnionDefaultNamingAnEnumRequiresTheEnumFile(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                openapi: 3.1.0
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Params:
                      type: object
                      properties:
                        choice:
                          default: auto
                          oneOf:
                            - $ref: '#/components/schemas/ZoneMode'
                            - $ref: '#/components/schemas/ZoneTool'
                    ZoneMode: {type: string, enum: [none, auto]}
                    ZoneTool: {type: object, required: [name], properties: {name: {type: string}}}
                """);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertTrue(anyLineIs(out, "require_relative 'zone_mode'"), "the model requires the enum its default names");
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
        assertTrue(source.contains("def initialize(host, api_key = nil, api_key_provider: nil, env: ENV)"), source);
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

        final String source = java.util.Objects.requireNonNull(codegen.generateOptionsFileContent(op, List.of(), "AddThingOptions"));

        assertFalse(source.contains("auth"), source);
        assertTrue(
                source.contains("attr_reader :timeout, :headers, :max_retries, :raw_query, :raw_body, :omit_headers, :request_url, :should_retry"), source);
        assertTrue(source.contains("raw_query: nil, raw_body: nil, omit_headers: nil, request_url: nil, should_retry: nil"), source);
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
        codegen.plannedFiles(java.util.Set.of()).stream()
            .anyMatch(f -> "faraday_rbs.mustache".equals(f.template())),
        "a client without generated tests still ships sig/faraday.rbs");
  }

  @Test
  void keywordEnumConstantsAreNotUnderscorePrefixed() {
    assertEquals("CLASS", new BetterRubyCodegen().toEnumVarName("class", "String"));
  }

    @Test
    void anEmptyContainerDefaultIsMarkedForTheAnnotatedLocal() {
        final io.swagger.v3.oas.models.media.MapSchema counters =
                new io.swagger.v3.oas.models.media.MapSchema();
        counters.setAdditionalProperties(new io.swagger.v3.oas.models.media.IntegerSchema());
        counters.setDefault(Map.of());
        final io.swagger.v3.oas.models.media.ArraySchema tags =
                new io.swagger.v3.oas.models.media.ArraySchema();
        tags.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        tags.setDefault(List.of());
        final io.swagger.v3.oas.models.media.ObjectSchema holder =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("counters", counters);
        holder.addProperty("tags", tags);
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.processOpts();
        codegen.setOpenAPI(new OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Holder", holder)));
        final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
        modelMap.setModel(codegen.fromModel("Holder", holder));
        final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
        models.setModels(List.of(modelMap));
        models.setImports(new java.util.ArrayList<>());

        codegen.postProcessAllModels(new java.util.HashMap<>(Map.of("Holder", models)));

        final DecidedModel view = java.util.Objects.requireNonNull(
                (DecidedModel) modelMap.getModel().vendorExtensions.get("decided"));
        final DecidedModel.Field map = view.fields().get(0);
        final DecidedModel.Field list = view.fields().get(1);
        assertTrue(map.emptyDefault());
        assertEquals("{}.freeze", map.defaultText());
        assertEquals("Hash<String, Integer>", map.typeText());
        assertTrue(list.emptyDefault());
        assertEquals("[].freeze", list.defaultText());
        assertEquals("Array<String>", list.typeText());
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

    /** The default of an array of an inline enum names the enum as the model declares it. */
    @Test
    void anInlineEnumArrayDefaultNamesTheDeclaredEnum(@TempDir Path tmp) throws IOException {
        final String text = ProbeGenerator.generateInlineEnumDefault("ruby-plus", tmp);

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("SubmitTicket::ReplyChannelsEnum::AUDIO"), text);
        org.junit.jupiter.api.Assertions.assertFalse(text.contains("Reply_channelsEnum"), text);
    }

    private static String template(final String name) throws IOException {
        return Files.readString(Path.of("src/main/resources/templates/ruby", name));
    }

    /** The abstract-method guard is Ruby's own NotImplementedError, which RuboCop and Steep know. */
    @Test
    void anUnimplementedHookRaisesRubysOwnNotImplementedError() throws IOException {
        for (final String name : List.of("api_client.mustache", "authenticator.mustache",
                "auth/base_authenticator.mustache", "auth/http_aware_authenticator.mustache",
                "base_api.mustache", "api/api.mustache", "test/base_api_test.mustache")) {
            final String text = template(name);
            assertFalse(text.contains("NotImplementedException"), name);
            assertTrue(text.contains("NotImplementedError"), name);
        }
    }

    /** A numbered operation name such as submit_ticket_0 must not fail the lint gate. */
    @Test
    void theRubocopConfigAcceptsANumberedOperationName() throws IOException {
        assertTrue(template("rubocop.mustache").contains("Naming/VariableNumber:\n  Enabled: false"));
    }

    /** The skills model example never builds a model from a value it cannot name. */
    @Test
    void theSkillsModelExampleCopiesAModelInsteadOfBuildingOne() throws IOException {
        final String text = template("skills.mustache");
        assertTrue(text.contains("model.with("));
        assertFalse(text.contains("requiredVars"));
    }

    @Test
    void theSignatureOfAnArgumentOpensTheBlockOfItsKind() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        final List<Boolean> yes = List.of(true);
        final Map<String, Object> path = codegen.rbsParameter(Map.of("isPath", true, "dataType", "String"));
        assertEquals(List.of("String"), path.get("valueBlocks"));
        assertEquals(List.of(), path.get("optionalMarks"));
        final Map<String, Object> body =
                codegen.rbsParameter(Map.of("isBody", true, "dataType", "String", "nullable", true));
        assertEquals(yes, body.get("optionalMarks"));
        final Map<String, Object> options =
                codegen.rbsParameter(Map.of("isOptions", true, "dataType", "ListOptions", "nullable", true));
        assertEquals(List.of("ListOptions"), options.get("optionsBlocks"));
        assertEquals(List.of(), options.get("valueBlocks"));
        assertEquals(yes, options.get("optionalMarks"));
        assertEquals(List.of(), codegen.rbsParameter(Map.of("isServer", true)).get("valueBlocks"));
    }

    @Test
    void theSignatureReturnIsTheStreamTheFileTheTypeOrNothing() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        assertEquals("void", BetterRubyCodegen.rbsReturn(op, Map.of(), "::Sdk::", "", "void"));
        op.returnType = "";
        assertEquals("nil", BetterRubyCodegen.rbsReturn(op, Map.of(), "::Sdk::", "", "nil"));
        op.returnType = "Pet";
        assertEquals("::Sdk::Pet", BetterRubyCodegen.rbsReturn(op, Map.of(), "::Sdk::", "::Sdk::Pet", "nil"));
        op.isResponseFile = true;
        assertEquals("::StringIO", BetterRubyCodegen.rbsReturn(op, Map.of(), "::Sdk::", "File", "nil"));
        assertEquals("::Sdk::ByteStream",
                BetterRubyCodegen.rbsReturn(op, Map.of("streamsBinary", true), "::Sdk::", "File", "nil"));
    }

    @Test
    void thePaginatorCursorFollowsTheWayTheOperationPages() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("String", codegen.rbsPagerCursor(Map.of("isToken", true, "cursorType", "String")));
        assertEquals("String", codegen.rbsPagerCursor(Map.of("isId", true, "cursorType", "String")));
        assertEquals("Integer", codegen.rbsPagerCursor(Map.of("isOffset", true)));
        assertEquals("Integer", codegen.rbsPagerCursor(Map.of("isPage", true)));
        assertEquals("nil", codegen.rbsPagerCursor(Map.of("isUrlPaged", true)));
        assertEquals("", codegen.rbsPagerCursor(Map.of()));
    }

    private static Map<String, String> slotTexts(final String kind, final String name, final boolean optional) {
        return new io.github.mridang.codegen.generators.operation.DecidedArgumentSlot(kind)
                .withSignatureType(Map.of("paramName", name, "nullable", optional), type -> type)
                .withSyntax(new BetterRubyCodegen().argumentSyntax())
                .slotText();
    }

    @Test
    void anOptionalBodyOrOptionsArgumentDefaultsToNil() {
        for (final String slot : List.of("body", "options")) {
            assertEquals("value = nil", slotTexts(slot, "value", true).get("parameter"), slot);
            assertEquals("value", slotTexts(slot, "value", false).get("parameter"), slot);
        }
        assertEquals("id", slotTexts("path", "id", true).get("parameter"));
        assertEquals("server", slotTexts("server", "server", true).get("parameter"));
    }

    @Test
    void aPageRequestForwardsTheSharedOptionsAndEveryOtherArgumentAsItIs() {
        assertEquals("paged_options", slotTexts("options", "options", true).get("pageArgument"));
        assertEquals("id", slotTexts("path", "id", false).get("pageArgument"));
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "a \"b\" c\\'s */ d ]]> $e #{f} \\\\g",
        new BetterRubyCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

    @Test
    void aSignatureFileHasACompanionUnderRbiAndTheStubOfAnotherGemHasNone() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals(
                Map.of("rbi/opigen/client/version.rbi",
                        "# typed: true\n\nmodule Opigen::Client\n  VERSION = T.let(T.unsafe(nil), String)\nend\n"),
                codegen.signatureCompanions(
                        "opigen/client/version.rbs", "module Opigen::Client\n  VERSION: String\nend\n"));
        assertEquals(Map.of(), codegen.signatureCompanions("faraday.rbs", "module Faraday\nend\n"));
    }

    @Test
    void aModelNamedLikeTheSorbetModuleTakesTheModelSuffix() {
        assertTrue(new BetterRubyCodegen().sdkOwnTypeNames().contains("T"));
    }

    @Test
    void theSignaturesOfTheApiAndTheModelsAreMarkedAsGeneratedToo(@TempDir Path outputDir) {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.setOutputDir(outputDir.toString());
        codegen.additionalProperties().put("moduleName", "Acme::Client");
        codegen.processOpts();
        assertEquals(
                List.of("lib/acme/client/api/**", "lib/acme/client/models/**",
                        "sig/acme/client/api/**", "sig/acme/client/models/**",
                        "rbi/acme/client/api/**", "rbi/acme/client/models/**"),
                codegen.generatedFilePatterns());
    }
}
