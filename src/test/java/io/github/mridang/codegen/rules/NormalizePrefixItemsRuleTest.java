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
import io.swagger.v3.parser.OpenAPIV3Parser;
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

    private static OpenAPI parsed(String rest) {
        return new OpenAPIV3Parser()
                .readContents("openapi: 3.1.0\ninfo: {title: t, version: '1'}\n" + rest, null, null)
                .getOpenAPI();
    }

    @Test
    @DisplayName("a parsed tuple in the items of a property and in a response is rewritten")
    void aParsedNestedTupleIsRewritten() {
        final OpenAPI api =
                parsed(
                        """
                        paths:
                          /points:
                            get:
                              operationId: getPoint
                              responses:
                                '200':
                                  description: ok
                                  content:
                                    application/json:
                                      schema: {type: [array, 'null'], prefixItems: [{type: number}, {type: string}]}
                        components:
                          schemas:
                            Track:
                              type: object
                              properties:
                                points:
                                  type: array
                                  items: {type: array, prefixItems: [{type: number}, {type: number}]}
                        """);

        rule.apply(api, Map.of(), logger);

        final Schema<?> track = Objects.requireNonNull(api.getComponents().getSchemas().get("Track"));
        final Schema<?> point = Objects.requireNonNull(slot(track, "points").getItems());
        assertNull(point.getPrefixItems());
        assertEquals(Set.of("object"), point.getTypes());
        assertEquals(List.of("item0", "item1"), List.copyOf(point.getProperties().keySet()));
        assertEquals(true, point.getExtensions().get(NormalizePrefixItemsRule.X_TUPLE));
        final Schema<?> response = Objects.requireNonNull(Objects.requireNonNull(
                        Objects.requireNonNull(api.getPaths().get("/points")).getGet().getResponses().get("200"))
                .getContent().get("application/json")).getSchema();
        assertNull(response.getPrefixItems());
        assertEquals(Set.of("object", "null"), response.getTypes());
        assertEquals(List.of("item0", "item1"), response.getRequired());
    }

    @Test
    @DisplayName("a parsed component and its property are tuples, and multipart parts are a list")
    void aParsedComponentIsATupleAndMultipartPartsAreAList() {
        final OpenAPI api =
                parsed(
                        """
                        paths:
                          /parts:
                            post:
                              operationId: sendParts
                              requestBody:
                                content:
                                  multipart/mixed:
                                    schema: {type: array, prefixItems: [{type: string}, {type: string}]}
                              responses:
                                '204': {description: ok}
                        components:
                          schemas:
                            GeoPoint: {type: array, prefixItems: [{type: number}, {type: number}]}
                            Letter:
                              type: object
                              properties:
                                route: {type: array, prefixItems: [{type: string}, {type: integer}]}
                        """);

        rule.apply(api, Map.of(), logger);

        final Schema<?> point = Objects.requireNonNull(api.getComponents().getSchemas().get("GeoPoint"));
        final Schema<?> letter = Objects.requireNonNull(api.getComponents().getSchemas().get("Letter"));
        assertTrue(NormalizePrefixItemsRule.isTuple(point));
        assertTrue(NormalizePrefixItemsRule.isTuple(slot(letter, "route")));
        final Schema<?> parts = Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get("/parts"))
                .getPost().getRequestBody().getContent().get("multipart/mixed")).getSchema();
        assertNull(parts.getPrefixItems());
        assertEquals(Set.of("array"), parts.getTypes());
        assertEquals(Set.of("string"), Objects.requireNonNull(parts.getItems()).getTypes());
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
