package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenSecurity;
import org.openapitools.codegen.CodegenServer;

class GoOperationViewTest {

  private static final List<Boolean> ON = List.of(true);
  private static final List<Boolean> OFF = List.of();

  private final CodegenOperation op = new CodegenOperation();
  private final Map<String, Object> decisions = new HashMap<>();

  private GoOperationView view(String terminator) {
    op.vendorExtensions.put("decided", new DecidedOperationView(op, decisions::get));
    return new GoOperationView(op, new DocText(new BetterGoCodegen().modelDescriptor()), terminator);
  }

  private GoOperationView view() {
    op.vendorExtensions.put("decided", new DecidedOperationView(op, decisions::get));
    return new GoOperationView(op, new DocText(new BetterGoCodegen().modelDescriptor()), null);
  }

  private static CodegenParameter param(String name, boolean required) {
    final CodegenParameter p = new CodegenParameter();
    p.paramName = name.toLowerCase(Locale.ROOT);
    p.baseName = p.paramName;
    p.nameInPascalCase = name;
    p.required = required;
    p.vendorExtensions.put("decided", DecidedParameter.of(p, "string", "getX", false));
    return p;
  }

  @Test
  void anOperationIsEitherStreamingOrUnary() {
    assertEquals(OFF, view().when().getOrDefault("streaming", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("unary", java.util.List.of()));
    decisions.put("streamOnly", true);
    assertEquals(ON, view().when().getOrDefault("streaming", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("unary", java.util.List.of()));
  }

  @Test
  void theDocumentCanFixTheRetriesOfACallAtNone() {
    assertEquals("newCallSettings(callOptions)", view().settingsCall());
    op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
    assertEquals("newCallSettings(callOptions, WithMaxRetries(0))", view().settingsCall());
  }

  @Test
  void flagsBecomeListsOfOneItemOrNone() {
    GoOperationView v = view();
    assertEquals(false, v.deprecations());
    assertEquals(false, v.binaryStreams());
    assertEquals(OFF, v.jsonLinesReturnLines());
    for (final String key : List.of("hasPagesMethod", "streamsBinary", "streamsSse", "streamsJsonLines",
        "hasScopeSummary", "hasOperationExamples", "hasExposedExtensions", "hasErrorResponses",
        "hasErrorSchemaResponses", "hasMultiple2xx")) {
      decisions.put(key, true);
    }
    op.isDeprecated = true;
    v = view();
    assertEquals(true, v.deprecations());
    assertEquals(true, v.binaryStreams());
    assertEquals(ON, v.jsonLinesReturnLines());
  }

  @Test
  void aLineIsPrintedOnlyWhenItsFlagIsSet() {
    assertEquals(OFF, view().streamInterfaceLines());
    assertEquals(OFF, view().scopeNoteLines());
    assertEquals(OFF, view().operationExamplesLines());
    assertEquals(OFF, view().exposedExtensionsLines());
    decisions.put("streamOnly", true);
    decisions.put("hasScopeSummary", true);
    decisions.put("hasOperationExamples", true);
    decisions.put("hasExposedExtensions", true);
    assertEquals(ON, view().streamInterfaceLines());
    assertEquals(ON, view().scopeNoteLines());
    assertEquals(ON, view().operationExamplesLines());
    assertEquals(ON, view().exposedExtensionsLines());
  }

  @Test
  void aPageIsReadFromItsBodyOrFromAFieldOfIt() {
    assertThat(view().pageItemsLines()).containsExactly(true);
    assertThat(view().bodyItemsLines()).isEmpty();
    decisions.put("pagination", Map.of("itemsFromBody", true));
    assertThat(view().bodyItemsLines()).containsExactly(true);
    assertThat(view().pageItemsLines()).isEmpty();
  }

  @Test
  void aMediaRangeIsMatchedAgainstTheRequestTypeAndAnExactTypeIsNot() {
    assertThat(view().exactContentTypeLines()).containsExactly(true);
    assertThat(view().mediaRangeContentTypeLines()).isEmpty();
    decisions.put("hasMediaRangeConsumes", true);
    assertThat(view().exactContentTypeLines()).isEmpty();
    assertThat(view().mediaRangeContentTypeLines()).containsExactly(true);
  }

  @Test
  void theStreamEndsAtTheTerminatorOnlyWhenOneIsConfigured() {
    assertEquals(List.of(), view().sseTerminators());
    assertEquals(ON, view().sseUnterminatedLines());
    assertEquals(List.of("[DONE]"), view("[DONE]").sseTerminators());
    assertEquals(OFF, view("[DONE]").sseUnterminatedLines());
  }

  @Test
  void thePagingMethodIsDescribedByTheSummaryOrByWhatItDoes() {
    op.operationId = "listPets";
    assertEquals("lists listPets one page at a time", view().pageSummary());
    op.summary = "Gets";
    assertEquals("Gets", view().pageSummary());
  }

  @Test
  void commentsAreThereOnlyForTextThatIs() {
    assertEquals(List.of(), view().summaries());
    assertEquals(List.of(), view().notesComments());
    assertEquals(List.of(), view().externalDocs());
    op.summary = "Gets";
    op.notes = "one\ntwo";
    op.externalDocs = new ExternalDocumentation().url("https://x").description("docs");
    assertEquals(List.of("Gets"), view().summaries());
    assertEquals(List.of("one\n// two"), view().notesComments());
    assertEquals(List.of(Map.of("url", "https://x", "line", "docs")), view().externalDocs());
    decisions.put("responseSummaries", List.of("200: ok"));
    assertEquals(List.of("200: ok"), view().responseSummaryComments());
  }

  @Test
  void onlyDescribedArgumentsAreDocumented() {
    final CodegenParameter id = param("Id", true);
    id.description = "the id";
    op.pathParams = new ArrayList<>(List.of(id, param("Other", true)));
    assertEquals(List.of(Map.of("paramName", "id", "line", "the id (required)")), view().argumentDocs());
  }

  @Test
  void theOptionsLineNamesTheParametersAndTheSettingsHaveALineOfTheirOwn() {
    assertEquals(List.of(), view().optionsDocLines());
    decisions.put("signatureArgs", List.of(Map.of("decidedSlot", DecidedArgumentSlot.class.cast(slot()))));
    assertEquals(
        List.of("param options: The operation has no query, header, form or cookie parameters, so pass nil."),
        view().optionsDocLines());
    decisions.put("hasOptionsParam", true);
    assertEquals(
        List.of("param options: The query, header, form and cookie parameters."), view().optionsDocLines());
    assertEquals("The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.",
        view().callOptionsDoc());
  }

  private static Object slot() {
    try {
      final java.lang.reflect.Constructor<?>[] all = DecidedArgumentSlot.class.getDeclaredConstructors();
      final java.lang.reflect.Constructor<?> c = all[0];
      c.setAccessible(true);
      final Object[] args = new Object[c.getParameterCount()];
      for (int i = 0; i < args.length; i++) {
        final Class<?> type = c.getParameterTypes()[i];
        args[i] = type == String.class ? "options" : type == boolean.class ? (Object) false : null;
      }
      return c.newInstance(args);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void anExampleCarriesItsDescriptionOnlyWhenItHasOne() {
    decisions.put("operationExamples", List.of(Map.of("hasDescription", false),
        Map.of("hasDescription", true, "description", "why")));
    assertEquals(List.of(), view().examples().get(0).get("descriptionComments"));
    assertEquals(List.of("why"), view().examples().get(1).get("descriptionComments"));
  }

  @Test
  void anErrorResponseIsDocumentedByItsSchemaOrItsStatus() {
    decisions.put("errorResponses", List.of(
        Map.of("hasSchema", true, "schemaClassName", "PetError", "schemaName", "Pet", "statusClassName", "NotFound"),
        Map.of("hasSchema", false, "schemaClassName", "", "schemaName", "", "statusClassName", "NotFound")));
    assertEquals("PetError, whose Body is a Pet", view().errorResponses().get(0).get("declaration"));
    assertEquals("NotFound", view().errorResponses().get(1).get("declaration"));
  }

  @Test
  void theLastItemOfAListHasNoSeparator() {
    op.produces = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
    op.consumes = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
    final CodegenSecurity first = new CodegenSecurity();
    first.name = "one";
    final CodegenSecurity second = new CodegenSecurity();
    second.name = "two";
    op.authMethods = List.of(first, second);
    decisions.put("securityAlternatives",
        List.of(Map.of("schemeIds", List.of(Map.of("schemeId", "one"), Map.of("schemeId", "two")))));
    decisions.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/"), Map.of("prefix", "text/")));
    final GoOperationView v = view();
    assertEquals(List.of(", ", ""), separators(v.accepts()));
    assertEquals(List.of(", ", ""), separators(v.consumes()));
    assertEquals(List.of(", ", ""), separators(v.schemes()));
    assertEquals(List.of(", ", ""), separators(v.mediaRangePrefixes()));
    assertEquals(List.of(", ", ""), separators((List<?>) java.util.Objects.requireNonNull(v.schemeGroups().get(0).get("schemeIds"))));
  }

  private static List<Object> separators(List<?> rows) {
    final List<Object> separators = new ArrayList<>();
    for (final Object row : rows) {
      separators.add(((Map<?, ?>) row).get("separator"));
    }
    return separators;
  }

  @Test
  void theResultIsDecodedStreamedOrEmpty() {
    assertEquals(ON, view().when().getOrDefault("emptyResults", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("returningNothingFlag", java.util.List.of()));
    op.returnType = "Pet";
    assertEquals(List.of("Pet"), view().returning());
    assertEquals(List.of("Pet"), view().opt().getOrDefault("decodedResults", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("emptyResults", java.util.List.of()));
    decisions.put("streamsBinary", true);
    assertEquals(List.of(), view().opt().getOrDefault("decodedResults", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("emptyResults", java.util.List.of()));
  }

  @Test
  void onlyAResultReturnedByValueNeedsAZeroVariable() {
    op.returnType = "[]Pet";
    assertEquals(List.of(), view().opt().getOrDefault("emptyValues", java.util.List.of()));
    op.vendorExtensions.put("returnByValue", true);
    assertEquals(List.of("[]Pet"), view().opt().getOrDefault("emptyValues", java.util.List.of()));
  }

  @Test
  void aUrlPagedOperationSendsFromItsPageMethod() {
    assertEquals(ON, view().directlySentLines());
    decisions.put("pagination", Map.of("urlPaged", true));
    op.vendorExtensions.put("decided", new DecidedOperationView(op, decisions::get));
    assertEquals(view().when().getOrDefault("urlPagedFlag", java.util.List.of()).isEmpty(), !view().directlySentLines().isEmpty());
  }

  @Test
  void successResponsesAreSplitByExactAndRange() {
    decisions.put("successResponses",
        List.of(Map.of("isRange", false, "statusCode", "200"), Map.of("isRange", true, "statusCode", "2XX")));
    assertEquals("200", view().exactSuccesses().get(0).get("statusCode"));
    assertEquals(1, view().exactSuccesses().size());
    assertEquals("2XX", view().rangeSuccesses().get(0).get("statusCode"));
  }

  @Test
  void serversRequiredOptionsAndCookiesAreOptionalBlocks() {
    assertEquals(OFF, view().when().getOrDefault("serverOverridesFlag", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("requiredOptionsFlag", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("cookiesFlag", java.util.List.of()));
    op.servers = List.of(new CodegenServer());
    op.vendorExtensions.put("hasRequiredOptionsParam", true);
    op.cookieParams = new ArrayList<>(List.of(param("Session", false)));
    assertEquals(ON, view().when().getOrDefault("serverOverridesFlag", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("requiredOptionsFlag", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("cookiesFlag", java.util.List.of()));
  }

  @Test
  void aRequiredArrayOrFileFormFieldIsGuardedAgainstBeingUnset() {
    final CodegenParameter list = param("Tags", true);
    list.isArray = true;
    final CodegenParameter file = param("Photo", true);
    file.isFile = true;
    final CodegenParameter optional = param("Notes", false);
    optional.isArray = true;
    op.formParams = new ArrayList<>(List.of(list, file, optional));
    list.vendorExtensions.put("missingName", "tag-list");
    final List<Map<String, Object>> guards = view().requiredGuards();
    assertEquals(2, guards.size());
    assertEquals("tag-list", guards.get(0).get("missingName"));
    assertEquals("Tags", guards.get(0).get("field"));
    assertEquals(ON, guards.get(0).get("arrays"));
    assertEquals(OFF, guards.get(0).get("files"));
    assertEquals("Photo", guards.get(1).get("field"));
    assertEquals(ON, guards.get(1).get("files"));
    assertEquals(OFF, guards.get(1).get("arrays"));
  }

  @Test
  void aRequiredStringIsGuardedAgainstBeingEmpty() {
    final CodegenParameter header = param("Trace", true);
    header.isString = true;
    header.isHeaderParam = true;
    header.vendorExtensions.put("decided", DecidedParameter.of(header, "string", "getX", false));
    final DecidedParameter decided = (DecidedParameter) header.vendorExtensions.get("decided");
    op.headerParams = new ArrayList<>(List.of(header));
    assertEquals(OptionalBlock.isSet(decided.emptyTextGuard()) ? 1 : 0, view().requiredGuards().size());
  }

  @Test
  void theBodyIsAnArgumentAbsentOrAFormMap() {
    assertEquals(ON, view().absentBodyLines());
    assertEquals(List.of(), view().opt().getOrDefault("argumentBodies", java.util.List.of()));
    op.bodyParam = param("Pet", true);
    assertEquals(OFF, view().absentBodyLines());
    assertEquals(List.of("pet"), view().opt().getOrDefault("argumentBodies", java.util.List.of()));
    assertEquals(OFF, view().rawBodyLines());
    op.bodyParam.isBinary = true;
    op.bodyParam.vendorExtensions.put("decided", DecidedParameter.of(op.bodyParam, "string", "getX", false));
    assertEquals(OptionalBlock.isSet(((DecidedParameter) op.bodyParam.vendorExtensions.get("decided")).paramBinary())
        ? ON : OFF, view().rawBodyLines());
  }

  @Test
  void contentTypeSelectionIsExactUnlessARangeIsDeclared() {
    assertEquals(OFF, view().when().getOrDefault("contentTypeSelections", java.util.List.of()));
    op.vendorExtensions.put("hasMultipleConsumes", true);
    decisions.put("hasMediaRangeConsumes", true);
    assertEquals(ON, view().when().getOrDefault("contentTypeSelections", java.util.List.of()));
  }

  @Test
  void onlyAFormOperationSelectsARawFile() {
    assertEquals(OFF, view().when().getOrDefault("getHasFormParams", List.of()));
    op.formParams = new ArrayList<>(List.of(param("Photo", true)));
    assertEquals(ON, view().when().getOrDefault("getHasFormParams", List.of()));
  }

  private static GoOperationView decidedBy(java.util.Map<String, Object> decisions, @javax.annotation.Nullable String returns,
      boolean modelBody) {
    final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
    operation.returnType = returns;
    operation.operationId = "ping";
    operation.vendorExtensions.put("op", decisions);
    if (modelBody) {
      operation.bodyParam = new CodegenParameter();
      operation.bodyParam.isModel = true;
      operation.vendorExtensions.put("hasMultipleConsumes", true);
    }
    return new GoOperationView(operation, new DocText(new BetterGoCodegen().modelDescriptor()), null);
  }

  @Test
  void theCallTextsFollowTheResultAndTheStream() {
    final GoOperationView plain = decidedBy(java.util.Map.of(), null, false);
    assertThat(plain.resultType()).isEqualTo("any");
    assertThat(plain.signatureReturns()).isEmpty();
    assertThat(plain.zeroPrefix()).isEmpty();
    assertThat(plain.zeroValue()).isEqualTo("nil");
    assertThat(plain.dereference()).isEmpty();
    assertThat(plain.callHead()).isEqualTo("response, err := a.invokeApi(");
    assertThat(plain.authArgument()).isEqualTo("nil");
    assertThat(plain.contentTypeHead()).isEmpty();
    assertThat(plain.decodeCall()).isEqualTo("deserialize([]byte(response.Body), &data)");
    assertThat(plain.callOptionsNote()).isEmpty();
    final GoOperationView valued = decidedBy(java.util.Map.of(), "Pet", false);
    assertThat(valued.resultType()).isEqualTo("Pet");
    assertThat(valued.signatureReturns()).isEqualTo("*Pet, ");
    assertThat(valued.zeroPrefix()).isEqualTo("nil, ");
    final GoOperationView events = decidedBy(java.util.Map.of("streamOnly", true, "streamsSse", true,
        "streamsBinary", true), "Pet", true);
    assertThat(events.callHead()).isEqualTo("streamed, err := a.invokeApiForStream(");
    assertThat(events.contentTypeHead()).isEqualTo("requestContentTypeValue");
    assertThat(events.callOptionsNote()).isEqualTo(", WithRequestContentType, WithIdleTimeout and WithMaxEventBytes,"
        + " and for the reconnections WithMaxReconnects, WithReconnectDelay and WithLastEventID");
  }

  private static GoOperationView operationOf(java.util.Map<String, Object> decisions, @javax.annotation.Nullable String returns,
      boolean byValue, boolean authenticated) {
    final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
    operation.returnType = returns;
    operation.hasAuthMethods = authenticated;
    operation.vendorExtensions.put("op", decisions);
    if (byValue) {
      operation.vendorExtensions.put("returnByValue", true);
    }
    return new GoOperationView(operation, new DocText(new BetterGoCodegen().modelDescriptor()), null);
  }

  @Test
  void aValueReturnIsNamedByItsTypeAndZeroedWithTheEmptyValue() {
    final GoOperationView byValue = operationOf(java.util.Map.of(), "int32", true, true);
    assertThat(byValue.signatureReturns()).isEqualTo("int32, ");
    assertThat(byValue.zeroPrefix()).isEqualTo("empty, ");
    assertThat(byValue.zeroValue()).isEqualTo("empty");
    assertThat(byValue.dereference()).isEqualTo("*");
    final GoOperationView byPointer = operationOf(java.util.Map.of(), "Pet", false, true);
    assertThat(byPointer.zeroValue()).isEqualTo("nil");
    assertThat(byPointer.dereference()).isEmpty();
  }

  @Test
  void anOperationWithoutSecurityPassesTheNoAuthSentinelAndAnyOtherTheClientsOwn() {
    assertThat(operationOf(java.util.Map.of("securityNone", true), null, false, false).authArgument())
        .isEqualTo("noAuth");
    assertThat(operationOf(java.util.Map.of("securityNone", true), null, false, true).authArgument())
        .isEqualTo("nil");
    assertThat(operationOf(java.util.Map.of(), null, false, false).authArgument()).isEqualTo("nil");
  }

  @Test
  void severalSuccessResponsesAreDecodedByTheStatusThatArrived() {
    assertThat(operationOf(java.util.Map.of("hasMultiple2xx", true), null, false, true).decodeCall())
        .isEqualTo("decodeSuccess(response.StatusCode, []byte(response.Body), &data)");
    assertThat(operationOf(java.util.Map.of(), null, false, true).decodeCall())
        .isEqualTo("deserialize([]byte(response.Body), &data)");
  }

  @Test
  void theCallOptionsFollowTheStreamKindAndTheContentTypes() {
    final GoOperationView plain = decidedBy(java.util.Map.of(), null, false);
    assertThat(plain.when().getOrDefault("contentTypeOptions", java.util.List.of())).isEmpty();
    assertThat(plain.when().getOrDefault("streamOptions", java.util.List.of())).isEmpty();
    assertThat(plain.when().getOrDefault("reconnectionOptions", java.util.List.of())).isEmpty();
    final GoOperationView events = decidedBy(java.util.Map.of("streamOnly", true, "streamsSse", true), null, true);
    assertThat(events.when().getOrDefault("contentTypeOptions", java.util.List.of())).hasSize(1);
    assertThat(events.when().getOrDefault("streamOptions", java.util.List.of())).hasSize(1);
    assertThat(events.when().getOrDefault("reconnectionOptions", java.util.List.of())).hasSize(1);
  }

  @Test
  void theDecoderTransportAndDecodingFollowTheDecisions() {
    final GoOperationView plain = decidedBy(java.util.Map.of(), null, false);
    assertThat(plain.opt().getOrDefault("typedDecoders", java.util.List.of())).isEmpty();
    assertThat(plain.when().getOrDefault("textDecoders", java.util.List.of())).hasSize(1);
    assertThat(plain.decoderArgument()).isEqualTo("decodeText");
    assertThat(plain.when().getOrDefault("bufferedCalls", java.util.List.of())).hasSize(1);
    assertThat(plain.when().getOrDefault("streamedCalls", java.util.List.of())).isEmpty();
    assertThat(plain.when().getOrDefault("plainDecoding", java.util.List.of())).hasSize(1);
    assertThat(plain.when().getOrDefault("statusDecoding", java.util.List.of())).isEmpty();
    final GoOperationView other = decidedBy(java.util.Map.of("streamTyped", true, "streamItem", "Pet",
        "streamsBinary", true, "hasMultiple2xx", true), null, false);
    assertThat(other.opt().getOrDefault("typedDecoders", java.util.List.of())).containsExactly("Pet");
    assertThat(other.when().getOrDefault("textDecoders", java.util.List.of())).isEmpty();
    assertThat(other.decoderArgument()).isEqualTo("decodeItem[Pet]");
    assertThat(other.when().getOrDefault("streamedCalls", java.util.List.of())).hasSize(1);
    assertThat(other.when().getOrDefault("bufferedCalls", java.util.List.of())).isEmpty();
    assertThat(other.when().getOrDefault("statusDecoding", java.util.List.of())).hasSize(1);
    assertThat(other.when().getOrDefault("plainDecoding", java.util.List.of())).isEmpty();
  }

  @Test
  void aPageHasAFlagOnlyWhenItDeclaresOne() {
    assertThat(decidedBy(java.util.Map.of(), "Page", false).pageFlags()).isEmpty();
    assertThat(decidedBy(java.util.Map.of(), "Page", false).when().getOrDefault("unflaggedPages", java.util.List.of())).hasSize(1);
    final GoOperationView flagged = decidedBy(java.util.Map.of("pagination",
        java.util.Map.of("hasHasMore", true, "hasMorePropertyName", "HasMore")), "Page", false);
    assertThat(flagged.pageFlags()).containsExactly(java.util.Map.of("type", "Page", "property", "HasMore"));
    assertThat(flagged.when().getOrDefault("unflaggedPages", java.util.List.of())).isEmpty();
  }

  @Test
  void anOperationNamesEveryPublicMethodItHasInTheClientTest() {
    final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
    operation.operationId = "ping";
    final java.util.Map<String, Object> decisions = new java.util.HashMap<>(java.util.Map.of(
        "httpInfoName", "pingWithHTTPInfo", "asRequestName", "pingAsRequest",
        "streamingResponseName", "pingWithStreamingResponse", "hasStreamingResponse", true));
    operation.vendorExtensions.put("op", decisions);
    final GoOperationView view = new GoOperationView(operation, new io.github.mridang.codegen.generators.model.DocText(
        new BetterGoCodegen().modelDescriptor()), null);
    assertThat(view.plainMethodNames())
        .isEqualTo("\"ping\", \"pingWithHTTPInfo\", \"pingAsRequest\", \"pingWithStreamingResponse\", ");
    decisions.put("hasStreamingResponse", false);
    assertThat(view.plainMethodNames()).isEqualTo("\"ping\", \"pingWithHTTPInfo\", \"pingAsRequest\", ");
    assertThat(decidedBy(java.util.Map.of("streamOnly", true, "streamMethodName", "PingStream",
        "asRequestName", "PingStreamAsRequest"), null, false)
        .plainMethodNames()).isEqualTo("\"PingStreamAsRequest\", ");
  }

  @Test
  void aPageListWithoutAFlagPassesNilForThePresenceFunction() {
    assertThat(decidedBy(java.util.Map.of(), null, false).unflaggedNil()).isEqualTo("nil");
  }

  @Test
  void theQuickstartPrintsTheResultOfAValueOperationAndDoneOtherwise() {
    final GoOperationView plain = decidedBy(java.util.Map.of(), null, false);
    assertThat(plain.resultDiscard()).isEmpty();
    assertThat(plain.resultAssignment()).isEqualTo("err =");
    assertThat(plain.resultPrint()).isEqualTo("fmt.Println(\"done\")");
    final GoOperationView valued = decidedBy(java.util.Map.of(), "Pet", false);
    assertThat(valued.resultDiscard()).isEqualTo("_, ");
    assertThat(valued.resultAssignment()).isEqualTo("result, err :=");
    assertThat(valued.resultPrint()).isEqualTo("fmt.Println(result)");
  }

  @Test
  void theResultMethodsAndScopesFollowTheOperation() {
    final GoOperationView plain = decidedBy(java.util.Map.of(), null, false);
    assertThat(plain.when().getOrDefault("valueResults", java.util.List.of())).isEmpty();
    assertThat(plain.when().getOrDefault("plainMethodsFlag", java.util.List.of())).hasSize(1);
    assertThat(plain.streamMethods()).isEmpty();
    assertThat(plain.scopeText()).isEqualTo("none");
    final GoOperationView other = decidedBy(java.util.Map.of("streamOnly", true, "streamMethodName", "PingStream",
        "hasScopeSummary", true, "scopeSummary", "read"), "Pet", false);
    assertThat(other.when().getOrDefault("valueResults", java.util.List.of())).hasSize(1);
    assertThat(other.streamMethods()).containsExactly("PingStream");
    assertThat(other.when().getOrDefault("plainMethodsFlag", java.util.List.of())).isEmpty();
    assertThat(other.scopeText()).isEqualTo("read");
  }

  @Test
  void aSnippetDeclaresEachParameterFromTheListOfItsKind() {
    final GoOperationView view = decidedBy(java.util.Map.of("signatureArgs", java.util.List.of(
        java.util.Map.of("kind", "path", "paramName", "id", "dataType", "int64"),
        java.util.Map.of("kind", "body", "paramName", "pet", "dataType", "Pet", "nullable", true),
        java.util.Map.of("kind", "options", "paramName", "options", "dataType", "GetOptions"),
        java.util.Map.of("kind", "server", "paramName", "server", "dataType", "GetServer"))), null, true);
    assertThat(view.snippetModelImportLines()).hasSize(1);
    assertThat(view.snippetOptionsImportLines()).hasSize(1);
    final java.util.List<java.util.Map<String, Object>> rows = view.snippetParameters();
    assertThat(rows).hasSize(4);
    final String[] kinds = {"paths", "bodies", "options", "servers"};
    for (int i = 0; i < kinds.length; i++) {
      for (int j = 0; j < kinds.length; j++) {
        assertThat((java.util.List<?>) rows.get(i).get(kinds[j])).hasSize(i == j ? 1 : 0);
      }
    }
    assertThat(rows.get(1).get("bodies")).isEqualTo(java.util.List.of(java.util.Map.of(
        "name", "pet", "type", "Pet", "typeText", "*models.Pet")));
    final GoOperationView bare = decidedBy(java.util.Map.of(), null, false);
    assertThat(bare.snippetModelImportLines()).isEmpty();
    assertThat(bare.snippetOptionsImportLines()).isEmpty();
    assertThat(bare.snippetParameters()).isEmpty();
  }

  @Test
  void theReturnedTypeAndZeroFollowWhetherTheValueIsReturnedByValue() {
    final GoOperationView pointer = decidedBy(java.util.Map.of(), "Pet", false);
    assertThat(pointer.opt().getOrDefault("pointerReturns", java.util.List.of())).containsExactly("Pet");
    assertThat(pointer.valueReturns()).isEmpty();
    assertThat(pointer.when().getOrDefault("nilZeros", java.util.List.of())).hasSize(1);
    assertThat(pointer.when().getOrDefault("emptyZeros", java.util.List.of())).isEmpty();
    final org.openapitools.codegen.CodegenOperation operation = new org.openapitools.codegen.CodegenOperation();
    operation.returnType = "[]Pet";
    operation.vendorExtensions.put("returnByValue", true);
    final GoOperationView value =
        new GoOperationView(operation, new DocText(new BetterGoCodegen().modelDescriptor()), null);
    assertThat(value.opt().getOrDefault("pointerReturns", java.util.List.of())).isEmpty();
    assertThat(value.valueReturns()).containsExactly("[]Pet");
    assertThat(value.when().getOrDefault("emptyZeros", java.util.List.of())).hasSize(1);
    assertThat(value.when().getOrDefault("nilZeros", java.util.List.of())).isEmpty();
  }

  @Test
  void theAuthContentTypeAndPagingSummaryFollowTheOperation() {
    final GoOperationView open = decidedBy(
        java.util.Map.of("securityNone", true, "effectiveConsumes", "application/json"), null, false);
    assertThat(open.when().getOrDefault("noAuth", java.util.List.of())).hasSize(1);
    assertThat(open.when().getOrDefault("clientAuth", java.util.List.of())).isEmpty();
    assertThat(open.fixedContentTypes()).containsExactly("application/json");
    assertThat(open.when().getOrDefault("chosenContentTypes", java.util.List.of())).isEmpty();
    assertThat(open.pageSummary()).isEqualTo("lists ping one page at a time");
    final GoOperationView chosen = decidedBy(java.util.Map.of(), null, true);
    assertThat(chosen.when().getOrDefault("noAuth", java.util.List.of())).isEmpty();
    assertThat(chosen.when().getOrDefault("clientAuth", java.util.List.of())).hasSize(1);
    assertThat(chosen.fixedContentTypes()).isEmpty();
    assertThat(chosen.when().getOrDefault("chosenContentTypes", java.util.List.of())).hasSize(1);
  }

  @Test
  void anOrderedBodyHasItsGoTableAndIsNotAPlainArgument() {
    CodegenParameter body = param("parts", true);
    body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
    body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
        Map.of("contentType", "image/png", "headers", List.of(Map.of("name", "X-A", "value", "b"))));
    op.bodyParam = body;

    GoOperationView v = view();

    assertThat(v.opt().getOrDefault("argumentBodies", java.util.List.of())).isEmpty();
    assertThat(v.orderedTable()).hasSize(1);
    assertThat(v.orderedTable().get(0).get("argName")).isEqualTo("parts");
    assertThat(v.orderedTable().get(0).get("prefixText")).isEqualTo("");
    assertThat(v.orderedTable().get(0).get("itemText"))
        .isEqualTo("&partEncoding{contentType: \"image/png\", headers: [][2]string{{\"X-A\", \"b\"}}}");
  }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsLiteral() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertEquals(
                "&nestedEncoding{named: map[string]partEncoding{\"b\": partEncoding{contentType: \"text/plain\", "
                        + "headers: [][2]string{}}}, prefix: []partEncoding{}, item: nil}",
                GoOperationView.nestedExpression(java.util.Map.of("named", named)));
        org.junit.jupiter.api.Assertions.assertEquals("nil", GoOperationView.nestedExpression(null));
    }
}
