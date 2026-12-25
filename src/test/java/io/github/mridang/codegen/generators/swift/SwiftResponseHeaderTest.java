package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class SwiftResponseHeaderTest {

    private static List<SwiftResponseHeader> rows(CodegenProperty... headers) {
        final CodegenResponse response = new CodegenResponse();
        response.is2xx = true;
        response.headers.addAll(List.of(headers));
        final CodegenOperation op = new CodegenOperation();
        op.responses = new java.util.ArrayList<>(List.of(response));
        return SwiftResponseHeader.of(
                DecidedResponseHeaders.of(op, "Read", new BetterSwiftCodegen().responseHeaderDialect()).headers(),
                text -> "<" + text + ">",
                text -> "[" + text + "]");
    }

    private static CodegenProperty header(String name, String type) {
        final CodegenProperty header = new CodegenProperty();
        header.baseName = name;
        header.name = name;
        header.dataType = type;
        return header;
    }

    @Test
    void aTextHeaderIsReadAsText() {
        final CodegenProperty text = header("name", "String");
        text.isString = true;
        final SwiftResponseHeader row = rows(text).get(0);
        assertEquals(List.of("name: headers.value(forName: \"name\")"), row.textLines());
        assertEquals(0, row.parsedReads().size());
        assertEquals(0, row.parsedListReads().size());
        assertEquals(0, row.decided().when().getOrDefault("isSetCookie", java.util.List.of()).size());
    }

    @Test
    void aListOfTextIsReadAsAList() {
        final CodegenProperty item = header("item", "String");
        item.isString = true;
        final CodegenProperty list = header("names", "[String]");
        list.isArray = true;
        list.items = item;
        final SwiftResponseHeader row = rows(list).get(0);
        assertEquals(
                List.of("names: headers.values(forName: \"names\").isEmpty ? nil"
                        + " : headers.values(forName: \"names\").flatMap(items)"),
                row.textLines());
    }

    @Test
    void aBooleanIsParsed() {
        final CodegenProperty flag = header("done", "Bool");
        flag.isBoolean = true;
        final SwiftResponseHeader row = rows(flag).get(0);
        assertEquals(1, row.parsedReads().size());
        assertEquals(List.of(), row.textLines());
        assertEquals(1, row.decided().when().getOrDefault("isBoolean", java.util.List.of()).size());
        assertEquals(List.of(), row.integralValues());
        assertNull(row.floatingValues());
        assertFalse(row.decimalValues());
        assertEquals(0, row.decided().when().getOrDefault("isDateTime", java.util.List.of()).size());
    }

    @Test
    void aListOfIntegersIsParsedItemByItem() {
        final CodegenProperty item = header("item", "Int");
        item.isInteger = true;
        final CodegenProperty list = header("counts", "[Int]");
        list.isArray = true;
        list.items = item;
        final SwiftResponseHeader row = rows(list).get(0);
        assertEquals(1, row.parsedListReads().size());
        assertEquals(List.of("Int"), row.integralValues());
    }

    @Test
    void onlyTheLastHeaderHasNoSeparator() {
        final List<SwiftResponseHeader> rows = rows(header("a", "String"), header("b", "String"));
        assertEquals(", ", rows.get(0).separator());
        assertEquals(",", rows.get(0).lineSeparator());
        assertEquals("", rows.get(1).separator());
        assertEquals("", rows.get(1).lineSeparator());
    }

    @Test
    void aHeaderWithoutADescriptionGetsTheDefaultSentence() {
        final SwiftResponseHeader row = rows(header("a", "String")).get(0);
        assertEquals("The `a` response header.", row.docLine());
        assertEquals(List.of(), row.examples());
    }

    @Test
    void aDescribedHeaderIsDocumentedWithItsDescription() {
        final CodegenProperty described = header("a", "String");
        described.description = "The first.";
        assertEquals("<The first.>", rows(described).get(0).docLine());
    }

    @Test
    void theParseBodyIsNothingForTextAndTheBooleanForABoolean() {
        final CodegenProperty text = header("name", "String");
        text.isString = true;
        assertEquals("", rows(text).get(0).parseBody());
        final CodegenProperty flag = header("done", "Bool");
        flag.isBoolean = true;
        assertEquals("Bool($0)", rows(flag).get(0).parseBody());
    }

    @Test
    void theParseBodyOfAListOfIntegersIsTheIntegerParse() {
        final CodegenProperty item = header("item", "Int");
        item.isInteger = true;
        final CodegenProperty list = header("counts", "[Int]");
        list.isArray = true;
        list.items = item;
        // A plain integer header is 32 bits wide, so a value outside the range is refused (#849).
        assertEquals("Int32($0).map { Int($0) }", rows(list).get(0).parseBody());
    }
}
