package io.github.mridang.codegen.generators.files;

import java.util.AbstractMap;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The template data of the client, which one thread decides while others render files that read it.
 *
 * <p>A change makes a new version of the entries and leaves the version a reader holds as it was, so a reader
 * never sees a map that is being changed. Every change copies the entries; putting a value that is already there
 * is no change. The keys keep the order of a {@link HashMap}, and null is a value like any other.
 */
public final class SharedData extends AbstractMap<String, Object> {

    private volatile Map<String, Object> entries;

    /** The entries for {@link #version}, made with them. */
    private volatile Map<String, Object> readOnly;

    /**
     * Starts with the entries of another map.
     *
     * @param initial the entries, copied
     */
    public SharedData(Map<String, Object> initial) {
        this.entries = new HashMap<>(initial);
        this.readOnly = Collections.unmodifiableMap(this.entries);
    }

    /**
     * The entries as they are now. The same object is given until an entry changes.
     *
     * @return a read-only map that later changes leave as it is
     */
    public Map<String, Object> version() {
        return readOnly;
    }

    @Override
    @Nullable
    public Object get(@Nullable Object key) {
        return entries.get(key);
    }

    @Override
    public boolean containsKey(@Nullable Object key) {
        return entries.containsKey(key);
    }

    @Override
    public int size() {
        return entries.size();
    }

    @Override
    @Nullable
    public synchronized Object put(String key, @Nullable Object value) {
        final Object before = entries.get(key);
        if (isSame(before, value) && (value != null || entries.containsKey(key))) {
            return before;
        }
        final HashMap<String, Object> next = new HashMap<>(entries);
        next.put(key, value);
        publish(next);
        return before;
    }

    @Override
    public synchronized void putAll(Map<? extends String, ?> added) {
        final HashMap<String, Object> next = new HashMap<>(entries);
        next.putAll(added);
        publish(next);
    }

    @Override
    @Nullable
    public synchronized Object remove(@Nullable Object key) {
        if (!entries.containsKey(key)) {
            return null;
        }
        final HashMap<String, Object> next = new HashMap<>(entries);
        final Object before = next.remove(key);
        publish(next);
        return before;
    }

    @Override
    public synchronized void clear() {
        publish(new HashMap<>());
    }

    /** The keys as they are now; removing one is refused, use {@link #remove}. */
    @Override
    public Set<String> keySet() {
        return Collections.unmodifiableSet(entries.keySet());
    }

    /** The values as they are now. */
    @Override
    public Collection<Object> values() {
        return Collections.unmodifiableCollection(entries.values());
    }

    /** The entries as they are now, each read-only. */
    @Override
    public Set<Map.Entry<String, Object>> entrySet() {
        return Collections.unmodifiableMap(entries).entrySet();
    }

    @Override
    public boolean equals(Object other) {
        return entries.equals(other);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(entries);
    }

    private void publish(Map<String, Object> next) {
        entries = next;
        readOnly = Collections.unmodifiableMap(next);
    }

    /** The same object, or an equal text, number or flag; a list or a view may be equal now and differ later. */
    @SuppressWarnings("ReferenceEquality")
    private static boolean isSame(@Nullable Object one, @Nullable Object other) {
        return (one == other)
                || (one instanceof String && one.equals(other))
                || (one instanceof Boolean && one.equals(other));
    }
}
