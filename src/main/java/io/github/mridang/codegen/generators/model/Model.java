package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * A declared model: an object, an enum or a union. A model holds the raw, wire-side facts only;
 * every name and every spelling is decided later by {@link ModelDecisions} and rendered by
 * {@link ModelRenderer}.
 */
public abstract class Model {

    private final ModelId id;
    private final String doc;

    protected Model(ModelId id, @Nullable String doc) {
        this.id = Objects.requireNonNull(id, "id");
        this.doc = doc == null ? "" : doc;
    }

    public ModelId id() {
        return id;
    }

    public String doc() {
        return doc;
    }

    /** A field of an object, by its wire name, with its type and presence. */
    public static final class Field {
        private final String wireName;
        private final TypeNode type;
        private final Presence presence;
        @Nullable
        private final Literal defaultValue;
        private final boolean readOnly;
        private final boolean writeOnly;
        private final boolean deprecated;
        private final String doc;

        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, @Nullable String doc) {
            this(wireName, type, presence, defaultValue, readOnly, writeOnly, false, doc);
        }

        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, boolean deprecated, @Nullable String doc) {
            this.wireName = Objects.requireNonNull(wireName, "wireName");
            this.type = Objects.requireNonNull(type, "type");
            this.presence = Objects.requireNonNull(presence, "presence");
            this.defaultValue = defaultValue;
            this.readOnly = readOnly;
            this.writeOnly = writeOnly;
            this.deprecated = deprecated;
            this.doc = doc == null ? "" : doc;
        }

        public String wireName() {
            return wireName;
        }

        public TypeNode type() {
            return type;
        }

        public Presence presence() {
            return presence;
        }

        /** The default value, or null when the field has none. */
        @Nullable
        public Literal defaultValue() {
            return defaultValue;
        }

        public boolean readOnly() {
            return readOnly;
        }

        public boolean writeOnly() {
            return writeOnly;
        }

        /** True when the schema of the field is marked deprecated. */
        public boolean deprecated() {
            return deprecated;
        }

        public String doc() {
            return doc;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Field)) {
                return false;
            }
            Field f = (Field) o;
            return f.wireName.equals(wireName) && f.type.equals(type) && f.presence == presence
                    && Objects.equals(f.defaultValue, defaultValue) && f.readOnly == readOnly
                    && f.writeOnly == writeOnly && f.deprecated == deprecated && f.doc.equals(doc);
        }

        @Override
        public int hashCode() {
            return Objects.hash(wireName, type, presence, defaultValue, readOnly, writeOnly, deprecated, doc);
        }
    }

    /** One member of an enum: its wire value. */
    public static final class Member {
        private final String wireValue;

        public Member(String wireValue) {
            this.wireValue = Objects.requireNonNull(wireValue, "wireValue");
        }

        public String wireValue() {
            return wireValue;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Member && ((Member) o).wireValue.equals(wireValue);
        }

        @Override
        public int hashCode() {
            return wireValue.hashCode();
        }
    }

    /** One variant of a union: its wire name, its discriminator value (or null) and its type. */
    public static final class Variant {
        private final String wireName;
        @Nullable
        private final String discriminatorValue;
        private final TypeNode type;

        public Variant(String wireName, @Nullable String discriminatorValue, TypeNode type) {
            this.wireName = Objects.requireNonNull(wireName, "wireName");
            this.discriminatorValue = discriminatorValue;
            this.type = Objects.requireNonNull(type, "type");
        }

        public String wireName() {
            return wireName;
        }

        /** The discriminator value, or null when the union has no discriminator. */
        @Nullable
        public String discriminatorValue() {
            return discriminatorValue;
        }

        public TypeNode type() {
            return type;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Variant)) {
                return false;
            }
            Variant v = (Variant) o;
            return v.wireName.equals(wireName) && Objects.equals(v.discriminatorValue, discriminatorValue)
                    && v.type.equals(type);
        }

        @Override
        public int hashCode() {
            return Objects.hash(wireName, discriminatorValue, type);
        }
    }
}
