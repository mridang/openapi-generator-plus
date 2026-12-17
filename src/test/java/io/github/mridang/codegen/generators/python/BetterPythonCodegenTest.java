package io.github.mridang.codegen.generators.python;

import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ProbeGenerator;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

/**
 * Validates the string-literal rendering the Python authenticator wrapper uses
 * for an apiKey scheme name, so a legal header or query name never breaks the
 * generated source.
 */
class BetterPythonCodegenTest {

    @Test
    void aPropertyNamedAsABaseModelMemberIsEscapedWithItsWireNameKept() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        assertEquals("schema_", codegen.toVarName("schema"));
        assertEquals("object_", codegen.toVarName("object"));
        assertEquals("name", codegen.toVarName("name"));
    }

    @Test
    void quoteAndBackslashInAnApiKeyNameAreEscaped() {
        assertEquals("X-Api\\\"Key\\\\", BetterPythonCodegen.pythonStringBody("X-Api\"Key\\"));
    }

    @Test
    void singleQuoteDollarAndInterpolationOpenersStayLiteral() {
        assertEquals("X-Api'Key$x#{y}", BetterPythonCodegen.pythonStringBody("X-Api'Key$x#{y}"));
    }

    @Test
    void rstInlineMarkupInSpecProseIsEscaped() {
        assertEquals(
                "/pets/\\*\\*/ a\\_b \\`c\\` \\|d\\|",
                BetterPythonCodegen.toRstText("/pets/**/ a_b `c` |d|"));
    }

    @Test
    void controlCharactersUseEscapeSequences() {
        assertEquals("a\\nb\\rc\\td", BetterPythonCodegen.pythonStringBody("a\nb\rc\td"));
        assertEquals("a\\x01b\\x1f", BetterPythonCodegen.pythonStringBody("a" + (char) 1 + "b" + (char) 31));
    }

    @Test
    void anOrdinaryNameIsUnchanged() {
        assertEquals("X-API-Key", BetterPythonCodegen.pythonStringBody("X-API-Key"));
    }

    @Test
    void theImportStatementsOfOneModuleAreMerged() {
        assertEquals(
                List.of(
                        "import uuid",
                        "from dataclasses import dataclass",
                        "from typing import List, Mapping, Optional"),
                BetterPythonCodegen.mergeImports(
                        List.of(
                                "from typing import Optional",
                                "import uuid",
                                "from typing import Mapping, Optional",
                                "from dataclasses import dataclass",
                                "from typing import List")));
    }

    /* F1055: a parameter named like an argument the operation signature adds must not duplicate it. */
    @Test
    void aParameterNamedLikeAnInjectedArgumentIsSuffixed() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        for (final String injected :
                new String[] {
                    "options", "server", "request_content_type", "timeout", "headers", "max_retries", "raw_query"
                }) {
            assertEquals(injected + "_param", codegen.toParamName(injected));
        }
    }

    @Test
    void aCamelCasedInjectedNameIsSuffixedAfterSnakeCasing() {
        assertEquals("max_retries_param", new BetterPythonCodegen().toParamName("maxRetries"));
        assertEquals(
                "request_content_type_param",
                new BetterPythonCodegen().toParamName("requestContentType"));
    }

    @Test
    void anOrdinaryParameterNameIsNotSuffixed() {
        assertEquals("pet_id", new BetterPythonCodegen().toParamName("petId"));
    }

    /* S8: required parameters, then the server, then the options, whatever the operation secures. */
    @ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
    @Test
    @ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
    void theServerComesBeforeTheOptionsInEverySignature() throws IOException {
        final Path api = Path.of("src/spec/resources/generated/python/petstore_client/api");
        final Pattern signature = Pattern.compile("async def \\w+\\(\\n(.*?)\\n    \\) ->", Pattern.DOTALL);
        int checked = 0;
        for (final String file : new String[] {"pet_api.py", "store_api.py"}) {
            final Matcher m = signature.matcher(Files.readString(api.resolve(file)));
            while (m.find()) {
                final String args = m.group(1);
                final int server = args.indexOf("        server:");
                final int options = args.indexOf("        options:");
                if (server >= 0 && options >= 0) {
                    assertTrue(server < options, "server must precede options in:\n" + args);
                    checked++;
                }
            }
        }
        assertTrue(checked > 0, "no operation with both a server and options was found");
    }

    /* F894: the package metadata options reach the manifest and README templates. */
    @Test
    void packageMetadataOptionsAreExposedToTheTemplates() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.additionalProperties().put("repositoryUrl", "https://example.com/repo");
        codegen.additionalProperties().put("authors", "Ada Lovelace, \"Q\" Smith,");
        codegen.processOpts();

        assertEquals(true, codegen.additionalProperties().get("hasProjectUrls"));
        assertEquals(true, codegen.additionalProperties().get("hasAuthors"));
        assertEquals(
                List.of(Map.of("name", "Ada Lovelace"), Map.of("name", "\\\"Q\\\" Smith")),
                codegen.additionalProperties().get("authorsList"));
        assertEquals(null, codegen.additionalProperties().get("homepageUrl"));
    }

    @Test
    void withoutMetadataOptionsNothingIsAdvertised() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.processOpts();

        assertEquals(false, codegen.additionalProperties().get("hasProjectUrls"));
        assertEquals(false, codegen.additionalProperties().get("hasAuthors"));
    }

    /* F827: every operation gets an Options object, so the shared pass must mint it for all of them. */
    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterPythonCodegen().mintsOptionsForEveryOperation());
    }

    @Test
    void aSchemaNamedLikeATypeKeyKeepsItsModelFile() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(
                new OpenAPI()
                        .info(new Info().title("Acme SDK").version("1"))
                        .components(new Components()
                                .addSchemas("DateTime", new io.swagger.v3.oas.models.media.ObjectSchema()
                                        .addProperty("at", new io.swagger.v3.oas.models.media.StringSchema()))));

        assertFalse(codegen.importMapping().containsKey(codegen.typeMapping().get("DateTime")));
    }

    /* F862: the per-scheme authenticator reads the shared variable name, and the client shares its prefix. */
    @Test
    void aSchemeAuthenticatorReadsItsSharedEnvironmentVariable(@TempDir final Path out) throws IOException {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.setOutputDir(out.toString());
        codegen.processOpts();
        codegen.processOpenAPI(
                new OpenAPI()
                        .info(new Info().title("Acme SDK").version("1"))
                        .components(new Components()
                                .addSecuritySchemes(
                                        "tok",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer"))));

        assertEquals("ACME", codegen.additionalProperties().get("envPrefix"));
        final String source;
        try (Stream<Path> files = Files.walk(out)) {
            source = Files.readString(files.filter(f -> f.getFileName().toString().equals("tok_authenticator.py"))
                    .findFirst()
                    .orElseThrow());
        }
        assertTrue(source.contains("resolve_credential(token, 'ACME_TOKEN', 'token')")
                || source.contains("resolve_credential(token, \"ACME_TOKEN\", \"token\")"), source);
        assertTrue(source.contains("token: Optional[str] = None"), source);
        assertTrue(source.contains("token_provider: Optional[Callable[[], str]] = None"), source);
    }

    @Test
    void theQuickstartAndClientReadTheSharedBaseUrlAndTokenVariables() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.processOpts();
        codegen.processOpenAPI(new OpenAPI().info(new Info().title("Train Travel API").version("1")));

        assertEquals("TRAIN_TRAVEL_API_BASE_URL", codegen.additionalProperties().get("envBaseUrlVariable"));
        assertEquals("TRAIN_TRAVEL_API_TOKEN", codegen.additionalProperties().get("envTokenVariable"));
    }

    /* F857: the client names each scheme credential in snake case, escaping a keyword or a client argument. */
    @Test
    void aSchemeCredentialIsNamedAfterTheSchemeInSnakeCase() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();

        assertEquals("pet_store_bearer", codegen.schemeParamName("petStoreBearer"));
        assertEquals("api_key_header", codegen.schemeParamName("apiKeyHeader"));
        assertEquals("class_", codegen.schemeParamName("class"));
        assertEquals("authenticator_", codegen.schemeParamName("authenticator"));
        assertEquals("pool_manager_", codegen.schemeParamName("poolManager"));
        assertEquals("scheme_2fa", codegen.schemeParamName("2fa"));
        assertEquals("oauth2_read", codegen.schemeParamName("oauth2-read"));
    }

    @Test
    void theClientSchemesCarryThePythonNameAndAQuotedSchemeId() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        final Map<String, Object> shared = new java.util.LinkedHashMap<>();
        shared.put("schemeId", "we\"ird");
        shared.put("paramName", "weIrd");
        shared.put("className", "WeirdAuthenticator");

        final List<Map<String, Object>> schemes = codegen.pythonClientSchemes(List.of(shared));

        assertEquals("we_ird", schemes.get(0).get("paramName"));
        assertEquals("we\\\"ird", schemes.get(0).get("schemeLiteral"));
        assertEquals("WeirdAuthenticator", schemes.get(0).get("className"));
    }

    /* F857: the client schemes reach the templates, in the order the document declares them. */
    @Test
    void theClientSchemesAreExposedToTheTemplates(@TempDir final Path out) {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        codegen.setOutputDir(out.toString());
        codegen.processOpts();
        codegen.processOpenAPI(
                new OpenAPI()
                        .info(new Info().title("Acme SDK").version("1"))
                        .components(new Components()
                                .addSecuritySchemes(
                                        "firstToken",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer"))
                                .addSecuritySchemes(
                                        "secondKey",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.APIKEY)
                                                .in(SecurityScheme.In.HEADER)
                                                .name("X-Key"))));

        final Object schemes = codegen.additionalProperties().get("clientSchemes");

        assertTrue(schemes instanceof List);
        final List<?> list = java.util.Objects.requireNonNull((List<?>) schemes);
        assertEquals(2, list.size());
        assertEquals("first_token", ((Map<?, ?>) list.get(0)).get("paramName"));
        assertEquals("second_key", ((Map<?, ?>) list.get(1)).get("paramName"));
        assertEquals(true, codegen.additionalProperties().get("hasClientSchemes"));
    }

    @Test
    void twoSchemesThatReadTheSameInSnakeCaseKeepDistinctArguments() {
        final BetterPythonCodegen codegen = new BetterPythonCodegen();
        final Map<String, Object> first = new java.util.LinkedHashMap<>();
        first.put("schemeId", "api-key");
        final Map<String, Object> second = new java.util.LinkedHashMap<>();
        second.put("schemeId", "api_key");

        final List<Map<String, Object>> schemes = codegen.pythonClientSchemes(List.of(first, second));

        assertEquals("api_key", schemes.get(0).get("paramName"));
        assertEquals("api_key_", schemes.get(1).get("paramName"));
    }

    /** Exposes the protected reserved-word lookup of BetterPythonCodegen to this test. */
    private static final class ReservedWordProbe extends BetterPythonCodegen {
      boolean isReserved(String word) {
        return isReservedWord(word);
      }
    }

    @Test
    void printAndExecAreIdentifiersInPython3() {
        final ReservedWordProbe codegen = new ReservedWordProbe();
        assertFalse(codegen.isReserved("print"));
        assertFalse(codegen.isReserved("exec"));
    }

  @Test
  void anArrayOfAnInlineEnumIsTypedAsAListOfTheModelsEnum() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    modes.setDefault(List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ObjectSchema defaults =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    defaults.addProperty("modes", modes);
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    assertFalse(property.isEnum);
    assertEquals("List[DefaultsModesEnum]", property.dataType);
    assertEquals("[DefaultsModesEnum.LOW, DefaultsModesEnum.HIGH]", property.defaultValue);
    assertEquals(true, property.vendorExtensions.get("enumClass"));
  }

  @Test
  void anIntegerInlineEnumClassIsBasedOnInt() {
    final io.swagger.v3.oas.models.media.IntegerSchema grade =
        new io.swagger.v3.oas.models.media.IntegerSchema();
    grade.setFormat("int32");
    grade.setEnum(List.of(1, 2, 3));

    final org.openapitools.codegen.CodegenProperty property = inlineEnumProperty("Allowance", grade);

    assertEquals("int, Enum", property.vendorExtensions.get("enumBaseClause"));
  }

  @Test
  void aStringInlineEnumClassIsBasedOnStr() {
    final io.swagger.v3.oas.models.media.StringSchema tier =
        new io.swagger.v3.oas.models.media.StringSchema();
    tier.setEnum(List.of("low", "high"));

    final org.openapitools.codegen.CodegenProperty property = inlineEnumProperty("Allowance", tier);

    assertEquals("str, Enum", property.vendorExtensions.get("enumBaseClause"));
  }

  @Test
  void anArrayOfIntegerInlineEnumIsBasedOnIntFromItsItems() {
    final io.swagger.v3.oas.models.media.IntegerSchema grade =
        new io.swagger.v3.oas.models.media.IntegerSchema();
    grade.setEnum(List.of(1, 2, 3));
    final io.swagger.v3.oas.models.media.ArraySchema grades =
        new io.swagger.v3.oas.models.media.ArraySchema();
    grades.setItems(grade);

    final org.openapitools.codegen.CodegenProperty property = inlineEnumProperty("Allowance", grades);

    assertEquals("int, Enum", property.vendorExtensions.get("enumBaseClause"));
  }

  /** Builds a model holding one property, runs the Python post-processing and returns it. */
  private static org.openapitools.codegen.CodegenProperty inlineEnumProperty(
      final String name, final io.swagger.v3.oas.models.media.Schema<?> schema) {
    final io.swagger.v3.oas.models.media.ObjectSchema holder =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    holder.addProperty("value", schema);
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel(name, holder);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);
    codegen.postProcessModelProperty(model, property);
    return property;
  }

  @Test
  void aDecimalArrayDefaultHoldsDecimalsBuiltFromTheirText() {
    final io.swagger.v3.oas.models.media.NumberSchema amount =
        new io.swagger.v3.oas.models.media.NumberSchema();
    amount.setFormat("decimal");
    final io.swagger.v3.oas.models.media.ArraySchema amounts =
        new io.swagger.v3.oas.models.media.ArraySchema();
    amounts.setItems(amount);
    amounts.setDefault(List.of(new java.math.BigDecimal("1.5")));
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components()));

    final org.openapitools.codegen.CodegenProperty property =
        codegen.fromProperty("amounts", amounts, false, false);

    assertEquals("[Decimal(\"1.5\")]", property.defaultValue);
  }
    private static final String QUOTED_PARAM_SPEC =
            String.join(
                    "\n",
                    "openapi: 3.0.3",
                    "info: {title: Quotes, version: '1'}",
                    "paths:",
                    "  /pets/{name}:",
                    "    get:",
                    "      operationId: getPet",
                    "      parameters:",
                    "        - {name: name, in: path, required: true, description: 'Holds \"\"\" triple quotes', schema: {type: string}}",
                    "      responses:",
                    "        '200': {description: ok}",
                    "");

    /** A Python docstring escapes the triple quotes so it does not end early. */
    @Test
    void pythonParamDocEscapesTripleQuotes(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, QUOTED_PARAM_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "python-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String doc = lineHolding(out, "triple quotes");
        assertTrue(doc.contains("Holds \\\"\\\"\\\" triple quotes"), doc);
        assertFalse(doc.contains("Holds \"\"\" triple quotes"), doc);
    }

    private static String pythonModel(Path tmp, String schemas, String file) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                "openapi: 3.1.0\ninfo:\n  title: Probe\n  version: '1'\npaths: {}\n"
                        + "components:\n  schemas:\n" + schemas);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("python-plus", Map.of("skipFormatter", "true"), out, spec.toString());
        try (Stream<Path> files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(file))
                    .findFirst()
                    .orElseThrow());
        }
    }

    /** An import names the file of the class it imports, even when an inline schema shares the name and takes the next class. */
    @Test
    void aModelImportNamesTheFileOfItsClassWhenAnInlineSchemaSharesTheName(@TempDir Path tmp) throws IOException {
        final String holder = pythonModel(
                tmp,
                "    link:\n      title: Link\n      type: object\n      properties:\n        href:\n          type: string\n"
                        + "    Holder:\n      type: object\n      properties:\n        comments:\n          title: Link\n"
                        + "          type: object\n          properties:\n            href:\n              type: string\n"
                        + "        self:\n          $ref: '#/components/schemas/link'\n",
                "holder.py");

        assertTrue(holder.contains("models.link import Link\n"), holder);
        assertFalse(holder.contains("models.link2 import Link\n"), holder);
    }

    /** A union variant's type is imported in the header of the module, as a property's type is. */
    @Test
    void aUnionVariantTypeIsImported(@TempDir Path tmp) throws IOException {
        final String stamp = pythonModel(
                tmp,
                "    Stamp:\n      oneOf:\n        - type: string\n          format: uuid\n"
                        + "        - type: string\n          format: date\n",
                "stamp.py");

        final int header = stamp.indexOf("class Stamp");
        assertTrue(stamp.substring(0, header).contains("\nimport uuid\n"), stamp);
        assertTrue(stamp.substring(0, header).contains("\nfrom datetime import date\n"), stamp);
    }

    /** A uuid default is a UUID, so it matches the field's type. */
    @Test
    void aUuidDefaultIsBuiltAsAUuid(@TempDir Path tmp) throws IOException {
        final String model = pythonModel(
                tmp,
                "    Holder:\n      type: object\n      properties:\n"
                        + "        id:\n          type: string\n          format: uuid\n"
                        + "          default: 3f2504e0-4f89-11d3-9a0c-0305e82c3301\n",
                "holder.py");
        assertTrue(model.contains("default=uuid.UUID('3f2504e0-4f89-11d3-9a0c-0305e82c3301')"), model);
    }

    /** A read-only and write-only property writes one json_schema_extra, not two keyword arguments. */
    @Test
    void aReadOnlyWriteOnlyPropertyHasOneSchemaExtra(@TempDir Path tmp) throws IOException {
        final String model = pythonModel(
                tmp,
                "    Holder:\n      type: object\n      properties:\n"
                        + "        token:\n          type: string\n          readOnly: true\n"
                        + "          writeOnly: true\n",
                "holder.py");
        assertEquals(1, model.split("json_schema_extra=", -1).length - 1, model);
    }

    /** The constraint check reads a property by the name the model declares it under, or the check is skipped. */
    @Test
    void theConstraintCheckReadsAPropertyByItsDeclaredName(@TempDir Path tmp) throws IOException {
        final String validator = pythonModel(
                tmp,
                "    Holder:\n      type: object\n      properties:\n"
                        + "        Optional:\n          type: string\n          maxLength: 3\n",
                "_constraint_validator.py");
        assertTrue(validator.contains("getattr(value, 'optional', None)"), validator);
    }

    private static String lineHolding(Path out, String marker) throws IOException {
        try (Stream<Path> files = Files.walk(out)) {
            for (final Path file : files.filter(Files::isRegularFile).collect(java.util.stream.Collectors.toList())) {
                for (final String line : Files.readAllLines(file)) {
                    if (line.contains(marker)) {
                        return line;
                    }
                }
            }
        }
        throw new AssertionError("no line holds " + marker);
    }

    /** Reaches the protected multi-flow scheme specs and rendering of the generator. */
    private static final class MultiFlowRenderer extends BetterPythonCodegen {
        java.util.List<String> renderEachFlow(String schemeId, io.swagger.v3.oas.models.security.SecurityScheme scheme) {
            return buildSchemeAuthSpecs(schemeId, scheme).stream()
                    .map(this::renderSchemeAuthenticator)
                    .collect(java.util.stream.Collectors.toList());
        }
    }

    /* D190 - a flow after the first gets its own class, which renders the metadata URL too. */
    @Test
    void everyFlowAuthenticatorOfAMetadataSchemeRendersTheMetadataUrl(
            @TempDir final java.nio.file.Path dir) throws java.io.IOException {
        final String metadataUrl = "https://id.example.com/.well-known/oauth-authorization-server";
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                "openapi: 3.2.0\n"
                        + "components:\n"
                        + "  securitySchemes:\n"
                        + "    machine:\n"
                        + "      type: oauth2\n"
                        + "      oauth2MetadataUrl: " + metadataUrl + "\n"
                        + "      flows:\n"
                        + "        clientCredentials:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n"
                        + "        password:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n");
        final MultiFlowRenderer codegen = new MultiFlowRenderer();
        codegen.setInputSpec(spec.toString());
        codegen.setOutputDir(dir.resolve("out").toString());
        codegen.processOpts();
        final io.swagger.v3.oas.models.security.SecurityScheme machine =
                new io.swagger.v3.oas.models.security.SecurityScheme()
                        .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
                        .flows(
                                new io.swagger.v3.oas.models.security.OAuthFlows()
                                        .clientCredentials(metadataFlow())
                                        .password(metadataFlow()));
        final java.util.List<String> sources = codegen.renderEachFlow("machine", machine);
        assertEquals(2, sources.size());
        for (final String source : sources) {
            assertTrue(source.contains(metadataUrl), source);
        }
    }

    private static io.swagger.v3.oas.models.security.OAuthFlow metadataFlow() {
        return new io.swagger.v3.oas.models.security.OAuthFlow()
                .tokenUrl("https://id.example.com/token")
                .scopes(new io.swagger.v3.oas.models.security.Scopes().addString("read", "Read"));
    }
  @Test
  @DisplayName("a model named like a typing name takes the Model suffix, so it never shadows the import")
  void aModelNamedLikeATypingNameGetsThePrefix() {
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    assertEquals("SetModel", codegen.toModelName("Set"));
    assertEquals("OptionalModel", codegen.toModelName("Optional"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("a model named like a pydantic name the model module imports takes the Model suffix")
  void aModelNamedLikeAPydanticNameGetsTheSuffix() {
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    assertEquals("ValidationErrorModel", codegen.toModelName("ValidationError"));
    assertEquals("FieldModel", codegen.toModelName("Field"));
  }

  @Test
  @DisplayName("a field named like a type the class body annotates takes a suffix, and a model named Decimal takes the model suffix")
  void aFieldOrModelShadowingAnAnnotationTypeIsRenamed() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("int", new io.swagger.v3.oas.models.media.IntegerSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterPythonCodegen().fromModel("Counter", schema);
    assertEquals("int2", model.vars.get(0).name);
    assertEquals("int", model.vars.get(0).baseName);
    assertEquals("DecimalModel", new BetterPythonCodegen().toModelName("Decimal"));
  }

  @Test
  void aMethodNeverHidesAnAnnotationBuiltinATupleBranchIsValidatedAndAUuidDefaultIsBuilt(@TempDir final Path dir)
      throws java.io.IOException {
    final Path spec = dir.resolve("openapi.yaml");
    java.nio.file.Files.writeString(
        spec,
        "openapi: 3.1.0\n"
            + "info:\n  title: Labels\n  version: '1'\n"
            + "paths:\n  /thing:\n    get:\n      operationId: object\n      responses:\n"
            + "        '204':\n          description: ok\n"
            + "components:\n  schemas:\n"
            + "    Pair: {type: array, prefixItems: [{type: string}, {type: integer}], items: false}\n"
            + "    Either: {anyOf: [{$ref: '#/components/schemas/Pair'}, {type: string}]}\n"
            + "    Holder: {type: object, properties: {id: {type: string, format: uuid,"
            + " default: '00000000-0000-0000-0000-000000000000'}}}\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "python-plus", java.util.Map.of("packageName", "labels", "skipFormatter", "true"), out, spec.toString());
    final String api = java.nio.file.Files.readString(out.resolve("labels/api/default_api.py"));
    org.junit.jupiter.api.Assertions.assertFalse(api.contains("def object("));
    final String union = java.nio.file.Files.readString(out.resolve("labels/models/either.py"));
    org.junit.jupiter.api.Assertions.assertFalse(union.contains("isinstance(v, Pair)"));
    org.junit.jupiter.api.Assertions.assertTrue(union.contains("TypeAdapter(Pair)"));
    final String holder = java.nio.file.Files.readString(out.resolve("labels/models/holder.py"));
    org.junit.jupiter.api.Assertions.assertTrue(holder.contains("uuid.UUID('00000000-0000-0000-0000-000000000000')"));
  }

    /** The default of an array of an inline enum names the enum as the model declares it. */
    @Test
    void anInlineEnumArrayDefaultNamesTheDeclaredEnum(@TempDir Path tmp) throws IOException {
        final String text = ProbeGenerator.generateInlineEnumDefault("python-plus", tmp);

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("[SubmitTicketReplyChannelsEnum.AUDIO]"), text);
        org.junit.jupiter.api.Assertions.assertFalse(text.contains("Reply_channelsEnum"), text);
    }

    /** A required field that holds a model gets a typed value and its import, so the SKILLS.md example type-checks. */
    @Test
    void theSkillsModelExampleBuildsARequiredModelField(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("spec.yaml");
        Files.writeString(
                spec,
                "openapi: 3.0.3\n"
                        + "info: {title: t, version: '1'}\n"
                        + "paths: {}\n"
                        + "components:\n  schemas:\n"
                        + "    Refusal:\n      type: object\n      required: [error]\n      properties:\n"
                        + "        error:\n          type: object\n          properties:\n"
                        + "            code: {type: string}\n");
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "python-plus", Map.of("packageName", "labels", "skipFormatter", "true"), out, spec.toString());
        final String skills = Files.readString(out.resolve("SKILLS.md"));
        assertTrue(skills.contains("from labels.models import RefusalError"), skills);
        assertTrue(skills.contains("Refusal(error=RefusalError())"), skills);
        assertFalse(skills.contains("model_construct("), skills);
        assertFalse(skills.contains("Refusal(error=None)"), skills);
    }

    @Test
    void aModelWithoutADescriptionIsDocumentedByItsName() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        assertEquals("Pet", new BetterPythonCodegen().classDocstring(model));
        model.description = "a * b";
        assertEquals("a \\\\* b", new BetterPythonCodegen().classDocstring(model));
    }

    private static Map<String, String> argument(String kind, boolean optional, String name, String type) {
        return new DecidedArgumentSlot(kind)
                .withSyntax(new BetterPythonCodegen().argumentSyntax())
                .withSignatureType(Map.of("paramName", name, "dataType", type, "nullable", optional), t -> t)
                .slotText();
    }

    @Test
    void aSignatureArgumentIsDeclaredByItsSlot() {
        assertEquals("id: StrictStr", argument("path", false, "id", "StrictStr").get("parameter"));
        assertEquals("body: Item", argument("body", false, "body", "Item").get("parameter"));
        assertEquals("body: Optional[Item] = None", argument("body", true, "body", "Item").get("parameter"));
        assertEquals("options: O", argument("options", false, "options", "O").get("parameter"));
        assertEquals("options: Optional[O] = None", argument("options", true, "options", "O").get("parameter"));
        assertEquals("server: Optional['S'] = None", argument("server", true, "server", "S").get("parameter"));
    }

    @Test
    void aSignatureArgumentIsForwardedByItsSlot() {
        assertEquals("id", argument("path", false, "id", "StrictStr").get("forward"));
        assertEquals("body=body", argument("body", true, "body", "Item").get("forward"));
        assertEquals("options=options", argument("options", true, "options", "O").get("forward"));
    }

    @Test
    void theErrorHandlingExampleDeclaresAndPassesTheSameArguments() {
        assertEquals("body: Optional[Item]", argument("body", true, "body", "Item").get("reportParameter"));
        assertEquals("body: Item", argument("body", false, "body", "Item").get("reportParameter"));
        assertEquals("options: Optional[O] = None", argument("options", true, "options", "O").get("reportParameter"));
        assertEquals("id, ", argument("path", false, "id", "StrictStr").get("reportArgument"));
        assertEquals("body=body, ", argument("body", true, "body", "Item").get("reportArgument"));
        assertEquals("options=options", argument("options", true, "options", "O").get("reportArgument"));
    }


    @Test
    void aResponseHeaderIsTypedAndParsedByItsKind() {
        final List<List<String>> rows = List.of(
                List.of("string", "Optional[str]", "_to_str"),
                List.of("integer", "Optional[int]", "_to_int"),
                List.of("long", "Optional[int]", "_to_int"),
                List.of("number", "Optional[float]", "_to_float"),
                List.of("boolean", "Optional[bool]", "_to_bool"),
                List.of("dateTime", "Optional[datetime.datetime]", "_to_datetime"),
                List.of("list", "Optional[List[str]]", "_to_str"));
        for (final List<String> row : rows) {
            final CodegenProperty value = new CodegenProperty();
            value.baseName = "X-Value";
            value.isInteger = "integer".equals(row.get(0));
            value.isLong = "long".equals(row.get(0));
            value.isNumber = "number".equals(row.get(0));
            value.isBoolean = "boolean".equals(row.get(0));
            value.isDateTime = "dateTime".equals(row.get(0));
            CodegenProperty header = value;
            if ("list".equals(row.get(0))) {
                header = new CodegenProperty();
                header.baseName = "X-Value";
                header.isArray = true;
                header.items = value;
            }
            final org.openapitools.codegen.CodegenResponse response = new org.openapitools.codegen.CodegenResponse();
            response.is2xx = true;
            response.headers.add(header);
            final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
            op.responses = List.of(response);
            final DecidedResponseHeaders.Header decided = DecidedResponseHeaders
                    .of(op, "Get", new BetterPythonCodegen().responseHeaderDialect())
                    .headers()
                    .get(0);
            assertEquals(row.get(1), decided.fieldType());
            assertEquals(row.get(2), decided.parser());
        }
    }


    private static Map<String, Object> spelledCall(Map<String, Object> decorators, Map<String, Object> flags) {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        final Map<String, Object> call = new java.util.HashMap<>(decorators);
        call.putAll(flags);
        op.vendorExtensions.putAll(flags);
        op.vendorExtensions.put("op", call);
        op.vendorExtensions.put("decidedCall", DecidedCall.of(op, call));
        BetterPythonCodegen.spellCall(op);
        return op.vendorExtensions;
    }

    @Test
    void theAuthenticatorOfACallFollowsItsSecurityRequirement() {
        final Map<String, Object> first = Map.of("schemeLiteral", "a");
        final Map<String, Object> second = Map.of("schemeLiteral", "b");
        assertEquals("NO_AUTH", spelledCall(Map.of(), Map.of("securityNone", true)).get("pythonAuthenticator"));
        assertEquals("None", spelledCall(Map.of(), Map.of()).get("pythonAuthenticator"));
        assertEquals(
                "self._scheme_authenticator(\"a\", \"b\")",
                spelledCall(Map.of("securitySchemeOrder", List.of(first, second)), Map.of("hasSecuritySchemes", true))
                        .get("pythonAuthenticator"));
        assertEquals(
                "self._requirement_authenticator((\"a\", \"b\",), (\"b\",))",
                spelledCall(
                                Map.of(
                                        "securityAlternatives",
                                        List.of(
                                                Map.of("schemeIds", List.of(first, second)),
                                                Map.of("schemeIds", List.of(second)))),
                                Map.of("hasSecuritySchemes", true, "hasAllOfGroup", true))
                        .get("pythonAuthenticator"));
    }

    @Test
    void theInvokerOfACallFollowsWhatItReturns() {
        assertEquals("result", spelledCall(Map.of(), Map.of()).get("pythonInvoker"));
        assertEquals("stream", spelledCall(Map.of(), Map.of("streamsBinary", true)).get("pythonInvoker"));
        assertEquals("sse", spelledCall(Map.of(), Map.of("streamsSse", true)).get("pythonInvoker"));
        assertEquals("json_lines", spelledCall(Map.of(), Map.of("streamsJsonLines", true)).get("pythonInvoker"));
    }

    @Test
    void theContentTypeOfACallIsTheDeclaredOneUntilTheCallerChooses() {
        assertEquals(
                "'application/json'",
                spelledCall(Map.of("effectiveConsumes", "application/json"), Map.of()).get("pythonContentType"));
        assertEquals(
                "content_type",
                spelledCall(Map.of(), Map.of("hasMultipleConsumes", true)).get("pythonContentType"));
    }

    @Test
    void thePaginatorCursorIsTypedByTheStyle() {
        final List<List<String>> rows = List.of(
                List.of("isToken", "StrictStr"),
                List.of("isId", "StrictStr"),
                List.of("isOffset", "int"),
                List.of("isPage", "int"),
                List.of("isUrlPaged", "None"));
        for (final List<String> row : rows) {
            final Map<String, Object> pagination = new java.util.HashMap<>(Map.of(row.get(0), true, "cursorType", "StrictStr"));
            BetterPythonCodegen.spellPagination(pagination);
            assertEquals(row.get(1), pagination.get("pythonCursorType"));
            assertEquals("None", pagination.get("pythonHasMoreArgument"));
            pagination.put("hasMorePropertyName", "has_more");
            BetterPythonCodegen.spellPagination(pagination);
            assertEquals("lambda page: page.has_more", pagination.get("pythonHasMoreArgument"));
        }
    }

    @Test
    void theGuardOfAFormFieldFollowsWhetherItIsRequired() {
        final PresenceSyntax syntax = new BetterPythonCodegen().parameterSyntax();
        final Map<String, Object> values = Map.of("name", "caption");
        assertEquals("if options is not None:", syntax.write(true, false, false, values::get).get("formGuard"));
        assertEquals(
                "if options is not None and options.caption is not None:",
                syntax.write(false, false, false, values::get).get("formGuard"));
    }


    private static CodegenProperty requiredProperty(String name, String type) {
        final CodegenProperty property = new CodegenProperty();
        property.name = name;
        property.dataType = type;
        property.isString = "str".equals(type);
        property.isInteger = "int".equals(type);
        property.isLong = "long".equals(type);
        property.isBoolean = "bool".equals(type);
        property.isArray = "list".equals(type);
        property.isMap = "map".equals(type);
        property.isModel = "Label".equals(type);
        return property;
    }

    @Test
    void theModelExampleGivesEachRequiredPropertyAValueOfItsKind() {
        final CodegenProperty label = requiredProperty("label", "Label");
        final CodegenProperty inner = requiredProperty("inner", "Label");
        label.setRequiredVars(List.of(requiredProperty("text", "str"), inner));
        final CodegenModel model = new CodegenModel();
        model.classname = "Item";
        model.requiredVars = List.of(
                requiredProperty("a", "str"),
                requiredProperty("b", "int"),
                requiredProperty("c", "long"),
                requiredProperty("d", "bool"),
                requiredProperty("e", "list"),
                requiredProperty("f", "map"),
                requiredProperty("g", "date"),
                label);
        BetterPythonCodegen.spellExample(model, "labels");
        assertEquals("\nfrom labels.models import Label", model.vendorExtensions.get("pythonExampleImports"));
        assertEquals(
                "Item(a=\"example\", b=1, c=1, d=True, e=[], f={}, g=None, label=Label(text=\"example\", inner=Label()))",
                model.vendorExtensions.get("pythonExampleValue"));
        assertEquals("\n    print(model.a)", model.vendorExtensions.get("pythonExamplePrint"));
    }

    @Test
    void theModelExampleOfAModelWithoutRequiredPropertiesPrintsNothing() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Item";
        BetterPythonCodegen.spellExample(model, "labels");
        assertEquals("Item()", model.vendorExtensions.get("pythonExampleValue"));
        assertEquals("", model.vendorExtensions.get("pythonExamplePrint"));
    }

}
