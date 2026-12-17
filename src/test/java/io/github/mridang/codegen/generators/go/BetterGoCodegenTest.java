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
  void byteOrderMarkInAnEnumValueIsWrittenAsAnEscape() {
    assertThat(new BetterGoCodegen().toEnumValue("gold\uFEFF", "string"))
        .isEqualTo("\"gold\\ufeff\"");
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
        "openapi: 3.1.0\n"
            + "info:\n  title: Empty\n  version: '1'\n"
            + "paths: {}\n"
            + "components:\n  schemas:\n    Blank:\n      allOf: [{type: object}, {type: object}]\n");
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
  @DisplayName("an operation that returns a model prints a pointer and nil, one that returns by value prints the value")
  void operationTextsSpellTheReturn() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Get";
    op.path = "/a";
    op.returnType = "Pet";
    Map<String, Object> texts = BetterGoCodegen.operationTexts(op, Map.of(), null);
    assertEquals("*Pet, ", texts.get("goReturns"));
    assertEquals("nil, ", texts.get("goErrReturn"));
    assertEquals("", texts.get("goEmptyDecl"));

    op.returnType = "[]Pet";
    op.vendorExtensions.put("returnByValue", true);
    texts = BetterGoCodegen.operationTexts(op, Map.of(), null);
    assertEquals("[]Pet, ", texts.get("goReturns"));
    assertEquals("*", texts.get("goDeref"));
    assertEquals("\tvar empty []Pet\n", texts.get("goEmptyDecl"));

    op.returnType = null;
    op.vendorExtensions.clear();
    texts = BetterGoCodegen.operationTexts(op, Map.of(), null);
    assertEquals("", texts.get("goReturns"));
    assertEquals("any", texts.get("goResultType"));
  }

  @Test
  @DisplayName("the stream, auth and content type texts follow the shared decisions")
  void operationTextsSpellTheCall() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Watch";
    op.path = "/a";
    Map<String, Object> texts = BetterGoCodegen.operationTexts(op, Map.of("securityNone", true,
        "streamTyped", true, "streamItem", "Pet", "effectiveConsumes", "application/json"), "[DONE]");
    assertEquals("noAuth", texts.get("goAuth"));
    assertEquals("decodeItem[Pet]", texts.get("goStreamDecoder"));
    assertEquals("&terminator", texts.get("goSseTerminatorArg"));
    assertEquals("\"application/json\"", texts.get("goContentType"));

    op.hasAuthMethods = true;
    op.vendorExtensions.put("hasMultipleConsumes", true);
    texts = BetterGoCodegen.operationTexts(op, Map.of("streamOnly", true, "streamsSse", true,
        "streamMethodName", "WatchStream"), null);
    assertEquals("nil", texts.get("goAuth"));
    assertEquals("decodeText", texts.get("goStreamDecoder"));
    assertEquals("requestContentTypeValue", texts.get("goContentType"));
    assertEquals("WatchStream", texts.get("goMethodName"));
    assertEquals("WithTimeout, WithHeaders, WithMaxRetries and WithRequestContentType, WithIdleTimeout"
        + " and WithMaxEventBytes, and for the reconnections WithMaxReconnects, WithReconnectDelay"
        + " and WithLastEventID", texts.get("goCallOptionsDoc"));
  }

  @Test
  @DisplayName("a paged operation prints its has_more reader only when the page declares the flag")
  void operationTextsSpellThePage() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "List";
    op.path = "/a";
    op.returnType = "Page";
    assertEquals("nil", BetterGoCodegen.operationTexts(op, Map.of(), null).get("goPageHasMore"));
    assertEquals("func(body Page) *bool { return pageFlag(body.HasMore) }",
        BetterGoCodegen.operationTexts(op,
            Map.of("pagination", Map.of("hasHasMore", true, "hasMorePropertyName", "HasMore")), null)
            .get("goPageHasMore"));
    assertEquals("lists List one page at a time",
        BetterGoCodegen.operationTexts(op, Map.of(), null).get("goPageSummary"));
  }

  @Test
  @DisplayName("a usage snippet declares every slot as a caller outside the SDK writes it, with its imports")
  void snippetTextsQualifyTypesAndImports() {
    final CodegenOperation op = new CodegenOperation();
    op.returnType = "Pet";
    op.bodyParam = new CodegenParameter();
    op.bodyParam.isModel = true;
    final List<Map<String, Object>> args = List.of(
        Map.of("kind", "path", "paramName", "id", "dataType", "int64"),
        Map.of("kind", "body", "paramName", "pet", "dataType", "Pet", "nullable", true),
        Map.of("kind", "options", "paramName", "options", "dataType", "GetOptions"),
        Map.of("kind", "server", "paramName", "server", "dataType", "GetServer"));
    final Map<String, Object> texts =
        BetterGoCodegen.snippetTexts(op, Map.of("signatureArgs", args), "example.com/sdk");
    assertEquals(", id int64, pet *models.Pet, options *opts.GetOptions, server example.com/sdk.GetServer",
        texts.get("goSnippetParams"));
    assertEquals(", id int64, , options *opts.GetOptions, ", texts.get("goSnippetPagedParams"));
    assertEquals("\t\"example.com/sdk/pkg/models\"\n\topts \"example.com/sdk/pkg/options\"\n",
        texts.get("goSnippetImports"));
    assertEquals("\topts \"example.com/sdk/pkg/options\"\n", texts.get("goSnippetPagedImports"));
    assertEquals("_, ", texts.get("goBlankResult"));
  }

  @Test
  @DisplayName("a usage snippet of an operation without a model body or options imports nothing")
  void snippetTextsWithoutImports() {
    final Map<String, Object> texts =
        BetterGoCodegen.snippetTexts(new CodegenOperation(), Map.of(), "example.com/sdk");
    assertEquals("", texts.get("goSnippetParams"));
    assertEquals("", texts.get("goSnippetImports"));
    assertEquals("", texts.get("goBlankResult"));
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
  @DisplayName("a required array or file form field is guarded against being unset, an optional one is not")
  void preludeTextsGuardRequiredFormFields() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Upload";
    final CodegenParameter list = decidedParam("Tags", true);
    list.isArray = true;
    final CodegenParameter file = decidedParam("Photo", true);
    file.isFile = true;
    final CodegenParameter optional = decidedParam("Notes", false);
    optional.isArray = true;
    op.formParams = new ArrayList<>(List.of(list, file, optional));
    BetterGoCodegen.stampPreludeTexts(op, "PetApi");
    final String guards = String.valueOf(op.vendorExtensions.get("goRequiredGuards"));
    assertThat(guards).contains("\tif len(options.Tags) == 0 {\n\t\treturn nil, fmt.Errorf(\"%w '%s' when calling"
        + " PetApi.Upload\", ErrMissingRequiredParameter, \"tags\")\n\t}\n");
    assertThat(guards).doesNotContain("Notes");
  }

  @Test
  @DisplayName("an operation without form fields declares its request body variable")
  void preludeTextsDeclareTheBody() {
    final CodegenOperation op = new CodegenOperation();
    BetterGoCodegen.stampPreludeTexts(op, "PetApi");
    assertEquals("\tvar requestBody any", op.vendorExtensions.get("goBodyDecl"));
    assertEquals("", op.vendorExtensions.get("goRawBody"));
    op.bodyParam = decidedParam("Pet", true);
    BetterGoCodegen.stampPreludeTexts(op, "PetApi");
    assertEquals("\tvar requestBody any = pet", op.vendorExtensions.get("goBodyDecl"));
  }

  @Test
  @DisplayName("a plain form field is written as the options field, dereferenced when it is a pointer")
  void parameterTextsSpellThePlainValue() {
    final CodegenParameter p = decidedParam("Name", false);
    final Map<String, Object> texts = BetterGoCodegen.parameterTexts(p,
        io.github.mridang.codegen.generators.operation.DecidedParameter.of(p, "string", "getX", false));
    assertEquals("options.Name", texts.get("goFormValue"));
    assertEquals("*options.Name", texts.get("goFormDerefValue"));
    assertEquals("false", texts.get("goAllowReserved"));
    assertEquals("fmt.Sprintf(\"%v\", styledValue)", texts.get("goPathValue"));
  }

  @Test
  @DisplayName("a model field is masked, replaced and preset by value only when it is required and not nullable")
  void fieldSyntaxFollowsThePointer() {
    final Map<String, Object> values = Map.of("name", "Token");
    final Map<String, String> plain =
        new BetterGoCodegen().fieldSyntax().write(true, false, false, values::get);
    assertEquals("\tmasked.Token = \"***\"", plain.get("mask"));
    assertEquals("\to.Token = value", plain.get("with"));
    assertEquals("\t\tToken: defaultToken,", plain.get("preset"));
    for (final Map<String, String> pointer : List.of(
        new BetterGoCodegen().fieldSyntax().write(true, true, false, values::get),
        new BetterGoCodegen().fieldSyntax().write(false, false, false, values::get),
        new BetterGoCodegen().fieldSyntax().write(false, true, false, values::get))) {
      assertEquals("\tif masked.Token != nil {\n\t\tmask := \"***\"\n\t\tmasked.Token = &mask\n\t}",
          pointer.get("mask"));
      assertEquals("\to.Token = &value", pointer.get("with"));
      assertEquals("\t\tToken: &defaultToken,", pointer.get("preset"));
    }
  }

  @Test
  @DisplayName("the example, scope and interface texts follow the return type, the scopes and the stream kind")
  void operationTextsSpellTheExampleAndTheInterface() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Ping";
    op.path = "/a";
    Map<String, Object> texts = BetterGoCodegen.operationTexts(op, Map.of(), null);
    assertEquals("err =", texts.get("goExampleAssign"));
    assertEquals("fmt.Println(\"done\")", texts.get("goExamplePrint"));
    assertEquals("none", texts.get("goScopeCell"));
    assertEquals("\"Ping\", \"PingWithHTTPInfo\", ", texts.get("goInterfaceMethods"));
    op.returnType = "Pet";
    texts = BetterGoCodegen.operationTexts(op, Map.of("streamOnly", true, "streamMethodName", "PingStream",
        "hasScopeSummary", true, "scopeSummary", "read"), null);
    assertEquals("result, err :=", texts.get("goExampleAssign"));
    assertEquals("fmt.Println(result)", texts.get("goExamplePrint"));
    assertEquals("read", texts.get("goScopeCell"));
    assertEquals("\"PingStream\", ", texts.get("goInterfaceMethods"));
  }

  @Test
  @DisplayName("a declared server is written with escaped literals and one entry per variable")
  void serverTextsSpellTheVariables() {
    final Map<String, Object> texts = BetterGoCodegen.serverTexts(Map.of(
        "serverUrl", "https://{region}.example.com", "serverDescription", "say \"hi\"",
        "serverVariables", List.of(
            Map.of("varName", "region", "varDefault", "eu", "varEnumValues", List.of("eu", "us")),
            Map.of("varName", "port", "varDefault", "443", "varDescription", "the port"))));
    assertEquals("", texts.get("goNameLiteral"));
    assertEquals("say \\\"hi\\\"", texts.get("goDescriptionLiteral"));
    assertEquals("map[string]ServerVariable{\n"
        + "\t\t\t\"region\": NewServerVariable(\n\t\t\t\t\"eu\",\n\t\t\t\t\"\",\n"
        + "\t\t\t\t[]string{ \"eu\", \"us\" },\n\t\t\t),\n"
        + "\t\t\t\"port\": NewServerVariable(\n\t\t\t\t\"443\",\n\t\t\t\t\"the port\",\n"
        + "\t\t\t\tnil,\n\t\t\t),\n\t\t}", texts.get("goVariables"));
  }

  @Test
  @DisplayName("a server without variables is written with an empty map")
  void serverTextsWithoutVariables() {
    assertEquals("map[string]ServerVariable{}",
        BetterGoCodegen.serverTexts(Map.of("serverUrl", "/")).get("goVariables"));
  }

  @Test
  void serverSelectorPlacement() {
    org.junit.jupiter.api.Assertions.assertEquals(ServerPlacement.MOVED_BEFORE_OPTIONS, new BetterGoCodegen().serverPlacement());
  }
}
