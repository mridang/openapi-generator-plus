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
import org.openapitools.codegen.CodegenProperty;

class BetterRustCodegenTest {

  @Test
  void anInlineEnumPropertyIsNamedAfterItsModelAndEnum() {
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    model.classname = "AddLobbyMemberRequest";
    final CodegenProperty flags = new CodegenProperty();
    flags.name = "flags";
    flags.isEnum = true;
    flags.isInteger = true;
    flags.enumName = "FlagsEnum";

    new BetterRustCodegen().postProcessModelProperty(model, flags);

    assertThat(flags.vendorExtensions.get("enumTypeName"))
        .isEqualTo("AddLobbyMemberRequestFlagsEnum");
  }

  @Test
  void anInlineIntegerEnumIsFlaggedForTheIntegerEnumPathWhetherOrNotItIsAnArray() {
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    model.classname = "AddLobbyMemberRequest";
    final CodegenProperty flags = new CodegenProperty();
    flags.name = "flags";
    flags.isEnum = true;
    flags.isInteger = true;
    flags.enumName = "FlagsEnum";
    new BetterRustCodegen().postProcessModelProperty(model, flags);
    assertThat(flags.vendorExtensions.get("integerEnum")).isEqualTo(true);

    final CodegenProperty list = new CodegenProperty();
    list.name = "codes";
    list.isEnum = true;
    list.isContainer = true;
    list.enumName = "CodesEnum";
    list.items = new CodegenProperty();
    list.items.isInteger = true;
    new BetterRustCodegen().postProcessModelProperty(model, list);
    assertThat(list.vendorExtensions.get("integerEnum")).isEqualTo(true);

    final CodegenProperty text = new CodegenProperty();
    text.name = "colour";
    text.isEnum = true;
    text.isString = true;
    text.enumName = "ColourEnum";
    new BetterRustCodegen().postProcessModelProperty(model, text);
    assertThat(text.vendorExtensions.get("integerEnum")).isEqualTo(false);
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
  void aComponentDefaultOnAReferencedEnumNamesTheTypedMember() {
    final StringSchema availability = new StringSchema();
    availability.setEnum(List.of("Available", "on-hold"));
    availability.setDefault("on-hold");
    codegen.setOpenAPI(
        new OpenAPI().components(new Components().addSchemas("Availability", availability)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Availability");

    assertThat(codegen.toDefaultValue(reference)).isEqualTo("Availability::OnHold");
  }

  @Test
  void aRawIdentifierDefaultFunctionDropsTheRawPrefix() {
    final CodegenProperty property = propertyNamed("r#type");

    codegen.postProcessModelProperty(new org.openapitools.codegen.CodegenModel(), property);

    assertThat(property.vendorExtensions.get("defaultFnName")).isEqualTo("type");
  }

  /* D60, F866: a default written next to a $ref reaches the property through the shared
   * siblingDefault data, and a referenced string enum names its declared member. */
  @Test
  void aSiblingDefaultOnAReferencedEnumNamesTheTypedMember() {
    final CodegenProperty property = propertyNamed("availability");
    property.vendorExtensions.put("siblingDefault", "on-hold");
    property.vendorExtensions.put("siblingDefaultIsEnum", true);
    property.vendorExtensions.put("siblingDefaultEnumType", "Availability");
    property.vendorExtensions.put("siblingDefaultEnumVar", "OnHold");

    codegen.seedSiblingDefault(property);

    assertThat(property.defaultValue).isEqualTo("Availability::OnHold");
  }

  @Test
  void aSiblingDefaultOnAReferencedStringTakesTheLiteralOfItsType() {
    final CodegenProperty property = propertyNamed("label");
    property.isString = true;
    property.vendorExtensions.put("siblingDefault", "a\"b");
    property.vendorExtensions.put("siblingDefaultIsEnum", false);

    codegen.seedSiblingDefault(property);

    assertThat(property.defaultValue).isEqualTo("String::from(\"a\\\"b\")");
  }

  @Test
  void aSiblingDefaultOnAReferencedNumberGetsADecimalPoint() {
    final CodegenProperty property = propertyNamed("ratio");
    property.isNumber = true;
    property.vendorExtensions.put("siblingDefault", "2");
    property.vendorExtensions.put("siblingDefaultIsEnum", false);

    codegen.seedSiblingDefault(property);

    assertThat(property.defaultValue).isEqualTo("2.0");
  }

  @Test
  void aPropertyWithoutASiblingDefaultKeepsItsOwnDefault() {
    final CodegenProperty property = propertyNamed("label");
    property.defaultValue = "String::from(\"x\")";

    codegen.seedSiblingDefault(property);

    assertThat(property.defaultValue).isEqualTo("String::from(\"x\")");
  }

  private static CodegenProperty propertyNamed(final String name) {
    final CodegenProperty property = new CodegenProperty();
    property.name = name;
    property.baseName = name;
    return property;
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
  void anArrayOfAnInlineEnumIsAVecOfTheModelsEnum() {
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
    final BetterRustCodegen codegen = new BetterRustCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertFalse(property.isEnum);
    org.junit.jupiter.api.Assertions.assertEquals("Vec<DefaultsModesEnum>", property.dataType);
    org.junit.jupiter.api.Assertions.assertTrue(
        property.defaultValue.contains("DefaultsModesEnum::Low"), property.defaultValue);
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel { string: Some(\"high\".to_string()), ..Default::default() }", codegen.formatUnionDefault("ReadingLevel", 0, "String", "\"high\".to_string()"));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel { i64: Some(7), ..Default::default() }", codegen.formatUnionDefault("ReadingLevel", 1, "i64", "7"));
  }

  @Test
  void aOneOfDefaultIsTheEnumVariantThatHoldsTheValue() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "FixedRc10Default::String(String::from(\"auto\"))",
        codegen.formatUnionDefault("FixedRc10Default", 1, "String", "String::from(\"auto\")", false));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel::I64(7)", codegen.formatUnionDefault("ReadingLevel", 1, "i64", "7", false));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel::VecString(vec![])",
        codegen.formatUnionDefault("ReadingLevel", 0, "Vec<String>", "vec![]", false));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterRustCodegen().formatUnionDefault("ReadingLevel", 0, "Vec<String>", "vec![]"));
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

  @Test
  void aStructHoldingAUnionAsARequiredValueLosesItsDefaultDerive() {
    final org.openapitools.codegen.CodegenProperty required =
        new org.openapitools.codegen.CodegenProperty();
    required.complexType = "AdoptionResult";
    required.isNullable = false;
    required.isContainer = false;
    final org.openapitools.codegen.CodegenModel union = new org.openapitools.codegen.CodegenModel();
    union.classname = "AdoptionResult";
    union.oneOf = new java.util.TreeSet<>(List.of("ApprovedAdoption", "RejectedAdoption"));
    final org.openapitools.codegen.CodegenModel outcome = new org.openapitools.codegen.CodegenModel();
    outcome.classname = "AdoptionOutcome";
    outcome.requiredVars = new java.util.ArrayList<>(List.of(required));
    final org.openapitools.codegen.CodegenModel plain = new org.openapitools.codegen.CodegenModel();
    plain.classname = "Plain";
    plain.requiredVars = new java.util.ArrayList<>();
    final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
    models.setModels(
        List.of(modelMap(union), modelMap(outcome), modelMap(plain)));

    org.junit.jupiter.api.Assertions.assertEquals(
        java.util.Set.of("AdoptionResult", "AdoptionOutcome"),
        BetterRustCodegen.modelsWithoutDefault(Map.of("models", models)));
  }

  @Test
  void aRequiredFieldOfATypeWithoutADefaultKeepsItsModelFromDerivingDefault() {
    final org.openapitools.codegen.CodegenModel holder = new org.openapitools.codegen.CodegenModel();
    holder.classname = "Holder";
    final CodegenProperty address = new CodegenProperty();
    address.dataType = "std::net::Ipv4Addr";
    holder.requiredVars = new java.util.ArrayList<>(List.of(address));
    final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
    models.setModels(List.of(modelMap(holder)));

    assertEquals(Set.of("Holder"), BetterRustCodegen.modelsWithoutDefault(Map.of("models", models)));
  }

  @Test
  void aDiscriminatorWithNoValueToWriteIsAnOrdinaryField() {
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    final CodegenProperty empty = new CodegenProperty();
    empty.isDiscriminator = true;
    empty.defaultValue = "";
    final CodegenProperty valued = new CodegenProperty();
    valued.isDiscriminator = true;
    valued.defaultValue = "\"a\"";
    model.requiredVars = new java.util.ArrayList<>(List.of(empty, valued));
    BetterRustCodegen.clearEmptyDiscriminators(model);
    assertEquals(false, empty.isDiscriminator);
    assertEquals(true, valued.isDiscriminator);
  }

  private static org.openapitools.codegen.model.ModelMap modelMap(
      final org.openapitools.codegen.CodegenModel model) {
    final org.openapitools.codegen.model.ModelMap map = new org.openapitools.codegen.model.ModelMap();
    map.setModel(model);
    return map;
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
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterRustCodegen codegen = new BetterRustCodegen();
    assertEquals("i64", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("i64", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("f64", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("bool", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("String", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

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
  void aModelOfStringsIsHashableAndAModelHoldingAFloatIsNot() {
    final Set<String> hashable =
        BetterRustCodegen.hashableModelNames(
            List.of(
                modelOf("Label", typed("text", "String")),
                modelOf("Measurement", typed("value", "f64"))));

    assertThat(hashable).containsExactly("Label");
  }

  @Test
  void aUniqueItemsArrayOfAModelWithAFloatBecomesAVecAndOneOfStringsStaysASet() {
    final List<org.openapitools.codegen.CodegenModel> models =
        List.of(
            modelOf("Label", typed("text", "String")),
            modelOf("Measurement", typed("value", "f64")));
    final Set<String> hashable = BetterRustCodegen.hashableModelNames(models);
    final CodegenProperty measurements =
        uniqueArrayOf("measurements", "Measurement", "std::collections::HashSet<Measurement>");
    final CodegenProperty labels =
        uniqueArrayOf("labels", "Label", "std::collections::HashSet<Label>");

    BetterRustCodegen.keepUniqueSetOnlyIfHashable(measurements, hashable);
    BetterRustCodegen.keepUniqueSetOnlyIfHashable(labels, hashable);

    assertThat(measurements.dataType).isEqualTo("Vec<Measurement>");
    assertThat(labels.dataType).isEqualTo("std::collections::HashSet<Label>");
  }

  @Test
  void aModelHoldingAUniqueItemsArrayDerivesNeitherHashNorEq() {
    final List<org.openapitools.codegen.CodegenModel> models =
        List.of(
            modelOf("Label", typed("text", "String")),
            modelOf(
                "Ranking",
                uniqueArrayOf("labels", "Label", "std::collections::HashSet<Label>")));

    assertThat(BetterRustCodegen.hashableModelNames(models)).containsExactly("Label");
  }

  @Test
  void aUnionOfHashableMembersIsHashableEvenWhenItsSchemaAllowsOtherProperties() {
    final org.openapitools.codegen.CodegenModel union = modelOf("AdoptionResult");
    union.oneOf = Set.of("Label");
    union.isAdditionalPropertiesTrue = true;
    final List<org.openapitools.codegen.CodegenModel> models =
        List.of(modelOf("Label", typed("text", "String")), union);

    assertThat(BetterRustCodegen.hashableModelNames(models))
        .containsExactlyInAnyOrder("Label", "AdoptionResult");
  }

  private static org.openapitools.codegen.CodegenModel modelOf(
      final String name, final CodegenProperty... vars) {
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    model.classname = name;
    model.vars.addAll(List.of(vars));
    return model;
  }

  private static CodegenProperty typed(final String name, final String dataType) {
    final CodegenProperty property = new CodegenProperty();
    property.name = name;
    property.dataType = dataType;
    return property;
  }

  private static CodegenProperty uniqueArrayOf(
      final String name, final String item, final String dataType) {
    final CodegenProperty property = typed(name, dataType);
    property.isArray = true;
    property.setUniqueItems(true);
    property.items = typed(name + "Item", item);
    return property;
  }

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
}
