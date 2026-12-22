package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@SuppressWarnings("rawtypes")
class HoistNestedAllOfObjectsRuleTest extends BaseRuleTest<HoistNestedAllOfObjectsRule> {

    private static final String NESTED =
            """
                                             Listing:
                                               allOf:
                                                 - allOf:
                                                     - type: object
                                                       properties:
                                                         page_size: {type: integer}
                                                     - type: object
                                                       properties:
                                                         registrants:
                                                           type: array
                                                           items:
                                                             allOf:
                                                               - type: object
                                                                 properties:
                                                                   id: {type: string}
                                                               - type: object
                                                                 properties:
                                                                   email: {type: string}
                                                         owner:
                                                           type: object
                                                           properties:
                                                             name: {type: string}
                                         """;

    private Map<String, Schema> run(String schemas) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.0.2\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n" + schemas,
                null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull(Objects.requireNonNull(api.getComponents()).getSchemas());
    }

    private static Schema<?> member(Map<String, Schema> schemas, String owner, int outer, int inner) {
        final Schema<?> wrapper = (Schema<?>) Objects.requireNonNull(Objects.requireNonNull(schemas.get(owner)).getAllOf()).get(outer);
        return (Schema<?>) Objects.requireNonNull(wrapper.getAllOf()).get(inner);
    }

    private static Schema<?> property(Schema<?> schema, String name) {
        return Objects.requireNonNull((Schema<?>) Objects.requireNonNull(schema.getProperties()).get(name));
    }

    @Test
    @DisplayName("an array of inline objects in a nested allOf becomes a component the items refer to")
    void theItemsOfANestedAllOfPropertyBecomeAComponent() {
        final Map<String, Schema> schemas = run(NESTED);

        assertEquals(2, Objects.requireNonNull(Objects.requireNonNull(schemas.get("ListingRegistrantsItem")).getAllOf()).size());
        final Schema<?> registrants = property(member(schemas, "Listing", 0, 1), "registrants");
        assertEquals("#/components/schemas/ListingRegistrantsItem", Objects.requireNonNull(registrants.getItems()).get$ref());
    }

    @Test
    @DisplayName("an inline object property of a nested allOf becomes a component the property refers to")
    void anObjectPropertyOfANestedAllOfBecomesAComponent() {
        final Map<String, Schema> schemas = run(NESTED);

        assertNotNull(schemas.get("ListingOwner"));
        assertEquals("#/components/schemas/ListingOwner", property(member(schemas, "Listing", 0, 1), "owner").get$ref());
    }

    @Test
    @DisplayName("a property of a direct allOf member is left for the stock inliner")
    void aDirectMemberIsLeftAlone() {
        final Map<String, Schema> schemas =
                run(
                        """
                                                    Plain:
                                                      allOf:
                                                        - type: object
                                                          properties:
                                                            rows:
                                                              type: array
                                                              items:
                                                                type: object
                                                                properties:
                                                                  id: {type: string}
                                                """);

        assertEquals(1, schemas.size());
        final Schema<?> direct = (Schema<?>) Objects.requireNonNull(Objects.requireNonNull(schemas.get("Plain")).getAllOf()).get(0);
        assertNull(Objects.requireNonNull(property(direct, "rows").getItems()).get$ref());
    }

    @Test
    @DisplayName("a component of the same name is never overwritten")
    void aTakenNameIsNumbered() {
        final Map<String, Schema> schemas = run(NESTED
                + "    ListingOwner:\n      type: object\n      properties:\n        kept: {type: string}\n");

        assertTrue(Objects.requireNonNull(Objects.requireNonNull(schemas.get("ListingOwner")).getProperties()).containsKey("kept"));
        assertNotNull(schemas.get("ListingOwner2"));
    }
}
