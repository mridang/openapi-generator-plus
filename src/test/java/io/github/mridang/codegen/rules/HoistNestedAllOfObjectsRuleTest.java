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

    private static final String NESTED = String.join("\n",
            "    Listing:",
            "      allOf:",
            "        - allOf:",
            "            - type: object",
            "              properties:",
            "                page_size: {type: integer}",
            "            - type: object",
            "              properties:",
            "                registrants:",
            "                  type: array",
            "                  items:",
            "                    allOf:",
            "                      - type: object",
            "                        properties:",
            "                          id: {type: string}",
            "                      - type: object",
            "                        properties:",
            "                          email: {type: string}",
            "                owner:",
            "                  type: object",
            "                  properties:",
            "                    name: {type: string}",
            "");

    private OpenAPI run(String schemas) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.0.2\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n" + schemas,
                null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    @Test
    @DisplayName("an array of inline objects in a nested allOf becomes a component the items refer to")
    void theItemsOfANestedAllOfPropertyBecomeAComponent() {
        final Map<String, Schema> schemas = run(NESTED).getComponents().getSchemas();

        final Schema<?> item = schemas.get("ListingRegistrantsItem");
        assertNotNull(item);
        assertEquals(2, item.getAllOf().size());
        final Schema<?> members = (Schema<?>) ((Schema<?>) schemas.get("Listing").getAllOf().get(0)).getAllOf().get(1);
        final Schema<?> registrants = (Schema<?>) members.getProperties().get("registrants");
        assertEquals("#/components/schemas/ListingRegistrantsItem", registrants.getItems().get$ref());
    }

    @Test
    @DisplayName("an inline object property of a nested allOf becomes a component the property refers to")
    void anObjectPropertyOfANestedAllOfBecomesAComponent() {
        final Map<String, Schema> schemas = run(NESTED).getComponents().getSchemas();

        assertNotNull(schemas.get("ListingOwner"));
        final Schema<?> members = (Schema<?>) ((Schema<?>) schemas.get("Listing").getAllOf().get(0)).getAllOf().get(1);
        assertEquals("#/components/schemas/ListingOwner", ((Schema<?>) members.getProperties().get("owner")).get$ref());
    }

    @Test
    @DisplayName("a property of a direct allOf member is left for the stock inliner")
    void aDirectMemberIsLeftAlone() {
        final Map<String, Schema> schemas = run(String.join("\n",
                "    Plain:",
                "      allOf:",
                "        - type: object",
                "          properties:",
                "            rows:",
                "              type: array",
                "              items:",
                "                type: object",
                "                properties:",
                "                  id: {type: string}",
                "")).getComponents().getSchemas();

        assertEquals(1, schemas.size());
        assertNull(((Schema<?>) ((Schema<?>) schemas.get("Plain").getAllOf().get(0)).getProperties().get("rows"))
                .getItems().get$ref());
    }

    @Test
    @DisplayName("a component of the same name is never overwritten")
    void aTakenNameIsNumbered() {
        final Map<String, Schema> schemas = run(NESTED
                + "    ListingOwner:\n      type: object\n      properties:\n        kept: {type: string}\n")
                .getComponents().getSchemas();

        assertTrue(Objects.requireNonNull(schemas.get("ListingOwner")).getProperties().containsKey("kept"));
        assertNotNull(schemas.get("ListingOwner2"));
    }
}
