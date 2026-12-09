package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A union of variants, with an optional discriminator property. A single variant is still a union. */
public final class UnionModel extends Model {

    private final List<Model.Variant> variants;
    @Nullable
    private final String discriminator;
    private final boolean exclusive;

    public UnionModel(ModelId id, @Nullable String doc, List<Model.Variant> variants, @Nullable String discriminator) {
        this(id, doc, variants, discriminator, true);
    }

    /** Creates a union; {@code exclusive} is true for a oneOf and false for an anyOf. */
    public UnionModel(ModelId id, @Nullable String doc, List<Model.Variant> variants, @Nullable String discriminator,
            boolean exclusive) {
        super(id, doc);
        this.exclusive = exclusive;
        this.variants = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(variants, "variants")));
        this.discriminator = discriminator;
    }

    public List<Model.Variant> variants() {
        return variants;
    }

    /** True for a oneOf (exactly one variant holds), false for an anyOf (several may hold). */
    public boolean exclusive() {
        return exclusive;
    }

    /** The discriminator property name, or null. */
    @Nullable
    public String discriminator() {
        return discriminator;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof UnionModel)) {
            return false;
        }
        UnionModel m = (UnionModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.variants.equals(variants)
                && Objects.equals(m.discriminator, discriminator) && m.exclusive == exclusive;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), variants, discriminator);
    }
}
