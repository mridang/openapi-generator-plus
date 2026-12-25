package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExampleValuesTest {

    private final OpenAPI document = new OpenAPI().components(new Components());
    private final ExampleValues values = new ExampleValues(document);

    private Schema<?> named(String name, Schema<?> schema) {
        document.getComponents().addSchemas(name, schema);
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    /** An object of one required property. */
    private static Schema<?> holding(String name, Schema<?> property) {
        final ObjectSchema object = new ObjectSchema();
        object.addProperty(name, property);
        object.setRequired(List.of(name));
        return object;
    }

    @Test
    void theExampleBesideTheSchemaWinsWhenItFits() {
        final Schema<?> schema = new StringSchema().example("own");
        assertEquals("beside", values.of(schema, List.of("beside")));
        assertEquals("own", values.of(schema, List.of(7)));
        assertEquals("own", values.of(schema, List.of()));
    }

    @Test
    void anExampleThatBreaksTheSchemaIsNotUsed() {
        assertEquals("example", values.of(new StringSchema().maxLength(7).example("far too long"), List.of()));
    }

    @Test
    void aStringTakesTheTextOfItsFormatAndItsLength() {
        assertEquals("2026-01-31", values.of(new StringSchema().format("date"), List.of()));
        assertEquals("exa", values.of(new StringSchema().maxLength(3), List.of()));
        assertEquals("examplexx", values.of(new StringSchema().minLength(9), List.of()));
    }

    @Test
    void aStringThatCannotBeMadeUpHasNoValue() {
        assertNull(values.of(new StringSchema().pattern("^[0-9]{4}$"), List.of()));
        assertNull(values.of(new StringSchema().format("binary"), List.of()));
        assertNull(values.of(new StringSchema().format("password"), List.of()));
        assertNull(values.of(null, List.of("x")));
    }

    @Test
    void aNumberStaysInsideItsBounds() {
        assertEquals(1L, values.of(new IntegerSchema(), List.of()));
        assertEquals(10L, values.of(new IntegerSchema().minimum(BigDecimal.TEN), List.of()));
        assertEquals(5L, values.of(new IntegerSchema().multipleOf(new BigDecimal(5)), List.of()));
        assertEquals(new BigDecimal("0.5"), values.of(
                new NumberSchema().minimum(BigDecimal.ZERO).exclusiveMinimum(true).maximum(new BigDecimal("0.5")), List.of()));
        assertNull(values.of(new IntegerSchema().minimum(new BigDecimal(3)).maximum(new BigDecimal(4))
                .multipleOf(new BigDecimal(5)), List.of()));
    }

    @Test
    void anObjectHoldsItsRequiredPropertiesOnly() {
        final Schema<?> object = holding("name", new StringSchema().example("doggie"));
        object.addProperty("age", new IntegerSchema());
        assertEquals(Map.of("name", "doggie"), values.of(named("Pet", object), List.of()));
    }

    @Test
    void theMembersOfAnAllOfAreOneObject() {
        final Schema<?> base = named("Base", holding("id", new IntegerSchema()));
        final Schema<?> child = named("Child", new Schema<>().allOf(List.of(base,
                holding("tag", new StringSchema()))));
        assertEquals(Map.of("id", 1L, "tag", "example"), values.of(child, List.of()));
    }

    @Test
    void aModelThatRequiresItselfHasNoValueAndAListOfItIsEmpty() {
        final Schema<?> node = new Schema<>().$ref("#/components/schemas/Node");
        named("Node", holding("next", node));
        assertNull(values.of(node, List.of()));
        named("Tree", holding("children", new ArraySchema().items(new Schema<>().$ref("#/components/schemas/Tree"))));
        assertEquals(Map.of("children", List.of()), values.of(new Schema<>().$ref("#/components/schemas/Tree"), List.of()));
    }

    @Test
    void aListHoldsAsManyItemsAsItMust() {
        assertEquals(List.of("example"), values.of(new ArraySchema().items(new StringSchema()), List.of()));
        assertEquals(List.of(1L, 1L), values.of(new ArraySchema().items(new IntegerSchema()).minItems(2), List.of()));
        assertNull(values.of(new ArraySchema().items(new IntegerSchema()).minItems(2).uniqueItems(true), List.of()));
        assertNull(values.of(new ArraySchema().items(new StringSchema().format("binary")), List.of()));
    }

    @Test
    void aMapHasOneEntryAndAFreeFormObjectHasNoValue() {
        assertEquals(Map.of("key", 1L), values.of(new MapSchema().additionalProperties(new IntegerSchema()), List.of()));
        assertNull(values.of(new ObjectSchema(), List.of()));
    }

    @Test
    void theTagOfAUnionNamesTheBranch() {
        final Schema<?> cat = named("Cat", holding("kind", new StringSchema()));
        final Schema<?> union = new Schema<>().oneOf(List.of(cat))
                .discriminator(new Discriminator().propertyName("kind").mapping("feline", "#/components/schemas/Cat"));
        assertEquals(Map.of("kind", "feline"), values.of(union, List.of()));
    }

    @Test
    void anExampleIsReadInTheFormOfItsFormat() {
        final io.swagger.v3.oas.models.media.DateSchema date = new io.swagger.v3.oas.models.media.DateSchema();
        date.setExample("2024-02-29");
        assertEquals("2024-02-29", values.of(date, List.of()));
        assertEquals("2026-01-31T12:30:45Z", values.of(new StringSchema().format("date-time").example("yesterday"), List.of()));
        assertEquals(1L, values.of(new IntegerSchema().minimum(BigDecimal.ONE), List.of(0)));
    }

    @Test
    void theExamplesOfASchemaAreReadInTheirOrder() {
        final Schema<?> schema = new StringSchema().pattern("^[0-9]{4}$");
        schema.setExamples(List.of());
        assertNull(values.of(schema, List.of()));
        assertEquals("0123", values.of(schema, List.of("no", "0123")));
    }
}
