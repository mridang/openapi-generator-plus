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
        assertEquals("header0", header.valueRead());
        assertEquals(List.of(), header.itemReads());
    }

    @Test
    void eachKindHasItsOwnParse() {
        CodegenProperty property = typed("int");
        property.isInteger = true;
        assertEquals(tryParse("int", "AllowLeadingSign", "integer"), header(property).valueRead());
        property = typed("long");
        property.isLong = true;
        assertEquals(tryParse("long", "AllowLeadingSign", "long"), header(property).valueRead());
        property = typed("double");
        property.isNumber = true;
        assertEquals(tryParse("double", "Float", "number"), header(property).valueRead());
        property = typed("bool");
        property.isBoolean = true;
        assertEquals("header0 switch { \"true\" => true, \"false\" => false, _ => throw Invalid(\"X-Thing\", \"boolean\", header0) }",
                header(property).valueRead());
        property = typed("DateTimeOffset");
        property.isDateTime = true;
        assertEquals("OpenApi.ObjectSerializer.ParseDateTimeOrNull(header0)"
                + " ?? throw Invalid(\"X-Thing\", \"date-time\", header0)", header(property).valueRead());
    }

    private static String tryParse(String type, String style, String kind) {
        return type + ".TryParse(header0, System.Globalization.NumberStyles." + style
                + ", System.Globalization.CultureInfo.InvariantCulture, out " + type
                + " header0Value) ? header0Value : throw Invalid(\"X-Thing\", \"" + kind + "\", header0)";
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
        assertEquals(List.of("int.TryParse(item, System.Globalization.NumberStyles.AllowLeadingSign,"
                + " System.Globalization.CultureInfo.InvariantCulture, out int header0Value) ? header0Value"
                + " : throw Invalid(\"X-Thing\", \"integer\", item)"), header.itemReads());
    }

    @Test
    void setCookieIsReadAsLines() {
        final CSharpResponseHeader header = header("Set-Cookie", typed("string"), null);
        assertEquals(List.of(true), header.decided().when().getOrDefault("isSetCookie", java.util.List.of()));
        assertEquals(List.of(), header.when().getOrDefault("listReads", java.util.List.of()));
        assertEquals(List.of(header.fieldName() + " = headers.GetValues(\"Set-Cookie\") is { Count: > 0 } header0"
                + " ? [.. header0] : null,"), header.setCookieLines());
        assertEquals(List.of(), header(typed("string")).setCookieLines());
    }

    @Test
    void aMissingDescriptionHasADefaultSummary() {
        assertEquals(List.of(true), header(typed("string")).decided().unless().getOrDefault("hasDescription", java.util.List.of()));
        assertEquals(List.of("/// <summary>The X-Thing response header, or null when the response does not carry it.</summary>"),
                header(typed("string")).undescribedLines());
        assertEquals(List.of(), header("X-Thing", typed("string"), "How many").undescribedLines());
        final CSharpResponseHeader described = header("X-Thing", typed("string"), "How many");
        assertEquals(List.of(), described.decided().unless().getOrDefault("hasDescription", java.util.List.of()));
        assertEquals("How many", described.descriptions().get(0).first());
    }
}
