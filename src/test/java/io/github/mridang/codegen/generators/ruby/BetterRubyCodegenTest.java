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
        assertEquals(raw, io.github.mridang.codegen.generators.model.DocText.Unescape.SINGLE_QUOTED.apply(BetterRubyCodegen.escapeSingleQuoted(raw)));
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

    /** A default is evaluated while the class body loads, so the enum branch a union default names is required first. */
    @Test
    void aUnionDefaultNamingAnEnumRequiresTheEnumFile(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    Params:\n      type: object\n      properties:\n        choice:\n"
                        + "          default: auto\n          oneOf:\n"
                        + "            - $ref: '#/components/schemas/ZoneMode'\n"
                        + "            - $ref: '#/components/schemas/ZoneTool'\n"
                        + "    ZoneMode: {type: string, enum: [none, auto]}\n"
                        + "    ZoneTool: {type: object, required: [name], properties: {name: {type: string}}}\n");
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

        final String source = java.util.Objects.requireNonNull(codegen.generateOptionsFileContent(op, List.of(), "AddThingOptions"));

        assertFalse(source.contains("auth"), source);
        assertTrue(source.contains("attr_reader :timeout, :headers, :max_retries, :raw_query"), source);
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
    void aSignatureArgumentIsDeclaredByItsSlotAndWhetherItMayBeLeftOut() {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        assertEquals("String id", codegen.rbsParameter(
                Map.of("isPath", true, "dataType", "String", "paramName", "id")));
        assertEquals("String? body", codegen.rbsParameter(
                Map.of("isBody", true, "dataType", "String", "paramName", "body", "nullable", true)));
        assertEquals("String body", codegen.rbsParameter(
                Map.of("isBody", true, "dataType", "String", "paramName", "body", "nullable", false)));
        assertEquals("?Options::ListOptions? options", codegen.rbsParameter(
                Map.of("isOptions", true, "dataType", "ListOptions", "nullable", true)));
        assertEquals("Options::ListOptions options", codegen.rbsParameter(
                Map.of("isOptions", true, "dataType", "ListOptions", "nullable", false)));
        assertEquals("", codegen.rbsParameter(Map.of("isServer", true)));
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

    @Test
    void anOptionalBodyOrOptionsArgumentDefaultsToNil() {
        for (final String slot : List.of("isBody", "isOptions")) {
            final Map<String, Object> optional = new java.util.HashMap<>(
                    Map.of(slot, true, "paramName", "value", "nullable", true));
            BetterRubyCodegen.spellArgument(optional, null, false);
            assertEquals("value = nil", optional.get("rubyParameter"), slot);
            final Map<String, Object> required = new java.util.HashMap<>(
                    Map.of(slot, true, "paramName", "value", "nullable", false));
            BetterRubyCodegen.spellArgument(required, null, false);
            assertEquals("value", required.get("rubyParameter"), slot);
        }
        final Map<String, Object> path = new java.util.HashMap<>(
                Map.of("isPath", true, "paramName", "id", "nullable", true));
        BetterRubyCodegen.spellArgument(path, null, false);
        assertEquals("id", path.get("rubyParameter"));
        assertEquals("id", path.get("rubyCursorArgument"));
        assertEquals("id", path.get("rubyPageUrlArgument"));
    }

    @Test
    void theOptionsArgumentOfAPageIsTheSharedOptionsWithTheCursor() {
        final Map<String, Object> argument = new java.util.HashMap<>(
                Map.of("isOptions", true, "dataType", "ListOptions", "paramName", "options", "nullable", true));
        BetterRubyCodegen.spellArgument(argument, "after", false);
        assertEquals("paged_options.copy_with(after: page_cursor)", argument.get("rubyCursorArgument"));
        assertEquals("paged_options", argument.get("rubyPageUrlArgument"));
        assertEquals("options || Options::ListOptions.new", argument.get("rubyPagedOptions"));
        argument.put("nullable", false);
        BetterRubyCodegen.spellArgument(argument, "after", false);
        assertEquals("options", argument.get("rubyPagedOptions"));
    }

    @Test
    void theOptionsDocumentationNamesTheParameterGroupsOnlyWhenThereAreSome() {
        final Map<String, Object> argument = new java.util.HashMap<>(Map.of("isOptions", true, "dataType", "O"));
        BetterRubyCodegen.spellArgument(argument, null, false);
        assertEquals("[O] per-call options: the optional timeout, headers and max_retries",
                argument.get("rubyOptionsDoc"));
        BetterRubyCodegen.spellArgument(argument, null, true);
        assertEquals("[O] per-call options: the optional timeout, headers and max_retries"
                + ", plus the query, header, form and cookie parameters", argument.get("rubyOptionsDoc"));
    }

    @Test
    void theCallTextsFollowTheContentTypeChoiceAndTheServers() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        BetterRubyCodegen.spellCall(op, Map.of("effectiveConsumes", "application/json"));
        assertEquals("", op.vendorExtensions.get("rubyContentTypeParameter"));
        assertEquals("", op.vendorExtensions.get("rubyContentTypeArgument"));
        assertEquals("", op.vendorExtensions.get("rubyServerParameter"));
        assertEquals("", op.vendorExtensions.get("rubyServerArgument"));
        assertEquals("'application/json'", op.vendorExtensions.get("rubyRequestContentType"));
        op.vendorExtensions.put("hasMultipleConsumes", true);
        op.servers = List.of(new org.openapitools.codegen.CodegenServer());
        BetterRubyCodegen.spellCall(op, Map.of());
        assertEquals(", request_content_type: nil", op.vendorExtensions.get("rubyContentTypeParameter"));
        assertEquals(", request_content_type: request_content_type",
                op.vendorExtensions.get("rubyContentTypeArgument"));
        assertEquals(", server: nil", op.vendorExtensions.get("rubyServerParameter"));
        assertEquals(", server: server", op.vendorExtensions.get("rubyServerArgument"));
        assertEquals("resolved_content_type", op.vendorExtensions.get("rubyRequestContentType"));
    }

    private static Map<String, String> textsOf(final org.openapitools.codegen.CodegenParameter parameter) {
        parameter.paramName = "value";
        parameter.dataType = "String";
        parameter.style = "form";
        parameter.vendorExtensions.put("wireLiteral", "wire");
        parameter.vendorExtensions.put("decided", io.github.mridang.codegen.generators.operation.DecidedParameter.of(
                parameter, "String", "value", false));
        return BetterRubyCodegen.parameterTexts(parameter, "::Sdk::");
    }

    @Test
    void aUuidParameterIsValidatedBeforeItIsWritten() {
        final org.openapitools.codegen.CodegenParameter parameter = new org.openapitools.codegen.CodegenParameter();
        parameter.isUuid = true;
        assertEquals("::Sdk::ObjectSerializer.validate_uuid(options.value)", textsOf(parameter).get("value"));
        parameter.isUuid = false;
        assertEquals("options.value", textsOf(parameter).get("value"));
    }

    @Test
    void aBytePathParameterIsEncodedBeforeItIsStyled() {
        final org.openapitools.codegen.CodegenParameter parameter = new org.openapitools.codegen.CodegenParameter();
        parameter.isPathParam = true;
        parameter.isByteArray = true;
        assertEquals("::Sdk::ValueSerializer.serialize_styled('wire', "
                + "::Sdk::ObjectSerializer.encode_base64_param(value), :path, 'String', nil, 'form', false).to_s",
                textsOf(parameter).get("pathValue"));
    }

    @Test
    void aHeaderAndACookieAreStyledForTheirLocation() {
        final Map<String, String> texts = textsOf(new org.openapitools.codegen.CodegenParameter());
        assertEquals("::Sdk::ValueSerializer.serialize_styled('wire', options.value, :header, 'String', nil, 'form',"
                + " false).to_s", texts.get("headerValue"));
        assertEquals("::Sdk::ValueSerializer.serialize_styled('wire', options.value, :cookie, 'String', nil, 'form',"
                + " false).to_s", texts.get("cookieValue"));
        assertEquals("{wire}", texts.get("pathPlaceholder"));
    }

    @Test
    void aFormFieldWithoutAnEncodingIsTheBareValue() {
        final Map<String, String> texts = textsOf(new org.openapitools.codegen.CodegenParameter());
        assertEquals("options&.value", texts.get("formValue"));
        assertEquals("options.value", texts.get("optionalFormValue"));
        assertEquals("false", texts.get("formAllowReserved"));
        assertEquals("nil", texts.get("collectionFormat"));
    }

    @Test
    void aCollectionFormatIsASymbol() {
        final org.openapitools.codegen.CodegenParameter parameter = new org.openapitools.codegen.CodegenParameter();
        parameter.collectionFormat = "csv";
        assertEquals(":csv", textsOf(parameter).get("collectionFormat"));
    }

    private static String authenticatorOf(final Map<String, Object> decorators) {
        return BetterRubyCodegen.authenticatorText(
                io.github.mridang.codegen.generators.operation.DecidedCall.of(
                        new org.openapitools.codegen.CodegenOperation(), decorators),
                "::Sdk::");
    }

    @Test
    void anOperationThatNamesNoSchemeUsesTheClientAuthenticatorOrNone() {
        assertEquals("nil", authenticatorOf(Map.of()));
        assertEquals("::Sdk::Api::BaseApi::NO_AUTH", authenticatorOf(Map.of("securityNone", true)));
    }

    @Test
    void aModelWithoutAParentIsAPlainStruct() {
        assertEquals("Dry::Struct", BetterRubyCodegen.superclassText(null));
        assertEquals("Dry::Struct", BetterRubyCodegen.superclassText(""));
        assertEquals("Animal", BetterRubyCodegen.superclassText("Animal"));
    }

    @Test
    void anOperationThatNamesSchemesSelectsThemInOrderOrTogether() {
        assertEquals("scheme_authenticator('a', 'b\\'c')", authenticatorOf(Map.of(
                "hasSecuritySchemes", true,
                "securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b'c")))));
        assertEquals("requirement_authenticator(['a', 'b'], ['c'])", authenticatorOf(Map.of(
                "hasSecuritySchemes", true,
                "hasAllOfGroup", true,
                "securityAlternatives", List.of(
                        Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                        Map.of("schemeIds", List.of(Map.of("schemeId", "c")))))));
    }

    @Test
    void anAttributeIsDeclaredByItsPresenceAndItsDefault(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    Thing:\n      type: object\n      required: [id, note]\n      properties:\n"
                        + "        id: {type: string}\n"
                        + "        note: {type: [string, 'null']}\n"
                        + "        label: {type: string}\n"
                        + "        mode: {type: string, default: fast}\n");
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("ruby-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        assertTrue(anyLineIs(out, "attribute :id, Types::Required"), "a required value");
        assertTrue(anyLineIs(out, "attribute :note, Types::Any"), "a required value that may be null");
        assertTrue(anyLineIs(out, "attribute :label, Types::Any.optional.meta(omittable: true)"), "an optional value");
        assertTrue(anyLineIs(out, "attribute :mode, Types::Any.optional.meta(omittable: true).default('fast'.freeze)")
                || anyLineIs(out, "attribute :mode, Types::Any.optional.meta(omittable: true).default('fast')"),
                "an optional value with a default");
    }

    @Test
    void theDocumentedReturnIsTheFileTheTypeOrNil() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        final io.github.mridang.codegen.generators.operation.DecidedCall call =
                io.github.mridang.codegen.generators.operation.DecidedCall.of(op, Map.of());
        assertEquals("nil", BetterRubyCodegen.docReturnText(op, call));
        op.returnType = "Pet";
        assertEquals("Pet", BetterRubyCodegen.docReturnText(op, call));
        op.isResponseFile = true;
        assertEquals("StringIO", BetterRubyCodegen.docReturnText(op, call));
    }

    @Test
    void theSuccessTypeIsATypeNameNothingOrATypePerStatus() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        final io.github.mridang.codegen.generators.operation.DecidedCall one =
                io.github.mridang.codegen.generators.operation.DecidedCall.of(op, Map.of());
        assertEquals("nil", BetterRubyCodegen.successTypeText(op, one));
        op.returnType = "Pet";
        assertEquals("'Pet'", BetterRubyCodegen.successTypeText(op, one));
        op.vendorExtensions.put("deserializeReturnType", "ByteArray");
        assertEquals("'ByteArray'", BetterRubyCodegen.successTypeText(op, one));
        final io.github.mridang.codegen.generators.operation.DecidedCall many =
                io.github.mridang.codegen.generators.operation.DecidedCall.of(op, Map.of(
                        "hasMultiple2xx", true,
                        "successResponses", List.of(
                                Map.of("statusCode", "200", "returnType", "Pet"),
                                Map.of("statusCode", "2XX", "isRange", true, "returnType", "Job"))));
        assertEquals("{ 200 => 'Pet', '2XX' => 'Job' }", BetterRubyCodegen.successTypeText(op, many));
    }
}
