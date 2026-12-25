package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.samskivert.mustache.Mustache;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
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
              "flag hasServers",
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
  void aBraceRunOfTheGeneratedLanguageIsNoTag() {
    final String section = "\n{{#undecided}}x{{/undecided}}";
    for (final String code :
        List.of(
            "deserialize(b\"not valid json {{{\");",
            "[][]byte{{}, []byte(\"payload\")}",
            "{:reply, {{:ok, state.access_token}, state}}",
            "format!(r#\"{{\"a\":\"{}\"}}\"#, x)",
            "{{{{")) {
      assertEquals(Map.of("section:undecided", 1), scan(code + section), code);
    }
  }

  @Test
  void aCommentMayHoldAnOpeningBrace() {
    assertTrue(ThinTemplateScanner.tags("{{! a {brace} }}").stream().allMatch(tag -> tag.kind() == '!'));
  }

  @Test
  void everyTemplateIsReadAsTheEngineReadsIt() throws IOException {
    final Path root = Path.of("src/main/resources/templates");
    try (Stream<Path> files = Files.walk(root)) {
      for (final Path file : files.filter(p -> p.toString().endsWith(".mustache")).sorted().toList()) {
        final String text = Files.readString(file, StandardCharsets.UTF_8);
        final List<ThinTemplateScanner.Tag> read =
            ThinTemplateScanner.tags(text).stream().filter(tag -> "v#^>".indexOf(tag.kind()) >= 0).toList();
        assertEquals(engineTags(text), read, file.toString());
      }
    }
  }

  private static List<ThinTemplateScanner.Tag> engineTags(String text) {
    final List<ThinTemplateScanner.Tag> tags = new ArrayList<>();
    Mustache.compiler()
        .compile(text)
        .visit(
            new Mustache.Visitor() {
              @Override
              public void visitText(String literal) {}

              @Override
              public void visitVariable(String name) {
                tags.add(new ThinTemplateScanner.Tag('v', name));
              }

              @Override
              public boolean visitInclude(String name) {
                tags.add(new ThinTemplateScanner.Tag('>', name));
                return false;
              }

              @Override
              public boolean visitSection(String name) {
                tags.add(new ThinTemplateScanner.Tag('#', name));
                return true;
              }

              @Override
              public boolean visitInvertedSection(String name) {
                tags.add(new ThinTemplateScanner.Tag('^', name));
                return true;
              }
            });
    return tags;
  }

  @Test
  void aVocabularyLineWithAnUnknownKindIsRefused() {
    assertThrows(
        IllegalArgumentException.class,
        () -> ThinTemplateScanner.fromVocabularyLines(List.of("choice isDate")));
  }

  @Test
  void aNameThatReadsAsAFlagIsNoCollection() {
    for (final String name : List.of("view.hasServers", "noExamples", "notFirst", "nonEmpty", "withVariables")) {
      assertThrows(
          IllegalArgumentException.class,
          () -> ThinTemplateScanner.fromVocabularyLines(List.of("collection " + name)),
          name);
    }
    ThinTemplateScanner.fromVocabularyLines(List.of("collection notes", "collection anyone", "flag view.hasServers"));
  }

  @Test
  void aFlagMayAddABlockOfSeveralLinesOrAPartial() {
    assertTrue(scan("{{#decided.clientWhen.hasServers}}\none\ntwo\n{{/decided.clientWhen.hasServers}}").isEmpty());
    assertTrue(scan("{{#x.when.paged}}\n{{>api/pages}}\n{{/x.when.paged}}").isEmpty());
    assertTrue(scan("{{#hasServers}}\none\n{{a}}{{b}}\n{{/hasServers}}").isEmpty());
    assertTrue(scan("{{#x.when.paged}}\n{{#vars}}\n{{name}}\n{{/vars}}\n{{/x.when.paged}}").isEmpty());
  }

  @Test
  void aFlagThatChoosesOneLineIsAViolation() {
    assertEquals(Map.of("flag:x.when.deprecated", 1), scan("{{#x.when.deprecated}}\n  @Deprecated\n{{/x.when.deprecated}}"));
    assertEquals(Map.of("flag:when.paged", 1), scan("f({{#when.paged}}{{{cursor}}}{{/when.paged}})"));
    assertEquals(
        Map.of("flag:decided.clientWhen.hasServers", 1),
        scan("{{#decided.clientWhen.hasServers}}\n{{line}}\n{{/decided.clientWhen.hasServers}}"));
    assertEquals(Map.of("flag:hasServers", 1), scan("{{#hasServers}}one{{/hasServers}}"));
  }

  @Test
  void aNegatedFlagIsAViolationWhateverItHolds() {
    assertEquals(Map.of("flag:x.unless.paged", 1), scan("{{#x.unless.paged}}\none\ntwo\n{{/x.unless.paged}}"));
    assertEquals(
        Map.of("flag:decided.clientUnless.hasServers", 1),
        scan("{{#decided.clientUnless.hasServers}}\none\ntwo\n{{/decided.clientUnless.hasServers}}"));
    assertEquals(Map.of("flag:x.when.paged", 1), scan("{{^x.when.paged}}\none\ntwo\n{{/x.when.paged}}"));
  }

  @Test
  void aFlagInsideAnotherFlagIsAViolation() {
    assertEquals(
        Map.of("flag:x.when.typed", 1),
        scan("{{#x.when.paged}}\n{{#vars}}\n{{#x.when.typed}}\na\nb\n{{/x.when.typed}}\n{{/vars}}\n{{/x.when.paged}}"));
  }

  @Test
  void anOptionalValueMayStayWhenItsBodyPrintsTheValue() {
    assertTrue(scan("{{#x.opt.name}} extends {{{.}}}{{/x.opt.name}}").isEmpty());
    assertTrue(scan("{{#x.opt.name}}{{>head}}{{/x.opt.name}}").isEmpty());
    assertEquals(Map.of("flag:x.opt.name", 1), scan("{{#x.opt.name}}\na\nb\n{{/x.opt.name}}"));
  }

  @Test
  void theOptionalBlocksOfATemplateAreCounted() {
    assertEquals(
        2, SCANNER.optionalBlocks("{{#x.when.a}}{{/x.when.a}}{{#hasServers}}{{/hasServers}}{{#vars}}{{/vars}}"));
  }

  @Test
  void aVocabularyLineIsStaleWhenNoTemplateOpensItOrWhenItIsRepeated() {
    assertEquals(
        List.of("collection gone: no template opens it", "text vars: listed twice", "lambda old: no template opens it"),
        ThinTemplateScanner.staleLines(
            List.of("# comment", "", "collection vars", "collection gone", "text vars", "lambda old", "lambda kept"),
            ThinTemplateScanner.openedNames("{{#vars}}{{/vars}}{{^lambda.kept}}{{/lambda.kept}}{{gone}}")));
  }
}
