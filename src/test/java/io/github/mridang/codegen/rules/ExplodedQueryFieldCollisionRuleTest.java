package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExplodedQueryFieldCollisionRuleTest {

    private static final String HEAD = "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths:\n  /a:\n";

    private static final String TAIL = "      responses:\n        '204': {description: done}\n"
            + "components:\n  schemas:\n    Criteria:\n      type: object\n      properties:\n"
            + "        limit: {type: integer}\n        name: {type: string}\n"
            + "    Window:\n      allOf:\n        - $ref: '#/components/schemas/Criteria'\n"
            + "        - type: object\n          properties:\n            size: {type: integer}\n"
            + "  parameters:\n    Limit: {name: limit, in: query, schema: {type: integer}}\n";

    private static OpenAPI spec(final String body) {
        return new OpenAPIV3Parser().readContents(HEAD + body + TAIL, null, null).getOpenAPI();
    }

    private static String operation(final String... parameters) {
        final StringBuilder text = new StringBuilder("    get:\n      operationId: a\n      parameters:\n");
        for (final String parameter : parameters) {
            text.append("        - ").append(parameter).append('\n');
        }
        return text.toString();
    }

    @Test
    @DisplayName("a field of an exploded object and a query parameter of one name are a collision")
    void aFieldAndAParameterOfOneNameCollide() {
        final OpenAPI api = spec(operation(
                "{name: criteria, in: query, schema: {$ref: '#/components/schemas/Criteria'}}",
                "{name: limit, in: query, schema: {type: integer}}"));
        assertEquals(
                List.of("'limit' in GET /a (the field 'limit' of the parameter 'criteria' and the parameter 'limit')"),
                ExplodedQueryFieldCollisionRule.collisions(api));
        final IllegalStateException refused =
                assertThrows(IllegalStateException.class, () -> ExplodedQueryFieldCollisionRule.check(api));
        assertTrue(refused.getMessage().startsWith("The specification writes 1 query name(s) from two places"));
    }

    @Test
    @DisplayName("a referenced parameter, a path-level parameter and a field reached through allOf are compared too")
    void referencesAndPathLevelParametersAreFollowed() {
        final OpenAPI api = spec("    parameters:\n      - $ref: '#/components/parameters/Limit'\n"
                + operation("{name: window, in: query, schema: {$ref: '#/components/schemas/Window'}}"));
        assertEquals(
                List.of("'limit' in GET /a (the field 'limit' of the parameter 'window' and the parameter 'limit')"),
                ExplodedQueryFieldCollisionRule.collisions(api));
    }

    @Test
    @DisplayName("two exploded objects that share a field name are a collision")
    void twoObjectsWithOneFieldNameCollide() {
        final OpenAPI api = spec(operation(
                "{name: first, in: query, schema: {$ref: '#/components/schemas/Criteria'}}",
                "{name: second, in: query, schema: {type: object, properties: {name: {type: string}}}}"));
        assertEquals(
                List.of("'name' in GET /a (the field 'name' of the parameter 'first' and the field 'name' of the"
                        + " parameter 'second')"),
                ExplodedQueryFieldCollisionRule.collisions(api));
    }

    @Test
    @DisplayName("an object that is not exploded, a deep object, a header and a distinct name do not collide")
    void otherShapesPass() {
        final OpenAPI api = spec(operation(
                "{name: flat, in: query, explode: false, schema: {$ref: '#/components/schemas/Criteria'}}",
                "{name: deep, in: query, style: deepObject, schema: {$ref: '#/components/schemas/Criteria'}}",
                "{name: limit, in: header, schema: {type: integer}}",
                "{name: limit, in: query, schema: {type: integer}}",
                "{name: criteria, in: query, schema: {type: object, properties: {size: {type: integer}}}}"));
        assertEquals(List.of(), ExplodedQueryFieldCollisionRule.collisions(api));
        ExplodedQueryFieldCollisionRule.check(api);
    }
}
