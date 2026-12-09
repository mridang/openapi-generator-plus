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
        /** Always apply the casing. */
        APPLY_CASING,
        /** A name of capitals, digits and underscores is kept as it is (Java constants). */
        PRESERVE,
        /** A name of capitals and underscores is lowercased first, so it is not read as a constant. */
        LOWERCASE_FIRST;

        /** Applies {@code casing} to {@code name} under this rule. */
        public String apply(String name, NamingConvention casing) {
            switch (this) {
                case PRESERVE:
                    return name.matches("^[A-Z0-9_]*$") ? name : casing.apply(name);
                case LOWERCASE_FIRST:
                    return casing.apply(name.matches("^[A-Z_]*$") ? name.toLowerCase(java.util.Locale.ROOT) : name);
                default:
                    return casing.apply(name);
            }
        }
    }

    /**
     * The defaults whose spelling is a pattern. {@code ENUM_MEMBER} has {@code {type}} and
     * {@code {member}}; {@code MODEL_ARGUMENT} has {@code {name}} and {@code {0}};
     * {@code MAP_ENTRY} has {@code {key}} and {@code {0}}; {@code MODEL} has {@code {type}} and
     * {@code {0}}, the joined arguments; the others have {@code {0}}, the value or the joined
     * entries. {@code DATE_TIME} may write {@code {1}} instead, the instant as RFC 3339 text with
     * milliseconds and a numeric offset. {@code ARRAY} and {@code SET} (a {@code uniqueItems}
     * array, written as {@code ARRAY} when absent) have {@code {0}}, the joined elements;
     * {@code EMPTY_MAP} is the whole text of a map default with no entry; {@code UNION} has
     * {@code {0}}, the matched branch's literal, with {@code {type}}, {@code {branch}} and
     * {@code {branchType}}; {@code INLINE_ENUM_TYPE} has {@code {model}} and {@code {0}}, the
     * enum's own name; {@code NULL} is the whole null literal.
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
        SET,
        EMPTY_MAP,
        UNION,
        INLINE_ENUM_TYPE,
        NULL
    }

    /** The default forms whose pattern is a whole text, with no value hole. */
    private static final Set<DefaultForm> WHOLE_DEFAULTS =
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
    private final String invalidTypeStart;
    private final String numberMemberPrefix;
    private final String emptyMember;
    private final String memberDigitWord;
    private final boolean escapesControlCharacters;
    private final String typeEscapeWord;
    private final String typeClashPrefix;
    private final String runtimeClashSuffix;
    private final int maxLength;
    private final boolean caseSensitiveFiles;
    private final Map<String, String> shadowedBuiltins;
    private final Set<String> primitives;
    private final Map<TypeNode.ScalarKind, String> scalars;
    @Nullable
    private final String unformattedInteger;
    @Nullable
    private final String unformattedNumber;
    private final Map<TypeNode.ScalarKind, String> enumRawTexts;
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
    private final Map<CasingKind, Set<String>> reservedByKind;
    private final Map<CasingKind, EscapeRule> escapeByKind;
    private final Map<CasingKind, String> escapeTextByKind;
    private final Map<CasingKind, Set<String>> takenByKind;

    private ModelDescriptor(Builder b) {
        this.language = b.language;
        this.casing = Collections.unmodifiableMap(new EnumMap<>(b.casing));
        this.reserved = Collections.unmodifiableSet(new HashSet<>(b.reserved));
        this.escape = b.escape;
        this.escapeText = b.escapeText;
        this.unescaped = Collections.unmodifiableSet(EnumSet.copyOf(b.unescaped));
        this.allCapsFields = b.allCapsFields;
        this.digitPrefix = b.digitPrefix;
        this.invalidTypeStart = b.invalidTypeStart;
        this.numberMemberPrefix = b.numberMemberPrefix;
        this.emptyMember = b.emptyMember;
        this.memberDigitWord = b.memberDigitWord;
        this.escapesControlCharacters = b.escapesControlCharacters;
        this.typeEscapeWord = b.typeEscapeWord;
        this.typeClashPrefix = b.typeClashPrefix;
        this.runtimeClashSuffix = b.runtimeClashSuffix;
        this.maxLength = b.maxLength;
        this.caseSensitiveFiles = b.caseSensitiveFiles;
        this.shadowedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.shadowedBuiltins));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.scalars = Collections.unmodifiableMap(new EnumMap<>(b.scalars));
        this.unformattedInteger = b.unformattedInteger;
        this.unformattedNumber = b.unformattedNumber;
        this.enumRawTexts = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTexts));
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
        this.reservedByKind = Collections.unmodifiableMap(new EnumMap<>(b.reservedByKind));
        this.escapeByKind = Collections.unmodifiableMap(new EnumMap<>(b.escapeByKind));
        this.escapeTextByKind = Collections.unmodifiableMap(new EnumMap<>(b.escapeTextByKind));
        this.takenByKind = Collections.unmodifiableMap(new EnumMap<>(b.takenByKind));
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
     * The reserved words of one identifier kind: the kind's own set when the language declares one
     * (a field that may not shadow an inherited member, an enum member that may not be a deprecated
     * constant), otherwise {@link #reserved()}.
     */
    public Set<String> reserved(CasingKind kind) {
        return reservedByKind.getOrDefault(kind, reserved);
    }

    /** The escape rule of one identifier kind: its own when declared, otherwise {@link #escape()}. */
    public EscapeRule escape(CasingKind kind) {
        return escapeByKind.getOrDefault(kind, escape);
    }

    /** The escape text of one identifier kind: its own when declared, otherwise {@link #escapeText()}. */
    public String escapeText(CasingKind kind) {
        return escapeTextByKind.getOrDefault(kind, escapeText);
    }

    /**
     * The names the generated declaration of one kind already holds (an enum's own {@code VALUES}
     * constant). A name of that kind equal to one of them is not escaped: it takes the next number,
     * as a collision does. Empty unless the language declares the kind.
     */
    public Set<String> taken(CasingKind kind) {
        return takenByKind.getOrDefault(kind, Collections.<String>emptySet());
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

    /**
     * A start a field name may have that a type name may not (a Ruby constant cannot start with
     * {@code _}), or the empty string. A type named from such a field is cased as a type.
     */
    public String invalidTypeStart() {
        return invalidTypeStart;
    }

    /**
     * The word a member of a numeric enum starts with, followed by its value ({@code NUMBER_2},
     * {@code NUMBER_MINUS_1}). The name is not cased.
     */
    public String numberMemberPrefix() {
        return numberMemberPrefix;
    }

    /** The name of the member whose value is the empty string ({@code EMPTY}), not cased. */
    public String emptyMember() {
        return emptyMember;
    }

    /**
     * The word put before a member or field name that starts with a digit ({@code 2xx} gives
     * {@code N2XX} for a member, {@code n2xx} for a field); a member's is cased like the member.
     */
    public String memberDigitWord() {
        return memberDigitWord;
    }

    /**
     * Whether a text member literal writes CR, LF and TAB as {@code \\r}, {@code \\n} and
     * {@code \\t}. A literal form that keeps them raw (a Ruby single-quoted string) says false.
     */
    public boolean escapesControlCharacters() {
        return escapesControlCharacters;
    }

    /**
     * The word put before a type's raw name when the name is a reserved word, compared without
     * regard to case, or starts with a digit ({@code class} gives {@code ModelClass}).
     */
    public String typeEscapeWord() {
        return typeEscapeWord;
    }

    /** The prefix of a type name equal to a primitive of the language, or the empty string. */
    public String typeClashPrefix() {
        return typeClashPrefix;
    }

    /** The suffix of a type name the generated runtime already declares ({@code ArrayModel}). */
    public String runtimeClashSuffix() {
        return runtimeClashSuffix;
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

    /**
     * The text of a number declared with no format, or null when the language spells it as its
     * {@code FLOAT64} scalar.
     */
    @Nullable
    public String unformattedNumber() {
        return unformattedNumber;
    }

    /**
     * The raw type of an enum whose members are of {@code kind}: the language's own enum raw text
     * when it declares one (Ruby's RBS {@code bool}), otherwise the scalar text of the kind.
     */
    public String enumRawText(TypeNode.ScalarKind kind) {
        String text = enumRawTexts.get(kind);
        return text != null ? text : scalarText(kind);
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
        private String digitPrefix = "_";
        private String invalidTypeStart = "";
        private String numberMemberPrefix = "NUMBER_";
        private String emptyMember = "EMPTY";
        private String memberDigitWord = "n";
        private boolean escapesControlCharacters = true;
        private String typeEscapeWord = "model_";
        private String typeClashPrefix = "";
        private String runtimeClashSuffix = "Model";
        private int maxLength = 255;
        private boolean caseSensitiveFiles = true;
        private final Map<String, String> shadowedBuiltins = new HashMap<>();
        private final Set<String> primitives = new HashSet<>();
        private final Map<TypeNode.ScalarKind, String> scalars = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String unformattedInteger;
        @Nullable
        private String unformattedNumber;
        private final Map<TypeNode.ScalarKind, String> enumRawTexts = new EnumMap<>(TypeNode.ScalarKind.class);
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
        private final Map<CasingKind, Set<String>> reservedByKind = new EnumMap<>(CasingKind.class);
        private final Map<CasingKind, EscapeRule> escapeByKind = new EnumMap<>(CasingKind.class);
        private final Map<CasingKind, String> escapeTextByKind = new EnumMap<>(CasingKind.class);
        private final Map<CasingKind, Set<String>> takenByKind = new EnumMap<>(CasingKind.class);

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

        /**
         * Declares the reserved words and the escape of one identifier kind, in place of the
         * language-wide {@link #reserved(Set)} and {@link #escape(EscapeRule, String)}.
         */
        public Builder reservedFor(CasingKind kind, Set<String> words, EscapeRule rule, String text) {
            reservedByKind.put(kind, Collections.unmodifiableSet(new HashSet<>(words)));
            escapeByKind.put(kind, rule);
            escapeTextByKind.put(kind, text);
            return this;
        }

        /** Declares the names the generated declaration of one kind already holds. */
        public Builder taken(CasingKind kind, Set<String> names) {
            takenByKind.put(kind, Collections.unmodifiableSet(new HashSet<>(names)));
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

        public Builder invalidTypeStart(String start) {
            this.invalidTypeStart = Objects.requireNonNull(start, "start");
            return this;
        }

        public Builder numberMemberPrefix(String prefix) {
            this.numberMemberPrefix = Objects.requireNonNull(prefix, "prefix");
            return this;
        }

        public Builder emptyMember(String name) {
            this.emptyMember = Objects.requireNonNull(name, "name");
            return this;
        }

        public Builder typeEscapeWord(String word) {
            this.typeEscapeWord = Objects.requireNonNull(word, "word");
            return this;
        }

        public Builder typeClashPrefix(String prefix) {
            this.typeClashPrefix = Objects.requireNonNull(prefix, "prefix");
            return this;
        }

        public Builder runtimeClashSuffix(String suffix) {
            this.runtimeClashSuffix = Objects.requireNonNull(suffix, "suffix");
            return this;
        }

        public Builder escapesControlCharacters(boolean escapes) {
            this.escapesControlCharacters = escapes;
            return this;
        }

        public Builder memberDigitWord(String word) {
            this.memberDigitWord = Objects.requireNonNull(word, "word");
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

        public Builder unformattedNumber(String text) {
            this.unformattedNumber = text;
            return this;
        }

        /** Declares the raw type of an enum of {@code kind} where it differs from the scalar text. */
        public Builder enumRaw(TypeNode.ScalarKind kind, String text) {
            enumRawTexts.put(kind, text);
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
            requireText(numberMemberPrefix, "numberMemberPrefix");
            requireText(emptyMember, "emptyMember");
            requireText(memberDigitWord, "memberDigitWord");
            requireText(escapeText, "escapeText");
            for (Map.Entry<CasingKind, String> e : escapeTextByKind.entrySet()) {
                requireText(e.getValue(), "escapeText of " + e.getKey());
            }
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                requireText(scalars.get(kind), "scalar " + kind);
            }
            requireHole(listPattern, "list");
            requireHole(mapPattern, "map");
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
                boolean rfc3339 = e.getKey() == DefaultForm.DATE_TIME && e.getValue().contains("{1}");
                if (!WHOLE_DEFAULTS.contains(e.getKey()) && !rfc3339) {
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
