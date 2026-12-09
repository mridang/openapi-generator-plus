package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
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

    /**
     * How a name written in capitals only ({@code MAX_RETRIES}) is cased as a field: the kind's
     * casing applied as usual, kept as it is, or lowercased before the casing.
     */
    public enum AllCapsRule {
        APPLY_CASING,
        PRESERVE,
        LOWERCASE_FIRST
    }

    /**
     * The defaults whose spelling is a pattern. {@code ENUM_MEMBER} has {@code {type}} and
     * {@code {member}}; {@code MODEL_ARGUMENT} has {@code {name}} and {@code {0}};
     * {@code MAP_ENTRY} has {@code {key}} and {@code {0}}; {@code MODEL} has {@code {type}} and
     * {@code {0}}, the joined arguments; the others have {@code {0}}, the value or the joined
     * entries.
     */
    public enum DefaultForm {
        ENUM_MEMBER,
        DATE,
        DATE_TIME,
        MODEL,
        MODEL_ARGUMENT,
        MAP,
        MAP_ENTRY,
        /**
         * An optional field of a model default written after the {@code MODEL} pattern instead of
         * inside it (a Rust {@code .with_name(value)} call), {@code {name}} the field name without
         * the prefix escape. Without it every field is a {@code MODEL_ARGUMENT}.
         */
        MODEL_OPTIONAL_ARGUMENT,
        /** A list default, {@code {0}} the joined elements. */
        LIST,
        /** A {@code uniqueItems} array default, {@code {0}} the joined elements. */
        SET,
        /**
         * A union default that holds its matched branch, {@code {type}} the union,
         * {@code {branch}} the branch's type name in lower case, {@code {0}} the branch's literal.
         * A branch whose type is not a plain name has no default.
         */
        UNION
    }

    /**
     * How a schema that other schemas extend through {@code allOf} with a discriminator is
     * written. {@code UNION_OF_SUBTYPES} writes the base as a discriminated union of its mapped
     * subtypes, for a language whose structs cannot be extended (Rust); the others keep the base
     * as a type of its own.
     */
    public enum ParentForm {
        EXTENDS,
        SEALED_SUBTYPE,
        COMPOSITION,
        UNION_OF_SUBTYPES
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
    private final Set<CasingKind> unescaped;
    private final AllCapsRule allCapsFields;
    @Nullable
    private final String escapeFallback;
    private final Set<String> escapeFallbackWords;
    private final boolean casesNumericMembers;
    private final boolean qualifiesInlineEnums;
    private final boolean demotesDiscriminator;
    private final boolean discriminatorAsWireLiteral;
    private final boolean boxesUnionCycles;
    private final Set<String> hashableTypes;
    private final ParentForm parentForm;
    @Nullable
    private final TypeNode.ScalarKind enumIntegerRaw;
    @Nullable
    private final String uniqueItemsPattern;
    private final String digitPrefix;
    private final int maxLength;
    private final boolean caseSensitiveFiles;
    private final Map<String, String> shadowedBuiltins;
    private final Set<String> primitives;
    private final Map<TypeNode.ScalarKind, String> scalars;
    @Nullable
    private final String unformattedInteger;
    private final String listPattern;
    private final String mapPattern;
    @Nullable
    private final String setPattern;
    private final Map<String, String> extraTypes;
    private final Map<String, String> instantiations;
    private final Boxing boxing;
    @Nullable
    private final String boxingPattern;
    private final Map<Presence, FieldCell> fieldCells;
    private final Map<Presence, String> ifNilableContainer;
    private final Map<Literal.Kind, String> literals;
    private final Map<DefaultForm, String> defaultPatterns;
    private final boolean inlineEnumDefaults;
    private final boolean discriminatorDefaultOnChildren;
    private final boolean enumDefaultIsMember;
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
        this.unescaped = Collections.unmodifiableSet(EnumSet.copyOf(b.unescaped));
        this.allCapsFields = b.allCapsFields;
        this.escapeFallback = b.escapeFallback;
        this.escapeFallbackWords = Collections.unmodifiableSet(new HashSet<>(b.escapeFallbackWords));
        this.casesNumericMembers = b.casesNumericMembers;
        this.qualifiesInlineEnums = b.qualifiesInlineEnums;
        this.demotesDiscriminator = b.demotesDiscriminator;
        this.discriminatorAsWireLiteral = b.discriminatorAsWireLiteral;
        this.boxesUnionCycles = b.boxesUnionCycles;
        this.hashableTypes = Collections.unmodifiableSet(new HashSet<>(b.hashableTypes));
        this.parentForm = b.parentForm;
        this.enumIntegerRaw = b.enumIntegerRaw;
        this.uniqueItemsPattern = b.uniqueItemsPattern;
        this.digitPrefix = b.digitPrefix;
        this.maxLength = b.maxLength;
        this.caseSensitiveFiles = b.caseSensitiveFiles;
        this.shadowedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.shadowedBuiltins));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.scalars = Collections.unmodifiableMap(new EnumMap<>(b.scalars));
        this.unformattedInteger = b.unformattedInteger;
        this.listPattern = b.listPattern;
        this.mapPattern = b.mapPattern;
        this.setPattern = b.setPattern;
        this.extraTypes = Collections.unmodifiableMap(new HashMap<>(b.extraTypes));
        this.instantiations = Collections.unmodifiableMap(new HashMap<>(b.instantiations));
        this.boxing = b.boxing;
        this.boxingPattern = b.boxingPattern;
        this.fieldCells = Collections.unmodifiableMap(new EnumMap<>(b.fieldCells));
        this.ifNilableContainer = Collections.unmodifiableMap(new EnumMap<>(b.ifNilableContainer));
        this.literals = Collections.unmodifiableMap(new EnumMap<>(b.literals));
        this.defaultPatterns = Collections.unmodifiableMap(new EnumMap<>(b.defaultPatterns));
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.discriminatorDefaultOnChildren = b.discriminatorDefaultOnChildren;
        this.enumDefaultIsMember = b.enumDefaultIsMember;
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

    /**
     * True when a reserved word of {@code kind} is escaped. A kind is unescaped when the language
     * can use the word as an identifier of that kind (a Kotlin enum entry {@code TRY}).
     */
    public boolean escapes(CasingKind kind) {
        return !unescaped.contains(kind);
    }

    /** How a field name written in capitals only is cased. */
    public AllCapsRule allCapsFields() {
        return allCapsFields;
    }

    /**
     * The escape a name takes when the escape rule cannot spell it, or null when every reserved
     * word takes the rule. A {@code PREFIX} escape that must start like an identifier (Rust's raw
     * {@code r#}) cannot precede a digit, and some words cannot take it at all (Rust's
     * {@code crate}, {@code self}, {@code super} and {@code Self}): those take this text as a
     * prefix instead.
     */
    @Nullable
    public String escapeFallback() {
        return escapeFallback;
    }

    /** The reserved words that take {@link #escapeFallback()} instead of the escape rule. */
    public Set<String> escapeFallbackWords() {
        return escapeFallbackWords;
    }

    /**
     * True when the member of a numeric enum takes the member casing word by word
     * ({@code NUMBER_MINUS_1} becomes {@code NumberMinus1}); false keeps the shared spelling.
     */
    public boolean casesNumericMembers() {
        return casesNumericMembers;
    }

    /**
     * True when an inline enum is named after its model as well as its property
     * ({@code PetStatusEnum}), so a default that names it carries the model's name.
     */
    public boolean qualifiesInlineEnums() {
        return qualifiesInlineEnums;
    }

    /**
     * True when a child's defaulted discriminator moves from the required fields to the optional
     * ones, for a constructor that takes only the required fields and seeds the defaulted ones.
     */
    public boolean demotesDiscriminator() {
        return demotesDiscriminator;
    }

    /**
     * True when a child's discriminator default is the mapping's wire literal even when the
     * property is an enum, because the field that holds it is a string (Rust); false writes the
     * enum member with {@link DefaultForm#ENUM_MEMBER}.
     */
    public boolean discriminatorAsWireLiteral() {
        return discriminatorAsWireLiteral;
    }

    /**
     * True when a cycle through a union is boxed on its fields too, because the union holds its
     * variants by value (a Rust enum), so the union and the struct it holds would have no size.
     */
    public boolean boxesUnionCycles() {
        return boxesUnionCycles;
    }

    /**
     * The scalar and library type texts whose values can be hashed and compared, for a language
     * that derives hashing ({@link Hashing#DERIVE}); empty when no hashing closure is computed.
     * A model is hashable when every field type reachable from it is (the closure of row 21).
     */
    public Set<String> hashableTypes() {
        return hashableTypes;
    }

    /** How an {@code allOf} base with a discriminator is written. */
    public ParentForm parentForm() {
        return parentForm;
    }

    /**
     * The scalar kind whose text is the raw type of every integer enum, whatever the width of its
     * values, or null when the raw type follows the width ({@code INT32}, or {@code INT64} for a
     * long enum).
     */
    @Nullable
    public TypeNode.ScalarKind enumIntegerRaw() {
        return enumIntegerRaw;
    }

    /**
     * The pattern a {@code uniqueItems} array field of a model is spelled with, {@code {0}} the
     * item, or null when it is spelled as a list. It applies to the outer array of a model field
     * only, so an operation parameter stays a list; {@link #setPattern()} instead applies to every
     * declaration.
     */
    @Nullable
    public String uniqueItemsPattern() {
        return uniqueItemsPattern;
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

    /**
     * The language's primitive type names. A model may not take one as its name (it is listed in
     * {@link #shadowedBuiltins()} for that), but a reference that resolves to a primitive keeps it.
     */
    public Set<String> primitives() {
        return primitives;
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

    public String mapPattern() {
        return mapPattern;
    }

    /** The pattern of a list with unique items, or null when it is spelled as a list. */
    @Nullable
    public String setPattern() {
        return setPattern;
    }

    /**
     * The type text of a generator type key that has no scalar kind: a container name
     * ({@code array}, {@code map}, {@code set}) or a format the shared tree does not model
     * ({@code time}, {@code duration}, {@code short}).
     */
    public Map<String, String> extraTypes() {
        return extraTypes;
    }

    /** The concrete type a container key is instantiated as ({@code array} to {@code ArrayList}). */
    public Map<String, String> instantiations() {
        return instantiations;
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

    /** The pattern of a default form, or null when the language writes no such default. */
    @Nullable
    public String defaultPattern(DefaultForm form) {
        return defaultPatterns.get(form);
    }

    /** True when an inline enum element of a container default is written as its member. */
    public boolean inlineEnumDefaults() {
        return inlineEnumDefaults;
    }

    /** True when each child of a discriminated parent defaults its discriminator to its mapping. */
    public boolean discriminatorDefaultOnChildren() {
        return discriminatorDefaultOnChildren;
    }

    /** True when an enum field's default is the member itself, not the member's wire literal. */
    public boolean enumDefaultIsMember() {
        return enumDefaultIsMember;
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
        private final Set<CasingKind> unescaped = EnumSet.noneOf(CasingKind.class);
        private AllCapsRule allCapsFields = AllCapsRule.APPLY_CASING;
        @Nullable
        private String escapeFallback;
        private final Set<String> escapeFallbackWords = new HashSet<>();
        private boolean casesNumericMembers;
        private boolean qualifiesInlineEnums;
        private boolean demotesDiscriminator;
        private boolean discriminatorAsWireLiteral;
        private boolean boxesUnionCycles;
        private final Set<String> hashableTypes = new HashSet<>();
        private ParentForm parentForm = ParentForm.EXTENDS;
        @Nullable
        private TypeNode.ScalarKind enumIntegerRaw;
        @Nullable
        private String uniqueItemsPattern;
        private String digitPrefix = "_";
        private int maxLength = 255;
        private boolean caseSensitiveFiles = true;
        private final Map<String, String> shadowedBuiltins = new HashMap<>();
        private final Set<String> primitives = new HashSet<>();
        private final Map<TypeNode.ScalarKind, String> scalars = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String unformattedInteger;
        private String listPattern = "";
        private String mapPattern = "";
        @Nullable
        private String setPattern;
        private final Map<String, String> extraTypes = new HashMap<>();
        private final Map<String, String> instantiations = new HashMap<>();
        private Boxing boxing = Boxing.NONE;
        @Nullable
        private String boxingPattern;
        private final Map<Presence, FieldCell> fieldCells = new EnumMap<>(Presence.class);
        private final Map<Presence, String> ifNilableContainer = new EnumMap<>(Presence.class);
        private final Map<Literal.Kind, String> literals = new EnumMap<>(Literal.Kind.class);
        private final Map<DefaultForm, String> defaultPatterns = new EnumMap<>(DefaultForm.class);
        private boolean inlineEnumDefaults;
        private boolean discriminatorDefaultOnChildren;
        private boolean enumDefaultIsMember;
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

        /** Declares that a reserved word of {@code kind} is used as it is, without the escape. */
        public Builder unescaped(CasingKind kind) {
            unescaped.add(kind);
            return this;
        }

        public Builder allCapsFields(AllCapsRule rule) {
            this.allCapsFields = rule;
            return this;
        }

        /**
         * Declares the prefix a digit-leading name and each of {@code words} take when the escape
         * rule cannot spell them.
         */
        public Builder escapeFallback(String text, Set<String> words) {
            this.escapeFallback = text;
            escapeFallbackWords.addAll(words);
            return this;
        }

        /** Declares the scalar kind every integer enum's raw type is, whatever its width. */
        public Builder enumIntegerRaw(TypeNode.ScalarKind kind) {
            this.enumIntegerRaw = kind;
            return this;
        }

        /** Declares the pattern of a model field that is a {@code uniqueItems} array. */
        public Builder uniqueItems(String pattern) {
            this.uniqueItemsPattern = pattern;
            return this;
        }

        /** Declares that an inline enum is named after its model as well as its property. */
        public Builder qualifiesInlineEnums(boolean qualified) {
            this.qualifiesInlineEnums = qualified;
            return this;
        }

        /** Declares that a child's defaulted discriminator is an optional field. */
        public Builder demotesDiscriminator(boolean demoted) {
            this.demotesDiscriminator = demoted;
            return this;
        }

        /** Declares that a discriminator default is the wire literal, even for an enum property. */
        public Builder discriminatorAsWireLiteral(boolean literal) {
            this.discriminatorAsWireLiteral = literal;
            return this;
        }

        /** Declares that a cycle through a union is boxed on its fields too. */
        public Builder boxesUnionCycles(boolean boxes) {
            this.boxesUnionCycles = boxes;
            return this;
        }

        /** Declares the type texts whose values can be hashed and compared. */
        public Builder hashableTypes(Set<String> types) {
            hashableTypes.addAll(types);
            return this;
        }

        /** Declares how an {@code allOf} base with a discriminator is written. */
        public Builder parent(ParentForm form) {
            this.parentForm = form;
            return this;
        }

        /** Declares that a numeric enum member takes the member casing word by word. */
        public Builder casesNumericMembers(boolean cased) {
            this.casesNumericMembers = cased;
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

        public Builder primitives(Set<String> names) {
            primitives.addAll(names);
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

        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        public Builder extraType(String key, String text) {
            extraTypes.put(key, text);
            return this;
        }

        public Builder instantiation(String key, String text) {
            instantiations.put(key, text);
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

        public Builder defaultPattern(DefaultForm form, String pattern) {
            defaultPatterns.put(form, pattern);
            return this;
        }

        /**
         * Declares how defaults are written: inline enum elements as members, a discriminator
         * default on each child, and an enum field's default as the member.
         */
        public Builder defaultRules(boolean inlineEnums, boolean onChildren, boolean enumAsMember) {
            this.inlineEnumDefaults = inlineEnums;
            this.discriminatorDefaultOnChildren = onChildren;
            this.enumDefaultIsMember = enumAsMember;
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
            if (uniqueItemsPattern != null) {
                requireHole(uniqueItemsPattern, "unique items");
            }
            if (setPattern != null) {
                requireHole(setPattern, "set");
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
            for (Map.Entry<DefaultForm, String> e : defaultPatterns.entrySet()) {
                if (e.getKey() != DefaultForm.ENUM_MEMBER) {
                    requireHole(e.getValue(), "default " + e.getKey());
                }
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
