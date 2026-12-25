package io.github.mridang.codegen.generators.rust;

import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.assertj.core.api.Assertions.assertThat;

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

  @Test
  void theOptionsModuleIsDeclaredOnlyInAnApiFolderThatHasOptions(@TempDir final Path tempDir) throws IOException {
    final Path api = Files.createDirectories(tempDir.resolve("api"));
    final Path models = Files.createDirectories(tempDir.resolve("models"));
    assertEquals(List.of(), BetterRustCodegen.optionsModuleDeclarations(api));
    Files.createDirectories(api.resolve("options"));
    Files.createDirectories(models.resolve("options"));
    assertEquals(List.of("pub mod options;"), BetterRustCodegen.optionsModuleDeclarations(api));
    assertEquals(List.of(), BetterRustCodegen.optionsModuleDeclarations(models));
  }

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
    assertThat(codegen.toParamName("omit_headers")).isEqualTo("omit_headers_param");
    assertThat(codegen.toParamName("request_url")).isEqualTo("request_url_param");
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
    assertThat(configured.additionalProperties().get("homepageUrl")).isEqualTo("https://example.com/repo");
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

  private static final String HEALTH_PING_SPEC =
      """
                                                   openapi: 3.0.3
                                                   info:
                                                     title: Probe
                                                     version: 1.0.0
                                                   paths:
                                                     /ping:
                                                       get:
                                                         operationId: ping
                                                         tags: [Health]
                                                         responses:
                                                           '200':
                                                             description: ok
                                                             content:
                                                               text/plain:
                                                                 schema:
                                                                   type: string
                                                   """;

  private static final String HEALTH_MODEL_SPEC =
      """
                                                    openapi: 3.0.3
                                                    info:
                                                      title: Probe
                                                      version: 1.0.0
                                                    paths:
                                                      /pet:
                                                        get:
                                                          operationId: getPet
                                                          tags: [Health]
                                                          responses:
                                                            '200':
                                                              description: ok
                                                              content:
                                                                application/json:
                                                                  schema:
                                                                    $ref: '#/components/schemas/Pet'
                                                    components:
                                                      schemas:
                                                        Pet:
                                                          type: object
                                                          properties:
                                                            name:
                                                              type: string
                                                    """;

    @Test
    void anApiImportsOnlyTheSerializersAndModelsItsOperationsUse() throws IOException {
        final String plain = healthApi("ping-only", HEALTH_PING_SPEC);
        assertThat(plain).doesNotContain("use crate::models::*;", "use crate::object_serializer;", "use crate::value_serializer;");
        final String modelled = healthApi("with-model", HEALTH_MODEL_SPEC);
        assertThat(modelled).contains("use crate::models::*;");
        assertThat(modelled).doesNotContain("use crate::object_serializer;", "use crate::value_serializer;");
    }

    private static String healthApi(String name, String spec) throws IOException {
        final Path out = Path.of("build", "rust-api-imports", name).toAbsolutePath();
        final Path file = Files.createTempFile("rust-imports", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, file.toString());
        return Files.readString(out.resolve("src/api/health_api.rs"), StandardCharsets.UTF_8);
    }

  private static final String SIBLING_SPEC =
      """
                                             openapi: 3.0.3
                                             info:
                                               title: Probe
                                               version: 1.0.0
                                             paths:
                                               /pet:
                                                 get:
                                                   operationId: getPet
                                                   tags: [Health]
                                                   responses:
                                                     '200':
                                                       description: ok
                                                       content:
                                                         application/json:
                                                           schema:
                                                             $ref: '#/components/schemas/Pet'
                                             components:
                                               schemas:
                                                 Owner:
                                                   type: object
                                                   properties:
                                                     name:
                                                       type: string
                                                 Message:
                                                   type: object
                                                   properties:
                                                     text:
                                                       type: string
                                                 Pet:
                                                   type: object
                                                   properties:
                                                     owner:
                                                       $ref: '#/components/schemas/Owner'
                                                     kind:
                                                       type: string
                                                       enum: [Message, other]
                                             """;

  @Test
  @DisplayName("a model imports the siblings its types name, never itself and never a sibling named only by an enum variant")
  void aModelImportsOnlyTheSiblingsItsTypesName() throws IOException {
    final Path out = Path.of("build", "rust-sibling-imports").toAbsolutePath();
    final Path file = Files.createTempFile("rust-sibling", ".yaml");
    Files.writeString(file, SIBLING_SPEC, StandardCharsets.UTF_8);
    ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String pet = Files.readString(out.resolve("src/models/pet.rs"), StandardCharsets.UTF_8);
    assertThat(pet).contains("use super::Owner;").doesNotContain("use super::Pet;", "use super::Message;");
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
    final String spec =
        """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Settings:
                              type: object
                              properties:
                                logo:
                                  type: string
                                  format: uri
                                  default: https://example.com/logo.png
                        """;
    final Path out = Path.of("build", "rust-uri-default").toAbsolutePath();
    final Path file = Files.createTempFile("rust-uri-default", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("rust-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model = Files.readString(out.resolve("src/models/settings.rs"), StandardCharsets.UTF_8);
    final String attribute = model.substring(model.lastIndexOf("#[serde(", model.indexOf("pub logo:")), model.indexOf("pub logo:"));
    assertThat(Pattern.compile("\\bdefault\\b(?!\\s*=)").matcher(attribute).results().count()).isZero();
  }

  /** A spec with one schema per model decision the templates print. */
  private static final String MODEL_SPEC =
      """
                                           openapi: 3.1.0
                                           info: {title: t, version: '1'}
                                           paths: {}
                                           components:
                                             schemas:
                                               Availability:
                                                 type: string
                                                 enum: [Available, on-hold]
                                               Label:
                                                 type: object
                                                 required: [text]
                                                 properties:
                                                   text: {type: string}
                                               Measurement:
                                                 type: object
                                                 properties:
                                                   value: {type: number}
                                               Result:
                                                 type: object
                                                 properties:
                                                   text: {type: string}
                                               String:
                                                 type: object
                                                 properties:
                                                   text: {type: string}
                                               Settings:
                                                 type: object
                                                 properties:
                                                   type: {type: string, default: basic}
                                                   availability: {$ref: '#/components/schemas/Availability', default: on-hold}
                                                   ratio: {type: number, default: 2}
                                                   flags: {type: integer, enum: [1, 2]}
                                                   modes:
                                                     type: array
                                                     items: {type: string, enum: [low, high]}
                                                     default: [low, high]
                                                   level:
                                                     oneOf:
                                                       - {type: string}
                                                       - {type: integer, format: int64}
                                                     default: 7
                                                   labels:
                                                     type: array
                                                     uniqueItems: true
                                                     items: {$ref: '#/components/schemas/Label'}
                                                   measurements:
                                                     type: array
                                                     uniqueItems: true
                                                     items: {$ref: '#/components/schemas/Measurement'}
                                                   result: {$ref: '#/components/schemas/Result'}
                                               Address:
                                                 type: object
                                                 required: [ip]
                                                 properties:
                                                   ip: {type: string, format: ipv4}
                                               Either:
                                                 oneOf:
                                                   - {$ref: '#/components/schemas/Label'}
                                                   - {$ref: '#/components/schemas/Measurement'}
                                               Outcome:
                                                 type: object
                                                 required: [either]
                                                 properties:
                                                   either: {$ref: '#/components/schemas/Either'}
                                               FilterExpression:
                                                 oneOf:
                                                   - {$ref: '#/components/schemas/FilterNot'}
                                                   - {type: string}
                                               FilterNot:
                                                 type: object
                                                 required: [not]
                                                 properties:
                                                   not: {$ref: '#/components/schemas/FilterExpression'}
                                               Method:
                                                 type: object
                                                 required: [type]
                                                 properties:
                                                   type: {type: string}
                                                   fallback: {$ref: '#/components/schemas/Method'}
                                                 discriminator:
                                                   propertyName: type
                                                   mapping:
                                                     email: '#/components/schemas/EmailMethod'
                                               EmailMethod:
                                                 allOf:
                                                   - {$ref: '#/components/schemas/Method'}
                                                   - type: object
                                                     properties:
                                                       address: {type: string}
                                               Calm:
                                                 type: object
                                                 properties:
                                                   text: {type: string}
                                               Mood:
                                                 type: string
                                                 enum: [calm, loud]
                                               Picker:
                                                 type: object
                                                 properties:
                                                   mode:
                                                     oneOf:
                                                       - {$ref: '#/components/schemas/Mood'}
                                                       - {$ref: '#/components/schemas/Label'}
                                                     default: calm
                                               Holder:
                                                 type: object
                                                 properties:
                                                   signers:
                                                     type: array
                                                     items:
                                                       type: array
                                                       items: {type: string, enum: [email]}
                                           """;

  private static String model(final String file) throws IOException {
    final Path out = Path.of("build", "rust-models", file).toAbsolutePath();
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
  void aSubtypePropertyHoldingItsDiscriminatedBaseIsBoxed() throws IOException {
    assertThat(model("email_method")).contains("pub fallback: Option<Box<Method>>,");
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
  void aUnionDefaultImportsTheVariantTypeItNames() throws IOException {
    assertThat(model("picker"))
        .contains("Some(PickerMode::Mood(Mood::Calm))", "use super::Mood;");
  }

  @Test
  void anEnumMemberThatSharesTheNameOfAModelImportsNoModel() throws IOException {
    assertThat(model("picker")).doesNotContain("use super::Calm;");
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

    /** The default of an array of an inline enum names the enum as the model declares it. */
    @Test
    void anInlineEnumArrayDefaultNamesTheDeclaredEnum(@TempDir Path tmp) throws IOException {
        final String text = ProbeGenerator.generateInlineEnumDefault("rust-plus", tmp);

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("SubmitTicketReplyChannelsEnum::Audio"), text);
        org.junit.jupiter.api.Assertions.assertFalse(text.contains("Reply_channelsEnum"), text);
    }

    @org.junit.jupiter.api.Test
    void aValidationCheckIsSpelledForTheValidatorFile() {
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2"));
            check.put("keyword", "minItems");
            new BetterRustCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("2.0", check.get("checkLimit"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2", "limitDouble", "2.0"));
            check.put("keyword", "minimum");
            new BetterRustCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("2.0", check.get("checkLimit"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("pattern", "a"));
            check.put("keyword", "pattern");
            new BetterRustCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("0.0", check.get("checkLimit"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2"));
            check.put("keyword", "exclusiveMinimum");
            new BetterRustCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("ExclusiveMinimum", check.get("checkKind"));
        }
    }

    private static String argumentForm(String form, String kind, boolean optional) {
        final java.util.Map<String, Object> argument = new java.util.HashMap<>(
                java.util.Map.of("paramName", "pet", "dataType", "Pet", "nullable", optional));
        return String.valueOf(new io.github.mridang.codegen.generators.operation.DecidedArgumentSlot(kind)
                .withSignatureType(argument, type -> type)
                .withSyntax(new BetterRustCodegen().argumentSyntax())
                .slotText()
                .get(form));
    }

    @org.junit.jupiter.api.Test
    void anArgumentIsDeclaredByItsSlot() {
        assertEquals("pet: Pet,", argumentForm("declare", "path", false));
        assertEquals("pet: Pet,", argumentForm("declare", "body", false));
        assertEquals("pet: Option<Pet>,", argumentForm("declare", "body", true));
        assertEquals("", argumentForm("declare", "options", true));
        assertEquals("server: Option<&dyn Pet>,", argumentForm("declareServer", "server", true));
        assertEquals("", argumentForm("declareServer", "path", false));
        assertEquals("options: Option<&Pet>,", argumentForm("declareOptions", "options", true));
        assertEquals("", argumentForm("declareOptions", "body", false));
    }

    @org.junit.jupiter.api.Test
    void anArgumentIsForwardedByItsSlot() {
        assertEquals("pet,", argumentForm("forward", "path", false));
        assertEquals("pet,", argumentForm("forward", "body", true));
        assertEquals("", argumentForm("forward", "server", true));
        assertEquals("server,", argumentForm("forwardServer", "server", true));
        assertEquals("options,", argumentForm("forwardOptions", "options", true));
        assertEquals("", argumentForm("forwardOptions", "path", false));
        assertEquals("pet,", argumentForm("forwardPage", "body", false));
        assertEquals("page_options.as_ref(),", argumentForm("forwardPage", "options", true));
        assertEquals("", argumentForm("forwardPage", "server", true));
    }

    @org.junit.jupiter.api.Test
    void aPaginatorDerivesItsLinesFromTheArguments() {
        assertEquals("let pet = Clone::clone(&pet);", argumentForm("cloneLine", "path", false));
        assertEquals("", argumentForm("cloneLine", "options", true));
        assertEquals("let base_options: Option<Pet> = options.cloned();",
                argumentForm("baseOptionsLine", "options", true));
        assertEquals("let mut page_options = base_options.clone();",
                argumentForm("pageOptionsLine", "options", true));
        assertEquals("", argumentForm("pageOptionsLine", "body", false));
        assertEquals("/// * `options`: Options for query, header, form, and cookie parameters.",
                argumentForm("optionsDoc", "options", true));
        assertEquals("", argumentForm("optionsDoc", "path", false));
    }

    @org.junit.jupiter.api.Test
    void aDocumentedExampleDeclaresAndPassesTheArgumentsBySlot() {
        assertEquals("pet: Pet,", argumentForm("exampleDeclare", "path", false));
        assertEquals("pet: Option<Pet>,", argumentForm("exampleDeclare", "body", true));
        assertEquals("server: Option<&dyn Pet>,", argumentForm("exampleDeclareServer", "server", true));
        assertEquals("options: Option<&Pet>,", argumentForm("exampleDeclareOptions", "options", true));
        assertEquals("pet, ", argumentForm("exampleForward", "body", false));
        assertEquals("", argumentForm("exampleForward", "server", true));
        assertEquals("server, ", argumentForm("exampleForwardServer", "server", true));
        assertEquals("options", argumentForm("exampleForwardOptions", "options", true));
        assertEquals("None, ", argumentForm("exampleNoneServer", "server", true));
        assertEquals("None", argumentForm("exampleNoneOptions", "options", true));
        assertEquals("", argumentForm("exampleNoneOptions", "path", false));
        assertEquals("Pet::new()", argumentForm("exampleNewOptions", "options", true));
        assertEquals("", argumentForm("exampleNewOptions", "path", false));
        assertEquals("Some(&options)", argumentForm("exampleSomeOptions", "options", true));
        assertEquals("", argumentForm("exampleSomeOptions", "server", true));
    }

    @org.junit.jupiter.api.Test
    void aFakeRecordsItsPathArgumentsAndWhetherItGotOptions() {
        assertEquals("{:?},", argumentForm("fakeFormat", "path", false));
        assertEquals("", argumentForm("fakeFormat", "body", false));
        assertEquals(" options={}", argumentForm("fakeFormatOptions", "options", true));
        assertEquals("pet, ", argumentForm("fakeArgument", "path", false));
        assertEquals("options.is_some()", argumentForm("fakeArgumentOptions", "options", true));
        assertEquals("", argumentForm("fakeArgumentOptions", "server", true));
    }

    private static String parameterForm(String form, boolean required) {
        final org.openapitools.codegen.CodegenParameter parameter = new org.openapitools.codegen.CodegenParameter();
        parameter.paramName = "photo";
        parameter.required = required;
        return String.valueOf(io.github.mridang.codegen.generators.operation.DecidedParameter.of(
                        parameter, "String", "Photo", false)
                .withSyntax(new BetterRustCodegen().parameterSyntax())
                .paramText()
                .get(form));
    }

    @org.junit.jupiter.api.Test
    void aRequiredMultipartPartIsReadFromTheOptionsInPlace() {
        assertEquals("", parameterForm("optionalGuard", true));
        assertEquals("opts.photo", parameterForm("partValue", true));
        assertEquals("&opts.photo", parameterForm("partBorrowed", true));
    }

    @org.junit.jupiter.api.Test
    void anOptionalMultipartPartIsReadInsideTheBlockThatBindsIt() {
        assertEquals("opts.photo", parameterForm("optionalGuard", false));
        assertEquals("val", parameterForm("partValue", false));
        assertEquals("val", parameterForm("partBorrowed", false));
    }

    @org.junit.jupiter.api.Test
    void theNoteOnObjectPairsStandsBesideARequiredValueOnly() {
        assertEquals("photo", parameterForm("objectPairsNote", true));
        assertEquals("", parameterForm("objectPairsNote", false));
    }

    private static String fieldForm(String form, boolean required) {
        final CodegenProperty property = new CodegenProperty();
        property.name = "label";
        property.dataType = "String";
        property.required = required;
        return String.valueOf(new io.github.mridang.codegen.generators.model.DecidedProperty(
                        property, new BetterRustCodegen().fieldSyntax())
                .fieldText()
                .get(form));
    }

    @org.junit.jupiter.api.Test
    void aRequiredFieldIsAConstructorParameterAndIsAssignedAsGiven() {
        assertEquals("label: String, ", fieldForm("constructorParameter", true));
        assertEquals("label", fieldForm("assignedValue", true));
    }

    @org.junit.jupiter.api.Test
    void anOptionalFieldIsNoConstructorParameterAndIsAssignedAsSome() {
        assertEquals("", fieldForm("constructorParameter", false));
        assertEquals("Some(label)", fieldForm("assignedValue", false));
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "a \\\"b\\\" c's */ d ]]> $e #{f} \\\\g",
        new BetterRustCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

    /** The unit tests start an in-process TLS server, so a client that asks for them alone needs its crate (#637). */
    @Test
    void theUnitTestsAloneDeclareTheCrateTheirServerNeeds(@org.junit.jupiter.api.io.TempDir final java.nio.file.Path out)
            throws java.io.IOException {
        io.github.mridang.codegen.generators.ProbeGenerator.generate(
                "rust-plus", java.util.Map.of("skipFormatter", "true", "generateUnitTests", "true"), out);
        final String manifest = java.nio.file.Files.readString(out.resolve("Cargo.toml"));
        org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.exists(out.resolve("tests/raw_server.rs")));
        org.junit.jupiter.api.Assertions.assertTrue(manifest.contains("rustls = {"), manifest);
        org.junit.jupiter.api.Assertions.assertFalse(manifest.contains("testcontainers"), manifest);
    }
}
