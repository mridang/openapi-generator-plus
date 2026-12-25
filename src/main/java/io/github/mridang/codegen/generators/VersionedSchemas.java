package io.github.mridang.codegen.generators;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;

/**
 * The component schemas of a document, counting every change made to them through this map.
 *
 * <p>The shared model result is kept while the components are the ones it was built from, and
 * checking that by comparing every entry costs a walk over the whole map. A caller that asks for the
 * result once per property of a large document paid that walk thousands of times. This map answers
 * the same question in one comparison: {@link #version()} grows on every call that can add, remove,
 * replace or reorder an entry (including through its key, value and entry views and their
 * iterators), so an unchanged version proves that nothing changed. A changed version proves nothing
 * in the other direction (a call may leave the map as it was), so the caller then falls back to the
 * full comparison.
 *
 * <p>The map wraps the map the document held rather than copying it, so every other holder of the
 * original still sees, and still writes, the same entries. A write made through the original
 * reference does not count; it is found only when it changes the size.
 */
@SuppressWarnings("rawtypes")
final class VersionedSchemas extends AbstractMap<String, Schema> {
    private final Map<String, Schema> delegate;
    private long version;

    private VersionedSchemas(final Map<String, Schema> delegate) {
        this.delegate = delegate;
    }

    /**
     * Makes the document's component schemas a counting map, once. A document with no schemas is left
     * as it is.
     *
     * @param openAPI the document
     * @return the schemas of the document, counting when the document has any, otherwise null
     */
    @Nullable
    static Map<String, Schema> install(@Nullable final OpenAPI openAPI) {
        if (openAPI == null || openAPI.getComponents() == null) {
            return null;
        }
        final Components components = openAPI.getComponents();
        final Map<String, Schema> schemas = components.getSchemas();
        if (schemas == null || schemas instanceof VersionedSchemas) {
            return schemas;
        }
        final VersionedSchemas counting = new VersionedSchemas(schemas);
        components.setSchemas(counting);
        return counting;
    }

    /** The number of calls so far that may have changed the map. */
    long version() {
        return version;
    }

    @Override
    public int size() {
        return delegate.size();
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    @Override
    public boolean containsKey(final Object key) {
        return delegate.containsKey(key);
    }

    @Override
    public boolean containsValue(final Object value) {
        return delegate.containsValue(value);
    }

    @Nullable
    @Override
    public Schema get(final Object key) {
        return delegate.get(key);
    }

    @Nullable
    @Override
    public Schema put(final String key, final Schema value) {
        version++;
        return delegate.put(key, value);
    }

    @Override
    public void putAll(final Map<? extends String, ? extends Schema> entries) {
        version++;
        delegate.putAll(entries);
    }

    @Nullable
    @Override
    public Schema remove(final Object key) {
        version++;
        return delegate.remove(key);
    }

    @Override
    public void clear() {
        version++;
        delegate.clear();
    }

    @Override
    public void forEach(final BiConsumer<? super String, ? super Schema> action) {
        delegate.forEach(action);
    }

    @Override
    public Set<String> keySet() {
        return new KeyView();
    }

    @Override
    public Collection<Schema> values() {
        return new ValueView();
    }

    @Override
    public Set<Map.Entry<String, Schema>> entrySet() {
        return new EntryView();
    }

    /** Counts a removal made through an iterator of one of the views. */
    private final class CountingIterator<T> implements Iterator<T> {
        private final Iterator<T> source;

        CountingIterator(final Iterator<T> source) {
            this.source = source;
        }

        @Override
        public boolean hasNext() {
            return source.hasNext();
        }

        @Override
        public T next() {
            return source.next();
        }

        @Override
        public void remove() {
            version++;
            source.remove();
        }
    }

    private final class KeyView extends AbstractSet<String> {
        @Override
        public Iterator<String> iterator() {
            return new CountingIterator<>(delegate.keySet().iterator());
        }

        @Override
        public int size() {
            return delegate.size();
        }

        @Override
        public boolean contains(final Object key) {
            return delegate.containsKey(key);
        }

        @Override
        public void clear() {
            VersionedSchemas.this.clear();
        }
    }

    private final class ValueView extends AbstractCollection<Schema> {
        @Override
        public Iterator<Schema> iterator() {
            return new CountingIterator<>(delegate.values().iterator());
        }

        @Override
        public int size() {
            return delegate.size();
        }

        @Override
        public void clear() {
            VersionedSchemas.this.clear();
        }
    }

    private final class EntryView extends AbstractSet<Map.Entry<String, Schema>> {
        @Override
        public Iterator<Map.Entry<String, Schema>> iterator() {
            final Iterator<Map.Entry<String, Schema>> source = delegate.entrySet().iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return source.hasNext();
                }

                @Override
                public Map.Entry<String, Schema> next() {
                    return new CountingEntry(source.next());
                }

                @Override
                public void remove() {
                    version++;
                    source.remove();
                }
            };
        }

        @Override
        public int size() {
            return delegate.size();
        }

        @Override
        public boolean contains(final Object entry) {
            return delegate.entrySet().contains(entry);
        }

        @Override
        public void clear() {
            VersionedSchemas.this.clear();
        }
    }

    /** An entry whose {@link #setValue} counts as a change. */
    private final class CountingEntry implements Map.Entry<String, Schema> {
        private final Map.Entry<String, Schema> source;

        CountingEntry(final Map.Entry<String, Schema> source) {
            this.source = source;
        }

        @Override
        public String getKey() {
            return source.getKey();
        }

        @Override
        public Schema getValue() {
            return source.getValue();
        }

        @Override
        public Schema setValue(final Schema value) {
            version++;
            return source.setValue(value);
        }

        @Override
        public boolean equals(final Object other) {
            return source.equals(other);
        }

        @Override
        public int hashCode() {
            return source.hashCode();
        }

        @Override
        public String toString() {
            return source.toString();
        }
    }
}
