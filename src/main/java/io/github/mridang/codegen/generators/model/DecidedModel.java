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


    /**
     * How a field is read from and written to the wire where that is not its type's own coding: a
     * value the language's type codes differently from the wire text (a duration, a calendar date, a
     * time of day) is converted through helper functions level by level through its lists and maps, an
     * integer is read as 32 bits and checked, a decimal is read from a string, an address is read as
     * its address type, and a list or map of UUIDs is written in lowercase.
     */
    public static final class WireCodec {
        /** A codec that changes nothing. */
        static final WireCodec NONE = new WireCodec(false, false, false, false, "", "", "", "", "", "", "",
                false, false, "", false, "", false);

        private final boolean hasTextCodec;
        private final boolean hasTextCodecItems;
        private final boolean textCodecOptional;
        private final boolean defaultIsNative;
        private final String textDecoder;
        private final String textEncoder;
        private final String textWireType;
        private final String textDecodeOuter;
        private final String textDecodeElem;
        private final String textEncodeOuter;
        private final String textEncodeElem;
        private final boolean isDecimalString;
        private final boolean isNarrowInt;
        private final String checkedNumber;
        private final boolean isIpAddress;
        private final String ipFormat;
        private final boolean isUuidCollection;

        WireCodec(boolean hasTextCodec, boolean hasTextCodecItems, boolean textCodecOptional,
                boolean defaultIsNative, String textDecoder, String textEncoder, String textWireType,
                String textDecodeOuter, String textDecodeElem, String textEncodeOuter, String textEncodeElem,
                boolean isDecimalString, boolean isNarrowInt, String checkedNumber, boolean isIpAddress,
                String ipFormat, boolean isUuidCollection) {
            this.hasTextCodec = hasTextCodec;
            this.hasTextCodecItems = hasTextCodecItems;
            this.textCodecOptional = textCodecOptional;
            this.defaultIsNative = defaultIsNative;
            this.textDecoder = textDecoder;
            this.textEncoder = textEncoder;
            this.textWireType = textWireType;
            this.textDecodeOuter = textDecodeOuter;
            this.textDecodeElem = textDecodeElem;
            this.textEncodeOuter = textEncodeOuter;
            this.textEncodeElem = textEncodeElem;
            this.isDecimalString = isDecimalString;
            this.isNarrowInt = isNarrowInt;
            this.checkedNumber = checkedNumber;
            this.isIpAddress = isIpAddress;
            this.ipFormat = ipFormat;
            this.isUuidCollection = isUuidCollection;
        }

        /** True for a scalar the language codes as text through helper functions. */
        public boolean hasTextCodec() {
            return hasTextCodec;
        }

        /** True for a list or map, not a set, whose leaves the language codes as text. */
        public boolean hasTextCodecItems() {
            return hasTextCodecItems;
        }

        /** True when the field may be absent or null, so it is read and written optionally. */
        public boolean textCodecOptional() {
            return textCodecOptional;
        }

        /** True when the field's default is already the language's own value, not wire text. */
        public boolean defaultIsNative() {
            return defaultIsNative;
        }

        public String textDecoder() {
            return textDecoder;
        }

        public String textEncoder() {
            return textEncoder;
        }

        /** The wire type of the field: each leaf is text, the lists and maps keep their shape. */
        public String textWireType() {
            return textWireType;
        }

        public String textDecodeOuter() {
            return textDecodeOuter;
        }

        public String textDecodeElem() {
            return textDecodeElem;
        }

        public String textEncodeOuter() {
            return textEncodeOuter;
        }

        public String textEncodeElem() {
            return textEncodeElem;
        }

        /** True for a decimal the wire carries as a string. */
        public boolean isDecimalString() {
            return isDecimalString;
        }

        /** True for an integer the language reads as 32 bits, and a decimal the wire carries as a number. */
        public boolean isNarrowInt() {
            return isNarrowInt;
        }

        /** The name of the check a narrow number takes. */
        public String checkedNumber() {
            return checkedNumber;
        }

        public boolean isIpAddress() {
            return isIpAddress;
        }

        /** {@code ipv4} or {@code ipv6} for an address field, or empty. */
        public String ipFormat() {
            return ipFormat;
        }

        /** True for a list or map of UUIDs. */
        public boolean isUuidCollection() {
            return isUuidCollection;
        }
    }

    /** One position of a tuple, for the code that hashes each element. */
    public static final class TupleSlot {
        private final int index;

        TupleSlot(int index) {
            this.index = index;
        }

        public int index() {
            return index;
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
        private final boolean writesNull;
        private final WireCodec codec;
        private final String wireLiteral;
        private final boolean secret;
        @Nullable
        private final Integer tupleArity;
        private final List<TupleSlot> tupleSlots;
        private final boolean tupleOptional;

        Field(String name, String wireName, String typeText, String valueTypeText, String marker,
                @Nullable String defaultText,
                boolean boxed, boolean readOnly, boolean writeOnly, String doc, Equality equality,
                List<String> annotationLines, boolean writesNull, WireCodec codec, String wireLiteral,
                boolean secret, @Nullable Integer tupleArity, boolean tupleOptional) {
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
            this.writesNull = writesNull;
            this.codec = codec;
            this.wireLiteral = wireLiteral;
            this.secret = secret;
            this.tupleArity = tupleArity;
            this.tupleOptional = tupleOptional;
            List<TupleSlot> slots = new java.util.ArrayList<>();
            for (int i = 0; tupleArity != null && i < tupleArity; i++) {
                slots.add(new TupleSlot(i));
            }
            this.tupleSlots = Collections.unmodifiableList(slots);
        }

        /** The number of elements when the field is a tuple the language codes by hand, or null. */
        @Nullable
        public Integer tupleArity() {
            return tupleArity;
        }

        /** True when a tuple field may be absent or null, so it is read and written optionally. */
        public boolean tupleOptional() {
            return tupleOptional;
        }

        /** One slot for each element of a tuple field; empty for any other field. */
        public List<TupleSlot> tupleSlots() {
            return tupleSlots;
        }

        /** True for a field whose value is a secret, to keep out of logs and string forms. */
        public boolean secret() {
            return secret;
        }

        /** The wire name as the body of a string literal of the language: its quotes and escapes applied. */
        public String wireLiteral() {
            return wireLiteral;
        }

        /** How the field is read from and written to the wire where its type's own coding is not it. */
        public WireCodec codec() {
            return codec;
        }

        /**
         * True when an unset nullable field is written as an explicit null: the field is required, or
         * it carries a default, so that omitting it would read back as the default instead of null.
         */
        public boolean writesNull() {
            return writesNull;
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

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText) {
            this.name = name;
            this.wireName = wireName;
            this.discriminatorValue = discriminatorValue;
            this.typeText = typeText;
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
    private final boolean anyOf;
    private final boolean tuple;

    DecidedModel(ModelId id, Kind kind, String typeName, String fileName, String path, String form,
            String doc, @Nullable String parent, @Nullable String discriminator,
            @Nullable String additionalPropertiesType, @Nullable String defaultText, boolean equatable,
            boolean hashable, Set<String> imports, List<Field> fields, List<Member> members,
            List<Variant> variants, @Nullable String rawType, boolean anyOf, boolean tuple) {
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
        this.anyOf = anyOf;
        this.tuple = tuple;
    }

    /** True when the model is a tuple: a fixed-length array whose positions are its fields. */
    public boolean isTuple() {
        return tuple;
    }

    /** True when a field of the model is a tuple the language codes by hand. */
    public boolean hasTupleProperty() {
        for (Field f : fields) {
            if (f.tupleArity() != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * The type text of an enum's wire values ({@code String}, {@code Integer}, {@code bool}), read
     * from the descriptor's enum raw vocabulary; null for an object or a union.
     */
    @Nullable
    public String rawType() {
        return rawType;
    }

    /** True when the enum's members are written with a raw type; false for an enum whose language has none (a boolean one). */
    public boolean hasRawType() {
        return rawType != null && !rawType.isEmpty();
    }

    /** True for an enum, so a template can branch on the kind without comparing names. */
    public boolean isEnum() {
        return kind == Kind.ENUM;
    }

    /** True for an object. */
    public boolean isObject() {
        return kind == Kind.OBJECT;
    }

    /** True for a union of exactly one matching variant ({@code oneOf}). */
    public boolean isOneOf() {
        return kind == Kind.UNION && !anyOf;
    }

    /** True for a union that keeps every matching variant ({@code anyOf}). */
    public boolean isAnyOf() {
        return kind == Kind.UNION && anyOf;
    }

    /** True when any field of the model is a secret. */
    public boolean hasSecretFields() {
        for (Field f : fields) {
            if (f.secret()) {
                return true;
            }
        }
        return false;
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
