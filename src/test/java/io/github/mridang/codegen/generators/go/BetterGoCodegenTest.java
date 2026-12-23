package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.assertj.core.api.Assertions.assertThat;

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
import io.github.mridang.codegen.generators.operation.ServerPlacement;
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

  @Test
  void anInlineEnumOptionsParameterKeepsItsPlainType() {
    final CodegenParameter status = new CodegenParameter();
    status.paramName = "status";
    status.dataType = "string";
    status.isString = true;
    status.isPrimitiveType = true;
    status.isEnum = true;
    status._enum = List.of("available", "sold");
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "findPetsByStatus";

    final String file =
        new BetterGoCodegen()
            .generateOptionsFileContent(op, List.of(status), "FindPetsByStatusOptions");

    assertThat(file).contains("Status *string").doesNotContain("FindPetsByStatusStatus");
  }

  @Test
  void byteOrderMarkInAnEnumValueIsWrittenAsAnEscape() {
    assertThat(new BetterGoCodegen().toEnumValue("gold\uFEFF", "string"))
        .isEqualTo("\"gold\\ufeff\"");
  }

  /* F1154: an apiKey name goes into a Go string literal, so a quote, a backslash and a control
  character are escaped while a dollar sign and an interpolation opener stay literal. */
  @Test
  void escapesQuoteBackslashAndControlCharactersInAnApiKeyName() {
    assertThat(GoModelDescriptor.DESCRIPTOR.stringBody("X-Api\"Key\\")).isEqualTo("X-Api\\\"Key\\\\");
    assertThat(GoModelDescriptor.DESCRIPTOR.stringBody("X-$Key#{x}")).isEqualTo("X-$Key#{x}");
    assertThat(GoModelDescriptor.DESCRIPTOR.stringBody("a\nb\u0001")).isEqualTo("a\\nb\\x01");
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
      enumDefaults().fix(prop, new CodegenModel());
    }

    @javax.annotation.Nullable String unionDefault(String union, int branch, String type, String literal) {
      return schemaDefaults().formatUnionDefault(union, branch, type, literal);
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

  /* Two bare objects composed yield a model with no property and no open or closed rule; its file must still compile. */
  @Test
  void anEmptyObjectModelReadsItsObjectSoTheFileCompiles(@TempDir Path work) throws IOException {
    final Path spec = work.resolve("openapi.yaml");
    Files.writeString(
        spec,
        """
        openapi: 3.1.0
        info:
          title: Empty
          version: '1'
        paths: {}
        components:
          schemas:
            Blank:
              allOf: [{type: object}, {type: object}]
        """);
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

  @Test
  @DisplayName("an operation is stamped with the name of its method")
  void operationTextsSpellTheNames() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Watch";
    Map<String, Object> texts = BetterGoCodegen.operationTexts(op, Map.of());
    assertEquals("Watch", texts.get("goMethodName"));
    assertEquals("WatchStream", BetterGoCodegen.operationTexts(op,
        Map.of("streamOnly", true, "streamMethodName", "WatchStream")).get("goMethodName"));
  }

  private static CodegenParameter decidedParam(String name, boolean required) {
    final CodegenParameter p = new CodegenParameter();
    p.paramName = name.toLowerCase(java.util.Locale.ROOT);
    p.baseName = p.paramName;
    p.nameInPascalCase = name;
    p.required = required;
    p.vendorExtensions.put("decided",
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(p, "string", "getX", false));
    return p;
  }

  @Test
  @DisplayName("a plain form field does not keep its reserved characters")
  void parameterTextsSpellThePlainValue() {
    final CodegenParameter p = decidedParam("Name", false);
    final Map<String, Object> texts = BetterGoCodegen.parameterTexts(p,
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(p, "string", "getX", false));
    assertEquals("false", texts.get("goAllowReserved"));
  }

  @Test
  @DisplayName("a model field is masked, replaced and preset by value only when it is required and not nullable")
  void fieldSyntaxFollowsThePointer() {
    final Map<String, Object> values = Map.of("name", "Token");
    final Map<String, String> plain =
        new BetterGoCodegen().fieldSyntax().write(true, false, false, values::get);
    assertEquals(List.of("Token", "", ""), masks(plain));
    assertEquals("o.Token = value", plain.get("with"));
    assertEquals("Token: defaultToken,", plain.get("preset"));
    for (final Map<String, String> pointer : List.of(
        new BetterGoCodegen().fieldSyntax().write(true, true, false, values::get),
        new BetterGoCodegen().fieldSyntax().write(false, false, false, values::get),
        new BetterGoCodegen().fieldSyntax().write(false, true, false, values::get))) {
      assertEquals(List.of("", "Token", ""), masks(pointer));
      assertEquals("o.Token = &value", pointer.get("with"));
      assertEquals("Token: &defaultToken,", pointer.get("preset"));
    }
  }

  @Test
  @DisplayName("an optional nullable field with a default is a Nullable: unset takes the default, null is kept")
  void fieldSyntaxFollowsTheNullableWithADefault() {
    final Map<String, Object> values =
        Map.of("name", "Label", "value", "string", "default", "\"untitled\"");
    final Map<String, String> defaulted =
        new BetterGoCodegen().fieldSyntax().write(false, true, true, false, values::get);
    assertEquals("o.Label = NewNullable(value)", defaulted.get("with"));
    assertEquals("Label: NewNullable(defaultLabel),", defaulted.get("preset"));
    assertEquals("o.Label.IsUnset()", defaulted.get("seedUnset"));
    assertEquals("var defaultLabel string = \"untitled\"", defaulted.get("seedDefault"));
    assertEquals("NewNullable(defaultLabel)", defaulted.get("holds"));
    assertEquals(".Ptr()", defaulted.get("access"));
    assertEquals("o.Label = Nullable[string]{}", defaulted.get("without"));
    assertEquals(List.of("", "", "Label"), masks(defaulted));
  }

  /** The field under the one of the three ways to mask it that applies: a value, a pointer or a Nullable. */
  private static List<String> masks(final Map<String, String> forms) {
    return List.of(
        String.valueOf(forms.get("maskValue")),
        String.valueOf(forms.get("maskPointer")),
        String.valueOf(forms.get("maskNullable")));
  }

  @Test
  @DisplayName("an optional field with a default and a field with no default keep their pointer forms")
  void fieldSyntaxKeepsThePointerForNonNullableAndUndefaultedFields() {
    final Map<String, Object> values =
        Map.of("name", "Label", "value", "string", "default", "\"untitled\"");
    final Map<String, String> optionalDefault =
        new BetterGoCodegen().fieldSyntax().write(false, false, true, false, values::get);
    assertEquals("o.Label == nil", optionalDefault.get("seedUnset"));
    assertEquals("var defaultLabel string = \"untitled\"", optionalDefault.get("seedDefault"));
    assertEquals("&defaultLabel", optionalDefault.get("holds"));
    assertEquals("", optionalDefault.get("access"));
    assertEquals("o.Label = nil", optionalDefault.get("without"));
    final Map<String, String> undefaulted =
        new BetterGoCodegen().fieldSyntax().write(false, true, false, false, Map.of("name", "Label")::get);
    assertEquals("", undefaulted.get("seedUnset"));
    assertEquals("", undefaulted.get("access"));
    assertEquals("o.Label = nil", undefaulted.get("without"));
  }

  @Test
  @DisplayName("a declared server is written with escaped literals and one row per variable")
  void serverTextsSpellTheVariables() {
    final Map<String, Object> texts = BetterGoCodegen.serverTexts(Map.of(
        "serverUrl", "https://{region}.example.com", "serverDescription", "say \"hi\"",
        "serverVariables", List.of(
            Map.of("varName", "region", "varDefault", "eu", "varEnumValues", List.of("eu", "us")),
            Map.of("varName", "port", "varDefault", "443", "varDescription", "the port"))));
    assertEquals("", texts.get("goNameLiteral"));
    assertEquals("say \\\"hi\\\"", texts.get("goDescriptionLiteral"));
    assertEquals(List.of(Map.of("variables", List.of(
        Map.of("nameLiteral", "region", "defaultLiteral", "eu", "descriptionLiteral", "",
            "enums", List.of(Map.of("values", List.of(
                Map.of("value", "eu", "separator", ", "), Map.of("value", "us", "separator", "")))),
            "openMark", ""),
        Map.of("nameLiteral", "port", "defaultLiteral", "443", "descriptionLiteral", "the port",
            "enums", List.of(), "openMark", "nil")))), texts.get("goVariableBlocks"));
  }

  @Test
  @DisplayName("a server without variables has no block of variables")
  void serverTextsWithoutVariables() {
    assertEquals(List.of(),
        BetterGoCodegen.serverTexts(Map.of("serverUrl", "/")).get("goVariableBlocks"));
  }

  @Test
  void serverSelectorPlacement() {
    org.junit.jupiter.api.Assertions.assertEquals(ServerPlacement.MOVED_BEFORE_OPTIONS, new BetterGoCodegen().serverPlacement());
  }

  @Test
  void aRequiredNullableOptionsParameterIsAPointerAndEveryOtherOneIsNot() {
    final Map<String, Object> nullable = new HashMap<>(Map.of("requiredNullable", true));
    BetterGoCodegen.prepareOptionsParameter(nullable, true);
    assertEquals("*", nullable.get("pointerMark"));
    final Map<String, Object> required = new HashMap<>();
    BetterGoCodegen.prepareOptionsParameter(required, true);
    assertEquals("", required.get("pointerMark"));
    final Map<String, Object> optional = new HashMap<>(Map.of("requiredNullable", true));
    BetterGoCodegen.prepareOptionsParameter(optional, false);
    assertEquals("", optional.get("pointerMark"));
  }

  @Test
  void aGoIdentifierHoldsOnlyWordCharacters() {
    assertEquals("user_id", BetterGoCodegen.goIdentifier("user_id"));
    assertEquals("userid", BetterGoCodegen.goIdentifier("user-i.d"));
    assertEquals("N2fa", BetterGoCodegen.goIdentifier("2-fa"));
    assertEquals("N", BetterGoCodegen.goIdentifier("$"));
  }

  @Test
  void everyLineOfADocCommentStartsWithTheMarker() {
    assertEquals("one\n// two\n// three", new BetterGoCodegen().docProseText("one\r\ntwo\nthree"));
  }
}
