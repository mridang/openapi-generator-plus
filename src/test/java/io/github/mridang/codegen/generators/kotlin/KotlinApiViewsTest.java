package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

class KotlinApiViewsTest {

    private final KotlinApiViews views =
            new KotlinApiViews(text -> "c:" + text, text -> "l:" + text, text -> "s:" + text);

    private Map<String, Object> view(Map<String, Object> decorators, Consumer<CodegenOperation> arrange, String end) {
        final CodegenOperation op = new CodegenOperation();
        op.path = "/things";
        op.operationId = "find";
        arrange.accept(op);
        op.vendorExtensions.put("op", decorators);
        return views.operation(op, "ThingApi", new DecidedOperationView(op, decorators::get), end);
    }

    private Map<String, Object> view(Map<String, Object> decorators) {
        return view(decorators, op -> { }, "");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> view, String key) {
        return (List<Map<String, Object>>) java.util.Objects.requireNonNull(view.get(key));
    }

    @Test
    void aFlagFillsTheSelectsBlock() {
        final Map<String, Object> selecting = view(Map.of("hasMultipleConsumes", true));
        assertEquals(List.of(true), selecting.get("selects"));
        assertEquals(List.of("requestContentType,"), selecting.get("selectsArguments"));
        assertEquals(
                List.of("@param requestContentType one of the declared request content-types; when null the first declared"
                        + " type is used (defaults to the first declared content-type)"),
                selecting.get("selectsDocs"));
        for (final String key : List.of("selects", "selectsArguments", "selectsDocs")) {
            assertEquals(List.of(), view(Map.of()).get(key), key);
        }
    }

    @Test
    void theOptionsFlagChoosesTheOptionsDocLine() {
        assertEquals(
                List.of(KotlinApiViews.optionsDocLine(true)),
                view(Map.of("hasOptionsParam", true)).get("optionsDocLine"));
        assertEquals(List.of(KotlinApiViews.optionsDocLine(false)), view(Map.of()).get("optionsDocLine"));
    }

    @Test
    void aFlagFillsOneOfTwoBlocks() {
        for (final List<String> row : List.of(
                List.of("streamOnly", "streamOnly", "buffered"))) {
            final String flag = row.get(0);
            final String whenSet = row.get(1);
            final String otherwise = row.get(2);
            final Map<String, Object> set = view(Map.of(flag, true));
            assertEquals(List.of(true), set.get(whenSet));
            assertEquals(List.of(), set.get(otherwise));
            final Map<String, Object> unset = view(Map.of());
            assertEquals(List.of(), unset.get(whenSet));
            assertEquals(List.of(true), unset.get(otherwise));
        }
    }

    @Test
    void aTypedStreamDecodesEachItemAndAnUntypedStreamHandsOverText() {
        final Consumer<CodegenOperation> item = op -> op.vendorExtensions.put("kotlinStreamItem", "Pet");
        assertEquals("{ objectSerializer.deserialize<Pet>(it) }",
                view(Map.of("streamTyped", true), item, "").get("decoder"));
        assertEquals("null", view(Map.of(), item, "").get("decoder"));
    }

    @Test
    void aBinaryStreamIsInvokedAsAStreamAndTakesNoNamedBlock() {
        final Map<String, Object> set = view(Map.of("streamsBinary", true));
        assertEquals(List.of(), set.get("nameArguments"));
        assertEquals("invokeForStream", set.get("invoker"));
        assertEquals(List.of(), set.get("typeArguments"));
        final Map<String, Object> unset = view(Map.of("callName", "ThingApi.find"));
        assertEquals(List.of("operation = \"ThingApi.find\","), unset.get("nameArguments"));
        assertEquals("invokeForResult<Unit>", unset.get("invoker"));
        assertEquals(List.of(), unset.get("typeArguments"));
    }

    @Test
    void aFlagOpensItsBlock() {
        for (final List<String> row : List.of(
                List.of("hasMultiple2xx", "multipleSuccesses"),
                List.of("hasErrorSchemaResponses", "typedErrors"),
                List.of("hasPagesMethod", "paged"))) {
            final String flag = row.get(0);
            final String block = row.get(1);
            assertEquals(List.of(true), view(Map.of(flag, true)).get(block));
            assertEquals(List.of(), view(Map.of()).get(block));
        }
    }

    @Test
    void aPaginationFactOpensItsBlock() {
        for (final List<String> row : List.of(
                List.of("isToken", "token"),
                List.of("isId", "id"),
                List.of("isOffset", "offset"),
                List.of("isPage", "page"),
                List.of("isLink", "link"),
                List.of("isBody", "nextUrl"),
                List.of("isUrlPaged", "urlPaged"))) {
            final String fact = row.get(0);
            final String block = row.get(1);
            assertEquals(List.of(true), view(Map.of("pagination", Map.of(fact, true))).get(block));
            assertEquals(List.of(), view(Map.of()).get(block));
        }
    }

    @Test
    void theOppositePaginationBlocksFillWhenTheFactIsMissing() {
        assertEquals(List.of(true), view(Map.of()).get("cursorPaged"));
    }

    @Test
    void theItemsOfAPageAreThePageOrOneOfItsProperties() {
        assertEquals("page", view(Map.of("pagination", Map.of("itemsFromBody", true))).get("pageItems"));
        assertEquals("page.things", view(Map.of("pagination", Map.of("itemsPropertyName", "things"))).get("pageItems"));
    }

    @Test
    void theOptionsOfAPageRequestEndWithThePositionOfThePage() {
        for (final List<String> row : List.of(
                List.of("isToken", "pageCursor"), List.of("isId", "pageCursor"),
                List.of("isOffset", "pageOffset"), List.of("isPage", "pageNumber"))) {
            final Map<String, Object> view = view(Map.of(
                    "pagination", Map.of(row.get(0), true, "requestParamName", "after"),
                    "signatureArgs", List.of(Map.of("paramName", "id"), Map.of("paramName", "options", "isOptions", true))));
            assertEquals("", items(view, "signature").get(0).get("pagePosition"));
            assertEquals(KotlinApiViews.pagePosition("after", row.get(1)), items(view, "signature").get(1).get("pagePosition"));
        }
    }

    @Test
    void aReturningOperationGetsTheTypedResult() {
        final Map<String, Object> typed = view(Map.of(), op -> op.returnType = "Thing", "");
        assertEquals(List.of(true), typed.get("returns"));
        assertEquals(List.of("@return Thing"), typed.get("returnDocs"));
        assertEquals(List.of(), view(Map.of()).get("returnDocs"));
        assertEquals("invokeForResult", typed.get("invoker"));
        assertEquals(List.of("Thing"), typed.get("typeArguments"));
        final Map<String, Object> unit = view(Map.of());
        assertEquals("invokeForResult<Unit>", unit.get("invoker"));
        assertEquals(List.of(), unit.get("typeArguments"));
    }

    @Test
    void theFramingOfAStreamIsItsTerminatorOrItsRecordSeparator() {
        final Map<String, Object> open = view(Map.of("streamsSse", true));
        assertEquals(List.of("terminator = null,"), open.get("terminatorArgument"));
        assertEquals(List.of("terminator = \"[DONE]\","), view(Map.of("streamsSse", true), op -> { }, "[DONE]").get("terminatorArgument"));
        assertEquals(List.of(), view(Map.of()).get("terminatorArgument"));
        assertEquals(
                List.of("recordSeparated = true,"), view(Map.of("streamRecordSeparated", true)).get("recordSeparated"));
        assertEquals(List.of(), view(Map.of()).get("recordSeparated"));
    }

    @Test
    void theAuthenticatorFollowsTheSecurityOfTheOperation() {
        assertEquals("NoAuth", view(Map.of("securityNone", true)).get("authArgument"));
        assertEquals("null", view(Map.of()).get("authArgument"));
        assertEquals("schemeAuthenticator(\"s:a\", \"s:b\")", view(Map.of("hasSecuritySchemes", true,
                "securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b")))).get("authArgument"));
        assertEquals("requirementAuthenticator(arrayOf(\"s:a\"), arrayOf(\"s:c\"))", view(Map.of(
                "hasSecuritySchemes", true, "hasAllOfGroup", true,
                "securityAlternatives", List.of(
                        Map.of("schemeIds", List.of(Map.of("schemeId", "a"))),
                        Map.of("schemeIds", List.of(Map.of("schemeId", "c")))))).get("authArgument"));
    }

    @Test
    void theContentTypeIsChosenAtRunTimeOrDeclared() {
        assertEquals("effectiveRequestContentType", KotlinApiViews.contentTypeArgument(true, "application/json"));
        assertEquals("\"application/json\"", KotlinApiViews.contentTypeArgument(false, "application/json"));
    }

    @Test
    void aScopedCallAddsItsScopesToTheAuthenticator() {
        assertEquals("", KotlinApiViews.scopesArgument(List.of()));
        final Map<String, Object> first = Map.of("schemeLiteral", "s:a", "separator", ", ", "scopes", List.of(
                Map.of("literal", "r1", "separator", ", "), Map.of("literal", "r2", "separator", "")));
        final Map<String, Object> second = Map.of("schemeLiteral", "s:b", "separator", "", "scopes", List.of(
                Map.of("literal", "r3", "separator", "")));
        final Map<String, Object> call = Map.of("schemes", List.of(first, second));
        assertEquals(", scopes = mapOf(\"s:a\" to listOf(\"r1\", \"r2\"), \"s:b\" to listOf(\"r3\"))",
                KotlinApiViews.scopesArgument(List.of(call)));
    }

    @Test
    void theArgumentsOfTheSignatureCarryTheirSeparatorAndKind() {
        final Map<String, Object> view = view(Map.of("signatureArgs", List.of(
                Map.of("paramName", "options", "isOptions", true), Map.of("paramName", "server", "isServer", true))));
        final List<Map<String, Object>> signature = items(view, "signature");
        assertEquals("", signature.get(0).get("separator"));
        assertEquals("", signature.get(0).get("typeOwner"));
        assertEquals(", ", signature.get(1).get("separator"));
        assertEquals("ThingApi.", signature.get(1).get("typeOwner"));
        assertEquals(List.of(), view.get("signatureNoServer"));
    }

    @Test
    void parametersCarryTheirEscapedDocLine() {
        final Map<String, Object> view = view(Map.of(), op -> {
            final CodegenParameter path = new CodegenParameter();
            path.description = "an id";
            path.isDeprecated = true;
            path.vendorExtensions.put("pluralExamples", List.of(Map.of("summary", "Any */* of /*", "value", "image/*")));
            op.pathParams.add(path);
            op.bodyParam = new CodegenParameter();
        }, "");
        final Map<String, Object> path = items(view, "pathParams").get(0);
        assertEquals("l:an id", path.get("doc"));
        assertEquals(" (deprecated)", path.get("requiredDocWithDefault"));
        assertEquals(List.of("Example — Any * / * of / *: `image/ *`"), path.get("ktExamples"));
        assertEquals("l:", items(view, "body").get(0).get("doc"));
        assertEquals(List.of(), items(view, "body").get(0).get("ktExamples"));
    }

    @Test
    void mediaTypesAndRangePrefixesAreSeparated() {
        final Map<String, Object> view = view(
                Map.of("mediaRangePrefixes", List.of(Map.of("prefix", "a/"), Map.of("prefix", "b/"))), op -> {
                    op.produces = List.of(Map.of("mediaType", "a/x"), Map.of("mediaType", "b/y"));
                    op.consumes = List.of(Map.of("mediaType", "c/z"));
                }, "");
        assertEquals(", ", items(view, "produces").get(1).get("separator"));
        assertEquals("c/z", items(view, "consumes").get(0).get("mediaType"));
        assertEquals(", ", items(view, "mediaRangePrefixes").get(1).get("separator"));
    }

    @Test
    void cookiesFormServersAndNotesAreOptional() {
        final Map<String, Object> none = view(Map.of());
        for (final String key : List.of("cookieHeader", "form", "serverOverrides", "serverDocs", "notes", "scopeDocs",
                "deprecatedDocs", "deprecatedAnnotations")) {
            assertEquals(List.of(), none.get(key), key);
        }
        final Map<String, Object> all = view(Map.of("hasScopeSummary", true, "scopesNote", "Needs a:read"), op -> {
            op.cookieParams.add(new CodegenParameter());
            op.formParams.add(new CodegenParameter());
            op.servers.add(new CodegenServer());
            op.notes = "careful";
            op.isDeprecated = true;
        }, "");
        for (final String key : List.of("cookieHeader", "form", "serverOverrides")) {
            assertEquals(List.of(true), all.get(key), key);
        }
        assertEquals(List.of("c:careful"), all.get("notes"));
        assertEquals(List.of("Needs a:read"), all.get("scopeDocs"));
        assertEquals(List.of("@deprecated This operation is deprecated."), all.get("deprecatedDocs"));
        assertEquals(List.of("@Deprecated(\"This operation is deprecated.\")"), all.get("deprecatedAnnotations"));
        assertEquals(
                List.of("@param server the server to send the request to; when null the default server is used"),
                all.get("serverDocs"));
    }

    @Test
    void examplesAndExtensionsHaveALeadOnlyWhenThereAreAny() {
        final Map<String, Object> view = view(Map.of(
                "operationExamples", List.of(Map.of("hasDescription", true), Map.of()),
                "exposedExtensions", List.of(Map.of())));
        assertEquals(List.of("*"), view.get("examplesLead"));
        assertEquals(List.of("*"), view.get("extensionsLead"));
        assertEquals(2, items(view, "examples").size());
        assertEquals(List.of(), view(Map.of()).get("examplesLead"));
        assertEquals(List.of(), view(Map.of()).get("extensionsLead"));
    }

    @Test
    void aThrownErrorIsTheSchemaClassOrTheStatusClass() {
        final Map<String, Object> view = view(Map.of("errorResponses", List.of(
                Map.of("status", "404", "hasSchema", true, "schemaClassName", "Missing", "schemaName", "Problem"),
                Map.of("status", "500", "statusClassName", "ServerError"))));
        assertEquals("Missing", items(view, "errors").get(0).get("className"));
        assertEquals(List.of("Problem"), items(view, "errors").get(0).get("schemaBodies"));
        assertEquals("ServerError", items(view, "errors").get(1).get("className"));
        assertEquals(List.of(), items(view, "errors").get(1).get("schemaBodies"));
    }

    @Test
    void errorSchemasAreCommaSeparatedUpToTheLast() {
        final Map<String, Object> view = view(Map.of("errorSchemaResponses", List.of(
                Map.of("isLast", false), Map.of("isLast", true))));
        assertEquals(",", items(view, "errorSchemas").get(0).get("separator"));
        assertEquals("", items(view, "errorSchemas").get(1).get("separator"));
    }

    @Test
    void aSuccessMatchesARangeOrOneCode() {
        final Map<String, Object> view = view(Map.of("successResponses", List.of(
                Map.of("isRange", true), Map.of("isRange", false, "statusCode", "201"))));
        assertEquals("status in 200..299", items(view, "successes").get(0).get("condition"));
        assertEquals("status == 201", items(view, "successes").get(1).get("condition"));
    }

    @Test
    void externalDocumentationIsOptional() {
        assertEquals(List.of(), view(Map.of()).get("externalDocs"));
        final Map<String, Object> view = view(Map.of(), op -> {
            op.externalDocs = new ExternalDocumentation().description("more").url("https://example.com");
        }, "");
        assertEquals("c:more", items(view, "externalDocs").get(0).get("text"));
        assertEquals("l:more", items(view, "externalDocs").get(0).get("line"));
    }

    @Test
    void thePathAndTheOperationIdAreLiterals() {
        final CodegenOperation op = new CodegenOperation();
        op.path = "/things";
        op.operationId = "find";
        final DecidedOperationView decided = new DecidedOperationView(op, name -> null)
                .withLiteralSpelling(KotlinModelDescriptor.DESCRIPTOR::stringBody);
        assertEquals("/things", decided.opUrlTemplate());
        assertEquals("find", decided.opIdLiteral());
        op.path = "/users/$count\t'";
        assertEquals("/users/\\$count\\t'", decided.opUrlTemplate());
    }

    @Test
    void theStreamImportsOfTheClassAreListedInTheOrderTheClassDeclaresThem() {
        final Map<String, Object> group = views.group(Map.of("hasBodySource", true, "hasBinaryStream", true,
                "hasJsonLinesStream", true, "hasPagedOps", true, "hasSseStream", true, "hasEventStream", true),
                new HashMap<>(), "pkg");
        assertEquals(List.of("import pkg.BodySource", "import pkg.ByteStream", "import pkg.JsonLinesStream",
                "import pkg.Paginator", "import pkg.SseStream", "import pkg.StreamOptions"), group.get("streamImports"));
        assertEquals(List.of(), views.group(Map.of("hasBinaryStream", false), new HashMap<>(), "pkg")
                .get("streamImports"));
    }

    @Test
    void theNoAuthImportIsListedOnlyWhenAnOperationHasNoSecurity() {
        assertEquals(List.of("import pkg.auth.NoAuth"),
                views.group(Map.of("hasAnySecurityNoneOp", true), new HashMap<>(), "pkg").get("securityNoneImports"));
        assertEquals(List.of(), views.group(Map.of(), new HashMap<>(), "pkg").get("securityNoneImports"));
    }

    @Test
    void theExactContentTypeLineIsPrintedOnlyWhenNoMediaRangeIsDeclared() {
        assertEquals(List.of("requestContentType in declaredConsumes -> requestContentType"),
                view(Map.of()).get("exactContentTypeLines"));
        assertEquals(List.of(), view(Map.of("hasMediaRangeConsumes", true)).get("exactContentTypeLines"));
    }

    @Test
    void theMorePropertyNameIsListedOnlyWhenThePagingHasMore() {
        assertEquals(List.of("more"), view(Map.of("pagination", Map.of("hasHasMore", true,
                "hasMorePropertyName", "more"))).get("moreFlagPropertyNames"));
        assertEquals(List.of(), view(Map.of("pagination", Map.of("hasMorePropertyName", "more")))
                .get("moreFlagPropertyNames"));
    }

    @Test
    void theTagDocumentationIsEscapedWhereItExists() {
        final Map<String, Object> operations = new HashMap<>(Map.of("tagSummary", "short", "tagParent", "root",
                "tagExternalDocs", Map.of("url", "https://example.com", "description", "more")));
        final Map<String, Object> group = views.group(Map.of("tagDescription", "long"), operations, "pkg");
        assertEquals(List.of("c:short"), group.get("tagSummary"));
        assertEquals(List.of("c:long"), group.get("tagDescription"));
        assertEquals(List.of("c:root"), group.get("tagParent"));
        assertEquals("l:more", items(group, "tagExternalDocs").get(0).get("line"));
        assertSame(operations, items(group, "groups").get(0));
    }

    @Test
    void serverTypesSplitEnumsClassesAndObjects() {
        final Map<String, Object> variable = Map.of("name", "region", "hasEnumValues", true,
                "enumTypeName", "Region", "enumValues", List.of(Map.of("name", "EU"), Map.of("name", "US")));
        final Map<String, Object> group = views.group(Map.of(), new HashMap<>(Map.of("serverTypeDefs",
                List.of(Map.of("variants", List.of(
                        Map.of("url", "a", "hasVariables", true, "hasDescription", true, "descriptionDoc", "Live",
                                "serverVariables", List.of(variable, Map.of("name", "port"))),
                        Map.of("url", "b")))))), "pkg");
        final Map<String, Object> type = items(group, "serverTypeDefs").get(0);
        final List<Map<String, Object>> enums = items(type, "enums");
        assertEquals(1, enums.size());
        assertEquals(",", items(enums.get(0), "values").get(0).get("terminator"));
        assertEquals(";", items(enums.get(0), "values").get(1).get("terminator"));
        final Map<String, Object> first = items(type, "variants").get(0);
        assertEquals(List.of(true), first.get("classes"));
        assertEquals(List.of(), first.get("objects"));
        assertEquals(List.of("Live"), first.get("descriptions"));
        assertEquals("s:a", first.get("urlLiteral"));
        assertEquals("s:port", items(first, "variables").get(1).get("nameLiteral"));
        assertEquals(List.of(true), items(type, "variants").get(1).get("objects"));
    }

    @Test
    void everyServerOfAnOperationSharesItsView() {
        final CodegenOperation op = new CodegenOperation();
        final CodegenServer server = new CodegenServer();
        server.vendorExtensions = new HashMap<>();
        op.servers.add(server);
        final Map<String, Object> view = Map.of();
        KotlinApiViews.share(op, view);
        assertSame(view, op.vendorExtensions.get("kt"));
        assertSame(view, server.vendorExtensions.get("kt"));
    }

    @Test
    void presenceFollowsWhatASectionWouldPrint() {
        assertFalse(OptionalBlock.isSet(null));
        assertFalse(OptionalBlock.isSet(false));
        assertFalse(OptionalBlock.isSet(""));
        assertFalse(OptionalBlock.isSet(List.of()));
        assertTrue(OptionalBlock.isSet(Map.of()));
        assertTrue(OptionalBlock.isSet("x"));
    }

    @Test
    void theOptionsDocLineNamesTheOptionsOnlyWhenThereAreSome() {
        assertEquals(
                "options for query, header, form, cookie parameters and the per-call timeout, headers, maxRetries, rawQuery, rawBody, omitHeaders and requestUrl",
                KotlinApiViews.optionsDocLine(true));
        assertEquals(
                "the per-call timeout, headers, maxRetries, rawQuery, rawBody, omitHeaders and requestUrl", KotlinApiViews.optionsDocLine(false));
    }

    @Test
    void theReturnPrefixIsReturnOnlyForAReturningCall() {
        assertEquals("return ", KotlinApiViews.returnPrefix(true));
        assertEquals("", KotlinApiViews.returnPrefix(false));
    }

    @Test
    void theCallEndUnwrapsOnlyAReturningCall() {
        assertEquals(").let { result ->", KotlinApiViews.callEnd(true));
        assertEquals(")", KotlinApiViews.callEnd(false));
    }

    @Test
    void aBinaryStreamIsInvokedAsAStreamWhetherOrNotItReturns() {
        for (final String returnType : new String[] {"Bytes", null}) {
            final Map<String, Object> binary = view(Map.of("streamsBinary", true), op -> op.returnType = returnType, "");
            assertEquals("invokeForStream", binary.get("invoker"));
            assertEquals(List.of(), binary.get("typeArguments"));
        }
    }

    @Test
    void theDecoderIsATypedItemOrNull() {
        assertEquals("{ objectSerializer.deserialize<Pet>(it) }", KotlinApiViews.decoder(true, "Pet"));
        assertEquals("null", KotlinApiViews.decoder(false, ""));
    }

    @Test
    void theTerminatorArgumentExistsOnlyForAnEventStream() {
        assertEquals("terminator = null,", KotlinApiViews.terminatorArgument(true, ""));
        assertEquals("terminator = \"[DONE]\",", KotlinApiViews.terminatorArgument(true, "[DONE]"));
        assertEquals(null, KotlinApiViews.terminatorArgument(false, "[DONE]"));
    }

    @Test
    void theRequestContentTypeIsAddedOnlyWhenTheCallerSelectsIt() {
        assertEquals(", requestContentType: String?", KotlinApiViews.contentTypeParameter(true));
        assertEquals("", KotlinApiViews.contentTypeParameter(false));
        assertEquals(", requestContentType", KotlinApiViews.contentTypeCallArgument(true));
        assertEquals("", KotlinApiViews.contentTypeCallArgument(false));
    }

    @Test
    void aListPagedByUrlDescribesTheCallOfThePage() {
        assertEquals(".atPage(pageUrl)", view(Map.of("pagination", Map.of("isUrlPaged", true))).get("pageCall"));
        assertEquals("", view(Map.of()).get("pageCall"));
    }

    @Test
    void onlyTheFirstPageKeepsTheRequestUrl() {
        assertEquals("after = pageCursor, requestUrl = pageOptions.requestUrl.takeIf { pageCursor == pageOptions.after })",
                KotlinApiViews.pagePosition("after", "pageCursor"));
    }

    @Test
    void everyMethodOfAnOperationStartsFromItsDescribedCall() {
        final Map<String, Object> view = view(Map.of(
                "helperName", "findThing", "hasMultipleConsumes", true,
                "signatureArgs", List.of(Map.of("paramName", "id"), Map.of("paramName", "options", "isOptions", true))));
        assertEquals("findThingDescribed", view.get("describedName"));
        assertEquals("findThingDescribed(id, options, requestContentType)", view.get("describedCall"));
        assertEquals("findThingDescribed(id, options, requestContentType)", view.get("buildArguments"));
        assertEquals("findDescribed()", KotlinApiViews.describedCall("findDescribed", List.of(), false));
    }

    @Test
    void theRequestOfAStreamTakesTheStreamSettings() {
        final Map<String, Object> stream = view(Map.of(
                "streamOnly", true, "helperName", "watch", "streamMethodName", "watchStream", "callName", "ThingApi.watch"));
        assertEquals("watchStream", stream.get("sentName"));
        assertEquals("watchDescribed(), streamOptions", stream.get("buildArguments"));
        assertEquals(", streamOptions: StreamOptions?", stream.get("streamOptionsParameter"));
        assertEquals(", streamOptions: StreamOptions? = null", stream.get("streamOptionsDefault"));
        assertEquals(", streamOptions = streamOptions", stream.get("streamOptionsNamed"));
        assertEquals(List.of(), stream.get("nameArguments"));
        final Map<String, Object> buffered = view(Map.of("helperName", "watch"));
        assertEquals("watchDescribed()", buffered.get("buildArguments"));
        for (final String key : List.of("streamOptionsParameter", "streamOptionsDefault", "streamOptionsNamed")) {
            assertEquals("", buffered.get(key), key);
        }
    }

    @Test
    void aParameterDocTailCarriesItsLabelAndItsDeprecation() {
        assertEquals(" (required) (deprecated)", KotlinApiViews.paramDocTail(" (required)", true));
        assertEquals(" (optional)", KotlinApiViews.paramDocTail(" (optional)", false));
        assertEquals(" (deprecated)", KotlinApiViews.paramDocTail(null, true));
        assertEquals("", KotlinApiViews.paramDocTail(null, false));
    }

    @Test
    void aLabelIsKDocTextWithoutEntities() {
        assertEquals(" (optional, default to \"available\")",
                KotlinApiViews.labelText(" (optional, default to \"available\")"));
        assertEquals(" (optional, default to \"a\") (deprecated)",
                KotlinApiViews.paramDocTail(" (optional, default to \"a\")", true));
        assertEquals(" (default to a&b<c* /)", KotlinApiViews.labelText(" (default to a&b<c*/)"));
        assertEquals("", KotlinApiViews.labelText(null));
    }

    @Test
    void aSuccessConditionIsARangeOrOneStatus() {
        assertEquals("status in 200..299", KotlinApiViews.successCondition(true, null));
        assertEquals("status == 204", KotlinApiViews.successCondition(false, "204"));
    }

    @Test
    void theRequestContentParameterOfAnInterfaceMethodIsWrittenOnlyWhenTheCallerPicksTheType() {
        assertEquals(", requestContentType: String? = null", KotlinApiViews.requestContentParameter(true));
        assertEquals("", KotlinApiViews.requestContentParameter(false));
    }

    @Test
    void theRequestContentArgumentPassedByNameIsWrittenOnlyWhenTheCallerPicksTheType() {
        assertEquals(", requestContentType = requestContentType", KotlinApiViews.requestContentNamed(true));
        assertEquals("", KotlinApiViews.requestContentNamed(false));
    }

    @Test
    void theConversionOfANextUrlIsWrittenOnlyWhenTheNextUrlIsAUri() {
        assertEquals("?.toString()", KotlinApiViews.nextUrlSuffix(true));
        assertEquals("", KotlinApiViews.nextUrlSuffix(false));
    }
}
