package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

class DocExamplesTest {

    @Test
    void aNamedExampleIsListedWithItsSummaryAndValue() {
        assertEquals(
                List.of(Map.of("summary", "one", "description", "", "value", "1")),
                DocExamples.named(Map.of("first", new Example().summary("one").value(1))));
    }

    @Test
    void anExternalExampleIsShownByItsUrl() {
        assertEquals(
                "https://example.test/a.json",
                DocExamples.named(Map.of("a", new Example().externalValue("https://example.test/a.json")))
                        .get(0).get("value"));
    }

    @Test
    void theTextOfAnExampleStaysOnOneLine() {
        assertEquals(
                List.of(Map.of("summary", "An example of an external schema URL.",
                        "description", "A first line and a second.", "value", "a b c")),
                DocExamples.named(Map.of("first", new Example()
                        .summary("An example of an external\nschema URL.\n")
                        .description("A first line  \r\n  and a second.")
                        .value("a\nb\n\nc"))));
    }

    @Test
    void textWithoutALineBreakIsNotTouched() {
        assertEquals(" padded  text ", DocExamples.oneLine(" padded  text "));
    }

    @Test
    void aComplexValueIsCompactJson() {
        assertEquals("[1,2]", DocExamples.render(List.of(1, 2)));
    }

    @Test
    void schemaExamplesAreNumbered() {
        CodegenProperty property = new CodegenProperty();
        Schema<Object> schema = new Schema<>();
        schema.setExamples(List.of("x"));
        DocExamples.captureForProperty(property, schema);
        assertEquals(
                List.of(Map.of("summary", "Example 1", "description", "", "value", "x")),
                property.vendorExtensions.get("pluralExamples"));
    }

    @Test
    void aJavaNullExampleIsDropped() {
        CodegenProperty property = new CodegenProperty();
        property.example = "null";
        DocExamples.sanitize(property);
        assertNull(property.example);
    }
}
