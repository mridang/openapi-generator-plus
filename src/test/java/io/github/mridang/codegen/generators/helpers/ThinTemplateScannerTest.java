package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThinTemplateScannerTest {

  private static final ThinTemplateScanner SCANNER =
      ThinTemplateScanner.fromVocabularyLines(
          List.of(
              "# comment",
              "",
              "collection vars",
              "text description",
              "project generateTests",
              "lambda docComment"));

  @Test
  void aTemplateThatOnlyPrintsAndLoopsHasNoViolations() {
    assertTrue(
        SCANNER
            .scan(
                "{{#vars}}{{name}}{{^-last}}, {{/-last}}{{/vars}}"
                    + "{{#description}}{{{description}}}{{/description}}"
                    + "{{#generateTests}}t{{/generateTests}}"
                    + "{{#lambda.docComment}}{{{x}}}{{/lambda.docComment}}")
            .isEmpty());
  }

  @Test
  void anUpstreamFlagSectionIsAViolationAndAnInvertedOneToo() {
    assertEquals(Map.of("section:isDate", 2), SCANNER.scan("{{#isDate}}a{{/isDate}}{{^isDate}}b{{/isDate}}"));
  }

  @Test
  void aVendorExtensionThatIsNotTheDecidedViewIsAViolation() {
    assertEquals(
        Map.of("section:vendorExtensions.op.streamOnly", 1),
        SCANNER.scan("{{#vendorExtensions.op.streamOnly}}x{{/vendorExtensions.op.streamOnly}}"));
  }

  @Test
  void aLambdaOutsideTheWhitelistIsCountedByName() {
    assertEquals(
        Map.of("lambda:rbsType", 1),
        SCANNER.scan("{{#lambda.rbsType}}{{{t}}}{{/lambda.rbsType}}"));
  }

  @Test
  void aDecidedFieldIsAllowedAndAnUnknownDecidedFieldIsNot() {
    assertTrue(
        SCANNER
            .scan("{{#vendorExtensions.decided}}{{#enumeration}}x{{/enumeration}}{{/vendorExtensions.decided}}")
            .isEmpty());
    assertEquals(
        Map.of("section:vendorExtensions.decided.noSuchDecision", 1),
        SCANNER.scan("{{#vendorExtensions.decided.noSuchDecision}}x{{/vendorExtensions.decided.noSuchDecision}}"));
  }

  @Test
  void aTemplateThatCannotBeParsedIsCounted() {
    assertEquals(Map.of("unparseable", 1), SCANNER.scan("{{#vars}}never closed"));
  }

  @Test
  void aVocabularyLineWithAnUnknownKindIsRefused() {
    assertThrows(
        IllegalArgumentException.class,
        () -> ThinTemplateScanner.fromVocabularyLines(List.of("flag isDate")));
  }
}
