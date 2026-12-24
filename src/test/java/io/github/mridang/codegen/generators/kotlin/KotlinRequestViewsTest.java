package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Objects;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class KotlinRequestViewsTest {

    private static CodegenOperation operation() {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "find";
        op.path = "/things";
        return op;
    }

    @Test
    void aPathWithoutParametersIsFixed() {
        final Map<String, Object> out = KotlinRequestViews.of(operation());
        assertEquals(List.of(Map.of("path", "/things")), out.get("fixedPaths"));
        assertEquals(List.of(), out.get("templatedPaths"));
    }

    @Test
    void anOperationWithoutParametersChecksAndWritesNothing() {
        final Map<String, Object> out = KotlinRequestViews.of(operation());
        for (final String list : List.of("checks", "paths", "queries", "headers", "cookies", "forms")) {
            assertEquals(List.of(), out.get(list), list);
        }
    }

    @Test
    void eachQueryDecisionSelectsItsOwnBlock() {
        assertEquals("deepObject", KotlinRequestViews.queryKind(DecidedParameter.Query.DEEP_OBJECT));
        assertEquals("content", KotlinRequestViews.queryKind(DecidedParameter.Query.CONTENT));
        assertEquals("emptyForNull", KotlinRequestViews.queryKind(DecidedParameter.Query.REQUIRED_NULLABLE));
        assertEquals("styledAllowEmpty", KotlinRequestViews.queryKind(DecidedParameter.Query.STYLED_ALLOW_EMPTY));
    }

    @Test
    void theHeadersOfAnEncodedPartAreSeparatedAndEscaped() {
        assertEquals(
                List.of(
                        Map.of("separator", "", "name", "X-A", "value", "a\\\"b"),
                        Map.of("separator", ", ", "name", "X-B", "value", "c")),
                KotlinRequestViews.partHeaders(
                        List.of(Map.of("name", "X-A", "value", "a\"b"), Map.of("name", "X-B", "value", "c"))));
        assertEquals(List.of(), KotlinRequestViews.partHeaders(null));
    }

    @Test
    void aJoinedCollectionPassesItsQuotedFormatAndAnUnjoinedOneNull() {
        assertEquals("\"csv\"", KotlinRequestViews.collectionArgument(true, "csv"));
        assertEquals("null", KotlinRequestViews.collectionArgument(false, "csv"));
    }

    @Test
    void aFormValueIsWrappedOnlyWhenReservedCharactersAreAllowed() {
        assertEquals("ValueSerializer.maybeAllowReserved(options.tag, true)",
                KotlinRequestViews.formValueExpression(true, "options.tag"));
        assertEquals("options.tag", KotlinRequestViews.formValueExpression(false, "options.tag"));
    }

    @Test
    void aHeaderOrCookieValueIsSerializedAsContentOrByStyle() {
        assertEquals("ValueSerializer.serializeContent(\"tag\", options!!.tag, \"cookie\")",
                KotlinRequestViews.serializedValue("cookie", true, "tag", "options!!.tag", "string", "form", "true"));
        assertEquals("ValueSerializer.serializeStyled(\"tag\", options!!.tag, \"header\", \"string\", null, "
                        + "\"simple\", false)",
                KotlinRequestViews.serializedValue("header", false, "tag", "options!!.tag", "string", "simple", "false"));
    }

    @Test
    void aPathValueIsSerializedAsContentOrByStyleAndCastToAString() {
        assertEquals("ValueSerializer.serializeContent(\"id\", petId, \"path\") as String",
                KotlinRequestViews.pathValue(true, "id", "petId", "Long", "simple", "false"));
        assertEquals("ValueSerializer.serializeStyled(\"id\", petId, \"path\", \"Long\", null, \"simple\", "
                        + "false) as String",
                KotlinRequestViews.pathValue(false, "id", "petId", "Long", "simple", "false"));
        assertEquals("ValueSerializer.serializeContent(\"id\", `in`, \"path\") as String",
                KotlinRequestViews.pathValue(true, "id", "`in`", "Long", "simple", "false"));
    }

    private static Map<String, Object> values(Map<String, Object> changed) {
        final Map<String, Object> context = new HashMap<>();
        context.put("name", "tag");
        context.put("wire", "tag");
        context.put("schemaTag", "string");
        context.put("style", "form");
        context.put("explode", "true");
        context.put("reserved", "false");
        context.put("read", "options!!.tag");
        context.put("value", "options.tag");
        context.put("collectionArgument", "null");
        context.putAll(changed);
        return context;
    }

    @Test
    void aQueryParameterWrittenInOneLineIsAText() {
        assertEquals("queryParams.putAll(ValueSerializer.serializeDeepObject(\"tag\", options!!.tag))",
                KotlinRequestViews.queryLine("deepObject", values(Map.of())));
        assertEquals("queryParams[\"tag\"] = objectSerializer.serialize(options!!.tag)",
                KotlinRequestViews.queryLine("content", values(Map.of())));
        for (final String kind : List.of("queryString", "emptyForNull", "styledAllowEmpty")) {
            assertNull(KotlinRequestViews.queryLine(kind, values(Map.of())), kind);
        }
    }

    @Test
    void aStyledFormFieldGoesThroughTheSerializer() {
        assertEquals("ValueSerializer.putQuery(formBody, \"tag\", ValueSerializer.serializeStyled(\"tag\", options.tag, "
                        + "\"query\", \"string\", null, \"form\", true), false)",
                KotlinRequestViews.formLine(true, values(Map.of())));
    }

    @Test
    void anOptionalCookieIsWrittenOnlyWhenItIsSet() {
        assertEquals("run {", KotlinRequestViews.cookieOpening(true, "options.tag"));
        assertEquals("if (options?.tag != null) {", KotlinRequestViews.cookieOpening(false, "options?.tag"));
    }

    private static String render(String partial, Map<String, Object> values) throws IOException {
        final Map<String, Object> context = new HashMap<>();
        for (final String block : List.of(
                "guards", "queryStrings", "queryLines", "emptyForNull", "styledAllowEmpty", "formLines",
                "pairs", "validated", "encoded", "contentTypes", "untyped", "headers",
                "nestedArguments")) {
            context.put(block, List.of());
        }
        context.putAll(values(values));
        try (InputStream in = Objects.requireNonNull(KotlinRequestViewsTest.class.getResourceAsStream(
                "/templates/kotlin/api/" + partial + ".mustache"))) {
            return Mustache.compiler()
                    .escapeHTML(false)
                    .compile(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .execute(context);
        }
    }

    @Test
    void anOptionalQueryParameterIsWrittenBehindItsProbe() throws IOException {
        assertEquals(
                """
                        if (options?.tag != null) {
                            ValueSerializer.putQuery(queryParams, "tag", ValueSerializer.serializeStyled("tag", options!!.tag, "query", "string", null, "form", true), false)
                        }
                """,
                render(
                        "query_write",
                        Map.of(
                                "queryLines", List.of(KotlinRequestViews.queryLine("styled", values(Map.of()))),
                                "guards", List.of(Map.of("probe", "options?.tag")))));
    }

    @Test
    void aRequiredNullableQueryParameterSendsAnEmptyValueForNull() throws IOException {
        assertEquals(
                """
                        val tagValue = options.tag
                        if (tagValue == null) {
                            queryParams["tag"] = ""
                        } else {
                            ValueSerializer.putQuery(queryParams, "tag", ValueSerializer.serializeStyled("tag", tagValue, "query", "string", null, "form", true), false)
                        }
                """,
                render("query_write", Map.of("emptyForNull", List.of(true))));
    }

    @Test
    void aQueryParameterThatAllowsEmptyIsStyledFirst() throws IOException {
        assertEquals(
                """
                        if (options != null) {
                            val tagStyled = ValueSerializer.serializeStyled("tag", options.tag, "query", "string", "csv", "form", true)
                            ValueSerializer.putQuery(queryParams, "tag", tagStyled, false)
                        }
                """,
                render(
                        "query_write",
                        Map.of(
                                "styledAllowEmpty",
                                List.of(true),
                                "collectionArgument",
                                "\"csv\"")));
    }

    @Test
    void aRequiredHeaderParameterIsWrittenUnconditionally() throws IOException {
        assertEquals(
                "            headerParams[\"tag\"] = ValueSerializer.serializeStyled(\"tag\", options!!.tag, "
                        + "\"header\", \"string\", null, \"form\", true) as String\n",
                render("header_write", Map.of(
                        "valueExpression", "ValueSerializer.serializeStyled(\"tag\", options!!.tag, \"header\", "
                                + "\"string\", null, \"form\", true)")));
    }

    @Test
    void aStyledCookieIsAddedAsPairs() throws IOException {
        assertEquals(
                """
                        run {
                            val tagPairs = ValueSerializer.cookiePairs("tag", options!!.tag, true)
                            if (tagPairs.isNotEmpty()) {
                                cookieParts.add(tagPairs)
                            }
                        }
                """,
                render("cookie_write", Map.of("opening", KotlinRequestViews.cookieOpening(true, "options.tag"), "pairs", List.of(true))));
    }

    @Test
    void anOptionalFormFieldIsWrittenBehindANullCheck() throws IOException {
        assertEquals(
                """
                        if (options?.tag != null) {
                        formBody["tag"] = options!!.tag
                        }
                """,
                render(
                        "form_write",
                        Map.of(
                                "formLines",
                                List.of(KotlinRequestViews.formLine(false, values(Map.of("valueExpression", "options!!.tag")))),
                                "guards",
                                List.of(Map.of("probe", "options?.tag")))));
    }

    @Test
    void anEncodedPartNamesItsContentTypeAndHeaders() throws IOException {
        assertEquals(
                """
                        formBody["tag"] =
                            ValueSerializer.encodedPart(
                                options.tag,
                                "text/csv",
                                linkedMapOf("X-A" to "a", "X-B" to "b"),
                            )
                """,
                render(
                        "form_write",
                        Map.of(
                                "encoded", List.of(true),
                                "typeExpression", "\"text/csv\"",
                                "headersExpression",
                                        "linkedMapOf(\"X-A\" to \"a\", \"X-B\" to \"b\")")));
    }

    @Test
    void anEncodedPartWithANestedEncodingPassesItAfterTheHeaders() throws IOException {
        assertEquals(
                """
                        formBody["tag"] =
                            ValueSerializer.encodedPart(
                                options.tag,
                                null,
                                linkedMapOf(),
                                ValueSerializer.nestedEncoding(mapOf(), listOf(), null),
                            )
                """,
                render(
                        "form_write",
                        Map.of(
                                "encoded",
                                List.of(true),
                                "typeExpression",
                                "null",
                                "headersExpression",
                                "linkedMapOf()",
                                "nestedArguments",
                                List.of(
                                        "ValueSerializer.nestedEncoding(mapOf(), listOf(), null)"))));
    }

    @Test
    void aReservedPathValueOpensItsWrapperOnlyWhenItAllowsReservedCharacters() {
        assertEquals("ValueSerializer.allowReservedInPath(", KotlinRequestViews.reservedOpen(true));
        assertEquals("", KotlinRequestViews.reservedOpen(false));
    }

    @Test
    void aReservedPathValueClosesItsWrapperOnlyWhenItAllowsReservedCharacters() {
        assertEquals(")", KotlinRequestViews.reservedClose(true));
        assertEquals("", KotlinRequestViews.reservedClose(false));
    }
}
