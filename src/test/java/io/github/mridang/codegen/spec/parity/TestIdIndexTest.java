package io.github.mridang.codegen.spec.parity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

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
@SuppressWarnings("NullAway.Init")
class TestIdIndexTest {

  @TempDir Path sdk;

  /** Each language's generated idiom for one test, and the name its runner reports. */
  private static final List<List<String>> LANGUAGES =
      List.of(
          List.of(
              "java",
              """
            package com.example;

            class RetryTest {
              @Test
              @Tag("transport014")
              @DisplayName("retries on 503")
              void retriesOn503() {}
            }
            """,
              "com.example.RetryTest",
              "retriesOn503()"),
          List.of(
              "kotlin",
              """
            package com.example

            class RetryTest {
              @Test
              @Tag("transport014")
              @DisplayName(
                "retries on " +
                  "503",
              )
              fun retriesWhenUnavailable() {}
            }
            """,
              "com.example.RetryTest",
              "retries on 503[jvm]"),
          List.of(
              "csharp",
              """
            public class RetryTest
            {
                [Fact(DisplayName = "retries on 503")]
                [Trait("bhv", "transport014")]
                public async Task RetriesOn503()
                {
                }
            }
            """,
              "Test.RetryTest",
              "Test.RetryTest.RetriesOn503"),
          List.of(
              "php",
              """
            test('retries on 503', function (int $status): void {
                expect(f('(', "}"))->toBe(1);
            })->with([503])->group('transport014');
            """,
              "P\\Tests\\RetryTest",
              "retries on 503 with data set \"(503)\""),
          List.of(
              "python",
              """
            class TestRetry:
                @pytest.mark.bhv("transport014")
                async def test_retries_on_503(self) -> None:
                    pass
            """,
              "test.test_retry.TestRetry",
              "test_retries_on_503[a-b]"),
          List.of(
              "ruby",
              "describe 'retries' do\n  # bhv: transport014\n  it 'retries on 503' do\n  end\nend\n",
              "RetryTest",
              "test_0003_retries on 503"),
          List.of(
              "node",
              "describe('retries', () => {\n  // bhv: transport014\n  test.each([\n    ['a'],\n  ])"
                  + "('retries on 503 %s', async (x) => {});\n});\n",
              "retries",
              "retries retries on 503 a"),
          List.of(
              "dart",
              "group('retries', () {\n  test(\n      'retries on '\n      '503', tags: ['transport014'], () {});\n});\n",
              "retry_test",
              "retries retries on 503"),
          List.of(
              "go",
              "package retry\n\n// bhv: transport014\nfunc TestRetry_RetriesOn503(t *testing.T) {\n}\n",
              "example.com/retry",
              "TestRetry_RetriesOn503/case_one"),
          List.of(
              "rust",
              """
            mod tests {
                #[tokio::test]
                /* bhv: transport014 */
                async fn retries_on_503() {
                }
            }
            """,
              "retry_test",
              "tests::retries_on_503"),
          List.of(
              "swift",
              """
            @Suite final class RetryTests {
                // bhv: transport014
                @Test("retries on 503", arguments: [503])
                func testRetriesOn503(status: Int) {
                }
            }
            """,
              "RetryTests",
              "testRetriesOn503(status:)"),
          List.of(
              "elixir",
              """
            describe "retries" do
              @tag bhv: "transport014"
              test "retries on 503", %{api: api} do
              end
            end
            """,
              "Elixir.RetryTest",
              "test retries retries on 503"));

  /** The golden SDK of every language whose tests carry a behaviour id. */
  private static final List<String> GOLDEN_LANGUAGES =
      List.of(
          "java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go", "rust", "swift",
          "elixir");

  @Test
  void shouldReadTheIdFromTheMetadataOfEveryLanguage() {
    for (List<String> row : LANGUAGES) {
      TestIdIndex index = new TestIdIndex(TestIdIndex.read(row.get(0), "retry_test", row.get(1)));

      assertThat(index.size()).as(row.get(0)).isEqualTo(1);
      assertThat(index.lookup(row.get(2), row.get(3)).id()).as(row.get(0)).contains("transport014");
    }
  }

  @Test
  void shouldFindNoIdForATestWithoutMetadata() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read("go", "retry_test", "package retry\n\nfunc TestRetries(t *testing.T) {\n}\n"));

    assertThat(index.size()).isZero();
    assertThat(index.lookup("retry", "TestRetries").id()).isEmpty();
  }

  @Test
  void shouldNotReadAnIdThatOnlyTheNameCarries() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java", "RetryTest", "class RetryTest {\n  @Test\n  void bhvTransport014RetriesOn503() {}\n}\n"));

    assertThat(index.lookup("RetryTest", "bhvTransport014RetriesOn503()").id()).isEmpty();
  }

  @Test
  void shouldTellTwoTestsWithTheSameNameApartByTheirEnclosingClass() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "SerializerTest",
                """
                class SerializerTest {
                  class PathTests {
                    @Tag("paths001")
                    void returnsTheString() {}
                  }
                  class QueryTests {
                    @Tag("query001")
                    void returnsTheString() {}
                  }
                }
                """));

    assertThat(index.lookup("SerializerTest$QueryTests", "returnsTheString()").id())
        .contains("query001");
    assertThat(index.lookup("SerializerTest$PathTests", "returnsTheString()").id())
        .contains("paths001");
  }

  @Test
  void shouldNotReadTheDisplayNameOfATestWithAnExpressionBodyAsTheNextTests() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "kotlin",
                "BaseApiTest",
                """
                class BaseApiTest {
                    @Test
                    @Tag("auth046")
                    @DisplayName("an operation that inherits security sends it")
                    fun inherits() =
                        helper()

                    @Test
                    @Tag("auth015")
                    @DisplayName("an operation with empty security sends none")
                    fun suppresses() {
                    }
                }
                """));

    assertThat(index.lookup("BaseApiTest", "an operation that inherits security sends it").id())
        .contains("auth046");
    assertThat(index.lookup("BaseApiTest", "an operation with empty security sends none").id())
        .contains("auth015");
  }

  @Test
  void shouldMatchTheKindOfNameTheRunnerReportedWhenADisplayNameEqualsAnotherIdentifier() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "kotlin",
                "ApiKeyAuthenticatorTest",
                """
                class ApiKeyAuthenticatorTest {
                    @Test
                    @Tag("authapikey015")
                    @DisplayName("valid query key is exposed in query params")
                    fun validQueryKeyPasses() {
                    }

                    @Test
                    @Tag("authapikey016")
                    @DisplayName("valid query key passes")
                    fun validQueryKeyPassesAndIsExposed() {
                    }
                }
                """));

    assertThat(index.lookup("ApiKeyAuthenticatorTest", "valid query key passes[jvm]").id())
        .contains("authapikey016");
    assertThat(
            index.lookup("ApiKeyAuthenticatorTest", "valid query key is exposed in query params").id())
        .contains("authapikey015");
    assertThat(index.lookup("ApiKeyAuthenticatorTest", "validQueryKeyPasses()").id())
        .contains("authapikey015");
  }

  @Test
  void shouldPreferTheLongerNameThatEndsTheReportedName() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "node",
                "selector",
                """
                // bhv: headers001
                test('returns false', () => {});
                // bhv: headers002
                test('json returns false', () => {});
                """));

    assertThat(index.lookup("", "HeaderSelector json returns false").id()).contains("headers002");
    assertThat(index.lookup("", "HeaderSelector returns false").id()).contains("headers001");
  }

  @Test
  void shouldMatchTheValueARunnerSubstitutesForAPlaceholder() {
    assertThat(TestIdIndex.key("a body that breaks %s is refused")).isEqualTo("abodythatbreaks*isrefused");
    assertThat(TestIdIndex.key("refuses $value for ${name}")).isEqualTo("refuses*for*");
    assertThat(TestIdIndex.matchLength("suiteabodythatbreaksmultipleofisrefused", "abodythatbreaks*isrefused"))
        .isEqualTo(24);
    assertThat(TestIdIndex.matchLength("abodythatbreaksmultipleofisrefusedtwice", "abodythatbreaks*isrefused"))
        .isEqualTo(-1);
  }

  @Test
  void shouldReportTwoIdsThatMatchEquallyWellAsAmbiguous() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "node",
                "selector",
                """
                // bhv: headers001
                test('returns false', () => {});
                // bhv: headers002
                test('returns false', () => {});
                """));

    TestIdIndex.Lookup lookup = index.lookup("", "returns false");

    assertThat(lookup.id()).isEmpty();
    assertThat(lookup.ambiguous()).containsExactly("headers001", "headers002");
  }

  @Test
  void shouldScanTheTestSourcesOfAnSdkAndSkipDependencies() throws IOException {
    write("test/retry.test.ts", "// bhv: transport014\ntest('retries on 503', () => {});\n");
    write(
        "node_modules/lib/x.test.ts", "// bhv: transport015\ntest('backs off', () => {});\n");
    write("README.md", "// bhv: transport016\ntest('documented', () => {});\n");

    TestIdIndex index = TestIdIndex.scan("node", sdk);

    assertThat(index.size()).isEqualTo(1);
    assertThat(index.lookup("retry", "retries on 503").id()).contains("transport014");
  }

  @Test
  void shouldReadSourcesWithLongUnterminatedLiteralsAndRunsOfSpacesInLinearTime() {
    String escapes = "\\a".repeat(200_000);
    String spaces = " ".repeat(200_000);
    String[][] hostile = {
      {"node", "it(\"" + escapes + "\n"},
      {"node", "describe(`" + escapes + "\n"},
      {"node", "test" + spaces + "\n"},
      {"java", "@DisplayName(\"a\"" + spaces + "\n"},
      {"java", "@DisplayName(\"a\" + " + spaces + "\n"},
      {"ruby", "it" + spaces + "\n"},
      {"ruby", "\n".repeat(100_000) + "x\n"},
    };
    for (String[] source : hostile) {
      assertTimeoutPreemptively(
          Duration.ofSeconds(5), () -> TestIdIndex.read(source[0], "hostile", source[1]));
    }
  }

  @Test
  void shouldReadAnEscapedQuoteInsideAStringLiteral() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "node", "retry.test.ts", "// bhv: transport014\nit('it\\'s fine', () => {});\n"));
    assertThat(index.size()).isEqualTo(1);
  }

  private void write(String path, String text) throws IOException {
    Path file = sdk.resolve(path);
    Files.createDirectories(file.getParent());
    Files.write(file, text.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void shouldNotGiveAMethodOfOneNestedJvmClassTheIdOfAnotherClass() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "SerializerTest",
                """
                class SerializerTest {
                  class PathTests {
                    @Tag("paths001")
                    void returnsTheString() {}
                  }
                  class QueryTests {
                  }
                }
                """));

    assertThat(index.lookup("SerializerTest$QueryTests", "returnsTheString()").id()).isEmpty();
    assertThat(index.lookup("SerializerTest$PathTests", "returnsTheString()").id())
        .contains("paths001");
  }

  @Test
  void shouldMatchAJavaTestByThePackageQualifiedBinaryNameTheReportNames() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ApiExceptionTest",
                "package com.example.petstore;\n\nclass ApiExceptionTest {\n  @Test\n"
                    + "  @Tag(\"misc023\")\n  @DisplayName(\"a 5 xx status with no specific class is a"
                    + " generic server error other statuses a generic error\")\n"
                    + "  void a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError() {}\n}\n"));

    assertThat(
            index.lookup(
                    "com.example.petstore.ApiExceptionTest",
                    "a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError")
                .id())
        .contains("misc023");
    assertThat(
            index.lookup(
                    "com.example.petstore.ApiExceptionTest",
                    "a 5 xx status with no specific class is a generic server error other statuses a generic error")
                .id())
        .contains("misc023");
  }

  @Test
  void shouldNotMatchAJavaTestWhosePackageIsNotTheReportedOne() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ApiExceptionTest",
                """
                package com.example.petstore;

                class ApiExceptionTest {
                  @Test
                  @Tag("misc023")
                  void keepsACause() {}
                }
                """));

    assertThat(index.lookup("com.example.ApiExceptionTest", "keepsACause()").id()).isEmpty();
  }

  @Test
  void shouldMatchAKotlinTestWhoseReportedNameCarriesTheJvmSuffix() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "kotlin",
                "ApiExceptionTest",
                "package com.example.petstore\n\nclass ApiExceptionTest {\n    @Test\n"
                    + "    @Tag(\"misc023\")\n    @DisplayName(\"a 5 xx status with no specific class is a"
                    + " generic server error other statuses a generic error\")\n"
                    + "    fun a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError() {\n    }\n}\n"));

    assertThat(
            index.lookup(
                    "com.example.petstore.ApiExceptionTest",
                    "a 5xx status with no specific class is a generic server error other statuses a generic error[jvm]")
                .id())
        .contains("misc023");
  }

  @Test
  void shouldMatchEachNestedJavaClassByItsPackageQualifiedBinaryName() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ObjectSerializerTest",
                """
                package com.example.petstore;

                class ObjectSerializerTest {
                  class DefaultTests {
                    @Tag("serialization003")
                    @DisplayName("a value that is not a class is kept")
                    void keepsValues() {}
                  }
                  class NativeValueFormatTests {
                    @Tag("serialization004")
                    void keepsValues() {}
                  }
                }
                """));

    assertThat(
            index.lookup("com.example.petstore.ObjectSerializerTest$NativeValueFormatTests", "keepsValues()")
                .id())
        .contains("serialization004");
    assertThat(
            index.lookup("com.example.petstore.ObjectSerializerTest$DefaultTests", "keepsValues()")
                .id())
        .contains("serialization003");
  }

  @Test
  void shouldIgnoreAClassKeywordInsideAStringOrComment() {
    String masked =
        TestIdIndex.maskLiterals(
            "package p;\n// class Ghost {\nclass Real {\n  @DisplayName(\"a class range\") void m() {}\n}\n");

    assertThat(TestIdIndex.jvmBinaryName(masked, masked.indexOf("void m"))).isEqualTo("p.Real");
  }

  @Test
  void shouldResolveTheIdsOfTheKotlinTestsOfAnInnerClassInTheGoldenSdk() throws IOException {
    Path golden =
        Path.of(
            "src/spec/resources/generated/kotlin/src/test/kotlin/com/example/petstore/ApiExceptionTest.kt");
    TestIdIndex index =
        new TestIdIndex(TestIdIndex.read("kotlin", "ApiExceptionTest", Files.readString(golden)));
    String suite = "com.example.petstore.ApiExceptionTest";

    assertThat(
            index.lookup(
                    suite,
                    "a URL written into diagnostics keeps scheme, host, port and path and drops query,"
                        + " userinfo and fragment[jvm]")
                .id())
        .contains("errors077");
    assertThat(
            index.lookup(suite, "a transport failure message never shows the query string of the request URL[jvm]")
                .id())
        .contains("errors078");
    assertThat(
            index.lookup(
                    suite,
                    "an error built without an HTTP response reports a status code of zero by default[jvm]")
                .id())
        .contains("errors084");
  }

  /** A string that ends in the word {@code it} is not a test whose name starts at its closing quote. */
  @Test
  void aRubyStringEndingInTheWordItOpensNoTestName() {
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "ruby",
                "retry_test",
                "MESSAGE = \"encode it before passing it\"\n"
                    + "x = 1\n".repeat(20_000)
                    + "describe 'retries' do\n  # bhv: transport014\n  it 'retries on 503' do\n  end\nend\n"));

    assertThat(index.size()).isEqualTo(1);
    assertThat(index.lookup("RetryTest", "test_0003_retries on 503").id()).contains("transport014");
  }

  @Test
  void everyGoldenTestDeclarationResolvesToItsOwnIdThroughTheReportMatch() {
    List<String> problems = new ArrayList<>();
    for (String language : GOLDEN_LANGUAGES) {
      TestIdIndex index =
          TestIdIndex.scan(language, Path.of("src/spec/resources/generated", language));
      if (index.size() == 0) {
        problems.add(language + ": no test carries an id");
      }
      for (TestIdIndex.Entry entry : index.entries()) {
        String suite = entry.suite();
        if (language.equals("kotlin") && suite.contains("$")) {
          suite = suite.substring(0, suite.indexOf('$'));
        }
        for (String name : entry.names()) {
          TestIdIndex.Lookup lookup = index.lookup(suite, name);
          if (!lookup.ambiguous().isEmpty() || !lookup.id().equals(Optional.of(entry.id()))) {
            problems.add(
                language + " " + entry.id() + " reported as \"" + name + "\" in \"" + suite
                    + "\" resolves to " + lookup.id() + " " + lookup.ambiguous());
          }
        }
      }
    }
    assertThat(problems).isEmpty();
  }
}
