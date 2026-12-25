package io.github.mridang.codegen.generators.dart;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DartApiGroupTextTest {

  private final Map<String, Object> operations = new HashMap<>();
  private final Map<String, Object> objs = new HashMap<>();

  @Test
  void tagTextsBecomeListsOfOneItem() {
    operations.put("tagSummary", "Pets");
    operations.put("tagDescription", "All about pets");
    objs.put("tagParent", "animals");
    operations.put("tagExternalDocs", Map.of("url", "https://example.com", "description", "More"));
    DartApiGroupText.decorate(operations, objs);
    assertThat(operations)
        .containsEntry("dartTagSummaries", List.of("Pets"))
        .containsEntry("dartTagDescriptions", List.of("All about pets"))
        .containsEntry("dartTagParents", List.of("animals"))
        .containsEntry("dartTagExternalDocs", List.of(Map.of("url", "https://example.com", "text", "More")));
  }

  @Test
  void aGroupWithoutTagTextsPrintsNone() {
    DartApiGroupText.decorate(operations, objs);
    assertThat(operations)
        .containsEntry("dartTagSummaries", List.of())
        .containsEntry("dartTagDescriptions", List.of())
        .containsEntry("dartTagParents", List.of())
        .containsEntry("dartTagExternalDocs", List.of());
  }

  @Test
  void theServerTypesOfTheGroupAreDecorated() {
    Map<String, Object> variant = new HashMap<>(Map.of("url", "https://a"));
    operations.put("serverTypeDefs", List.of(Map.of("variants", List.of(variant))));
    DartApiGroupText.decorate(operations, objs);
    assertThat(variant).containsEntry("dartDefaultDescriptions", List.of(true));
  }

  @Test
  void aDescribedVariantPrintsItsDescription() {
    Map<String, Object> variant = new HashMap<>(Map.of("hasDescription", true, "description", "Main [eu]"));
    DartApiGroupText.decorateVariant(variant);
    assertThat(variant)
        .containsEntry("dartDescriptions", List.of("Main \\[eu\\]"))
        .containsEntry("dartDefaultDescriptions", List.of());
  }

  @Test
  void anUndescribedVariantPrintsTheDefaultText() {
    Map<String, Object> variant = new HashMap<>();
    DartApiGroupText.decorateVariant(variant);
    assertThat(variant)
        .containsEntry("dartDescriptions", List.of())
        .containsEntry("dartDefaultDescriptions", List.of(true));
  }

  @Test
  void serverVariablesAreSeparatedAndSayWhetherTheyListValues() {
    Map<String, Object> first = new HashMap<>(Map.of("hasEnumValues", true));
    Map<String, Object> last = new HashMap<>();
    Map<String, Object> variant = new HashMap<>();
    variant.put("serverVariables", new ArrayList<>(List.of(first, last)));
    DartApiGroupText.decorateVariant(variant);
    assertThat(first).containsEntry("dartSeparator", ", ").containsEntry("dartEnumBlocks", List.of(true));
    assertThat(last).containsEntry("dartSeparator", "").containsEntry("dartEnumBlocks", List.of());
  }
}
