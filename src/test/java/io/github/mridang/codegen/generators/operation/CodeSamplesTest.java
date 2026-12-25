package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.github.mridang.codegen.generators.ProbeGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

class CodeSamplesTest {

    @Test
    void anActionTargetsTheOperationByItsPathAndMethod() {
        assertEquals("$.paths['/pet/{id}'].get", CodeSamples.target("/pet/{id}", "GET"));
        assertEquals("$.paths['/it\\'s'].additionalOperations['LINK']", CodeSamples.target("/it's", "LINK"));
    }

    @Test
    void aCallIsOneQuotedText() {
        final List<Map<String, Object>> groups = List.of(Map.of("property", "pet", "entries", List.of(Map.of(
                "path", "/pet", "httpMethod", "POST", "method", "addPet", "calls", List.of(Map.of("arguments", "x"))))));
        assertEquals(List.of(Map.of("target", "\"$.paths['/pet'].post\"", "label", "\"addPet\"",
                        "source", "\"pet \\\"x\\\"\\nend\"")),
                CodeSamples.of(groups, row -> row.get("property") + " \"" + row.get("arguments") + "\"\nend\n"));
    }

    @TestFactory
    Stream<DynamicTest> everySdkWritesAnOverlayOfItsReferenceCalls(@TempDir Path folder) {
        return ProbeGenerator.ALL_GENERATORS.stream().map(generator -> DynamicTest.dynamicTest(generator, () -> {
            final Path out = folder.resolve(generator);
            ProbeGenerator.generate(generator, Map.of("skipFormatter", "true", "codeSamples", "true"), out,
                    Path.of("src/spec/resources/specs/oas32/openapi.yaml").toAbsolutePath().toString());
            final String reference = Files.readString(out.resolve("REFERENCE.md"));
            final JsonNode overlay = new YAMLMapper().readTree(out.resolve("code-samples.overlay.yaml").toFile());
            assertEquals("1.0.0", overlay.get("overlay").asText());
            assertFalse(overlay.get("actions").isEmpty());
            for (final JsonNode action : overlay.get("actions")) {
                final JsonNode sample = action.get("update").get("x-codeSamples").get(0);
                assertTrue(reference.contains("```" + sample.get("lang").asText() + " file\n"
                        + sample.get("source").asText() + "\n```"), sample.toString());
            }
        }));
    }
}
