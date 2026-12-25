package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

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
    assertEquals(
        "com.example.traintravelapi.api",
        BenchmarkRunner.properties("java", "Train Travel API").get("apiPackage"));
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
  void theFormatterIsSkippedWhenAsked() {
    assertEquals(
        "true",
        BenchmarkRunner.properties("python", "Train Travel API", true).get("skipFormatter"));
  }

  @Test
  void theFormatterRunsByDefault() {
    assertFalse(
        BenchmarkRunner.properties("python", "Train Travel API", false)
            .containsKey("skipFormatter"));
  }

  @Test
  void aModelsOnlyRunSkipsTheFormatterAndKeepsItsOtherOptions() {
    Map<String, Object> props = BenchmarkRunner.properties("node", "Train Travel API");
    Map<String, Object> options = BenchmarkRunner.modelsOnly(props);
    assertEquals("true", options.get("skipFormatter"));
    assertEquals("train-travel-api", options.get("npmName"));
    assertFalse(props.containsKey("skipFormatter"), "the caller's map must not change");
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void aModelsOnlyRunSelectsEveryModelAndSupportingFile() {
    try {
      BenchmarkRunner.selectModelsOnly();
      assertEquals("", org.openapitools.codegen.config.GlobalSettings.getProperty("models"));
      assertEquals("", org.openapitools.codegen.config.GlobalSettings.getProperty("supportingFiles"));
    } finally {
      org.openapitools.codegen.config.GlobalSettings.reset();
    }
  }

  @Test
  void anUnknownLanguageIsRefused() {
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> BenchmarkRunner.properties("cobol", "Train Travel API"));
  }

  @Test
  void aMissingMessageListGivesNoReason() {
    assertEquals("the parser returned no document", BenchmarkRunner.unparsableReason(null));
  }

  @Test
  void anEmptyMessageListGivesNoReason() {
    assertEquals("the parser returned no document", BenchmarkRunner.unparsableReason(List.of()));
  }

  @Test
  void nullMessageEntriesAloneGiveNoReason() {
    assertEquals(
        "the parser returned no document",
        BenchmarkRunner.unparsableReason(Arrays.asList((String) null, null)));
  }

  @Test
  void theReasonsAreJoinedAndNullEntriesDropped() {
    assertEquals(
        "attribute openapi is missing; bad indent",
        BenchmarkRunner.unparsableReason(
            Arrays.asList("attribute openapi is missing", null, "bad indent")));
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void anUnparsableSpecReportsTheParserMessage(@TempDir Path dir) throws IOException {
    final Path spec = Files.writeString(dir.resolve("spec.yaml"),
        "openapi: [unclosed\n", StandardCharsets.UTF_8);
    final IllegalArgumentException failure = org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> BenchmarkRunner.title(spec.toString()));
    final String message = String.valueOf(failure.getMessage());
    assertTrue(message.startsWith("cannot parse " + spec + ": "), message);
    assertFalse(message.endsWith(": "), message);
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void anOpenApi32DocumentYieldsItsTitle(@TempDir Path dir) throws IOException {
    final Path spec = Files.writeString(dir.resolve("spec.yaml"),
        "openapi: 3.2.0\ninfo:\n  title: Train Travel API\n  version: '1'\npaths: {}\n",
        StandardCharsets.UTF_8);
    assertEquals("Train Travel API", BenchmarkRunner.title(spec.toString()));
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void readingATitleRaisesTheYamlLimitFirst(@TempDir Path dir) throws IOException {
    // swagger-parser reads the limit once, on first use, so title() must raise it before it parses.
    final Path spec = Files.writeString(dir.resolve("spec.yaml"),
        "openapi: 3.0.0\ninfo:\n  title: Large API\n  version: '1'\npaths: {}\n",
        StandardCharsets.UTF_8);
    final String before = System.getProperty("maxYamlCodePoints");
    System.clearProperty("maxYamlCodePoints");
    try {
      assertEquals("Large API", BenchmarkRunner.title(spec.toString()));
      assertEquals("50000000", System.getProperty("maxYamlCodePoints"));
    } finally {
      if (before == null) {
        System.clearProperty("maxYamlCodePoints");
      } else {
        System.setProperty("maxYamlCodePoints", before);
      }
    }
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void theTitleSharesTheParseWithTheRawReader(@TempDir Path dir) throws IOException {
    final Path spec = Files.writeString(dir.resolve("spec.yaml"),
        "openapi: 3.1.0\ninfo:\n  title: Shared API\n  version: '1'\npaths: {}\n",
        StandardCharsets.UTF_8);
    assertEquals("Shared API", BenchmarkRunner.title(spec.toString()));
    assertEquals("Shared API", java.util.Objects.requireNonNull(RawSpecReader.read(spec.toString())).get("info").get("title").asText());
    assertEquals(1, io.github.mridang.codegen.SpecDocuments.treeParses(spec));
  }

  @Test
  @ResourceLock(Resources.SYSTEM_PROPERTIES)
  void aTitleThatIsNotTextIsReadByTheParser(@TempDir Path dir) throws IOException {
    final Path spec = Files.writeString(dir.resolve("spec.yaml"),
        "openapi: 3.1.0\ninfo:\n  title: 123\n  version: '1'\npaths: {}\n",
        StandardCharsets.UTF_8);
    assertEquals("123", BenchmarkRunner.title(spec.toString()));
  }
}
