package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.config.CodegenConfiguratorUtils;

class InMemoryGeneratorTest {

    private static final Path PETSTORE = Path.of("src/spec/resources/specs/petstore/openapi.yaml");

    private static final Map<String, String> OPTIONS =
            Map.of("generateTests", "true", "generateExamples", "true", "validateSpec", "false");

    private static final String SMALL = """
            openapi: 3.0.3
            info:
              title: Small
              version: 1.0.0
            paths:
              /things:
                get:
                  operationId: listThings
                  responses:
                    '200':
                      description: The things
                      content:
                        application/json:
                          schema:
                            type: array
                            items:
                              $ref: '#/components/schemas/Thing'
            components:
              schemas:
                Thing:
                  type: object
                  properties:
                    name:
                      type: string
            """;

    private static final String OTHERS = """
              /others:
                get:
                  operationId: listOthers
                  responses:
                    '204':
                      description: none
            """;

    private static final String SWAGGER_20 = """
            swagger: '2.0'
            info:
              title: Old
              version: '1'
            host: example.com
            paths:
              /a:
                get:
                  operationId: getA
                  responses:
                    '204':
                      description: ok
            """;

    /** What a run of the command line writes to the disk for the same document and options, formatter skipped. */
    private static SortedMap<String, byte[]> onDisk(Path spec, String language, Map<String, String> options, Path out)
            throws IOException {
        final Map<String, Object> properties = new HashMap<>(options);
        properties.remove("validateSpec");
        properties.put("skipFormatter", "true");
        final LanguageOutcome outcome = GenerationRun.run(spec.toString(),
                List.of(new GenerationRun.Job(language, language + "-plus", out, properties)),
                new GenerationRun.Options().validateSpec(false)).get(0);
        assertTrue(outcome.ok(), outcome.firstErrorLine());
        return filesIn(out);
    }

    private static SortedMap<String, byte[]> filesIn(Path out) throws IOException {
        final SortedMap<String, byte[]> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(out)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(out.relativize(file).toString(), Files.readAllBytes(file));
            }
        }
        return files;
    }

    private static void assertSameFiles(Map<String, byte[]> expected, Map<String, byte[]> actual) {
        assertFalse(expected.isEmpty());
        assertEquals(expected.keySet(), actual.keySet());
        expected.forEach((name, content) -> assertArrayEquals(content, actual.get(name), name));
    }

    @TestFactory
    Stream<DynamicTest> everyLanguageGivesTheBytesTheNormalGeneratorWrites(@TempDir Path root) throws IOException {
        final String document = Files.readString(PETSTORE);
        assertEquals(12, InMemoryGenerator.languages().size());
        return InMemoryGenerator.languages().stream().map(language -> DynamicTest.dynamicTest(language, () ->
                assertSameFiles(onDisk(PETSTORE, language, OPTIONS, root.resolve(language)),
                        InMemoryGenerator.generate(document, language, OPTIONS))));
    }

    @TestFactory
    Stream<DynamicTest> everyVersionAndFormatGivesTheBytesTheNormalGeneratorWrites(@TempDir Path root) {
        final Map<String, String> documents = Map.of(
                "openapi-30", SMALL,
                "openapi-31", SMALL.replace("3.0.3", "3.1.0"),
                "openapi-32", SMALL.replace("3.0.3", "3.2.0"),
                "openapi-31-no-responses", SMALL.replace("3.0.3", "3.1.0")
                        .replace("paths:\n", "paths:\n  /ping:\n    get:\n      operationId: ping\n"),
                "json", "{\"openapi\":\"3.0.3\",\"info\":{\"title\":\"J\",\"version\":\"1\"},\"paths\":{}}",
                "swagger-20", SWAGGER_20);
        return documents.entrySet().stream().map(entry -> DynamicTest.dynamicTest(entry.getKey(), () -> {
            final Path spec = root.resolve(entry.getKey() + ".yaml");
            Files.writeString(spec, entry.getValue());
            assertSameFiles(onDisk(spec, "go", OPTIONS, root.resolve(entry.getKey())),
                    InMemoryGenerator.generate(entry.getValue(), "go", OPTIONS));
        }));
    }

    @Test
    void theOptionsReachTheGeneratorAndTheFormatterStaysOff() {
        final Map<String, byte[]> files = InMemoryGenerator.generate(SMALL, "go",
                Map.of("packageName", "smallthings", "skipFormatter", "false", "generationThreads", "4"));
        final byte[] module = files.get("go.mod");
        assertNotNull(module);
        assertTrue(new String(module, StandardCharsets.UTF_8).contains("smallthings"));
    }

    @Test
    void aNormaliserRuleIsApplied() {
        final String document = SMALL.replace("components:\n", OTHERS + "components:\n");
        final Map<String, String> filter = Map.of("openapiNormalizer", "FILTER=operationId:listThings");
        final String all = String.join("\n", texts(InMemoryGenerator.generate(document, "python", Map.of())));
        final String some = String.join("\n", texts(InMemoryGenerator.generate(document, "python", filter)));
        assertTrue(all.contains("list_others"));
        assertFalse(some.contains("list_others"));
        assertTrue(some.contains("list_things"));
    }

    @Test
    void aRuleOfThisProjectIsAppliedWithItsNormaliserAsOnTheCommandLine(@TempDir Path root) throws IOException {
        final String document = SMALL.replace("operationId: listThings", "operationId: listThings\n      tags: [Things]")
                .replace("components:\n", OTHERS + "components:\n");
        final String rules = "NORMALIZER_CLASS=io.github.mridang.codegen.AdvancedOpenAPINormalizer,EXCLUDE_TAGS=Things";
        final Map<String, byte[]> files =
                InMemoryGenerator.generate(document, "python", Map.of("openapiNormalizer", rules));
        final String all = String.join("\n", texts(files));
        assertFalse(all.contains("list_things"));
        assertTrue(all.contains("list_others"));

        final Path spec = root.resolve("openapi.yaml");
        Files.writeString(spec, document);
        final LanguageOutcome outcome = GenerationRun.run(spec.toString(), List.of(new GenerationRun.Job("python",
                "python-plus", root.resolve("out"), Map.of("skipFormatter", "true"),
                configurator -> CodegenConfiguratorUtils.applyOpenapiNormalizerKvpList(List.of(rules), configurator),
                null)), new GenerationRun.Options()).get(0);
        assertTrue(outcome.ok(), outcome.firstErrorLine());
        assertSameFiles(filesIn(root.resolve("out")), files);
    }

    @Test
    void whatWouldHaveNoEffectIsRefused() {
        final Map<String, Map<String, String>> refused = Map.of(
                "EXCLUDE_TAGS needs NORMALIZER_CLASS", Map.of("openapiNormalizer", "EXCLUDE_TAGS=Things"),
                "RUN_SCRIPT reads a script", Map.of("openapiNormalizer", "RUN_SCRIPT=/rules.js"),
                "templateDir names a folder", Map.of("templateDir", "/templates"));
        refused.forEach((message, options) -> {
            final RuntimeException error = assertThrows(RuntimeException.class,
                    () -> InMemoryGenerator.generate(SMALL, "go", options), message);
            assertTrue(String.valueOf(error.getMessage()).contains(message), error.getMessage());
        });
    }

    @Test
    void aNormaliserThatFailsEndsTheRun() {
        assertThrows(RuntimeException.class, () -> InMemoryGenerator.generate(SMALL, "go",
                Map.of("openapiNormalizer", "NORMALIZER_CLASS=com.example.Missing")));
    }

    private static List<String> texts(Map<String, byte[]> files) {
        return files.values().stream().map(content -> new String(content, StandardCharsets.UTF_8)).toList();
    }

    @Test
    void eachRenderedFileIsReportedByThePathItHas() {
        final List<String> written = new ArrayList<>();
        final Map<String, byte[]> files = InMemoryGenerator.generate(SMALL, "go", Map.of(), written::add);
        assertFalse(written.isEmpty());
        assertTrue(files.keySet().containsAll(written), () -> String.valueOf(written));
    }

    @Test
    void nothingIsWrittenToTheDisk() {
        InMemoryGenerator.generate(SMALL, "rust", Map.of());
        assertFalse(Files.exists(Path.of("/Cargo.toml")));
        assertFalse(Files.exists(Path.of("/src")));
        assertFalse(Files.exists(Path.of("/.openapi-generator")));
    }

    @Test
    void anUnknownLanguageIsNamedWithTheOnesThereAre() {
        final IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> InMemoryGenerator.generate(SMALL, "cobol", Map.of()));
        assertEquals("Unknown language 'cobol', it must be one of csharp, dart, elixir, go, java, kotlin, node, php,"
                + " python, ruby, rust, swift", error.getMessage());
    }

    @Test
    void aDocumentThatIsNotOpenApiIsRefused() {
        for (String document : List.of("hello: world", "{", "")) {
            final RuntimeException error = assertThrows(RuntimeException.class,
                    () -> InMemoryGenerator.generate(document, "go", Map.of()), document);
            assertNotNull(error.getMessage(), document);
        }
    }
}
