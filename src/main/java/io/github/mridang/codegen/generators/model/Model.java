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
        private final String doc;
        @Nullable
        private final String tag;
        @Nullable
        private final String addressFormat;
        private final boolean secret;

        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, @Nullable String doc) {
            this(wireName, type, presence, defaultValue, readOnly, writeOnly, doc, null);
        }

        /**
         * @param tag the value a discriminator maps this model to when this field is the discriminator
         *        property, so a language that defaults the tag of each variant can write it; null otherwise
         */
        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, @Nullable String doc, @Nullable String tag) {
            this(wireName, type, presence, defaultValue, readOnly, writeOnly, doc, tag, null);
        }

        /**
         * @param addressFormat {@code ipv4} or {@code ipv6} when the field, or the items of the list or
         *        map it is, carries that format; null otherwise. The type of such a field is a string.
         */
        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, @Nullable String doc, @Nullable String tag,
                @Nullable String addressFormat) {
            this(wireName, type, presence, defaultValue, readOnly, writeOnly, doc, tag, addressFormat, false);
        }

        /** @param secret whether the field carries {@code format: password}, a value to keep out of logs */
        public Field(String wireName, TypeNode type, Presence presence, @Nullable Literal defaultValue,
                boolean readOnly, boolean writeOnly, @Nullable String doc, @Nullable String tag,
                @Nullable String addressFormat, boolean secret) {
            this.secret = secret;
            this.addressFormat = addressFormat;
            this.tag = tag;
            this.wireName = Objects.requireNonNull(wireName, "wireName");
            this.type = Objects.requireNonNull(type, "type");
            this.presence = Objects.requireNonNull(presence, "presence");
            this.defaultValue = defaultValue;
            this.readOnly = readOnly;
            this.writeOnly = writeOnly;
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

        public String doc() {
            return doc;
        }

        /** The discriminator value of this model when this field is the discriminator property, or null. */
        @Nullable
        public String tag() {
            return tag;
        }

        /** {@code ipv4} or {@code ipv6} when the field, or the items it holds, is an address; or null. */
        @Nullable
        public String addressFormat() {
            return addressFormat;
        }

        /** True when the field carries {@code format: password}. */
        public boolean secret() {
            return secret;
        }

        /** This field with the presence {@code p}. */
        public Field withPresence(Presence p) {
            return new Field(wireName, type, p, defaultValue, readOnly, writeOnly, doc, tag, addressFormat, secret);
        }

        /** This field marked as the discriminator property whose value for the model is {@code value}. */
        public Field withTag(String value) {
            return new Field(wireName, type, presence, defaultValue, readOnly, writeOnly, doc, value, addressFormat, secret);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Field)) {
                return false;
            }
            Field f = (Field) o;
            return f.wireName.equals(wireName) && f.type.equals(type) && f.presence == presence
                    && Objects.equals(f.defaultValue, defaultValue) && f.readOnly == readOnly
                    && f.writeOnly == writeOnly && f.doc.equals(doc) && Objects.equals(f.tag, tag)
                    && Objects.equals(f.addressFormat, addressFormat) && f.secret == secret;
        }

        @Override
        public int hashCode() {
            return Objects.hash(wireName, type, presence, defaultValue, readOnly, writeOnly, doc, tag, addressFormat,
                    secret);
        }
    }

    /** One member of an enum: its wire value and the source word an author gave its name, if any. */
    public static final class Member {
        private final String wireValue;
        @Nullable
        private final String authorName;
        @Nullable
        private final String doc;

        public Member(String wireValue) {
            this(wireValue, null, null);
        }

        public Member(String wireValue, @Nullable String authorName) {
            this(wireValue, authorName, null);
        }

        /**
         * @param authorName the word an author gave the member's name, or null
         * @param doc the author's description of the member ({@code x-enum-descriptions}), or null
         */
        public Member(String wireValue, @Nullable String authorName, @Nullable String doc) {
            this.wireValue = Objects.requireNonNull(wireValue, "wireValue");
            this.authorName = authorName;
            this.doc = doc;
        }

        /** The author's description of this member, or null. */
        @Nullable
        public String doc() {
            return doc;
        }

        public String wireValue() {
            return wireValue;
        }

        /** The word an author gave this member ({@code x-enum-varnames}), named like a derived one. */
        @Nullable
        public String authorName() {
            return authorName;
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
