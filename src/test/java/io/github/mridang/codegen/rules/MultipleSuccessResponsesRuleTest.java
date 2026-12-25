package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MultipleSuccessResponsesRuleTest extends BaseRuleTest<MultipleSuccessResponsesRule> {

    private static ApiResponse json(Schema<?> schema) {
        return new ApiResponse()
                .description("ok")
                .content(new Content().addMediaType("application/json", new MediaType().schema(schema)));
    }

    private static Schema<?> ref(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    private static OpenAPI spec(ApiResponses responses) {
        final Operation op = new Operation().operationId("reserveStock").responses(responses);
        final Components components = new Components();
        components.addSchemas("Reservation", new ObjectSchema());
        components.addSchemas("Receipt", new ObjectSchema());
        return new OpenAPI().path("/r", new PathItem().post(op)).components(components);
    }

    private static Operation op(OpenAPI api) {
        return Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get("/r")).getPost());
    }

    private static Schema<?> schema(OpenAPI api, String name) {
        return Objects.requireNonNull(Objects.requireNonNull(api.getComponents().getSchemas()).get(name));
    }

    private static String responseRef(OpenAPI api, String code) {
        final ApiResponse response = Objects.requireNonNull(op(api).getResponses().get(code));
        final MediaType mediaType = Objects.requireNonNull(response.getContent()).get("application/json");
        return Objects.requireNonNull(Objects.requireNonNull(mediaType).getSchema().get$ref());
    }

    private static List<String> unionRefs(Schema<?> union) {
        final List<String> refs = new java.util.ArrayList<>();
        for (final Object variant : union.getOneOf()) {
            refs.add(((Schema<?>) variant).get$ref());
        }
        return refs;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, String>> mapping(OpenAPI api) {
        return (List<Map<String, String>>) Objects.requireNonNull(
                Objects.requireNonNull(op(api).getExtensions()).get(MultipleSuccessResponsesRule.X_SUCCESS_RESPONSES));
    }

    private static ApiResponse binary() {
        return new ApiResponse().description("file").content(new Content().addMediaType("application/octet-stream",
                new MediaType().schema(new StringSchema().format("binary"))));
    }

    @Test
    @DisplayName("Should make a binary success body beside a JSON one a bytes variant of the union")
    void aBinarySuccessBesideAJsonOneIsAVariant() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", binary())
                .addApiResponse("201", json(ref("Receipt"))));
        rule.apply(api, Map.of(), logger);

        assertEquals(List.of("#/components/schemas/ReserveStockResponse1", "#/components/schemas/Receipt"),
                unionRefs(schema(api, "ReserveStockResponse")));
        assertEquals("byte", schema(api, "ReserveStockResponse1").getFormat());
        assertEquals(List.of("200", "201"), mapping(api).stream().map(row -> row.get("status")).toList());
    }

    @Test
    @DisplayName("Should mark the union that holds bytes, and no other")
    void onlyAUnionThatHoldsBytesIsMarked() {
        final OpenAPI bytes = spec(new ApiResponses().addApiResponse("200", binary())
                .addApiResponse("201", json(ref("Receipt"))));
        rule.apply(bytes, Map.of(), logger);
        assertEquals(true, op(bytes).getExtensions().get(MultipleSuccessResponsesRule.X_SUCCESS_BYTES));

        final ApiResponse either = json(ref("Reservation"));
        either.getContent().addMediaType("application/octet-stream",
                new MediaType().schema(new StringSchema().format("binary")));
        final OpenAPI negotiated = spec(new ApiResponses().addApiResponse("200", either)
                .addApiResponse("202", json(ref("Receipt"))));
        rule.apply(negotiated, Map.of(), logger);
        assertFalse(op(negotiated).getExtensions().containsKey(MultipleSuccessResponsesRule.X_SUCCESS_BYTES));

        final OpenAPI schemaless = spec(new ApiResponses().addApiResponse("200", binary()).addApiResponse("202",
                new ApiResponse().description("ok")
                        .content(new Content().addMediaType("application/json", new MediaType()))));
        rule.apply(schemaless, Map.of(), logger);
        assertNull(op(schemaless).getExtensions());
    }

    @Test
    @DisplayName("Should leave two binary success bodies alone")
    void binarySuccessesWithoutAJsonOneAreLeftAlone() {
        final OpenAPI api = spec(new ApiResponses().addApiResponse("200", binary()).addApiResponse("206", binary()));
        rule.apply(api, Map.of(), logger);

        assertNull(op(api).getExtensions());
    }

    @Test
    @DisplayName("Should give each operation its own union when operations share a response component")
    void aSharedResponseComponentIsNotRewrittenInPlace() {
        final Schema<?> freeForm = new ObjectSchema();
        final ApiResponse shared = json(freeForm);
        final Operation first = new Operation().operationId("first").responses(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("202", shared));
        final Operation second = new Operation().operationId("second").responses(new ApiResponses()
                .addApiResponse("200", json(ref("Receipt")))
                .addApiResponse("202", shared));
        final Operation third = new Operation().operationId("third").responses(new ApiResponses()
                .addApiResponse("202", shared));
        final Components components = new Components();
        components.addSchemas("Reservation", new ObjectSchema());
        components.addSchemas("Receipt", new ObjectSchema());
        final OpenAPI api = new OpenAPI()
                .path("/1", new PathItem().get(first))
                .path("/2", new PathItem().get(second))
                .path("/3", new PathItem().get(third))
                .components(components);
        rule.apply(api, Map.of(), logger);

        assertEquals(List.of("#/components/schemas/Reservation", "#/components/schemas/FirstResponse2"),
                unionRefs(schema(api, "FirstResponse")));
        assertEquals(List.of("#/components/schemas/Receipt", "#/components/schemas/SecondResponse2"),
                unionRefs(schema(api, "SecondResponse")));
        assertEquals(freeForm, schema(api, "SecondResponse2"));
        assertEquals(freeForm, Objects.requireNonNull(shared.getContent().get("application/json")).getSchema());
        assertEquals(shared, third.getResponses().get("202"));
        assertNull(third.getExtensions());
    }

    @Test
    @DisplayName("Should read a success response that is a reference to a response component")
    void aReferencedResponseIsAVariant() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("202", new ApiResponse().$ref("#/components/responses/Later")));
        final ApiResponse later = json(ref("Receipt"));
        api.getComponents().addResponses("Later", later);
        rule.apply(api, Map.of(), logger);

        assertEquals(List.of("#/components/schemas/Reservation", "#/components/schemas/Receipt"),
                unionRefs(schema(api, "ReserveStockResponse")));
        assertEquals("#/components/schemas/ReserveStockResponse", responseRef(api, "202"));
        assertNull(Objects.requireNonNull(op(api).getResponses().get("202")).get$ref());
        assertEquals("#/components/schemas/Receipt",
                Objects.requireNonNull(later.getContent().get("application/json")).getSchema().get$ref());
    }

    @Test
    @DisplayName("Should leave a single 2xx schema untouched")
    void singleSuccessSchemaIsUnchanged() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("400", new ApiResponse().description("bad")));

        rule.apply(api, Map.of(), logger);

        assertNull(op(api).getExtensions());
        assertEquals("#/components/schemas/Reservation", responseRef(api, "200"));
        assertFalse(api.getComponents().getSchemas().containsKey("ReserveStockResponse"));
    }

    @Test
    @DisplayName("Should leave a no-content 2xx next to one schema untouched")
    void noContentNextToOneSchemaIsUnchanged() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("204", new ApiResponse().description("none")));

        rule.apply(api, Map.of(), logger);

        assertNull(op(api).getExtensions());
    }

    @Test
    @DisplayName("Should collapse identical schemas under two 2xx codes")
    void identicalSchemasCollapse() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("201", json(ref("Reservation"))));

        rule.apply(api, Map.of(), logger);

        assertNull(op(api).getExtensions());
        assertFalse(api.getComponents().getSchemas().containsKey("ReserveStockResponse"));
    }

    @Test
    @DisplayName("Should synthesise a oneOf union and a status mapping for two schemas")
    void twoSchemasGetUnionAndMapping() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("201", json(ref("Receipt")))
                .addApiResponse("400", new ApiResponse().description("bad")));

        rule.apply(api, Map.of(), logger);

        final Schema<?> union = schema(api, "ReserveStockResponse");
        assertEquals(List.of("#/components/schemas/Reservation", "#/components/schemas/Receipt"),
                unionRefs(union));
        assertEquals(List.of(Map.of("status", "200", "ref", "#/components/schemas/Reservation"),
                        Map.of("status", "201", "ref", "#/components/schemas/Receipt")),
                mapping(api));
        assertEquals("#/components/schemas/ReserveStockResponse",
                responseRef(api, "201"));
        assertEquals("#/components/schemas/ReserveStockResponse",
                responseRef(api, "200"));
    }

    @Test
    @DisplayName("Should keep every status code, with a shared schema as one variant")
    void sharedSchemaIsOneVariantButKeepsEveryStatus() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("202", json(ref("Reservation")))
                .addApiResponse("201", json(ref("Receipt"))));

        rule.apply(api, Map.of(), logger);

        assertEquals(List.of("200", "201", "202"), mapping(api).stream().map(m -> m.get("status")).collect(java.util.stream.Collectors.toList()));
        assertEquals(2, unionRefs(schema(api, "ReserveStockResponse")).size());
    }

    @Test
    @DisplayName("Should order by status code, not by declaration order, with a 2XX range last")
    void orderingIsDeterministic() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("2XX", json(ref("Receipt")))
                .addApiResponse("201", json(ref("Receipt")))
                .addApiResponse("200", json(ref("Reservation"))));

        rule.apply(api, Map.of(), logger);

        assertEquals(List.of("200", "201", "2XX"), mapping(api).stream().map(m -> m.get("status")).collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("#/components/schemas/Reservation", "#/components/schemas/Receipt"),
                unionRefs(schema(api, "ReserveStockResponse")));
    }

    @Test
    @DisplayName("Should hoist inline schemas into components and reuse equal ones")
    void inlineSchemasAreHoisted() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(new ObjectSchema().addProperty("a", new StringSchema())))
                .addApiResponse("201", json(new ObjectSchema().addProperty("b", new StringSchema())))
                .addApiResponse("202", json(new ObjectSchema().addProperty("a", new StringSchema()))));

        rule.apply(api, Map.of(), logger);

        assertTrue(api.getComponents().getSchemas().containsKey("ReserveStockResponse1"));
        assertTrue(api.getComponents().getSchemas().containsKey("ReserveStockResponse2"));
        assertEquals(List.of("#/components/schemas/ReserveStockResponse1",
                        "#/components/schemas/ReserveStockResponse2",
                        "#/components/schemas/ReserveStockResponse1"),
                mapping(api).stream().map(m -> m.get("ref")).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    @DisplayName("Should not overwrite an existing component named like the union")
    void unionNameAvoidsCollisions() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("201", json(ref("Receipt"))));
        api.getComponents().addSchemas("ReserveStockResponse", new ObjectSchema());

        rule.apply(api, Map.of(), logger);

        assertEquals("ReserveStockResponse2", Objects.requireNonNull(op(api).getExtensions()).get(MultipleSuccessResponsesRule.X_SUCCESS_UNION));
    }

    @Test
    @DisplayName("Should not name the union after a component that differs only in case or separators")
    void unionNameAvoidsCollisionsAcrossCaseAndSeparators() {
        final OpenAPI api = spec(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation")))
                .addApiResponse("201", json(ref("Receipt"))));
        api.getComponents().addSchemas("ReserveStockResponse", new ObjectSchema());
        op(api).setOperationId("reserve_stock");

        rule.apply(api, Map.of(), logger);

        assertEquals("Reserve_stockResponse2", Objects.requireNonNull(op(api).getExtensions()).get(MultipleSuccessResponsesRule.X_SUCCESS_UNION));
    }

    @Test
    @DisplayName("Should key the synthesised components by a name that is a valid reference, whatever the operation id holds")
    void everyReferenceTheRuleWritesResolvesForAnOperationIdWithASlash() {
        final Operation op = new Operation().operationId("repos/get-contributors~stats").responses(new ApiResponses()
                .addApiResponse("200", json(new io.swagger.v3.oas.models.media.ArraySchema().items(ref("Reservation"))))
                .addApiResponse("202", json(new ObjectSchema())));
        final Components components = new Components();
        components.addSchemas("Reservation", new ObjectSchema());
        final OpenAPI api = new OpenAPI().path("/r", new PathItem().post(op)).components(components);

        rule.apply(api, Map.of(), logger);

        final java.util.Set<String> schemas = Objects.requireNonNull(api.getComponents().getSchemas()).keySet();
        final String prefix = "#/components/schemas/";
        final String unionRef = responseRef(api, "200");
        assertTrue(unionRef.startsWith(prefix) && schemas.contains(unionRef.substring(prefix.length())), unionRef);
        for (final Object variant : schema(api, unionRef.substring(prefix.length())).getOneOf()) {
            final String ref = ((Schema<?>) variant).get$ref();
            assertTrue(schemas.contains(ref.substring(prefix.length())), ref);
        }
        for (final String key : schemas) {
            assertFalse(key.contains("/") || key.contains("~"), key);
        }
    }

    /** A map of schemas that counts how often its keys are listed. */
    @SuppressWarnings("rawtypes")
    private static final class CountingSchemas extends java.util.LinkedHashMap<String, Schema> {
        private static final long serialVersionUID = 1L;
        private int listed;

        @Override
        public java.util.Set<String> keySet() {
            listed++;
            return super.keySet();
        }
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    @DisplayName("the component names are listed once for the whole document, not for every name asked")
    void theComponentNamesAreListedOnce() {
        final CountingSchemas counting = new CountingSchemas();
        counting.put("Reservation", new ObjectSchema());
        counting.put("Receipt", new ObjectSchema());
        final Components components = new Components();
        components.setSchemas(counting);
        final OpenAPI api = new OpenAPI().components(components);
        for (int i = 0; i < 20; i++) {
            api.path("/r" + i, new PathItem().post(new Operation().operationId("reserve" + i)
                    .responses(new ApiResponses()
                            .addApiResponse("200", json(ref("Reservation")))
                            .addApiResponse("201", json(ref("Receipt"))))));
        }
        rule.apply(api, Map.of(), logger);

        assertEquals(1, counting.listed);
        for (int i = 0; i < 20; i++) {
            assertTrue(counting.containsKey("Reserve" + i + "Response"));
        }
    }

    @Test
    @DisplayName("a name another operation made earlier counts as taken, however it is spelled")
    void aNameMadeByAnEarlierOperationIsTaken() {
        final OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas("Reservation", new ObjectSchema())
                .addSchemas("Receipt", new ObjectSchema()));
        api.path("/a", new PathItem().post(new Operation().operationId("guild_search").responses(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation"))).addApiResponse("201", json(ref("Receipt"))))));
        api.path("/b", new PathItem().post(new Operation().operationId("GuildSearch").responses(new ApiResponses()
                .addApiResponse("200", json(ref("Reservation"))).addApiResponse("201", json(ref("Receipt"))))));
        rule.apply(api, Map.of(), logger);

        final java.util.Set<String> names = Objects.requireNonNull(api.getComponents().getSchemas()).keySet();
        assertTrue(names.contains("Guild_searchResponse"), names.toString());
        assertTrue(names.contains("GuildSearchResponse2"), names.toString());
    }
}
