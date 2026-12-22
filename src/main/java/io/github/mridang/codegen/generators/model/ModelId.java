package io.github.mridang.codegen.generators.model;

import java.util.Objects;

/**
 * The canonical identity of a model: the component key, or a synthetic path for an inline schema
 * (for example {@code Pet#photos}). The separator of an inline path is {@code #}, which an OpenAPI
 * component key cannot contain, so a component {@code Pet.photos} and an inline {@code Pet.photos}
 * never claim one id. It is never a display name, so no name is derived from a null schema name.
 */
public final class ModelId implements Comparable<ModelId> {

    private final String key;

    private ModelId(String key) {
        this.key = key;
    }

    /** Returns the id for a non-blank canonical key. */
    public static ModelId of(String key) {
        Objects.requireNonNull(key, "key");
        if (key.trim().isEmpty()) {
            throw new IllegalArgumentException("a model id must not be blank");
        }
        return new ModelId(key);
    }

    /** Returns the id of an inline schema nested under {@code holder} at {@code location}. */
    public static ModelId inline(ModelId holder, String location) {
        return of(holder.key + "#" + location);
    }

    /** Returns the canonical key, which orders and hashes models. */
    public String key() {
        return key;
    }

    @Override
    public int compareTo(ModelId other) {
        return key.compareTo(other.key);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ModelId modelId && modelId.key.equals(key);
    }

    @Override
    public int hashCode() {
        return key.hashCode();
    }

    @Override
    public String toString() {
        return key;
    }
}
