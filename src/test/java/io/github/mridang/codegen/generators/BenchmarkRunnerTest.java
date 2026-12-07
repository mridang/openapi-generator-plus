package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BenchmarkRunnerTest {

  private static final String[] LANGUAGES = {
    "java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go", "rust", "swift",
    "elixir"
  };

  @Test
  void aTitleBecomesEachLanguagesOwnConvention() {
    assertEquals(List.of("train", "travel", "api"), BenchmarkRunner.words("Train Travel API"));
    assertEquals("train_travel_api", BenchmarkRunner.properties("python", "Train Travel API")
        .get("packageName"));
    assertEquals("train-travel-api", BenchmarkRunner.properties("node", "Train Travel API")
        .get("npmName"));
    assertEquals("TrainTravelApi", BenchmarkRunner.properties("csharp", "Train Travel API")
        .get("packageName"));
    assertEquals("TrainTravelApi::Client", BenchmarkRunner.properties("ruby", "Train Travel API")
        .get("moduleName"));
    assertEquals("com.example.traintravelapi.api", BenchmarkRunner.properties("java", "Train Travel API")
        .get("apiPackage"));
  }

  @Test
  void noLanguageNameCarriesTheFixtureVocabulary() {
    for (String language : LANGUAGES) {
      Map<String, Object> props = BenchmarkRunner.properties(language, "Train Travel API");
      for (Object value : props.values()) {
        assertFalse(
            String.valueOf(value).toLowerCase(java.util.Locale.ROOT).contains("petstore"),
            language + " still names the petstore fixture: " + value);
      }
    }
  }

  @Test
  void anUnknownLanguageIsRefused() {
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> BenchmarkRunner.properties("cobol", "Train Travel API"));
  }
  @Test
  void aTitleIsReadFromAYamlDocumentOverThreeMegabytes(@TempDir Path dir) throws IOException {
    final StringBuilder yaml =
        new StringBuilder("openapi: 3.0.0\ninfo:\n  title: Large API\n  version: '1'\npaths: {}\n");
    yaml.append("components:\n  schemas:\n");
    for (int i = 0; yaml.length() < 3_500_000; i++) {
      yaml.append("    Model").append(i).append(":\n      type: object\n      description: ")
          .append("x".repeat(200)).append('\n');
    }
    final Path spec = Files.writeString(dir.resolve("large.yaml"), yaml, StandardCharsets.UTF_8);
    final String before = System.getProperty("maxYamlCodePoints");
    System.clearProperty("maxYamlCodePoints");
    try {
      assertEquals("Large API", BenchmarkRunner.title(spec.toString()));
    } finally {
      if (before == null) {
        System.clearProperty("maxYamlCodePoints");
      } else {
        System.setProperty("maxYamlCodePoints", before);
      }
    }
  }
}
