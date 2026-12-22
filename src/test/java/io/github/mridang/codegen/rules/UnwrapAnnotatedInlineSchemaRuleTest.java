package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@SuppressWarnings("rawtypes")
class UnwrapAnnotatedInlineSchemaRuleTest extends BaseRuleTest<UnwrapAnnotatedInlineSchemaRule> {

    @Test
    @DisplayName("a map wrapped with a description is the map, with the description")
    void aWrappedMapIsTheMap() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: object, additionalProperties: {type: string}}
                                           - {description: Labels}
                                         """);
        assertNull(value.getAllOf());
        assertNotNull(value.getAdditionalProperties());
        assertEquals("Labels", value.getDescription());
    }

    @Test
    @DisplayName("a list wrapped with a description is the list")
    void aWrappedListIsTheList() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: array, items: {type: string}}
                                           - {description: Steps}
                                         """);
        assertNull(value.getAllOf());
        assertEquals("string", value.getItems().getType());
    }

    @Test
    @DisplayName("an object wrapped with a description is the object")
    void aWrappedObjectIsTheObject() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: object, properties: {kind: {type: string}}}
                                           - {description: Trigger}
                                         """);
        assertNull(value.getAllOf());
        assertNotNull(value.getProperties());
    }

    @Test
    @DisplayName("an enum wrapped with a description is the enum")
    void aWrappedEnumIsTheEnum() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: string, enum: [add, remove]}
                                           - {description: Kind}
                                         """);
        assertNull(value.getAllOf());
        assertEquals(2, value.getEnum().size());
    }

    @Test
    @DisplayName("a oneOf wrapped with a description is the oneOf")
    void aWrappedUnionIsTheUnion() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - oneOf: [{$ref: '#/components/schemas/A'}, {$ref: '#/components/schemas/B'}]
                                           - {description: Item}
                                         """);
        assertNull(value.getAllOf());
        assertEquals(2, value.getOneOf().size());
    }

    @Test
    @DisplayName("the description beside the allOf wins over the description of a member")
    void theOuterDescriptionWins() {
        final Schema<?> value =
                property(
                        """
                                         description: Outer
                                         allOf:
                                           - {type: string, description: Inner}
                                         """);
        assertEquals("Outer", value.getDescription());
    }

    @Test
    @DisplayName("a wrapper inside a wrapper is unwrapped to the schema at the bottom")
    void nestedWrappersAreUnwrapped() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - allOf:
                                               - {type: array, items: {type: string}}
                                               - {description: Inner}
                                           - {description: Outer}
                                         """);
        assertNull(value.getAllOf());
        assertEquals("Outer", value.getDescription());
    }

    @Test
    @DisplayName("a wrapper in the items of a list inside an allOf member is unwrapped")
    void aWrapperInsideListItemsIsUnwrapped() {
        final Schema<?> value =
                property(
                        """
                                         type: array
                                         items:
                                           type: object
                                           properties:
                                             outcomes:
                                               allOf:
                                                 - {type: array, items: {type: string}}
                                                 - {description: Outcomes}
                                         """);
        assertNull(((Schema<?>) Objects.requireNonNull(value.getItems().getProperties().get("outcomes"))).getAllOf());
    }

    @Test
    @DisplayName("a component that is a wrapped oneOf is the oneOf")
    void aWrappedComponentIsUnwrapped() {
        final io.swagger.v3.oas.models.OpenAPI api =
                parse(
                        """
                                                               U:
                                                                 allOf:
                                                                   - oneOf: [{$ref: '#/components/schemas/A'}, {$ref: '#/components/schemas/B'}]
                                                                   - {description: Item}
                                                           """);
        rule.apply(api, Map.of(), logger);
        assertNull(Objects.requireNonNull(api.getComponents().getSchemas().get("U")).getAllOf());
    }

    @Test
    @DisplayName("the description is not written onto a member that another property shares")
    void aSharedMemberKeepsItsOwnText() {
        final io.swagger.v3.oas.models.OpenAPI api = parse("    U: {type: object}\n");
        final Schema<Object> shared = new Schema<>();
        shared.setType("array");
        shared.setItems(new Schema<>().type("string"));
        final Schema<Object> wrapper = new Schema<>();
        wrapper.addAllOfItem(shared);
        wrapper.addAllOfItem(new Schema<>().description("Steps"));
        final Schema<Object> holder = new Schema<>();
        holder.addProperty("wrapped", wrapper);
        holder.addProperty("plain", shared);
        api.getComponents().addSchemas("Holder", holder);
        rule.apply(api, Map.of(), logger);
        assertNull(shared.getDescription());
        assertEquals("Steps",
                ((Schema<?>) Objects.requireNonNull(holder.getProperties().get("wrapped"))).getDescription());
    }

    @Test
    @DisplayName("an allOf of a reference and a description is left alone")
    void aWrappedReferenceIsKept() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {$ref: '#/components/schemas/A'}
                                           - {description: Owner}
                                         """);
        assertEquals(2, value.getAllOf().size());
    }

    @Test
    @DisplayName("an allOf of two inline schemas with structure is left alone")
    void aCompositionIsKept() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: object, properties: {a: {type: string}}}
                                           - {type: object, properties: {b: {type: string}}}
                                         """);
        assertEquals(2, value.getAllOf().size());
    }

    @Test
    @DisplayName("an allOf whose other member requires a property is left alone")
    void aMemberThatRequiresIsKept() {
        final Schema<?> value =
                property(
                        """
                                         allOf:
                                           - {type: object, properties: {a: {type: string}}}
                                           - {required: [a]}
                                         """);
        assertEquals(2, value.getAllOf().size());
    }

    @Test
    @DisplayName("an allOf beside properties of its own is left alone")
    void aWrapperWithPropertiesIsKept() {
        final Schema<?> value =
                property(
                        """
                                         properties: {own: {type: string}}
                                         allOf:
                                           - {type: object, properties: {a: {type: string}}}
                                         """);
        assertEquals(1, value.getAllOf().size());
    }

    private Schema<?> property(String yaml) {
        final String indented = "          " + yaml.trim().replace("\n", "\n          ") + "\n";
        final io.swagger.v3.oas.models.OpenAPI api = parse("    Holder:\n      type: object\n      properties:\n"
                + "        value:\n" + indented);
        rule.apply(api, Map.of(), logger);
        return (Schema<?>) Objects.requireNonNull(Objects.requireNonNull(
                api.getComponents().getSchemas().get("Holder")).getProperties().get("value"));
    }

    private static io.swagger.v3.oas.models.OpenAPI parse(String schemas) {
        return Objects.requireNonNull(new OpenAPIV3Parser().readContents(
                "openapi: 3.0.3\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    A: {type: object, properties: {a: {type: string}}}\n"
                        + "    B: {type: object, properties: {b: {type: string}}}\n" + schemas,
                null, null).getOpenAPI());
    }
}
