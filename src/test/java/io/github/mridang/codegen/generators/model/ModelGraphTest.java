package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelGraphTest {

    private static EnumModel enumNamed(String key) {
        return new EnumModel(ModelId.of(key), null, Collections.singletonList(new Model.Member("a")), null);
    }

    @Test
    void rejectsTwoModelsWithTheSameId() {
        List<Model> dup = Arrays.asList(enumNamed("Pet"), enumNamed("Pet"));
        assertThrows(IllegalArgumentException.class, () -> ModelGraph.of(dup, Collections.emptyList()));
    }

    @Test
    void modelsAreInCanonicalOrder() {
        ModelGraph g = ModelGraph.of(Arrays.asList(enumNamed("b"), enumNamed("a")), Collections.emptyList());
        assertEquals(Arrays.asList(ModelId.of("a"), ModelId.of("b")), Arrays.asList(g.models().keySet().toArray()));
    }

    @Test
    void lookupOfAnUndeclaredIdIsEmpty() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(enumNamed("a")), Collections.emptyList());
        assertFalse(g.model(ModelId.of("zzz")).isPresent());
    }

    @Test
    void keepsTheDiagnosticsInOrder() {
        ModelGraph g = ModelGraph.of(Collections.emptyList(), Arrays.asList("first", "second"));
        assertEquals(Arrays.asList("first", "second"), g.diagnostics());
    }

    @Test
    void graphsWithTheSameContentAreEqual() {
        ModelGraph a = ModelGraph.of(Collections.singletonList(enumNamed("a")), Collections.emptyList());
        ModelGraph b = ModelGraph.of(Collections.singletonList(enumNamed("a")), Collections.emptyList());
        assertTrue(a.equals(b));
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void aGraphKeepsTheNamedTuplesInTheOrderGiven() {
        java.util.Map<String, TypeNode.Tuple> tuples = new java.util.LinkedHashMap<>();
        TypeNode.Tuple one = new TypeNode.Tuple(Collections.singletonList(TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING)));
        tuples.put("b", one);
        tuples.put("a", one);
        ModelGraph g = ModelGraph.of(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), tuples);
        assertEquals(Arrays.asList("b", "a"), new java.util.ArrayList<>(g.tuples().keySet()));
        assertTrue(ModelGraph.of(Collections.emptyList(), Collections.emptyList()).tuples().isEmpty());
    }
}
