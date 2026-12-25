package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

class JavaOperationViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenOperation operation = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();
    private final JavaOperationView view;

    JavaOperationViewTest() {
        operation.vendorExtensions.put("op", decorators);
        operation.vendorExtensions.put("decided", new DecidedOperationView(operation, decorators::get));
        operation.vendorExtensions.put("decided", new DecidedOperationView(operation, decorators::get));
        view = new JavaOperationView(operation, new DocText(JavaModelDescriptor.DESCRIPTOR), "");
    }

    @Test
    void theViewIsAttachedToTheOperationAndItsServers() {
        final CodegenServer server = new CodegenServer();
        operation.servers = List.of(server);
        JavaOperationView.attach(operation, new DocText(JavaModelDescriptor.DESCRIPTOR), "");
        assertEquals(operation.vendorExtensions.get("javaOp"), server.vendorExtensions.get("javaOp"));
    }

    @Test
    void notesArePrintedWhenThereAreAny() {
        assertEquals(List.of(), view.notes());
        operation.notes = "Read me";
        assertEquals(List.of("Read me"), view.notes());
    }

    @Test
    void theRetryCountIsTheOneOfTheOptionsUnlessTheDocumentTurnsRetriesOff() {
        assertEquals("null", view.maxRetriesArgument());
        assertEquals("null", view.shouldRetryArgument());
        decorators.put("optionsParamRequired", true);
        assertEquals("options.maxRetries()", view.maxRetriesValue());
        assertEquals("callMaxRetries", view.maxRetriesArgument());
        assertEquals("callShouldRetry", view.shouldRetryArgument());
        decorators.put("optionsArgOptional", true);
        assertEquals("options != null ? options.maxRetries() : null", view.maxRetriesValue());
        operation.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals("0", view.maxRetriesValue());
        decorators.clear();
        assertEquals("0", view.maxRetriesArgument());
    }

    @Test
    void responseSummariesAreAListEvenWhenNoneWereDecided() {
        assertEquals(List.of(), view.responseSummaryDocs());
        decorators.put("responseSummaries", List.of("200: ok"));
        assertEquals(List.of("200: ok"), view.responseSummaryDocs());
    }

    @Test
    void scopesAreNotedWhenTheOperationSummarisesThem() {
        assertEquals(List.of(), view.scopesNoteLines());
        decorators.put("hasScopeSummary", true);
        decorators.put("scopesNote", "Needs the pets scope");
        assertEquals(List.of("Needs the pets scope"), view.scopesNoteLines());
    }

    @Test
    void theReturnTagIsPrintedOnlyWhenTheOperationReturnsAValue() {
        assertEquals(false, view.returning());
        assertEquals(List.of(), view.returnTagTypes());
        assertEquals(List.of(), view.returnTagResults());
        operation.returnType = "Pet";
        assertEquals(true, view.returning());
        assertEquals(List.of("Pet"), view.returnTagTypes());
        assertEquals(List.of("{@code Pet}"), view.returnTagResults());
    }

    @Test
    void deprecationIsPrintedForADeprecatedOperation() {
        assertEquals(List.of(), view.deprecationLines());
        assertEquals(List.of(), view.deprecatedDocLines());
        operation.isDeprecated = true;
        assertEquals(List.of("@Deprecated"), view.deprecationLines());
        assertEquals(List.of("@deprecated This operation is deprecated."), view.deprecatedDocLines());
    }

    @Test
    void externalDocumentationIsEscapedAndOptional() {
        assertEquals(List.of(), view.externalDocumentation());
        operation.externalDocs = new ExternalDocumentation().url("https://example.com").description("More");
        assertEquals(List.of(Map.of("url", "https://example.com", "commentText", "More")),
                view.externalDocumentation());
    }

    @Test
    void onlyTheFirstServerIsLoopedOver() {
        assertEquals(List.of(), view.firstServers());
        final CodegenServer first = new CodegenServer();
        operation.servers = List.of(first, new CodegenServer());
        assertEquals(List.of(first), view.firstServers());
    }

    @Test
    void declaredOptionsWinOverSettingsOnlyOptions() {
        assertEquals(NO, view.when().getOrDefault("declaredOptions", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("settingsOptions", java.util.List.of()));
        decorators.put("optionsForEveryOperation", true);
        assertEquals(YES, view.when().getOrDefault("settingsOptions", java.util.List.of()));
        operation.headerParams = List.of(new CodegenParameter());
        assertEquals(YES, view.when().getOrDefault("declaredOptions", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("settingsOptions", java.util.List.of()));
    }

    @Test
    void theFirstExampleOpensTheParagraph() {
        decorators.put("operationExamples",
                List.of(Map.of("heading", "A", "hasDescription", true), Map.of("heading", "B")));
        final Map<?, ?> first = (Map<?, ?>) view.examples().get(0);
        final Map<?, ?> second = (Map<?, ?>) view.examples().get(1);
        assertEquals(YES, first.get("openingExamples"));
        assertEquals(NO, first.get("followingExamples"));
        assertEquals(YES, first.get("exampleDescriptions"));
        assertEquals(NO, second.get("openingExamples"));
        assertEquals(YES, second.get("followingExamples"));
        assertEquals(NO, second.get("exampleDescriptions"));
    }

    @Test
    void theFirstExtensionOpensTheParagraph() {
        decorators.put("exposedExtensions",
                List.of(Map.of("name", "x-a", "value", "1"), Map.of("name", "x-b", "value", "2")));
        assertEquals(YES, ((Map<?, ?>) view.extensions().get(0)).get("openingExtensions"));
        assertEquals(YES, ((Map<?, ?>) view.extensions().get(1)).get("followingExtensions"));
        assertEquals("x-b", ((Map<?, ?>) view.extensions().get(1)).get("name"));
    }

    @Test
    void aDocumentedParameterCarriesItsDeprecationMark() {
        final CodegenParameter id = new CodegenParameter();
        id.paramName = "id";
        id.isDeprecated = true;
        operation.pathParams = List.of(id);
        final JavaOperationView.DocumentedParameter doc = view.pathParameterDocs().get(0);
        assertEquals("id", doc.get("paramName"));
        assertEquals(id.vendorExtensions, doc.get("vendorExtensions"));
        assertEquals(" (deprecated)", doc.get("deprecatedNote"));
        assertNull(doc.get("unknown"));
        assertEquals(List.of(), view.bodyParameterDocs());
        operation.bodyParam = new CodegenParameter();
        assertEquals("", view.bodyParameterDocs().get(0).get("deprecatedNote"));
    }

    @Test
    void argumentsCarryTheSeparatorBeforeThem() {
        decorators.put("signatureArgs", List.of(Map.of("paramName", "id"), Map.of("paramName", "server", "isServer", true)));
        final List<JavaOperationView.Led> signature = view.signature();
        assertEquals("", signature.get(0).get("lead"));
        assertEquals(", ", signature.get(1).get("lead"));
        assertEquals("server", signature.get(1).get("paramName"));
        assertEquals(YES, signature.get(1).get("serverQualifiers"));
        assertEquals(NO, signature.get(1).get("optionsArguments"));
        assertEquals(List.of(), view.signatureNoServer());
        assertEquals(List.of(), view.signatureNoServerNoOptions());
        assertEquals(List.of(), view.nullServerArguments());
    }

    @Test
    void mediaTypesCarryTheSeparatorBeforeThem() {
        operation.produces = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
        assertEquals(", ", view.responseTypes().get(1).get("lead"));
        assertEquals(List.of(), view.requestTypes());
    }

    @Test
    void schemeIdsArePreparedAsStringLiteralText() {
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeId", "a\"b")));
        assertEquals(List.of(Map.of("lead", "", "schemeId", "a\\\"b")), view.schemeOrder());
        decorators.put("securityAlternatives", List.of(Map.of("schemeIds", List.of(Map.of("schemeId", "k")))));
        assertEquals(List.of(Map.of("lead", "", "alternativeSchemes", List.of(Map.of("lead", "", "schemeId", "k")))),
                view.securityAlternatives());
        decorators.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/"), Map.of("prefix", "text/")));
        assertEquals(", ", view.mediaRangePrefixes().get(1).get("lead"));
    }

    @Test
    void literalsOfTheOperationAreEscaped() {
        operation.path = "/a\"b";
        operation.operationIdOriginal = "get\\it";
        final DecidedOperationView decided = new DecidedOperationView(operation, decorators::get)
                .withLiteralSpelling(JavaModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("/a\\\"b", decided.opUrlTemplate());
        assertEquals("get\\\\it", decided.opIdLiteral());
        operation.path = "/a\tb";
        assertEquals("/a\\tb", decided.opUrlTemplate());
        operation.path = "/a'b";
        assertEquals("/a'b", decided.opUrlTemplate());
    }

    @Test
    void theAuthenticationCaseIsExactlyOne() {
        assertEquals(YES, view.when().getOrDefault("defaultAuth", java.util.List.of()));
        decorators.put("hasSecuritySchemes", true);
        assertEquals(YES, view.when().getOrDefault("schemeAuthFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("defaultAuth", java.util.List.of()));
        decorators.put("hasAllOfGroup", true);
        assertEquals(YES, view.when().getOrDefault("requirementAuthFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("schemeAuthFlag", java.util.List.of()));
        decorators.put("securityNone", true);
        assertEquals(YES, view.when().getOrDefault("callAnonymous", List.of()));
        assertEquals(NO, view.when().getOrDefault("requirementAuthFlag", java.util.List.of()));
    }

    @Test
    void theBodyArgumentIsTheFormTheParameterOrNothing() {
        assertEquals(YES, view.when().getOrDefault("noBodyFlag", java.util.List.of()));
        operation.bodyParam = new CodegenParameter();
        assertEquals(List.of(operation.bodyParam), view.directBody());
        operation.formParams = List.of(new CodegenParameter());
        assertEquals(YES, view.when().getOrDefault("getHasFormParams", List.of()));
        assertEquals(List.of(), view.directBody());
        assertEquals(NO, view.when().getOrDefault("noBodyFlag", java.util.List.of()));
    }

    @Test
    void theContentTypeIsFixedUnlessTheCallerChooses() {
        assertEquals(YES, view.when().getOrDefault("fixedContentTypeFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("selectableContentType", java.util.List.of()));
        assertEquals(List.of(), view.exactContentTypeCheckLines());
        operation.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals(YES, view.when().getOrDefault("selectableContentType", java.util.List.of()));
        assertEquals(List.of("if (!declaredContentTypes.contains(requestContentType)) {"),
                view.exactContentTypeCheckLines());
        decorators.put("hasMediaRangeConsumes", true);
        assertEquals(YES, view.when().getOrDefault("mediaRangeCheck", java.util.List.of()));
        assertEquals(List.of(), view.exactContentTypeCheckLines());
    }

    @Test
    void theStreamOnlyAndSseCasesDecideBufferingAndJsonLines() {
        assertEquals(true, view.bufferedCall());
        assertEquals(true, view.jsonLinesCall());
        decorators.put("streamOnly", true);
        decorators.put("streamsSse", true);
        assertEquals(false, view.bufferedCall());
        assertEquals(false, view.jsonLinesCall());
        assertEquals(YES, view.when().getOrDefault("callStreamOnly", List.of()));
        assertEquals(YES, view.when().getOrDefault("callStreamsSse", List.of()));
    }

    @Test
    void theTerminatorArgumentIsTheQuotedEventOrNull() {
        assertEquals("null", view.terminatorArgument());
        final JavaOperationView configured =
                new JavaOperationView(operation, new DocText(JavaModelDescriptor.DESCRIPTOR), "[DONE]");
        assertEquals("\"[DONE]\"", configured.terminatorArgument());
    }

    @Test
    void theResultTypeIsKeptOnlyForADecodedValue() {
        assertEquals(NO, view.when().getOrDefault("resultTypeReferences", java.util.List.of()));
        assertEquals(List.of("null"), view.resultTypeLines());
        operation.returnType = "Pet";
        assertEquals(YES, view.when().getOrDefault("resultTypeReferences", java.util.List.of()));
        assertEquals(List.of(view.resultTypeReferenceName()), view.resultTypeLines());
    }

    @Test
    void aBinaryStreamPassesNoDecodedArgument() {
        assertEquals(List.of("null"), view.resultTypeLines());
        assertEquals(List.of("null"), view.decoderLines());
        decorators.put("streamsBinary", true);
        assertEquals(List.of(), view.resultTypeLines());
        assertEquals(List.of(), view.decoderLines());
    }

    @Test
    void anOperationIsGivenTheSettingsOrOptionsCaseOfItsDeclaredParameters() {
        assertEquals(NO, view.when().getOrDefault("callPassesSettings", List.of()));
        decorators.put("optionsParamRequired", true);
        assertEquals(YES, view.when().getOrDefault("callPassesSettings", List.of()));
        assertEquals(YES, view.when().getOrDefault("mandatoryOptions", java.util.List.of()));
        decorators.put("optionsArgOptional", true);
        assertEquals(YES, view.when().getOrDefault("callOptionsOptional", List.of()));
        assertEquals(NO, view.when().getOrDefault("mandatoryOptions", java.util.List.of()));
    }

    @Test
    void theBodylessOverloadFollowsTheDecision() {
        assertEquals(NO, view.when().getOrDefault("optionalBodyOnly", java.util.List.of()));
        operation.vendorExtensions.put("hasOptionalBodyOnly", true);
        assertEquals(YES, view.when().getOrDefault("optionalBodyOnly", java.util.List.of()));
    }

    @Test
    void errorFactoriesAreSeparatedByTheirTrail() {
        assertEquals(List.of("null,"), view.untypedErrorLines());
        assertEquals(NO, view.when().getOrDefault("callTypedErrors", List.of()));
        decorators.put("hasErrorSchemaResponses", true);
        decorators.put("errorSchemaResponses", List.of(Map.of("status", "400"), Map.of("status", "404", "isLast", true)));
        assertEquals(YES, view.when().getOrDefault("callTypedErrors", List.of()));
        assertEquals(List.of(), view.untypedErrorLines());
        assertEquals(",", view.errorFactories().get(0).get("trail"));
        assertEquals("", view.errorFactories().get(1).get("trail"));
    }

    @Test
    void successResponsesAreSortedIntoBranches() {
        final Map<String, Object> range = Map.of("isRange", true);
        final Map<String, Object> status = Map.of("statusCode", "201");
        final Map<String, Object> last = Map.of("statusCode", "202", "isLast", true);
        decorators.put("successResponses", List.of(range, status, last));
        assertEquals(List.of(Map.of("rangeBranch", List.of(range)), Map.of("statusBranch", List.of(status)),
                Map.of("statusBranch", List.of(last))), view.successBranches());
        assertEquals(List.of("null"), view.decoderLines());
        decorators.put("hasMultiple2xx", true);
        assertEquals(YES, view.when().getOrDefault("callMultipleSuccesses", List.of()));
        assertEquals(List.of("successDecoder"), view.decoderLines());
    }

    @Test
    void pagingCasesFollowTheDecidedPagination() {
        assertEquals(NO, view.when().getOrDefault("callPaged", List.of()));
        assertEquals(YES, view.when().getOrDefault("plainInfoMethod", java.util.List.of()));
        assertEquals(List.of(), view.rawQueryResetLines());
        decorators.put("hasPagesMethod", true);
        assertEquals(YES, view.when().getOrDefault("callPaged", List.of()));
        decorators.put("pagination", Map.of("isToken", true));
        assertEquals(YES, view.when().getOrDefault("tokenPagingFlag", java.util.List.of()));
        decorators.put("pagination", Map.of("isId", true));
        assertEquals(YES, view.when().getOrDefault("idPagingFlag", java.util.List.of()));
        decorators.put("pagination", Map.of("isOffset", true));
        assertEquals(YES, view.when().getOrDefault("offsetPagingWithoutMore", java.util.List.of()));
        decorators.put("pagination", Map.of("isOffset", true, "hasHasMore", true));
        assertEquals(YES, view.when().getOrDefault("offsetPagingWithMore", java.util.List.of()));
        decorators.put("pagination", Map.of("isPage", true));
        assertEquals(YES, view.when().getOrDefault("numberPagingWithoutMore", java.util.List.of()));
        decorators.put("pagination", Map.of("isPage", true, "hasHasMore", true));
        assertEquals(YES, view.when().getOrDefault("numberPagingWithMore", java.util.List.of()));
        decorators.put("pagination", Map.of("isLink", true, "isUrlPaged", true));
        assertEquals(YES, view.when().getOrDefault("linkPagingFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("linkPagingOfProperty", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("urlPagedFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("urlPagedInfoMethod", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("plainInfoMethod", java.util.List.of()));
        assertEquals(List.of("call = call.atPage(pageUrl);"), view.rawQueryResetLines());
        decorators.put("pagination", Map.of("isLink", true, "itemsFromBody", true));
        assertEquals(YES, view.when().getOrDefault("linkPagingOfBody", java.util.List.of()));
        decorators.put("pagination", Map.of("isBody", true));
        assertEquals(YES, view.when().getOrDefault("bodyPagingFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("bodyPagingByText", java.util.List.of()));
        decorators.put("pagination", Map.of("isBody", true, "nextUrlIsUri", true));
        assertEquals(YES, view.when().getOrDefault("bodyPagingByUri", java.util.List.of()));
    }

    @Test
    @DisplayName("an ordered multipart body is sent as its parts, with each position's encoding as an expression")
    void anOrderedBodyExposesItsPositionalTable() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "body";
        body.vendorExtensions.put(PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(PositionalParts.POSITIONAL_PREFIX, List.of(
                Map.of("contentType", "text/plain", "headers", List.of())));
        body.vendorExtensions.put(PositionalParts.POSITIONAL_ITEM, Map.of("headers", List.of(
                Map.of("name", "X-A", "value", "b"))));
        operation.bodyParam = body;

        assertAll(
                () -> assertEquals("body", view.positionalBody().get(0).get("argName")),
                () -> assertEquals(List.of(), view.directBody()),
                () -> assertEquals("ValueSerializer.partEncoding(\"text/plain\", java.util.List.of())",
                        view.positionalBody().get(0).get("prefixText")),
                () -> assertEquals("ValueSerializer.partEncoding(null, java.util.List.of("
                        + "java.util.Map.entry(\"X-A\", \"b\")))", view.positionalBody().get(0).get("itemText")));
    }

    @Test
    @DisplayName("a body that is not ordered has no positional table and is sent directly")
    void aPlainBodyHasNoPositionalTable() {
        operation.bodyParam = new CodegenParameter();

        assertAll(
                () -> assertEquals(List.of(), view.positionalBody()));
    }

    @Test
    @DisplayName("a nested encoding is built from its named properties and its positions (#69)")
    void aNestedEncodingIsBuiltAsItsValueSerializerCall() {
        Map<String, Object> named = Map.of("b", Map.of("contentType", "text/plain", "headers", List.of()));
        Map<String, Object> nested = Map.of(PositionalParts.NESTED_NAMED, named);

        String expression = JavaOperationView.nestedExpression(nested);

        assertAll(
                () -> assertEquals(true, expression.startsWith("ValueSerializer.nestedEncoding(")),
                () -> assertEquals(true, expression.contains("java.util.Map.entry(\"b\", ")),
                () -> assertEquals(true, expression.contains("ValueSerializer.partEncoding(\"text/plain\", ")));
    }

    @Test
    @DisplayName("the return word is printed only for an operation that returns a value")
    void theReturnWordFollowsTheReturnType() {
        assertEquals("", view.returnKeyword());
        operation.returnType = "Pet";
        assertEquals("return ", view.returnKeyword());
    }

    @Test
    @DisplayName("the requireBody wrapper names the operation and is printed only when a value is returned")
    void theRequireBodyWrapperNamesTheOperation() {
        operation.operationId = "getPet";
        assertEquals("", view.requireBodyOpen());
        assertEquals("", view.requireBodyClose());
        operation.returnType = "Pet";
        assertEquals("return requireBody(", view.requireBodyOpen());
        assertEquals(", \"getPet\")", view.requireBodyClose());
    }

    @Test
    @DisplayName("a call streaming server-sent events or JSON lines names its own invoker")
    void theSseInvokerFollowsTheStreamKind() {
        assertEquals("invokeForJsonLines", view.sseInvokerName());
        decorators.put("streamsSse", true);
        assertEquals("invokeForSse", view.sseInvokerName());
    }

    @Test
    @DisplayName("a call streaming bytes names the stream invoker, a call returning a result the result invoker")
    void theBinaryInvokerFollowsTheStreamKind() {
        assertEquals("invokeForResult", view.binaryInvokerName());
        decorators.put("streamsBinary", true);
        assertEquals("invokeForStream", view.binaryInvokerName());
    }

    @Test
    @DisplayName("the result is named by its type, or as no body when the operation returns nothing")
    void theResultIsNamedByItsType() {
        assertEquals("no body", view.resultDoc());
        operation.returnType = "Pet";
        assertEquals("{@code Pet}", view.resultDoc());
    }

    @Test
    @DisplayName("the declared options are described by the parameters they carry")
    void theDeclaredOptionsAreDescribedByTheirParameters() {
        assertEquals("The query, header, form and cookie parameters, and the per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.", view.declaredOptionsDoc());
    }

    @Test
    @DisplayName("the settings options are described by the per-call settings they carry")
    void theSettingsOptionsAreDescribedBySettings() {
        assertEquals("The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.",
                view.settingsOptionsDoc());
    }

    @Test
    @DisplayName("the body argument is the form, the ordered parts, the body parameter or null")
    void theBodyArgumentFollowsTheBodyKind() {
        assertEquals("null", view.bodyArgument());
        operation.bodyParam = new CodegenParameter();
        operation.bodyParam.paramName = "body";
        assertEquals("body", view.bodyArgument());
        operation.formParams = List.of(new CodegenParameter());
        assertEquals("formBody", view.bodyArgument());
    }

    @Test
    @DisplayName("an unordered body has no ordered name")
    void anUnorderedBodyHasNoOrderedName() {
        assertEquals("", view.orderedName());
    }

    @Test
    @DisplayName("an ordered body is named after its parameter and is the argument that passes the body")
    void anOrderedBodyIsNamedAfterItsParameter() {
        operation.bodyParam = new CodegenParameter();
        operation.bodyParam.paramName = "parts";
        operation.bodyParam.vendorExtensions.put(
                io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        assertEquals("partsOrdered", view.orderedName());
        assertEquals("partsOrdered", view.bodyArgument());
        operation.formParams = List.of(new CodegenParameter());
        assertEquals("formBodypartsOrdered", view.bodyArgument());
    }

    @Test
    @DisplayName("a body-paged call reads the next URL of each page as a null-safe string")
    void aBodyPagedCallReadsTheNextUrlNullSafely() {
        decorators.put("pagination", Map.of("nextUrlPropertyName", "next"));
        assertEquals("page.next == null ? null : page.next.toString()", view.nextUrlValue());
    }

    @Test
    @DisplayName("the content-type argument is the caller's choice, or the fixed type in quotes")
    void theContentTypeArgumentFollowsTheChoice() {
        decorators.put("effectiveConsumes", "application/json");
        assertEquals("\"application/json\"", view.contentTypeArgument());
        operation.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals("effectiveRequestContentType", view.contentTypeArgument());
    }

    @Test
    @DisplayName("the settings arguments are the call's own values, or null when the client's settings apply")
    void theSettingsArgumentsFollowThePassedSettings() {
        assertEquals("null", view.timeoutArgument());
        assertEquals("null", view.maxRetriesArgument());
        assertEquals("null", view.rawQueryArgument());
        assertEquals("null", view.rawBodyArgument());
        decorators.put("optionsParamRequired", true);
        assertEquals("callTimeout", view.timeoutArgument());
        assertEquals("callMaxRetries", view.maxRetriesArgument());
        assertEquals("callRawQuery", view.rawQueryArgument());
        assertEquals("callRawBody", view.rawBodyArgument());
        assertEquals("callOmitHeaders", view.omitHeadersArgument());
        assertEquals("callRequestUrl", view.requestUrlArgument());
    }

    @Test
    @DisplayName("a call streaming typed items passes its named item type, and any other call passes null")
    void theStreamItemArgumentNamesTheItemType() {
        operation.operationId = "listPets";
        assertEquals("null", view.streamItemArgument());
        decorators.put("streamTyped", true);
        assertEquals("listPetsItemType", view.streamItemArgument());
    }

    @Test
    @DisplayName("the terminator argument is its quoted literal, or null when none is configured")
    void theTerminatorArgumentIsQuotedOrNull() {
        assertEquals("null", view.terminatorArgument());
        final JavaOperationView configured =
                new JavaOperationView(operation, new DocText(JavaModelDescriptor.DESCRIPTOR), "[DONE]");
        assertEquals("\"[DONE]\"", configured.terminatorArgument());
    }

    @Test
    @DisplayName("the arguments before a page URL each carry their comma and space")
    void thePageLeadArgumentsEndWithTheirSeparator() {
        assertEquals("", view.pageLeadArguments());
        decorators.put("signatureArgs", List.of(Map.of("paramName", "id"),
                Map.of("paramName", "server", "isServer", true)));
        assertEquals("id, server, ", view.pageLeadArguments());
    }

    @Test
    @DisplayName("the page signature names each leading parameter with its comma and space")
    void thePageSignatureNamesEachLeadingParameter() {
        assertEquals("", view.pageSignature());
        decorators.put("signatureArgs", List.of(Map.of("dataType", "int", "paramName", "page")));
        assertEquals("int page, ", view.pageSignature());
        final Map<String, Object> entry = new HashMap<>();
        entry.put("dataType", "String");
        entry.put("paramName", "cursor");
        entry.put("nullable", true);
        entry.put("decidedSlot", new DecidedArgumentSlot("path")
                .withSyntax(new ArgumentSyntax().form("nullableMark", "*", "").form("nullableMark", "*?", "@Nullable "))
                .withSignatureType(entry, type -> type));
        decorators.put("signatureArgs", List.of(entry));
        assertEquals("@Nullable String cursor, ", view.pageSignature());
    }

    @Test
    @DisplayName("the type reference of a call is named after its operation")
    void theResultTypeReferenceIsNamedAfterTheOperation() {
        operation.operationId = "listPets";
        assertEquals("listPetsTypeRef", view.resultTypeReferenceName());
    }

    @Test
    @DisplayName("an anonymous call passes NO_AUTH, and a default call passes null")
    void theAuthArgumentIsNoAuthOrNull() {
        assertEquals("null", view.authArgument());
        decorators.put("securityNone", true);
        assertEquals("NO_AUTH", view.authArgument());
    }

    @Test
    @DisplayName("a call naming single schemes resolves them in their declared order")
    void theSchemeAuthArgumentListsTheSchemesInOrder() {
        decorators.put("hasSecuritySchemes", true);
        decorators.put("securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")));
        assertEquals("resolveSchemeAuth(\"a\", \"b\")", view.authArgument());
    }

    @Test
    @DisplayName("a call needing several schemes at once passes their scopes and alternatives")
    void theRequirementAuthArgumentListsScopesAndAlternatives() {
        decorators.put("hasSecuritySchemes", true);
        decorators.put("hasAllOfGroup", true);
        decorators.put("scopedCalls", List.of(Map.of("schemes", List.of(
                Map.of("schemeLiteral", "oauth", "separator", ", ", "scopes", List.of(
                        Map.of("literal", "read", "separator", ", "),
                        Map.of("literal", "write", "separator", ""))),
                Map.of("schemeLiteral", "key", "separator", "", "scopes", List.of())))));
        decorators.put("securityAlternatives", List.of(Map.of("schemeIds", List.of(
                Map.of("schemeId", "oauth"), Map.of("schemeId", "key")))));
        assertEquals("resolveRequirementAuth(java.util.Map.of(\"oauth\", java.util.List.of(\"read\", \"write\"), "
                + "\"key\", java.util.List.of()), new String[] { \"oauth\", \"key\" })", view.authArgument());
    }

    @Test
    @DisplayName("a part without nested encoding passes null, not a nested call")
    void aPartWithoutNestedEncodingPassesNull() {
        assertEquals("null", JavaOperationView.nestedExpression(null));
    }

    @Test
    @DisplayName("the described call passes every argument on, and the chosen content type when there is a choice")
    void theDescribedCallPassesTheArgumentsOn() {
        assertEquals("", view.describedName());
        decorators.put("helperName", "getPet");
        decorators.put("signatureArgs", List.of(Map.of("paramName", "petId"), Map.of("paramName", "options")));
        assertEquals("getPetDescribed", view.describedName());
        assertEquals("getPetDescribed(petId, options)", view.describedCall());
        assertEquals("", view.contentTypeParameter());
        assertEquals("getPetDescribed(petId, options)", view.describedStreamCall());
        operation.vendorExtensions.put("hasMultipleConsumes", true);
        assertEquals("getPetDescribed(petId, options, requestContentType)", view.describedCall());
        assertEquals("getPetDescribed(petId, options, null)", view.describedStreamCall());
        assertEquals(", @Nullable String requestContentType", view.contentTypeParameter());
        assertEquals(", @Nullable String requestContentType", view.requestParameter());
        assertEquals("getPetDescribed(petId, options, requestContentType), null", view.buildArguments());
        decorators.put("streamOnly", true);
        assertEquals(", @Nullable StreamOptions streamOptions", view.requestParameter());
        assertEquals("getPetDescribed(petId, options, null), streamOptions", view.buildArguments());
    }
}
