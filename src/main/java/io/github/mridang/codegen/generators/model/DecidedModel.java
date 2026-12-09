package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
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
        private final String docTypeText;
        private final String paramDocTypeText;
        private final String docValueTypeText;
        @Nullable
        private final String byteKind;
        private final boolean int32;
        private final boolean date;
        private final boolean dateTimeItems;
        private final boolean password;
        private final boolean writesNull;
        private String ctorType = "";
        @Nullable
        private String ctorDefault;
        @Nullable
        private String copyMethod;
        private List<String> copyArguments = Collections.emptyList();

        Field(String name, String wireName, String typeText, String valueTypeText, String marker,
                @Nullable String defaultText,
                boolean boxed, boolean readOnly, boolean writeOnly, String doc, Equality equality,
                List<String> annotationLines, String docTypeText, String paramDocTypeText,
                String docValueTypeText, @Nullable String byteKind, boolean int32, boolean date,
                boolean dateTimeItems, boolean password, boolean writesNull) {
            this.writesNull = writesNull;
            this.password = password;
            this.byteKind = byteKind;
            this.int32 = int32;
            this.date = date;
            this.dateTimeItems = dateTimeItems;
            this.docValueTypeText = docValueTypeText;
            this.paramDocTypeText = paramDocTypeText;
            this.docTypeText = docTypeText;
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

        public String wireName() {
            return wireName;
        }

        /**
         * How the wire carries a byte string field: {@code scalar} for one, {@code list} or {@code map}
         * for a collection of them, or null when the field holds none.
         */
        @Nullable
        public String byteKind() {
            return byteKind;
        }

        /**
         * True when a null of the field is written as an explicit null: it is nullable and is either
         * required or has a schema default (D222).
         */
        public boolean writesNull() {
            return writesNull;
        }

        void constructor(String type, @Nullable String defaultText) {
            this.ctorType = type;
            this.ctorDefault = defaultText;
        }

        /** The type text of the constructor parameter of this field. */
        public String ctorType() {
            return ctorType;
        }

        /** The default of the constructor parameter, or null when it has none. */
        @Nullable
        public String ctorDefault() {
            return ctorDefault;
        }

        void copy(String method, List<String> arguments) {
            this.copyMethod = method;
            this.copyArguments = Collections.unmodifiableList(arguments);
        }

        /** The name of the method that copies the model with this field replaced, or null for none. */
        @Nullable
        public String copyMethod() {
            return copyMethod;
        }

        /** The arguments of that copy, in field order, the additional properties last. */
        public List<String> copyArguments() {
            return copyArguments;
        }

        /** True when the field is a password, which a printed model masks. */
        public boolean password() {
            return password;
        }

        /** True when the field is a 32-bit integer the wire may carry outside its range. */
        public boolean int32() {
            return int32;
        }

        /** True when the field is a calendar date, or a list of them. */
        public boolean date() {
            return date;
        }

        /** True when the field is a list of date-times. */
        public boolean dateTimeItems() {
            return dateTimeItems;
        }

        public String typeText() {
            return typeText;
        }

        /**
         * The type as documented: the printed type with the items of every collection written out and
         * null added when the field may be null; the printed type for a language that documents no more.
         */
        public String docTypeText() {
            return docTypeText;
        }

        /** The documented type without the presence wrapper: the items of every collection written out. */
        public String docValueTypeText() {
            return docValueTypeText;
        }

        /** The documented type of the parameter that takes this field: null is added unless a value is required. */
        public String paramDocTypeText() {
            return paramDocTypeText;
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
        private final String docTypeText;
        @Nullable
        private final String check;
        private final boolean accessor;
        private final boolean model;
        private final boolean bytes;
        private final boolean byteList;
        private final boolean list;

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText) {
            this(name, wireName, discriminatorValue, typeText, typeText, null, false, false, false, false, false);
        }

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText,
                String docTypeText, @Nullable String check, boolean accessor, boolean model, boolean bytes,
                boolean byteList, boolean list) {
            this.name = name;
            this.wireName = wireName;
            this.discriminatorValue = discriminatorValue;
            this.typeText = typeText;
            this.docTypeText = docTypeText;
            this.check = check;
            this.accessor = accessor;
            this.model = model;
            this.bytes = bytes;
            this.byteList = byteList;
            this.list = list;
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

        /** The type as documented and as a decoder names it: the items of every collection written out. */
        public String docTypeText() {
            return docTypeText;
        }

        /** The test that a held value is this variant, or null when the language gives it no accessor. */
        @Nullable
        public String check() {
            return check;
        }

        /** True when the union gets a typed factory and accessors for this variant. */
        public boolean accessor() {
            return accessor;
        }

        /** True when the variant names a model. */
        public boolean model() {
            return model;
        }

        /** True when the variant is a byte string, which the wire carries as base64. */
        public boolean bytes() {
            return bytes;
        }

        /** True when the variant is a list of byte strings. */
        public boolean byteList() {
            return byteList;
        }

        /** True when the variant is a list of any items. */
        public boolean array() {
            return list || byteList;
        }

        /** True when the variant is no byte string and no list. */
        public boolean plain() {
            return !bytes && !byteList && !list;
        }

        /** True when the variant is a list that is not a list of byte strings. */
        public boolean list() {
            return list;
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
    private final boolean anyOf;

    DecidedModel(ModelId id, Kind kind, String typeName, String fileName, String path, String form,
            String doc, @Nullable String parent, @Nullable String discriminator,
            @Nullable String additionalPropertiesType, @Nullable String defaultText, boolean equatable,
            boolean hashable, Set<String> imports, List<Field> fields, List<Member> members,
            List<Variant> variants, @Nullable String rawType, boolean anyOf) {
        this.anyOf = anyOf;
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

    /** True when a field holds byte strings. */
    public boolean hasByteFields() {
        for (Field f : fields) {
            if (f.byteKind() != null) {
                return true;
            }
        }
        return false;
    }

    /** True when a null of some field is written as an explicit null. */
    public boolean hasWritesNullFields() {
        for (Field f : fields) {
            if (f.writesNull()) {
                return true;
            }
        }
        return false;
    }

    /** True when a field is a password. */
    public boolean hasPasswordFields() {
        for (Field f : fields) {
            if (f.password()) {
                return true;
            }
        }
        return false;
    }

    /** True when a field is a 32-bit integer. */
    public boolean hasInt32Fields() {
        for (Field f : fields) {
            if (f.int32()) {
                return true;
            }
        }
        return false;
    }

    /** True when a field is a calendar date or a list of them. */
    public boolean hasDateFields() {
        for (Field f : fields) {
            if (f.date()) {
                return true;
            }
        }
        return false;
    }

    /** True when a field is a list of date-times. */
    public boolean hasDateTimeItemFields() {
        for (Field f : fields) {
            if (f.dateTimeItems()) {
                return true;
            }
        }
        return false;
    }

    /** True when the model is a union whose variants are listed under oneOf. */
    public boolean oneOf() {
        return kind == Kind.UNION && !anyOf;
    }

    /** True when the model is a union whose variants are listed under anyOf. */
    public boolean anyOf() {
        return kind == Kind.UNION && anyOf;
    }

    /** The variants that name a model and carry a discriminator value: the entries of its mapping. */
    public List<Variant> mappedVariants() {
        List<Variant> out = new ArrayList<>();
        for (Variant v : variants) {
            if (v.model() && v.discriminatorValue() != null) {
                out.add(v);
            }
        }
        return out;
    }

    /** True when the discriminator maps at least one variant to a model. */
    public boolean hasMappedVariants() {
        return !mappedVariants().isEmpty();
    }

    /** True when a variant is a byte string or a list of them. */
    public boolean hasByteVariants() {
        for (Variant v : variants) {
            if (v.bytes() || v.byteList()) {
                return true;
            }
        }
        return false;
    }
}
