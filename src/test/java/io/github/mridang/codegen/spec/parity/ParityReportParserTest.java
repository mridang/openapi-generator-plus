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
                """
                package com.example;

                class ConfigurationTest {
                  @Test
                  @Tag("config007")
                  void builderIsFluent() {}
                }
                """));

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
            "package com.example;\n\nclass BasicAuthTest {\n  @Tag(\"authbasic006\")\n  void redactsSecret() {}\n}\n"));
    entries.addAll(
        TestIdIndex.read(
            "java",
            "BearerAuthTest",
            "package com.example;\n\nclass BearerAuthTest {\n  @Tag(\"authbearer006\")\n  void redactsSecret() {}\n}\n"));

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
                """
                package com.example;

                class ConfigurationTest {
                  @Tag("config007")
                  void builderIsFluent() {}
                  @Tag("config008")
                  void builderIsFluent() {}
                }
                """));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids()).isEmpty();
    assertThat(summary.errors())
        .singleElement()
        .asString()
        .contains("builderIsFluent")
        .contains("[config007, config008]");
  }

  @Test
  void shouldKeepTheIdOfASkippedTestApartFromTheIdsThatRan() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.ConfigurationTest'>"
            + "<testcase classname='com.example.ConfigurationTest' name='builderIsFluent'>"
            + "<system-out>built</system-out></testcase>"
            + "<testcase classname='com.example.ConfigurationTest' name='decodesBr'>"
            + "<skipped message='no codec'/></testcase>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ConfigurationTest",
                """
                package com.example;

                class ConfigurationTest {
                  @Tag("config007")
                  void builderIsFluent() {}
                  @Tag("transport004")
                  void decodesBr() {}
                }
                """));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.total()).isEqualTo(2);
    assertThat(summary.ids().values()).containsExactly("config007");
    assertThat(summary.skipped())
        .containsExactly(
            Map.entry(
                ParitySummary.qualify("com.example.ConfigurationTest", "decodesBr"),
                "transport004"));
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
                """
                package com.example;

                class ObjectSerializerTest {
                  class DeserializationErrorWrappingTests {
                    @Tag("serializationobject021")
                    void anAbsoluteURIIsAcceptedVerbatim(String uri) {}
                  }
                }
                """));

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
                """
                package com.example;

                class SerializerTest {
                  class FirstTests {
                    @Tag("serialization001")
                    void sameName() {}
                  }
                  class SecondTests {
                    @Tag("serialization002")
                    void sameName() {}
                  }
                }
                """));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids().values())
        .containsExactlyInAnyOrder("serialization001", "serialization002");
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordTheIdOfAJavaTestWhosePackageQualifiedClassNameTheReportNames() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.petstore.ApiExceptionTest'>"
            + "<testcase classname='com.example.petstore.ApiExceptionTest'"
            + " name='a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "java",
                "ApiExceptionTest",
                "package com.example.petstore;\n\nclass ApiExceptionTest {\n  @Test\n"
                    + "  @Tag(\"misc023\")\n  @DisplayName(\"a 5 xx status with no specific class is a"
                    + " generic server error other statuses a generic error\")\n"
                    + "  void a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError() {}\n}\n"));

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids())
        .containsExactly(
            Map.entry(
                ParitySummary.qualify(
                    "com.example.petstore.ApiExceptionTest",
                    "a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError"),
                "misc023"));
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordTheIdOfAKotlinTestWhoseReportedNameCarriesTheJvmSuffix() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.petstore.ApiExceptionTest'>"
            + "<testcase classname='com.example.petstore.ApiExceptionTest'"
            + " name='a 5xx status with no specific class is a generic server error other statuses"
            + " a generic error[jvm]'/>"
            + "</testsuite>");
    TestIdIndex index =
        new TestIdIndex(
            TestIdIndex.read(
                "kotlin",
                "ApiExceptionTest",
                "package com.example.petstore\n\nclass ApiExceptionTest {\n    @Test\n"
                    + "    @Tag(\"misc023\")\n    @DisplayName(\"a 5 xx status with no specific class is a"
                    + " generic server error other statuses a generic error\")\n"
                    + "    fun a5xxStatusWithNoSpecificClassIsAGenericServerErrorOtherStatusesAGenericError() {\n    }\n}\n"));

    ParitySummary summary = ParityReportParser.parse("kotlin", reports, 1L, index);

    assertThat(summary.ids())
        .containsExactly(
            Map.entry(
                ParitySummary.qualify(
                    "com.example.petstore.ApiExceptionTest",
                    "a 5xx status with no specific class is a generic server error other statuses"
                        + " a generic error[jvm]"),
                "misc023"));
    assertThat(summary.errors()).isEmpty();
  }

  @Test
  void shouldRecordTheIdOfEachNestedJavaClassWhoseDisplayNameMentionsAClass() throws IOException {
    write(
        "TEST-a.xml",
        "<testsuite name='com.example.petstore.ObjectSerializerTest$DefaultTests'>"
            + "<testcase classname='com.example.petstore.ObjectSerializerTest$DefaultTests'"
            + " name='keepsValues'/>"
            + "</testsuite>");
    write(
        "TEST-b.xml",
        "<testsuite name='com.example.petstore.ObjectSerializerTest$NativeValueFormatTests'>"
            + "<testcase classname='com.example.petstore.ObjectSerializerTest$NativeValueFormatTests'"
            + " name='keepsValues'/>"
            + "</testsuite>");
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

    ParitySummary summary = ParityReportParser.parse("java", reports, 1L, index);

    assertThat(summary.ids().values())
        .containsExactlyInAnyOrder("serialization003", "serialization004");
    assertThat(summary.errors()).isEmpty();
  }
}
