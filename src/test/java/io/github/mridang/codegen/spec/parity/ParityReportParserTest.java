package io.github.mridang.codegen.spec.parity;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("NullAway.Init")
class ParityReportParserTest {

  @TempDir Path reports;

  private void write(String name, String xml) throws IOException {
    Files.write(reports.resolve(name), xml.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void shouldReadAPerClassSurefireReport() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.petstore.ConfigurationTest' tests='2'>"
            + "<testcase classname='com.example.petstore.ConfigurationTest' name='builderIsFluent'/>"
            + "<testcase classname='com.example.petstore.ConfigurationTest' name='invalidEnumValueThrows'/>"
            + "</testsuite>");

    ParitySummary summary = ParityReportParser.parse("java", reports, 5L);

    assertThat(summary.total()).isEqualTo(2);
    assertThat(summary.writtenAt()).isEqualTo(5L);
    assertThat(summary.keys())
        .containsExactly("configuration::builderisfluent", "configuration::invalidenumvaluethrows");
    assertThat(summary.errors()).isEmpty();
    assertThat(summary.names())
        .extracting(ParitySummary::nameOf)
        .containsExactly("builderIsFluent", "invalidEnumValueThrows");
  }

  @Test
  void shouldReadEverySuiteOfACombinedReportAndKeepCasesOfSuitesThatHoldSuites() throws IOException {
    write(
        "junit.xml",
        "<testsuites><testsuite name=''>"
            + "<testsuite name='Tests\\ApiExceptionTest'>"
            + "<testcase classname='Tests.ApiExceptionTest' name='keeps a cause'/>"
            + "<testsuite name='nested'>"
            + "<testcase classname='Tests.ApiExceptionTest' name='keeps a cause with data set \"a\"'/>"
            + "<testcase classname='Tests.ApiExceptionTest' name='keeps a cause with data set \"b\"'/>"
            + "</testsuite></testsuite></testsuite></testsuites>");

    ParitySummary summary = ParityReportParser.parse("php", reports, 1L);

    assertThat(summary.total()).isEqualTo(3);
    assertThat(summary.keys()).containsExactly("apierror::keepsacause");
  }

  @Test
  void shouldIgnoreFilesThatAreNotXmlReports() throws IOException {
    write("TEST-a.xml", "<testsuite name='x'><testcase classname='A' name='test_one'/></testsuite>");
    Files.write(reports.resolve("notes.txt"), new byte[] {1});
    write("other.xml", "<coverage/>");

    ParitySummary summary = ParityReportParser.parse("python", reports, 1L);

    assertThat(summary.total()).isEqualTo(1);
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordAReportThatIsNotWellFormedInsteadOfSkippingIt() throws IOException {
    write(
        "junit.xml",
        "<testsuites><testsuite name='t'><testcase classname='test.x' name='a\u000cb'/>"
            + "</testsuite></testsuites>");

    ParitySummary summary = ParityReportParser.parse("dart", reports, 1L);

    assertThat(summary.total()).isZero();
    assertThat(summary.errors()).hasSize(1);
    assertThat(summary.errors().get(0)).contains("cannot read junit.xml");
  }

  @Test
  void shouldRecordAMissingReportsDirectory() {
    ParitySummary summary = ParityReportParser.parse("go", reports.resolve("absent"), 1L);

    assertThat(summary.total()).isZero();
    assertThat(summary.errors()).hasSize(1);
    assertThat(summary.errors().get(0)).contains("no reports directory");
  }

  @Test
  void shouldRecordTheIdOfEachTestFromTheIndex() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.ConfigurationTest' tests='2'>"
            + "<testcase classname='com.example.ConfigurationTest' name='builderIsFluent'/>"
            + "<testcase classname='com.example.ConfigurationTest' name='helperRuns'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ConfigurationTest",
                "class ConfigurationTest {\n  @Test\n  @Tag(\"config007\")\n"
                    + "  void builderIsFluent() {}\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids())
        .containsExactly(
            Map.entry(
                ParitySummary.qualify(
                    "com.example.ConfigurationTest",
                    "builderIsFluent"),
                "config007"));
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordTheIdOfEachOfTwoTestsWithTheSameNameInDifferentClasses() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.BasicAuthTest'>"
            + "<testcase classname='com.example.BasicAuthTest' name='redactsSecret'/>"
            + "</testsuite>");
    write(
        "TEST-b.xml",
        "<testsuite name='com.example.BearerAuthTest'>"
            + "<testcase classname='com.example.BearerAuthTest' name='redactsSecret'/>"
            + "</testsuite>");
    List<TestIdIndex.Entry> entries = new ArrayList<>();
    entries.addAll(
        TestIdIndex.read(
            "java",
            "BasicAuthTest",
            "class BasicAuthTest {\n  @Tag(\"authbasic006\")\n  void redactsSecret() {}\n}\n"));
    entries.addAll(
        TestIdIndex.read(
            "java",
            "BearerAuthTest",
            "class BearerAuthTest {\n  @Tag(\"authbearer006\")\n  void redactsSecret() {}\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, new TestIdIndex(entries));

    assertThat(summary.ids().values()).containsExactlyInAnyOrder("authbasic006", "authbearer006");
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordATestThatTwoIdsMatchEquallyWellAsAnError() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.ConfigurationTest'>"
            + "<testcase classname='com.example.ConfigurationTest' name='builderIsFluent'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ConfigurationTest",
                "class ConfigurationTest {\n  @Tag(\"config007\")\n  void builderIsFluent() {}\n"
                    + "  @Tag(\"config008\")\n  void builderIsFluent() {}\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids()).isEmpty();
    assertThat(summary.errors())
        .singleElement()
        .asString()
        .contains("builderIsFluent")
        .contains("[config007, config008]");
  }

  @Test
  void shouldReportZeroTestsForAnEmptyDirectoryWithoutAnError() {
    ParitySummary summary = ParityReportParser.parse("go", reports, 1L);

    assertThat(summary.total()).isZero();
    assertThat(summary.keys()).isEmpty();
  }

  @Test
  void shouldKeyANestedJvmTestByItsClassWhenTheSameTestIsListedUnderSeveralSuites()
      throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.ObjectSerializerTest$NativeValueFormatTests'>"
            + "<testcase classname='com.example.ObjectSerializerTest$DeserializationErrorWrappingTests'"
            + " name='anAbsoluteURIIsAcceptedVerbatim'/>"
            + "</testsuite>");
    write(
        "TEST-b.xml",
        "<testsuite name='com.example.ObjectSerializerTest$DeserializationErrorWrappingTests'>"
            + "<testcase classname='com.example.ObjectSerializerTest$DeserializationErrorWrappingTests'"
            + " name='anAbsoluteURIIsAcceptedVerbatim'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ObjectSerializerTest",
                "class ObjectSerializerTest {\n  class DeserializationErrorWrappingTests {\n"
                    + "    @Tag(\"serializationobject021\")\n"
                    + "    void anAbsoluteURIIsAcceptedVerbatim(String uri) {}\n  }\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids())
        .containsExactly(
            Map.entry(
                ParitySummary.qualify(
                    "com.example.ObjectSerializerTest$DeserializationErrorWrappingTests",
                    "anAbsoluteURIIsAcceptedVerbatim"),
                "serializationobject021"));
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldGiveEachNestedJvmClassItsOwnIdForAMethodOfTheSameName() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.SerializerTest$FirstTests'>"
            + "<testcase classname='com.example.SerializerTest$FirstTests' name='sameName'/>"
            + "</testsuite>");
    write(
        "TEST-b.xml",
        "<testsuite name='com.example.SerializerTest$SecondTests'>"
            + "<testcase classname='com.example.SerializerTest$SecondTests' name='sameName'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "SerializerTest",
                "class SerializerTest {\n  class FirstTests {\n    @Tag(\"serialization001\")\n"
                    + "    void sameName() {}\n  }\n  class SecondTests {\n"
                    + "    @Tag(\"serialization002\")\n    void sameName() {}\n  }\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids().values())
        .containsExactlyInAnyOrder("serialization001", "serialization002");
    assertThat(summary.errors()).isEmpty();
  }
}
