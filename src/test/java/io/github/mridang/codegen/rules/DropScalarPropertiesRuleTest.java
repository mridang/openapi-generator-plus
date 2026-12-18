package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

class DropScalarPropertiesRuleTest extends BaseRuleTest<DropScalarPropertiesRule> {

    @Test
    @DisplayName("a scalar that declares properties loses them and what they require")
    void aScalarLosesItsProperties() {
        for (String type : List.of("string", "integer", "number", "boolean")) {
            final Schema<?> schema = normalized("3.0.3",
                    "{type: " + type + ", required: [paypal], properties: {paypal: {type: string}}}");
            assertNull(schema.getProperties(), type);
            assertNull(schema.getRequired(), type);
        }
    }

    @Test
    @DisplayName("a 3.1 schema whose one type beside null is a scalar loses its properties")
    void aNullableScalarLosesItsProperties() {
        final Schema<?> schema = normalized("3.1.0",
                "{type: [string, 'null'], properties: {paypal: {type: string}}}");
        assertNull(schema.getProperties());
    }

    @Test
    @DisplayName("an object keeps its properties")
    void anObjectKeepsItsProperties() {
        final Schema<?> schema = normalized("3.0.3",
                "{type: object, required: [paypal], properties: {paypal: {type: string}}}");
        assertNotNull(schema.getProperties());
        assertEquals(1, schema.getRequired().size());
    }

    @Test
    @DisplayName("a schema with no type keeps its properties")
    void anUntypedSchemaKeepsItsProperties() {
        assertNotNull(normalized("3.0.3", "{properties: {paypal: {type: string}}}").getProperties());
    }

    @Test
    @DisplayName("a schema that may be a string or an object keeps its properties")
    void aSchemaOfSeveralTypesKeepsItsProperties() {
        assertNotNull(normalized("3.1.0",
                "{type: [string, object], properties: {paypal: {type: string}}}").getProperties());
    }

    private Schema<?> normalized(String version, String schema) {
        final ParseOptions options = new ParseOptions();
        final OpenAPI api = Objects.requireNonNull(new OpenAPIV3Parser().readContents(
                "openapi: " + version + "\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n"
                        + "  schemas:\n    Subject: " + schema + "\n", null, options).getOpenAPI());
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull(api.getComponents().getSchemas().get("Subject"));
    }
}
