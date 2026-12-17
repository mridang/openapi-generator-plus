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
        final Map<String, String> optional = BetterElixirCodegen.argumentText(args, "Sdk", "GetOptions", false, false, "after");
        assertEquals(", Sdk.Models.Pet.t(), Sdk.Models.Tag.t() | nil, Sdk.Api.Options.GetOptions.t() | nil", optional.get("argTypes"));
        assertEquals(", id, body \\\\ nil, options \\\\ nil", optional.get("argParams"));
        assertEquals(", id, body, options", optional.get("argNames"));
        assertEquals(", id, _body \\\\ nil, _options \\\\ nil", optional.get("fakeParams"));
        assertEquals("id, ", optional.get("fakePathArgs"));
        assertEquals(", id, body, %{page_options | after: cursor}", optional.get("argCursor"));
        assertEquals(", id, body, page_options", optional.get("argPage"));
        assertEquals("\n    page_options = options || %Sdk.Api.Options.GetOptions{}\n", optional.get("pageOptions"));
        assertEquals("\n    * `options` - Optional per-call settings (`timeout`, `headers`, `max_retries`, `raw_query`).\n  ",
                optional.get("optionsDoc"));
        final Map<String, String> required = BetterElixirCodegen.argumentText(args, "Sdk", "GetOptions", true, true, "after");
        assertThat(required.get("argTypes")).endsWith(", Sdk.Api.Options.GetOptions.t()");
        assertThat(required.get("argParams")).endsWith(", options");
        assertEquals("\n    page_options = options\n", required.get("pageOptions"));
        assertThat(required.get("optionsDoc")).contains(", the optional parameters (query, header, form, cookie).");
        final Map<String, String> none = BetterElixirCodegen.argumentText(args.subList(0, 1), "Sdk", "GetOptions", false, false, "");
        assertEquals("", none.get("optionsDoc"));
        assertEquals("", none.get("pageOptions"));
    }

    @org.junit.jupiter.api.Test
    void aParameterIsSerializedByWhereItIsSent() {
        assertThat(textOf(p -> p.isPathParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", id, :path, \"String.t()\", nil, \"form\", false) |> to_string()");
        assertThat(textOf(p -> p.isHeaderParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :header, \"String.t()\", nil, \"form\", false) |> to_string()");
        assertThat(textOf(p -> p.isCookieParam = true).get("value"))
                .isEqualTo("Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :cookie, \"String.t()\", nil, \"form\", false)");
        assertThat(textOf(p -> {
            p.isQueryParam = true;
            p.collectionFormat = "csv";
            p.isExplode = true;
        })).containsEntry("value", "Sdk.ValueSerializer.maybe_allow_reserved(\n            Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :query, \"String.t()\", :csv, \"form\", true),\n            false)")
                .containsEntry("emptyListGuard", " and options.id != []")
                .containsEntry("nilGuard", " or is_nil(options.id)");
    }

    @org.junit.jupiter.api.Test
    void aFormFieldIsAddedToTheBodyAsItsEncodingSays() {
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.required = true;
            p.isFile = true;
        }).get("line")).isEqualTo("    request_body = request_body ++ [{\"q\", {:raw, options.id}}]");
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.isArray = true;
            p.items = new CodegenProperty();
            p.items.isFile = true;
            p.vendorExtensions.put("partEncoded", true);
            p.vendorExtensions.put("partContentType", "image/png");
            p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1")));
        }).get("line")).isEqualTo("    request_body = if not is_nil(options) and not is_nil(options.id), do: request_body ++ [{\"q\", Sdk.ValueSerializer.encoded_part(Enum.map(options.id, &{:raw, &1}), \"image/png\", [{\"X-A\", \"1\"}])}], else: request_body");
        assertThat(textOf(p -> {
            p.isFormParam = true;
            p.required = true;
            p.vendorExtensions.put("formStyled", true);
        }).get("line")).isEqualTo("    request_body = request_body ++ [{\"q\", Sdk.ValueSerializer.serialize_styled(\"q\", options.id, :query, \"String.t()\", nil, \"form\", false)}]");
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
    void anOperationWithoutAReturnOrABodySaysSo() {
        final Map<String, String> text = functionTextOf(new org.openapitools.codegen.CodegenOperation(), Map.of());
        assertThat(text)
                .containsEntry("returnSpec", "nil")
                .containsEntry("okClauses", "      {:ok, result} -> {:ok, result.data}\n")
                .containsEntry("bodyStart", "    request_body = nil")
                .containsEntry("errorModules", "%{}")
                .containsEntry("returnDescriptor", "nil")
                .containsEntry("deprecatedAttr", "")
                .containsEntry("singleUseBody", "false")
                .containsEntry("hasMoreFn", "nil")
                .containsEntry("sseDecoder", "nil");
    }

    @org.junit.jupiter.api.Test
    void anOperationWritesItsReturnBodyContentTypesAndStreamDecoders() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "get_pet";
        op.returnType = "Pet";
        op.isDeprecated = true;
        op.consumes = List.of(Map.of("mediaType", "application/json"), Map.of("mediaType", "text/plain"));
        final Map<String, Object> decided = new HashMap<>(Map.of(
                "returnType", "Pet", "hasMultipleConsumes", true, "streamTyped", true, "streamsSse", true,
                "hasErrorSchemaResponses", true,
                "errorSchemaResponses", List.of(Map.of("status", "400", "schemaClassName", "Bad", "isLast", true)),
                "hasMultiple2xx", true,
                "successResponses", List.of(Map.of("statusCode", "200", "returnType", "Pet", "isLast", true))));
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "pet";
        body.dataType = "Pet";
        body.isModel = true;
        decided.put("bodyParameter", body);
        op.vendorExtensions.put("op", Map.of("effectiveConsumes", "application/json", "streamItem", "Pet"));
        final Map<String, String> text = functionTextOf(op, decided);
        assertThat(text)
                .containsEntry("contentTypeKey", ", :content_type")
                .containsEntry("contentTypeArg", "content_type")
                .containsEntry("contentTypeDoc", " Supports `:content_type` (select the request content-type among the declared types `application/json`, `text/plain`; defaults to `application/json`).")
                .containsEntry("sseDecoder", "fn data -> Sdk.ObjectSerializer.deserialize(data, \"Pet\") end")
                .containsEntry("sseKeys", ", :max_reconnects, :reconnect_delay, :last_event_id")
                .containsEntry("returnDescriptor", "{\"Pet\", [{\"200\", \"Pet\"}]}")
                .containsEntry("errorModules", "%{\n        \"400\" => Sdk.Errors.Bad\n      }");
    }

    @org.junit.jupiter.api.Test
    void theSseTerminatorComesFromTheGeneratorOptions() {
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.vendorExtensions.put("decided",
                new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, key -> null));
        assertThat(BetterElixirCodegen.functionText(op, "Sdk", Map.of()))
                .containsEntry("sseTerminator", "nil");
        assertThat(BetterElixirCodegen.functionText(
                        op, "Sdk", Map.of("hasSseTerminator", true, "sseTerminator", "[DONE]")))
                .containsEntry("sseTerminator", "\"[DONE]\"");
    }

    private static Map<String, String> functionTextOf(
            org.openapitools.codegen.CodegenOperation op, Map<String, Object> decided) {
        final Map<String, Object> options = Map.of();
        op.vendorExtensions.put("decided",
                new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, decided::get));
        return BetterElixirCodegen.functionText(op, "Sdk", options);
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

    @org.junit.jupiter.api.Test
    void aRequiredParameterIsGuardedByWhereItIsSent() {
        final CodegenParameter param = new CodegenParameter();
        param.paramName = "id";
        assertEquals("", BetterElixirCodegen.requiredGuard(param, "get", "PetApi"));
        param.required = true;
        param.isPathParam = true;
        param.isString = true;
        assertEquals("    if is_nil(id) or id == \"\" do\n      raise ArgumentError,\n            \"Missing the required parameter 'id' when calling PetApi.get\"\n    end\n\n",
                BetterElixirCodegen.requiredGuard(param, "get", "PetApi"));
        param.isPathParam = false;
        param.isHeaderParam = true;
        assertThat(BetterElixirCodegen.requiredGuard(param, "get", "PetApi"))
                .startsWith("    if is_nil(options) or is_nil(options.id) or options.id == \"\" do\n");
        param.isHeaderParam = false;
        param.isBodyParam = true;
        assertThat(BetterElixirCodegen.requiredGuard(param, "get", "PetApi")).startsWith("    if is_nil(id) do\n");
        param.isBodyParam = false;
        param.isQueryParam = true;
        assertThat(BetterElixirCodegen.requiredGuard(param, "get", "PetApi"))
                .startsWith("    # required-nested-param-validation");
    }
}
