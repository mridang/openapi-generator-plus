package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class PhpOperationViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenOperation op = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();

    private Map<?, ?> view() {
        op.vendorExtensions.put("op", decorators);
        PhpOperationView.attach(op, new DocText(PhpModelDescriptor.DESCRIPTOR), null, true);
        return (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("phpView"));
    }

    private static Map<?, ?> view(CodegenParameter p) {
        return (Map<?, ?>) Objects.requireNonNull(p.vendorExtensions.get("phpView"));
    }

    private static CodegenParameter parameter(String name, boolean required) {
        CodegenParameter p = new CodegenParameter();
        p.paramName = name;
        p.required = required;
        p.vendorExtensions.put("param", new HashMap<String, Object>());
        p.vendorExtensions.put("decided", DecidedParameter.of(p, null, name, false));
        return p;
    }

    @Test
    void truthFollowsTheTemplateEngine() {
        assertFalse(OptionalBlock.isSet(null));
        assertFalse(OptionalBlock.isSet(false));
        assertFalse(OptionalBlock.isSet(""));
        assertFalse(OptionalBlock.isSet(List.of()));
        assertTrue(OptionalBlock.isSet("x"));
        assertTrue(OptionalBlock.isSet(Map.of()));
    }

    @Test
    void onlyTheLastOperationHasNoSeparator() {
        assertEquals(NO, view().get("separators"));
        PhpOperationView.attach(op, new DocText(PhpModelDescriptor.DESCRIPTOR), null, false);
        assertEquals(YES, ((Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("phpView"))).get("separators"));
    }

    @Test
    void anOperationIsAStreamAResultOrVoid() {
        assertEquals(YES, view().get("voidMethods"));
        op.returnType = "Pet";
        assertEquals(YES, view().get("resultMethods"));
        assertEquals(NO, view().get("voidMethods"));
        decorators.put("streamOnly", true);
        assertEquals(YES, view().get("streamMethods"));
        assertEquals(NO, view().get("resultMethods"));
    }

    @Test
    void aStreamOnlyMethodTakesTheStreamName() {
        op.operationId = "events";
        assertEquals("events", view().get("methodName"));
        decorators.put("streamOnly", true);
        decorators.put("streamMethodName", "eventsStream");
        assertEquals("eventsStream", view().get("methodName"));
    }

    @Test
    void theSignatureArgumentsAreJoined() {
        decorators.put("signatureArgs", List.of(
                Map.of("paramName", "id", "phpParameter", "int $id", "phpPageParameter", "int $id"),
                Map.of("paramName", "options", "phpParameter", "O $options", "phpPageParameter", "?O $options")));
        Map<?, ?> view = view();
        assertEquals("int $id, O $options", view.get("parameters"));
        assertEquals("$id, $options", view.get("arguments"));
        assertEquals("$id, $options, ", view.get("leadingArguments"));
        assertEquals("int $id, ?O $options, ", view.get("leadingPageParameters"));
    }

    @Test
    void theContentTypeArgumentExistsOnlyWhenTheCallerChooses() {
        assertEquals("", view().get("contentTypeFallback"));
        assertEquals("", view().get("contentTypeForward"));
        assertEquals("", view().get("contentTypeParameter"));
        decorators.put("hasMultipleConsumes", true);
        assertEquals("$requestContentType ?? ", view().get("contentTypeFallback"));
        assertEquals(", $requestContentType", view().get("contentTypeForward"));
        assertEquals(", ?string $requestContentType = null", view().get("contentTypeParameter"));
    }

    @Test
    void theStreamOptionsParameterExistsOnlyForAStreamOnlyMethod() {
        assertEquals("", view().get("streamOptionsParameter"));
        decorators.put("streamOnly", true);
        assertEquals(", ?StreamOptions $streamOptions = null", view().get("streamOptionsParameter"));
    }

    @Test
    void aNativeReturnIsSuffixedOnlyWhenItIsSet() {
        assertEquals("", view().get("nativeReturnSuffix"));
        op.vendorExtensions.put("phpNativeReturnType", "ByteStream");
        assertEquals(": ByteStream", view().get("nativeReturnSuffix"));
    }

    @Test
    void optionsAreReadNullSafelyUnlessTheyMustBePassed() {
        assertEquals("?->", view().get("optionsArrow"));
        decorators.put("hasOptionsParam", true);
        assertEquals("?->", view().get("optionsArrow"));
        decorators.put("optionsParamRequired", true);
        assertEquals("->", view().get("optionsArrow"));
    }

    @Test
    void theDocumentCanFixTheRetriesOfACallAtNone() {
        assertEquals("$options?->maxRetries", view().get("maxRetriesArgument"));
        op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals("0", view().get("maxRetriesArgument"));
    }

    @Test
    void anAnonymousOperationIsNotAuthenticated() {
        assertEquals("null", view().get("authArgument"));
        assertEquals(List.of(true), view().get("authenticatedNotes"));
        assertEquals(List.of(), view().get("anonymousNotes"));
        decorators.put("securityNone", true);
        assertEquals("NoAuth::instance()", view().get("authArgument"));
        assertEquals(List.of(), view().get("authenticatedNotes"));
        assertEquals(List.of(true), view().get("anonymousNotes"));
    }

    @Test
    void mediaTypesCarryTheirSeparator() {
        op.produces = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
        assertEquals(List.of(Map.of("separator", "", "mediaType", "a/b"),
                Map.of("separator", ", ", "mediaType", "c/d")), view().get("produces"));
    }

    @Test
    void aBinaryBodyIsSentRaw() {
        op.bodyParam = parameter("file", true);
        assertEquals(List.of(), view().get("rawBodies"));
        assertEquals("false", view().get("rawBodyLiteral"));
        op.bodyParam.isBinary = true;
        assertEquals(List.of(true), view().get("rawBodies"));
        assertEquals("true", view().get("rawBodyLiteral"));
    }

    @Test
    void theStreamInvokerFollowsTheStreamKind() {
        decorators.put("streamsJsonLines", true);
        assertEquals("invokeApiForJsonLines", view().get("streamInvoker"));
        decorators.put("streamsSse", true);
        assertEquals("invokeApiForSse", view().get("streamInvoker"));
    }

    @Test
    void anItemTypeIsNamedOnlyWhenTheStreamIsTyped() {
        assertEquals("null", view().get("itemTypeArgument"));
        decorators.put("streamTyped", true);
        decorators.put("streamItem", "Event");
        assertEquals("'Event'", view().get("itemTypeArgument"));
    }

    @Test
    void aTypedStreamWithoutAnItemNamesNoItemType() {
        decorators.put("streamTyped", true);
        assertEquals("", view().get("itemTypeArgument"));
    }

    @Test
    void theTerminatorIsWrittenOnlyForServerSentEvents() {
        op.vendorExtensions.put("op", decorators);
        DocText text = new DocText(PhpModelDescriptor.DESCRIPTOR);
        PhpOperationView.attach(op, text, "[DONE]", true);
        assertEquals(NO, ((Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("phpView"))).get("serverSentEvents"));
        decorators.put("streamsSse", true);
        PhpOperationView.attach(op, text, "[DONE]", true);
        Map<?, ?> sse = (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("phpView"));
        assertEquals(YES, sse.get("serverSentEvents"));
        assertEquals("'[DONE]'", sse.get("terminatorArgument"));
    }

    @Test
    void aServerSentEventStreamWithoutATerminatorHasNullTerminator() {
        decorators.put("streamsSse", true);
        assertEquals("null", view().get("terminatorArgument"));
    }

    @Test
    void recordSeparationBelongsToStreamsThatAreNotServerSentEvents() {
        decorators.put("streamRecordSeparated", true);
        assertEquals(YES, view().get("recordSeparators"));
        decorators.put("streamsSse", true);
        assertEquals(NO, view().get("recordSeparators"));
    }

    @Test
    void theResultInvokerAndReturnTypeFollowTheResponse() {
        op.returnType = "string";
        assertEquals("invokeApiForResult", view().get("resultInvoker"));
        assertEquals(List.of("'string'"), view().get("returnTypes"));
        decorators.put("streamsBinary", true);
        assertEquals("invokeApiForStream", view().get("resultInvoker"));
        assertEquals(List.of(), view().get("returnTypes"));
    }

    @Test
    void successAndErrorMapsAreWrittenOnlyWhenDeclared() {
        assertEquals(NO, view().get("successMaps"));
        assertEquals(NO, view().get("errorMaps"));
        decorators.put("hasMultiple2xx", true);
        decorators.put("hasErrorSchemaResponses", true);
        assertEquals(YES, view().get("successMaps"));
        assertEquals(YES, view().get("errorMaps"));
    }

    @Test
    void theOperationIdAndPathAreEscapedForASingleQuotedLiteral() {
        op.operationIdOriginal = "pet's";
        op.path = "/pet's";
        final DecidedOperationView decided = new DecidedOperationView(op, decorators::get)
                .withLiteralSpelling(PhpModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("pet\\'s", decided.opIdLiteral());
        assertEquals("/pet\\'s", decided.opUrlTemplate());
        op.path = "/a\tb\"c";
        assertEquals("/a\tb\"c", decided.opUrlTemplate());
    }

    @Test
    void aReturnedModelIsNamedByItsClass() {
        op.returnType = "Pet";
        op.returnProperty = new CodegenProperty();
        op.returnProperty.isModel = true;
        assertEquals("Pet::class", PhpOperationView.returnTypeSpelling(op));
        op.returnProperty.isModel = false;
        op.returnProperty.isByteArray = true;
        assertEquals("'byte'", PhpOperationView.returnTypeSpelling(op));
    }

    @Test
    void aReturnedContainerNamesEveryLevel() {
        CodegenProperty leaf = new CodegenProperty();
        leaf.complexType = "Pet";
        CodegenProperty map = new CodegenProperty();
        map.isMap = true;
        map.dataType = "Map";
        map.items = leaf;
        op.returnType = "Vector";
        op.returnContainer = "array";
        op.returnProperty = new CodegenProperty();
        op.returnProperty.items = map;
        assertEquals("'Vector<Map<Pet>>'", PhpOperationView.returnTypeSpelling(op));
        leaf.isPrimitiveType = true;
        leaf.dataType = "int";
        assertEquals("'Vector<Map<int>>'", PhpOperationView.returnTypeSpelling(op));
    }

    @Test
    void onlyARequiredStringThatIsNoUuidIsGuarded() {
        CodegenParameter id = parameter("id", true);
        id.vendorExtensions.put("phpStringTyped", true);
        CodegenParameter uuid = parameter("uuid", true);
        uuid.isUuid = true;
        uuid.vendorExtensions.put("phpStringTyped", true);
        op.pathParams.add(id);
        op.pathParams.add(uuid);
        CodegenParameter query = parameter("q", true);
        query.vendorExtensions.put("phpStringTyped", true);
        query.vendorExtensions.put("missingMessage", "no q");
        id.vendorExtensions.put("missingMessage", "no id");
        op.queryParams.add(query);
        op.headerParams.add(parameter("n", true));
        op.headerParams.add(parameter("o", false));
        Map<?, ?> view = view();
        assertEquals(List.of(Map.of("variable", "$id", "missingMessage", "no id")), view.get("emptyGuards"));
        assertEquals(List.of(
                Map.of("guards", List.of(Map.of("variable", "$options->q", "missingMessage", "no q"))),
                Map.of("guards", List.of())), view.get("optionGuards"));
    }

    @Test
    void theBodyVariableIsTheBodyParameterOrNull() {
        assertEquals(YES, view().get("bodiless"));
        op.bodyParam = parameter("pet", true);
        assertEquals(List.of("pet"), view().get("bodies"));
        assertEquals(NO, view().get("bodiless"));
        op.formParams.add(parameter("f", true));
        assertEquals(YES, view().get("forms"));
        assertEquals(List.of(), view().get("bodies"));
    }

    @Test
    void cookiesAndServerOverridesFollowTheOperation() {
        assertEquals(NO, view().get("cookies"));
        assertEquals(NO, view().get("serverOverrides"));
        op.cookieParams.add(parameter("c", true));
        op.servers = List.of(new org.openapitools.codegen.CodegenServer());
        assertEquals(YES, view().get("cookies"));
        assertEquals(YES, view().get("serverOverrides"));
    }

    @Test
    void mediaRangesAreMatchedWhetherOrNotTheOperationReturnsAValue() {
        decorators.put("hasMultipleConsumes", true);
        decorators.put("hasMediaRangeConsumes", true);
        assertEquals(YES, view().get("rangeChecks"));
        assertEquals(NO, view().get("exactChecks"));
        op.returnType = "Pet";
        assertEquals(YES, view().get("rangeChecks"));
        assertEquals(NO, view().get("exactChecks"));
    }

    @Test
    void consumesWithoutARangeAreMatchedExactly() {
        decorators.put("hasMultipleConsumes", true);
        assertEquals(YES, view().get("exactChecks"));
        assertEquals(NO, view().get("rangeChecks"));
    }

    @Test
    void rangePrefixesCarryTheirSeparator() {
        decorators.put("mediaRangePrefixes", List.of(Map.of("prefix", "a/"), Map.of("prefix", "b/")));
        assertEquals(List.of(Map.of("separator", "", "prefix", "a/"), Map.of("separator", ", ", "prefix", "b/")),
                view().get("rangePrefixes"));
    }

    @Test
    void thePagingStyleSelectsOneBlock() {
        decorators.put("pagination", Map.of("isLink", true, "isUrlPaged", true, "itemsFromBody", true));
        Map<?, ?> view = view();
        assertEquals(YES, view.get("pagedLink"));
        assertEquals(NO, view.get("pagedToken"));
        assertEquals(YES, view.get("urlPaged"));
        assertEquals("$call", view.get("sentCall"));
        assertEquals(YES, view.get("itemsFromBody"));
        assertEquals(NO, view.get("itemsFromProperty"));
        assertEquals("null,", view.get("pagerHasMoreArgument"));
        assertEquals("", view.get("listEndClause"));
    }

    @Test
    void thePagerReadsTheHasMoreFieldOnlyWhenThePagesHaveOne() {
        op.vendorExtensions.put("phpNativeReturnType", "Page");
        decorators.put("pagination", Map.of("isLink", true, "hasHasMore", true, "hasMorePropertyName", "more"));
        Map<?, ?> view = view();
        assertEquals("static fn (Page $page): ?bool => $page->more,", view.get("pagerHasMoreArgument"));
        assertEquals(" or when its `more` is false", view.get("listEndClause"));
    }

    @Test
    void anOperationThatIsNotPagedByUrlSendsItsCallAsItDescribesIt() {
        decorators.put("helperName", "getPet");
        decorators.put("signatureArgs", List.of(Map.of("paramName", "id"), Map.of("paramName", "options")));
        assertEquals("callOfGetPet", view().get("callName"));
        assertEquals("$this->callOfGetPet($id, $options)", view().get("sentCall"));
        decorators.put("pagination", Map.of("isToken", true));
        assertEquals("$this->callOfGetPet($id, $options)", view().get("sentCall"));
        decorators.put("hasMultipleConsumes", true);
        assertEquals("$this->callOfGetPet($id, $options, $requestContentType)", view().get("callExpression"));
    }

    @Test
    void theBuiltRequestOfAStreamTakesTheStreamOptionsAndOnlyAnEventStreamHasHeadersOfItsOwn() {
        assertEquals("", view().get("requestStreamArguments"));
        decorators.put("streamOnly", true);
        assertEquals(", false, $streamOptions", view().get("requestStreamArguments"));
        decorators.put("streamsSse", true);
        assertEquals(", true, $streamOptions", view().get("requestStreamArguments"));
    }

    @Test
    void theFirstPageTakesTheOptionsAsGivenAndALaterOneACopyWithItsCursor() {
        decorators.put("pagination", Map.of("isToken", true, "requestParamName", "after"));
        decorators.put("signatureArgs", List.of(Map.of(
                "paramName", "options", "isOptions", true, "phpForwardCursor", "$copy")));
        assertEquals("$pageCursor === $pageOptions->after ? $pageOptions : $copy", view().get("forwardCursor"));
    }

    @Test
    void onlyAnOperationWithAPagesMethodIsPaged() {
        op.returnType = "Pet";
        assertEquals(NO, view().get("paged"));
        decorators.put("hasPagesMethod", true);
        assertEquals(YES, view().get("paged"));
    }

    @Test
    void optionalPagingOptionsDefaultToNewOptions() {
        decorators.put("signatureArgs", List.of(Map.of(
                "isOptions", true, "nullable", true, "dataType", "ListOptions",
                "phpPagedParameter", "?ListOptions $options = null",
                "phpForwardCursor", "c", "phpForwardUrl", "u")));
        Map<?, ?> view = view();
        assertEquals(List.of("ListOptions"), view.get("pageOptionsDefaults"));
        assertEquals(NO, view.get("pageOptionsPassed"));
        assertEquals("?ListOptions $options = null", view.get("pagedParameters"));
        assertEquals("c", view.get("forwardCursor"));
        assertEquals("u, ", view.get("leadingUrlArguments"));
    }

    @Test
    void requiredPagingOptionsArePassedOn() {
        decorators.put("signatureArgs", List.of(Map.of("isOptions", true, "nullable", false)));
        assertEquals(YES, view().get("pageOptionsPassed"));
        assertEquals(List.of(), view().get("pageOptionsDefaults"));
    }

    private static CodegenParameter describedId() {
        CodegenParameter id = parameter("id", true);
        id.description = "The id";
        id.isDeprecated = true;
        id.vendorExtensions.put("docType", "int");
        id.vendorExtensions.put("phpDocType", "int");
        id.vendorExtensions.put("pluralExamples", List.of(Map.of("value", "7", "summary", "seven")));
        return id;
    }

    private static Map<?, ?> row(Map<?, ?> view, String key, int index) {
        return (Map<?, ?>) Objects.requireNonNull(((List<?>) Objects.requireNonNull(view.get(key))).get(index));
    }

    @Test
    void onlyTheMethodDocumentsExamplesAndBothVariantsNoteTheDeprecation() {
        op.pathParams.add(describedId());
        Map<?, ?> view = view();
        assertEquals(YES, row(view, "methodTags", 0).get("tags"));
        assertEquals(List.of("The id"), row(view, "methodTags", 0).get("descriptions"));
        assertEquals(" (required) (deprecated)", row(view, "methodTags", 0).get("deprecatedNote"));
        assertEquals(List.of("7 seven"), row(view, "methodTags", 0).get("examples"));
        assertEquals(" (required) (deprecated)", row(view, "infoTags", 0).get("deprecatedNote"));
        assertEquals(List.of(), row(view, "infoTags", 0).get("examples"));
    }

    @Test
    void anUndescribedBodyIsTaggedOnlyWhenItsTypeNeedsSaying() {
        op.bodyParam = parameter("items", false);
        op.bodyParam.isArray = true;
        op.bodyParam.vendorExtensions.put("docType", "Item[]");
        op.bodyParam.vendorExtensions.put("phpDocType", "\\Ds\\Vector<Item>");
        Map<?, ?> view = view();
        assertEquals(YES, row(view, "methodTags", 0).get("tags"));
        assertEquals("|null", row(view, "methodTags", 0).get("orNull"));
        assertEquals("Item[]", row(view, "infoTags", 0).get("type"));
        assertEquals(NO, row(view, "interfaceInfoTags", 0).get("tags"));
        assertEquals("\\Ds\\Vector<Item>", row(view, "interfaceMethodTags", 0).get("type"));
    }

    @Test
    void theOptionsTagSaysWhetherTheOptionsMustBePassed() {
        decorators.put("optionsClassName", "O");
        assertEquals(List.of(), view().get("optionsTags"));
        assertEquals(List.of(), view().get("perCallOptionsTags"));
        decorators.put("optionsMinted", true);
        assertEquals(List.of("O"), view().get("perCallOptionsTags"));
        decorators.put("hasOptionsParam", true);
        assertEquals(List.of(Map.of("className", "O", "orNull", "|null")), view().get("optionsTags"));
        decorators.put("optionsParamRequired", true);
        assertEquals(List.of(Map.of("className", "O", "orNull", "")), view().get("optionsTags"));
    }

    @Test
    void theTailTagsFollowTheOperation() {
        assertEquals(List.of(), view().get("contentTypeTags"));
        assertEquals(NO, view().get("streamOptionsTags"));
        assertEquals(List.of(), view().get("returnTags"));
        decorators.put("hasMultipleConsumes", true);
        decorators.put("effectiveConsumes", "application/json");
        decorators.put("streamOnly", true);
        op.returnType = "Pet";
        op.vendorExtensions.put("phpDocReturnType", "Pet");
        assertEquals(List.of("application/json"), view().get("contentTypeTags"));
        assertEquals(YES, view().get("streamOptionsTags"));
        assertEquals(List.of("Pet"), view().get("returnTags"));
    }

    @Test
    void theDescriptionPartsAreListsOfWhatTheOperationDeclares() {
        op.summary = "Get a \\\"pet\\\"";
        op.notes = "Notes";
        op.isDeprecated = true;
        decorators.put("hasScopeSummary", true);
        decorators.put("scopesNote", "Scopes");
        decorators.put("responseSummaries", List.of("200: ok"));
        Map<?, ?> view = view();
        assertEquals("Get a \"pet\"", view.get("summary"));
        assertEquals(List.of("Notes"), view.get("notes"));
        assertEquals(List.of("Scopes"), view.get("scopeNotes"));
        assertEquals(List.of("200: ok"), view.get("responseSummaries"));
        assertEquals(YES, view.get("deprecations"));
        assertEquals(List.of(), view.get("externalDocs"));
    }

    @Test
    void examplesAndExtensionsHaveAHeadOnlyWhenPresent() {
        assertEquals(NO, view().get("exampleHeads"));
        decorators.put("hasOperationExamples", true);
        decorators.put("operationExamples", List.of(Map.of("heading", "Request", "summary", "", "value", "{}")));
        decorators.put("hasExposedExtensions", true);
        decorators.put("exposedExtensions", List.of(Map.of("name", "x-a", "value", "1")));
        Map<?, ?> view = view();
        assertEquals(YES, view.get("exampleHeads"));
        assertEquals(List.of(), row(view, "examples", 0).get("summaries"));
        assertEquals(List.of(), row(view, "examples", 0).get("descriptions"));
        assertEquals("{}", row(view, "examples", 0).get("value"));
        assertEquals(YES, view.get("extensionHeads"));
        assertEquals(List.of("x-a: 1"), view.get("extensions"));
    }

    @Test
    void externalDocumentationIsOneLink() {
        op.externalDocs = new io.swagger.v3.oas.models.ExternalDocumentation()
                .url("https://example.com").description("More");
        assertEquals(List.of(Map.of("url", "https://example.com", "label", "More")),
                view().get("externalDocs"));
    }

    @Test
    void aPathParameterIsStyledOrContentAndTheTemplateDoesNotEncodeAStyledValueAgain() {
        CodegenParameter id = describedId();
        op.pathParams.add(id);
        view();
        assertEquals(YES, view(id).get("styled"));
        assertEquals(NO, view(id).get("content"));
        // The styled serializer encodes a path value once, so the template must not encode it again (#717).
        assertEquals(NO, view(id).get("encoded"));
        assertEquals(NO, view(id).get("reserved"));
        assertEquals(NO, view(id).get("reservedContent"));
        assertEquals(List.of("The id"), view(id).get("pagedDescriptions"));
    }

    @Test
    void aContentPathParameterIsEncodedByTheTemplateBecauseNoSerializerEncodesIt() {
        CodegenParameter id = describedId();
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", new org.openapitools.codegen.CodegenMediaType(null, null, null));
        id.setContent(content);
        id.vendorExtensions.put("decided", DecidedParameter.of(id, null, "id", false));
        op.pathParams.add(id);
        view();
        assertEquals(YES, view(id).get("content"));
        assertEquals(YES, view(id).get("encoded"));
    }

    @Test
    void aHeaderParameterSelectsExactlyOneBlock() {
        CodegenParameter required = parameter("a", true);
        CodegenParameter optional = parameter("b", false);
        op.headerParams.add(required);
        op.headerParams.add(optional);
        view();
        assertEquals(YES, view(required).get("requiredStyled"));
        assertEquals(NO, view(required).get("optionalStyled"));
        assertEquals(YES, view(optional).get("optionalStyled"));
        assertEquals(NO, view(optional).get("requiredContent"));
    }

    @Test
    void aCookieParameterSelectsByRequiredness() {
        CodegenParameter required = parameter("a", true);
        CodegenParameter optional = parameter("b", false);
        op.cookieParams.add(required);
        op.cookieParams.add(optional);
        view();
        assertEquals(1, List.of("requiredPairs", "requiredContent", "requiredStyled").stream()
                .filter(k -> YES.equals(view(required).get(k))).count());
        assertEquals(1, List.of("optionalPairs", "optionalContent", "optionalStyled").stream()
                .filter(k -> YES.equals(view(optional).get(k))).count());
    }

    @Test
    void aPlainFormFieldIsOpenedOnlyWhenOptional() {
        CodegenParameter required = parameter("a", true);
        CodegenParameter optional = parameter("b", false);
        op.formParams.add(required);
        op.formParams.add(optional);
        view();
        assertEquals(YES, view(required).get("requiredPlain"));
        assertEquals(NO, view(required).get("optionalOpenings"));
        assertEquals(YES, view(optional).get("optionalPlain"));
        assertEquals(YES, view(optional).get("optionalOpenings"));
    }

    @Test
    void aFormFieldTakesItsStyleAndHeadersFromItsDecorators() {
        CodegenParameter p = parameter("a", true);
        p.isFormParam = true;
        p.vendorExtensions.put("formStyled", true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partHeaders",
                List.of(Map.of("name", "X-A", "value", "it's"), Map.of("name", "X-B", "value", "b")));
        op.formParams.add(p);
        view();
        assertEquals(YES, view(p).get("requiredStyled"));
        assertEquals(YES, view(p).get("requiredPart"));
        assertEquals(NO, view(p).get("requiredPlain"));
        assertEquals("['X-A' => 'it\\'s', 'X-B' => 'b']", view(p).get("partHeadersExpression"));
        assertEquals("null", view(p).get("partTypeExpression"));
    }

    @Test
    void aPartTypeIsTheDeclaredOneOrTheCallersChoiceAmongTheListed() {
        CodegenParameter declared = parameter("a", true);
        declared.isFormParam = true;
        declared.vendorExtensions.put("partEncoded", true);
        declared.vendorExtensions.put("partContentType", "text/x'y");
        op.formParams.add(declared);
        view();
        assertEquals("'text/x\\'y'", view(declared).get("partTypeExpression"));
    }

    @Test
    void aQueryParameterIsStyledByRequiredness() {
        CodegenParameter required = parameter("a", true);
        CodegenParameter optional = parameter("b", false);
        op.queryParams.add(required);
        op.queryParams.add(optional);
        view();
        DecidedParameter decided = (DecidedParameter) required.vendorExtensions.get("decided");
        assertEquals(Objects.requireNonNull(decided).queryStyled() ? YES : NO, view(required).get("styledRequired"));
        assertEquals(NO, view(required).get("styledOptional"));
        assertEquals(NO, view(optional).get("styledRequired"));
        assertEquals(NO, view(optional).get("allowReserved"));
    }

    @Test
    void anOperationWithoutScopesIsListedAsNeedingNone() {
        assertEquals("none", view().get("scopeCell"));
    }

    @Test
    void aScopedOperationListsItsScopes() {
        decorators.put("scopeSummary", "`read:pets`");
        assertEquals("`read:pets`", view().get("scopeCell"));
    }

    @Test
    void anOperationIsListedInTheClientTestsUnderItsPlainName() {
        assertEquals(List.of(true), view().get("listedPlains"));
        assertEquals(List.of(), view().get("listedStreams"));
    }

    @Test
    void anOrderedBodyHasItsPhpTableAndNoSingleBodyLine() {
        final CodegenParameter body = parameter("parts", true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_PREFIX,
                List.of(Map.of("contentType", "text/plain", "headers", List.of(Map.of("name", "X-A", "value", "b")))));
        op.bodyParam = body;

        final Map<?, ?> v = view();

        assertEquals(List.of(), v.get("bodies"));
        final List<?> table = (List<?>) Objects.requireNonNull(v.get("orderedTable"));
        final Map<?, ?> row = (Map<?, ?>) table.get(0);
        assertEquals("parts", row.get("argName"));
        assertEquals("['contentType' => 'text/plain', 'headers' => ['X-A' => 'b']]", row.get("prefixText"));
        assertEquals("null", row.get("itemText"));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsArray() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = PhpOperationView.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(
                expression.startsWith("['named' => ['b' => ['contentType' => 'text/plain'"), expression);
        org.junit.jupiter.api.Assertions.assertEquals("null", PhpOperationView.nestedExpression(null));
    }
}
