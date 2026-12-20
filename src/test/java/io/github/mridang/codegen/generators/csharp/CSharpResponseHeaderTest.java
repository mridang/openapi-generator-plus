package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class CSharpResponseHeaderTest {

    private static CSharpResponseHeader header(String name, CodegenProperty property, @javax.annotation.Nullable String description) {
        property.baseName = name;
        property.name = "thing";
        property.description = description;
        final CodegenResponse response = new CodegenResponse();
        response.is2xx = true;
        response.headers.add(property);
        final CodegenOperation op = new CodegenOperation();
        op.responses = List.of(response);
        return new CSharpResponseHeader(DecidedResponseHeaders.of(op, "Read",
                        new BetterCSharpCodegen().responseHeaderDialect())
                .headers()
                .get(0));
    }

    private static CSharpResponseHeader header(CodegenProperty property) {
        return header("X-Thing", property, null);
    }

    private static CodegenProperty typed(String type) {
        final CodegenProperty property = new CodegenProperty();
        property.dataType = type;
        return property;
    }

    @Test
    void aStringIsTakenAsItIs() {
        final CSharpResponseHeader header = header(typed("string"));
        assertEquals(List.of(true), header.when().getOrDefault("valueReads", java.util.List.of()));
        assertEquals(List.of(true), header.decided().when().getOrDefault("isString", java.util.List.of()));
        assertEquals(List.of(), header.decided().unless().getOrDefault("isString", java.util.List.of()));
        assertEquals("header0", header.value());
    }

    @Test
    void eachKindHasItsOwnParse() {
        CodegenProperty property = typed("int");
        property.isInteger = true;
        assertEquals(List.of(true), header(property).decided().when().getOrDefault("isInteger", java.util.List.of()));
        property = typed("long");
        property.isLong = true;
        assertEquals(List.of(true), header(property).decided().when().getOrDefault("isLong", java.util.List.of()));
        property = typed("double");
        property.isNumber = true;
        assertEquals(List.of(true), header(property).decided().when().getOrDefault("isNumber", java.util.List.of()));
        property = typed("bool");
        property.isBoolean = true;
        assertEquals(List.of(true), header(property).decided().when().getOrDefault("isBoolean", java.util.List.of()));
        property = typed("DateTimeOffset");
        property.isDateTime = true;
        assertEquals(List.of(true), header(property).decided().when().getOrDefault("isDateTime", java.util.List.of()));
    }

    @Test
    void aListReadsItsItems() {
        final CodegenProperty property = typed("List<int>");
        property.isArray = true;
        property.items = typed("int");
        property.items.isInteger = true;
        final CSharpResponseHeader header = header(property);
        assertEquals(List.of(true), header.when().getOrDefault("listReads", java.util.List.of()));
        assertEquals(List.of(), header.when().getOrDefault("valueReads", java.util.List.of()));
        assertEquals("item", header.value());
    }

    @Test
    void setCookieIsReadAsLines() {
        final CSharpResponseHeader header = header("Set-Cookie", typed("string"), null);
        assertEquals(List.of(true), header.decided().when().getOrDefault("isSetCookie", java.util.List.of()));
        assertEquals(List.of(), header.when().getOrDefault("listReads", java.util.List.of()));
    }

    @Test
    void aMissingDescriptionHasADefaultSummary() {
        assertEquals(List.of(true), header(typed("string")).decided().unless().getOrDefault("hasDescription", java.util.List.of()));
        final CSharpResponseHeader described = header("X-Thing", typed("string"), "How many");
        assertEquals(List.of(), described.decided().unless().getOrDefault("hasDescription", java.util.List.of()));
        assertEquals("How many", described.descriptions().get(0).first());
    }
}
