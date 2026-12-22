package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadableDocumentTest {

    private static final String HEAD = """
            info: {title: Probe, version: 1.0.0}
            servers: [{url: 'https://api.example.com'}]
            """;

    /** Reads the document the way a run does, from a file and through the registered readers. */
    private static SwaggerParseResult read(final Path dir, final String version, final String body)
            throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, "openapi: " + version + "\n" + HEAD + body);
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveResponses(true);
        return new OpenAPIParser().readLocation(spec.toString(), null, options);
    }

    /** Reads a document in which the reader must find nothing to report. */
    private static OpenAPI readQuietly(final Path dir, final String version, final String body) throws IOException {
        final SwaggerParseResult result = read(dir, version, body);
        assertEquals(List.of(), result.getMessages());
        final OpenAPI api = result.getOpenAPI();
        assertNotNull(api);
        assertEquals(version, api.getOpenapi());
        return api;
    }

    private static ObjectNode tree(final String yaml) throws IOException {
        return (ObjectNode) Yaml.mapper().readTree(yaml);
    }

    private static <T> T nn(@Nullable final T value) {
        return Objects.requireNonNull(value);
    }

    /** The media type of the 200 response of the GET operation of a path. */
    private static MediaType ok(final OpenAPI api, final String path) {
        return nn(nn(nn(get(api, path).getResponses().get("200")).getContent()).get("application/json"));
    }

    private static Operation get(final OpenAPI api, final String path) {
        return Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get(path)).getGet());
    }

    private static final String OK = "      responses: {'204': {description: ok}}\n";

    @Test
    @DisplayName("the 3.2 fields of a security scheme do not reach the 3.1 reader")
    void securitySchemeFieldsAreRemoved(@TempDir final Path dir) throws IOException {
        final OpenAPI api = readQuietly(dir, "3.2.0", """
                paths: {}
                components:
                  securitySchemes:
                    old: {type: http, scheme: basic, deprecated: true}
                    login:
                      type: oauth2
                      oauth2MetadataUrl: https://auth.example.com/.well-known/oauth-authorization-server
                      flows:
                        deviceAuthorization:
                          deviceAuthorizationUrl: https://auth.example.com/device
                          tokenUrl: https://auth.example.com/token
                          scopes: {read: Read}
                """);
        assertEquals(2, nn(api.getComponents()).getSecuritySchemes().size());
    }

    @Test
    @DisplayName("the server names and response summaries of a reusable path item are read quietly")
    void reusablePathItemsAreVisited(@TempDir final Path dir) throws IOException {
        final OpenAPI api = readQuietly(dir, "3.2.0", """
                paths:
                  /items: {$ref: '#/components/pathItems/Items'}
                components:
                  pathItems:
                    Items:
                      servers: [{url: 'https://backup.example.com', name: backup}]
                      get:
                        operationId: listItems
                        responses:
                          '200': {summary: The items, description: ok}
                """);
        assertEquals(Map.of(OpenApi32ParserExtension.SERVER_NAME, "backup"), nn(nn(api.getComponents())
                .getPathItems().get("Items")).getServers().get(0).getExtensions());
    }

    @Test
    @DisplayName("a callback, a webhook and a link that use 3.2 fields are read quietly")
    void ignoredConstructsAreVisited(@TempDir final Path dir) throws IOException {
        readQuietly(dir, "3.2.0", """
                webhooks:
                  created:
                    servers: [{url: 'https://hooks.example.com', name: hooks}]
                    post: {operationId: created, responses: {'204': {summary: Taken}}}
                paths:
                  /items:
                    post:
                      operationId: addItem
                      callbacks:
                        done:
                          '{$request.body#/url}':
                            query: {responses: {'204': {description: ok}}}
                            additionalOperations: {LINK: {responses: {'204': {description: ok}}}}
                            post:
                              servers: [{url: 'https://hooks.example.com', name: hooks}]
                              parameters:
                                - in: querystring
                                  name: q
                                  content: {application/x-www-form-urlencoded: {schema: {type: object}}}
                              responses: {'204': {summary: Taken, description: ok}}
                      responses:
                        '200':
                          description: ok
                          links:
                            next: {operationId: addItem, server: {url: 'https://api.example.com', name: main}}
                """);
    }

    @Test
    @DisplayName("nested encodings the SDKs do not send, example values and xml node types are read quietly")
    void mediaTypeFieldsAreRemoved(@TempDir final Path dir) throws IOException {
        readQuietly(dir, "3.2.0", "paths:\n"
                + "  /items:\n"
                + "    post:\n"
                + "      operationId: addItem\n"
                + "      parameters:\n"
                + "        - in: query\n"
                + "          name: filter\n"
                + "          content:\n"
                + "            application/json:\n"
                + "              schema: {type: string}\n"
                + "              examples: {one: {dataValue: a, serializedValue: '\"a\"'}}\n"
                + "      requestBody:\n"
                + "        content:\n"
                + "          multipart/form-data:\n"
                + "            schema:\n"
                + "              type: object\n"
                + "              properties:\n"
                + "                part: {type: object, xml: {nodeType: element}}\n"
                + "            encoding:\n"
                + "              part: {contentType: application/json, encoding: {inner: {contentType: text/plain}}}\n"
                + OK
                + "components:\n"
                + "  schemas:\n"
                + "    Item: {type: object, properties: {id: {type: string, xml: {nodeType: attribute}}}}\n");
    }

    @Test
    @DisplayName("a media type that refers to one of a reusable response has its schema")
    void mediaTypeReferenceOutsideMediaTypesIsFollowed(@TempDir final Path dir) throws IOException {
        final OpenAPI api = readQuietly(dir, "3.2.0", """
                paths:
                  /items:
                    get:
                      operationId: getItem
                      responses:
                        '200':
                          description: ok
                          content:
                            application/json: {$ref: '#/components/responses/Shared/content/application~1json'}
                components:
                  responses:
                    Shared: {description: ok, content: {application/json: {schema: {type: integer}}}}
                """);
        assertEquals("integer", ok(api, "/items").getSchema().getTypes().iterator().next());
    }

    @Test
    @DisplayName("a media type reference that points at nothing is reported and does not stop the run")
    void danglingMediaTypeReferenceIsReported(@TempDir final Path dir) throws IOException {
        final OpenAPI api = readQuietly(dir, "3.2.0", """
                paths:
                  /items:
                    get:
                      operationId: getItem
                      responses:
                        '200': {description: ok, content: {application/json: {$ref: '#/components/responses/No'}}}
                """);
        assertEquals(List.of("#/paths/~1items/get/responses/200/content/application~1json"), pointers(api));
    }

    private static List<String> pointers(final OpenAPI api) {
        return SpecWarnings.collect(api).stream().map(SpecWarnings.Warning::getPointer).collect(Collectors.toList());
    }

    @Test
    @DisplayName("a field that no version of the specification knows is still reported")
    void unknownFieldsAreStillReported(@TempDir final Path dir) throws IOException {
        final List<String> messages = read(dir, "3.2.0", """
                paths: {}
                components: {securitySchemes: {basic: {type: http, scheme: basic, schema: wrong}}}
                """).getMessages();
        assertEquals(List.of("attribute components.securitySchemes.basic.schema is unexpected"), messages);
    }

    @Test
    @DisplayName("a 3.2 response needs no description, and one in 3.1 does")
    void responseWithoutDescription(@TempDir final Path dir) throws IOException {
        final String body = """
                paths:
                  /items:
                    get:
                      operationId: listItems
                      responses:
                        '200': {content: {application/json: {schema: {type: string}}}}
                        '404': {$ref: '#/components/responses/Missing'}
                components: {responses: {Missing: {headers: {X-Id: {schema: {type: string}}}}}}
                """;
        final OpenAPI api = readQuietly(dir, "3.2.0", body);
        assertEquals("", nn(get(api, "/items").getResponses().get("200")).getDescription());
        assertFalse(read(dir, "3.1.1", body).getMessages().isEmpty());
    }

    @Test
    @DisplayName("an operation with no responses is read quietly")
    void operationWithoutResponses(@TempDir final Path dir) throws IOException {
        for (final String version : List.of("3.1.1", "3.2.0")) {
            final OpenAPI api = readQuietly(dir, version, "paths: {/items: {get: {operationId: getItem}}}\n");
            assertTrue(get(api, "/items").getResponses().isEmpty());
        }
    }

    @Test
    @DisplayName("a boolean schema is the empty schema, or one that nothing matches, in every position")
    void booleanSchemas(@TempDir final Path dir) throws IOException {
        for (final String version : List.of("3.1.1", "3.2.0")) {
            final OpenAPI api = readQuietly(dir, version, """
                    paths:
                      /items:
                        get:
                          operationId: getItem
                          parameters: [{name: q, in: query, schema: true}]
                          requestBody: {content: {application/json: {schema: true}}}
                          responses:
                            '200':
                              description: ok
                              headers: {X-Any: {schema: true}}
                              content: {application/json: {schema: {$ref: '#/components/schemas/Anything'}}}
                    components:
                      schemas:
                        Anything: true
                        Nothing: false
                    """);
            final Operation operation = get(api, "/items");
            assertAll(
                    () -> assertNotNull(operation.getParameters().get(0).getSchema()),
                    () -> assertNotNull(nn(operation.getRequestBody().getContent().get("application/json")).getSchema()),
                    () -> assertEquals("#/components/schemas/Anything", ok(api, "/items").getSchema().get$ref()),
                    () -> assertNotNull(nn(api.getComponents()).getSchemas().get("Anything")),
                    () -> assertNotNull(nn(nn(api.getComponents()).getSchemas().get("Nothing")).getNot()));
        }
    }

    @Test
    @DisplayName("a 3.1 document that is read again still finds the documents beside it")
    void rereadKeepsRelativeReferences(@TempDir final Path dir) throws IOException {
        Files.writeString(dir.resolve("common.yaml"),
                "components: {schemas: {Item: {type: object, properties: {id: {type: string}}}}}\n");
        final OpenAPI api = readQuietly(dir, "3.1.1", "paths:\n"
                + "  /items:\n"
                + "    get: {operationId: getItem}\n"
                + "    post:\n"
                + "      operationId: addItem\n"
                + "      requestBody:\n"
                + "        content: {application/json: {schema: {$ref: 'common.yaml#/components/schemas/Item'}}}\n"
                + OK);
        assertTrue(nn(nn(api.getPaths().get("/items")).getPost().getRequestBody()
                .getContent().get("application/json")).getSchema().getProperties().containsKey("id"));
    }

    @Test
    @DisplayName("a requirement that names its scheme by URI names the component")
    void securityRequirementsByUri(@TempDir final Path dir) throws IOException {
        final OpenAPI api = readQuietly(dir, "3.2.0", "security: [{'openapi.yaml#/components/securitySchemes/basic%2Dauth': []}]\n"
                + "paths:\n"
                + "  /items:\n"
                + "    get:\n"
                + "      operationId: listItems\n"
                + "      security: [{'#/components/securitySchemes/bearer': [read]}]\n"
                + OK
                + "    query:\n"
                + "      operationId: findItems\n"
                + "      security: [{'./openapi.yaml#/components/securitySchemes/bearer': []}]\n"
                + OK
                + "components:\n"
                + "  securitySchemes:\n"
                + "    bearer: {type: http, scheme: bearer}\n"
                + "    basic-auth: {type: http, scheme: basic}\n");
        assertAll(
                () -> assertEquals(List.of(Map.of("basic-auth", List.of())), api.getSecurity()),
                () -> assertEquals(List.of(Map.of("bearer", List.of("read"))), get(api, "/items").getSecurity()),
                () -> assertEquals(List.of(Map.of("bearer", List.of())),
                        Objects.requireNonNull(api.getPaths().get("/items QUERY")).getPost().getSecurity()),
                () -> assertEquals(List.of(), pointers(api)));
    }

    @Test
    @DisplayName("a component whose name is the key wins over the URI the key also is")
    void componentNameWinsOverUri() throws IOException {
        final ObjectNode root = tree("""
                security: [{'#/components/securitySchemes/b': []}]
                components: {securitySchemes: {'#/components/securitySchemes/b': {}, b: {}}}
                """);
        ReadableDocument.adapt(root, true, null, root.arrayNode());
        assertTrue(root.get("security").get(0).has("#/components/securitySchemes/b"));
    }

    @Test
    @DisplayName("a requirement that names no scheme of the document is reported with its pointer")
    void unknownSecurityRequirementsAreReported() throws IOException {
        final ObjectNode root = tree("""
                security: [{missing: []}]
                paths:
                  /items:
                    get: {security: [{}, {'other.yaml#/components/securitySchemes/bearer': []}]}
                  '/items QUERY':
                    post: {x-oas32-method: QUERY, security: [{'#/components/securitySchemes/no': []}]}
                components: {securitySchemes: {bearer: {type: http, scheme: bearer}}}
                """);
        final ArrayNode warnings = root.arrayNode();
        ReadableDocument.adapt(root, true, URI.create("file:/spec/openapi.yaml"), warnings);
        assertEquals(List.of("#/security/0", "#/paths/~1items/get/security/1", "#/paths/~1items/query/security/0"),
                StreamSupport.stream(warnings.spliterator(), false)
                        .map(warning -> warning.get("pointer").asText()).collect(Collectors.toList()));
    }
}
