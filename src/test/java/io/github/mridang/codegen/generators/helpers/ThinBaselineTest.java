package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThinBaselineTest {

  private static final Map<String, Map<String, Integer>> BASE =
      ThinBaseline.parse(List.of("# header", "go/api.mustache\tsection:isDate\t3", "rust/a.mustache\tlambda:x\t1"));

  @Test
  void formatAndParseRoundTrip() {
    assertEquals(BASE, ThinBaseline.parse(ThinBaseline.format(BASE)));
  }

  @Test
  void aLowerOrEqualCountIsNotWorse() {
    assertTrue(ThinBaseline.worse(BASE, Map.of("go/api.mustache", Map.of("section:isDate", 3))).isEmpty());
    assertTrue(ThinBaseline.worse(BASE, Map.of("go/api.mustache", Map.of("section:isDate", 1))).isEmpty());
  }

  @Test
  void aHigherCountIsWorse() {
    final List<ThinBaseline.Finding> worse =
        ThinBaseline.worse(BASE, Map.of("go/api.mustache", Map.of("section:isDate", 4)));
    assertEquals(
        "go/api.mustache:7: more violations of section:isDate (3 allowed, 4 found)",
        worse.get(0).describe(7));
  }

  @Test
  void aNewKeyAndANewTemplateAreWorse() {
    assertEquals(
        2,
        ThinBaseline.worse(
                BASE,
                Map.of(
                    "go/api.mustache", Map.of("section:isArray", 1),
                    "go/new.mustache", Map.of("section:isDate", 1)))
            .size());
  }

  @Test
  void loweringKeepsTheSmallerCountAndDropsFixedTemplates() {
    assertEquals(
        Map.of("go/api.mustache", Map.of("section:isDate", 2)),
        ThinBaseline.lowered(BASE, Map.of("go/api.mustache", Map.of("section:isDate", 2))));
  }

  @Test
  void totalsAreGroupedByLanguage() {
    assertEquals(Map.of("go", 3, "rust", 1), ThinBaseline.totalsByLanguage(BASE));
  }

  @Test
  void lineOfFindsTheFirstTag() {
    assertEquals(3, ThinBaseline.lineOf("a\nb\n{{#isDate}}x{{/isDate}}", "section:isDate"));
    assertEquals(2, ThinBaseline.lineOf("a\n{{^lambda.rbsType}}", "lambda:rbsType"));
    assertEquals(0, ThinBaseline.lineOf("a", "section:isDate"));
  }
}
