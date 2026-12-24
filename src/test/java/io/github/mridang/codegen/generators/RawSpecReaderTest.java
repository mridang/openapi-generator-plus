package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


/**
 * Covers the raw-document reader that supplies the Response Object summary, which the parsed model
 * cannot carry.
 */
class RawSpecReaderTest {

    private static final String INLINE_TUPLE_SPEC =
            """
                                                    components:
                                                      schemas:
                                                        Letter:
                                                          type: object
                                                          properties:
                                                            kind:
                                                              type: string
                                                            route:
                                                              type: array
                                                              prefixItems:
                                                                - type: string
                                                                - type: integer
                                                    """;

    private static Path write(final Path dir, final String yaml) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, yaml);
        return spec;
    }

    @Test
    @DisplayName("the document is parsed once for all readers and read again when the file changes")
    void readsTheDocumentOnceUntilItChanges(@TempDir final Path dir) throws IOException {
        final String first = write(dir, "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      type: object\n").toString();
        final com.fasterxml.jackson.databind.JsonNode tree = RawSpecReader.read(first);
        assertSame(tree, RawSpecReader.read(first));

        final String edited = write(dir, "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      type: object\n    B:\n      type: object\n").toString();

        final com.fasterxml.jackson.databind.JsonNode again = RawSpecReader.read(edited);
        assertNotSame(tree, again);
        assertNotNull(again);
        assertEquals(2, again.get("components").get("schemas").size());
    }

    @Test
    @DisplayName("two documents read in turn each keep their own tree")
    void alternatingDocumentsEachKeepTheirTree(@TempDir final Path dir) throws IOException {
        Files.createDirectories(dir.resolve("first"));
        Files.createDirectories(dir.resolve("second"));
        final String first = write(dir.resolve("first"), "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      type: object\n").toString();
        final String second = write(dir.resolve("second"), "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      type: object\n    B:\n      type: object\n").toString();

        final com.fasterxml.jackson.databind.JsonNode firstTree = Objects.requireNonNull(RawSpecReader.read(first));
        final com.fasterxml.jackson.databind.JsonNode secondTree = Objects.requireNonNull(RawSpecReader.read(second));

        assertSame(firstTree, RawSpecReader.read(first));
        assertSame(secondTree, RawSpecReader.read(second));
        assertEquals(1, firstTree.get("components").get("schemas").size());
        assertEquals(2, secondTree.get("components").get("schemas").size());
    }

    @Test
    @DisplayName("the components that declare items and no type are named, in OpenAPI and Swagger documents")
    void namesItemsOnlyComponents(@TempDir final Path dir) throws IOException {
        assertEquals(
                Set.of("User"),
                RawSpecReader.itemsOnlyComponents(
                        write(
                                        dir,
                                        """
                openapi: 3.0.3
                components:
                  schemas:
                    User:
                      items: {type: object}
                    Ids:
                      type: array
                      items: {type: string}
                    Pet:
                      type: object
                """)
                                .toString()));
        assertEquals(
                Set.of("User"),
                RawSpecReader.itemsOnlyComponents(
                        write(
                                        dir,
                                        """
                swagger: '2.0'
                definitions:
                  User:
                    items: {type: object}
                  Pet:
                    type: object
                """)
                                .toString()));
        assertEquals(Set.of(), RawSpecReader.itemsOnlyComponents(null));
    }

    @Test
    @DisplayName("a summary on an inline response is read, keyed by the upper-case method and path")
    void readsInlineSummary(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        paths:
                          /items:
                            get:
                              responses:
                                '200':
                                  summary: Items listed
                                  description: OK
                        """);
        assertEquals(
                Map.of("GET /items", Map.of("200", "Items listed")),
                RawSpecReader.responseSummaries(spec.toString()));
    }

    @Test
    @DisplayName("a QUERY operation and a custom method are read, keyed by their method and path")
    void readsQueryAndAdditionalOperations(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        paths:
                          /items:
                            query:
                              responses:
                                '200':
                                  summary: Items found
                                  description: OK
                            additionalOperations:
                              LINK:
                                responses:
                                  '204':
                                    summary: Items linked
                                    description: OK
                        """);
        assertEquals(
                Map.of("QUERY /items", Map.of("200", "Items found"),
                        "LINK /items", Map.of("204", "Items linked")),
                RawSpecReader.responseSummaries(spec.toString()));
    }

    @Test
    @DisplayName("a default response keeps its key and a response without a summary is skipped")
    void keepsDefaultAndSkipsPlainResponses(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        paths:
                          /items:
                            post:
                              responses:
                                '201':
                                  description: Created
                                default:
                                  summary: Request failed
                        """);
        final Map<String, Map<String, String>> read =
                RawSpecReader.responseSummaries(spec.toString());
        assertEquals(Map.of("POST /items", Map.of("default", "Request failed")), read);
    }

    @Test
    @DisplayName("a blank summary is treated as no summary")
    void blankSummaryIsIgnored(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        paths:
                          /items:
                            get:
                              responses:
                                '200':
                                  summary: '   '
                                  description: OK
                        """);
        assertTrue(RawSpecReader.responseSummaries(spec.toString()).isEmpty());
    }

    private static final String REFERENCED_SUMMARIES = """
            openapi: 3.2.0
            $self: https://api.example.com/openapi.yaml
            paths:
              /items:
                get:
                  responses:
                    '200': {summary: The items, description: ok}
                    '404': {$ref: '#/components/responses/Missing'}
                    '410': {$ref: '#/components/responses/Gone'}
                    '418': {$ref: 'https://api.example.com/openapi.yaml#/components/responses/Missing'}
                    '429': {$ref: '#/components/responses/Missing', summary: Too many requests}
                    '500': {$ref: '#/components/responses/Nowhere'}
                    '502': {$ref: 'other.yaml#/components/responses/Missing'}
              /orders: {$ref: '#/components/pathItems/Orders'}
            components:
              responses:
                Missing: {summary: Nothing was found}
                Gone: {$ref: '#/components/responses/Missing', summary: It was removed}
              pathItems:
                Orders:
                  get: {responses: {'200': {summary: The orders}}}
                  additionalOperations: {LINK: {responses: {'204': {summary: Linked}}}}
            """;

    @Test
    @DisplayName("a referenced response has its target's summary, and a summary beside the reference wins")
    void referencedSummariesAreRead(@TempDir final Path dir) throws IOException {
        final Map<String, Map<String, String>> summaries =
                RawSpecReader.responseSummaries(write(dir, REFERENCED_SUMMARIES).toString());
        assertEquals(Map.of("200", "The items", "404", "Nothing was found", "410", "It was removed",
                "418", "Nothing was found", "429", "Too many requests"), summaries.get("GET /items"));
    }

    @Test
    @DisplayName("the operations of a referenced path item have their summaries")
    void referencedPathItemSummariesAreRead(@TempDir final Path dir) throws IOException {
        final Map<String, Map<String, String>> summaries =
                RawSpecReader.responseSummaries(write(dir, REFERENCED_SUMMARIES).toString());
        assertEquals(Map.of("200", "The orders"), summaries.get("GET /orders"));
        assertEquals(Map.of("204", "Linked"), summaries.get("LINK /orders"));
    }

    @Test
    @DisplayName("a document in JSON is read the same as one in YAML")
    void readsJsonDocument(@TempDir final Path dir) throws IOException {
        final Path spec =
                dir.resolve("openapi.json");
        Files.writeString(
                spec,
                "{\"openapi\":\"3.2.0\",\"paths\":{\"/items\":{\"delete\":{\"responses\":"
                        + "{\"204\":{\"summary\":\"Removed\"}}}}}}");
        final Map<String, Map<String, String>> expected = new LinkedHashMap<>();
        expected.put("DELETE /items", Map.of("204", "Removed"));
        assertEquals(expected, RawSpecReader.responseSummaries(spec.toString()));
    }

    @Test
    @DisplayName("a document with no paths yields no summaries")
    void noPathsYieldsNothing(@TempDir final Path dir) throws IOException {
        assertTrue(RawSpecReader.responseSummaries(write(dir, "openapi: 3.2.0\ninfo:\n  title: T\n").toString()).isEmpty());
    }

    @Test
    @DisplayName("a missing location yields no summaries rather than an error")
    void missingLocationYieldsNothing(@TempDir final Path dir) {
        assertTrue(RawSpecReader.responseSummaries(null).isEmpty());
        assertTrue(RawSpecReader.responseSummaries(dir.resolve("absent.yaml").toString()).isEmpty());
    }

    @Test
    @DisplayName("the summaries of several operations keep document order")
    void keepsOperationsAndCodesInOrder(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        paths:
                          /a:
                            get:
                              responses:
                                '200':
                                  summary: First
                                '404':
                                  summary: Second
                          /b:
                            put:
                              responses:
                                '200':
                                  summary: Third
                        """);
        final Map<String, Map<String, String>> read =
                RawSpecReader.responseSummaries(spec.toString());
        assertEquals(List.of("GET /a", "PUT /b"), List.copyOf(read.keySet()));
        assertEquals(List.of("200", "404"), List.copyOf(Objects.requireNonNull(read.get("GET /a")).keySet()));
    }

    @Test
    @DisplayName("the license identifier is read from the document when the model drops it")
    void readsLicenseIdentifier(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.1.0
                        info:
                          title: T
                          license:
                            name: Apache 2.0
                            identifier: Apache-2.0
                        """);
        assertEquals("Apache-2.0", RawSpecReader.licenseIdentifier(spec.toString()));
    }

    @Test
    @DisplayName("a license with no identifier yields none")
    void licenseWithoutIdentifierYieldsNothing(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(dir, "openapi: 3.1.0\ninfo:\n  license:\n    name: Acme\n");
        assertNull(RawSpecReader.licenseIdentifier(spec.toString()));
    }

    @Test
    @DisplayName("a missing location yields no license identifier")
    void missingLocationYieldsNoLicenseIdentifier() {
        assertNull(RawSpecReader.licenseIdentifier(null));
    }

    @Test
    @DisplayName("a security scheme's deprecated flag, metadata URL and device flow are read")
    void readsSecuritySchemeFields(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                        openapi: 3.2.0
                        components:
                          securitySchemes:
                            old:
                              type: http
                              scheme: basic
                              deprecated: true
                            device:
                              type: oauth2
                              oauth2MetadataUrl: https://id.example.com/.well-known/oauth-authorization-server
                              flows:
                                deviceAuthorization:
                                  deviceAuthorizationUrl: https://id.example.com/device
                                  tokenUrl: https://id.example.com/token
                                  scopes:
                                    b: B
                                    a: A
                        """);
        final Map<String, RawSpecReader.RawSecurityScheme> schemes =
                RawSpecReader.securitySchemes(spec.toString());
        final RawSpecReader.RawSecurityScheme old = Objects.requireNonNull(schemes.get("old"));
        assertTrue(old.deprecated());
        assertNull(old.oauth2MetadataUrl());
        assertTrue(!old.hasDeviceFlow());
        final RawSpecReader.RawSecurityScheme device = Objects.requireNonNull(schemes.get("device"));
        assertEquals(
                "https://id.example.com/.well-known/oauth-authorization-server",
                device.oauth2MetadataUrl());
        assertTrue(device.hasDeviceFlow());
        assertEquals("https://id.example.com/device", device.deviceAuthorizationUrl());
        assertEquals("https://id.example.com/token", device.deviceTokenUrl());
        assertNull(device.deviceRefreshUrl());
        assertEquals(List.of("b", "a"), List.copyOf(device.deviceScopes().keySet()));
    }

    @Test
    @DisplayName("a missing location yields no security scheme fields")
    void missingLocationYieldsNoSecuritySchemes() {
        assertTrue(RawSpecReader.securitySchemes(null).isEmpty());
    }

    @Test
    @DisplayName("a component written as a prefixItems tuple is read back as a positional object")
    void readsTupleComponents(@TempDir final Path dir) throws IOException {
        final Path spec =
                write(
                        dir,
                        """
                                     components:
                                       schemas:
                                         GeoPoint:
                                           type: array
                                           prefixItems:
                                             - type: number
                                             - type: string
                                     """);

        final io.swagger.v3.oas.models.media.Schema<?> point =
                java.util.Objects.requireNonNull(
                        RawSpecReader.tupleComponents(spec.toString()).get("GeoPoint"));

        assertEquals("object", point.getType());
        assertEquals(java.util.List.of("item0", "item1"), java.util.List.copyOf(point.getProperties().keySet()));
        assertEquals(true, point.getExtensions().get("x-generator-tuple"));
    }

    @Test
    @DisplayName("a tuple component the parsed model lost is taken back, and one it still has is kept")
    void restoresOnlyALostTupleComponent(@TempDir final Path dir) throws IOException {
        final String spec = write(dir, """
                components:
                  schemas:
                    Lost: {type: array, prefixItems: [{type: string}]}
                    Kept: {type: array, prefixItems: [{type: string}]}
                """).toString();
        final Schema<?> kept = new Schema<>().type("object");
        kept.addExtension("x-generator-tuple", true);
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Lost", new Schema<>().type("array"));
        schemas.put("Kept", kept);

        RawSpecReader.restoreTupleComponents(schemas, spec);

        assertEquals("object", Objects.requireNonNull(schemas.get("Lost")).getType());
        assertSame(kept, schemas.get("Kept"));
    }

    @Test
    @DisplayName("a hoisted tuple is the one the inliner made a component of, with its positions named")
    void hoistsTheTupleTheInlinerNamed(@TempDir final Path dir) throws IOException {
        final Schema<Object> letter = letterModel();
        letter.getProperties().put("route", new Schema<>().$ref("#/components/schemas/Letter_route"));
        final Schema<?> inlined = new Schema<>().type("object");
        inlined.addProperty("item0", new Schema<>().$ref("#/components/schemas/Letter_route_item0"));
        inlined.addExtension("x-generator-tuple", true);
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letter);
        schemas.put("Letter_route", inlined);

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertEquals(Set.of("Letter", "LetterRoute"), schemas.keySet());
        final Schema<?> tuple = Objects.requireNonNull(schemas.get("LetterRoute"));
        assertEquals("#/components/schemas/Letter_route_item0",
                Objects.requireNonNull(tuple.getProperties().get("item0")).get$ref());
    }

    @SuppressWarnings("rawtypes")
    private static Schema<Object> letterModel() {
        final Schema<Object> letter = new Schema<>();
        final Map<String, Schema> properties = new LinkedHashMap<>();
        properties.put("kind", new Schema<>().type("string"));
        properties.put("route", new Schema<>().type("array"));
        letter.setProperties(properties);
        return letter;
    }

    @Test
    @DisplayName("an inline tuple property is hoisted into a named component the property refers to")
    void hoistsAnInlineTupleIntoANamedComponent(@TempDir final Path dir) throws IOException {
        final Schema<Object> letter = letterModel();
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letter);

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        final Schema<?> tuple = Objects.requireNonNull(schemas.get("LetterRoute"));
        assertEquals("object", tuple.getType());
        assertEquals(List.of("item0", "item1"), List.copyOf(tuple.getProperties().keySet()));
        assertEquals(true, tuple.getExtensions().get("x-generator-tuple"));
        assertEquals("#/components/schemas/LetterRoute",
                Objects.requireNonNull(letter.getProperties().get("route")).get$ref());
        assertEquals("string", Objects.requireNonNull(letter.getProperties().get("kind")).getType());
    }

    @Test
    @DisplayName("the component the inliner made of an inline tuple is dropped for the tuple's own")
    void dropsTheInlinersComponentOfAnInlineTuple(@TempDir final Path dir) throws IOException {
        final Schema<Object> letter = letterModel();
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letter);
        schemas.put("Letter_route", new Schema<>().type("array"));

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertEquals(Set.of("Letter", "LetterRoute"), schemas.keySet());
    }

    @Test
    @DisplayName("the inliner's component stays while another schema refers to it")
    void keepsTheInlinersComponentThatIsStillReferredTo(@TempDir final Path dir) throws IOException {
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letterModel());
        schemas.put("Letter_route", new Schema<>().type("array"));
        schemas.put("Parcel", new Schema<>().addProperty("route", new Schema<>().$ref("#/components/schemas/Letter_route")));

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertTrue(schemas.containsKey("Letter_route"));
    }

    @Test
    @DisplayName("of two inliner components, the one a nested schema refers to stays and the other goes")
    void keepsOnlyTheInlinerComponentsThatAreStillReferredTo(@TempDir final Path dir) throws IOException {
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letterModel());
        schemas.put("Letter_route", new Schema<>().type("array"));
        schemas.put("Parcel", new Schema<>().addProperty("legs", new ArraySchema()
                .items(new Schema<>().$ref("#/components/schemas/Letter_route"))));
        for (int i = 0; i < 40; i++) {
            schemas.put("Filler" + i, new Schema<>().type("string"));
        }

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertTrue(schemas.containsKey("Letter_route"));
        assertTrue(schemas.containsKey("LetterRoute"));
        assertEquals(44, schemas.size());
    }

    @Test
    @DisplayName("an inline tuple whose component name is taken stays a plain property")
    void keepsAnInlineTupleWhoseComponentNameIsTaken(@TempDir final Path dir) throws IOException {
        final Schema<Object> letter = letterModel();
        final Schema<?> existing = new Schema<>().type("string");
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Letter", letter);
        schemas.put("LetterRoute", existing);

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertSame(existing, schemas.get("LetterRoute"));
        assertNull(Objects.requireNonNull(letter.getProperties().get("route")).get$ref());
    }

    @Test
    @DisplayName("an inline tuple whose owner the parsed model does not carry is not hoisted")
    void skipsAnInlineTupleWhoseOwnerIsNotInTheModel(@TempDir final Path dir) throws IOException {
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = new LinkedHashMap<>();

        RawSpecReader.hoistInlineTuples(schemas, write(dir, INLINE_TUPLE_SPEC).toString());

        assertTrue(schemas.isEmpty());
    }

    @Test
    @SuppressWarnings("NullAway")
    @DisplayName("a 3.1 $ref to a component by its $id is restored to a reference to that component")
    void restoresSchemaIdReferenceInThreeOne(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.1.0
                                info: {title: T, version: '1'}
                                paths:
                                  /pets:
                                    get:
                                      operationId: listPets
                                      responses:
                                        '200':
                                          description: ok
                                          content:
                                            application/json:
                                              schema:
                                                $ref: 'https://example.com/schemas/pet.json'
                                components:
                                  schemas:
                                    Pet:
                                      $id: https://example.com/schemas/pet.json
                                      type: object
                                      properties:
                                        name: {type: string}
                                    Owner:
                                      type: object
                                      properties:
                                        pets:
                                          type: array
                                          items:
                                            $ref: 'https://example.com/schemas/pet.json'
                                """);
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        final OpenAPI api = new io.swagger.parser.OpenAPIParser()
                .readLocation(spec.toString(), null, options).getOpenAPI();
        assertEquals(2, RawSpecReader.restoreSchemaIdReferences(api, spec.toString()));
        assertAll(
                () -> assertEquals("#/components/schemas/Pet", api.getPaths().get("/pets")
                        .getGet().getResponses().get("200").getContent()
                        .get("application/json").getSchema().get$ref()),
                () -> assertEquals("#/components/schemas/Pet", ((Schema<?>) api.getComponents()
                        .getSchemas().get("Owner").getProperties().get("pets")).getItems()
                        .get$ref()),
                () -> assertNotNull(api.getComponents().getSchemas().get("Pet")));
    }

    @Test
    @DisplayName("readers of one unchanged file share a single parse, and an edit parses it again")
    void parsesTheFileOnceForAllReaders(@TempDir final Path dir) throws IOException {
        final Path spec = write(dir, "openapi: 3.0.3\ninfo:\n  title: T\n");
        RawSpecReader.read(spec.toString());
        RawSpecReader.read(spec.toString());
        assertEquals(1, io.github.mridang.codegen.SpecDocuments.treeParses(spec));
        write(dir, "openapi: 3.0.3\ninfo:\n  title: Edited title\n");
        RawSpecReader.read(spec.toString());
        assertEquals(2, io.github.mridang.codegen.SpecDocuments.treeParses(spec));
    }

    @Test
    @DisplayName("a file that is missing or not a document gives no tree")
    void givesNoTreeForAnUnreadableFile(@TempDir final Path dir) throws IOException {
        assertNull(RawSpecReader.read(dir.resolve("missing.yaml").toString()));
        assertNull(RawSpecReader.read(write(dir, "openapi: [unclosed\n").toString()));
    }

    @Test
    @DisplayName("a defaultMapping is read from the document and from the carrier of an inline union, which is removed")
    void readsDiscriminatorDefaults(@TempDir final Path dir) throws IOException {
        final Path spec = write(dir, """
                openapi: 3.2.0
                components:
                  schemas:
                    Pet:
                      discriminator: {propertyName: kind, defaultMapping: '#/components/schemas/Cat'}
                """);
        final Schema<?> inlined = new Schema<>();
        inlined.addExtension("x-oas32-defaultMapping", "Dog");
        final OpenAPI api = new OpenAPI().schema("Holder_pet", inlined);

        assertEquals(java.util.Map.of("Pet", "Cat", "Holder_pet", "Dog"),
                RawSpecReader.discriminatorDefaults(spec.toString(), api));
        assertEquals(java.util.Map.of(), inlined.getExtensions());
    }

    @Test
    @DisplayName("an operation holds only the parameters it declares, and a missing document is null")
    void declaredOperationsKeepOnlyTheOperationsOwnParameters(@TempDir final Path dir) throws IOException {
        final Path spec = write(dir, """
                openapi: 3.0.3
                info: {title: t, version: '1'}
                paths:
                  /p:
                    parameters:
                      - {name: X-Trace, in: header, schema: {type: string}}
                    get:
                      operationId: getP
                      parameters:
                        - {name: X-Trace, in: header, schema: {type: integer}}
                      responses:
                        '204': {description: done}
                """);
        final OpenAPI declared = Objects.requireNonNull(RawSpecReader.declaredOperations(spec.toString()));
        final var item = Objects.requireNonNull(declared.getPaths().get("/p"));
        final var parameters = Objects.requireNonNull(Objects.requireNonNull(item.getGet()).getParameters());
        assertAll(
                () -> assertEquals(1, parameters.size()),
                () -> assertEquals("integer", parameters.getFirst().getSchema().getType()),
                () -> assertNull(RawSpecReader.declaredOperations(null)));
    }

    @Test
    @DisplayName("only a path item with parameters is read again, together with the reusable parameters")
    void declaredOperationsLeaveOutWhatHasNoPathLevelParameter(@TempDir final Path dir) throws IOException {
        final Path spec = write(dir, """
                openapi: 3.0.3
                info: {title: t, version: '1'}
                paths:
                  /plain:
                    get:
                      parameters:
                        - {name: q, in: query, schema: {type: string}}
                      responses:
                        '204': {description: done}
                  /shared:
                    parameters:
                      - {$ref: '#/components/parameters/Trace'}
                    get:
                      responses:
                        '204': {description: done}
                components:
                  parameters:
                    Trace: {name: X-Trace, in: header, schema: {type: string}}
                """);
        final OpenAPI declared = Objects.requireNonNull(RawSpecReader.declaredOperations(spec.toString()));
        final var shared = Objects.requireNonNull(declared.getPaths().get("/shared"));
        final var trace = Objects.requireNonNull(declared.getComponents().getParameters().get("Trace"));
        assertAll(
                () -> assertEquals(java.util.Set.of("/shared"), declared.getPaths().keySet()),
                () -> assertNull(shared.getGet().getParameters()),
                () -> assertEquals("X-Trace", trace.getName()));
    }

    @Test
    @DisplayName("a document whose path items declare no parameters is not read again")
    void declaredOperationsAreNullWithoutPathLevelParameters(@TempDir final Path dir) throws IOException {
        final Path spec = write(dir, """
                openapi: 3.0.3
                info: {title: t, version: '1'}
                paths:
                  /plain:
                    get:
                      responses:
                        '204': {description: done}
                """);
        assertNull(RawSpecReader.declaredOperations(spec.toString()));
    }
}
