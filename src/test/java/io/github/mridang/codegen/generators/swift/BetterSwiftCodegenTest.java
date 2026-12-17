package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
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

    private static SchemeAuthSpec scheme(String baseClass, List<String> params) {
        return new SchemeAuthSpec(
                "scheme", "Scheme", "", baseClass, false, params, null, null, null, null, null, null, null);
    }

    /* A credential that an environment variable can supply is optional; the host never is (F862). */
    @Test
    void credentialsThatTheEnvironmentCanSupplyAreOptional() {
        final SchemeAuthSpec basic =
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
                java.nio.file.Path.of("src/main/resources/templates/swift/api/api_protocol.mustache"));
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

  @Test
  void aDecimalOrDurationArgumentIsNeverAskedIfItIsEmptyAndADecimalDefaultIsExact(@TempDir Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    java.nio.file.Files.writeString(
        spec,
        "openapi: 3.0.3\ninfo:\n  title: T\n  version: '1'\npaths:\n  /x:\n    get:\n      operationId: getX\n"
            + "      parameters:\n"
            + "        - {name: wait, in: query, required: true, schema: {type: string, format: duration}}\n"
            + "      responses:\n        '204': {description: ok}\n"
            + "components:\n  schemas:\n"
            + "    Holder: {type: object, properties: {amount: {type: number, format: decimal, default: 1.5}}}\n");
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
        java.nio.file.Files.writeString(spec, "openapi: 3.2.0\ninfo: {title: T, version: '1'}\npaths:\n"
                + "  /x:\n    get:\n      operationId: getX\n      responses:\n        '200':\n"
                + "          description: ok\n          content:\n            application/json:\n"
                + "              schema: {$ref: '#/components/schemas/Pair'}\n"
                + "  /y:\n    get:\n      operationId: getY\n      responses:\n        '200':\n"
                + "          description: ok\n          content:\n            text/event-stream:\n"
                + "              itemSchema: {$ref: '#/components/schemas/Pair'}\n"
                + "components:\n  schemas:\n    Pair:\n      type: array\n"
                + "      prefixItems: [{type: string}, {type: integer}]\n      items: false\n"
                + "    Choice:\n      oneOf:\n        - {$ref: '#/components/schemas/Pair'}\n"
                + "        - {type: boolean}\n");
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
        assertEquals("            String(describing: id),\n", argument("path", false).get("recordedPath"));
        assertEquals("", argument("body", false).get("recordedPath"));
        assertEquals("        call += \" options=set\"\n", argument("options", false).get("recordedOptions"));
        assertEquals("        call += options == nil ? \" options=none\" : \" options=set\"\n",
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
    @DisplayName("a required parameter is guarded only when its Options object must be passed")
    void requiredParameterGuard() {
        final org.openapitools.codegen.CodegenParameter p = requestParameter(true, true);
        p.vendorExtensions.put("guardsEmpty", true);
        assertEquals("", BetterSwiftCodegen.RequestText.guard(p, false, "Api.call"));
        assertEquals("        guard !options.id.isEmpty else {\n"
                + "            throw ConfigurationException.invalidArgument(\"Missing the required parameter 'id' when calling Api.call\")\n"
                + "        }\n", BetterSwiftCodegen.RequestText.guard(p, true, "Api.call"));
    }

    @Test
    @DisplayName("a path parameter is guarded and written by its type")
    void pathParameterText() {
        final org.openapitools.codegen.CodegenParameter p = requestParameter(true, true);
        p.isString = true;
        p.style = "simple";
        assertEquals("        try ValueSerializer.requirePathParam(\"id\", id, style: \"simple\", operation: \"Api.call\")\n",
                BetterSwiftCodegen.RequestText.pathGuard(p, "Api.call"));
        p.vendorExtensions.put("swiftContent", true);
        assertEquals("ValueSerializer.encodeStyledPathValue(try ObjectSerializer.serialize(id))",
                BetterSwiftCodegen.RequestText.pathValue(p));
    }

    @Test
    @DisplayName("a query parameter is bound by whether it and its Options object may be absent")
    void queryParameterText() {
        final String statement = "            queryParams[\"the-id\"] = ValueSerializer.maybeAllowReserved("
                + "ValueSerializer.serializeStyled(\"the-id\", value: val, location: \"query\", schemaType: \"String\", "
                + "collectionFormat: \"\", style: \"\", explode: false), allowReserved: false)\n        }\n";
        assertEquals("        do {\n            let val = options.id\n" + statement,
                BetterSwiftCodegen.RequestText.query(requestParameter(true, true)));
        assertEquals("        if let val = options.id {\n" + statement,
                BetterSwiftCodegen.RequestText.query(requestParameter(false, true)));
        assertEquals("        if let options = options, let val = options.id {\n" + statement,
                BetterSwiftCodegen.RequestText.query(requestParameter(false, false)));
    }

    @Test
    @DisplayName("a header parameter is written directly only when it is always there")
    void headerParameterText() {
        final org.openapitools.codegen.CodegenParameter required = requestParameter(true, true);
        required.vendorExtensions.put("swiftContent", true);
        assertEquals("        headerParams[\"the-id\"] = try ObjectSerializer.serialize(options.id)\n",
                BetterSwiftCodegen.RequestText.header(required));
        final org.openapitools.codegen.CodegenParameter optional = requestParameter(false, false);
        optional.vendorExtensions.put("swiftContent", true);
        assertEquals("        if let options = options, let val = options.id {\n"
                + "            headerParams[\"the-id\"] = try ObjectSerializer.serialize(val)\n        }\n",
                BetterSwiftCodegen.RequestText.header(optional));
    }

    @Test
    @DisplayName("a cookie parameter is written as pairs for style cookie and checked otherwise")
    void cookieParameterText() {
        assertThat(BetterSwiftCodegen.RequestText.cookie(requestParameter(true, true)))
                .contains("let idCookieValue = ")
                .contains("if !BaseApi.isValidCookieValue(idCookieValue) {");
        final org.openapitools.codegen.CodegenParameter styled = requestParameter(true, true);
        styled.vendorExtensions.put("cookieStyle", true);
        decide(styled);
        assertThat(BetterSwiftCodegen.RequestText.cookie(styled))
                .startsWith("        let idCookiePairs = try ValueSerializer.cookiePairs(\"the-id\", value: options.id");
    }

    @Test
    @DisplayName("a form field is wrapped by its encoding and by whether its Options object may be absent")
    void formParameterText() {
        final org.openapitools.codegen.CodegenParameter p = requestParameter(true, false);
        p.isFormParam = true;
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partContentType", "text/csv");
        p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1")));
        decide(p);
        assertEquals("        if let options = options {\n"
                + "            formBody[\"the-id\"] = ValueSerializer.encodedPart(options.id, contentType: \"text/csv\", "
                + "headers: [(name: \"X-A\", value: \"1\")])\n        }\n",
                BetterSwiftCodegen.RequestText.form(p));
    }

    private static org.openapitools.codegen.CodegenParameter requestParameter(
            boolean required, boolean optionsRequired) {
        final org.openapitools.codegen.CodegenParameter p = new org.openapitools.codegen.CodegenParameter();
        p.paramName = "id";
        p.baseName = "the-id";
        p.dataType = "String";
        p.required = required;
        p.vendorExtensions.put("wireLiteral", "the-id");
        p.vendorExtensions.put("op", Map.of("optionsParamRequired", optionsRequired));
        p.vendorExtensions.put("param", Map.of("optionsNullable", !optionsRequired));
        decide(p);
        return p;
    }

    private static void decide(org.openapitools.codegen.CodegenParameter p) {
        p.vendorExtensions.put("decided", io.github.mridang.codegen.generators.operation.DecidedParameter.of(
                p, "String", "Id", false));
    }

    @Test
    @DisplayName("the authenticator of an operation is spelled from its security decision")
    void operationAuthenticatorText() {
        assertEquals("nil", BetterSwiftCodegen.OperationText.auth(Map.of()));
        assertEquals("BaseApi.noAuthSentinel", BetterSwiftCodegen.OperationText.auth(Map.of("securityNone", true)));
        assertEquals("schemeAuthenticator([\"a\", \"b\"])", BetterSwiftCodegen.OperationText.auth(Map.of(
                "hasSecuritySchemes", true,
                "securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")))));
        assertEquals("requirementAuthenticator([[\"a\", \"b\"], [\"c\"]])", BetterSwiftCodegen.OperationText.auth(Map.of(
                "hasSecuritySchemes", true,
                "hasAllOfGroup", true,
                "securityAlternatives", List.of(
                        Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                        Map.of("schemeIds", List.of(Map.of("schemeId", "c")))))));
    }

    @Test
    @DisplayName("an operation carries the texts its signatures and request are printed with")
    void operationTexts() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "getThing";
        op.isDeprecated = true;
        op.vendorExtensions.put("op", Map.of(
                "hasMultipleConsumes", true,
                "optionsClassName", "GetThingOptions",
                "pagination", Map.of("isUrlPaged", true),
                "signatureArgsRequired", List.of(
                        Map.of("paramName", "id", "dataType", "String"),
                        Map.of("paramName", "size", "dataType", "Int"))));
        BetterSwiftCodegen.OperationText.decide(op);
        final Map<String, Object> ext = op.vendorExtensions;
        assertEquals("    @available(*, deprecated, message: \"This operation is deprecated.\")\n",
                ext.get("swiftDeprecation"));
        assertEquals(", requestContentType: String? = nil", ext.get("swiftContentTypeParameterWithDefault"));
        assertEquals("id: String, size: Int", ext.get("swiftRequiredParameters"));
        assertEquals(", id: String, size: Int", ext.get("swiftRequiredParametersTrailing"));
        assertEquals("id: id, size: size", ext.get("swiftRequiredArguments"));
        assertEquals("options?.", ext.get("swiftOptionsMember"));
        assertEquals("options ?? GetThingOptions()", ext.get("swiftOptionsOrEmpty"));
        assertEquals("pageURL ?? path", ext.get("swiftRequestPath"));
        assertEquals("let", ext.get("swiftPathKeyword"));
        assertEquals("        let requestBody: Any? = nil", ext.get("swiftRequestBody"));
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
        assertEquals("($0) }", nullable.get("decodeClose"));
    }

    @Test
    @DisplayName("additional properties are spelled with their value type, after the declared properties")
    void additionalPropertiesText() {
        final Map<String, Object> open = new HashMap<>();
        BetterSwiftCodegen.decideAdditionalProperties(open, true, true, "Int?");
        assertEquals(", additionalProperties: [String: Int?] = [:]", open.get("swiftAdditionalParameter"));
        assertEquals(", additionalProperties: additionalProperties ?? self.additionalProperties",
                open.get("swiftAdditionalCopyArgument"));
        final Map<String, Object> closed = new HashMap<>();
        BetterSwiftCodegen.decideAdditionalProperties(closed, false, false, null);
        assertEquals("", closed.get("swiftAdditionalCopyParameter"));
        assertEquals("AnyCodable", closed.get("swiftAdditionalType"));
        assertEquals("Set<String>()", closed.get("swiftDeclaredKeys"));
    }

    @Test
    @DisplayName("a stream item is decoded by its type, through its box when it is a tuple")
    void streamDecoderText() {
        assertEquals("{ (text: String) -> String in text }",
                BetterSwiftCodegen.OperationText.streamDecoder(false, "", false));
        assertEquals("{ try BaseApi.decodeStreamItem($0, as: Pair.self) }",
                BetterSwiftCodegen.OperationText.streamDecoder(true, "Pair", false));
        assertEquals("{ try BaseApi.decodeStreamItem($0, as: PairTupleBox.self).value }",
                BetterSwiftCodegen.OperationText.streamDecoder(true, "Pair", true));
    }

    @Test
    @DisplayName("each declared response header is read by its type")
    void responseHeaderReadText() {
        final org.openapitools.codegen.CodegenProperty text = new org.openapitools.codegen.CodegenProperty();
        text.baseName = "X-Name";
        text.name = "xName";
        text.dataType = "String";
        text.isString = true;
        final org.openapitools.codegen.CodegenProperty flag = new org.openapitools.codegen.CodegenProperty();
        flag.baseName = "X-Done";
        flag.name = "xDone";
        flag.dataType = "Bool";
        flag.isBoolean = true;
        final org.openapitools.codegen.CodegenResponse response = new org.openapitools.codegen.CodegenResponse();
        response.is2xx = true;
        response.headers.addAll(List.of(text, flag));
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.responses = new java.util.ArrayList<>(List.of(response));
        final String reads = BetterSwiftCodegen.headerReads(
                io.github.mridang.codegen.generators.operation.DecidedResponseHeaders
                        .of(op, "Read", new BetterSwiftCodegen().responseHeaderDialect())
                        .headers());
        assertThat(reads)
                .contains(": headers.value(forName: \"X-Name\"),\n")
                .contains("try parse(raw, \"X-Done\", \"boolean\") { Bool($0) }\n            }\n");
        assertEquals("", BetterSwiftCodegen.headerReads(List.of()));
    }
}
