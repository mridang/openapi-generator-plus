package org.openapitools.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.go.BetterGoCodegen;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.servers.Server;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.config.CodegenConfigurator;

class OnceWritingGeneratorTest {

    private static final String SPEC = "src/spec/resources/specs/petstore/openapi.yaml";

    private static List<Path> generate(DefaultGenerator generator, String name, Path out, boolean metadata) {
        return generate(generator, name, out, metadata, SPEC);
    }

    private static List<Path> generate(
            DefaultGenerator generator, String name, Path out, boolean metadata, String spec) {
        generator.setGenerateMetadata(metadata);
        return generator.opts(new CodegenConfigurator()
                        .setGeneratorName(name)
                        .setInputSpec(spec)
                        .setOutputDir(out.toString())
                        .setValidateSpec(false)
                        .setAdditionalProperties(new HashMap<>(Map.of("skipFormatter", "true")))
                        .toClientOptInput())
                .generate().stream().map(file -> out.relativize(file.toPath())).collect(Collectors.toList());
    }

    private static Map<String, String> tree(Path dir) throws IOException {
        final Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                files.put(dir.relativize(file).toString(), Files.readString(file));
            }
        }
        return files;
    }

    /**
     * The upstream generator is the serial reference: it builds, decides, renders and writes one thing after another.
     * Go cleans its text with a fixup, Ruby moves files after they are written, C# writes two files per API.
     */
    @Test
    @DisplayName("the files written together on the pool are the ones upstream writes one after another")
    void writesWhatUpstreamWrites(@TempDir Path dir) throws IOException {
        for (final String name : List.of("go-plus", "ruby-plus", "csharp-plus", "java-plus", "kotlin-plus", "php-plus",
                "python-plus", "node-plus", "dart-plus", "rust-plus", "swift-plus", "elixir-plus")) {
            final Path serial = dir.resolve(name + "-serial");
            final Path pooled = dir.resolve(name + "-pooled");
            final List<Path> expected = generate(new DefaultGenerator(), name, serial, true);
            assertEquals(expected, generate(new OnceWritingGenerator(false), name, pooled, true), name);
            final Map<String, String> files = tree(serial);
            assertFalse(files.isEmpty());
            assertEquals(files, tree(pooled), name);
        }
    }

    /** Fails at the first operation, while a file it handed to the pool is still being written. */
    public static final class FailingCodegen extends BetterGoCodegen {

        static final String SLOW_FILE = "slow.txt";

        /** The pending files belong to one thread, and this language adds one while an operation is built. */
        @Override
        protected boolean buildsInParallel() {
            return false;
        }

        @Override
        public CodegenOperation fromOperation(String path, String httpMethod, Operation operation,
                List<Server> servers) {
            final Path slow = Path.of(outputFolder()).resolve(SLOW_FILE);
            addPendingFile(slow.toFile(), () -> {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                Files.writeString(slow, "text");
            });
            startPendingFiles();
            throw new IllegalStateException("no such operation");
        }
    }

    @Test
    @DisplayName("a generation that fails has ended its writers before the failure is thrown")
    void aFailureLeavesNoWriterBehind(@TempDir Path dir) {
        assertThrows(RuntimeException.class,
                () -> generate(new OnceWritingGenerator(false), FailingCodegen.class.getName(), dir, false));
        assertTrue(Files.exists(dir.resolve(FailingCodegen.SLOW_FILE)));
    }

    /**
     * Every operation has what the position of a thread is kept for: a header whose integer prints as a header and
     * not as a body, and a form whose field names clash once they are cased.
     */
    @Test
    @DisplayName("operations that are built at the same time do not see each other's headers and names")
    void operationsAreBuiltApart(@TempDir Path dir) throws IOException {
        final StringBuilder spec = new StringBuilder("""
                openapi: 3.0.3
                info: {title: Many, version: 1.0.0}
                components: {schemas: {Pet: {type: object, properties: {id: {type: integer}}}}}
                paths:
                """);
        for (int i = 0; i < 1500; i++) {
            spec.append("""
                      /items%1$d:
                        post:
                          operationId: item%1$d
                          tags: [group%2$d]
                          parameters: [{name: limit, in: query, schema: {type: integer}}]
                          requestBody:
                            content:
                              application/json:
                                schema:
                                  type: object
                                  properties: {na_me: {type: string}, naMe: {type: integer}, na-me: {type: boolean}}
                          responses:
                            '200':
                              description: ok
                              headers: {X-Count: {schema: {type: integer}}, X-All: {schema: {type: array, items: {type: integer}}}}
                              content: {application/json: {schema: {type: integer}}}
                    """.indent(-2).formatted(i, i % 40));
        }
        final Path document = Files.writeString(dir.resolve("many.yaml"), spec);
        final Path serial = dir.resolve("serial");
        generate(new DefaultGenerator(), "go-plus", serial, false, document.toString());
        final Map<String, String> expected = tree(serial);
        for (int run = 0; run < 3; run++) {
            final Path pooled = dir.resolve("pooled" + run);
            generate(new OnceWritingGenerator(false), "go-plus", pooled, false, document.toString());
            assertEquals(expected, tree(pooled));
        }
    }

    @Test
    @DisplayName("a dry run writes nothing")
    void aDryRunWritesNothing(@TempDir Path dir) throws IOException {
        generate(new OnceWritingGenerator(true), "go-plus", dir, false);
        assertEquals(Map.of(), tree(dir).entrySet().stream()
                .filter(e -> e.getKey().contains("models"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    }
}
