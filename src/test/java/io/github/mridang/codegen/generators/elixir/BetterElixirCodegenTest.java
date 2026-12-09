package io.github.mridang.codegen.generators.elixir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import io.github.mridang.codegen.generators.ProbeGenerator;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class BetterElixirCodegenTest {

  /* A mix version must be semver; an info.version that is not (Discord's "10") keeps the default. */
  @Test
  void aNonSemverInfoVersionDoesNotReachTheMixProject(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(spec, "openapi: 3.1.0\ninfo:\n  title: T\n  version: \"10\"\n");
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    codegen.setInputSpec(spec.toString());
    codegen.processOpts();
    assertThat(codegen.additionalProperties()).containsEntry("packageVersion", "1.0.0");
  }

  @Test
  void quotesAndEscapesAnApiKeyNameSoItCannotBreakTheLiteral() {
    assertThat(BetterElixirCodegen.toElixirStringLiteral("X-Api-Key")).isEqualTo("\"X-Api-Key\"");
    assertThat(BetterElixirCodegen.toElixirStringLiteral("X-Api\"Key\\"))
        .isEqualTo("\"X-Api\\\"Key\\\\\"");
    assertThat(BetterElixirCodegen.toElixirStringLiteral("a\nb\tc"))
        .isEqualTo("\"a\\nb\\tc\"");
  }

  @Test
  void escapesTheInterpolationOpenerAndKeepsADollarLiteral() {
    assertThat(BetterElixirCodegen.toElixirStringLiteral("#{x}")).isEqualTo("\"\\#{x}\"");
    assertThat(BetterElixirCodegen.toElixirStringLiteral("$apiKey")).isEqualTo("\"$apiKey\"");
  }

  @Test
  void leavesAUrlUntouchedAndTurnsAMissingValueIntoAnEmptyLiteral() {
    assertThat(BetterElixirCodegen.toElixirStringLiteral("https://auth.example.com/token?a=b&c=d"))
        .isEqualTo("\"https://auth.example.com/token?a=b&c=d\"");
    assertThat(BetterElixirCodegen.toElixirStringLiteral(null)).isEqualTo("\"\"");
  }

  @Test
  void neutralisesTheInterpolationOpenerInProse() {
    assertThat(new BetterElixirCodegen().escapeUnsafeCharacters("a #{b} c"))
        .isEqualTo("a \\#{b} c");
    assertThat(BetterElixirCodegen.toHeredocText("a\\b #{c}")).isEqualTo("a\\\\b \\#{c}");
    assertThat(BetterElixirCodegen.toHeredocText(null)).isEmpty();
  }

  @Test
  void percentEncodesAnEnumWireValueAndPrefixesANumber() {
    assertThat(BetterElixirCodegen.toEnumWireToken("\"o'clock\"")).isEqualTo("o%27clock");
    assertThat(BetterElixirCodegen.toEnumWireToken("\"a\\\\b\"")).isEqualTo("a%5Cb");
    assertThat(BetterElixirCodegen.toEnumWireToken("\"In-Stock\"")).isEqualTo("In-Stock");
    assertThat(BetterElixirCodegen.toEnumWireToken("3")).isEqualTo("#3");
  }

  @Test
  void qualifiesABareModelAliasToItsStructTypespec() {
    assertThat(BetterElixirCodegen.toModuleTypespec("Tag", "Client"))
        .isEqualTo("Client.Models.Tag.t()");
    assertThat(BetterElixirCodegen.toModuleTypespec("[Tag]", "Client"))
        .isEqualTo("[Client.Models.Tag.t()]");
    assertThat(BetterElixirCodegen.toModuleTypespec("integer()", "Client")).isEqualTo("integer()");
    assertThat(BetterElixirCodegen.toModuleTypespec(null, "Client")).isEmpty();
  }

  @Test
  void loadsTheReservedWordListAndMapsTheStdlibTypes() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    assertThat(codegen.reservedWords()).contains("def", "end", "nil", "true", "false");
    assertThat(codegen.typeMapping()).containsEntry("string", "String.t()")
        .containsEntry("time", "Time.t()").containsEntry("duration", "Duration.t()");
  }

  @Test
  void suffixesAParameterNamedLikeABindingTheOperationMakesItself() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    for (final String bound :
        new String[] {
          "api", "opts", "options", "auth", "path", "server", "call", "timeout", "headers",
          "max_retries"
        }) {
      assertThat(codegen.toParamName(bound)).isEqualTo(bound + "_param");
    }
    assertThat(codegen.toParamName("petId")).isEqualTo("pet_id");
  }

  @Test
  void carriesTheNamedExamplesOfAnOptionalParameterIntoItsOptionsDocs() {
    final CodegenParameter parameter = new CodegenParameter();
    parameter.vendorExtensions = new HashMap<>();
    final Map<String, Object> example = new HashMap<>();
    example.put("summary", "Only #{open} ones");
    example.put("value", "open");
    parameter.vendorExtensions.put("pluralExamples", List.of(example));

    assertThat(BetterElixirCodegen.toExampleDocs(parameter))
        .containsExactly(Map.of("summary", "Only \\#{open} ones", "value", "open"));
    assertThat(BetterElixirCodegen.toExampleDocs(new CodegenParameter())).isEmpty();
  }

  @Test
  void readsTheNamedExamplesFromTheParameterBeforeTheSharedPassCopiesThem() {
    final CodegenParameter parameter = new CodegenParameter();
    final io.swagger.v3.oas.models.examples.Example example =
        new io.swagger.v3.oas.models.examples.Example();
    example.setSummary("Sold pets");
    example.setValue("sold");
    parameter.examples = new java.util.LinkedHashMap<>();
    parameter.examples.put("sold", example);

    assertThat(BetterElixirCodegen.toExampleDocs(parameter))
        .hasSize(1)
        .allSatisfy(
            doc -> {
              assertThat(doc).containsEntry("summary", "Sold pets");
              assertThat(doc).containsEntry("value", "sold");
            });
  }

  @Test
  void mintsAnOptionsStructForEveryOperation() {
    assertThat(new BetterElixirCodegen().mintsOptionsForEveryOperation()).isTrue();
  }

  @Test
  void writesAPropertyAsADefaultedPairWhenItHasADefaultOrASiblingEnumDefault() {
    final CodegenProperty plain = new CodegenProperty();
    plain.vendorExtensions = new HashMap<>();
    assertThat(BetterElixirCodegen.hasStructDefault(plain)).isFalse();

    final CodegenProperty defaulted = new CodegenProperty();
    defaulted.vendorExtensions = new HashMap<>();
    defaulted.defaultValue = "3";
    assertThat(BetterElixirCodegen.hasStructDefault(defaulted)).isTrue();

    final CodegenProperty sibling = new CodegenProperty();
    sibling.vendorExtensions = new HashMap<>();
    sibling.vendorExtensions.put("siblingDefaultIsEnum", true);
    assertThat(BetterElixirCodegen.hasStructDefault(sibling)).isTrue();

    final CodegenProperty siblingNotEnum = new CodegenProperty();
    siblingNotEnum.vendorExtensions = new HashMap<>();
    siblingNotEnum.vendorExtensions.put("siblingDefaultIsEnum", false);
    assertThat(BetterElixirCodegen.hasStructDefault(siblingNotEnum)).isFalse();
  }

  @Test
  void reportsOnlyTheConstraintHelpersTheChecksCall() {
    final Map<String, Object> view = new HashMap<>();
    view.put("checks", List.of(Map.of("isMinLength", true), Map.of("isMultipleOf", true)));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(view));

    assertThat(BetterElixirCodegen.constraintHelperUse(List.of(model)))
        .containsEntry("elixirConstraintHasPattern", false)
        .containsEntry("elixirConstraintHasMultipleOf", true)
        .containsEntry("elixirConstraintHasMinSize", true)
        .containsEntry("elixirConstraintHasMaxSize", false);
    assertThat(BetterElixirCodegen.constraintHelperUse(null))
        .containsEntry("elixirConstraintHasPattern", false)
        .containsEntry("elixirConstraintHasMinSize", false);
  }

  @Test
  void anArrayOfAnInlineEnumDefaultsToItsAtomList() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    modes.setDefault(java.util.List.of("low", "high"));
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));

    final org.openapitools.codegen.CodegenProperty property =
        codegen.fromProperty("modes", modes, false, false);

    org.junit.jupiter.api.Assertions.assertEquals("[:low, :high]", property.defaultValue);
    org.junit.jupiter.api.Assertions.assertEquals(
        true, property.vendorExtensions.get("containerDefault"));
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "\"high\"", codegen.formatUnionDefault("ReadingLevel", 0, "String", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "7", codegen.formatUnionDefault("ReadingLevel", 1, "integer", "7"));
  }

  @Test
  void thePetTestFakeIsTheOperationsOfThePetGroupWhereverItSitsInTheSpec() {
    final Map<String, Object> pet = Map.of("classname", "PetApi");
    final Map<String, Object> store = Map.of("classname", "StoreApi");
    final HashMap<String, Object> objs = new HashMap<>();
    objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", store), Map.of("operations", pet))));

    new BetterElixirCodegen().postProcessSupportingFileData(objs);

    assertThat(objs.get("petGroup")).isSameAs(pet);
  }

  /* Credo reads the directive on the line above, indented like the line it covers. */
  @Test
  void aLongLineInLibIsMarkedForNextLineWithItsIndentation() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    String longLine = "    " + "x".repeat(130);

    assertThat(codegen.markLongLine("lib/sdk/api.ex", List.of("defmodule Sdk do", longLine), 1))
        .containsExactly(
            "defmodule Sdk do",
            "    # credo:disable-for-next-line Credo.Check.Readability.MaxLineLength",
            longLine);
  }

  @Test
  void aLongLineAlreadyMarkedIsLeftAsItIs() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    List<String> lines =
        List.of(
            "    # credo:disable-for-next-line Credo.Check.Readability.MaxLineLength",
            "    " + "x".repeat(130));

    assertThat(codegen.markLongLine("lib/sdk/api.ex", lines, 1)).isEqualTo(lines);
  }

  /* Credo does not measure heredocs: a mark there would become part of the documentation. */
  @Test
  void aLongLineInsideAHeredocIsNotMarked() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    List<String> lines = List.of("  @doc \"\"\"", "  " + "x".repeat(130), "  \"\"\"");

    assertThat(codegen.markLongLine("lib/sdk/tier.ex", lines, 1)).isEqualTo(lines);
  }

  /* Credo does not measure strings or sigils, so a line long only because of one is not marked. */
  @Test
  void aLineLongOnlyBecauseOfAStringOrSigilIsNotMarked() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    List<String> string = List.of("    x = \"" + "a".repeat(130) + "\"");
    List<String> sigil = List.of("               ~s({" + "a".repeat(130) + "})");

    assertThat(codegen.markLongLine("test/sdk_test.exs", string, 0)).isEqualTo(string);
    assertThat(codegen.markLongLine("test/sdk_test.exs", sigil, 0)).isEqualTo(sigil);
  }

  /* A long description or example is one literal; it is scanned in one pass, without overflowing the stack. */
  @Test
  void aLongStringOrSigilLiteralIsNotMarkedAndDoesNotOverflow() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    List<String> string = List.of("    description: \"" + "a".repeat(100_000) + "\"");
    List<String> sigil = List.of("    ~s(" + "a".repeat(100_000) + ")");

    assertThat(codegen.markLongLine("lib/sdk/api.ex", string, 0)).isEqualTo(string);
    assertThat(codegen.markLongLine("lib/sdk/api.ex", sigil, 0)).isEqualTo(sigil);
  }

  /* mix format moves a comment out from between do: and its value, so the mark covers both lines. */
  @Test
  void aLongValueAfterAKeywordIsMarkedAboveTheKeyword() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    String longCall = "        check_" + "x".repeat(130) + "(";
    List<String> lines = List.of("      ),", "      do:", longCall);

    assertThat(codegen.markLongLine("lib/sdk/constraint_validator.ex", lines, 2))
        .isEqualTo(
            List.of(
                "      ),",
                "      # credo:disable-for-lines:2 Credo.Check.Readability.MaxLineLength",
                "      do:",
                longCall));
  }

  @Test
  void aFileOutsideLibAndTestIsNotClaimed() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();

    assertThat(codegen.markLongLine("mix.exs", List.of("x".repeat(130)), 0)).isNull();
  }

  @Test
  void theLimitIsCredosMaxLineLength() {
    assertThat(new BetterElixirCodegen().maxLineLength()).isEqualTo(120);
  }

  @Test
  void aModelFileIsNotClaimedByTheImportDeriver() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();

    assertThat(codegen.importDelimiters("lib/petstore_client/models/order.ex")).isNull();
    assertThat(codegen.importDelimiters("lib/petstore_client/api/pet_api.ex")).isNull();
  }

  @Test
  void anAliasLineNamesTheModuleByItsFullPath() {
    assertThat(new BetterElixirCodegen().formatImportLine("PetstoreClient.Models.Pet"))
        .isEqualTo("  alias PetstoreClient.Models.Pet");
  }

  @Test
  void readsOnlyTheAliasLinesOfTheModuleBody() {
    final String text =
        elixirModule(
            "  alias PetstoreClient.Models.Pet",
            "  alias PetstoreClient.Models.Tag, as: T",
            "  @type t :: %__MODULE__{}");

    assertThat(new BetterElixirCodegen().presentImports("lib/x.ex", text))
        .containsExactly("PetstoreClient.Models.Pet");
  }

  @Test
  void addsAMissingAliasAfterTheModuledocOfAModelWithNone() {
    final String text = elixirModule("  @type t :: %__MODULE__{}");

    final String rewritten =
        new BetterElixirCodegen()
            .rewriteImportBlock(
                "lib/x/models/order.ex",
                text,
                new TreeSet<>(List.of("PetstoreClient.Models.Pet")));

    assertThat(rewritten)
        .isEqualTo(
            elixirModule(
                "  alias PetstoreClient.Models.Pet", "", "  @type t :: %__MODULE__{}"));
  }

  @Test
  void dropsAnAliasTheModelDoesNotUseAndAddsTheOneItNeeds() {
    final String text =
        elixirModule(
            "  alias PetstoreClient.Models.Old",
            "",
            "  @type t :: %__MODULE__{pet: PetstoreClient.Models.Pet.t() | nil}");

    final String rewritten =
        new BetterElixirCodegen()
            .rewriteImportBlock(
                "lib/x/models/order.ex",
                text,
                new TreeSet<>(List.of("PetstoreClient.Models.Pet")));

    assertThat(rewritten)
        .isEqualTo(
            elixirModule(
                "  alias PetstoreClient.Models.Pet",
                "",
                "  @type t :: %__MODULE__{pet: PetstoreClient.Models.Pet.t() | nil}"));
  }

  @Test
  void removesTheWholeAliasBlockWhenNothingIsNeededAndLeavesOneBlankLine() {
    final String text =
        elixirModule("  alias PetstoreClient.Models.Old", "", "  @type t :: %__MODULE__{}");

    final String rewritten =
        new BetterElixirCodegen()
            .rewriteImportBlock("lib/x/models/order.ex", text, new TreeSet<>());

    assertThat(rewritten).isEqualTo(elixirModule("  @type t :: %__MODULE__{}"));
  }

  @Test
  void leavesAModuleWithNoAliasAndNothingNeededExactlyAsItWas() {
    final String text = elixirModule("  @type t :: %__MODULE__{}");

    assertThat(
            new BetterElixirCodegen()
                .rewriteImportBlock("lib/x/models/order.ex", text, new TreeSet<>()))
        .isEqualTo(text);
  }

  /** A model module as the generator writes it: a heredoc moduledoc, then the given body lines. */
  private static String elixirModule(String... body) {
    final List<String> lines = new ArrayList<>(
        List.of(
            "defmodule PetstoreClient.Models.Order do",
            "  @moduledoc \"\"\"",
            "  Model for Order.",
            "  \"\"\"",
            ""));
    lines.addAll(List.of(body));
    lines.add("end");
    return String.join("\n", lines) + "\n";
  }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    assertEquals("integer()", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("integer()", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("float()", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("boolean()", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("String.t()", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @Test
  @DisplayName("the zero member of a number enum is +0.0, which OTP 27 matches without a warning")
  void aZeroNumberEnumMemberIsWrittenAsPositiveZero() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    assertEquals("+0.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "0", false));
    assertEquals("+0.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "0.0", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("0", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "0", false));
  }

  @Test
  @DisplayName("an array of arrays of an inline enum is written with one bracket pair per array level")
  void anArrayOfArraysOfAnInlineEnumGetsOneBracketPairPerLevel() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    final CodegenModel model = new CodegenModel();
    model.classname = "Document";
    final Map<String, Object> values = Map.of("values", List.of("email"));
    final CodegenProperty leaf = new CodegenProperty();
    leaf.dataType = "String";
    leaf.allowableValues = values;
    final CodegenProperty inner = new CodegenProperty();
    inner.isArray = true;
    inner.isContainer = true;
    inner.dataType = "Array<String>";
    inner.items = leaf;
    final CodegenProperty outer = new CodegenProperty();
    outer.isArray = true;
    outer.isContainer = true;
    outer.isEnum = true;
    outer.enumName = "Signers";
    outer.dataType = "Array<String>";
    outer.allowableValues = values;
    outer.items = inner;
    model.vars = List.of(outer);
    codegen.postProcessModelProperty(model, outer);
    assertEquals("[[", outer.vendorExtensions.get("enumArrayOpen"));
    assertEquals("]]", outer.vendorExtensions.get("enumArrayClose"));
  }

  @Test
  @DisplayName("an array of an inline enum is written with one bracket pair")
  void anArrayOfAnInlineEnumGetsOneBracketPair() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
    final CodegenModel model = new CodegenModel();
    model.classname = "Document";
    final Map<String, Object> values = Map.of("values", List.of("email"));
    final CodegenProperty leaf = new CodegenProperty();
    leaf.dataType = "String";
    leaf.allowableValues = values;
    final CodegenProperty outer = new CodegenProperty();
    outer.isArray = true;
    outer.isContainer = true;
    outer.isEnum = true;
    outer.enumName = "Signers";
    outer.dataType = "Array<String>";
    outer.allowableValues = values;
    outer.items = leaf;
    model.vars = List.of(outer);
    codegen.postProcessModelProperty(model, outer);
    assertEquals("[", outer.vendorExtensions.get("enumArrayOpen"));
  }

  @Test
  @DisplayName("an enum of a property with a leading underscore is named as an Elixir alias")
  void anEnumOfAnUnderscorePropertyIsAnAlias() {
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.name = "__refvalue";
    property.nameInPascalCase = "Refvalue";
    assertEquals("RefvalueEnum", new BetterElixirCodegen().toEnumName(property));
  }

  /* An atom is a member name, so an inline enum matches it by name before its wire text: the wire text asc is the member asc2. */
  @Test
  @DisplayName("an inline enum atom is matched by its member name before its wire text")
  void anInlineEnumAtomIsMatchedByMemberNameBeforeItsWireText() throws IOException {
    final String template = Files.readString(Path.of("src/main/resources/templates/elixir/object_serializer.mustache"));
    assertThat(template).contains(
        "if(is_atom(value), do: Enum.find(members, fn {name, _wire} -> name == str end)) ||");
  }

  /* A spec with no security scheme must not get the credential tests: they index the schemes by name. */
  @Test
  void aSpecWithoutSecuritySchemesLeavesNoEmptySchemeKeyInTheClientTests(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.0.3\ninfo:\n  title: Bare\n  version: '1'\n"
            + "paths:\n  /ping:\n    get:\n      operationId: ping\n"
            + "      responses:\n        '200':\n          description: ok\n");
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "elixir-plus",
        Map.of(
            "packageName", "bare",
            "moduleName", "Bare",
            "generateTests", "true",
            "skipFormatter", "true"),
        out,
        spec.toString());
    final String client = Files.readString(out.resolve("test/client_test.exs"));
    assertThat(client).doesNotContain("schemes[]").doesNotContain(", )");
  }
}
