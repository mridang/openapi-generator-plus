package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class UntypedArrayItemsRuleTest {

    @Test
    @DisplayName("an array of references to a component with items and no type gets untyped items and no uniqueItems")
    void referenceToItemsOnlyComponent() {
        final Schema<?> members = members("{type: array, uniqueItems: true, items: {$ref: '#/components/schemas/User'}}",
                Set.of("User"));
        assertNull(members.getItems().get$ref());
        assertNull(members.getItems().getType());
        assertNull(members.getUniqueItems());
    }

    @Test
    @DisplayName("a reference to a component that declares its type is kept")
    void referenceToTypedComponent() {
        final Schema<?> members = members("{type: array, uniqueItems: true, items: {$ref: '#/components/schemas/User'}}",
                Set.of());
        assertEquals("#/components/schemas/User", members.getItems().get$ref());
        assertTrue(members.getUniqueItems());
    }

    @Test
    @DisplayName("inline items are kept")
    void inlineItems() {
        final Schema<?> members = members("{type: array, items: {type: string}}", Set.of("User"));
        assertEquals("string", members.getItems().getType());
    }

    private static Schema<?> members(String schema, Set<String> itemsOnly) {
        final OpenAPI api = Objects.requireNonNull(new OpenAPIV3Parser().readContents(
                "openapi: 3.0.3\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    User:\n      items: {type: object}\n"
                        + "    A:\n      type: object\n      properties:\n        members: " + schema + "\n")
                .getOpenAPI());
        new UntypedArrayItemsRule(itemsOnly)
                .apply(api, Map.of(), LoggerFactory.getLogger(UntypedArrayItemsRuleTest.class));
        return (Schema<?>) Objects.requireNonNull(Objects.requireNonNull(api.getComponents().getSchemas().get("A"))
                .getProperties().get("members"));
    }
}
