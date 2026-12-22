package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizePrefixItemsRuleTest extends BaseRuleTest<NormalizePrefixItemsRule> {

    @SuppressWarnings("rawtypes")
    private static Schema<?> tuple(Schema... items) {
        final Schema<?> schema = new Schema<>();
        schema.setType("array");
        schema.setPrefixItems(List.of(items));
        return schema;
    }

    private static Schema<?> slot(Schema<?> schema, String name) {
        return Objects.requireNonNull(schema.getProperties().get(name));
    }

    private Schema<?> run(Schema<?> schema) {
        rule.apply(
                new OpenAPI().components(new Components().addSchemas("Tuple", schema)),
                Map.of(),
                logger);
        return schema;
    }

    @Test
    @DisplayName("prefixItems becomes an object with one required property per index, in order")
    void aTupleBecomesAnOrderedObject() {
        final Schema<?> schema = run(tuple(new StringSchema(), new IntegerSchema().format("int64")));

        assertNull(schema.getPrefixItems());
        assertNull(schema.getItems());
        assertEquals("object", schema.getType());
        assertEquals(List.of("item0", "item1"), List.copyOf(schema.getProperties().keySet()));
        assertTrue(slot(schema, "item0") instanceof StringSchema);
        assertEquals("integer", slot(schema, "item1").getType());
        assertEquals(List.of("item0", "item1"), schema.getRequired());
        assertEquals(false, schema.getAdditionalProperties());
        assertEquals(true, schema.getExtensions().get(NormalizePrefixItemsRule.X_TUPLE));
    }

    @Test
    @DisplayName("an item title that is a plain identifier names its slot")
    void aTitleNamesItsSlot() {
        final StringSchema latitude = new StringSchema();
        latitude.setTitle("latitude");

        final Schema<?> schema = run(tuple(latitude, new StringSchema()));

        assertEquals(List.of("latitude", "item1"), List.copyOf(schema.getProperties().keySet()));
    }

    @Test
    @DisplayName("a title that is not an identifier or repeats an earlier one falls back to the index")
    void anUnusableTitleFallsBackToTheIndex() {
        final StringSchema spaced = new StringSchema();
        spaced.setTitle("not an identifier");
        final StringSchema first = new StringSchema();
        first.setTitle("value");
        final StringSchema repeat = new StringSchema();
        repeat.setTitle("value");

        final Schema<?> schema = run(tuple(spaced, first, repeat));

        assertEquals(
                List.of("item0", "value", "item2"), List.copyOf(schema.getProperties().keySet()));
    }

    @Test
    @DisplayName("a $ref item stays a reference to its component")
    void aRefItemStaysAReference() {
        final Schema<?> reference = new Schema<>();
        reference.set$ref("#/components/schemas/Pet");

        final Schema<?> schema = run(tuple(reference, new Schema<>()));

        assertEquals("#/components/schemas/Pet", slot(schema, "item0").get$ref());
    }

    @Test
    @DisplayName("an empty or absent prefixItems is not a tuple")
    void anEmptyPrefixItemsIsLeftAlone() {
        final Schema<?> schema = new Schema<>();
        schema.setType("array");
        schema.setPrefixItems(List.of());
        run(schema);

        assertEquals("array", schema.getType());
        assertNull(schema.getProperties());
        assertFalse(schema.getExtensions() != null
                && schema.getExtensions().containsKey(NormalizePrefixItemsRule.X_TUPLE));
    }

    @Test
    @DisplayName("a tuple nested in a property is rewritten")
    void aNestedTupleIsRewritten() {
        final Schema<?> inner = tuple(new StringSchema());
        final Schema<?> holder = new Schema<>();
        holder.addProperty("pair", inner);

        run(holder);

        assertNull(inner.getPrefixItems());
        assertEquals("object", inner.getType());
        assertEquals(List.of("item0"), List.copyOf(inner.getProperties().keySet()));
    }

    @Test
    @DisplayName("a nullable tuple keeps its null type")
    void aNullableTupleKeepsItsNullType() {
        final Schema<?> schema = tuple(new StringSchema());
        schema.setType(null);
        schema.setTypes(new LinkedHashSet<>(List.of("array", "null")));

        run(schema);

        assertEquals(Set.of("object", "null"), schema.getTypes());
    }

    /** A tuple as the parser builds it, whose collections can be copied. */
    @SuppressWarnings("rawtypes")
    private static Schema<?> parsedTuple(Schema... items) {
        final Schema<?> schema = tuple(items);
        schema.setPrefixItems(new ArrayList<>(List.of(items)));
        return schema;
    }

    private static Schema<?> titled(String title) {
        final Schema<?> schema = new Schema<>().type("number");
        schema.setTitle(title);
        return schema;
    }

    @Test
    @DisplayName("a tuple parameter is a list of the type its positions share, apart from their titles")
    void aTupleParameterIsAList() {
        final Parameter near = new Parameter().name("near").in("query")
                .schema(parsedTuple(titled("latitude"), titled("longitude")));
        final OpenAPI api = new OpenAPI().path("/shops", new PathItem().get(new Operation().addParametersItem(near)));

        rule.apply(api, Map.of(), logger);

        final Schema<?> schema = Objects.requireNonNull(near.getSchema());
        assertEquals("array", schema.getType());
        assertEquals("number", Objects.requireNonNull(schema.getItems()).getType());
        assertNull(schema.getPrefixItems());
        assertNull(schema.getProperties());
    }

    @Test
    @DisplayName("a parameter that refers to a tuple component is a list and the component stays a tuple")
    void aParameterOfATupleComponentIsAList() {
        final Schema<?> range = parsedTuple(new StringSchema(), new IntegerSchema());
        final Parameter parameter = new Parameter().name("range").in("query")
                .schema(new Schema<>().$ref("#/components/schemas/Range"));
        final OpenAPI api = new OpenAPI().components(new Components().addSchemas("Range", range))
                .path("/shops", new PathItem().addParametersItem(parameter));

        rule.apply(api, Map.of(), logger);

        final Schema<?> schema = Objects.requireNonNull(parameter.getSchema());
        assertEquals("array", schema.getType());
        assertNull(Objects.requireNonNull(schema.getItems()).getType());
        assertFalse(NormalizePrefixItemsRule.isTuple(schema));
        assertTrue(NormalizePrefixItemsRule.isTuple(range));
    }

    @Test
    @DisplayName("a tuple header, of a response or reusable, is a list")
    void aTupleHeaderIsAList() {
        final Header inline = new Header().schema(parsedTuple(new StringSchema(), new StringSchema()));
        final Header reusable = new Header().schema(parsedTuple(new StringSchema(), new StringSchema()));
        final OpenAPI api = new OpenAPI().components(new Components().addHeaders("X-Span", reusable))
                .path("/shops", new PathItem().get(new Operation().responses(new ApiResponses()
                        .addApiResponse("200", new ApiResponse().addHeaderObject("X-Range", inline)))));

        rule.apply(api, Map.of(), logger);

        for (final Header header : List.of(inline, reusable)) {
            assertEquals("array", Objects.requireNonNull(header.getSchema()).getType());
            assertEquals("string", Objects.requireNonNull(header.getSchema().getItems()).getType());
        }
    }

    @Test
    @DisplayName("a tuple is a list as a multipart body and a tuple as a JSON body")
    void aTupleBodyIsAListOnlyInMultipart() {
        final Content content = new Content()
                .addMediaType("multipart/mixed", new MediaType().schema(parsedTuple(new StringSchema())))
                .addMediaType("application/json", new MediaType().schema(parsedTuple(new StringSchema())));
        final OpenAPI api = new OpenAPI().path("/shops",
                new PathItem().post(new Operation().requestBody(new RequestBody().content(content))));

        rule.apply(api, Map.of(), logger);

        assertEquals("array", Objects.requireNonNull(content.get("multipart/mixed")).getSchema().getType());
        assertTrue(NormalizePrefixItemsRule.isTuple(
                Objects.requireNonNull(content.get("application/json")).getSchema()));
    }

    @Test
    @DisplayName("running the rule twice leaves the tuple as it was after one run")
    void aSecondRunChangesNothing() {
        final Schema<?> schema = run(tuple(new StringSchema(), new StringSchema()));
        final List<String> names = List.copyOf(schema.getProperties().keySet());

        run(schema);

        assertEquals(names, List.copyOf(schema.getProperties().keySet()));
    }

    @Test
    @DisplayName("a self-referential schema terminates")
    void selfReferenceDoesNotRecurseForever() {
        final Schema<?> node = new Schema<>();
        node.addProperty("next", node);

        run(node);
    }

    @Test
    @DisplayName("a document without components or paths is accepted")
    void anEmptyDocumentIsAccepted() {
        rule.apply(new OpenAPI(), Map.of(), logger);
    }
}
