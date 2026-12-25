package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Guards the test templates of every generated SDK. A generated test suite must not use a mock or
 * spy library, so the test templates of each language are scanned for the API of the libraries that
 * provide one, and its dependency manifests for their package names. It also guards the Swift test
 * arguments: Swift Testing writes each argument into the xunit test-case name, so a raw control
 * character there makes the report unparseable, and such a value must go through XMLSafeArgument.
 */
public class NoMocksInTemplatesTest {

  private static final Path TEMPLATES_DIR = Paths.get("src/main/resources/templates");

  /** One language: its test template directory, the patterns that match a mock library. */
  private static final class Language {
    final String name;
    final String testDir;
    final Pattern mockApi;
    final List<String> manifests;
    final Pattern mockPackage;

    Language(
        String name,
        String testDir,
        String mockApi,
        List<String> manifests,
        String mockPackage) {
      this.name = name;
      this.testDir = testDir;
      this.mockApi = Pattern.compile(mockApi);
      this.manifests = manifests;
      this.mockPackage = Pattern.compile(mockPackage, Pattern.MULTILINE);
    }
  }

  private static final List<Language> LANGUAGES =
      List.of(
          new Language(
              "java",
              "test",
              "org\\.mockito|io\\.mockk|Mockito",
              List.of("java/pom.mustache", "java/dev_dependencies.mustache"),
              "org\\.mockito|io\\.mockk|\\bmockito\\b|\\bmockk\\b"),
          new Language(
              "kotlin",
              "test",
              "org\\.mockito|io\\.mockk|Mockito",
              List.of("kotlin/build_gradle.mustache", "kotlin/dev_dependencies.mustache"),
              "org\\.mockito|io\\.mockk|\\bmockito\\b|\\bmockk\\b"),
          new Language(
              "csharp",
              "test",
              "Moq|NSubstitute|FakeItEasy",
              List.of(
                  "csharp/csproj.mustache",
                  "csharp/dev_dependencies.mustache",
                  "csharp/test/tests_csproj.mustache"),
              "\\b(Moq|NSubstitute|FakeItEasy)\\b"),
          new Language(
              "php",
              "tests",
              "createMock|getMockBuilder|prophesize|Mockery",
              List.of("php/composer.mustache", "php/dev_dependencies.mustache"),
              "mockery/mockery|phpspec/prophecy|php-mock/"),
          new Language(
              "python",
              "test",
              "unittest\\.mock|MagicMock|monkeypatch|mock\\.patch",
              List.of("python/pyproject_toml.mustache", "python/dev_dependencies.mustache"),
              "pytest-mock|(^|[\\s\"'])mock\\s*[<>=~!\"']"),
          new Language(
              "ruby",
              "test",
              "Minitest::Mock|\\.stub\\(|instance_double|receive\\(|rspec-mocks|define_singleton_method",
              List.of(
                  "ruby/gemfile.mustache",
                  "ruby/gemspec.mustache",
                  "ruby/dev_dependencies.mustache"),
              "rspec-mocks|\\bmocha\\b|flexmock|minitest-mock"),
          new Language(
              "node",
              "test",
              "vi\\.fn|vi\\.spyOn|jest\\.fn|jest\\.spyOn|sinon|Date\\.now *=",
              List.of("node/package.mustache", "node/dev_dependencies.mustache"),
              "\\bsinon\\b|testdouble|ts-mockito|jest-mock-extended"),
          new Language(
              "dart",
              "test",
              "package:mockito|package:mocktail",
              List.of("dart/pubspec.mustache", "dart/dev_dependencies.mustache"),
              "\\bmockito\\b|\\bmocktail\\b"),
          new Language(
              "go",
              "test",
              "gomock|testify/mock",
              List.of("go/go_mod.mustache", "go/dev_dependencies.mustache"),
              "golang/mock|uber\\.org/mock"),
          new Language(
              "rust",
              "test",
              "mockall|mockito",
              List.of("rust/cargo_toml.mustache", "rust/dev_dependencies.mustache"),
              "\\bmockall\\b|\\bmockito\\b"),
          new Language(
              "swift",
              "test",
              "Cuckoo|Mockingbird",
              List.of("swift/package_swift.mustache", "swift/dev_dependencies.mustache"),
              "Cuckoo|Mockingbird"),
          new Language(
              "elixir",
              "test",
              "Mox|:meck|Mimic",
              List.of("elixir/mix_exs.mustache", "elixir/dev_dependencies.mustache"),
              "\\{:(mox|meck|mimic)\\b|^(mox|meck|mimic)\\s"));

  @Test
  void noTestTemplateUsesAMockOrSpyLibrary() throws IOException {
    Map<String, List<String>> violations = new LinkedHashMap<>();
    for (Language lang : LANGUAGES) {
      List<String> hits = mockApiHits(lang);
      if (!hits.isEmpty()) {
        violations.put(lang.name, hits);
      }
    }
    assertTrue(
        violations.isEmpty(),
        "Generated test templates must not use a mock or spy library; violations: " + violations);
  }

  @Test
  void noDependencyManifestDeclaresAMockLibrary() throws IOException {
    Map<String, List<String>> violations = new LinkedHashMap<>();
    for (Language lang : LANGUAGES) {
      List<String> hits = mockPackageHits(lang);
      if (!hits.isEmpty()) {
        violations.put(lang.name, hits);
      }
    }
    assertTrue(
        violations.isEmpty(),
        "Generated test dependency manifests must not declare a mock library; violations: "
            + violations);
  }

  /** The Swift test-template directory whose parameterised arguments reach the xunit report. */
  private static final Path SWIFT_TESTS = TEMPLATES_DIR.resolve("swift").resolve("test");

  /** Start of a parameterised Swift Testing macro. */
  private static final Pattern SWIFT_ARGUMENTS = Pattern.compile("@Test\\(\\s*arguments:");

  /** A value wrapped by the shared helper: XMLSafeArgument("label", "raw value"). */
  private static final Pattern SWIFT_SAFE_ARGUMENT =
      Pattern.compile(
          "XMLSafeArgument\\(\\s*\"(?:\\\\.|[^\"\\\\])*\"\\s*,\\s*\"(?:\\\\.|[^\"\\\\])*\"\\s*\\)");

  /** A Swift escape that writes a code point: the unicode form with braces, or the NUL escape. */
  private static final Pattern SWIFT_ESCAPE =
      Pattern.compile("\\\\u\\{([0-9a-fA-F]{1,8})\\}|\\\\0(?![0-9])");

  @Test
  void swiftTestArgumentsCarryNoXmlForbiddenCharacter() throws IOException {
    List<String> hits = new ArrayList<>();
    try (Stream<Path> files = Files.walk(SWIFT_TESTS)) {
      for (Path file : files.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        Matcher start = SWIFT_ARGUMENTS.matcher(text);
        while (start.find()) {
          int open = text.indexOf('(', start.start());
          int close = matchingParen(text, open);
          String list = text.substring(open, close + 1);
          String bare = SWIFT_SAFE_ARGUMENT.matcher(list).replaceAll("");
          long line = text.chars().limit(start.start()).filter(c -> c == '\n').count() + 1;
          Matcher escape = SWIFT_ESCAPE.matcher(bare);
          while (escape.find()) {
            if (escape.group(1) == null || forbiddenInXml(Integer.parseInt(escape.group(1), 16))) {
              hits.add(SWIFT_TESTS.relativize(file) + ":" + line + " argument " + escape.group());
            }
          }
          for (int i = 0; i < bare.length(); i++) {
            if (forbiddenInXml(bare.charAt(i))) {
              hits.add(SWIFT_TESTS.relativize(file) + ":" + line + " raw control character");
              break;
            }
          }
        }
      }
    }
    assertTrue(
        hits.isEmpty(),
        "Swift test arguments must wrap XML-forbidden characters in XMLSafeArgument; violations: "
            + hits);
  }

  /** XML 1.0 allows tab, LF, CR and everything from U+0020 up, bar the two non-characters. */
  private static boolean forbiddenInXml(int codePoint) {
    return (codePoint < 0x20 && codePoint != '\t' && codePoint != '\n' && codePoint != '\r')
        || codePoint == 0xFFFE
        || codePoint == 0xFFFF;
  }

  /** Index of the parenthesis closing the one at {@code open}, skipping Swift string literals. */
  private static int matchingParen(String text, int open) {
    int depth = 0;
    boolean inString = false;
    for (int i = open; i < text.length(); i++) {
      char c = text.charAt(i);
      if (inString) {
        if (c == '\\') {
          i++;
        } else if (c == '"') {
          inString = false;
        }
      } else if (c == '"') {
        inString = true;
      } else if (c == '(') {
        depth++;
      } else if (c == ')' && --depth == 0) {
        return i;
      }
    }
    throw new IllegalStateException("unbalanced arguments list at offset " + open);
  }

  private static List<String> mockApiHits(Language lang) throws IOException {
    Path testRoot = TEMPLATES_DIR.resolve(lang.name).resolve(lang.testDir);
    assertTrue(Files.isDirectory(testRoot), "Test template directory must exist: " + testRoot);

    List<String> hits = new ArrayList<>();
    try (Stream<Path> files = Files.walk(testRoot)) {
      List<Path> sorted =
          files.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
      for (Path file : sorted) {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        Matcher matcher = lang.mockApi.matcher(text);
        while (matcher.find()) {
          long line = text.chars().limit(matcher.start()).filter(c -> c == '\n').count() + 1;
          hits.add(TEMPLATES_DIR.relativize(file) + ":" + line + " uses " + matcher.group());
        }
      }
    }
    return hits;
  }

  private static List<String> mockPackageHits(Language lang) throws IOException {
    List<String> hits = new ArrayList<>();
    for (String manifest : lang.manifests) {
      Path file = TEMPLATES_DIR.resolve(manifest);
      assertTrue(Files.isRegularFile(file), "Dependency manifest must exist: " + file);
      Matcher matcher = lang.mockPackage.matcher(Files.readString(file, StandardCharsets.UTF_8));
      while (matcher.find()) {
        hits.add(manifest + " declares " + matcher.group().trim());
      }
    }
    return hits;
  }
}
