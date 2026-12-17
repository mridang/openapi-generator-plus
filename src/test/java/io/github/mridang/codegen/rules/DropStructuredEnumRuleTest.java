package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

class DropStructuredEnumRuleTest extends BaseRuleTest<DropStructuredEnumRule> {

    private static final List<String> VERSIONS = List.of("3.0.3", "3.1.0");

    @Test
    @DisplayName("the enum of a map value that is an object is dropped")
    void mapValue() {
        for (final String version : VERSIONS) {
            final Schema<?> schema = property(version,
                    "{type: object, additionalProperties: {type: object, default: {}, enum: [{}]}}");
            final Schema<?> value = (Schema<?>) schema.getAdditionalProperties();
            assertNull(value.getEnum());
        }
    }

    @Test
    @DisplayName("the enum of an object property and of object items is dropped")
    void propertyAndItems() {
        for (final String version : VERSIONS) {
            assertNull(property(version, "{type: object, enum: [{}]}").getEnum());
            assertNull(property(version, "{type: array, items: {type: object, enum: [{}]}}").getItems().getEnum());
            assertNull(property(version, "{type: array, enum: [[1]]}").getEnum());
        }
    }

    @Test
    @DisplayName("an enum of scalars is kept")
    void scalarEnumIsKept() {
        for (final String version : VERSIONS) {
            final Schema<?> schema = property(version, "{type: string, enum: [low, high]}");
            assertNotNull(schema.getEnum());
            assertEquals(2, schema.getEnum().size());
        }
    }

    @Test
    @DisplayName("a schema without an enum is untouched")
    void noEnum() {
        assertNull(property("3.0.3", "{type: object}").getEnum());
    }

    private Schema<?> property(String version, String schema) {
        final OpenAPI api = Objects.requireNonNull(new OpenAPIV3Parser().readContents(
                "openapi: " + version + "\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    A:\n      type: object\n      properties:\n        p: " + schema + "\n")
                .getOpenAPI());
        rule.apply(api, Map.of(), logger);
        return (Schema<?>) Objects.requireNonNull(Objects.requireNonNull(api.getComponents().getSchemas().get("A"))
                .getProperties().get("p"));
    }
}
