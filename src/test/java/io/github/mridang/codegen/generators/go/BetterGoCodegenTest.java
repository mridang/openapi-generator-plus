package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class BetterGoCodegenTest {

  @Test
  void aQueryParameterNamingAnEnumSchemaImportsTheModelsPackage() {
    final CodegenParameter status = new CodegenParameter();
    status.paramName = "status";
    status.dataType = "GuildJoinRequestApplicationStatus";
    status.isString = true;
    status.isPrimitiveType = true;
    status.isEnumRef = true;
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "getGuildJoinRequests";

    final String file =
        new BetterGoCodegen()
            .generateOptionsFileContent(op, List.of(status), "GetGuildJoinRequestsOptions");

    assertThat(file).contains(". \"").contains("/pkg/models\"");
    assertThat(file).contains("Status *GuildJoinRequestApplicationStatus");
  }

  private static Map<String, Object> arg(String kind) {
    final Map<String, Object> m = new HashMap<>();
    m.put("isPath", "path".equals(kind));
    m.put("isOptions", "options".equals(kind));
    m.put("isServer", "server".equals(kind));
    m.put("paramName", kind);
    return m;
  }

  private static List<Object> names(List<Map<String, Object>> args) {
    final List<Object> out = new ArrayList<>();
    for (final Map<String, Object> a : args) {
      out.add(a.get("paramName"));
    }
    return out;
  }

  @Test
  void byteOrderMarkInAnEnumValueIsWrittenAsAnEscape() {
    assertThat(new BetterGoCodegen().toEnumValue("gold\uFEFF", "string"))
        .isEqualTo("\"gold\\ufeff\"");
  }

  @Test
  void movesTheServerInFrontOfTheOptionsObject() {
    final List<Map<String, Object>> args = new ArrayList<>();
    args.add(arg("path"));
    args.add(arg("options"));
    args.add(arg("server"));
    BetterGoCodegen.moveServerBeforeOptions(args);
    assertThat(names(args)).containsExactly("path", "server", "options");
  }

  @Test
  void leavesAServerOnlySignatureUnchanged() {
    final List<Map<String, Object>> args = new ArrayList<>();
    args.add(arg("path"));
    args.add(arg("server"));
    BetterGoCodegen.moveServerBeforeOptions(args);
    assertThat(names(args)).containsExactly("path", "server");
  }

  /* F1154: an apiKey name goes into a Go string literal, so a quote, a backslash and a control
  character are escaped while a dollar sign and an interpolation opener stay literal. */
  @Test
  void escapesQuoteBackslashAndControlCharactersInAnApiKeyName() {
    assertThat(BetterGoCodegen.goStringBody("X-Api\"Key\\")).isEqualTo("X-Api\\\"Key\\\\");
    assertThat(BetterGoCodegen.goStringBody("X-$Key#{x}")).isEqualTo("X-$Key#{x}");
    assertThat(BetterGoCodegen.goStringBody("a\nb\u0001")).isEqualTo("a\\nb\\x01");
  }

  /* F308: an integer enum member is PascalCase like every other enum member. */
  @Test
  void anIntegerEnumMemberIsPascalCase() {
    assertThat(new BetterGoCodegen().toEnumVarName("1", "int32")).isEqualTo("Number1");
    assertThat(new BetterGoCodegen().toEnumVarName("-2", "int32")).isEqualTo("NumberMinus2");
  }

  /* F877: a slice, a map, a string or a byte slice comes back by value, a model by pointer. */
  @Test
  void aSliceMapStringOrByteSliceIsReturnedByValue() {
    assertThat(BetterGoCodegen.returnsByValue("[]Pet")).isTrue();
    assertThat(BetterGoCodegen.returnsByValue("[]byte")).isTrue();
    assertThat(BetterGoCodegen.returnsByValue("map[string]int32")).isTrue();
    assertThat(BetterGoCodegen.returnsByValue("string")).isTrue();
    assertThat(BetterGoCodegen.returnsByValue("Pet")).isFalse();
    assertThat(BetterGoCodegen.returnsByValue("int32")).isFalse();
    assertThat(BetterGoCodegen.returnsByValue(null)).isFalse();
  }

  /* F1055: a path or body parameter named like something the operation body declares is
  renamed, so the generated method still compiles. */
  @Test
  void renamesAParameterNamedLikeAnInjectedArgumentOrALocal() {
    final BetterGoCodegen codegen = new BetterGoCodegen();
    assertThat(codegen.toParamName("options")).isEqualTo("optionsParam");
    assertThat(codegen.toParamName("ctx")).isEqualTo("ctxParam");
    assertThat(codegen.toParamName("path")).isEqualTo("pathParam");
    assertThat(codegen.toParamName("callOptions")).isEqualTo("callOptionsParam");
    assertThat(codegen.toParamName("name")).isEqualTo("name");
  }

  /* F827: per-call settings are the variadic RequestOption of every operation, so no Options
  struct is minted for an operation without parameters. */
  @Test
  void callSettingsRideTheVariadicTailNotAMintedOptionsStruct() {
    assertThat(new BetterGoCodegen().mintsOptionsForEveryOperation()).isFalse();
  }

  private static CodegenProperty refProperty(@Nullable String defaultValue, Object isEnum) {
    final CodegenProperty prop = new CodegenProperty();
    prop.defaultValue = defaultValue;
    prop.vendorExtensions.put("siblingDefaultIsEnum", isEnum);
    prop.vendorExtensions.put("siblingDefaultEnumType", "Availability");
    prop.vendorExtensions.put("siblingDefaultEnumVar", "OnHold");
    return prop;
  }

  /* F866: a default next to a $ref to an enum becomes the property's default, as the constant. */
  @Test
  void aSiblingEnumDefaultBecomesThePropertyDefault() {
    final CodegenProperty prop = refProperty(null, true);
    new DefaultProbe().fixSibling(prop);
    assertThat(prop.defaultValue).isEqualTo("AvailabilityOnHold");
  }

  @Test
  void aSiblingDefaultNeverReplacesTheSchemasOwnDefault() {
    final CodegenProperty prop = refProperty("\"x\"", true);
    new DefaultProbe().fixSibling(prop);
    assertThat(prop.defaultValue).isEqualTo("\"x\"");
  }

  @Test
  void aSiblingDefaultOnANonEnumReferenceLeavesTheDefaultUnset() {
    final CodegenProperty prop = refProperty(null, false);
    new DefaultProbe().fixSibling(prop);
    assertThat(prop.defaultValue).isNull();
  }

  private static io.swagger.v3.oas.models.media.ArraySchema listOf(String model, Object value) {
    final io.swagger.v3.oas.models.media.ArraySchema list =
        new io.swagger.v3.oas.models.media.ArraySchema();
    list.setItems(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/" + model));
    list.setDefault(java.util.List.of(value));
    return list;
  }

  /** Exposes the protected default formatting the descriptor drives to this test. */
  private static final class DefaultProbe extends BetterGoCodegen {
    void fixSibling(CodegenProperty prop) {
      fixEnumDefaultValue(prop, new CodegenModel());
    }

    @javax.annotation.Nullable String unionDefault(String union, int branch, String type, String literal) {
      return formatUnionDefault(union, branch, type, literal);
    }
  }

  /** Exposes the protected reserved-word lookup of BetterGoCodegen to this test. */
  private static final class ReservedWordProbe extends BetterGoCodegen {
    boolean isReserved(String word) {
      return isReservedWord(word);
    }
  }

  /* A oneOf branch that is a predeclared type is unmarshalled into a local that does not shadow it. */
  @Test
  void oneOfBranchVariableNeverShadowsAPredeclaredType() {
    final BetterGoCodegen codegen = new BetterGoCodegen();
    assertThat(codegen.goVarName("string")).isEqualTo("stringValue");
    assertThat(codegen.goVarName("int")).isEqualTo("intValue");
    assertThat(codegen.goVarName("ByteSlice")).isEqualTo("byteSlice");
    assertThat(codegen.goVarName("Pet")).isEqualTo("pet");
  }

  /* A oneOf branch named like an imported package is unmarshalled into a local that does not hide the package. */
  @Test
  void oneOfBranchVariableNeverShadowsAnImportedPackage() {
    final BetterGoCodegen codegen = new BetterGoCodegen();
    assertThat(codegen.goVarName("Decimal")).isEqualTo("decimalValue");
    assertThat(codegen.goVarName("Time")).isEqualTo("timeValue");
  }

  @Test
  void treatsPredeclaredIdentifiersAddedSinceGo118AsReserved() {
    final ReservedWordProbe codegen = new ReservedWordProbe();
    assertThat(codegen.isReserved("any")).isTrue();
    assertThat(codegen.isReserved("comparable")).isTrue();
    assertThat(codegen.isReserved("clear")).isTrue();
    assertThat(codegen.isReserved("max")).isTrue();
    assertThat(codegen.isReserved("min")).isTrue();
  }

  @Test
  void multipartFileFieldsAreBodySourcesAndArraysOfThem() {
    final CodegenOperation op = new CodegenOperation();
    op.isMultipart = true;
    final CodegenParameter file = new CodegenParameter();
    file.isFile = true;
    file.dataType = "io.Reader";
    final CodegenParameter files = new CodegenParameter();
    files.isArray = true;
    files.dataType = "[]io.Reader";
    final CodegenProperty fileItems = new CodegenProperty();
    fileItems.isFile = true;
    files.items = fileItems;
    final CodegenParameter caption = new CodegenParameter();
    caption.dataType = "string";
    op.formParams = new ArrayList<>(List.of(file, files, caption));
    op.allParams = new ArrayList<>(op.formParams);
    BetterGoCodegen.markMultipartFiles(op);
    assertThat(file.dataType).isEqualTo("*BodySource");
    assertThat(files.dataType).isEqualTo("[]*BodySource");
    assertThat(caption.dataType).isEqualTo("string");
  }

  @Test
  void anArrayOfAnInlineEnumIsASliceOfTheModelsEnum() {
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
    final BetterGoCodegen codegen = new BetterGoCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertFalse(property.isEnum);
    org.junit.jupiter.api.Assertions.assertEquals("[]DefaultsModesEnum", property.dataType);
    org.junit.jupiter.api.Assertions.assertTrue(
        property.defaultValue.contains("DefaultsModesEnumLow"), property.defaultValue);
  }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final DefaultProbe codegen = new DefaultProbe();
    org.junit.jupiter.api.Assertions.assertEquals(
        "NewReadingLevelFromString(\"high\")", codegen.unionDefault("ReadingLevel", 0, "string", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "NewReadingLevelFromInt64(7)", codegen.unionDefault("ReadingLevel", 1, "int64", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new DefaultProbe().unionDefault("ReadingLevel", 0, "[]string", "nil"));
  }

  /* A nullable reference to an enum yields a model with no property and no open or closed rule; its file must still compile. */
  @Test
  void anEmptyObjectModelReadsItsObjectSoTheFileCompiles(@TempDir Path work) throws IOException {
    final Path spec = work.resolve("openapi.yaml");
    Files.writeString(
        spec,
        "openapi: 3.1.0\n"
            + "info:\n  title: Empty\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n    Mode:\n      type: string\n      enum: [auto, detailed]\n"
            + "    Blank:\n      anyOf:\n        - $ref: '#/components/schemas/Mode'\n          description: The mode.\n"
            + "        - type: 'null'\n");
    final Path out = work.resolve("out");
    ProbeGenerator.generate(
        "go-plus", Map.of("packageName", "empty", "skipFormatter", "true"), out, spec.toString());
    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final Path blank =
          files
              .filter(f -> f.getFileName().toString().equals("blank.go"))
              .findFirst()
              .orElseThrow();
      assertThat(Files.readString(blank)).contains("_ = members");
    }
  }

  @Test
  void aModelDefaultStartsFromItsConstructorUnlessAPropertyIsRequired() {
    final BetterGoCodegen codegen = new BetterGoCodegen();
    final io.swagger.v3.oas.models.media.ObjectSchema category =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    category.addProperty("id", new io.swagger.v3.oas.models.media.IntegerSchema());
    final io.swagger.v3.oas.models.media.ObjectSchema pet =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    pet.addProperty("name", new io.swagger.v3.oas.models.media.StringSchema());
    pet.setRequired(List.of("name"));
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()
            .addSchemas("Category", category)
            .addSchemas("Pet", pet)));
    assertThat(codegen.toDefaultValue(listOf("Category", java.util.Map.of())))
        .isEqualTo("[]Category{NewCategory()}");
    assertThat(codegen.toDefaultValue(listOf("Pet", java.util.Map.of("name", "rex"))))
        .isEqualTo("[]Pet{Pet{}.WithName(\"rex\")}");
  }

    /* An API file imports the models package only when an operation names a spec model; a per-operation server type is a bare name too. */
    @Test
    void anOperationNamesAModelOnlyThroughAnExportedBareType() {
        final CodegenOperation pet = new CodegenOperation();
        pet.returnType = "*Pet";
        assertTrue(BetterGoCodegen.namesModelType(pet, java.util.Set.of("Pet")));

        final CodegenOperation text = new CodegenOperation();
        text.returnType = "string";
        final CodegenParameter when = new CodegenParameter();
        when.dataType = "time.Time";
        text.allParams = java.util.List.of(when);
        assertFalse(BetterGoCodegen.namesModelType(text, java.util.Set.of("Pet")));
        final CodegenOperation server = new CodegenOperation();
        server.returnType = "FetchPetServer";
        assertFalse(BetterGoCodegen.namesModelType(server, java.util.Set.of("Pet")));
    }

    private static final String PET_PATH = "pkg/models/pet.go";

    private static final String PET_TEXT =
            String.join(
                    "\n",
                    "// Code generated by openapi-generator-plus. DO NOT EDIT.",
                    "",
                    "package models",
                    "",
                    "import (",
                    "\t\"encoding/json\"",
                    "\t\"fmt\"",
                    "\t\"github.com/google/uuid\"",
                    ")",
                    "",
                    "// Pet A pet in the store.",
                    "type Pet struct {",
                    "\tID  uuid.UUID     `json:\"id\"`",
                    "\tAge time.Duration `json:\"age\"`",
                    "}",
                    "",
                    "// MarshalJSON writes the pet as a JSON object.",
                    "func (o Pet) MarshalJSON() ([]byte, error) {",
                    "\treturn json.Marshal(o.ID)",
                    "}",
                    "");

    @Test
    void importDelimitersClaimOnlyTheGeneratedModelFiles() {
        final BetterGoCodegen codegen = new BetterGoCodegen();
        assertThat(codegen.importDelimiters(PET_PATH))
                .isEqualTo(new ImportDeriver.Delimiters("//", "/*", "*/", "\"'`"));
        assertThat(codegen.importDelimiters("pkg/models/set.go")).isNull();
        assertThat(codegen.importDelimiters("pkg/models/json_marshal.go")).isNull();
        assertThat(codegen.importDelimiters("pkg/models/date_time.go")).isNull();
        assertThat(codegen.importDelimiters("pkg/models/pet_test.go")).isNull();
        assertThat(codegen.importDelimiters("pkg/api/pet_api.go")).isNull();
        assertThat(codegen.importDelimiters("pkg/errors/api_error.go")).isNull();
        assertThat(codegen.importDelimiters("go.mod")).isNull();
    }

    @Test
    void formatImportLineQuotesTheImportPath() {
        assertThat(new BetterGoCodegen().formatImportLine("encoding/json"))
                .isEqualTo("\"encoding/json\"");
    }

    @Test
    void presentImportsReadsEachPathOfTheImportBlockAndNothingElse() {
        final String text =
                String.join(
                        "\n",
                        "package models",
                        "",
                        "import (",
                        "\tcivil \"cloud.google.com/go/civil\"",
                        "\t\"encoding/json\"",
                        ")",
                        "",
                        "// A string \"github.com/google/uuid\" is not an import.",
                        "");
        assertThat(new BetterGoCodegen().presentImports("pkg/models/date.go", text))
                .containsExactly("cloud.google.com/go/civil", "encoding/json");
    }

    @Test
    void rewriteImportBlockDropsAnUnusedImportAndAddsAMissingOne() {
        final BetterGoCodegen codegen = new BetterGoCodegen();
        final ImportDeriver deriver =
                new ImportDeriver(
                        Map.of(),
                        codegen.libraryTypeImports(),
                        codegen.neverDropImports(),
                        Objects.requireNonNull(codegen.importDelimiters(PET_PATH)));
        final ImportDeriver.Plan plan =
                deriver.plan(PET_TEXT, Set.of("pet"), codegen.presentImports(PET_PATH, PET_TEXT));
        assertThat(plan.toAdd()).containsExactly("time");
        assertThat(plan.toDrop()).containsExactly("fmt");

        final String expected =
                String.join(
                        "\n",
                        "// Code generated by openapi-generator-plus. DO NOT EDIT.",
                        "",
                        "package models",
                        "",
                        "import (",
                        "\t\"encoding/json\"",
                        "\t\"time\"",
                        "",
                        "\t\"github.com/google/uuid\"",
                        ")",
                        "",
                        "// Pet A pet in the store.",
                        "type Pet struct {",
                        "\tID  uuid.UUID     `json:\"id\"`",
                        "\tAge time.Duration `json:\"age\"`",
                        "}",
                        "",
                        "// MarshalJSON writes the pet as a JSON object.",
                        "func (o Pet) MarshalJSON() ([]byte, error) {",
                        "\treturn json.Marshal(o.ID)",
                        "}",
                        "");
        assertThat(codegen.rewriteImportBlock(PET_PATH, PET_TEXT, plan.derived()))
                .isEqualTo(expected);
    }

    /* Each package import outside the standard library keeps its own blank-separated line, as the template wrote it. */
    @Test
    void rewriteImportBlockSeparatesEachPackageImportOutsideTheStandardLibrary() {
        final String text = "package models\n\nimport (\n\t\"fmt\"\n)\n\nfunc F() {}\n";
        final SortedSet<String> imports =
                new TreeSet<>(
                        Set.of(
                                "encoding/json",
                                "cloud.google.com/go/civil",
                                "github.com/shopspring/decimal"));
        assertThat(new BetterGoCodegen().rewriteImportBlock(PET_PATH, text, imports))
                .contains(
                        String.join(
                                "\n",
                                "import (",
                                "\t\"encoding/json\"",
                                "",
                                "\t\"cloud.google.com/go/civil\"",
                                "",
                                "\t\"github.com/shopspring/decimal\"",
                                ")"));
    }

    @Test
    void rewriteImportBlockRemovesABlockWithNothingToImport() {
        final String text =
                String.join(
                        "\n",
                        "package models",
                        "",
                        "import (",
                        "\t\"fmt\"",
                        ")",
                        "",
                        "// Color is a value.",
                        "type Color string",
                        "");
        assertThat(
                        new BetterGoCodegen()
                                .rewriteImportBlock(
                                        "pkg/models/color.go", text, new TreeSet<String>()))
                .isEqualTo(
                        String.join(
                                "\n",
                                "package models",
                                "",
                                "// Color is a value.",
                                "type Color string",
                                ""));
    }

    @Test
    void rewriteImportBlockNeverImportsAModelOfThePackageItself() {
        final SortedSet<String> derived = new TreeSet<>(Set.of("Owner"));
        final String result =
                new BetterGoCodegen().rewriteImportBlock(PET_PATH, PET_TEXT, derived);
        assertThat(result).doesNotContain("\"Owner\"");
        assertThat(result).contains("\t\"time\"");
    }

    @Test
    void rewriteImportBlockKeepsAPackageNamedLikeTheFileThatUsesIt() {
        final String result =
                new BetterGoCodegen()
                        .rewriteImportBlock("pkg/models/time.go", PET_TEXT, new TreeSet<String>());
        assertThat(result).contains("\t\"time\"");
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterGoCodegen codegen = new BetterGoCodegen();
    final io.github.mridang.codegen.generators.model.ModelDescriptor go = GoModelDescriptor.DESCRIPTOR;
    assertEquals("int", go.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.INT32));
    assertEquals(
        "int64",
        go.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.INT64));
    assertEquals(
        "float64",
        go.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.FLOAT64));
    assertEquals(
        "bool", go.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BOOL));
    assertEquals(
        "string",
        go.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.STRING));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

    /* A long run of pointer, slice and map wrappers is stripped in one pass, not by a recursive regex. */
    @Test
    void aLongRunOfContainerWrappersStillNamesTheModel() {
        CodegenOperation op = new CodegenOperation();
        op.returnType = "*".repeat(100_000) + "Pet";

        assertTrue(BetterGoCodegen.namesModelType(op, java.util.Set.of("Pet")));
    }

  @Test
  @DisplayName("a property named like a generated struct method takes a suffix, so Go accepts the struct")
  void aPropertyNamedLikeAStructMethodGetsASuffix() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("string", new io.swagger.v3.oas.models.media.StringSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterGoCodegen().fromModel("Holder", schema);
    assertEquals("String2", model.vars.get(0).name);
    assertEquals("string", model.vars.get(0).baseName);
  }

  @Test
  @DisplayName("a model named Credentials takes the model suffix, because the root package declares that type")
  void aModelNamedCredentialsGetsTheSuffix() {
    assertEquals("CredentialsModel", new BetterGoCodegen().toModelName("Credentials"));
    assertEquals("Widget", new BetterGoCodegen().toModelName("Widget"));
  }

  @Test
  @DisplayName("a model named Error keeps its name, because the exported Error shadows no predeclared identifier")
  void aModelNamedErrorKeepsItsName() {
    assertEquals("Error", new BetterGoCodegen().toModelName("Error"));
    assertEquals("ModelError", new BetterGoCodegen().toModelName("ModelError"));
  }

  @Test
  @DisplayName("a model named like another predeclared identifier takes the Model prefix in any letter case")
  void aModelNamedLikeAPredeclaredIdentifierTakesThePrefix() {
    assertEquals("ModelString", new BetterGoCodegen().toModelName("string"));
    assertEquals("ModelType", new BetterGoCodegen().toModelName("Type"));
  }
}
