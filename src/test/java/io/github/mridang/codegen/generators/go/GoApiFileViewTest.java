package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoApiFileViewTest {

  private final Map<String, Object> file = new HashMap<>();
  private final Map<String, Object> operations = new HashMap<>();
  private final GoApiFileView view =
      new GoApiFileView(file, operations, new DocText(new BetterGoCodegen().modelDescriptor()));

  @Test
  void printsNothingForWhatTheFileLeavesOut() {
    assertEquals(List.of(), view.when().getOrDefault("optionsImportsFlag", java.util.List.of()));
    assertEquals(List.of(), view.tagSummaryComments());
    assertEquals(List.of(), view.tagDescriptionComments());
    assertEquals(List.of(), view.when().getOrDefault("tagParentsFlag", java.util.List.of()));
    assertEquals(List.of(), view.tagExternalDocs());
  }

  @Test
  void theOptionsPackageIsImportedOnce() {
    file.put("optionsImports", List.of(Map.of(), Map.of()));
    assertEquals(List.of(true), view.when().getOrDefault("optionsImportsFlag", java.util.List.of()));
  }

  @Test
  void theTagIsDescribedFromTheOperationsOrTheFile() {
    operations.put("tagSummary", "Pets");
    file.put("tagDescription", "one\ntwo");
    operations.put("tagParent", "Animals");
    assertEquals(List.of("Pets"), view.tagSummaryComments());
    assertEquals(List.of("one\n// two"), view.tagDescriptionComments());
    assertEquals(List.of(true), view.when().getOrDefault("tagParentsFlag", java.util.List.of()));
  }

  @Test
  void externalDocumentationIsReadFromAMapOrTheModel() {
    operations.put("tagExternalDocs", Map.of("url", "https://x", "description", "docs"));
    assertEquals(List.of(Map.of("url", "https://x", "line", "docs")), view.tagExternalDocs());
    operations.put("tagExternalDocs", new ExternalDocumentation().url("https://y"));
    assertEquals(List.of(Map.of("url", "https://y", "line", "")), view.tagExternalDocs());
  }
}
