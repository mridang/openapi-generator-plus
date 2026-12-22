package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeUnevaluatedPropertiesRuleTest extends BaseRuleTest<NormalizeUnevaluatedPropertiesRule> {

    private Schema<?> run(String schema) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                        + "components:\n  schemas:\n"
                        + "    Plain: {type: object, properties: {id: {type: string}}}\n"
                        + "    Patterned: {type: object, patternProperties: {'^x': {type: string}}}\n"
                        + "    Open: {type: object, additionalProperties: {type: string}}\n"
                        + "    Shut: {type: object, additionalProperties: false}\n"
                        + "    U: " + schema + "\n", null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull(api.getComponents().getSchemas().get("U"));
    }

    private static String over(String component) {
        return "allOf: [{$ref: '#/components/schemas/" + component + "'}]";
    }

    @Nullable
    private static String extras(Schema<?> schema) {
        final Object extras = schema.getAdditionalProperties();
        return extras instanceof Schema ? String.valueOf(((Schema<?>) extras).getTypes()) : String.valueOf(extras);
    }

    @Test
    @DisplayName("a schema types the extras of an object and of an allOf")
    void aSchemaTypesTheExtras() {
        for (String schema : List.of("type: object", over("Plain"))) {
            final Schema<?> typed = run("{" + schema + ", unevaluatedProperties: {type: integer}}");
            assertEquals("[integer]", extras(typed));
            assertNull(typed.getUnevaluatedProperties());
        }
    }

    @Test
    @DisplayName("extras that additionalProperties types already keep that type")
    void additionalPropertiesEvaluateEverything() {
        assertEquals("[string]", extras(run(
                "{type: object, additionalProperties: {type: string}, unevaluatedProperties: {type: integer}}")));
        assertEquals("null", extras(run("{" + over("Open") + ", unevaluatedProperties: {type: integer}}")));
    }

    @Test
    @DisplayName("an additionalProperties: false leaves nothing to type")
    void aClosedSchemaHasNoExtras() {
        assertEquals("null", extras(run("{" + over("Shut") + ", unevaluatedProperties: {type: integer}}")));
    }

    @Test
    @DisplayName("beside patterns, its own or composed, an equal schema types the extras and another frees them")
    void patternsAreWeighed() {
        final Schema<?> own = run(
                "{type: object, patternProperties: {'^x': {type: string}}, unevaluatedProperties: {type: integer}}");
        assertEquals(2, own.getPatternProperties().size());
        assertEquals("[string]", extras(run("{" + over("Patterned") + ", unevaluatedProperties: {type: string}}")));
        assertEquals("true", extras(run("{" + over("Patterned") + ", unevaluatedProperties: {type: integer}}")));
    }

    @Test
    @DisplayName("false closes a schema without extras of its own and one over additionalProperties: false")
    void falseCloses() {
        for (String schema : List.of("type: object", over("Plain"), over("Shut"))) {
            assertNotNull(run("{" + schema + ", unevaluatedProperties: false}").getUnevaluatedProperties(), schema);
        }
    }

    @Test
    @DisplayName("false does not close a schema whose extras a pattern or additionalProperties admits")
    void falseDoesNotCloseTypedExtras() {
        for (String schema : List.of("type: object, patternProperties: {'^x': {type: string}}",
                "type: object, additionalProperties: {type: string}", "type: object, additionalProperties: true",
                over("Patterned"), over("Open"))) {
            assertNull(run("{" + schema + ", unevaluatedProperties: false}").getUnevaluatedProperties(), schema);
        }
    }
}
