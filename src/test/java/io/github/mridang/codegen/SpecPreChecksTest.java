package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Generates every SDK twice, from a construct as OpenAPI 3.1 spells it and from the spelling the
 * pipeline always knew, and compares every file. The early passes make the two the same document.
 */
class SpecPreChecksTest {

    private static final List<String> LANGUAGES = List.of("csharp", "dart", "elixir", "go", "java", "kotlin",
            "node", "php", "python", "ruby", "rust", "swift");

    private static final String HEAD = """
            openapi: 3.1.1
            info: {title: Probe, version: 1.0.0}
            servers: [{url: 'https://api.example.com'}]
            """;

    /** One operation that returns the component {@code Item}, after the components given. */
    private static String returning(final String schemas) {
        return HEAD + "paths:\n"
                + "  /items:\n"
                + "    get:\n"
                + "      operationId: getItem\n"
                + "      responses:\n"
                + "        '200':\n"
                + "          description: ok\n"
                + "          content: {application/json: {schema: {$ref: '#/components/schemas/Item'}}}\n"
                + "components:\n"
                + "  schemas:\n"
                + "    Base: {type: object, properties: {id: {type: string}}}\n"
                + schemas;
    }

    /** Every file of every SDK, generated with validation on. */
    private static Map<String, String> generate(final Path dir, final String document) throws IOException {
        Files.createDirectories(dir);
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, document);
        final Path out = dir.resolve("out");
        final List<GenerationRun.Job> jobs = LANGUAGES.stream()
                .map(language -> new GenerationRun.Job(language, language + "-plus", out.resolve(language),
                        Map.of("skipFormatter", "true")))
                .collect(Collectors.toList());
        for (LanguageOutcome outcome : GenerationRun.run(spec.toString(), jobs,
                new GenerationRun.Options().generateMetadata(false))) {
            assertTrue(outcome.ok(), () -> outcome.name() + ": " + outcome.error());
        }
        final Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(out)) {
            for (Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                files.put(out.relativize(file).toString(), Files.readString(file));
            }
        }
        assertFalse(files.isEmpty());
        return files;
    }

    private static void assertSameSdk(final Path dir, final String written, final String known) throws IOException {
        final Map<String, String> expected = generate(dir.resolve("known"), known);
        final Map<String, String> actual = generate(dir.resolve("written"), written);
        assertEquals(expected.keySet(), actual.keySet());
        for (Map.Entry<String, String> file : expected.entrySet()) {
            assertEquals(file.getValue(), actual.get(file.getKey()), file.getKey());
        }
    }

    @Test
    @DisplayName("properties and required beside a schema reference compose with it")
    void referenceSiblingsAreAnAllOf(@TempDir final Path dir) throws IOException {
        assertSameSdk(dir,
                returning("    Item: {$ref: '#/components/schemas/Base', properties: {bark: {type: string}},"
                        + " required: [bark]}\n"),
                returning("    Item: {allOf: [{$ref: '#/components/schemas/Base'}],"
                        + " properties: {bark: {type: string}}, required: [bark]}\n"));
    }

    @Test
    @DisplayName("an enum beside a reference to an enum is an enum of the values it lists")
    void enumBesideAReferenceNarrowsIt(@TempDir final Path dir) throws IOException {
        final String shade = """
                    Shade: {type: string, enum: [red, green]}
                    Item: {type: object, properties: {warm: {$ref: '#/components/schemas/Warm'}}}
                """;
        assertSameSdk(dir,
                returning(shade + "    Warm: {$ref: '#/components/schemas/Shade', enum: [red]}\n"),
                returning(shade + "    Warm: {type: string, enum: [red]}\n"));
    }

    @Test
    @DisplayName("a schema in unevaluatedProperties types the extra properties of an allOf")
    void unevaluatedPropertiesTypeTheExtras(@TempDir final Path dir) throws IOException {
        assertSameSdk(dir,
                returning("    Item: {allOf: [{$ref: '#/components/schemas/Base'}],"
                        + " unevaluatedProperties: {type: integer}}\n"),
                returning("    Item: {allOf: [{$ref: '#/components/schemas/Base'}, {type: object}],"
                        + " additionalProperties: {type: integer}}\n"));
    }

    @Test
    @DisplayName("a model whose extras a pattern or a schema types is not closed by unevaluatedProperties: false")
    void typedExtrasStayOpen(@TempDir final Path dir) throws IOException {
        final String patterns = "    Item: {type: object, properties: {id: {type: string}, typed: {$ref:"
                + " '#/components/schemas/Typed'}}, patternProperties: {'^x-': {type: string}}%s}\n"
                + "    Typed: {type: object, properties: {id: {type: string}},"
                + " additionalProperties: {type: string}%s}\n";
        assertSameSdk(dir,
                returning(patterns.replace("%s", ", unevaluatedProperties: false")),
                returning(patterns.replace("%s", "")));
    }

    @Test
    @DisplayName("a prefixItems tuple in the items of a property is the tuple model it is in a component")
    void nestedTuplesAreTupleModels(@TempDir final Path dir) throws IOException {
        final String track = "    Item: {type: object, properties: {points: {type: array, items: POINT}}}\n";
        assertSameSdk(dir,
                returning(track.replace("POINT",
                        "{type: array, prefixItems: [{type: number, format: double}, {type: string}]}")),
                returning(track.replace("POINT", "{type: object, x-generator-tuple: true,"
                        + " required: [item0, item1], additionalProperties: false,"
                        + " properties: {item0: {type: number, format: double}, item1: {type: string}}}")));
    }

    @Test
    @DisplayName("binary content without a schema or a type is what format: binary is")
    void binaryContentIsBinary(@TempDir final Path dir) throws IOException {
        final String document = HEAD + "paths:\n"
                + "  /files:\n"
                + "    post:\n"
                + "      operationId: uploadFile\n"
                + "      requestBody: {required: true, content: {application/octet-stream: {MEDIA}}}\n"
                + "      responses: {'200': {description: ok, content: {image/png: {MEDIA}}}}\n"
                + "  /profiles:\n"
                + "    post:\n"
                + "      operationId: createProfile\n"
                + "      requestBody:\n"
                + "        content:\n"
                + "          multipart/form-data:\n"
                + "            schema:\n"
                + "              type: object\n"
                + "              properties:\n"
                + "                id: {type: string}\n"
                + "                photo: {PART}\n"
                + "                pages: {type: array, items: {PART}}\n"
                + "                avatar: {TYPED contentMediaType: image/png}\n"
                + "      responses: {'204': {description: ok}}\n";
        final String binary = "type: string, format: binary";
        assertSameSdk(dir,
                document.replace("MEDIA", "").replace("PART", "").replace("TYPED ", ""),
                document.replace("MEDIA", "schema: {" + binary + "}").replace("PART", binary)
                        .replace("TYPED ", binary + ", "));
    }

    @Test
    @DisplayName("a missing responses object and boolean schemas are the empty ones")
    void missingResponsesAndBooleanSchemas(@TempDir final Path dir) throws IOException {
        final String document = HEAD + "paths:\n"
                + "  /items:\n"
                + "    post:\n"
                + "      operationId: sendItem\n"
                + "      parameters: [{name: q, in: query, schema: ANY}]\n"
                + "      requestBody: {content: {application/json: {schema: ANY}}}\n"
                + "      responses:\n"
                + "        '200':\n"
                + "          description: ok\n"
                + "          content: {application/json: {schema: {$ref: '#/components/schemas/Anything'}}}\n"
                + "    delete: {operationId: dropItem NONE}\n"
                + "components: {schemas: {Anything: ANY}}\n";
        assertSameSdk(dir,
                document.replace("ANY", "true").replace(" NONE", ""),
                document.replace("ANY", "{}").replace(" NONE", ", responses: {}"));
    }
}
