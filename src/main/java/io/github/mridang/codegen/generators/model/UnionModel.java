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
    private final boolean inclusive;
    private final java.util.Map<String, ModelId> discriminatorMapping;

    /** The discriminator values the document maps to a model, in document order. */
    public java.util.Map<String, ModelId> discriminatorMapping() {
        return discriminatorMapping;
    }

    public UnionModel(ModelId id, @Nullable String doc, List<Model.Variant> variants, @Nullable String discriminator) {
        this(id, doc, variants, discriminator, false);
    }

    /** @param inclusive true for an {@code anyOf}: a value may satisfy several variants at once */
    public UnionModel(ModelId id, @Nullable String doc, List<Model.Variant> variants, @Nullable String discriminator,
            boolean inclusive) {
        this(id, doc, variants, discriminator, inclusive, Collections.<String, ModelId>emptyMap());
    }

    /** @param discriminatorMapping the discriminator values the document maps to a model */
    public UnionModel(ModelId id, @Nullable String doc, List<Model.Variant> variants, @Nullable String discriminator,
            boolean inclusive, java.util.Map<String, ModelId> discriminatorMapping) {
        super(id, doc);
        this.discriminatorMapping =
                Collections.unmodifiableMap(new java.util.LinkedHashMap<>(discriminatorMapping));
        this.inclusive = inclusive;
        this.variants = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(variants, "variants")));
        this.discriminator = discriminator;
    }

    private boolean nullable;

    /** A copy of this union that accepts null itself. */
    UnionModel asNullable() {
        UnionModel copy = new UnionModel(id(), doc(), variants, discriminator, inclusive, discriminatorMapping);
        copy.nullable = true;
        return copy;
    }

    /** True when the schema of the union accepts null. */
    public boolean nullable() {
        return nullable;
    }

    public List<Model.Variant> variants() {
        return variants;
    }

    /** The discriminator property name, or null. */
    @Nullable
    public String discriminator() {
        return discriminator;
    }

    /** True for an {@code anyOf} (a value may match several variants), false for a {@code oneOf}. */
    public boolean inclusive() {
        return inclusive;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof UnionModel)) {
            return false;
        }
        UnionModel m = (UnionModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.variants.equals(variants)
                && Objects.equals(m.discriminator, discriminator) && m.inclusive == inclusive && m.nullable == nullable
                && m.discriminatorMapping.equals(discriminatorMapping);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), variants, discriminator);
    }
}
