package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

class ElixirOperationBlocksTest {

    private final CodegenOperation op = new CodegenOperation();
    private final Map<String, Object> decided = new HashMap<>();
    private final Map<String, Object> properties = new HashMap<>();

    private ElixirOperationBlocks blocks() {
        return blocks("options", false);
    }

    private ElixirOperationBlocks blocks(@javax.annotation.Nullable String optionsName, boolean required) {
        return new ElixirOperationBlocks(op, new DecidedOperationView(op, decided::get), "Sdk",
                properties, text -> "<" + text + ">", optionsName, required, true);
    }

    private void decorate(Map<String, Object> decorators) {
        op.vendorExtensions.put("op", decorators);
    }

    @Test
    void anOperationIsEitherCalledOrStreamed() {
        assertThat(blocks().when().getOrDefault("opStreamOnly", List.of())).isEmpty();
        assertThat(blocks().when().getOrDefault("opStreamOnly", List.of())).isEmpty();
        decided.put("streamOnly", true);
        assertThat(blocks().when().getOrDefault("opStreamOnly", List.of())).containsExactly(true);
        assertThat(blocks().when().getOrDefault("opStreamOnly", List.of())).containsExactly(true);
    }

    @Test
    void theFunctionsThatRaiseAreNamedWithABang() {
        op.operationId = "list_pets";
        decorate(Map.of("streamMethodName", "list_pets_stream"));
        assertThat(blocks().bangName()).isEqualTo("list_pets!");
        assertThat(blocks().streamBangName()).isEqualTo("list_pets_stream!");
    }

    @Test
    void notesAreABlockOnlyWhenWritten() {
        assertThat(blocks().notes()).isEmpty();
        op.notes = "careful";
        assertThat(blocks().notes()).containsExactly("careful");
    }

    @Test
    void aDeprecatedOperationSaysSo() {
        assertThat(blocks().when().getOrDefault("opDeprecated", List.of())).isEmpty();
        op.isDeprecated = true;
        assertThat(blocks().when().getOrDefault("opDeprecated", List.of())).containsExactly(true);
    }

    @Test
    void aBufferedCallIsEveryOperationThatIsNotAStream() {
        assertThat(blocks().bufferedCall()).isTrue();
        decided.put("streamOnly", true);
        assertThat(blocks().bufferedCall()).isFalse();
    }

    @Test
    void aDeprecatedOperationPrintsItsDocumentationAndAttributeLines() {
        assertThat(blocks().deprecatedDocLines()).isEmpty();
        assertThat(blocks().deprecatedAttributeLines()).isEmpty();
        op.isDeprecated = true;
        assertThat(blocks().deprecatedDocLines()).containsExactly("**Deprecated**: This operation is deprecated.");
        assertThat(blocks().deprecatedAttributeLines())
                .containsExactly("@deprecated \"This operation is deprecated.\"");
    }

    @Test
    void aScopedOperationPrintsItsScopeNote() {
        decorate(Map.of("scopesNote", "Requires `read`."));
        assertThat(blocks().scopeSummaryLines()).isEmpty();
        decided.put("hasScopeSummary", true);
        assertThat(blocks().scopeSummaryLines()).containsExactly("Requires `read`.");
    }

    @Test
    void theBlankLinesAfterExamplesAndExtensionsAreWrittenOnlyWithThem() {
        assertThat(blocks().examplesSpacer()).isEmpty();
        assertThat(blocks().extensionsSpacer()).isEmpty();
        decided.put("hasOperationExamples", true);
        decided.put("hasExposedExtensions", true);
        assertThat(blocks().examplesSpacer()).containsExactly(true);
        assertThat(blocks().extensionsSpacer()).containsExactly(true);
    }

    @Test
    void aBodilessOperationStartsItsRequestBodyWithNilAndAFormWithAnEmptyList() {
        assertThat(blocks().emptyRequestBodies()).containsExactly("nil");
        op.formParams = List.of(new CodegenParameter());
        assertThat(blocks().emptyRequestBodies()).containsExactly("[]");
        op.bodyParam = new CodegenParameter();
        op.formParams = List.of();
        assertThat(blocks().emptyRequestBodies()).isEmpty();
    }

    @Test
    void theFunctionsBesideAnOperationTakeTheirNamesFromItsDecisions() {
        op.operationId = "list_pets";
        decorate(Map.of("helperName", "list_pets_stream", "asRequestName", "list_pets_stream_as_request",
                "streamingResponseName", "list_pets_with_streaming_response"));
        assertThat(blocks().callParamsName()).isEqualTo("list_pets_stream_call_params");
        assertThat(blocks().asRequestBangName()).isEqualTo("list_pets_stream_as_request!");
        assertThat(blocks().streamingResponseBangName()).isEqualTo("list_pets_with_streaming_response!");
    }

    @Test
    void theRequestOfAStreamIsBuiltWithTheSettingsOfItsFirstRequest() {
        assertThat(blocks().asRequestOptions()).isEqualTo("opts");
        decided.put("streamsJsonLines", true);
        assertThat(blocks().asRequestOptions()).isEqualTo("Sdk.JsonLinesStream.first_request_options("
                + "Keyword.validate!(opts, [" + blocks().streamValidateKeys() + "]))");
        decided.put("streamsJsonLines", false);
        decided.put("streamsSse", true);
        assertThat(blocks().asRequestOptions()).isEqualTo("Sdk.SseStream.first_request_options("
                + "Keyword.validate!(opts, [" + blocks().streamValidateKeys() + "]))");
    }

    @Test
    void anUnreadResponseIsOfferedOnlyWhenTheOperationDecodesABody() {
        assertThat(blocks().when().getOrDefault("opHasStreamingResponse", List.of())).isEmpty();
        decided.put("hasStreamingResponse", true);
        assertThat(blocks().when().getOrDefault("opHasStreamingResponse", List.of())).containsExactly(true);
    }

    @Test
    @SuppressWarnings("deprecation")
    void aStreamOpensWithItsPrivateFunctionHead() {
        op.operationId = "list_pets";
        op.vendorExtensions.put("elixirText", Map.of("argNames", ", id"));
        assertThat(blocks().streamOpenName()).isEqualTo("list_pets_open");
        assertThat(blocks().streamOpenHeads()).isEmpty();
        decided.put("streamOnly", true);
        assertThat(blocks().streamOpenHeads())
                .containsExactly("defp list_pets_open(%__MODULE__{} = api, id, opts) do");
    }

    @Test
    void aCallWithoutAResultReturnsItsDecodedDataInAPlainClause() {
        assertThat(blocks().plainResultClauses()).containsExactly("{:ok, result} -> {:ok, result.data}");
        op.returnType = "Pet";
        assertThat(blocks().plainResultClauses()).isEmpty();
    }

    @Test
    void aCallWithoutMediaRangesChecksItsDeclaredContentType() {
        assertThat(blocks().plainContentTypeChecks())
                .containsExactly("if selected in declared_content_types do");
        decided.put("hasMediaRangeConsumes", true);
        assertThat(blocks().plainContentTypeChecks()).isEmpty();
    }

    @Test
    void theOptionsDocumentationFollowsTheSignature() {
        assertThat(blocks().optionsDocs()).isTrue();
        assertThat(blocks(null, false).optionsDocs()).isFalse();
        assertThat(blocks().optionalParameterNotes()).isTrue();
    }

    @Test
    void aPagesFunctionDefaultsOptionsThatMayBeLeftOut() {
        decorate(Map.of("optionsClassName", "GetOptions"));
        assertThat(blocks(null, false).pageOptions()).isEmpty();
        assertThat(blocks("options", false).pageOptions())
                .containsExactly(Map.of("name", "options", "exDefaults", List.of("Sdk.Api.Options.GetOptions")));
        assertThat(blocks("options", true).pageOptions())
                .containsExactly(Map.of("name", "options", "exDefaults", List.of()));
    }

    @Test
    void theRequestContentTypeIsChosenOnlyAmongSeveral() {
        decorate(Map.of("effectiveConsumes", "application/json"));
        assertThat(blocks().contentTypeChoices()).isEmpty();
        assertThat(blocks().fixedContentTypes()).containsExactly("application/json");
        assertThat(blocks().contentTypeVariable()).isEmpty();
        op.consumes = List.of(Map.of("mediaType", "application/json"), Map.of("mediaType", "text/plain"));
        decided.put("hasMultipleConsumes", true);
        assertThat(blocks().contentTypeChoices()).containsExactly(Map.of(
                "defaultType", "application/json",
                "exDeclared", List.of(
                        Map.of("mediaType", "application/json", "raw", "application/json", "sep", ", "),
                        Map.of("mediaType", "text/plain", "raw", "text/plain", "sep", ""))));
        assertThat(blocks().fixedContentTypes()).isEmpty();
        assertThat(blocks().contentTypeVariable()).isEqualTo("content_type");
        assertThat(blocks().when().getOrDefault("opHasMultipleConsumes", List.of())).containsExactly(true);
        assertThat(blocks().when().getOrDefault("opHasMultipleConsumes", List.of())).containsExactly(true);
    }

    @Test
    void mediaRangesReplaceTheExactCheck() {
        assertThat(blocks().when().getOrDefault("opHasMediaRangeConsumes", List.of())).isEmpty();
        assertThat(blocks().mediaRanges()).isEmpty();
        decided.put("hasMediaRangeConsumes", true);
        decided.put("mediaRangePrefixes", List.of(Map.of("prefix", "image/")));
        assertThat(blocks().when().getOrDefault("opHasMediaRangeConsumes", List.of())).containsExactly(true);
        assertThat(blocks().mediaRanges())
                .containsExactly(Map.of("exPrefixes", List.of(Map.of("prefix", "image/", "sep", ""))));
    }

    @Test
    void anExampleKnowsWhetherAnotherFollows() {
        decided.put("operationExamples", List.of(Map.of("hasDescription", true), Map.of("hasDescription", false)));
        final List<Map<String, Object>> rows = blocks().operationExamples();
        assertThat(rows.get(0)).containsEntry("exBreaks", List.of(true));
        assertThat(rows.get(1)).containsEntry("exBreaks", List.of());
    }

    @Test
    void anErrorIsNamedAfterItsSchemaOrItsStatus() {
        decided.put("errorResponses", List.of(
                Map.of("status", "400", "hasSchema", true, "schemaClassName", "Bad", "schemaName", "Problem"),
                Map.of("status", "404", "hasSchema", false, "statusClassName", "NotFoundException")));
        assertThat(blocks().errorResponses()).containsExactly(
                Map.of("status", "400", "className", "Bad", "schemaNote",
                        ", whose `typed_error_body/1` is a `Sdk.Models.Problem`"),
                Map.of("status", "404", "className", "NotFoundException", "schemaNote", ""));
    }

    @Test
    void theHasMoreClauseNamesTheFlagOnlyWhenThePagingHasOne() {
        decorate(Map.of("pagination", Map.of("hasMorePropertyName", "more")));
        assertThat(blocks().hasMoreClause()).isEmpty();
        decided.put("pagination", Map.of("hasHasMore", true));
        assertThat(blocks().hasMoreClause()).isEqualTo("or when its `more` is false");
    }

    @Test
    void theErrorModulesAreTheResponsesWithASchema() {
        assertThat(blocks().when().getOrDefault("opHasErrorSchemaResponses", List.of())).isEmpty();
        assertThat(blocks().errorModules()).isEmpty();
        decided.put("hasErrorSchemaResponses", true);
        decided.put("errorSchemaResponses", List.of(Map.of("status", "400", "schemaClassName", "Bad", "isLast", true)));
        assertThat(blocks().when().getOrDefault("opHasErrorSchemaResponses", List.of())).containsExactly(true);
        assertThat(blocks().errorModules()).containsExactly(Map.of(
                "exRows", List.of(Map.of("status", "400", "schemaClassName", "Bad", "sep", ""))));
    }

    @Test
    void externalDocumentationIsWrittenAsOneLine() {
        assertThat(blocks().externalDocs()).isEmpty();
        op.externalDocs = new io.swagger.v3.oas.models.ExternalDocumentation().description("more").url("u");
        assertThat(blocks().externalDocs()).containsExactly(Map.of("linkText", "<more>", "url", "u"));
    }

    @Test
    void anOperationThatReturnsGuardsAgainstAnEmptyBody() {
        assertThat(blocks().when().getOrDefault("opReturns", List.of())).isEmpty();
        assertThat(blocks().when().getOrDefault("opReturns", List.of())).isEmpty();
        assertThat(blocks().returnSpec()).isEqualTo("nil");
        op.returnType = "Pet";
        decided.put("returnType", "Pet");
        assertThat(blocks().when().getOrDefault("opReturns", List.of())).containsExactly(true);
        assertThat(blocks().when().getOrDefault("opReturns", List.of())).containsExactly(true);
        assertThat(blocks().returnDoc()).isEqualTo("Pet");
    }

    @Test
    void theReturnDescriptorIsNilOneTypeOrOnePerStatus() {
        assertThat(blocks().noReturns()).isTrue();
        op.returnType = "Pet";
        assertThat(blocks().noReturns()).isFalse();
        assertThat(blocks().singleReturns()).isEqualTo("Pet");
        decided.put("hasMultiple2xx", true);
        decided.put("successResponses", List.of(Map.of("statusCode", "200", "returnType", "Pet", "isLast", true)));
        assertThat(blocks().singleReturns()).isNull();
        assertThat(blocks().multipleReturns()).containsExactly(Map.of("type", "Pet",
                "responses", List.of(Map.of("code", "200", "type", "Pet"))));
        decorate(Map.of("streamsAny", true));
        assertThat(blocks().noReturns()).isTrue();
        assertThat(blocks().multipleReturns()).isEmpty();
        assertThat(blocks().binaryStreams()).isTrue();
    }

    @Test
    void theCredentialIsChosenByTheOperationsSecurity() {
        assertThat(blocks().clientAuths()).isTrue();
        assertThat(blocks().when().getOrDefault("opHasSecuritySchemes", List.of())).isEmpty();
        decided.put("securityNone", true);
        assertThat(blocks().noAuths()).isTrue();
        assertThat(blocks().clientAuths()).isFalse();
        decided.put("hasSecuritySchemes", true);
        decided.put("securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")));
        assertThat(blocks().noAuths()).isFalse();
        assertThat(blocks().authenticatorCall()).isEqualTo("scheme_auth(api, [\"a\", \"b\"])");
        decided.put("scopedCalls", List.of(Map.of("schemes", List.of(Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w")))))));
        assertThat(blocks().authenticatorCall())
                .isEqualTo("scheme_auth(api, [\"a\", \"b\"], %{ \"a\" => [\"r\", \"w\"] })");
        decided.put("hasAllOfGroup", true);
        decided.put("securityAlternatives", List.of(Map.of("schemeIds", List.of(Map.of("schemeId", "a"))),
                Map.of("schemeIds", List.of(Map.of("schemeId", "b"), Map.of("schemeId", "c")))));
        assertThat(blocks().authenticatorCall())
                .isEqualTo("requirement_auth(api, [[\"a\"], [\"b\", \"c\"]], %{ \"a\" => [\"r\", \"w\"] })");
        decided.remove("scopedCalls");
        assertThat(blocks().authenticatorCall()).isEqualTo("requirement_auth(api, [[\"a\"], [\"b\", \"c\"]])");
    }

    private static CodegenParameter parameter(String name, boolean required) {
        final CodegenParameter param = new CodegenParameter();
        param.paramName = name;
        param.required = required;
        param.dataType = "String.t()";
        return param;
    }

    @Test
    void onlyRequiredParametersAreGuardedInTheOrderTheyAreSent() {
        final CodegenParameter path = parameter("id", true);
        path.isPathParam = true;
        path.isString = true;
        final CodegenParameter body = parameter("pet", true);
        body.isBodyParam = true;
        final CodegenParameter query = parameter("q", true);
        query.isQueryParam = true;
        op.pathParams = List.of(path);
        op.bodyParam = body;
        op.queryParams = List.of(query);
        op.headerParams = List.of(parameter("h", false));
        for (final CodegenParameter param : List.of(path, body, query)) {
            param.vendorExtensions.put("missingMessage", "no " + param.paramName);
        }
        final List<ElixirOperationBlocks.Guard> guards = blocks().guards();
        assertThat(guards).extracting(ElixirOperationBlocks.Guard::missingMessage)
                .containsExactly("no id", "no pet", "no q");
        assertThat(guards.get(0).condition()).isEqualTo("is_nil(id) or id == \"\"");
        assertThat(guards.get(1).condition()).isEqualTo("is_nil(pet)");
        assertThat(guards.get(2).condition()).isEqualTo("is_nil(options) or is_nil(options.q) or options.q == \"\"");
        assertThat(guards.get(2).when().getOrDefault("exQueryComments", java.util.List.of())).containsExactly(true);
    }

    @Test
    void aRequiredNullableQueryParameterMayHoldNil() {
        final CodegenParameter query = parameter("q", true);
        query.isQueryParam = true;
        query.isNullable = true;
        query.vendorExtensions.put("decided", DecidedParameter.of(query, "String.t()", "Q", false));
        op.queryParams = List.of(query);
        assertThat(blocks().guards().get(0).exValueChecks())
                .isEqualTo(((DecidedParameter) query.vendorExtensions.get("decided")).queryRequiredNullable()
                        ? List.of() : List.of(true));
    }

    @Test
    void theBodyStatementFollowsTheKindOfBody() {
        assertThat(blocks().noBodies()).isTrue();
        assertThat(blocks().singleUseBody()).isEqualTo("false");
        final CodegenParameter body = parameter("pet", true);
        op.bodyParam = body;
        assertThat(blocks().plainBodies()).containsExactly(body);
        assertThat(blocks().singleUseBody()).isEqualTo("Sdk.BodySource.single_use?(pet)");
        assertThat(blocks().hasBody()).isEqualTo("true");
        assertThat(blocks().bodyParameters()).containsExactly(body);
        body.isModel = true;
        assertThat(blocks().modelBodies()).containsExactly(body);
        assertThat(blocks().plainBodies()).isEmpty();
        body.isBinary = true;
        assertThat(blocks().binaryBodies()).containsExactly(body);
        assertThat(blocks().modelBodies()).isEmpty();
    }

    @Test
    void producedMediaTypesAreSeparated() {
        op.produces = List.of(Map.of("mediaType", "a/b"), Map.of("mediaType", "c/d"));
        assertThat(blocks().produces()).containsExactly(
                Map.of("mediaType", "a/b", "sep", ", "), Map.of("mediaType", "c/d", "sep", ""));
    }

    @Test
    void pagingPropertiesAreReadFromTheDecorators() {
        decorate(Map.of("pagination", Map.of("hasMorePropertyName", "more", "itemsPropertyName", "data")));
        assertThat(blocks().when().getOrDefault("pagingHasHasMore", List.of())).isEmpty();
        assertThat(blocks().hasMoreProperties()).isNull();
        assertThat(blocks().itemsProperties()).isEqualTo("data");
        assertThat(blocks().when().getOrDefault("pagingItemsFromBody", List.of())).isEmpty();
    }

    @Test
    void aStreamDecodesItsItemsOnlyWhenTheyAreTyped() {
        decorate(Map.of("streamItem", "Pet"));
        assertThat(blocks().when().getOrDefault("opStreamTyped", List.of())).isEmpty();
        assertThat(blocks().typedItems()).isEmpty();
        decided.put("streamTyped", true);
        assertThat(blocks().typedItems()).containsExactly("Pet");
        assertThat(blocks().when().getOrDefault("opStreamTyped", List.of())).containsExactly(true);
    }

    @Test
    void theSseTerminatorComesFromTheGeneratorOptions() {
        assertThat(blocks().noTerminator()).isTrue();
        assertThat(blocks().terminators()).isEmpty();
        properties.put("hasSseTerminator", true);
        properties.put("sseTerminator", "[DONE]");
        assertThat(blocks().terminators()).containsExactly("[DONE]");
        assertThat(blocks().noTerminator()).isFalse();
    }

    @Test
    void theHelpersChooseTheirFunctionsOrNil() {
        assertThat(blocks().hasMoreFunction()).isEqualTo("nil");
        decorate(Map.of("pagination", Map.of("hasMorePropertyName", "more")));
        decided.put("pagination", Map.of("hasHasMore", true));
        assertThat(blocks().hasMoreFunction()).isEqualTo("fn page -> page.more end");
        assertThat(blocks().terminator()).isEqualTo("nil");
        assertThat(blocks().typedDataDecoder()).isEqualTo("nil");
        decorate(Map.of("streamItem", "Pet"));
        decided.put("streamTyped", true);
        assertThat(blocks().typedLineDecoder()).isEqualTo("fn line -> Sdk.ObjectSerializer.deserialize(line, \"Pet\") end");
        properties.put("hasSseTerminator", true);
        properties.put("sseTerminator", "[DONE]");
        assertThat(blocks().terminator()).isEqualTo("\"[DONE]\"");
    }

    @Test
    void anOrderedBodyIsItsOwnBlockAndNotAPlainBody() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("contentType", "image/png", "headers", List.of(Map.of("name", "X-A", "value", "b"))));
        op.bodyParam = body;

        assertThat(blocks().plainBodies()).isEmpty();
        assertThat(blocks().orderedBodies()).containsExactly(
                "parts, [], {\"image/png\", [{\"X-A\", \"b\"}]}");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsMap() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertEquals(
                "%{named: %{\"b\" => {\"text/plain\", []}}, prefix: [], item: nil}",
                ElixirOperationBlocks.nestedExpression(java.util.Map.of("named", named)));
        org.junit.jupiter.api.Assertions.assertEquals("nil", ElixirOperationBlocks.nestedExpression(null));
    }

    @Test
    void aStreamValidatesOnlyTheOptionsItTakes() {
        final String base = ":timeout, :headers, :omit_headers, :max_retries, :raw_query, :raw_body, :request_url, "
                + ":cancellation_token, :idle_timeout, :max_event_bytes";
        assertThat(blocks().streamValidateKeys()).isEqualTo(base);
        decided.put("streamsSse", true);
        op.servers = List.of(new CodegenServer());
        decided.put("hasMultipleConsumes", true);
        assertThat(blocks().streamValidateKeys()).isEqualTo(base
                + ", :max_reconnects, :reconnect_delay, :last_event_id, :server, :content_type");
    }

    @Test
    void theStreamOptionsDocumentationNamesTheSameOptions() {
        assertThat(blocks().streamOptionsDoc()).isEqualTo("`:idle_timeout`, `:max_event_bytes`.");
        decided.put("streamsSse", true);
        op.servers = List.of(new CodegenServer());
        decided.put("hasMultipleConsumes", true);
        assertThat(blocks().streamOptionsDoc()).isEqualTo("`:idle_timeout`, `:max_reconnects`, `:reconnect_delay`, "
                + "`:last_event_id`, `:max_event_bytes`. Supports `:server` (per-call server override). "
                + "Supports `:content_type`.");
    }

    @Test
    void theSingleUseBodyIsTestedOnlyWhenThereIsABody() {
        assertThat(blocks().singleUseBody()).isEqualTo("false");
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "body";
        op.bodyParam = body;
        assertThat(blocks().singleUseBody()).isEqualTo("Sdk.BodySource.single_use?(body)");
    }

    @Test
    void theRecordSeparatorOfAJsonLinesStreamIsPrintedOnlyWhenItReadsRecords() {
        assertThat(blocks().when().getOrDefault("opStreamRecordSeparated", List.of())).isEmpty();
        decided.put("streamRecordSeparated", true);
        assertThat(blocks().when().getOrDefault("opStreamRecordSeparated", List.of())).containsExactly(true);
    }

    @Test
    void aCallValidatesTheKeysOnlyItTakes() {
        final String base = ":timeout, :headers, :omit_headers, :max_retries, :raw_query, :raw_body, :request_url, "
                + ":cancellation_token";
        assertThat(blocks().validateKeys()).isEqualTo(base);
        decorate(Map.of("streamsAny", true));
        op.servers = List.of(new CodegenServer());
        decided.put("hasMultipleConsumes", true);
        assertThat(blocks().validateKeys()).isEqualTo(base + ", :idle_timeout, :server, :content_type");
    }

    @Test
    void aTypedDecoderNamesTheModuleAsItIs() {
        decorate(Map.of("streamItem", "Pet"));
        decided.put("streamTyped", true);
        final ElixirOperationBlocks special = new ElixirOperationBlocks(op, new DecidedOperationView(op, decided::get),
                "A&B", properties, text -> "<" + text + ">", "options", false, true);
        assertThat(special.typedDataDecoder())
                .isEqualTo("fn data -> A&B.ObjectSerializer.deserialize(data, \"Pet\") end");
    }

    @Test
    void theOptionalParametersAreNamedOnlyWhenTheOperationHasThem() {
        assertThat(blocks().optionalParamsDoc()).isEqualTo(", the optional parameters (query, header, form, cookie)");
        final ElixirOperationBlocks none = new ElixirOperationBlocks(op, new DecidedOperationView(op, decided::get),
                "Sdk", properties, text -> "<" + text + ">", "options", false, false);
        assertThat(none.optionalParamsDoc()).isEmpty();
    }

    @Test
    void theOptsDocumentationNamesTheServerAndTheContentTypesWhenTheyAreSet() {
        assertThat(blocks().optsDoc()).isEmpty();
        op.servers = List.of(new CodegenServer());
        assertThat(blocks().optsDoc()).isEqualTo(" Supports `:server` (per-call server override).");
        decorate(Map.of("effectiveConsumes", "application/json"));
        op.consumes = List.of(Map.of("mediaType", "application/json"), Map.of("mediaType", "text/plain"));
        decided.put("hasMultipleConsumes", true);
        assertThat(blocks().optsDoc()).isEqualTo(" Supports `:server` (per-call server override). Supports "
                + "`:content_type` (select the request content-type among the declared types `application/json`, "
                + "`text/plain`; defaults to `application/json`).");
    }

    @Test
    void theResponseSpecIsNilOneTypeOrOneTuplePerStatus() {
        assertThat(blocks().responseSpec()).isEqualTo("nil");
        op.returnType = "Pet";
        assertThat(blocks().responseSpec()).isEqualTo("\"Pet\"");
        decided.put("hasMultiple2xx", true);
        decided.put("successResponses", List.of(
                Map.of("statusCode", "200", "returnType", "Pet", "isLast", false),
                Map.of("statusCode", "201", "returnType", "Pet2", "isLast", true)));
        assertThat(blocks().responseSpec()).isEqualTo("{\"Pet\", [{\"200\", \"Pet\"}, {\"201\", \"Pet2\"}]}");
    }

    @Test
    void theErrorMapIsEmptyOnlyWhenNoStatusHasASchema() {
        assertThat(blocks().emptyErrorMaps()).containsExactly("%{}");
        decided.put("hasErrorSchemaResponses", true);
        decided.put("errorSchemaResponses", List.of(
                Map.of("status", "400", "schemaClassName", "Bad", "isLast", false),
                Map.of("status", "500", "schemaClassName", "Boom", "isLast", true)));
        assertThat(blocks().emptyErrorMaps()).isEmpty();
        assertThat(blocks().errorModules()).containsExactly(Map.of("exRows", List.of(
                Map.of("status", "400", "schemaClassName", "Bad", "sep", ","),
                Map.of("status", "500", "schemaClassName", "Boom", "sep", ""))));
    }

    @Test
    void thePagingItemsFunctionReadsTheBodyOrAProperty() {
        assertThat(blocks().pagingItemsFunction()).isEmpty();
        decorate(Map.of("pagination", Map.of("hasMorePropertyName", "more", "itemsPropertyName", "data")));
        assertThat(blocks().pagingItemsFunction()).isEqualTo("fn page -> page.data end");
        decided.put("pagination", Map.of("itemsFromBody", true));
        assertThat(blocks().pagingItemsFunction()).isEqualTo("fn page -> page end");
    }

    @Test
    void theStreamResultNamesTheFeedOrTheLinesOnlyForAStream() {
        assertThat(blocks().streamResultDoc()).isEmpty();
        decided.put("streamsSse", true);
        assertThat(blocks().streamResultDoc()).isEqualTo("a server-sent events feed: the result is an `Enumerable` "
                + "of `Sdk.ServerSentEvent` structs");
        decided.remove("streamsSse");
        decided.put("streamsJsonLines", true);
        assertThat(blocks().streamResultDoc()).isEqualTo("JSON Lines: the result is an `Enumerable` of the decoded "
                + "items, one per line");
    }
}
