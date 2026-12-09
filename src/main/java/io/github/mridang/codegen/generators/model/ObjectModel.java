package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** An object with fields in declared order, an optional parent and an optional discriminator. */
public final class ObjectModel extends Model {

    private final List<Field> fields;
    @Nullable
    private final TypeNode additionalProperties;
    @Nullable
    private final ModelId parent;
    @Nullable
    private final String discriminator;

    /**
     * Creates an object. {@code additionalProperties} and {@code parent} may be null; {@code
     * discriminator} is the discriminator property name, or null.
     */
    public ObjectModel(ModelId id, @Nullable String doc, List<Field> fields,
            @Nullable TypeNode additionalProperties, @Nullable ModelId parent, @Nullable String discriminator) {
        super(id, doc);
        this.fields = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(fields, "fields")));
        this.additionalProperties = additionalProperties;
        this.parent = parent;
        this.discriminator = discriminator;
    }

    public List<Field> fields() {
        return fields;
    }

    /** The type of additional properties, or null when none are declared. */
    @Nullable
    public TypeNode additionalProperties() {
        return additionalProperties;
    }

    /** The parent model, or null. */
    @Nullable
    public ModelId parent() {
        return parent;
    }

    /** The discriminator property name, or null. */
    @Nullable
    public String discriminator() {
        return discriminator;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ObjectModel)) {
            return false;
        }
        ObjectModel m = (ObjectModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.fields.equals(fields)
                && Objects.equals(m.additionalProperties, additionalProperties)
                && Objects.equals(m.parent, parent) && Objects.equals(m.discriminator, discriminator);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), fields, additionalProperties, parent, discriminator);
    }
}
