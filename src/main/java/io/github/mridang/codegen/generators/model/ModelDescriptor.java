package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The declaration of how one language's models look: immutable data only, with no code path and no
 * reference to a language class. A language builds one of these and hands it to the shared model
 * generator. The builder checks completeness (invariant I14) so an incomplete descriptor fails
 * before any model is generated.
 */
public final class ModelDescriptor {

    /** The default forms that are constants (no {@code {0}} placeholder). */
    private static final Set<DefaultForm> CONSTANT_FORMS = Collections.unmodifiableSet(EnumSet.of(
            DefaultForm.ENUM_MEMBER, DefaultForm.NULL, DefaultForm.EMPTY_LIST, DefaultForm.EMPTY_SET,
            DefaultForm.EMPTY_MAP));

    /** The scalar kinds a language may leave undeclared; they print with the {@code STRING} text. */
    private static final Set<TypeNode.ScalarKind> OPTIONAL_SCALARS =
            Collections.unmodifiableSet(EnumSet.of(TypeNode.ScalarKind.TIME, TypeNode.ScalarKind.DURATION));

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
        /** The default of a property whose schema default is JSON null. */
        NULL,
        /** The default of a list, a set and a map property that declares no default of its own. */
        EMPTY_LIST,
        EMPTY_SET,
        EMPTY_MAP,
        /**
         * The default of a union property: {@code {type}} is the union, {@code {variant}} the printed
         * type of the matching branch (a bare identifier) and {@code {0}} the branch's literal.
         */
        UNION_VARIANT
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

    /** Where the name of a union variant comes from. */
    public enum VariantNaming {
        /** The variant's wire name (its title or component key), or {@code Variant<n>}. */
        WIRE_NAME,
        /** The variant's printed type, one capitalised word per letter-or-digit run. */
        TYPE_TEXT
    }

    /** How a field type prints an enum declared inline (not a component). */
    public enum InlineEnumType {
        /** The enum's own model name. */
        MODEL,
        /** The scalar type the enum's schema declares (Kotlin nests the enum class in its owner). */
        RAW
    }

    /**
     * Where a field type carries the type annotation of a printed name: Kotlin marks a contextual
     * type inside a container ({@code List<@Contextual BigDecimal>}), because the mark on the
     * property does not reach a type argument, and marks {@code Any} everywhere. The annotation is
     * keyed by the printed name, so a model printed with that name is marked too.
     */
    public enum TypeAnnotationPlace {
        /** Only where the name is a list item or a map value, at any depth. */
        ELEMENT,
        /** Wherever the name is printed in a field type, the field's own type included. */
        EVERYWHERE
    }

    /**
     * How the language's derived equality fails a scalar kind, so the generator writes an explicit
     * comparison for a field that holds it: {@code IDENTITY} compares by reference (an array), so the
     * field is compared by content; {@code NUMERIC} compares by representation (a decimal's scale), so
     * the field is compared by value; {@code VALUE_BASED} is a value-based class whose nullable
     * {@code ==} the compiler flags, so a nullable field is compared with {@code equals}.
     */
    public enum ContentEquality {
        IDENTITY,
        NUMERIC,
        VALUE_BASED
    }

    /**
     * The expression patterns of an explicit comparison, used to compare and hash a container that
     * holds an {@code IDENTITY} kind at any depth. {@code {a}} and {@code {b}} are the two operands
     * (the one value for a hash), {@code {d}} the nesting depth that numbers the variables and
     * {@code {0}} the expression of the next level.
     */
    public enum EqualityRole {
        /** Compares two values of an {@code IDENTITY} kind. */
        CONTENT_EQUALS,
        /** Compares two lists; {@code {0}} compares an item pair. */
        LIST_EQUALS,
        /** The left and right item operands of {@code LIST_EQUALS}. */
        LIST_LEFT,
        LIST_RIGHT,
        /** Compares two maps; {@code {0}} compares a value pair. */
        MAP_EQUALS,
        /** The left and right value operands of {@code MAP_EQUALS}. */
        MAP_LEFT,
        MAP_RIGHT,
        /** Compares two values of any other type. */
        PLAIN_EQUALS,
        /** Hashes a value of an {@code IDENTITY} kind. */
        CONTENT_HASH,
        /** Hashes a list; {@code {0}} hashes an item. */
        LIST_HASH,
        /** The item operand of {@code LIST_HASH}. */
        LIST_HASH_ITEM,
        /** Hashes a map; {@code {0}} hashes a value. */
        MAP_HASH,
        /** The value operand of {@code MAP_HASH}. */
        MAP_HASH_ITEM,
        /** Hashes a value of any other type. */
        PLAIN_HASH,
        /** The other instance's field, {@code {a}} the field name. */
        OTHER_FIELD,
        /** The name a hash expression binds the field's non-null value to. */
        IMPLICIT_VALUE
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
    private final Set<Literal.Kind> decimalPoint;
    private final Map<DefaultForm, String> defaultPatterns;
    private final boolean inlineEnumDefaults;
    private final boolean discriminatorDefaultOnChildren;
    private final boolean enumDefaultIsMember;
    private final String dir;
    private final String file;
    private final Map<String, String> importFor;
    private final Equality equality;
    private final Hashing hashing;
    private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality;
    private final Map<EqualityRole, String> equalityPatterns;
    private final Map<String, String> fieldAnnotations;
    private final Map<String, String> typeAnnotations;
    private final InlineEnumType inlineEnumType;
    private final boolean redactsSecrets;
    private final VariantNaming variantNaming;
    private final String variantGenericWord;
    private final boolean variantSimpleName;
    private final Map<String, TypeAnnotationPlace> typeAnnotationPlaces;
    private final Map<String, String> stringEscapes;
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
        this.decimalPoint = b.decimalPoint.isEmpty() ? Collections.<Literal.Kind>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(b.decimalPoint));
        this.defaultPatterns = Collections.unmodifiableMap(new EnumMap<>(b.defaultPatterns));
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.discriminatorDefaultOnChildren = b.discriminatorDefaultOnChildren;
        this.enumDefaultIsMember = b.enumDefaultIsMember;
        this.dir = b.dir;
        this.file = b.file;
        this.importFor = Collections.unmodifiableMap(new HashMap<>(b.importFor));
        this.equality = b.equality;
        this.hashing = b.hashing;
        this.contentEquality = Collections.unmodifiableMap(new EnumMap<>(b.contentEquality));
        this.equalityPatterns = Collections.unmodifiableMap(new EnumMap<>(b.equalityPatterns));
        this.fieldAnnotations = Collections.unmodifiableMap(new HashMap<>(b.fieldAnnotations));
        this.typeAnnotations = Collections.unmodifiableMap(new HashMap<>(b.typeAnnotations));
        this.inlineEnumType = b.inlineEnumType;
        this.redactsSecrets = b.redactsSecrets;
        this.variantNaming = b.variantNaming;
        this.variantGenericWord = b.variantGenericWord;
        this.variantSimpleName = b.variantSimpleName;
        this.typeAnnotationPlaces = Collections.unmodifiableMap(new HashMap<>(b.typeAnnotationPlaces));
        this.stringEscapes = Collections.unmodifiableMap(new LinkedHashMap<>(b.stringEscapes));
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

    /**
     * The type text of a scalar kind. A kind the language may leave undeclared ({@code TIME},
     * {@code DURATION}) is printed with the {@code STRING} text.
     */
    public String scalarText(TypeNode.ScalarKind kind) {
        String text = scalars.get(kind);
        if (text == null && OPTIONAL_SCALARS.contains(kind)) {
            text = scalars.get(TypeNode.ScalarKind.STRING);
        }
        return Objects.requireNonNull(text, "no text for " + kind);
    }

    /** True when the language declares its own text for a scalar kind. */
    public boolean declaresScalar(TypeNode.ScalarKind kind) {
        return scalars.containsKey(kind);
    }

    /** How the language's derived equality fails a scalar kind, or null when it does not. */
    @Nullable
    public ContentEquality contentEquality(TypeNode.ScalarKind kind) {
        return contentEquality.get(kind);
    }

    /**
     * The annotation line a field whose type is a scalar of {@code kind} on the {@code wire} carries
     * (a serializer the language needs for that scalar), or null when it carries none.
     */
    @Nullable
    public String fieldAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        return fieldAnnotations.get(kind + "/" + wire);
    }

    /** True when the string form of a model prints a secret field ({@code format: password}) as stars. */
    public boolean redactsSecrets() {
        return redactsSecrets;
    }

    /**
     * True when a union variant of the printed type {@code typeText} can be tested by its type: a
     * named type (not generic, whose arguments the runtime erases) that is not the any type, which
     * every value is. A dotted name counts by its last segment when the descriptor says so.
     *
     * @param typeText the printed type of the variant
     * @return true for a bare named type
     */
    public boolean isPlainVariantType(String typeText) {
        String simple = variantSimpleName && typeText.indexOf('<') < 0 && typeText.indexOf('.') > 0
                ? typeText.substring(typeText.lastIndexOf('.') + 1) : typeText;
        return simple.matches("[A-Za-z_][A-Za-z0-9_]*") && !simple.equals(scalarText(TypeNode.ScalarKind.ANY));
    }

    public VariantNaming variantNaming() {
        return variantNaming;
    }

    /**
     * The base name of a union variant named by its type text ({@link VariantNaming#TYPE_TEXT}),
     * before a clash is numbered: a dotted type that is not generic keeps its last segment when the
     * descriptor says so, each {@code <} becomes the descriptor's generic word ({@code Of} in
     * {@code ListOfString}), and every run of letters and digits is a word with its first letter
     * capitalised. Nothing is left for an empty or symbol-only type.
     *
     * @param typeText the printed type of the variant
     * @return the base name, possibly empty
     */
    public String variantBaseName(String typeText) {
        String simple = variantSimpleName && typeText.indexOf('<') < 0 && typeText.indexOf('.') > 0
                ? typeText.substring(typeText.lastIndexOf('.') + 1) : typeText;
        String spaced = variantGenericWord.isEmpty() ? simple : simple.replace("<", " " + variantGenericWord + " ");
        StringBuilder name = new StringBuilder();
        for (String word : spaced.split("[^A-Za-z0-9]+", -1)) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.toString();
    }

    /** How a field type prints an enum declared inline. */
    public InlineEnumType inlineEnumType() {
        return inlineEnumType;
    }

    /**
     * The pattern that annotates the printed name {@code text} in a field type at that place.
     *
     * @param text    the printed name of a scalar or a model
     * @param element true when the name is a list item or a map value
     * @return the pattern, or null when the name is printed bare there
     */
    @Nullable
    public String typeAnnotation(String text, boolean element) {
        TypeAnnotationPlace place = typeAnnotationPlaces.get(text);
        if (place == null || (place == TypeAnnotationPlace.ELEMENT && !element)) {
            return null;
        }
        return typeAnnotations.get(text);
    }

    /**
     * Applies the type annotations to a type the codegen printed ({@code dataType}), as the renderer
     * applies them to a field type: a name declared for {@code ELEMENT} is marked where it follows
     * {@code <} or {@code ,} (a type argument), and a name declared for {@code EVERYWHERE} is marked
     * wherever it stands alone, unless the type already carries that mark. A mark is never doubled.
     *
     * @param text the printed type
     * @return the type with its annotations
     */
    public String annotateTypeText(String text) {
        String out = text;
        for (Map.Entry<String, String> e : typeAnnotations.entrySet()) {
            if (typeAnnotationPlaces.get(e.getKey()) == TypeAnnotationPlace.ELEMENT) {
                out = out.replaceAll("(?<=[<,]\\s{0,1})" + Pattern.quote(e.getKey()) + "(?![A-Za-z0-9_])",
                        Matcher.quoteReplacement(e.getValue().replace("{0}", e.getKey())));
            }
        }
        for (Map.Entry<String, String> e : typeAnnotations.entrySet()) {
            String marker = e.getValue().replace("{0}", "").trim();
            if (typeAnnotationPlaces.get(e.getKey()) == TypeAnnotationPlace.EVERYWHERE
                    && (marker.isEmpty() || !out.contains(marker))) {
                out = out.replaceAll("(?<![A-Za-z0-9_@])" + Pattern.quote(e.getKey()) + "(?![A-Za-z0-9_])",
                        Matcher.quoteReplacement(e.getValue().replace("{0}", e.getKey())));
            }
        }
        return out;
    }

    /**
     * The escape of each character a string literal cannot hold as it is, or an empty map when the
     * language escapes only the backslash and the double quote.
     */
    public Map<String, String> stringEscapes() {
        return stringEscapes;
    }

    /** The expression pattern of an equality role, or null when the language declares none. */
    @Nullable
    public String equalityPattern(EqualityRole role) {
        return equalityPatterns.get(role);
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

    /** True when a literal of {@code kind} is always written with a decimal point ({@code 1.0}). */
    public boolean decimalPoint(Literal.Kind kind) {
        return decimalPoint.contains(kind);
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
        private final Set<Literal.Kind> decimalPoint = EnumSet.noneOf(Literal.Kind.class);
        private final Map<DefaultForm, String> defaultPatterns = new EnumMap<>(DefaultForm.class);
        private boolean inlineEnumDefaults;
        private boolean discriminatorDefaultOnChildren;
        private boolean enumDefaultIsMember;
        private String dir = "";
        private String file = "{Name}";
        private final Map<String, String> importFor = new HashMap<>();
        private Equality equality = Equality.NONE;
        private Hashing hashing = Hashing.NONE;
        private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality =
                new EnumMap<>(TypeNode.ScalarKind.class);
        private final Map<EqualityRole, String> equalityPatterns = new EnumMap<>(EqualityRole.class);
        private final Map<String, String> fieldAnnotations = new HashMap<>();
        private final Map<String, String> typeAnnotations = new HashMap<>();
        private InlineEnumType inlineEnumType = InlineEnumType.MODEL;
        private boolean redactsSecrets;
        private VariantNaming variantNaming = VariantNaming.WIRE_NAME;
        private String variantGenericWord = "";
        private boolean variantSimpleName;
        private final Map<String, TypeAnnotationPlace> typeAnnotationPlaces = new HashMap<>();
        private final Map<String, String> stringEscapes = new LinkedHashMap<>();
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

        /** Declares that an integral value of {@code kind} gains a decimal point ({@code 1} is {@code 1.0}). */
        public Builder decimalPoint(Literal.Kind kind) {
            decimalPoint.add(kind);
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

        /** Declares how the derived equality fails a scalar kind (see {@link ContentEquality}). */
        public Builder contentEquality(TypeNode.ScalarKind kind, ContentEquality rule) {
            contentEquality.put(kind, rule);
            return this;
        }

        /** Declares the annotation line of a field whose type is a scalar of {@code kind} on {@code wire}. */
        public Builder fieldAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire, String line) {
            fieldAnnotations.put(kind + "/" + wire, line);
            return this;
        }

        /**
         * Declares where union variant names come from; for {@link VariantNaming#TYPE_TEXT}, the word
         * a {@code <} becomes and whether a dotted type keeps only its last segment.
         */
        public Builder variantNaming(VariantNaming naming, String genericWord, boolean simpleName) {
            this.variantNaming = Objects.requireNonNull(naming, "naming");
            this.variantGenericWord = Objects.requireNonNull(genericWord, "genericWord");
            this.variantSimpleName = simpleName;
            return this;
        }

        /** Declares that the string form of a model hides its secret fields. */
        public Builder redactsSecrets(boolean redacts) {
            this.redactsSecrets = redacts;
            return this;
        }

        /** Declares how a field type prints an inline enum. */
        public Builder inlineEnumType(InlineEnumType type) {
            this.inlineEnumType = Objects.requireNonNull(type, "type");
            return this;
        }

        /** Declares the type annotation ({@code {0}} is the name) of a printed name at a place. */
        public Builder typeAnnotation(String text, TypeAnnotationPlace place, String pattern) {
            typeAnnotations.put(text, pattern);
            typeAnnotationPlaces.put(text, place);
            return this;
        }

        /** Declares the escape of one character in a string literal. */
        public Builder stringEscape(char raw, String escaped) {
            stringEscapes.put(String.valueOf(raw), escaped);
            return this;
        }

        /** Declares the expression pattern of an equality role. */
        public Builder equalityPattern(EqualityRole role, String pattern) {
            equalityPatterns.put(role, pattern);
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
                if (!OPTIONAL_SCALARS.contains(kind)) {
                    requireText(scalars.get(kind), "scalar " + kind);
                }
            }
            if (contentEquality.containsValue(ContentEquality.IDENTITY)) {
                for (EqualityRole role : EqualityRole.values()) {
                    requireText(equalityPatterns.get(role), "equality pattern " + role);
                }
            }
            for (Map.Entry<String, String> e : typeAnnotations.entrySet()) {
                requireHole(e.getValue(), "type annotation " + e.getKey());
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
                if (!CONSTANT_FORMS.contains(e.getKey())) {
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
