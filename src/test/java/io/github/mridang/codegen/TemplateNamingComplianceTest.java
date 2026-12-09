package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Compliance test that verifies all custom template filenames use lowercase snake_case naming.
 */
public class TemplateNamingComplianceTest {

  private static final Path TEMPLATES_DIR = Paths.get("src/main/resources/templates");
  private static final String[] LANGUAGES = {"java", "node", "php", "python", "ruby"};
  private static final String[] ALL_LANGUAGES = {
    "java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go", "rust", "swift",
    "elixir"
  };
  private static final List<String> NOT_MIGRATED_MODELS =
      List.of("php", "python", "ruby", "node", "dart", "go", "rust", "elixir");
  private static final String SHARED_GENERATOR_MARKER = "decided";

  @Test
  void allTemplateFilenamesMustBeSnakeCase() throws IOException {
    for (String lang : LANGUAGES) {
      Path langDir = TEMPLATES_DIR.resolve(lang);
      assertTrue(Files.isDirectory(langDir), "Template directory must exist: " + langDir);

      try (Stream<Path> files = Files.list(langDir)) {
        files
            .filter(p -> p.getFileName().toString().endsWith(".mustache"))
            .forEach(
                p -> {
                  String name = p.getFileName().toString();
                  assertTrue(
                      name.matches("[a-z_][a-z0-9_]*\\.mustache"),
                      lang + "/" + name + " must be lowercase snake_case");
                });
      }
    }
  }

  @Test
  void modelTemplatesReadTheSharedGeneratorExactlyWhereMigrated() throws IOException {
    long migrated =
        Arrays.stream(ALL_LANGUAGES).filter(lang -> !NOT_MIGRATED_MODELS.contains(lang)).count();
    String count = "models migrated: " + migrated + " of " + ALL_LANGUAGES.length + ". ";

    for (String lang : ALL_LANGUAGES) {
      List<Path> models = modelTemplates(lang);
      assertFalse(models.isEmpty(), count + lang + " has no model template");

      List<String> unread =
          models.stream()
              .filter(p -> !readsSharedGenerator(p))
              .map(p -> TEMPLATES_DIR.relativize(p).toString())
              .collect(Collectors.toList());

      if (NOT_MIGRATED_MODELS.contains(lang)) {
        assertFalse(
            unread.isEmpty(),
            count
                + lang
                + " reads the shared generator in every model template; remove it from"
                + " NOT_MIGRATED_MODELS");
      } else {
        assertTrue(
            unread.isEmpty(),
            count + lang + " is migrated but these model templates do not read the shared"
                + " generator: " + unread);
      }
    }
  }

  private static List<Path> modelTemplates(String lang) throws IOException {
    Path langDir = TEMPLATES_DIR.resolve(lang);
    assertTrue(Files.isDirectory(langDir), "Template directory must exist: " + langDir);
    try (Stream<Path> files = Files.walk(langDir)) {
      return files
          .filter(Files::isRegularFile)
          .filter(p -> p.getFileName().toString().endsWith(".mustache"))
          .filter(p -> langDir.relativize(p).toString().contains("model"))
          .collect(Collectors.toList());
    }
  }

  private static boolean readsSharedGenerator(Path template) {
    try {
      return Files.readString(template).contains(SHARED_GENERATOR_MARKER);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
