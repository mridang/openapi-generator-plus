package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertEquals("header0", header.scalarRead());
    }

    @Test
    void eachKindHasItsOwnParse() {
        final String number = ".TryParse(header0, System.Globalization.NumberStyles.%s,"
                + " System.Globalization.CultureInfo.InvariantCulture, out ";
        CodegenProperty property = typed("int");
        property.isInteger = true;
        assertEquals("int" + String.format(number, "AllowLeadingSign")
                + "int header0Value) ? header0Value : throw Invalid(\"X-Thing\", \"integer\", header0)",
                header(property).scalarRead());
        property = typed("long");
        property.isLong = true;
        assertEquals("long" + String.format(number, "AllowLeadingSign")
                + "long header0Value) ? header0Value : throw Invalid(\"X-Thing\", \"long\", header0)",
                header(property).scalarRead());
        property = typed("double");
        property.isNumber = true;
        assertEquals("double" + String.format(number, "Float")
                + "double header0Value) ? header0Value : throw Invalid(\"X-Thing\", \"number\", header0)",
                header(property).scalarRead());
        property = typed("bool");
        property.isBoolean = true;
        assertEquals("header0 switch { \"true\" => true, \"false\" => false,"
                + " _ => throw Invalid(\"X-Thing\", \"boolean\", header0) }", header(property).scalarRead());
        property = typed("DateTimeOffset");
        property.isDateTime = true;
        assertTrue(header(property).scalarRead().endsWith(".ObjectSerializer.ParseDateTimeOrNull(header0)"
                + " ?? throw Invalid(\"X-Thing\", \"date-time\", header0)"));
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
        assertEquals(".Select(item => int.TryParse(item, System.Globalization.NumberStyles.AllowLeadingSign,"
                + " System.Globalization.CultureInfo.InvariantCulture, out int header0Value) ? header0Value"
                + " : throw Invalid(\"X-Thing\", \"integer\", item))", header.itemSelect());
        property.items = typed("string");
        assertEquals("", header(property).itemSelect());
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
