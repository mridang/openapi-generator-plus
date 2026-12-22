package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders.Header;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Kind;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Parser;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.SetCookie;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Value;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class DecidedResponseHeadersTest {

    private static ResponseHeaderDialect dialect(SetCookie setCookie) {
        return ResponseHeaderDialect.of(
                        setCookie,
                        (kind, declared) -> {
                            return switch (kind) {
                                case INTEGER -> Value.of("int", Parser.INTEGER, "parseInt");
                                case LONG -> Value.of("long", Parser.LONG, "parseLong");
                                case NUMBER -> Value.of(declared, Parser.DOUBLE, "parseDouble");
                                case BOOLEAN -> Value.of("bool", Parser.BOOLEAN, "parseBool");
                                case DATE_TIME ->
                                        Value.of("instant", Parser.DATE_TIME, "parseInstant");
                                default -> Value.text("text");
                            };
                        })
                .fields((item, list) -> list ? item + "[]" : item);
    }

    private static CodegenProperty scalar(String name, Kind kind) {
        CodegenProperty property = new CodegenProperty();
        property.baseName = name;
        property.name = name.replace("-", "");
        property.dataType = kind.key();
        property.isBoolean = kind == Kind.BOOLEAN;
        property.isLong = kind == Kind.LONG;
        property.isInteger = kind == Kind.INTEGER;
        property.isNumber = kind == Kind.NUMBER;
        property.isDateTime = kind == Kind.DATE_TIME;
        return property;
    }

    private static CodegenProperty list(String name, Kind kind) {
        CodegenProperty property = new CodegenProperty();
        property.baseName = name;
        property.name = name;
        property.isArray = true;
        property.items = scalar(name, kind);
        return property;
    }

    private static CodegenResponse response(boolean success, CodegenProperty... headers) {
        CodegenResponse response = new CodegenResponse();
        response.is2xx = success;
        response.headers.addAll(List.of(headers));
        return response;
    }

    private static DecidedResponseHeaders decide(SetCookie setCookie, CodegenResponse... responses) {
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(responses));
        return DecidedResponseHeaders.of(op, "ReadItem", dialect(setCookie));
    }

    private static Header only(SetCookie setCookie, CodegenProperty header) {
        return decide(setCookie, response(true, header)).headers().get(0);
    }

    @Test
    void theHeadersOfTheSuccessResponsesAreMergedByNameWithoutCase() {
        DecidedResponseHeaders decided = decide(
                SetCookie.NONE,
                response(true, scalar("X-Count", Kind.INTEGER), scalar("Content-Type", Kind.STRING)),
                response(true, scalar("x-count", Kind.STRING), scalar("X-Done", Kind.BOOLEAN)),
                response(false, scalar("X-Error", Kind.STRING)));
        assertEquals(
                List.of("X-Count", "X-Done"),
                decided.headers().stream().map(Header::wireName).collect(Collectors.toList()));
        assertEquals(1, decided.headers().get(1).index());
        assertEquals("ReadItemResponseHeaders", decided.className());
        assertTrue(decided.present());
    }

    @Test
    void theNameIsWrittenTheWayTheLanguageEscapesALiteralAndADoc() {
        final Header header = decide(SetCookie.NONE, response(true, scalar("X-R&D's", Kind.STRING)))
                .withLiteralSpelling(text -> text.replace("'", "\\'"))
                .withDocBlock(text -> "<" + text + ">")
                .headers().get(0);
        assertEquals("X-R&D\\'s", header.wireLiteral());
        assertEquals("x-r&d\\'s", header.lowerLiteral());
        assertEquals("<X-R&D's>", header.headerNameDoc());
        assertEquals("X-R&D's", header.wireName());
    }

    @Test
    void anOperationWithoutDeclaredHeadersHasNone() {
        assertFalse(decide(SetCookie.NONE, response(false, scalar("X-Error", Kind.STRING))).present());
        assertFalse(DecidedResponseHeaders.of(new CodegenOperation(), "Read", dialect(SetCookie.NONE)).present());
    }

    @Test
    void theKindOfAValueComesFromItsSchema() {
        for (Kind kind : Kind.values()) {
            assertEquals(kind.key(), only(SetCookie.NONE, scalar("X", kind)).kind());
            assertEquals(kind.key(), only(SetCookie.NONE, list("X", kind)).kind());
        }
    }

    @Test
    void aListIsTypedByItsItems() {
        Header header = only(SetCookie.NONE, list("X-Ids", Kind.LONG));
        assertTrue(header.isArray());
        assertEquals("long", header.itemType());
        assertEquals("long[]", header.fieldType());
        assertEquals("long[]", header.docType());
        assertEquals("parseLong", header.parser());
        assertTrue(header.isParsedList());
    }

    @Test
    void theShapeOfAFieldIsOneOfFour() {
        assertTrue(only(SetCookie.NONE, scalar("X", Kind.STRING)).isPlainText());
        assertTrue(only(SetCookie.NONE, list("X", Kind.STRING)).isTextList());
        assertTrue(only(SetCookie.NONE, scalar("X", Kind.NUMBER)).isParsedScalar());
        assertTrue(only(SetCookie.NONE, list("X", Kind.NUMBER)).isParsedList());
    }

    @Test
    void setCookieFollowsTheDialect() {
        CodegenProperty cookie = scalar("Set-Cookie", Kind.INTEGER);
        Header none = only(SetCookie.NONE, cookie);
        assertFalse(none.isSetCookie());
        assertFalse(none.isArray());
        Header marked = only(SetCookie.MARKED, cookie);
        assertTrue(marked.isSetCookie());
        assertFalse(marked.isArray());
        assertEquals("int", marked.fieldType());
        Header lines = only(SetCookie.LINES, cookie);
        assertTrue(lines.isArray());
        assertEquals("int[]", lines.fieldType());
        Header strings = only(SetCookie.LINES_OF_STRINGS, cookie);
        assertTrue(strings.isArray());
        assertEquals("text[]", strings.fieldType());
        assertTrue(strings.isTextValue());
    }

    @Test
    void setCookieIsRecognisedInAnyCase() {
        assertTrue(only(SetCookie.MARKED, scalar("SET-COOKIE", Kind.STRING)).isSetCookie());
    }

    @Test
    void aDescriptionComesFromTheHeaderOrFromTheDeclaration() {
        CodegenProperty described = scalar("X-A", Kind.STRING);
        described.description = "How many";
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(response(true, described, scalar("X-B", Kind.STRING))));
        op.vendorExtensions.put(
                "declaredResponseHeaders", Map.of("x-b", Map.of("description", "Which one", "example", "3")));
        List<Header> headers = DecidedResponseHeaders
                .of(op, "Read", dialect(SetCookie.NONE).descriptions(text -> text + "!"))
                .headers();
        assertEquals("How many!", headers.get(0).description());
        assertFalse(headers.get(0).hasExample());
        assertEquals("Which one!", headers.get(1).description());
        assertTrue(headers.get(1).hasDescription());
        assertEquals("3", headers.get(1).example());
    }

    @Test
    void anExampleIsWrittenAsTheLanguageWritesDocumentation() {
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(response(true, scalar("X-B", Kind.STRING))));
        op.vendorExtensions.put("declaredResponseHeaders", Map.of("x-b", Map.of("example", "3")));
        Header header = DecidedResponseHeaders.of(op, "Read", dialect(SetCookie.NONE))
                .withDocBlock(text -> "b:" + text)
                .headers()
                .get(0);
        assertEquals("b:3", header.headerExampleDoc());
    }

    @Test
    void theFieldNameAndTheDocTypeAreTheLanguages() {
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(response(true, list("X-Ids", Kind.STRING))));
        Header header = DecidedResponseHeaders.of(op, "Read", dialect(SetCookie.NONE)
                        .fieldNames((wireName, varName) -> wireName + "Field")
                        .docTypes((item, list) -> "list<" + item + ">"))
                .headers()
                .get(0);
        assertEquals("X-IdsField", header.fieldName());
        assertEquals("list<text>", header.docType());
        assertEquals("x-ids", header.lowerName());
    }

    @Test
    void theFileNeedsExactlyTheParsersItsValuesUse() {
        DecidedResponseHeaders decided = decide(
                SetCookie.NONE,
                response(true, scalar("A", Kind.INTEGER), list("B", Kind.DATE_TIME), scalar("C", Kind.STRING)));
        assertTrue(decided.usesInteger());
        assertTrue(decided.usesIntegral());
        assertTrue(decided.usesNumeric());
        assertTrue(decided.usesDateTime());
        assertFalse(decided.usesLong());
        assertFalse(decided.usesInt64());
        assertFalse(decided.usesFractional());
        assertFalse(decided.usesBoolean());
        assertTrue(decided.usesParser());
        assertTrue(decided.parsesValues());
        assertTrue(decided.declaresParsedKinds());
        assertTrue(decided.hasArray());
        assertTrue(decided.hasScalar());
        assertTrue(decided.hasSplitList());
        assertFalse(decided.hasSetCookie());
        assertTrue(decided.hasReaders());
        assertTrue(decided.readsBeyondText());
    }

    @Test
    void aTypeOfSetCookieLinesNeedsNoParserAndNoSplit() {
        DecidedResponseHeaders decided =
                decide(SetCookie.LINES_OF_STRINGS, response(true, scalar("Set-Cookie", Kind.NUMBER)));
        assertTrue(decided.hasSetCookie());
        assertFalse(decided.hasSplitList());
        assertFalse(decided.hasReaders());
        assertFalse(decided.usesParser());
        assertFalse(decided.parsesValues());
        assertFalse(decided.readsBeyondText());
        assertTrue(decided.declaresParsedKinds());
    }

    private static CodegenResponse coded(String code, boolean isDefault, CodegenProperty... headers) {
        CodegenResponse response = response(false, headers);
        response.code = code;
        response.isDefault = isDefault;
        return response;
    }

    private static List<DecidedResponseHeaders> errors(CodegenResponse... responses) {
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(responses));
        return DecidedResponseHeaders.ofErrors(Map.of(), op, "ReadItem", dialect(SetCookie.NONE));
    }

    @Test
    void anErrorResponseThatDeclaresHeadersHasATypeNamedAfterItsStatus() {
        List<DecidedResponseHeaders> types = errors(
                coded("404", false, scalar("Retry-After", Kind.INTEGER)),
                coded("4XX", false, scalar("X-Hint", Kind.STRING)),
                coded("5XX", false, scalar("X-Trace", Kind.STRING)),
                coded("0", true, scalar("X-Other", Kind.STRING)));
        assertEquals(
                List.of("ReadItem404ResponseHeaders", "ReadItemClientResponseHeaders",
                        "ReadItemServerResponseHeaders", "ReadItemDefaultResponseHeaders"),
                types.stream().map(DecidedResponseHeaders::className).collect(Collectors.toList()));
        assertEquals("Retry-After", types.get(0).headers().get(0).wireName());
    }

    @Test
    void anErrorResponseWithoutHeadersHasNoType() {
        assertTrue(errors(coded("404", false), coded("500", false, scalar("Content-Type", Kind.STRING))).isEmpty());
    }

    @Test
    void successHeadersAreNotMixedIntoTheErrorTypes() {
        CodegenOperation op = new CodegenOperation();
        CodegenResponse ok = response(true, scalar("X-Revision", Kind.INTEGER));
        ok.code = "200";
        op.responses = new ArrayList<>(List.of(ok, coded("404", false, scalar("Retry-After", Kind.INTEGER))));
        assertEquals(List.of("X-Revision"), DecidedResponseHeaders.of(op, "ReadItem", dialect(SetCookie.NONE))
                .headers().stream().map(Header::wireName).collect(Collectors.toList()));
        assertEquals(1, DecidedResponseHeaders.ofErrors(Map.of(), op, "ReadItem", dialect(SetCookie.NONE)).size());
    }

    @Test
    void aFlagOfAHeaderIsReadByItsName() {
        Header header = only(SetCookie.NONE, list("X-Ids", Kind.LONG));
        assertEquals(1, header.when().getOrDefault("isArray", List.of()).size());
        assertEquals(0, header.when().getOrDefault("isString", List.of()).size());
        assertEquals(0, header.unless().getOrDefault("isArray", List.of()).size());
        assertEquals(1, header.unless().getOrDefault("isString", List.of()).size());
    }

    @Test
    void aValueIsReadFromItsTextByTheReadOfItsLanguage() {
        CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(response(true,
                scalar("X-Text", Kind.STRING), scalar("X-A'B", Kind.INTEGER), list("X-On", Kind.BOOLEAN))));
        List<Header> headers = DecidedResponseHeaders.of(op, "Read", dialect(SetCookie.NONE)
                        .reads(header -> "raw" + header.index(), "item",
                                (header, text) -> header.kind() + "('" + header.wireLiteral() + "', " + text + ")"))
                .withLiteralSpelling(text -> text.replace("'", "\\'"))
                .headers();
        assertEquals("raw0", headers.get(0).scalarRead());
        assertEquals("item", headers.get(0).itemRead());
        assertEquals("integer('X-A\\'B', raw1)", headers.get(1).scalarRead());
        assertEquals("boolean('X-On', item)", headers.get(2).itemRead());
    }
}
