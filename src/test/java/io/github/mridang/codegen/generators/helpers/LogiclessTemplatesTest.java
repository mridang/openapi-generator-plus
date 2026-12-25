package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void aTemplateThatNoListMarksFinishedIsReported(@TempDir Path dir) throws IOException {
    final Path lists = Files.createDirectory(dir.resolve("lists"));
    final Path templates = dir.resolve("templates");
    Files.createDirectories(templates.resolve("x/api"));
    Files.writeString(lists.resolve("x.txt"), "template x/done.mustache\nloop rows\n");
    Files.writeString(templates.resolve("x/done.mustache"), "");
    Files.writeString(templates.resolve("x/api/fresh.mustache"), "");
    Files.writeString(templates.resolve("x/AGENTS.md"), "");
    assertEquals(List.of("x/api/fresh.mustache"), LogiclessTemplates.unfinished(lists, templates));
  }

  @Test
  void aNegatedFlagOfAViewFails() {
    assertEquals(List.of(), check("{{#view.when.paged}}x{{/view.when.paged}}"));
    assertEquals(
        List.of("x/a.mustache: section {{#decided.clientUnless.hasServers}} is not a listed loop over a prepared list"),
        check("{{#decided.clientUnless.hasServers}}x{{/decided.clientUnless.hasServers}}"));
  }

  @Test
  void aListedLoopThatNoTemplateOpensIsReported(@TempDir Path dir) throws IOException {
    final Path lists = Files.createDirectory(dir.resolve("lists"));
    final Path templates = dir.resolve("templates");
    Files.createDirectories(templates.resolve("x"));
    Files.writeString(lists.resolve("x.txt"), "template x/done.mustache\nloop rows\nloop gone\n");
    Files.writeString(templates.resolve("x/done.mustache"), "{{#rows}}{{{.}}}{{/rows}}");
    assertEquals(
        List.of("x.txt: `loop gone` is listed and no template opens it"),
        LogiclessTemplates.problems(lists, templates));
  }

  @Test
  void theFlagListsOfAClassAreItsAccessorsAndKeys() {
    assertEquals(
        Set.of("paged", "named", "local"),
        LogiclessTemplates.flagLists(
            """
            public List<Boolean> paged() { return OptionalBlock.when(x); }
            row.put("named", OptionalBlock.when(y));
            Map.of("local",
                when(z), "text", OptionalBlock.of(t));
            """));
  }

  @Test
  void aFlagListAroundOneLineOrInsideAnotherFlagIsReported(@TempDir Path dir) throws IOException {
    final Path generator = Files.createDirectory(dir.resolve("generator"));
    final Path templates = Files.createDirectory(dir.resolve("x"));
    Files.writeString(generator.resolve("View.java"), "List<Boolean> paged() {} List<Boolean> named() {}");
    Files.writeString(templates.resolve("a.mustache"), "{{#v.paged}}\nline\n  {{/v.paged}}\n");
    Files.writeString(templates.resolve("b.mustache"), "{{#paged}}\n{{#named}}\na\nb\n{{/named}}\n{{/paged}}\n");
    Files.writeString(
        templates.resolve("c.mustache"), "{{#paged}}\n\n{{/paged}}{{#named}}{{>a}}{{/named}}{{#rows}}x{{/rows}}");
    assertEquals(
        List.of("x/a.mustache: {{#v.paged}}", "x/b.mustache: {{#named}}"),
        LogiclessTemplates.misusedFlagLists(generator, templates));
  }

  @Test
  void changedDelimitersFail() {
    assertEquals(
        List.of("x/a.mustache: the delimiters are changed, so the template cannot be checked"),
        check("{{=<% %>=}}"));
  }
}
