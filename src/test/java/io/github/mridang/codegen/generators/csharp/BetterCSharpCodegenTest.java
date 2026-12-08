package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import io.github.mridang.codegen.generators.ImportDeriver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import io.github.mridang.codegen.generators.ProbeGenerator;

class BetterCSharpCodegenTest {

  @Test
  @DisplayName("a property may not share the name of its model (#308)")
  void memberMayNotShareItsTypeName() {
    assertThat(new BetterCSharpCodegen().memberMayShareTypeName()).isFalse();
  }

  @Test
  void escapesQuoteAndBackslashInAnApiKeyName() {
    assertThat(BetterCSharpCodegen.escapeStringLiteralBody("X-Api\"Key\\x"))
        .isEqualTo("X-Api\\\"Key\\\\x");
  }

  @Test
  void leavesAPlainApiKeyNameUnchanged() {
    assertThat(BetterCSharpCodegen.escapeStringLiteralBody("X-API-Key")).isEqualTo("X-API-Key");
  }

  @Test
  void aFreeFormObjectPropertyIsComparedByContent() {
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.isFreeFormObject = true;

    BetterCSharpCodegen.routeFreeFormObjectThroughStructuralEquality(property);

    assertThat(property.isAnyType).isTrue();
  }

  @Test
  void aFreeFormObjectContainerIsLeftToItsStructuralPath() {
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.isFreeFormObject = true;
    property.isContainer = true;

    BetterCSharpCodegen.routeFreeFormObjectThroughStructuralEquality(property);

    assertThat(property.isAnyType).isFalse();
  }

  @Test
  void aTypedPropertyIsNotFlaggedAsAnyType() {
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();

    BetterCSharpCodegen.routeFreeFormObjectThroughStructuralEquality(property);

    assertThat(property.isAnyType).isFalse();
  }
  private static Map<String, Object> arg(final String kind, final boolean nullable) {
    final Map<String, Object> arg = new HashMap<>();
    arg.put("kind", kind);
    arg.put("isOptions", "options".equals(kind));
    arg.put("isServer", "server".equals(kind));
    arg.put("nullable", nullable);
    return arg;
  }

  private static List<String> kinds(final List<Map<String, Object>> args) {
    final List<String> kinds = new ArrayList<>();
    for (final Map<String, Object> arg : args) {
      kinds.add((String) arg.get("kind"));
    }
    return kinds;
  }

  @Test
  void placesTheServerBeforeAnOptionalOptionsObject() {
    final List<Map<String, Object>> args =
        List.of(arg("path", false), arg("options", true), arg("server", true));

    assertThat(kinds(BetterCSharpCodegen.serverBeforeOptions(args)))
        .containsExactly("path", "server", "options");
  }

  @Test
  void keepsARequiredOptionsObjectBeforeTheServer() {
    final List<Map<String, Object>> args =
        List.of(arg("path", false), arg("options", false), arg("server", true));

    assertThat(kinds(BetterCSharpCodegen.serverBeforeOptions(args)))
        .containsExactly("path", "options", "server");
  }

  @Test
  void leavesAnOperationWithoutAServerUnchanged() {
    final List<Map<String, Object>> args = List.of(arg("path", false), arg("options", true));

    assertThat(kinds(BetterCSharpCodegen.serverBeforeOptions(args)))
        .containsExactly("path", "options");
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
    assertThat(entries.get(2)).containsEntry("isOAuth", true).containsEntry("namespaceSuffix", "OAuth");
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

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "new ReadingLevel((object)\"high\")", codegen.formatUnionDefault("ReadingLevel", 0, "string", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "new ReadingLevel((object)7L)", codegen.formatUnionDefault("ReadingLevel", 1, "long", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterCSharpCodegen().formatUnionDefault("ReadingLevel", 0, "string?", "\"x\""));
  }

  @Test
  void aDeprecatedRequiredPropertyCarriesItsDeprecationInTheDocOnly() {
    final CodegenModel model = new CodegenModel();
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.deprecated = true;
    property.required = true;
    model.vars.add(property);

    BetterCSharpCodegen.markObsoleteAttribute(model);

    assertThat(property.vendorExtensions.get("obsoleteAttribute")).isEqualTo(false);
  }

  @Test
  void aDeprecatedOptionalPropertyCarriesTheObsoleteAttribute() {
    final CodegenModel model = new CodegenModel();
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.deprecated = true;
    property.required = false;
    model.vars.add(property);

    BetterCSharpCodegen.markObsoleteAttribute(model);

    assertThat(property.vendorExtensions.get("obsoleteAttribute")).isEqualTo(true);
  }

  @Test
  void aDeprecatedRequiredPropertyWithADefaultCarriesTheObsoleteAttribute() {
    final CodegenModel model = new CodegenModel();
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.deprecated = true;
    property.required = true;
    property.defaultValue = "\"dog\"";
    model.vars.add(property);

    BetterCSharpCodegen.markObsoleteAttribute(model);

    assertThat(property.vendorExtensions.get("obsoleteAttribute")).isEqualTo(true);
  }

  @Test
  void requiredValueTypeScalarsAreRecognised() {
    assertThat(BetterCSharpCodegen.isValueTypeScalar("Guid")).isTrue();
    assertThat(BetterCSharpCodegen.isValueTypeScalar("DateTimeOffset")).isTrue();
    assertThat(BetterCSharpCodegen.isValueTypeScalar("string")).isFalse();
    assertThat(BetterCSharpCodegen.isValueTypeScalar(null)).isFalse();
  }

    /* CS0108: an option property named like a System.Object member would hide it. */
    @Test
    void anOptionNamedLikeAnObjectMemberIsRenamed() {
        BetterCSharpCodegen codegen = new BetterCSharpCodegen();

        assertThat(codegen.rootObjectMemberNames()).contains("ToString", "GetHashCode", "Equals", "GetType");
        assertThat(codegen.rootObjectMemberNames()).doesNotContain("Address");
    }

    private static BetterCSharpCodegen processedCodegen() {
        final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        codegen.processOpts();
        return codegen;
    }

    private static String lines(String... lines) {
        return String.join("\n", lines);
    }

    @Test
    void importDelimitersClaimsOnlyTheModelAndEnumFilesInTheModelsFolder() {
        final BetterCSharpCodegen codegen = processedCodegen();

        assertThat(codegen.importDelimiters("src/OpenApi/Models/Pet.cs")).isNotNull();
        assertThat(codegen.importDelimiters("src/OpenApi/Api/PetApi.cs")).isNull();
        assertThat(codegen.importDelimiters("src/OpenApi/Models/Nested/Pet.cs")).isNull();
        assertThat(codegen.importDelimiters("src/OpenApi/Models/Pet.txt")).isNull();
        assertThat(codegen.importDelimiters("test/OpenApi.Tests/Models/PetTest.cs")).isNull();
    }

    @Test
    void formatImportLineWritesACSharpUsingDirective() {
        assertThat(processedCodegen().formatImportLine("System.Text.Json"))
                .isEqualTo("using System.Text.Json;");
    }

    @Test
    void presentImportsReadsOnlyTheUsingsAboveTheNamespace() {
        final String text =
                lines(
                        "#nullable enable",
                        "using System.Text.Json;",
                        "using System.Text.Json.Serialization;",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "public sealed class Pet",
                        "{",
                        "    public void Read()",
                        "    {",
                        "        using JsonDocument doc = JsonDocument.Parse(\"{}\");",
                        "    }",
                        "}");

        assertThat(processedCodegen().presentImports("src/OpenApi/Models/Pet.cs", text))
                .containsExactly("System.Text.Json", "System.Text.Json.Serialization");
    }

    @Test
    void libraryTypesMapToTheNamespaceThatDeclaresThem() {
        final Map<String, String> types = processedCodegen().libraryTypeImports();

        assertThat(types).containsEntry("JsonElement", "System.Text.Json");
        assertThat(types).containsEntry("JsonPropertyName", "System.Text.Json.Serialization");
        assertThat(types).doesNotContainKey("Guid");
        assertThat(processedCodegen().neverDropImports()).isEmpty();
    }

    @Test
    void rewriteImportBlockDropsAUsingTheFileDoesNotUse() {
        final String text =
                lines(
                        "// Generated by: https://openapi-generator.tech",
                        "#nullable enable",
                        "",
                        "using System.Net.Http;",
                        "using System.Text.Json;",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "public sealed class Pet",
                        "{",
                        "}",
                        "");
        final SortedSet<String> imports = new TreeSet<>(List.of("System.Text.Json"));

        final BetterCSharpCodegen codegen = processedCodegen();
        assertThat(codegen.rewriteImportBlock("src/OpenApi/Models/Pet.cs", text, imports))
                .isEqualTo(
                        lines(
                                "// Generated by: https://openapi-generator.tech",
                                "#nullable enable",
                                "",
                                "using System.Text.Json;",
                                "",
                                "namespace OpenApi.Models;",
                                "",
                                "public sealed class Pet",
                                "{",
                                "}",
                                ""));
    }

    @Test
    void rewriteImportBlockAddsAUsingTheFileNeedsAndIsMissing() {
        final String text =
                lines(
                        "#nullable enable",
                        "",
                        "using System.Text.Json;",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "public sealed class Pet",
                        "{",
                        "}",
                        "");
        final SortedSet<String> imports =
                new TreeSet<>(List.of("System.Text.Json", "System.Text.Json.Serialization"));

        final BetterCSharpCodegen codegen = processedCodegen();
        assertThat(codegen.rewriteImportBlock("src/OpenApi/Models/Pet.cs", text, imports))
                .isEqualTo(
                        lines(
                                "#nullable enable",
                                "",
                                "using System.Text.Json;",
                                "using System.Text.Json.Serialization;",
                                "",
                                "namespace OpenApi.Models;",
                                "",
                                "public sealed class Pet",
                                "{",
                                "}",
                                ""));
    }

    @Test
    void rewriteImportBlockInsertsTheFirstUsingBeforeTheNamespaceWhenThereIsNone() {
        final String text =
                lines(
                        "#nullable enable",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "public class Pet {}",
                        "");
        final SortedSet<String> imports = new TreeSet<>(List.of("System.Text.Json"));

        final BetterCSharpCodegen codegen = processedCodegen();
        assertThat(codegen.rewriteImportBlock("src/OpenApi/Models/Pet.cs", text, imports))
                .isEqualTo(
                        lines(
                                "#nullable enable",
                                "",
                                "using System.Text.Json;",
                                "",
                                "namespace OpenApi.Models;",
                                "",
                                "public class Pet {}",
                                ""));
    }

    @Test
    void rewriteImportBlockPutsSystemNamespacesFirstAndNeverWritesASiblingModel() {
        final String text =
                lines(
                        "#nullable enable",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "public class Pet {}",
                        "");
        final SortedSet<String> imports =
                new TreeSet<>(List.of("OpenApi.Extensions", "Models.Owner", "System.Text.Json"));

        final String rewritten =
                processedCodegen().rewriteImportBlock("src/OpenApi/Models/Pet.cs", text, imports);

        assertThat(rewritten)
                .contains("using System.Text.Json;\nusing OpenApi.Extensions;\n\nnamespace")
                .doesNotContain("Models.Owner");
    }

    @Test
    void deriverFindsTheUsingsAModelFileNeedsAndIgnoresCommentsAndSiblingModels() {
        final BetterCSharpCodegen codegen = processedCodegen();
        final String text =
                lines(
                        "// Generated by: https://openapi-generator.tech",
                        "#nullable enable",
                        "",
                        "using System.Net.Http;",
                        "",
                        "namespace OpenApi.Models;",
                        "",
                        "/// <summary>Mentions JsonIgnore only in this comment.</summary>",
                        "public sealed class Pet",
                        "{",
                        "    [JsonPropertyName(\"owner\")]",
                        "    public Owner? Owner { get; init; }",
                        "",
                        "    public JsonElement Raw { get; init; }",
                        "}",
                        "");
        final ImportDeriver deriver =
                new ImportDeriver(
                        Map.of("Owner", "Models.Owner"),
                        codegen.libraryTypeImports(),
                        codegen.neverDropImports(),
                        Objects.requireNonNull(codegen.importDelimiters("src/OpenApi/Models/Pet.cs")));

        final SortedSet<String> derived = deriver.derive(text, Set.of("Pet"));

        assertThat(derived)
                .containsExactly(
                        "Models.Owner", "System.Text.Json", "System.Text.Json.Serialization");
        assertThat(codegen.rewriteImportBlock("src/OpenApi/Models/Pet.cs", text, derived))
                .isEqualTo(
                        lines(
                                "// Generated by: https://openapi-generator.tech",
                                "#nullable enable",
                                "",
                                "using System.Text.Json;",
                                "using System.Text.Json.Serialization;",
                                "",
                                "namespace OpenApi.Models;",
                                "",
                                "/// <summary>Mentions JsonIgnore only in this comment.</summary>",
                                "public sealed class Pet",
                                "{",
                                "    [JsonPropertyName(\"owner\")]",
                                "    public Owner? Owner { get; init; }",
                                "",
                                "    public JsonElement Raw { get; init; }",
                                "}",
                                ""));
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("long", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("double", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("bool", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("string", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("a client property named by a Visual Basic keyword takes the Api suffix")
  void aClientPropertyNamedByAVisualBasicKeywordTakesTheApiSuffix() {
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    assertEquals("MeApi", codegen.clientPropertyName("Me"));
    assertEquals("ErrorApi", codegen.clientPropertyName("Error"));
    assertEquals("Pet", codegen.clientPropertyName("Pet"));
    assertEquals(
        codegen.escapeReservedWord("Default"), codegen.clientPropertyName("Default"));
  }

  @Test
  void shadowableBuiltinTypesAreQualifiedGlobally() {
    assertEquals(
        Map.of(
            "Task", "global::System.Threading.Tasks.Task",
            "Stream", "global::System.IO.Stream",
            "Uri", "global::System.Uri",
            "File", "global::System.IO.File",
            "Type", "global::System.Type"),
        new BetterCSharpCodegen().shadowableBuiltinTypes());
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
  @DisplayName("a discriminator default on an enum property is the enum member, never a string")
  void aDiscriminatorDefaultOnAnEnumIsTheMember() {
    final CodegenProperty type = new CodegenProperty();
    type.isEnum = true;
    type.datatypeWithEnum = "TypeEnum";
    type.allowableValues = new HashMap<>();
    type.allowableValues.put("enumVars", List.of(Map.of("name", "Sqs", "value", "\"sqs\"")));
    final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
    assertEquals("TypeEnum.Sqs", codegen.discriminatorDefaultFor(type, "\"sqs\""));
    assertNull(codegen.discriminatorDefaultFor(type, "\"other\""));
  }

  @Test
  @DisplayName("the client reads the environment through System, because a group named Environment shadows it")
  void theClientNamesSystemEnvironmentWhenAGroupIsNamedEnvironment(@TempDir Path dir)
      throws IOException {
    final Path spec = Files.writeString(
        dir.resolve("spec.yaml"),
        "openapi: 3.0.3\n"
            + "info:\n  title: Environment Api\n  version: 1.0.0\n"
            + "paths:\n  /things:\n    get:\n      tags: [Environment]\n"
            + "      operationId: listThings\n      responses:\n        '200':\n"
            + "          description: ok\n",
        StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("csharp-plus", Map.of("skipFormatter", "true", "packageName", "EnvironmentApi"), out, spec.toString());
    final String client =
        Files.readString(out.resolve("src/EnvironmentApi/Client.cs"), StandardCharsets.UTF_8);
    assertTrue(
        client.contains("global::System.Environment.GetEnvironmentVariable(variable)"), client);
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
}
