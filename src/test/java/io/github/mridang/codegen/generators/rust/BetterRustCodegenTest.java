package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.openapitools.codegen.CodegenProperty;

class BetterRustCodegenTest {

  private final BetterRustCodegen codegen = new BetterRustCodegen();

  @Test
  void quotesAndEscapesAnApiKeyNameSoItCannotBreakTheLiteral() {
    assertThat(codegen.toRustStringLiteral("X-Api-Key")).isEqualTo("\"X-Api-Key\"");
    assertThat(codegen.toRustStringLiteral("X-Api\"Key\\")).isEqualTo("\"X-Api\\\"Key\\\\\"");
    assertThat(codegen.toRustStringLiteral("a\nb")).isEqualTo("\"a\\nb\"");
  }

  @Test
  void leavesAUrlUntouchedAndTurnsAnEmptyValueIntoAnEmptyLiteral() {
    assertThat(codegen.toRustStringLiteral("https://auth.example.com/oauth/token?a=b&c=d"))
        .isEqualTo("\"https://auth.example.com/oauth/token?a=b&c=d\"");
    assertThat(codegen.toRustStringLiteral("")).isEqualTo("\"\"");
  }

  @Test
  void aNullOptionalDefaultIsNoneAndAnyOtherOptionalDefaultIsSome() {
    assertThat(BetterRustCodegen.optionDefault("None")).isEqualTo("None");
    assertThat(BetterRustCodegen.optionDefault("String::from(\"x\")"))
        .isEqualTo("Some(String::from(\"x\"))");
  }

  @Test
  void everyLineOfAMultiLineExampleKeepsTheDocPrefix() {
    assertThat(BetterRustCodegen.docLines("{\n  \"a\": 1\n}"))
        .isEqualTo("{\n///   \"a\": 1\n/// }");
  }

  /* F827: every operation gets an Options struct carrying the per-call settings. */
  @Test
  void everyOperationMintsAnOptionsStruct() {
    assertThat(codegen.mintsOptionsForEveryOperation()).isTrue();
  }

  @Test
  void aSchemaNamedLikeAPreludeItemGetsTheModelPrefix() {
    final List<String> names =
        List.of("Result", "Option", "Vec", "Box", "Some", "None", "Ok", "Err");
    for (final String name : names) {
      assertThat(codegen.toModelName(name)).isEqualTo("Model" + name);
    }
    assertThat(codegen.toModelName("Order")).isEqualTo("Order");
    assertThat(codegen.toModelName("order_item")).isEqualTo("OrderItem");
  }

  @Test
  void aTypeThatNamesARenamedPreludeModelIsPointedAtTheRenamedModel() {
    assertThat(BetterRustCodegen.renamePreludeModels("Result")).isEqualTo("ModelResult");
    assertThat(BetterRustCodegen.renamePreludeModels("Vec<Result>")).isEqualTo("Vec<ModelResult>");
    assertThat(BetterRustCodegen.renamePreludeModels("HashMap<String, Result>"))
        .isEqualTo("HashMap<String, ModelResult>");
    assertThat(BetterRustCodegen.renamePreludeModels("Order")).isEqualTo("Order");
    assertThat(BetterRustCodegen.renamePreludeModels("ModelResult")).isEqualTo("ModelResult");
    assertThat(BetterRustCodegen.renamePreludeModels("Result<Order, Error>"))
        .isEqualTo("Result<Order, Error>");
    assertThat(BetterRustCodegen.renamePreludeModels(null)).isNull();
  }

  @Test
  void renamesAParameterNamedLikeAnInjectedArgumentOrALocal() {
    assertThat(codegen.toParamName("options")).isEqualTo("options_param");
    assertThat(codegen.toParamName("server")).isEqualTo("server_param");
    assertThat(codegen.toParamName("path")).isEqualTo("path_param");
    assertThat(codegen.toParamName("headers")).isEqualTo("headers_param");
    assertThat(codegen.toParamName("item_id")).isEqualTo("item_id");
  }

  /* F827: a parameter named like a per-call setting is renamed, so the options struct can carry
   * the timeout, the retry budget and the headers. */
  @Test
  void renamesAParameterNamedLikeAPerCallSetting() {
    assertThat(codegen.toParamName("timeout")).isEqualTo("timeout_param");
    assertThat(codegen.toParamName("max_retries")).isEqualTo("max_retries_param");
    assertThat(codegen.toParamName("header")).isEqualTo("header_param");
  }

  /* F308: an integer enum member takes the casing of every other Rust variant. */
  @Test
  void anIntegerEnumMemberIsCamelCased() {
    assertThat(codegen.toEnumVarName("2", "i32")).isEqualTo("Number2");
    assertThat(codegen.toEnumVarName("-1", "i64")).isEqualTo("NumberMinus1");
    assertThat(codegen.toEnumVarName("1.5", "f64")).isEqualTo("Number1Dot5");
    assertThat(codegen.toEnumVarName("active", "String")).isEqualTo("Active");
  }

  /* F1154: the server comes before the options in every operation signature. */
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  @Test
  void theServerComesBeforeTheOptionsInEverySignature() throws IOException {
    final Path api = Path.of("src/spec/resources/generated/rust/src/api");
    final Pattern signature = Pattern.compile("pub async fn \\w+\\(\\n(.*?)\\n    \\)", Pattern.DOTALL);
    int checked = 0;
    for (final String file : new String[] {"pet_api.rs", "store_api.rs"}) {
      final Matcher m = signature.matcher(Files.readString(api.resolve(file)));
      while (m.find()) {
        final String args = m.group(1);
        final int server = args.indexOf("        server:");
        final int options = args.indexOf("        options:");
        if (server >= 0 && options >= 0) {
          assertThat(server).as("server must precede options in:\n" + args).isLessThan(options);
          checked++;
        }
      }
    }
    assertThat(checked).as("operations with both a server and options").isGreaterThan(0);
  }

  /* F827: every operation of the petstore golden takes the options argument that carries the
   * per-call timeout, retry budget and headers. */
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  @Test
  void everyOperationTakesAnOptionsArgument() throws IOException {
    final Path api = Path.of("src/spec/resources/generated/rust/src/api");
    final Pattern signature =
        Pattern.compile("pub async fn (\\w+)\\(\\s*&self,(.*?)\\)\\s*->", Pattern.DOTALL);
    int checked = 0;
    for (final String file : new String[] {"pet_api.rs", "store_api.rs"}) {
      final Matcher m = signature.matcher(Files.readString(api.resolve(file)));
      while (m.find()) {
        assertThat(m.group(2)).as("signature of " + m.group(1)).contains("options:");
        checked++;
      }
    }
    assertThat(checked).isGreaterThan(0);
  }

  /* F894 and F862: the package metadata options and the environment prefix reach the templates. */
  @Test
  void packageMetadataOptionsAndTheEnvironmentPrefixAreExposedToTheTemplates() {
    final BetterRustCodegen configured = new BetterRustCodegen();
    configured.additionalProperties().put("packageName", "item-client");
    configured.additionalProperties().put("repositoryUrl", "https://example.com/repo");
    configured.additionalProperties().put("authors", "Ada Lovelace, \"Q\" Smith,");
    configured.processOpts();

    assertThat(configured.additionalProperties().get("hasProjectUrls")).isEqualTo(true);
    assertThat(configured.additionalProperties().get("hasAuthors")).isEqualTo(true);
    assertThat(configured.additionalProperties().get("authorsList"))
        .isEqualTo(List.of(Map.of("name", "Ada Lovelace"), Map.of("name", "\\\"Q\\\" Smith")));
    assertThat(configured.additionalProperties().get("repositoryUrl"))
        .isEqualTo("https://example.com/repo");
    assertThat(configured.additionalProperties()).doesNotContainKey("homepageUrl");
    assertThat(configured.additionalProperties().get("envPrefix")).isEqualTo("ITEM_CLIENT");
  }

  /* A union names its members, so its file imports each sibling model by name. A subtype that names no
   * sibling, and a union of primitives, must not carry an import, since an unused import fails the
   * -D warnings lint gate. */
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  @Test
  void aUnionImportsEachMemberByNameAndASubtypeImportsNothing() throws IOException {
    final Path models = Path.of("src/spec/resources/generated/rust/src/models");
    assertThat(Files.readString(models.resolve("shape.rs")))
        .contains("use super::Circle;\nuse super::Square;\n");
    assertThat(Files.readString(models.resolve("vehicle.rs")))
        .contains("use super::Car;\nuse super::Truck;\n");
    for (final String subtype : new String[] {"car.rs", "circle.rs", "square.rs", "truck.rs"}) {
      assertThat(Files.readString(models.resolve(subtype)))
          .as(subtype)
          .doesNotContain("use super::");
    }
    assertThat(Files.readString(models.resolve("set_pet_avatar_thumbnail_request.rs")))
        .doesNotContain("use super::");
  }

  /** Exposes the protected reserved-word lookup of BetterRustCodegen to this test. */
  private static final class ReservedWordProbe extends BetterRustCodegen {
    boolean isReserved(String word) {
      return isReservedWord(word);
    }
  }

  @Test
  void reservesGenAndTheWeakKeywords() {
    final ReservedWordProbe codegen = new ReservedWordProbe();
    assertThat(codegen.isReserved("gen")).isTrue();
    assertThat(codegen.isReserved("union")).isTrue();
    assertThat(codegen.isReserved("macro_rules")).isTrue();
  }

    @Test
    void duplicateModuleNamesAreDeclaredOnce() {
        assertThat(BetterRustCodegen.distinctModules(List.of("pet_options", "pet_options", "store_options")))
                .extracting(e -> e.get("modName"))
                .containsExactly("pet_options", "store_options");
    }

    @Test
    void thePetTestFakeIsTheOperationsOfThePetGroupWhereverItSitsInTheSpec() {
        final Map<String, Object> pet = Map.of("classname", "PetApi");
        final Map<String, Object> store = Map.of("classname", "StoreApi");
        final java.util.HashMap<String, Object> objs = new java.util.HashMap<>();
        objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", store), Map.of("operations", pet))));

        codegen.postProcessSupportingFileData(objs);

        assertThat(objs.get("petGroup")).isSameAs(pet);
    }

    @Test
    void noPetTestFakeIsPutWhenTheSpecHasNoPetGroup() {
        final java.util.HashMap<String, Object> objs = new java.util.HashMap<>();
        objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("classname", "StoreApi")))));

        codegen.postProcessSupportingFileData(objs);

        assertThat(objs).doesNotContainKey("petGroup");
    }

    private static final String HEALTH_PING_SPEC = String.join(
            "\n",
            "openapi: 3.0.3",
            "info:",
            "  title: Probe",
            "  version: 1.0.0",
            "paths:",
            "  /ping:",
            "    get:",
            "      operationId: ping",
            "      tags: [Health]",
            "      responses:",
            "        '200':",
            "          description: ok",
            "          content:",
            "            text/plain:",
            "              schema:",
            "                type: string",
            "");

    private static final String HEALTH_MODEL_SPEC = String.join(
            "\n",
            "openapi: 3.0.3",
            "info:",
            "  title: Probe",
            "  version: 1.0.0",
            "paths:",
            "  /pet:",
            "    get:",
            "      operationId: getPet",
            "      tags: [Health]",
            "      responses:",
            "        '200':",
            "          description: ok",
            "          content:",
            "            application/json:",
            "              schema:",
            "                $ref: '#/components/schemas/Pet'",
            "components:",
            "  schemas:",
            "    Pet:",
            "      type: object",
            "      properties:",
            "        name:",
            "          type: string",
            "");

    @Test
    void anApiImportsOnlyTheSerializersAndModelsItsOperationsUse() throws IOException {
        final String plain = healthApi("ping-only", HEALTH_PING_SPEC);
        assertThat(plain).doesNotContain("use crate::models::*;", "use crate::object_serializer;", "use crate::value_serializer;");
        final String modelled = healthApi("with-model", HEALTH_MODEL_SPEC);
        assertThat(modelled).contains("use crate::models::*;");
        assertThat(modelled).doesNotContain("use crate::object_serializer;", "use crate::value_serializer;");
    }

  private static final String MODEL_PATH = "src/models/pet.rs";

  private static final Map<String, String> MODEL_TABLE =
      Map.of(
          "Error", "models.Error",
          "Owner", "models.Owner",
          "Pet", "models.Pet",
          "Tag", "models.Tag");

  private static final String NO_IMPORT_BLOCK =
      String.join(
          "\n",
          "/*",
          " * Swagger Petstore",
          " */",
          "",
          "/// A pet and its owner.",
          "#[derive(Debug, Clone, PartialEq, serde::Serialize, serde::Deserialize)]",
          "pub struct Pet {",
          "    /// The owner, when one is recorded.",
          "    #[serde(rename = \"owner\", skip_serializing_if = \"Option::is_none\")]",
          "    pub owner: Option<Owner>,",
          "    /// The tags.",
          "    #[serde(rename = \"tags\")]",
          "    pub tags: Vec<Tag>,",
          "}",
          "");

  @Test
  void theImportDeriverClaimsOnlyTheModelFiles() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    assertThat(codegen.importDelimiters(MODEL_PATH)).isNotNull();
    assertThat(codegen.importDelimiters("src/models/mod.rs")).isNull();
    assertThat(codegen.importDelimiters("src/models/base64_serde.rs")).isNull();
    assertThat(codegen.importDelimiters("src/api/pet_api.rs")).isNull();
    assertThat(codegen.importDelimiters("tests/pet_test.rs")).isNull();
  }

  @Test
  void aSiblingModelIsImportedWithASuperUse() {
    assertThat(new BetterRustCodegen().formatImportLine("models.Pet"))
        .isEqualTo("use super::Pet;");
  }

  @Test
  void presentImportsReadsTheNamedSiblingsAndIgnoresTheGlob() {
    final String text =
        String.join(
            "\n",
            "/*",
            " */",
            "",
            "use super::Owner;",
            "use super::*;",
            "",
            "pub struct Pet {}",
            "");
    assertThat(new BetterRustCodegen().presentImports(MODEL_PATH, text))
        .containsExactly("models.Owner");
  }

  @Test
  void aMissingSiblingImportIsAddedAfterTheHeaderAndTheDeclaredTypeIsNot() {
    final String expected =
        String.join(
            "\n",
            "/*",
            " * Swagger Petstore",
            " */",
            "",
            "use super::Owner;",
            "use super::Tag;",
            "",
            "/// A pet and its owner.",
            "#[derive(Debug, Clone, PartialEq, serde::Serialize, serde::Deserialize)]",
            "pub struct Pet {",
            "    /// The owner, when one is recorded.",
            "    #[serde(rename = \"owner\", skip_serializing_if = \"Option::is_none\")]",
            "    pub owner: Option<Owner>,",
            "    /// The tags.",
            "    #[serde(rename = \"tags\")]",
            "    pub tags: Vec<Tag>,",
            "}",
            "");
    assertThat(rewriteDerived(MODEL_PATH, NO_IMPORT_BLOCK)).isEqualTo(expected);
  }

  @Test
  void theGlobIsReplacedByTheNamedSiblingsItUses() {
    final String text =
        String.join(
            "\n",
            "/*",
            " * Swagger Petstore",
            " */",
            "",
            "use super::*;",
            "",
            "/// A pet and its owner.",
            "pub struct Pet {",
            "    pub owner: Option<Owner>,",
            "}",
            "");
    final String expected =
        String.join(
            "\n",
            "/*",
            " * Swagger Petstore",
            " */",
            "",
            "use super::Owner;",
            "",
            "/// A pet and its owner.",
            "pub struct Pet {",
            "    pub owner: Option<Owner>,",
            "}",
            "");
    assertThat(rewriteDerived(MODEL_PATH, text)).isEqualTo(expected);
  }

  @Test
  void aGlobThatNamesNoSiblingIsDropped() {
    final String text =
        String.join(
            "\n",
            "/*",
            " * Swagger Petstore",
            " */",
            "",
            "use super::*;",
            "",
            "/// A tag.",
            "pub struct Tag {",
            "    pub name: String,",
            "}",
            "");
    final String expected =
        String.join(
            "\n",
            "/*",
            " * Swagger Petstore",
            " */",
            "",
            "/// A tag.",
            "pub struct Tag {",
            "    pub name: String,",
            "}",
            "");
    assertThat(rewriteDerived(MODEL_PATH, text)).isEqualTo(expected);
  }

  @Test
  void aNameUsedOnlyAsAPathSegmentIsNotImported() {
    final String text =
        String.join(
            "\n",
            "/*",
            " */",
            "",
            "/// Reads a pet.",
            "pub struct Pet {",
            "    pub owner: Option<Owner>,",
            "}",
            "",
            "impl Pet {",
            "    fn read<'de, D>(d: D) -> Result<Self, D::Error> {",
            "        use serde::de::Error;",
            "        Err(D::Error::custom(\"Error in a string\"))",
            "    }",
            "}",
            "");
    final String expected =
        String.join(
            "\n",
            "/*",
            " */",
            "",
            "use super::Owner;",
            "",
            "/// Reads a pet.",
            "pub struct Pet {",
            "    pub owner: Option<Owner>,",
            "}",
            "",
            "impl Pet {",
            "    fn read<'de, D>(d: D) -> Result<Self, D::Error> {",
            "        use serde::de::Error;",
            "        Err(D::Error::custom(\"Error in a string\"))",
            "    }",
            "}",
            "");
    assertThat(rewriteDerived(MODEL_PATH, text)).isEqualTo(expected);
  }

  /* A field's type after its colon is a bare use, so the type needs its import; only a path segment after :: is not. */
  @Test
  void aFieldTypeAfterAColonIsAUseOfItsImport() {
    final String text =
        String.join(
            "\n",
            "/*",
            " */",
            "",
            "/// Reads a pet.",
            "pub struct Pet {",
            "    pub owner: Owner,",
            "}",
            "");
    final String expected =
        String.join(
            "\n",
            "/*",
            " */",
            "",
            "use super::Owner;",
            "",
            "/// Reads a pet.",
            "pub struct Pet {",
            "    pub owner: Owner,",
            "}",
            "");
    assertThat(rewriteDerived(MODEL_PATH, text)).isEqualTo(expected);
  }

  /** Derives the imports of a claimed file the way the post-process pass does, then rewrites it. */
  private static String rewriteDerived(final String path, final String text) {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    final ImportDeriver deriver =
        new ImportDeriver(
            MODEL_TABLE,
            codegen.libraryTypeImports(),
            codegen.neverDropImports(),
            Objects.requireNonNull(codegen.importDelimiters(path)));
    return codegen.rewriteImportBlock(path, text, deriver.derive(text));
  }

    private static String healthApi(String name, String spec) throws IOException {
        final Path out = Path.of("target", "rust-api-imports", name).toAbsolutePath();
        final Path file = Files.createTempFile("rust-imports", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, file.toString());
        return Files.readString(out.resolve("src/api/health_api.rs"), StandardCharsets.UTF_8);
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's literal")
  void enumKindsMapToLiterals() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  @Test
  @DisplayName("a number enum is written with a hand-written serde impl, not a rename attribute")
  void aNumberEnumUsesAHandWrittenSerdeImpl() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/rust/src/models/allowance.rs"));
    assertThat(model).contains("impl serde::Serialize for AllowanceWeightEnum");
    assertThat(model).doesNotContain("serde(rename = 1.0)");
  }

  // Hardening (#311): a HashSet needs Hash and Eq on its item, and a model derives them only when every field does.
  @Test
  @DisplayName("a model named String takes the Model prefix, so it never shadows the std type")
  void aModelNamedLikeAPrimitiveGetsThePrefix() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    assertEquals("ModelString", codegen.toModelName("String"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  /** A uri property with a default names the default once in its serde attribute, so the struct compiles. */
  @Test
  void aUriPropertyWithADefaultNamesTheDefaultOnce() throws IOException {
    final String spec = String.join(
        "\n",
        "openapi: 3.0.3",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  schemas:",
        "    Settings:",
        "      type: object",
        "      properties:",
        "        logo:",
        "          type: string",
        "          format: uri",
        "          default: https://example.com/logo.png",
        "");
    final Path out = Path.of("target", "rust-uri-default").toAbsolutePath();
    final Path file = Files.createTempFile("rust-uri-default", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model = Files.readString(out.resolve("src/models/settings.rs"), StandardCharsets.UTF_8);
    final String attribute = model.substring(model.lastIndexOf("#[serde(", model.indexOf("pub logo:")), model.indexOf("pub logo:"));
    assertThat(Pattern.compile("\\bdefault\\b(?!\\s*=)").matcher(attribute).results().count()).isZero();
  }
  /** A spec with one schema per model decision the templates print. */
  private static final String MODEL_SPEC = String.join(
      "\n",
      "openapi: 3.1.0",
      "info: {title: t, version: '1'}",
      "paths: {}",
      "components:",
      "  schemas:",
      "    Availability:",
      "      type: string",
      "      enum: [Available, on-hold]",
      "    Label:",
      "      type: object",
      "      required: [text]",
      "      properties:",
      "        text: {type: string}",
      "    Measurement:",
      "      type: object",
      "      properties:",
      "        value: {type: number}",
      "    Result:",
      "      type: object",
      "      properties:",
      "        text: {type: string}",
      "    String:",
      "      type: object",
      "      properties:",
      "        text: {type: string}",
      "    Settings:",
      "      type: object",
      "      properties:",
      "        type: {type: string, default: basic}",
      "        availability: {$ref: '#/components/schemas/Availability', default: on-hold}",
      "        ratio: {type: number, default: 2}",
      "        flags: {type: integer, enum: [1, 2]}",
      "        modes:",
      "          type: array",
      "          items: {type: string, enum: [low, high]}",
      "          default: [low, high]",
      "        level:",
      "          oneOf:",
      "            - {type: string}",
      "            - {type: integer, format: int64}",
      "          default: 7",
      "        labels:",
      "          type: array",
      "          uniqueItems: true",
      "          items: {$ref: '#/components/schemas/Label'}",
      "        measurements:",
      "          type: array",
      "          uniqueItems: true",
      "          items: {$ref: '#/components/schemas/Measurement'}",
      "        result: {$ref: '#/components/schemas/Result'}",
      "    Address:",
      "      type: object",
      "      required: [ip]",
      "      properties:",
      "        ip: {type: string, format: ipv4}",
      "    Either:",
      "      oneOf:",
      "        - {$ref: '#/components/schemas/Label'}",
      "        - {$ref: '#/components/schemas/Measurement'}",
      "    Outcome:",
      "      type: object",
      "      required: [either]",
      "      properties:",
      "        either: {$ref: '#/components/schemas/Either'}",
      "    FilterExpression:",
      "      oneOf:",
      "        - {$ref: '#/components/schemas/FilterNot'}",
      "        - {type: string}",
      "    FilterNot:",
      "      type: object",
      "      required: [not]",
      "      properties:",
      "        not: {$ref: '#/components/schemas/FilterExpression'}",
      "    Holder:",
      "      type: object",
      "      properties:",
      "        signers:",
      "          type: array",
      "          items:",
      "            type: array",
      "            items: {type: string, enum: [email]}",
      "");

  private static String model(final String file) throws IOException {
    final Path out = Path.of("target", "rust-models", file).toAbsolutePath();
    final Path spec = Files.createTempFile("rust-models", ".yaml");
    Files.writeString(spec, MODEL_SPEC, StandardCharsets.UTF_8);
    ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, spec.toString());
    return Files.readString(out.resolve("src/models/" + file + ".rs"), StandardCharsets.UTF_8);
  }

  @Test
  void aPropertyClosingACycleThroughAUnionVariantIsBoxed() throws IOException {
    assertThat(model("filter_not")).contains("pub not: Box<FilterExpression>,");
  }

  @Test
  void anArrayOfArraysOfAnInlineEnumKeepsBothLevels() throws IOException {
    assertThat(model("holder")).contains("Vec<Vec<HolderSignersEnum>>", "pub enum HolderSignersEnum {");
  }

  @Test
  void anInlineEnumIsNamedAfterItsModelAndProperty() throws IOException {
    assertThat(model("settings"))
        .contains("pub enum SettingsFlagsEnum {", "Number1 = 1,", "pub enum SettingsModesEnum {");
  }

  @Test
  void aKeywordPropertyIsARawIdentifierAndItsFunctionsDropThePrefix() throws IOException {
    assertThat(model("settings"))
        .contains("pub r#type: Option<String>,", "fn default_type() -> Option<String> {",
            "pub fn with_type(");
  }

  @Test
  void aDefaultIsWrittenAsAValueOfTheFieldsType() throws IOException {
    assertThat(model("settings"))
        .contains("Some(String::from(\"basic\"))", "Some(Availability::OnHold)", "Some(2.0)",
            "Some(vec![SettingsModesEnum::Low, SettingsModesEnum::High])", "Some(SettingsLevel::I64(7))");
  }

  @Test
  void aUniqueItemsArrayIsASetUnlessItsItemCannotBeHashed() throws IOException {
    assertThat(model("settings"))
        .contains("pub labels: Option<std::collections::HashSet<Label>>,",
            "pub measurements: Option<Vec<Measurement>>,");
  }

  @Test
  void aModelDerivesHashOnlyWhenEveryFieldCanBeHashed() throws IOException {
    assertThat(model("label")).contains("Eq, Hash,");
    assertThat(model("measurement")).doesNotContain("Hash");
    assertThat(model("settings")).contains("PartialEq, serde::Serialize, serde::Deserialize)]\npub struct Settings");
  }

  @Test
  void aModelThatRequiresAValueWithNoDefaultDerivesNone() throws IOException {
    assertThat(model("address")).doesNotContain("Default");
    assertThat(model("outcome")).doesNotContain("Default, serde");
    assertThat(model("label")).contains("Default, serde::Serialize");
  }

  @Test
  void aModelNamedLikeAPreludeItemOrAPrimitiveTakesThePrefix() throws IOException {
    assertThat(model("model_result")).contains("pub struct ModelResult {");
    assertThat(model("model_string")).contains("pub struct ModelString {");
    assertThat(model("settings")).contains("pub result: Option<ModelResult>,");
  }
}
