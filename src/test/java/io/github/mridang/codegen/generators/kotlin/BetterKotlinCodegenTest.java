package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ImportDeriver;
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
import java.util.TreeSet;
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
            return formatEnumDefault(type, member);
        }

        @javax.annotation.Nullable
        String dateDefault(final java.time.LocalDate date) {
            return formatDateDefault(date);
        }

        @javax.annotation.Nullable
        String dateTimeDefault(final java.time.OffsetDateTime dateTime) {
            return formatDateTimeDefault(dateTime);
        }

        @javax.annotation.Nullable
        String mapDefault(final List<Map.Entry<String, String>> entries) {
            return formatMapDefault(new Schema<>(), "Int", entries);
        }

        List<Boolean> defaultRules() {
            return List.of(rendersInlineEnumDefaults(), setsDiscriminatorDefaultOnChildren());
        }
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
        assertEquals(List.of(true, true), codegen.defaultRules());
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

    private static CodegenProperty property(String dataType, boolean required, boolean nullable) {
        CodegenProperty prop = new CodegenProperty();
        prop.dataType = dataType;
        prop.required = required;
        prop.isNullable = nullable;
        return prop;
    }

    /* BigDecimal.equals depends on the scale, so a container of decimals compares by numeric value too (F455). */
    @Test
    void containersOfDecimalsAreComparedByNumericValue() {
        CodegenProperty list = property("List<BigDecimal>", false, false);
        assertTrue(BetterKotlinCodegen.markEquality(list));
        assertEquals(true, list.vendorExtensions.get("eqDecimalList"));
        assertEquals(true, list.vendorExtensions.get("eqDecimalContainer"));
        assertEquals(true, list.vendorExtensions.get("eqDecimalNullable"));

        CodegenProperty set = property("LinkedHashSet<BigDecimal>", true, false);
        assertTrue(BetterKotlinCodegen.markEquality(set));
        assertEquals(true, set.vendorExtensions.get("eqDecimalSet"));
        assertEquals(false, set.vendorExtensions.get("eqDecimalNullable"));

        CodegenProperty map = property("Map<String, BigDecimal>", true, true);
        assertTrue(BetterKotlinCodegen.markEquality(map));
        assertEquals(true, map.vendorExtensions.get("eqDecimalMap"));
        assertEquals(true, map.vendorExtensions.get("eqDecimalNullable"));
    }

    /* A numeric enum is declared with its enum class, so it is compared and hashed as an enum and never
     * with stripTrailingZeros, which only a BigDecimal has. */
    @Test
    void aNumericEnumIsNotComparedAsADecimal() {
        CodegenProperty mode = property("BigDecimal", false, false);
        mode.isEnum = true;
        mode.datatypeWithEnum = "ModeEnum";

        assertFalse(BetterKotlinCodegen.markEquality(mode));
        assertEquals(false, mode.vendorExtensions.get("eqDecimal"));

        CodegenProperty modes = property("List<BigDecimal>", true, false);
        modes.items = property("BigDecimal", true, false);
        modes.items.isEnum = true;
        assertFalse(BetterKotlinCodegen.markEquality(modes));
        assertEquals(false, modes.vendorExtensions.get("eqDecimalList"));
    }

    @Test
    void otherContainersKeepTheDefaultEquality() {
        assertFalse(BetterKotlinCodegen.markEquality(property("List<String>", true, false)));
        assertFalse(BetterKotlinCodegen.markEquality(property("Map<String, Long>", true, false)));
        CodegenProperty plain = property("List<Int>", true, false);
        BetterKotlinCodegen.markEquality(plain);
        assertEquals(false, plain.vendorExtensions.get("eqDecimalContainer"));
    }

    /* A nullable java.time field is compared with a null check and equals(), because Kotlin 2.2
     * warns that == on a nullable value-based type is identity-sensitive (#124). */
    @Test
    void nullableTimeFieldsAreComparedWithoutAnIdentitySensitiveOperation() {
        CodegenProperty optional = property("OffsetDateTime", false, false);
        BetterKotlinCodegen.markEquality(optional);
        assertEquals(true, optional.vendorExtensions.get("eqValueBased"));

        CodegenProperty qualified = property("java.time.Duration", true, true);
        BetterKotlinCodegen.markEquality(qualified);
        assertEquals(true, qualified.vendorExtensions.get("eqValueBased"));

        CodegenProperty required = property("LocalDate", true, false);
        BetterKotlinCodegen.markEquality(required);
        assertEquals(false, required.vendorExtensions.get("eqValueBased"));

        CodegenProperty text = property("String", false, false);
        BetterKotlinCodegen.markEquality(text);
        assertEquals(false, text.vendorExtensions.get("eqValueBased"));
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

    @Test
    void theFormatterDownloadsKtlintToAFileNamedForItsOwnProcess() {
        String commands = String.join("\n", new BetterKotlinCodegen().getFormatterCommands());

        assertTrue(commands.contains("/cache/ktlint-1.5.0.part.$$"));
        assertFalse(commands.contains("/cache/ktlint-1.5.0.part "));
    }

    /* F827: every operation takes an Options object, even one with no parameter and no security. */
    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterKotlinCodegen().mintsOptionsForEveryOperation());
    }

    private static CodegenModel unionOf(String... types) {
        CodegenModel model = new CodegenModel();
        List<CodegenProperty> variants = new ArrayList<>();
        for (String type : types) {
            CodegenProperty variant = new CodegenProperty();
            variant.dataType = type;
            variants.add(variant);
        }
        model.setComposedSchemas(new CodegenComposedSchemas(List.of(), variants, List.of(), null));
        return model;
    }

    /* An Any response or parameter is a plain type; only a model property carries @Contextual. */
    @Test
    void anyOutsideAModelPropertyIsNotContextual() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();

        CodegenProperty response = codegen.fromProperty("response", new Schema<>(), false, false);
        assertEquals("Any", response.dataType);

        CodegenProperty field = codegen.fromProperty("field", new Schema<>(), false, false);
        codegen.postProcessModelProperty(new CodegenModel(), field);
        assertEquals("@Contextual Any", field.dataType);
    }

    /* F878: a union names its variants for the typed factories and accessors. */
    @Test
    void namesTheVariantsOfAUnion() {
        CodegenModel model = unionOf("Reservation", "List<String>", "ByteArray", "Map<String, Any>");

        nameUnionVariants(model);

        List<CodegenProperty> variants = model.getComposedSchemas().getOneOf();
        assertEquals("Reservation", variants.get(0).vendorExtensions.get("variantName"));
        assertEquals("ListOfString", variants.get(1).vendorExtensions.get("variantName"));
        assertEquals("ByteArray", variants.get(2).vendorExtensions.get("variantName"));
        assertEquals("MapOfStringAny", variants.get(3).vendorExtensions.get("variantName"));
    }

    /* An erased generic type cannot be tested with `is`, and `is Any` is always true. */
    @Test
    void onlyABareClassNameVariantGetsAnIsAndAsAccessor() {
        CodegenModel model = unionOf("Reservation", "ByteArray", "List<String>", "Any");

        nameUnionVariants(model);

        List<CodegenProperty> variants = model.getComposedSchemas().getOneOf();
        assertEquals(true, variants.get(0).vendorExtensions.get("isPlainVariant"));
        assertEquals(true, variants.get(1).vendorExtensions.get("isPlainVariant"));
        assertEquals(false, variants.get(2).vendorExtensions.get("isPlainVariant"));
        assertEquals(false, variants.get(3).vendorExtensions.get("isPlainVariant"));
    }

    /* ktlint cannot wrap a signature, so an accessor past 140 columns gets its return type on its own line. */
    @Test
    void aLongVariantAccessorIsWrappedAndAShortOneIsNot() {
        String longType = "Audit" + "X".repeat(70);
        CodegenModel model = unionOf("Reservation", longType);

        nameUnionVariants(model);

        List<CodegenProperty> variants = model.getComposedSchemas().getOneOf();
        assertEquals(false, variants.get(0).vendorExtensions.get("accessorWraps"));
        assertEquals(true, variants.get(1).vendorExtensions.get("accessorWraps"));
    }

    @Test
    void variantsThatWouldShareANameAreNumbered() {
        CodegenModel model = unionOf("String", "kotlin.String", "Int");

        nameUnionVariants(model);

        List<CodegenProperty> variants = model.getComposedSchemas().getOneOf();
        assertEquals("String", variants.get(0).vendorExtensions.get("variantName"));
        assertEquals("String2", variants.get(1).vendorExtensions.get("variantName"));
        assertEquals("Int", variants.get(2).vendorExtensions.get("variantName"));
    }

    /* F878: an anyOf wrapper has the same typed accessors as a oneOf wrapper. */
    @Test
    void namesTheVariantsOfAnAnyOfUnion() {
        CodegenModel model = new CodegenModel();
        CodegenProperty first = new CodegenProperty();
        first.dataType = "Medication";
        CodegenProperty second = new CodegenProperty();
        second.dataType = "List<String>";
        model.setComposedSchemas(
                new CodegenComposedSchemas(List.of(), List.of(), List.of(first, second), null));

        nameUnionVariants(model);

        assertEquals("Medication", first.vendorExtensions.get("variantName"));
        assertEquals(true, first.vendorExtensions.get("isPlainVariant"));
        assertEquals("ListOfString", second.vendorExtensions.get("variantName"));
        assertEquals(false, second.vendorExtensions.get("isPlainVariant"));
    }

    @Test
    void aModelWithoutAUnionIsLeftAlone() {
        nameUnionVariants(new CodegenModel());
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
    final BetterKotlinCodegen codegen = new BetterKotlinCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.fromString(\"high\")", codegen.formatUnionDefault("ReadingLevel", 0, "String", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.fromLong(7L)", codegen.formatUnionDefault("ReadingLevel", 1, "Long", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterKotlinCodegen().formatUnionDefault("ReadingLevel", 0, "List<String>", "x"));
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
            String.join(
                    "\n",
                    "openapi: 3.0.3",
                    "info: {title: Order, version: '1'}",
                    "paths:",
                    "  /pets/{petId}/reminders:",
                    "    post:",
                    "      operationId: scheduleReminder",
                    "      parameters:",
                    "        - {name: petId, in: path, required: true, schema: {type: integer, format: int64}}",
                    "        - {name: channel, in: query, required: true, schema: {type: string}}",
                    "      requestBody:",
                    "        content:",
                    "          application/json:",
                    "            schema: {$ref: '#/components/schemas/Label'}",
                    "      responses:",
                    "        '200': {description: ok}",
                    "components:",
                    "  schemas:",
                    "    Label: {type: string}",
                    "");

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

    /* Only the direct children of the model package folder are model or enum sources. */
    @Test
    void onlyModelAndEnumSourceFilesClaimTheirImports() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setModelPackage("com.example.models");

        assertNotNull(codegen.importDelimiters("src/main/kotlin/com/example/models/Pet.kt"));
        assertNotNull(codegen.importDelimiters("out/src/main/kotlin/com/example/models/Tier.kt"));
        assertNull(codegen.importDelimiters("src/main/kotlin/com/example/models/nested/Pet.kt"));
        assertNull(codegen.importDelimiters("src/main/kotlin/com/example/api/PetApi.kt"));
        assertNull(codegen.importDelimiters("src/test/kotlin/com/example/models/PetTest.kt"));
        assertNull(codegen.importDelimiters("src/main/kotlin/com/example/models/README.md"));
    }

    @Test
    void aKotlinImportLineNamesTheQualifiedType() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        assertEquals("import java.time.LocalDate", codegen.formatImportLine("java.time.LocalDate"));
    }

    /* Only the import block is read, so an import-looking comment is not a present import. */
    @Test
    void presentImportsReadsTheImportBlockOnly() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        String text =
                String.join(
                        "\n",
                        "// import com.example.Ignored",
                        "package com.example.models",
                        "",
                        "import java.time.LocalDate",
                        "import kotlinx.serialization.Serializable as Ser",
                        "",
                        "@Serializable",
                        "data class Pet(val born: LocalDate)");

        assertEquals(
                Set.of("java.time.LocalDate", "kotlinx.serialization.Serializable"),
                codegen.presentImports("src/main/kotlin/com/example/models/Pet.kt", text));
    }

    /* An unused import goes, a missing one comes in; the same-package model and the comment do not. */
    @Test
    void rewriteImportBlockDropsUnusedImportsAndAddsMissingOnes() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setModelPackage("com.example.models");
        String path = "src/main/kotlin/com/example/models/Pet.kt";
        String text =
                String.join(
                        "\n",
                        "// Generated by: https://openapi-generator.tech",
                        "",
                        "@file:UseSerializers(Base64ByteArraySerializer::class)",
                        "",
                        "package com.example.models",
                        "",
                        "import java.time.Duration",
                        "import kotlinx.serialization.Serializable",
                        "import kotlinx.serialization.UseSerializers",
                        "import org.openapitools.Base64ByteArraySerializer",
                        "",
                        "@Serializable",
                        "data class Pet(",
                        "    val born: LocalDate,",
                        "    val owner: Owner,",
                        "    val avatar: URI?,",
                        ") {",
                        "    // Duration is only named in this comment",
                        "}",
                        "");
        ImportDeriver deriver =
                new ImportDeriver(
                        Map.of("Owner", "com.example.models.Owner"),
                        codegen.libraryTypeImports(),
                        codegen.neverDropImports(),
                        Objects.requireNonNull(codegen.importDelimiters(path)));

        String rewritten =
                codegen.rewriteImportBlock(path, text, deriver.derive(text, Set.of("Pet")));

        assertEquals(
                String.join(
                        "\n",
                        "// Generated by: https://openapi-generator.tech",
                        "",
                        "@file:UseSerializers(Base64ByteArraySerializer::class)",
                        "",
                        "package com.example.models",
                        "",
                        "import kotlinx.serialization.Serializable",
                        "import kotlinx.serialization.UseSerializers",
                        "import org.openapitools.Base64ByteArraySerializer",
                        "import java.net.URI",
                        "import java.time.LocalDate",
                        "",
                        "@Serializable",
                        "data class Pet(",
                        "    val born: LocalDate,",
                        "    val owner: Owner,",
                        "    val avatar: URI?,",
                        ") {",
                        "    // Duration is only named in this comment",
                        "}",
                        ""),
                rewritten);
    }

    /* A file with no import block gets its imports after the package line. */
    @Test
    void rewriteImportBlockAddsABlockAfterThePackageLine() {
        BetterKotlinCodegen codegen = new BetterKotlinCodegen();
        codegen.setModelPackage("com.example.models");
        String path = "src/main/kotlin/com/example/models/Tag.kt";
        String text =
                String.join(
                        "\n",
                        "package com.example.models",
                        "",
                        "@Serializable",
                        "data class Tag(val id: Uuid)",
                        "");

        assertEquals(
                String.join(
                        "\n",
                        "package com.example.models",
                        "",
                        "import kotlinx.serialization.Serializable",
                        "import org.openapitools.Base64ByteArraySerializer",
                        "import kotlin.uuid.Uuid",
                        "",
                        "@Serializable",
                        "data class Tag(val id: Uuid)",
                        ""),
                codegen.rewriteImportBlock(
                        path,
                        text,
                        new TreeSet<>(
                                List.of(
                                        "kotlinx.serialization.Serializable",
                                        "org.openapitools.Base64ByteArraySerializer",
                                        "kotlin.uuid.Uuid"))));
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

    /** Runs the model through the shared post-processing, which names its union variants (#299). */
    private static void nameUnionVariants(final CodegenModel model) {
        model.name = "Union";
        model.classname = "Union";
        final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
        modelMap.setModel(model);
        final org.openapitools.codegen.model.ModelsMap modelsMap = new org.openapitools.codegen.model.ModelsMap();
        modelsMap.setModels(List.of(modelMap));
        new BetterKotlinCodegen().postProcessAllModels(Map.of("Union", modelsMap));
    }

  @Test
  void aListOfListsOfByteArraysComparesEachLevelByContent() {
    assertEquals(
        "a.size == b.size && a.zip(b).all { (x1, y1) -> x1.size == y1.size"
            + " && x1.zip(y1).all { (x2, y2) -> x2.contentEquals(y2) } }",
        BetterKotlinCodegen.deepByteArrayEquals("List<List<ByteArray>>", "a", "b", 1));
    assertEquals(
        "e.fold(0) { acc1, e1 -> 31 * acc1 + e1.contentHashCode() }",
        BetterKotlinCodegen.deepByteArrayHash("List<ByteArray>", "e", 1));
  }

  @Test
  void aMapOfListsOfByteArraysComparesByKeyThenLevel() {
    assertEquals(
        "m.keys == n.keys && m.all { (k1, v1) -> v1.size == n[k1]!!.size"
            + " && v1.zip(n[k1]!!).all { (x2, y2) -> x2.contentEquals(y2) } }",
        BetterKotlinCodegen.deepByteArrayEquals("Map<String, List<ByteArray>>", "m", "n", 1));
  }

  @Test
  void aListOfByteArraysKeepsTheOneLevelComparison() {
    assertEquals(
        "a.size == b.size && a.zip(b).all { (x1, y1) -> x1.contentEquals(y1) }",
        BetterKotlinCodegen.deepByteArrayEquals("List<ByteArray>", "a", "b", 1));
    assertEquals("e.contentHashCode()", BetterKotlinCodegen.deepByteArrayHash("ByteArray", "e", 1));
  }

  /** A scheme whose name keeps an acronym gets a file named after its class, which ktlint requires. */
  @Test
  void aSchemeAuthenticatorFileIsNamedAfterItsClass() throws IOException {
    final String spec = String.join(
        "\n",
        "openapi: 3.0.3",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  securitySchemes:",
        "    HTTPBearer:",
        "      type: http",
        "      scheme: bearer",
        "");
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
    final String spec = String.join(
        "\n",
        "openapi: 3.0.3",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  schemas:",
        "    Sink:",
        "      oneOf:",
        "        - $ref: '#/components/schemas/HttpSink'",
        "        - $ref: '#/components/schemas/QueueSink'",
        "      discriminator:",
        "        propertyName: type",
        "        mapping:",
        "          http: HttpSink",
        "          queue: QueueSink",
        "    HttpSink:",
        "      type: object",
        "      required: [type]",
        "      properties:",
        "        type:",
        "          type: string",
        "          enum: [http]",
        "    QueueSink:",
        "      type: object",
        "      required: [type]",
        "      properties:",
        "        type:",
        "          type: string",
        "          enum: [queue]",
        "");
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
    final String spec = String.join(
        "\n",
        "openapi: 3.1.0",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  schemas:",
        "    Settings:",
        "      type: object",
        "      properties:",
        "        logo:",
        "          type: [string, \"null\"]",
        "          format: uri",
        "          default: null",
        "");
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
}

