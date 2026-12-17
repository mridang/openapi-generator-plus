package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LogiclessTemplatesTest {

  private static List<String> check(String text) {
    return LogiclessTemplates.problems("x/a.mustache", text, Set.of("x/done.mustache"), Set.of("rows"));
  }

  @Test
  void variablesListedLoopsAndFinishedPartialsPass() {
    assertEquals(List.of(), check("{{a}}{{{b}}}{{#rows}}{{{.}}}{{/rows}}{{>done}}{{! {{#if }}"));
  }

  @Test
  void aSectionOnAFlagFails() {
    assertEquals(
        List.of("x/a.mustache: section {{#isToken}} is not a listed loop over a prepared list"),
        check("{{#isToken}}x{{/isToken}}"));
  }

  @Test
  void anInvertedSectionFailsEvenOnAListedName() {
    assertEquals(List.of("x/a.mustache: inverted section {{^rows}}"), check("{{^rows}}x{{/rows}}"));
  }

  @Test
  void aSectionNestedInAListedLoopFails() {
    assertEquals(
        List.of("x/a.mustache: section {{#required}} is not a listed loop over a prepared list"),
        check("{{#rows}}{{#required}}x{{/required}}{{/rows}}"));
  }

  @Test
  void anUnfinishedPartialFails() {
    assertEquals(List.of("x/a.mustache: partial {{>other}} is not marked finished"), check("{{>other}}"));
  }

  @Test
  void changedDelimitersFail() {
    assertEquals(
        List.of("x/a.mustache: the delimiters are changed, so the template cannot be checked"),
        check("{{=<% %>=}}"));
  }
}
