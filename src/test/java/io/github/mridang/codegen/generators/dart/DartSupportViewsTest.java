package io.github.mridang.codegen.generators.dart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class DartSupportViewsTest {

  private static final DocText DOCS = new DocText(DartModelDescriptor.DESCRIPTOR);

  private static Map<String, Object> decided(Map<String, Object> data) {
    Map<String, Object> out = new HashMap<>(data);
    out.put("decided", DecidedClient.of(out));
    DartSupportViews.decide(out, DOCS, text -> "q:" + text, text -> "l:" + text);
    return out;
  }

  private static CodegenOperation operation(String id, String returns, Map<String, Object> view, String... names) {
    CodegenOperation op = new CodegenOperation();
    op.operationId = id;
    op.returnType = returns;
    op.httpMethod = "GET";
    op.path = "/pets";
    Map<String, Object> keys = new HashMap<>(view);
    List<Map<String, Object>> arguments = new java.util.ArrayList<>();
    for (String name : names) {
      Map<String, Object> argument = new HashMap<>();
      argument.put("paramName", name);
      argument.put("dataType", "FindOptions");
      argument.put("decidedSlot", new DecidedArgumentSlot("options".equals(name) ? "options" : "path"));
      arguments.add(argument);
    }
    keys.put("signatureArgs", arguments);
    keys.put("signatureArgsNoServer", arguments);
    op.vendorExtensions.put("decided", new DecidedOperationView(op, keys::get));
    return op;
  }

  private static Map<String, Object> api(String name, CodegenOperation... ops) {
    Map<String, Object> operations = new HashMap<>();
    operations.put("classname", name + "Api");
    operations.put("classFilename", name + "_api");
    operations.put("clientPropertyName", name);
    operations.put("operation", List.of(ops));
    return Map.of("operations", operations);
  }

  @Test
  void anEmptyDocumentPrintsNoneOfTheOptionalParts() {
    Map<String, Object> data = decided(Map.of());
    for (String key : List.of("dartDigest", "dartApiKeyHeaderTests", "dartFirstErrorSchemas", "dartFirstApiGroups",
        "dartServers", "dartExampleCalls", "dartApis", "dartApiGroups", "dartFirstClientGroups", "dartSchemes",
        "dartFirstSchemes", "dartConstraints", "dartConstraintModels", "dartCredentialTests",
        "dartInfoBlocks", "dartBinaryStreams", "dartSchemeDescriptions", "dartFirstCalls", "dartFirstModels",
        "dartAuthors", "dartApiKeyAuth", "dartBasicAuth", "dartDeviceFlow", "dartOpenId")) {
      assertThat((List<?>) data.get(key)).as(key).isEmpty();
    }
    assertThat(data)
        .containsEntry("dartNoExample", List.of(true))
        .containsEntry("dartNoConstraints", List.of(true))
        .containsEntry("dartOtherLicense", List.of(true))
        .containsEntry("dartSchemeNotesParen", "")
        .containsEntry("dartSchemeNotesColon", "");
  }

  @Test
  void clientFlagsBecomeListsOfOneItem() {
    Map<String, Object> data = decided(Map.of(
        "hasDigestAuth", true, "hasApiKeyAuth", true, "hasBasicAuth", true,
        "hasOAuth2Password", true, "hasOAuth2Implicit", true, "hasOpenIdConnect", true,
        "hasOAuth2ClientCredentials", true, "hasOAuth2AuthorizationCode", true));
    for (String key : List.of("dartDigest", "dartApiKeyAuth", "dartBasicAuth", "dartPassword", "dartImplicit",
        "dartOpenId", "dartClientCredentials", "dartAuthorizationCode")) {
      assertThat((List<?>) data.get(key)).as(key).hasSize(1);
    }
  }

  @Test
  void onlyTheFirstErrorSchemaIsTested() {
    Map<String, Object> data = decided(Map.of("hasErrorSchemas", true, "errorSchemas", List.of("a", "b")));
    assertThat(data).containsEntry("dartFirstErrorSchemas", List.of("a"));
  }

  @Test
  void apiKeyHeaderLinesAreEscapedAndSkipNamelessRows() {
    assertThat(DartSupportViews.apiKeyHeaderLines(
        List.of(Map.of("nameLower", "x-api'key"), Map.of("nameLower", ""))))
        .containsExactly(BetterDartCodegen.escapeDartString("x-api'key"));
    assertThat(DartSupportViews.apiKeyHeaderLines(null)).isEmpty();
  }

  @Test
  void theFirstApiGroupIsTheOperationsOfTheFirstApi() {
    Map<String, Object> first = api("pets");
    assertThat(DartSupportViews.firstApiGroups(Map.of("apis", List.of(first, api("store")))))
        .containsExactly(first.get("operations"));
    assertThat(DartSupportViews.firstApiGroups(Map.of("apis", List.of()))).isEmpty();
    assertThat(DartSupportViews.firstApiGroups(Map.of("apis", List.of(Map.of())))).isEmpty();
  }

  @Test
  void thePubspecPrintsItsSpdxLicenseDescriptionAndLinks() {
    Map<String, Object> data = new HashMap<>(Map.of("licenseIsSpdx", true, "appDescription", "Pets",
        "homepageUrl", "https://example.com"));
    DartSupportViews.pubspec(data, UnaryOperator.identity());
    assertThat(data)
        .containsEntry("dartSpdxLicense", List.of(true))
        .containsEntry("dartOtherLicense", List.of())
        .containsEntry("dartDescriptions", List.of("Pets"))
        .containsEntry("dartDefaultDescriptions", List.of())
        .containsEntry("dartHomepageUrl", List.of("https://example.com"))
        .containsEntry("dartRepositoryUrl", List.of());
  }

  @Test
  void aPubspecWithoutADescriptionNamesTheApi() {
    Map<String, Object> data = new HashMap<>(Map.of("appName", "Petstore"));
    DartSupportViews.pubspec(data, UnaryOperator.identity());
    assertThat(data).containsEntry("dartDefaultDescriptions", List.of("Petstore"));
  }

  @Test
  void aServerWithoutVariablesPrintsTheEmptyMap() {
    Map<String, Object> row = DartSupportViews.servers(
        List.of(Map.of("serverIndex", 0, "serverUrl", "https://a")), DOCS).get(0);
    assertThat(row)
        .containsEntry("index", "0")
        .containsEntry("urlLiteral", "https://a")
        .containsEntry("docs", List.of())
        .containsEntry("noVariables", List.of(true))
        .containsEntry("variableBlocks", List.of());
  }

  @Test
  void aServerVariableListsItsValuesSeparated() {
    Map<String, Object> variable = Map.of("varName", "env", "varDefault", "prod", "hasEnumValues", true,
        "varEnumValues", List.of("prod", "test"));
    Map<String, Object> row = DartSupportViews.servers(List.of(Map.of(
        "serverDescription", "Main", "hasVariables", true,
        "serverVariables", List.of(variable, Map.of("varName", "free", "varEnumValues", List.of("x"))))), DOCS).get(0);
    assertThat(row).containsEntry("docs", List.of("Main")).containsEntry("noVariables", List.of());
    List<?> blocks = (List<?>) row.get("variableBlocks");
    List<?> variables = (List<?>) ((Map<?, ?>) blocks.get(0)).get("variables");
    assertThat(((Map<?, ?>) variables.get(0)).get("values")).isEqualTo(List.of(
        Map.of("literal", "prod", "separator", ", "), Map.of("literal", "test", "separator", "")));
    assertThat(((Map<?, ?>) variables.get(1)).get("values")).isEqualTo(List.of());
  }

  @Test
  void theExampleCallPassesNullsAndReplacesNothingButTheOptions() {
    Map<String, Object> call = DartSupportViews.exampleCall(
        operation("find", "Pet", Map.of(), "id", "options"), Map.of("clientPropertyName", "pets"));
    assertThat(call)
        .containsEntry("operationId", "find")
        .containsEntry("property", "pets")
        .containsEntry("returning", List.of(true))
        .containsEntry("silent", List.of())
        .containsEntry("nulls", List.of(", ", ""))
        .containsEntry("arguments", List.of(
            Map.of("placeholders", List.of(true), "optionsTypes", List.of()),
            Map.of("placeholders", List.of(), "optionsTypes", List.of("FindOptions"))));
  }

  @Test
  void anExampleThatReturnsNothingIsSilent() {
    assertThat(DartSupportViews.exampleCall(operation("drop", null, Map.of()), null))
        .containsEntry("silent", List.of(true))
        .containsEntry("property", "");
  }

  @Test
  void theExampleIsPrintedWhenTheDocumentOffersOne() {
    Map<String, Object> data = new HashMap<>(Map.of("hasExampleOperation", true,
        "exampleOperation", operation("find", "Pet", Map.of())));
    DartSupportViews.example(data, DecidedClient.of(data));
    assertThat((List<?>) data.get("dartExampleCalls")).hasSize(1);
    assertThat(data).containsEntry("dartNoExample", List.of());
  }

  @Test
  void theBarrelNamesTheLibrary() {
    Map<String, Object> data = new HashMap<>(Map.of("appName", "Petstore", "appDescriptionProse", "Sells pets"));
    DartSupportViews.barrel(data, DecidedClient.of(data), DOCS);
    assertThat(data)
        .containsEntry("dartLibraryName", "Petstore")
        .containsEntry("dartLibraryProse", "Sells pets");
  }

  @Test
  void theClientGroupsSayWhichOneIsLast() {
    Map<String, Object> data = new HashMap<>(Map.of("packageName", "pets",
        "dartApis", List.of(api("pets"), Map.of(), api("store"))));
    data.put("clientSchemes", List.of(Map.of("paramName", "key"), Map.of("paramName", "token")));
    DartSupportViews.client(data, DecidedClient.of(data));
    List<?> groups = (List<?>) data.get("dartApiGroups");
    assertThat(groups).hasSize(2);
    assertThat(((Map<?, ?>) groups.get(0)).get("terminator")).isEqualTo(",\n       ");
    assertThat(((Map<?, ?>) groups.get(1)).get("terminator")).isEqualTo(";");
    assertThat((List<?>) data.get("dartFirstClientGroups")).hasSize(1);
    assertThat(data)
        .containsEntry("dartTokenPrefix", "PETS")
        .containsEntry("dartFirstSchemes", List.of(Map.of("paramName", "key")))
        .containsEntry("dartSchemeNotesParen", " (`key`, `token`)")
        .containsEntry("dartSchemeNotesColon", ": `key`, `token`");
  }

  @Test
  void aStreamOnlyOperationIsListedByItsStreamMethod() {
    CodegenOperation stream = operation("events", null, Map.of("streamOnly", true));
    stream.vendorExtensions.put("op", Map.of("streamMethodName", "eventsStream"));
    CodegenOperation plain = operation("find", "Pet", Map.of());
    plain.vendorExtensions.put("op", Map.of("httpInfoName", "findWithHttpInfo"));
    assertThat(DartSupportViews.groupCalls(List.of(stream, plain))).containsExactly(
        Map.of("operationId", "events", "streamMethods", List.of("eventsStream"), "plainMethods", List.of()),
        Map.of("operationId", "find", "streamMethods", List.of(), "plainMethods", List.of("findWithHttpInfo")));
  }

  @Test
  void eachValidationKeywordFillsItsOwnListForEachCase() {
    eachValidationKeywordFillsItsOwnList("isPattern", "dartPatterns");
    eachValidationKeywordFillsItsOwnList("isMultipleOf", "dartMultiples");
    eachValidationKeywordFillsItsOwnList("isMinLength", "dartShorterText");
    eachValidationKeywordFillsItsOwnList("isMaxLength", "dartLongerText");
    eachValidationKeywordFillsItsOwnList("isMinItems", "dartShorterSize");
    eachValidationKeywordFillsItsOwnList("isMinProperties", "dartShorterSize");
    eachValidationKeywordFillsItsOwnList("isMaxItems", "dartLongerSize");
    eachValidationKeywordFillsItsOwnList("isMaxProperties", "dartLongerSize");
    eachValidationKeywordFillsItsOwnList("isMinimum", "dartNumberBounds");
    eachValidationKeywordFillsItsOwnList("isMaximum", "dartNumberBounds");
    eachValidationKeywordFillsItsOwnList("isExclusiveMinimum", "dartNumberBounds");
    eachValidationKeywordFillsItsOwnList("isExclusiveMaximum", "dartNumberBounds");
  }

  private void eachValidationKeywordFillsItsOwnList(String keyword, String list) {
    Map<String, Object> check = new HashMap<>(Map.of(keyword, true));
    DartSupportViews.constraintCheck(check, false);
    for (String key : List.of("dartPatterns", "dartMultiples", "dartShorterText", "dartLongerText",
        "dartShorterSize", "dartLongerSize", "dartNumberBounds", "dartDecimalBounds")) {
      assertThat((List<?>) check.get(key)).as(key).hasSize(key.equals(list) ? 1 : 0);
    }
  }

  @Test
  void aDecimalBoundCarriesItsOperatorForEachCase() {
    aDecimalBoundCarriesItsOperator("isMinimum", "<");
    aDecimalBoundCarriesItsOperator("isMaximum", ">");
    aDecimalBoundCarriesItsOperator("isExclusiveMinimum", "<=");
    aDecimalBoundCarriesItsOperator("isExclusiveMaximum", ">=");
  }

  private void aDecimalBoundCarriesItsOperator(String keyword, String operator) {
    Map<String, Object> check = new HashMap<>(Map.of(keyword, true));
    DartSupportViews.constraintCheck(check, true);
    assertThat(check)
        .containsEntry("dartDecimalBounds", List.of(Map.of("operator", operator)))
        .containsEntry("dartNumberBounds", List.of());
  }

  @Test
  void aValidationKeywordWithNoDartConditionIsRefused() {
    assertThatThrownBy(() -> DartSupportViews.constraintCheck(new HashMap<>(Map.of("isContains", true)), false))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void constraintModelsAreDecoratedPropertyByProperty() {
    Map<String, Object> property = new HashMap<>(Map.of("strict", true, "hasNestedModel", true,
        "checks", List.of(new HashMap<>(Map.of("isMinLength", true, "message", "too short")))));
    Map<String, Object> loose = new HashMap<>(Map.of("hasNestedItemsModel", true));
    CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(property, loose));
    Map<String, Object> data = new HashMap<>(Map.of("hasConstraintModels", true,
        "constraintModels", List.of(model), "dartConstraintHasPattern", true));
    DartSupportViews.constraints(data, DecidedClient.of(data));
    assertThat(data)
        .containsEntry("dartConstraints", List.of(true))
        .containsEntry("dartNoConstraints", List.of())
        .containsEntry("dartConstraintHasPattern", List.of(true))
        .containsEntry("dartConstraintHasDecimal", List.of());
    assertThat(property)
        .containsEntry("dartStrict", List.of(true))
        .containsEntry("dartNestedModels", List.of(true))
        .containsEntry("dartNestedItems", List.of());
    assertThat(loose)
        .containsEntry("dartLoose", List.of(true))
        .containsEntry("dartNestedItems", List.of(true));
    assertThat(((Map<?, ?>) ((List<?>) property.get("checks")).get(0)).get("messageLiteral"))
        .isEqualTo("too short");
  }

  @Test
  void onlySchemesWithATestOfTheirOwnGetOne() {
    Map<String, Object> named = Map.of("hasAuthSchemeTest", true);
    Map<String, Object> data = new HashMap<>(Map.of("hasCredentialEnvVars", true,
        "credentialSchemes", List.of(named, Map.of())));
    DartSupportViews.tests(data, DecidedClient.of(data));
    assertThat(data)
        .containsEntry("dartAuthSchemeTests", List.of(named))
        .containsEntry("dartCredentialTests", List.of(true));
  }

  @Test
  void authorsAreAListWhateverTheirShape() {
    Map<String, Object> one = new HashMap<>(Map.of("authors", "Ada"));
    DartSupportViews.tests(one, DecidedClient.of(one));
    assertThat(one).containsEntry("dartAuthors", List.of("Ada"));
    Map<String, Object> many = new HashMap<>(Map.of("authors", List.of("Ada", "Bob")));
    DartSupportViews.tests(many, DecidedClient.of(many));
    assertThat(many).containsEntry("dartAuthors", List.of("Ada", "Bob"));
  }

  @Test
  void roundTripsAreSplitIntoTuplesAndModels() {
    CodegenModel plain = new CodegenModel();
    plain.classname = "Pet";
    CodegenModel tuple = new CodegenModel();
    tuple.classname = "Pair";
    tuple.vendorExtensions.put("isTuple", true);
    tuple.vendorExtensions.put("dartTupleCodec", "pair");
    CodegenProperty number = new CodegenProperty();
    number.isInteger = true;
    tuple.vars.add(number);
    Map<String, Object> data = new HashMap<>();
    DartSupportViews.roundTrips(data, List.of(Map.of("model", plain), Map.of("model", tuple)));
    assertThat(data).containsEntry("dartModelRoundTrips", List.of("Pet"));
    assertThat(data).containsEntry("dartTupleRoundTrips", List.of(Map.of(
        "classname", "Pair", "codec", "pair", "samples", List.of(DartSupportViews.sample(number, true)))));
  }

  @Test
  void aTupleSampleFollowsTheTypeOfItsItemForEachCase() {
    aTupleSampleFollowsTheTypeOfItsItem("double", "1.5");
    aTupleSampleFollowsTheTypeOfItsItem("float", "1.5");
    aTupleSampleFollowsTheTypeOfItsItem("number", "1.5");
    aTupleSampleFollowsTheTypeOfItsItem("integer", "2");
    aTupleSampleFollowsTheTypeOfItsItem("long", "2");
    aTupleSampleFollowsTheTypeOfItsItem("string", "'sample'");
    aTupleSampleFollowsTheTypeOfItsItem("boolean", "true");
  }

  @Test
  void aTupleSampleWithNoTypeWritesNoLiteral() {
    assertThat(DartSupportViews.sampleLiteral(new CodegenProperty())).isEmpty();
  }

  @Test
  void aTupleSampleWithSeveralTypesWritesEachLiteralInOrder() {
    CodegenProperty property = new CodegenProperty();
    property.isString = true;
    property.isInteger = true;
    assertThat(DartSupportViews.sampleLiteral(property)).isEqualTo("2'sample'");
  }

  @Test
  void aGroupEndsTheClientConstructorWithItsTerminator() {
    assertThat(DartSupportViews.groupTerminator(0, 2)).isEqualTo(",\n       ");
    assertThat(DartSupportViews.groupTerminator(1, 2)).isEqualTo(";");
    assertThat(DartSupportViews.groupTerminator(0, 1)).isEqualTo(";");
  }

  @Test
  void aSecuritySchemeListNamesEachSchemeInBackticks() {
    assertThat(DartSupportViews.schemeNames(List.of())).isEmpty();
    assertThat(DartSupportViews.schemeNames(List.of(Map.of("paramName", "key")))).isEqualTo("`key`");
  }

  @Test
  void anOperationRowNamesItsScopesOrNone() {
    assertThat(DartSupportViews.scopeText(true, Map.of("scopeSummary", "read"))).isEqualTo("read");
    assertThat(DartSupportViews.scopeText(true, null)).isEmpty();
    assertThat(DartSupportViews.scopeText(false, Map.of())).isEqualTo("none");
  }

  private void aTupleSampleFollowsTheTypeOfItsItem(String kind, String literal) {
    CodegenProperty property = new CodegenProperty();
    property.isDouble = "double".equals(kind);
    property.isFloat = "float".equals(kind);
    property.isNumber = "number".equals(kind);
    property.isInteger = "integer".equals(kind);
    property.isLong = "long".equals(kind);
    property.isString = "string".equals(kind);
    property.isBoolean = "boolean".equals(kind);
    Map<String, Object> sample = DartSupportViews.sample(property, false);
    assertThat(sample).containsEntry("separator", ", ").containsEntry("literal", literal);
  }

  @Test
  void theReadmeListsItsMetadata() {
    Map<String, Object> data = decided(Map.of("hasInfoBlock", true, "appSummary", "Pets",
        "licenseName", "MIT", "licenseUrl", "https://mit", "repositoryUrl", "https://repo"));
    assertThat(data)
        .containsEntry("dartInfoBlocks", List.of(true))
        .containsEntry("dartReadmeAppSummary", List.of("Pets"))
        .containsEntry("dartReadmeInfoContactName", List.of())
        .containsEntry("dartReadmeLicenses", List.of(Map.of("name", "MIT", "urls", List.of("https://mit"))))
        .containsEntry("dartReadmeRepositoryUrl", List.of("https://repo"))
        .containsEntry("dartReadmeRepositoryGaps", List.of(true));
  }

  @Test
  void aLicenseWithoutAUrlHasNoLink() {
    Map<String, Object> data = decided(Map.of("licenseName", "MIT", "homepageUrl", "https://home"));
    assertThat(data)
        .containsEntry("dartReadmeLicenses", List.of(Map.of("name", "MIT", "urls", List.of())))
        .containsEntry("dartReadmeRepositoryGaps", List.of());
  }

  @Test
  void securitySchemesAreListedWithTheScopesOfEachOperation() {
    CodegenOperation scoped = operation("find", "Pet", Map.of("hasScopeSummary", true));
    scoped.vendorExtensions.put("op", Map.of("scopeSummary", "read"));
    CodegenOperation open = operation("ping", null, Map.of());
    Map<String, Object> data = decided(Map.of("hasSecuritySchemeDescriptions", true,
        "securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "A key")),
        "apiInfo", Map.of("apis", List.of(api("pets", scoped, open), Map.of()))));
    assertThat(data).containsEntry("dartSchemeDescriptions", List.of(Map.of(
        "schemes", List.of(Map.of("schemeId", "key", "text", "l:A key")),
        "operations", List.of(
            Map.of("operationId", "find", "httpMethod", "GET", "path", "/pets",
                "scopeText", "read"),
            Map.of("operationId", "ping", "httpMethod", "GET", "path", "/pets",
                "scopeText", "none")))));
  }

  @Test
  void aStreamCallNamesItsParametersAndMethods() {
    CodegenOperation op = operation("events", null, Map.of(), "id", "limit");
    op.vendorExtensions.put("op", Map.of("streamMethodName", "eventsStream", "pagesMethodName", "eventsPages"));
    Map<String, Object> call = DartSupportViews.streamCall(true, op, Map.of("clientPropertyName", "pets")).get(0);
    assertThat(call)
        .containsEntry("property", "pets")
        .containsEntry("streamMethodName", "eventsStream")
        .containsEntry("pagesMethodName", "eventsPages")
        .containsEntry("names", List.of(Map.of("separator", "", "name", "id"), Map.of("separator", ", ", "name", "limit")));
    assertThat((List<?>) call.get("parameters")).hasSize(2);
  }

  @Test
  void aStreamCallIsLeftOutWhenNoneIsOffered() {
    assertThat(DartSupportViews.streamCall(false, operation("events", null, Map.of()), null)).isEmpty();
    assertThat(DartSupportViews.streamCall(true, null, null)).isEmpty();
  }

  @Test
  void theFirstCallIsTheFirstOperationOfTheFirstApi() {
    Map<String, Object> call = DartSupportViews.firstCall(
        List.of(api("pets", operation("find", "Pet", Map.of(), "id"), operation("drop", null, Map.of())))).get(0);
    assertThat(call).containsEntry("operationId", "find").containsEntry("property", "pets");
    assertThat(DartSupportViews.firstCall(List.of())).isEmpty();
    assertThat(DartSupportViews.firstCall(List.of(Map.of()))).isEmpty();
    assertThat(DartSupportViews.firstCall(List.of(api("pets")))).isEmpty();
  }

  @Test
  void theFirstModelIsNamedForTheCopyExample() {
    CodegenModel model = new CodegenModel();
    model.classname = "Pet";
    Map<String, Object> data = decided(Map.of("models", List.of(Map.of("model", model))));
    assertThat(data).containsEntry("dartFirstModels", List.of("Pet"));
  }

  @Test
  void anErrorSchemaUnderAFamilyTakesItsStatus() {
    Map<String, Object> context = new HashMap<>(Map.of("parentFilename", "client_exception",
        "statuses", List.of(400, 404), "parentIsFamily", true));
    DartSupportViews.decideErrorSchema(context);
    assertThat(context)
        .containsEntry("dartParentImports", List.of("client_exception"))
        .containsEntry("dartFamily", List.of(true))
        .containsEntry("dartNotFamily", List.of())
        .containsEntry("dartStatuses", List.of(
            Map.of("status", "400", "separator", ", "), Map.of("status", "404", "separator", "")));
  }

  @Test
  void anErrorSchemaUnderTheApiExceptionImportsNoParent() {
    Map<String, Object> context = new HashMap<>(Map.of("parentIsApi", true));
    DartSupportViews.decideErrorSchema(context);
    assertThat(context)
        .containsEntry("dartParentImports", List.of())
        .containsEntry("dartNotFamily", List.of(true));
  }

  @Test
  void aSchemePrintsItsDeprecationAndMetadataUrlWhenItHasThem() {
    Map<String, Object> marked = new HashMap<>(Map.of("schemeDeprecated", true, "hasOAuth2MetadataUrl", true));
    Map<String, Object> plain = new HashMap<>();
    DartSupportViews.decideScheme(marked);
    DartSupportViews.decideScheme(plain);
    assertThat(marked).containsEntry("dartDeprecations", List.of(true)).containsEntry("dartMetadataUrls", List.of(true));
    assertThat(plain).containsEntry("dartDeprecations", List.of()).containsEntry("dartMetadataUrls", List.of());
  }
}
