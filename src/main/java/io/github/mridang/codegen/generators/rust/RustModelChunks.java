package io.github.mridang.codegen.generators.rust;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Decides which crate each model of a very large Rust SDK goes into.
 *
 * <p>rustc holds the whole crate in memory while it expands the serde derives, so one crate with
 * ten thousand models needs more memory than a build machine has. A specification with more models
 * than {@link #MAX_IN_ONE_CRATE} is therefore split into crates of about {@link #PER_CRATE} models,
 * like the AWS and Google Cloud SDKs split theirs. Models refer to each other, and Cargo allows no
 * cycle between crates, so models that refer to each other in a cycle stay together, and every crate
 * depends only on crates before it.
 */
final class RustModelChunks {

    /** A specification with at most this many models stays one crate. */
    static final int MAX_IN_ONE_CRATE = 3000;

    /** The size a crate of a split SDK is filled to. */
    static final int PER_CRATE = 2600;

    private RustModelChunks() {}

    /**
     * Splits the models into crates, each one depending only on the crates before it.
     *
     * @param dependencies every model with the models it names
     * @param maxInOneCrate the most models that stay one crate
     * @param perCrate the size a crate is filled to
     * @return the crates, dependencies first, each with its models sorted; one crate when the models fit in one
     */
    static List<List<String>> plan(Map<String, Set<String>> dependencies, int maxInOneCrate, int perCrate) {
        final Map<String, Set<String>> graph = new TreeMap<>();
        for (final Map.Entry<String, Set<String>> entry : dependencies.entrySet()) {
            final Set<String> known = new TreeSet<>();
            for (final String name : entry.getValue()) {
                if (dependencies.containsKey(name) && !name.equals(entry.getKey())) {
                    known.add(name);
                }
            }
            graph.put(entry.getKey(), known);
        }
        if (graph.size() <= maxInOneCrate) {
            return List.of(new ArrayList<>(graph.keySet()));
        }
        final int crates = (graph.size() + perCrate - 1) / perCrate;
        final int target = (graph.size() + crates - 1) / crates;
        final List<List<String>> chunks = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (final List<String> component : components(graph)) {
            if (!current.isEmpty() && current.size() + component.size() > target) {
                chunks.add(current);
                current = new ArrayList<>();
            }
            current.addAll(component);
        }
        chunks.add(current);
        chunks.forEach(Collections::sort);
        return chunks;
    }

    /**
     * The crates a crate names models of.
     *
     * @param chunks the crates
     * @param dependencies every model with the models it names
     * @return for each crate, the indexes of the other crates it depends on
     */
    static List<Set<Integer>> crateDependencies(List<List<String>> chunks, Map<String, Set<String>> dependencies) {
        final Map<String, Integer> where = new HashMap<>();
        for (int i = 0; i < chunks.size(); i++) {
            for (final String name : chunks.get(i)) {
                where.put(name, i);
            }
        }
        final List<Set<Integer>> result = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            final Set<Integer> needs = new TreeSet<>();
            for (final String name : chunks.get(i)) {
                for (final String other : dependencies.getOrDefault(name, Set.of())) {
                    final Integer index = where.get(other);
                    if (index != null && index != i) {
                        needs.add(index);
                    }
                }
            }
            result.add(needs);
        }
        return result;
    }

    /** The strongly connected components, each one after the components it depends on (Tarjan, without recursion). */
    private static List<List<String>> components(Map<String, Set<String>> graph) {
        final List<String> names = new ArrayList<>(graph.keySet());
        final Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            ids.put(names.get(i), i);
        }
        final int[][] edges = new int[names.size()][];
        for (int i = 0; i < names.size(); i++) {
            edges[i] = java.util.Objects.requireNonNull(graph.get(names.get(i))).stream()
                    .mapToInt(name -> java.util.Objects.requireNonNull(ids.get(name)))
                    .toArray();
        }
        final int[] index = new int[names.size()];
        final int[] low = new int[names.size()];
        final int[] cursor = new int[names.size()];
        final boolean[] onStack = new boolean[names.size()];
        java.util.Arrays.fill(index, -1);
        final Deque<Integer> stack = new ArrayDeque<>();
        final List<List<String>> result = new ArrayList<>();
        int counter = 0;
        for (int root = 0; root < names.size(); root++) {
            if (index[root] >= 0) {
                continue;
            }
            final Deque<Integer> work = new ArrayDeque<>();
            work.push(root);
            while (!work.isEmpty()) {
                final int node = work.peek();
                if (index[node] < 0) {
                    index[node] = counter;
                    low[node] = counter;
                    counter++;
                    stack.push(node);
                    onStack[node] = true;
                }
                if (cursor[node] < edges[node].length) {
                    final int child = edges[node][cursor[node]++];
                    if (index[child] < 0) {
                        work.push(child);
                    } else if (onStack[child]) {
                        low[node] = Math.min(low[node], index[child]);
                    }
                    continue;
                }
                work.pop();
                if (!work.isEmpty()) {
                    final int parent = work.peek();
                    low[parent] = Math.min(low[parent], low[node]);
                }
                if (low[node] == index[node]) {
                    final List<String> component = new ArrayList<>();
                    int member;
                    do {
                        member = stack.pop();
                        onStack[member] = false;
                        component.add(names.get(member));
                    } while (member != node);
                    result.add(component);
                }
            }
        }
        return result;
    }
}
