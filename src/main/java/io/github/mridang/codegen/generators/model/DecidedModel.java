package io.github.mridang.codegen.generators.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The view a model template prints. Every string and flag in it was decided by the shared
 * generator, so a template prints it and branches only on {@link #kind()}.
 */
public final class DecidedModel {

    /** The kind of node a view describes. */
    public enum Kind {
        OBJECT,
        ENUM,
        UNION
    }

    /**
     * How a field is compared and hashed where the language's derived equality fails its type (see
     * {@link ModelDescriptor.ContentEquality}). A template branches on the mode and prints the
     * expressions, which the generator has already written.
     */
    public static final class Equality {

        /** The comparison a field needs. */
        public enum Mode {
            /** The derived comparison is right. */
            DEFAULT,
            /** An {@code IDENTITY} scalar, compared by content. */
            CONTENT,
            /** A list of an {@code IDENTITY} scalar, compared item by item. */
            LIST_CONTENT,
            /** A map of an {@code IDENTITY} scalar, compared value by value. */
            MAP_CONTENT,
            /** Any other container that holds an {@code IDENTITY} scalar, compared by the expressions. */
            DEEP,
            /** A {@code NUMERIC} scalar, compared by value. */
            NUMERIC,
            /** A {@code VALUE_BASED} scalar that may be null, compared with {@code equals}. */
            VALUE_BASED
        }

        static final Equality DEFAULT = new Equality(Mode.DEFAULT, "", "", "");

        private final Mode mode;
        private final String deepEquals;
        private final String deepHash;
        private final String deepHashIt;

        Equality(Mode mode, String deepEquals, String deepHash, String deepHashIt) {
            this.mode = mode;
            this.deepEquals = deepEquals;
            this.deepHash = deepHash;
            this.deepHashIt = deepHashIt;
        }

        public Mode mode() {
            return mode;
        }

        /** True when the field needs a written comparison and hash: every mode but the two plain ones. */
        public boolean custom() {
            return mode != Mode.DEFAULT && mode != Mode.VALUE_BASED;
        }

        public boolean content() {
            return mode == Mode.CONTENT;
        }

        public boolean listContent() {
            return mode == Mode.LIST_CONTENT;
        }

        public boolean mapContent() {
            return mode == Mode.MAP_CONTENT;
        }

        public boolean deep() {
            return mode == Mode.DEEP;
        }

        public boolean numeric() {
            return mode == Mode.NUMERIC;
        }

        public boolean valueBased() {
            return mode == Mode.VALUE_BASED;
        }

        /** The {@code DEEP} comparison of the field with the other instance's field, or empty. */
        public String deepEquals() {
            return deepEquals;
        }

        /** The {@code DEEP} hash of the field, or empty. */
        public String deepHash() {
            return deepHash;
        }

        /** The {@code DEEP} hash of the field's value bound to the language's implicit name, or empty. */
        public String deepHashIt() {
            return deepHashIt;
        }
    }

    /** A decided field: its name, its wire name, its printed type and its presence marker. */
    public static final class Field {
        private final String name;
        private final String wireName;
        private final String typeText;
        private final String valueTypeText;
        private final String marker;
        @Nullable
        private final String defaultText;
        private final boolean boxed;
        private final boolean readOnly;
        private final boolean writeOnly;
        private final String doc;
        private final Equality equality;
        private final List<String> annotationLines;
        private final Presence presence;
        @Nullable
        private final ModelId inlineEnum;

        Field(String name, String wireName, String typeText, String valueTypeText, String marker,
                @Nullable String defaultText,
                boolean boxed, boolean readOnly, boolean writeOnly, String doc, Equality equality,
                List<String> annotationLines, Presence presence, @Nullable ModelId inlineEnum) {
            this.presence = presence;
            this.inlineEnum = inlineEnum;
            this.name = name;
            this.wireName = wireName;
            this.typeText = typeText;
            this.valueTypeText = valueTypeText;
            this.marker = marker;
            this.defaultText = defaultText;
            this.boxed = boxed;
            this.readOnly = readOnly;
            this.writeOnly = writeOnly;
            this.doc = doc;
            this.equality = equality;
            this.annotationLines = Collections.unmodifiableList(annotationLines);
        }

        public String name() {
            return name;
        }

        /** The id of the inline enum the field's type is or holds, or null when it has none. */
        @Nullable
        public ModelId inlineEnum() {
            return inlineEnum;
        }

        /** Whether the schema requires the field (a required field may still be nullable). */
        public boolean required() {
            return presence == Presence.REQUIRED || presence == Presence.REQUIRED_NULLABLE;
        }

        /** Whether the field may hold null. */
        public boolean nullable() {
            return presence == Presence.REQUIRED_NULLABLE || presence == Presence.OPTIONAL_NULLABLE;
        }

        /** Whether the field has a default text. */
        public boolean hasDefault() {
            return defaultText != null;
        }

        public String wireName() {
            return wireName;
        }

        public String typeText() {
            return typeText;
        }

        /** The printed type without the presence wrapper: what the field holds when it is set. */
        public String valueTypeText() {
            return valueTypeText;
        }

        public String marker() {
            return marker;
        }

        /** The printed default, or null. */
        @Nullable
        public String defaultText() {
            return defaultText;
        }

        public boolean boxed() {
            return boxed;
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

        public Equality equality() {
            return equality;
        }

        /** The annotation lines printed before the field, in order. */
        public List<String> annotationLines() {
            return annotationLines;
        }
    }

    /** A decided enum member: its name and its printed wire value. */
    public static final class Member {
        private final String name;
        private final String literal;
        @Nullable
        private final String doc;

        Member(String name, String literal, @Nullable String doc) {
            this.name = name;
            this.literal = literal;
            this.doc = doc;
        }

        /** The author's description of the member, or null. */
        @Nullable
        public String doc() {
            return doc;
        }

        public String name() {
            return name;
        }

        public String literal() {
            return literal;
        }
    }

    /** A decided union variant: its name, its wire name, its discriminator value and its printed type. */
    public static final class Variant {
        private final String name;
        private final String wireName;
        @Nullable
        private final String discriminatorValue;
        private final String typeText;
        private final boolean model;
        @Nullable
        private final String discriminatorLiteral;

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText, boolean model,
                @Nullable String discriminatorLiteral) {
            this.discriminatorLiteral = discriminatorLiteral;
            this.model = model;
            this.name = name;
            this.wireName = wireName;
            this.discriminatorValue = discriminatorValue;
            this.typeText = typeText;
        }

        public String name() {
            return name;
        }

        /** The discriminator value spelled as a string literal of the language, or null. */
        @Nullable
        public String discriminatorLiteral() {
            return discriminatorLiteral;
        }

        /** True when the variant is a reference to a generated model, not a scalar or a container. */
        public boolean model() {
            return model;
        }

        public String wireName() {
            return wireName;
        }

        /** The discriminator value, or null. */
        @Nullable
        public String discriminatorValue() {
            return discriminatorValue;
        }

        public String typeText() {
            return typeText;
        }
    }

    private final ModelId id;
    private final Kind kind;
    private final String typeName;
    private final String fileName;
    private final String path;
    private final String form;
    private final String doc;
    @Nullable
    private final String parent;
    @Nullable
    private final String discriminator;
    @Nullable
    private final String additionalPropertiesType;
    @Nullable
    private final String defaultText;
    private final boolean equatable;
    private final boolean hashable;
    private final Set<String> imports;
    private final List<Field> fields;
    private final List<Member> members;
    private final List<Variant> variants;
    @Nullable
    private final String rawType;
    private final boolean exclusive;
    private final boolean wrapper;
    @Nullable
    private final String discriminatorLiteral;

    DecidedModel(ModelId id, Kind kind, String typeName, String fileName, String path, String form,
            String doc, @Nullable String parent, @Nullable String discriminator,
            @Nullable String additionalPropertiesType, @Nullable String defaultText, boolean equatable,
            boolean hashable, Set<String> imports, List<Field> fields, List<Member> members,
            List<Variant> variants, @Nullable String rawType, boolean exclusive, boolean wrapper,
            @Nullable String discriminatorLiteral) {
        this.discriminatorLiteral = discriminatorLiteral;
        this.exclusive = exclusive;
        this.wrapper = wrapper;
        this.id = Objects.requireNonNull(id, "id");
        this.kind = kind;
        this.typeName = typeName;
        this.fileName = fileName;
        this.path = path;
        this.form = form;
        this.doc = doc;
        this.parent = parent;
        this.discriminator = discriminator;
        this.additionalPropertiesType = additionalPropertiesType;
        this.defaultText = defaultText;
        this.equatable = equatable;
        this.hashable = hashable;
        this.imports = Collections.unmodifiableSet(imports);
        this.fields = Collections.unmodifiableList(fields);
        this.members = Collections.unmodifiableList(members);
        this.variants = Collections.unmodifiableList(variants);
        this.rawType = rawType;
    }

    /**
     * The type text of an enum's wire values ({@code String}, {@code Integer}, {@code bool}), read
     * from the descriptor's enum raw vocabulary; null for an object or a union.
     */
    @Nullable
    public String rawType() {
        return rawType;
    }

    /** True for a oneOf union (exactly one variant holds), false for an anyOf union. */
    public boolean exclusive() {
        return exclusive;
    }

    /** True when the union is a wrapper class the descriptor asks for, false for a plain alias. */
    public boolean wrapper() {
        return wrapper;
    }

    /** The discriminator property name spelled as a string literal of the language, or null. */
    @Nullable
    public String discriminatorLiteral() {
        return discriminatorLiteral;
    }

    /** The variants that carry a discriminator value, in order: the value-to-type mapping of a union. */
    public List<Variant> discriminatorMapping() {
        List<Variant> out = new java.util.ArrayList<>();
        for (Variant v : variants) {
            if (v.discriminatorValue() != null) {
                out.add(v);
            }
        }
        return out;
    }

    /** True for an enum. */
    public boolean enumeration() {
        return kind == Kind.ENUM;
    }

    /** True for a union. */
    public boolean union() {
        return kind == Kind.UNION;
    }

    /** True for an object. */
    public boolean object() {
        return kind == Kind.OBJECT;
    }

    public ModelId id() {
        return id;
    }

    public Kind kind() {
        return kind;
    }

    public String typeName() {
        return typeName;
    }

    public String fileName() {
        return fileName;
    }

    /** The path of the file the model is written to, relative to the SDK root. */
    public String path() {
        return path;
    }

    /** The name of the syntactic form the descriptor declares for this kind. */
    public String form() {
        return form;
    }

    public String doc() {
        return doc;
    }

    /** The printed parent type, or null. */
    @Nullable
    public String parent() {
        return parent;
    }

    /** The discriminator property name on the wire, or null. */
    @Nullable
    public String discriminator() {
        return discriminator;
    }

    /** The printed type of additional properties, or null. */
    @Nullable
    public String additionalPropertiesType() {
        return additionalPropertiesType;
    }

    /** The printed default of an enum, or null. */
    @Nullable
    public String defaultText() {
        return defaultText;
    }

    public boolean equatable() {
        return equatable;
    }

    public boolean hashable() {
        return hashable;
    }

    /** The imports the file needs, in sorted order. */
    public Set<String> imports() {
        return imports;
    }

    public List<Field> fields() {
        return fields;
    }

    public List<Member> members() {
        return members;
    }

    public List<Variant> variants() {
        return variants;
    }
}
