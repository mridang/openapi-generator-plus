package io.github.mridang.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

/** Compares the prose of the generated {@code README.md} and {@code SKILLS.md} over the twelve goldens. */
@ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-dart", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-elixir", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-go", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-java", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-kotlin", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-node", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-php", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-ruby", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-swift", mode = ResourceAccessMode.READ)
class GeneratedProseTest {

  private static final Path GOLDENS = Paths.get("src/spec/resources/generated");
  private static final List<String> LANGUAGES = List.of(
      "java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go", "rust", "swift", "elixir");

  /** An issue number of this repository, or the id of one of its decisions. */
  private static final Pattern REPOSITORY_REFERENCE = Pattern.compile("\\(#\\d+|\\bD\\d{2,3}\\b");

  private static String read(String language, String file) throws IOException {
    return Files.readString(GOLDENS.resolve(language).resolve(file), StandardCharsets.UTF_8);
  }

  private static String section(String text, String heading) {
    final Matcher matcher =
        Pattern.compile("^#+ " + Pattern.quote(heading) + "\\n(.*?)(?=^#)", Pattern.MULTILINE | Pattern.DOTALL).matcher(text);
    assertThat(matcher.find()).as("the section %s", heading).isTrue();
    return matcher.group(1).strip();
  }

  @Test
  void theTokenCachingSectionIsTheSameTextInEveryLanguage() throws IOException {
    final String expected = section(read("java", "SKILLS.md"), "Token caching");
    assertThat(expected).contains("half of the token's lifetime", "without `expires_in` is cached until");
    for (final String language : LANGUAGES) {
      assertThat(section(read(language, "SKILLS.md"), "Token caching")).as(language).isEqualTo(expected);
    }
  }

  @Test
  void noProseRefersToAnIssueOrADecisionOfTheGenerator() throws IOException {
    for (final String language : LANGUAGES) {
      for (final String file : List.of("README.md", "SKILLS.md")) {
        assertThat(REPOSITORY_REFERENCE.matcher(read(language, file)).results().map(m -> m.group()))
            .as("%s/%s", language, file).isEmpty();
      }
    }
  }
}
