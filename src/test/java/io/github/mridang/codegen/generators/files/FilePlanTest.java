package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class FilePlanTest {

  private static List<String> names(FilePlan plan, Set<FileCondition> facts) {
    return plan.files(facts).stream().map(FilePlan.PlannedFile::name).collect(Collectors.toList());
  }

  @Test
  void anUnconditionalRowIsAlwaysWritten() {
    assertEquals(List.of("a"), names(new FilePlan().add("t", "f", "a"), Set.of()));
  }

  @Test
  void aConditionalRowIsWrittenOnlyWhenItsConditionHolds() {
    final FilePlan plan = new FilePlan().add(FileCondition.DIGEST, "t", "f", "a");
    assertEquals(List.of(), names(plan, Set.of(FileCondition.BASIC)));
    assertEquals(List.of("a"), names(plan, Set.of(FileCondition.DIGEST)));
  }

  @Test
  void nestedScopesNeedEveryCondition() {
    final FilePlan plan = new FilePlan();
    plan.when(FileCondition.TESTS, () -> plan.add(FileCondition.BEARER, "t", "f", "a"));
    assertEquals(List.of(), names(plan, Set.of(FileCondition.TESTS)));
    assertEquals(List.of(), names(plan, Set.of(FileCondition.BEARER)));
    assertEquals(List.of("a"), names(plan, Set.of(FileCondition.TESTS, FileCondition.BEARER)));
  }

  @Test
  void aScopeEndsWithItsBody() {
    final FilePlan plan = new FilePlan();
    plan.when(FileCondition.TESTS, () -> plan.add("t", "f", "a")).add("t", "f", "b");
    assertEquals(List.of("b"), names(plan, Set.of()));
  }

  @Test
  void rowsKeepTheirDeclarationOrder() {
    final FilePlan plan =
        new FilePlan()
            .add("t", "f", "b")
            .add(FileCondition.BASIC, "t", "f", "a")
            .add("t", "f", "c");
    assertEquals(List.of("b", "a", "c"), names(plan, Set.of(FileCondition.BASIC)));
  }

  @Test
  void aRowCarriesItsTemplateFolderAndName() {
    final FilePlan.PlannedFile row =
        new FilePlan().add("x.mustache", "src", "x.go").files(Set.of()).get(0);
    assertEquals("x.mustache", row.template());
    assertEquals("src", row.folder());
    assertEquals("x.go", row.name());
  }

  @Test
  void clearForgetsTheRows() {
    final FilePlan plan = new FilePlan().add("t", "f", "a");
    plan.clear();
    assertEquals(List.of(), names(plan, Set.of()));
  }
}
