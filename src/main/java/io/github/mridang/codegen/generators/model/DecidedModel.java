package io.github.mridang.codegen.generators.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;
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
        private final String equalsText;
        private final String hashText;

        Equality(Mode mode, String deepEquals, String deepHash, String deepHashIt) {
            this(mode, deepEquals, deepHash, deepHashIt, "", "");
        }

        Equality(Mode mode, String deepEquals, String deepHash, String deepHashIt, String equalsText,
                String hashText) {
            this.mode = mode;
            this.deepEquals = deepEquals;
            this.deepHash = deepHash;
            this.deepHashIt = deepHashIt;
            this.equalsText = equalsText;
            this.hashText = hashText;
        }

        /** The same decision with the whole comparison and hash written as expressions. */
        Equality written(String equalsText, String hashText) {
            return new Equality(mode, deepEquals, deepHash, deepHashIt, equalsText, hashText);
        }

        /** The comparison of the field with the other instance's, for a language that writes one expression. */
        public String equalsText() {
            return equalsText;
        }

        /** The hash of the field, for a language that writes one expression. */
        public String hashText() {
            return hashText;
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

    /**
     * The decisions a field carries beyond its name, type and default: how its presence is marked,
     * whether it writes an explicit null, which annotations it takes and how a collection is copied.
     */
    public static final class Marks {
        static final Marks NONE = new Marks("", false, false, false, false, null, null,
                Collections.<String, String>emptyMap());

        private final String bareType;
        private final boolean required;
        private final boolean nullable;
        private final boolean writesNull;
        private final boolean container;
        @Nullable
        private final String copyKind;
        @Nullable
        private final String copyImpl;
        private final Map<String, String> annotations;

        Marks(String bareType, boolean required, boolean nullable, boolean writesNull, boolean container,
                @Nullable String copyKind, @Nullable String copyImpl, Map<String, String> annotations) {
            this.bareType = bareType;
            this.required = required;
            this.nullable = nullable;
            this.writesNull = writesNull;
            this.container = container;
            this.copyKind = copyKind;
            this.copyImpl = copyImpl;
            this.annotations = Collections.unmodifiableMap(annotations);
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

        Field(String name, String wireName, String typeText, String valueTypeText, String marker,
                @Nullable String defaultText,
                boolean boxed, boolean readOnly, boolean writeOnly, String doc, Equality equality,
                List<String> annotationLines) {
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

        private Marks marks = Marks.NONE;

        /** Sets the marks the renderer decided; called once, before the view is published. */
        Field marked(Marks decided) {
            this.marks = decided;
            return this;
        }

        public String name() {
            return name;
        }

        public String wireName() {
            return wireName;
        }

        public String typeText() {
            return typeText;
        }

        /** The printed type without the presence cell: the type of the stored value. */
        public String bareType() {
            return marks.bareType;
        }

        /** True when the key must be present (the presence is required, nullable or not). */
        public boolean required() {
            return marks.required;
        }

        /** True when the value may be null. */
        public boolean nullable() {
            return marks.nullable;
        }

        /** True when a null of this field is written as an explicit JSON null (D222). */
        public boolean writesNull() {
            return marks.writesNull;
        }

        /** True when the field's type is a list, a set or a map. */
        public boolean container() {
            return marks.container;
        }

        /** The name of the collection kind a copy of the field is made with, or null for a non-collection. */
        @Nullable
        public String copyKind() {
            return marks.copyKind;
        }

        /** The mutable class the copy of a collection is made with, or null for a non-collection. */
        @Nullable
        public String copyImpl() {
            return marks.copyImpl;
        }

        /** The annotation lines of the field by role: {@code wireName}, {@code nullable}, {@code writesNull}. */
        public Map<String, String> annotations() {
            return marks.annotations;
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
        private final boolean testable;
        private final boolean anyType;

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText) {
            this(name, wireName, discriminatorValue, typeText, false, false);
        }

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText,
                boolean testable, boolean anyType) {
            this.name = name;
            this.wireName = wireName;
            this.discriminatorValue = discriminatorValue;
            this.typeText = typeText;
            this.testable = testable;
            this.anyType = anyType;
        }

        /** True when a value can be tested for this variant by its type (a bare named type). */
        public boolean testable() {
            return testable;
        }

        /** True when the variant's type is the any type, which every non-null value is. */
        public boolean anyType() {
            return anyType;
        }

        public String name() {
            return name;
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
    private List<DecidedModel> nestedEnums = Collections.emptyList();
    private boolean rawPrimitive;
    @Nullable
    private String declaringField;

    DecidedModel(ModelId id, Kind kind, String typeName, String fileName, String path, String form,
            String doc, @Nullable String parent, @Nullable String discriminator,
            @Nullable String additionalPropertiesType, @Nullable String defaultText, boolean equatable,
            boolean hashable, Set<String> imports, List<Field> fields, List<Member> members,
            List<Variant> variants, @Nullable String rawType) {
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

    /** Sets the inline enums the language declares inside this model; called once, before publishing. */
    DecidedModel nesting(List<DecidedModel> enums, boolean rawIsPrimitive) {
        this.nestedEnums = Collections.unmodifiableList(enums);
        this.rawPrimitive = rawIsPrimitive;
        return this;
    }

    /**
     * Adds inline enums of another model to those this model declares: a model that merges the
     * properties of its composed variants prints the types of the variant's fields, so it declares the
     * enums they name. An enum whose name this model already declares is not added twice.
     */
    public void adoptNested(List<DecidedModel> enums) {
        List<DecidedModel> merged = new java.util.ArrayList<>(nestedEnums);
        for (DecidedModel candidate : enums) {
            boolean named = false;
            for (DecidedModel held : merged) {
                named |= held.typeName().equals(candidate.typeName());
            }
            if (!named) {
                merged.add(candidate);
            }
        }
        this.nestedEnums = Collections.unmodifiableList(merged);
    }

    /** Records the field of the owning model that declares this nested enum. */
    DecidedModel declaredBy(String fieldName) {
        this.declaringField = fieldName;
        return this;
    }

    /** The name of the field that declares this nested enum, or null when the enum is not nested. */
    @Nullable
    public String declaringField() {
        return declaringField;
    }

    /** The inline enums declared inside this model, in field order; empty when the language declares none. */
    public List<DecidedModel> nestedEnums() {
        return nestedEnums;
    }

    /**
     * True when the wire value of an enum has a primitive type, so a lookup compares it with
     * {@code ==} where an object is compared with {@code equals}.
     */
    public boolean rawPrimitive() {
        return rawPrimitive;
    }

    /**
     * The type text of an enum's wire values ({@code String}, {@code Integer}, {@code bool}), read
     * from the descriptor's enum raw vocabulary; null for an object or a union.
     */
    @Nullable
    public String rawType() {
        return rawType;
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
