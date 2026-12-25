package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenComposedSchemas;

/** Unit tests of the naming rules in {@link BetterKotlinCodegen}. */
class BetterKotlinCodegenTest {

    /** The Kotlin generator, with the shared hooks it inherits from its descriptor made callable. */















    private static org.openapitools.codegen.CodegenParameter requestParameter(boolean required) {
        final org.openapitools.codegen.CodegenParameter param = new org.openapitools.codegen.CodegenParameter();
        param.paramName = "tag";
        param.baseName = "tag";
        param.dataType = "String";
        param.isString = true;
        param.required = required;
        param.style = "form";
        param.isExplode = true;
        param.vendorExtensions.put("wireLiteral", "tag");
        param.vendorExtensions.put("optionProbe", "options?.tag");
        param.vendorExtensions.put("optionRead", "options!!.tag");
        return param;
    }

    private static org.openapitools.codegen.CodegenOperation spelled(
            java.util.function.Consumer<org.openapitools.codegen.CodegenOperation> arrange,
            org.openapitools.codegen.CodegenParameter param) {
        param.vendorExtensions.put("decided", io.github.mridang.codegen.generators.operation.DecidedParameter
                .of(param, "String", "Tag", false));
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "find";
        op.path = "/things";
        arrange.accept(op);
        BetterKotlinCodegen.spellRequest(op, "ThingApi");
        return op;
    }








    @Test
    void anOperationWithoutAnOptionsViewReadsItsCallOptionsSafely() {
        final org.openapitools.codegen.CodegenParameter param = requestParameter(false);
        assertEquals("?.", spelled(op -> { }, param).vendorExtensions.get("kotlinOptionsAccess"));
    }

    @Test
    void theApiTemplatesGetTheViewOfTheCall() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = new org.openapitools.codegen.CodegenParameter();
        op.bodyParam.paramName = "thing";
        final org.openapitools.codegen.CodegenServer server = new org.openapitools.codegen.CodegenServer();
        server.vendorExtensions = new java.util.HashMap<>();
        op.servers.add(server);
        op.vendorExtensions.put("op", Map.of("streamItem", "Thing"));
        op.vendorExtensions.put(
                "decided", new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, Map.of()::get));
        new BetterKotlinCodegen().viewCall(op, "ThingApi");
        assertEquals("thing", op.vendorExtensions.get("kotlinBodyArgument"));
        assertEquals("invokeApiForJsonLines", op.vendorExtensions.get("kotlinStreamInvoker"));
        assertEquals("Thing", op.vendorExtensions.get("kotlinStreamItem"));
        org.junit.jupiter.api.Assertions.assertSame(op.vendorExtensions.get("kt"), server.vendorExtensions.get("kt"));
    }

    private static final class SyntaxProbe extends BetterKotlinCodegen {
        Map<String, String> written(String kind, boolean optional, String type) {
            final Map<String, Object> entry = new java.util.HashMap<>();
            entry.put("paramName", "value");
            entry.put("dataType", type);
            entry.put("nullable", optional);
            return new io.github.mridang.codegen.generators.operation.DecidedArgumentSlot(kind)
                    .withSignatureType(entry, spelled -> spelled)
                    .withSyntax(argumentSyntax())
                    .slotText();
        }
    }

    @Test
    void theSignatureFormsAreDeclaredForEverySlot() {
        final SyntaxProbe probe = new SyntaxProbe();
        assertEquals("", probe.written("path", false, "Thing").get("nullMark"));
        assertEquals("?", probe.written("body", true, "Thing").get("nullMark"));
        assertEquals("? = null", probe.written("server", true, "Thing").get("nullDefault"));
        assertEquals(
                "val pageOptions = value ?: ListOptions()",
                probe.written("options", true, "ListOptions").get("pageOptions"));
        assertEquals("", probe.written("path", false, "Thing").get("pageOptions"));
        assertEquals("pageOptions.copy(", probe.written("options", false, "ListOptions").get("pageArgument"));
        assertTrue(String.valueOf(probe.written("options", false, "ListOptions").get("optionsImport"))
                .endsWith(".options.ListOptions"));
    }




    private static final class DescriptorProbe extends BetterKotlinCodegen {
        @Override
        protected String enumRawType(final EnumValueKind kind, final boolean isLong) {
            return super.enumRawType(kind, isLong);
        }

        Set<String> numericDataTypes() {
            return getNumericDataTypes();
        }

        @javax.annotation.Nullable
        String enumDefault(final String type, final String member) {
            return schemaDefaults().formatEnumDefault(type, member);
        }

        @javax.annotation.Nullable
        String dateDefault(final java.time.LocalDate date) {
            return schemaDefaults().formatDateDefault(date);
        }

        @javax.annotation.Nullable
        String dateTimeDefault(final java.time.OffsetDateTime dateTime) {
            return schemaDefaults().formatDateTimeDefault(dateTime);
        }

        @javax.annotation.Nullable
        String mapDefault(final List<Map.Entry<String, String>> entries) {
            return schemaDefaults().formatMapDefault(new Schema<>(), "Int", entries);
        }

        List<Boolean> defaultRules() {
            return List.of(setsDiscriminatorDefaultOnChildren());
        }
    }

    /* A Long enum member takes a bare integer: Kotlin widens it, and the 1L form is noise. */
    @Test
    void aLongEnumMemberIsTheBareNumber() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("5", codegen.formatEnumLiteral(
                io.github.mridang.codegen.generators.model.EnumValueKind.INTEGER, "5", true));
    }

    /* A schema named like a standard-library type would shadow it in the models package. */
    @Test
    void modelsNamedLikeStandardLibraryTypesGetThePrefix() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("ModelError", codegen.toModelName("Error"));
        assertEquals("ModelResult", codegen.toModelName("Result"));
        assertEquals("ModelList", codegen.toModelName("List"));
        assertEquals("ModelException", codegen.toModelName("Exception"));
    }

    /* A schema named like a library type the file imports by name would be read as that import. */
    @Test
    void modelsNamedLikeImportedLibraryTypesGetThePrefix() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("ModelDuration", codegen.toModelName("Duration"));
        assertEquals("ModelURI", codegen.toModelName("URI"));
        assertEquals("ModelLocalDate", codegen.toModelName("LocalDate"));
        assertEquals("Retry", codegen.toModelName("Retry"));
    }

    /* A modifier keyword such as data or value is a legal identifier, so a property with that name keeps it. */
    @Test
    void modifierKeywordsAreNotEscapedButSoftKeywordsAre() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();

        assertEquals("data", codegen.toVarName("data"));
        assertEquals("value", codegen.toVarName("value"));
        assertEquals("_file", codegen.toVarName("file"));
    }

    /* A reference to a map schema named Map names the model ModelMap, not the Kotlin Map. */
    @Test
    void aReferenceToAModelNamedLikeAStandardLibraryTypeNamesTheModel() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        Schema<Object> map = new Schema<>();
        map.setType("object");
        map.setAdditionalProperties(new Schema<>().type("string"));
        Schema<Object> text = new Schema<>();
        text.setType("string");
        OpenAPI openAPI = new OpenAPI().components(new Components()
                .addSchemas("Map", map).addSchemas("Text", text));
        codegen.setOpenAPI(openAPI);
        assertEquals("ModelMap", codegen.getSchemaType(new Schema<>().$ref("#/components/schemas/Map")));
        assertEquals("String", codegen.getSchemaType(new Schema<>().$ref("#/components/schemas/Text")));
    }

    /* The type and import mappings are the descriptor's scalar texts, extra types and imports. */
    @Test
    void typeMappingsComeFromTheModelDescriptor() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("Int", codegen.typeMapping().get("integer"));
        assertEquals("Long", codegen.typeMapping().get("long"));
        assertEquals("ByteArray", codegen.typeMapping().get("File"));
        assertEquals("LocalTime", codegen.typeMapping().get("time"));
        assertEquals("List", codegen.typeMapping().get("array"));
        assertEquals("kotlin.uuid.Uuid", codegen.importMapping().get("Uuid"));
        assertEquals("HashMap", codegen.instantiationTypes().get("map"));
        assertEquals(Set.of("Int", "Long", "Float", "Double", "Short", "BigDecimal"),
                new DescriptorProbe().numericDataTypes());
    }

    /* A list with unique items is a Set, a map a Map with String keys. */
    @Test
    void containersArePrintedWithTheDescriptorPatterns() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setOpenAPI(new OpenAPI().components(new Components()));
        Schema<Object> unique = new Schema<>();
        unique.setType("array");
        unique.setUniqueItems(true);
        unique.setItems(new Schema<>().type("string"));
        Schema<Object> map = new Schema<>();
        map.setType("object");
        map.setAdditionalProperties(new Schema<>().type("integer").format("int64"));
        assertEquals("Set<String>", codegen.getTypeDeclaration(unique));
        assertEquals("Map<String, Long>", codegen.getTypeDeclaration(map));
    }

    /* Defaults are spelled with the descriptor's default patterns. */
    @Test
    void defaultsAreSpelledWithTheDescriptorPatterns() {
        DescriptorProbe codegen = new DescriptorProbe();
        assertEquals("StatusEnum.PLACED", codegen.enumDefault("StatusEnum", "PLACED"));
        assertEquals("java.time.LocalDate.parse(\"2024-01-02\")",
                codegen.dateDefault(java.time.LocalDate.of(2024, 1, 2)));
        assertEquals("java.time.OffsetDateTime.parse(\"2024-01-02T03:04:05Z\")",
                codegen.dateTimeDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05Z")));
        assertEquals("mapOf(\"a\" to 1, \"b\" to 2)",
                codegen.mapDefault(List.of(Map.entry("\"a\"", "1"), Map.entry("\"b\"", "2"))));
        assertEquals(List.of(true), codegen.defaultRules());
    }

    @Test
    void keywordEnumEntriesDropTheEscapeUnderscore() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("TRY", codegen.toEnumVarName("try", "String"));
        assertEquals("CLASS", codegen.toEnumVarName("class", "String"));
    }

    @Test
    void modelsWithOrdinaryNamesKeepTheirName() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("Category", codegen.toModelName("Category"));
        assertEquals("ErrorDetail", codegen.toModelName("ErrorDetail"));
    }

    /* A path or body parameter named like an argument the operations inject is suffixed. */
    @Test
    void parametersNamedLikeInjectedArgumentsGetASuffix() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("optionsParam", codegen.toParamName("options"));
        assertEquals("serverParam", codegen.toParamName("server"));
        assertEquals("requestContentTypeParam", codegen.toParamName("requestContentType"));
        assertEquals("authParam", codegen.toParamName("auth"));
        assertEquals("timeoutParam", codegen.toParamName("timeout"));
        assertEquals("headersParam", codegen.toParamName("headers"));
        assertEquals("maxRetriesParam", codegen.toParamName("max_retries"));
        assertEquals("pathParam", codegen.toParamName("path"));
        assertEquals("urlParam", codegen.toParamName("url"));
    }

    @Test
    void otherParametersKeepTheirName() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("itemId", codegen.toParamName("item_id"));
        assertEquals("status", codegen.toParamName("status"));
    }

    /* The package link options reach the POM and the README (F894). */
    @Test
    void homepageDefaultsToTheRepositoryAndAuthorsAreSplit() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.additionalProperties().put("repositoryUrl", "https://example.com/org/repo");
        codegen.additionalProperties().put("authors", "Ada Lovelace, Alan Turing,, ");
        codegen.additionalProperties().put("documentationUrl", "  ");
        codegen.resolvePackageLinks();

        assertEquals("https://example.com/org/repo", codegen.additionalProperties().get("homepageUrl"));
        assertEquals(
                java.util.List.of(
                        java.util.Map.of("name", "Ada Lovelace"), java.util.Map.of("name", "Alan Turing")),
                codegen.additionalProperties().get("authorList"));
        assertEquals(true, codegen.additionalProperties().get("hasAuthors"));
        assertFalse(codegen.additionalProperties().containsKey("documentationUrl"));
    }

    @Test
    void noLinkOptionsMeansNoLinks() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.resolvePackageLinks();

        assertFalse(codegen.additionalProperties().containsKey("homepageUrl"));
        assertEquals(false, codegen.additionalProperties().get("hasAuthors"));
    }

    @Test
    void anExplicitHomepageIsKept() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.additionalProperties().put("repositoryUrl", "https://example.com/org/repo");
        codegen.additionalProperties().put("homepageUrl", "https://example.com");
        codegen.resolvePackageLinks();

        assertEquals("https://example.com", codegen.additionalProperties().get("homepageUrl"));
    }

    /* Containers share /cache and each runs its shell as PID 1, so $$ is identical in all of them. */
    @Test
    void theFormatterDownloadsKtlintToAUniqueFileThatIsMovedIntoPlace() {
        String commands = String.join("\n", new BetterKotlinCodegen().getFormatterCommands());

        assertTrue(commands.contains("mktemp /cache/ktlint-1.5.0.XXXXXX"));
        assertFalse(commands.contains("$$"));
        assertTrue(commands.contains("mv \"$t\" /cache/ktlint-1.5.0"));
    }

    /* Owner decision: generated Kotlin projects switch ktlint's max-line-length rule off, and no line is marked. */
    @Test
    void theGeneratedProjectSwitchesKtlintMaxLineLengthOff() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.processOpts();

        assertEquals("disabled", codegen.additionalProperties().get("ktlintMaxLineLength"));
        assertEquals(0, codegen.maxLineLength());
    }

    /* A colliding operation name such as status_0 is public API in all twelve SDKs, so ktlint must not reject it. */
    @Test
    void theGeneratedProjectSwitchesKtlintFunctionNamingOff() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.processOpts();

        assertEquals("disabled", codegen.additionalProperties().get("ktlintFunctionNaming"));
    }

    /* The rendered .editorconfig is what ktlint reads, so it must carry the rule switch. */
    @Test
    void theRenderedEditorconfigSwitchesFunctionNamingOff() throws Exception {
        String spec =
                """
                      openapi: 3.1.0
                      info: {title: t, version: '1'}
                      paths:
                        /a: {get: {operationId: status, responses: {'200': {description: ok}}}}
                        /b: {get: {operationId: Status, responses: {'200': {description: ok}}}}
                      """;
        Path out = Files.createTempDirectory("kotlin-editorconfig").toAbsolutePath();
        Path file = Files.createTempFile("kotlin-editorconfig", ".yaml");
        Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
        ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());

        String config = Files.readString(out.resolve(".editorconfig"));

        assertTrue(config.contains("\nktlint_standard_function-naming = disabled\n"));
        assertTrue(config.contains("\nktlint_standard_max-line-length = disabled\n"));
        assertTrue(Files.readString(out.resolve("detekt.yml")).contains("\n  FunctionNaming:\n    active: false\n"));
    }

    /* F827: every operation takes an Options object, even one with no parameter and no security. */
    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterKotlinCodegen().mintsOptionsForEveryOperation());
    }

    /* An Any response or parameter is a plain type; only a model property carries @Contextual. */
    @Test
    void anyOutsideAModelPropertyIsNotContextual() {
        CodegenProperty response = new BetterKotlinCodegen().fromProperty("response", new Schema<>(), false, false);

        assertEquals("Any", response.dataType);
    }

    /* ktlint cannot wrap a declaration, so a model property past 140 columns gets its type on its own line. */
    @Test
    void aModelPropertyPastTheLimitTakesItsTypeOnItsOwnLine() {
        String type = "T".repeat(130) + "? = null,";

        assertEquals(
                List.of("data class A(", "  override val name:", "        " + type, ")"),
                BetterKotlinCodegen.wrapDeclarations(
                        List.of("data class A(", "  override val name: " + type, ")")));
    }

    /* A union accessor whose signature passes the limit takes its return type and body on their own lines. */
    @Test
    void aUnionAccessorPastTheLimitIsWrapped() {
        String type = "X".repeat(75);

        assertEquals(
                List.of("  fun as" + type + "():", "    " + type + "? =", "    actualInstance as? " + type),
                BetterKotlinCodegen.wrapDeclarations(
                        List.of("  fun as" + type + "(): " + type + "? = actualInstance as? " + type)));
    }

    /* The wrap happens before the formatter and only in model files. */
    @Test
    void onlyModelFilesAreWrappedAfterGeneration() throws IOException {
        Path out = Files.createTempDirectory("kotlin-wrap");
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setOutputDir(out.toString());
        codegen.setModelPackage("com.example.models");
        codegen.additionalProperties().put("skipFormatter", "true");
        String line = "  val name: " + "T".repeat(140) + ",";
        Path model = out.resolve("src/main/kotlin/com/example/models/A.kt");
        Path other = out.resolve("src/main/kotlin/Api.kt");
        Files.createDirectories(java.util.Objects.requireNonNull(model.getParent()));
        Files.writeString(model, "data class A(\n" + line + "\n)", java.nio.charset.StandardCharsets.UTF_8);
        Files.writeString(other, "class Api(\n" + line + "\n)", java.nio.charset.StandardCharsets.UTF_8);

        codegen.postProcess();

        assertTrue(Files.readString(model).contains("  val name:\n        TTT"));
        assertTrue(Files.readString(other).contains(line));
    }


    /* The files are wrapped side by side, and every one of them is wrapped. */
    @Test
    void everyModelFileOfALargeOutputIsWrapped() throws IOException {
        Path out = Files.createTempDirectory("kotlin-wrap-many");
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setOutputDir(out.toString());
        codegen.setModelPackage("com.example.models");
        codegen.additionalProperties().put("skipFormatter", "true");
        String line = "  val name: " + "T".repeat(140) + ",";
        List<Path> models = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Path model = out.resolve("src/main/kotlin/com/example/models/M" + i + ".kt");
            Files.createDirectories(java.util.Objects.requireNonNull(model.getParent()));
            Files.writeString(model, "data class M" + i + "(\n" + line + "\n)", java.nio.charset.StandardCharsets.UTF_8);
            models.add(model);
        }

        codegen.postProcess();

        for (Path model : models) {
            assertTrue(Files.readString(model).contains("  val name:\n        TTT"), model.toString());
        }
    }

    /* F862: an authenticator reads the variable the shared generator named for each credential. */
    @Test
    void credentialVariablesAreReadByFieldName() {
        Map<String, Object> ctx =
                Map.of(
                        "envVars",
                        List.of(
                                Map.of("field", "token", "envName", "SHOP_TOKEN"),
                                Map.of("field", "apiKey", "envName", "SHOP_API_KEY")));

        Map<String, String> byField = BetterKotlinCodegen.envNamesByField(ctx);

        assertEquals("SHOP_TOKEN", byField.get("token"));
        assertEquals("SHOP_API_KEY", byField.get("apiKey"));
        assertEquals(2, byField.size());
    }

    @Test
    void aSchemeWithoutCredentialVariablesHasNone() {
        assertTrue(BetterKotlinCodegen.envNamesByField(Map.of()).isEmpty());
    }

    /* F857: the client names each scheme credential after the scheme and imports its authenticator. */
    @Test
    void clientSchemesCarryTheArgumentNameAndTheAuthenticatorPackage(@TempDir Path out) {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setOutputDir(out.toString());
        OpenAPI openAPI = new OpenAPI();
        Components components = new Components();
        components.addSecuritySchemes(
                "api_key", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"));
        components.addSecuritySchemes(
                "object", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"));
        components.addSecuritySchemes(
                "machine",
                new SecurityScheme()
                        .type(SecurityScheme.Type.OAUTH2)
                        .flows(
                                new OAuthFlows()
                                        .clientCredentials(
                                                new OAuthFlow().tokenUrl("https://auth.example.com/token"))));
        openAPI.setComponents(components);

        codegen.processOpenAPI(openAPI);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> schemes =
                (List<Map<String, Object>>) codegen.additionalProperties().get("clientSchemes");
        assertNotNull(schemes);
        assertEquals(3, schemes.size());
        assertEquals("apiKey", schemes.get(0).get("argName"));
        assertEquals("org.openapitools.auth", schemes.get(0).get("authPackage"));
        assertEquals("`object`", schemes.get(1).get("argName"));
        assertEquals("object", schemes.get(1).get("paramName"));
        assertEquals("machine", schemes.get(2).get("argName"));
        assertEquals("org.openapitools.auth.oauth", schemes.get(2).get("authPackage"));
        assertEquals(true, codegen.additionalProperties().get("hasClientSchemes"));
    }

    @Test
    void aSpecWithoutSecuritySchemesHasNoClientSchemes(@TempDir Path out) {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setOutputDir(out.toString());
        codegen.processOpenAPI(new OpenAPI());

        assertEquals(List.of(), codegen.additionalProperties().get("clientSchemes"));
        assertEquals(false, codegen.additionalProperties().get("hasClientSchemes"));
    }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.fromString(\"high\")", unionDefault("String", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals("ReadingLevel.fromLong(7L)", unionDefault("Long", "7L"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(unionDefault("List<String>", "x"));
  }

  @javax.annotation.Nullable
  private static String unionDefault(final String branchType, final String literal) {
    return new BetterKotlinCodegen() {
      @javax.annotation.Nullable
      String union() {
        return schemaDefaults().formatUnionDefault("ReadingLevel", 0, branchType, literal);
      }
    }.union();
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

    /** Kotlin KDoc reads a parameter description with the triple quotes raw. */
    @Test
    void kotlinParamDocKeepsRawTripleQuotes(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, QUOTED_PARAM_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "kotlin-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String doc = lineHolding(out, "triple quotes");
        assertTrue(doc.contains("Holds \"\"\" triple quotes"), doc);
        assertFalse(doc.contains("Holds \\\"\\\"\\\""), doc);
    }

    private static final String REQUIRED_OPTIONS_SPEC =
            """
            openapi: 3.0.3
            info: {title: Order, version: '1'}
            paths:
              /pets/{petId}/reminders:
                post:
                  operationId: scheduleReminder
                  parameters:
                    - {name: petId, in: path, required: true, schema: {type: integer, format: int64}}
                    - {name: channel, in: query, required: true, schema: {type: string}}
                  requestBody:
                    content:
                      application/json:
                        schema: {$ref: '#/components/schemas/Label'}
                  responses:
                    '200': {description: ok}
            components:
              schemas:
                Label: {type: string}
            """;

    /** A required Options object is placed ahead of an optional body, as the shared requiredFirst order does. */
    @Test
    void aRequiredOptionsObjectComesBeforeAnOptionalBody(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, REQUIRED_OPTIONS_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "kotlin-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String signature = lineHolding(out, "fun scheduleReminder(");
        final int petId = signature.indexOf("petId:");
        final int options = signature.indexOf("options:");
        final int body = signature.indexOf("body:");
        assertTrue(petId >= 0 && petId < options, signature);
        assertTrue(options < body, signature);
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

    /* The constraint validator names each model by its simple name and imports it, so no line carries a fully qualified model name. */
    @Test
    void constraintValidatorImportsItsModelsInsteadOfQualifyingThem() throws java.io.IOException {
        final String template = Files.readString(
                Path.of("src/main/resources/templates/kotlin/constraint_validator.mustache"));
        assertFalse(template.contains("{{modelPackage}}.{{classname}}::class"));
        assertFalse(template.contains(": {{modelPackage}}."));
        assertFalse(template.contains("as {{modelPackage}}."));
        assertTrue(template.contains("import {{modelPackage}}.{{classname}}"));
    }

    /* The Kotlin compiler runs inside the Gradle JVM, and 2 GB of heap runs out compiling the SDK generated from the OpenAI specification (measured: 2g fails, 3g passes). */
    @Test
    void theGradleHeapIsLargeEnoughToCompileASpecificationWithThousandsOfModels() throws IOException {
        final String properties = Files.readString(
                Path.of("src/main/resources/templates/kotlin/gradle_properties.mustache"));
        assertTrue(properties.contains("-Xmx{{kotlinInfo.heapGigabytes}}g"));
        assertTrue(properties.contains("\nkotlin.compiler.execution.strategy=in-process\n"));
        assertTrue(properties.contains("\norg.gradle.daemon=false\n"));
    }

    /* A wrapper that retained several variants is written whole by its own serializer; unwrapping it keeps one variant and drops the rest. */
    @Test
    void aWrapperThatRetainedSeveralVariantsIsNotUnwrappedBeforeItIsWritten() throws IOException {
        final String template = Files.readString(Path.of("src/main/resources/templates/kotlin/object_serializer.mustache"));
        assertTrue(template.contains("getMatchedInstances"));
        assertTrue(template.contains("val unwrapped = if (retainsSeveralVariants(obj)) obj else try {"));
        assertTrue(template.contains("if (retainsSeveralVariants(value)) value else try {"));
    }

    /** Reaches the protected multi-flow scheme specs and rendering of the generator. */
    private static final class MultiFlowRenderer extends BetterKotlinCodegen {
        java.util.List<String> renderEachFlow(String schemeId, io.swagger.v3.oas.models.security.SecurityScheme scheme) {
            return buildSchemeAuthSpecs(schemeId, scheme).stream()
                    .map(this::renderSchemeAuthenticator)
                    .collect(java.util.stream.Collectors.toList());
        }

        String renderConstraintValidator() {
            additionalProperties().put("invokerPackage", "com.example.client");
            additionalProperties().put("kotlinInfo", new KotlinInfo(additionalProperties(), text -> text));
            return renderOptionsTemplate("constraint_validator.mustache", new java.util.HashMap<>());
        }
    }

    /* The validator reads the Uuid properties of the models it checks, and a file that names Uuid
     * without the opt-in does not compile (the same opt-in the model and API files carry). */
    @Test
    void theConstraintValidatorOptsInToTheUuidApi() {
        assertTrue(
                new MultiFlowRenderer()
                        .renderConstraintValidator()
                        .contains("@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)"));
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

    /* A long value on a continuation line is suppressed on the val that holds it. */
    @Test
    void aLongContinuationLineIsSuppressedOnItsDeclaration() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        List<String> lines =
                List.of("class Api {", "    val entry =", "        listOf(\"" + "x".repeat(150) + "\")", "}");

        assertEquals(
                List.of(
                        "class Api {",
                        "    @Suppress(\"ktlint:standard:max-line-length\")",
                        "    val entry =",
                        "        listOf(\"" + "x".repeat(150) + "\")",
                        "}"),
                codegen.markLongLine("src/main/kotlin/Api.kt", lines, 2));
    }

    /* A long annotation above the first declaration of the file has no declaration above it. */
    @Test
    void aLongAnnotationAboveTheFirstDeclarationIsSuppressedOnTheDeclarationBelow() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        List<String> lines = List.of("package a", "", "@Serializable(with = " + "X".repeat(150) + "::class)", "class A");

        assertEquals(
                List.of(
                        "package a",
                        "",
                        "@Serializable(with = " + "X".repeat(150) + "::class)",
                        "@Suppress(\"ktlint:standard:max-line-length\")",
                        "class A"),
                codegen.markLongLine("src/main/kotlin/A.kt", lines, 2));
    }

    /* ktlint never measures an import or the package line, so neither is marked. */
    @Test
    void anImportOrPackageLineIsNeverMarked() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        List<String> lines =
                List.of(
                        "package com.example." + "x".repeat(150),
                        "",
                        "import com.example.models." + "X".repeat(120) + " as RoundTrip" + "X".repeat(120));

        assertEquals(lines, codegen.markLongLine("src/test/kotlin/ObjectSerializerTest.kt", lines, 0));
        assertEquals(lines, codegen.markLongLine("src/test/kotlin/ObjectSerializerTest.kt", lines, 2));
    }

    /* A declaration with a very long run of modifiers is found by a scan, not a regex that recurses per modifier. */
    @Test
    void aDeclarationWithAVeryLongRunOfModifiersIsFound() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        String declaration = "public ".repeat(100_000) + "val x: Int = 1";
        List<String> lines = List.of(declaration, "    " + "x".repeat(200));

        assertEquals(
                List.of("@Suppress(\"ktlint:standard:max-line-length\")", declaration, lines.get(1)),
                codegen.markLongLine("src/main/kotlin/Api.kt", lines, 1));
    }

    /* ktlint wants an empty line between a declaration and an annotated one that follows it. */
    @Test
    void theAnnotatedDeclarationKeepsAnEmptyLineFromThePreviousDeclaration() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        String longValue = "    val entry = \"" + "x".repeat(150) + "\"";
        List<String> lines = List.of("class Api {", "    val first = 1", longValue, "}");

        assertEquals(
                List.of(
                        "class Api {",
                        "    val first = 1",
                        "",
                        "    @Suppress(\"ktlint:standard:max-line-length\")",
                        longValue,
                        "}"),
                codegen.markLongLine("src/main/kotlin/Api.kt", lines, 2));
    }

    /* A long KDoc line belongs to the declaration below it, not the one above. */
    @Test
    void aLongCommentLineIsSuppressedOnTheDeclarationBelowIt() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        List<String> lines =
                List.of(
                        "    val first = 1",
                        "    /** " + "x".repeat(150) + " */",
                        "    val second = 2");

        assertEquals(
                List.of(
                        "    val first = 1",
                        "    /** " + "x".repeat(150) + " */",
                        "    @Suppress(\"ktlint:standard:max-line-length\")",
                        "    val second = 2"),
                codegen.markLongLine("src/main/kotlin/Api.kt", lines, 1));
    }

    @Test
    void aLineAlreadySuppressedIsLeftAsItIs() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        List<String> lines =
                List.of(
                        "    @Suppress(\"ktlint:standard:max-line-length\")",
                        "    val entry = \"" + "x".repeat(150) + "\"");

        assertEquals(lines, codegen.markLongLine("src/main/kotlin/Api.kt", lines, 1));
    }

    @Test
    void aFileThatIsNotKotlinIsNotClaimed() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertNull(codegen.markLongLine("README.md", List.of("x".repeat(150)), 0));
    }

    /* A model file imports what its types print: no collection type and no sibling model. */
    @Test
    void aModelFileImportsTheLibraryTypesItPrints() throws java.io.IOException {
        String spec =
                """
                      openapi: 3.0.3
                      info: {title: t, version: '1'}
                      paths: {}
                      components:
                        schemas:
                          Pet:
                            type: object
                            properties:
                              born: {type: string, format: date}
                              tags: {type: array, items: {$ref: '#/components/schemas/Tag'}}
                          Tag: {type: object, properties: {id: {type: integer}}}
                      """;
        Path out = Files.createTempDirectory("kotlin-model-imports").toAbsolutePath();
        Path file = Files.createTempFile("kotlin-model-imports", ".yaml");
        Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
        ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());

        Path pet;
        try (Stream<Path> files = Files.walk(out)) {
            pet = files.filter(p -> p.getFileName().toString().equals("Pet.kt")).findFirst().orElseThrow();
        }
        List<String> imports = Files.readAllLines(pet).stream()
                .filter(line -> line.startsWith("import java.") || line.startsWith("import kotlin.")
                        || line.contains(".models."))
                .sorted()
                .collect(java.util.stream.Collectors.toList());

        assertEquals(List.of("import java.time.LocalDate"), imports);
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final DescriptorProbe codegen = new DescriptorProbe();
    assertEquals("Int", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("Long", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("Double", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("Boolean", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("String", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  /** A scheme whose name keeps an acronym gets a file named after its class, which ktlint requires. */
  @Test
  void aSchemeAuthenticatorFileIsNamedAfterItsClass() throws IOException {
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          securitySchemes:
                            HTTPBearer:
                              type: http
                              scheme: bearer
                        """;
    final Path out = Files.createTempDirectory("kotlin-scheme-file-name").toAbsolutePath();
    final Path file = Files.createTempFile("kotlin-scheme-file-name", ".yaml");
    Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());
    try (Stream<Path> files = Files.walk(out)) {
      assertTrue(files.anyMatch(p -> p.getFileName().toString().equals("HTTPBearerAuthenticator.kt")));
    }
  }

  /** A discriminator default on an enum-typed property is the enum entry, not the string literal. */
  @Test
  void aDiscriminatorDefaultOnAnEnumIsTheEntryInKotlin() throws IOException {
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Sink:
                              oneOf:
                                - $ref: '#/components/schemas/HttpSink'
                                - $ref: '#/components/schemas/QueueSink'
                              discriminator:
                                propertyName: type
                                mapping:
                                  http: HttpSink
                                  queue: QueueSink
                            HttpSink:
                              type: object
                              required: [type]
                              properties:
                                type:
                                  type: string
                                  enum: [http]
                            QueueSink:
                              type: object
                              required: [type]
                              properties:
                                type:
                                  type: string
                                  enum: [queue]
                        """;
    final Path out = Files.createTempDirectory("kotlin-enum-discriminator").toAbsolutePath();
    final Path file = Files.createTempFile("kotlin-enum-discriminator", ".yaml");
    Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("HttpSink.kt")).findFirst().orElseThrow(),
          java.nio.charset.StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("TypeEnum.HTTP"));
    assertFalse(model.contains("= \"http\""));
  }

  /** A null default on a nullable uri property is the null literal, not the string "null". */
  @Test
  void aNullDefaultOnANullableUriIsTheNullLiteralInKotlin() throws IOException {
        final String spec =
                """
                        openapi: 3.1.0
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Settings:
                              type: object
                              properties:
                                logo:
                                  type: [string, "null"]
                                  format: uri
                                  default: null
                        """;
    final Path out = Files.createTempDirectory("kotlin-null-uri-default").toAbsolutePath();
    final Path file = Files.createTempFile("kotlin-null-uri-default", ".yaml");
    Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("Settings.kt")).findFirst().orElseThrow(),
          java.nio.charset.StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("= null"));
    assertFalse(model.contains("= \"null\""));
  }

    /* detekt's ParameterWrapping rejects several calls run on the constructor line. */
    @Test
    void aListDefaultOfSeveralCallsWritesOneElementPerLine() {
        Schema<?> list = new io.swagger.v3.oas.models.media.ArraySchema()
                .items(new io.swagger.v3.oas.models.media.DateSchema());
        list.setDefault(List.of("2024-01-02", "2024-03-04"));

        String value = java.util.Objects.requireNonNull(
                new BetterKotlinCodegen().fromProperty("dates", list, false, false).defaultValue);

        assertTrue(value.startsWith("listOf(\n        "), value);
        assertTrue(value.endsWith(",\n    )"), value);
    }

  @Test
  void aRequiredNullablePropertyWithADefaultStillWritesItsNull(@TempDir final Path dir)
      throws IOException {
    final Path file = dir.resolve("openapi.yaml");
        Files.writeString(
                file,
                """
                            openapi: 3.1.0
                            info: {title: T, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Bag:
                                  type: object
                                  required: [tags]
                                  properties:
                                    tags:
                                      anyOf:
                                        - {type: array, items: {type: string}, default: []}
                                        - {type: 'null'}
                            """);
    final Path out = dir.resolve("out");

    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final Path model =
          files.filter(f -> f.endsWith("Bag.kt")).findFirst().orElseThrow();
      final String text = Files.readString(model);
      org.junit.jupiter.api.Assertions.assertTrue(
          text.matches("(?s).*@[\\w.]*WritesNull\\s+val tags:.*= listOf\\(\\).*"), text);
    }
  }

  @Test
  void aPropertyDocCommentNamesThePropertyAsDeclared(@TempDir final Path dir) throws IOException {
    final Path file = dir.resolve("openapi.yaml");
        Files.writeString(
                file,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Holder:
                                  type: object
                                  properties:
                                    TypeOf:
                                      type: string
                            """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, file.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("Holder.kt")).findFirst().orElseThrow());
      assertFalse(model.contains("_typeOf"), model);
    }
  }

    @org.junit.jupiter.api.Test
    void aValidationCheckIsSpelledForTheValidatorFile() {
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2"));
            check.put("keyword", "minItems");
            new BetterKotlinCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("minSize", check.get("checkFunction"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2", "limitDouble", "2.0"));
            check.put("keyword", "minimum");
            new BetterKotlinCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("2.0", check.get("checkArgument"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("pattern", "a$"));
            check.put("keyword", "pattern");
            new BetterKotlinCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("\"a\\$\"", check.get("checkArgument"));
        }
    }

    @org.junit.jupiter.api.Test
    void anOptionIsReadThroughTheNullabilityOfTheOptionsObject() {
        for (final boolean required : new boolean[] {true, false}) {
            final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
            final org.openapitools.codegen.CodegenParameter param = new org.openapitools.codegen.CodegenParameter();
            param.paramName = "limit";
            op.queryParams.add(param);
            op.vendorExtensions.put("op", Map.of("optionsParamRequired", required));
            BetterKotlinCodegen.spellOptionReads(op);
            assertEquals(required ? "options.limit" : "options?.limit", param.vendorExtensions.get("optionProbe"));
            assertEquals(required ? "options.limit" : "options!!.limit", param.vendorExtensions.get("optionRead"));
        }
    }

    @Test
    @DisplayName("an ordered multipart body has a Kotlin table of its positional encodings")
    void anOrderedBodyHasItsKotlinTable() {
        final org.openapitools.codegen.CodegenParameter body = new org.openapitools.codegen.CodegenParameter();
        body.paramName = "body";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_PREFIX,
                List.of(Map.of("contentType", "text/plain", "headers", List.of())));
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("headers", List.of(Map.of("name", "X-A", "value", "b"))));
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = body;

        final List<Map<String, Object>> table = BetterKotlinCodegen.orderedTable(op);

        final Map<?, ?> row = nn(table.get(0));
        assertAll(
                () -> assertEquals("body", row.get("argName")),
                () -> assertEquals("ValueSerializer.partEncoding(\"text/plain\", listOf())", row.get("prefixText")),
                () -> assertEquals("ValueSerializer.partEncoding(null, listOf(\"X-A\" to \"b\"))", row.get("itemText")));
    }

    private static <T> T nn(@javax.annotation.Nullable final T value) {
        return Objects.requireNonNull(value);
    }

    @Test
    @DisplayName("a body that is not ordered has no Kotlin table")
    void aPlainBodyHasNoKotlinTable() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = new org.openapitools.codegen.CodegenParameter();

        assertTrue(BetterKotlinCodegen.orderedTable(op).isEmpty());
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = BetterKotlinCodegen.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(expression.contains("ValueSerializer.nestedEncoding(mapOf(\"b\" to "), expression);
        org.junit.jupiter.api.Assertions.assertEquals("null", BetterKotlinCodegen.nestedExpression(null));
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "a \\\"b\\\" c's */ d ]]> \\$e #{f} \\\\g",
        new BetterKotlinCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

    /** The files of the API package sit where {@code apiPackage} says, beside the classes they share it with (#533). */
    @Test
    void everyFileSitsInTheFolderOfItsPackage(@TempDir final Path out) throws IOException {
        ProbeGenerator.generate(
                "kotlin-plus",
                Map.of(
                        "skipFormatter", "true",
                        "invokerPackage", "com.acme.sdk",
                        "apiPackage", "com.acme.calls",
                        "modelPackage", "com.acme.shapes",
                        "generateUnitTests", "true"),
                out);
        final Pattern declared = Pattern.compile("(?m)^package ([\\w.]+)");
        final List<String> misplaced = new java.util.ArrayList<>();
        final Set<String> packages = new java.util.TreeSet<>();
        try (Stream<Path> files = Files.walk(out)) {
            for (final Path file : files.filter(f -> f.toString().endsWith(".kt")).toList()) {
                final java.util.regex.Matcher line = declared.matcher(Files.readString(file, java.nio.charset.StandardCharsets.UTF_8));
                if (line.find()) {
                    packages.add(line.group(1));
                    if (!Objects.requireNonNull(file.getParent()).endsWith(line.group(1).replace('.', '/'))) {
                        misplaced.add(out.relativize(file) + ": " + line.group(1));
                    }
                }
            }
        }
        assertEquals(List.of(), misplaced);
        assertTrue(packages.contains("com.acme.calls"), packages.toString());
        assertFalse(packages.contains("com.acme.sdk.api"), packages.toString());
    }
}
