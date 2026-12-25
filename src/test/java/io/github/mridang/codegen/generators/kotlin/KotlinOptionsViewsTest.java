package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class KotlinOptionsViewsTest {

    private static Map<String, Object> row(Map<String, Object> values) {
        final Map<String, Object> row = new HashMap<>(values);
        KotlinOptionsViews.parameter(row, text -> "c:" + text);
        return row;
    }

    @Test
    void aDescribedDeprecatedParameterGetsItsFullComment() {
        final Map<String, Object> row = row(Map.of("deprecated", true, "description", "old"));
        assertEquals(List.of("c:old"), row.get("deprecatedDocs"));
        assertEquals(List.of(), row.get("bareDeprecatedDocs"));
        assertEquals(List.of("@Deprecated(\"This parameter is deprecated.\")"), row.get("deprecations"));
        assertEquals(List.of(), row.get("plainDocs"));
    }

    @Test
    void anUndescribedDeprecatedParameterGetsTheBareComment() {
        assertEquals(
                List.of("/** @deprecated This parameter is deprecated. */"),
                row(Map.of("deprecated", true)).get("bareDeprecatedDocs"));
    }

    @Test
    void examplesMakeABlockComment() {
        final Map<String, Object> row = row(Map.of("hasPluralExamples", true, "description", "a"));
        assertEquals(List.of(true), row.get("exampleDocs"));
        assertEquals(List.of("c:a"), row.get("exampleDescriptions"));
        assertEquals(List.of(), row.get("plainDocs"));
    }

    @Test
    void aDescriptionAloneIsAOneLineComment() {
        assertEquals(List.of("c:a"), row(Map.of("description", "a")).get("plainDocs"));
        assertEquals(List.of(), row(Map.of()).get("plainDocs"));
    }

    @Test
    void onlyABodyParameterKeepsItsDefault() {
        assertEquals("null", row(Map.of("defaultValue", "1")).get("initializer"));
        assertEquals("1", row(Map.of("isBodyParam", true, "defaultValue", "1")).get("initializer"));
        assertEquals("\"a\"",
                row(Map.of("isBodyParam", true, "defaultValue", "a", "isString", true)).get("initializer"));
        assertEquals("null", row(Map.of("isBodyParam", true)).get("initializer"));
    }

    @Test
    void aRequiredNullableParameterIsMarked() {
        assertEquals("?", row(Map.of("requiredNullable", true)).get("nullMark"));
        assertEquals("", row(Map.of()).get("nullMark"));
    }

    @Test
    void theClassBlocksFollowItsFlags() {
        final Map<String, Object> context = new HashMap<>(Map.of("usesUuid", true, "hasCopy", false,
                "requiredParams", List.of(new HashMap<String, Object>(Map.of("description", "a")))));
        KotlinOptionsViews.options(context, text -> "c:" + text);
        assertEquals(List.of("@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)"), context.get("fileOptIns"));
        assertEquals(List.of(), context.get("copies"));
        final Map<String, Object> plain = new HashMap<>(Map.of("hasCopy", true));
        KotlinOptionsViews.options(plain, text -> "c:" + text);
        assertEquals(List.of(), plain.get("fileOptIns"));
        assertEquals(List.of(true), plain.get("copies"));
    }

    @Test
    void aClassWithoutHeadersOpensNoParser() {
        final Map<String, Object> context = new HashMap<>();
        KotlinOptionsViews.responseHeaders(
                DecidedResponseHeaders.of(new CodegenOperation(), "Thing",
                        new BetterKotlinCodegen().responseHeaderDialect()),
                context, text -> text);
        assertEquals(List.of(), context.get("headerRows"));
        for (final String key : List.of("integralPatterns", "fractionalPatterns", "scalarReaders", "parserErrors", "integerParsers",
                "longParsers", "doubleParsers", "floatParsers", "decimalParsers", "dateTimeParsers", "booleanParsers")) {
            assertEquals(List.of(), context.get(key), key);
        }
    }

    private static Map<String, Object> read(boolean array, boolean integer) {
        final org.openapitools.codegen.CodegenProperty header = new org.openapitools.codegen.CodegenProperty();
        header.baseName = "X-Thing";
        header.name = "value";
        header.isArray = array;
        header.isInteger = integer;
        header.dataType = array ? "List<String>" : integer ? "Int" : "String";
        if (array) {
            header.items = new org.openapitools.codegen.CodegenProperty();
            header.items.isInteger = integer;
            header.items.dataType = integer ? "Int" : "String";
        }
        final org.openapitools.codegen.CodegenResponse response = new org.openapitools.codegen.CodegenResponse();
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses.add(response);
        return KotlinOptionsViews.header(DecidedResponseHeaders
                .of(op, "Find", new BetterKotlinCodegen().responseHeaderDialect())
                .headers()
                .get(0), text -> text);
    }

    @Test
    void aTextHeaderIsReadAsIs() {
        assertEquals(List.of("value = header(headers, \"X-Thing\"),"), read(false, false).get("textLines"));
        assertEquals(
                List.of("The `X-Thing` response header; null when the response does not carry it."),
                read(false, false).get("plainDocs"));
        assertEquals(List.of(), read(false, false).get("parsedReads"));
    }

    @Test
    void aTypedHeaderIsReadThroughItsParser() {
        assertEquals(List.of("parseInteger"), read(false, true).get("parsedReads"));
        assertEquals(List.of(), read(false, true).get("textLines"));
    }

    @Test
    void anArrayHeaderIsReadAsATrimmedList() {
        assertEquals(List.of(true), read(true, false).get("textListReads"));
        assertEquals(List.of(), read(true, false).get("textLines"));
    }

    private static Map<String, Object> headersContext(String wireName, boolean array) {
        final org.openapitools.codegen.CodegenProperty header = new org.openapitools.codegen.CodegenProperty();
        header.baseName = wireName;
        header.name = "value";
        header.isArray = array;
        header.dataType = array ? "List<String>" : "String";
        if (array) {
            header.items = new org.openapitools.codegen.CodegenProperty();
            header.items.dataType = "String";
        }
        final org.openapitools.codegen.CodegenResponse response = new org.openapitools.codegen.CodegenResponse();
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses.add(response);
        final Map<String, Object> context = new HashMap<>();
        KotlinOptionsViews.responseHeaders(DecidedResponseHeaders
                .of(op, "Find", new BetterKotlinCodegen().responseHeaderDialect()), context, text -> text);
        return context;
    }

    @Test
    void theSingleValueReaderIsWrittenOnlyWhenAHeaderIsReadWithIt() {
        assertEquals(List.of(true), headersContext("X-Thing", false).get("scalarReaders"));
        assertEquals(List.of(), headersContext("Set-Cookie", true).get("scalarReaders"));
    }

    @Test
    void theNullMarkOfARequiredNullableParameterIsWrittenOnlyWhenItIsNullable() {
        assertEquals("?", KotlinOptionsViews.nullMark(true));
        assertEquals("", KotlinOptionsViews.nullMark(false));
    }

    @Test
    void anOptionalBodyParameterWithoutADefaultIsInitializedToNull() {
        assertEquals("null", KotlinOptionsViews.initializer(false, false, "x"));
        assertEquals("null", KotlinOptionsViews.initializer(false, true, "x"));
    }

    @Test
    void aStringDefaultOfAnOptionalBodyParameterIsQuoted() {
        assertEquals("\"abc\"", KotlinOptionsViews.initializer(true, true, "abc"));
    }

    @Test
    void aLiteralDefaultOfAnOptionalBodyParameterIsWrittenAsItIs() {
        assertEquals("42", KotlinOptionsViews.initializer(true, false, "42"));
        assertEquals("true", KotlinOptionsViews.initializer(true, false, true));
    }
}
