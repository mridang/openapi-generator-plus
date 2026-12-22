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
              "separator -first",
              "separator -last",
              "collection vars",
              "text description",
              "project generateTests",
              "lambda docComment"));

  private static Map<String, Integer> scan(String template) {
    return SCANNER.scan(template);
  }

  @Test
  void aLoopOverAListedCollectionMayStay() {
    assertTrue(scan("{{#vars}}{{name}} {{type}}{{^-last}}, {{/-last}}{{/vars}}").isEmpty());
  }

  @Test
  void aLoopOverADecidedCollectionMayStay() {
    assertTrue(
        scan("{{#vendorExtensions.decided.fields}}{{name}} {{typeText}}{{/vendorExtensions.decided.fields}}")
            .isEmpty());
  }

  @Test
  void aGateAroundOnePrintedValueMayStay() {
    assertTrue(scan("{{#description}}// {{{description}}}\n{{/description}}").isEmpty());
    assertTrue(scan("{{#vendorExtensions.decided.doc}}/** {{{.}}} */{{/vendorExtensions.decided.doc}}").isEmpty());
  }

  @Test
  void aWhitelistedLambdaMayWrapTheOneValue() {
    assertTrue(scan("{{#description}}{{#lambda.docComment}}{{{.}}}{{/lambda.docComment}}{{/description}}").isEmpty());
  }

  @Test
  void aSeparatorAroundLiteralTextMayStay() {
    assertTrue(scan("{{#vars}}{{name}}{{^-last}}, {{/-last}}{{/vars}}").isEmpty());
  }

  @Test
  void aSeparatorThatPrintsAValueIsABranch() {
    assertEquals(Map.of("branch:-first", 1), scan("{{#vars}}{{#-first}}{{name}}{{/-first}}{{/vars}}"));
  }

  @Test
  void anElsePairIsTwoBranches() {
    assertEquals(
        Map.of("branch:description", 2),
        scan("{{#description}}{{{.}}}{{/description}}{{^description}}none{{/description}}"));
  }

  @Test
  void anInvertedSectionOverACollectionIsABranch() {
    assertEquals(Map.of("branch:vars", 1), scan("{{^vars}}no fields{{/vars}}"));
  }

  @Test
  void anInvertedSectionOnADecidedValueIsABranch() {
    assertEquals(
        Map.of("branch:vendorExtensions.decided.doc", 1),
        scan("{{^vendorExtensions.decided.doc}}undocumented{{/vendorExtensions.decided.doc}}"));
  }

  @Test
  void aConditionThatChoosesLiteralTextIsABranch() {
    assertEquals(
        Map.of("branch:vendorExtensions.decided.enumeration", 1),
        scan("{{#vendorExtensions.decided.enumeration}}enum{{/vendorExtensions.decided.enumeration}}"));
  }

  @Test
  void aConditionAroundSeveralValuesIsABranch() {
    assertEquals(Map.of("branch:description", 1), scan("{{#description}}{{a}}{{b}}{{/description}}"));
  }

  @Test
  void aNestedConditionIsABranch() {
    assertEquals(
        Map.of("branch:description", 1, "section:isDate", 1),
        scan("{{#description}}{{#isDate}}{{x}}{{/isDate}}{{/description}}"));
  }

  @Test
  void aPartialInsideAGateIsABranch() {
    assertEquals(Map.of("branch:description", 1), scan("{{#description}}{{>other}}{{/description}}"));
  }

  @Test
  void aChainOverADottedPathIntoADecidedValueIsCountedLinkByLink() {
    assertEquals(
        Map.of("branch:shape.date", 2, "branch:shape.uuid", 1),
        scan(
            "{{#vendorExtensions.decided.fields}}"
                + "{{#shape.date}}#[serde(with = \"date\")]{{/shape.date}}"
                + "{{^shape.date}}{{#shape.uuid}}#[serde(with = \"uuid\")]{{/shape.uuid}}{{/shape.date}}"
                + "{{/vendorExtensions.decided.fields}}"));
  }

  @Test
  void aBareNameThatSomeViewAnswersIsNotKnownOutsideADecidedScope() {
    assertEquals(Map.of("section:enumeration", 1), scan("{{#enumeration}}{{x}}{{/enumeration}}"));
    assertTrue(
        scan("{{#vendorExtensions.decided}}{{#enumeration}}{{x}}{{/enumeration}}{{/vendorExtensions.decided}}")
            .isEmpty());
  }

  @Test
  void anUpstreamFlagSectionIsAViolationAndAnInvertedOneToo() {
    assertEquals(Map.of("section:isDate", 2), scan("{{#isDate}}a{{/isDate}}{{^isDate}}b{{/isDate}}"));
  }

  @Test
  void aVendorExtensionThatIsNotTheDecidedViewIsAViolation() {
    assertEquals(
        Map.of("section:vendorExtensions.op.streamOnly", 1),
        scan("{{#vendorExtensions.op.streamOnly}}x{{/vendorExtensions.op.streamOnly}}"));
  }

  @Test
  void aLambdaOutsideTheWhitelistIsCountedByName() {
    assertEquals(Map.of("lambda:rbsType", 1), scan("{{#lambda.rbsType}}{{{t}}}{{/lambda.rbsType}}"));
  }

  @Test
  void aDecidedFieldThatDoesNotExistIsAViolation() {
    assertEquals(
        Map.of("section:vendorExtensions.decided.noSuchDecision", 1),
        scan("{{#vendorExtensions.decided.noSuchDecision}}{{x}}{{/vendorExtensions.decided.noSuchDecision}}"));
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

  @Test
  void aBraceRunOfTheGeneratedLanguageHidesNoTagAfterIt() {
    for (String code : List.of(
        "deserialize(b\"not json {{{\");",
        "x := [][]byte{{}, []byte(\"payload\")}",
        "{{:ok, state.token}, {state, 1}}",
        "format!(r#\"{{\"a\":\"{}\"}}\"#, 1)")) {
      assertEquals(Map.of("section:unknownFlag", 1), scan(code + "\n{{#unknownFlag}}x{{/unknownFlag}}"), code);
    }
  }

  @Test
  void aCommentMayHoldABrace() {
    assertEquals(List.of("! a { b", "c", "{d"), ThinTemplateScanner.tags("{{! a { b }}{{ c }}{{{d}}}"));
  }
}
