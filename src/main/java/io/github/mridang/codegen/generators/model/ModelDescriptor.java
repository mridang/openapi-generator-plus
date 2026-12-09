package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The declaration of how one language's models look: immutable data only, with no code path and no
 * reference to a language class. A language builds one of these and hands it to the shared model
 * generator. The builder checks completeness (invariant I14) so an incomplete descriptor fails
 * before any model is generated.
 */
public final class ModelDescriptor {

    /** The identifier kinds that have their own casing. */
    public enum CasingKind {
        TYPE,
        FIELD,
        ENUM_MEMBER,
        FILE
    }

    /** How a reserved word is escaped. */
    public enum EscapeRule {
        SUFFIX,
        PREFIX,
        BACKTICK
    }

    /** Whether a recursive edge needs an indirection. */
    public enum Boxing {
        NONE,
        INDIRECTION
    }

    /** What a presence cell does when the boxed type is already an indirection. */
    public enum IfIndirect {
        WRAP,
        SKIP
    }

    /** How a language can provide equality. */
    public enum Equality {
        EQUALS_METHOD,
        DERIVE,
        NONE
    }

    /** How a language can provide hashing. */
    public enum Hashing {
        HASH_METHOD,
        DERIVE,
        NONE
    }

    /** The syntactic form of an object. */
    public enum ObjectForm {
        CLASS,
        DATA_CLASS,
        STRUCT,
        INTERFACE_AND_DATA
    }

    /** The syntactic form of an enum. */
    public enum EnumForm {
        NATIVE_ENUM,
        CLASS_CONSTANTS,
        UNION_OF_LITERALS,
        INT_CONSTANTS
    }

    /** The syntactic form of a union. */
    public enum UnionForm {
        SEALED_INTERFACE,
        ENUM_WITH_PAYLOAD,
        UNION_TYPE,
        TAGGED_DISPATCH
    }

    /**
     * The composite default values a language can write, each a pattern: {@code {0}} and
     * {@code {1}} are its parts, named on each constant. A form the descriptor does not declare is a
     * default the language does not write.
     */
    public enum DefaultForm {
        /** A member of an enum: {@code {0}} the enum's type, {@code {1}} the member's name. */
        ENUM_MEMBER,
        /** A union built from a branch: {@code {0}} the union's type, {@code {1}} the branch literal. */
        UNION,
        /** A date: {@code {0}} the date as a string literal. */
        DATE,
        /** A date-time: {@code {0}} the date-time, in {@code dateTimeWire}, as a string literal. */
        DATE_TIME,
        /** A model built from some fields: {@code {0}} its type, {@code {1}} the joined fields. */
        MODEL,
        /** A model built with no fields: {@code {0}} its type. */
        MODEL_EMPTY,
        /** One field of a model default: {@code {0}} its name, {@code {1}} its literal. */
        MODEL_FIELD,
        /** An array: {@code {0}} the joined elements. */
        LIST,
        /** A {@code uniqueItems} array: {@code {0}} the joined elements. */
        SET,
        /** A map: {@code {0}} the joined entries. */
        MAP,
        /** One entry of a map: {@code {0}} its key literal, {@code {1}} its value literal. */
        MAP_ENTRY,
        /** A decimal element of a container: {@code {0}} its exact text. */
        DECIMAL_ELEMENT
    }

    /** How the text of a string literal is escaped. */
    public enum StringEscape {
        /** A backslash and the quote are escaped. */
        BACKSLASH,
        /** As {@code BACKSLASH}, plus line terminators and tabs (ECMAScript, a literal on one line). */
        ECMASCRIPT
    }

    /** One presence cell: the type pattern, an optional marker printed after the name, and the rule. */
    public static final class FieldCell {
        private final String type;
        private final String marker;
        private final IfIndirect ifIndirect;

        public FieldCell(String type, String marker, IfIndirect ifIndirect) {
            this.type = Objects.requireNonNull(type, "type");
            this.marker = marker == null ? "" : marker;
            this.ifIndirect = Objects.requireNonNull(ifIndirect, "ifIndirect");
        }

        public String type() {
            return type;
        }

        public String marker() {
            return marker;
        }

        public IfIndirect ifIndirect() {
            return ifIndirect;
        }
    }

    private final String language;
    private final Map<CasingKind, NamingConvention> casing;
    private final Set<String> reserved;
    private final EscapeRule escape;
    private final String escapeText;
    private final String digitPrefix;
    private final int maxLength;
    private final boolean caseSensitiveFiles;
    private final Map<String, String> shadowedBuiltins;
    private final Map<TypeNode.ScalarKind, String> scalars;
    @Nullable
    private final String unformattedInteger;
    private final String listPattern;
    private final String setPattern;
    private final String mapPattern;
    private final Map<String, String> formats;
    private final Set<String> reservedMembers;
    private final boolean discriminatorOnVariant;
    private final boolean defaultedDiscriminatorOptional;
    private final boolean typesInlineEnumArrays;
    private final String freeFormObject;
    private final boolean escapesReservedFields;
    private final Boxing boxing;
    @Nullable
    private final String boxingPattern;
    private final Map<Presence, FieldCell> fieldCells;
    private final Map<Presence, String> ifNilableContainer;
    private final Map<Literal.Kind, String> literals;
    private final Map<DefaultForm, String> defaults;
    private final String dateTimeWire;
    private final StringEscape stringEscape;
    private final String dir;
    private final String file;
    private final Map<String, String> importFor;
    private final Equality equality;
    private final Hashing hashing;
    private final ObjectForm objectForm;
    private final EnumForm enumForm;
    private final UnionForm unionForm;

    private ModelDescriptor(Builder b) {
        this.language = b.language;
        this.casing = Collections.unmodifiableMap(new EnumMap<>(b.casing));
        this.reserved = Collections.unmodifiableSet(new HashSet<>(b.reserved));
        this.escape = b.escape;
        this.escapeText = b.escapeText;
        this.digitPrefix = b.digitPrefix;
        this.maxLength = b.maxLength;
        this.caseSensitiveFiles = b.caseSensitiveFiles;
        this.shadowedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.shadowedBuiltins));
        this.scalars = Collections.unmodifiableMap(new EnumMap<>(b.scalars));
        this.unformattedInteger = b.unformattedInteger;
        this.listPattern = b.listPattern;
        this.setPattern = b.setPattern == null ? b.listPattern : b.setPattern;
        this.mapPattern = b.mapPattern;
        this.formats = Collections.unmodifiableMap(new HashMap<>(b.formats));
        this.reservedMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedMembers));
        this.discriminatorOnVariant = b.discriminatorOnVariant;
        this.defaultedDiscriminatorOptional = b.defaultedDiscriminatorOptional;
        this.typesInlineEnumArrays = b.typesInlineEnumArrays;
        this.freeFormObject = b.freeFormObject != null ? b.freeFormObject
                : b.mapPattern.replace("{0}", b.scalars.get(TypeNode.ScalarKind.ANY));
        this.escapesReservedFields = b.escapesReservedFields;
        this.boxing = b.boxing;
        this.boxingPattern = b.boxingPattern;
        this.fieldCells = Collections.unmodifiableMap(new EnumMap<>(b.fieldCells));
        this.ifNilableContainer = Collections.unmodifiableMap(new EnumMap<>(b.ifNilableContainer));
        this.literals = Collections.unmodifiableMap(new EnumMap<>(b.literals));
        this.defaults = Collections.unmodifiableMap(new EnumMap<>(b.defaults));
        this.dateTimeWire = b.dateTimeWire;
        this.stringEscape = b.stringEscape;
        this.dir = b.dir;
        this.file = b.file;
        this.importFor = Collections.unmodifiableMap(new HashMap<>(b.importFor));
        this.equality = b.equality;
        this.hashing = b.hashing;
        this.objectForm = b.objectForm;
        this.enumForm = b.enumForm;
        this.unionForm = b.unionForm;
    }

    public String language() {
        return language;
    }

    public NamingConvention casing(CasingKind kind) {
        return Objects.requireNonNull(casing.get(kind), "no casing for " + kind);
    }

    public Set<String> reserved() {
        return reserved;
    }

    public EscapeRule escape() {
        return escape;
    }

    public String escapeText() {
        return escapeText;
    }

    public String digitPrefix() {
        return digitPrefix;
    }

    public int maxLength() {
        return maxLength;
    }

    public boolean caseSensitiveFiles() {
        return caseSensitiveFiles;
    }

    /** Built-in names that a model may not take unqualified, mapped to their qualified spelling. */
    public Map<String, String> shadowedBuiltins() {
        return shadowedBuiltins;
    }

    public String scalarText(TypeNode.ScalarKind kind) {
        return Objects.requireNonNull(scalars.get(kind), "no text for " + kind);
    }

    /** The text of an unformatted integer, or null when the language does not split it (#270). */
    @Nullable
    public String unformattedInteger() {
        return unformattedInteger;
    }

    public String listPattern() {
        return listPattern;
    }

    /** The pattern of a {@code uniqueItems} list; the list pattern when the language has no set. */
    public String setPattern() {
        return setPattern;
    }

    public String mapPattern() {
        return mapPattern;
    }

    /**
     * The type text of a string format the scalar kinds do not name (for example {@code email} or
     * {@code duration}), keyed by the OpenAPI format; a format absent here is its kind's text.
     */
    public Map<String, String> formats() {
        return formats;
    }

    /**
     * The member names every generated model already declares (its methods, and the names its
     * runtime base reserves), which a field may not take: such a field takes a suffix.
     */
    public Set<String> reservedMembers() {
        return reservedMembers;
    }

    /** True when each variant of a discriminated union sets the discriminator field to its own value. */
    public boolean discriminatorOnVariant() {
        return discriminatorOnVariant;
    }

    /**
     * True when a discriminator that a variant sets by default is not checked as a required field
     * (the field's initialiser already sets it).
     */
    public boolean defaultedDiscriminatorOptional() {
        return defaultedDiscriminatorOptional;
    }

    /**
     * True when an array of an inline enum is typed as a list of that enum, named after the model
     * that holds it (owner type name, then the enum name), so an element default can name a member.
     */
    public boolean typesInlineEnumArrays() {
        return typesInlineEnumArrays;
    }

    /**
     * The type text of an object schema with no properties and no typed additional properties; a
     * map of the any scalar unless the language declares its own text.
     */
    public String freeFormObject() {
        return freeFormObject;
    }

    /** False when a field may take a reserved word as its name unescaped (a TypeScript class member). */
    public boolean escapesReservedFields() {
        return escapesReservedFields;
    }

    public Boxing boxing() {
        return boxing;
    }

    @Nullable
    public String boxingPattern() {
        return boxingPattern;
    }

    public FieldCell fieldCell(Presence presence) {
        return Objects.requireNonNull(fieldCells.get(presence), "no field cell for " + presence);
    }

    /** True when a list or map may be nil without a pointer (a Go slice or map). */
    public boolean nilableContainers() {
        return !ifNilableContainer.isEmpty();
    }

    /** The container pattern of a presence; only defined when {@link #nilableContainers()} is true. */
    public String ifNilableContainer(Presence presence) {
        return Objects.requireNonNull(ifNilableContainer.get(presence),
                "containers are not nilable for " + presence);
    }

    /** The pattern of a literal kind, or null when the language declares none. */
    @Nullable
    public String literal(Literal.Kind kind) {
        return literals.get(kind);
    }

    /** The pattern of a composite default form, or null when the language writes no such default. */
    @Nullable
    public String defaultPattern(DefaultForm form) {
        return defaults.get(form);
    }

    /**
     * The {@link java.time.format.DateTimeFormatter} pattern a date-time default is written in, or
     * the empty string for the ISO-8601 text of {@link java.time.OffsetDateTime#toString()}.
     */
    public String dateTimeWire() {
        return dateTimeWire;
    }

    /** How the text of a string literal is escaped. */
    public StringEscape stringEscape() {
        return stringEscape;
    }

    /** The directory pattern of a model file. */
    public String dir() {
        return dir;
    }

    /** The file name pattern; {@code {Name}} is replaced by the file name of the model. */
    public String file() {
        return file;
    }

    /** Maps an identifier printed in a type to the import that provides it. */
    public Map<String, String> importFor() {
        return importFor;
    }

    public Equality equality() {
        return equality;
    }

    public Hashing hashing() {
        return hashing;
    }

    public ObjectForm objectForm() {
        return objectForm;
    }

    public EnumForm enumForm() {
        return enumForm;
    }

    public UnionForm unionForm() {
        return unionForm;
    }

    /** Returns a builder for a descriptor of {@code language}. */
    public static Builder builder(String language) {
        return new Builder(language);
    }

    /** Collects the parts of a descriptor and checks them in {@link #build()}. */
    public static final class Builder {
        private final String language;
        private final Map<CasingKind, NamingConvention> casing = new EnumMap<>(CasingKind.class);
        private final Set<String> reserved = new HashSet<>();
        private EscapeRule escape = EscapeRule.SUFFIX;
        private String escapeText = "_";
        private String digitPrefix = "_";
        private int maxLength = 255;
        private boolean caseSensitiveFiles = true;
        private final Map<String, String> shadowedBuiltins = new HashMap<>();
        private final Map<TypeNode.ScalarKind, String> scalars = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String unformattedInteger;
        private String listPattern = "";
        @Nullable
        private String setPattern;
        private String mapPattern = "";
        private final Map<String, String> formats = new HashMap<>();
        private final Set<String> reservedMembers = new HashSet<>();
        private boolean discriminatorOnVariant;
        private boolean defaultedDiscriminatorOptional;
        private boolean typesInlineEnumArrays;
        @Nullable
        private String freeFormObject;
        private boolean escapesReservedFields = true;
        private Boxing boxing = Boxing.NONE;
        @Nullable
        private String boxingPattern;
        private final Map<Presence, FieldCell> fieldCells = new EnumMap<>(Presence.class);
        private final Map<Presence, String> ifNilableContainer = new EnumMap<>(Presence.class);
        private final Map<Literal.Kind, String> literals = new EnumMap<>(Literal.Kind.class);
        private final Map<DefaultForm, String> defaults = new EnumMap<>(DefaultForm.class);
        private String dateTimeWire = "";
        private StringEscape stringEscape = StringEscape.BACKSLASH;
        private String dir = "";
        private String file = "{Name}";
        private final Map<String, String> importFor = new HashMap<>();
        private Equality equality = Equality.NONE;
        private Hashing hashing = Hashing.NONE;
        private ObjectForm objectForm = ObjectForm.CLASS;
        private EnumForm enumForm = EnumForm.NATIVE_ENUM;
        private UnionForm unionForm = UnionForm.SEALED_INTERFACE;

        private Builder(String language) {
            this.language = language;
        }

        public Builder casing(CasingKind kind, NamingConvention convention) {
            casing.put(kind, convention);
            return this;
        }

        public Builder reserved(Set<String> words) {
            reserved.addAll(words);
            return this;
        }

        public Builder escape(EscapeRule rule, String text) {
            this.escape = rule;
            this.escapeText = text;
            return this;
        }

        public Builder digitPrefix(String prefix) {
            this.digitPrefix = prefix;
            return this;
        }

        public Builder maxLength(int length) {
            this.maxLength = length;
            return this;
        }

        public Builder caseSensitiveFiles(boolean sensitive) {
            this.caseSensitiveFiles = sensitive;
            return this;
        }

        public Builder shadowedBuiltin(String name, String qualified) {
            shadowedBuiltins.put(name, qualified);
            return this;
        }

        public Builder scalar(TypeNode.ScalarKind kind, String text) {
            scalars.put(kind, text);
            return this;
        }

        public Builder unformattedInteger(String text) {
            this.unformattedInteger = text;
            return this;
        }

        public Builder list(String pattern) {
            this.listPattern = pattern;
            return this;
        }

        public Builder map(String pattern) {
            this.mapPattern = pattern;
            return this;
        }

        /** Declares the pattern of a {@code uniqueItems} list; without it a set prints as a list. */
        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        /** Declares the type text of one OpenAPI string format the scalar kinds do not name. */
        public Builder format(String format, String text) {
            formats.put(format, text);
            return this;
        }

        /** Declares member names every model already declares, which a field may not take. */
        public Builder reservedMembers(Set<String> names) {
            reservedMembers.addAll(names);
            return this;
        }

        /**
         * Declares how a discriminator is set: on each variant by default, and whether that default
         * takes it off the required fields.
         */
        public Builder discriminator(boolean onVariant, boolean defaultedOptional) {
            this.discriminatorOnVariant = onVariant;
            this.defaultedDiscriminatorOptional = defaultedOptional;
            return this;
        }

        /** Declares that an array of an inline enum is a list of that enum, named after its owner. */
        public Builder typesInlineEnumArrays(boolean types) {
            this.typesInlineEnumArrays = types;
            return this;
        }

        /** Declares the type text of a free-form object; without it the object is a map of any. */
        public Builder freeFormObject(String text) {
            this.freeFormObject = text;
            return this;
        }

        /** Declares whether a field name that is a reserved word is escaped (true by default). */
        public Builder escapesReservedFields(boolean escapes) {
            this.escapesReservedFields = escapes;
            return this;
        }

        public Builder boxing(Boxing rule, String pattern) {
            this.boxing = rule;
            this.boxingPattern = pattern;
            return this;
        }

        public Builder fieldCell(Presence presence, FieldCell cell) {
            fieldCells.put(presence, cell);
            return this;
        }

        /** Declares the container pattern of a presence; every presence must have one when enabled. */
        public Builder ifNilableContainer(Presence presence, String pattern) {
            ifNilableContainer.put(presence, pattern);
            return this;
        }

        public Builder literal(Literal.Kind kind, String pattern) {
            literals.put(kind, pattern);
            return this;
        }

        /** Declares the pattern of one composite default form. */
        public Builder defaultPattern(DefaultForm form, String pattern) {
            defaults.put(form, pattern);
            return this;
        }

        /** Declares the formatter pattern of a date-time default. */
        public Builder dateTimeWire(String pattern) {
            this.dateTimeWire = pattern;
            return this;
        }

        /** Declares how the text of a string literal is escaped. */
        public Builder stringEscape(StringEscape escape) {
            this.stringEscape = escape;
            return this;
        }

        public Builder layout(String dir, String file) {
            this.dir = dir;
            this.file = file;
            return this;
        }

        public Builder importFor(String identifier, String importName) {
            importFor.put(identifier, importName);
            return this;
        }

        public Builder capabilities(Equality equality, Hashing hashing) {
            this.equality = equality;
            this.hashing = hashing;
            return this;
        }

        public Builder forms(ObjectForm object, EnumForm enumeration, UnionForm union) {
            this.objectForm = object;
            this.enumForm = enumeration;
            this.unionForm = union;
            return this;
        }

        /** Checks completeness (I14) and returns the descriptor. */
        public ModelDescriptor build() {
            requireText(language, "language");
            for (CasingKind kind : CasingKind.values()) {
                if (!casing.containsKey(kind)) {
                    throw new IllegalStateException(language + ": no casing for " + kind);
                }
            }
            if (maxLength < 16) {
                throw new IllegalStateException(language + ": maxLength must be at least 16");
            }
            requireText(digitPrefix, "digitPrefix");
            requireText(escapeText, "escapeText");
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                requireText(scalars.get(kind), "scalar " + kind);
            }
            requireHole(listPattern, "list");
            requireHole(mapPattern, "map");
            if (setPattern != null) {
                requireHole(setPattern, "set");
            }
            for (Map.Entry<String, String> e : formats.entrySet()) {
                requireText(e.getValue(), "format " + e.getKey());
            }
            if (freeFormObject != null) {
                requireText(freeFormObject, "freeFormObject");
            }
            if (boxing == Boxing.INDIRECTION) {
                requireHole(boxingPattern, "boxing");
            }
            for (Presence presence : Presence.values()) {
                FieldCell cell = fieldCells.get(presence);
                if (cell == null) {
                    throw new IllegalStateException(language + ": no field cell for " + presence);
                }
                requireHole(cell.type(), "field cell " + presence);
            }
            if (!ifNilableContainer.isEmpty()) {
                for (Presence presence : Presence.values()) {
                    requireHole(ifNilableContainer.get(presence), "nilable container " + presence);
                }
            }
            for (Map.Entry<Literal.Kind, String> e : literals.entrySet()) {
                requireHole(e.getValue(), "literal " + e.getKey());
            }
            for (Map.Entry<DefaultForm, String> e : defaults.entrySet()) {
                requireHole(e.getValue(), "default " + e.getKey());
            }
            if (!file.contains("{Name}")) {
                throw new IllegalStateException(language + ": file pattern must contain {Name}");
            }
            return new ModelDescriptor(this);
        }

        private void requireText(@Nullable String value, String what) {
            if (value == null || value.isEmpty()) {
                throw new IllegalStateException(language + ": " + what + " is missing");
            }
        }

        private void requireHole(@Nullable String pattern, String what) {
            if (pattern == null || !pattern.contains("{0}")) {
                throw new IllegalStateException(language + ": " + what + " pattern must contain {0}");
            }
        }
    }
}
