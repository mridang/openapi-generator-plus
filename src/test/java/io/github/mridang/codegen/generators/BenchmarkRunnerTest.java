package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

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
}
