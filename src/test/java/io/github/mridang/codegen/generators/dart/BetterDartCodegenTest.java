package io.github.mridang.codegen.generators.dart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class BetterDartCodegenTest {

  @Test
  @DisplayName("a property may not share the name of its model (#308)")
  void memberMayNotShareItsTypeName() {
    assertThat(new BetterDartCodegen().memberMayShareTypeName()).isFalse();
  }

  @Test
  void escapesQuoteDollarAndBackslashInAnApiKeyName() {
    assertThat(BetterDartCodegen.escapeDartString("X-Api'Key$ident\\x"))
        .isEqualTo("X-Api\\'Key\\$ident\\\\x");
  }

  @Test
  void leavesAPlainApiKeyNameUnchanged() {
    assertThat(BetterDartCodegen.escapeDartString("X-API-Key")).isEqualTo("X-API-Key");
  }

  @Test
  void placesTheServerBeforeTheOptionsObject() {
    final Map<String, Object> path = Map.of("paramName", "petId");
    final Map<String, Object> options = Map.of("paramName", "options", "isOptions", true);
    final Map<String, Object> server = Map.of("paramName", "server", "isServer", true);

    assertThat(BetterDartCodegen.serverBeforeOptions(List.of(path, options, server)))
        .containsExactly(path, server, options);
  }

  @Test
  void keepsASignatureWithoutAServerUnchanged() {
    final Map<String, Object> path = Map.of("paramName", "petId");
    final Map<String, Object> options = Map.of("paramName", "options", "isOptions", true);

    assertThat(BetterDartCodegen.serverBeforeOptions(List.of(path, options)))
        .containsExactly(path, options);
  }

  @Test
  void modelsNamedLikeACoreTypeGetThePrefix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.toModelName("Error")).isEqualTo("ModelError");
    assertThat(codegen.toModelName("Exception")).isEqualTo("ModelException");
    assertThat(codegen.toModelName("Uri")).isEqualTo("ModelUri");
    assertThat(codegen.toModelName("Category")).isEqualTo("Category");
    assertThat(codegen.toModelName("Result")).isEqualTo("Result");
  }

  @Test
  void parametersNamedLikeInjectedArgumentsGetASuffix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.toParamName("options")).isEqualTo("optionsParam");
    assertThat(codegen.toParamName("server")).isEqualTo("serverParam");
    assertThat(codegen.toParamName("path")).isEqualTo("pathParam");
    assertThat(codegen.toParamName("petId")).isEqualTo("petId");
  }

  @Test
  void parametersNamedLikeAPerCallOptionGetASuffix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.toParamName("timeout")).isEqualTo("timeoutParam");
    assertThat(codegen.toParamName("headers")).isEqualTo("headersParam");
    assertThat(codegen.toParamName("maxRetries")).isEqualTo("maxRetriesParam");
  }

  /* A pubspec version must be semver; an info.version that is not (Discord's "10") keeps the default. */
  @Test
  void aNonSemverInfoVersionDoesNotReachThePubspec(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(spec, "openapi: 3.1.0\ninfo:\n  title: T\n  version: \"10\"\n");
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setInputSpec(spec.toString());
    codegen.processOpts();
    assertThat(codegen.additionalProperties()).containsEntry("packageVersion", "1.0.0");
  }

  @Test
  void packageMetadataOptionsAreRegistered() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.cliOptions())
        .extracting(option -> option.getOpt())
        .contains("repositoryUrl", "homepageUrl", "documentationUrl", "issueTrackerUrl", "authors");
  }

  @Test
  void everyOperationGetsAnOptionsObject() {
    assertThat(new BetterDartCodegen().mintsOptionsForEveryOperation()).isTrue();
  }

  @Test
  void aDeclaredErrorSchemaIsWrittenUnderTheErrorsFolderInSnakeCase() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.errorSchemaTemplate()).isEqualTo("errors/schema_exception.mustache");
    assertThat(codegen.errorSchemaFilePath("ProjectNotFoundException"))
        .endsWith("lib/src/errors/project_not_found_exception.dart");
  }

  @Test
  void aSiblingDefaultOnAnEnumReferenceBecomesThePropertyDefault() {
    final CodegenProperty property = new CodegenProperty();
    property.isEnumRef = true;
    property.vendorExtensions.put("siblingDefaultIsEnum", true);
    property.vendorExtensions.put("siblingDefault", "on-hold");

    BetterDartCodegen.applySiblingEnumDefault(property);

    assertThat(property.defaultValue).isEqualTo("'on-hold'");
  }

  @Test
  void aComponentDefaultWinsOverASiblingDefault() {
    final CodegenProperty property = new CodegenProperty();
    property.isEnumRef = true;
    property.defaultValue = "'green'";
    property.vendorExtensions.put("siblingDefaultIsEnum", true);
    property.vendorExtensions.put("siblingDefault", "on-hold");

    BetterDartCodegen.applySiblingEnumDefault(property);

    assertThat(property.defaultValue).isEqualTo("'green'");
  }

  @Test
  void aSiblingDefaultOnANonEnumReferenceIsIgnored() {
    final CodegenProperty property = new CodegenProperty();
    property.isEnumRef = false;
    property.vendorExtensions.put("siblingDefaultIsEnum", false);
    property.vendorExtensions.put("siblingDefault", "x");

    BetterDartCodegen.applySiblingEnumDefault(property);

    assertThat(property.defaultValue).isNull();
  }

  private static Map<String, Object> entry(final String schemeId, final String field, final String name) {
    final Map<String, Object> entry = new HashMap<>();
    entry.put("schemeId", schemeId);
    entry.put("field", field);
    entry.put("envName", name);
    return entry;
  }

  @Test
  void basicAuthenticatorsNameTheirUsernameAndPasswordVariables() {
    final List<Map<String, Object>> arguments =
        BetterDartCodegen.environmentArguments(
            "BasicAuthenticator",
            List.of(entry("b", "username", "P_B_USERNAME"), entry("b", "password", "P_B_PASSWORD")));

    assertThat(arguments)
        .extracting(a -> a.get("argName") + "=" + a.get("envName"))
        .containsExactly("usernameVariable=P_B_USERNAME", "passwordVariable=P_B_PASSWORD");
  }

  @Test
  void bearerAndApiKeyAuthenticatorsNameOneVariable() {
    assertThat(
            BetterDartCodegen.environmentArguments(
                "BearerAuthenticator", List.of(entry("t", "token", "P_T_TOKEN"))))
        .extracting(a -> a.get("argName") + "=" + a.get("envName"))
        .containsExactly("environmentVariable=P_T_TOKEN");
    assertThat(
            BetterDartCodegen.environmentArguments(
                "ApiKeyAuthenticator", List.of(entry("k", "apiKey", "P_K_API_KEY"))))
        .extracting(a -> a.get("argName") + "=" + a.get("envName"))
        .containsExactly("environmentVariable=P_K_API_KEY");
  }

  @Test
  void anOAuthAuthenticatorNamesItsOwnVariables() {
    assertThat(
            BetterDartCodegen.environmentArguments(
                "OAuth2PasswordAuthenticator",
                List.of(
                    entry("o", "clientId", "P_O_CLIENT_ID"),
                    entry("o", "clientSecret", "P_O_CLIENT_SECRET"),
                    entry("o", "username", "P_O_USERNAME"),
                    entry("o", "password", "P_O_PASSWORD"))))
        .extracting(a -> a.get("argName") + "=" + a.get("envName"))
        .containsExactly(
            "clientIdVariable=P_O_CLIENT_ID",
            "clientSecretVariable=P_O_CLIENT_SECRET",
            "usernameVariable=P_O_USERNAME",
            "passwordVariable=P_O_PASSWORD");
    assertThat(
            BetterDartCodegen.environmentArguments(
                "OpenIdConnectAuthenticator",
                List.of(entry("s", "redirectUri", "P_S_REDIRECT_URI"))))
        .extracting(a -> a.get("argName") + "=" + a.get("envName"))
        .containsExactly("redirectUriVariable=P_S_REDIRECT_URI");
    assertThat(BetterDartCodegen.environmentArguments("BearerAuthenticator", null)).isEmpty();
  }

  @Test
  void onlyTheSchemesTheAuthenticatorsReadAreDocumented(@TempDir final Path output) {
    final OpenAPI api = new OpenAPI();
    final Map<String, SecurityScheme> schemes = new LinkedHashMap<>();
    schemes.put("tok", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"));
    schemes.put(
        "oauth",
        new SecurityScheme()
            .type(SecurityScheme.Type.OAUTH2)
            .flows(
                new OAuthFlows()
                    .clientCredentials(
                        new OAuthFlow().tokenUrl("https://auth.example.com/token"))));
    api.setComponents(new Components().securitySchemes(schemes));
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOutputDir(output.toString());

    codegen.processOpenAPI(api);

    @SuppressWarnings("unchecked")
    final List<Map<String, Object>> read =
        (List<Map<String, Object>>) codegen.additionalProperties().get("credentialEnvVars");
    assertThat(read)
        .extracting(e -> e.get("schemeId") + "." + e.get("field"))
        .containsExactlyInAnyOrder("tok.token", "oauth.clientId", "oauth.clientSecret");
    assertThat(codegen.additionalProperties().get("hasCredentialEnvVars")).isEqualTo(true);
  }

  @Test
  void theLibraryExportsOnlyAuthenticatorFilesThatWereGenerated() throws java.io.IOException {
    final Path work = Path.of("target", "dart-api-key-scheme").toAbsolutePath();
    java.nio.file.Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
    java.nio.file.Files.writeString(
        spec,
        "openapi: 3.1.0\n"
            + "info:\n  title: Keyed\n  version: '1'\n"
            + "paths:\n  /ping:\n    get:\n      operationId: ping\n"
            + "      security: [{api_key: []}]\n"
            + "      responses:\n        '200':\n          description: ok\n"
            + "components:\n  securitySchemes:\n    api_key:\n      type: apiKey\n"
            + "      in: header\n      name: X-Key\n");
    final Path out = work.resolve("out");
    io.github.mridang.codegen.generators.ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "keyed", "skipFormatter", "true"), out, spec.toString());
    final Path lib = out.resolve("lib");
    final List<String> missing = new java.util.ArrayList<>();
    try (java.util.stream.Stream<Path> barrels = java.nio.file.Files.list(lib)) {
      for (final Path barrel : (Iterable<Path>) barrels.filter(f -> f.toString().endsWith(".dart"))::iterator) {
        final java.util.regex.Matcher export =
            java.util.regex.Pattern.compile("^export '([^']+)'", java.util.regex.Pattern.MULTILINE)
                .matcher(java.nio.file.Files.readString(barrel));
        while (export.find()) {
          if (!java.nio.file.Files.isRegularFile(lib.resolve(export.group(1)))) {
            missing.add(export.group(1));
          }
        }
      }
    }
    assertThat(missing).isEmpty();
    assertThat(lib.resolve("src/auth/api_key_scheme_authenticator.dart")).isRegularFile();
    assertThat(lib.resolve("src/auth/api_key_authenticator.dart")).isRegularFile();
  }

  @Test
  void anOAuthWrapperIsNamedAfterItsFlow() {
    assertThat(BetterDartCodegen.wrapperClassName("machineAuth", "OAuth2ClientCredentialsAuthenticator"))
        .isEqualTo("MachineAuthClientCredentialsAuthenticator");
    assertThat(BetterDartCodegen.wrapperClassName("ssoAuth", "OpenIdConnectAuthenticator"))
        .isEqualTo("SsoAuthAuthenticator");
    assertThat(BetterDartCodegen.wrapperClassName("svc", "BearerAuthenticator"))
        .isEqualTo("SvcAuthenticator");
  }

  @Test
  void theGeneratedAuthenticatorTestGroupsVariablesByScheme() {
    final List<Map<String, Object>> schemes =
        BetterDartCodegen.credentialSchemes(
            List.of(
                entry("petBasic", "username", "P_PET_BASIC_USERNAME"),
                entry("petBasic", "password", "P_PET_BASIC_PASSWORD"),
                entry("svc", "token", "P_SVC_TOKEN")));

    assertThat(schemes).hasSize(2);
    assertThat(schemes.get(0))
        .containsEntry("className", "PetBasicAuthenticator")
        .containsEntry(
            "environment", "{'P_PET_BASIC_USERNAME': 'value', 'P_PET_BASIC_PASSWORD': 'value'}")
        .containsEntry("firstVariable", "P_PET_BASIC_USERNAME");
    assertThat(schemes.get(1)).containsEntry("className", "SvcAuthenticator");
  }

  @Test
  void theClientTakesOneCredentialPerSchemeNamedAfterIt() {
    final OpenAPI api = new OpenAPI();
    final Map<String, SecurityScheme> schemes = new LinkedHashMap<>();
    schemes.put("petStoreBearer", new SecurityScheme().type(SecurityScheme.Type.HTTP));
    schemes.put("admin-basic", new SecurityScheme().type(SecurityScheme.Type.HTTP));
    api.setComponents(new Components().securitySchemes(schemes));

    assertThat(BetterDartCodegen.clientSchemes(api))
        .extracting(e -> e.get("schemeName") + "=" + e.get("paramName"))
        .containsExactly("petStoreBearer=petStoreBearer", "admin-basic=adminBasic");
    assertThat(BetterDartCodegen.clientSchemes(new OpenAPI())).isEmpty();
  }

  @Test
  void anOptionsObjectNeverCarriesAnAuthenticator() {
    final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
    op.operationId = "addThing";
    op.hasAuthMethods = true;

    final String source = new BetterDartCodegen().generateOptionsFileContent(op, List.of(), "AddThingOptions");

    assertThat(source).doesNotContain("Authenticator").contains("final int? timeout;");
  }

  @Test
  void aDecimalOfEitherShapeIsTheExactDecimal() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI());

    assertThat(codegen.getTypeDeclaration(new NumberSchema().format("decimal"))).isEqualTo("Decimal");
    assertThat(codegen.getTypeDeclaration(new StringSchema().format("decimal"))).isEqualTo("Decimal");
    assertThat(codegen.getTypeDeclaration(new NumberSchema())).isEqualTo("double");
    assertThat(codegen.toModelName("Decimal")).isEqualTo("ModelDecimal");
  }

  @Test
  void aDecimalDefaultIsDroppedBecauseDecimalHasNoConstConstructor() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI());

    assertThat(codegen.toDefaultValue(new NumberSchema()._default(new java.math.BigDecimal("1.5")).format("decimal")))
        .isNull();
  }

  @Test
  void anArrayDefaultIsATypedConstListOfItsLeaves() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI());

    assertThat(codegen.toDefaultValue(
            new io.swagger.v3.oas.models.media.ArraySchema()
                .items(new StringSchema())
                ._default(List.of("alpha", "beta"))))
        .isEqualTo("const <String>['alpha', 'beta']");
  }

  @Test
  void aMapDefaultIsATypedConstMapInTheOrderOfTheSpecification() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI());
    final Map<String, Object> value = new LinkedHashMap<>();
    value.put("low", 1);
    value.put("high", 9);

    final io.swagger.v3.oas.models.media.MapSchema map = new io.swagger.v3.oas.models.media.MapSchema();
    map.setAdditionalProperties(new io.swagger.v3.oas.models.media.IntegerSchema());
    map.setDefault(value);

    assertThat(codegen.toDefaultValue(map))
        .isEqualTo("const <String, int>{'low': 1, 'high': 9}");
  }

  @Test
  void anArrayDefaultWithAnEnumLeafIsNotRendered() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI());
    final StringSchema leaf = new StringSchema();
    leaf.setEnum(List.of("alpha", "beta"));

    assertThat(codegen.toDefaultValue(
            new io.swagger.v3.oas.models.media.ArraySchema().items(leaf)._default(List.of("alpha"))))
        .isNull();
  }

  @Test
  void tagsTheShapeOfADecimalAndOfItsContainerLeaves() {
    final CodegenProperty number = new CodegenProperty();
    number.dataType = "Decimal";
    number.openApiType = "number";
    final CodegenProperty string = new CodegenProperty();
    string.dataType = "Decimal";
    string.openApiType = "string";
    final CodegenProperty list = new CodegenProperty();
    list.dataType = "List<Decimal>";
    list.openApiType = "array";
    list.items = string;

    BetterDartCodegen.tagDecimal(number);
    BetterDartCodegen.tagDecimal(list);

    assertThat(number.vendorExtensions)
        .containsEntry("isDecimal", true)
        .containsEntry("isDecimalNumber", true)
        .containsEntry("isDecimalString", false);
    assertThat(list.vendorExtensions).containsEntry("isDecimal", false);
    assertThat(string.vendorExtensions)
        .containsEntry("isDecimal", true)
        .containsEntry("isDecimalNumber", false)
        .containsEntry("isDecimalString", true);
  }

  @Test
  void marksARequiredNonNullableConstraintPropertyAndReportsTheHelpersItsChecksUse() {
    final CodegenProperty strict = new CodegenProperty();
    strict.required = true;
    final CodegenProperty requiredNullable = new CodegenProperty();
    requiredNullable.required = true;
    requiredNullable.isNullable = true;
    final Map<String, Object> strictView = new HashMap<>();
    strictView.put("prop", strict);
    strictView.put("checks", List.of(new HashMap<>(Map.of("isPattern", true))));
    final Map<String, Object> nullableView = new HashMap<>();
    nullableView.put("prop", requiredNullable);
    nullableView.put("checks", List.of(new HashMap<>(Map.of("isMaxItems", true))));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(strictView, nullableView));

    final boolean[] kinds = BetterDartCodegen.tagConstraintNullability(List.of(model));

    assertThat(strictView).containsEntry("dartNonNull", true);
    assertThat(nullableView).containsEntry("dartNonNull", false);
    assertThat(kinds).containsExactly(true, false, false, true, false);
    assertThat(BetterDartCodegen.tagConstraintNullability(null))
        .containsExactly(false, false, false, false, false);
  }

  @Test
  void aDecimalBoundIsComparedWithADecimalAndNeedsTheDecimalImport() {
    final CodegenProperty amount = new CodegenProperty();
    amount.required = true;
    amount.vendorExtensions.put("isDecimalNumber", true);
    final Map<String, Object> bound = new HashMap<>();
    bound.put("isExclusiveMinimum", true);
    bound.put("limit", "0");
    final Map<String, Object> view = new HashMap<>();
    view.put("prop", amount);
    view.put("checks", List.of(bound));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(view));

    final boolean[] kinds = BetterDartCodegen.tagConstraintNullability(List.of(model));

    assertThat(bound).containsEntry("comparand", "Decimal.parse('0')");
    assertThat(kinds[4]).isTrue();
  }

  @Test
  void aPlainIntegerBoundKeepsItsLiteralAndNoDecimalImport() {
    final CodegenProperty count = new CodegenProperty();
    count.required = true;
    final Map<String, Object> bound = new HashMap<>();
    bound.put("isMinimum", true);
    bound.put("limit", "3");
    final Map<String, Object> view = new HashMap<>();
    view.put("prop", count);
    view.put("checks", List.of(bound));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(view));

    final boolean[] kinds = BetterDartCodegen.tagConstraintNullability(List.of(model));

    assertThat(bound).containsEntry("comparand", "3");
    assertThat(kinds[4]).isFalse();
  }

  @Test
  void multipartFileFieldsAreBodySourcesAndListsOfThem() {
    final CodegenOperation op = new CodegenOperation();
    op.isMultipart = true;
    final CodegenParameter file = new CodegenParameter();
    file.isFile = true;
    file.dataType = "Uint8List";
    final CodegenParameter files = new CodegenParameter();
    files.isArray = true;
    files.dataType = "List<Uint8List>";
    final CodegenProperty fileItems = new CodegenProperty();
    fileItems.isFile = true;
    files.items = fileItems;
    op.formParams = new java.util.ArrayList<>(java.util.List.of(file, files));
    op.allParams = new java.util.ArrayList<>(op.formParams);
    BetterDartCodegen.markMultipartFiles(op);
    assertThat(file.dataType).isEqualTo("BodySource");
    assertThat(files.dataType).isEqualTo("List<BodySource>");
  }

  @Test
  void anArrayOfAnIntegerEnumReferenceIsDecodedFromAnInt() {
    final IntegerSchema kind = new IntegerSchema();
    kind.setEnum(List.of(0, 1));
    final ArraySchema kinds = new ArraySchema();
    kinds.setItems(new Schema<>().$ref("#/components/schemas/ChannelKind"));
    final ObjectSchema holder = new ObjectSchema();
    holder.addProperty("kinds", kinds);
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("ChannelKind", kind)));
    final CodegenModel model = codegen.fromModel("Holder", holder);
    final CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    assertThat(property.items.isEnumRef).isTrue();
    assertThat(property.items.isInteger).isTrue();
  }

  @Test
  void aReferenceToAStringAliasIsAString() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(
        new OpenAPI().components(new Components().addSchemas("SnowflakeType", new StringSchema())));
    assertThat(codegen.getSchemaType(new Schema<>().$ref("#/components/schemas/SnowflakeType")))
        .isEqualTo("String");
  }

  @Test
  void aReferenceToAModelNamedLikeACoreTypeGetsThePrefix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(
        new OpenAPI()
            .components(
                new Components()
                    .addSchemas(
                        "Error", new ObjectSchema().addProperty("message", new StringSchema()))));
    assertThat(codegen.getSchemaType(new Schema<>().$ref("#/components/schemas/Error")))
        .isEqualTo("ModelError");
  }

  @Test
  void aStandardHeaderNameInTheStripSetIsNotRepeated() {
    final Map<String, Object> authorization = new HashMap<>();
    authorization.put("nameLower", "authorization");
    final Map<String, Object> apiKey = new HashMap<>();
    apiKey.put("nameLower", "x-api-key");

    final List<Map<String, Object>> kept =
        BetterDartCodegen.withoutStandardHeaderNames(List.of(authorization, apiKey));

    assertThat(kept).containsExactly(apiKey);
  }

  @Test
  void aMapVariantOfAOneOfDecodesThroughItsElementDecoder() {
    final CodegenProperty values = new CodegenProperty();
    values.dataType = "String";
    values.isPrimitiveType = true;
    final CodegenProperty variant = new CodegenProperty();
    variant.dataType = "Map<String, String>";
    variant.isMap = true;
    variant.items = values;

    assertThat(BetterDartCodegen.variantDecode(variant))
        .isEqualTo("deserializeMap(json, (Object? e) => e as String)");
  }

  @Test
  void aMapVariantOfIntegersDecodesEachValueAsAnInt32() {
    final CodegenProperty values = new CodegenProperty();
    values.dataType = "int";
    values.isPrimitiveType = true;
    values.isInteger = true;
    final CodegenProperty variant = new CodegenProperty();
    variant.dataType = "Map<String, int>";
    variant.isMap = true;
    variant.items = values;

    assertThat(BetterDartCodegen.variantDecode(variant))
        .isEqualTo("deserializeMap(json, (Object? e) => readInt32(e))");
  }

  @Test
  void aModelVariantOfAOneOfDecodesThroughItsFromJson() {
    final CodegenProperty variant = new CodegenProperty();
    variant.dataType = "Medication";

    assertThat(BetterDartCodegen.variantDecode(variant)).isEqualTo("Medication.fromJson(json)");
  }

  @Test
  void anArrayOfAnInlineEnumIsTypedAsAListOfTheModelsEnum() {
    final StringSchema mode = new StringSchema();
    mode.setEnum(List.of("low", "high"));
    final ArraySchema modes = new ArraySchema();
    modes.setItems(mode);
    modes.setDefault(List.of("low", "high"));
    final ObjectSchema defaults = new ObjectSchema();
    defaults.addProperty("modes", modes);
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final CodegenModel model = codegen.fromModel("Defaults", defaults);
    final CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    assertThat(property.isEnum).isFalse();
    assertThat(property.dataType).isEqualTo("List<DefaultsModesEnum>");
    assertThat(property.items.isEnumRef).isTrue();
    assertThat(property.items.dataType).isEqualTo("DefaultsModesEnum");
    assertThat(property.vendorExtensions.get("dartEnumClass")).isEqualTo(true);
    assertThat(property.defaultValue)
        .isEqualTo("const <DefaultsModesEnum>[DefaultsModesEnum.low, DefaultsModesEnum.high]");
  }

  @Test
  void anInlineEnumArrayCopiedIntoAnAllOfModelKeepsTheNameOfItsOwnModel(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.0.0\n"
            + "info:\n  title: Modes\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n"
            + "    Tagged:\n      type: object\n      properties:\n        modes:\n"
            + "          type: array\n          items:\n            type: string\n"
            + "            enum: [low, high]\n"
            + "    Wrapper:\n      type: object\n      properties:\n        inner:\n"
            + "          allOf:\n            - $ref: '#/components/schemas/Tagged'\n"
            + "            - type: object\n              properties:\n"
            + "                extra: {type: string}\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "modes", "skipFormatter", "true"), out, spec.toString());
    final String tagged = Files.readString(out.resolve("lib/src/models/tagged.dart"));
    assertThat(tagged).contains("TaggedModesEnum.fromJson(e as String)");
    assertThat(tagged).doesNotContain("WrapperInner");
  }

  @Test
  void aOneOfWithAStringVariantDecodesItBeforeTheMapGuard(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.0.0\n"
            + "info:\n  title: Labels\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n"
            + "    LabelOrNote:\n      oneOf:\n"
            + "        - type: string\n"
            + "        - $ref: '#/components/schemas/Note'\n"
            + "    Note:\n      type: object\n      properties:\n        text: {type: string}\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "labels", "skipFormatter", "true"), out, spec.toString());
    final String union = Files.readString(out.resolve("lib/src/models/label_or_note.dart"));
    assertThat(union).doesNotContain("String.fromJson");
    assertThat(union).contains("LabelOrNote(((Object? e) => e as String)(json))");
    assertThat(union.indexOf("e as String)(json)"))
        .isLessThan(union.indexOf("json is! Map<String, dynamic>"));
  }

  @Test
  void aScalarVariantIsDecodedFromItsJsonValueNotThroughFromJson() {
    final CodegenProperty text = new CodegenProperty();
    text.dataType = "String";
    text.isPrimitiveType = true;

    assertThat(BetterDartCodegen.isScalarVariant(text)).isTrue();
    assertThat(BetterDartCodegen.variantDecode(text)).isEqualTo("((Object? e) => e as String)(json)");
  }

  @Test
  void aReferencedEnumVariantIsDecodedThroughItsOwnFromJsonWithAStringValue() {
    final CodegenProperty status = new CodegenProperty();
    status.dataType = "Status";
    status.isEnumRef = true;

    assertThat(BetterDartCodegen.isScalarVariant(status)).isTrue();
    assertThat(BetterDartCodegen.variantDecode(status))
        .isEqualTo("((Object? e) => Status.fromJson(e as String))(json)");
  }

  @Test
  void aOneOfWithADiscriminatorButNoMappingDeclaresNoPrivateConstructor(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.1.0\n"
            + "info:\n  title: Shapes\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n"
            + "    Shape:\n      oneOf:\n"
            + "        - $ref: '#/components/schemas/Circle'\n"
            + "        - $ref: '#/components/schemas/Square'\n"
            + "      discriminator:\n        propertyName: kind\n"
            + "    Circle:\n      type: object\n      required: [kind]\n"
            + "      properties:\n        kind: {type: string}\n"
            + "    Square:\n      type: object\n      required: [kind]\n"
            + "      properties:\n        kind: {type: string}\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "shapes", "skipFormatter", "true"), out, spec.toString());
    final String shape = Files.readString(out.resolve("lib/src/models/shape.dart"));
    assertThat(shape).doesNotContain("const Shape._(");
  }

  @Test
  void aListOfMapsIsWrittenThroughEachMapsValuesAndNotByCallingToJsonOnTheMap(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.1.0\n"
            + "info:\n  title: Rows\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n"
            + "    Cell:\n      type: object\n      required: [v]\n"
            + "      properties:\n        v: {type: string}\n"
            + "    Listing:\n      type: object\n      required: [data]\n"
            + "      properties:\n"
            + "        data:\n          type: array\n          items:\n"
            + "            type: object\n            additionalProperties:\n"
            + "              $ref: '#/components/schemas/Cell'\n"
            + "        extra:\n          type: array\n          items:\n"
            + "            type: object\n            additionalProperties:\n"
            + "              $ref: '#/components/schemas/Cell'\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "rows", "skipFormatter", "true"), out, spec.toString());
    final String listing = Files.readString(out.resolve("lib/src/models/listing.dart"));
    assertThat(listing).doesNotContain("data.map((e) => e.toJson())");
    assertThat(listing).doesNotContain("extra?.map((e) => e.toJson())");
    assertThat(listing).contains("wireJson(data)");
    assertThat(listing).contains("wireJson(extra)");
  }

  @Test
  void anArrayWhoseItemsNameADeclaredEnumIsTypedAsAListOfThatEnum() {
    final CodegenProperty items = new CodegenProperty();
    items.isEnumRef = true;
    items.dataType = "InboxAgentActionsEnum";
    final CodegenProperty actions = new CodegenProperty();
    actions.isArray = true;
    actions.isContainer = true;
    actions.items = items;
    actions.dataType = "List<String>";

    new BetterDartCodegen().postProcessModelProperty(new CodegenModel(), actions);

    assertThat(actions.dataType).isEqualTo("List<InboxAgentActionsEnum>");
  }

  @Test
  void aSetWhoseItemsNameADeclaredEnumKeepsItsSetType() {
    final CodegenProperty items = new CodegenProperty();
    items.isEnumRef = true;
    items.dataType = "InboxAgentActionsEnum";
    final CodegenProperty actions = new CodegenProperty();
    actions.isArray = true;
    actions.isContainer = true;
    actions.items = items;
    actions.dataType = "Set<String>";

    new BetterDartCodegen().postProcessModelProperty(new CodegenModel(), actions);

    assertThat(actions.dataType).isEqualTo("Set<InboxAgentActionsEnum>");
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.string('high')", codegen.formatUnionDefault("ReadingLevel", 0, "String", "'high'"));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel.int(7)", codegen.formatUnionDefault("ReadingLevel", 1, "int", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterDartCodegen().formatUnionDefault("ReadingLevel", 0, "List<String>", "[]"));
  }

  @Test
  void anArrayOfAUnionMarksItsItemsSoTheyDecodeWithoutAMapCast() {
    final io.swagger.v3.oas.models.media.Schema<Object> level = new io.swagger.v3.oas.models.media.Schema<>();
    level.setAnyOf(new java.util.ArrayList<>(java.util.List.of(new io.swagger.v3.oas.models.media.StringSchema())));
    final io.swagger.v3.oas.models.media.ArraySchema levels = new io.swagger.v3.oas.models.media.ArraySchema();
    levels.setItems(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Level"));
    final io.swagger.v3.oas.models.OpenAPI api = new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components());
    api.getComponents().addSchemas("Level", level);
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(api);

    final org.openapitools.codegen.CodegenProperty property =
        codegen.fromProperty("readings", levels, false, false);

    org.junit.jupiter.api.Assertions.assertEquals(true, property.items.vendorExtensions.get("isUnionItem"));
  }

  @Test
  void aMapOfAUnionMarksItsValuesSoTheyDecodeWithoutAMapCast() {
    final io.swagger.v3.oas.models.media.Schema<Object> level = new io.swagger.v3.oas.models.media.Schema<>();
    level.setAnyOf(new java.util.ArrayList<>(java.util.List.of(new io.swagger.v3.oas.models.media.StringSchema())));
    final io.swagger.v3.oas.models.media.Schema<Object> levelsByName = new io.swagger.v3.oas.models.media.Schema<>();
    levelsByName.setType("object");
    levelsByName.setAdditionalProperties(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Level"));
    final io.swagger.v3.oas.models.OpenAPI api = new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components());
    api.getComponents().addSchemas("Level", level);
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.setOpenAPI(api);

    final org.openapitools.codegen.CodegenProperty property =
        codegen.fromProperty("levelsByName", levelsByName, false, false);

    org.junit.jupiter.api.Assertions.assertEquals(true, property.isMap);
    org.junit.jupiter.api.Assertions.assertEquals(true, property.items.vendorExtensions.get("isUnionItem"));
  }

    @Test
    void duplicateBarrelFileNamesAreExportedOnce() {
        assertThat(BetterDartCodegen.distinctExports(List.of("pet_options", "pet_options", "store_options")))
                .extracting(e -> e.get("fileName"))
                .containsExactly("pet_options", "store_options");
    }

  /** Exposes the protected scheme renderer of BetterDartCodegen to this test. */
  private static final class SchemeProbe extends BetterDartCodegen {
    String render(String schemeId, SecurityScheme scheme) {
      return renderSchemeAuthenticator(java.util.Objects.requireNonNull(buildSchemeAuthSpec(schemeId, scheme)));
    }
  }

  @Test
  void authorizationCodeWrapperWithoutRefreshUrlOmitsTheArgument(@TempDir Path dir) {
    final SecurityScheme scheme =
        new SecurityScheme()
            .type(SecurityScheme.Type.OAUTH2)
            .flows(
                new OAuthFlows()
                    .authorizationCode(
                        new OAuthFlow()
                            .authorizationUrl("https://auth.example.com/authorize")
                            .tokenUrl("https://auth.example.com/token")));
    final SchemeProbe codegen = new SchemeProbe();
    codegen.setOutputDir(dir.toString());
    codegen.processOpts();
    codegen.processOpenAPI(
        new OpenAPI()
            .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
            .components(new Components().addSecuritySchemes("pkce", scheme)));
    final String source = codegen.render("pkce", scheme);
    assertThat(source).doesNotContain("refreshUrl");
  }

  @Test
  void authorizationCodeWrapperWithARefreshUrlPassesItsLiteral(@TempDir Path dir) {
    final SecurityScheme scheme =
        new SecurityScheme()
            .type(SecurityScheme.Type.OAUTH2)
            .flows(
                new OAuthFlows()
                    .authorizationCode(
                        new OAuthFlow()
                            .authorizationUrl("https://auth.example.com/authorize")
                            .tokenUrl("https://auth.example.com/token")
                            .refreshUrl("https://auth.example.com/refresh")));
    final SchemeProbe codegen = new SchemeProbe();
    codegen.setOutputDir(dir.toString());
    codegen.processOpts();
    codegen.processOpenAPI(
        new OpenAPI()
            .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
            .components(new Components().addSecuritySchemes("pkce", scheme)));
    final String source = codegen.render("pkce", scheme);
    assertThat(source).contains("refreshUrl: 'https://auth.example.com/refresh'");
  }

  private static SecurityScheme passwordScheme(String refreshUrl) {
    final OAuthFlow flow =
        new OAuthFlow().tokenUrl("https://auth.example.com/token");
    if (!refreshUrl.isEmpty()) {
      flow.refreshUrl(refreshUrl);
    }
    return new SecurityScheme()
        .type(SecurityScheme.Type.OAUTH2)
        .flows(new OAuthFlows().password(flow));
  }

  @Test
  void passwordWrapperWithoutRefreshUrlOmitsTheArgument(@TempDir Path dir) {
    final SecurityScheme scheme = passwordScheme("");
    final SchemeProbe codegen = new SchemeProbe();
    codegen.setOutputDir(dir.toString());
    codegen.processOpts();
    codegen.processOpenAPI(
        new OpenAPI()
            .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
            .components(new Components().addSecuritySchemes("owner", scheme)));
    final String source = codegen.render("owner", scheme);
    assertThat(source).doesNotContain("refreshUrl");
  }

  @Test
  void passwordWrapperWithARefreshUrlPassesItsLiteral(@TempDir Path dir) {
    final SecurityScheme scheme = passwordScheme("https://auth.example.com/refresh");
    final SchemeProbe codegen = new SchemeProbe();
    codegen.setOutputDir(dir.toString());
    codegen.processOpts();
    codegen.processOpenAPI(
        new OpenAPI()
            .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
            .components(new Components().addSecuritySchemes("owner", scheme)));
    final String source = codegen.render("owner", scheme);
    assertThat(source).contains("refreshUrl: 'https://auth.example.com/refresh'");
  }

  /** A model file as the model template renders it: an unused import, a missing one, a header. */
  private static final String PET_MODEL =
      String.join(
          "\n",
          "// Generated by: https://openapi-generator.tech",
          "import 'dart:convert';",
          "import 'unused.dart';",
          "import '../object_serializer.dart';",
          "",
          "class Pet {",
          "  final Owner owner;",
          "  final Uint8List avatar;",
          "}",
          "");

  private static final String PET_MODEL_DERIVED_IMPORTS =
      String.join(
          "\n",
          "// Generated by: https://openapi-generator.tech",
          "import 'dart:typed_data';",
          "",
          "import '../object_serializer.dart';",
          "",
          "import 'owner.dart';",
          "",
          "class Pet {",
          "  final Owner owner;",
          "  final Uint8List avatar;",
          "}",
          "");

  private static final String PET_PATH = "lib/src/models/pet.dart";

  /** A codegen that knows the Pet and Owner models and the Unused model the fixture imports. */
  private static BetterDartCodegen modelCodegen() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    codegen.registerModelFile("Pet");
    codegen.registerModelFile("Owner");
    codegen.registerModelFile("Unused");
    return codegen;
  }

  /** The deriver the codegen builds for a model file, over the three models of the fixture. */
  private static ImportDeriver modelDeriver(final BetterDartCodegen codegen) {
    return new ImportDeriver(
        Map.of(
            "Pet", codegen.toModelImport("Pet"),
            "Owner", codegen.toModelImport("Owner"),
            "Unused", codegen.toModelImport("Unused")),
        codegen.libraryTypeImports(),
        codegen.neverDropImports(),
        Objects.requireNonNull(codegen.importDelimiters(PET_PATH)));
  }

  @Test
  void importDelimitersClaimOnlyModelAndEnumFiles() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.importDelimiters("lib/src/models/pet.dart"))
        .isEqualTo(new ImportDeriver.Delimiters("//", "/*", "*/", "'\""));
    assertThat(codegen.importDelimiters("lib/src/api/pet_api.dart")).isNull();
    assertThat(codegen.importDelimiters("lib/src/api/options/find_pets_options.dart")).isNull();
    assertThat(codegen.importDelimiters("test/models/pet_test.dart")).isNull();
  }

  @Test
  void formatImportLineWritesEachKindOfImportAsDartSyntax() {
    final BetterDartCodegen codegen = modelCodegen();
    assertThat(codegen.formatImportLine(codegen.toModelImport("Pet")))
        .isEqualTo("import 'pet.dart';");
    assertThat(codegen.formatImportLine("dart:typed_data"))
        .isEqualTo("import 'dart:typed_data';");
    assertThat(codegen.formatImportLine("package:collection/collection.dart"))
        .isEqualTo("import 'package:collection/collection.dart';");
    assertThat(codegen.formatImportLine("../object_serializer.dart"))
        .isEqualTo("import '../object_serializer.dart';");
  }

  @Test
  void presentImportsReadsTheImportsAtTheTopAndNothingElse() {
    final BetterDartCodegen codegen = modelCodegen();
    final String text =
        String.join(
            "\n",
            "import 'dart:convert';",
            "import 'owner.dart';",
            "",
            "class Pet {",
            "  final String text = \"import 'unused.dart';\";",
            "}",
            "");
    assertThat(codegen.presentImports(PET_PATH, text))
        .containsExactlyInAnyOrder("dart:convert", codegen.toModelImport("Owner"));
  }

  @Test
  void rewriteImportBlockDropsAnUnusedImportAndAddsAMissingOne() {
    final BetterDartCodegen codegen = modelCodegen();
    final SortedSet<String> derived =
        new TreeSet<>(
            Set.of(
                "../object_serializer.dart",
                "dart:typed_data",
                codegen.toModelImport("Owner")));
    assertThat(codegen.rewriteImportBlock(PET_PATH, PET_MODEL, derived))
        .isEqualTo(PET_MODEL_DERIVED_IMPORTS);
  }

  @Test
  void rewriteImportBlockLeavesAnAlreadyCorrectFileUnchanged() {
    final BetterDartCodegen codegen = modelCodegen();
    final SortedSet<String> derived =
        new TreeSet<>(
            Set.of(
                "../object_serializer.dart",
                "dart:typed_data",
                codegen.toModelImport("Owner")));
    final String once = codegen.rewriteImportBlock(PET_PATH, PET_MODEL, derived);
    assertThat(codegen.rewriteImportBlock(PET_PATH, once, derived)).isEqualTo(once);
  }

  @Test
  void rewriteImportBlockAddsTheBlockAboveTheFirstDeclarationWhenThereIsNone() {
    final BetterDartCodegen codegen = modelCodegen();
    final String text =
        String.join("\n", "class Pet {", "  final Uint8List avatar;", "}", "");
    final SortedSet<String> derived = new TreeSet<>(Set.of("dart:typed_data"));
    assertThat(codegen.rewriteImportBlock(PET_PATH, text, derived))
        .isEqualTo(
            String.join(
                "\n",
                "import 'dart:typed_data';",
                "",
                "class Pet {",
                "  final Uint8List avatar;",
                "}",
                ""));
  }

  @Test
  void theDeriverDropsTheUnusedImportAndAddsTheMissingOneAndNeverImportsTheFileItself() {
    final BetterDartCodegen codegen = modelCodegen();
    final SortedSet<String> derived = modelDeriver(codegen).derive(PET_MODEL, Set.of("Pet"));
    assertThat(codegen.rewriteImportBlock(PET_PATH, PET_MODEL, derived))
        .isEqualTo(PET_MODEL_DERIVED_IMPORTS);
  }

  @Test
  void theReportNamesTheImportsToDropAndTheOnesToAdd() {
    final BetterDartCodegen codegen = modelCodegen();
    final ImportDeriver.Plan plan =
        modelDeriver(codegen)
            .plan(PET_MODEL, Set.of("Pet"), codegen.presentImports(PET_PATH, PET_MODEL));
    assertThat(plan.toDrop())
        .containsExactlyInAnyOrder("dart:convert", codegen.toModelImport("Unused"));
    assertThat(plan.toAdd()).contains("dart:typed_data", codegen.toModelImport("Owner"));
  }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("double", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("bool", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("String", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("a referenced enum with a default casts its wire value to the raw type")
  void aReferencedEnumDefaultCastsItsWireValue() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/dart/lib/src/models/stock_item.dart"));
    assertThat(model).contains("as String)");
    assertThat(model).doesNotContain("as )");
  }

  @Test
  void fileIsAlwaysThePrefixedDartIoFile() {
    BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals(Map.of("File", "io.File"), codegen.shadowableBuiltinTypes());
    assertTrue(codegen.alwaysQualifyBuiltinTypes());
  }

    @Test
    @DisplayName("square brackets in dartdoc prose are escaped, a Markdown link is kept")
    void dartdocBracketsAreEscapedButLinksAreKept() {
        final BetterDartCodegen codegen = new BetterDartCodegen();
        assertEquals("holds ^\\[a-z\\]+$", codegen.escapeDocCommentLine("holds ^[a-z]+$"));
        assertEquals("see [the docs](https://example.com)",
                codegen.escapeDocCommentLine("see [the docs](https://example.com)"));
    }

  @Test
  @DisplayName("a model named Page takes the model suffix, because the SDK's pagination Page is a type")
  void aModelNamedPageGetsTheSuffix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("PageModel", codegen.toModelName("Page"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("a property named like a Dart built-in type takes the escape, so the type still resolves")
  void aPropertyNamedLikeABuiltInTypeIsEscaped() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("double_", codegen.toVarName("double"));
    assertEquals("bool_", codegen.toVarName("bool"));
    assertEquals("num_", codegen.toVarName("num"));
    assertEquals("widget", codegen.toVarName("widget"));
  }

  @Test
  @DisplayName("an untyped map variant of a union is free-form, so it takes the raw payload")
  void anUntypedMapVariantIsFreeForm() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    final org.openapitools.codegen.CodegenProperty untyped =
        new org.openapitools.codegen.CodegenProperty();
    untyped.isMap = true;
    untyped.dataType = "Map<String, Object>";
    assertTrue(codegen.isFreeFormUnionVariant(untyped));
    final org.openapitools.codegen.CodegenProperty typed =
        new org.openapitools.codegen.CodegenProperty();
    typed.isMap = true;
    typed.dataType = "Map<String, String>";
    assertFalse(codegen.isFreeFormUnionVariant(typed));
  }

  @Test
  @DisplayName("a property named like a type the model body uses takes a suffix")
  void aPropertyNamedLikeATypeIsRenamed() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("int", new io.swagger.v3.oas.models.media.IntegerSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterDartCodegen().fromModel("Counter", schema);
    assertEquals("int2", model.vars.get(0).name);
    assertEquals("int", model.vars.get(0).baseName);
  }

  @Test
  @DisplayName("an enum constant named like a member every Dart enum inherits takes a suffix")
  void anEnumConstantNamedLikeAnInheritedMemberGetsASuffix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("index2", codegen.toEnumVarName("index", "string"));
    assertEquals("create", codegen.toEnumVarName("create", "string"));
  }
}
