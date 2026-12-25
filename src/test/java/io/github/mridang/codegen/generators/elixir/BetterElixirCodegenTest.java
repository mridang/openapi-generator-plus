package io.github.mridang.codegen.generators.elixir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import io.github.mridang.codegen.generators.ProbeGenerator;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class BetterElixirCodegenTest {

  @Test
  void aServerVariantNamesItsUrlArgumentByWhetherItHasVariables() {
    final Map<String, Object> plain = new HashMap<>(Map.of("hasVariables", false));
    BetterElixirCodegen.decideServerVariant(plain, text -> text);
    assertThat(plain.get("urlArgument")).isEqualTo("_server");
    final Map<String, Object> withVariables = new HashMap<>(Map.of("hasVariables", true));
    BetterElixirCodegen.decideServerVariant(withVariables, text -> text);
    assertThat(withVariables.get("urlArgument")).isEqualTo("%__MODULE__{} = server");
  }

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
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("X-Api-Key")).isEqualTo("\"X-Api-Key\"");
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("X-Api\"Key\\"))
        .isEqualTo("\"X-Api\\\"Key\\\\\"");
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("a\nb\tc"))
        .isEqualTo("\"a\\nb\\tc\"");
  }

  @Test
  void escapesTheInterpolationOpenerAndKeepsADollarLiteral() {
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("#{x}")).isEqualTo("\"\\#{x}\"");
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("$apiKey")).isEqualTo("\"$apiKey\"");
  }

  @Test
  void leavesAUrlUntouchedAndTurnsAMissingValueIntoAnEmptyLiteral() {
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral("https://auth.example.com/token?a=b&c=d"))
        .isEqualTo("\"https://auth.example.com/token?a=b&c=d\"");
    assertThat(ElixirModelDescriptor.DESCRIPTOR.stringLiteral(null)).isEqualTo("\"\"");
  }

  @Test
  void neutralisesTheInterpolationOpenerInProse() {
    assertThat(new BetterElixirCodegen().escapeUnsafeCharacters("a #{b} c"))
        .isEqualTo("a \\#{b} c");
    assertThat(io.github.mridang.codegen.generators.model.DocText.heredoc("a\\b #{c}")).isEqualTo("a\\\\b \\#{c}");
    assertThat(io.github.mridang.codegen.generators.model.DocText.heredoc(null)).isEmpty();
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
          "max_retries", "raw_query", "omit_headers", "request_url", "should_retry"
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

  /* A heredoc ends at a line that starts with its quotes, and quotes alone on a line open none. */
  @Test
  void aLongLineAfterAHeredocIsMarked() {
    BetterElixirCodegen codegen = new BetterElixirCodegen();
    String longLine = "  " + "x".repeat(130);
    String mark = "  # credo:disable-for-next-line Credo.Check.Readability.MaxLineLength";

    assertThat(codegen.markLongLine("lib/sdk/tier.ex", List.of("  @doc \"\"\"  ", "  A tier.", "  \"\"\"", longLine), 3))
        .containsExactly("  @doc \"\"\"  ", "  A tier.", "  \"\"\"", mark, longLine);
    assertThat(codegen.markLongLine("lib/sdk/tier.ex", List.of("\t\"\"\"\t", longLine), 1))
        .containsExactly("\t\"\"\"\t", mark, longLine);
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
  @DisplayName("each resolved enum kind maps to this language's literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterElixirCodegen codegen = new BetterElixirCodegen();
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
                """
        openapi: 3.0.3
        info:
          title: Bare
          version: '1'
        paths:
          /ping:
            get:
              operationId: ping
              responses:
                '200':
                  description: ok
        """);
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

    @org.junit.jupiter.api.Test
    void aValidationCheckIsSpelledForTheValidatorFile() {
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "2"));
            check.put("keyword", "minLength");
            new BetterElixirCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("shorter?(length(String.to_charlist(field)), 2)", check.get("checkCondition"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "9"));
            check.put("keyword", "maximum");
            new BetterElixirCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("field > 9", check.get("checkCondition"));
        }
        {
            final java.util.Map<String, Object> check = new java.util.HashMap<>(java.util.Map.of("limit", "3", "limitDouble", "3.0"));
            check.put("keyword", "multipleOf");
            new BetterElixirCodegen().constraintSyntax().write(check);
            org.junit.jupiter.api.Assertions.assertEquals("not multiple_of?(field, 3.0)", check.get("checkCondition"));
        }
    }

    @org.junit.jupiter.api.Test
    void aParameterValueIsEncodedByItsTypeOrTheTypeOfItsItems() {
        final org.openapitools.codegen.CodegenParameter param = new org.openapitools.codegen.CodegenParameter();
        org.junit.jupiter.api.Assertions.assertEquals("id", BetterElixirCodegen.encodedValue(param, "Sdk", "id"));
        param.isUuid = true;
        org.junit.jupiter.api.Assertions.assertEquals(
                "Sdk.ObjectSerializer.encode_uuid_param(id)", BetterElixirCodegen.encodedValue(param, "Sdk", "id"));
        param.items = new org.openapitools.codegen.CodegenProperty();
        param.items.isByteArray = true;
        org.junit.jupiter.api.Assertions.assertEquals(
                "Sdk.ObjectSerializer.encode_base64_param(id)", BetterElixirCodegen.encodedValue(param, "Sdk", "id"));
    }

    @org.junit.jupiter.api.Test
    void theArgumentListsOfAnOperationCarryDefaultsAndTheOptionsStruct() {
        final var role = io.github.mridang.codegen.generators.operation.DecidedOperation.Argument.Role.PATH;
        final var args = List.of(
                new BetterElixirCodegen.SignatureArgument(role, "id", "Pet", false),
                new BetterElixirCodegen.SignatureArgument(
                        io.github.mridang.codegen.generators.operation.DecidedOperation.Argument.Role.BODY, "body", "Tag", true),
                new BetterElixirCodegen.SignatureArgument(
                        io.github.mridang.codegen.generators.operation.DecidedOperation.Argument.Role.SERVER, "server", "S", true),
                new BetterElixirCodegen.SignatureArgument(
                        io.github.mridang.codegen.generators.operation.DecidedOperation.Argument.Role.OPTIONS, "options", "O", true));
        final Map<String, String> optional = BetterElixirCodegen.argumentText(args, "Sdk", "GetOptions", false, "after");
        assertEquals(", Sdk.Models.Pet.t(), Sdk.Models.Tag.t() | nil, Sdk.Api.Options.GetOptions.t() | nil", optional.get("argTypes"));
        assertEquals(", id, body \\\\ nil, options \\\\ nil", optional.get("argParams"));
        assertEquals(", id, body, options", optional.get("argNames"));
        assertEquals(", id, _body \\\\ nil, _options \\\\ nil", optional.get("fakeParams"));
        assertEquals("id, ", optional.get("fakePathArgs"));
        assertEquals(", id, body, %{page_options | after: cursor}", optional.get("argCursor"));
        assertEquals(", id, body, page_options", optional.get("argPage"));
        final Map<String, String> required = BetterElixirCodegen.argumentText(args, "Sdk", "GetOptions", true, "after");
        assertThat(required.get("argTypes")).endsWith(", Sdk.Api.Options.GetOptions.t()");
        assertThat(required.get("argParams")).endsWith(", options");
        assertThat(BetterElixirCodegen.argumentText(args.subList(0, 1), "Sdk", "GetOptions", false, ""))
                .containsEntry("argNames", ", id");
    }

    @org.junit.jupiter.api.Test
    void aParameterIsSerializedByWhereItIsSent() {
        assertThat(textOf(p -> p.isPathParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", id, :path, \"string\", nil, \"form\", false) |> to_string()");
        assertThat(textOf(p -> p.isHeaderParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :header, \"string\", nil, \"form\", false) |> to_string()");
        assertThat(textOf(p -> p.isCookieParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :cookie, \"string\", nil, \"form\", false)");
        assertThat(textOf(p -> {
            p.isQueryParam = true;
            p.collectionFormat = "csv";
            p.isExplode = true;
        })).containsEntry("value", "Sdk.ValueSerializer.maybe_allow_reserved(Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :query, \"string\", :csv, \"form\", true), false)")
                .containsEntry("nilGuard", " or is_nil(options.id)");
    }

    @org.junit.jupiter.api.Test
    void aFormFieldIsAddedToTheBodyAsItsEncodingSays() {
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.required = true;
            p.isFile = true;
        }).get("formValue")).isEqualTo("{:raw, options.id}");
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.isArray = true;
            p.items = new CodegenProperty();
            p.items.isFile = true;
            p.vendorExtensions.put("partEncoded", true);
            p.vendorExtensions.put("partContentType", "image/png");
            p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1")));
        }).get("formValue")).isEqualTo("Sdk.ValueSerializer.encoded_part(Enum.map(options.id, &{:raw, &1}), \"image/png\", [{\"X-A\", \"1\"}])");
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.required = true;
            p.vendorExtensions.put("formStyled", true);
        }).get("formValue")).isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :query, \"string\", nil, \"form\", false)");
    }

    @org.junit.jupiter.api.Test
    void aPathValueWithReservedCharactersKeepsThemInOpenApi32() {
        final CodegenParameter param = new CodegenParameter();
        param.paramName = "id";
        param.dataType = "String.t()";
        param.style = "simple";
        param.isPathParam = true;
        param.vendorExtensions.put("wireLiteral", "q");
        param.vendorExtensions.put("allowReserved", true);
        param.vendorExtensions.put("decided",
                io.github.mridang.codegen.generators.operation.DecidedParameter.of(param, "String.t()", "Id", true));
        assertThat(BetterElixirCodegen.parameterText(param, "Sdk").get("value"))
                .endsWith(" |> to_string() |> Sdk.ValueSerializer.allow_reserved_in_path()");
    }

    @org.junit.jupiter.api.Test
    void aContentPathValueIsEncodedAsAPathSegmentLikeEverySdk() {
        final CodegenParameter param = new CodegenParameter();
        param.paramName = "id";
        param.dataType = "String.t()";
        param.isPathParam = true;
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", new org.openapitools.codegen.CodegenMediaType(null, null, null));
        param.setContent(content);
        param.vendorExtensions.put("wireLiteral", "q");
        param.vendorExtensions.put("decided",
                io.github.mridang.codegen.generators.operation.DecidedParameter.of(param, "String.t()", "Id", false));
        assertThat(BetterElixirCodegen.parameterText(param, "Sdk").get("value"))
                .isEqualTo("Sdk.ValueSerializer.encode_path_segment(Sdk.ObjectSerializer.serialize(id))");
    }

    private static Map<String, String> textOf(java.util.function.Consumer<CodegenParameter> setup) {
        final CodegenParameter param = new CodegenParameter();
        param.paramName = "id";
        param.dataType = "String.t()";
        param.style = "form";
        param.vendorExtensions.put("wireLiteral", "q");
        setup.accept(param);
        param.vendorExtensions.put("decided",
                io.github.mridang.codegen.generators.operation.DecidedParameter.of(param, "String.t()", "Id", false));
        return BetterElixirCodegen.parameterText(param, "Sdk");
    }

    @org.junit.jupiter.api.Test
    void theFirstSchemeCredentialNamesTheExampleKeyword() {
        assertThat(BetterElixirCodegen.firstSchemeText(List.of(
                        Map.of("snakeName", "api_key", "schemeId", "apiKey"), Map.of("snakeName", "b", "schemeId", "b"))))
                .containsEntry("elixirFirstSchemeName", "api_key")
                .containsEntry("elixirFirstSchemeId", "apiKey");
        assertThat(BetterElixirCodegen.firstSchemeText(List.of())).isEmpty();
        assertThat(BetterElixirCodegen.firstSchemeText(null)).isEmpty();
    }

    @Test
    void aServerVariantIsDescribedByItsOwnTextOrTheDefault() {
        final Map<String, Object> described = new HashMap<>(Map.of("hasDescription", true, "description", "eu"));
        BetterElixirCodegen.decideServerVariant(described, text -> '<' + text + '>');
        assertThat(described).containsEntry("elixirModuleDoc", "<eu>").containsEntry("elixirStructs", List.of());
        final Map<String, Object> bare = new HashMap<>(Map.of("variantName", "Server0", "urlLiteral", "/v1"));
        BetterElixirCodegen.decideServerVariant(bare, text -> text);
        assertThat(bare).containsEntry("elixirModuleDoc", "\"Server0 server variant.\"")
                .containsEntry("elixirPlainUrls", List.of("\"/v1\""));
    }

    @Test
    void theVariablesOfAServerVariantAreSeparated() {
        final Map<String, Object> first = new HashMap<>(Map.of("hasEnumValues", true,
                "enumValues", List.of(new HashMap<String, Object>(), new HashMap<String, Object>())));
        final Map<String, Object> last = new HashMap<>();
        final Map<String, Object> variant =
                new HashMap<>(Map.of("hasVariables", true, "serverVariables", List.of(first, last)));
        BetterElixirCodegen.decideServerVariant(variant, text -> text);
        assertThat(variant).containsEntry("elixirStructs", List.of(true)).containsEntry("elixirPlainUrls", List.of());
        assertThat(first).containsEntry("elixirSep", ",").containsEntry("elixirEnums", List.of(true));
        assertThat(last).containsEntry("elixirSep", "").containsEntry("elixirEnums", List.of());
        assertThat(((List<?>) java.util.Objects.requireNonNull(first.get("enumValues"))).get(0))
                .isEqualTo(Map.of("elixirSep", ",", "elixirSpacedSep", ", "));
    }

    @Test
    void theSchemeAuthenticatorContextCarriesItsBlocks() {
        final Map<String, Object> ctx = new HashMap<>(Map.of(
                "schemeDeprecated", false, "hasEnvVars", true,
                "hasOAuth2MetadataUrl", true, "metadataUrlLiteral", "\"u\"",
                "constructorParams", List.of(Map.of("name", "host"), Map.of("name", "token", "isCredential", true)),
                "superArgs", List.of("host", "token")));
        BetterElixirCodegen.putSchemeBlocks(ctx);
        assertThat(ctx).containsEntry("exDeprecations", List.of()).containsEntry("exEnvironments", List.of(true))
                .containsEntry("exMetadataUrls", List.of("\"u\""))
                .containsEntry("exSuperArguments", List.of(
                        Map.of("text", "host", "comma", ",", "spacedComma", ", "),
                        Map.of("text", "token", "comma", "", "spacedComma", "")));
        assertThat((List<?>) java.util.Objects.requireNonNull(ctx.get("exCredentials"))).hasSize(1);
    }

    @Test
    void aDeprecatedSchemeIsNamedInItsDeprecationLine() {
        final Map<String, Object> ctx = new HashMap<>(Map.of("schemeDeprecated", true, "schemeName", "basicAuth",
                "constructorParams", List.of(), "superArgs", List.of()));
        BetterElixirCodegen.putSchemeBlocks(ctx);
        assertThat(ctx).containsEntry("exDeprecations",
                List.of("Deprecated: the API marks the security scheme 'basicAuth' as deprecated."));
    }

    @Test
    void theConstructorParamTextDefaultsOnlyTheCredentials() {
        final Map<String, Object> ctx = new HashMap<>(Map.of(
                "schemeDeprecated", false, "hasEnvVars", false, "hasOAuth2MetadataUrl", false,
                "constructorParams", List.of(
                        Map.of("name", "host"),
                        Map.of("name", "token", "isCredential", true)),
                "superArgs", List.of("host", "token")));
        BetterElixirCodegen.putSchemeBlocks(ctx);
        final List<?> params = (List<?>) java.util.Objects.requireNonNull(ctx.get("constructorParams"));
        final Map<?, ?> host = (Map<?, ?>) params.get(0);
        final Map<?, ?> token = (Map<?, ?>) params.get(1);
        assertThat(host.get("paramText")).isEqualTo("host");
        assertThat(host.get("spacedComma")).isEqualTo(", ");
        assertThat(token.get("paramText")).isEqualTo("token \\\\ nil");
        assertThat(token.get("spacedComma")).isEqualTo("");
    }

    @Test
    void theListsOfASchemaErrorAreSeparated() {
        final Map<String, Object> context = new HashMap<>(Map.of("statuses", List.of("400", "404")));
        BetterElixirCodegen.putErrorSchemaLists(context);
        assertThat(context).containsEntry("exStatusesSeparated", List.of(
                Map.of("text", "400", "spacedComma", ", ", "pipe", " | "),
                Map.of("text", "404", "spacedComma", "", "pipe", "")))
                .doesNotContainKey("exAncestorClassNamesSeparated");
    }

    @Test
    void aLineCommentKeepsLinesAndFoldsWhiteSpace() {
        assertEquals("# one two\n# three", BetterElixirCodegen.toLineComment("one \t two\r\nthree"));
    }

    @Test
    void theUnitTestsAloneAreWrittenWithTheirHelperAndTheirPackages(@TempDir final Path dir) throws IOException {
        ProbeGenerator.generate("elixir-plus", Map.of("skipFormatter", "true", "generateUnitTests", "true"), dir);
        try (var files = Files.list(dir.resolve("test"))) {
            final List<Path> tests = files.filter(file -> file.toString().endsWith("_test.exs")).toList();
            assertThat(tests).hasSizeGreaterThan(8);
            for (final Path test : tests) {
                assertThat(Files.readString(test)).as(test.toString()).contains("use ExUnit.Case");
            }
        }
        assertThat(Files.readString(dir.resolve("test/test_helper.exs")))
                .contains("ExUnit.start(").doesNotContain("Testcontainers");
        assertThat(Files.readString(dir.resolve("mix.exs")))
                .contains(":opentelemetry").doesNotContain("testcontainers");
    }
}
