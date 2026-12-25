package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NodeFileBlocksTest {

    private static final DocText DOC = new DocText(NodeModelDescriptor.DESCRIPTOR);

    private static Map<String, Object> row(Map<String, Object> values) {
        final Map<String, Object> row = new HashMap<>(values);
        NodeFileBlocks.options(new HashMap<>(), List.of(row), DOC);
        return row;
    }

    @Test
    void importBlocksFollowTheContext() {
        final Map<String, Object> context = new HashMap<>(Map.of("hasTemporalImport", true));
        NodeFileBlocks.options(context, List.of(), DOC);
        assertEquals(List.of(true), context.get("temporalBlocks"));
        assertEquals(List.of(), context.get("brandBlocks"));
    }

    @Test
    void aDescribedFieldHasAPlainComment() {
        assertEquals(List.of("A name"), row(Map.of("description", "A name")).get("plainDescriptions"));
    }

    @Test
    void aDeprecatedFieldWithoutDescriptionHasTheBareTag() {
        final Map<String, Object> row = row(Map.of("deprecated", true));
        assertEquals(List.of(true), row.get("bareDeprecatedBlocks"));
        assertEquals(List.of(), row.get("plainDescriptions"));
    }

    @Test
    void examplesTakeOverTheComment() {
        final Map<String, Object> row = row(Map.of("description", "A name", "hasPluralExamples", true,
                "pluralExamples", List.of(Map.of("summary", "short", "value", "a"))));
        assertEquals(List.of(Map.of("descriptions", List.of("A name"), "lines", List.of("short - a"),
                "deprecatedBlocks", List.of())), row.get("exampleDocs"));
        assertEquals(List.of(), row.get("plainDescriptions"));
    }

    @Test
    void optionalAndNullableMarksFollowEveryFlagCombination() {
        assertEquals(List.of("", ""), marks(Map.of("required", true, "isNullable", false)));
        assertEquals(List.of("", " | null"), marks(Map.of("required", true, "isNullable", true)));
        assertEquals(List.of("?", ""), marks(Map.of("isNullable", false)));
        assertEquals(List.of("?", " | null"), marks(Map.of("isNullable", true)));
    }

    private static List<String> marks(Map<String, Object> values) {
        final Map<String, Object> row = row(values);
        return List.of((String) row.get("optionalMark"), (String) row.get("nullableSuffix"));
    }
}
