package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

@SuppressWarnings("NullAway")
class DartOperationViewTest {

  private final CodegenOperation op = new CodegenOperation();
  private final Map<String, Object> keys = new HashMap<>();
  private final Map<String, Object> deco = new HashMap<>();
  private final Map<String, Object> options = new HashMap<>();
  private final DartOperationView view;

  DartOperationViewTest() {
    op.operationId = "find";
    op.vendorExtensions.put("decided", new DecidedOperationView(op, keys::get));
    op.vendorExtensions.put("op", deco);
    view = new DartOperationView(op, options);
  }


  private List<?> flag(String name) {
    return view.when().getOrDefault(name, List.of());
  }

  @Test
  void aListHasAnItemExactlyWhenItsDecisionIsTrueForEachCase() throws ReflectiveOperationException {
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opStreamOnly", "streamOnly");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasPagesMethod", "hasPagesMethod");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasMultipleConsumes", "hasMultipleConsumes");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasOptionsParam", "hasOptionsParam");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasOperationExamples", "hasOperationExamples");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasExposedExtensions", "hasExposedExtensions");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opStreamRecordSeparated", "streamRecordSeparated");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasErrorSchemaResponses", "hasErrorSchemaResponses");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opStreamsBinary", "streamsBinary");
    new DartOperationViewTest().aListHasAnItemExactlyWhenItsDecisionIsTrue("opHasMediaRangeConsumes", "hasMediaRangeConsumes");
  }

  private void aListHasAnItemExactlyWhenItsDecisionIsTrue(String method, String key) throws ReflectiveOperationException {
    assertThat(flag(method)).isEmpty();
    keys.put(key, true);
    assertThat(flag(method)).hasSize(1);
  }

  @Test
  void aPagingListFollowsThePaginationForEachCase() throws ReflectiveOperationException {
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingUrlPaged", "isUrlPaged");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingToken", "isToken");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingId", "isId");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingOffset", "isOffset");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingPage", "isPage");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingLink", "isLink");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingBody", "isBody");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingHasHasMore", "hasHasMore");
    new DartOperationViewTest().aPagingListFollowsThePagination("pagingItemsFromBody", "itemsFromBody");
  }

  private void aPagingListFollowsThePagination(String method, String key) throws ReflectiveOperationException {
    assertThat(flag(method)).isEmpty();
    keys.put("pagination", Map.of(key, true));
    assertThat(flag(method)).hasSize(1);
  }

  @Test
  void theHasMoreClauseNamesTheFlagOnlyWhenThePageHasOne() {
    deco.put("pagination", Map.of("hasMoreProperty", "more"));
    assertThat(view.hasMoreClause()).isEmpty();
    keys.put("pagination", Map.of("hasHasMore", true));
    assertThat(view.hasMoreClause()).isEqualTo(" or when its `more` is false");
  }

  @Test
  void aNextUrlTypedAsAUriIsNoted() {
    assertThat(view.nextUrlIsUri()).isFalse();
    assertThat(view.nextUrlAccessor()).isEmpty();
    deco.put("pagination", Map.of("nextUrlIsUri", true));
    assertThat(view.nextUrlIsUri()).isTrue();
    assertThat(view.nextUrlAccessor()).isEqualTo("?.toString()");
  }

  @Test
  void aDeprecatedOperationIsMarked() {
    assertThat(view.deprecationLines()).isEmpty();
    op.isDeprecated = true;
    assertThat(view.deprecationLines()).containsExactly("@Deprecated('This operation is deprecated.')");
  }

  @Test
  void theReturnTypeDecidesTheResult() {
    assertThat(view.resultType()).isEqualTo("void");
    assertThat(view.returnTypeName()).isEmpty();
    deco.put("httpInfoName", "findWithHttpInfo");
    assertThat(view.discardedCallLines()).containsExactly("await findWithHttpInfo();");
    op.returnType = "Pet";
    assertThat(view.resultType()).isEqualTo("Pet");
    assertThat(view.returning()).isTrue();
    assertThat(view.discardedCallLines()).isEmpty();
  }

  @Test
  void theReturnTypeLineIsPrintedUnlessTheOperationStreamsBytes() {
    op.returnType = "Pet";
    assertThat(view.returnTypeLines()).containsExactly("Pet");
    keys.put("streamsBinary", true);
    assertThat(view.returnTypeLines()).isEmpty();
  }

  private void arguments(String... names) {
    List<Map<String, Object>> args = new ArrayList<>();
    for (String name : names) {
      args.add(new HashMap<>(Map.of("paramName", name, "dataType", "FindOptions",
          "decidedSlot", new DecidedArgumentSlot("options".equals(name) ? "options" : "path"))));
    }
    keys.put("signatureArgs", args);
  }

  @Test
  void theArgumentsOfACallAreNamedInOrder() {
    arguments("id", "options");
    assertThat(view.leadingArgumentNames()).containsExactly("id", "options");
    assertThat(view.argumentNames()).isEqualTo("id, options");
    assertThat(view.leadingPageArguments()).hasSize(2);
    assertThat(view.when().getOrDefault("optionsArgument", java.util.List.of())).hasSize(1);
  }

  @Test
  void aPageFetchReplacesTheOptionsArgument() {
    arguments("id", "options");
    assertThat(view.fetchArguments()).containsExactly(
        Map.of("separator", "", "pageOptions", List.of(), "plainNames", List.of("id")),
        Map.of("separator", ", ", "pageOptions", List.of(true), "plainNames", List.of()));
  }

  @Test
  void onlyOptionsThatMayBeLeftOutHaveADefault() {
    arguments("options");
    assertThat(view.defaultedOptionsTypes()).containsExactly("FindOptions");
    keys.put("optionsParamRequired", true);
    assertThat(view.defaultedOptionsTypes()).isEmpty();
  }

  @Test
  void anOperationWithoutArgumentsHasNoParameters() {
    assertThat(view.parameters()).isEmpty();
    assertThat(view.when().getOrDefault("optionsArgument", java.util.List.of())).isEmpty();
  }

  @Test
  void summaryAndNotesAreDocumentationLines() {
    assertThat(view.summaryDocs()).isEmpty();
    op.summary = "Find";
    op.notes = "Finds a pet";
    assertThat(view.summaryDocs()).containsExactly("Find");
    assertThat(view.notesDocs()).containsExactly("Finds a pet");
  }

  @Test
  void theScopeNoteIsPrintedWhenThereAreScopes() {
    deco.put("scopesNote", "read");
    assertThat(view.scopeNotes()).isEmpty();
    keys.put("hasScopeSummary", true);
    assertThat(view.scopeNotes()).containsExactly("read");
  }

  @Test
  void responseSummariesMayBeOneOrMany() {
    assertThat(view.responseSummaryDocs()).isEmpty();
    keys.put("responseSummaries", "OK");
    assertThat(view.responseSummaryDocs()).containsExactly("OK");
    keys.put("responseSummaries", List.of("OK", "Gone"));
    assertThat(view.responseSummaryDocs()).containsExactly("OK", "Gone");
  }

  @Test
  void onlyDescribedParametersAreDocumented() {
    CodegenParameter described = new CodegenParameter();
    described.paramName = "id";
    described.description = "The id";
    CodegenParameter bare = new CodegenParameter();
    bare.paramName = "limit";
    op.allParams = List.of(described, bare);
    assertThat(view.parameterDocs()).containsExactly(Map.of("paramName", "id", "text", "The id (optional)"));
  }

  @Test
  void parametersWithoutADecisionHaveNoNamedExamples() {
    CodegenParameter parameter = new CodegenParameter();
    parameter.paramName = "id";
    op.allParams = List.of(parameter);
    assertThat(view.namedExampleDocs()).isEmpty();
  }

  public static final class Holder {
    public final String name = "by field";

    public String value() {
      return "by method";
    }
  }

  @Test
  void aFieldIsReadFromAMapAFieldOrAnAccessor() {
    assertThat(DartOperationView.field(Map.of("name", "by key"), "name")).isEqualTo("by key");
    assertThat(DartOperationView.field(new Holder(), "name")).isEqualTo("by field");
    assertThat(DartOperationView.field(new Holder(), "value")).isEqualTo("by method");
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> DartOperationView.field(new Holder(), "absent"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void presenceIsFalseForNullFalseEmptyListAndEmptyText() {
    assertThat(OptionalBlock.isSet(null)).isFalse();
    assertThat(OptionalBlock.isSet(false)).isFalse();
    assertThat(OptionalBlock.isSet(List.of())).isFalse();
    assertThat(OptionalBlock.isSet("")).isFalse();
    assertThat(OptionalBlock.isSet(true)).isTrue();
    assertThat(OptionalBlock.isSet(List.of(1))).isTrue();
    assertThat(OptionalBlock.isSet("x")).isTrue();
  }

  @Test
  void externalDocumentationIsLinked() {
    assertThat(view.externalDocs()).isEmpty();
    op.externalDocs = new ExternalDocumentation().url("https://docs").description("Read");
    assertThat(view.externalDocs()).containsExactly(Map.of("url", "https://docs", "text", "Read"));
  }

  @Test
  void operationExamplesPrintADescriptionOnlyWhenTheyHaveOne() {
    keys.put("operationExamples", List.of(
        Map.of("heading", "A", "summary", "One", "hasDescription", true, "description", "First", "value", "1"),
        Map.of("heading", "B", "summary", "Two", "value", "2")));
    assertThat(view.operationExampleDocs()).containsExactly(
        Map.of("heading", "A", "summary", "One", "descriptions", List.of("First"), "value", "1"),
        Map.of("heading", "B", "summary", "Two", "descriptions", List.of(), "value", "2"));
  }

  @Test
  void exposedExtensionsAreDocumented() {
    keys.put("exposedExtensions", List.of(Map.of("name", "x-owner", "value", "pets")));
    assertThat(view.exposedExtensionDocs()).containsExactly(Map.of("name", "x-owner", "value", "pets"));
  }

  @Test
  void aThrownResponseIsNamedBySchemaOrByStatus() {
    keys.put("errorResponses", List.of(
        Map.of("status", "404", "statusClassName", "NotFoundException"),
        Map.of("status", "409", "hasSchema", true, "schemaClassName", "ClashException", "schemaName", "Clash")));
    assertThat(view.thrownDocs()).containsExactly(
        Map.of("status", "404", "className", "NotFoundException", "schemaBodies", List.of()),
        Map.of("status", "409", "className", "ClashException", "schemaBodies", List.of("Clash")));
  }

  @Test
  void theOperationIdOnTheWireIsTheWrittenOneWhenThereIsOne() {
    final DecidedOperationView decided = new DecidedOperationView(op, keys::get)
        .withLiteralSpelling(DartModelDescriptor.DESCRIPTOR::stringBody);
    assertThat(decided.opIdLiteral()).isEqualTo("find");
    op.operationIdOriginal = "find-pet";
    assertThat(decided.opIdLiteral()).isEqualTo("find-pet");
  }

  @Test
  void thePathIsEscaped() {
    op.path = "/pets/$id";
    final DecidedOperationView decided = new DecidedOperationView(op, keys::get)
        .withLiteralSpelling(DartModelDescriptor.DESCRIPTOR::stringBody);
    assertThat(decided.opUrlTemplate()).isEqualTo("/pets/\\$id");
    op.path = "/a\tb\"c";
    assertThat(decided.opUrlTemplate()).isEqualTo("/a\\tb\"c");
  }

  @Test
  void mediaTypesAreSeparated() {
    op.produces = List.of(Map.of("mediaType", "application/json"), Map.of("mediaType", "text/plain"));
    op.consumes = List.of(Map.of("mediaType", "application/xml"));
    assertThat(view.acceptedTypes()).containsExactly(
        Map.of("mediaType", "application/json", "separator", ", "), Map.of("mediaType", "text/plain", "separator", ""));
    assertThat(view.declaredTypes()).containsExactly(Map.of("mediaType", "application/xml", "separator", ""));
    assertThat(DartOperationView.separated(null, "name")).isEmpty();
  }

  @Test
  void anOperationWithoutABodyParameterIsNotRaw() {
    assertThat(view.rawBody()).isFalse();
  }

  @Test
  void theAuthArgumentFollowsTheSecurityOfTheOperation() {
    assertThat(view.authArgument()).isEqualTo("null");
    keys.put("securityNone", true);
    assertThat(view.authArgument()).isEqualTo("noAuth");
    keys.put("hasSecuritySchemes", true);
    assertThat(view.authArgument()).isEqualTo("auth");
  }

  @Test
  void theStreamInvokerFollowsTheStreamKind() {
    assertThat(view.streamInvoker()).isEqualTo("invokeForJsonLines");
    assertThat(view.eventStream()).isEqualTo("false");
    keys.put("streamsSse", true);
    assertThat(view.streamInvoker()).isEqualTo("invokeForSse");
    assertThat(view.eventStream()).isEqualTo("true");
  }

  @Test
  void aCallIsNamedAfterItsMethodAndTakesTheArgumentsOfIt() {
    op.operationId = "find";
    deco.put("helperName", "find");
    arguments("id", "options");
    assertThat(view.callName()).isEqualTo("_findCall");
    assertThat(view.methodName()).isEqualTo("find");
    assertThat(view.leadingParameters()).hasSize(2);
    assertThat(view.leadingArgumentNames()).containsExactly("id", "options");
    assertThat(view.requestParameters()).isEqualTo(view.parameters());
    keys.put("hasMultipleConsumes", true);
    assertThat(view.leadingParameters()).endsWith("String? requestContentType");
    assertThat(view.leadingArgumentNames()).endsWith("requestContentType");
    assertThat(view.requestParameters()).endsWith(", [String? requestContentType]");
  }

  @Test
  void theCallOfAStreamTakesTheStreamOptionsToo() {
    op.operationId = "watch";
    deco.put("helperName", "watchStream");
    deco.put("streamMethodName", "watchStream");
    keys.put("streamOnly", true);
    arguments("options");
    assertThat(view.callName()).isEqualTo("_watchStreamCall");
    assertThat(view.methodName()).isEqualTo("watchStream");
    assertThat(view.leadingParameters()).endsWith("StreamOptions? streamOptions");
    assertThat(view.leadingArgumentNames()).containsExactly("options", "streamOptions");
    assertThat(view.requestParameters()).endsWith(", [StreamOptions? streamOptions]");
  }

  @Test
  void onlyThePageFetchPassesTheUrlOfThePage() {
    arguments("options");
    assertThat(view.resultArguments()).isEqualTo("options");
    keys.put("pagination", Map.of("isUrlPaged", true));
    assertThat(view.leadingParameters()).endsWith("String? pageUrl");
    assertThat(view.leadingArgumentNames()).containsExactly("options", "null");
    assertThat(view.resultArguments()).isEqualTo("options, pageUrl");
    assertThat(view.argumentNames()).isEqualTo("options");
  }

  @Test
  void theItemDecoderOfATypedStreamIsOneOfThree() {
    keys.put("streamTyped", true);
    deco.put("streamItem", "Pet");
    assertThat(view.rawItemTypes()).containsExactly("Pet");
    deco.put("streamItemIsModel", true);
    assertThat(view.factoryItemTypes()).containsExactly("Pet");
    assertThat(view.rawItemTypes()).isEmpty();
    deco.put("streamItemDecode", "decodePet");
    assertThat(view.ownItemDecoders()).containsExactly("decodePet");
    assertThat(view.factoryItemTypes()).isEmpty();
  }

  @Test
  void aTerminatorIsPrintedForServerSentEventsThatHaveOne() {
    keys.put("streamsSse", true);
    assertThat(view.terminators()).isEmpty();
    options.put("hasSseTerminator", true);
    options.put("sseTerminator", "[DONE]");
    assertThat(view.terminators()).containsExactly("[DONE]");
  }

  @Test
  void theResponseIsDecodedByStatusOrByItsOneType() {
    op.returnType = "Pet";
    deco.put("returnDeserialize", "decodePet");
    assertThat(view.returnDeserializers()).containsExactly("decodePet");
    assertThat(view.when().getOrDefault("decodedByStatus", java.util.List.of())).isEmpty();
    keys.put("hasMultiple2xx", true);
    assertThat(view.returnDeserializers()).isEmpty();
    assertThat(view.when().getOrDefault("decodedByStatus", java.util.List.of())).hasSize(1);
  }

  @Test
  void successRowsAreARangeOrAStatus() {
    keys.put("successResponses", List.of(
        Map.of("isRange", true, "decodeText", "a"), Map.of("statusCode", "201", "decodeText", "b")));
    assertThat(view.successRows()).containsExactly(
        Map.of("statusTest", "statusCode >= 200 && statusCode < 300", "decodeText", "a"),
        Map.of("statusTest", "statusCode == 201", "decodeText", "b"));
  }

  @Test
  void theStreamAndContentTypeParametersFollowTheDeclaredConsumes() {
    assertThat(view.streamParameters()).isEqualTo("StreamOptions? streamOptions");
    assertThat(view.contentTypeParameter()).isEmpty();
    assertThat(view.contentTypeArgument()).isEmpty();
    keys.put("hasMultipleConsumes", true);
    assertThat(view.streamParameters()).isEqualTo("String? requestContentType, StreamOptions? streamOptions");
    assertThat(view.contentTypeParameter()).isEqualTo(", [String? requestContentType]");
    assertThat(view.contentTypeArgument()).isEqualTo(", requestContentType");
  }

  @Test
  void theOptionsDocLineIsPrintedOnlyWithAnOptionsArgument() {
    assertThat(view.optionsDocLines()).isEmpty();
    arguments("id", "options");
    assertThat(view.optionsDocLines())
        .containsExactly("`options` The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.");
  }

  @Test
  void thePageOptionsExpressionDefaultsTheOptionsWhenTheyMayBeLeftOut() {
    assertThat(view.pageOptionsExpressions()).isEmpty();
    arguments("options");
    assertThat(view.pageOptionsExpressions()).containsExactly("options ?? const FindOptions()");
    keys.put("optionsParamRequired", true);
    assertThat(view.pageOptionsExpressions()).containsExactly("options");
  }

  @Test
  void theHasMorePropertyIsNamedOnlyWhenThePageHasTheFlag() {
    deco.put("pagination", Map.of("hasMorePropertyName", "hasMore"));
    assertThat(view.pagingHasMoreName()).isEmpty();
    keys.put("pagination", Map.of("hasHasMore", true));
    assertThat(view.pagingHasMoreName()).containsExactly("hasMore");
  }

  @Test
  void thePageItemsAreTheItemsPropertyUnlessTheyAreTheBody() {
    deco.put("pagination", Map.of("itemsPropertyName", "items"));
    assertThat(view.pageItems()).isEqualTo("page.items");
    keys.put("pagination", Map.of("itemsFromBody", true));
    assertThat(view.pageItems()).isEqualTo("page");
  }

  @Test
  void theRawBodyLineIsPrintedOnlyForABinaryBody() {
    op.bodyParam = new CodegenParameter();
    op.bodyParam.vendorExtensions.put("decided", DecidedParameter.of(op.bodyParam, "String", "getBody", false));
    assertThat(view.rawBodyLines()).isEmpty();
    op.bodyParam.isBinary = true;
    assertThat(view.rawBodyLines()).containsExactly("rawBody: true,");
  }

  @Test
  void theRecordSeparatedLineIsPrintedOnlyForARecordSeparatedStream() {
    assertThat(view.recordSeparatedLines()).isEmpty();
    keys.put("streamRecordSeparated", true);
    assertThat(view.recordSeparatedLines()).containsExactly("recordSeparated: true,");
  }

  @Test
  void theContentTypeIsTheCallersChoiceWhenSeveralAreDeclared() {
    deco.put("effectiveConsumes", "application/json");
    assertThat(view.contentTypeExpression()).isEqualTo("'application/json'");
    keys.put("hasMultipleConsumes", true);
    assertThat(view.contentTypeExpression()).isEqualTo("requestContentType ?? 'application/json'");
  }

  @Test
  void theFormBodyIsTheRequestBodyOnlyWhenOneContentTypeIsDeclared() {
    assertThat(view.formRequestBodyLines()).containsExactly("formBody");
    keys.put("hasMultipleConsumes", true);
    assertThat(view.formRequestBodyLines()).isEmpty();
  }

  @Test
  void aNullBodyIsPrintedOnlyWhenTheOperationSendsNoBody() {
    assertThat(view.nullBodyLines()).containsExactly("null");
    op.bodyParam = new CodegenParameter();
    assertThat(view.nullBodyLines()).isEmpty();
  }

  @Test
  void theDocGapsAreKeptOnlyWhenTheOperationHasExamplesOrExtensions() {
    assertThat(view.operationExampleGap()).isEmpty();
    assertThat(view.exposedExtensionGap()).isEmpty();
    keys.put("hasOperationExamples", true);
    keys.put("hasExposedExtensions", true);
    assertThat(view.operationExampleGap()).hasSize(1);
    assertThat(view.exposedExtensionGap()).hasSize(1);
  }

  @Test
  void aNonStreamOperationHasABufferedCall() {
    assertThat(view.bufferedCall()).isTrue();
    keys.put("streamOnly", true);
    assertThat(view.bufferedCall()).isFalse();
  }

  @Test
  void aMediaRangeIsNotCheckedAgainstTheDeclaredTypes() {
    assertThat(view.declaredTypeCheck()).isTrue();
    keys.put("hasMediaRangeConsumes", true);
    assertThat(view.declaredTypeCheck()).isFalse();
  }

  @Test
  void theOptionsDocSaysWhatTheOptionsCarry() {
    assertThat(view.optionsDoc()).isEqualTo("The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.");
  }

  @Test
  void theCallIsTheBinaryHelperOrTheTypedResultHelper() {
    op.returnType = "Pet";
    assertThat(view.invokeCall()).isEqualTo("invokeForResult<Pet>");
    keys.put("streamsBinary", true);
    assertThat(view.invokeCall()).isEqualTo("invokeForStream");
  }

  @Test
  void theRetryCountIsTheOneOfTheOptionsUnlessTheDocumentTurnsRetriesOff() {
    deco.put("optionsSafeAccess", "?");
    assertThat(view.maxRetriesArgument()).isEqualTo("options?.maxRetries");
    op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
    assertThat(view.maxRetriesArgument()).isEqualTo("0");
  }

  @Test
  void thePerCallUrlAndQueryGiveWayToTheUrlOfAPage() {
    deco.put("optionsSafeAccess", "?");
    assertThat(view.requestUrlArgument()).isEqualTo("options?.requestUrl");
    assertThat(view.rawQueryArgument()).isEqualTo("options?.rawQuery");
    keys.put("pagination", Map.of("isUrlPaged", true));
    assertThat(view.rawQueryArgument()).isEqualTo("pageUrl != null ? null : options?.rawQuery");
    assertThat(view.requestUrlArgument()).isEqualTo("pageUrl ?? options?.requestUrl");
  }

  @Test
  void theCredentialOfASecuredOperationIsOneLookup() {
    keys.put("hasSecuritySchemes", true);
    keys.put("securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")));
    assertThat(view.authenticatorCall()).isEqualTo("schemeAuthenticator(const ['a', 'b'])");
    keys.put("scopedCalls", List.of(Map.of("schemes", List.of(
        Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w"))),
        Map.of("schemeLiteral", "b", "scopes", List.of(Map.of("literal", "x")))))));
    assertThat(view.authenticatorCall())
        .isEqualTo("schemeAuthenticator(const ['a', 'b'], scopes: const { 'a': ['r', 'w'], 'b': ['x'] })");
    keys.put("hasAllOfGroup", true);
    keys.put("securityAlternatives", List.of(
        Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
        Map.of("schemeIds", List.of(Map.of("schemeId", "c")))));
    assertThat(view.authenticatorCall()).isEqualTo("requirementAuthenticator(const <List<String>>[['a', 'b'], ['c']],"
        + " scopes: const { 'a': ['r', 'w'], 'b': ['x'] })");
    keys.remove("scopedCalls");
    assertThat(view.authenticatorCall())
        .isEqualTo("requirementAuthenticator(const <List<String>>[['a', 'b'], ['c']])");
  }

  @Test
  void securedServerAndCookiePartsFollowTheOperation() {
    assertThat(view.when().getOrDefault("schemeSecured", java.util.List.of())).isEmpty();
    assertThat(view.when().getOrDefault("serverSelection", java.util.List.of())).isEmpty();
    assertThat(view.when().getOrDefault("cookiesFlag", java.util.List.of())).isEmpty();
    keys.put("hasSecuritySchemes", true);
    op.servers = List.of(new org.openapitools.codegen.CodegenServer());
    op.cookieParams = List.of(new CodegenParameter());
    assertThat(view.when().getOrDefault("schemeSecured", java.util.List.of())).hasSize(1);
    assertThat(view.when().getOrDefault("serverSelection", java.util.List.of())).hasSize(1);
    assertThat(view.when().getOrDefault("cookiesFlag", java.util.List.of())).hasSize(1);
  }

  @Test
  void theRequestBodyIsAFormOneArgumentOrNothing() {
    assertThat(view.when().getOrDefault("noBodyFlag", java.util.List.of())).hasSize(1);
    assertThat(view.bodyNames()).isEmpty();
    op.bodyParam = new CodegenParameter();
    op.bodyParam.paramName = "pet";
    assertThat(view.bodyNames()).containsExactly("pet");
    assertThat(view.when().getOrDefault("noBodyFlag", java.util.List.of())).isEmpty();
    op.bodyParam = null;
    op.formParams = List.of(new CodegenParameter());
    assertThat(view.when().getOrDefault("formFlag", java.util.List.of())).hasSize(1);
    assertThat(view.bodyNames()).isEmpty();
    assertThat(view.binaryFormFields()).isEmpty();
  }

  @Test
  void mediaRangePrefixesAreSeparated() {
    keys.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/"), Map.of("prefix", "audio/")));
    assertThat(view.mediaRangePrefixes()).containsExactly(
        Map.of("prefix", "image/", "separator", ", "), Map.of("prefix", "audio/", "separator", ""));
  }

  @Test
  void aQueryParameterIsWrittenExactlyOneWayForEachCase() {
    new DartOperationViewTest().aQueryParameterIsWrittenExactlyOneWay(true, true, true, "requiredNullable");
    new DartOperationViewTest().aQueryParameterIsWrittenExactlyOneWay(false, true, true, "allowEmpty");
    new DartOperationViewTest().aQueryParameterIsWrittenExactlyOneWay(false, false, true, "deepObject");
    new DartOperationViewTest().aQueryParameterIsWrittenExactlyOneWay(false, false, false, "plain");
  }

  private void aQueryParameterIsWrittenExactlyOneWay(boolean requiredNullable, boolean allowEmpty, boolean deep, String chosen) {
    Map<String, List<Boolean>> query = DartOperationView.query(requiredNullable, allowEmpty, deep);
    query.forEach((way, items) -> assertThat(items).as(way).hasSize(way.equals(chosen) ? 1 : 0));
  }

  @Test
  void anOrderedBodyHasItsDartTableAndIsNotAPlainBodyName() {
    final CodegenParameter body = new CodegenParameter();
    body.paramName = "parts";
    body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
    body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
        Map.of("contentType", "image/png", "headers", List.of()));
    op.bodyParam = body;

    assertThat(view.bodyNames()).isEmpty();
    assertThat(view.orderedTable().get(0).get("argName")).isEqualTo("parts");
    assertThat(view.orderedTable().get(0).get("prefixText")).isEqualTo("");
    assertThat(view.orderedTable().get(0).get("itemText"))
        .isEqualTo("PartEncoding('image/png', <String, String>{})");
  }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = DartOperationView.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(expression.contains("NestedEncoding(<String, PartEncoding>{'b': "), expression);
        org.junit.jupiter.api.Assertions.assertEquals("null", DartOperationView.nestedExpression(null));
    }
}
