package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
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
        BACKTICK,
        /**
         * The text is a suffix spelled in the case of the name: leading underscores are dropped,
         * a name with a lower-case letter takes the text ({@code default} gives
         * {@code defaultValue}), a name with none takes {@code _} and the text upper-cased
         * ({@code TRY} gives {@code TRY_VALUE}), and a name that is only underscores takes
         * {@code underscore} and the text ({@code underscoreValue}).
         */
        CASED_SUFFIX
    }

    /** The three containers a type may be. */
    public enum Container {
        LIST,
        SET,
        MAP
    }

    /**
     * Where an import of the language's own vocabulary (an annotation, a collection class a copy
     * or a default names) is needed, beyond the imports of the types a model prints.
     */
    public enum ImportRole {
        /** Every property of an object model. */
        PROPERTY,
        /** A property whose type is an inline enum. */
        ENUM_PROPERTY,
        /** A property that is a list. */
        LIST_PROPERTY,
        /** A property that is a set (a {@code uniqueItems} array). */
        SET_PROPERTY,
        /** A property that is a map. */
        MAP_PROPERTY,
        /** An enum model, and an object model with an inline enum property. */
        ENUM_MODEL,
        /** A model that is a oneOf or an anyOf union. */
        UNION_MODEL,
        /** A model with a discriminator. */
        DISCRIMINATED_MODEL
    }

    /**
     * The forms a default value is written in, beyond a scalar literal. Each is a pattern:
     * {@code ENUM_MEMBER} takes the enum type as {@code {0}} and the member as {@code {1}};
     * {@code DATE} and {@code DATE_TIME} take the ISO text; {@code EMPTY_CONTAINER} takes the
     * container's instantiation class; {@code LIST}, {@code SET} and {@code MAP} take the joined
     * elements or entries; {@code MAP_ENTRY} takes a key and a value; {@code MODEL} takes the model
     * type and the {@code MODEL_FIELD}s joined by the model field separator, each of which takes a
     * field name and its value; {@code NULL} is the null literal. A pattern
     * may also name the layout placeholders {@code {package}}, {@code {packagePath}},
     * {@code {modelPackage}} and {@code {sourceFolder}}.
     */
    public enum DefaultForm {
        NULL,
        ENUM_MEMBER,
        DATE,
        DATE_TIME,
        EMPTY_CONTAINER,
        /** The empty list, set and map of a language that spells each differently (no {@code {0}}). */
        EMPTY_LIST,
        EMPTY_SET,
        EMPTY_MAP,
        LIST,
        SET,
        MAP,
        MAP_ENTRY,
        MODEL,
        MODEL_FIELD,
        /** A string default of {@code format: uri}, written as the language's URI value. */
        URI,
        /** An enum-typed discriminator default; takes the enum type and the member, like {@code ENUM_MEMBER}. */
        DISCRIMINATOR_MEMBER,
        /** A union default: {@code {0}} is the union type and {@code {1}} the variant's literal. */
        UNION,
        /** The default of a discriminator on a variant: {@code {0}} is the mapping value. */
        DISCRIMINATOR
    }

    /** How a string literal escapes its text. */
    public enum StringEscape {
        /** A backslash and the double quote only. */
        QUOTE_AND_BACKSLASH,
        /**
         * A backslash and the double quote, newline, carriage return and tab as their two-character
         * escapes, and every other control character as a four-digit unicode escape.
         */
        CONTROL_CHARACTERS
    }

    /** How an identifier written only in capitals, digits and underscores is cased. */
    public enum UppercaseNames {
        /** The casing of the kind applies to every name. */
        APPLY_CASING,
        /** A name matching {@code [A-Z0-9_]*} is kept as written (a constant-style wire name). */
        PRESERVE,
        /** A name matching {@code [A-Z_]*} is lower-cased before the casing applies. */
        LOWERCASE_FIRST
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

    /** How an object that extends a discriminated parent is written. */
    public enum ParentForm {
        /** The child class extends the parent class and passes the parent's fields to its constructor. */
        EXTENDS,
        /** The child repeats the parent's fields; nothing in the language links the two. */
        COMPOSITION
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

    /** The order of an object's fields (catalogue row 25). */
    public enum FieldOrder {
        DECLARED,
        DEFAULT_VALUE_LAST,
        STRUCT_DEFAULT_LAST
    }

    /** How a model-only format type replaces the type an operation prints. */
    public enum ModelFormatRule {
        /**
         * A field whose format, or whose list items' format, is the format has the operation's
         * text replaced as a word by the model text, in the field type and in the items type.
         */
        TOKEN,
        /** A field whose type is exactly the operation's text has the model text as its type. */
        WHOLE_TYPE,
        /** A field of the format has the model text as its type, whatever its type was. */
        FORMAT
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
    private final Map<CasingKind, Set<String>> reservedByKind;
    private final Set<String> forbiddenTypeNames;
    private final String forbiddenTypePrefix;
    private final Map<String, String> typeNameSanitizers;
    private final String listName;
    private final String setName;
    private final String mapName;
    private final Set<String> primitiveKeywords;
    private final boolean declaresTypes;
    private final Set<TypeNode.ScalarKind> unionDefaultScalars;
    private final boolean unionDefaultNamedTypes;
    private final FieldOrder fieldOrder;
    private final boolean inlineEnumsNamedByOwner;
    private final boolean erasesContainerItems;
    private final String modelReference;
    private final EscapeRule escape;
    private final String escapeText;
    private final UppercaseNames uppercaseNames;
    private final Set<CasingKind> unescaped;
    private final String digitPrefix;
    private final int maxLength;
    private final boolean caseSensitiveFiles;
    private final Map<String, String> shadowedBuiltins;
    private final Map<String, String> qualifiedBuiltins;
    private final boolean memberMayShareTypeName;
    private final Set<String> reservedMembers;
    private final String emptyEnumMember;
    private final boolean casesNumericMembers;
    @Nullable
    private final String qualifiedReference;
    @Nullable
    private final String arrayTemplate;
    @Nullable
    private final String mapTemplate;
    @Nullable
    private final String mapKey;
    @Nullable
    private final String mapDefaultValue;
    private final Set<String> numericTypes;
    private final boolean nestsInlineEnums;
    private final String packageDefault;
    private final boolean followsReferencedDefaults;
    private final Map<TypeNode.ScalarKind, String> scalars;
    @Nullable
    private final String unformattedInteger;
    private final String listPattern;
    private final String mapPattern;
    @Nullable
    private final String setPattern;
    private final Map<String, String> extraTypes;
    private final Boxing boxing;
    @Nullable
    private final String boxingPattern;
    private final Map<Presence, FieldCell> fieldCells;
    private final Map<Presence, String> ifNilableContainer;
    private final Map<Literal.Kind, String> literals;
    private final Set<Literal.Kind> decimalPoint;
    private final String dir;
    private final String file;
    private final Map<String, String> importFor;
    private final Map<Container, String> containerNames;
    private final Map<Container, String> instantiations;
    private final Set<String> primitives;
    private final Map<ImportRole, List<String>> roleImports;
    private final boolean referencesNameTheModel;
    private final ParentForm parentForm;
    private final boolean discriminatorOnVariant;
    private final boolean discriminatorDefaultOptional;
    private final Map<DefaultForm, String> defaultForms;
    private final String defaultSeparator;
    private final String modelFieldSeparator;
    private final StringEscape stringEscape;
    private final Map<Literal.Kind, String> enumRawTypes;
    private final boolean inlineEnumDefaults;
    private final boolean enumDefaultIsMember;
    private final boolean typedEnumLiterals;
    private final Equality equality;
    private final Hashing hashing;
    private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality;
    private final Map<EqualityRole, String> equalityPatterns;
    private final Map<String, String> fieldAnnotations;
    private final Map<TypeNode.ScalarKind, String> listAnnotations;
    @Nullable
    private final String nullWriteAnnotation;
    private final int typeWrapLength;
    private final boolean flattensInheritance;
    @Nullable
    private final String accessorLine;
    private final int accessorLimit;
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
    private final Set<String> inheritedMembers;
    private final Set<String> classScopeNames;
    private final Set<String> ownTypeNames;
    private final String nullLiteral;
    private final String trueLiteral;
    private final String falseLiteral;
    private final String modelImport;
    private final String enumClause;
    private final String enumClauseWithoutRawType;
    private final Map<String, String> modelFormatSources;
    private final Map<String, String> modelFormatTypes;
    private final Map<String, ModelFormatRule> modelFormatRules;

    private ModelDescriptor(Builder b) {
        this.language = b.language;
        this.casing = Collections.unmodifiableMap(new EnumMap<>(b.casing));
        this.reserved = Collections.unmodifiableSet(new HashSet<>(b.reserved));
        Map<CasingKind, Set<String>> byKind = new EnumMap<>(CasingKind.class);
        for (Map.Entry<CasingKind, Set<String>> e : b.reservedByKind.entrySet()) {
            byKind.put(e.getKey(), Collections.unmodifiableSet(new HashSet<>(e.getValue())));
        }
        this.reservedByKind = Collections.unmodifiableMap(byKind);
        this.forbiddenTypeNames = Collections.unmodifiableSet(new HashSet<>(b.forbiddenTypeNames));
        this.forbiddenTypePrefix = b.forbiddenTypePrefix;
        this.typeNameSanitizers = Collections.unmodifiableMap(new LinkedHashMap<>(b.typeNameSanitizers));
        this.listName = b.listName;
        this.setName = b.setName;
        this.mapName = b.mapName;
        this.primitiveKeywords = Collections.unmodifiableSet(new HashSet<>(b.primitiveKeywords));
        this.declaresTypes = b.declaresTypes;
        this.unionDefaultNamedTypes = b.unionDefaultNamedTypes;
        this.unionDefaultScalars = Collections.unmodifiableSet(b.unionDefaultScalars.isEmpty()
                ? EnumSet.noneOf(TypeNode.ScalarKind.class) : EnumSet.copyOf(b.unionDefaultScalars));
        this.fieldOrder = b.fieldOrder;
        this.inlineEnumsNamedByOwner = b.inlineEnumsNamedByOwner;
        this.erasesContainerItems = b.erasesContainerItems;
        this.modelReference = b.modelReference;
        this.escape = b.escape;
        this.escapeText = b.escapeText;
        this.uppercaseNames = b.uppercaseNames;
        this.unescaped = b.unescaped.isEmpty() ? Collections.<CasingKind>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(b.unescaped));
        this.digitPrefix = b.digitPrefix;
        this.maxLength = b.maxLength;
        this.caseSensitiveFiles = b.caseSensitiveFiles;
        this.shadowedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.shadowedBuiltins));
        this.qualifiedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.qualifiedBuiltins));
        this.memberMayShareTypeName = b.memberMayShareTypeName;
        this.reservedMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedMembers));
        this.emptyEnumMember = b.emptyEnumMember;
        this.casesNumericMembers = b.casesNumericMembers;
        this.qualifiedReference = b.qualifiedReference;
        this.arrayTemplate = b.arrayTemplate;
        this.mapTemplate = b.mapTemplate;
        this.mapKey = b.mapKey;
        this.mapDefaultValue = b.mapDefaultValue;
        this.numericTypes = Collections.unmodifiableSet(new HashSet<>(b.numericTypes));
        this.nestsInlineEnums = b.nestsInlineEnums;
        this.packageDefault = b.packageDefault;
        this.followsReferencedDefaults = b.followsReferencedDefaults;
        this.scalars = Collections.unmodifiableMap(new EnumMap<>(b.scalars));
        this.unformattedInteger = b.unformattedInteger;
        this.listPattern = b.listPattern;
        this.mapPattern = b.mapPattern;
        this.setPattern = b.setPattern;
        this.extraTypes = Collections.unmodifiableMap(new LinkedHashMap<>(b.extraTypes));
        this.boxing = b.boxing;
        this.boxingPattern = b.boxingPattern;
        this.fieldCells = Collections.unmodifiableMap(new EnumMap<>(b.fieldCells));
        this.ifNilableContainer = Collections.unmodifiableMap(new EnumMap<>(b.ifNilableContainer));
        this.literals = Collections.unmodifiableMap(new EnumMap<>(b.literals));
        this.decimalPoint = b.decimalPoint.isEmpty() ? Collections.<Literal.Kind>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(b.decimalPoint));
        this.dir = b.dir;
        this.file = b.file;
        this.importFor = Collections.unmodifiableMap(new HashMap<>(b.importFor));
        this.containerNames = Collections.unmodifiableMap(new EnumMap<>(b.containerNames));
        this.instantiations = Collections.unmodifiableMap(new EnumMap<>(b.instantiations));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.roleImports = Collections.unmodifiableMap(new EnumMap<>(b.roleImports));
        this.referencesNameTheModel = b.referencesNameTheModel;
        this.parentForm = b.parentForm;
        this.discriminatorOnVariant = b.discriminatorOnVariant;
        this.discriminatorDefaultOptional = b.discriminatorDefaultOptional;
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.defaultSeparator = b.defaultSeparator;
        this.modelFieldSeparator = b.modelFieldSeparator;
        this.stringEscape = b.stringEscape;
        this.enumRawTypes = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTypes));
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.enumDefaultIsMember = b.enumDefaultIsMember;
        this.typedEnumLiterals = b.typedEnumLiterals;
        this.equality = b.equality;
        this.hashing = b.hashing;
        this.contentEquality = Collections.unmodifiableMap(new EnumMap<>(b.contentEquality));
        this.equalityPatterns = Collections.unmodifiableMap(new EnumMap<>(b.equalityPatterns));
        this.fieldAnnotations = Collections.unmodifiableMap(new HashMap<>(b.fieldAnnotations));
        this.listAnnotations = Collections.unmodifiableMap(new EnumMap<>(b.listAnnotations));
        this.nullWriteAnnotation = b.nullWriteAnnotation;
        this.typeWrapLength = b.typeWrapLength;
        this.flattensInheritance = b.flattensInheritance;
        this.accessorLine = b.accessorLine;
        this.accessorLimit = b.accessorLimit;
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
        this.inheritedMembers = Collections.unmodifiableSet(new HashSet<>(b.inheritedMembers));
        this.classScopeNames = Collections.unmodifiableSet(new HashSet<>(b.classScopeNames));
        this.ownTypeNames = Collections.unmodifiableSet(new HashSet<>(b.ownTypeNames));
        this.nullLiteral = b.nullLiteral;
        this.trueLiteral = b.trueLiteral;
        this.falseLiteral = b.falseLiteral;
        this.modelImport = b.modelImport;
        this.enumClause = b.enumClause;
        this.enumClauseWithoutRawType = b.enumClauseWithoutRawType;
        this.modelFormatSources = Collections.unmodifiableMap(new LinkedHashMap<>(b.modelFormatSources));
        this.modelFormatTypes = Collections.unmodifiableMap(new LinkedHashMap<>(b.modelFormatTypes));
        this.modelFormatRules = Collections.unmodifiableMap(new HashMap<>(b.modelFormatRules));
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

    /**
     * The words a name of {@code kind} may not take: the kind's own set when the descriptor declares
     * one, otherwise {@link #reserved()}.
     */
    public Set<String> reserved(CasingKind kind) {
        Set<String> own = reservedByKind.get(kind);
        return own != null ? own : reserved;
    }

    /** True when the descriptor declares its own reserved words for {@code kind}. */
    public boolean declaresReserved(CasingKind kind) {
        return reservedByKind.containsKey(kind);
    }

    /** Type names the language refuses in any letter case, lower-cased; a type that takes one is prefixed. */
    public Set<String> forbiddenTypeNames() {
        return forbiddenTypeNames;
    }

    /** The prefix that frees a forbidden type name, or the empty string when none is declared. */
    public String forbiddenTypePrefix() {
        return forbiddenTypePrefix;
    }

    /**
     * The clean-up rules of a raw type name, applied in order before any other step: each key is a
     * regular expression and its value the replacement.
     */
    public Map<String, String> typeNameSanitizers() {
        return typeNameSanitizers;
    }

    /** The bare name of the list type, without its item, or the empty string. */
    public String listName() {
        return listName;
    }

    /** The bare name of the set type (a list with unique items), or the empty string. */
    public String setName() {
        return setName;
    }

    /** The bare name of the map type, without its value, or the empty string. */
    public String mapName() {
        return mapName;
    }

    /**
     * Source type names the language treats as built in besides the texts it prints (for example
     * {@code integer}), so a name of this set is never taken for a model.
     */
    public Set<String> primitiveKeywords() {
        return primitiveKeywords;
    }

    /** The scalar kinds whose variant default a union default may wrap with {@link DefaultForm#UNION}. */
    public Set<TypeNode.ScalarKind> unionDefaultScalars() {
        return unionDefaultScalars;
    }

    /**
     * True when a union default also wraps a branch that is a bare named type (a model or an
     * enum), not only the scalars of {@link #unionDefaultScalars()}.
     */
    public boolean unionDefaultNamedTypes() {
        return unionDefaultNamedTypes;
    }

    /** The order of an object's fields. */
    public FieldOrder fieldOrder() {
        return fieldOrder;
    }

    /** True when an inline enum's type name is its owner's type name followed by the enum's name. */
    public boolean inlineEnumsNamedByOwner() {
        return inlineEnumsNamedByOwner;
    }

    /** True when the shared code declares the language's types from this descriptor. */
    public boolean declaresTypes() {
        return declaresTypes;
    }

    /**
     * True when a declared container type is the bare collection name ({@link #listName()},
     * {@link #setName()}, {@link #mapName()}) and the item type lives only in documentation, as in a
     * PHP property type.
     */
    public boolean erasesContainerItems() {
        return erasesContainerItems;
    }

    /**
     * The pattern a reference to a model is written with: {@code {0}} is the model name and
     * {@code {package}} the model package. The default {@code {0}} writes the bare name.
     */
    public String modelReference() {
        return modelReference;
    }

    public EscapeRule escape() {
        return escape;
    }

    public String escapeText() {
        return escapeText;
    }

    /** How a field name written only in capitals is cased. */
    public UppercaseNames uppercaseNames() {
        return uppercaseNames;
    }

    /**
     * True when a reserved word of {@code kind} is escaped. A kind is unescaped when the language
     * can use the word as an identifier of that kind (a Kotlin enum entry {@code TRY}).
     */
    public boolean escapes(CasingKind kind) {
        return !unescaped.contains(kind);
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
     * Built-ins the SDK's own code names that a model of the same name would shadow, mapped to the
     * spelling that reaches the built-in (C# {@code Task} as {@code global::System.Threading.Tasks.Task}).
     * Unlike {@link #shadowedBuiltins()} the model keeps its name; the built-in is qualified.
     */
    public Map<String, String> qualifiedBuiltins() {
        return qualifiedBuiltins;
    }

    /** False when a property may not take the name of its own model (C# CS0542, #308). */
    public boolean memberMayShareTypeName() {
        return memberMayShareTypeName;
    }

    /** The member names a model inherits, which a property name may not take. */
    public Set<String> reservedMembers() {
        return reservedMembers;
    }

    /** The name of an enum member whose wire value is the empty string. */
    public String emptyEnumMember() {
        return emptyEnumMember;
    }

    /** True when a numeric enum member ({@code NUMBER_1}) takes the enum member casing ({@code Number1}). */
    public boolean casesNumericMembers() {
        return casesNumericMembers;
    }

    /**
     * The spelling of a reference to a model named like a qualified built-in, with {@code {0}} the
     * model name, or null when the model name is used as it is.
     */
    @Nullable
    public String qualifiedReference() {
        return qualifiedReference;
    }

    /** The {@link String#format} template of a list type of the legacy type builder, or null. */
    @Nullable
    public String arrayTemplate() {
        return arrayTemplate;
    }

    /** The {@link String#format} template of a map type of the legacy type builder, or null. */
    @Nullable
    public String mapTemplate() {
        return mapTemplate;
    }

    /** The key type of a map, or null for the generator's default. */
    @Nullable
    public String mapKey() {
        return mapKey;
    }

    /** The value type of a map whose value is not declared, or null for the generator's default. */
    @Nullable
    public String mapDefaultValue() {
        return mapDefaultValue;
    }

    /** The type texts whose enum values are numbers; empty when they derive from the numeric scalars. */
    public Set<String> numericTypes() {
        return numericTypes;
    }

    /** True when an inline enum is nested in its model, so a default names it through the model. */
    public boolean nestsInlineEnums() {
        return nestsInlineEnums;
    }

    /** The package a layout placeholder takes when none is configured. */
    public String packageDefault() {
        return packageDefault;
    }

    /**
     * True when a property's default is read from the schema it references, so a reference to an
     * enum or a nullable model takes that schema's default; false when only aliases are followed.
     */
    public boolean followsReferencedDefaults() {
        return followsReferencedDefaults;
    }

    /** The text of a scalar kind, or the text of its fallback when the descriptor declares none. */
    public String scalarText(TypeNode.ScalarKind kind) {
        String text = scalars.get(kind);
        if (text == null && kind.fallback() != null) {
            return scalarText(kind.fallback());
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

    /**
     * The annotation line a field whose type is a list (not a set) of scalars of {@code kind} carries,
     * or null when it carries none.
     */
    @Nullable
    public String listAnnotation(TypeNode.ScalarKind kind) {
        return listAnnotations.get(kind);
    }

    /**
     * The annotation line of a nullable optional field whose schema has a default, which the language
     * must write as an explicit null (D222), or null when the language needs none.
     */
    @Nullable
    public String nullWriteAnnotation() {
        return nullWriteAnnotation;
    }

    /** True when a subtype declares every field of its parent itself, so it prints the inherited ones too. */
    public boolean flattensInheritance() {
        return flattensInheritance;
    }

    /** The printed type length past which a field type is written on its own line, or 0 for never. */
    public int typeWrapLength() {
        return typeWrapLength;
    }

    /** Whether the one-line accessor of a union variant named {@code name} of type {@code type} is too long. */
    public boolean accessorWraps(String name, String type) {
        return accessorLine != null && accessorLimit > 0
                && fill(accessorLine, name, type).length() > accessorLimit;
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
     * (a type key such as {@code File} that only one language maps).
     */
    public Map<String, String> extraTypes() {
        return extraTypes;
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

    /** The bare name of a container type ({@code List}), or null when the language declares none. */
    @Nullable
    public String containerName(Container container) {
        return containerNames.get(container);
    }

    /** The class a container is created with ({@code ArrayList}), or null when none is declared. */
    @Nullable
    public String instantiation(Container container) {
        return instantiations.get(container);
    }

    /** The type names that are the language's own and never a model. */
    public Set<String> primitives() {
        return primitives;
    }

    /** The imports a role needs; empty when the language declares none. */
    public List<String> imports(ImportRole role) {
        return roleImports.getOrDefault(role, Collections.<String>emptyList());
    }

    /**
     * True when a schema reference is always written as the referenced model's name, before any
     * scalar type mapping: a model named {@code File} is referenced as {@code File}, and a
     * reference to a scalar alias keeps the alias's name.
     */
    public boolean referencesNameTheModel() {
        return referencesNameTheModel;
    }

    /** The pattern of a default form, or null when the language writes no such default. */
    @Nullable
    public String defaultForm(DefaultForm form) {
        return defaultForms.get(form);
    }

    /**
     * The default form's pattern with its numbered parts filled in, or null when the language
     * declares none. Layout placeholders are kept.
     */
    @Nullable
    public String defaultLiteral(DefaultForm form, String... parts) {
        String pattern = defaultForms.get(form);
        return pattern == null ? null : fill(pattern, parts);
    }

    /**
     * Fills the numbered placeholders {@code {0}} to {@code {9}} of a pattern in one pass, so a part
     * that itself contains a placeholder is not filled again. A placeholder with no part, and any
     * other brace, is kept.
     */
    public static String fill(String pattern, String... parts) {
        StringBuilder out = new StringBuilder(pattern.length());
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            int close = pattern.indexOf('}', i);
            if (c == '{' && close == i + 2 && Character.isDigit(pattern.charAt(i + 1))) {
                int index = pattern.charAt(i + 1) - '0';
                if (index < parts.length) {
                    out.append(parts[index]);
                    i = close + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** The text between the elements of a list, set or map default. */
    public String defaultSeparator() {
        return defaultSeparator;
    }

    /** The text between the {@code MODEL_FIELD}s of a model default; empty unless declared. */
    public String modelFieldSeparator() {
        return modelFieldSeparator;
    }

    public StringEscape stringEscape() {
        return stringEscape;
    }

    /** The raw type of an enum whose members are of {@code kind}, or null when none is declared. */
    @Nullable
    public String enumRawType(Literal.Kind kind) {
        return enumRawTypes.get(kind);
    }

    /** True when an element default of an array of an inline enum names the enum member (D225). */
    public boolean inlineEnumDefaults() {
        return inlineEnumDefaults;
    }

    /**
     * True when an enum property's default stays the reference to its member
     * ({@code StatusEnum.PLACED}); false when it is written as the member's wire value.
     */
    public boolean enumDefaultIsMember() {
        return enumDefaultIsMember;
    }

    /**
     * True when a 64-bit integer enum member is written with the {@code INT64} literal pattern
     * ({@code 1L}); false when the member is the bare number.
     */
    public boolean typedEnumLiterals() {
        return typedEnumLiterals;
    }

    /** Escapes a string for a double-quoted literal by the descriptor's rule. */
    public String escapeString(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String declared = stringEscapes.get(String.valueOf(c));
            if (declared != null) {
                out.append(declared);
            } else if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (stringEscape == StringEscape.CONTROL_CHARACTERS && c == '\n') {
                out.append("\\n");
            } else if (stringEscape == StringEscape.CONTROL_CHARACTERS && c == '\r') {
                out.append("\\r");
            } else if (stringEscape == StringEscape.CONTROL_CHARACTERS && c == '\t') {
                out.append("\\t");
            } else if (stringEscape == StringEscape.CONTROL_CHARACTERS && (c < 0x20 || c == 0x7F)) {
                out.append(String.format(java.util.Locale.ROOT, "\\u%04X", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** How a child of a discriminated parent is written; {@code COMPOSITION} unless declared. */
    public ParentForm parentForm() {
        return parentForm;
    }

    /**
     * True when each variant of a discriminated union carries its own discriminator value: the
     * variant's discriminator property defaults to that value.
     */
    public boolean discriminatorOnVariant() {
        return discriminatorOnVariant;
    }

    /**
     * True when a variant's defaulted discriminator is also not a required argument: it moves from
     * the required fields to the optional ones.
     */
    public boolean discriminatorDefaultOptional() {
        return discriminatorDefaultOptional;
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
     * The members a model inherits from the language's base type, plus any name its class body uses
     * as a type: a field of one of these names is escaped like a reserved word, and its wire name is
     * kept by the field's own mapping.
     */
    public Set<String> inheritedMembers() {
        return inheritedMembers;
    }

    /**
     * The names a model's class scope binds for its annotations (a field named {@code int} would hide
     * the type of every annotation after it): a field of one of these names takes a numeric suffix.
     */
    public Set<String> classScopeNames() {
        return classScopeNames;
    }

    /** The type names the language's SDK declares itself; a model of one of these names takes a suffix. */
    public Set<String> ownTypeNames() {
        return ownTypeNames;
    }

    /** The null literal. */
    public String nullLiteral() {
        return nullLiteral;
    }

    /** The true literal. */
    public String trueLiteral() {
        return trueLiteral;
    }

    /** The false literal. */
    public String falseLiteral() {
        return falseLiteral;
    }

    /**
     * The statement that imports a model into another file, with {@code {package}}, {@code {file}}
     * and {@code {Name}} as placeholders, or the empty string when the language imports by name.
     */
    public String modelImport() {
        return modelImport;
    }

    /**
     * The imports of {@link #importFor()} with the layout placeholder {@code {base}} replaced by the
     * base package of one generation.
     */
    public Map<String, String> importsFor(String base) {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, String> e : importFor.entrySet()) {
            out.put(e.getKey(), e.getValue().replace("{base}", base));
        }
        return out;
    }

    /**
     * The base clause of an enum declaration: the {@code enumClause} pattern with the raw type as
     * {@code {0}}, or the clause without a raw type when the kind declares none.
     */
    public String enumClause(Literal.Kind kind) {
        String raw = enumRawType(kind);
        return raw == null || raw.isEmpty() ? enumClauseWithoutRawType : enumClause.replace("{0}", raw);
    }

    /**
     * The formats a model field spells with a model-only type, in declared order: a field of the
     * format prints the model text where an operation prints the type key's text.
     */
    public Set<String> modelFormats() {
        return modelFormatTypes.keySet();
    }

    /** The type text an operation prints for a model format, which a model field replaces. */
    public String modelFormatSource(String format) {
        return Objects.requireNonNull(modelFormatSources.get(format), "no model format " + format);
    }

    /** The type text a model field of a model format prints. */
    public String modelFormatType(String format) {
        return Objects.requireNonNull(modelFormatTypes.get(format), "no model format " + format);
    }

    /** How a model format replaces the operation's text. */
    public ModelFormatRule modelFormatRule(String format) {
        return Objects.requireNonNull(modelFormatRules.get(format), "no model format " + format);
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
        private final Map<CasingKind, Set<String>> reservedByKind = new EnumMap<>(CasingKind.class);
        private final Set<String> forbiddenTypeNames = new HashSet<>();
        private String forbiddenTypePrefix = "";
        private final Map<String, String> typeNameSanitizers = new LinkedHashMap<>();
        private String listName = "";
        private String setName = "";
        private String mapName = "";
        private final Set<String> primitiveKeywords = new HashSet<>();
        private boolean declaresTypes;
        private final Set<TypeNode.ScalarKind> unionDefaultScalars = new HashSet<>();
        private boolean unionDefaultNamedTypes;
        private FieldOrder fieldOrder = FieldOrder.DECLARED;
        private boolean inlineEnumsNamedByOwner;
        private boolean erasesContainerItems;
        private String modelReference = "{0}";
        private EscapeRule escape = EscapeRule.SUFFIX;
        private String escapeText = "_";
        private UppercaseNames uppercaseNames = UppercaseNames.APPLY_CASING;
        private final Set<CasingKind> unescaped = EnumSet.noneOf(CasingKind.class);
        private String digitPrefix = "_";
        private int maxLength = 255;
        private boolean caseSensitiveFiles = true;
        private final Map<String, String> shadowedBuiltins = new HashMap<>();
        private final Map<String, String> qualifiedBuiltins = new HashMap<>();
        private boolean memberMayShareTypeName = true;
        private final Set<String> reservedMembers = new HashSet<>();
        private String emptyEnumMember = "EMPTY";
        private boolean casesNumericMembers;
        @Nullable
        private String qualifiedReference;
        @Nullable
        private String arrayTemplate;
        @Nullable
        private String mapTemplate;
        @Nullable
        private String mapKey;
        @Nullable
        private String mapDefaultValue;
        private final Set<String> numericTypes = new HashSet<>();
        private boolean nestsInlineEnums;
        private String packageDefault = "";
        private boolean followsReferencedDefaults;
        private final Map<TypeNode.ScalarKind, String> scalars = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String unformattedInteger;
        private String listPattern = "";
        private String mapPattern = "";
        @Nullable
        private String setPattern;
        private final Map<String, String> extraTypes = new LinkedHashMap<>();
        private Boxing boxing = Boxing.NONE;
        @Nullable
        private String boxingPattern;
        private final Map<Presence, FieldCell> fieldCells = new EnumMap<>(Presence.class);
        private final Map<Presence, String> ifNilableContainer = new EnumMap<>(Presence.class);
        private final Map<Literal.Kind, String> literals = new EnumMap<>(Literal.Kind.class);
        private final Set<Literal.Kind> decimalPoint = EnumSet.noneOf(Literal.Kind.class);
        private String dir = "";
        private String file = "{Name}";
        private final Map<String, String> importFor = new HashMap<>();
        private final Map<Container, String> containerNames = new EnumMap<>(Container.class);
        private final Map<Container, String> instantiations = new EnumMap<>(Container.class);
        private final Set<String> primitives = new HashSet<>();
        private final Map<ImportRole, List<String>> roleImports = new EnumMap<>(ImportRole.class);
        private boolean referencesNameTheModel;
        private ParentForm parentForm = ParentForm.COMPOSITION;
        private boolean discriminatorOnVariant;
        private boolean discriminatorDefaultOptional;
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private String defaultSeparator = ", ";
        private String modelFieldSeparator = "";
        private StringEscape stringEscape = StringEscape.QUOTE_AND_BACKSLASH;
        private final Map<Literal.Kind, String> enumRawTypes = new EnumMap<>(Literal.Kind.class);
        private boolean inlineEnumDefaults;
        private boolean enumDefaultIsMember;
        private boolean typedEnumLiterals;
        private Equality equality = Equality.NONE;
        private Hashing hashing = Hashing.NONE;
        private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality =
                new EnumMap<>(TypeNode.ScalarKind.class);
        private final Map<EqualityRole, String> equalityPatterns = new EnumMap<>(EqualityRole.class);
        private final Map<String, String> fieldAnnotations = new HashMap<>();
        private final Map<TypeNode.ScalarKind, String> listAnnotations = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String nullWriteAnnotation;
        private int typeWrapLength;
        private boolean flattensInheritance;
        @Nullable
        private String accessorLine;
        private int accessorLimit;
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
        private final Set<String> inheritedMembers = new HashSet<>();
        private final Set<String> classScopeNames = new HashSet<>();
        private final Set<String> ownTypeNames = new HashSet<>();
        private String nullLiteral = "null";
        private String trueLiteral = "true";
        private String falseLiteral = "false";
        private String modelImport = "";
        private String enumClause = "{0}";
        private String enumClauseWithoutRawType = "";
        private final Map<String, String> modelFormatSources = new LinkedHashMap<>();
        private final Map<String, String> modelFormatTypes = new LinkedHashMap<>();
        private final Map<String, ModelFormatRule> modelFormatRules = new HashMap<>();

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

        /** Declares the reserved words of one identifier kind, in place of the shared set for that kind. */
        public Builder reservedFor(CasingKind kind, Set<String> words) {
            reservedByKind.put(kind, new HashSet<>(words));
            return this;
        }

        /** Declares the type names refused in any letter case and the prefix that frees them. */
        public Builder forbiddenTypeNames(Set<String> names, String prefix) {
            for (String name : names) {
                forbiddenTypeNames.add(name.toLowerCase(Locale.ROOT));
            }
            this.forbiddenTypePrefix = prefix;
            return this;
        }

        /** Adds a clean-up rule of a raw type name; rules run in the order they are added. */
        public Builder typeNameSanitizer(String regex, String replacement) {
            typeNameSanitizers.put(regex, replacement);
            return this;
        }

        /** Declares the bare names of the list, set and map types. */
        public Builder collections(String list, String set, String map) {
            this.listName = list;
            this.setName = set;
            this.mapName = map;
            return this;
        }

        /** Declares source type names the language treats as built in. */
        public Builder primitiveKeywords(Set<String> names) {
            primitiveKeywords.addAll(names);
            return this;
        }

        /**
         * Declares that the shared code writes the language's type declarations from this
         * descriptor, with {@code erasesContainerItems} and a model reference pattern.
         */
        public Builder declaresTypes(boolean erasesContainerItems, String modelReference) {
            this.declaresTypes = true;
            this.erasesContainerItems = erasesContainerItems;
            this.modelReference = modelReference;
            return this;
        }

        /** Declares the scalar kinds whose variant default a union default may wrap. */
        public Builder unionDefaultNamedTypes(boolean wraps) {
            this.unionDefaultNamedTypes = wraps;
            return this;
        }

        public Builder unionDefaultScalars(Set<TypeNode.ScalarKind> kinds) {
            unionDefaultScalars.addAll(kinds);
            return this;
        }

        /** Declares the order of an object's fields. */
        public Builder fieldOrder(FieldOrder order) {
            this.fieldOrder = Objects.requireNonNull(order, "order");
            return this;
        }

        /** Declares that an inline enum is named after its owner. */
        public Builder inlineEnumsNamedByOwner(boolean enabled) {
            this.inlineEnumsNamedByOwner = enabled;
            return this;
        }

        public Builder escape(EscapeRule rule, String text) {
            this.escape = rule;
            this.escapeText = text;
            return this;
        }

        public Builder uppercaseNames(UppercaseNames rule) {
            this.uppercaseNames = rule;
            return this;
        }

        /** Declares that a reserved word of {@code kind} is used as it is, without the escape. */
        public Builder unescaped(CasingKind kind) {
            unescaped.add(kind);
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

        public Builder qualifiedBuiltin(String name, String qualified) {
            qualifiedBuiltins.put(name, qualified);
            return this;
        }

        /** Declares that a property may not take the name of its own model. */
        public Builder forbidsMemberNamedLikeType() {
            this.memberMayShareTypeName = false;
            return this;
        }

        public Builder reservedMembers(Set<String> names) {
            reservedMembers.addAll(names);
            return this;
        }

        public Builder emptyEnumMember(String name) {
            this.emptyEnumMember = name;
            return this;
        }

        public Builder casesNumericMembers(boolean cased) {
            this.casesNumericMembers = cased;
            return this;
        }

        public Builder qualifiedReference(String pattern) {
            this.qualifiedReference = pattern;
            return this;
        }

        /**
         * Declares the {@link String#format} templates of the legacy type builder, the map key type
         * and the value type of a map that declares none.
         */
        public Builder generatorContainers(
                @Nullable String array, @Nullable String map, @Nullable String key, @Nullable String defaultValue) {
            this.arrayTemplate = array;
            this.mapTemplate = map;
            this.mapKey = key;
            this.mapDefaultValue = defaultValue;
            return this;
        }

        public Builder numericTypes(Set<String> texts) {
            numericTypes.addAll(texts);
            return this;
        }

        public Builder nestsInlineEnums(boolean nested) {
            this.nestsInlineEnums = nested;
            return this;
        }

        public Builder packageDefault(String name) {
            this.packageDefault = name;
            return this;
        }

        public Builder followsReferencedDefaults(boolean follows) {
            this.followsReferencedDefaults = follows;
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

        /** Maps a generator type key outside the scalar and container keys to its type text. */
        public Builder extraType(String key, String text) {
            extraTypes.put(key, text);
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

        /**
         * Declares how defaults are written: inline enum elements as members, a discriminator
         * default on each variant, and an enum field's default as the member.
         */
        public Builder defaultRules(boolean inlineEnums, boolean onVariant, boolean enumAsMember) {
            this.inlineEnumDefaults = inlineEnums;
            this.discriminatorOnVariant = onVariant;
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

        /** Declares the bare name of a container type and the class it is created with. */
        public Builder container(Container container, String name, String instantiation) {
            containerNames.put(container, name);
            instantiations.put(container, instantiation);
            return this;
        }

        public Builder primitives(Set<String> names) {
            primitives.addAll(names);
            return this;
        }

        public Builder imports(ImportRole role, List<String> names) {
            roleImports.put(role, Collections.unmodifiableList(new java.util.ArrayList<>(names)));
            return this;
        }

        public Builder defaultForm(DefaultForm form, String pattern) {
            defaultForms.put(form, pattern);
            return this;
        }

        public Builder defaultSeparator(String separator) {
            this.defaultSeparator = separator;
            return this;
        }

        public Builder modelFieldSeparator(String separator) {
            this.modelFieldSeparator = separator;
            return this;
        }

        public Builder stringEscape(StringEscape escape) {
            this.stringEscape = escape;
            return this;
        }

        public Builder enumRawType(Literal.Kind kind, String text) {
            enumRawTypes.put(kind, text);
            return this;
        }

        public Builder inlineEnumDefaults(boolean value) {
            this.inlineEnumDefaults = value;
            return this;
        }

        public Builder enumDefaultIsMember(boolean value) {
            this.enumDefaultIsMember = value;
            return this;
        }

        public Builder typedEnumLiterals(boolean value) {
            this.typedEnumLiterals = value;
            return this;
        }

        public Builder parentForm(ParentForm form) {
            this.parentForm = form;
            return this;
        }

        public Builder discriminatorOnVariant(boolean value) {
            this.discriminatorOnVariant = value;
            return this;
        }

        /** Declares the variant discriminator default and whether it also stops being required. */
        public Builder discriminator(boolean onVariant, boolean defaultOptional) {
            this.discriminatorOnVariant = onVariant;
            this.discriminatorDefaultOptional = defaultOptional;
            return this;
        }

        public Builder referencesNameTheModel(boolean value) {
            this.referencesNameTheModel = value;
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

        /** Declares the annotation line of a field whose type is a list of scalars of {@code kind}. */
        public Builder listAnnotation(TypeNode.ScalarKind kind, String line) {
            listAnnotations.put(kind, line);
            return this;
        }

        /** Declares the annotation line of a nullable optional field with a default, written as a null. */
        public Builder nullWriteAnnotation(String line) {
            this.nullWriteAnnotation = line;
            return this;
        }

        /** Declares that a subtype prints the fields it inherits (a data class implements an interface). */
        public Builder flattensInheritance(boolean flattens) {
            this.flattensInheritance = flattens;
            return this;
        }

        /** Declares that a field type longer than {@code length} printed characters goes on its own line. */
        public Builder typeWrapLength(int length) {
            this.typeWrapLength = length;
            return this;
        }

        /**
         * Declares the one-line accessor of a union variant ({@code {0}} is the variant name, {@code {1}}
         * its type) and the longest line the language's formatter allows; a longer accessor wraps.
         */
        public Builder accessorLine(String line, int limit) {
            this.accessorLine = line;
            this.accessorLimit = limit;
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

        /** Declares the members a model inherits; a field of one of these names is escaped. */
        public Builder inheritedMembers(Set<String> names) {
            inheritedMembers.addAll(names);
            return this;
        }

        /** Declares the names a model's class scope binds; a field of one of these names takes a suffix. */
        public Builder classScopeNames(Set<String> names) {
            classScopeNames.addAll(names);
            return this;
        }

        /** Declares the type names the SDK declares itself; a model of one of these names takes a suffix. */
        public Builder ownTypeNames(Set<String> names) {
            ownTypeNames.addAll(names);
            return this;
        }

        /** Declares the null, true and false literals. */
        public Builder keywords(String nullText, String trueText, String falseText) {
            this.nullLiteral = nullText;
            this.trueLiteral = trueText;
            this.falseLiteral = falseText;
            return this;
        }

        /** Declares the statement that imports a model ({@code {package}}, {@code {file}}, {@code {Name}}). */
        public Builder modelImport(String pattern) {
            this.modelImport = pattern;
            return this;
        }

        /** Declares the enum base clause, with ({@code {0}} the raw type) and without a raw type. */
        public Builder enumClause(String withRawType, String withoutRawType) {
            this.enumClause = withRawType;
            this.enumClauseWithoutRawType = withoutRawType;
            return this;
        }

        /**
         * Declares a model-only type of a format: a model field of {@code format} prints {@code
         * modelText} in place of the {@code operationText} an operation prints, as {@code rule} says.
         */
        public Builder modelFormat(String format, ModelFormatRule rule, String operationText, String modelText) {
            modelFormatSources.put(format, operationText);
            modelFormatTypes.put(format, modelText);
            modelFormatRules.put(format, rule);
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
            if (!forbiddenTypeNames.isEmpty()) {
                requireText(forbiddenTypePrefix, "forbiddenTypePrefix");
            }
            requireText(escapeText, "escapeText");
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                if (kind.fallback() == null) {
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
            if (qualifiedReference != null) {
                requireHole(qualifiedReference, "qualified reference");
            }
            requireText(emptyEnumMember, "emptyEnumMember");
            if (setPattern != null) {
                requireHole(setPattern, "set");
            }
            requireText(nullLiteral, "nullLiteral");
            requireText(trueLiteral, "trueLiteral");
            requireText(falseLiteral, "falseLiteral");
            requireHole(enumClause, "enum clause");
            if (!modelImport.isEmpty() && !modelImport.contains("{Name}")) {
                throw new IllegalStateException(language + ": model import pattern must contain {Name}");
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
            requireHole(modelReference, "modelReference");
            if (erasesContainerItems) {
                requireText(listName, "listName");
                requireText(setName, "setName");
                requireText(mapName, "mapName");
            }
            if (inlineEnumsNamedByOwner && !defaultForms.containsKey(DefaultForm.ENUM_MEMBER)) {
                throw new IllegalStateException(language + ": inlineEnumsNamedByOwner needs the ENUM_MEMBER default form");
            }
            if ((!unionDefaultScalars.isEmpty() || unionDefaultNamedTypes) && !defaultForms.containsKey(DefaultForm.UNION)) {
                throw new IllegalStateException(language + ": unionDefaultScalars needs the UNION default form");
            }
            for (Map.Entry<Literal.Kind, String> e : literals.entrySet()) {
                requireHole(e.getValue(), "literal " + e.getKey());
            }
            for (Map.Entry<DefaultForm, String> e : defaultForms.entrySet()) {
                if (e.getKey() != DefaultForm.NULL && e.getKey() != DefaultForm.EMPTY_LIST
                        && e.getKey() != DefaultForm.EMPTY_SET && e.getKey() != DefaultForm.EMPTY_MAP) {
                    requireHole(e.getValue(), "default form " + e.getKey());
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
