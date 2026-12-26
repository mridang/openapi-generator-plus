package io.github.mridang.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

  /** The headings outside code fences, with their level. A fence closes with a line of three backticks alone. */
  private static List<String> outline(String text) {
    final List<String> headings = new ArrayList<>();
    boolean fence = false;
    for (final String line : text.split("\n", -1)) {
      if (line.startsWith("```")) {
        fence = line.strip().length() > 3 || !fence;
      } else if (!fence && line.matches("#+ .*")) {
        headings.add(line);
      }
    }
    return headings;
  }

  /** The sections that hold no token of a language, so their text is the same in every SDK. */
  private static final Map<String, List<String>> VERBATIM = Map.of(
      "README.md", List.of(
          "Expired tokens", "Unknown enum values and discriminators", "Configuration and transport options",
          "Versioning", "Webhooks and callbacks", "XML bodies and `nodeType`", "Link Objects",
          "Conditional-required validation (`dependentRequired` / `dependentSchemas`)"),
      "SKILLS.md", List.of(
          "Expired tokens", "Token caching", "Response compression, logging and versioning"));

  /** The end of the deprecation text of findPetsByStatus, the same in every SDK. */
  private static final String REMOVAL =
      "Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.";

  @Test
  void theOutlineIsTheSameInEveryLanguage() throws IOException {
    for (final String file : VERBATIM.keySet()) {
      final List<String> expected = outline(read("java", file));
      assertThat(expected).hasSizeGreaterThan(40);
      for (final String language : LANGUAGES) {
        assertThat(outline(read(language, file))).as("%s/%s", language, file).isEqualTo(expected);
      }
    }
  }

  @Test
  void theReferenceHasTheSameEntriesInEveryLanguage() throws IOException {
    final List<String> expected = requests(read("java", "REFERENCE.md"));
    assertThat(expected).hasSizeGreaterThan(100);
    for (final String language : LANGUAGES) {
      assertThat(requests(read(language, "REFERENCE.md"))).as(language).isEqualTo(expected);
    }
  }

  /** The method, the path and the summary of every entry, sorted, with a mark when the entry has no example. */
  private static List<String> requests(final String reference) {
    return Arrays.stream(reference.split("\n### ", -1)).skip(1)
        .map(entry -> String.join(" ", entry.lines().skip(2).limit(3).filter(line -> !line.startsWith("```")).toList()) + (entry.contains("\n```") ? "" : " no example"))
        .sorted().toList();
  }

  @Test
  void aSectionWithoutLanguageTokensIsTheSameTextInEveryLanguage() throws IOException {
    for (final Map.Entry<String, List<String>> entry : VERBATIM.entrySet()) {
      for (final String heading : entry.getValue()) {
        final String expected = section(read("java", entry.getKey()), heading);
        assertThat(expected).isNotEmpty();
        for (final String language : LANGUAGES) {
          final String actual = section(read(language, entry.getKey()), heading);
          assertThat("Configuration and transport options".equals(heading) ? actual.split("\n\n", 2)[0] : actual)
              .as("%s/%s: %s", language, entry.getKey(), heading).isEqualTo(expected);
        }
      }
    }
  }

  @Test
  void theTokenCachingSectionStatesTheCapAndTheMissingLifetime() throws IOException {
    assertThat(section(read("java", "SKILLS.md"), "Token caching"))
        .contains("half of the token's lifetime", "without `expires_in` is cached until");
  }

  @Test
  void noProseRefersToAnIssueOrADecisionOfTheGenerator() throws IOException {
    for (final String language : LANGUAGES) {
      for (final String file : List.of("README.md", "SKILLS.md", "REFERENCE.md")) {
        assertThat(REPOSITORY_REFERENCE.matcher(read(language, file)).results().map(m -> m.group()))
            .as("%s/%s", language, file).isEmpty();
      }
    }
  }

  @Test
  void theExternalDocumentationOfAnOperationIsWrittenOnceAndNotInsideTheDeprecatedText() throws IOException {
    final String java = read("java", "src/main/java/com/example/petstore/api/PetApiInterface.java");
    final String prose = java.replaceAll("\\n +\\* +", " ");
    assertThat(prose).doesNotContain(REMOVAL + " Find out more");
    assertThat(prose).contains(REMOVAL + " @see <a href=\"https://example.com/docs/filtering\">");
    final String kotlin = read("kotlin", "src/main/kotlin/com/example/petstore/api/PetApi.kt");
    assertThat(kotlin).contains(REMOVAL + "\n     * @see <a href=\"https://example.com/docs/filtering\">");
  }

  @Test
  void theApiClassCarriesTheTagTextAndADeprecatedOperationIsMarkedOnTheInterface() throws IOException {
    final String dart = read("dart", "lib/src/api/pet_api.dart");
    assertThat(dart).contains("/// PetApi provides methods for the Pet API group.");
    assertThat(dart.indexOf("/// PetApi provides methods for the Pet API group."))
        .isGreaterThan(dart.indexOf("abstract interface class PetApiInterface {"))
        .isLessThan(dart.indexOf("class PetApi extends BaseApi implements PetApiInterface {"));
    final String go = read("go", "pkg/adoptions_api.go");
    assertThat(go).contains(REMOVAL + "\n\tFindPetsByStatus(ctx context.Context");
    final String python = read("python", "petstore_client/api/adoptions_api.py");
    assertThat(python).contains("\"\"\"The ``find_pets_by_status`` operation. This operation is deprecated. ")
        .contains(REMOVAL + "\n        Tags: ");
  }

  @Test
  void theOpenTelemetryRecipesMapTheCancelledExceptionOfTheSdkToCancelled() throws IOException {
    assertThat(read("ruby", "README.md")).contains("when ::Petstore::Client::Errors::CancelledException then 'cancelled'")
        .doesNotContain("SignalException");
    assertThat(read("elixir", "README.md"))
        .contains("defp error_type(%{error: %PetstoreClient.Errors.CancelledException{}}), do: \"cancelled\"");
    assertThat(read("dart", "README.md"))
        .contains("if (error is CancelledException) {\n      return 'cancelled';\n    }")
        .contains("`serialization_error`, `cancelled` or `_OTHER`)");
    assertThat(read("python", "petstore_client/opentelemetry_call_hook.py"))
        .contains("str(error) == \"The call was cancelled\"");
  }
}
