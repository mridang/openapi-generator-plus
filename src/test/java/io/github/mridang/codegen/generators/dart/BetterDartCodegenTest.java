package io.github.mridang.codegen.generators.dart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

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
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class BetterDartCodegenTest {

  @Test
  void escapesQuoteDollarAndBackslashInAnApiKeyName() {
    assertThat(DartModelDescriptor.DESCRIPTOR.stringBody("X-Api'Key$ident\\x"))
        .isEqualTo("X-Api\\'Key\\$ident\\\\x");
  }

  @Test
  void leavesAPlainApiKeyNameUnchanged() {
    assertThat(DartModelDescriptor.DESCRIPTOR.stringBody("X-API-Key")).isEqualTo("X-API-Key");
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
  void anOAuthWrapperReadsItsVariablesAndPassesTheCredentialsInOrder() {
    final SchemeAuthSpec password =
        new SchemeAuthSpec(
            "o",
            "O",
            "Password",
            "OAuth2PasswordAuthenticator",
            true,
            List.of("host", "clientId", "clientSecret", "username", "password"),
            null,
            null,
            "https://auth.example.com/token",
            null,
            null,
            null,
            Map.of("read", ""));
    final List<Map<String, Object>> entries =
        List.of(
            entry("o", "clientId", "P_O_CLIENT_ID"),
            entry("o", "clientSecret", "P_O_CLIENT_SECRET"),
            entry("o", "username", "P_O_USERNAME"),
            entry("o", "password", "P_O_PASSWORD"));

    assertThat(
            DartSchemeArguments.SUPER.joined(
                password, BetterDartCodegen.environmentNames(entries)))
        .isEqualTo(
            "host, requireCredential(clientId, 'P_O_CLIENT_ID', 'clientId', environment),"
                + " requireCredential(clientSecret, 'P_O_CLIENT_SECRET', 'clientSecret', environment),"
                + " 'https://auth.example.com/token',"
                + " requireCredential(username, 'P_O_USERNAME', 'username', environment),"
                + " requireCredential(password, 'P_O_PASSWORD', 'password', environment), ['read']");
    assertThat(BetterDartCodegen.environmentArguments("OAuth2PasswordAuthenticator", entries))
        .isEmpty();
    assertThat(BetterDartCodegen.environmentNames(null)).isEmpty();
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
    final Path work = Path.of("build", "dart-api-key-scheme").toAbsolutePath();
    java.nio.file.Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Keyed
          version: '1'
        paths:
          /ping:
            get:
              operationId: ping
              security: [{api_key: []}]
              responses:
                '200':
                  description: ok
        components:
          securitySchemes:
            api_key:
              type: apiKey
              in: header
              name: X-Key
        """);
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
  void theValidatorFileIsToldWhichHelpersItsChecksNeed() {
    final Map<String, Object> pattern = new HashMap<>();
    pattern.put("checks", List.of(Map.of("isPattern", true)));
    final Map<String, Object> size = new HashMap<>();
    size.put("checks", List.of(Map.of("isMaxItems", true)));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(pattern, size));

    assertThat(BetterDartCodegen.constraintKinds(List.of(model)))
        .containsExactly(true, false, false, true, false);
    assertThat(BetterDartCodegen.constraintKinds(null))
        .containsExactly(false, false, false, false, false);
  }

  @Test
  void onlyABoundOnADecimalNeedsTheDecimalImport() {
    final Map<String, Object> decimal = new HashMap<>();
    decimal.put("decimalNumber", true);
    decimal.put("checks", List.of(Map.of("isExclusiveMinimum", true)));
    final Map<String, Object> plain = new HashMap<>();
    plain.put("decimalNumber", false);
    plain.put("checks", List.of(Map.of("isMinimum", true)));
    final CodegenModel withDecimal = new CodegenModel();
    withDecimal.vendorExtensions.put("constraintProps", List.of(decimal));
    final CodegenModel withPlain = new CodegenModel();
    withPlain.vendorExtensions.put("constraintProps", List.of(plain));

    assertThat(BetterDartCodegen.constraintKinds(List.of(withDecimal))[4]).isTrue();
    assertThat(BetterDartCodegen.constraintKinds(List.of(withPlain))[4]).isFalse();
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
    authorization.put("name", "Authorization");
    final Map<String, Object> apiKey = new HashMap<>();
    apiKey.put("name", "X-Api-Key");

    final List<Map<String, Object>> kept =
        BetterDartCodegen.withoutStandardHeaderNames(List.of(authorization, apiKey));

    assertThat(kept).containsExactly(apiKey);
  }





  @Test
  void anInlineEnumArrayCopiedIntoAnAllOfModelKeepsTheNameOfItsOwnModel(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.0.0
        info:
          title: Modes
          version: '1'
        paths: {}
        components:
          schemas:
            Tagged:
              type: object
              properties:
                modes:
                  type: array
                  items:
                    type: string
                    enum: [low, high]
            Wrapper:
              type: object
              properties:
                inner:
                  allOf:
                    - $ref: '#/components/schemas/Tagged'
                    - type: object
                      properties:
                        extra: {type: string}
        """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "modes", "skipFormatter", "true"), out, spec.toString());
    final String tagged = Files.readString(out.resolve("lib/src/models/tagged.dart"));
    assertThat(tagged).contains("TaggedModesEnum.fromJson(e as String)");
    assertThat(tagged).doesNotContain("WrapperInner");
  }

  @Test
  void anOptionsTypeImportsTheFileOfAModelThatSharesItsNameWithAnInlineEnum(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.0.3
        info:
          title: Types
          version: '1'
        paths:
          /types:
            get:
              operationId: listTypes
              parameters:
                - name: origins
                  in: query
                  schema:
                    type: array
                    items:
                      $ref: '#/components/schemas/OriginEnum'
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema:
                        $ref: '#/components/schemas/FindingType'
        components:
          schemas:
            OriginEnum:
              type: string
              enum: [a, b]
            FindingType:
              type: object
              properties:
                origin:
                  type: string
                  enum: [x, y]
        """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "types", "skipFormatter", "true"), out, spec.toString());
    final String options =
        Files.readString(out.resolve("lib/src/api/options/list_types_options.dart"));
    assertThat(options).contains("import '../../models/origin_enum.dart';");
  }

  @Test
  void aOneOfWithAStringVariantDecodesItBeforeTheMapGuard(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.0.0
        info:
          title: Labels
          version: '1'
        paths: {}
        components:
          schemas:
            LabelOrNote:
              oneOf:
                - type: string
                - $ref: '#/components/schemas/Note'
            Note:
              type: object
              properties:
                text: {type: string}
        """);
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
  void anApiDecodesEnumAndTupleResponsesAndImportsTheModelBehindACollidingClassName(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Labels
          version: '1'
        paths:
          /flag:
            get:
              operationId: enum
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema: {$ref: '#/components/schemas/Flag'}
          /pair:
            get:
              operationId: pair
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema: {$ref: '#/components/schemas/Pair'}
        components:
          schemas:
            Flag: {type: boolean, enum: [true]}
            Pair: {type: array, prefixItems: [{type: string}, {type: integer}], items: false}
            gap_widget: {type: object, properties: {id: {type: string}}}
            GapWidget: {type: object, properties: {id: {type: integer}}}
            Loose: {oneOf: [{}, {$ref: '#/components/schemas/GapWidget'}]}
            Holder: {type: object, properties: {lower: {$ref: '#/components/schemas/gap_widget'}}}
        """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "labels", "skipFormatter", "true"), out, spec.toString());
    final String api = Files.readString(out.resolve("lib/src/api/default_api.dart"));
    assertThat(api)
        .contains("Flag.fromJson(deserializeRaw(body) as bool)")
        .contains("decodeBody(body, pairFromJson)")
        .contains("enumWithHttpInfo(");
    assertThat(Files.readString(out.resolve("lib/src/models/holder.dart")))
        .contains("import 'gap_widget2.dart';");
    assertThat(Files.readString(out.resolve("lib/src/models/loose.dart"))).doesNotContain("v is Object ||");
  }

  @Test
  void aOneOfWithADiscriminatorButNoMappingDeclaresNoPrivateConstructor(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Shapes
          version: '1'
        paths: {}
        components:
          schemas:
            Shape:
              oneOf:
                - $ref: '#/components/schemas/Circle'
                - $ref: '#/components/schemas/Square'
              discriminator:
                propertyName: kind
            Circle:
              type: object
              required: [kind]
              properties:
                kind: {type: string}
            Square:
              type: object
              required: [kind]
              properties:
                kind: {type: string}
        """);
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
                """
        openapi: 3.1.0
        info:
          title: Rows
          version: '1'
        paths: {}
        components:
          schemas:
            Cell:
              type: object
              required: [v]
              properties:
                v: {type: string}
            Listing:
              type: object
              required: [data]
              properties:
                data:
                  type: array
                  items:
                    type: object
                    additionalProperties:
                      $ref: '#/components/schemas/Cell'
                extra:
                  type: array
                  items:
                    type: object
                    additionalProperties:
                      $ref: '#/components/schemas/Cell'
        """);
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
  void aListOfNullableModelsIsEncodedThroughANullSafeCallOnEachItem(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Tags
          version: '1'
        paths: {}
        components:
          schemas:
            Tag:
              type: object
              required: [name]
              properties:
                name: {type: string}
            Board:
              type: object
              required: [tags]
              properties:
                tags:
                  type: array
                  items:
                    anyOf:
                      - $ref: '#/components/schemas/Tag'
                      - type: 'null'
                extra:
                  type: array
                  items:
                    anyOf:
                      - $ref: '#/components/schemas/Tag'
                      - type: 'null'
        """);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "dart-plus", Map.of("packageName", "tags", "skipFormatter", "true"), out, spec.toString());
    final String board = Files.readString(out.resolve("lib/src/models/board.dart"));
    assertThat(board).doesNotContain("(e) => e.toJson()");
    assertThat(board).contains("tags.map((e) => e?.toJson())");
    assertThat(board).contains("extra?.map((e) => e?.toJson())");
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

  @Test
  @DisplayName("each resolved enum kind maps to this language's literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @ResourceLock(value = "generated-dart", mode = ResourceAccessMode.READ)
  @Test
  @DisplayName("a referenced enum with a default casts its wire value to the raw type")
  void aReferencedEnumDefaultCastsItsWireValue() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/dart/lib/src/models/stock_item.dart"));
    assertThat(model).contains("as String)");
    assertThat(model).doesNotContain("as )");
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

  @Test
  @DisplayName("an enum constant named override takes a suffix so it does not hide the annotation")
  void anEnumConstantNamedOverrideGetsASuffix() {
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertEquals("override2", codegen.toEnumVarName("override", "string"));
  }


  @Test
  @DisplayName("the value a parameter hands to the serializer is spelled by its date shape")
  void parameterValueForms() {
    assertThat(parameterForms(p -> {}))
        .containsEntry("pathExpression", "serializeStyled('day', day, 'path','string', '', 'form', false).toString()")
        .containsEntry("guardedStyledQuery",
            "maybeAllowReserved(serializeStyled('day', options.day,'query', 'string', '', 'form', false), false)")
        .containsEntry("headerValue", "'${serializeStyled('day', options.day,'header', 'string', '', 'form', false)}'")
        .containsEntry("cookieValue", "'${serializeStyled('day', options.day,'cookie', 'string', '', 'form', false)}'")
        .containsEntry("formAssignment", "options.day")
        .containsEntry("deepObjectReader", "parameterObject");
    assertThat(parameterExtensions(p -> {}))
        .containsEntry("dartQueryLeads", List.of(true))
        .containsEntry("dartPlainCookies", List.of(true))
        .containsEntry("dartStyledCookies", List.of());
    assertThat(parameterForms(p -> {
          p.isArray = true;
          p.items = new CodegenProperty();
          p.items.isDate = true;
        }))
        .containsEntry("formAssignment", "stringifyDates(options.day)")
        .containsEntry("deepObjectReader", "indexedObject");
    assertThat(parameterForms(p -> p.isDate = true))
        .containsEntry("formAssignment", "stringifyDate(options.day!)")
        .containsEntry("guardedStyledQuery",
            "maybeAllowReserved(serializeStyled('day', (options.day == null ? null : stringifyDate(options.day!)),'query', 'date', '', 'form', false), false)")
        .containsEntry("headerValue",
            "'${serializeStyled('day', (options.day == null ? null : stringifyDate(options.day!)),'header', 'date', '', 'form', false)}'");
    assertThat(parameterForms(p -> {
          p.isDate = true;
          p.required = true;
          p.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        }))
        .containsEntry("headerValue",
            "'${serializeStyled('day', stringifyDate(options.day),'header', 'date', '', 'form', false)}'");
    assertThat(parameterForms(p -> {
          p.isDate = true;
          p.required = true;
          p.isNullable = true;
          p.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        }))
        .containsEntry("headerValue",
            "'${serializeStyled('day', (options.day == null ? null : stringifyDate(options.day!)),'header', 'date', '', 'form', false)}'");
  }

  @Test
  @DisplayName("a parameter is written with its content codec, encoding style or part declaration")
  void parameterEncodingForms() {
    assertThat(parameterForms(p -> p.setContent(new LinkedHashMap<>(Map.of("application/json",
            new org.openapitools.codegen.CodegenMediaType(null, null, null))))))
        .containsEntry("guardedQueryValue", "serialize(options.day)")
        .containsEntry("headerValue", "serialize(options.day)")
        .containsEntry("pathExpression", "encodePathSegment(serialize(day))")
        .containsEntry("cookieValue", "encodeContentCookie(serialize(options.day))");
    assertThat(parameterExtensions(p -> p.setContent(new LinkedHashMap<>(Map.of("application/json",
            new org.openapitools.codegen.CodegenMediaType(null, null, null))))))
        .containsEntry("dartQueryLeads", List.of());
    assertThat(parameterExtensions(p -> p.vendorExtensions.put("cookieStyle", true)))
        .containsEntry("dartStyledCookies", List.of(true))
        .containsEntry("dartCookieValue", "options.day")
        .containsEntry("dartExplode", "false")
        .containsEntry("dartWire", "'day'");
    assertThat(parameterForms(p -> {
          p.isFormParam = true;
          p.vendorExtensions.put("allowReserved", true);
        }))
        .containsEntry("formAssignment", "maybeAllowReserved(options.day, true)");
    assertThat(parameterForms(p -> {
          p.isFormParam = true;
          p.vendorExtensions.put("formStyled", true);
        }))
        .containsEntry("formAssignment",
            "maybeAllowReserved(serializeStyled('day', options.day, 'query', 'string', '', 'form', false), false)");
    assertThat(parameterForms(p -> {
          p.isFormParam = true;
          p.vendorExtensions.put("partEncoded", true);
          p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1")));
        }))
        .containsEntry("formAssignment", "encodedPart(options.day, null, const <String, String>{ r'X-A': r'1' })");
    final Map<String, Object> nested = Map.of("named",
        Map.of("b", Map.of("contentType", "text/plain", "headers", List.of())));
    assertThat(parameterForms(p -> {
          p.isFormParam = true;
          p.vendorExtensions.put("partEncoded", true);
          p.vendorExtensions.put("partHeaders", List.of());
          p.vendorExtensions.put("nested", nested);
        }))
        .containsEntry("formAssignment", "encodedPart(options.day, null, const <String, String>{  }, "
            + DartOperationView.nestedExpression(nested) + ")");
  }

  @Test
  @DisplayName("a parameter is guarded unless it is required and its Options object must be passed")
  void parameterGuardForms() {
    assertThat(parameterExtensions(p -> {
          p.required = true;
          p.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        }))
        .containsEntry("dartUnguarded", List.of(true))
        .containsEntry("dartGuarded", List.of());
    assertThat(parameterExtensions(p -> p.vendorExtensions.put("op", Map.of("optionsParamRequired", true))))
        .containsEntry("dartUnguarded", List.of())
        .containsEntry("dartGuarded", List.of(true))
        .containsEntry("dartOptionsGuard", "");
    assertThat(parameterExtensions(p -> p.required = true))
        .containsEntry("dartGuarded", List.of(true))
        .containsEntry("dartOptionsGuard", "options != null && ");
  }

  @Test
  @DisplayName("a form field is written bare, behind the Options object or behind its own value")
  void formGuards() {
    assertThat(parameterExtensions(p -> {
          p.required = true;
          p.vendorExtensions.put("param", Map.of("optionsNullable", true));
        }))
        .containsEntry("dartFormPresence", List.of(true))
        .containsEntry("dartFormUnguarded", List.of())
        .containsEntry("dartFormGuarded", List.of());
    assertThat(parameterExtensions(p -> p.required = true))
        .containsEntry("dartFormUnguarded", List.of(true))
        .containsEntry("dartFormPresence", List.of());
    assertThat(parameterExtensions(p -> {}))
        .containsEntry("dartFormGuarded", List.of(true))
        .containsEntry("dartFormOptionsGuard", "");
    assertThat(parameterExtensions(p -> p.vendorExtensions.put("param", Map.of("optionsNullable", true))))
        .containsEntry("dartFormOptionsGuard", "options != null && ");
  }

  private static Map<String, Object> check(final List<String> missing, final List<String> nulls,
      final List<String> empties) {
    return Map.of("name", "day", "missingMessage", "no day", "missing", missing, "nulls", nulls, "empties", empties);
  }

  @Test
  @DisplayName("a required parameter is refused when it is missing, and a required string when it is empty")
  void requiredParameterChecks() {
    assertThat(parameterExtensions(p -> {})).containsEntry("dartRequiredChecks", List.of());
    assertThat(parameterExtensions(p -> p.required = true))
        .containsEntry("dartRequiredChecks", List.of(check(List.of("options?.day"), List.of(), List.of())));
    assertThat(parameterExtensions(p -> {
          p.required = true;
          p.vendorExtensions.put("guardsEmpty", true);
        }))
        .containsEntry("dartRequiredChecks", List.of(check(List.of("options?.day"), List.of(), List.of("options?.day"))));
    assertThat(parameterExtensions(p -> {
          p.required = true;
          p.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        }))
        .containsEntry("dartRequiredChecks", List.of(check(List.of(), List.of("options.day"), List.of())));
    assertThat(parameterExtensions(p -> {
          p.required = true;
          p.isNullable = true;
          p.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        }))
        .containsEntry("dartRequiredChecks", List.of(check(List.of(), List.of(), List.of())));
  }

  private static Map<String, String> parameterForms(final java.util.function.Consumer<CodegenParameter> shape) {
    final CodegenParameter parameter = decidedParameter(shape);
    return new BetterDartCodegen().parameterSyntax()
        .write(false, false, false, key -> parameter.vendorExtensions.get(key.substring(4)));
  }

  private static Map<String, Object> parameterExtensions(final java.util.function.Consumer<CodegenParameter> shape) {
    return decidedParameter(shape).vendorExtensions;
  }

  private static CodegenParameter decidedParameter(final java.util.function.Consumer<CodegenParameter> shape) {
    final CodegenParameter parameter = new CodegenParameter();
    parameter.paramName = "day";
    parameter.baseName = "day";
    parameter.dataType = "String";
    parameter.style = "form";
    parameter.vendorExtensions.put("wireLiteral", "day");
    parameter.vendorExtensions.put("missingMessage", "no day");
    parameter.isQueryParam = true;
    shape.accept(parameter);
    parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "Day", false));
    final CodegenOperation op = new CodegenOperation();
    op.queryParams.add(parameter);
    BetterDartCodegen.decideParameterValues(op);
    BetterDartCodegen.decideRequiredChecks(op);
    return parameter;
  }

  @Test
  @DisplayName("an element of a list or map is decoded by its own type, at any depth")
  void itemDecoderByType() {
    assertThat(decoderOf(p -> p.isByteArray = true)).isEqualTo("(Object? e) => decodeBase64(e as String)");
    assertThat(decoderOf(p -> p.isEnum = true)).isEqualTo("(Object? e) => T.fromJson(e as String)");
    assertThat(decoderOf(p -> {
          p.isEnumRef = true;
          p.isLong = true;
        })).isEqualTo("(Object? e) => T.fromJson(e as int)");
    assertThat(decoderOf(p -> p.isDateTime = true)).isEqualTo("(Object? e) => parseDateTime(e as String)");
    assertThat(decoderOf(p -> p.isDate = true)).isEqualTo("(Object? e) => parseDate(e as String)");
    assertThat(decoderOf(p -> p.isUuid = true)).isEqualTo("(Object? e) => UuidValue.fromString(e as String)");
    assertThat(decoderOf(p -> p.vendorExtensions.put("isDuration", true)))
        .isEqualTo("(Object? e) => parseProtobufDuration(e as String)");
    assertThat(decoderOf(p -> p.vendorExtensions.put("dartTupleCodec", "pair")))
        .isEqualTo("(Object? e) => pairFromJson(e)");
    assertThat(decoderOf(p -> p.vendorExtensions.put("isUnionItem", true))).isEqualTo("(Object? e) => T.fromJson(e)");
    assertThat(decoderOf(p -> {})).isEqualTo("(Object? e) => T.fromJson(e as Map<String, dynamic>)");
    assertThat(decoderOf(p -> {
          p.isArray = true;
          p.items = new CodegenProperty();
          p.items.isDate = true;
        })).isEqualTo("(Object? e) => deserializeArray(e, (Object? e) => parseDate(e as String))");
    assertThat(decoderOf(p -> {
          p.isMap = true;
          p.items = new CodegenProperty();
          p.items.isUuid = true;
        })).isEqualTo("(Object? e) => deserializeMap(e, (Object? e) => UuidValue.fromString(e as String))");
  }

  @Test
  @DisplayName("a primitive element is read by its numeric kind, and cast otherwise")
  void itemDecoderOfAPrimitive() {
    assertThat(primitiveDecoderOf(p -> p.vendorExtensions.put("isDecimalNumber", true)))
        .isEqualTo("(Object? e) => readDecimalValue(e)");
    assertThat(primitiveDecoderOf(p -> p.vendorExtensions.put("isDecimalString", true)))
        .isEqualTo("(Object? e) => parseDecimalString(e)");
    assertThat(primitiveDecoderOf(p -> p.isNumber = true)).isEqualTo("(Object? e) => readDouble(e)");
    assertThat(primitiveDecoderOf(p -> p.isInteger = true)).isEqualTo("(Object? e) => readInt32(e)");
    assertThat(primitiveDecoderOf(p -> p.isLong = true)).isEqualTo("(Object? e) => readInt64(e)");
    assertThat(primitiveDecoderOf(p -> {})).isEqualTo("(Object? e) => e as T");
  }

  @Test
  @DisplayName("a response body is decoded by the shape the operation returns")
  void returnDeserializerByShape() {
    assertThat(returnDecoderOf(op -> op.returnTypeIsPrimitive = true)).isEqualTo("deserializeRaw(body) as R");
    assertThat(returnDecoderOf(op -> {
          op.returnTypeIsPrimitive = true;
          op.returnProperty.vendorExtensions.put("isDecimalNumber", true);
        })).isEqualTo("readDecimalBody(body)");
    assertThat(returnDecoderOf(op -> {
          op.returnTypeIsPrimitive = true;
          op.returnProperty.vendorExtensions.put("isDecimalString", true);
        })).isEqualTo("parseDecimalString(deserializeRaw(body))");
    assertThat(returnDecoderOf(op -> {
          op.returnTypeIsPrimitive = true;
          op.isArray = true;
        }))
        .isEqualTo("deserializeArrayFromJson(body, (Object? e) => T.fromJson(e as Map<String, dynamic>)) as R");
    assertThat(returnDecoderOf(op -> {
          op.returnTypeIsPrimitive = true;
          op.isMap = true;
        }))
        .isEqualTo("deserializeMapFromJson(body, (Object? e) => T.fromJson(e as Map<String, dynamic>)) as R");
    assertThat(returnDecoderOf(op -> op.isArray = true)).isEqualTo("deserializeList(body, B.fromJson) as R");
    assertThat(returnDecoderOf(op -> {
          op.isArray = true;
          op.returnProperty.items.isMap = true;
          op.returnProperty.items.items = new CodegenProperty();
          op.returnProperty.items.items.isDate = true;
        }))
        .startsWith("deserializeArrayFromJson(body, (Object? e) => deserializeMap(e, ");
    assertThat(returnDecoderOf(op -> op.isMap = true))
        .isEqualTo("deserializeMapFromJson(body, (Object? e) => T.fromJson(e as Map<String, dynamic>)) as R");
    assertThat(returnDecoderOf(op -> {
          op.isMap = true;
          op.returnProperty.items.isArray = true;
          op.returnProperty.items.items = new CodegenProperty();
          op.returnProperty.items.items.isDate = true;
        }))
        .startsWith("deserializeMapFromJson(body, (Object? e) => deserializeArray(e, ");
    assertThat(returnDecoderOf(op -> {})).isEqualTo("deserialize(body, B.fromJson) as R");
    assertThat(returnDecoderOf(op -> op.returnProperty = null)).isEqualTo("deserialize(body, B.fromJson) as R");
  }

  private static String decoderOf(final java.util.function.Consumer<CodegenProperty> shape) {
    final CodegenProperty property = new CodegenProperty();
    property.dataType = "T";
    shape.accept(property);
    return BetterDartCodegen.itemDecoder(property);
  }

  private static String primitiveDecoderOf(final java.util.function.Consumer<CodegenProperty> shape) {
    return decoderOf(p -> {
      p.isPrimitiveType = true;
      shape.accept(p);
    });
  }

  private static String returnDecoderOf(final java.util.function.Consumer<CodegenOperation> shape) {
    final CodegenOperation op = new CodegenOperation();
    op.returnType = "R";
    op.returnBaseType = "B";
    op.returnProperty = new CodegenProperty();
    op.returnProperty.items = new CodegenProperty();
    op.returnProperty.items.dataType = "T";
    shape.accept(op);
    return Objects.requireNonNull(BetterDartCodegen.returnDeserializer(op, null));
  }

  @Test
  @DisplayName("import groups without a line are left out and the others are set apart")
  void importGroupsAreSeparated() {
    assertThat(BetterDartCodegen.importGroups(
            List.of(List.of(), List.of("import 'a';", "import 'b';"), List.of("import 'c';"))))
        .containsExactly(
            Map.of("spaced", List.of(), "lines", List.of("import 'a';", "import 'b';")),
            Map.of("spaced", List.of(true), "lines", List.of("import 'c';")));
  }

  @Test
  @DisplayName("tests and examples are printed exactly when they are generated")
  void testAndExampleListsFollowTheOptions() {
    for (final boolean on : List.of(true, false)) {
      final BetterDartCodegen codegen = new BetterDartCodegen();
      codegen.additionalProperties().put("generateTests", on);
      codegen.additionalProperties().put("generateExamples", on);
      codegen.processOpts();
      assertThat((List<?>) codegen.additionalProperties().get("dartTests")).hasSize(on ? 1 : 0);
      assertThat((List<?>) codegen.additionalProperties().get("dartExamples")).hasSize(on ? 1 : 0);
      assertThat(codegen.additionalProperties().get("dartExamplePhonyTargets"))
          .isEqualTo(on ? " examples examples-run" : "");
      assertThat(codegen.additionalProperties().get("dartTestsScope")).isEqualTo(on ? " and test/" : "");
    }
  }

  @Test
  @DisplayName("the options guard and the test directory name are written only when their flag is set")
  void guardAndTestsScopeTexts() {
    assertThat(BetterDartCodegen.optionsGuard(true)).isEqualTo("options != null && ");
    assertThat(BetterDartCodegen.optionsGuard(false)).isEmpty();
    assertThat(BetterDartCodegen.testsScope(true)).isEqualTo(" and test/");
    assertThat(BetterDartCodegen.testsScope(false)).isEmpty();
  }

  @Test
  @DisplayName("an error schema file is rendered with its header and its decided parts")
  void errorSchemaFilesAreDecorated() {
    final Map<String, Object> context = new HashMap<>();
    context.put("className", "ClashException");
    context.put("parentClassName", "ApiException");
    context.put("parentIsApi", true);
    context.put("schemaName", "Clash");
    context.put("schemaFilename", "clash");
    context.put("statuses", List.of(409));
    context.put("messageFieldLiteral", "'reason'");
    final BetterDartCodegen codegen = new BetterDartCodegen();
    assertThat(codegen.renderOptionsTemplate(codegen.errorSchemaTemplate(), context))
        .contains("class ClashException extends ApiException")
        .contains("static const String? _messageField = 'reason';");
    assertThat(context).containsKeys("dartHeader", "dartStatuses");
  }

  @Test
  @DisplayName("prose in a doc comment escapes the brackets dartdoc reads as references, on every line")
  void docProseEscapesBrackets() {
    assertThat(BetterDartCodegen.toDartDocProse("the value of [id]\r\nor [name], see [docs](https://example.com)"))
        .isEqualTo("the value of \\[id\\]\n/// or \\[name\\], see [docs](https://example.com)");
    assertThat(BetterDartCodegen.toDartDocProse("ends [x]\n")).isEqualTo("ends \\[x\\]\n/// ");
  }

  @Test
  @DisplayName("text of a code fence or a code span keeps its brackets")
  void docLinesKeepBrackets() {
    assertThat(BetterDartCodegen.toDartDocLines("[1,\n2]")).isEqualTo("[1,\n/// 2]");
  }

  @Test
  void theServerSelectorIsPlacedAfterTheOptionsArgument() {
    org.junit.jupiter.api.Assertions.assertEquals(ServerPlacement.OPTIONS_MOVED_AFTER, new BetterDartCodegen().serverPlacement());
  }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "a \\\"b\\\" c's */ d ]]> $e #{f} \\\\g",
        new BetterDartCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

  @Test
  void anHttpSchemeReadsTheCredentialFieldsItsAuthenticatorTakes() {
    final SecurityScheme basic = httpScheme("basic");
    final SecurityScheme digest = httpScheme("Digest");
    final SecurityScheme bearer = httpScheme("bearer");

    for (final SecurityScheme scheme : List.of(basic, digest)) {
      assertThat(BetterDartCodegen.readsEnvironment(scheme, "username")).isTrue();
      assertThat(BetterDartCodegen.readsEnvironment(scheme, "password")).isTrue();
      assertThat(BetterDartCodegen.readsEnvironment(scheme, "token")).isFalse();
    }
    assertThat(BetterDartCodegen.readsEnvironment(bearer, "token")).isTrue();
    assertThat(BetterDartCodegen.readsEnvironment(bearer, "username")).isFalse();
  }

  private static SecurityScheme httpScheme(final String name) {
    return new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme(name);
  }

  @Test
  void aTransformIsAppliedToEachValueItIsGiven() {
    final com.samskivert.mustache.Mustache.Lambda upper =
        (fragment, out) -> out.write(fragment.execute().toUpperCase(java.util.Locale.ROOT));
    final Map<String, Object> lambdas = Map.of("upper", upper);
    assertEquals("A<B", BetterDartCodegen.applyLambda(lambdas, "upper", "a<b"));
    assertEquals("CD", BetterDartCodegen.applyLambda(lambdas, "upper", "cd"));
  }

  @Test
  void theHttpInfoNameDropsTheUnderscoreOfAReservedWord() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "enum_";
    assertEquals("enum", new BetterDartCodegen().httpInfoMethod(op));
  }
}
