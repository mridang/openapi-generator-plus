package io.github.mridang.codegen.generators.go;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoDocsViewTest {

  private static GoDocsView view(Map<String, Object> data) {
    return new GoDocsView(data, new DocText(new BetterGoCodegen().modelDescriptor()));
  }

  @Test
  void aTextIsListedOnlyWhenTheDocumentGivesIt() {
    final Map<String, List<Object>> texts = view(Map.of("homepageUrl", "https://x", "licenseName", "")).texts();
    assertThat(texts.get("homepageUrl")).containsExactly("https://x");
    assertThat(texts.get("licenseName")).isEmpty();
    assertThat(texts.get("appSummary")).isEmpty();
  }

  @Test
  void eachSectionFollowsItsFlag() {
    final Map<String, List<Boolean>> sections = view(Map.of("hasBasicAuth", true, "hasServers", false)).sections();
    assertThat(sections.get("basic")).hasSize(1);
    assertThat(sections.get("servers")).isEmpty();
    assertThat(sections.get("digest")).isEmpty();
  }

  @Test
  void aSnippetNeedsItsFlagAndItsOperation() {
    final Map<String, Object> data = new java.util.HashMap<>();
    data.put("hasBinaryStreamOperation", true);
    data.put("binaryStreamOperation", "b");
    data.put("hasJsonLinesStreamOperation", true);
    data.put("jsonLinesStreamOperation", "j");
    data.put("hasSseStreamOperation", true);
    data.put("sseStreamOperation", "s");
    data.put("hasPagedOperation", true);
    data.put("pagedOperation", "p");
    assertThat(view(data).binaryStreams()).containsExactly(Map.of("operations", List.of("b")));
    assertThat(view(data).jsonLinesStreams()).containsExactly(Map.of("operations", List.of("j")));
    assertThat(view(data).eventStreams()).containsExactly(Map.of("operations", List.of("s")));
    assertThat(view(data).pagedLists()).containsExactly(Map.of("operations", List.of("p")));
    assertThat(view(Map.of("hasBinaryStreamOperation", true)).binaryStreams()).isEmpty();
    assertThat(view(Map.of("pagedOperation", "p")).pagedLists()).isEmpty();
  }

  @Test
  void theExamplesUseTheFirstGroupAndItsFirstOperation() {
    final Map<String, Object> data = Map.of("apiInfo", Map.of("apis", List.of(
        Map.of("baseName", "Pet", "operations", Map.of("classname", "PetApi", "apiInterfaceName", "PetApiInterface", "operation", List.of("a", "b"))),
        Map.of("baseName", "Store", "operations", Map.of("classname", "StoreApi", "operation", List.of("c"))))));
    assertThat(view(data).firstApis()).containsExactly(
        Map.of("classname", "PetApi", "apiInterfaceName", "PetApiInterface", "baseName", "Pet", "firstOperations", List.of("a")));
    assertThat(view(data).operations()).containsExactly("a", "b", "c");
    assertThat(view(Map.of()).firstApis()).isEmpty();
    assertThat(view(Map.of()).operations()).isEmpty();
  }

  @Test
  void aSchemeDescriptionIsOneLine() {
    assertThat(view(Map.of("securitySchemeDescriptions",
        List.of(Map.of("schemeId", "key", "description", "one\ntwo")))).schemeDescriptions())
        .containsExactly(Map.of("schemeId", "key",
            "line", new DocText(new BetterGoCodegen().modelDescriptor()).singleLine("one\ntwo")));
    assertThat(view(Map.of()).schemeDescriptions()).isEmpty();
  }

  @Test
  void theAuthorsAreSeparatedByCommas() {
    assertThat(view(Map.of("hasAuthors", true, "authorsList",
        List.of(Map.of("name", "A"), Map.of("name", "B")))).authorLines())
        .containsExactly(Map.of("authors", List.of(
            Map.of("author", "A", "separator", ", "), Map.of("author", "B", "separator", ""))));
    assertThat(view(Map.of()).authorLines()).isEmpty();
  }

  @Test
  void theModelExampleNamesTheFirstModel() {
    assertThat(view(Map.of("models", List.of(Map.of("model", "Pet"), Map.of("model", "Order")))).firstModels())
        .containsExactly("Pet");
    assertThat(view(Map.of()).firstModels()).isEmpty();
  }
}
