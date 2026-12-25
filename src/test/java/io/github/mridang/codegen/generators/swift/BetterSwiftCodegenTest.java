package io.github.mridang.codegen.generators.swift;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import io.github.mridang.codegen.generators.ProbeGenerator;
import org.openapitools.codegen.CodegenComposedSchemas;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/** Unit tests for the Swift-specific operation signature ordering. */
class BetterSwiftCodegenTest {

    /* An apiKey header name goes into a string literal of the generated client. */
    /* swift format formats one file at a time unless it is told otherwise. */
    @Test
    void theFormatterRunsInParallel() {
        assertThat(String.join("\n", new BetterSwiftCodegen().getFormatterCommands()))
            .contains("swift format --in-place --parallel --recursive Sources/ Tests/");
    }

    @Test
    void escapesQuoteAndBackslashInAnApiKeyName() {
        assertEquals("X-\\\"Key\\\"", SwiftModelDescriptor.DESCRIPTOR.stringBody("X-\"Key\""));
        assertEquals("a\\\\b", SwiftModelDescriptor.DESCRIPTOR.stringBody("a\\b"));
    }

    @Test
    void escapesControlCharactersInAnApiKeyName() {
        assertEquals("a\\nb", SwiftModelDescriptor.DESCRIPTOR.stringBody("a\nb"));
        assertEquals("a\\u{0000}b", SwiftModelDescriptor.DESCRIPTOR.stringBody("a\u0000b"));
    }

    @Test
    void leavesAnOrdinaryNameAlone() {
        assertEquals("X-Api-Key", SwiftModelDescriptor.DESCRIPTOR.stringBody("X-Api-Key"));
        assertEquals("", SwiftModelDescriptor.DESCRIPTOR.stringBody(null));
    }

    /* Every operation gets an options struct, so each call has a slot for per-call settings (F827). */
    @Test
    void everyOperationGetsAnOptionsStruct() {
        assertTrue(new BetterSwiftCodegen().mintsOptionsForEveryOperation());
    }


    /* A credential that an environment variable can supply is optional; the host never is (F862). */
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
                        "maxRetries",
                        "shouldRetry",
                        "rawQuery",
                        "rawBody",
                        "omitHeaders",
                        "requestUrl")) {
            assertTrue(codegen.modelDescriptor().injectedArguments().contains(name), name);
        }
    }

    /* F857: no options object has an auth field any more, so a parameter named auth keeps its name. */
    @Test
    void authIsNoLongerAnInjectedArgument() {
        assertFalse(new BetterSwiftCodegen().modelDescriptor().injectedArguments().contains("auth"));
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
        assertEquals(List.of("StringIntMap"), variantNames("[[String: Int]]"));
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

    /* A body parameter may be named like its method (submitTicket), which then shadows it in the overload. */
    @Test
    void protocolOverloadsCallThroughSelf() throws java.io.IOException {
        final String protocol = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/templates/swift/api/api_protocol_overloads.mustache"));
        assertTrue(protocol.contains("try await self.{{operationId}}("));
        assertFalse(protocol.contains("await {{"));
        assertFalse(protocol.contains("\n        {{vendorExtensions.op.pagesMethodName}}("));
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @ResourceLock(value = "generated-swift", mode = ResourceAccessMode.READ)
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
    @DisplayName("a model named like a Swift built-in type gets the model suffix")
    void aModelNamedLikeABuiltInTypeGetsTheSuffix() {
        assertEquals("StringModel", new BetterSwiftCodegen().toModelName("String"));
        assertEquals("Widget", new BetterSwiftCodegen().toModelName("Widget"));
    }

  @Test
  @DisplayName("a model named Duration takes the model suffix, so the standard Duration stays usable")
  void aModelNamedDurationTakesTheSuffix() {
    final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
    assertEquals("DurationModel", codegen.toModelName("Duration"));
    assertEquals("Int32Model", codegen.toModelName("Int32"));
    assertEquals("Int64Model", codegen.toModelName("Int64"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("encode reads a property named container through self, not the local container")
  void encodeReadsAPropertyNamedContainerThroughSelf(@TempDir Path dir) throws IOException {
        final Path spec =
                Files.writeString(
                        dir.resolve("spec.yaml"),
                        """
        openapi: 3.0.3
        info:
          title: Probe
          version: 1.0.0
        paths: {}
        components:
          schemas:
            Out:
              type: object
              required: [container]
              properties:
                container:
                  type: string
        """,
                        StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("swift-plus", Map.of("skipFormatter", "true", "packageName", "Probe"),
        out, spec.toString());
    final String model = Files.readString(out.resolve("Sources/Probe/Models/Out.swift"),
        StandardCharsets.UTF_8);
    assertTrue(model.contains("ObjectSerializer.ordered(self.container)"), model);
  }

  @Test
  void aDecimalOrDurationArgumentIsNeverAskedIfItIsEmptyAndADecimalDefaultIsExact(@TempDir Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                """
        openapi: 3.0.3
        info:
          title: T
          version: '1'
        paths:
          /x:
            get:
              operationId: getX
              parameters:
                - {name: wait, in: query, required: true, schema: {type: string, format: duration}}
              responses:
                '204': {description: ok}
        components:
          schemas:
            Holder: {type: object, properties: {amount: {type: number, format: decimal, default: 1.5}}}
        """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("swift-plus", Map.of("skipFormatter", "true", "packageName", "Probe"), out, spec.toString());
    final String api = java.nio.file.Files.readString(out.resolve("Sources/Probe/Api/DefaultApi.swift"));
    org.junit.jupiter.api.Assertions.assertFalse(api.contains("options.wait.isEmpty"));
    final String holder = java.nio.file.Files.readString(out.resolve("Sources/Probe/Models/Holder.swift"));
    org.junit.jupiter.api.Assertions.assertTrue(holder.contains("ExactDecimal(string: \"1.5\") ?? 0"));
  }

    @org.junit.jupiter.api.Test
    void aTupleResponseAndATupleUnionBranchGoThroughTheBox(@org.junit.jupiter.api.io.TempDir final java.nio.file.Path dir)
            throws java.io.IOException {
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                """
                                              openapi: 3.2.0
                                              info: {title: T, version: '1'}
                                              paths:
                                                /x:
                                                  get:
                                                    operationId: getX
                                                    responses:
                                                      '200':
                                                        description: ok
                                                        content:
                                                          application/json:
                                                            schema: {$ref: '#/components/schemas/Pair'}
                                                /y:
                                                  get:
                                                    operationId: getY
                                                    responses:
                                                      '200':
                                                        description: ok
                                                        content:
                                                          text/event-stream:
                                                            itemSchema: {$ref: '#/components/schemas/Pair'}
                                              components:
                                                schemas:
                                                  Pair:
                                                    type: array
                                                    prefixItems: [{type: string}, {type: integer}]
                                                    items: false
                                                  Choice:
                                                    oneOf:
                                                      - {$ref: '#/components/schemas/Pair'}
                                                      - {type: boolean}
                                              """);
        final java.nio.file.Path out = dir.resolve("out");

        io.github.mridang.codegen.generators.ProbeGenerator.generate(
                "swift-plus", java.util.Map.of("skipFormatter", "true"), out, spec.toString());

        final StringBuilder sources = new StringBuilder();
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(out)) {
            for (final java.nio.file.Path file : files.filter(f -> f.toString().endsWith(".swift"))
                    .filter(f -> !f.toString().contains("Tests")).collect(java.util.stream.Collectors.toList())) {
                sources.append(java.nio.file.Files.readString(file));
            }
        }
        final String text = sources.toString();
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("struct PairTupleBox: Codable"), "box");
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("as: PairTupleBox.self)\n"), "response");
        org.junit.jupiter.api.Assertions.assertTrue(
                text.contains("as: PairTupleBox.self).value {"), "union decode");
        org.junit.jupiter.api.Assertions.assertTrue(
                text.contains("return PairTupleBox(value: tuple)"), "union encode");
        org.junit.jupiter.api.Assertions.assertTrue(
                text.contains("as: PairTupleBox.self).value }"), "stream item");
    }

    @Test
    void serverSelectorPlacement() {
      org.junit.jupiter.api.Assertions.assertEquals(ServerPlacement.MOVED_BEFORE_OPTIONS, new BetterSwiftCodegen().serverPlacement());
    }

    @org.junit.jupiter.api.Test
    void aValidationCheckIsSpelledForTheValidatorFile() {
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("integerLimit", "2", "limitDouble", "2.0"));
            check.put("keyword", "minimum");
            new BetterSwiftCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("integerLimit: 2", check.get("checkArgument"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2.5", "limitDouble", "2.5"));
            check.put("keyword", "maximum");
            new BetterSwiftCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("limit: 2.5", check.get("checkArgument"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "7"));
            check.put("keyword", "maxLength");
            new BetterSwiftCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("limit: 7", check.get("checkArgument"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("pattern", "a"));
            check.put("keyword", "pattern");
            new BetterSwiftCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("pattern: \"a\"", check.get("checkArgument"));
        }
    }


    @Test
    @DisplayName("signature arguments are written by slot and by whether they may be left out")
    void signatureArgumentForms() {
        assertEquals("id: nil", argument("options", true).get("argumentOrNil"));
        assertEquals("id: id", argument("path", false).get("argumentOrNil"));
        assertEquals("id: pageOptions", argument("options", true).get("pageArgument"));
        assertEquals("id: id", argument("body", false).get("pageArgument"));
        assertEquals("String(describing: id),", argument("path", false).get("recordedPath"));
        assertEquals("", argument("body", false).get("recordedPath"));
        assertEquals("call += \" options=set\"", argument("options", false).get("recordedOptions"));
        assertEquals("call += options == nil ? \" options=none\" : \" options=set\"",
                argument("options", true).get("recordedOptions"));
        assertEquals("", argument("server", true).get("recordedOptions"));
    }

    private static Map<String, String> argument(String slot, boolean optional) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("paramName", "id");
        entry.put("dataType", "String");
        entry.put("nullable", optional);
        return new io.github.mridang.codegen.generators.operation.DecidedArgumentSlot(slot)
                .withSignatureType(entry, type -> type)
                .withSyntax(new BetterSwiftCodegen().argumentSyntax())
                .slotText();
    }


    @Test
    @DisplayName("a property is written by whether it may be absent or null")
    void propertyPresenceForms() {
        final io.github.mridang.codegen.generators.PresenceSyntax forms = new BetterSwiftCodegen().fieldSyntax();
        final java.util.function.Function<String, Object> values = key -> "name".equals(key) ? "id" : "String";
        final Map<String, String> required = forms.write(true, false, false, values);
        final Map<String, String> nullable = forms.write(true, true, false, values);
        final Map<String, String> optional = forms.write(false, false, false, values);
        assertEquals("", required.get("tupleSuffix"));
        assertEquals("IfPresent", nullable.get("tupleSuffix"));
        assertEquals("IfPresent", optional.get("tupleSuffix"));
        assertEquals("", required.get("chain"));
        assertEquals("?", optional.get("chain"));
        assertEquals("String? = .none", optional.get("copyType"));
        assertEquals("self.id.description", required.get("decimalText"));
        assertEquals("self.id.map { $0.description }", nullable.get("decimalText"));
        assertEquals("ObjectSerializer.lowercaseUuids(self.id)", required.get("lowercaseUuids"));
        assertEquals("(self.id)", required.get("encodeClose"));
        assertEquals(") })", nullable.get("decodeClose"));
    }

    @Test
    @DisplayName("each options field carries its mark, default and copy value")
    void optionRows() {
        final Map<String, Object> required = new java.util.HashMap<>(Map.of("name", "a", "required", true));
        final Map<String, Object> cursor = new java.util.HashMap<>(
                Map.of("name", "b", "required", false, "isCursor", true, "deprecated", true, "description", "d"));
        BetterSwiftCodegen.decideOptionRows(List.of(required, cursor), text -> "<" + text + ">");
        assertEquals("", required.get("swiftOptionalMark"));
        assertEquals("", required.get("nilDefault"));
        assertEquals("a", required.get("swiftCopyValue"));
        assertEquals(List.of(), required.get("swiftDocs"));
        assertEquals("?", cursor.get("swiftOptionalMark"));
        assertEquals(" = nil", cursor.get("nilDefault"));
        assertEquals("cursor", cursor.get("swiftCopyValue"));
        assertEquals(List.of("<d>"), cursor.get("swiftDocs"));
        assertEquals(
                List.of("@available(*, deprecated, message: \"This parameter is deprecated.\")"), cursor.get("swiftDeprecations"));
    }

    @Test
    @DisplayName("a model named like an Objective-C runtime type is listed once, in name order")
    void appleRuntimeAliases() {
        assertEquals(
                List.of(Map.of("name", "Category"), Map.of("name", "Protocol")),
                BetterSwiftCodegen.appleRuntimeAliases(List.of("Pet", "Protocol", "Category", "Category")));
    }

    @Test
    @DisplayName("a model with no Objective-C runtime name needs no alias")
    void noAppleRuntimeAliases() {
        assertEquals(List.of(), BetterSwiftCodegen.appleRuntimeAliases(List.of("Pet", "Tag", "Task")));
    }

    @Test
    @DisplayName("the fixed status note is written only for a parent that fixes the status")
    void fixedStatusNote() {
        final Map<String, Object> fixed = new java.util.HashMap<>(Map.of("parentIsFamily", false));
        new BetterSwiftCodegen().decorateErrorSchemaContext(fixed);
        assertEquals(" The status is fixed by the parent type.", fixed.get("fixedNote"));
        final Map<String, Object> family = new java.util.HashMap<>(Map.of("parentIsFamily", true));
        new BetterSwiftCodegen().decorateErrorSchemaContext(family);
        assertEquals("", family.get("fixedNote"));
        assertEquals(List.of(), fixed.get("statusCodeParameters"));
        assertEquals(List.of(), fixed.get("statusCodeArguments"));
        assertEquals(List.of("statusCode: Int,"), family.get("statusCodeParameters"));
        assertEquals(List.of("statusCode: statusCode,"), family.get("statusCodeArguments"));
    }
}
