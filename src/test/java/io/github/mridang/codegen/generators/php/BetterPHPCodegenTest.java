package io.github.mridang.codegen.generators.php;

import static org.assertj.core.api.Assertions.assertThat;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * Validates the string-literal rendering that the PHP authenticator wrappers use
 * for an apiKey parameter name, token URL and scope names, so a legal header or
 * query name never breaks the generated source.
 */
class BetterPHPCodegenTest {

    @Test
    void aDecimalBoundComparesThroughItsMethodsNotAnOperator() {
        final Map<String, Object> check = new HashMap<>();
        check.put("isMinimum", true);
        check.put("limit", "1.5");
        assertEquals("$property->isLessThan(\\Brick\\Math\\BigDecimal::of('1.5'))",
                BetterPHPCodegen.phpBoundCondition(check, true));
    }

    @Test
    void anIntegerExclusiveBoundComparesWithTheOperator() {
        final Map<String, Object> check = new HashMap<>();
        check.put("isExclusiveMaximum", true);
        check.put("limit", "10");
        assertEquals("$property >= 10", BetterPHPCodegen.phpBoundCondition(check, false));
    }

    @Test
    void aCheckThatIsNotABoundHasNoCondition() {
        final Map<String, Object> check = new HashMap<>();
        check.put("isMultipleOf", true);
        check.put("limit", "2");
        assertNull(BetterPHPCodegen.phpBoundCondition(check, true));
    }

    @Test
    void quoteInNameIsEscaped() {
        assertEquals("'X-Api\\'Key'", BetterPHPCodegen.toPhpStringLiteral("X-Api'Key"));
    }

    @Test
    void backslashInNameIsEscaped() {
        assertEquals("'a\\\\b'", BetterPHPCodegen.toPhpStringLiteral("a\\b"));
    }

    @Test
    void dollarSignStaysLiteralInSingleQuotes() {
        assertEquals("'$apiKey'", BetterPHPCodegen.toPhpStringLiteral("$apiKey"));
    }

    @Test
    void controlCharacterUsesDoubleQuotedEscape() {
        assertEquals("\"a\\tb\\$c\"", BetterPHPCodegen.toPhpStringLiteral("a\tb$c"));
    }

    @Test
    void placesTheServerBeforeAnOptionalOptionsObject() {
        final Map<String, Object> path = Map.of("paramName", "petId");
        final Map<String, Object> options =
                Map.of("paramName", "options", "isOptions", true, "nullable", true);
        final Map<String, Object> server = Map.of("paramName", "server", "isServer", true);

        assertEquals(
                List.of(path, server, options),
                BetterPHPCodegen.serverBeforeOptions(List.of(path, options, server)));
    }

    @Test
    void keepsARequiredOptionsObjectBeforeTheServer() {
        final Map<String, Object> path = Map.of("paramName", "petId");
        final Map<String, Object> options = Map.of("paramName", "options", "isOptions", true);
        final Map<String, Object> server = Map.of("paramName", "server", "isServer", true);

        assertEquals(
                List.of(path, options, server),
                BetterPHPCodegen.serverBeforeOptions(List.of(path, options, server)));
    }

    @Test
    void keepsASignatureWithoutAServerUnchanged() {
        final Map<String, Object> path = Map.of("paramName", "petId");
        final Map<String, Object> options =
                Map.of("paramName", "options", "isOptions", true, "nullable", true);

        assertEquals(
                List.of(path, options), BetterPHPCodegen.serverBeforeOptions(List.of(path, options)));
    }

    @Test
    void prefixesAModelNamedLikeAForbiddenClassName() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("ModelString", codegen.toModelName("String"));
        assertEquals("ModelObject", codegen.toModelName("Object"));
        assertEquals("ModelInt", codegen.toModelName("Int"));
        assertEquals("ModelMixed", codegen.toModelName("Mixed"));
    }

    @Test
    void keepsAModelNamedLikeAnSdkOrBuiltInTypeThatPhpAllows() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("Error", codegen.toModelName("Error"));
        assertEquals("Result", codegen.toModelName("Result"));
        assertEquals("Pet", codegen.toModelName("Pet"));
    }

    @Test
    void suffixesAParameterNamedLikeAnInjectedArgument() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("optionsParam", codegen.toParamName("options"));
        assertEquals("serverParam", codegen.toParamName("server"));
        assertEquals("requestContentTypeParam", codegen.toParamName("requestContentType"));
        assertEquals("petId", codegen.toParamName("pet_id"));
    }

    @Test
    void rendersTheNamedExamplesOfAParameterAsDocblockLines() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.vendorExtensions = new HashMap<>();
        parameter.vendorExtensions.put(
                "pluralExamples",
                List.of(
                        Map.of("value", "available", "summary", "Only free items"),
                        Map.of("value", "a*/b", "summary", "Bad */ text")));

        assertEquals(
                List.of("available Only free items", "a*_/b Bad *_/ text"),
                BetterPHPCodegen.exampleDocLines(parameter));
    }

    @Test
    void rendersNoExampleLinesForAParameterWithoutExamples() {
        final CodegenParameter parameter = new CodegenParameter();

        assertEquals(List.of(), BetterPHPCodegen.exampleDocLines(parameter));
    }

    @Test
    void rendersTheOasExamplesMapOfAnOptionalParameterBeforeTheSharedPassRuns() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.examples = new java.util.LinkedHashMap<>();
        final io.swagger.v3.oas.models.examples.Example example =
                new io.swagger.v3.oas.models.examples.Example();
        example.setSummary("Sold pets");
        example.setValue("sold");
        parameter.examples.put("sold_pets", example);

        assertEquals(List.of("sold Sold pets"), BetterPHPCodegen.exampleDocLines(parameter));
    }

    /* mixed already includes null, so an untyped option is written as bare mixed, never ?mixed. */
    @Test
    void anUntypedOptionIsWrittenAsBareMixed() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.invokerPackage = "Acme";
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "registerPetWebhook";
        final CodegenParameter filter = new CodegenParameter();
        filter.paramName = "filter";
        filter.baseName = "filter";
        filter.dataType = "mixed";
        filter.required = false;

        final String content =
                codegen.generateOptionsFileContent(op, List.of(filter), "RegisterPetWebhookOptions");

        assertTrue(content.contains("public readonly mixed $filter = null"));
        assertFalse(content.contains("?mixed"));
    }

    /* An array of a fully qualified enum imports the short class name, never the qualified one again. */
    @Test
    void anArrayOfAQualifiedModelImportsTheShortName() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.invokerPackage = "Acme";
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "listDimensions";
        final CodegenParameter dimensions = new CodegenParameter();
        dimensions.paramName = "dimensions";
        dimensions.baseName = "dimensions";
        dimensions.dataType = "array";
        dimensions.isArray = true;
        dimensions.required = false;
        dimensions.items = new CodegenProperty();
        dimensions.items.baseType = "\\Acme\\Models\\DimensionsEnum";
        dimensions.items.dataType = "\\Acme\\Models\\DimensionsEnum";

        final String content =
                codegen.generateOptionsFileContent(op, List.of(dimensions), "ListDimensionsOptions");

        assertTrue(content.contains("use Acme\\Models\\DimensionsEnum;"), content);
        assertFalse(content.contains("Models\\\\Acme"), content);
    }

    @Test
    void mintsAnOptionsObjectForEveryOperation() {
        assertTrue(new BetterPHPCodegen().mintsOptionsForEveryOperation());
    }

    @Test
    void readsTheCredentialsOfBearerOAuth2AndOpenIdConnectSchemesFromTheEnvironment() {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put(
                "envVars",
                List.of(
                        envVar("host", "ACME_HOST"),
                        envVar("token", "ACME_TOKEN"),
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")));

        assertEquals(
                List.of(envVar("token", "ACME_TOKEN")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("BearerAuthenticator", "token"), ctx));
        assertEquals(
                List.of(envVar("clientId", "ACME_CLIENT_ID")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OAuth2ImplicitAuthenticator", "clientId"), ctx));
        assertEquals(
                List.of(
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OAuth2AuthorizationCodeAuthenticator", "clientId", "redirectUri"),
                        ctx));
        assertEquals(
                List.of(
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OpenIdConnectAuthenticator", "clientId", "redirectUri"), ctx));
    }

    @Test
    void readsTheUsernameAndPasswordOfABasicSchemeFromTheEnvironment() {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put(
                "envVars",
                List.of(envVar("username", "ACME_USERNAME"), envVar("password", "ACME_PASSWORD")));

        assertEquals(
                List.of(envVar("username", "ACME_USERNAME"), envVar("password", "ACME_PASSWORD")),
                BetterPHPCodegen.schemeCredentialEnvVars(scheme("BasicAuthenticator", "username", "password"), ctx));
    }

    @Test
    void startsAReferencedEnumPropertyAtTheDefaultNextToTheReference() {
        final CodegenProperty property = siblingDefault("on-hold", true);
        property.vendorExtensions.put("siblingDefaultEnumType", "Availability");
        property.vendorExtensions.put("siblingDefaultEnumVar", "ON_HOLD");

        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.setModelPackage("Pkg\\Models");

        assertEquals("\\Pkg\\Models\\Availability::ON_HOLD", codegen.siblingDefaultText(property));
    }

    @Test
    void startsAReferencedScalarPropertyAtTheDefaultNextToTheReference() {
        final CodegenProperty text = siblingDefault("it's", false);
        text.isString = true;
        final CodegenProperty count = siblingDefault("3", false);
        count.isInteger = true;
        final CodegenProperty ratio = siblingDefault("0.5", false);
        ratio.isNumber = true;
        final CodegenProperty flag = siblingDefault("true", false);
        flag.isBoolean = true;
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("'it\\'s'", codegen.siblingDefaultText(text));
        assertEquals("3", codegen.siblingDefaultText(count));
        assertEquals("0.5", codegen.siblingDefaultText(ratio));
        assertEquals("true", codegen.siblingDefaultText(flag));
    }

    @Test
    void leavesAPropertyWithoutAConstantFormOfItsSiblingDefaultAlone() {
        final CodegenProperty model = siblingDefault("{}", false);
        final CodegenProperty count = siblingDefault("many", false);
        count.isInteger = true;
        final CodegenProperty plain = new CodegenProperty();
        plain.vendorExtensions = new HashMap<>();
        plain.isString = true;
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertNull(codegen.siblingDefaultText(model));
        assertNull(codegen.siblingDefaultText(count));
        assertNull(codegen.siblingDefaultText(plain));
    }

    @Test
    void writesTheSecurityRequirementOfAnOperationAsAlternativesOfSchemeIds() {
        final SecurityRequirement either = new SecurityRequirement();
        either.addList("apiKey");
        final SecurityRequirement both = new SecurityRequirement();
        both.addList("bearer");
        both.addList("it's");

        assertEquals(
                "[['apiKey'], ['bearer', 'it\\'s']]",
                BetterPHPCodegen.securityRequirementsLiteral(List.of(either, both)));
    }

    @Test
    void writesNoSecurityRequirementForAnOperationWithoutOne() {
        assertEquals("[]", BetterPHPCodegen.securityRequirementsLiteral(null));
        assertEquals("[]", BetterPHPCodegen.securityRequirementsLiteral(List.of()));
        assertEquals(
                "[]", BetterPHPCodegen.securityRequirementsLiteral(List.of(new SecurityRequirement())));
    }

    @Test
    void givesNoOperationAPerCallAuthenticatorField() {
        final Map<String, Object> context = new HashMap<>();
        final org.openapitools.codegen.CodegenOperation operation =
                new org.openapitools.codegen.CodegenOperation();
        operation.hasAuthMethods = true;

        new BetterPHPCodegen().injectAuthFieldContext(operation, context);

        assertEquals(false, context.get("hasAuthField"));
    }

    private static Map<String, Object> envVar(String field, String envName) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("field", field);
        entry.put("envName", envName);
        return entry;
    }

    private static AbstractBetterCodegen.SchemeAuthSpec scheme(String baseClass, String... params) {
        final List<String> paramNames = new ArrayList<>(List.of("host"));
        paramNames.addAll(List.of(params));
        return new AbstractBetterCodegen.SchemeAuthSpec(
                "scheme", "Scheme", "", baseClass, false, paramNames,
                null, null, null, null, null, null, null);
    }

    private static CodegenProperty siblingDefault(String wire, boolean isEnum) {
        final CodegenProperty property = new CodegenProperty();
        property.vendorExtensions = new HashMap<>();
        property.vendorExtensions.put("siblingDefault", wire);
        property.vendorExtensions.put("siblingDefaultIsEnum", isEnum);
        return property;
    }

    @Test
    void writesThePackageMetadataOptionsIntoTheComposerManifest() {
        final Map<String, Object> options = new HashMap<>();
        options.put("homepageUrl", "https://example.com");
        options.put("repositoryUrl", "https://github.com/acme/sdk");
        options.put("documentationUrl", "https://docs.example.com");
        options.put("issueTrackerUrl", "https://github.com/acme/sdk/issues");
        options.put("authors", "Ada Lovelace <ada@example.com>; Bob \"B\" Smith");

        assertEquals(
                "    \"homepage\": \"https://example.com\",\n"
                        + "    \"authors\": [{\"name\": \"Ada Lovelace\", \"email\": \"ada@example.com\"},"
                        + " {\"name\": \"Bob \\\"B\\\" Smith\"}],\n"
                        + "    \"support\": {\"source\": \"https://github.com/acme/sdk\","
                        + " \"docs\": \"https://docs.example.com\","
                        + " \"issues\": \"https://github.com/acme/sdk/issues\"},\n",
                BetterPHPCodegen.composerExtras(options));
    }

    @Test
    void writesNoPackageMetadataWhenNoOptionIsSet() {
        assertEquals("", BetterPHPCodegen.composerExtras(new HashMap<>()));
    }

    @Test
    void readsTheAuthorsOptionAsAListOrAString() {
        assertEquals(List.of("A", "B"), BetterPHPCodegen.authorList("A, B,"));
        assertEquals(List.of("A", "B"), BetterPHPCodegen.authorList(List.of(" A ", "B", " ")));
        assertEquals(List.of(), BetterPHPCodegen.authorList(null));
    }

    @Test
    void anErrorSchemaIsNamedByItsBareModelClassNotItsQualifiedName() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        assertEquals("ProjectNotFound", codegen.errorSchemaModelName("\\Pkg\\Models\\ProjectNotFound"));
        assertEquals("ProjectNotFound", codegen.errorSchemaModelName("ProjectNotFound"));
    }

    @Test
    void aPatternIsDelimitedWithItsSlashesEscaped() {
        assertEquals("/^\\d+\\/[a-z]+$/u", BetterPHPCodegen.phpRegex("^\\d+/[a-z]+$"));
        assertEquals("/a\\/b/u", BetterPHPCodegen.phpRegex("a\\/b"));
        assertEquals("/a\\\\\\/b/u", BetterPHPCodegen.phpRegex("a\\\\/b"));
    }

    @Test
    void aPropertyIsNullableByTheRuleOfItsDecidedType() {
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> properties = new java.util.LinkedHashMap<>();
        properties.put("optional", new io.swagger.v3.oas.models.media.StringSchema());
        properties.put("required", new io.swagger.v3.oas.models.media.StringSchema());
        properties.put("requiredNullable",
                new io.swagger.v3.oas.models.media.StringSchema().nullable(true));
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Holder", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                properties, "required", "requiredNullable"));
        final io.github.mridang.codegen.generators.model.DecidedModel holder = Objects.requireNonNull(
                io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        components, PhpModelDescriptor.DESCRIPTOR)
                        .models().get(io.github.mridang.codegen.generators.model.ModelId.of("Holder")));
        final Map<String, CodegenProperty> byName = new HashMap<>();
        for (final io.github.mridang.codegen.generators.model.DecidedModel.Field field : holder.fields()) {
            final CodegenProperty property = new CodegenProperty();
            property.vendorExtensions.put("decided", field);
            byName.put(field.wireName(), property);
        }
        assertTrue(BetterPHPCodegen.isPhpNullable(Objects.requireNonNull(byName.get("optional"))));
        assertEquals(false, BetterPHPCodegen.isPhpNullable(Objects.requireNonNull(byName.get("required"))));
        assertTrue(BetterPHPCodegen.isPhpNullable(Objects.requireNonNull(byName.get("requiredNullable"))));
        assertEquals(false, BetterPHPCodegen.isPhpNullable(new CodegenProperty()));
    }

    /** Exposes the shared default and enum hooks, which PHP no longer overrides, to this test. */
    private static final class DefaultsProbe extends BetterPHPCodegen {
        @Override
        protected @javax.annotation.Nullable String formatUnionDefault(
                String unionType, int branch, String branchType, String literal) {
            return super.formatUnionDefault(unionType, branch, branchType, literal);
        }

        @Override
        protected String enumRawType(EnumValueKind kind, boolean isLong) {
            return super.enumRawType(kind, isLong);
        }
    }

    /** Exposes the protected reserved-word lookup of BetterPHPCodegen to this test. */
    private static final class ReservedWordProbe extends BetterPHPCodegen {
      boolean isReserved(String word) {
        return isReservedWord(word);
      }
    }

    @Test
    void reservesHaltCompilerKeyword() {
        assertTrue(new ReservedWordProbe().isReserved("__halt_compiler"));
    }

    @Test
    void multipartFileFieldsAreBodySources() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.invokerPackage = "Acme";
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.isMultipart = true;
        final CodegenParameter file = new CodegenParameter();
        file.isFormParam = true;
        file.isFile = true;
        final CodegenParameter files = new CodegenParameter();
        files.isFormParam = true;
        files.isArray = true;
        files.items = new CodegenProperty();
        files.items.isFile = true;
        final CodegenParameter caption = new CodegenParameter();
        caption.isFormParam = true;
        caption.isString = true;

        assertEquals("\\Acme\\BodySource", codegen.multipartFileType(op, file));
        assertEquals("\\Acme\\BodySource", codegen.multipartFileType(op, files));
        assertNull(codegen.multipartFileType(op, caption));
        op.isMultipart = false;
        assertNull(codegen.multipartFileType(op, file));
    }

    /*
     * A model return type is passed to the deserializer as a class constant, not a
     * quoted class name: Rector rewrites the string form, and its parallel run can
     * skip a large file, so the generated code must already be in the final form.
     */
    @Test
    void pureEnumsAreReadAndWrittenThroughTheValueSerializerNotASeparateNormalizer() throws IOException {
        final Path work = Path.of("target", "probe-php-pure-enum").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
            spec,
            "openapi: 3.0.3\n"
                + "info:\n  title: Probe\n  version: '1'\n"
                + "paths: {}\n"
                + "components:\n  schemas:\n    Level:\n      type: number\n      enum: [1.5, 2]\n"
                + "    Thing:\n      type: object\n      properties:\n        level:\n"
                + "          $ref: '#/components/schemas/Level'\n");
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final Path lib = out.resolve("lib");
        assertFalse(Files.exists(lib.resolve("Serializer").resolve("ValueEnumNormalizer.php")),
            "no separate pure-enum normalizer file");
        final String objectSerializer = Files.readString(lib.resolve("ObjectSerializer.php"));
        final String valueSerializer = Files.readString(lib.resolve("ValueSerializer.php"));
        assertFalse(objectSerializer.contains("ValueEnumNormalizer"), "no registration of the old normalizer");
        assertTrue(objectSerializer.contains("ValueSerializer::pureEnumFromWire($type, $data)"),
            "the adapter reads a pure enum through ValueSerializer");
        assertTrue(objectSerializer.contains("ValueSerializer::pureEnumToWire($object)"),
            "the adapter writes a pure enum through ValueSerializer");
        assertTrue(valueSerializer.contains("public static function pureEnumFromWire("),
            "ValueSerializer holds the pure-enum read");
        assertTrue(valueSerializer.contains("public static function pureEnumToWire("),
            "ValueSerializer holds the pure-enum write");
    }

    @Test
    void aModelReturnTypeIsPassedAsAClassConstant() throws IOException {
        final Path work = Path.of("target", "probe-php-return-class").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
            spec,
            "openapi: 3.0.3\n"
                + "info:\n  title: Probe\n  version: '1'\n"
                + "paths:\n  /thing:\n    get:\n      operationId: getThing\n"
                + "      responses:\n        '200':\n          description: ok\n"
                + "          content:\n            application/json:\n"
                + "              schema:\n                $ref: '#/components/schemas/Thing'\n"
                + "components:\n  schemas:\n    Thing:\n      type: object\n"
                + "      properties:\n        name:\n          type: string\n");
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final String api;
        try (var files = Files.walk(out)) {
            final Path file = files
                .filter(f -> f.getFileName().toString().equals("DefaultApi.php"))
                .findFirst().orElseThrow();
            api = Files.readString(file);
        }
        assertTrue(api.contains("\\Models\\Thing::class,"), "model return type as ::class");
        assertFalse(api.contains("Models\\Thing',"), "no quoted model class name");
    }

  @Test
  void anArrayOfAnInlineEnumHoldsTheModelsEnumCases() {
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
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    assertFalse(property.isEnum);
    assertTrue(property.items.isEnumRef);
    assertTrue(property.items.dataType.endsWith("\\DefaultsModesEnum"), property.items.dataType);
    assertTrue(property.defaultValue.contains("DefaultsModesEnum::LOW"), property.defaultValue);
  }

  @Test
  @DisplayName("an optional and a required copy of an inline enum array name the same enum and document it the same")
  void everyCopyOfAnInlineEnumArrayNamesTheSameEnum() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    final io.swagger.v3.oas.models.media.ObjectSchema tagged =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    tagged.addProperty("modes", modes);
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Tagged", tagged);
    final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
    modelMap.setModel(model);
    final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
    models.setModels(new ArrayList<>(List.of(modelMap)));

    codegen.postProcessAllModels(Map.of("Tagged", models));

    final CodegenProperty inVars = model.vars.get(0);
    final CodegenProperty inOptional = model.optionalVars.get(0);
    assertTrue(inVars.items.dataType.endsWith("\\TaggedModesEnum"), inVars.items.dataType);
    assertEquals(inVars.items.dataType, inOptional.items.dataType);
    assertEquals(inVars.vendorExtensions.get("docType"), inOptional.vendorExtensions.get("docType"));
    assertTrue(
        String.valueOf(inOptional.vendorExtensions.get("docType")).contains("\\TaggedModesEnum>"),
        String.valueOf(inOptional.vendorExtensions.get("docType")));
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final DefaultsProbe codegen = new DefaultsProbe();
    org.junit.jupiter.api.Assertions.assertEquals(
        "new \\\\PetstoreClient\\\\Models\\\\ReadingLevel(['high'])", codegen.formatUnionDefault("\\\\PetstoreClient\\\\Models\\\\ReadingLevel", 0, "string", "'high'"));
    org.junit.jupiter.api.Assertions.assertEquals(
        "new \\\\PetstoreClient\\\\Models\\\\ReadingLevel([7])", codegen.formatUnionDefault("\\\\PetstoreClient\\\\Models\\\\ReadingLevel", 1, "int", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new DefaultsProbe().formatUnionDefault("\\\\PetstoreClient\\\\Models\\\\ReadingLevel", 0, "float", "1.5"));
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

    /** A PHP docblock reads a parameter description with the triple quotes raw. */
    @Test
    void phpParamDocKeepsRawTripleQuotes(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, QUOTED_PARAM_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "php-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String doc = lineHolding(out, "triple quotes");
        assertTrue(doc.contains("Holds \"\"\" triple quotes"), doc);
        assertFalse(doc.contains("Holds \\\"\\\"\\\""), doc);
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
    private static final class MultiFlowRenderer extends BetterPHPCodegen {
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

    /* phpcs enforces PSR-12's 120 columns, so a line no formatter can wrap is marked, outside vendor/ only. */
    @Test
    void aLongPhpLineIsMarkedWithABlockCommentPhpcsReads() {
        BetterPHPCodegen codegen = new BetterPHPCodegen();
        AbstractBetterCodegen.LineLengthDirectives directives =
                java.util.Objects.requireNonNull(codegen.lineLengthDirectives("lib/Api/PetApi.php"));

        assertEquals(120, codegen.maxLineLength());
        assertEquals(
                "/* phpcs:ignore Generic.Files.LineLength.TooLong */",
                directives.comment(directives.ignoreNextLine()));
        assertTrue(java.util.Objects.requireNonNull(directives.multiLineStringOpen()).matcher("    return <<<'PHP'").find());
        assertNull(codegen.lineLengthDirectives("vendor/a/b.php"));
        assertNull(codegen.lineLengthDirectives("README.md"));
    }
  @Test
  void aPropertyListIsDocumentedWithItsItemTypeAsTheDsGeneric() {
    assertEquals("\\Ds\\Vector<\\DiscordHttpApiPreview\\Models\\Thing>",
        new BetterPHPCodegen().docArrayType("\\DiscordHttpApiPreview\\Models\\Thing", "\\Ds\\Vector", false));
  }

  @Test
  void aBareDsLeafGetsTheDefaultGenerics() {
    assertEquals("\\Ds\\Map<array-key, mixed>",
        new BetterPHPCodegen().docLeafType("\\Ds\\Map", new HashMap<>()));
  }

  @Test
  void anOptionsFieldListIsDocumentedAsAPlainList() {
    assertEquals("list<string>", new BetterPHPCodegen().docArrayType("string", "array", true));
  }

  @Test
  void anOptionsFieldMapIsDocumentedAsAPlainArray() {
    assertEquals("array<string, string>", new BetterPHPCodegen().docMapType("string", true));
  }

  @Test
  void aPlainTagValueIsWrittenAsItIs() {
    assertEquals("email", BetterPHPCodegen.phpDocTagValue("email"));
  }

  @Test
  void aRegularExpressionTagValueIsQuotedSoPhpstanReadsText() {
    assertEquals("\"(^[a-zA-Z0-9._%+-]+)\"", BetterPHPCodegen.phpDocTagValue("(^[a-zA-Z0-9._%+-]+)"));
  }

  @Test
  void aSpacedTagValueIsWrittenAsItIs() {
    assertEquals("sold Sold pets", BetterPHPCodegen.phpDocTagValue("sold Sold pets"));
  }

  @Test
  void aCodeSpanInDocblockProseIsWrittenWithoutItsBackticks() {
    assertEquals(
        "a manager is written \"the boss\" in the records",
        new BetterPHPCodegen()
            .escapeDocCommentLine("a manager is written `\"the boss\"` in the records"));
  }

  @Test
  void aQuoteInAParenthesisedTagValueIsEscapedInsideTheQuotes() {
    assertEquals("\"(\\\"a\\\") b\"", BetterPHPCodegen.phpDocTagValue("(\"a\") b"));
  }

  @Test
  void anArrayOfArraysOfAnInlineEnumNamesTheEnumAtTheInnermostItem() {
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    codegen.setModelPackage("Models");
    final CodegenModel model = new CodegenModel();
    model.classname = "Document";
    final Map<String, Object> values = Map.of("values", List.of("email"));
    final CodegenProperty leaf = new CodegenProperty();
    leaf.dataType = "string";
    leaf.allowableValues = values;
    final CodegenProperty inner = new CodegenProperty();
    inner.isArray = true;
    inner.isContainer = true;
    inner.dataType = "\\Ds\\Vector";
    inner.items = leaf;
    inner.allowableValues = values;
    final CodegenProperty outer = new CodegenProperty();
    outer.isArray = true;
    outer.isContainer = true;
    outer.isEnum = true;
    outer.enumName = "Signers";
    outer.dataType = "\\Ds\\Vector";
    outer.items = inner;
    codegen.postProcessModelProperty(model, outer);
    /* The property gets its own items chain (#309), so the named leaf is the one on the chain. */
    final CodegenProperty chainInner = outer.items;
    final CodegenProperty chainLeaf = chainInner.items;
    assertEquals("\\Models\\DocumentSigners", chainLeaf.dataType);
    assertTrue(chainLeaf.isEnumRef);
    assertEquals("\\Ds\\Vector", chainInner.dataType);
  }

    /* Import derivation (issue #297): the model and enum source files of the SDK. */
    private static final String MODEL_PATH = "lib/Models/Pet.php";

    private static final String SERIALIZED_NAME =
            "Symfony\\Component\\Serializer\\Attribute\\SerializedName";

    /* A model as the templates render it: a use line for the attribute it uses. */
    private static final String PET_MODEL =
            String.join(
                    "\n",
                    "<?php",
                    "",
                    "declare(strict_types=1);",
                    "",
                    "namespace Acme\\Models;",
                    "",
                    "use Symfony\\Component\\Serializer\\Attribute\\SerializedName;",
                    "",
                    "/**",
                    " * Pet.",
                    " */",
                    "class Pet",
                    "{",
                    "    #[SerializedName('tier')]",
                    "    public readonly ?\\Acme\\Models\\Tier $tier;",
                    "}",
                    "");

    private static BetterPHPCodegen phpModels() {
        BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.invokerPackage = "Acme";
        codegen.setModelPackage("Acme\\Models");
        return codegen;
    }

    /* Only a .php file directly in the model folder is claimed. */
    @Test
    void importDelimitersClaimOnlyTheModelAndEnumFiles() {
        BetterPHPCodegen codegen = phpModels();
        assertNotNull(codegen.importDelimiters(MODEL_PATH));
        assertNull(codegen.importDelimiters("lib/Api/PetApi.php"));
        assertNull(codegen.importDelimiters("lib/Models/Nested/Pet.php"));
        assertNull(codegen.importDelimiters("tests/Models/PetTest.php"));
        assertNull(codegen.importDelimiters("composer.json"));
    }

    /* PHP line comments start with two slashes, block comments with a slash and a star. */
    @Test
    void importDelimitersArePhpCommentAndQuoteTokens() {
        assertEquals(
                new ImportDeriver.Delimiters("//", "/*", "*/", "'\""),
                phpModels().importDelimiters(MODEL_PATH));
    }

    @Test
    void formatImportLineWritesOneUseStatement() {
        assertEquals("use " + SERIALIZED_NAME + ";", phpModels().formatImportLine(SERIALIZED_NAME));
    }

    /* The deriver names a model by its package and a dot; the use statement writes a backslash. */
    @Test
    void formatImportLineWritesAModelPathWithBackslashes() {
        assertEquals(
                "use Acme\\Models\\Tier;", phpModels().formatImportLine("Acme\\Models.Tier"));
    }

    @Test
    void presentImportsReadsTheUseStatementsOfTheFile() {
        assertEquals(Set.of(SERIALIZED_NAME), phpModels().presentImports(MODEL_PATH, PET_MODEL));
    }

    @Test
    void presentImportsNamesAModelOfThePackageAsTheDeriverDoes() {
        final String text = PET_MODEL.replace(SERIALIZED_NAME + ";", "Acme\\Models\\Tier;");
        assertEquals(Set.of("Acme\\Models.Tier"), phpModels().presentImports(MODEL_PATH, text));
    }

    @Test
    void rewriteImportBlockAddsAnImportTheCodeNeeds() {
        final String text = PET_MODEL.replace("use " + SERIALIZED_NAME + ";\n\n", "");
        final SortedSet<String> imports = new TreeSet<>(Set.of(SERIALIZED_NAME));
        assertEquals(
                PET_MODEL,
                phpModels().rewriteImportBlock(MODEL_PATH, text, imports));
    }

    @Test
    void rewriteImportBlockDropsAnImportTheCodeDoesNotUse() {
        final String text = PET_MODEL.replace("    #[SerializedName('tier')]\n", "");
        final SortedSet<String> imports = new TreeSet<>(Set.of(SERIALIZED_NAME));
        final String rewritten = phpModels().rewriteImportBlock(MODEL_PATH, text, imports);
        assertFalse(rewritten.contains("use "), rewritten);
    }

    @Test
    void rewriteImportBlockLeavesAFileWhoseImportsMatchUnchanged() {
        final SortedSet<String> imports = new TreeSet<>(Set.of(SERIALIZED_NAME));
        assertEquals(PET_MODEL, phpModels().rewriteImportBlock(MODEL_PATH, PET_MODEL, imports));
    }

    @Test
    void rewriteImportBlockNeverImportsAClassOfTheFilesOwnNamespace() {
        final SortedSet<String> imports = new TreeSet<>(Set.of("Acme\\Models.Tier"));
        final String rewritten = phpModels().rewriteImportBlock(MODEL_PATH, PET_MODEL, imports);
        assertFalse(rewritten.contains("use Acme"), rewritten);
    }

    @Test
    void rewriteImportBlockLeavesAnEnumWithoutImportsAlone() {
        final String text =
                String.join(
                        "\n",
                        "<?php",
                        "",
                        "namespace Acme\\Models;",
                        "",
                        "/** Status. */",
                        "enum Status: string",
                        "{",
                        "    case Open = 'open';",
                        "}",
                        "");
        assertEquals(
                text,
                phpModels().rewriteImportBlock(MODEL_PATH, text, new TreeSet<>()));
    }

    @Test
    void rewriteImportBlockLeavesATextWithoutANamespaceLineAlone() {
        assertEquals(
                "<?php\nclass Pet {}\n",
                phpModels()
                        .rewriteImportBlock(MODEL_PATH, "<?php\nclass Pet {}\n", new TreeSet<>()));
    }

  @Test
  @DisplayName("a boolean or null member name is escaped, because PHP reserves those words")
  void aMemberNamedAfterAPhpConstantIsEscaped() {
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    assertNotEquals("TRUE", codegen.toEnumVarName("true", "bool"));
    assertNotEquals("NULL", codegen.toEnumVarName("null", "String"));
    assertEquals("ACTIVE", codegen.toEnumVarName("active", "String"));
  }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final DefaultsProbe codegen = new DefaultsProbe();
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("float", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("bool", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("string", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("a number enum is a pure enum with a value() method and tryFrom() helper")
  void aNumberEnumIsAPureEnumWithAValueMethod() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/php/lib/Models/AllowanceWeightEnum.php"));
    assertThat(model).contains("enum AllowanceWeightEnum\n{");
    assertThat(model).contains("public static function tryFrom(float $value): ?self");
  }

  @Test
  @DisplayName("a required property with a constant is written after the required ones")
  void aRequiredConstantIsNotWrittenBeforeARequiredParameter(@TempDir Path tmp) throws IOException {
    final String spec =
        String.join(
            "\n",
            "openapi: 3.1.0",
            "info: {title: Ordered, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Event:",
            "      type: object",
            "      required: [event_version, event_id, occurred_at]",
            "      properties:",
            "        event_version: {const: 1, type: number}",
            "        event_id: {type: string}",
            "        occurred_at: {type: string, format: date-time}",
            "");
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
            "php-plus",
            Map.of("invokerPackage", "OrderedClient", "skipFormatter", "true"),
            out,
            specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Event.php"));
    assertTrue(
            model.indexOf("$occurredAt,") < model.indexOf("$eventVersion = "),
            "the required occurredAt is not written after the defaulted eventVersion");
  }

  @Test
  @DisplayName("a discriminator that maps no variant does not look up an empty mapping")
  void anUnmappedDiscriminatorDoesNotLookUpAnEmptyMapping(@TempDir Path tmp) throws IOException {
    final String spec =
        String.join(
            "\n",
            "openapi: 3.0.3",
            "info: {title: Unmapped, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Item:",
            "      oneOf:",
            "        - type: string",
            "        - type: integer",
            "      discriminator:",
            "        propertyName: type",
            "");
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
            "php-plus",
            Map.of("invokerPackage", "UnmappedClient", "skipFormatter", "true"),
            out,
            specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Item.php"));
    assertFalse(
            model.contains("self::DISCRIMINATOR_MAPPING[$discValue]"),
            "no lookup into the empty DISCRIMINATOR_MAPPING constant");
    assertTrue(
            model.contains("Unknown discriminator value '$discValue' for "),
            "an unmapped discriminator value is refused");
  }

  @Test
  @DisplayName("a container default built in the constructor body takes an explicit nullable type")
  void aBodyBuiltContainerDefaultTakesAnExplicitNullableParameter(@TempDir Path tmp)
      throws IOException {
    final String spec =
        String.join(
            "\n",
            "openapi: 3.0.3",
            "info: {title: Containers, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Bag:",
            "      type: object",
            "      properties:",
            "        counters:",
            "          type: object",
            "          additionalProperties: {type: integer}",
            "          default: {}",
            "");
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
        "php-plus",
        Map.of("invokerPackage", "BagClient", "skipFormatter", "true"),
        out,
        specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Bag.php"));
    assertTrue(model.contains("?\\Ds\\Map $counters = null,"), "the parameter is explicitly nullable");
  }

  @Test
  @DisplayName("a discriminator with no mapping names each model variant by its schema name")
  void anImplicitDiscriminatorMapsEachVariantByItsSchemaName(@TempDir Path tmp) throws IOException {
    final String spec =
        String.join(
            "\n",
            "openapi: 3.0.3",
            "info: {title: Unmapped, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Track: {type: object, properties: {type: {type: string}, name: {type: string}}}",
            "    Episode: {type: object, properties: {type: {type: string}, show: {type: string}}}",
            "    Item:",
            "      oneOf:",
            "        - $ref: '#/components/schemas/Track'",
            "        - $ref: '#/components/schemas/Episode'",
            "      discriminator:",
            "        propertyName: type",
            "");
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
            "php-plus",
            Map.of("invokerPackage", "UnmappedClient", "skipFormatter", "true"),
            out,
            specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Item.php"));
    assertTrue(
            model.contains("'Track' => \\UnmappedClient\\Models\\Track::class"),
            "a variant is mapped by its schema name");
    assertTrue(
            model.contains("self::DISCRIMINATOR_MAPPING[$discValue]"),
            "the mapping is looked up");
  }

  @Test
  @DisplayName("a path parameter of a model type is imported, so its short name resolves in the API namespace")
  @SuppressWarnings("unchecked")
  void aModelTypedPathParameterIsImported() {
    final CodegenParameter id = new CodegenParameter();
    id.paramName = "id";
    id.dataType = "MatrixModel";
    id.isModel = true;
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "getModelRefLeaf";
    op.pathParams = new ArrayList<>(List.of(id));
    op.allParams = new ArrayList<>(List.of(id));
    final org.openapitools.codegen.model.OperationsMap objs =
        new org.openapitools.codegen.model.OperationsMap();
    final org.openapitools.codegen.model.OperationMap operations =
        new org.openapitools.codegen.model.OperationMap();
    operations.setOperation(new ArrayList<>(List.of(op)));
    objs.setOperation(operations);
    new BetterPHPCodegen().postProcessOperationsWithModels(objs, List.of());
    final java.util.Collection<?> imports =
        Objects.requireNonNull((java.util.Collection<?>) objs.get("enumParamImports"));
    assertTrue(imports.contains("MatrixModel"));
  }

  /** A discriminator default on an enum-typed property is the enum case, not the string literal. */
  @Test
  void aDiscriminatorDefaultOnAnEnumIsTheCaseInPhp() throws IOException {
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
    final Path out = Files.createTempDirectory("php-enum-discriminator").toAbsolutePath();
    final Path file = Files.createTempFile("php-enum-discriminator", ".yaml");
    Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("php-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("HttpSink.php")).findFirst().orElseThrow(),
          java.nio.charset.StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("HttpSinkTypeEnum::HTTP"));
    assertFalse(model.contains("= 'http'"));
  }
}

