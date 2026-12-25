package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/* Isolated: swagger-parser's OpenAPI 3.1 dereferencer is a process-wide singleton, and this
 * fixture's references to other files leaked into the petstore generations running beside it
 * (missing security schemes, a ConcurrentModificationException). */
@Isolated
class OpenApi32ParserExtensionTest {

    private static final String FIXTURE = "specs/oas32/openapi.yaml";

    private static String fixturePath() throws URISyntaxException {
        final URL url = Objects.requireNonNull(
                OpenApi32ParserExtensionTest.class.getClassLoader().getResource(FIXTURE));
        return Paths.get(url.toURI()).toString();
    }

    private static <T> T nn(@Nullable final T value) {
        return Objects.requireNonNull(value);
    }

    private static OpenAPI parse(final String location) {
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        final SwaggerParseResult result = new OpenAPIParser().readLocation(location, null, options);
        assertNotNull(result, "no parse result");
        assertNotNull(result.getOpenAPI(), () -> "no document: " + result.getMessages());
        return result.getOpenAPI();
    }

    private static MediaType mediaType(final OpenAPI api, final String path, final String code,
                                       final String type) {
        final io.swagger.v3.oas.models.PathItem item = nn(api.getPaths().get(path));
        return nn(nn(item.readOperations().get(0).getResponses().get(code)).getContent().get(type));
    }

    @Test
    @DisplayName("a 3.2.0 document loads and keeps its declared version")
    void loadsAnOpenApi32Document() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        assertAll(
                () -> assertEquals("3.2.0", api.getOpenapi()),
                () -> assertEquals("Ledger Fixture", api.getInfo().getTitle()),
                () -> assertEquals(10, api.getPaths().keySet().stream()
                        .map(OpenApi32ParserExtension::resourcePath).distinct().count()));
    }

    @Test
    @DisplayName("a document that is not YAML is left to the stock reader's syntax report")
    void unparsableSyntaxIsLeftToTheStockReader() {
        assertNull(new OpenApi32ParserExtension().readContents(
                "openapi: [unclosed\n", List.of(), new ParseOptions()));
    }

    @Test
    @DisplayName("a 3.1 document is left to the stock reader")
    void leavesOtherVersionsAlone() {
        assertNull(new OpenApi32ParserExtension().readContents(
                "openapi: 3.1.0\ninfo: {title: T, version: '1'}\npaths: {}\n", List.of(),
                new ParseOptions()));
    }

    @Test
    @DisplayName("$self moves the base URI that relative references resolve against")
    void selfSetsTheBaseUri() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final MediaType json = mediaType(api, "/ledgers/{code}", "200", "application/json");
        assertTrue(json.getSchema().getProperties() != null
                        && json.getSchema().getProperties().containsKey("balance"),
                "common.yaml was not resolved from the $self folder");
    }

    @Test
    @DisplayName("without $self the same relative reference resolves next to the document")
    void baseIsTheRetrievalLocationWithoutSelf(@TempDir final Path dir) {
        final ObjectNode root = Json.mapper().createObjectNode().put("openapi", "3.2.0");
        final String location = dir.resolve("openapi.yaml").toString();
        assertEquals(location, OpenApi32ParserExtension.baseLocation(root, location));
    }

    @Test
    @DisplayName("a relative $self resolves against the retrieval location")
    void relativeSelfResolvesAgainstTheLocation(@TempDir final Path dir) {
        final ObjectNode root = Json.mapper().createObjectNode()
                .put("openapi", "3.2.0").put("$self", "nested/api.yaml");
        assertEquals(dir.resolve("nested/api.yaml").toString(),
                OpenApi32ParserExtension.baseLocation(root, dir.resolve("openapi.yaml").toString()));
    }

    @Test
    @DisplayName("an absolute $self is the base URI as written")
    void absoluteSelfIsTheBase() {
        final ObjectNode root = Json.mapper().createObjectNode()
                .put("openapi", "3.2.0").put("$self", "https://api.example.com/specs/openapi.yaml");
        assertEquals("https://api.example.com/specs/openapi.yaml",
                OpenApi32ParserExtension.baseLocation(root, "/tmp/openapi.yaml"));
    }

    @Test
    @DisplayName("a reference to the document's own $self URI becomes a local reference")
    void referenceToSelfBecomesLocal(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                $self: https://api.example.com/specs/openapi.yaml
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    get:
                                      responses:
                                        '200':
                                          description: OK
                                          content:
                                            application/json:
                                              schema:
                                                $ref: 'https://api.example.com/specs/openapi.yaml#/components/schemas/Item'
                                components:
                                  schemas:
                                    Item:
                                      type: object
                                """,
                StandardCharsets.UTF_8);
        final OpenAPI api = parse(spec.toString());
        assertEquals("#/components/schemas/Item",
                mediaType(api, "/items", "200", "application/json").getSchema().get$ref());
    }

    @Test
    @DisplayName("a reusable Media Type Object reads like the inline one")
    void mediaTypeReferenceIsInlined() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final MediaType json = mediaType(api, "/ledgers/{code}", "200", "application/json");
        assertNotNull(json.getSchema(), "the referenced media type has no schema");
    }

    @Test
    @DisplayName("itemSchema becomes the schema of a streamed response")
    void itemSchemaIsTheStreamSchema() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        assertNotNull(mediaType(api, "/ledgers/stream", "200", "application/jsonl").getSchema(),
                "the item schema was not read");
    }

    @Test
    @DisplayName("a multipart/mixed itemSchema in the fixture is the item schema and is marked sequential")
    void fixtureMultipartItemSchemaIsMarked() throws URISyntaxException {
        final MediaType parts = mediaType(parse(fixturePath()), "/ledgers/parts", "200", "multipart/mixed");
        assertNotNull(parts.getSchema(), "the item schema was not read");
        assertEquals(true, nn(parts.getExtensions()).get("x-oas32-sequential"));
    }

    @Test
    @DisplayName("a streamed media type with both schema and itemSchema keeps the item and warns")
    void itemSchemaWinsOverSchemaOnAStream() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"get\":{\"responses\":{\"200\":"
                        + "{\"description\":\"ok\",\"content\":{\"application/x-ndjson\":"
                        + "{\"schema\":{\"type\":\"string\"},\"itemSchema\":{\"type\":\"integer\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode media = root.at("/paths/~1x/get/responses/200/content/application~1x-ndjson");
        assertEquals("integer", media.get("schema").get("type").asText());
        assertFalse(media.has("itemSchema"));
        assertEquals(1, root.get(OpenApi32ParserExtension.LOADER_WARNINGS).size());
    }

    @Test
    @DisplayName("a multipart/mixed itemSchema becomes the schema and marks the media type sequential")
    void multipartMixedItemSchemaIsMarkedSequential() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"get\":{\"responses\":{\"200\":"
                        + "{\"description\":\"ok\",\"content\":{\"multipart/mixed\":"
                        + "{\"itemSchema\":{\"type\":\"integer\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode media = root.at("/paths/~1x/get/responses/200/content/multipart~1mixed");
        assertEquals("integer", media.get("schema").get("type").asText());
        assertTrue(media.get("x-oas32-sequential").asBoolean());
    }

    @Test
    @DisplayName("dataValue and a JSON serializedValue become the example value")
    @SuppressWarnings("unchecked")
    void exampleValuesAreRead() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final MediaType body = nn(nn(api.getPaths().get("/ledgers")).getPost().getRequestBody()
                .getContent().get("application/json"));
        final io.swagger.v3.oas.models.examples.Example openingExample =
                nn(body.getExamples().get("opening"));
        final Map<String, Object> opening =
                Json.mapper().convertValue(openingExample.getValue(), Map.class);
        final Map<String, Object> closing = Json.mapper().convertValue(
                nn(body.getExamples().get("closing")).getValue(), Map.class);
        assertAll(
                () -> assertEquals("OPEN-1", opening.get("code")),
                () -> assertEquals("CLOSE-9", closing.get("code")),
                () -> assertEquals("An opening balance", openingExample.getSummary()),
                () -> assertEquals("OPEN-", nn(nn(nn(api.getPaths().get("/ledgers/stream")).getGet()
                        .getParameters().get(0).getExamples()).get("opening")).getValue()));
    }

    @Test
    @DisplayName("an explicit value wins over dataValue, and a non-JSON serializedValue is not parsed")
    void explicitValueWins() {
        final ObjectNode withValue = Json.mapper().createObjectNode().put("value", "kept");
        withValue.putObject("dataValue").put("code", "dropped");
        OpenApi32ParserExtension.rewriteExample(withValue, true);
        final ObjectNode text = Json.mapper().createObjectNode().put("serializedValue", "a=b");
        OpenApi32ParserExtension.rewriteExample(text, false);
        assertAll(
                () -> assertEquals("kept", withValue.get("value").asText()),
                () -> assertFalse(withValue.has("dataValue")),
                () -> assertFalse(text.has("value")),
                () -> assertFalse(text.has("serializedValue")));
    }

    @Test
    @DisplayName("the 3.2 fields the model cannot hold produce no parser message")
    void unmodelledFieldsAreDroppedQuietly() throws URISyntaxException {
        final SwaggerParseResult result =
                new OpenAPIParser().readLocation(fixturePath(), null, new ParseOptions());
        assertTrue(result.getMessages() == null || result.getMessages().isEmpty(),
                () -> "unexpected messages: " + result.getMessages());
    }

    @Test
    @DisplayName("server names and the nested tag fields reach the model through their carriers")
    void unmodelledFieldsAreCarried() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final io.swagger.v3.oas.models.tags.Tag audits = api.getTags().get(1);
        assertAll(
                () -> assertEquals("main-region", api.getServers().get(0).getExtensions()
                        .get(OpenApi32ParserExtension.SERVER_NAME)),
                () -> assertEquals("accounts", audits.getExtensions().get(OpenApi32ParserExtension.TAG_PARENT)),
                () -> assertEquals("nav", audits.getExtensions().get(OpenApi32ParserExtension.TAG_KIND)),
                () -> assertEquals("Account audits",
                        audits.getExtensions().get(OpenApi32ParserExtension.TAG_SUMMARY)));
    }

    @Test
    @DisplayName("a referenced parameter keeps the description written beside its reference")
    void parameterReferenceIsParsed() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final Parameter parameter = nn(api.getPaths().get("/ledgers/{code}")).getParameters().get(0);
        assertAll(
                () -> assertEquals("#/components/parameters/LedgerCode", parameter.get$ref()),
                () -> assertEquals("The code of the ledger book to read", parameter.getDescription()));
    }

    @Test
    @DisplayName("a QUERY operation and a custom method get path items of their own after their path")
    void extraMethodsAreRelocated() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final List<String> keys = List.copyOf(api.getPaths().keySet());
        final int search = keys.indexOf("/ledgers/search");
        final io.swagger.v3.oas.models.Operation query =
                nn(api.getPaths().get("/ledgers/search QUERY")).getPost();
        final io.swagger.v3.oas.models.Operation link =
                nn(api.getPaths().get("/ledgers/search LINK")).getPost();
        assertAll(
                () -> assertEquals(List.of("/ledgers/search QUERY", "/ledgers/search LINK"),
                        keys.subList(search + 1, search + 3)),
                () -> assertEquals("QUERY", OpenApi32ParserExtension.declaredMethod(query)),
                () -> assertNotNull(query.getRequestBody(), "the QUERY body was dropped"),
                () -> assertEquals("LINK", OpenApi32ParserExtension.declaredMethod(link)),
                () -> assertEquals("Ledger search",
                        nn(api.getPaths().get("/ledgers/search QUERY")).getSummary()),
                () -> assertEquals("/ledgers/search",
                        OpenApi32ParserExtension.resourcePath("/ledgers/search QUERY")),
                () -> assertNull(OpenApi32ParserExtension.declaredMethod(
                        nn(api.getPaths().get("/ledgers")).getPost())));
    }

    @Test
    @DisplayName("a multipart prefixEncoding and itemEncoding are carried and reported as not generated")
    void positionalMultipartEncodingIsCarriedWithoutWarning() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},"
                        + "\"prefixEncoding\":[{\"contentType\":\"text/plain\"}],"
                        + "\"itemEncoding\":{\"contentType\":\"image/png\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode media = root.at("/paths/~1x/post/requestBody/content/multipart~1form-data");
        assertAll(
                () -> assertTrue(media.get(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER).isArray()),
                () -> assertEquals("image/png", media.get(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER)
                        .get("contentType").asText()),
                () -> assertFalse(media.has("prefixEncoding")),
                () -> assertFalse(media.has("itemEncoding")),
                () -> assertEquals(List.of(), loaderMessages(root)));
    }

    @Test
    @DisplayName("prefixEncoding on a media type that is not multipart is reported and ignored")
    void positionalEncodingOnAJsonMediaTypeIsReported() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"application/json\":{\"schema\":{\"type\":\"array\"},"
                        + "\"itemEncoding\":{\"contentType\":\"text/plain\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        assertEquals(List.of("prefixEncoding and itemEncoding apply only to multipart media types;"
                + " the media type's positional encoding is ignored"), loaderMessages(root));
    }

    @Test
    @DisplayName("positional encoding beside encoding is reported as exclusive")
    void positionalEncodingBesideEncodingIsReported() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},"
                        + "\"encoding\":{\"a\":{\"contentType\":\"text/plain\"}},"
                        + "\"itemEncoding\":{\"contentType\":\"text/plain\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        assertEquals(List.of("encoding is exclusive with prefixEncoding and itemEncoding;"
                + " the positional encoding is ignored"), loaderMessages(root));
    }

    @Test
    @DisplayName("a multipart body without positional encoding reports nothing about it")
    void multipartWithoutPositionalEncodingIsNotReported() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"object\"},"
                        + "\"encoding\":{\"a\":{\"contentType\":\"text/plain\"}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        assertEquals(List.of(), loaderMessages(root));
    }

    @Test
    @DisplayName("a valid nested encoding is carried without a warning, as every SDK sends it (D287)")
    void nestedEncodingIsCarriedAndReported() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"array\",\"items\":{}},"
                        + "\"itemEncoding\":{\"contentType\":\"multipart/mixed\","
                        + "\"prefixEncoding\":[{\"contentType\":\"text/plain\"}]}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode item = root.at("/paths/~1x/post/requestBody/content/multipart~1form-data"
                + "/x-oas32-itemEncoding");
        assertAll(
                () -> assertEquals("text/plain", item.get(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER)
                        .get(0).get("contentType").asText()),
                () -> assertFalse(item.has("prefixEncoding")),
                () -> assertEquals(List.of(), loaderMessages(root)));
    }

    @Test
    @DisplayName("a nested encoding on a part that is not multipart is reported and not carried")
    void nestedEncodingNeedsMultipart() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"object\"},"
                        + "\"encoding\":{\"a\":{\"contentType\":\"application/json\","
                        + "\"encoding\":{\"b\":{\"contentType\":\"text/plain\"}}}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode part = root.at("/paths/~1x/post/requestBody/content/multipart~1form-data/encoding/a");
        assertAll(
                () -> assertFalse(part.has(OpenApi32ParserExtension.NESTED_ENCODING_CARRIER)),
                () -> assertEquals(List.of("nested encoding needs a multipart contentType on its part;"
                        + " the nested encoding is not generated (#69)"), loaderMessages(root)));
    }

    @Test
    @DisplayName("a nested encoding that also declares nested positions is reported and not carried")
    void nestedEncodingIsExclusiveWithNestedPositions() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"object\"},"
                        + "\"encoding\":{\"a\":{\"contentType\":\"multipart/mixed\","
                        + "\"encoding\":{\"b\":{\"contentType\":\"text/plain\"}},"
                        + "\"itemEncoding\":{\"contentType\":\"text/plain\"}}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        final JsonNode part = root.at("/paths/~1x/post/requestBody/content/multipart~1form-data/encoding/a");
        assertAll(
                () -> assertFalse(part.has(OpenApi32ParserExtension.NESTED_ENCODING_CARRIER)),
                () -> assertEquals(List.of("a nested encoding is exclusive with the nested prefixEncoding and"
                        + " itemEncoding; the nested encoding is not generated (#69)"), loaderMessages(root)));
    }

    @Test
    @DisplayName("a nested encoding that nests again is reported and not carried")
    void deeperNestingIsReported() throws IOException {
        final ObjectNode root = (ObjectNode) Json.mapper().readTree(
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/x\":{\"post\":{\"requestBody\":{\"content\":"
                        + "{\"multipart/form-data\":{\"schema\":{\"type\":\"object\"},"
                        + "\"encoding\":{\"a\":{\"contentType\":\"multipart/mixed\","
                        + "\"encoding\":{\"b\":{\"contentType\":\"multipart/mixed\","
                        + "\"encoding\":{\"c\":{\"contentType\":\"text/plain\"}}}}}}}}}}}}}");

        OpenApi32ParserExtension.toParsable(root, null);

        assertEquals(List.of("nested encoding is one level deep; deeper encoding is not generated (#69)"),
                loaderMessages(root));
    }

    private static List<String> loaderMessages(final ObjectNode root) {
        final JsonNode warnings = root.get(OpenApi32ParserExtension.LOADER_WARNINGS);
        final List<String> messages = new java.util.ArrayList<>();
        if (warnings != null) {
            warnings.forEach(warning -> messages.add(warning.get("message").asText()));
        }
        return messages;
    }

    @Test
    @DisplayName("a fixed method or an unsendable name in additionalOperations is left out and reported")
    void badAdditionalOperationsAreReported(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    additionalOperations:
                                      POST: {responses: {'204': {description: OK}}}
                                      purge: {responses: {'204': {description: OK}}}
                                      M-SEARCH: {responses: {'204': {description: OK}}}
                                      PURGE: {responses: {'204': {description: OK}}}
                                  /things:
                                    $ref: '#/components/pathItems/Things'
                                components:
                                  pathItems:
                                    Things:
                                      query: {responses: {'200': {description: OK}}}
                                """,
                StandardCharsets.UTF_8);
        final OpenAPI api = parse(spec.toString());
        final List<String> warnings = SpecWarnings.collect(api).stream()
                .map(SpecWarnings.Warning::toString)
                .filter(warning -> warning.contains("additionalOperations"))
                .collect(Collectors.toList());
        assertAll(
                () -> assertEquals(List.of("/items", "/items PURGE", "/things", "/things QUERY"),
                        List.copyOf(api.getPaths().keySet())),
                () -> assertEquals(List.of(
                        "#/paths/~1items/additionalOperations/POST: the method 'POST' has its own"
                                + " field in the path item and must not be in additionalOperations;"
                                + " the operation is ignored",
                        "#/paths/~1items/additionalOperations/purge: the method 'purge' is not"
                                + " supported: a custom method must be upper-case letters, digits"
                                + " and underscores, starting with a letter; the operation is ignored",
                        "#/paths/~1items/additionalOperations/M-SEARCH: the method 'M-SEARCH' is not"
                                + " supported: a custom method must be upper-case letters, digits"
                                + " and underscores, starting with a letter; the operation is ignored"),
                        warnings));
    }

    @Test
    @DisplayName("a form-urlencoded querystring parameter becomes an exploded form query parameter")
    void queryStringBecomesAnExplodedFormParameter() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final Parameter filter =
                nn(api.getPaths().get("/ledgers/filter")).getGet().getParameters().get(0);
        assertAll(
                () -> assertEquals("query", filter.getIn()),
                () -> assertEquals(Parameter.StyleEnum.FORM, filter.getStyle()),
                () -> assertEquals(true, filter.getExplode()),
                () -> assertNull(filter.getContent()),
                () -> assertTrue(filter.getRequired()),
                () -> assertEquals("#/components/schemas/LedgerFilter", nn(filter.getSchema()).get$ref(),
                        "the content schema was not moved to the parameter"));
    }

    @Test
    @DisplayName("a querystring parameter of another media type is left out, and mixing is reported")
    void unsupportedQueryStringsAreReported(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    parameters:
                                      - {name: limit, in: query, schema: {type: integer}}
                                    get:
                                      parameters:
                                        - $ref: '#/components/parameters/Filter'
                                      responses: {'204': {description: OK}}
                                    put:
                                      parameters:
                                        - $ref: '#/components/parameters/Path'
                                        - name: raw
                                          in: querystring
                                          content: {text/plain: {schema: {type: string}}}
                                      responses: {'204': {description: OK}}
                                components:
                                  parameters:
                                    Filter:
                                      name: filter
                                      in: querystring
                                      content:
                                        application/x-www-form-urlencoded:
                                          schema: {type: object, properties: {q: {type: string}}}
                                    Path:
                                      name: path
                                      in: querystring
                                      content: {application/jsonpath: {schema: {type: string}}}
                                """,
                StandardCharsets.UTF_8);
        final OpenAPI api = parse(spec.toString());
        final List<String> warnings = SpecWarnings.collect(api).stream()
                .map(SpecWarnings.Warning::toString).collect(Collectors.toList());
        assertAll(
                () -> assertEquals(List.of(
                        "#/components/parameters/Path: a querystring parameter is supported only"
                                + " with application/x-www-form-urlencoded content; the parameter"
                                + " is ignored",
                        "#/paths/~1items/get: a querystring parameter must not be used together"
                                + " with query parameters; both are sent",
                        "#/paths/~1items/put/parameters/1: a querystring parameter is supported"
                                + " only with application/x-www-form-urlencoded content; the"
                                + " parameter is ignored"),
                        warnings),
                () -> assertEquals(List.of(), nn(api.getPaths().get("/items")).getPut().getParameters()),
                () -> assertFalse(api.getComponents().getParameters().containsKey("Path")));
    }

    @Test
    @DisplayName("style: cookie reaches the model through its carrier and the parameter keeps form")
    void cookieStyleIsCarried() throws URISyntaxException {
        final OpenAPI api = parse(fixturePath());
        final Parameter region =
                nn(api.getPaths().get("/ledgers/files/{filePath}")).getGet().getParameters().get(1);
        assertAll(
                () -> assertEquals("cookie", region.getIn()),
                () -> assertEquals(Parameter.StyleEnum.FORM, region.getStyle()),
                () -> assertEquals(false, region.getExplode()),
                () -> assertEquals(OpenApi32ParserExtension.COOKIE_STYLE,
                        region.getExtensions().get(OpenApi32ParserExtension.PARAMETER_STYLE)));
    }

    @TestFactory
    @DisplayName("every SDK generates from the 3.2 fixture")
    Stream<DynamicTest> everySdkGeneratesFromTheFixture() {
        return ProbeGenerator.ALL_GENERATORS.stream().map(generator -> DynamicTest.dynamicTest(
                generator, () -> {
                    final String all = generate(generator);
                    assertAll(
                            () -> assertTrue(all.contains("balance"), "the $self-resolved schema is missing"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("auditledger"), "the operation is missing"),
                            () -> assertTrue(all.contains("main-region") && all.contains("spare-region"),
                                    "the server names are missing"),
                            () -> assertTrue(all.contains("One ledger book"),
                                    "the path item summary is missing"),
                            () -> assertTrue(all.contains("The code of the ledger book to read"),
                                    "the reference description override is missing"),
                            () -> assertTrue(all.contains("Account audits"),
                                    "the tag summary is missing"),
                            () -> assertTrue(all.contains("It belongs to the accounts API group."),
                                    "the tag parent is missing"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("searchledgers") && all.contains("QUERY"),
                                    "the QUERY operation is missing"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("linkledgers") && all.contains("LINK"),
                                    "the LINK operation is missing"),
                            () -> assertFalse(all.contains("search QUERY") || all.contains("search LINK"),
                                    "the internal path-item key leaked into the SDK"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("filterledgers") && all.contains("LedgerFilter"),
                                    "the querystring operation or its model is missing"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("cookiepairs"),
                                    "the style: cookie parameter is not written as cookie pairs"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("allowreservedinpath"),
                                    "the allowReserved path parameter keeps no reserved character"),
                            () -> assertTrue(all.contains("books/2024.csv"),
                                    "the single parameter example is not documented"),
                            () -> assertTrue(all.contains("OPEN-1") && all.contains("An opening balance"),
                                    "the request body example is not documented"),
                            () -> assertTrue(all.contains("https://example.com/ledgers/archived.json"),
                                    "the external example is not documented"),
                            () -> assertTrue(java.util.regex.Pattern.compile("states['\"][^\\n]{1,6}['\"][|]['\"]")
                                            .matcher(all).find(),
                                    "the encoding of a querystring property is not applied"),
                            () -> assertTrue(all.contains("application/x-ledger-cover")
                                            && all.contains("application/x-ledger-page"),
                                    "the encodings of an ordered multipart body are not sent"),
                            () -> assertTrue(all.contains("application/x-ledger-stamp") && !all.contains("item0"),
                                    "a multipart tuple is not sent as ordered parts"),
                            () -> assertTrue(all.contains("No such ledger book")
                                            && all.contains("The ledger book was shredded")
                                            && all.contains("The closed ledger book"),
                                    "a response summary of a component, an override or a reusable path item is missing"),
                            () -> assertTrue(all.contains(
                                            "https://auth.example.com/.well-known/oauth-authorization-server")
                                            && all.contains("https://auth.example.com/device"),
                                    "the metadata URL or the device flow is missing"),
                            () -> assertTrue(all.toLowerCase(java.util.Locale.ROOT).replace("_", "")
                                    .contains("dropledgerclosure"),
                                    "the operation without responses is missing"),
                            () -> assertTrue(all.contains("x-audience") && all.contains("ledger-team"),
                                    "the exposed extension is not documented"));
                }));
    }

    /** Generates one SDK from the fixture and returns the text of every file it wrote. */
    static String generate(final String generator) throws Exception {
        final Path out = Path.of("build", "oas32", generator).toAbsolutePath();
        ProbeGenerator.generate(
                generator, Map.of("skipFormatter", "true", "exposedExtensions", "x-audience"), out,
                fixturePath());
        try (Stream<Path> files = Files.walk(out)) {
            return files.filter(Files::isRegularFile)
                    .map(OpenApi32ParserExtensionTest::readQuietly)
                    .collect(Collectors.joining("\n"));
        }
    }

    private static String readQuietly(final Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    @Test
    @DisplayName("a prefixItems tuple is read as an object with one required property per index")
    void aPrefixItemsTupleBecomesAnObject() throws IOException {
        final JsonNode root = Json.mapper().readTree(
                "{\"type\":\"array\",\"items\":false,\"prefixItems\":["
                        + "{\"type\":\"number\"},{\"title\":\"label\",\"type\":\"string\"}]}");

        OpenApi32ParserExtension.rewritePrefixItems(root);

        assertEquals("object", root.get("type").asText());
        assertNull(root.get("prefixItems"));
        assertNull(root.get("items"));
        final List<String> names = new java.util.ArrayList<>();
        root.get("properties").fieldNames().forEachRemaining(names::add);
        assertEquals(List.of("item0", "label"), names);
        assertEquals("number", root.get("properties").get("item0").get("type").asText());
        assertTrue(root.get("x-generator-tuple").asBoolean());
    }

    @Test
    @DisplayName("a prefixItems inside an example value is left as data")
    void aPrefixItemsInsideAnExampleIsUntouched() throws IOException {
        final JsonNode root = Json.mapper().readTree(
                "{\"example\":{\"prefixItems\":[1]}}");

        OpenApi32ParserExtension.rewritePrefixItems(root);

        assertTrue(root.get("example").has("prefixItems"));
    }

    @Test
    @DisplayName("internal references resolve locally and never fetch the document's own $self")
    void internalReferencesDoNotFetchSelf(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                $self: https://reference.invalid/specs/openapi.yaml
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    get:
                                      responses:
                                        '200':
                                          description: OK
                                          content:
                                            application/json:
                                              schema: {$ref: '#/components/schemas/Item'}
                                components:
                                  schemas:
                                    Item:
                                      type: object
                                """,
                StandardCharsets.UTF_8);
        final SwaggerParseResult result = readMessages(spec);
        assertAll(
                () -> assertEquals(List.of(), result.getMessages()),
                () -> assertEquals("#/components/schemas/Item",
                        mediaType(nn(result.getOpenAPI()), "/items", "200", "application/json")
                                .getSchema().get$ref()));
    }

    @Test
    @DisplayName("a relative reference resolves against $self, and a reference to $self is local")
    void referencesResolveAgainstTheBase() {
        final java.net.URI base = java.net.URI.create("https://api.example.com/specs/openapi.yaml");
        assertAll(
                () -> assertEquals("https://api.example.com/specs/common.yaml#/components/schemas/C",
                        OpenApi32ParserExtension.resolveReference(
                                "common.yaml#/components/schemas/C", base)),
                () -> assertEquals("#/components/schemas/B", OpenApi32ParserExtension.resolveReference(
                        "https://api.example.com/specs/openapi.yaml#/components/schemas/B", base)),
                () -> assertEquals("#", OpenApi32ParserExtension.resolveReference(
                        "openapi.yaml", base)),
                () -> assertEquals("https://other.example.com/a.yaml#/x",
                        OpenApi32ParserExtension.resolveReference(
                                "https://other.example.com/a.yaml#/x", base)));
    }

    @Test
    @DisplayName("a file is referred to by its path, and by its URI where a path holds backslashes")
    void aReferenceToAFileIsAUri() {
        final java.net.URI file = java.net.URI.create("file:///D:/my%20specs/shared/common.yaml");
        assertAll(
                () -> assertEquals("file:/D:/my%20specs/shared/common.yaml",
                        OpenApi32ParserExtension.written(file, '\\')),
                () -> assertEquals("file:/D:/my%20specs/shared/common.yaml", OpenApi32ParserExtension.written(
                        java.net.URI.create("file:/D:/my%20specs/shared/common.yaml"), '\\')),
                () -> assertEquals("https://example.com/common.yaml", OpenApi32ParserExtension.written(
                        java.net.URI.create("https://example.com/common.yaml"), '\\')),
                () -> assertEquals("file:/D:/common.yaml",
                        OpenApi32ParserExtension.ownLocation("file:///D:/common.yaml", '\\')),
                () -> assertEquals("specs/common.yaml",
                        OpenApi32ParserExtension.ownLocation("specs/common.yaml", '/')));
    }

    @Test
    @DisplayName("query and additionalOperations of components.pathItems and webhooks are relocated")
    void pathItemsInComponentsAndWebhooksAreRelocated(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    $ref: '#/components/pathItems/Items'
                                webhooks:
                                  onItem:
                                    post: {responses: {'204': {description: OK}}}
                                    query: {operationId: hookQuery, responses: {'204': {description: OK}}}
                                    additionalOperations:
                                      REPORT: {operationId: hookReport, responses: {'204': {description: OK}}}
                                components:
                                  pathItems:
                                    Items:
                                      get: {responses: {'204': {description: OK}}}
                                      query: {operationId: itemsQuery, responses: {'204': {description: OK}}}
                                      additionalOperations:
                                        REPORT: {operationId: itemsReport, responses: {'204': {description: OK}}}
                                    Unused:
                                      query: {operationId: unusedQuery, responses: {'204': {description: OK}}}
                                """,
                StandardCharsets.UTF_8);
        final SwaggerParseResult result = readMessages(spec);
        final OpenAPI api = nn(result.getOpenAPI());
        assertAll(
                () -> assertEquals(List.of(), result.getMessages()),
                () -> assertEquals("itemsQuery", nn(api.getPaths().get("/items QUERY")).getPost()
                        .getOperationId()),
                () -> assertEquals("itemsReport", nn(api.getPaths().get("/items REPORT")).getPost()
                        .getOperationId()),
                () -> assertEquals("hookQuery", nn(api.getWebhooks().get("onItem QUERY")).getPost()
                        .getOperationId()),
                () -> assertEquals("hookReport", nn(api.getWebhooks().get("onItem REPORT"))
                        .getPost().getOperationId()),
                () -> assertNull(nn(api.getComponents().getPathItems().get("Items")).getPost()),
                () -> assertTrue(api.getComponents().getPathItems().keySet().stream()
                        .noneMatch(key -> key.contains(" "))));
    }

    @Test
    @DisplayName("a querystring parameter on a path item in components or on a webhook is rewritten")
    void querystringOnComponentPathItemsAndWebhooksIsRewritten(@TempDir final Path dir)
            throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                info: {title: T, version: '1'}
                                paths:
                                  /items:
                                    $ref: '#/components/pathItems/Items'
                                webhooks:
                                  onItem:
                                    parameters:
                                      - name: filter
                                        in: querystring
                                        content:
                                          application/x-www-form-urlencoded:
                                            schema: {type: object, properties: {q: {type: string}}}
                                    post: {responses: {'204': {description: OK}}}
                                components:
                                  pathItems:
                                    Items:
                                      parameters:
                                        - name: filter
                                          in: querystring
                                          content:
                                            application/x-www-form-urlencoded:
                                              schema: {type: object, properties: {q: {type: string}}}
                                      get: {responses: {'204': {description: OK}}}
                                """,
                StandardCharsets.UTF_8);
        final SwaggerParseResult result = readMessages(spec);
        assertEquals(List.of(), result.getMessages());
        final ObjectNode root = (ObjectNode) Yaml.mapper().readTree(Files.readString(spec));
        OpenApi32ParserExtension.toParsable(root, null);
        assertAll(
                () -> assertEquals("query", root.at("/webhooks/onItem/parameters/0/in").asText()),
                () -> assertEquals("form", root.at("/webhooks/onItem/parameters/0/style").asText()),
                () -> assertEquals("query",
                        root.at("/components/pathItems/Items/parameters/0/in").asText()),
                () -> assertEquals("form",
                        root.at("/components/pathItems/Items/parameters/0/style").asText()));
    }

    private static SwaggerParseResult readMessages(final Path spec) {
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        return new OpenAPIParser().readLocation(spec.toString(), null, options);
    }

    @Test
    @DisplayName("a document that is certainly not 3.2 is ruled out without a parse")
    void rulesOutDocumentsThatAreNot32() {
        assertAll(
                () -> assertFalse(OpenApi32ParserExtension.mayBeOpenApi32(
                        "openapi: 3.1.0\ninfo:\n  title: T\n")),
                () -> assertFalse(OpenApi32ParserExtension.mayBeOpenApi32(
                        "openapi: 3.1.0\ninfo:\n  title: T\n  description: see 3.2.0 notes\n")),
                () -> assertFalse(OpenApi32ParserExtension.mayBeOpenApi32(
                        "{\"info\": {\"x\": [1, 2]}, \"openapi\": \"3.0.3\", \"v\": \"3.2.1\"}")),
                () -> assertFalse(OpenApi32ParserExtension.mayBeOpenApi32(
                        "openapi: 3.2\ninfo:\n  title: T\n")));
    }

    @Test
    @DisplayName("a 3.2 document, or one the probe cannot read, is left to the full parse")
    void leavesTheRestToTheFullParse() {
        assertAll(
                () -> assertTrue(OpenApi32ParserExtension.mayBeOpenApi32(
                        "info:\n  title: T\nopenapi: 3.2.0\n")),
                () -> assertTrue(OpenApi32ParserExtension.mayBeOpenApi32(
                        "{\"openapi\": \"3.2.0\", \"paths\": {}}")),
                () -> assertTrue(OpenApi32ParserExtension.mayBeOpenApi32(
                        "- 3.2.0\n- not an object\n")),
                () -> assertTrue(OpenApi32ParserExtension.mayBeOpenApi32(
                        "info: [unclosed 3.2.\n")));
    }

    @Test
    @DisplayName("a 3.1 file is left to the stock reader and is not parsed by the extension")
    void doesNotParseA31File(@TempDir final Path dir) throws IOException {
        final Path spec = Files.writeString(dir.resolve("spec.yaml"),
                "openapi: 3.1.0\ninfo:\n  title: T\n  version: '1'\npaths: {}\n",
                StandardCharsets.UTF_8);
        assertNull(new OpenApi32ParserExtension().readLocation(spec.toString(), List.of(), new ParseOptions()));
        assertEquals(0, SpecDocuments.treeParses(spec));
        assertEquals("T", new OpenAPIParser().readLocation(spec.toString(), null, new ParseOptions())
                .getOpenAPI().getInfo().getTitle());
        assertEquals(0, SpecDocuments.treeParses(spec));
    }

    @Test
    @DisplayName("a 3.2 file is parsed once for the extension and the raw reader together")
    void sharesTheTreeOfA32File(@TempDir final Path dir) throws IOException {
        final Path spec = Files.writeString(dir.resolve("spec.yaml"),
                "openapi: 3.2.0\ninfo:\n  title: T\n  version: '1'\npaths: {}\n",
                StandardCharsets.UTF_8);
        final SwaggerParseResult result =
                new OpenApi32ParserExtension().readLocation(spec.toString(), List.of(), new ParseOptions());
        assertNotNull(Objects.requireNonNull(result).getOpenAPI());
        final JsonNode raw = SpecDocuments.tree(spec);
        assertAll(
                () -> assertEquals("3.2.0", Objects.requireNonNull(raw).get("openapi").asText()),
                () -> assertEquals(0, SpecDocuments.treeParses(spec)));
    }

    @Test
    @DisplayName("a 3.2 document over the 3 MB default of SnakeYAML is read as a 3.2 document")
    void readsALargeDocument(@TempDir final Path dir) throws IOException {
        final Path spec = Files.writeString(dir.resolve("spec.yaml"),
                "openapi: 3.2.0\ninfo:\n  title: T\n  version: '1'\n  description: '"
                        + "x".repeat(3_200_000) + "'\npaths: {}\n",
                StandardCharsets.UTF_8);
        final SwaggerParseResult result =
                new OpenApi32ParserExtension().readLocation(spec.toString(), List.of(), new ParseOptions());
        assertEquals("3.2.0", nn(nn(result).getOpenAPI()).getOpenapi());
    }

    /** The tree of a YAML document after the loader has rewritten it, with no other document to read. */
    private static ObjectNode rewritten(final String... lines) throws IOException {
        final ObjectNode root = (ObjectNode) Yaml.mapper().readTree(String.join("\n", lines));
        OpenApi32ParserExtension.toParsable(root, "/specs/openapi.yaml");
        return root;
    }

    @Test
    @DisplayName("a multipart array body, inline, behind a $ref or as itemSchema, is an ordered list")
    void anOrderedMultipartBodyIsAList() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /a:",
                "    post:",
                "      requestBody:",
                "        content:",
                "          multipart/mixed: {schema: {type: array, items: {type: string}}}",
                "          multipart/related: {schema: {$ref: '#/components/schemas/Parts'}}",
                "          multipart/form-data: {itemSchema: {type: integer}}",
                "components:",
                "  schemas:",
                "    Parts: {type: array, items: {type: string}}");
        final JsonNode content = root.at("/paths/~1a/post/requestBody/content");
        assertAll(
                () -> assertTrue(content.at("/multipart~1mixed/x-oas32-ordered").asBoolean()),
                () -> assertTrue(content.at("/multipart~1related/x-oas32-ordered").asBoolean()),
                () -> assertTrue(content.at("/multipart~1form-data/x-oas32-ordered").asBoolean()),
                () -> assertEquals("{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}",
                        content.at("/multipart~1form-data/schema").toString()));
    }

    @Test
    @DisplayName("a multipart tuple is a list, of the shared item type or of any value, and a named body stays an object")
    void aMultipartTupleIsAList() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /a:",
                "    post:",
                "      requestBody:",
                "        content:",
                "          multipart/mixed: {schema: {type: array, prefixItems: [{type: string}, {type: integer}]}}",
                "          multipart/related: {schema: {prefixItems: [{type: string}, {type: string}]}}",
                "          multipart/form-data: {schema: {type: object, properties: {a: {type: string}}}}",
                "          application/json: {schema: {type: array, prefixItems: [{type: string}]}}");
        final JsonNode content = root.at("/paths/~1a/post/requestBody/content");
        assertAll(
                () -> assertEquals("{\"type\":\"array\",\"items\":{}}",
                        content.at("/multipart~1mixed/schema").toString()),
                () -> assertEquals("{\"type\":\"array\",\"items\":{\"type\":\"string\"}}",
                        content.at("/multipart~1related/schema").toString()),
                () -> assertFalse(content.at("/multipart~1form-data").has("x-oas32-ordered")),
                () -> assertTrue(content.at("/application~1json/schema/properties").has("item0")));
    }

    @Test
    @DisplayName("an itemSchema of a media type no SDK streams is reported and is not the type of the body")
    void anItemSchemaThatIsNotStreamedIsReported() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /a:",
                "    get:",
                "      responses:",
                "        '200':",
                "          description: ok",
                "          content:",
                "            multipart/byteranges: {itemSchema: {type: object}}",
                "            application/vnd.acme+jsonl: {itemSchema: {type: integer}}");
        final JsonNode content = root.at("/paths/~1a/get/responses/200/content");
        assertAll(
                () -> assertEquals("{\"schema\":{\"type\":\"string\",\"format\":\"binary\"}}",
                        content.get("multipart/byteranges").toString()),
                () -> assertEquals("integer", content.at("/application~1vnd.acme+jsonl/schema/type").asText()),
                () -> assertEquals(List.of("no SDK reads the items of the media type 'multipart/byteranges'; the"
                        + " itemSchema is ignored and the body is binary"), loaderMessages(root)));
    }

    @Test
    @DisplayName("a querystring parameter takes the schema of a referenced Media Type Object")
    void aQueryStringFollowsAMediaTypeReference() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /a:",
                "    get:",
                "      parameters:",
                "        - name: q",
                "          in: querystring",
                "          content:",
                "            application/x-www-form-urlencoded: {$ref: '#/components/mediaTypes/Form'}",
                "components:",
                "  mediaTypes:",
                "    Form: {schema: {$ref: '#/components/schemas/Filter'}}",
                "  schemas:",
                "    Filter: {type: object}");
        assertEquals("#/components/schemas/Filter",
                root.at("/paths/~1a/get/parameters/0/schema/$ref").asText());
    }

    @Test
    @DisplayName("a discriminator mapping through $self is local, and a bare schema name stays a name")
    void aMappingResolvesAgainstSelf() throws IOException {
        final ObjectNode root = (ObjectNode) Yaml.mapper().readTree("""
                openapi: 3.2.0
                $self: https://api.example.com/desc/openapi.yaml
                components:
                  schemas:
                    Pet:
                      discriminator:
                        propertyName: kind
                        mapping:
                          relative: 'openapi.yaml#/components/schemas/Cat'
                          absolute: 'https://api.example.com/desc/openapi.yaml#/components/schemas/Cat'
                          local: '#/components/schemas/Cat'
                          name: Cat""");
        OpenApi32ParserExtension.toParsable(root, OpenApi32ParserExtension.baseLocation(root, null));
        final JsonNode mapping = root.at("/components/schemas/Pet/discriminator/mapping");
        assertAll(
                () -> assertEquals("#/components/schemas/Cat", mapping.get("relative").asText()),
                () -> assertEquals("#/components/schemas/Cat", mapping.get("absolute").asText()),
                () -> assertEquals("#/components/schemas/Cat", mapping.get("local").asText()),
                () -> assertEquals("Cat", mapping.get("name").asText()));
    }

    @Test
    @DisplayName("defaultMapping moves to the schema that declares it, at any depth")
    void aDefaultMappingIsCarriedByItsSchema() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "components:",
                "  schemas:",
                "    Holder:",
                "      properties:",
                "        pet:",
                "          oneOf: [{$ref: '#/components/schemas/Cat'}]",
                "          discriminator: {propertyName: kind, defaultMapping: Cat}");
        final JsonNode pet = root.at("/components/schemas/Holder/properties/pet");
        assertAll(
                () -> assertEquals("Cat", pet.get(OpenApi32ParserExtension.DEFAULT_MAPPING).asText()),
                () -> assertFalse(pet.get("discriminator").has("defaultMapping")));
    }

    @Test
    @DisplayName("a path that references another path gets its QUERY and additional operations, with their own ids")
    void aReferencedPathKeepsItsRelocatedOperations() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /search:",
                "    query: {operationId: querySearch}",
                "    additionalOperations: {LINK: {operationId: linkSearch}}",
                "  /find: {$ref: '#/paths/~1search'}",
                "  /find-again: {$ref: '#/paths/~1find'}");
        final List<String> ids = new java.util.ArrayList<>();
        root.get("paths").forEach(item -> ids.add(item.at("/post/operationId").asText()));
        final List<String> keys = new java.util.ArrayList<>();
        root.get("paths").fieldNames().forEachRemaining(keys::add);
        assertAll(
                () -> assertEquals(List.of("/search", "/search QUERY", "/search LINK", "/find", "/find QUERY",
                        "/find LINK", "/find-again", "/find-again QUERY", "/find-again LINK"), keys),
                () -> assertEquals(List.of("", "querySearch", "linkSearch", "", "findQuery", "findLink", "",
                        "findAgainQuery", "findAgainLink"), ids));
    }

    @Test
    @DisplayName("the dataValue of an example beside a parameter's content becomes its value")
    void anExampleBesideContentKeepsItsDataValue() throws IOException {
        final ObjectNode root = rewritten(
                "openapi: 3.2.0",
                "paths:",
                "  /a:",
                "    get:",
                "      parameters:",
                "        - name: at",
                "          in: query",
                "          content: {application/json: {schema: {type: object}}}",
                "          examples:",
                "            north: {dataValue: {lat: 77}}",
                "            south: {serializedValue: '{\"lat\":-77}'}");
        assertAll(
                () -> assertEquals(77, root.at("/paths/~1a/get/parameters/0/examples/north/value/lat").asInt()),
                () -> assertEquals(-77, root.at("/paths/~1a/get/parameters/0/examples/south/value/lat").asInt()));
    }

    @Test
    @DisplayName("the 3.2 constructs of a referenced document are read like the document's own")
    void constructsOfAnotherDocumentAreRead(@TempDir final Path dir) throws IOException {
        Files.writeString(dir.resolve("other.yaml"), """
                openapi: 3.2.0
                info: {title: Other, version: '1'}
                components:
                  mediaTypes:
                    CatJson: {schema: {$ref: '#/components/schemas/Cat'}}
                  responses:
                    Lines:
                      description: Lines
                      content: {application/jsonl: {itemSchema: {$ref: '#/components/schemas/Cat'}}}
                  parameters:
                    Form:
                      name: f
                      in: querystring
                      content: {application/x-www-form-urlencoded: {schema: {$ref: '#/components/schemas/Cat'}}}
                  pathItems:
                    Search:
                      query: {operationId: searchQuery, responses: {'204': {description: ok}}}
                  schemas:
                    Cat: {type: object, properties: {meow: {type: string}}}""");
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, """
                openapi: 3.2.0
                info: {title: T, version: '1'}
                paths:
                  /search: {$ref: 'other.yaml#/components/pathItems/Search'}
                  /lines:
                    get:
                      parameters: [{$ref: 'other.yaml#/components/parameters/Form'}]
                      responses: {'200': {$ref: 'other.yaml#/components/responses/Lines'}}
                  /cat:
                    get:
                      responses:
                        '200':
                          description: A cat
                          content: {application/json: {$ref: 'other.yaml#/components/mediaTypes/CatJson'}}""");
        final SwaggerParseResult result = readMessages(spec);
        final OpenAPI api = nn(result.getOpenAPI());
        final Parameter form = nn(api.getPaths().get("/lines")).getGet().getParameters().get(0);
        assertAll(
                () -> assertEquals(List.of(), result.getMessages()),
                () -> assertEquals("searchQuery",
                        nn(api.getPaths().get("/search QUERY")).getPost().getOperationId()),
                () -> assertTrue(mediaType(api, "/lines", "200", "application/jsonl").getSchema()
                        .getProperties().containsKey("meow")),
                () -> assertTrue(mediaType(api, "/cat", "200", "application/json").getSchema()
                        .getProperties().containsKey("meow")),
                () -> assertEquals("query", form.getIn()),
                () -> assertTrue(form.getSchema().getProperties().containsKey("meow")));
    }
}
