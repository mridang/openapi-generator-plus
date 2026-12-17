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
        assertEquals(List.of(true), header.valueReads());
        assertEquals(List.of(true), header.textValues());
        assertEquals(List.of(), header.parsedValues());
        assertEquals("header0", header.value());
    }

    @Test
    void eachKindHasItsOwnParse() {
        CodegenProperty property = typed("int");
        property.isInteger = true;
        assertEquals(List.of(true), header(property).integerParses());
        property = typed("long");
        property.isLong = true;
        assertEquals(List.of(true), header(property).longParses());
        property = typed("double");
        property.isNumber = true;
        assertEquals(List.of(true), header(property).numberParses());
        property = typed("bool");
        property.isBoolean = true;
        assertEquals(List.of(true), header(property).booleanParses());
        property = typed("DateTimeOffset");
        property.isDateTime = true;
        assertEquals(List.of(true), header(property).dateTimeParses());
    }

    @Test
    void aListReadsItsItems() {
        final CodegenProperty property = typed("List<int>");
        property.isArray = true;
        property.items = typed("int");
        property.items.isInteger = true;
        final CSharpResponseHeader header = header(property);
        assertEquals(List.of(true), header.listReads());
        assertEquals(List.of(), header.valueReads());
        assertEquals("item", header.value());
    }

    @Test
    void setCookieIsReadAsLines() {
        final CSharpResponseHeader header = header("Set-Cookie", typed("string"), null);
        assertEquals(List.of(true), header.setCookieReads());
        assertEquals(List.of(), header.listReads());
    }

    @Test
    void aMissingDescriptionHasADefaultSummary() {
        assertEquals(List.of(true), header(typed("string")).undescribed());
        final CSharpResponseHeader described = header("X-Thing", typed("string"), "How many");
        assertEquals(List.of(), described.undescribed());
        assertEquals("How many", described.descriptions().get(0).first());
    }
}
