package org.openapitools.codegen;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Gives each thread its own copy of the cache of built properties that the upstream generator keeps.
 *
 * <p>Upstream returns the same property object for an equal name and schema, and our languages empty the cache for
 * each property of a model, because its name depends on the model. Two threads would empty it under each other. The
 * class is in the upstream package because the cache is package-private there.
 */
public final class PropertyCache {

    private PropertyCache() {}

    /**
     * Replaces the cache of a generator by one per thread.
     *
     * @param codegen the generator, before it builds any property
     */
    public static void keepPerThread(DefaultCodegen codegen) {
        codegen.schemaCodegenPropertyCache = new PerThread<>();
    }

    /**
     * Empties the cache of the calling thread.
     *
     * @param codegen the generator
     */
    public static void clear(DefaultCodegen codegen) {
        codegen.schemaCodegenPropertyCache.clear();
    }

    /** A map that shows each thread its own entries. */
    private static final class PerThread<K, V> extends AbstractMap<K, V> {

        private final ThreadLocal<Map<K, V>> own = ThreadLocal.withInitial(HashMap::new);

        @Override
        public V get(Object key) {
            return own.get().get(key);
        }

        @Override
        public V put(K key, V value) {
            return own.get().put(key, value);
        }

        @Override
        public void clear() {
            own.get().clear();
        }

        @Override
        public Set<Entry<K, V>> entrySet() {
            return own.get().entrySet();
        }
    }
}
