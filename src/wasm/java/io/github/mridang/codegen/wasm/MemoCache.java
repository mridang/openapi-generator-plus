package io.github.mridang.codegen.wasm;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Policy;
import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;
import javax.annotation.Nullable;

/**
 * The caches of upstream in the image. Upstream remembers the results of pure functions of a name in Caffeine,
 * which looks its own fields up through the frame of the caller and cleans up on a thread. WebAssembly has neither.
 * A map gives the same results, and a page generates a few documents and not a stream of them, so nothing has to
 * leave it.
 *
 * @param <K> the key
 * @param <V> the value
 */
final class MemoCache<K, V> implements Cache<K, V> {

    private final ConcurrentMap<K, V> values = new ConcurrentHashMap<>();

    @Override
    @Nullable public V getIfPresent(K key) {
        return values.get(key);
    }

    @Override
    public V get(K key, Function<? super K, ? extends V> function) {
        final V known = values.get(key);
        if (known != null) {
            return known;
        }
        // Not computeIfAbsent: the function may ask the same cache for another name, which a map refuses.
        final V value = function.apply(key);
        if (value != null) {
            values.put(key, value);
        }
        return value;
    }

    @Override
    public Map<K, V> getAllPresent(Iterable<? extends K> keys) {
        final Map<K, V> present = new HashMap<>();
        keys.forEach(key -> values.computeIfPresent(key, (same, value) -> {
            present.put(same, value);
            return value;
        }));
        return present;
    }

    @Override
    public Map<K, V> getAll(Iterable<? extends K> keys,
            Function<? super Set<? extends K>, ? extends Map<? extends K, ? extends V>> function) {
        throw new UnsupportedOperationException("getAll");
    }

    @Override
    public void put(K key, V value) {
        values.put(key, value);
    }

    @Override
    public void putAll(Map<? extends K, ? extends V> map) {
        values.putAll(map);
    }

    @Override
    public void invalidate(K key) {
        values.remove(key);
    }

    @Override
    public void invalidateAll(Iterable<? extends K> keys) {
        keys.forEach(values::remove);
    }

    @Override
    public void invalidateAll() {
        values.clear();
    }

    @Override
    public long estimatedSize() {
        return values.size();
    }

    @Override
    public CacheStats stats() {
        return CacheStats.empty();
    }

    @Override
    public ConcurrentMap<K, V> asMap() {
        return values;
    }

    @Override
    public void cleanUp() {
        // Nothing expires.
    }

    @Override
    public Policy<K, V> policy() {
        throw new UnsupportedOperationException("policy");
    }
}

/** Builds a {@link MemoCache} wherever a cache is built. */
@TargetClass(Caffeine.class)
final class TargetCaffeine {

    @Substitute
    <K, V> Cache<K, V> build() {
        return new MemoCache<>();
    }
}
