package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** An object with fields in declared order, an optional parent and an optional discriminator. */
public final class ObjectModel extends Model {

    private final List<Field> fields;
    private final List<String> composedNames;
    private final Set<String> inheritedWires;
    @Nullable
    private final TypeNode additionalProperties;
    @Nullable
    private final ModelId parent;
    @Nullable
    private final String discriminator;
    private final java.util.Map<String, ModelId> mapped;
    private final boolean tuple;
    private final boolean additionalPropertiesNullable;

    /**
     * Creates an object. {@code additionalProperties} and {@code parent} may be null; {@code
     * discriminator} is the discriminator property name, or null.
     */
    public ObjectModel(ModelId id, @Nullable String doc, List<Field> fields,
            @Nullable TypeNode additionalProperties, @Nullable ModelId parent, @Nullable String discriminator) {
        this(id, doc, fields, additionalProperties, parent, discriminator, List.of(), Set.of());
    }

    /**
     * @param inheritedWires the wire names of the fields taken from {@code $ref} members; only they
     *        are numbered against {@code composedNames}
     * @param composedNames the words a composed (allOf) model names before its own fields, so that a
     *        field of the same name is numbered; empty for a model that is not composed
     */
    public ObjectModel(ModelId id, @Nullable String doc, List<Field> fields,
            @Nullable TypeNode additionalProperties, @Nullable ModelId parent, @Nullable String discriminator,
            List<String> composedNames, Set<String> inheritedWires) {
        this(id, doc, fields, additionalProperties, parent, discriminator, composedNames, inheritedWires,
                java.util.Map.of(), false);
    }

    /**
     * @param mapped the models a discriminator maps to this one's subtypes, by discriminator value, in
     *        the order the mapping lists them; empty when this model is not a discriminated base
     * @param additionalPropertiesNullable whether the additional properties may be null
     */
    public ObjectModel(ModelId id, @Nullable String doc, List<Field> fields,
            @Nullable TypeNode additionalProperties, @Nullable ModelId parent, @Nullable String discriminator,
            List<String> composedNames, Set<String> inheritedWires, java.util.Map<String, ModelId> mapped,
            boolean additionalPropertiesNullable) {
        this(id, doc, fields, additionalProperties, parent, discriminator, composedNames, inheritedWires, mapped,
                additionalPropertiesNullable, false);
    }

    /** @param tuple whether the schema is a tuple (prefixItems): its fields are positional, in order */
    public ObjectModel(ModelId id, @Nullable String doc, List<Field> fields,
            @Nullable TypeNode additionalProperties, @Nullable ModelId parent, @Nullable String discriminator,
            List<String> composedNames, Set<String> inheritedWires, java.util.Map<String, ModelId> mapped,
            boolean additionalPropertiesNullable, boolean tuple) {
        super(id, doc);
        this.tuple = tuple;
        this.mapped = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(mapped));
        this.additionalPropertiesNullable = additionalPropertiesNullable;
        this.inheritedWires = Collections.unmodifiableSet(new LinkedHashSet<>(inheritedWires));
        this.composedNames = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(composedNames)));
        this.fields = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(fields, "fields")));
        this.additionalProperties = additionalProperties;
        this.parent = parent;
        this.discriminator = discriminator;
    }

    public List<Field> fields() {
        return fields;
    }

    /**
     * The words an allOf model takes before its fields: {@code all_of_<i>} for each member, the
     * model name of each {@code $ref} member, and {@code Object} when a member is written inline.
     * A field with the same name, case folded, is numbered ({@code object2}).
     */
    public List<String> composedNames() {
        return composedNames;
    }

    /** The wire names of the fields that an allOf model takes from its {@code $ref} members. */
    public Set<String> inheritedWires() {
        return inheritedWires;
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

    /** The subtypes a discriminator maps to, by discriminator value; empty when there are none. */
    public java.util.Map<String, ModelId> mapped() {
        return mapped;
    }

    /** True when the additional properties may be null. */
    public boolean additionalPropertiesNullable() {
        return additionalPropertiesNullable;
    }

    /** True when the schema is a tuple: its fields are the positions of a fixed-length array. */
    public boolean tuple() {
        return tuple;
    }

    /** This model, marked as a tuple. */
    public ObjectModel asTuple() {
        return new ObjectModel(id(), doc(), fields, additionalProperties, parent, discriminator, composedNames,
                inheritedWires, mapped, additionalPropertiesNullable, true);
    }

    /** This model with {@code newFields} in place of its fields. */
    public ObjectModel withFields(List<Field> newFields) {
        return new ObjectModel(id(), doc(), newFields, additionalProperties, parent, discriminator, composedNames,
                inheritedWires, mapped, additionalPropertiesNullable, tuple);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ObjectModel)) {
            return false;
        }
        ObjectModel m = (ObjectModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.fields.equals(fields)
                && Objects.equals(m.additionalProperties, additionalProperties)
                && Objects.equals(m.parent, parent) && Objects.equals(m.discriminator, discriminator)
                && m.mapped.equals(mapped) && m.additionalPropertiesNullable == additionalPropertiesNullable
                && m.tuple == tuple;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), fields, additionalProperties, parent, discriminator, mapped);
    }
}
