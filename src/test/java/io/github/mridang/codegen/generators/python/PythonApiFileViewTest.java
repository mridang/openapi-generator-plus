package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PythonApiFileViewTest {

    private final Map<String, Object> file = new HashMap<>();
    private final Map<String, Object> operations = new HashMap<>();
    private final PythonApiFileView view = new PythonApiFileView(file, operations, text -> "t:" + text);

    @Test
    void theOperationsAreTheOneGroup() {
        assertEquals(List.of(operations), view.groups());
    }

    @Test
    void anOptionalImportIsPrintedOnlyWhenItsFlagIsSet() {
        assertEquals(List.of(), view.when().getOrDefault("hasServerTypeDefs", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("hasAnySecurityNoneOp", List.of()));
        assertEquals(List.of(), view.optionsImports());
        operations.put("hasServerTypeDefs", true);
        file.put("hasAnySecurityNoneOp", true);
        file.put("optionsImports", List.of("a"));
        assertEquals(List.of(true), view.when().getOrDefault("hasServerTypeDefs", List.of()));
        assertEquals(List.of(true), view.when().getOrDefault("hasAnySecurityNoneOp", List.of()));
        assertEquals(List.of("a"), view.optionsImports());
    }

    @Test
    void theTagSummaryDescriptionParentAndLinksAppearOnlyWhenDeclared() {
        assertEquals(List.of(), view.when().getOrDefault("tagSummary", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("tagDescription", List.of()));
        assertEquals(List.of(), view.tagParents());
        assertEquals(List.of(), view.tagLinks());
        operations.put("tagSummary", "s");
        operations.put("tagDescription", "d");
        operations.put("tagParent", "p");
        operations.put("tagExternalDocs", Map.of("url", "u"));
        assertEquals(List.of(true), view.when().getOrDefault("tagSummary", List.of()));
        assertEquals(List.of(true), view.when().getOrDefault("tagDescription", List.of()));
        assertEquals(List.of("t:p"), view.tagParents());
        assertEquals(List.of(Map.of("url", "u")), view.tagLinks());
    }

    @Test
    void serverTypesSayWhichBlocksTheirVariantsGet() {
        operations.put(
                "serverTypeDefs",
                List.of(Map.of("variants", List.of(
                        Map.of("hasDescription", true, "serverVariables", List.of(Map.of("hasEnumValues", true))),
                        Map.of("serverVariables", List.of())))));
        final List<?> variants = (List<?>) java.util.Objects.requireNonNull(view.serverTypes().get(0).get("variants"));
        final Map<?, ?> first = (Map<?, ?>) variants.get(0);
        final Map<?, ?> second = (Map<?, ?>) variants.get(1);
        assertEquals(List.of(true), first.get("pyDescribed"));
        assertEquals(List.of(), first.get("pyWithoutVariables"));
        assertEquals(List.of(true), ((Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(first.get("serverVariables"))).get(0)).get("pyEnums"));
        assertEquals(List.of(), second.get("pyDescribed"));
        assertEquals(List.of(true), second.get("pyWithoutVariables"));
    }

    @Test
    void theAuthNoneImportAndTheTagTextArePrintedOnlyWhenSet() {
        assertEquals(List.of(), view.authNoneImport());
        assertEquals(List.of(), view.tagSummaryLines());
        assertEquals(List.of(), view.tagDescriptionLines());
        file.put("hasAnySecurityNoneOp", true);
        operations.put("tagSummary", "s");
        operations.put("tagDescription", "d");
        assertEquals(List.of(true), view.authNoneImport());
        assertEquals(List.of("t:s"), view.tagSummaryLines());
        assertEquals(List.of("t:d"), view.tagDescriptionLines());
    }
}
