package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SharedDataTest {

    @Test
    @DisplayName("it behaves as the map it takes the place of, null values and order included")
    void behavesAsAHashMap() {
        final Map<String, Object> plain = new HashMap<>(Map.of("a", 1));
        final Map<String, Object> shared = new SharedData(plain);
        for (final Map<String, Object> map : List.of(plain, shared)) {
            map.put("none", null);
            map.putAll(Map.of("b", "x", "c", true));
            map.putIfAbsent("none", "filled");
            map.putIfAbsent("b", "kept");
            map.computeIfAbsent("list", key -> new ArrayList<>());
            map.remove("a");
            map.remove("missing");
            for (int i = 0; i < 50; i++) {
                map.put("key" + i, i);
            }
        }
        assertEquals(plain, shared);
        assertEquals(new ArrayList<>(plain.keySet()), new ArrayList<>(shared.keySet()));
        assertEquals(plain.size(), shared.size());
        assertNull(shared.put("empty", null));
        assertTrue(shared.containsKey("empty"));
    }

    @Test
    @DisplayName("a list replaces an equal list, because the two may differ later")
    void keepsTheListThatWasPutLast() {
        final Map<String, Object> shared = new SharedData(Map.of());
        final List<String> second = new ArrayList<>();
        shared.put("list", new ArrayList<String>());
        shared.put("list", second);
        assertSame(second, shared.get("list"));
    }

    @Test
    @DisplayName("a reader that walks the entries never sees a change under way")
    void readersRunBesideAWriter() {
        final Map<String, Object> shared = new SharedData(Map.of("fixed", "value"));
        final List<Supplier<Boolean>> readers = new ArrayList<>();
        for (int reader = 0; reader < 4; reader++) {
            readers.add(GenerationPool.shared().start(() -> {
                boolean whole = true;
                for (int i = 0; i < 2000; i++) {
                    whole &= "value".equals(shared.get("fixed")) && new HashMap<>(shared).containsKey("fixed");
                }
                return whole;
            }));
        }
        for (int i = 0; i < 2000; i++) {
            shared.put("key" + i, i);
        }
        readers.forEach(reader -> assertTrue(reader.get()));
        assertEquals(2001, shared.size());
    }

    @Test
    @DisplayName("a version is one object until an entry changes, and a later change leaves it as it was")
    void aVersionStaysAsItWas() {
        final SharedData shared = new SharedData(Map.of("a", "x"));
        final Map<String, Object> first = shared.version();
        shared.put("a", "x");
        assertSame(first, shared.version());
        shared.put("a", "y");
        assertEquals(Map.of("a", "x"), first);
        assertEquals(Map.of("a", "y"), shared.version());
        shared.clear();
        assertTrue(shared.version().isEmpty());
    }
}
