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
        ARRAY,
        EMPTY_MAP,
        NULL,
        ENUM_RAW_VALUE,
        UNION_VARIANT
    }

    /** The default forms written with no value, so they hold no {@code {0}}. */
    private static final Set<DefaultForm> CONSTANT_FORMS =
            EnumSet.of(DefaultForm.ENUM_MEMBER, DefaultForm.EMPTY_MAP, DefaultForm.NULL);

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
    private final Map<CasingKind, Set<String>> unescapedWords;
    private final Set<String> reservedEnumMembers;
    private final AllCapsRule numericEnumMembers;
    private final Map<String, String> qualifiedBuiltins;
    private final Set<String> suffixedTypeNames;
    private final boolean fieldMayShareTypeName;
    private final boolean boxesUnionVariants;
    private final boolean parentAsUnion;
    private final String variantListSuffix;
    private final String variantMapSuffix;
    private final boolean literalDefaults;
    private final boolean rawEnumDefaults;
    private final boolean requiredArgumentsFirst;
    private final boolean inlineEnumsInModel;
    private final Set<String> unionDefaultBranches;
    private final Map<String, TypeNode.ScalarKind> formatScalars;
    private final Map<TypeNode.ScalarKind, String> enumRawTexts;
    @Nullable
    private final String uniqueItemsField;

    private ModelDescriptor(Builder b) {
        this.language = b.language;
        this.casing = Collections.unmodifiableMap(new EnumMap<>(b.casing));
        this.reserved = Collections.unmodifiableSet(new HashSet<>(b.reserved));
        this.escape = b.escape;
        this.escapeText = b.escapeText;
        this.unescaped = Collections.unmodifiableSet(EnumSet.copyOf(b.unescaped));
        this.allCapsFields = b.allCapsFields;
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
        Map<CasingKind, Set<String>> words = new EnumMap<>(CasingKind.class);
        b.unescapedWords.forEach((kind, set) -> words.put(kind, Collections.unmodifiableSet(new HashSet<>(set))));
        this.unescapedWords = Collections.unmodifiableMap(words);
        this.reservedEnumMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedEnumMembers));
        this.numericEnumMembers = b.numericEnumMembers;
        this.qualifiedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.qualifiedBuiltins));
        this.suffixedTypeNames = Collections.unmodifiableSet(new HashSet<>(b.suffixedTypeNames));
        this.fieldMayShareTypeName = b.fieldMayShareTypeName;
        this.boxesUnionVariants = b.boxesUnionVariants;
        this.parentAsUnion = b.parentAsUnion;
        this.variantListSuffix = b.variantListSuffix;
        this.variantMapSuffix = b.variantMapSuffix;
        this.literalDefaults = b.literalDefaults;
        this.rawEnumDefaults = b.rawEnumDefaults;
        this.requiredArgumentsFirst = b.requiredArgumentsFirst;
        this.inlineEnumsInModel = b.inlineEnumsInModel;
        this.unionDefaultBranches = Collections.unmodifiableSet(new HashSet<>(b.unionDefaultBranches));
        this.formatScalars = Collections.unmodifiableMap(new HashMap<>(b.formatScalars));
        this.enumRawTexts = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTexts));
        this.uniqueItemsField = b.uniqueItemsField;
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

    /**
     * True when the reserved word {@code word} is escaped as an identifier of {@code kind}. A word
     * is kept when the kind is unescaped as a whole, or when the language lists that one word as
     * legal for the kind (Swift reserves the metatype member {@code Type}, which the lowercased
     * list holds as {@code type}, yet a property {@code type} is legal).
     */
    public boolean escapes(CasingKind kind, String word) {
        return escapes(kind) && !unescapedWords.getOrDefault(kind, Collections.emptySet()).contains(word);
    }

    /** The names a generated enum declares itself, which a member takes only with a number. */
    public Set<String> reservedEnumMembers() {
        return reservedEnumMembers;
    }

    /** How the member name of a numeric enum ({@code NUMBER_1}) is cased. */
    public AllCapsRule numericEnumMembers() {
        return numericEnumMembers;
    }

    /**
     * The built-in types the SDK's own templates name, each mapped to the qualified spelling that
     * always names the built-in, used when a model of the same name would shadow it.
     */
    public Map<String, String> qualifiedBuiltins() {
        return qualifiedBuiltins;
    }

    /** Type names the language's SDK or standard library owns; a model of that name takes a suffix. */
    public Set<String> suffixedTypeNames() {
        return suffixedTypeNames;
    }

    /** False when a field may not carry the name of the model that holds it (it takes a suffix). */
    public boolean fieldMayShareTypeName() {
        return fieldMayShareTypeName;
    }

    /**
     * True when a union holds its variants by value, so a cycle through a union is boxed on its
     * field too (the enum and the struct it holds would otherwise have no size).
     */
    public boolean boxesUnionVariants() {
        return boxesUnionVariants;
    }

    /**
     * True when a discriminated {@code allOf} base is a union of its mapped subtypes, because the
     * language's objects cannot be subclassed (S4).
     */
    public boolean parentAsUnion() {
        return parentAsUnion;
    }

    /** The suffix of a union variant's name when the variant is a list; empty for none. */
    public String variantListSuffix() {
        return variantListSuffix;
    }

    /** The suffix of a union variant's name when the variant is a map; empty for none. */
    public String variantMapSuffix() {
        return variantMapSuffix;
    }

    /**
     * True when a scalar default is the descriptor's literal of its kind: a string literal of the
     * escaped value, a number or boolean as written, a date in the date forms, a container in the
     * container forms and a string default of a referenced enum in {@code ENUM_RAW_VALUE}.
     */
    public boolean literalDefaults() {
        return literalDefaults;
    }

    /**
     * True when the default of a non-string inline enum is its raw literal, which the enum
     * initialiser takes; an enum with no raw type (an empty {@link #enumRawText}) is given its
     * member instead, in {@code ENUM_MEMBER}.
     */
    public boolean rawEnumDefaults() {
        return rawEnumDefaults;
    }

    /** True when a model default lists the required arguments first, then the optional ones. */
    public boolean requiredArgumentsFirst() {
        return requiredArgumentsFirst;
    }

    /** True when an inline enum is declared inside its model, so its type is the model's name and its own. */
    public boolean inlineEnumsInModel() {
        return inlineEnumsInModel;
    }

    /** The variant types a union default can be built from in {@code UNION_VARIANT}; empty means any. */
    public Set<String> unionDefaultBranches() {
        return unionDefaultBranches;
    }

    /**
     * The scalar kind a generator type key takes when its schema has {@code format}, or null when
     * the format does not change the type (a {@code number} with {@code format: decimal} is the
     * exact decimal in a language whose bare number is a double).
     */
    @Nullable
    public TypeNode.ScalarKind formatScalar(String typeKey, @Nullable String format) {
        return format == null ? null : formatScalars.get(typeKey + "/" + format);
    }

    /**
     * The raw type of an enum whose members are of {@code kind}: the scalar's text, unless the
     * language declares another (Swift has no Bool raw type, so a boolean enum has none).
     */
    public String enumRawText(TypeNode.ScalarKind kind) {
        String text = enumRawTexts.get(kind);
        return text != null ? text : scalarText(kind);
    }

    /**
     * The type of a {@code uniqueItems} array field, {@code {0}} the item, or null when it is a
     * list. A parameter keeps the list spelling.
     */
    @Nullable
    public String uniqueItemsField() {
        return uniqueItemsField;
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
        private final Map<CasingKind, Set<String>> unescapedWords = new EnumMap<>(CasingKind.class);
        private final Set<String> reservedEnumMembers = new HashSet<>();
        private AllCapsRule numericEnumMembers = AllCapsRule.APPLY_CASING;
        private final Map<String, String> qualifiedBuiltins = new HashMap<>();
        private final Set<String> suffixedTypeNames = new HashSet<>();
        private boolean fieldMayShareTypeName = true;
        private boolean boxesUnionVariants;
        private boolean parentAsUnion;
        private String variantListSuffix = "";
        private String variantMapSuffix = "";
        private boolean literalDefaults;
        private boolean rawEnumDefaults;
        private boolean requiredArgumentsFirst;
        private boolean inlineEnumsInModel;
        private final Set<String> unionDefaultBranches = new HashSet<>();
        private final Map<String, TypeNode.ScalarKind> formatScalars = new HashMap<>();
        private final Map<TypeNode.ScalarKind, String> enumRawTexts = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String uniqueItemsField;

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

        /** Declares one reserved word that is a legal identifier of {@code kind} as it is. */
        public Builder unescapedWord(CasingKind kind, String word) {
            unescapedWords.computeIfAbsent(kind, k -> new HashSet<>()).add(word);
            return this;
        }

        public Builder reservedEnumMembers(Set<String> names) {
            reservedEnumMembers.addAll(names);
            return this;
        }

        public Builder numericEnumMembers(AllCapsRule rule) {
            this.numericEnumMembers = rule;
            return this;
        }

        public Builder qualifiedBuiltin(String name, String qualified) {
            qualifiedBuiltins.put(name, qualified);
            return this;
        }

        public Builder suffixedTypeNames(Set<String> names) {
            suffixedTypeNames.addAll(names);
            return this;
        }

        public Builder fieldMayShareTypeName(boolean may) {
            this.fieldMayShareTypeName = may;
            return this;
        }

        public Builder boxesUnionVariants(boolean boxes) {
            this.boxesUnionVariants = boxes;
            return this;
        }

        public Builder parentAsUnion(boolean union) {
            this.parentAsUnion = union;
            return this;
        }

        /** Declares the suffix a list variant and a map variant add to their union variant name. */
        public Builder variantContainerSuffixes(String list, String map) {
            this.variantListSuffix = list;
            this.variantMapSuffix = map;
            return this;
        }

        public Builder literalDefaults(boolean literal) {
            this.literalDefaults = literal;
            return this;
        }

        public Builder rawEnumDefaults(boolean raw) {
            this.rawEnumDefaults = raw;
            return this;
        }

        public Builder requiredArgumentsFirst(boolean first) {
            this.requiredArgumentsFirst = first;
            return this;
        }

        public Builder inlineEnumsInModel(boolean nested) {
            this.inlineEnumsInModel = nested;
            return this;
        }

        public Builder unionDefaultBranches(Set<String> types) {
            unionDefaultBranches.addAll(types);
            return this;
        }

        /** Declares that a schema of {@code typeKey} with {@code format} is a {@code kind}. */
        public Builder formatScalar(String typeKey, String format, TypeNode.ScalarKind kind) {
            formatScalars.put(typeKey + "/" + format, kind);
            return this;
        }

        /** Declares the raw type of an enum of {@code kind}; the empty string means none. */
        public Builder enumRawText(TypeNode.ScalarKind kind, String text) {
            enumRawTexts.put(kind, text);
            return this;
        }

        public Builder uniqueItemsField(String pattern) {
            this.uniqueItemsField = pattern;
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
            if (uniqueItemsField != null) {
                requireHole(uniqueItemsField, "unique items field");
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
                if (!CONSTANT_FORMS.contains(e.getKey()) && !hasDatePart(e.getKey(), e.getValue())) {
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

        /**
         * True when a date pattern names its parts instead of the whole value: {@code {year}},
         * {@code {month}} and {@code {day}} for a date, {@code {epochSeconds}} for a date-time.
         */
        private static boolean hasDatePart(DefaultForm form, String pattern) {
            if (form == DefaultForm.DATE) {
                return pattern.contains("{year}") && pattern.contains("{month}") && pattern.contains("{day}");
            }
            return form == DefaultForm.DATE_TIME && pattern.contains("{epochSeconds}");
        }

        private void requireHole(@Nullable String pattern, String what) {
            if (pattern == null || !pattern.contains("{0}")) {
                throw new IllegalStateException(language + ": " + what + " pattern must contain {0}");
            }
        }
    }
}
