package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class StreamedMediaTypeRuleTest {

    private static final Logger SILENT = LoggerFactory.getLogger(StreamedMediaTypeRuleTest.class);

    private static <T> T nn(@Nullable final T value) {
        if (value == null) {
            throw new AssertionError("expected a value");
        }
        return value;
    }

    private static OpenAPI spec(String responseContent) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: 3.1.0\ninfo: {title: t, version: '1'}\n"
                                + "paths:\n  /x:\n    get:\n      operationId: x\n"
                                + "      responses:\n        '200':\n"
                                + "          description: ok\n          content:\n"
                                + responseContent
                                + "components:\n  schemas:\n    Order:\n      type: object\n"
                                + "      properties:\n        id: {type: integer}\n",
                        null,
                        null)
                .getOpenAPI();
    }

    private static MediaType media(OpenAPI openAPI, String mediaType) {
        final io.swagger.v3.oas.models.PathItem path = nn(nn(openAPI.getPaths()).get("/x"));
        final Operation operation = nn(path.getGet());
        final io.swagger.v3.oas.models.responses.ApiResponse response =
                nn(nn(operation.getResponses()).get("200"));
        return nn(nn(response.getContent()).get(mediaType));
    }

    private static List<String> warnings(OpenAPI openAPI) {
        final List<String> out = new ArrayList<>();
        final Logger log =
                (Logger)
                        Proxy.newProxyInstance(
                                Logger.class.getClassLoader(),
                                new Class<?>[] {Logger.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("warn") && args != null) {
                                        out.add(String.valueOf(args[0]));
                                    }
                                    return null;
                                });
        StreamedMediaTypeRule.check(openAPI, false, log);
        return out;
    }

    private static OpenAPI requestSpec(String requestContent) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: 3.1.0\ninfo: {title: t, version: '1'}\n"
                                + "paths:\n  /x:\n    post:\n      operationId: x\n"
                                + "      requestBody:\n        content:\n"
                                + requestContent
                                + "      responses:\n        '204':\n          description: ok\n"
                                + "components:\n  schemas:\n    Order:\n      type: object\n"
                                + "      properties:\n        id: {type: integer}\n",
                        null,
                        null)
                .getOpenAPI();
    }

    private static MediaType requestMedia(OpenAPI openAPI, String mediaType) {
        final io.swagger.v3.oas.models.PathItem path = nn(nn(openAPI.getPaths()).get("/x"));
        return nn(nn(nn(nn(path.getPost()).getRequestBody()).getContent()).get(mediaType));
    }

    @Test
    @DisplayName("a response that offers events and JSON Lines keeps the framing declared first, with a warning")
    void oneFramingIsKept() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/jsonl:
                                                   x-oai-itemSchema: {$ref: '#/components/schemas/Order'}
                                                 application/json-seq:
                                                   x-oai-itemSchema: {$ref: '#/components/schemas/Order'}
                                                 text/event-stream:
                                                   x-oai-itemSchema: {$ref: '#/components/schemas/Order'}
                                     """);

        final List<String> out = warnings(openAPI);

        assertEquals(1, out.size());
        assertTrue(out.get(0).contains("server-sent events"));
        assertEquals("#/components/schemas/Order", media(openAPI, "application/jsonl").getSchema().get$ref());
        assertEquals("#/components/schemas/Order", media(openAPI, "application/json-seq").getSchema().get$ref());
        final io.swagger.v3.oas.models.PathItem path = nn(nn(openAPI.getPaths()).get("/x"));
        assertFalse(nn(nn(nn(path.getGet()).getResponses().get("200")).getContent()).containsKey("text/event-stream"));
    }

    @Test
    @DisplayName("a streamed response in a reusable path item gets its item schema")
    void aReusablePathItemIsRead() {
        final OpenAPI openAPI =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.1.0
                                info: {title: t, version: '1'}
                                paths:
                                  /x: {$ref: '#/components/pathItems/Lines'}
                                components:
                                  pathItems:
                                    Lines:
                                      get:
                                        operationId: x
                                        responses:
                                          '200':
                                            description: ok
                                            content:
                                              application/jsonl:
                                                schema:
                                                  type: array
                                                  items: {$ref: '#/components/schemas/Order'}
                                  schemas:
                                    Order:
                                      type: object
                                      properties:
                                        id: {type: integer}
                                """,
                                null,
                                null)
                        .getOpenAPI();

        assertTrue(warnings(openAPI).isEmpty());
        final io.swagger.v3.oas.models.PathItem lines =
                nn(nn(openAPI.getComponents().getPathItems()).get("Lines"));
        final MediaType media = nn(nn(nn(lines.getGet().getResponses().get("200")).getContent())
                .get("application/jsonl"));
        assertEquals("#/components/schemas/Order", media.getSchema().get$ref());
    }

    @Test
    @DisplayName("a JSON Lines request body is bytes, whatever schema it declares, and a warning says so")
    void aJsonLinesRequestBodyIsBinary() {
        final OpenAPI openAPI =
                requestSpec(
                        """
                                  application/x-ndjson:
                                    schema:
                                      type: array
                                      items: {$ref: '#/components/schemas/Order'}
                                  application/json-seq:
                                    x-oai-itemSchema:
                                      $ref: '#/components/schemas/Order'
                        """);

        final List<String> out = warnings(openAPI);

        assertEquals(2, out.size());
        final MediaType lines = requestMedia(openAPI, "application/x-ndjson");
        assertEquals("binary", nn(lines.getSchema()).getFormat());
        assertEquals(java.util.Set.of("string"), lines.getSchema().getTypes());
        final MediaType records = requestMedia(openAPI, "application/json-seq");
        assertEquals("binary", nn(records.getSchema()).getFormat());
        assertTrue(records.getExtensions() == null
                || !records.getExtensions().containsKey(StreamedMediaTypeRule.ITEM_SCHEMA_EXTENSION));
    }

    @Test
    @DisplayName("a JSON request body keeps its schema")
    void aJsonRequestBodyIsLeftAlone() {
        final OpenAPI openAPI =
                requestSpec(
                        """
                                  application/json:
                                    schema:
                                      type: array
                                      items: {$ref: '#/components/schemas/Order'}
                        """);

        assertTrue(warnings(openAPI).isEmpty());
        assertEquals("#/components/schemas/Order",
                nn(requestMedia(openAPI, "application/json").getSchema().getItems()).get$ref());
    }

    @Test
    @DisplayName("an item schema beside a schema is the item and the schema is ignored with a warning")
    void itemSchemaWinsOverSchemaForJsonLines() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/x-ndjson:
                                                   schema:
                                                     type: array
                                                     items: {$ref: '#/components/schemas/Order'}
                                                   x-oai-itemSchema:
                                                     $ref: '#/components/schemas/Order'
                                     """);

        final List<String> out = warnings(openAPI);

        assertEquals(1, out.size());
        assertEquals(
                "#/components/schemas/Order",
                media(openAPI, "application/x-ndjson").getSchema().get$ref());
    }

    @Test
    @DisplayName("an item schema alone is the schema of a streamed media type, without a warning")
    void itemSchemaAloneIsTheItem() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/jsonl:
                                                   x-oai-itemSchema:
                                                     $ref: '#/components/schemas/Order'
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        assertEquals(
                "#/components/schemas/Order", media(openAPI, "application/jsonl").getSchema().get$ref());
    }

    @Test
    @DisplayName("a multipart/mixed item schema is the item and marks the media type as sequential")
    void multipartMixedItemSchemaIsMarkedSequential() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 multipart/mixed:
                                                   x-oai-itemSchema:
                                                     $ref: '#/components/schemas/Order'
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        final MediaType media = media(openAPI, "multipart/mixed");
        assertEquals("#/components/schemas/Order", media.getSchema().get$ref());
        assertEquals(true, nn(media.getExtensions()).get(StreamedMediaTypeRule.SEQUENTIAL_EXTENSION));
    }

    @Test
    @DisplayName("a multipart/mixed schema with no item schema is not marked sequential")
    void multipartMixedWithoutItemSchemaIsNotMarked() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 multipart/mixed:
                                                   schema: {$ref: '#/components/schemas/Order'}
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        assertTrue(media(openAPI, "multipart/mixed").getExtensions() == null
                || !media(openAPI, "multipart/mixed").getExtensions()
                        .containsKey(StreamedMediaTypeRule.SEQUENTIAL_EXTENSION));
    }

    @Test
    @DisplayName("a server-sent event whose data declares a JSON contentSchema carries that schema")
    void sseDataTakesTheContentSchema() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 text/event-stream:
                                                   schema:
                                                     type: object
                                                     properties:
                                                       data:
                                                         type: string
                                                         contentMediaType: application/json
                                                         contentSchema: {$ref: '#/components/schemas/Order'}
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        final Schema<?> schema = media(openAPI, "text/event-stream").getSchema();

        assertEquals("#/components/schemas/Order", schema.get$ref());
    }

    @Test
    @DisplayName("a server-sent event schema with no data property is the event data itself")
    void sseSchemaWithoutDataPropertyIsTheEventData() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 text/event-stream:
                                                   schema: {$ref: '#/components/schemas/Order'}
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        assertEquals(
                "#/components/schemas/Order", media(openAPI, "text/event-stream").getSchema().get$ref());
    }

    @Test
    @DisplayName("a server-sent event whose data has no contentSchema is a string")
    void sseDataWithoutContentSchemaIsAString() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 text/event-stream:
                                                   schema:
                                                     type: object
                                                     properties:
                                                       data: {type: string}
                                     """);

        warnings(openAPI);
        assertInstanceOf(StringSchema.class, media(openAPI, "text/event-stream").getSchema());
    }

    @Test
    @DisplayName("a server-sent event whose data is a non-JSON media type stays a string")
    void sseDataWithANonJsonContentStaysAString() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 text/event-stream:
                                                   schema:
                                                     type: object
                                                     properties:
                                                       data:
                                                         type: string
                                                         contentMediaType: text/csv
                                                         contentSchema: {$ref: '#/components/schemas/Order'}
                                     """);

        warnings(openAPI);
        assertInstanceOf(StringSchema.class, media(openAPI, "text/event-stream").getSchema());
    }

    @Test
    @DisplayName("a media type that is not streamed keeps its schema and gets no warning")
    void nonStreamedMediaTypeIsUntouched() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/json:
                                                   schema: {$ref: '#/components/schemas/Order'}
                                                   x-oai-itemSchema: {type: string}
                                     """);

        assertTrue(warnings(openAPI).isEmpty());
        assertEquals(
                "#/components/schemas/Order", media(openAPI, "application/json").getSchema().get$ref());
    }

    @Test
    @DisplayName("strict mode fails the run on a streamed media type with both schemas")
    void strictModeFailsOnBothSchemas() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/x-ndjson:
                                                   schema: {type: string}
                                                   x-oai-itemSchema: {$ref: '#/components/schemas/Order'}
                                     """);

        assertThrows(
                IllegalStateException.class,
                () -> StreamedMediaTypeRule.check(openAPI, true, SILENT));
    }

    @Test
    @DisplayName("the extension is removed from the document once it is read")
    void extensionIsRemovedAfterReading() {
        final OpenAPI openAPI =
                spec(
                        """
                                                 application/jsonl:
                                                   x-oai-itemSchema: {type: string}
                                     """);

        new StreamedMediaTypeRule().apply(openAPI, java.util.Map.of(), SILENT);

        final MediaType media = media(openAPI, "application/jsonl");
        assertFalse(media.getExtensions() != null
                && media.getExtensions().containsKey(StreamedMediaTypeRule.ITEM_SCHEMA_EXTENSION));
    }

    @Test
    @DisplayName("an array schema of a JSON Lines response is the whole content, so its items are the lines")
    void anArraySchemaReadsAsItsItems() {
        for (final String mediaType : List.of("application/jsonl", "application/json-seq", "application/a+jsonl")) {
            final OpenAPI openAPI = spec("            " + mediaType + ":\n"
                    + "              schema: {type: array, items: {$ref: '#/components/schemas/Order'}}\n");

            assertTrue(warnings(openAPI).isEmpty());
            assertEquals("#/components/schemas/Order", media(openAPI, mediaType).getSchema().get$ref());
        }
    }

    @Test
    @DisplayName("an item schema that is an array is the type of each line")
    void anArrayItemSchemaStaysAnArray() {
        final OpenAPI openAPI = spec("""
                            application/jsonl:
                              x-oai-itemSchema: {type: array, items: {type: string}}
                """);

        warnings(openAPI);
        assertTrue(media(openAPI, "application/jsonl").getSchema().getItems() != null);
    }

    /** The payload schema of an event stream whose envelope is the given YAML flow schema. */
    private static Schema<?> payload(String envelope) {
        final OpenAPI openAPI = spec("            text/event-stream:\n              schema: " + envelope + "\n");
        warnings(openAPI);
        return media(openAPI, "text/event-stream").getSchema();
    }

    private static final String TEXT_EVENT = "{type: object, properties: {data: {type: string}}}";

    private static final String ORDER_EVENT = "{type: object, properties: {data: {type: string,"
            + " contentMediaType: application/json, contentSchema: {$ref: '#/components/schemas/Order'}}}}";

    @Test
    @DisplayName("an event envelope that gets data through allOf carries the JSON payload, whichever member comes first")
    void anAllOfEnvelopeIsRecognised() {
        assertEquals("#/components/schemas/Order",
                payload("{allOf: [" + TEXT_EVENT + ", " + ORDER_EVENT + "]}").get$ref());
        assertEquals("#/components/schemas/Order",
                payload("{allOf: [" + ORDER_EVENT + ", " + TEXT_EVENT + "]}").get$ref());
    }

    @Test
    @DisplayName("a union of envelopes carries the payload they share, and a string when they differ")
    void aUnionOfEnvelopesIsRecognised() {
        assertEquals("#/components/schemas/Order",
                payload("{oneOf: [" + ORDER_EVENT + ", " + ORDER_EVENT + "]}").get$ref());
        assertEquals("string", payload("{anyOf: [" + ORDER_EVENT + ", " + TEXT_EVENT + "]}").getType());
        assertEquals(2, payload("{oneOf: [" + ORDER_EVENT + ", {$ref: '#/components/schemas/Order'}]}")
                .getOneOf().size());
    }
}
