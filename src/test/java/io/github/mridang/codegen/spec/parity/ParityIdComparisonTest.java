package io.github.mridang.codegen.spec.parity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class ParityIdComparisonTest {

  private static final TestCatalogue CATALOGUE =
      TestCatalogue.parse(
          """
          transport014 | Retries on 503
          retries007 | Backs off between attempts
          authoauth031 | Refreshes an expired token | multi
          """);

  private static final Map<String, String> STYLES =
      Map.of(
          "java", "RetriesOn503 | transport014",
          "kotlin", "RetriesOn503 | transport014",
          "csharp", "RetriesOn503 | transport014",
          "php", "test_retries_on_503 | transport014",
          "python", "test_retries_on_503 | transport014",
          "ruby", "test_0001_retries on 503 | transport014",
          "node", "retries on 503 | transport014",
          "dart", "retries on 503 | transport014",
          "go", "TestRetriesOn503 | transport014",
          "rust", "test_retries_on_503 | transport014");

  /**
   * A summary of the reported tests, each written {@code "<reported name> | <id>"}, or just the
   * name for a test whose metadata carries no id.
   */
  private static ParitySummary summary(String language, String... tests) {
    List<String> names = new ArrayList<>();
    Map<String, String> ids = new TreeMap<>();
    for (String test : tests) {
      int bar = test.lastIndexOf(" | ");
      String name = bar < 0 ? test : test.substring(0, bar);
      names.add(name);
      if (bar >= 0) {
        ids.put(name, test.substring(bar + 3));
      }
    }
    return new ParitySummary(language, 1L, names.size(), new TreeSet<>(), List.of(), names, ids, Map.of());
  }

  /** As {@link #full(String)}, with the transport014 test skipped by the runner. */
  private static ParitySummary withSkippedRetry(String language, String... otherTests) {
    List<String> tests = new ArrayList<>(List.of(otherTests));
    tests.add("BacksOff | retries007");
    tests.add("Refreshes | authoauth031");
    ParitySummary ran = summary(language, tests.toArray(new String[0]));
    List<String> names = new ArrayList<>(ran.names());
    names.add("SkippedRetry");
    return new ParitySummary(
        language,
        1L,
        names.size(),
        new TreeSet<>(),
        List.of(),
        names,
        ran.ids(),
        Map.of("SkippedRetry", "transport014"));
  }

  private static ParitySummary full(String language) {
    return summary(
        language,
        STYLES.getOrDefault(language, "testRetriesOn503() | transport014"),
        "BacksOff | retries007",
        "Refreshes | authoauth031");
  }

  private static Map<String, ParitySummary> present(String... languages) {
    Map<String, ParitySummary> present = new TreeMap<>();
    for (String language : languages) {
      present.put(language, full(language));
    }
    return present;
  }

  private static List<String> compare(
      Map<String, ParitySummary> present, TestCatalogueExceptions exceptions) {
    return ParityIdComparison.compare(present, CATALOGUE, exceptions);
  }

  @Test
  void shouldPassWhenEveryLanguageCoversTheCatalogue() {
    assertThat(compare(present("java", "go", "ruby", "swift"), TestCatalogueExceptions.empty()))
        .isEmpty();
  }

  @Test
  void shouldCountTheRowsOfOneParameterisedTestAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>(present("java", "go", "ruby", "swift"));
    present.put(
        "csharp",
        summary(
            "csharp",
            "Test.Api.RetriesTest.RetriesOn503(status: 502, expected: typeof(Foo)) | transport014",
            "Test.Api.RetriesTest.RetriesOn503(status: 503, expected: typeof(Foo)) | transport014",
            "Test.Api.RetriesTest.BacksOffBetweenAttempts() | retries007",
            "Test.Api.AuthTest.RefreshesAnExpiredToken() | authoauth031"));
    present.put(
        "php",
        summary(
            "php",
            "retries on 503 with data set \"(['abc'], 'abc') #1\" | transport014",
            "retries on 503 with data set \"(['abc'], 'abc') #2\" | transport014",
            "backs off between attempts | retries007",
            "refreshes an expired token | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldCountTheRowsOfAPytestParameterisedTestAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "python",
        summary(
            "python",
            "test_retries_on_503[a-b-c] | transport014",
            "test_retries_on_503[d-e-f] | transport014",
            "test_retries_on_503[a[b]-a%5Bb%5D] | transport014",
            "BacksOff | retries007",
            "Refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldCountTheRowsOfAJavaInvocationParameterisedTestAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "java",
        summary(
            "java",
            "RetriesOn503(String)[1] | transport014",
            "RetriesOn503(String)[2] | transport014",
            "BacksOff | retries007",
            "Refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldCountTheRowsOfAGoSubtestParameterisedTestAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "go",
        summary(
            "go",
            "TestRetriesOn503/sub_one | transport014",
            "TestRetriesOn503/sub_two | transport014",
            "BacksOff | retries007",
            "Refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldCountTheRowsOfARubyNumberParameterisedTestAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "ruby",
        summary(
            "ruby",
            "test_0005_retries on 503 | transport014",
            "test_0006_retries on 503 | transport014",
            "BacksOff | retries007",
            "Refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldCountCsharpRowsWithUnbalancedQuotedArgumentsAsOneTest() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "csharp",
        summary(
            "csharp",
            "Test.A.RetriesOn503(character: \")\") | transport014",
            "Test.A.RetriesOn503(character: \"(\") | transport014",
            "Test.A.BacksOff() | retries007",
            "Test.A.Refreshes() | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldKeepRowsThatDifferAfterTheTokenAsSeparateTests() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "dart",
        summary(
            "dart",
            "retries on 503 | transport014",
            "retries on 502 | transport014",
            "backs off | retries007",
            "refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("dart: duplicate ids");
  }

  @Test
  void shouldStillReportTwoDifferentTestsForTheSameBehaviour() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put(
        "csharp",
        summary(
            "csharp",
            "Test.Api.RetriesTest.RetriesOn503() | transport014",
            "Test.Api.OtherTest.AlsoRetriesOn503() | transport014",
            "Test.Api.RetriesTest.BacksOffBetweenAttempts() | retries007",
            "Test.Api.AuthTest.RefreshesAnExpiredToken() | authoauth031"));
    present.put("java", full("java"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .anySatisfy(problem -> assertThat(problem).contains("duplicate ids"));
  }

  @Test
  void shouldListAMissingIdWithItsPromise() {
    Map<String, ParitySummary> present = present("java");
    present.put("go", summary("go", "TestRetries | transport014"));

    List<String> problems = compare(present, TestCatalogueExceptions.empty());

    assertThat(problems).hasSize(1);
    assertThat(problems.get(0))
        .startsWith("go: missing behaviours")
        .contains("retries007 - Backs off between attempts")
        .contains("authoauth031 - Refreshes an expired token");
  }

  @Test
  void shouldAcceptAMissingIdThatIsExcepted() {
    Map<String, ParitySummary> present = present("java");
    present.put("go", summary("go", "TestRetries | transport014"));
    TestCatalogueExceptions exceptions =
        TestCatalogueExceptions.parse(
            "go | retries007 | no backoff hook\ngo | authoauth031 | no oauth in go");

    assertThat(compare(present, exceptions)).isEmpty();
  }

  @Test
  void shouldReportABehaviourWhoseOnlyTestWasSkippedAsMissing() {
    Map<String, ParitySummary> present = Map.of("elixir", withSkippedRetry("elixir"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("elixir: missing behaviours")
        .contains("transport014 - Retries on 503 (its only test was skipped)");
  }

  @Test
  void shouldAcceptASkippedTestThatIsExcepted() {
    Map<String, ParitySummary> present = Map.of("elixir", withSkippedRetry("elixir"));

    assertThat(
            compare(
                present,
                TestCatalogueExceptions.parse("elixir | transport014 | no retry timer here\n")))
        .isEmpty();
  }

  @Test
  void shouldAcceptASkippedTestWhoseBehaviourAnotherTestCovers() {
    Map<String, ParitySummary> present =
        Map.of("node", withSkippedRetry("node", "SkippedRetry | transport014"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldReportATestThatCarriesTheIdOfAnotherLanguage() {
    TestCatalogue catalogue = TestCatalogue.parse("langrust084 | Sees the edited headers\n");
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put("php", summary("php", "sees the edited headers | langrust084"));
    present.put("rust", summary("rust", "sees_the_edited_headers | langrust084"));

    assertThat(
            ParityIdComparison.compare(present, catalogue, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("php: ids of another language")
        .contains("langrust084 (sees the edited headers)");
  }

  @Test
  void shouldReportAStaleException() {
    TestCatalogueExceptions exceptions =
        TestCatalogueExceptions.parse("java | retries007 | no backoff hook");

    assertThat(compare(present("java"), exceptions))
        .singleElement()
        .asString()
        .contains("java: stale exception retries007")
        .contains("no backoff hook");
  }

  @Test
  void shouldReportAnExceptionForAnIdThatIsNotInTheCatalogue() {
    TestCatalogueExceptions exceptions = TestCatalogueExceptions.parse("java | gone001 | old");

    assertThat(compare(present("java"), exceptions))
        .singleElement()
        .asString()
        .contains("java: exception for gone001")
        .contains("not in the catalogue");
  }

  @Test
  void shouldReportAnUnknownId() {
    Map<String, ParitySummary> present = present("java");
    present.put(
        "python",
        summary(
            "python",
            "test_a | transport014",
            "test_b | retries007",
            "test_c | authoauth031",
            "test_d | typo999"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("python: unknown ids")
        .contains("typo999 (test_d)");
  }

  @Test
  void shouldReportADuplicateIdUnlessTheBehaviourIsMulti() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put("java", full("java"));
    present.put(
        "node",
        summary(
            "node",
            "A | transport014",
            "B | transport014",
            "C | retries007",
            "D | authoauth031",
            "E | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("node: duplicate ids")
        .contains("transport014 in A, B")
        .doesNotContain("authoauth031");
  }

  @Test
  void shouldReadTheIdFromTheMetadataAndNeverFromTheName() {
    Map<String, ParitySummary> present = present("java");
    present.put(
        "go",
        summary(
            "go",
            "TestBhvTransport014_RetriesOn503",
            "TestBacksOff | retries007",
            "TestRefreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .anySatisfy(
            problem ->
                assertThat(problem)
                    .contains("go: tests without a behaviour id (1)")
                    .contains("TestBhvTransport014_RetriesOn503"));
  }

  @Test
  void shouldListTestsWithoutAnIdUnlessTheLanguageIsExcepted() {
    Map<String, ParitySummary> present = present("java");
    present.put(
        "rust",
        summary(
            "rust",
            "test_a | transport014",
            "test_b | retries007",
            "test_c | authoauth031",
            "test_builder_is_fluent"));

    assertThat(compare(present, TestCatalogueExceptions.empty()))
        .singleElement()
        .asString()
        .contains("rust: tests without a behaviour id (1)")
        .contains("test_builder_is_fluent");
    assertThat(compare(present, TestCatalogueExceptions.parse("rust | *unnumbered | harness")))
        .isEmpty();
  }

  @Test
  void shouldReportAStaleUnnumberedException() {
    assertThat(compare(present("java"), TestCatalogueExceptions.parse("java | *unnumbered | x")))
        .singleElement()
        .asString()
        .contains("java: stale exception *unnumbered");
  }

  @Test
  void shouldFailAnUnreadableReportAndAZeroTestLanguage() {
    Map<String, ParitySummary> present = present("java");
    present.put(
        "go",
        new ParitySummary("go", 1L, 0, new TreeSet<>(), List.of("cannot read a.xml"), List.of()));

    List<String> problems = compare(present, TestCatalogueExceptions.empty());

    assertThat(problems).contains("go: cannot read a.xml", "go: the reports hold zero tests");
  }

  @Test
  void shouldTreatALanguageOnlyIdAsBelongingToThatLanguageAlone() {
    assertThat(ParityIdComparison.belongsToAnotherLanguage("langjava001", "go")).isTrue();
    assertThat(ParityIdComparison.belongsToAnotherLanguage("langjava001", "java")).isFalse();
    assertThat(ParityIdComparison.belongsToAnotherLanguage("langgo012", "go")).isFalse();
    assertThat(ParityIdComparison.belongsToAnotherLanguage("auth031", "go")).isFalse();
  }

  @Test
  void shouldCountTestsWithTheSameNameInDifferentSuitesSeparately() {
    Map<String, ParitySummary> present = new TreeMap<>();
    present.put("java", full("java"));
    present.put(
        "elixir",
        summary(
            "elixir",
            ParitySummary.qualify("ConfigurationTest", "test builder sets all fields")
                + " | transport014",
            ParitySummary.qualify("TransportOptionsTest", "test builder sets all fields")
                + " | retries007",
            "Refreshes | authoauth031"));

    assertThat(compare(present, TestCatalogueExceptions.empty())).isEmpty();
  }

  @Test
  void shouldStripAQuotedInputValueThatHoldsAParenthesis() {
    assertThat(
            ParityIdComparison.withoutInputValues(
                "a path value keeps sub delimiters literal(character: \"(\")"))
        .isEqualTo("a path value keeps sub delimiters literal");
    assertThat(
            ParityIdComparison.withoutInputValues(
                "a path value keeps sub delimiters literal(character: \")\")"))
        .isEqualTo("a path value keeps sub delimiters literal");
  }

  @Test
  void shouldStripAnArgumentListThatHoldsAnEscapedQuote() {
    assertThat(
            ParityIdComparison.withoutInputValues(
                "path is segment encoded once(character: \"\\\"\", encoded: \"%22\")"))
        .isEqualTo("path is segment encoded once");
  }

  @Test
  void shouldStripAnArgumentListThatTheRunnerTruncated() {
    assertThat(
            ParityIdComparison.withoutInputValues(
                "an unusable device authorization response is a token error(body: \"{\\\"device_code\\\":\\\"\\\"\u00B7\u00B7\u00B7\", expected: \"Device authorization response missing or empty dev\"\u00B7\u00B7\u00B7)"))
        .isEqualTo("an unusable device authorization response is a token error");
  }

  @Test
  void shouldKeepAParenthesisThatIsPartOfTheDisplayName() {
    assertThat(
            ParityIdComparison.withoutInputValues(
                "a value (for example) is rejected(status: 400)"))
        .isEqualTo("a value (for example) is rejected");
  }
}
