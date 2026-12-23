package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mridang.codegen.generators.go.BetterGoCodegen;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.model.ModelMap;

/** Covers the model descriptors {@link RoundTripSchemas} hands the round-trip test (D220). */
class RoundTripSchemasTest {

    private static final String SPEC =
            """
                                       openapi: 3.1.0
                                       info: {title: t, version: '1'}
                                       paths: {}
                                       components:
                                         schemas:
                                           Base:
                                             type: object
                                             properties:
                                               kind: {type: string}
                                             discriminator:
                                               propertyName: kind
                                               mapping: {first: '#/components/schemas/First'}
                                           First:
                                             allOf:
                                               - $ref: '#/components/schemas/Base'
                                               - type: object
                                                 required: [size]
                                                 properties:
                                                   size: {type: integer, format: int32, minimum: 1, maximum: 10}
                                                   ratio: {type: number, exclusiveMinimum: 0, exclusiveMaximum: 1}
                                                   step: {type: integer, multipleOf: 5}
                                                   note: {type: [string, 'null']}
                                                   slug: {type: string, pattern: '^\\d+/[a-z]+$'}
                                                   name: {type: string, minLength: 2, maxLength: 5, pattern: '^[a-z]+$'}
                                                   when: {type: string, format: date-time}
                                                   tags: {type: array, uniqueItems: true, items: {type: string}}
                                                   loose: {type: array, items: {}}
                                                   meta: {type: object}
                                             additionalProperties: {type: integer}
                                           Colour:
                                             type: string
                                             enum: [red, green]
                                           Either:
                                             oneOf:
                                               - type: string
                                               - $ref: '#/components/schemas/Colour'
                                           Narrowed:
                                             type: object
                                             properties:
                                               kept:
                                                 allOf:
                                                   - $ref: '#/components/schemas/Colour'
                                                   - {type: string, enum: [red]}
                                               dropped:
                                                 allOf:
                                                   - $ref: '#/components/schemas/Colour'
                                                   - {type: string, not: {enum: [red]}}
                                           Names:
                                             type: array
                                             items: {type: string}
                                           Restated:
                                             type: object
                                             properties:
                                               labels:
                                                 allOf:
                                                   - $ref: '#/components/schemas/Names'
                                                   - {type: array, items: {type: string}}
                                           Wrapped:
                                             type: object
                                             allOf:
                                               - $ref: '#/components/schemas/Either'
                                           Upload:
                                             type: object
                                             required: [file]
                                             properties:
                                               file: {type: string, format: binary}
                                           Gallery:
                                             type: object
                                             required: [files]
                                             properties:
                                               files: {type: array, items: {type: string, format: binary}}\
                                       """;

    private static CodegenModel model(String name, boolean isEnum) {
        final CodegenModel model = new CodegenModel();
        model.name = name;
        model.classname = "Model" + name;
        model.isEnum = isEnum;
        return model;
    }

    private static OpenAPI document() {
        return Objects.requireNonNull(new OpenAPIV3Parser().readContents(SPEC, null, null).getOpenAPI());
    }

    private static Map<String, Object> describe() {
        return RoundTripSchemas.describe(document(), models());
    }

    private static List<ModelMap> models() {
        final CodegenModel base = model("Base", false);
        final CodegenDiscriminator discriminator = new CodegenDiscriminator();
        discriminator.setPropertyName("kind");
        discriminator.setPropertyBaseName("kind");
        final Set<CodegenDiscriminator.MappedModel> mapped = new LinkedHashSet<>();
        mapped.add(new CodegenDiscriminator.MappedModel("first", "ModelFirst"));
        discriminator.setMappedModels(mapped);
        base.discriminator = discriminator;
        final CodegenModel either = model("Either", false);
        either.oneOf = new java.util.TreeSet<>(Set.of("String", "ModelColour"));
        final List<ModelMap> models = new ArrayList<>();
        for (final CodegenModel each :
                List.of(base, model("First", false), model("Colour", true), either, model("Wrapped", false), model("Narrowed", false), model("Restated", false),
                model("Upload", false),
                        model("Gallery", false))) {
            final ModelMap entry = new ModelMap();
            entry.setModel(each);
            models.add(entry);
        }
        return models;
    }

    @Test
    @DisplayName("a description made on the pool is the one a serial run makes, and serves only its own models")
    void theDescriptionMadeOnThePoolIsTheSerialOne() {
        final AbstractBetterCodegen codegen = new BetterGoCodegen();
        codegen.setOpenAPI(document());
        final List<ModelMap> models = models();
        final Map<String, Object> serial = RoundTripSchemas.describe(document(), models);
        for (int run = 0; run < 20; run++) {
            codegen.startRoundTrips(models);
            assertEquals(serial, codegen.roundTrips(models));
        }
        codegen.startRoundTrips(models);
        final List<ModelMap> fewer = models.subList(0, 2);
        assertEquals(RoundTripSchemas.describe(document(), fewer), codegen.roundTrips(fewer));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> described, String key) {
        return (List<Map<String, Object>>) Objects.requireNonNull(described.get(key));
    }

    private static JsonNode document(Map<String, Object> described) throws Exception {
        final String encoded = list(described, "roundTripSchemaChunks")
                .stream()
                .map(chunk -> String.valueOf(chunk.get("chunk")))
                .collect(Collectors.joining());
        return new ObjectMapper().readTree(
                new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8));
    }

    private static JsonNode property(JsonNode object, String name) {
        for (final JsonNode prop : object.get("props")) {
            if (name.equals(prop.get("name").asText())) {
                return prop;
            }
        }
        throw new AssertionError("no property " + name);
    }

    @Test
    @DisplayName("a discriminated parent is a union of its mapped models, each fixing the discriminator even where it is optional")
    void aDiscriminatedParentIsAUnionOfItsMappedModels() throws Exception {
        final JsonNode document = document(describe());
        final JsonNode first = document.get("ModelFirst");
        assertAll(
                () -> assertEquals("union", document.get("ModelBase").get("t").asText()),
                () -> assertEquals("ModelFirst",
                        document.get("ModelBase").get("variants").get(0).get("name").asText()),
                () -> assertEquals("[\"first\"]",
                        property(first, "kind").get("schema").get("values").toString()),
                () -> assertTrue(property(first, "kind").get("required").asBoolean()),
                () -> assertTrue(property(first, "size").get("required").asBoolean()),
                () -> assertEquals("int", first.get("extra").get("t").asText()));
    }

    @Test
    @DisplayName("bounds, multiples, nullability and formats are carried; numbers count quarters")
    void boundsMultiplesNullabilityAndFormatsAreCarried() throws Exception {
        final JsonNode first = document(describe()).get("ModelFirst");
        assertAll(
                () -> assertEquals(1, property(first, "size").get("schema").get("min").asInt()),
                () -> assertEquals(10, property(first, "size").get("schema").get("max").asInt()),
                () -> assertEquals(1, property(first, "ratio").get("schema").get("min").asInt()),
                () -> assertEquals(3, property(first, "ratio").get("schema").get("max").asInt()),
                () -> assertEquals(5, property(first, "step").get("schema").get("mult").asInt()),
                () -> assertTrue(property(first, "note").get("schema").get("nullable").asBoolean()),
                () -> assertEquals("date-time", property(first, "when").get("schema").get("fmt").asText()),
                () -> assertTrue(property(first, "tags").get("schema").get("unique").asBoolean()),
                () -> assertEquals(0, property(first, "loose").get("schema").get("maxItems").asInt()));
    }

    /* A free-form object must get an object: a scalar in its place is refused by every typed SDK. */
    @Test
    void aFreeFormObjectIsAMapOfAnyValue() throws Exception {
        final JsonNode meta = property(document(describe()).get("ModelFirst"), "meta").get("schema");

        assertEquals("map", meta.get("t").asText());
        assertEquals("any", meta.get("values").get("t").asText());
    }

    @Test
    @DisplayName("a pattern a lowercase word cannot meet lists the candidates that match it")
    void aPatternAWordCannotMeetListsMatchingCandidates() throws Exception {
        final JsonNode first = document(describe()).get("ModelFirst");
        assertAll(
                () -> assertEquals("[\"1/abc\"]",
                        property(first, "slug").get("schema").get("choices").toString()),
                () -> assertFalse(property(first, "name").get("schema").has("choices")),
                () -> assertEquals(5, property(first, "name").get("schema").get("maxLen").asInt()));
    }

    @Test
    @DisplayName("enums list their values, a oneOf is a union and a multipart body is left out")
    void enumsUnionsAndMultipartBodies() throws Exception {
        final Map<String, Object> described = describe();
        final JsonNode document = document(described);
        final List<String> names = list(described, "roundTripModels")
                .stream()
                .map(entry -> String.valueOf(entry.get("classname")))
                .collect(Collectors.toList());
        assertAll(
                () -> assertEquals("[\"red\",\"green\"]", document.get("ModelColour").get("values").toString()),
                () -> assertEquals("union", document.get("ModelEither").get("t").asText()),
                () -> assertEquals("ModelColour",
                        document.get("ModelEither").get("variants").get(1).get("name").asText()),
                () -> assertFalse(document.has("ModelUpload")),
                () -> assertEquals(List.of("ModelBase", "ModelFirst", "ModelColour", "ModelEither", "ModelWrapped", "ModelNarrowed", "ModelRestated"), names));
    }

    @Test
    @DisplayName("a model whose required property is a list of files is a multipart body and is left out")
    void aRequiredListOfFilesIsAMultipartBody() throws Exception {
        final Map<String, Object> described = describe();
        assertAll(
                () -> assertFalse(document(described).has("ModelGallery")),
                () -> assertFalse(list(described, "roundTripModels").stream()
                        .anyMatch(entry -> "ModelGallery".equals(entry.get("classname")))));
    }

    @Test
    @DisplayName("the base64 document is split into chunks of at most 76 characters")
    void theDocumentIsSplitIntoShortChunks() {
        final List<Map<String, Object>> chunks = list(describe(), "roundTripSchemaChunks");
        assertAll(
                () -> assertTrue(chunks.size() > 1),
                () -> assertTrue(chunks.stream()
                        .allMatch(chunk -> String.valueOf(chunk.get("chunk")).length() <= RoundTripSchemas.CHUNK)),
                () -> assertTrue(Boolean.TRUE.equals(chunks.get(chunks.size() - 1).get("isLast"))),
                () -> assertFalse(Boolean.TRUE.equals(chunks.get(0).get("isLast"))));
    }

    @Test
    @DisplayName("an allOf of one union is a reference to that union, not an object with no properties")
    void anAllOfOfOneUnionIsThatUnion() throws Exception {
        final JsonNode wrapped = document(describe()).get("ModelWrapped");

        assertEquals("ref", wrapped.get("t").asText());
        assertEquals("ModelEither", wrapped.get("name").asText());
    }

    @Test
    @DisplayName("an allOf of a reference to an enum and a narrowing member holds only the values that stay")
    void anAllOfThatNarrowsAnEnumKeepsTheValuesThatStay() throws Exception {
        final JsonNode narrowed = document(describe()).get("ModelNarrowed");

        assertEquals("[\"red\"]", property(narrowed, "kept").get("schema").get("values").toString());
        assertEquals("[\"green\"]", property(narrowed, "dropped").get("schema").get("values").toString());
    }

    @Test
    @DisplayName("an allOf that restates a referenced list is drawn as a list")
    void anAllOfThatRestatesAListIsAList() throws Exception {
        final JsonNode restated = document(describe()).get("ModelRestated");

        assertEquals("array", property(restated, "labels").get("schema").get("t").asText());
    }
}
