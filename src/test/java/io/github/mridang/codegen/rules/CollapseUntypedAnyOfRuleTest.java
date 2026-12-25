package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CollapseUntypedAnyOfRuleTest extends BaseRuleTest<CollapseUntypedAnyOfRule> {

    @Test
    @DisplayName("an anyOf of an empty schema and a null branch becomes an untyped nullable schema")
    void untypedAnyOfWithNullBecomesUntypedNullable() {
        final OpenAPI api = parse("    A:\n      anyOf:\n        - {}\n        - type: 'null'\n");
        new NormalizeNullTypeRule().apply(api, Map.of(), logger);
        rule.apply(api, Map.of(), logger);

        final Schema<?> collapsed = nn(api.getComponents().getSchemas().get("A"));
        assertNull(collapsed.getAnyOf());
        assertTrue(collapsed.getNullable());
    }

    @Test
    @DisplayName("an untyped anyOf property with a null branch becomes an untyped nullable property")
    void untypedAnyOfPropertyBecomesUntypedNullable() {
        final OpenAPI api =
                parse(
                        """
                                      C:
                                        type: object
                                        properties:
                                          annotation:
                                            anyOf:
                                              - {}
                                              - type: "null"
                                  """);
        new NormalizeNullTypeRule().apply(api, Map.of(), logger);
        rule.apply(api, Map.of(), logger);

        final Schema<?> owner = nn(api.getComponents().getSchemas().get("C"));
        final Schema<?> property = nn((Schema<?>) owner.getProperties().get("annotation"));
        assertNull(property.getAnyOf());
        assertTrue(property.getNullable());
    }

    @Test
    @DisplayName("the petstore Category annotation collapses")
    void petstoreCategoryAnnotationCollapses() {
        final OpenAPI api = Objects.requireNonNull(new OpenAPIV3Parser()
                .read("src/spec/resources/specs/petstore/openapi.yaml"));
        new NormalizeNullTypeRule().apply(api, Map.of(), logger);
        rule.apply(api, Map.of(), logger);
        final Schema<?> owner = nn(api.getComponents().getSchemas().get("Category"));
        final Schema<?> property = nn((Schema<?>) owner.getProperties().get("annotation"));
        assertNull(property.getAnyOf(), () -> "type=" + property.getType() + " types=" + property.getTypes()
                + " branches=" + property.getAnyOf().stream().map(b -> b.getType() + "/" + b.getTypes()
                + "/" + b.getNullable() + "/" + b.get$ref() + "/" + b.getClass().getSimpleName())
                .collect(java.util.stream.Collectors.toList()));
    }

    @Test
    @DisplayName("an anyOf of a not-only branch and a null branch becomes an untyped nullable schema")
    void notOnlyBranchWithNullBecomesUntypedNullable() {
        final OpenAPI api =
                parse(
                        """
                                      C:
                                        type: object
                                        required: [flag]
                                        properties:
                                          flag:
                                            anyOf:
                                              - not: {type: integer}
                                                default: x
                                              - type: "null"
                                  """);
        new NormalizeNullTypeRule().apply(api, Map.of(), logger);
        rule.apply(api, Map.of(), logger);

        final Schema<?> owner = nn(api.getComponents().getSchemas().get("C"));
        final Schema<?> property = nn((Schema<?>) owner.getProperties().get("flag"));
        assertNull(property.getAnyOf());
        assertTrue(property.getNullable());
    }

    @Test
    @DisplayName("an anyOf with a typed branch is left as a composite")
    void typedBranchKeepsAnyOf() {
        final OpenAPI api = parse("    A:\n      anyOf:\n        - {}\n        - {type: string}\n");
        rule.apply(api, Map.of(), logger);

        assertEquals(2, nn(api.getComponents().getSchemas().get("A")).getAnyOf().size());
    }

    @Test
    @DisplayName("an anyOf of untyped branches under a typed parent is left as it is")
    void typedParentKeepsAnyOf() {
        final OpenAPI api =
                parse("    A:\n      type: object\n      anyOf:\n        - {}\n        - {nullable: true}\n");
        rule.apply(api, Map.of(), logger);

        assertEquals(2, nn(api.getComponents().getSchemas().get("A")).getAnyOf().size());
    }

    private static OpenAPI parse(String schemas) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                + "components:\n  schemas:\n"
                                + schemas,
                        null,
                        null)
                .getOpenAPI();
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
