package io.github.mridang.codegen.generators.php;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class PhpApiFileViewTest {

    private final DocText text = new DocText(PhpModelDescriptor.DESCRIPTOR);

    private static Object of(Map<String, Object> holder, String view, String key) {
        return Objects.requireNonNull(((Map<?, ?>) Objects.requireNonNull(holder.get(view))).get(key));
    }

    @Test
    void anImportIsOneItemOnlyWhenTheOperationsUseIt() {
        Map<String, Object> file = new HashMap<>();
        PhpApiFileView.attach(file, new HashMap<>(), text, true, false, true, false);
        assertEquals(List.of(true), of(file, "phpFile", "byteStreamImports"));
        assertEquals(List.of(), of(file, "phpFile", "paginatorImports"));
        assertEquals(List.of(true), of(file, "phpFile", "sseStreamImports"));
        assertEquals(List.of(), of(file, "phpFile", "streamOptionsImports"));
        assertEquals(List.of(), of(file, "phpFile", "anonymousAuthImports"));
    }

    @Test
    void noAuthIsImportedForAnAnonymousOperation() {
        Map<String, Object> file = new HashMap<>(Map.of("hasAnySecurityNoneOp", true));
        PhpApiFileView.attach(file, new HashMap<>(), text, false, false, false, false);
        assertEquals(List.of("Auth\\NoAuth"), of(file, "phpFile", "anonymousAuthImports"));
    }

    @Test
    void theOperationsAreTheOnlyGroup() {
        Map<String, Object> file = new HashMap<>();
        Map<String, Object> operations = new HashMap<>();
        PhpApiFileView.attach(file, operations, text, false, false, false, false);
        assertEquals(List.of(operations), of(file, "phpFile", "groups"));
    }

    @Test
    void anUntaggedClassHasNoTagDocumentation() {
        Map<String, Object> operations = new HashMap<>();
        PhpApiFileView.attach(new HashMap<>(), operations, text, false, false, false, false);
        assertEquals(List.of(), of(operations, "phpTag", "summaries"));
        assertEquals(List.of(), of(operations, "phpTag", "descriptions"));
        assertEquals(List.of(), of(operations, "phpTag", "parents"));
        assertEquals(List.of(), of(operations, "phpTag", "externalDocs"));
    }

    @Test
    void theTagDocumentationIsSpelledAsComments() {
        Map<String, Object> operations = new HashMap<>(Map.of(
                "tagSummary", "Pets",
                "tagDescription", "All\npets",
                "tagParent", "animals",
                "tagExternalDocs", Map.of("url", "https://example.com", "description", "More")));
        PhpApiFileView.attach(new HashMap<>(), operations, text, false, false, false, false);
        assertEquals(List.of("Pets"), of(operations, "phpTag", "summaries"));
        assertEquals(List.of(text.comment("All\npets")), of(operations, "phpTag", "descriptions"));
        assertEquals(List.of("animals"), of(operations, "phpTag", "parents"));
        assertEquals(List.of(Map.of("url", "https://example.com", "label", "More")),
                of(operations, "phpTag", "externalDocs"));
    }
}
