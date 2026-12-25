package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class RubyOperationValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);
    private static final RubyOperationValues VALUES = new RubyOperationValues(DOC);
    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static Map<?, ?> decide(final CodegenOperation op, final Map<String, Object> decorators) {
        op.vendorExtensions.put("op", decorators);
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decorators::get));
        VALUES.putOperation(op, Map.of());
        return (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("rubyOp"));
    }

    private static Map<?, ?> decide(final CodegenOperation op, final Map<String, Object> decorators,
            final Map<String, Object> properties) {
        op.vendorExtensions.put("op", decorators);
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decorators::get));
        VALUES.putOperation(op, properties);
        return (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("rubyOp"));
    }

    private static Map<String, Object> argument(final String paramName, final List<?> options,
            final List<?> values, final boolean optional) {
        final Map<String, Object> rubyRbs = new HashMap<>();
        rubyRbs.put("optionsBlocks", options);
        rubyRbs.put("valueBlocks", values);
        rubyRbs.put("optionalMarks", optional ? YES : NO);
        final Map<String, Object> argument = new HashMap<>();
        argument.put("paramName", paramName);
        argument.put("rubyRbs", rubyRbs);
        return argument;
    }

    private static Map<String, Object> slotArgument(final String paramName, final String kind, final boolean optional) {
        final Map<String, Object> argument = new HashMap<>();
        argument.put("paramName", paramName);
        argument.put("nullable", optional);
        argument.put("decidedSlot", new DecidedArgumentSlot(kind)
                .withSignatureType(argument, UnaryOperator.identity())
                .withSyntax(new BetterRubyCodegen().argumentSyntax()));
        return argument;
    }

    private static CodegenOperation withFlags(final boolean choice, final boolean server) {
        final CodegenOperation op = server ? operationWithServer() : operation();
        if (choice) {
            op.vendorExtensions.put("hasMultipleConsumes", true);
        }
        return op;
    }

    private static CodegenOperation operationWithServer() {
        final CodegenOperation op = operation();
        op.servers = List.of(new org.openapitools.codegen.CodegenServer());
        return op;
    }

    private static CodegenOperation operation() {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "list_pets";
        op.path = "/pets";
        return op;
    }

    @Test
    void theRetryCountIsPassedOnlyWhenTheDocumentTurnsRetriesOff() {
        final CodegenOperation op = operation();
        assertEquals(List.of(), decide(op, new HashMap<>()).get("maxRetriesArgument"));
        op.vendorExtensions.put("x-fern-retries", Map.of("disabled", true));
        assertEquals(List.of("0"), decide(op, new HashMap<>()).get("maxRetriesArgument"));
    }

    @Test
    void anOperationWithoutDecisionsGetsNoValues() {
        final CodegenOperation op = operation();
        VALUES.putOperation(op, Map.of());
        assertEquals(false, op.vendorExtensions.containsKey("rubyOp"));
    }

    @Test
    void oneDeclaredContentTypeIsSentAsItIs() {
        final Map<?, ?> view = decide(operation(), Map.of("effectiveConsumes", "application/json"));
        assertEquals("'application/json'", view.get("contentTypeArg"));
        assertEquals(NO, view.get("choiceBlocks"));
        assertEquals(NO, view.get("serverBlocks"));
    }

    @Test
    void severalContentTypesOpenTheSelector() {
        final CodegenOperation op = operation();
        op.vendorExtensions.put("hasMultipleConsumes", true);
        final Map<?, ?> view = decide(op, Map.of());
        assertEquals(YES, view.get("choiceBlocks"));
        assertEquals("resolved_content_type", view.get("contentTypeArg"));
    }

    @Test
    void mediaTypesCarryTheirSeparator() {
        final CodegenOperation op = operation();
        op.produces = List.of(Map.of("mediaType", "text/plain"), Map.of("mediaType", "text/csv"));
        assertEquals(List.of(Map.of("mediaType", "text/plain", "separator", ", "),
                        Map.of("mediaType", "text/csv", "separator", "")),
                decide(op, Map.of()).get("produces"));
    }

    @Test
    void aStreamOnlyOperationOpensTheStreamMethod() {
        final Map<?, ?> view = decide(operation(), Map.of("streamOnly", true, "streamsSse", true));
        assertEquals(YES, view.get("streamOnlyBlocks"));
        assertEquals(NO, view.get("callBlocks"));
        assertEquals(YES, view.get("sseBlocks"));
        assertEquals("invoke_api_for_sse", view.get("streamInvoke"));
        assertEquals("invoke_api_for_result", view.get("invokeMethod"));
        assertEquals("nil", view.get("itemLiteral"));
        assertEquals("nil", view.get("terminatorLiteral"));
    }

    @Test
    void aJsonLinesStreamInvokesTheJsonLinesReader() {
        final Map<?, ?> view = decide(operation(), Map.of("streamOnly", true, "streamsJsonLines", true));
        assertEquals("invoke_api_for_json_lines", view.get("streamInvoke"));
        assertEquals(NO, view.get("sseBlocks"));
    }

    @Test
    void aBinaryStreamInvokesTheStreamReader() {
        final Map<?, ?> view = decide(operation(), Map.of("streamOnly", true, "streamsBinary", true));
        assertEquals("invoke_api_for_stream", view.get("invokeMethod"));
        assertEquals(NO, view.get("decodedBlocks"));
    }

    @Test
    void aTypedStreamNamesItsItemAndAnSseTerminatorIsQuoted() {
        final Map<?, ?> view = decide(operation(),
                Map.of("streamOnly", true, "streamsSse", true, "streamTyped", true, "streamItem", "Item"),
                Map.of("hasSseTerminator", true, "sseTerminator", "[DONE]"));
        assertEquals("'Item'", view.get("itemLiteral"));
        assertEquals("'[DONE]'", view.get("terminatorLiteral"));
    }

    @Test
    void aSignatureWritesEachArgumentWithItsOptionalMark() {
        final Map<String, Object> decorators = new HashMap<>();
        decorators.put("signatureArgsNoServer", List.of(
                argument("pet_id", List.of(), List.of("Integer"), false),
                argument("", List.of("ListPetsOptions"), List.of(), true)));
        final Map<?, ?> view = decide(operation(), decorators, Map.of("moduleName", "Petstore"));
        assertEquals("Integer pet_id, ?Options::ListPetsOptions? options", view.get("rbsCallArgs"));
        assertEquals("Integer pet_id, ?Options::ListPetsOptions? options, ?::Petstore::StreamOptions? stream_options",
                view.get("rbsStreamArgs"));
        assertEquals("Integer pet_id, ?Options::ListPetsOptions? options, ?page_url: String?",
                view.get("rbsPageUrlArgs"));
    }

    @Test
    void anOptionalValueArgumentIsMarkedAfterItsType() {
        final Map<String, Object> decorators = new HashMap<>();
        decorators.put("signatureArgsNoServer", List.of(argument("name", List.of(), List.of("String"), true)));
        final Map<?, ?> view = decide(operation(), decorators, Map.of("moduleName", "Petstore"));
        assertEquals("String? name", view.get("rbsCallArgs"));
    }

    @Test
    void anOperationWithoutArgumentsHasAnEmptyParameterList() {
        final Map<?, ?> view = decide(operation(), new HashMap<>(), Map.of("moduleName", "Petstore"));
        assertEquals("", view.get("rbsCallArgs"));
        assertEquals(", ?::Petstore::StreamOptions? stream_options", view.get("rbsStreamArgs"));
    }

    @Test
    void theContentTypeSelectorAndTheServerKeywordFollowTheArguments() {
        final CodegenOperation op = operationWithServer();
        op.vendorExtensions.put("hasMultipleConsumes", true);
        final Map<String, Object> decorators = new HashMap<>();
        decorators.put("serverClassName", "ListPetsServer");
        decorators.put("signatureArgsNoServer", List.of(argument("pet_id", List.of(), List.of("Integer"), false)));
        final Map<?, ?> view = decide(op, decorators, Map.of("moduleName", "Petstore"));
        assertEquals("Integer pet_id, ?request_content_type: String?, ?server: ListPetsServer?",
                view.get("rbsCallArgs"));
        assertEquals("Integer pet_id, ?::Petstore::StreamOptions? stream_options, ?request_content_type: String?"
                + ", ?server: ListPetsServer?", view.get("rbsStreamArgs"));
        assertEquals("Integer pet_id, ?request_content_type: String?, ?server: ListPetsServer?, ?page_url: String?",
                view.get("rbsPageUrlArgs"));
    }

    @Test
    void aServerKeywordAloneFollowsTheArgumentsWithoutTheSelector() {
        final CodegenOperation op = operationWithServer();
        final Map<String, Object> decorators = new HashMap<>();
        decorators.put("serverClassName", "ListPetsServer");
        decorators.put("signatureArgsNoServer", List.of(argument("pet_id", List.of(), List.of("Integer"), false)));
        final Map<?, ?> view = decide(op, decorators, Map.of("moduleName", "Petstore"));
        assertEquals("Integer pet_id, ?server: ListPetsServer?", view.get("rbsCallArgs"));
    }

    @Test
    void theSuccessTypeIsNothingATypeOrAMapByStatus() {
        final CodegenOperation op = operation();
        assertEquals("nil", decide(op, Map.of()).get("decodedType"));
        assertEquals("nil", decide(op, Map.of()).get("returnDoc"));
        op.returnType = "Pet";
        assertEquals("'Pet'", decide(op, Map.of()).get("decodedType"));
        op.vendorExtensions.put("deserializeReturnType", "ByteArray");
        assertEquals("'ByteArray'", decide(op, Map.of()).get("decodedType"));
        final Map<?, ?> many = decide(op, Map.of("hasMultiple2xx", true, "successResponses", List.of(
                Map.of("statusCode", "200", "returnType", "Pet"),
                Map.of("statusCode", "2XX", "isRange", true, "returnType", "Job"))));
        assertEquals("{ 200 => 'Pet', '2XX' => 'Job' }", many.get("decodedType"));
    }

    @Test
    void theStreamMethodWritesItsKeywordsAfterItsArguments() {
        final Map<String, Object> decorators = Map.of("signatureArgsNoServer", List.of(slotArgument("pet_id", "path", false)));
        assertEquals("pet_id, stream_options = nil", decide(withFlags(false, false), decorators).get("streamDeclParams"));
        assertEquals("pet_id, stream_options = nil, request_content_type: nil",
                decide(withFlags(true, false), decorators).get("streamDeclParams"));
        assertEquals("pet_id, stream_options = nil, server: nil",
                decide(withFlags(false, true), decorators).get("streamDeclParams"));
        assertEquals("pet_id, stream_options = nil, request_content_type: nil, server: nil",
                decide(withFlags(true, true), decorators).get("streamDeclParams"));
    }

    @Test
    void theMethodDeclarationsWriteOptionalArgumentsAndTheirKeywords() {
        final Map<String, Object> decorators = Map.of("signatureArgsNoServer", List.of(
                slotArgument("pet_id", "path", false), slotArgument("body", "body", true)));
        assertEquals("pet_id, body = nil", decide(withFlags(false, false), decorators).get("callDeclParams"));
        assertEquals("pet_id, body = nil, request_content_type: nil, server: nil",
                decide(withFlags(true, true), decorators).get("callDeclParams"));
        assertEquals("pet_id, body = nil", decide(withFlags(false, true), decorators).get("urlPagedDeclParams"));
        assertEquals("pet_id, body = nil, request_content_type: nil",
                decide(withFlags(true, true), decorators).get("urlPagedDeclParams"));
        assertEquals("pet_id, body = nil, page_url: nil", decide(withFlags(false, false), decorators).get("pageDeclParams"));
        assertEquals("pet_id, body = nil, request_content_type: nil, page_url: nil",
                decide(withFlags(true, false), decorators).get("pageDeclParams"));
    }

    @Test
    void theCallArgumentsPassTheSelectorAndTheServerOn() {
        final Map<String, Object> decorators = Map.of("signatureArgsNoServer", List.of(
                slotArgument("pet_id", "path", false), slotArgument("body", "body", true)));
        assertEquals("pet_id, body", decide(withFlags(false, false), decorators).get("callArgs"));
        assertEquals("pet_id, body, request_content_type: request_content_type",
                decide(withFlags(true, false), decorators).get("callArgs"));
        assertEquals("pet_id, body, server: server", decide(withFlags(false, true), decorators).get("callArgs"));
        assertEquals("pet_id, body, request_content_type: request_content_type, server: server",
                decide(withFlags(true, true), decorators).get("callArgs"));
        assertEquals("pet_id, body", decide(withFlags(false, false), decorators).get("pageCallArgs"));
        assertEquals("pet_id, body, request_content_type: request_content_type",
                decide(withFlags(true, true), decorators).get("pageCallArgs"));
    }

    @Test
    void theContentTypeArgumentIsTheSelectorOrTheDeclaredType() {
        assertEquals("'application/json'", decide(operation(), Map.of("effectiveConsumes", "application/json"))
                .get("contentTypeArg"));
        assertEquals("''", decide(operation(), Map.of()).get("contentTypeArg"));
        assertEquals("resolved_content_type", decide(withFlags(true, false), Map.of()).get("contentTypeArg"));
    }

    @Test
    void theReturnDocumentationNamesTheFileTypeOrNil() {
        final CodegenOperation file = operation();
        file.isResponseFile = true;
        assertEquals("StringIO", decide(file, Map.of()).get("returnDoc"));
        final CodegenOperation typed = operation();
        typed.returnType = "Pet";
        assertEquals("Pet", decide(typed, Map.of()).get("returnDoc"));
        assertEquals("nil", decide(operation(), Map.of()).get("returnDoc"));
    }

    @Test
    void theDecodedTypeIsTheStatusMapTheTypeOrNil() {
        assertEquals("nil", decide(operation(), Map.of()).get("decodedType"));
        final CodegenOperation typed = operation();
        typed.returnType = "Pet";
        assertEquals("'Pet'", decide(typed, Map.of()).get("decodedType"));
        final CodegenOperation deserialized = operation();
        deserialized.vendorExtensions.put("deserializeReturnType", "ByteArray");
        assertEquals("'ByteArray'", decide(deserialized, Map.of()).get("decodedType"));
        assertEquals("{ 200 => 'Pet', '2XX' => 'Job' }", decide(operation(), Map.of("hasMultiple2xx", true,
                "successResponses", List.of(
                        Map.of("statusCode", "200", "returnType", "Pet"),
                        Map.of("statusCode", "2XX", "isRange", true, "returnType", "Job"))))
                .get("decodedType"));
    }

    @Test
    void aFileResponseIsDocumentedAsAStringIo() {
        final CodegenOperation op = operation();
        op.isResponseFile = true;
        assertEquals("StringIO", decide(op, Map.of()).get("returnDoc"));
    }

    @Test
    void anOperationWithoutSchemesUsesTheDefaultAuthenticator() {
        assertEquals("nil", decide(operation(), Map.of(), Map.of("moduleName", "Petstore")).get("authenticatorArgument"));
    }

    @Test
    void anAnonymousOperationUsesNoAuthOfItsModule() {
        assertEquals("::Petstore::Api::BaseApi::NO_AUTH", decide(operation(), Map.of("securityNone", true),
                Map.of("moduleName", "Petstore")).get("authenticatorArgument"));
    }

    @Test
    void theRecordSeparatedStreamWritesItsKeyword() {
        assertEquals(YES, decide(operation(), Map.of("streamRecordSeparated", true)).get("recordSeparators"));
        assertEquals(NO, decide(operation(), Map.of()).get("recordSeparators"));
    }

    @Test
    void thePagedCallsPassTheContentTypeOnlyWhenItIsOpen() {
        assertEquals(", request_content_type: request_content_type",
                decide(withFlags(true, false), Map.of()).get("pagedContentArg"));
        assertEquals("", decide(operation(), Map.of()).get("pagedContentArg"));
        assertEquals(", request_content_type: nil", decide(withFlags(true, false), Map.of()).get("urlPagedDeclParams"));
        assertEquals("", decide(operation(), Map.of()).get("urlPagedDeclParams"));
    }

    @Test
    void theOptionsDocumentationNamesTheParametersOnlyWhenTheOperationAcceptsThem() {
        final Map<String, Object> decorators = new HashMap<>();
        final Map<String, Object> optionsArgument = argument("", List.of("ListPetsOptions"), List.of(), true);
        optionsArgument.put("isOptions", true);
        decorators.put("signatureArgs", List.of(optionsArgument));
        final Map<?, ?> plain = decide(operation(), decorators);
        assertEquals("The per-call timeout, retry count, headers, raw query, raw body, omitted headers,"
                + " request URL and retry decision.",
                ((Map<?, ?>) ((List<?>) Objects.requireNonNull(plain.get("options"))).get(0)).get("optionDoc"));
        decorators.put("hasOptionsParam", true);
        final Map<?, ?> parameters = decide(operation(), decorators);
        assertEquals("The query, header, form and cookie parameters, and the per-call timeout, retry count, headers,"
                + " raw query, raw body, omitted headers, request URL and retry decision.",
                ((Map<?, ?>) ((List<?>) Objects.requireNonNull(parameters.get("options"))).get(0)).get("optionDoc"));
    }

    @Test
    void anOperationDescribesItsCallInOnePrivateMethodThatEveryOtherMethodUses() {
        assertEquals("list_pets_call_description", RubyOperationValues.describeName("list_pets"));
        assertEquals("", RubyOperationValues.describeName(""));
        final Map<String, Object> decorators = new HashMap<>(Map.of("helperName", "list_pets"));
        assertEquals("list_pets_call_description", decide(operation(), decorators).get("describeName"));
        decorators.put("signatureArgsNoServer", List.of(slotArgument("pet_id", "path", false)));
        assertEquals("pet_id, server: server", decide(withFlags(false, true), decorators).get("describeArgs"));
        assertEquals("pet_id", decide(operation(), decorators).get("requestDeclParams"));
        assertEquals("", decide(operation(), decorators).get("requestStreamArg"));
        decorators.put("streamOnly", true);
        assertEquals("pet_id, stream_options = nil", decide(operation(), decorators).get("requestDeclParams"));
        assertEquals(", stream_options", decide(operation(), decorators).get("requestStreamArg"));
        decorators.put("pagination", Map.of("isUrlPaged", true));
        assertEquals("pet_id", decide(withFlags(false, true), decorators).get("describeArgs"));
    }

    @Test
    void anOperationThatNamesSchemesListsThemInOrder() {
        final Map<?, ?> view = decide(operation(), Map.of("hasSecuritySchemes", true,
                "securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b'c"))));
        assertEquals("scheme_authenticator('a', 'b\\'c')", view.get("authenticatorArgument"));
        assertEquals("scheme_authenticator('a', scopes: { 'a' => ['r', 'w'] })", decide(operation(), Map.of(
                "hasSecuritySchemes", true, "securitySchemeOrder", List.of(Map.of("schemeId", "a")), "scopedCalls",
                List.of(Map.of("schemes", List.of(Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w")))))))).get("authenticatorArgument"));
    }

    @Test
    void anOperationThatCombinesSchemesListsItsRequirements() {
        final Map<?, ?> view = decide(operation(), Map.of("hasSecuritySchemes", true, "hasAllOfGroup", true,
                "securityAlternatives", List.of(
                        Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                        Map.of("schemeIds", List.of(Map.of("schemeId", "c"))))));
        assertEquals("requirement_authenticator(['a', 'b'], ['c'])", view.get("authenticatorArgument"));
        assertEquals("requirement_authenticator(['a'], scopes: { 'a' => ['r', 'w'] })", decide(operation(), Map.of(
                "hasSecuritySchemes", true, "hasAllOfGroup", true, "securityAlternatives",
                List.of(Map.of("schemeIds", List.of(Map.of("schemeId", "a")))), "scopedCalls",
                List.of(Map.of("schemes", List.of(Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w")))))))).get("authenticatorArgument"));
    }

    @Test
    void theUrlTemplateIsQuotedForRuby() {
        final CodegenOperation op = operation();
        op.path = "/pets/o'neil";
        final DecidedOperationView decided = new DecidedOperationView(op, name -> null)
                .withLiteralSpelling(RubyModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("/pets/o\\'neil", decided.opUrlTemplate());
        op.path = "/a\tb\"c";
        assertEquals("/a\tb\"c", decided.opUrlTemplate());
    }

    @Test
    void aBodyIsAUnionBodyUnlessTheOperationHasFormFields() {
        final CodegenOperation op = operation();
        assertEquals(List.of("request_body = nil"), decide(op, Map.of()).get("nilBodyLines"));
        op.bodyParam = new CodegenParameter();
        op.bodyParam.required = true;
        assertEquals(List.of(op.bodyParam), decide(op, Map.of()).get("unionBodies"));
        assertEquals(List.of(op.bodyParam), decide(op, Map.of()).get("requiredBodies"));
        op.formParams = new ArrayList<>(List.of(new CodegenParameter()));
        assertEquals(List.of(), decide(op, Map.of()).get("unionBodies"));
    }

    @Test
    void theHasMoreOptionIsPassedOnlyWhenThePaginatorHasOne() {
        assertEquals(List.of(), decide(operation(), Map.of("pagination", Map.of())).get("paginatorHasMoreLines"));
        assertEquals(List.of("has_more: :more.to_proc,"), decide(operation(), Map.of("pagination",
                Map.of("hasHasMore", true, "hasMorePropertyName", "more"))).get("paginatorHasMoreLines"));
    }

    @Test
    void eachPaginationKindOpensItsOwnTemplateBlock() {
        final Map<?, ?> view = decide(operation(), Map.of("pagination", Map.of("isToken", true)));
        assertEquals(YES, view.get("tokenBlocks"));
        assertEquals(NO, view.get("offsetBlocks"));
        assertEquals(YES, view.get("directBlocks"));
        assertEquals(YES, view.get("propertyItemBlocks"));
    }

    @Test
    void serverVariablesCarryTheirSeparators() {
        final Map<String, Object> first = new HashMap<>(Map.of("hasEnumValues", false));
        final Map<String, Object> last = new HashMap<>(Map.of("hasEnumValues", true,
                "enumValues", List.of(new HashMap<>(Map.of()), new HashMap<>(Map.of()))));
        final Map<String, Object> variant = new HashMap<>(Map.of("hasVariables", true,
                "serverVariables", List.of(first, last)));
        VALUES.putVariant(variant);
        assertEquals(YES, variant.get("rubyVariableBlocks"));
        assertEquals(YES, variant.get("rubyUndescribed"));
        assertEquals(", ", first.get("rubyListSeparator"));
        assertEquals(",", first.get("rubyLineSeparator"));
        assertEquals("", last.get("rubyListSeparator"));
        assertEquals(YES, last.get("rubyEnumBlocks"));
    }

    @Test
    void theApiClassIsDocumentedFromItsTag() {
        final Map<String, Object> operations = new HashMap<>(Map.of("tagParent", "Store",
                "tagExternalDocs", Map.of("url", "https://example.com", "description", "More")));
        VALUES.putGroup(operations);
        assertEquals(List.of(), operations.get("rubyTagSummaries"));
        assertEquals(List.of(DOC.line("Store")), operations.get("rubyTagParents"));
        assertEquals(List.of(Map.of("url", "https://example.com", "explanation", DOC.line("More"))),
                operations.get("rubyTagLinks"));
    }

    @Test
    void anOptionsFieldIsDocumentedFromItsRow() {
        final Map<String, Object> row = new HashMap<>(Map.of("description", "one", "deprecated", true));
        VALUES.putOptionRow(row);
        assertEquals(" " + DOC.comment("one") + " (deprecated)", row.get("paramDoc"));
        assertEquals(YES, row.get("rubyDeprecations"));
        assertEquals(List.of(), row.get("rubyExamples"));
    }

    @Test
    void anOptionsRowAppendsItsDescriptionAndDeprecationToTheParamLine() {
        final Map<String, Object> plain = new HashMap<>(Map.of("description", "one"));
        VALUES.putOptionRow(plain);
        assertEquals(" " + DOC.comment("one"), plain.get("paramDoc"));
        final Map<String, Object> deprecated = new HashMap<>(Map.of("deprecated", true));
        VALUES.putOptionRow(deprecated);
        assertEquals(" (deprecated)", deprecated.get("paramDoc"));
        final Map<String, Object> both = new HashMap<>(Map.of("description", "one", "deprecated", true));
        VALUES.putOptionRow(both);
        assertEquals(" " + DOC.comment("one") + " (deprecated)", both.get("paramDoc"));
        final Map<String, Object> none = new HashMap<>();
        VALUES.putOptionRow(none);
        assertEquals("", none.get("paramDoc"));
    }

    @Test
    void aValueIsReadFromItsOptionWithItsEncodingWrapped() {
        assertEquals("", RubyOperationValues.hasMoreClause(Map.of("hasMorePropertyName", "more")));
        assertEquals(" or when the +more+ flag is false",
                RubyOperationValues.hasMoreClause(Map.of("hasHasMore", true, "hasMorePropertyName", "more")));
        assertEquals("options.tag", RubyOperationValues.valueExpression("tag", "M", false, false, false));
        assertEquals("options&.tag", RubyOperationValues.valueExpression("tag", "M", false, false, true));
        assertEquals("::M::ObjectSerializer.validate_uuid(options.tag)",
                RubyOperationValues.valueExpression("tag", "M", false, true, false));
        assertEquals("::M::ObjectSerializer.validate_uuid(options&.tag)",
                RubyOperationValues.valueExpression("tag", "M", false, true, true));
        assertEquals("::M::ObjectSerializer.encode_base64_param(options.tag)",
                RubyOperationValues.valueExpression("tag", "M", true, false, false));
        assertEquals("::M::ObjectSerializer.encode_base64_param(options&.tag)",
                RubyOperationValues.valueExpression("tag", "M", true, false, true));
    }

    @Test
    void aListHeaderIsFrozenAndAScalarIsNot() {
        assertEquals("&.freeze", RubyOperationValues.freezeSuffix(true));
        assertEquals("", RubyOperationValues.freezeSuffix(false));
    }

    @Test
    void aCookieIsWrittenAsAContentCookieOrAStyledValue() {
        final CodegenParameter content = new CodegenParameter();
        content.paramName = "tag";
        final LinkedHashMap<String, CodegenMediaType> media = new LinkedHashMap<>();
        media.put("application/json", new CodegenMediaType(new CodegenProperty(), new LinkedHashMap<>(), new HashMap<>()));
        content.setContent(media);
        assertEquals("::Opigen::Client::ValueSerializer.encode_content_cookie("
                + "::Opigen::Client::ObjectSerializer.serialize(options.tag))",
                parameter(content).get("cookieValue"));

        final CodegenParameter styled = new CodegenParameter();
        styled.style = "form";
        styled.dataType = "String";
        styled.isExplode = true;
        styled.vendorExtensions.put("wireLiteral", "tag");
        assertEquals("::Opigen::Client::ValueSerializer.serialize_styled('tag', options.tag, :cookie, 'string', nil,"
                + " 'form', true).to_s", parameter(styled).get("cookieValue"));
    }

    @Test
    void aParameterWithoutADecidedViewReadsItsOptionPlainly() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = "tag";
        final Map<String, Object> view = VALUES.parameter(parameter, "M");
        assertEquals("options.tag", view.get("valueExpression"));
        assertEquals("", view.get("cookieValue"));
    }

    private static Map<String, Object> parameter(final CodegenParameter parameter) {
        parameter.paramName = "tag";
        parameter.vendorExtensions.put("wireLiteral", "tag");
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "tag", false));
        return VALUES.parameter(parameter, "Opigen::Client");
    }

    @Test
    void aJoinedCollectionNamesItsFormatAsASymbolAndAnUnjoinedOneNil() {
        final CodegenParameter joined = new CodegenParameter();
        joined.isQueryParam = true;
        joined.collectionFormat = "csv";
        assertEquals(":csv", parameter(joined).get("collectionFormatLiteral"));
        assertEquals("nil", parameter(new CodegenParameter()).get("collectionFormatLiteral"));
    }

    @Test
    void aUuidValueIsWrapped() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isQueryParam = true;
        parameter.isUuid = true;
        assertEquals("::Opigen::Client::ObjectSerializer.validate_uuid(options.tag)",
                parameter(parameter).get("valueExpression"));
    }

    @Test
    void aBytePathValueIsBase64() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isPathParam = true;
        parameter.isByteArray = true;
        assertEquals("::Opigen::Client::ObjectSerializer.encode_base64_param(options.tag)",
                parameter(parameter).get("valueExpression"));
        assertEquals("{tag}", parameter(parameter).get("placeholder"));
    }

    @Test
    void aPathValueIsWrappedFromTheBareParameterNotTheOptions() {
        final CodegenParameter bytes = new CodegenParameter();
        bytes.isPathParam = true;
        bytes.isByteArray = true;
        assertEquals("::Opigen::Client::ValueSerializer.serialize_styled('tag', "
                + "::Opigen::Client::ObjectSerializer.encode_base64_param(tag), :path, 'string', nil, '', false).to_s",
                parameter(bytes).get("pathExpression"));

        final CodegenParameter uuid = new CodegenParameter();
        uuid.isPathParam = true;
        uuid.isUuid = true;
        assertEquals("::Opigen::Client::ValueSerializer.serialize_styled('tag', "
                + "::Opigen::Client::ObjectSerializer.validate_uuid(tag), :path, 'uuid', nil, '', false).to_s",
                parameter(uuid).get("pathExpression"));

        final CodegenParameter plain = new CodegenParameter();
        plain.isPathParam = true;
        assertEquals("::Opigen::Client::ValueSerializer.serialize_styled('tag', tag, :path, 'string', nil, '', "
                + "false).to_s", parameter(plain).get("pathExpression"));
    }

    @Test
    void aStyledPathValueKeepsItsStyleAndItsReservedCharactersWhenTheSpecAllowsThem() {
        final CodegenParameter reserved = new CodegenParameter();
        reserved.isPathParam = true;
        reserved.style = "label";
        reserved.isInteger = true;
        reserved.isExplode = true;
        reserved.paramName = "tag";
        reserved.vendorExtensions.put("wireLiteral", "tag");
        reserved.vendorExtensions.put("allowReserved", true);
        reserved.vendorExtensions.put("decided", DecidedParameter.of(reserved, "String", "tag", true));
        assertEquals("::Opigen::Client::ValueSerializer.allow_reserved_in_path("
                + "::Opigen::Client::ValueSerializer.serialize_styled('tag', tag, :path, 'integer', nil, 'label', "
                + "true).to_s)", VALUES.parameter(reserved, "Opigen::Client").get("pathExpression"));
    }

    @Test
    void aContentPathValueIsSerializedAndPercentEncoded() {
        final CodegenParameter content = new CodegenParameter();
        content.isPathParam = true;
        final LinkedHashMap<String, CodegenMediaType> media = new LinkedHashMap<>();
        media.put("application/json", new CodegenMediaType(new CodegenProperty(), new LinkedHashMap<>(), new HashMap<>()));
        content.setContent(media);
        assertEquals("::Opigen::Client::ValueSerializer.encode_path_segment("
                + "::Opigen::Client::ObjectSerializer.serialize(tag))", parameter(content).get("pathExpression"));
    }

    @Test
    void aRequiredParameterIsCheckedAndAStringAlsoForEmptiness() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.required = true;
        assertEquals(YES, parameter(parameter).get("requiredBlocks"));
        assertEquals(NO, parameter(parameter).get("requiredStringBlocks"));
        parameter.isString = true;
        assertEquals(YES, parameter(parameter).get("requiredStringBlocks"));
    }

    @Test
    void aRequiredFormFieldReadsItsOptionsSafely() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isFormParam = true;
        parameter.required = true;
        assertEquals("options&.tag", parameter(parameter).get("valueExpression"));
        assertEquals(YES, parameter(parameter).get("requiredPlainForms"));
        assertEquals(parameter(parameter).get("valueExpression"), parameter(parameter).get("formValueExpression"));
    }

    @Test
    void aDeprecatedParameterNotesItsDeprecationOnTheDocLine() {
        final CodegenParameter deprecated = new CodegenParameter();
        deprecated.isDeprecated = true;
        assertEquals(" (optional) (deprecated)", parameter(deprecated).get("deprecatedNote"));
        assertEquals(" (optional)", parameter(new CodegenParameter()).get("deprecatedNote"));
    }

    @Test
    void aFormFieldThatIsNotAPartIsItsValueAndAReservedOneIsWrapped() {
        assertEquals(parameter(new CodegenParameter()).get("valueExpression"),
                parameter(new CodegenParameter()).get("formValueExpression"));
        final CodegenParameter reserved = new CodegenParameter();
        reserved.isFormParam = true;
        reserved.vendorExtensions.put("allowReserved", true);
        final String expression = String.valueOf(parameter(reserved).get("formValueExpression"));
        assertEquals("::Opigen::Client::ValueSerializer.maybe_allow_reserved("
                + parameter(reserved).get("valueExpression") + ", true)", expression);
    }

    @Test
    void anUntypedPartWritesItsDeclaredContentTypeOrNil() {
        assertEquals("::Opigen::Client::ValueSerializer.encoded_part(options.tag, 'image/png', [], nil)",
                parameter(partParameter("image/png")).get("formValueExpression"));
        assertEquals("::Opigen::Client::ValueSerializer.encoded_part(options.tag, nil, [], nil)",
                parameter(partParameter(null)).get("formValueExpression"));
    }

    @Test
    void aTypedPartChoosesItsContentTypeFromTheOptions() {
        final CodegenParameter typed = partParameter("image/png");
        final CodegenParameter option = new CodegenParameter();
        option.paramName = "kind";
        option.vendorExtensions.put("decided", DecidedParameter.of(option, "String", "kind", false));
        typed.vendorExtensions.put("partTypeOption", option);
        final String expression = String.valueOf(parameter(typed).get("formValueExpression"));
        assertTrue(expression.contains("::Opigen::Client::ValueSerializer.part_content_type('image', options&."),
                expression);
        assertTrue(!expression.contains("'image/png'"), expression);
    }

    @Test
    void aPartWithHeadersListsThem() {
        final CodegenParameter part = partParameter("image/png");
        part.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1"),
                Map.of("name", "X-B", "value", "2")));
        assertEquals("::Opigen::Client::ValueSerializer.encoded_part(options.tag, 'image/png', "
                + "[['X-A', '1'], ['X-B', '2']], nil)", parameter(part).get("formValueExpression"));
    }

    private static CodegenParameter partParameter(@Nullable final String contentType) {
        final CodegenParameter part = new CodegenParameter();
        part.isFormParam = true;
        part.baseName = "image";
        part.vendorExtensions.put("partEncoded", true);
        part.vendorExtensions.put("partHeaders", List.of());
        if (contentType != null) {
            part.vendorExtensions.put("partContentType", contentType);
        }
        return part;
    }

    @Test
    void anOrderedBodyHasItsRubyTableAndNoSingleBodyLine() {
        final CodegenOperation op = operation();
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("contentType", "image/png", "headers", List.of()));
        op.bodyParam = body;

        final Map<?, ?> view = decide(op, Map.of());

        assertEquals(List.of(), view.get("unionBodies"));
        final List<?> table = (List<?>) Objects.requireNonNull(view.get("orderedTable"));
        final Map<?, ?> row = (Map<?, ?>) table.get(0);
        assertEquals("parts", row.get("argName"));
        assertEquals("", row.get("prefixText"));
        assertEquals("ValueSerializer.part_encoding('image/png', [])", row.get("itemText"));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        String expression = RubyOperationValues.nestedExpression(java.util.Map.of("named", named));
        org.junit.jupiter.api.Assertions.assertTrue(
                expression.startsWith("ValueSerializer.nested_encoding({'b' => "), expression);
        org.junit.jupiter.api.Assertions.assertEquals("nil", RubyOperationValues.nestedExpression(null));
    }
}
