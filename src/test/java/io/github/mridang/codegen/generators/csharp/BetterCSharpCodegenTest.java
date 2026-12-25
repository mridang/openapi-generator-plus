package io.github.mridang.codegen.generators.csharp;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import io.github.mridang.codegen.generators.ProbeGenerator;

class BetterCSharpCodegenTest {

  @Test
  void escapesQuoteAndBackslashInAnApiKeyName() {
    assertThat(CSharpModelDescriptor.DESCRIPTOR.stringBody("X-Api\"Key\\x"))
        .isEqualTo("X-Api\\\"Key\\\\x");
  }

  @Test
  void leavesAPlainApiKeyNameUnchanged() {
    assertThat(CSharpModelDescriptor.DESCRIPTOR.stringBody("X-API-Key")).isEqualTo("X-API-Key");
  }

  private static CodegenParameter contentParameter(final String mediaType) {
    final CodegenParameter param = new CodegenParameter();
    final LinkedHashMap<String, CodegenMediaType> content = new LinkedHashMap<>();
    content.put(mediaType, new CodegenMediaType(null, null, null));
    param.setContent(content);
    return param;
  }

  @Test
  void flagsJsonContentParameters() {
    assertThat(BetterCSharpCodegen.isJsonContent(contentParameter("application/json"))).isTrue();
    assertThat(BetterCSharpCodegen.isJsonContent(contentParameter("application/vnd.api+json")))
        .isTrue();
    assertThat(
            BetterCSharpCodegen.isJsonContent(
                contentParameter("Application/JSON; charset=utf-8")))
        .isTrue();
  }

  @Test
  void doesNotFlagNonJsonOrSchemaParameters() {
    assertThat(BetterCSharpCodegen.isJsonContent(contentParameter("text/plain"))).isFalse();
    assertThat(BetterCSharpCodegen.isJsonContent(new CodegenParameter())).isFalse();
  }

  @Test
  void renamesAParameterNamedLikeAnInjectedArgument() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();

    assertThat(codegen.toParamName("options")).isEqualTo("optionsParam");
    assertThat(codegen.toParamName("cancellationToken")).isEqualTo("cancellationTokenParam");
    assertThat(codegen.toParamName("server")).isEqualTo("serverParam");
    assertThat(codegen.toParamName("pet_id")).isEqualTo("petId");
  }

  @Test
  void renamesAParameterNamedLikeALocalOfTheOperationBody() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();

    assertThat(codegen.toParamName("path")).isEqualTo("pathParam");
    assertThat(codegen.toParamName("queryParams")).isEqualTo("queryParamsParam");
    assertThat(codegen.toParamName("formBody")).isEqualTo("formBodyParam");
  }

  @Test
  void multipleOfCastsTheValueToADoubleLikeTheOtherBounds() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    final Map<String, Object> check = new HashMap<>();
    check.put("keyword", "multipleOf");
    check.put("limit", "0.01");
    check.put("limitDouble", "0.01");

    codegen.constraintSyntax().write(check);

    assertThat(check.get("checkOpen")).isEqualTo("MultipleOf((double?) ");
  }

  @Test
  void renamesAParameterNamedLikeAPerCallOption() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();

    assertThat(codegen.toParamName("timeout")).isEqualTo("timeoutParam");
    assertThat(codegen.toParamName("headers")).isEqualTo("headersParam");
    assertThat(codegen.toParamName("maxRetries")).isEqualTo("maxRetriesParam");
  }

  @Test
  void namesAnIntegerEnumMemberInPascalCase() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();

    assertThat(codegen.toEnumVarName("1", "int")).isEqualTo("Number1");
    assertThat(codegen.toEnumVarName("-2", "long")).isEqualTo("NumberMinus2");
    assertThat(codegen.toEnumVarName("in-stock", "String")).isEqualTo("InStock");
  }

  @Test
  void writesTheReadmePathRelativeToTheProjectFolder() {
    assertThat(BetterCSharpCodegen.readmeRelativePath("src/Pkg")).isEqualTo("../../README.md");
    assertThat(BetterCSharpCodegen.readmeRelativePath("Pkg")).isEqualTo("../README.md");
  }

  @Test
  void mintsAnOptionsObjectForEveryOperation() {
    assertThat(new BetterCSharpCodegen().mintsOptionsForEveryOperation()).isTrue();
  }

  @Test
  void writesNoModelFileForATupleComponent() {
    final CodegenModel tuple = new CodegenModel();
    tuple.classname = "(double, double, string)";
    tuple.vendorExtensions.put("isTuple", true);
    final ModelsMap modelsMap = new ModelsMap();
    final ModelMap modelMap = new ModelMap();
    modelMap.put("model", tuple);
    modelsMap.setModels(new ArrayList<>(List.of(modelMap)));
    final Map<String, ModelsMap> objs = new LinkedHashMap<>();
    objs.put("(double, double, string)", modelsMap);

    final Map<String, ModelsMap> result = new BetterCSharpCodegen().postProcessAllModels(objs);

    assertThat(result).doesNotContainKey("(double, double, string)");
  }

  /** Exposes the shared scheme-spec builder, which is protected in the abstract generator. */
  private static final class Probe extends BetterCSharpCodegen {
    private final Map<String, SecurityScheme> schemes = new LinkedHashMap<>();

    String render(final String scheme) {
      final SecurityScheme found = Objects.requireNonNull(schemes.get(scheme));
      return renderSchemeAuthenticator(Objects.requireNonNull(buildSchemeAuthSpec(scheme, found)));
    }
  }

  private static Probe codegenWithSchemes(final String prefix, final Path outputDir) {
    final Probe codegen = new Probe();
    codegen.setOutputDir(outputDir.toString());
    codegen.schemes.put("tok", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"));
    codegen.schemes.put("login", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"));
    codegen.schemes.put(
        "sso",
        new SecurityScheme()
            .type(SecurityScheme.Type.OPENIDCONNECT)
            .openIdConnectUrl("https://auth.example.com/.well-known/openid-configuration"));
    codegen.additionalProperties().put("envVarPrefix", prefix);
    codegen.processOpts();
    final Components components = new Components();
    codegen.schemes.forEach(components::addSecuritySchemes);
    codegen.processOpenAPI(
        new OpenAPI().info(new Info().title("Acme").version("1")).components(components));
    return codegen;
  }

  @Test
  void aSchemeAuthenticatorReadsEachCredentialFromItsSharedVariable(@TempDir final Path outputDir) {
    final String source = codegenWithSchemes("Acme SDK", outputDir).render("login");

    assertThat(source)
        .contains("string? username = null")
        .contains("ResolveCredential(username, \"ACME_SDK_USERNAME\")")
        .contains("ResolveCredential(password, \"ACME_SDK_PASSWORD\")");
  }

  @Test
  void aBearerSchemeAuthenticatorAlsoTakesATokenProvider(@TempDir final Path outputDir) {
    final String source = codegenWithSchemes("Acme SDK", outputDir).render("tok");

    assertThat(source)
        .contains("ResolveCredential(token, \"ACME_SDK_TOKEN\")")
        .contains("Func<CancellationToken, Task<string>> tokenProvider");
  }

  @Test
  void aRedirectUriIsReadAsAUri(@TempDir final Path outputDir) {
    final String source = codegenWithSchemes("Acme SDK", outputDir).render("sso");

    assertThat(source)
        .contains("Uri? redirectUri = null")
        .contains("ResolveUri(redirectUri, \"ACME_SDK_REDIRECT_URI\")")
        .contains("ResolveCredential(clientSecret, \"ACME_SDK_CLIENT_SECRET\")");
  }

  @Test
  void everySchemeAuthenticatorIsRecordedForItsTest(@TempDir final Path outputDir) {
    final Probe codegen = codegenWithSchemes("Acme SDK", outputDir);

    @SuppressWarnings("unchecked")
    final List<Map<String, Object>> entries =
        (List<Map<String, Object>>)
            Objects.requireNonNull(codegen.additionalProperties().get("schemeAuthTests"));
    assertThat(entries).extracting(entry -> entry.get("className"))
        .containsExactly("TokAuthenticator", "LoginAuthenticator", "SsoAuthenticator");
    assertThat(entries.get(0)).containsEntry("isBearer", true);
    assertThat(entries.get(1)).containsEntry("isBasic", true);
    assertThat(entries.get(2)).containsEntry("isOAuth", true).containsEntry("authNamespace", "Auth.OAuth");
  }

  /** Exposes the protected reserved-word lookup of BetterCSharpCodegen to this test. */
  private static final class ReservedWordProbe extends BetterCSharpCodegen {
    boolean isReserved(String word) {
      return isReservedWord(word);
    }
  }

  @Test
  void treatsContextualRecordAsAnIdentifierAndKeepsReservedKeywords() {
    final ReservedWordProbe codegen = new ReservedWordProbe();
    assertThat(codegen.isReserved("record")).isFalse();
    assertThat(codegen.isReserved("volatile")).isTrue();
  }

  @Test
  void anInlineEnumArrayDefaultNamesTheMemberThroughItsNestedEnum() {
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
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components()));

    final CodegenModel model = codegen.fromModel("Defaults", defaults);

    assertThat(model.vars.get(0).defaultValue)
        .isEqualTo(
            "[global::OpenApi.Models.Defaults.ModesEnum.Low,"
                + " global::OpenApi.Models.Defaults.ModesEnum.High]");
  }

    /* CS0108: an option property named like a System.Object member would hide it. */
    @Test
    void anOptionNamedLikeAnObjectMemberIsRenamed() {
        BetterCSharpCodegen codegen = new BetterCSharpCodegen();

        assertThat(codegen.rootObjectMemberNames()).contains("ToString", "GetHashCode", "Equals", "GetType");
        assertThat(codegen.rootObjectMemberNames()).doesNotContain("Address");
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("a property named like a System.Object member or Clone takes a suffix")
  void aPropertyNamedLikeAnObjectMemberIsRenamed() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("toString", new io.swagger.v3.oas.models.media.StringSchema());
    schema.addProperty("clone", new io.swagger.v3.oas.models.media.StringSchema());
    schema.addProperty("hashCode", new io.swagger.v3.oas.models.media.StringSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterCSharpCodegen().fromModel("Record", schema);
    assertEquals("ToString2", model.vars.get(0).name);
    assertEquals("Clone2", model.vars.get(1).name);
    assertEquals("HashCode2", model.vars.get(2).name);
  }

  @Test
  @DisplayName("the client reads the environment through System, because a group named Environment shadows it")
  void theClientNamesSystemEnvironmentWhenAGroupIsNamedEnvironment(@TempDir Path dir)
      throws IOException {
        final Path spec =
                Files.writeString(
                        dir.resolve("spec.yaml"),
                        """
        openapi: 3.0.3
        info:
          title: Environment Api
          version: 1.0.0
        paths:
          /things:
            get:
              tags: [Environment]
              operationId: listThings
              responses:
                '200':
                  description: ok
        """,
                        StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("csharp-plus", Map.of("skipFormatter", "true", "packageName", "EnvironmentApi"), out, spec.toString());
    final String client =
        Files.readString(out.resolve("src/EnvironmentApi/Client.cs"), StandardCharsets.UTF_8);
    assertTrue(
        client.contains("global::System.Environment.GetEnvironmentVariable(variable)"), client);
  }

  @Test
  @DisplayName("a path parameter is substituted by its wire name, which need not be the C# name")
  void aPathParameterIsSubstitutedByItsWireName(@TempDir Path dir) throws IOException {
        final Path spec =
                Files.writeString(
                        dir.resolve("spec.yaml"),
                        """
        openapi: 3.0.3
        info:
          title: Probe
          version: 1.0.0
        paths:
          /things/{thing_id}:
            get:
              operationId: getThing
              parameters:
                - name: thing_id
                  in: path
                  required: true
                  style: matrix
                  schema:
                    type: string
              responses:
                '200':
                  description: ok
        """,
                        StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("csharp-plus", Map.of("skipFormatter", "true"), out, spec.toString());
    final String api;
    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      api = Files.readString(
          files.filter(f -> f.endsWith("DefaultApi.cs")).findFirst().orElseThrow(), StandardCharsets.UTF_8);
    }
    assertTrue(api.contains("\"{\" + \"thing_id\" + \"}\""), api);
    assertTrue(api.contains("SerializeStyled(\"thing_id\", thingId, \"path\""), api);
  }

  @Test
  @DisplayName("a string default holding a tab and a newline is written with their escapes")
  void aStringDefaultWithControlCharactersIsEscaped() {
    final io.swagger.v3.oas.models.media.StringSchema text =
        new io.swagger.v3.oas.models.media.StringSchema();
    text.setDefault("a\tb\nc");
    assertEquals("\"a\\tb\\nc\"", new BetterCSharpCodegen().toDefaultValue(text));
  }

  @Test
  @DisplayName("a uri default is a System.Uri, and a null default is the null literal")
  void aUriDefaultIsAUriAndANullDefaultIsNull() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    final io.swagger.v3.oas.models.media.StringSchema uri =
        new io.swagger.v3.oas.models.media.StringSchema();
    uri.setFormat("uri");
    uri.setDefault("https://example.com/logo.png");
    assertEquals(
        "new global::System.Uri(\"https://example.com/logo.png\")", codegen.toDefaultValue(uri));
    final io.swagger.v3.oas.models.media.Schema<Object> nullable =
        new io.swagger.v3.oas.models.media.Schema<>();
    nullable.setType("string");
    nullable.setFormat("uri");
    nullable.setDefault(com.fasterxml.jackson.databind.node.NullNode.getInstance());
    assertEquals("null", codegen.toDefaultValue(nullable));
  }

  @Test
  @DisplayName("a reference to a string enum takes the enum's own default as its raw wire value")
  void aReferenceToAStringEnumTakesTheEnumDefault() {
    final io.swagger.v3.oas.models.media.StringSchema tier =
        new io.swagger.v3.oas.models.media.StringSchema();
    tier.setEnum(List.of("auto", "flex"));
    tier.setDefault("auto");
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Tier", tier)));
    final io.swagger.v3.oas.models.media.Schema<Object> ref =
        new io.swagger.v3.oas.models.media.Schema<>();
    ref.set$ref("#/components/schemas/Tier");
    assertEquals("auto", codegen.toDefaultValue(ref));
  }

    @org.junit.jupiter.api.Test
    void onlyAParameterPrintedAsAReferenceTypeIsNullGuarded() {
        final org.openapitools.codegen.CodegenParameter duration = new org.openapitools.codegen.CodegenParameter();
        duration.dataType = "System.TimeSpan";
        final org.openapitools.codegen.CodegenParameter text = new org.openapitools.codegen.CodegenParameter();
        text.dataType = "string";
        final org.openapitools.codegen.CodegenParameter tuple = new org.openapitools.codegen.CodegenParameter();
        tuple.dataType = "(string, long)";
        BetterCSharpCodegen.decideNullGuard(tuple);
        org.junit.jupiter.api.Assertions.assertEquals(false, tuple.vendorExtensions.get("guardsNull"));
        BetterCSharpCodegen.decideNullGuard(duration);
        BetterCSharpCodegen.decideNullGuard(text);
        org.junit.jupiter.api.Assertions.assertEquals(false, duration.vendorExtensions.get("guardsNull"));
        org.junit.jupiter.api.Assertions.assertEquals(true, text.vendorExtensions.get("guardsNull"));
    }

  @Test
  void anInlineEnumArrayDefaultNamesTheEnumThroughItsOwner(@TempDir final Path tmp)
      throws IOException {
    final String text = ProbeGenerator.generateInlineEnumDefault("csharp-plus", tmp);

    assertThat(text)
        .contains(".Models.SubmitTicket.ReplyChannelsEnum.Audio]")
        .doesNotContain(".Models.ReplyChannelsEnum.");
  }

  @Test
  void aVariantOfAnAnyOfDoesNotInheritTheUnionRecord(@TempDir final Path tmp) throws IOException {
    final String text =
        ProbeGenerator.generateText("csharp-plus", ProbeGenerator.ANY_OF_DISCRIMINATOR_SPEC, tmp);

    assertThat(text)
        .contains("public record JournalEntry")
        .contains("public record TextEntry")
        .doesNotContain(": JournalEntry");
  }

  private static BetterCSharpCodegen.OperationText operationText(
      final boolean pagedByUrl, final boolean optionsRequired) {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    op.operationId = "ListThings";
    op.returnType = "ThingPage";
    final Map<String, Object> deco = new HashMap<>();
    deco.put("signatureArgs", new ArrayList<>(List.of(
        argument("path", "string", "id", false),
        argument("body", "Thing", "thing", true),
        argument("options", "ListThingsOptions", "options", !optionsRequired))));
    deco.put("cancellationLeadComma", true);
    deco.put("optionsParamRequired", optionsRequired);
    deco.put("pagination", Map.of("isUrlPaged", pagedByUrl, "hasHasMore", true,
        "hasMorePropertyName", "HasMore", "nextUrlPropertyName", "Next", "nextUrlIsUri", pagedByUrl));
    op.vendorExtensions.put("op", deco);
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));
    return new BetterCSharpCodegen.OperationText(op);
  }

  private static Map<String, Object> argument(
      final String kind, final String type, final String name, final boolean optional) {
    final Map<String, Object> argument = new HashMap<>();
    argument.put("isBody", "body".equals(kind));
    argument.put("isOptions", "options".equals(kind));
    argument.put("dataType", type);
    argument.put("paramName", name);
    argument.put("nullable", optional);
    return argument;
  }

  private static Map<String, Object> row(final String separator, final String type,
      final String name, final boolean nullable, final boolean defaulted) {
    return Map.of("separator", separator, "type", type, "name", name,
        "nullMark", nullable ? "?" : "",
        "defaultText", defaulted ? " = null" : "");
  }

  private static Map<String, Object> forward(
      final String separator, final String name, final boolean options) {
    return Map.of("separator", separator, "name", name,
        "text", options ? "pageOptions.WithCursor(pageCursor, firstPage)" : name);
  }

  @Test
  @DisplayName("the pagination predicates and suffixes of an operation print what its pages say, or nothing")
  void operationPageTexts() {
    final BetterCSharpCodegen.OperationText cursor = operationText(false, false);
    final BetterCSharpCodegen.OperationText url = operationText(true, false);

    assertEquals(" or when its has_more flag is false", cursor.listEndText());
    assertEquals("page => page.HasMore != false", cursor.hasMoreArgument());
    assertEquals("", cursor.nextUrlSuffix());
    assertEquals("?.ToString()", url.nextUrlSuffix());
  }

  @Test
  @DisplayName("a list whose pages do not say whether more follow prints no has_more clause or predicate")
  void operationCountedPageTexts() {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    op.operationId = "CountThings";
    final Map<String, Object> deco = new HashMap<>();
    deco.put("pagination", Map.of("isUrlPaged", false, "hasHasMore", false,
        "hasMorePropertyName", "HasMore"));
    final BetterCSharpCodegen.OperationText counted = operationTextWith(op, deco);

    assertEquals("", counted.listEndText());
    assertEquals("null", counted.hasMoreArgument());
    assertEquals("", counted.cancellationLead());
  }

  @Test
  @DisplayName("the arguments of an operation are declared, forwarded and paged as rows")
  void operationSignatureText() {
    final BetterCSharpCodegen.OperationText text = operationText(false, false);

    assertEquals(List.of(row("", "string", "id", false, false),
        row(", ", "Thing", "thing", true, true),
        row(", ", "ListThingsOptions", "options", true, true)), text.arguments());
    assertEquals(List.of(row("", "string", "id", false, false),
        row(", ", "Thing", "thing", true, false),
        row(", ", "ListThingsOptions", "options", true, true)), text.paginatorArguments());
    assertEquals(List.of(row("", "string", "id", false, false),
        row("", "Thing", "thing", true, false),
        row("", "ListThingsOptions", "options", true, false)), text.pageArguments());
    assertEquals(List.of(forward("", "id", false), forward(", ", "thing", false),
        forward(", ", "options", true)), text.forwardedArguments());
    assertEquals(List.of("ThingPage"), text.opt().getOrDefault("taskResults", java.util.List.of()));
  }

  private static BetterCSharpCodegen.OperationText streamingText(final Map<String, Object> flags) {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    op.operationId = "Pull";
    op.returnType = "Thing";
    final Map<String, Object> deco = new HashMap<>(flags);
    deco.put("streamItem", "Thing");
    deco.put("httpInfoName", "PullWithHttpInfoAsync");
    deco.put("asRequestName", "PullAsRequestAsync");
    deco.put("streamingResponseName", "PullWithStreamingResponseAsync");
    return operationTextWith(op, deco);
  }

  @Test
  @DisplayName("a task carries the returned type in brackets, and none when nothing is returned")
  void taskArgumentsCarryTheReturnedType() {
    final org.openapitools.codegen.CodegenOperation none =
        new org.openapitools.codegen.CodegenOperation();
    none.operationId = "Ping";

    assertEquals("<ThingPage>", operationText(false, false).taskArguments());
    assertEquals("", operationTextWith(none, new HashMap<>()).taskArguments());
  }

  @Test
  @DisplayName("a summary names the kind of stream its method reads, or nothing")
  void aSummaryNamesItsStreamKind() {
    assertEquals("", streamingText(Map.of()).streamKindText());
    assertEquals("server-sent events", streamingText(Map.of("streamsSse", true)).streamKindText());
    assertEquals("JSON Lines items", streamingText(Map.of("streamsJsonLines", true)).streamKindText());
    assertEquals("server-sent eventsJSON Lines items",
        streamingText(Map.of("streamsSse", true, "streamsJsonLines", true)).streamKindText());
  }

  @Test
  @DisplayName("a stream-only method is named, typed and documented as the open stream")
  void aStreamOnlyMethodIsNamedAsTheStream() {
    final BetterCSharpCodegen.OperationText stream = streamingText(Map.of("streamOnly", true));

    assertEquals("Thing", stream.plainReturnType());
    assertEquals("PullStreamAsync", stream.plainMethodName());
    assertEquals("StreamOptions? streamOptions = null, ", stream.streamOptionsParam());
    org.junit.jupiter.api.Assertions.assertFalse(String.valueOf(stream.plainSummaryTexts()).contains("status code"));
    assertEquals("The open stream; dispose it (<c>await using</c>) when you stop early.",
        stream.returnsDoc());
  }

  @Test
  @DisplayName("a method that returns the result is named with HTTP info and documents the envelope")
  void aResultMethodIsNamedWithHttpInfo() {
    final BetterCSharpCodegen.OperationText result = streamingText(Map.of());

    assertTrue(result.plainReturnType().startsWith("ApiResult<"));
    assertEquals("PullWithHttpInfoAsync", result.plainMethodName());
    assertEquals("", result.streamOptionsParam());
    assertEquals(1, result.plainSummaryTexts().size());
    assertEquals("ApiResult containing the response data, status code, raw body, and headers.",
        result.returnsDoc());
  }

  @Test
  @DisplayName("the methods of an operation are named from its decided names and the Async suffix")
  void theMethodsOfAnOperationAreNamedFromItsDecidedNames() {
    final BetterCSharpCodegen.OperationText text = streamingText(Map.of());
    final org.openapitools.codegen.CodegenOperation escaped = new org.openapitools.codegen.CodegenOperation();
    escaped.operationId = "_Finally";
    assertEquals("_FinallyStreamAsync", operationTextWith(escaped, new HashMap<>()).streamAsyncName());
    assertEquals("_FinallyPagesAsync", operationTextWith(escaped, new HashMap<>()).pagesAsyncName());

    assertEquals("PullAsync", text.asyncName());
    assertEquals("PullStreamAsync", text.streamAsyncName());
    assertEquals("PullPagesAsync", text.pagesAsyncName());
    assertEquals("PullWithHttpInfoAsync", text.httpInfoName());
  }

  @Test
  @DisplayName("a binary stream is invoked as a stream")
  void aBinaryStreamIsInvokedAsAStream() {
    assertEquals("InvokeForStreamAsync(",
        streamingText(Map.of("streamsBinary", true)).invokeHead());
  }

  @Test
  @DisplayName("server-sent events are invoked with the item they decode to")
  void serverSentEventsAreInvokedWithTheirItem() {
    assertEquals("InvokeForSseAsync<Thing>(",
        streamingText(Map.of("streamsSse", true)).invokeHead());
  }

  @Test
  @DisplayName("JSON Lines are invoked with the item they decode to")
  void jsonLinesAreInvokedWithTheirItem() {
    assertEquals("InvokeForJsonLinesAsync<Thing>(",
        streamingText(Map.of("streamsJsonLines", true)).invokeHead());
  }

  @Test
  @DisplayName("an operation that does not stream is invoked for its result envelope")
  void aResultOperationIsInvokedForItsEnvelope() {
    final String head = streamingText(Map.of()).invokeHead();

    assertTrue(head.startsWith("InvokeForResultAsync<") && head.endsWith(">("), head);
  }

  @Test
  @DisplayName("a deprecated parameter marks its documentation, and a live one does not")
  void aDeprecatedParameterMarksItsDocumentation() {
    final CodegenParameter deprecated = new CodegenParameter();
    deprecated.isDeprecated = true;
    final CodegenParameter live = new CodegenParameter();

    assertEquals(" (optional) (deprecated)", new BetterCSharpCodegen.ParameterText(deprecated).deprecatedSuffix());
    assertEquals(" (optional)", new BetterCSharpCodegen.ParameterText(live).deprecatedSuffix());
  }

  @Test
  @DisplayName("the content type and the separator before the cancellation token are decided per operation")
  void theParametersAroundTheCancellationTokenAreDecided() {
    final Map<String, Object> chosen = new HashMap<>();
    chosen.put("hasMultipleConsumes", true);
    chosen.put("cancellationLeadComma", true);
    final BetterCSharpCodegen.OperationText withType = operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), chosen);
    final BetterCSharpCodegen.OperationText withoutType = operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), new HashMap<>());

    assertEquals(", string? requestContentType = null", withType.contentTypeParam());
    assertEquals(", requestContentType", withType.contentTypeArg());
    assertEquals(", ", withType.cancellationLead());
    assertEquals("", withoutType.contentTypeParam());
    assertEquals("", withoutType.contentTypeArg());
    assertEquals("", withoutType.cancellationLead());
  }

  private static BetterCSharpCodegen.OperationText operationTextWith(
      final org.openapitools.codegen.CodegenOperation op, final Map<String, Object> deco) {
    op.vendorExtensions.put("op", deco);
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));
    return new BetterCSharpCodegen.OperationText(op);
  }

  @Test
  @DisplayName("an operation takes exactly one of the four credential arguments")
  void operationCredentialText() {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> deco = new HashMap<>();
    assertEquals(true, operationTextWith(op, deco).nullAuths());
    deco.put("securityNone", true);
    assertEquals(true, operationTextWith(op, deco).anonymousAuths());
    assertEquals(false, operationTextWith(op, deco).nullAuths());

    deco.put("hasSecuritySchemes", true);
    deco.put("securitySchemeOrder", List.of(Map.of("schemeId", "key")));
    assertEquals(List.of("\"key\""), operationTextWith(op, deco).schemeAuths());
    assertEquals(List.of(), operationTextWith(op, deco).requirementAuths());
    deco.put("hasAllOfGroup", true);
    deco.put("securityAlternatives", List.of(
        Map.of("schemeIds", List.of(Map.of("schemeId", "key"), Map.of("schemeId", "app"))),
        Map.of("schemeIds", List.of(Map.of("schemeId", "token")))));
    assertEquals(List.of(), operationTextWith(op, deco).schemeAuths());
    assertEquals(List.of(Map.of("alternatives", List.of(
        Map.of("separator", "", "ids", "\"key\", \"app\""),
        Map.of("separator", ", ", "ids", "\"token\"")))),
        operationTextWith(op, deco).requirementAuths());
  }

  @Test
  @DisplayName("a response with several success schemas decodes by status and then by trial")
  void operationStatusDecoderText() {
    final Map<String, Object> deco = new HashMap<>();
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    assertEquals(List.of(), operationTextWith(op, deco).statusDecoders());
    deco.put("hasMultiple2xx", true);
    deco.put("successUnionType", "MadeOrQueued");
    deco.put("successResponses", List.of(
        Map.of("statusCode", "201", "returnType", "Made"),
        Map.of("isRange", true, "isLast", true, "returnType", "Queued")));
    assertEquals(List.of(Map.of("union", "MadeOrQueued",
        "branches", List.of(
            Map.of("type", "Made", "condition", "status == 201"),
            Map.of("type", "Queued", "condition", "status is >= 200 and < 300")),
        "fallbacks", List.of(
            Map.of("type", "Made", "tries", List.of(true), "lastFallbacks", List.of()),
            Map.of("type", "Queued", "tries", List.of(), "lastFallbacks", List.of(true))))),
        operationTextWith(op, deco).statusDecoders());
  }

  @Test
  @DisplayName("the body argument is the form body, the body as it is, the ordered parts, or null")
  void bodyArgumentIsDecidedPerOperation() {
    final org.openapitools.codegen.CodegenOperation none =
        new org.openapitools.codegen.CodegenOperation();
    final org.openapitools.codegen.CodegenOperation body =
        new org.openapitools.codegen.CodegenOperation();
    body.bodyParam = new CodegenParameter();
    body.bodyParam.paramName = "thing";
    final org.openapitools.codegen.CodegenOperation form =
        new org.openapitools.codegen.CodegenOperation();
    form.formParams.add(new CodegenParameter());

    assertEquals("null", operationTextWith(none, new HashMap<>()).bodyArgument());
    assertEquals("thing", operationTextWith(body, new HashMap<>()).bodyArgument());
    assertEquals("formBody", operationTextWith(form, new HashMap<>()).bodyArgument());
  }

  @Test
  @DisplayName("the accept argument names the accept list, then an empty array when none is declared")
  void acceptsArgumentIsDecidedPerOperation() {
    final org.openapitools.codegen.CodegenOperation declared =
        new org.openapitools.codegen.CodegenOperation();
    declared.produces = List.of(Map.of("mediaType", "application/json"));
    final org.openapitools.codegen.CodegenOperation none =
        new org.openapitools.codegen.CodegenOperation();
    none.produces = List.of();
    final Map<String, Object> deco = new HashMap<>();
    deco.put("helperName", "Pets");

    assertEquals("PetsAccepts", operationTextWith(declared, deco).acceptsArgument());
    assertEquals("[]", operationTextWith(none, deco).acceptsArgument());
  }

  @Test
  @DisplayName("the content type argument is the chosen one, or the one the operation fixes")
  void contentTypeArgumentIsDecidedPerOperation() {
    final Map<String, Object> chosen = new HashMap<>();
    chosen.put("hasMultipleConsumes", true);
    final Map<String, Object> fixed = new HashMap<>();
    fixed.put("effectiveConsumes", "application/json");

    assertEquals("effectiveRequestContentType", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), chosen).contentTypeArgument());
    assertEquals("\"application/json\"", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), fixed).contentTypeArgument());
  }

  @Test
  @DisplayName("the credential argument names the scheme, the alternatives, the scopes, or none, and the raw body flag")
  void authArgumentIsDecidedPerOperation() {
    final org.openapitools.codegen.CodegenOperation scheme =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> plain = new HashMap<>();
    plain.put("hasSecuritySchemes", true);
    plain.put("securitySchemeOrder", List.of(Map.of("schemeId", "key")));
    final Map<String, Object> scoped = new HashMap<>(plain);
    scoped.put("scopedCalls", List.of(Map.of("schemes", List.of(Map.of(
        "schemeLiteral", "key",
        "scopes", List.of(Map.of("literal", "read", "separator", "")),
        "separator", "")))));
    final org.openapitools.codegen.CodegenOperation combined =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> alternatives = new HashMap<>();
    alternatives.put("hasSecuritySchemes", true);
    alternatives.put("hasAllOfGroup", true);
    alternatives.put("securityAlternatives", List.of(
        Map.of("schemeIds", List.of(Map.of("schemeId", "key"), Map.of("schemeId", "app"))),
        Map.of("schemeIds", List.of(Map.of("schemeId", "token")))));
    final org.openapitools.codegen.CodegenOperation raw =
        new org.openapitools.codegen.CodegenOperation();
    raw.bodyParam = new CodegenParameter();
    raw.bodyParam.isBinary = true;
    final Map<String, Object> anonymous = new HashMap<>();
    anonymous.put("securityNone", true);

    assertEquals("null", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), new HashMap<>()).authArgument());
    assertEquals("NoAuth.Instance", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), anonymous).authArgument());
    assertEquals("ResolveSchemeAuth(\"key\")", operationTextWith(scheme, plain).authArgument());
    assertEquals("ResolveSchemeAuth(new Dictionary<string, string[]> { [\"key\"] = [\"read\"] }, \"key\")",
        operationTextWith(scheme, scoped).authArgument());
    assertEquals("ResolveRequirementAuth(new List<string> { \"key\", \"app\" }, new List<string> { \"token\" })",
        operationTextWith(combined, alternatives).authArgument());
    assertEquals("null", operationTextWith(raw, new HashMap<>()).authArgument());
    assertEquals(List.of("RawBody = true,"), operationTextWith(raw, new HashMap<>()).rawBodyArguments());
    assertEquals(List.of(), operationTextWith(scheme, new HashMap<>()).rawBodyArguments());
  }

  @Test
  @DisplayName("a method sends the call its private method describes, at the URL of the page when the list follows URLs")
  void theSentCallIsTheDescribedOne() {
    final BetterCSharpCodegen.OperationText plain = operationText(false, false);
    assertEquals("string id, Thing? thing, ListThingsOptions? options", plain.callParameters());

    final Map<String, Object> urlPaged = new HashMap<>();
    urlPaged.put("helperName", "PullFeed");
    urlPaged.put("hasMultipleConsumes", true);
    assertEquals("PullFeedCall", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), urlPaged).callMethodName());
    assertEquals("PullFeedCall(, requestContentType)", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), urlPaged).sentCall());
    urlPaged.put("pagination", Map.of("isUrlPaged", true));
    urlPaged.remove("hasMultipleConsumes");
    assertEquals("FollowPage(PullFeedCall(), pageUrl)", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), urlPaged).sentCall());
  }

  @Test
  @DisplayName("a built request takes the stream settings of a stream method, and no other has any")
  void aBuiltRequestTakesTheStreamSettings() {
    assertEquals("streamOptions", streamingText(Map.of("streamOnly", true)).builtStreamOptions());
    assertEquals("null", streamingText(Map.of()).builtStreamOptions());
  }

  @Test
  @DisplayName("the retry count is the one of the options, or 0 when the document turns retries off")
  void maxRetriesValueIsDecidedPerOperation() {
    final org.openapitools.codegen.CodegenOperation once = new org.openapitools.codegen.CodegenOperation();
    assertEquals("options?.MaxRetries", operationTextWith(once, new HashMap<>()).maxRetriesValue());
    once.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
    assertEquals("0", operationTextWith(once, new HashMap<>()).maxRetriesValue());
  }

  @Test
  @DisplayName("a stream adds its terminator, text flag, stream options and record separation, in call order")
  void streamArgumentsAreDecidedPerOperation() {
    final org.openapitools.codegen.CodegenOperation sse =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> sseDeco = new HashMap<>();
    sseDeco.put("streamsSse", true);
    sse.vendorExtensions.put("op", sseDeco);
    sse.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(sse, sseDeco::get));

    assertEquals(List.of(), operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), new HashMap<>()).streamArguments());
    assertEquals(List.of("terminator: \"done\""),
        new BetterCSharpCodegen.OperationText(sse, "done").streamArguments());
    assertEquals(List.of("text: true", "streamOptions: streamOptions"),
        streamingText(Map.of("streamOnly", true)).streamArguments());
    assertEquals(List.of("streamOptions: streamOptions", "recordSeparated: true"),
        streamingText(Map.of("streamOnly", true, "streamTyped", true,
            "streamRecordSeparated", true)).streamArguments());
  }

  @Test
  @DisplayName("an error response is documented by its schema class, or by its status class")
  void operationErrorDocs() {
    final Map<String, Object> deco = new HashMap<>();
    deco.put("errorResponses", List.of(
        Map.of("hasSchema", true, "schemaClassName", "ProblemNotFound", "status", "404",
            "schemaName", "Problem"),
        Map.of("statusClassName", "ServerException", "status", "5XX")));
    assertEquals(List.of(
        Map.of("cref", "ProblemNotFound", "status", "404", "schemas", List.of("Problem")),
        Map.of("cref", "ServerException", "status", "5XX", "schemas", List.of())),
        operationTextWith(new org.openapitools.codegen.CodegenOperation(), deco).errorDocs());
  }

  @Test
  @DisplayName("the accept, content-type and body arguments follow what the operation declares")
  void operationDispatchArguments() {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> deco = new HashMap<>();
    deco.put("effectiveConsumes", "application/json");
    BetterCSharpCodegen.OperationText text = operationTextWith(op, deco);
    assertEquals(true, text.noAccepts());
    assertEquals(List.of(), text.opt().getOrDefault("acceptLists", java.util.List.of()));
    assertEquals(List.of(), text.mediaRangeLists());
    assertEquals(true, text.noBodies());
    assertEquals(false, text.rawBodies());
    assertEquals(List.of("application/json"), text.fixedContentTypes());

    op.produces = List.of(Map.of("mediaType", "application/json"), Map.of("mediaType", "text/csv"));
    op.bodyParam = new CodegenParameter();
    op.bodyParam.paramName = "upload";
    op.bodyParam.isBinary = true;
    deco.put("hasMediaRangeConsumes", true);
    deco.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/"), Map.of("prefix", "audio/")));
    text = operationTextWith(op, deco);
    assertEquals(false, text.noAccepts());
    assertEquals(List.of("\"application/json\", \"text/csv\""), text.opt().getOrDefault("acceptLists", java.util.List.of()));
    assertEquals(List.of("\"image/\", \"audio/\""), text.mediaRangeLists());
    assertEquals(List.of("upload"), text.bodyNames());
    assertEquals(true, text.rawBodies());
  }

  @Test
  @DisplayName("a record declares its bases, constructors and properties by what was decided about it")
  void modelDeclarationText(@TempDir final Path tmp) throws IOException {
        final String text =
                ProbeGenerator.generateText(
                        "csharp-plus",
                        """
                                                                   openapi: 3.0.3
                                                                   info: {title: Probe, version: 1.0.0}
                                                                   paths: {}
                                                                   components:
                                                                     schemas:
                                                                       Animal:
                                                                         type: object
                                                                         required: [kind]
                                                                         discriminator: {propertyName: kind}
                                                                         properties:
                                                                           kind: {type: string}
                                                                       Cat:
                                                                         allOf:
                                                                           - $ref: '#/components/schemas/Animal'
                                                                           - type: object
                                                                             properties:
                                                                               lives: {type: integer}
                                                                       Note:
                                                                         type: object
                                                                         required: [maybe]
                                                                         properties:
                                                                           maybe: {type: string, nullable: true}
                                                                           size: {type: integer, default: 3}
                                                                       Either:
                                                                         oneOf:
                                                                           - type: string
                                                                           - type: integer
                                                                   """,
                        tmp);

    assertThat(text)
        .contains("public abstract record Animal : global::System.Text.Json.Serialization.IJsonOnDeserialized")
        .contains("public record Cat : Animal")
        .contains("    [JsonRequired]\n    [JsonIgnore(Condition = JsonIgnoreCondition.Never)]\n    [JsonPropertyName(\"maybe\")]")
        .contains("Size { get; init; }")
        .contains("value as this union.")
        .contains("return new Either(value);");
  }

  private static BetterCSharpCodegen.OperationText deprecatedText() {
    final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
    op.operationId = "Old";
    op.isDeprecated = true;
    final Map<String, Object> deco = new HashMap<>();
    op.vendorExtensions.put("op", deco);
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));
    return new BetterCSharpCodegen.OperationText(op);
  }

  @Test
  @DisplayName("the lines of an operation's declaration are written only for the operations that have them")
  void operationDeclarationLines() {
    final BetterCSharpCodegen.OperationText plain = operationText(false, false);
    assertEquals(List.of(), plain.deprecationLines());
    assertEquals(List.of("[Obsolete(\"This operation is deprecated.\")]"), deprecatedText().deprecationLines());
    assertEquals(List.of(), plain.responseRemarksOpenLines());
    assertEquals(List.of(), plain.responseRemarksCloseLines());
    assertEquals(List.of(), plain.scopeNoteLines());
    assertEquals(List.of(), plain.serverSelectorDocLines());
    assertEquals(List.of(), plain.exampleMarkerLines());
    assertEquals(List.of(), plain.extensionMarkerLines());
    assertEquals(List.of(), plain.fieldOptionsDocLines());
    assertEquals(List.of("/// <param name=\"options\">The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision."
        + "</param>"), plain.settingsOptionsDocLines());
    assertEquals(List.of("/// <param name=\"options\">The per-call timeout, retry count, headers, raw query, raw body, omitted headers and retry decision,"
        + " sent with every page, and the request URL of the first page.</param>"), plain.optionsArgumentLines());
    assertEquals(List.of(), plain.optionNullGuardLines());
    assertEquals(List.of("ArgumentNullException.ThrowIfNull(options);"),
        operationText(false, true).optionNullGuardLines());
    assertEquals(List.of(), plain.bodyParamList());
    assertEquals(1, plain.typedResultLines().size() + plain.untypedResultLines().size());
    assertEquals(!plain.untypedResultLines().isEmpty(), plain.voidCall());
    assertEquals(plain.typedResultLines().size(), plain.returnsLines().size());
    assertEquals(List.of("if (System.Array.IndexOf(declaredContentTypes, requestContentType) < 0)"),
        plain.exactContentTypeLines());
    assertEquals(true, plain.decodedBodyCall());
    assertEquals(true, plain.bufferedCall());
  }

  @Test
  @DisplayName("a stream only operation is named, invoked and documented as a stream")
  void streamOnlyDeclarationLines() {
    final BetterCSharpCodegen.OperationText stream = streamingText(Map.of("streamOnly", true));
    assertEquals(false, stream.bufferedCall());
    assertEquals(List.of("/// <param name=\"streamOptions\">The stream settings (idle timeout, reconnects, last event id,"
        + " size limit), or null for the defaults.</param>"), stream.streamOptionsDocLines());
    assertEquals(List.of(stream.streamAsyncName(), "PullAsRequestAsync"), stream.listedMethodNames());
    assertEquals(List.of(), streamingText(Map.of()).streamOptionsDocLines());
    assertEquals(List.of("PullAsync", "PullWithHttpInfoAsync", "PullAsRequestAsync"),
        streamingText(Map.of()).listedMethodNames());
    assertEquals(
        List.of("PullAsync", "PullWithHttpInfoAsync", "PullAsRequestAsync", "PullWithStreamingResponseAsync"),
        streamingText(Map.of("hasStreamingResponse", true)).listedMethodNames());
  }

  @Test
  @DisplayName("the pagination text of an operation follows how the list is paged")
  void operationPaginationText() {
    final BetterCSharpCodegen.OperationText cursor = operationText(false, false);
    final BetterCSharpCodegen.OperationText url = operationText(true, false);

    assertEquals(List.of("ListThingsOptions pageOptions = options ?? new ListThingsOptions();"),
        cursor.cursorPageOptionLines());
    assertEquals("ListThingsOptions", cursor.optionsType());
    assertEquals(List.of(), url.cursorPageOptionLines());
    assertEquals(List.of("ListThingsOptions pageOptions = options;"),
        operationText(false, true).cursorPageOptionLines());
    assertEquals(true, cursor.hasMoreFlags());
    assertEquals(false, cursor.uriNextUrls());
    assertEquals(true, url.uriNextUrls());
    assertEquals(true, url.urlPagedMethods());
    assertEquals(false, url.plainMethods());
    assertEquals(true, cursor.plainMethods());
  }

  @Test
  @DisplayName("a form field is written plain, reserved or as an encoded part")
  void formFieldText() {
    final Map<String, Object> none = new HashMap<>();
    final BetterCSharpCodegen.ParameterText plain = formField(none);
    assertEquals("options.Note", plain.formValue());
    assertEquals(List.of(), plain.partTails());
    assertEquals("", plain.partOpen());

    final BetterCSharpCodegen.ParameterText reserved = formField(Map.of("allowReserved", true));
    assertEquals("new ValueSerializer.AllowReservedValue(options.Note)", reserved.formValue());
    assertEquals("true", reserved.formReservedLiteral());
    assertEquals("", reserved.partOpen());

    final BetterCSharpCodegen.ParameterText part = formField(Map.of(
        "partEncoded", true,
        "partContentType", "text/csv",
        "partHeaders", List.of(Map.of("name", "X-Part", "value", "a\"b"))));
    assertEquals(
        List.of(Map.of("contentType", "\"text/csv\"",
            "headersExpression", "[new(\"X-Part\", \"a\\\"b\")]",
            "nestedLiteral", "null")),
        part.partTails());
    assertEquals("new ValueSerializer.EncodedPart(", part.partOpen());
  }

  @Test
  @DisplayName("a styled form field is written through the value serializer")
  void styledFormFieldText() {
    final BetterCSharpCodegen.ParameterText styled = formField(Map.of(
        "formStyled", true, "wireLiteral", "note"));
    assertEquals(
        "ValueSerializer.MaybeAllowReserved(ValueSerializer.SerializeStyled(\"note\", options.Note, \"query\", "
            + "\"string\", null, \"form\", false), false)!",
        styled.formValue());
  }

  private static BetterCSharpCodegen.ParameterText formField(final Map<String, Object> extensions) {
    final CodegenParameter field = new CodegenParameter();
    field.isFormParam = true;
    field.paramName = "note";
    field.baseName = "note";
    field.dataType = "string";
    field.vendorExtensions.putAll(extensions);
    field.vendorExtensions.put("pascalName", "Note");
    field.vendorExtensions.put("param", new HashMap<String, Object>());
    field.style = "form";
    field.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(
            field, "string", "Note", false));
    return new BetterCSharpCodegen.ParameterText(field);
  }

  @Test
  @DisplayName("a record prints the decode guard, equality, hash and string form of each property")
  void modelPropertyText(@TempDir final Path tmp) throws IOException {
        final String text =
                ProbeGenerator.generateText(
                        "csharp-plus",
                        """
                                                                   openapi: 3.0.3
                                                                   info: {title: Probe, version: 1.0.0}
                                                                   paths: {}
                                                                   components:
                                                                     schemas:
                                                                       Login:
                                                                         type: object
                                                                         required: [name, secret]
                                                                         properties:
                                                                           name: {type: string}
                                                                           secret: {type: string, format: password}
                                                                           tags: {type: array, items: {type: string}}
                                                                   """,
                        tmp);

    assertThat(text)
        .contains("public record Login : global::System.Text.Json.Serialization.IJsonOnDeserialized")
        .contains(".DecodePath.Refuse(\"name\", \"Required property 'name' on Login was null\");")
        .contains("EqualityComparer<string>.Default.Equals(this.Name, other.Name)")
        .contains("ObjectSerializer.StructuralEquals(this.Tags, other.Tags)")
        .contains("    public required string Name\n    {\n        get => _name;")
        .contains("    [JsonPropertyName(\"tags\")]\n    public ")
        .contains("hash.Add(this.Name);")
        .contains("ObjectSerializer.StructuralHashCode(this.Tags));")
        .contains("sb.Append(\"Name=\").Append(")
        .contains("sb.Append(\", Secret=\").Append(this.Secret is null ? \"null\" : \"***\");");
  }

  @Test
  @DisplayName("an enum prints the documentation of its schema and a blank line between its members")
  void enumText(@TempDir final Path tmp) throws IOException {
        final String text =
                ProbeGenerator.generateText(
                        "csharp-plus",
                        """
                                                                   openapi: 3.0.3
                                                                   info: {title: Probe, version: 1.0.0}
                                                                   paths: {}
                                                                   components:
                                                                     schemas:
                                                                       Colour:
                                                                         type: string
                                                                         description: red < green
                                                                         enum: [red, green]
                                                                       Size:
                                                                         type: integer
                                                                         enum: [1, 2]
                                                                       Box:
                                                                         type: object
                                                                         properties:
                                                                           lid:
                                                                             type: string
                                                                             enum: [open, shut]
                                                                   """,
                        tmp);

    assertThat(text)
        .contains("/// <![CDATA[red < green]]>")
        .contains("    Red,\n\n    Green,\n}")
        .contains("\"red\" => Colour.Red,")
        .contains(" = 1,\n\n")
        .contains("internal sealed class LidEnumConverter");
  }

  @Test
  @DisplayName("a parameter value is written as JSON content, styled, or styled with reserved characters kept")
  void parameterValueText() {
    final CodegenParameter id = new CodegenParameter();
    id.isPathParam = true;
    id.paramName = "id";
    id.baseName = "id";
    id.dataType = "string";
    id.style = "simple";
    id.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(id, "string", "Id", false));
    final BetterCSharpCodegen.ParameterText text = new BetterCSharpCodegen.ParameterText(id);

    assertEquals(true, text.styledPaths());
    assertEquals(false, text.reservedPaths());
    assertEquals("simple", text.styleText());
    assertEquals("null", text.collectionFormatArgument());
    assertEquals("false", text.allowReservedLiteral());
    id.vendorExtensions.put("allowReserved", true);
    id.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(id, "string", "Id", true));
    assertEquals(true, text.reservedPaths());
    id.vendorExtensions.put("contentJson", true);
    assertEquals(List.of(true), text.when().getOrDefault("jsonContents", java.util.List.of()));
    assertEquals(false, text.styledPaths());
    assertEquals(false, text.styledValues());
  }

  @Test
  @DisplayName("a path value is written as its null guard, JSON or serializer line, only the one it has")
  void pathValueLines() {
    final CodegenParameter id = new CodegenParameter();
    id.isPathParam = true;
    id.paramName = "id";
    id.baseName = "id";
    id.dataType = "string";
    id.style = "simple";
    id.vendorExtensions.put("pathNameExpression", "\"id\"");
    id.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(id, "string", "Id", false));
    final BetterCSharpCodegen.ParameterText text = new BetterCSharpCodegen.ParameterText(id);

    assertEquals(List.of(), text.nullGuardLines());
    assertEquals(List.of(), text.jsonContentLines());
    assertEquals(List.of("(string)ValueSerializer.SerializeStyled(\"id\", id, \"path\", \"string\", null,"
        + " \"simple\", false)!,"), text.styledPathLines());
    id.vendorExtensions.put("guardsNull", true);
    assertEquals(List.of("ArgumentNullException.ThrowIfNull(id, nameof(id));"), text.nullGuardLines());
    id.vendorExtensions.put("contentJson", true);
    assertEquals(List.of("SerializeContentParameter(id, \"path\"),"), text.jsonContentLines());
    assertEquals(List.of(), text.styledPathLines());
  }

  @Test
  @DisplayName("a cookie parameter is written plainly unless it has the cookie style")
  void plainCookieText() {
    final CodegenParameter cookie = new CodegenParameter();
    cookie.isCookieParam = true;
    cookie.paramName = "session";
    cookie.baseName = "session";
    cookie.dataType = "string";
    cookie.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(cookie, "string", "Session", false));
    final BetterCSharpCodegen.ParameterText text = new BetterCSharpCodegen.ParameterText(cookie);

    assertEquals(true, text.plainCookie());
    cookie.vendorExtensions.put("cookieStyle", true);
    cookie.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(cookie, "string", "Session", false));
    assertEquals(false, text.plainCookie());
  }

  @Test
  @DisplayName("only a required Options field is checked")
  void requiredOptionText() {
    final CodegenParameter limit = new CodegenParameter();
    limit.isHeaderParam = true;
    limit.paramName = "limit";
    limit.baseName = "limit";
    limit.dataType = "string";
    limit.vendorExtensions.put("pascalName", "Limit");
    limit.vendorExtensions.put("missingMessage", "Limit is required");
    limit.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(limit, "string", "Limit", false));
    final BetterCSharpCodegen.ParameterText text = new BetterCSharpCodegen.ParameterText(limit);

    assertEquals(List.of(), text.requiredCheck());
    assertEquals(List.of(), text.nullOptionChecks());
    limit.required = true;
    assertEquals(
        List.of("RequireOption(options.Limit, nameof(options) + \".\" + nameof(options.Limit), \"Limit is required\");"),
        text.requiredCheck());
    assertEquals(
        List.of("RequireOption(null, nameof(options) + \".Limit\", \"Limit is required\");"),
        text.nullOptionChecks());
    assertEquals(List.of(), text.when().getOrDefault("emptyTextChecks", java.util.List.of()));
    limit.vendorExtensions.put("guardsEmpty", true);
    assertEquals(List.of(true), text.when().getOrDefault("emptyTextChecks", java.util.List.of()));
    assertEquals(List.of(), text.when().getOrDefault("emptyNullableChecks", java.util.List.of()));
  }

  @Test
  @DisplayName("an event stream passes the configured terminator, or null without one")
  void sseTerminatorText() {
    final org.openapitools.codegen.CodegenOperation op =
        new org.openapitools.codegen.CodegenOperation();
    final Map<String, Object> deco = new HashMap<>(Map.of("streamsSse", true, "streamsAny", true));
    op.vendorExtensions.put("op", deco);
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));

    assertEquals("\"[DONE]\"",
        String.join("", new BetterCSharpCodegen.OperationText(op, "[DONE]").terminators()));
    assertEquals("null",
        String.join("", new BetterCSharpCodegen.OperationText(op, "").terminators()));
  }

  @Test
  @DisplayName("an abstract base that composes no base declares a protected constructor")
  void baseConstructorText(@TempDir final Path tmp) throws IOException {
        final String text =
                ProbeGenerator.generateText(
                        "csharp-plus",
                        """
                                                                   openapi: 3.0.3
                                                                   info: {title: Probe, version: 1.0.0}
                                                                   paths: {}
                                                                   components:
                                                                     schemas:
                                                                       Animal:
                                                                         type: object
                                                                         properties:
                                                                           kind: {type: string}
                                                                         discriminator: {propertyName: kind}
                                                                       Dog:
                                                                         allOf:
                                                                           - $ref: '#/components/schemas/Animal'
                                                                           - type: object
                                                                             properties:
                                                                               bark: {type: string}
                                                                   """,
                        tmp);

    assertThat(text)
        .contains("public abstract record Animal")
        .contains("    protected Animal() { }");
  }

    @Test
    void anOptionRowPrintsItsModifierNullabilityAndCopyValue() {
        final java.util.Map<String, Object> required = new java.util.HashMap<>(java.util.Map.of(
                "required", true, "pascalParamName", "Limit", "isCursor", true));
        BetterCSharpCodegen.completeOptionRow(required);
        org.junit.jupiter.api.Assertions.assertEquals("required ", required.get("csModifier"));
        org.junit.jupiter.api.Assertions.assertEquals("", required.get("csNullableMark"));
        org.junit.jupiter.api.Assertions.assertEquals("cursor", required.get("csCopyValue"));
        final java.util.Map<String, Object> nullable = new java.util.HashMap<>(java.util.Map.of(
                "required", true, "requiredNullable", true, "pascalParamName", "Limit"));
        BetterCSharpCodegen.completeOptionRow(nullable);
        org.junit.jupiter.api.Assertions.assertEquals("?", nullable.get("csNullableMark"));
        org.junit.jupiter.api.Assertions.assertEquals("this.Limit", nullable.get("csCopyValue"));
        final java.util.Map<String, Object> optional = new java.util.HashMap<>(java.util.Map.of("pascalParamName", "Limit"));
        BetterCSharpCodegen.completeOptionRow(optional);
        org.junit.jupiter.api.Assertions.assertEquals("", optional.get("csModifier"));
        org.junit.jupiter.api.Assertions.assertEquals("?", optional.get("csNullableMark"));
    }

    @Test
    void anOptionRowListsItsDocumentation() {
        final java.util.Map<String, Object> row = new java.util.HashMap<>(java.util.Map.of(
                "description", "a < b", "deprecated", true,
                "pluralExamples", java.util.List.of(java.util.Map.of("summary", "one", "value", "1"))));
        BetterCSharpCodegen.completeOptionRow(row);
        org.junit.jupiter.api.Assertions.assertEquals(1, ((java.util.List<?>) java.util.Objects.requireNonNull(row.get("csDescriptions"))).size());
        org.junit.jupiter.api.Assertions.assertEquals(1, ((java.util.List<?>) java.util.Objects.requireNonNull(row.get("csExamples"))).size());
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(true), row.get("csDeprecations"));
        final java.util.Map<String, Object> bare = new java.util.HashMap<>();
        BetterCSharpCodegen.completeOptionRow(bare);
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), bare.get("csDescriptions"));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), bare.get("csExamples"));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), bare.get("csDeprecations"));
    }

    @Test
    void onlyAListWithItemsHasItems() {
        org.junit.jupiter.api.Assertions.assertTrue(BetterCSharpCodegen.hasItems(java.util.List.of("a")));
        org.junit.jupiter.api.Assertions.assertFalse(BetterCSharpCodegen.hasItems(java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertFalse(BetterCSharpCodegen.hasItems(null));
    }

    @Test
    void theDocumentationOfATagIsPrintedOnlyWhenItIsDeclared() {
        final java.util.Map<String, Object> result = new java.util.HashMap<>();
        BetterCSharpCodegen.putTagDocs(java.util.Map.of("tagParent", "Stock",
                "tagExternalDocs", java.util.Map.of("url", "https://example.com", "description", "More")), result);
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), result.get("csTagSummaries"));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                ((java.util.List<?>) java.util.Objects.requireNonNull(result.get("csTagParents"))).size());
        org.junit.jupiter.api.Assertions.assertEquals(1,
                ((java.util.List<?>) java.util.Objects.requireNonNull(result.get("csTagLinks"))).size());
    }

    @Test
    void aServerVariantIsDecidedByItsDescriptionAndVariables() {
        final java.util.Map<String, Object> variable = new java.util.HashMap<>(java.util.Map.of(
                "variableType", "string", "camelName", "region", "hasEnumValues", true,
                "enumValues", java.util.List.of(java.util.Map.of("value", "a\"b"))));
        final java.util.Map<String, Object> variant = new java.util.HashMap<>(java.util.Map.of(
                "hasVariables", true, "url", "https://{region}.example.com",
                "serverVariables", java.util.List.of(variable)));
        BetterCSharpCodegen.completeServerTypes(
                java.util.List.of(java.util.Map.of("variants", java.util.List.of(variant))));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(true), variant.get("csUndescribed"));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), variant.get("csWithoutVariables"));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(java.util.Map.of("separator", "", "type", "string", "name", "region")), variant.get("csParameters"));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(true), variable.get("csEnums"));
        final java.util.Map<?, ?> value = (java.util.Map<?, ?>) ((java.util.List<?>)
                java.util.Objects.requireNonNull(variable.get("enumValues"))).get(0);
        org.junit.jupiter.api.Assertions.assertEquals("a\\\"b", value.get("csLiteral"));
    }

  @org.junit.jupiter.api.Nested
  @SuppressWarnings({"NullAway", "rawtypes"})
  class TemplateViews {

    private final List<Boolean> yes = List.of(true);
    private final List<Boolean> no = List.of();

    private Map<String, io.swagger.v3.oas.models.media.Schema<?>> schemas(Object... kv) {
      final Map<String, io.swagger.v3.oas.models.media.Schema<?>> m = new LinkedHashMap<>();
      for (int i = 0; i < kv.length; i += 2) {
        m.put((String) kv[i], (io.swagger.v3.oas.models.media.Schema<?>) kv[i + 1]);
      }
      return m;
    }

    private io.github.mridang.codegen.generators.model.DecidedModel decide(
        Map<String, io.swagger.v3.oas.models.media.Schema<?>> components, String name) {
      return io.github.mridang.codegen.generators.model.SharedModelGenerator
          .generate(components, CSharpModelDescriptor.DESCRIPTOR)
          .models()
          .get(io.github.mridang.codegen.generators.model.ModelId.of(name));
    }

    private BetterCSharpCodegen.ModelText view(
        io.github.mridang.codegen.generators.model.DecidedModel decided, CodegenModel model) {
      model.vendorExtensions.put("decided", decided);
      return new BetterCSharpCodegen.ModelText(model, text -> text);
    }

    private BetterCSharpCodegen.ModelText base(String name) {
      final io.swagger.v3.oas.models.media.Schema<?> animal = object(schemas("kind", string(null)), "kind");
      animal.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
      final CodegenModel model = new CodegenModel();
      model.classname = name;
      return view(decide(schemas("Animal", animal, "Cat",
          allOf(ref("Animal"), object(schemas("lives", primitive("integer", "int64"))))), name),
          model);
    }

    private BetterCSharpCodegen.PropertyText property(
        io.swagger.v3.oas.models.media.Schema<?> schema, boolean required,
        org.openapitools.codegen.CodegenProperty property) {
      final io.github.mridang.codegen.generators.model.DecidedModel decided = required
          ? decide(schemas("Holder", object(schemas("value", schema), "value")), "Holder")
          : decide(schemas("Holder", object(schemas("value", schema))), "Holder");
      final var field = decided.fields().get(0);
      field.note(field.deprecated(), field.readOnly(), field.writeOnly());
      property.vendorExtensions.put("decided", field);
      final CodegenModel model = new CodegenModel();
      model.classname = "Holder";
      model.vars.add(property);
      return new BetterCSharpCodegen.PropertyText(model, property, "Probe");
    }

    @Test
    void anObjectIsARecordAndNeitherAnEnumNorAUnion() {
      final io.github.mridang.codegen.generators.model.DecidedModel decided =
          decide(schemas("Pet", object(schemas("name", string(null)), "name")), "Pet");
      decided.note(false, decided.fields());
      final BetterCSharpCodegen.ModelText view =
          view(decided, new CodegenModel());
      assertEquals(true, view.undiscriminated());
      assertEquals(false, view.discriminated());
      assertEquals(List.of(), view.parents());
      assertEquals(List.of(Map.of("separator", "", "type", "string", "name", "name")), view.requiredParameters());
      assertEquals(true, view.emptyEqualities());
      assertEquals(yes, view.when().getOrDefault("hasFields", List.of()));
    }

    @Test
    void aRecordWithoutRequiredPropertiesIsPlain() {
      final BetterCSharpCodegen.ModelText view =
          view(decide(schemas("Pet", object(schemas("name", string(null)))), "Pet"), new CodegenModel());
      assertEquals(List.of(), view.requiredParameters());
    }

    @Test
    void descriptionAndExternalLinkArePrintedOnlyWhenDeclared() {
      final io.github.mridang.codegen.generators.model.DecidedModel pet =
          decide(schemas("Pet", object(schemas("name", string(null)))), "Pet");
      assertEquals(List.of(), view(pet, new CodegenModel()).descriptionTexts());
      assertEquals(List.of(), view(pet, new CodegenModel()).externalLinks());
      final CodegenModel model = new CodegenModel();
      model.description = "A pet";
      model.setExternalDocumentation(
          new io.swagger.v3.oas.models.ExternalDocumentation().url("https://docs").description("Read me"));
      assertEquals(1, view(pet, model).descriptionTexts().size());
      assertEquals("https://docs", view(pet, model).externalLinks().get(0).get("url"));
    }

    @Test
    void additionalPropertiesAreTypedOrUntyped() {
      final io.swagger.v3.oas.models.media.Schema<?> typed = object(schemas("name", string(null)));
      typed.setAdditionalProperties(primitive("integer", "int64"));
      final io.swagger.v3.oas.models.media.Schema<?> free = object(schemas("name", string(null)));
      free.setAdditionalProperties(new io.swagger.v3.oas.models.media.Schema<>());
    }

    @Test
    void aTextEnumAndAnIntegerEnumPickTheirOwnDeclaration() {
      final BetterCSharpCodegen.ModelText text = view(decide(schemas("Mode", enumOf("on", "off")), "Mode"),
          new CodegenModel());
      assertEquals(1, text.textEnums().size());
      assertEquals(List.of(), text.integerEnums());
      final io.swagger.v3.oas.models.media.IntegerSchema numbers = new io.swagger.v3.oas.models.media.IntegerSchema();
      numbers.setEnum(List.of(1, 2));
      final BetterCSharpCodegen.ModelText integer = view(decide(schemas("Level", numbers), "Level"),
          new CodegenModel());
      assertEquals(1, integer.integerEnums().size());
      assertEquals(List.of(), integer.textEnums());
      assertEquals(1, integer.integerEnums().get(0).integers().size());
      assertEquals(List.of(), integer.integerEnums().get(0).texts());
    }

    @Test
    void theMembersOfAnEnumAreSeparatedExceptAfterTheLast() {
      final List<Map<String, Object>> members = view(decide(schemas("Mode", enumOf("on", "off")), "Mode"),
          new CodegenModel()).textEnums().get(0).members();
      assertEquals(2, members.size());
      assertEquals(List.of(true), members.get(0).get("separators"));
      assertEquals(List.of(), members.get(1).get("separators"));
      assertEquals(List.of(), members.get(0).get("docTexts"));
    }

    @Test
    void anInlineEnumIsANestedEnumOfItsModel() {
      assertEquals(1, view(decide(schemas("Pet", object(schemas("mode", enumOf("low", "high")))), "Pet"),
          new CodegenModel()).nestedEnums().size());
    }

    @Test
    void aOneOfIsExclusiveAndAnAnyOfInclusive() {
      final io.swagger.v3.oas.models.media.Schema<Object> any = new io.swagger.v3.oas.models.media.Schema<>();
      any.setAnyOf(List.of(string(null), primitive("integer", "int64")));
      final BetterCSharpCodegen.ModelText one = view(
          decide(schemas("Id", oneOf(null, string(null), primitive("integer", "int64"))), "Id"), new CodegenModel());
      assertEquals(2, one.variantRows().size());
    }

    @Test
    void aUnionHasOneMatchCasePerVariantAndAPlainModelHasNone() {
      final BetterCSharpCodegen.ModelText one = view(
          decide(schemas("Id", oneOf(null, string(null), primitive("integer", "int64"))), "Id"), new CodegenModel());
      final List<?> cases = (List<?>) java.util.Objects.requireNonNull(one.matches().get(0).get("matchCases"));
      assertEquals(List.of("AsString() is { } heldString", "AsLong() is { } heldLong"),
          cases.stream().map(row -> ((Map<?, ?>) row).get("test")).toList());
      assertEquals(List.of(",", ")"), cases.stream().map(row -> ((Map<?, ?>) row).get("end")).toList());
      assertEquals(List.of(), base("Animal").matches());
    }

    @Test
    void aDiscriminatedBaseOpensItsOwnDecodeHookAndConstructor() {
      final BetterCSharpCodegen.ModelText animal = base("Animal");
      assertEquals(true, animal.discriminated());
      assertEquals(true, animal.baseConstructors());
      assertEquals(List.of(" : "), animal.decodeHooks());
    }

    @Test
    void aSubtypeComposesItsBaseAndLeavesTheDecodeHookToIt() {
      final BetterCSharpCodegen.ModelText cat = base("Cat");
      assertEquals(List.of("Animal"), cat.parents());
      assertEquals(List.of(), cat.decodeHooks());
      assertEquals(false, cat.baseConstructors());
    }

    private BetterCSharpCodegen.ModelText plainPet() {
      return view(decide(schemas("Pet", object(schemas("name", string(null)))), "Pet"),
          new CodegenModel());
    }

    @Test
    void theModifiersOfARecordFollowItsDiscriminatedBase() {
      final BetterCSharpCodegen.ModelText animal = base("Animal");
      assertEquals(yes, animal.when().get("discriminatedBase"));
      assertEquals("abstract ", animal.abstractModifier());
      assertEquals("protected ", animal.constructorModifier());

      final BetterCSharpCodegen.ModelText pet = plainPet();
      assertEquals(no, pet.when().get("discriminatedBase"));
      assertEquals("", pet.abstractModifier());
      assertEquals("public ", pet.constructorModifier());
    }

    @Test
    void theBaseListOfARecordIsWrittenOncePerDecision() {
      final BetterCSharpCodegen.ModelText animal = base("Animal");
      assertEquals("", animal.parentText());
      assertEquals(" : global::System.Text.Json.Serialization.IJsonOnDeserialized",
          animal.decodeHookText());

      final BetterCSharpCodegen.ModelText cat = base("Cat");
      assertEquals(" : Animal", cat.parentText());
      assertEquals("", cat.decodeHookText());

      final BetterCSharpCodegen.ModelText pet = plainPet();
      assertEquals("", pet.parentText());
      assertEquals("", pet.decodeHookText());
    }

    @Test
    void theDocumentationOfAnOpenRecordNamesItsDictionary() {
      final io.swagger.v3.oas.models.media.Schema<?> withMap = object(schemas("name", string(null)));
      withMap.setAdditionalProperties(string(null));
      final BetterCSharpCodegen.ModelText open =
          view(decide(schemas("Bag", withMap), "Bag"), new CodegenModel());
      assertEquals(yes, open.when().get("openProperties"));

      final io.swagger.v3.oas.models.media.Schema<?> closed = object(schemas("name", string(null)));
      closed.setAdditionalProperties(false);
      final BetterCSharpCodegen.ModelText shut =
          view(decide(schemas("Box", closed), "Box"), new CodegenModel());
      assertEquals(no, shut.when().get("openProperties"));
    }

    @Test
    void anEqualityOverNoPropertiesComparesTrue() {
      final CodegenModel withProperty = new CodegenModel();
      withProperty.vars.add(new org.openapitools.codegen.CodegenProperty());
      assertEquals("true", view(decide(schemas("Pet", object(schemas("name", string(null)))), "Pet"),
          new CodegenModel()).emptyEqualityText());
      assertEquals("", view(decide(schemas("Pet", object(schemas("name", string(null)))), "Pet"),
          withProperty).emptyEqualityText());
    }

    @Test
    void aRequiredPropertyIsDeclaredRequiredAndAnOptionalOneIsNot() {
      assertEquals("required ", property(string(null), true,
          new org.openapitools.codegen.CodegenProperty()).requiredModifier());
      assertEquals("", property(string(null), false,
          new org.openapitools.codegen.CodegenProperty()).requiredModifier());
    }

    @Test
    void theAdditionalPropertiesLabelFollowsTheFieldsBeforeIt() {
      final BetterCSharpCodegen.ModelText named = plainPet();
      assertEquals(yes, named.when().get("hasFields"));
      assertEquals(", AdditionalProperties=", named.additionalPropertiesPrefix());

      final io.swagger.v3.oas.models.media.ComposedSchema noFields =
          new io.swagger.v3.oas.models.media.ComposedSchema();
      noFields.addAllOfItem(object(schemas()));
      noFields.addAllOfItem(object(schemas()));
      final BetterCSharpCodegen.ModelText empty =
          view(decide(schemas("Empty", noFields), "Empty"), new CodegenModel());
      assertEquals(no, empty.when().get("hasFields"));
      assertEquals("AdditionalProperties=", empty.additionalPropertiesPrefix());
    }

    @Test
    void aModelPrintsItsOptionalLinesOnlyWhenItHasThem() {
      final CodegenModel model = new CodegenModel();
      model.classname = "Pet";
      final BetterCSharpCodegen.ModelText plain = view(
          decide(schemas("Pet", object(schemas("name", string(null)), "name")), "Pet"), model);
      assertEquals(List.of(), plain.deprecationRemarkLines());
      assertEquals(List.of(), plain.deprecatedAttributeLines());
      assertEquals(List.of(), plain.closedLines());
      assertEquals(List.of(), plain.converterLines());
      assertEquals(List.of(), plain.openPropertyDocLines());
      assertEquals(List.of(), plain.structuralEqualsCalls());
      assertEquals(List.of(), plain.baseConstructorLines());
      assertEquals(true, plain.ownDeserialization());
      assertEquals(true, plain.standaloneDeserialization());
      assertEquals(true, plain.declarationWithoutRequiredNote());
      assertEquals(plain.when().get("typedAdditionalProperties").isEmpty(), plain.untypedAdditionalProperties());
    }

    @Test
    void aDeprecatedSchemaPrintsItsRemarkAndAttribute() {
      final io.swagger.v3.oas.models.media.Schema<?> old = object(schemas("name", string(null)), "name");
      old.setDeprecated(true);
      final CodegenModel model = new CodegenModel();
      model.classname = "Old";
      final io.github.mridang.codegen.generators.model.DecidedModel decided = decide(schemas("Old", old), "Old");
      decided.note(true, List.of());
      final BetterCSharpCodegen.ModelText view = view(decided, model);
      assertEquals(List.of("/// <remarks>Deprecated.</remarks>"), view.deprecationRemarkLines());
      assertEquals(List.of("[Obsolete(\"This schema is deprecated.\")]"), view.deprecatedAttributeLines());
    }

    @Test
    void aDiscriminatedBaseNamesItsConverterAndConstructor() {
      final BetterCSharpCodegen.ModelText animal = base("Animal");
      assertEquals(List.of("[JsonConverter(typeof(AnimalConverter))]"), animal.converterLines());
      assertEquals(List.of("protected Animal() { }"), animal.baseConstructorLines());
      assertEquals(false, animal.ownDeserialization());
    }

    @Test
    void anOpenSchemaNamesItsAdditionalPropertiesInTheEquality() {
      final io.swagger.v3.oas.models.media.Schema<?> open = object(schemas("name", string(null)), "name");
      open.setAdditionalProperties(string(null));
      final CodegenModel model = new CodegenModel();
      model.classname = "Open";
      final BetterCSharpCodegen.ModelText view = view(decide(schemas("Open", open), "Open"), model);
      assertEquals(List.of("(including the AdditionalProperties dictionary)"), view.openPropertyDocLines());
      assertEquals(List.of("ObjectSerializer.StructuralEquals(this.AdditionalProperties, other.AdditionalProperties)"),
          view.structuralEqualsCalls());
    }

    @Test
    void theDiscriminatorDefaultIsPrintedOnlyWhenSet() {
      final io.github.mridang.codegen.generators.model.DecidedModel pet =
          decide(schemas("Pet", object(schemas("name", string(null)))), "Pet");
      assertEquals(List.of(), view(pet, new CodegenModel()).discriminatorDefaults());
      final CodegenModel model = new CodegenModel();
      model.vendorExtensions.put("discriminatorDefault", "Cat");
      assertEquals(List.of("Cat"), view(pet, model).discriminatorDefaults());
    }

    @Test
    void aPropertyPrintsItsRemarksAndAttributesOnlyWhenItHasThem() {
      final CodegenProperty plain = new CodegenProperty();
      plain.name = "name";
      plain.baseName = "name";
      final BetterCSharpCodegen.PropertyText text = property(string(null), false, plain);
      assertEquals(List.of(), text.readOnlyLines());
      assertEquals(List.of(), text.writeOnlyLines());
      assertEquals(List.of(), text.deprecationLines());
      assertEquals(List.of(), text.obsoleteLines());
      assertEquals(List.of(), text.jsonRequiredLines());
      assertEquals(List.of(), text.neverIgnoreLines());
      assertEquals(List.of(), text.separatorLines());
      assertEquals(true, text.declaredHere());
      assertEquals(text.plainBodies(), !text.plainBodyLines().isEmpty());
    }

    @Test
    void aMarkedPropertyPrintsItsRemarksAndRequiredAttribute() {
      final io.swagger.v3.oas.models.media.Schema<?> marked = string(null);
      marked.setReadOnly(true);
      marked.setDeprecated(true);
      final CodegenProperty property = new CodegenProperty();
      property.name = "name";
      property.baseName = "name";
      final BetterCSharpCodegen.PropertyText text = property(marked, true, property);
      assertEquals(List.of("/// <remarks>Read-only: set by the server, and still sent and received like any other property.</remarks>"), text.readOnlyLines());
      assertEquals(List.of("/// <remarks>Deprecated.</remarks>"), text.deprecationLines());
      assertEquals(List.of("[JsonRequired]"), text.jsonRequiredLines());
    }

    @Test
    void aPropertyWrittenOnlyAfterAnotherIsFollowedByALineBreak() {
      final CodegenProperty property = new CodegenProperty();
      property.name = "name";
      property.baseName = "name";
      final BetterCSharpCodegen.PropertyText text = property(string(null), false, property);
      assertEquals(text.separators() ? yes : no, text.separatorLines());
    }

    @Test
    void aRequiredValueIsGuardedThroughABackingField() {
      final BetterCSharpCodegen.PropertyText text =
          property(string(null), true, new org.openapitools.codegen.CodegenProperty());
      assertEquals("Holder", text.className());
      assertEquals(no, text.when().getOrDefault("inherited", List.of()));
      assertEquals(true, text.decodeGuards());
      assertEquals(true, text.jsonRequireds());
      assertEquals(yes, text.when().getOrDefault("required", List.of()));
      assertEquals(true, text.guardedBodies());
      assertEquals(false, text.plainBodies());
      assertEquals(false, text.neverIgnores());
      assertEquals(List.of(), text.opt().getOrDefault("defaultValues", java.util.List.of()));
    }

    @Test
    void aRequiredNullableValueKeepsItsNullOnTheWire() {
      assertEquals(true, property(nullable(string(null)), true, new org.openapitools.codegen.CodegenProperty())
          .neverIgnores());
    }

    @Test
    void anOptionalValueKeepsItsNullOnlyWhenItIsDecidedToWriteOne() {
      assertEquals(false, property(string(null), false, new org.openapitools.codegen.CodegenProperty())
          .neverIgnores());
      final org.openapitools.codegen.CodegenProperty writes = new org.openapitools.codegen.CodegenProperty();
      writes.vendorExtensions.put("writesNull", true);
      assertEquals(true, property(string(null), false, writes).neverIgnores());
    }

    @Test
    void aDefaultedValueHasNeitherBodyOfAnUndefaultedOne() {
      final BetterCSharpCodegen.PropertyText text =
          property(withDefault(string(null), "cat"), false, new org.openapitools.codegen.CodegenProperty());
      assertEquals(1, text.opt().getOrDefault("defaultValues", java.util.List.of()).size());
      assertEquals(false, text.guardedBodies());
      assertEquals(false, text.plainBodies());
      assertEquals(false, text.jsonRequireds());
    }

    @Test
    void anEnumDefaultBesideAReferenceIsTakenOnlyByAnOptionalProperty() {
      final org.openapitools.codegen.CodegenProperty declared = new org.openapitools.codegen.CodegenProperty();
      declared.vendorExtensions.put("siblingDefaultIsEnum", true);
      declared.vendorExtensions.put("siblingDefaultEnumType", "Mode");
      declared.vendorExtensions.put("siblingDefaultEnumVar", "On");
      assertEquals(List.of(Map.of("namespace", "Probe", "type", "Mode", "member", "On")),
          property(string(null), false, declared).enumDefaults());
      assertEquals(List.of(), property(string(null), true, declared).enumDefaults());
      assertEquals(List.of(),
          property(string(null), false, new org.openapitools.codegen.CodegenProperty()).enumDefaults());
    }

    @Test
    void aPasswordIsRedactedInTheStringForm() {
      final BetterCSharpCodegen.PropertyText secret =
          property(string("password"), true, new org.openapitools.codegen.CodegenProperty());
      assertEquals(yes, secret.when().getOrDefault("redacted", List.of()));
      assertEquals(yes, secret.when().getOrDefault("redacted", List.of()));
    }

    @Test
    void bytesAreComparedByContent() {
      final BetterCSharpCodegen.PropertyText bytes =
          property(string("byte"), true, new org.openapitools.codegen.CodegenProperty());
      assertEquals(true, bytes.contentValues());
    }

    @Test
    void documentationAndExamplesArePrintedOnlyWhenDeclared() {
      final org.openapitools.codegen.CodegenProperty declared = new org.openapitools.codegen.CodegenProperty();
      declared.description = "The name";
      declared.example = "Rex";
      declared.vendorExtensions.put("pluralExamples", List.of(Map.of("summary", "Short", "value", "Bo")));
      final BetterCSharpCodegen.PropertyText text = property(string(null), true, declared);
      assertEquals(1, text.descriptionTexts().size());
      assertEquals(1, text.exampleTexts().size());
      assertEquals(1, text.pluralExampleTexts().size());
      final BetterCSharpCodegen.PropertyText bare =
          property(string(null), true, new org.openapitools.codegen.CodegenProperty());
      assertEquals(List.of(), bare.descriptionTexts());
      assertEquals(List.of(), bare.exampleTexts());
      assertEquals(List.of(), bare.pluralExampleTexts());
    }

    @Test
    void propertiesAreSeparatedByTheirPositionInTheModel() {
      final CodegenModel model = new CodegenModel();
      final org.openapitools.codegen.CodegenProperty first = new org.openapitools.codegen.CodegenProperty();
      first.name = "first";
      final org.openapitools.codegen.CodegenProperty last = new org.openapitools.codegen.CodegenProperty();
      last.name = "last";
      model.vars.add(first);
      model.vars.add(last);
      assertEquals(true, new BetterCSharpCodegen.PropertyText(model, first, "Probe").separators());
      assertEquals(false, new BetterCSharpCodegen.PropertyText(model, first, "Probe").leadingSeparators());
      assertEquals(false, new BetterCSharpCodegen.PropertyText(model, last, "Probe").separators());
      assertEquals(true, new BetterCSharpCodegen.PropertyText(model, last, "Probe").leadingSeparators());
    }
  }

    @Test
    @DisplayName("an ordered multipart body has a C# table and an Ordered argument name")
    void anOrderedBodyHasItsCSharpTable() {
        final org.openapitools.codegen.CodegenParameter body = new org.openapitools.codegen.CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_PREFIX,
                List.of(Map.of("contentType", "text/plain", "headers", List.of())));
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = body;
        final BetterCSharpCodegen.OperationText view = new BetterCSharpCodegen.OperationText(op);

        assertAll(
                () -> assertEquals(List.of("partsOrdered"), view.orderedNames()),
                () -> assertEquals(List.of(), view.bodyNames()),
                () -> assertEquals("ValueSerializer.PartEncodingOf(\"text/plain\", [])",
                        view.orderedTable().get(0).get("prefixText")),
                () -> assertEquals("null", view.orderedTable().get(0).get("itemText")));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = BetterCSharpCodegen.OperationText.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(expression.contains("ValueSerializer.NestedEncodingOf(new Dictionary<string, ValueSerializer.PartEncoding>"), expression);
        org.junit.jupiter.api.Assertions.assertEquals("null", BetterCSharpCodegen.OperationText.nestedExpression(null));
    }

    private static java.util.Map<String, io.github.mridang.codegen.generators.model.DecidedModel.Field> decidedFields(
            java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> props) {
        java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(props));
        java.util.Map<String, io.github.mridang.codegen.generators.model.DecidedModel.Field> out = new java.util.LinkedHashMap<>();
        for (io.github.mridang.codegen.generators.model.DecidedModel model : io.github.mridang.codegen.generators.model.SharedModelGenerator
                .generate(components, CSharpModelDescriptor.DESCRIPTOR).models().values()) {
            for (io.github.mridang.codegen.generators.model.DecidedModel.Field field : model.fields()) {
                out.put(field.name(), field);
            }
        }
        return out;
    }

    private static <T> T nn(@javax.annotation.Nullable T value) {
        return java.util.Objects.requireNonNull(value);
    }

    private static java.util.List<BetterCSharpCodegen.PropertyText> propertyTexts(
            io.github.mridang.codegen.generators.model.DecidedModel.Field... fields) {
        CodegenModel model = new CodegenModel();
        java.util.List<org.openapitools.codegen.CodegenProperty> properties = new java.util.ArrayList<>();
        for (io.github.mridang.codegen.generators.model.DecidedModel.Field field : fields) {
            org.openapitools.codegen.CodegenProperty property = new org.openapitools.codegen.CodegenProperty();
            property.vendorExtensions.put("decided", field);
            property.baseName = "p" + model.vars.size();
            model.vars.add(property);
            properties.add(property);
        }
        java.util.List<BetterCSharpCodegen.PropertyText> out = new java.util.ArrayList<>();
        for (org.openapitools.codegen.CodegenProperty property : properties) {
            out.add(new BetterCSharpCodegen.PropertyText(model, property, "Acme"));
        }
        return out;
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a property describes and compares itself by its decided redaction, content and position")
    void aPropertyTextFollowsItsDecidedFlags() {
        java.util.Map<String, io.github.mridang.codegen.generators.model.DecidedModel.Field> f = decidedFields(java.util.Map.of(
                "Name", io.github.mridang.codegen.generators.helpers.ModelFixtures.plainString(),
                "Secret", io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive("string", "password"),
                "Tags", io.github.mridang.codegen.generators.helpers.ModelFixtures.array(
                        io.github.mridang.codegen.generators.helpers.ModelFixtures.plainString())));
        org.junit.jupiter.api.Assertions.assertTrue(java.util.Objects.requireNonNull(f.get("Secret")).redacted());
        java.util.List<BetterCSharpCodegen.PropertyText> first = propertyTexts(nn(f.get("Name")), nn(f.get("Tags")), nn(f.get("Secret")));
        java.util.List<BetterCSharpCodegen.PropertyText> second = propertyTexts(nn(f.get("Secret")), nn(f.get("Name")), nn(f.get("Tags")));
        java.util.List<Boolean> join = java.util.List.of(true);
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of("", ", ", ", ", ""),
                java.util.List.of(first.get(0).describeSeparator(), first.get(1).describeSeparator(),
                        first.get(2).describeSeparator(), second.get(0).describeSeparator()));
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of("global::Acme.ObjectSerializer.Describe(this.Name)",
                        "global::Acme.ObjectSerializer.Describe(this.Tags)",
                        "this.Secret is null ? \"null\" : \"***\"",
                        "this.Secret is null ? \"null\" : \"***\""),
                java.util.List.of(first.get(0).describeValue(), first.get(1).describeValue(),
                        first.get(2).describeValue(), second.get(0).describeValue()));
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of(join, join, java.util.List.<Boolean>of(), join),
                java.util.List.of(first.get(0).equalityJoins(), first.get(1).equalityJoins(),
                        first.get(2).equalityJoins(), second.get(0).equalityJoins()));
        org.junit.jupiter.api.Assertions.assertEquals(
                "global::Acme.ObjectSerializer.StructuralEquals(this.Tags, other.Tags)",
                first.get(1).equalityTerm());
        org.junit.jupiter.api.Assertions.assertEquals(
                "EqualityComparer<" + first.get(0).typeText() + ">.Default.Equals(this.Name, other.Name)",
                first.get(0).equalityTerm());
        org.junit.jupiter.api.Assertions.assertEquals(
                "global::Acme.ObjectSerializer.StructuralHashCode(this.Tags)", first.get(1).hashTerm());
        org.junit.jupiter.api.Assertions.assertEquals("this.Name", first.get(0).hashTerm());
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "<![CDATA[a \"b\" c's */ d ]]]]><![CDATA[> $e #{f} \\g]]>",
        new BetterCSharpCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

  @Test
  void aUnionWhoseVariantsBelongToAnotherUnionReadsItsDiscriminator(
      @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws java.io.IOException {
    final String text = io.github.mridang.codegen.generators.ProbeGenerator.generateText("csharp-plus",
        io.github.mridang.codegen.generators.ProbeGenerator.SHARED_VARIANTS_SPEC, directory);
    assertTrue(text.contains("\"kitty\" => global::OpenApi.DecodePath.Read<Cat>(raw, options)"));
    assertTrue(text.contains("\"puppy\" => global::OpenApi.DecodePath.Read<Dog>(raw, options)"));
    assertTrue(text.contains("_ => global::OpenApi.DecodePath.Read<Other>(raw, options)"));
    assertTrue(text.contains("_ => throw new JsonException($\"Unknown discriminator value for Visitor: '{found}'\")"));
    assertTrue(text.contains("\"bare\" => global::OpenApi.DecodePath.Read<Dictionary<string, object>>(raw, options)"));
    assertTrue(text.contains("_ => global::OpenApi.DecodePath.Read<Dictionary<string, object>>(raw, options)"));
  }

  @Test
  @DisplayName("the target framework is net10.0 unless a supported moniker is given")
  void targetFrameworkResolves() {
    assertEquals("net10.0", BetterCSharpCodegen.resolveTargetFramework(null));
    assertEquals("net10.0", BetterCSharpCodegen.resolveTargetFramework(""));
    assertEquals("net10.0", BetterCSharpCodegen.resolveTargetFramework("net10.0"));
    final IllegalArgumentException refused =
        org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class, () -> BetterCSharpCodegen.resolveTargetFramework("net6.0"));
    assertEquals(
        "targetFramework 'net6.0' is not supported; the supported value is net10.0",
        String.valueOf(refused.getMessage()));
  }

  @Test
  @DisplayName("the library project carries the target framework option")
  void libraryProjectCarriesTargetFramework(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("spec.yaml");
    Files.writeString(spec, "openapi: 3.0.3\ninfo: {title: Probe, version: 1.0.0}\npaths: {}\n", StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "csharp-plus", Map.of("skipFormatter", "true", "packageName", "Probe"), out, spec.toString());
    final String csproj = Files.readString(out.resolve("src/Probe/Probe.csproj"), StandardCharsets.UTF_8);
    assertTrue(csproj.contains("<TargetFramework>net10.0</TargetFramework>"), csproj);
  }

  @Test
  @SuppressWarnings("deprecation")
  @DisplayName("the raw query is the page's query after a URL, the options' query for a plain call, or none")
  void rawQueryValueIsDecidedPerOperation() {
    final Map<String, Object> urlPaged = new HashMap<>();
    urlPaged.put("pagination", Map.of("isUrlPaged", true));

    assertEquals("pageUrl == null ? options?.RawQuery : null", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), urlPaged).rawQueryValue());
    assertEquals("options?.RawQuery", operationTextWith(
        new org.openapitools.codegen.CodegenOperation(), new HashMap<>()).rawQueryValue());
  }
}
