package io.github.mridang.codegen.generators.swift;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ImportDeriver;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.github.mridang.codegen.generators.ProbeGenerator;
import org.openapitools.codegen.CodegenComposedSchemas;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/** Unit tests for the Swift-specific operation signature ordering. */
class BetterSwiftCodegenTest {

    private static Map<String, Object> arg(String kind) {
        final Map<String, Object> m = new HashMap<>();
        m.put("kind", kind);
        m.put("isOptions", "options".equals(kind));
        m.put("isServer", "server".equals(kind));
        return m;
    }

    private static List<String> kinds(List<Map<String, Object>> args) {
        return args.stream().map(a -> (String) a.get("kind")).collect(Collectors.toList());
    }

    /* Security mints an options argument, which must come after the server. */
    @Test
  @DisplayName("a property may not share the name of its model (#308)")
  void memberMayNotShareItsTypeName() {
    assertFalse(SwiftModelDescriptor.DESCRIPTOR.fieldMayShareTypeName());
  }

  @Test
    void serverComesBeforeOptions() {
        final List<Map<String, Object>> in = List.of(arg("path"), arg("options"), arg("server"));
        assertEquals(
                List.of("path", "server", "options"),
                kinds(BetterSwiftCodegen.serverBeforeOptions(in)));
    }

    @Test
    void listsWithoutBothAreUnchanged() {
        assertEquals(
                List.of("path", "server"),
                kinds(BetterSwiftCodegen.serverBeforeOptions(List.of(arg("path"), arg("server")))));
        assertEquals(
                List.of("path", "options"),
                kinds(BetterSwiftCodegen.serverBeforeOptions(List.of(arg("path"), arg("options")))));
    }

    @Test
    void alreadyOrderedListIsUnchanged() {
        assertEquals(
                List.of("body", "server", "options"),
                kinds(
                        BetterSwiftCodegen.serverBeforeOptions(
                                List.of(arg("body"), arg("server"), arg("options")))));
    }

    /* An apiKey header name goes into a string literal of the generated client. */
    @Test
    void escapesQuoteAndBackslashInAnApiKeyName() {
        assertEquals("X-\\\"Key\\\"", BetterSwiftCodegen.escapeSwiftString("X-\"Key\""));
        assertEquals("a\\\\b", BetterSwiftCodegen.escapeSwiftString("a\\b"));
    }

    @Test
    void escapesControlCharactersInAnApiKeyName() {
        assertEquals("a\\u{a}b", BetterSwiftCodegen.escapeSwiftString("a\nb"));
        assertEquals("a\\u{0}b", BetterSwiftCodegen.escapeSwiftString("a\u0000b"));
    }

    @Test
    void leavesAnOrdinaryNameAlone() {
        assertEquals("X-Api-Key", BetterSwiftCodegen.escapeSwiftString("X-Api-Key"));
        assertEquals("", BetterSwiftCodegen.escapeSwiftString(null));
    }

    /* Every operation gets an options struct, so each call has a slot for per-call settings (F827). */
    @Test
    void everyOperationGetsAnOptionsStruct() {
        assertTrue(new BetterSwiftCodegen().mintsOptionsForEveryOperation());
    }

    private static AbstractBetterCodegen.SchemeAuthSpec scheme(String baseClass, List<String> params) {
        return new AbstractBetterCodegen.SchemeAuthSpec(
                "scheme", "Scheme", "", baseClass, false, params, null, null, null, null, null, null, null);
    }

    /* A credential that an environment variable can supply is optional; the host never is (F862). */
    @Test
    void credentialsThatTheEnvironmentCanSupplyAreOptional() {
        final AbstractBetterCodegen.SchemeAuthSpec basic =
                scheme("BasicAuthenticator", List.of("host", "username", "password"));
        assertEquals(
                "host: String, username: String? = nil, password: String? = nil",
                BetterSwiftCodegen.buildSwiftConstructorSignature(basic, true, true));
        assertEquals(
                "host: String, username: String, password: String",
                BetterSwiftCodegen.buildSwiftConstructorSignature(basic, false, true));
        assertEquals(
                "host: String, username: String?, password: String?",
                BetterSwiftCodegen.buildSwiftConstructorSignature(basic, true, false));
    }

    @Test
    void theForwardingCallPassesEveryParameterOn() {
        assertEquals(
                "host: host, clientId: clientId, clientSecret: clientSecret",
                BetterSwiftCodegen.buildSwiftForwardArguments(
                        scheme(
                                "OAuth2ClientCredentialsAuthenticator",
                                List.of("host", "clientId", "clientSecret"))));
    }

    /* An integer enum member follows the same lowerCamel naming as the rest of the SDK. */
    @Test
    void integerEnumMembersAreLowerCamelCase() {
        final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
        assertEquals("number1", codegen.toEnumVarName("1", "Int"));
        assertEquals("numberMinus1", codegen.toEnumVarName("-1", "Int"));
        assertEquals("number3Dot5", codegen.toEnumVarName("3.5", "Double"));
    }

    /* A parameter named like an argument the generated code injects is renamed (F1055). */
    @Test
    void injectedArgumentNamesCoverEverythingTheTemplatesAdd() {
        final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
        for (final String name :
                List.of(
                        "options",
                        "server",
                        "requestContentType",
                        "timeout",
                        "headers",
                        "maxRetries")) {
            assertTrue(codegen.getInjectedArgumentNames().contains(name), name);
        }
    }

    /* F857: no options object has an auth field any more, so a parameter named auth keeps its name. */
    @Test
    void authIsNoLongerAnInjectedArgument() {
        assertFalse(new BetterSwiftCodegen().getInjectedArgumentNames().contains("auth"));
    }

    /* F857: a client argument is the scheme name, in backticks when Swift reserves the word. */
    @Test
    void clientArgumentsAreBacktickedOnlyForReservedWords() {
        final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
        assertEquals("petStoreBearer", codegen.clientArgumentName("petStoreBearer"));
        assertEquals("`default`", codegen.clientArgumentName("default"));
        assertEquals("`class`", codegen.clientArgumentName("class"));
    }

    private static CodegenProperty variant(String dataType) {
        final CodegenProperty property = new CodegenProperty();
        property.dataType = dataType;
        return property;
    }

    private static List<String> anyOfVariantNames(String... dataTypes) {
        final CodegenModel model = new CodegenModel();
        final List<CodegenProperty> variants = new java.util.ArrayList<>();
        for (final String dataType : dataTypes) {
            variants.add(variant(dataType));
        }
        model.setComposedSchemas(new CodegenComposedSchemas(null, null, variants, null));
        nameUnionVariants(model);
        return variants.stream()
                .map(v -> (String) v.vendorExtensions.get("variantName"))
                .collect(Collectors.toList());
    }

    private static List<String> variantNames(String... dataTypes) {
        final CodegenModel model = new CodegenModel();
        final List<CodegenProperty> variants = new java.util.ArrayList<>();
        for (final String dataType : dataTypes) {
            variants.add(variant(dataType));
        }
        model.setComposedSchemas(new CodegenComposedSchemas(null, variants, null, null));
        nameUnionVariants(model);
        return variants.stream()
                .map(v -> (String) v.vendorExtensions.get("variantName"))
                .collect(Collectors.toList());
    }

    /* Every oneOf variant gets a name for the typed from, is and as members of its union. */
    @Test
    void unionVariantsAreNamedAfterTheirType() {
        assertEquals(List.of("Reservation", "Data", "DataList"), variantNames("Reservation", "Data", "[Data]"));
        assertEquals(List.of("StringList", "StringIntMap"), variantNames("[String]", "[String: Int]"));
    }

    @Test
    void unionVariantNamesNeverCollide() {
        assertEquals(List.of("String", "String2"), variantNames("String", "String"));
    }

    /* An anyOf wrapper gets typed is and as members like a oneOf one, so every variant is named. */
    @Test
    void anyOfVariantsAreNamedLikeOneOfVariants() {
        assertEquals(List.of("Medication", "Surgery"), anyOfVariantNames("Medication", "Surgery"));
        assertEquals(List.of("String", "String2"), anyOfVariantNames("String", "String"));
    }

  @Test
  void anArrayOfAnInlineEnumIsAnArrayOfTheModelsEnum() {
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
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertFalse(property.isEnum);
    org.junit.jupiter.api.Assertions.assertEquals("[DefaultsModesEnum]", property.dataType);
    org.junit.jupiter.api.Assertions.assertTrue(
        property.defaultValue.contains("DefaultsModesEnum.low"), property.defaultValue);
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.fromString(\"high\")", codegen.formatUnionDefault("ReadingLevel", 0, "String", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.fromInt64(7)", codegen.formatUnionDefault("ReadingLevel", 1, "Int64", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterSwiftCodegen().formatUnionDefault("ReadingLevel", 0, "Medication", "nil"));
  }

  @Test
  void thePetTestFakeIsTheOperationsOfThePetGroupWhereverItSitsInTheSpec() {
    final Map<String, Object> pet = Map.of("classname", "PetApi");
    final Map<String, Object> store = Map.of("classname", "StoreApi");
    final HashMap<String, Object> objs = new HashMap<>();
    objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", store), Map.of("operations", pet))));

    new BetterSwiftCodegen().postProcessSupportingFileData(objs);

    assertEquals(pet, objs.get("petGroup"));
  }

    /* MonotonicClock lives in the clock file every SDK generates, not in the OAuth2 token manager an OAuth2 spec alone generates. */
    @Test
    void monotonicClockIsDeclaredByTheAlwaysGeneratedClockFile() throws java.io.IOException {
        final String clock = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/templates/swift/clock.mustache"));
        final String tokenManager = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/swift/auth/oauth/oauth2_token_manager.mustache"));
        assertTrue(clock.contains("enum MonotonicClock"));
        assertFalse(tokenManager.contains("enum MonotonicClock"));
    }

    private static String modelFile(String name) {
        return "Sources/" + new BetterSwiftCodegen().packageName + "/Models/" + name;
    }

    private static final String MODEL_PATH = modelFile("Order.swift");

    private static final String MODEL_TEXT =
            "// Generated by: https://openapi-generator.tech\n"
                    + "//\n"
                    + "\n"
                    + "import Foundation\n"
                    + "import Models.Pet\n"
                    + "\n"
                    + "/// Order is a model class generated from the OpenAPI schema.\n"
                    + "public struct Order: Codable, Sendable, Equatable, Hashable {\n"
                    + "    public var placedAt: Date\n"
                    + "}\n";

    private static final String NO_IMPORT_TEXT =
            "// Generated by: https://openapi-generator.tech\n"
                    + "//\n"
                    + "\n"
                    + "/// Order is a model class generated from the OpenAPI schema.\n"
                    + "public struct Order: Codable, Sendable {\n"
                    + "    public var placedAt: Date\n"
                    + "}\n";

    @Test
    void aModelFileIsClaimedForImportDerivationWithSwiftSyntax() {
        assertEquals(
                new ImportDeriver.Delimiters("//", "/*", "*/", "\""),
                new BetterSwiftCodegen().importDelimiters(MODEL_PATH));
    }

    @Test
    void anApiFileIsNotClaimedForImportDerivation() {
        assertNull(
                new BetterSwiftCodegen()
                        .importDelimiters("Sources/OpenApiClient/Api/PetAPI.swift"));
    }

    @Test
    void aTestFileIsNotClaimedForImportDerivation() {
        assertNull(
                new BetterSwiftCodegen()
                        .importDelimiters("Tests/OpenApiClientTests/ClientTests.swift"));
    }

    @Test
    void aPackageManifestIsNotClaimedForImportDerivation() {
        assertNull(new BetterSwiftCodegen().importDelimiters("Package.swift"));
    }

    @Test
    void aModelInASubfolderIsNotClaimedForImportDerivation() {
        assertNull(new BetterSwiftCodegen().importDelimiters(modelFile("nested/Order.swift")));
    }

    @Test
    void aNonSwiftFileInTheModelsFolderIsNotClaimedForImportDerivation() {
        assertNull(new BetterSwiftCodegen().importDelimiters(modelFile("Order.md")));
    }

    @Test
    void aSwiftImportIsFormattedAsAModuleStatement() {
        assertEquals("import Foundation", new BetterSwiftCodegen().formatImportLine("Foundation"));
    }

    @Test
    void presentImportsReadsTheModulesOfTheHeader() {
        assertEquals(
                Set.of("Foundation", "Models.Pet"),
                new BetterSwiftCodegen().presentImports(MODEL_PATH, MODEL_TEXT));
    }

    @Test
    void presentImportsIsEmptyWhenTheFileHasNoImportLine() {
        assertTrue(new BetterSwiftCodegen().presentImports(MODEL_PATH, NO_IMPORT_TEXT).isEmpty());
    }

    @Test
    void anUnusedSiblingImportIsDroppedAndTheRestOfTheFileIsKept() {
        assertEquals(
                "// Generated by: https://openapi-generator.tech\n"
                        + "//\n"
                        + "\n"
                        + "import Foundation\n"
                        + "\n"
                        + "/// Order is a model class generated from the OpenAPI schema.\n"
                        + "public struct Order: Codable, Sendable, Equatable, Hashable {\n"
                        + "    public var placedAt: Date\n"
                        + "}\n",
                rewriteDerived(MODEL_PATH, MODEL_TEXT, Map.of()));
    }

    @Test
    void aMissingFoundationImportIsAddedBeforeTheDeclaration() {
        assertEquals(
                "// Generated by: https://openapi-generator.tech\n"
                        + "//\n"
                        + "\n"
                        + "import Foundation\n"
                        + "\n"
                        + "/// Order is a model class generated from the OpenAPI schema.\n"
                        + "public struct Order: Codable, Sendable {\n"
                        + "    public var placedAt: Date\n"
                        + "}\n",
                rewriteDerived(MODEL_PATH, NO_IMPORT_TEXT, Map.of()));
    }

    @Test
    void aSiblingModelUsedWithoutAnImportIsNotGivenOne() {
        final String text =
                "import Foundation\n"
                        + "\n"
                        + "/// Order is a model class generated from the OpenAPI schema.\n"
                        + "public struct Order: Codable, Sendable {\n"
                        + "    public var pet: Pet\n"
                        + "}\n";
        assertEquals(text, rewriteDerived(MODEL_PATH, text, Map.of("Pet", "Models.Pet")));
    }

    /** Derives the imports of a claimed file the way the post-process pass does, then rewrites it. */
    private static String rewriteDerived(String path, String text, Map<String, String> models) {
        final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
        final ImportDeriver deriver =
                new ImportDeriver(
                        models,
                        codegen.libraryTypeImports(),
                        codegen.neverDropImports(),
                        Objects.requireNonNull(codegen.importDelimiters(path)));
        return codegen.rewriteImportBlock(path, text, deriver.derive(text));
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    assertEquals("Int", SwiftModelDescriptor.DESCRIPTOR.enumRawText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.INT32));
    assertEquals("Int", SwiftModelDescriptor.DESCRIPTOR.enumRawText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.INT64));
    assertEquals("Double", SwiftModelDescriptor.DESCRIPTOR.enumRawText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.FLOAT64));
    assertEquals("", SwiftModelDescriptor.DESCRIPTOR.enumRawText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BOOL));
    assertEquals("String", SwiftModelDescriptor.DESCRIPTOR.enumRawText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.STRING));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("a boolean enum has no raw type and a failable init from its Bool wire value")
  void aBooleanEnumHasNoRawTypeAndAFailableRawValueInit() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/swift/Sources/PetstoreClient/Models/Allowance.swift"));
    assertThat(model).contains("public enum AllowanceConfirmedEnum: Codable");
    assertThat(model).contains("init?(rawValue value: Bool)");
  }

    @Test
    @DisplayName("a classic discriminated base realised as a union names its variants (#299)")
    void aClassicBaseRealisedAsAUnionNamesItsVariants() {
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("x-allof-base", true);
        model.discriminator = new org.openapitools.codegen.CodegenDiscriminator();
        model.discriminator.setMappedModels(new java.util.TreeSet<>(List.of(
                new org.openapitools.codegen.CodegenDiscriminator.MappedModel("car", "Car"),
                new org.openapitools.codegen.CodegenDiscriminator.MappedModel("truck", "Truck"))));
        nameUnionVariants(model);
        assertEquals(
                List.of("Car", "Truck"),
                model.getComposedSchemas().getOneOf().stream()
                        .map(v -> (String) v.vendorExtensions.get("variantName"))
                        .collect(Collectors.toList()));
    }

    /** Runs the model through the shared post-processing, which names its union variants (#299). */
    private static void nameUnionVariants(final CodegenModel model) {
        model.name = "Union";
        model.classname = "Union";
        final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
        modelMap.setModel(model);
        final org.openapitools.codegen.model.ModelsMap modelsMap = new org.openapitools.codegen.model.ModelsMap();
        modelsMap.setModels(List.of(modelMap));
        new BetterSwiftCodegen().postProcessAllModels(Map.of("Union", modelsMap));
    }

    @Test
    void taskIsQualifiedByItsConcurrencyModule() {
        assertEquals(Map.of("Task", "_Concurrency.Task"), SwiftModelDescriptor.DESCRIPTOR.qualifiedBuiltins());
    }

    @Test
    @DisplayName("a model named like a Swift built-in type gets the model suffix")
    void aModelNamedLikeABuiltInTypeGetsTheSuffix() {
        assertEquals("StringModel", new BetterSwiftCodegen().toModelName("String"));
        assertEquals("Widget", new BetterSwiftCodegen().toModelName("Widget"));
    }

    @Test
    @DisplayName("an array of arrays of dates converts each level, not only the first")
    void aNestedArrayOfDatesConvertsEveryLevel() {
        final CodegenProperty leaf = new CodegenProperty();
        leaf.dataFormat = "date";
        final CodegenProperty inner = new CodegenProperty();
        inner.isArray = true;
        inner.items = leaf;
        final CodegenProperty property = new CodegenProperty();
        property.isArray = true;
        property.isContainer = true;
        property.items = inner;
        new BetterSwiftCodegen().postProcessModelProperty(new CodegenModel(), property);
        assertEquals("[[String]]", property.vendorExtensions.get("textWireType"));
        assertEquals(
                "try $0.map { try $0.map { try ObjectSerializer.decodeDate($0) } }",
                property.vendorExtensions.get("textDecodeOuter"));
        assertEquals(
                "try $0.map { try ObjectSerializer.decodeDate($0) }",
                property.vendorExtensions.get("textDecodeElem"));
    }

    @Test
    @DisplayName("a map of dates converts each value")
    void aMapOfDatesConvertsEachValue() {
        final CodegenProperty leaf = new CodegenProperty();
        leaf.dataFormat = "date";
        final CodegenProperty property = new CodegenProperty();
        property.isMap = true;
        property.isContainer = true;
        property.items = leaf;
        new BetterSwiftCodegen().postProcessModelProperty(new CodegenModel(), property);
        assertEquals("[String: String]", property.vendorExtensions.get("textWireType"));
        assertEquals(
                "try $0.mapValues { try ObjectSerializer.decodeDate($0) }",
                property.vendorExtensions.get("textDecodeOuter"));
    }

  @Test
  @DisplayName("a model named Duration takes the model suffix, so the standard Duration stays usable")
  void aModelNamedDurationTakesTheSuffix() {
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    assertEquals("DurationModel", codegen.toModelName("Duration"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("encode reads a property named container through self, not the local container")
  void encodeReadsAPropertyNamedContainerThroughSelf(@TempDir Path dir) throws IOException {
    final Path spec = Files.writeString(
        dir.resolve("spec.yaml"),
        "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: 1.0.0\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n    Out:\n      type: object\n"
            + "      required: [container]\n      properties:\n"
            + "        container:\n          type: string\n",
        StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("swift-plus", Map.of("skipFormatter", "true", "packageName", "Probe"),
        out, spec.toString());
    final String model = Files.readString(out.resolve("Sources/Probe/Models/Out.swift"),
        StandardCharsets.UTF_8);
    assertTrue(model.contains("ObjectSerializer.ordered(self.container)"), model);
  }
}
