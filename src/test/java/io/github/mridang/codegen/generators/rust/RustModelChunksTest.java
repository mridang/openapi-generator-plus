package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RustModelChunksTest {

    private static Map<String, Set<String>> graph(String... edges) {
        final Map<String, Set<String>> result = new LinkedHashMap<>();
        for (final String edge : edges) {
            final String[] parts = edge.split(">", -1);
            result.computeIfAbsent(parts[0], k -> new HashSet<>());
            if (parts.length > 1 && !parts[1].isEmpty()) {
                result.get(parts[0]).add(parts[1]);
                result.computeIfAbsent(parts[1], k -> new HashSet<>());
            }
        }
        return result;
    }

    @Test
    void aSpecificationThatFitsStaysOneCrate() {
        final List<List<String>> chunks = RustModelChunks.plan(graph("B>A", "A"), 3, 2);
        assertEquals(List.of(List.of("A", "B")), chunks);
    }

    @Test
    void aLargeSpecificationIsSplitWithEveryCrateAfterTheCratesItNames() {
        final Map<String, Set<String>> models = graph("D>C", "C>B", "B>A", "A", "E>A", "F");
        final List<List<String>> chunks = RustModelChunks.plan(models, 2, 2);
        final Map<String, Integer> where = new LinkedHashMap<>();
        for (int i = 0; i < chunks.size(); i++) {
            for (final String name : chunks.get(i)) {
                where.put(name, i);
            }
        }
        assertEquals(6, where.size());
        assertTrue(chunks.size() > 1);
        for (final Map.Entry<String, Set<String>> entry : models.entrySet()) {
            for (final String dependency : entry.getValue()) {
                assertTrue(
            java.util.Objects.requireNonNull(where.get(dependency))
                <= java.util.Objects.requireNonNull(where.get(entry.getKey())),
            entry.getKey() + " names " + dependency);
            }
        }
    }

    @Test
    void modelsThatNameEachOtherInACycleShareACrate() {
        final Map<String, Set<String>> models = graph("A>B", "B>C", "C>A", "D", "E", "F", "G");
        final List<List<String>> chunks = RustModelChunks.plan(models, 2, 2);
        final List<String> cycle = chunks.stream().filter(c -> c.contains("A")).findFirst().orElseThrow();
        assertTrue(cycle.containsAll(List.of("A", "B", "C")));
    }

    @Test
    void theSameModelsAlwaysGiveTheSameCrates() {
        final Map<String, Set<String>> models = graph("D>C", "C>B", "B>A", "A", "E>A", "F", "G>F");
        assertEquals(RustModelChunks.plan(models, 2, 3), RustModelChunks.plan(models, 2, 3));
    }

    @Test
    void aCrateListsTheCratesItDependsOn() {
        final Map<String, Set<String>> models = graph("C>B", "B>A", "A");
        final List<List<String>> chunks = new ArrayList<>(List.of(List.of("A"), List.of("B"), List.of("C")));
        assertEquals(List.of(Set.of(), Set.of(0), Set.of(1)), RustModelChunks.crateDependencies(chunks, models));
    }

    @Test
    void aDeepChainIsSplitWithoutOverflowingTheStack() {
        final Map<String, Set<String>> models = new LinkedHashMap<>();
        for (int i = 0; i < 20000; i++) {
            models.put("M" + String.format("%05d", i), i == 0 ? new HashSet<>() : new HashSet<>(Set.of("M" + String.format("%05d", i - 1))));
        }
        assertEquals(8, RustModelChunks.plan(models, 3000, 2600).size());
    }
}
