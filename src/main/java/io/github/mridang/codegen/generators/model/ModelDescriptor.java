package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The declaration of how one language's models look: immutable data only, with no code path and no
 * reference to a language class. A language builds one of these and hands it to the shared model
 * generator. The builder checks completeness (invariant I14) so an incomplete descriptor fails
 * before any model is generated.
 */
public final class ModelDescriptor {

    /** A run of characters that are neither letters nor digits. */
    private static final Pattern SYMBOLS = Pattern.compile("[^A-Za-z0-9]+");

    /** A type name with no generics and no symbols. */
    private static final Pattern PLAIN_TYPE = Pattern.compile("[A-Za-z_][A-Za-z0-9_.]*");

    /** A whole number. */
    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    /** A pattern with a numbered hole. */
    private static final Pattern NUMBERED_HOLE = Pattern.compile("(?s).*\\{[0-9]}.*");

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
     * Where an import of the language's own vocabulary is needed, beyond the imports of the types a
     * model prints. The planner supplies the rest, so a default that names a module is the only role.
     */
    public enum ImportRole {
        /** A property whose default is built from a date or a date-time form. */
        DATE_DEFAULT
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
        LIST,
        SET,
        /**
         * A list default of several elements where one is a call, one element per line: {@code {0}} is
         * the elements joined by a comma, a line break and eight spaces. Absent, the {@code LIST} form
         * is used.
         */
        LIST_OF_CALLS,
        /** As {@code LIST_OF_CALLS}, for a {@code uniqueItems} list. */
        SET_OF_CALLS,
        MAP,
        MAP_ENTRY,
        MODEL,
        MODEL_FIELD,
        /** A string default of {@code format: uri}, written as the language's URI value. */
        URI,
        /** A string default of {@code format: uuid}, written as the language's UUID value. */
        UUID,
        /** A string default of {@code format: time}, written as the language's time value. */
        TIME,
        /** A string default of {@code format: duration}, written as the language's duration value. */
        DURATION,
        /** A string default of {@code format: byte}, the base64 text, written as the language's byte array. */
        BYTES,
        /** A string default of {@code format: binary}, written as the language's stream of those characters. */
        BINARY,
        /** A string default of {@code format: ipv4}, written as the language's address value. */
        IPV4,
        /** A string default of {@code format: ipv6}, written as the language's address value. */
        IPV6,
        /** An enum-typed discriminator default; takes the enum type and the member, like {@code ENUM_MEMBER}. */
        DISCRIMINATOR_MEMBER,
        /** A decimal default, built from its exact text; absent, the {@code DECIMAL} literal is used. */
        DECIMAL,
        /** A union built from a branch: {@code {0}} the union's type, {@code {1}} the branch literal, {@code {2}} the branch's type name, {@code {3}} that name with a lower-case first letter. */
        UNION,
        /** The default of a discriminator on a variant: {@code {0}} is the mapping value. */
        DISCRIMINATOR,
        /** A model built with no fields: {@code {0}} its type. */
        MODEL_EMPTY,
        /**
         * A UTC date-time default inside a container or union default, where a language spells it
         * differently from a field's own default: {@code {0}} the date, {@code {1}} the time to the
         * millisecond.
         */
        ELEMENT_DATE_TIME,
        /**
         * A date-time default with an offset inside a container or union default: {@code {0}} the year,
         * {@code {1}} the month, {@code {2}} the day, {@code {3}} the hour, {@code {4}} the minute,
         * {@code {5}} the second, {@code {6}} the microseconds at millisecond precision and {@code {7}}
         * the offset in seconds.
         */
        ELEMENT_DATE_TIME_OFFSET,
        /** A decimal element of a container: {@code {0}} its exact text. */
        DECIMAL_ELEMENT,
        /** An empty {@code uniqueItems} list, printed as it is. */
        EMPTY_SET,
        /** A map default with no entry, printed as it is; when absent the {@code MAP} form is filled with nothing. */
        EMPTY_MAP,
        /** A referenced enum's default built from its raw value: {@code {0}} is the type, {@code {1}} the literal. */
        ENUM_RAW_VALUE,
        /** A string default: {@code {0}} the quoted literal (a language whose string type is not its literal type). */
        STRING,
        /** As {@code UNION} for an {@code anyOf}, when its default is built differently from a {@code oneOf}'s. */
        INCLUSIVE_UNION,
        /**
         * An optional property of a model default, appended after the {@code MODEL} text instead of being
         * one of its arguments: {@code {0}} the property name without its escape, {@code {1}} its literal.
         */
        MODEL_CHAINED_FIELD,
        /**
         * The value a default of a model with a required property starts from, {@code {0}} its type:
         * every field of the default is then appended as a {@code MODEL_CHAINED_FIELD}.
         */
        MODEL_ZERO,
        /**
         * A {@code DATE_TIME} default whose offset is not zero, with the same arguments; absent, the
         * {@code DATE_TIME} form is used.
         */
        DATE_TIME_OFFSET
    }

    /** How a string literal escapes its text. */
    public enum StringEscape {
        /** A backslash and the double quote only. */
        QUOTE_AND_BACKSLASH,
        /**
         * A backslash and the double quote, newline, carriage return and tab as their two-character
         * escapes, and every other control character as a four-digit unicode escape.
         */
        CONTROL_CHARACTERS,
        /**
         * A backslash and the quote that opens the string literal pattern, newline, carriage
         * return, tab and the two ECMAScript line separators as escapes (a literal on one line).
         */
        ECMASCRIPT,
        /** A backslash and the double quote, and newline, carriage return and tab as their escapes. */
        NEWLINES_AND_TABS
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

    /**
     * The annotation roles of a field. {@code WIRE_NAME} takes the escaped wire name as {@code {0}};
     * {@code NULLABLE} marks a value that may be absent or null; {@code WRITES_NULL} keeps the key when
     * the value is null.
     */
    public enum AnnotationRole {
        WIRE_NAME,
        NULLABLE,
        WRITES_NULL
    }

    /** How a language can provide hashing. */
    public enum Hashing {
        HASH_METHOD,
        DERIVE,
        NONE
    }

    /**
     * How the language's derived equality fails a scalar kind, so the generator writes an explicit
     * comparison for a field that holds it: {@code IDENTITY} compares by reference (an array), so the
     * field is compared by content; {@code NUMERIC} compares by representation (a decimal's scale), so
     * the field is compared by value; {@code VALUE_BASED} is a value-based class whose nullable
     * {@code ==} the compiler flags, so a nullable field is compared with {@code equals}.
     */
    public enum ContentEquality {
        /** The derived comparison is right for the kind; declared to stop a fallback kind's rule applying. */
        NONE,
        IDENTITY,
        NUMERIC,
        VALUE_BASED,
        /**
         * The field is compared and hashed through the language's own deep-collection helper (Dart's
         * {@code DeepCollectionEquality}), which the template names; the mode is {@code CONTENT}
         * and no expression pattern is needed.
         */
        COLLECTION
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
        /** A field ({@code {a}}) read from this value where the parameter of the comparison has its name. */
        SHADOWED_FIELD,
        /** The name a hash expression binds the field's non-null value to. */
        IMPLICIT_VALUE,
        /**
         * A language that writes each field's comparison as one expression declares these four: the
         * comparison and hash of a field with no special rule ({@code {a}} the field, {@code {b}} the
         * other instance's field), and of a container or a numeric scalar. The identity roles then
         * apply to a scalar of an {@code IDENTITY} kind alone.
         */
        FIELD_EQUALS,
        FIELD_HASH,
        STRUCTURAL_EQUALS,
        STRUCTURAL_HASH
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
        COMPOSITION,
        /** The parent is the union of its mapped subtypes, because the language's objects cannot be subclassed. */
        UNION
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

    /** Where the name of a union variant comes from. */
    public enum VariantNaming {
        /** The variant's wire name (its title or component key), or {@code Variant<n>}. */
        WIRE_NAME,
        /** The variant's printed type, one capitalised word per letter-or-digit run. */
        TYPE_TEXT
    }

    /** How an enum declaration spells a member's identifier. */
    public enum EnumMemberSpelling {
        /** The member name as the name pipeline made it. */
        NAME,
        /** The member name in lower case (an Elixir atom). */
        LOWER_CASE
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
    public record FieldCell(String type, String marker, IfIndirect ifIndirect) {
        public FieldCell {
            Objects.requireNonNull(type, "type");
            marker = marker == null ? "" : marker;
            Objects.requireNonNull(ifIndirect, "ifIndirect");
        }

    }

    private final String language;
    private final Map<CasingKind, NamingConvention> casing;
    private final Set<String> reserved;
    private final Map<CasingKind, Set<String>> reservedByKind;
    private final Set<String> forbiddenTypeNames;
    private final String forbiddenTypePrefix;
    private final Map<String, String> typeNameSanitizers;
    private final Map<String, String> fieldNameSanitizers;
    private final String listName;
    private final String setName;
    private final String mapName;
    private final Set<String> primitiveKeywords;
    private final boolean declaresTypes;
    private final Set<TypeNode.ScalarKind> unionDefaultScalars;
    private final boolean unionDefaultBareNames;
    private final boolean discriminatorDefaultIsLiteral;
    private final FieldOrder fieldOrder;
    private final boolean inlineEnumsNamedByOwner;
    private final VariantNaming variantNaming;
    private final String variantGenericWord;
    private final String variantArrayWord;
    private final boolean variantSimpleName;
    private final boolean anyVariantTestable;
    private final boolean freeFormObjectIsAny;
    private final boolean freeFormAliasIsMap;
    private final boolean inventedIntegerFormatIsInt64;
    private final boolean erasesContainerItems;
    private final String modelReference;
    private final EscapeRule escape;
    private final String escapeText;
    @Nullable
    private final String typeEscapePrefix;
    private final UppercaseNames uppercaseNames;
    private final Set<CasingKind> unescaped;
    private final Map<CasingKind, EscapeRule> escapeByKind;
    private final Map<CasingKind, String> escapeTextByKind;
    private final Map<CasingKind, Set<String>> takenByKind;
    private final String digitPrefix;
    private final String invalidTypeStart;
    private final String numberMemberPrefix;
    private final String memberDigitWord;
    private final String typeEscapeWord;
    private final String typeClashPrefix;
    private final String runtimeClashSuffix;
    private final int maxLength;
    private final boolean caseSensitiveFiles;
    private final Map<String, String> shadowedBuiltins;
    private final Map<String, String> qualifiedBuiltins;
    private final boolean memberMayShareTypeName;
    private final boolean enumMembersShareTypeScope;
    private final boolean composedNamesClaimFields;
    private final boolean fieldsDropLeadingUnderscore;
    private final Set<String> reservedMembers;
    private final Set<String> unionMembers;
    private final Set<String> unreservedFields;
    private final boolean alwaysQualifyBuiltins;
    private final Set<String> enumMemberClashes;
    private final String enumMemberClashSuffix;
    private final Set<String> reservedEnumMembers;
    @Nullable
    private final String numericMemberPrefix;
    private final boolean primitiveUnionMembers;
    private final boolean setsOnlyInModels;
    private final boolean containersCompareByContent;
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
    private final boolean declaresInlineEnumsInOwner;
    private final boolean nestedEnumsBareInOwner;
    private final boolean reservedIgnoresCase;
    private final String nestingSeparator;
    private final String packageDefault;
    private final boolean followsReferencedDefaults;
    private final Map<TypeNode.ScalarKind, String> scalars;
    @Nullable
    private final String unformattedInteger;
    private final String listPattern;
    private final String mapPattern;
    /** The pattern of a list item or map value that may be null, with the hole for the item type. */
    private final String nullableItemPattern;
    @Nullable
    private final String setPattern;
    private final boolean uniqueDecimalsAreList;
    private final boolean freeFormVariantsAreMaps;
    private final Map<String, String> extraTypes;
    private final Map<String, String> formats;
    @Nullable
    private final String freeFormObject;
    private final boolean typesInlineEnumArrays;
    private final Boxing boxing;
    @Nullable
    private final String boxingPattern;
    private final Map<Presence, FieldCell> fieldCells;
    /** The cells of the fields that have a schema default, by presence; a presence with none takes its field cell. */
    private final Map<Presence, FieldCell> defaultedFieldCells;
    @Nullable
    private final FieldCell threeStateFieldCell;
    private final String threeStateValue;
    private final Map<Presence, String> ifNilableContainer;
    private final Map<Literal.Kind, String> literals;
    private final Set<Literal.Kind> decimalPoint;
    private final String dir;
    private final String apiDir;
    @Nullable private final String folderDir;
    private final String file;
    private final Map<String, String> importFor;
    /** The form of one library import line, with {@code {0}} for the import name. */
    private final String importLine;
    /** The form of an import of a generated type, with {@code {name}} and {@code {file}}, or null when none. */
    @javax.annotation.Nullable
    private final String generatedImportLine;
    /** Whether the import lines of generated types are ordered by the name they import, not by the line. */
    private final boolean generatedImportsByName;
    /** Identifiers the language provides with no import line (the prelude and the namespaces its templates import). */
    private final Set<String> builtinTypes;
    private final Map<Container, String> containerNames;
    private final Map<Container, String> instantiations;
    private final Map<Container, String> copyClasses;
    private final Map<AnnotationRole, String> annotations;
    private final Set<String> primitives;
    private final Set<String> comparedByIdentity;
    private final Map<ImportRole, List<String>> roleImports;
    private final boolean referencesNameTheModel;
    private final ParentForm parentForm;
    private final boolean discriminatorOnVariant;
    private final boolean discriminatorDefaultOptional;
    private final Map<DefaultForm, String> defaultForms;
    private final Map<String, String> stringFormatDefaults;
    private final String defaultSeparator;
    private final String modelFieldSeparator;
    private final boolean inclusiveUnionDefaultNeedsModelVariant;
    private final StringEscape stringEscape;
    @Nullable
    private final String tuplePattern;
    @Nullable
    private final String singleTuplePattern;
    private final boolean guardsRequiredReferences;
    private final boolean obsoleteSkipsRequired;
    private final boolean redactsSecrets;
    private final int smallestGenericTuple;
    private final int largestGenericTuple;
    private final String constantPrefix;
    private final Set<TypeNode.ScalarKind> defaultlessKinds;
    private final boolean bodyAssignsRuntimeDefaults;
    private final Set<String> runtimeCalls;
    private final Map<TypeNode.ScalarKind, String> sampleLiterals;
    @Nullable
    private final String sampleDefault;
    private final boolean tuplesHaveNoModelFile;
    private final boolean unionOwnsVariants;
    private final boolean inclusiveUnionsStandAlone;
    private final boolean anyIsNullable;
    @Nullable
    private final String inlineEnumName;
    private final boolean qualifiesOwnNestedTypes;
    @Nullable
    private final String controlStringPattern;
    private final String controlCharacterForm;
    private final boolean defaultedTakeRequiredCell;
    private final boolean freeFormObjectInContainers;
    private final String docNullSuffix;
    private final String copyKept;
    private final String copyReplaced;
    @Nullable
    private final Set<String> backedEnumTypes;
    private final Map<TypeNode.ScalarKind, String[]> variantTests;
    @Nullable
    private final String variantModelTest;
    private final boolean controlEscapesDollar;
    private final boolean stringEscapesDollar;
    private final Map<String, String> stringReplacements;
    @Nullable
    private final String annotationReference;
    private final String annotationNestedReference;
    private final String annotationEnumMember;
    private final String annotationEnumSeparator;
    private final Map<TypeNode.ScalarKind, String> runtimeScalars;
    private final boolean stringEscapesInvisible;
    private final int groupMinDigits;
    private final String groupSeparator;
    private final Map<Literal.Kind, String> enumRawTypes;
    private final boolean enumDefaultIsMember;
    private final boolean refSiblingEnumDefaultIsMember;
    private final boolean skipsImplicitContainerDefaults;
    private final boolean decidedDefaults;
    private final boolean inlineEnumArrays;
    private final boolean typedEnumLiterals;
    private final boolean enumValuesQuotedByTemplate;
    @Nullable
    private final String zeroFloat;
    private final EnumMemberSpelling enumMemberSpelling;
    private final boolean letterTypeNames;
    private final Equality equality;
    private final Hashing hashing;
    private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality;
    private final Map<EqualityRole, String> equalityPatterns;
    private final Map<String, String> fieldAnnotations;
    private final Map<String, String> builderAnnotations;
    private final Map<String, String> itemAnnotations;
    private final Map<TypeNode.ScalarKind, String> elementAnnotations;
    private final Map<TypeNode.ScalarKind, String> fieldTypeAnnotations;
    private final ObjectForm objectForm;
    private final EnumForm enumForm;
    private final UnionForm unionForm;
    private final Set<String> inheritedMembers;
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
    private final Map<String, TypeNode.ScalarKind> formatScalars;
    private final Map<String, TypeNode.ScalarKind> modelFormatScalars;
    private final Map<TypeNode.ScalarKind, String> variantScalars;
    private final boolean inlineEnumVariantsAsScalars;
    @Nullable
    private final String uniqueItemsField;
    private final boolean requiredArgumentsFirst;
    private final boolean rawEnumDefaults;
    private final boolean inlineEnumsInModel;
    private final Set<String> suffixedTypeNames;
    private final String variantListSuffix;
    private final boolean variantContainersSuffixed;
    private final boolean unionsBreakRecursion;
    private final String variantMapSuffix;
    private final boolean boxesUnionVariants;
    private final Set<String> escapeFallbackWords;
    private final String escapeFallbackPrefix;
    private final Set<TypeNode.ScalarKind> unhashableScalars;
    private final Set<Container> unhashableContainers;
    private final Set<TypeNode.ScalarKind> scalarsWithoutZeroValue;
    private final boolean aliasesUnionsOfValues;
    @Nullable
    private final String inlineEnumTypeSuffix;
    private final boolean decimalElementDefaults;
    private final boolean wordedInlineEnumLocations;
    private final boolean deprecatedByReference;
    private final boolean summaryEndsWithPeriod;
    private final boolean flattensComposition;

    private final NamingConvention operationCasing;
    @Nullable
    private final NamingConvention parameterCasing;
    @Nullable
    private final String operationPrefix;
    @Nullable
    private final String operationEscapeSuffix;
    private final Set<String> reservedOperationNames;
    private final Set<String> injectedArguments;
    private final String injectedArgumentSuffix;
    private final boolean escapesReservedParameters;
    private final @Nullable String argumentSuffix;
    private final boolean keepsVariableNames;
    private final Map<String, String> statusClassNames;
    private final Set<String> reservedFileSuffixes;
    private final String reservedFileSuffixEscape;
    private final Set<String> reservedFileNames;
    private final String reservedFileNameEscape;
    private final String docCommentPrefix;
    private final DocText.Escape docLineEscape;
    private final DocText.Unescape docProseUnescape;
    private final DocText.Escape docSingleLineEscape;
    private final DocText.TagValue docTagValueSpelling;
    private final boolean docLineKeepsEdges;
    private final ShapeCodec shapeCodec;
    @Nullable
    private final NamingConvention clientPropertyCasing;
    private final Set<String> clientPropertySuffixedWords;

    private ModelDescriptor(Builder b) {
        this.operationCasing = b.operationCasing;
        this.parameterCasing = b.parameterCasing;
        this.operationPrefix = b.operationPrefix;
        this.operationEscapeSuffix = b.operationEscapeSuffix;
        this.reservedOperationNames = Collections.unmodifiableSet(new HashSet<>(b.reservedOperationNames));
        this.injectedArguments = Collections.unmodifiableSet(new HashSet<>(b.injectedArguments));
        this.injectedArgumentSuffix = b.injectedArgumentSuffix;
        this.escapesReservedParameters = b.escapesReservedParameters;
        this.argumentSuffix = b.argumentSuffix;
        this.keepsVariableNames = b.keepsVariableNames;
        this.statusClassNames = Collections.unmodifiableMap(new LinkedHashMap<>(b.statusClassNames));
        this.reservedFileSuffixes = Collections.unmodifiableSet(new HashSet<>(b.reservedFileSuffixes));
        this.reservedFileSuffixEscape = b.reservedFileSuffixEscape;
        this.reservedFileNames = Collections.unmodifiableSet(new HashSet<>(b.reservedFileNames));
        this.reservedFileNameEscape = b.reservedFileNameEscape;
        this.clientPropertyCasing = b.clientPropertyCasing;
        this.clientPropertySuffixedWords =
                Collections.unmodifiableSet(new HashSet<>(b.clientPropertySuffixedWords));
        this.docCommentPrefix = b.docCommentPrefix;
        this.docLineEscape = b.docLineEscape;
        this.docProseUnescape = b.docProseUnescape;
        this.docSingleLineEscape = b.docSingleLineEscape;
        this.docTagValueSpelling = b.docTagValueSpelling;
        this.docLineKeepsEdges = b.docLineKeepsEdges;
        this.shapeCodec = b.shapeCodec;
        this.language = b.language;
        this.summaryEndsWithPeriod = b.summaryEndsWithPeriod;
        this.flattensComposition = b.flattensComposition;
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
        this.fieldNameSanitizers = Collections.unmodifiableMap(new LinkedHashMap<>(b.fieldNameSanitizers));
        this.listName = b.listName;
        this.setName = b.setName;
        this.mapName = b.mapName;
        this.primitiveKeywords = Collections.unmodifiableSet(new HashSet<>(b.primitiveKeywords));
        this.declaresTypes = b.declaresTypes;
        this.discriminatorDefaultIsLiteral = b.discriminatorDefaultIsLiteral;
        this.unionDefaultBareNames = b.unionDefaultBareNames;
        this.unionDefaultScalars = Collections.unmodifiableSet(b.unionDefaultScalars.isEmpty()
                ? EnumSet.noneOf(TypeNode.ScalarKind.class) : EnumSet.copyOf(b.unionDefaultScalars));
        this.fieldOrder = b.fieldOrder;
        this.inlineEnumsNamedByOwner = b.inlineEnumsNamedByOwner;
        this.variantNaming = b.variantNaming;
        this.variantGenericWord = b.variantGenericWord;
        this.variantArrayWord = b.variantArrayWord;
        this.variantSimpleName = b.variantSimpleName;
        this.anyVariantTestable = b.anyVariantTestable;
        this.freeFormObjectIsAny = b.freeFormObjectIsAny;
        this.freeFormAliasIsMap = b.freeFormAliasIsMap;
        this.inventedIntegerFormatIsInt64 = b.inventedIntegerFormatIsInt64;
        this.erasesContainerItems = b.erasesContainerItems;
        this.modelReference = b.modelReference;
        this.escape = b.escape;
        this.escapeText = b.escapeText;
        this.typeEscapePrefix = b.typeEscapePrefix;
        this.uppercaseNames = b.uppercaseNames;
        this.escapeByKind = Collections.unmodifiableMap(new EnumMap<>(b.escapeByKind));
        this.escapeTextByKind = Collections.unmodifiableMap(new EnumMap<>(b.escapeTextByKind));
        this.takenByKind = Collections.unmodifiableMap(new EnumMap<>(b.takenByKind));
        this.unescaped = b.unescaped.isEmpty() ? Collections.<CasingKind>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(b.unescaped));
        this.digitPrefix = b.digitPrefix;
        this.invalidTypeStart = b.invalidTypeStart;
        this.numberMemberPrefix = b.numberMemberPrefix;
        this.memberDigitWord = b.memberDigitWord;
        this.typeEscapeWord = b.typeEscapeWord;
        this.typeClashPrefix = b.typeClashPrefix;
        this.runtimeClashSuffix = b.runtimeClashSuffix;
        this.maxLength = b.maxLength;
        this.caseSensitiveFiles = b.caseSensitiveFiles;
        this.shadowedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.shadowedBuiltins));
        this.qualifiedBuiltins = Collections.unmodifiableMap(new HashMap<>(b.qualifiedBuiltins));
        this.memberMayShareTypeName = b.memberMayShareTypeName;
        this.enumMembersShareTypeScope = b.enumMembersShareTypeScope;
        this.composedNamesClaimFields = b.composedNamesClaimFields;
        this.fieldsDropLeadingUnderscore = b.fieldsDropLeadingUnderscore;
        this.reservedMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedMembers));
        this.unionMembers = Collections.unmodifiableSet(new HashSet<>(b.unionMembers));
        this.unreservedFields = Collections.unmodifiableSet(new HashSet<>(b.unreservedFields));
        this.alwaysQualifyBuiltins = b.alwaysQualifyBuiltins;
        this.enumMemberClashes = Collections.unmodifiableSet(new HashSet<>(b.enumMemberClashes));
        this.enumMemberClashSuffix = b.enumMemberClashSuffix;
        this.reservedEnumMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedEnumMembers));
        this.numericMemberPrefix = b.numericMemberPrefix;
        this.primitiveUnionMembers = b.primitiveUnionMembers;
        this.setsOnlyInModels = b.setsOnlyInModels;
        this.containersCompareByContent = b.containersCompareByContent;
        this.emptyEnumMember = b.emptyEnumMember;
        this.casesNumericMembers = b.casesNumericMembers;
        this.qualifiedReference = b.qualifiedReference;
        this.arrayTemplate = b.arrayTemplate;
        this.mapTemplate = b.mapTemplate;
        this.mapKey = b.mapKey;
        this.mapDefaultValue = b.mapDefaultValue;
        this.numericTypes = Collections.unmodifiableSet(new HashSet<>(b.numericTypes));
        this.nestsInlineEnums = b.nestsInlineEnums;
        this.declaresInlineEnumsInOwner = b.declaresInlineEnumsInOwner;
        this.nestedEnumsBareInOwner = b.nestedEnumsBareInOwner;
        this.reservedIgnoresCase = b.reservedIgnoresCase;
        this.nestingSeparator = b.nestingSeparator;
        this.packageDefault = b.packageDefault;
        this.followsReferencedDefaults = b.followsReferencedDefaults;
        this.scalars = Collections.unmodifiableMap(new EnumMap<>(b.scalars));
        this.unformattedInteger = b.unformattedInteger;
        this.listPattern = b.listPattern;
        this.mapPattern = b.mapPattern;
        this.nullableItemPattern = b.nullableItemPattern;
        this.setPattern = b.setPattern;
        this.uniqueDecimalsAreList = b.uniqueDecimalsAreList;
        this.freeFormVariantsAreMaps = b.freeFormVariantsAreMaps;
        this.extraTypes = Collections.unmodifiableMap(new LinkedHashMap<>(b.extraTypes));
        this.formats = Collections.unmodifiableMap(new HashMap<>(b.formats));
        this.freeFormObject = b.freeFormObject;
        this.typesInlineEnumArrays = b.typesInlineEnumArrays;
        this.boxing = b.boxing;
        this.boxingPattern = b.boxingPattern;
        this.fieldCells = Collections.unmodifiableMap(new EnumMap<>(b.fieldCells));
        this.defaultedFieldCells = Collections.unmodifiableMap(new EnumMap<>(b.defaultedFieldCells));
        this.threeStateFieldCell = b.threeStateFieldCell;
        this.threeStateValue = b.threeStateValue;
        this.ifNilableContainer = Collections.unmodifiableMap(new EnumMap<>(b.ifNilableContainer));
        this.literals = Collections.unmodifiableMap(new EnumMap<>(b.literals));
        this.decimalPoint = b.decimalPoint.isEmpty() ? Collections.<Literal.Kind>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(b.decimalPoint));
        this.dir = b.dir;
        this.apiDir = b.apiDir;
        this.folderDir = b.folderDir;
        this.file = b.file;
        this.importFor = Collections.unmodifiableMap(new HashMap<>(b.importFor));
        this.importLine = b.importLine;
        this.generatedImportLine = b.generatedImportLine;
        this.generatedImportsByName = b.generatedImportsByName;
        this.builtinTypes = Collections.unmodifiableSet(new HashSet<>(b.builtinTypes));
        this.containerNames = Collections.unmodifiableMap(new EnumMap<>(b.containerNames));
        this.instantiations = Collections.unmodifiableMap(new EnumMap<>(b.instantiations));
        this.copyClasses = Collections.unmodifiableMap(new EnumMap<>(b.copyClasses));
        this.annotations = Collections.unmodifiableMap(new EnumMap<>(b.annotations));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.comparedByIdentity = Collections.unmodifiableSet(new HashSet<>(b.comparedByIdentity));
        this.roleImports = Collections.unmodifiableMap(new EnumMap<>(b.roleImports));
        this.referencesNameTheModel = b.referencesNameTheModel;
        this.parentForm = b.parentForm;
        this.discriminatorOnVariant = b.discriminatorOnVariant;
        this.discriminatorDefaultOptional = b.discriminatorDefaultOptional;
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.stringFormatDefaults = Collections.unmodifiableMap(new java.util.HashMap<>(b.stringFormatDefaults));
        this.defaultSeparator = b.defaultSeparator;
        this.modelFieldSeparator = b.modelFieldSeparator;
        this.inclusiveUnionDefaultNeedsModelVariant = b.inclusiveUnionDefaultNeedsModelVariant;
        this.stringEscape = b.stringEscape;
        this.tuplePattern = b.tuplePattern;
        this.singleTuplePattern = b.singleTuplePattern;
        this.guardsRequiredReferences = b.guardsRequiredReferences;
        this.obsoleteSkipsRequired = b.obsoleteSkipsRequired;
        this.redactsSecrets = b.redactsSecrets;
        this.smallestGenericTuple = b.smallestGenericTuple;
        this.largestGenericTuple = b.largestGenericTuple;
        this.constantPrefix = b.constantPrefix;
        this.defaultlessKinds = Collections.unmodifiableSet(new HashSet<>(b.defaultlessKinds));
        this.bodyAssignsRuntimeDefaults = b.bodyAssignsRuntimeDefaults;
        this.runtimeCalls = Collections.unmodifiableSet(new LinkedHashSet<>(b.runtimeCalls));
        this.sampleLiterals = Collections.unmodifiableMap(new java.util.EnumMap<>(b.sampleLiterals));
        this.sampleDefault = b.sampleDefault;
        this.tuplesHaveNoModelFile = b.tuplesHaveNoModelFile;
        this.unionOwnsVariants = b.unionOwnsVariants;
        this.inclusiveUnionsStandAlone = b.inclusiveUnionsStandAlone;
        this.anyIsNullable = b.anyIsNullable;
        this.inlineEnumName = b.inlineEnumName;
        this.qualifiesOwnNestedTypes = b.qualifiesOwnNestedTypes;
        this.controlStringPattern = b.controlStringPattern;
        this.controlCharacterForm = b.controlCharacterForm;
        this.defaultedTakeRequiredCell = b.defaultedTakeRequiredCell;
        this.freeFormObjectInContainers = b.freeFormObjectInContainers;
        this.docNullSuffix = b.docNullSuffix;
        this.copyKept = b.copyKept;
        this.copyReplaced = b.copyReplaced;
        this.backedEnumTypes = b.backedEnumTypes == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(b.backedEnumTypes));
        this.variantTests = Collections.unmodifiableMap(new EnumMap<>(b.variantTests));
        this.variantModelTest = b.variantModelTest;
        this.controlEscapesDollar = b.controlEscapesDollar;
        this.stringEscapesDollar = b.stringEscapesDollar;
        this.stringReplacements = Collections.unmodifiableMap(new LinkedHashMap<>(b.stringReplacements));
        this.annotationReference = b.annotationReference;
        this.annotationNestedReference = b.annotationNestedReference;
        this.annotationEnumMember = b.annotationEnumMember;
        this.annotationEnumSeparator = b.annotationEnumSeparator;
        this.runtimeScalars = Collections.unmodifiableMap(new LinkedHashMap<>(b.runtimeScalars));
        this.stringEscapesInvisible = b.stringEscapesInvisible;
        this.groupMinDigits = b.groupMinDigits;
        this.groupSeparator = b.groupSeparator;
        this.enumRawTypes = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTypes));
        this.enumDefaultIsMember = b.enumDefaultIsMember;
        this.refSiblingEnumDefaultIsMember = b.refSiblingEnumDefaultIsMember;
        this.skipsImplicitContainerDefaults = b.skipsImplicitContainerDefaults;
        this.decidedDefaults = b.decidedDefaults;
        this.inlineEnumArrays = b.inlineEnumArrays;
        this.typedEnumLiterals = b.typedEnumLiterals;
        this.enumValuesQuotedByTemplate = b.enumValuesQuotedByTemplate;
        this.zeroFloat = b.zeroFloat;
        this.enumMemberSpelling = b.enumMemberSpelling;
        this.letterTypeNames = b.letterTypeNames;
        this.equality = b.equality;
        this.hashing = b.hashing;
        this.contentEquality = Collections.unmodifiableMap(new EnumMap<>(b.contentEquality));
        this.equalityPatterns = Collections.unmodifiableMap(new EnumMap<>(b.equalityPatterns));
        this.fieldAnnotations = Collections.unmodifiableMap(new HashMap<>(b.fieldAnnotations));
        this.builderAnnotations = Collections.unmodifiableMap(new HashMap<>(b.builderAnnotations));
        this.itemAnnotations = Collections.unmodifiableMap(new HashMap<>(b.itemAnnotations));
        this.elementAnnotations = Collections.unmodifiableMap(new EnumMap<>(b.elementAnnotations));
        this.fieldTypeAnnotations = Collections.unmodifiableMap(new EnumMap<>(b.fieldTypeAnnotations));
        this.objectForm = b.objectForm;
        this.enumForm = b.enumForm;
        this.unionForm = b.unionForm;
        this.inheritedMembers = Collections.unmodifiableSet(new HashSet<>(b.inheritedMembers));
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
        this.formatScalars = Collections.unmodifiableMap(new HashMap<>(b.formatScalars));
        this.modelFormatScalars = Collections.unmodifiableMap(new HashMap<>(b.modelFormatScalars));
        this.variantScalars = Collections.unmodifiableMap(new java.util.EnumMap<>(b.variantScalars));
        this.inlineEnumVariantsAsScalars = b.inlineEnumVariantsAsScalars;
        this.uniqueItemsField = b.uniqueItemsField;
        this.requiredArgumentsFirst = b.requiredArgumentsFirst;
        this.rawEnumDefaults = b.rawEnumDefaults;
        this.inlineEnumsInModel = b.inlineEnumsInModel;
        this.suffixedTypeNames = Collections.unmodifiableSet(new HashSet<>(b.suffixedTypeNames));
        this.variantListSuffix = b.variantListSuffix;
        this.variantContainersSuffixed = b.variantContainersSuffixed;
        this.unionsBreakRecursion = b.unionsBreakRecursion;
        this.variantMapSuffix = b.variantMapSuffix;
        this.boxesUnionVariants = b.boxesUnionVariants;
        this.escapeFallbackWords = Collections.unmodifiableSet(new java.util.HashSet<>(b.escapeFallbackWords));
        this.escapeFallbackPrefix = b.escapeFallbackPrefix;
        this.unhashableScalars = Collections.unmodifiableSet(new java.util.HashSet<>(b.unhashableScalars));
        this.unhashableContainers = Collections.unmodifiableSet(new java.util.HashSet<>(b.unhashableContainers));
        this.scalarsWithoutZeroValue = Collections.unmodifiableSet(new java.util.HashSet<>(b.scalarsWithoutZeroValue));
        this.aliasesUnionsOfValues = b.aliasesUnionsOfValues;
        this.inlineEnumTypeSuffix = b.inlineEnumTypeSuffix;
        this.decimalElementDefaults = b.decimalElementDefaults;
        this.wordedInlineEnumLocations = b.wordedInlineEnumLocations;
        this.deprecatedByReference = b.deprecatedByReference;
    }

    public String language() {
        return language;
    }

    /** The casing of an operation's method name. */
    public NamingConvention operationCasing() {
        return operationCasing;
    }

    /** The casing of an operation parameter, or null when a parameter is named as a field is. */
    @Nullable
    public NamingConvention parameterCasing() {
        return parameterCasing;
    }

    /** The word put before a reserved or digit-leading operation id, or null when there is none. */
    @Nullable
    public String operationPrefix() {
        return operationPrefix;
    }

    /** The suffix that replaces the reserved-word escape of a method name, or null. */
    @Nullable
    public String operationEscapeSuffix() {
        return operationEscapeSuffix;
    }

    /** Names a method must not take that are not reserved words. */
    public Set<String> reservedOperationNames() {
        return reservedOperationNames;
    }

    /** The names of the arguments the generated operations add to their own signatures. */
    public Set<String> injectedArguments() {
        return injectedArguments;
    }

    /** The suffix of a parameter named like an injected argument. */
    public String injectedArgumentSuffix() {
        return injectedArgumentSuffix;
    }

    /**
     * Whether a variable name outside the models is never escaped, because its casing cannot spell a
     * reserved word (an exported Go name is PascalCase).
     */
    public boolean keepsVariableNames() {
        return keepsVariableNames;
    }

    /** How the client's property for an API group is cased, or null for the language's variable casing. */
    @Nullable
    public NamingConvention clientPropertyCasing() {
        return clientPropertyCasing;
    }

    /** Lower-case words that cannot name the client's property for an API group and take the {@code Api} suffix. */
    public Set<String> clientPropertySuffixedWords() {
        return clientPropertySuffixedWords;
    }

    /** The marker written before every continuation line of a doc comment, with its trailing space. */
    public String docCommentPrefix() {
        return docCommentPrefix;
    }

    /** How one line of prose is made safe for the language's comment syntax (a terminator, markup). */
    public DocText.Escape docLineEscape() {
        return docLineEscape;
    }

    /** How the string-literal escaping of a description is reversed before the description is commented. */
    public DocText.Unescape docProseUnescape() {
        return docProseUnescape;
    }

    /** What the language escapes in a text folded onto one line. */
    public DocText.Escape docSingleLineEscape() {
        return docSingleLineEscape;
    }

    /** How the language writes the expressions that read and write a value of each shape. */
    public ShapeCodec shapeCodec() {
        return shapeCodec;
    }

    /** Whether a folded line of documentation keeps the space at its two ends. */
    public boolean docLineKeepsEdges() {
        return docLineKeepsEdges;
    }

    /** How the value of a doc tag is spelled for the language's tag parser. */
    public DocText.TagValue docTagValueSpelling() {
        return docTagValueSpelling;
    }

    /** The status class names the language spells differently, by status stem. */
    public Map<String, String> statusClassNames() {
        return statusClassNames;
    }

    /**
     * The last underscore-separated words of a file name that the language's build tool reads as an
     * instruction, such as Go's {@code _test} and {@code _linux}.
     */
    public Set<String> reservedFileSuffixes() {
        return reservedFileSuffixes;
    }

    /** What a file name that ends in a reserved suffix takes after it. */
    public String reservedFileSuffixEscape() {
        return reservedFileSuffixEscape;
    }

    /**
     * The file names, without extension, that the generator writes into the model folder itself,
     * such as Rust's {@code mod} and Node's {@code index}. A model file of that name would replace it.
     */
    public Set<String> reservedFileNames() {
        return reservedFileNames;
    }

    /** What a model file name that equals a reserved file name takes after it. */
    public String reservedFileNameEscape() {
        return reservedFileNameEscape;
    }

    /** Whether a parameter is escaped for every reserved word, also those a field keeps. */
    @Nullable
    public String argumentSuffix() {
        return argumentSuffix;
    }

    public boolean escapesReservedParameters() {
        return escapesReservedParameters;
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

    /** The regex and replacement rules applied, in order, to a wire name before it is cased as a field. */
    public Map<String, String> fieldNameSanitizers() {
        return fieldNameSanitizers;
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

    /**
     * True when an enum-typed discriminator keeps the quoted wire value as its default, which the
     * enum post-processing turns into the member of the property's own enum.
     */
    public boolean discriminatorDefaultIsLiteral() {
        return discriminatorDefaultIsLiteral;
    }

    /** The scalar kinds whose variant default a union default may wrap with {@link DefaultForm#UNION}. */
    public Set<TypeNode.ScalarKind> unionDefaultScalars() {
        return unionDefaultScalars;
    }

    /**
     * True when a union default wraps only a branch whose printed type is a single bare name (letters
     * and digits), because the branch's name is part of the union's constructor ({@code ofString}).
     */
    public boolean unionDefaultBareNames() {
        return unionDefaultBareNames;
    }

    /**
     * The names an enum type declares itself (an all-values function, a values constant), which a
     * member may not take; a member that would is numbered like a duplicate.
     */
    public Set<String> reservedEnumMembers() {
        return reservedEnumMembers;
    }

    /**
     * The literal a floating-point zero takes in place of {@code 0.0}, or null when {@code 0.0} is
     * the literal. From Erlang/OTP 27 the pattern {@code 0.0} matches only {@code +0.0} and the
     * compiler warns about it, so Elixir writes {@code +0.0}.
     */
    @Nullable
    public String zeroFloat() {
        return zeroFloat;
    }

    /**
     * True when a type name must start with a letter (an Elixir module), so an inline enum named
     * after a property with a leading underscore takes the property's PascalCase name.
     */
    public boolean letterTypeNames() {
        return letterTypeNames;
    }

    /** How an enum declaration spells a member's identifier; {@code NAME} unless declared. */
    public EnumMemberSpelling enumMemberSpelling() {
        return enumMemberSpelling;
    }

    /** The order of an object's fields. */
    public FieldOrder fieldOrder() {
        return fieldOrder;
    }

    public VariantNaming variantNaming() {
        return variantNaming;
    }

    /**
     * The base name of a union variant named by its type text ({@link VariantNaming#TYPE_TEXT}),
     * before a clash is numbered: a dotted type that is not generic keeps its last segment when the
     * descriptor says so, each {@code <} becomes the descriptor's generic word ({@code Of} in
     * {@code ListOfString}), each {@code []} the array word, and every run of letters and digits is a
     * word with its first letter capitalised. Nothing is left for an empty or symbol-only type.
     *
     * @param typeText the printed type of the variant
     * @return the base name, possibly empty
     */
    public String variantBaseName(String typeText) {
        if (variantContainersSuffixed) {
            if (typeText.startsWith("[]")) {
                return variantBaseName(typeText.substring(2)) + variantListSuffix;
            }
            if (typeText.startsWith("map[")) {
                return variantBaseName(typeText.substring(typeText.indexOf(']') + 1)) + variantMapSuffix;
            }
        }
        String simple = variantSimpleName && typeText.indexOf('<') < 0 && typeText.indexOf('.') > 0
                ? typeText.substring(typeText.lastIndexOf('.') + 1) : typeText;
        String spaced = variantArrayWord.isEmpty() ? simple : simple.replace("[]", " " + variantArrayWord + " ");
        spaced = variantGenericWord.isEmpty() ? spaced : spaced.replace("<", " " + variantGenericWord + " ");
        StringBuilder name = new StringBuilder();
        for (String word : SYMBOLS.split(spaced, -1)) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        // Containers written around their element type (Swift's [T] and [String: T]) name their kind
        // too: a type that holds a map anywhere takes the map suffix, else a list takes the list one.
        if (variantContainersSuffixed) {
            if (typeText.contains(mapPattern.substring(0, mapPattern.indexOf("{0}")))) {
                name.append(variantMapSuffix);
            } else if (typeText.startsWith(listPattern.substring(0, listPattern.indexOf("{0}")))) {
                name.append(variantListSuffix);
            }
        }
        return name.toString();
    }

    /**
     * True when a union variant of the printed type {@code typeText} can be tested by its type: a
     * named type (not generic, whose arguments the runtime erases), and the any type only when the
     * descriptor tests it (every value is one, so its test is a null check). A dotted name counts by
     * its last segment when the descriptor says so.
     *
     * @param typeText the printed type of the variant
     * @return true for a bare named type
     */
    public boolean isPlainVariantType(String typeText) {
        String simple = variantSimpleName && typeText.indexOf('<') < 0 && typeText.indexOf('.') > 0
                ? typeText.substring(typeText.lastIndexOf('.') + 1) : typeText;
        return PLAIN_TYPE.matcher(simple).matches() && (anyVariantTestable || !isAnyVariantType(typeText));
    }

    /**
     * True when an integer with a format the document invents (unixtime, uint32) is a 64-bit integer,
     * for a language whose 32-bit integer is bounded; false when it is a plain 32-bit integer.
     */
    public boolean inventedIntegerFormatIsInt64() {
        return inventedIntegerFormatIsInt64;
    }

    /**
     * True when an object that declares neither properties nor {@code additionalProperties} (a
     * free-form object) is the any type, not a map of any: the language keeps the whole value,
     * whatever JSON it is. An object that declares {@code additionalProperties: true} stays a map.
     */
    public boolean freeFormObjectIsAny() {
        return freeFormObjectIsAny;
    }

    /**
     * True when a free-form object declared as a component of its own stays a map of any where
     * {@link #freeFormObjectIsAny()} makes one written inline the any type.
     */
    public boolean freeFormAliasIsMap() {
        return freeFormAliasIsMap;
    }

    /** True when the printed type of a variant is the any type, which every non-null value is. */
    public boolean isAnyVariantType(String typeText) {
        return typeText.equals(scalarText(TypeNode.ScalarKind.ANY));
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

    /**
     * The prefix a reserved type or file name takes when it differs from the escape of the other
     * names, or null when the one escape applies to every kind.
     */
    @Nullable
    public String typeEscapePrefix() {
        return typeEscapePrefix;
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

    /**
     * The word put before a member or field name that starts with a digit ({@code 2xx} gives
     * {@code N2XX} for a member, {@code n2xx} for a field); a member's is cased like the member.
     */
    public String memberDigitWord() {
        return memberDigitWord;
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
     * Built-ins the SDK's own code names that a model of the same name would shadow, mapped to the
     * spelling that reaches the built-in (C# {@code Task} as {@code global::System.Threading.Tasks.Task}).
     * Unlike {@link #shadowedBuiltins()} the model keeps its name; the built-in is qualified.
     */
    public Map<String, String> qualifiedBuiltins() {
        return qualifiedBuiltins;
    }

    /**
     * True when a property inherited from a {@code $ref} member of an allOf is numbered if it is named
     * like a word the model took for its members (the generic {@code Object} of an inline member).
     * A language for which that name is no clash declares otherwise.
     */
    public boolean composedNamesClaimFields() {
        return composedNamesClaimFields;
    }

    /**
     * True when a field name loses its leading underscores ({@code _id} is {@code id}), because the
     * language refuses or hides a member that starts with one (pydantic registers none). The wire name
     * stays as written.
     */
    public boolean fieldsDropLeadingUnderscore() {
        return fieldsDropLeadingUnderscore;
    }

    /** False when a property may not take the name of its own model (C# CS0542, #308). */
    public boolean memberMayShareTypeName() {
        return memberMayShareTypeName;
    }

    /**
     * True when an enum member is declared beside the models as the enum's type name followed by the
     * member name, so {@code Status} with the member {@code Active} takes the name of a model
     * {@code StatusActive} (Go constants).
     */
    public boolean enumMembersShareTypeScope() {
        return enumMembersShareTypeScope;
    }

    /**
     * The member names a discriminated union hands down to the models that extend it. A property of such
     * a model that has the name takes the suffix {@code Value}; any other model keeps it (D1103).
     */
    public Set<String> unionMembers() {
        return unionMembers;
    }

    /** The member names a model inherits, which a property name may not take. */
    public Set<String> reservedMembers() {
        return reservedMembers;
    }

    /** Field names that are reserved words only in a position a property never takes (Dart {@code type}). */
    public Set<String> unreservedFields() {
        return unreservedFields;
    }

    /** True when a built-in the SDK's templates name is always printed qualified (Dart {@code io.File}). */
    public boolean alwaysQualifyBuiltins() {
        return alwaysQualifyBuiltins;
    }

    /** Enum member names a constant of the same name would duplicate (the members of {@code Enum}). */
    public Set<String> enumMemberClashes() {
        return enumMemberClashes;
    }

    /** The suffix a member of {@link #enumMemberClashes()} takes. */
    public String enumMemberClashSuffix() {
        return enumMemberClashSuffix;
    }

    /** The word a numeric enum member starts with, in the member casing, or null for the shared spelling. */
    @Nullable
    public String numericMemberPrefix() {
        return numericMemberPrefix;
    }

    /** True when a list or a map field is compared by its content, whatever it holds (Dart). */
    public boolean containersCompareByContent() {
        return containersCompareByContent;
    }

    /** True when a {@code uniqueItems} array is a set in a model property only and a list everywhere else (Dart). */
    public boolean setsOnlyInModels() {
        return setsOnlyInModels;
    }

    /** False when a union variant that is a JSON scalar is decoded from its value and is no model member. */
    public boolean primitiveUnionMembers() {
        return primitiveUnionMembers;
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

    /**
     * True when the element default of a nested inline enum names the enum bare ({@code StatusEnum.PLACED}),
     * as its owner's scope allows, where any other nesting language qualifies it ({@code Pet::StatusEnum}).
     */
    public boolean nestedEnumsBareInOwner() {
        return nestedEnumsBareInOwner;
    }

    /**
     * True when a name is reserved if its lower-case spelling is a reserved word ({@code goTo} for
     * {@code goto}), so a name is escaped whatever its case.
     */
    public boolean reservedIgnoresCase() {
        return reservedIgnoresCase;
    }

    /** True when {@code name} is one of {@code words}, compared like {@link #reservedIgnoresCase()} says. */
    public boolean isReserved(Set<String> words, String name) {
        return words.contains(name) || (reservedIgnoresCase && words.contains(name.toLowerCase(Locale.ROOT)));
    }

    /** True when {@code name} is a word a field keeps although the language reserves it. */
    public boolean isUnreservedField(String name) {
        return unreservedFields.contains(name.toLowerCase(Locale.ROOT));
    }

    /** True when an inline enum is nested in its model, so a default names it through the model. */
    public boolean nestsInlineEnums() {
        return nestsInlineEnums;
    }

    /** True when a model's file declares its own inline enums under their owner-prefixed names. */
    public boolean declaresInlineEnumsInOwner() {
        return declaresInlineEnumsInOwner;
    }

    /** The text between a model's name and a type nested in it: {@code .} unless declared ({@code ::} in Ruby). */
    public String nestingSeparator() {
        return nestingSeparator;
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

    /**
     * The openapi-generator type keys ({@code DefaultCodegen.getSchemaType} returns one for every
     * primitive schema) and the scalar kind each one is. A language with a model descriptor gets
     * its type mapping from this table and its scalar texts, so it registers no type itself.
     */
    public static final Map<String, TypeNode.ScalarKind> SCALAR_TYPE_KEYS = Map.ofEntries(
            Map.entry("string", TypeNode.ScalarKind.STRING),
            Map.entry("char", TypeNode.ScalarKind.STRING),
            Map.entry("boolean", TypeNode.ScalarKind.BOOL),
            Map.entry("int", TypeNode.ScalarKind.INT32),
            Map.entry("integer", TypeNode.ScalarKind.INT32),
            Map.entry("long", TypeNode.ScalarKind.INT64),
            Map.entry("short", TypeNode.ScalarKind.INT16),
            Map.entry("float", TypeNode.ScalarKind.FLOAT32),
            Map.entry("double", TypeNode.ScalarKind.FLOAT64),
            Map.entry("number", TypeNode.ScalarKind.NUMBER),
            Map.entry("decimal", TypeNode.ScalarKind.DECIMAL),
            Map.entry("BigDecimal", TypeNode.ScalarKind.DECIMAL),
            Map.entry("date", TypeNode.ScalarKind.DATE),
            Map.entry("DateTime", TypeNode.ScalarKind.DATE_TIME),
            Map.entry("date-time", TypeNode.ScalarKind.DATE_TIME),
            Map.entry("time", TypeNode.ScalarKind.TIME),
            Map.entry("duration", TypeNode.ScalarKind.DURATION),
            Map.entry("ipv4", TypeNode.ScalarKind.IPV4),
            Map.entry("ipv6", TypeNode.ScalarKind.IPV6),
            Map.entry("UUID", TypeNode.ScalarKind.UUID),
            Map.entry("URI", TypeNode.ScalarKind.URI),
            Map.entry("ByteArray", TypeNode.ScalarKind.BYTES),
            Map.entry("byte", TypeNode.ScalarKind.BYTES),
            Map.entry("binary", TypeNode.ScalarKind.BINARY),
            Map.entry("file", TypeNode.ScalarKind.BINARY),
            Map.entry("object", TypeNode.ScalarKind.OBJECT),
            Map.entry("AnyType", TypeNode.ScalarKind.ANY));


    /**
     * The text the language's type mapping gives an openapi-generator type key: the extra type it names,
     * the free-form object it declares for {@code object}, or the text of the kind the key stands for.
     *
     * @return the text, or null when the language maps no text to the key
     */
    @Nullable
    public String typeMappingText(String key) {
        String extra = extraTypes.get(key);
        if (extra != null) {
            return extra;
        }
        if ("object".equals(key) && declaredFreeFormObject() != null) {
            return declaredFreeFormObject();
        }
        TypeNode.ScalarKind kind = SCALAR_TYPE_KEYS.get(key);
        return kind != null && (!kind.optional() || declaresScalar(kind)) ? scalarText(kind) : null;
    }

    /** The type keys in their order, so that the first extra type of a kind is the same one in every run. */
    private static final Map<String, TypeNode.ScalarKind> SORTED_SCALAR_TYPE_KEYS =
            Collections.unmodifiableMap(new java.util.TreeMap<>(SCALAR_TYPE_KEYS));

    /**
     * The text an operation prints for a scalar kind: what the type mapping gives the keys of the kind (an
     * extra type such as Python's {@code AwareDatetime} for a date-time wins over the kind's text).
     */
    public String operationScalarText(TypeNode.ScalarKind kind) {
        if (extraTypes.isEmpty()) {
            return scalarText(kind);
        }
        for (Map.Entry<String, TypeNode.ScalarKind> key : SORTED_SCALAR_TYPE_KEYS.entrySet()) {
            // A binary schema has the type key "file" (its "binary" key is the in-model spelling).
            boolean skip = kind == TypeNode.ScalarKind.BINARY && !"file".equals(key.getKey());
            String over = key.getValue() == kind && !skip ? extraTypes.get(key.getKey()) : null;
            if (over != null) {
                return over;
            }
        }
        return scalarText(kind);
    }

    /** The text an operation prints for an object schema with no properties and no value type. */
    public String freeFormObjectText() {
        String text = typeMappingText("object");
        return text != null ? text : "Object";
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
        ContentEquality rule = contentEquality.get(kind);
        if (rule == null && kind.fallback() != null) {
            return contentEquality(kind.fallback());
        }
        return rule;
    }

    /**
     * The pattern of a tuple of two or more items ({@code {0}} is the items' types joined by a comma
     * and a space), or null when the language declares no tuple syntax.
     */
    @Nullable
    public String tuplePattern() {
        return tuplePattern;
    }

    /** The pattern of a tuple of one item, which the language may spell differently, or null. */
    @Nullable
    public String singleTuplePattern() {
        return singleTuplePattern;
    }

    /**
     * True when a required, non-null field of a reference type is refused at decode when the payload
     * holds an explicit null, because the language cannot enforce it in the type.
     */
    public boolean guardsRequiredReferences() {
        return guardsRequiredReferences;
    }

    /**
     * The literal of a neutral sample value for an item of the given scalar kind, written in the
     * language, or null when the language declares none; a test fixture builds a tuple from them.
     */
    @Nullable
    public String sampleLiteral(TypeNode.ScalarKind kind) {
        return sampleLiterals.get(kind);
    }

    /** The pattern of a sample value of an item with no declared sample ({@code {0}} is its type), or null. */
    @Nullable
    public String sampleDefault() {
        return sampleDefault;
    }

    /**
     * True when a discriminated union is the parent of its variants only if it can claim every one
     * (each an object with no parent of its own that no earlier union claimed); any other discriminated
     * union is a plain union, because a class has one parent.
     */
    public boolean unionOwnsVariants() {
        return unionOwnsVariants;
    }

    /**
     * True when an {@code anyOf} is never the parent of its variants, because the language writes it as a
     * class that holds them and a subclass could not construct it.
     */
    public boolean inclusiveUnionsStandAlone() {
        return inclusiveUnionsStandAlone;
    }

    /** True when a tuple component has no model file: every reference to it is the positional type. */
    public boolean tuplesHaveNoModelFile() {
        return tuplesHaveNoModelFile;
    }

    /**
     * The scalar kinds whose values a payload cannot carry, so no default of one is written: a
     * stream or a file object.
     */
    public Set<TypeNode.ScalarKind> defaultlessKinds() {
        return defaultlessKinds;
    }

    /** The word a language writes before a default that builds a container or a model in a constant place. */
    public boolean bodyAssignsRuntimeDefaults() {
        return bodyAssignsRuntimeDefaults;
    }

    /** The text that goes before a container or model default written as a constant. */
    public String constantPrefix() {
        return constantPrefix;
    }

    /** The calls that make a default a run-time value, which a constant declaration cannot hold. */
    public Set<String> runtimeCalls() {
        return runtimeCalls;
    }

    /** True when the language has a generic type for a tuple of that many elements. */
    public boolean hasGenericTuple(int arity) {
        return arity >= smallestGenericTuple && arity <= largestGenericTuple;
    }

    /** True when a union holds its value behind an indirection, so it ends a recursive edge. */
    public boolean unionsBreakRecursion() {
        return unionsBreakRecursion;
    }

    /** True when the string form of a model prints a secret field ({@code format: password}) as stars. */
    public boolean redactsSecrets() {
        return redactsSecrets;
    }

    /** True when a deprecated field that must be given a value at construction carries no deprecation marker. */
    public boolean obsoleteSkipsRequired() {
        return obsoleteSkipsRequired;
    }

    /** True when a field of the any type may hold null, so it carries the nullable cell whatever its presence. */
    public boolean anyIsNullable() {
        return anyIsNullable;
    }

    /**
     * The pattern of an inline enum's type name ({@code {0}} is the enum's field name, cased as a
     * type, without the {@code Item} a list's item location carries), or null when an inline enum
     * is named after its path like any other model.
     */
    @Nullable
    public String inlineEnumName() {
        return inlineEnumName;
    }

    public boolean qualifiesOwnNestedTypes() {
        return qualifiesOwnNestedTypes;
    }

    /**
     * The annotation line a field whose type is a scalar of {@code kind} on the {@code wire} carries
     * (a serializer the language needs for that scalar), or null when it carries none.
     */
    @Nullable
    public String fieldAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        String line = fieldAnnotations.get(kind + "/" + wire);
        if (line == null && kind.fallback() != null) {
            return fieldAnnotation(kind.fallback(), wire);
        }
        return line;
    }

    /**
     * The annotation line a builder setter of a field whose type is a scalar of {@code kind} on the
     * {@code wire} carries (a deserializer the language needs for that scalar), or null.
     */
    @Nullable
    public String builderAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        String line = builderAnnotations.get(kind + "/" + wire);
        if (line == null && kind.fallback() != null) {
            return builderAnnotation(kind.fallback(), wire);
        }
        return line;
    }

    /**
     * The annotation written before the type of a scalar field of {@code kind} ({@code @Contextual Any}),
     * or null.
     */
    @javax.annotation.Nullable
    public String fieldTypeAnnotation(TypeNode.ScalarKind kind) {
        return fieldTypeAnnotations.get(kind);
    }

    /**
     * The annotation written before the type of a scalar of {@code kind} that is an item of a list or a
     * set, or the value of a map ({@code List<@Contextual OffsetDateTime>}), or null. It sits in the type
     * and not on the field, because a field's own annotation does not reach a type argument.
     */
    @javax.annotation.Nullable
    public String elementAnnotation(TypeNode.ScalarKind kind) {
        return elementAnnotations.get(kind);
    }

    /**
     * The annotation line a builder setter of a list whose items are scalars of {@code kind} on the
     * {@code wire} carries, or null.
     */
    @Nullable
    public String itemAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        String line = itemAnnotations.get(kind + "/" + wire);
        if (line == null && kind.fallback() != null) {
            return itemAnnotation(kind.fallback(), wire);
        }
        return line;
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

    /** The pattern of a list item or map value that may be null, as the language writes it. */
    public String nullableItemPattern() {
        return nullableItemPattern;
    }

    public String mapPattern() {
        return mapPattern;
    }

    /**
     * True when a list of decimals with unique items stays a list, because the language's decimal has
     * no value equality a set could use (a JavaScript Decimal is an object compared by identity).
     */
    public boolean freeFormVariantsAreMaps() {
        return freeFormVariantsAreMaps;
    }

    public boolean uniqueDecimalsAreList() {
        return uniqueDecimalsAreList;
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

    /**
     * The type text of a string format the scalar kinds do not name (for example {@code email}),
     * keyed by the OpenAPI format; a format absent here is its kind's text.
     */
    public Map<String, String> formats() {
        return formats;
    }

    /**
     * The type text of an object schema with no properties and no typed additional properties; a
     * map of the any scalar unless the language declares its own text.
     */
    public String freeFormObject() {
        if (freeFormObject == null && freeFormObjectIsAny) {
            return Objects.requireNonNull(scalars.get(TypeNode.ScalarKind.ANY));
        }
        return freeFormObject != null ? freeFormObject
                : mapPattern.replace("{0}", scalars.get(TypeNode.ScalarKind.ANY));
    }

    /**
     * True when an array of an inline enum is typed as a list of that enum, named after the model
     * that holds it (owner type name, then the enum name), so an element default can name a member.
     */
    public boolean typesInlineEnumArrays() {
        return typesInlineEnumArrays;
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

    /**
     * The cell of a field, given whether it has a schema default. An optional nullable field with a
     * default takes the defaulted cell when the language declares one (D289), and every other field takes
     * the cell of its presence, so a language that declares no defaulted cell is unchanged.
     *
     * @param presence the presence of the field
     * @param defaulted whether the field has a schema default
     * @return the cell the field is printed with
     */
    public FieldCell fieldCell(Presence presence, boolean defaulted) {
        final FieldCell defaultedCell = defaulted ? defaultedFieldCells.get(presence) : null;
        return defaultedCell != null ? defaultedCell : fieldCell(presence);
    }

    /**
     * The name of the type that holds three states in a language that declares one (D460): the same word in each, so
     * the generated documentation reads alike. No model may take it while the option is on.
     */
    public static final String THREE_STATE_TYPE = "PatchValue";

    /** The expression that reads a three-state field's value, or null when it has none, from its name (D460). */
    public String threeStateValue(String name) {
        return threeStateValue.replace("{0}", name);
    }

    /**
     * The cell of a field whose absent, null and set states are apart (D460): the one the language declares,
     * or the cell of an optional nullable field in a language that keeps the states apart without a type.
     */
    public FieldCell threeStateFieldCell() {
        return threeStateFieldCell != null ? threeStateFieldCell : fieldCell(Presence.OPTIONAL_NULLABLE);
    }

    /** True when the model's summary must end in sentence punctuation for the doc linter. */
    public boolean summaryEndsWithPeriod() {
        return summaryEndsWithPeriod;
    }

    /**
     * True when a composition is flattened into the model's properties, so only a oneOf or anyOf
     * union file names, and imports, the composed members.
     */
    public boolean flattensComposition() {
        return flattensComposition;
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

    /**
     * The pattern of a literal kind, or null when the language declares none. An unformatted
     * integer that the language does not type apart takes the pattern of a 64-bit integer.
     */
    @Nullable
    public String literal(Literal.Kind kind) {
        if (kind == Literal.Kind.UNFORMATTED_INTEGER && !literals.containsKey(kind)) {
            return literals.get(Literal.Kind.INT64);
        }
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

    /** Where a run's model files go, when that differs from {@link #dir()} for a configured package. */
    public String folderDir() {
        return folderDir != null ? folderDir : dir;
    }

    /**
     * The directory pattern of an API file. It names the layout placeholders
     * {@code {sourceFolder}}, {@code {packageName}}, {@code {packagePath}},
     * {@code {modulePath}} and {@code {apiPackagePath}}.
     */
    public String apiDir() {
        return apiDir;
    }

    /** The file name pattern; {@code {Name}} is replaced by the file name of the model. */
    public String file() {
        return file;
    }

    /** Maps an identifier printed in a type to the import that provides it. */
    public Map<String, String> importFor() {
        return importFor;
    }

    /** The form of one library import line; {@code {0}} is the import name from {@link #importFor()}. */
    public String importLine() {
        return importLine;
    }

    /** The form of an import of a generated type, or null when a generated type needs none. */
    @javax.annotation.Nullable
    public String generatedImportLine() {
        return generatedImportLine;
    }

    /** Whether the import lines of generated types are ordered by the name they import, not by the line itself. */
    public boolean generatedImportsByName() {
        return generatedImportsByName;
    }

    /** The identifiers the language provides with no import line. */
    public Set<String> builtinTypes() {
        return builtinTypes;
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

    /**
     * The mutable class a collection of a container kind is copied into when a model takes its own
     * copy, or the instantiation class when the language declares none.
     */
    @Nullable
    public String copyClass(Container container) {
        String copy = copyClasses.get(container);
        return copy != null ? copy : instantiations.get(container);
    }

    /** The annotation pattern of a role ({@code {0}} is the wire name), or null when the language has none. */
    @Nullable
    public String annotation(AnnotationRole role) {
        return annotations.get(role);
    }

    /** The type names that are the language's own and never a model. */
    public Set<String> primitives() {
        return primitives;
    }

    /**
     * The types whose values a language compares with its identity operator ({@code ==}) where any
     * other type is compared with {@code equals}: Java's primitives.
     */
    public Set<String> comparedByIdentity() {
        return comparedByIdentity;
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

    /** The default pattern of a string of {@code format}, or null when the language writes it as a plain string. */
    @Nullable
    public String stringFormatDefault(@Nullable String format) {
        return format == null ? null : stringFormatDefaults.get(format);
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
    public boolean inclusiveUnionDefaultNeedsModelVariant() {
        return inclusiveUnionDefaultNeedsModelVariant;
    }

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

    /**
     * True when an enum property's default stays the reference to its member
     * ({@code StatusEnum.PLACED}); false when it is written as the member's wire value.
     */
    public boolean enumDefaultIsMember() {
        return enumDefaultIsMember;
    }

    /**
     * True when a template writes the quotes around a string enum value itself, so the value is
     * handed over escaped but unquoted, while the literals a template prints whole (a server enum
     * constant, a converter case) carry their quotes.
     */
    public boolean enumValuesQuotedByTemplate() {
        return enumValuesQuotedByTemplate;
    }

    /**
     * True when a default written beside a {@code $ref} to an enum (the reference has no default of
     * its own) is the member of that enum the default names.
     */
    public boolean refSiblingEnumDefaultIsMember() {
        return refSiblingEnumDefaultIsMember;
    }

    /**
     * True when an optional container whose schema declares no default has no default in the decided
     * model: the language's own empty-container initializer for it is not laid over the field. A
     * required container keeps it.
     */
    public boolean skipsImplicitContainerDefaults() {
        return skipsImplicitContainerDefaults;
    }

    /**
     * True when the field default the model template prints is the one the shared generator decided
     * (a scalar or an enum member), which replaces the default the base class builds; a container, a
     * model or a union default is still the base class's.
     */
    public boolean decidedDefaults() {
        return decidedDefaults;
    }

    /** True when an array of an inline enum is typed as a list (or set) of the model's enum class and is no enum itself, and a property that is an enum is marked to be declared as its own enum class. */
    public boolean inlineEnumArrays() {
        return inlineEnumArrays;
    }

    /**
     * True when a 64-bit integer enum member is written with the {@code INT64} literal pattern
     * ({@code 1L}); false when the member is the bare number.
     */
    public boolean typedEnumLiterals() {
        return typedEnumLiterals;
    }

    /** The quote a string literal opens with: the first character of the string literal pattern. */
    public char quoteChar() {
        final String pattern = literals.get(Literal.Kind.STRING);
        return pattern == null || pattern.isEmpty() || pattern.startsWith("{0}") ? '"' : pattern.charAt(0);
    }

    /** Escapes a string for the literal of the language's {@code STRING} pattern by the descriptor's rule. */
    public String escapeString(String text) {
        return escapeString(text, stringEscape == StringEscape.ECMASCRIPT ? quoteChar() : quoteOf(literal(Literal.Kind.STRING)));
    }

    /** The quote a string literal pattern wraps its value in: the character before the hole. */
    private static char quoteOf(@Nullable String pattern) {
        if (pattern == null) {
            return '"';
        }
        int hole = pattern.indexOf("{0}");
        return hole > 0 && pattern.charAt(hole - 1) == '\'' ? '\'' : '"';
    }

    /**
     * The whole literal of a string value: the {@code STRING} pattern with the value escaped, or the
     * control pattern with the value escaped as control characters when the value holds one and the
     * language declares a control pattern (a Ruby single-quoted string cannot spell a newline escape).
     */
    public String stringLiteral(@Nullable String text) {
        String value = text == null ? "" : text;
        String pattern = literal(Literal.Kind.STRING);
        if (controlStringPattern != null && hasControlCharacter(value)) {
            return controlStringPattern.replace("{0}", escapeControl(value, quoteOf(controlStringPattern)));
        }
        return pattern == null ? "\"" + escapeString(value) + "\"" : pattern.replace("{0}", escapeString(value));
    }

    /**
     * The text for the inside of a string literal written with {@code quote}, so the literal evaluates to
     * exactly {@code text}. The language's own quote escapes by its rule; the other quote of a language
     * that has a second, interpolating form (the control string pattern) escapes by that form's rule.
     */
    public String stringBody(String text, char quote) {
        if (controlStringPattern != null && quote == quoteOf(controlStringPattern)
                && quote != quoteOf(literal(Literal.Kind.STRING))) {
            return escapeControl(text, quote);
        }
        return escapeString(text, quote);
    }

    /**
     * The text for the inside of a string literal written with the language's own quote, empty for no text.
     * This is the one escape rule of a language: no view or generator writes its own (#594).
     */
    public String stringBody(@Nullable String text) {
        return text == null ? "" : stringBody(text, quoteOf(literal(Literal.Kind.STRING)));
    }

    /**
     * True when a free-form object held inside a container or a variant is written as the declared
     * free-form type, as it is for a field of its own, and not as a map of the any type.
     */
    public boolean freeFormObjectInContainers() {
        return freeFormObjectInContainers;
    }

    /**
     * True when an optional field that is not nullable and has a default is declared with the cell of a
     * required field: its default fills it in, so it is never null (PHP: {@code int $retries = 3}). A
     * reference to a component schema keeps its optional cell, so a caller can still pass null.
     */
    public boolean defaultedTakeRequiredCell() {
        return defaultedTakeRequiredCell;
    }

    /** The text appended to a documentation type to say it may be null ({@code |null}); empty when none. */
    public String docNullSuffix() {
        return docNullSuffix;
    }

    /** The argument of a copy that keeps a field: {@code {0}} is the field's name; empty when the language has none. */
    public String copyKept() {
        return copyKept;
    }

    /** The argument of a copy that replaces a field: {@code {0}} is the field's name. */
    public String copyReplaced() {
        return copyReplaced;
    }

    /** True when an enum of the raw type is backed (its cases carry a value in the declaration). */
    public boolean backedEnumType(String rawType) {
        return backedEnumTypes == null || backedEnumTypes.contains(rawType);
    }

    /** The label and the test of a union variant of the scalar kind, as {@code {label, test}}; null when it has none. */
    @Nullable
    public String[] variantTest(TypeNode.ScalarKind kind) {
        return variantTests.get(kind);
    }

    /** The test of a union variant that is a model, with {@code {0}} for its type; null when none is declared. */
    @Nullable
    public String variantModelTest() {
        return variantModelTest;
    }

    /** True when the language writes a value that holds a control character in a pattern of its own. */
    public boolean hasControlStringPattern() {
        return controlStringPattern != null;
    }

    private static boolean hasControlCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < 0x20 || text.charAt(i) == 0x7F) {
                return true;
            }
        }
        return false;
    }

    /** A control character with no short escape, written by {@link Builder#controlCharacterForm}. */
    private String controlEscape(char c) {
        return controlCharacterForm
                .replace("%02X", String.format(java.util.Locale.ROOT, "%02X", (int) c))
                .replace("%04X", String.format(java.util.Locale.ROOT, "%04X", (int) c));
    }

    private String escapeControl(String text, char quote) {
        StringBuilder out = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == quote) {
                out.append('\\').append(quote);
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20 || c == 0x7F) {
                out.append(controlEscape(c));
            } else if (c == '$' && controlEscapesDollar) {
                out.append("\\$");
            } else if (c == '#' && quote == '"' && !controlEscapesDollar && i + 1 < text.length() && "{$@".indexOf(text.charAt(i + 1)) >= 0) {
                out.append("\\#");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * The text of a whole-number literal with its digits grouped by the language's rule: a run of
     * at least {@link Builder#digitGrouping} digits is written in groups of three joined by the
     * separator ({@code 9_000_000_000}); any other text is returned as it is.
     */
    public String groupDigits(String text) {
        int digits = text.replace("-", "").length();
        if (groupMinDigits <= 0 || digits < groupMinDigits || !INTEGER.matcher(text).matches()) {
            return text;
        }
        StringBuilder grouped = new StringBuilder(text.length() + text.length() / 3);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            grouped.append(c);
            int digitsAfter = text.length() - 1 - i;
            if (c >= '0' && c <= '9' && digitsAfter > 0 && digitsAfter % 3 == 0) {
                grouped.append(groupSeparator);
            }
        }
        return grouped.toString();
    }

    /** Whether a text holds only characters no rule escapes, as nearly every name on the wire does. */
    private static boolean isPlain(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.' || c == ' ';
            if (!plain) {
                return false;
            }
        }
        return true;
    }

    /** Escapes a string for a literal quoted with {@code quote} by the descriptor's rule. */
    public String escapeString(String text, char quote) {
        if (stringReplacements.isEmpty() && isPlain(text)) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean control = stringEscape == StringEscape.CONTROL_CHARACTERS;
            boolean script = stringEscape == StringEscape.ECMASCRIPT;
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == quote) {
                out.append('\\').append(quote);
            } else if (stringEscapesInvisible && Character.getType(c) == Character.FORMAT) {
                out.append(String.format(java.util.Locale.ROOT, "\\u%04X", (int) c));
            } else if (c == '$' && stringEscapesDollar) {
                out.append("\\$");
            } else if (stringEscape != StringEscape.QUOTE_AND_BACKSLASH && c == '\n') {
                out.append("\\n");
            } else if (stringEscape != StringEscape.QUOTE_AND_BACKSLASH && c == '\r') {
                out.append("\\r");
            } else if (stringEscape != StringEscape.QUOTE_AND_BACKSLASH && c == '\t') {
                out.append("\\t");
            } else if (script && (c == 0x2028 || c == 0x2029)) {
                out.append(c == 0x2028 ? "\\u2028" : "\\u2029");
            } else if (control && (c < 0x20 || c == 0x7F)) {
                out.append(controlEscape(c));
            } else {
                out.append(c);
            }
        }
        String escaped = out.toString();
        for (Map.Entry<String, String> replacement : stringReplacements.entrySet()) {
            escaped = escaped.replace(replacement.getKey(), replacement.getValue());
        }
        return escaped;
    }

    /** How a type annotation names a model, or null when annotations are the printed types. */
    @Nullable
    public String annotationReference() {
        return annotationReference;
    }

    /** How a type annotation names an inline enum held directly. */
    public String annotationNestedReference() {
        return annotationNestedReference;
    }

    /** How a type annotation writes one member of an inline enum held in a container. */
    public String annotationEnumMember() {
        return annotationEnumMember;
    }

    /** What joins the members of {@link #annotationEnumMember()}. */
    public String annotationEnumSeparator() {
        return annotationEnumSeparator;
    }

    /**
     * The runtime name of a scalar field, or null when its printed type is enough. A decimal is named
     * only when it is written as a JSON string.
     */
    @Nullable
    public String runtimeScalar(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        if (kind == TypeNode.ScalarKind.DECIMAL && wire != TypeNode.Wire.JSON_STRING) {
            return null;
        }
        return runtimeScalars.get(kind);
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
     * The member names a model class inherits from its base class (pydantic's deprecated methods),
     * plus names its body uses as a type: a field of one of these names is escaped like a reserved
     * word, the wire name kept.
     */
    public Set<String> inheritedMembers() {
        return inheritedMembers;
    }

    /** The type names the language's SDK declares, which a model of the same name must not take. */
    public Set<String> ownTypeNames() {
        return ownTypeNames;
    }

    /** The null literal. */
    public String nullLiteral() {
        return nullLiteral;
    }

    /** The true literal of the language. */
    public String trueLiteral() {
        return trueLiteral;
    }

    /** The false literal of the language. */
    public String falseLiteral() {
        return falseLiteral;
    }

    /**
     * The pattern of a model import statement ({@code {package}}, {@code {file}}, {@code {Name}}),
     * or empty when the language keeps the generator's own import.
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

    /** The type text operations keep for {@code format}. */
    public String modelFormatSource(String format) {
        return Objects.requireNonNull(modelFormatSources.get(format), "no model format " + format);
    }

    /** The type text a model field of {@code format} takes. */
    public String modelFormatType(String format) {
        return Objects.requireNonNull(modelFormatTypes.get(format), "no model format " + format);
    }

    /** How {@code format}'s model type replaces the operation type. */
    public ModelFormatRule modelFormatRule(String format) {
        return Objects.requireNonNull(modelFormatRules.get(format), "no model format " + format);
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
     * The scalar kind the shared model resolver gives a schema of {@code typeKey} with {@code format},
     * or null when the format keeps the kind its type gives it. Only a model reads it: an operation
     * parameter of the same format keeps the text of its type key.
     */
    @Nullable
    public String variantScalarText(TypeNode.ScalarKind kind) {
        return variantScalars.get(kind);
    }

    /**
     * True when an inline enum that is a member of a union is written as the scalar of its values,
     * because the language's runtime resolves a variant by the name of its type and the union's file
     * declares no class for it.
     */
    public boolean inlineEnumVariantsAsScalars() {
        return inlineEnumVariantsAsScalars;
    }

    @Nullable
    public TypeNode.ScalarKind modelFormatScalar(@Nullable String typeKey, @Nullable String format) {
        return format == null || typeKey == null ? null : modelFormatScalars.get(typeKey + "/" + format);
    }

    /**
     * The type of a {@code uniqueItems} array field, {@code {0}} the item, or null when it is a
     * list. A parameter keeps the list spelling.
     */
    @Nullable
    public String uniqueItemsField() {
        return uniqueItemsField;
    }

    /** True when a model default lists the required arguments first, then the optional ones. */
    public boolean requiredArgumentsFirst() {
        return requiredArgumentsFirst;
    }

    /**
     * True when the default of an enum field is its raw literal, which the enum initialiser takes,
     * and an enum with no raw type is given its member instead.
     */
    public boolean rawEnumDefaults() {
        return rawEnumDefaults;
    }

    /** True when an inline enum is declared inside its model, so its type is the model's name and its own. */
    public boolean inlineEnumsInModel() {
        return inlineEnumsInModel;
    }

    /** Type names the language's SDK or standard library owns; a model of that name takes a suffix. */
    public Set<String> suffixedTypeNames() {
        return suffixedTypeNames;
    }

    /** The suffix of a union variant's name when the variant is a list; empty for none. */
    public String variantListSuffix() {
        return variantListSuffix;
    }

    /** The suffix of a union variant's name when the variant is a map; empty for none. */
    public String variantMapSuffix() {
        return variantMapSuffix;
    }

    /** True when a oneOf of values that are not classes is written as a type alias. */
    public boolean aliasesUnionsOfValues() {
        return aliasesUnionsOfValues;
    }

    /**
     * True when a union holds its variants by value, so a cycle through a union is boxed on its
     * field too (the enum and the struct it holds would otherwise have no size).
     */
    public boolean boxesUnionVariants() {
        return boxesUnionVariants;
    }

    /**
     * The spelling of a reserved word: the escape rule, except a word the rule cannot spell (a Rust
     * {@code r#self}), which takes the fallback prefix. Null when the word takes the ordinary rule.
     */
    @Nullable
    public String escapeFallback(String name) {
        return escapeFallbackWords.contains(name) ? escapeFallbackPrefix + name : null;
    }

    /** The scalar kinds whose type cannot be hashed; a model holding one cannot either. */
    public Set<TypeNode.ScalarKind> unhashableScalars() {
        return unhashableScalars;
    }

    /** The containers that cannot be hashed. A {@code uniqueItems} set of an unhashable item is printed as a list. */
    public Set<Container> unhashableContainers() {
        return unhashableContainers;
    }

    /** The scalar kinds with no default value, so a model that requires one has no default value either. */
    public Set<TypeNode.ScalarKind> scalarsWithoutZeroValue() {
        return scalarsWithoutZeroValue;
    }

    /**
     * The suffix of the type name of an inline enum, which is then the owner's name, the field's name
     * and this suffix ({@code PetStatusEnum}); null when the owner's name and the field's name are
     * joined as they are. A list's item enum takes the list field's name.
     */
    @Nullable
    public String inlineEnumTypeSuffix() {
        return inlineEnumTypeSuffix;
    }

    /**
     * The type of an object that declares neither properties nor additionalProperties as the language
     * declares it, or null when the language declares none (the map of any is then kept).
     */
    @Nullable
    public String declaredFreeFormObject() {
        return freeFormObject;
    }

    /**
     * False when the language writes no default for a decimal inside a container default, because
     * its decimal has no literal an element can take (D225); a decimal field's own default is kept.
     */
    public boolean decimalElementDefaults() {
        return decimalElementDefaults;
    }

    /**
     * True when an inline enum named by a location written in capitals ({@code STATUS}) is named as a
     * word ({@code HolderStatusEnum}), as a field is cased; false keeps the capitals.
     */
    public boolean wordedInlineEnumLocations() {
        return wordedInlineEnumLocations;
    }

    /**
     * True when a property is deprecated also when the schema it refers to, or the only real member of
     * its nullable union, is deprecated; false reads the deprecation of the property's own schema only.
     */
    public boolean deprecatedByReference() {
        return deprecatedByReference;
    }

    /** Returns a builder for a descriptor of {@code language}. */
    public static Builder builder(String language) {
        return new Builder(language);
    }

    /** Collects the parts of a descriptor and checks them in {@link #build()}. */
    public static final class Builder {
        private final String language;
        private boolean summaryEndsWithPeriod;
        private boolean flattensComposition;
        private final Map<CasingKind, NamingConvention> casing = new EnumMap<>(CasingKind.class);
        private final Set<String> reserved = new HashSet<>();
        private final Map<CasingKind, Set<String>> reservedByKind = new EnumMap<>(CasingKind.class);
        private final Set<String> forbiddenTypeNames = new HashSet<>();
        private String forbiddenTypePrefix = "";
        private final Map<String, String> typeNameSanitizers = new LinkedHashMap<>();
        private final Map<String, String> fieldNameSanitizers = new LinkedHashMap<>();
        private String listName = "";
        private String setName = "";
        private String mapName = "";
        private final Set<String> primitiveKeywords = new HashSet<>();
        private boolean declaresTypes;
        private final Set<TypeNode.ScalarKind> unionDefaultScalars = new HashSet<>();
        private boolean unionDefaultBareNames;
        private boolean discriminatorDefaultIsLiteral;
        private FieldOrder fieldOrder = FieldOrder.DECLARED;
        private boolean inlineEnumsNamedByOwner;
        private VariantNaming variantNaming = VariantNaming.WIRE_NAME;
        private String variantGenericWord = "";
        private String variantArrayWord = "";
        private boolean variantSimpleName;
        private boolean anyVariantTestable;
        private boolean freeFormObjectIsAny;
        private boolean freeFormAliasIsMap;
        private boolean inventedIntegerFormatIsInt64;
        private boolean erasesContainerItems;
        private String modelReference = "{0}";
        private EscapeRule escape = EscapeRule.SUFFIX;
        private String escapeText = "_";
        @Nullable
        private String typeEscapePrefix;
        private UppercaseNames uppercaseNames = UppercaseNames.APPLY_CASING;
        private final Set<CasingKind> unescaped = EnumSet.noneOf(CasingKind.class);
        private final Map<CasingKind, EscapeRule> escapeByKind = new EnumMap<>(CasingKind.class);
        private final Map<CasingKind, String> escapeTextByKind = new EnumMap<>(CasingKind.class);
        private final Map<CasingKind, Set<String>> takenByKind = new EnumMap<>(CasingKind.class);
        private String digitPrefix = "_";
        private String invalidTypeStart = "";
        private String numberMemberPrefix = "NUMBER_";
        private String memberDigitWord = "n";
        private String typeEscapeWord = "model_";
        private String typeClashPrefix = "";
        private String runtimeClashSuffix = "Model";
        private int maxLength = 255;
        private boolean caseSensitiveFiles = true;
        private final Map<String, String> shadowedBuiltins = new HashMap<>();
        private final Map<String, String> qualifiedBuiltins = new HashMap<>();
        private boolean memberMayShareTypeName = true;
        private boolean enumMembersShareTypeScope;
        private boolean composedNamesClaimFields = true;
        private boolean fieldsDropLeadingUnderscore;
        private final Set<String> reservedMembers = new HashSet<>();
        private final Set<String> unionMembers = new HashSet<>();
        private final Set<String> unreservedFields = new HashSet<>();
        private boolean alwaysQualifyBuiltins;
        private final Set<String> enumMemberClashes = new HashSet<>();
        private String enumMemberClashSuffix = "";
        private final Set<String> reservedEnumMembers = new HashSet<>();
        @Nullable
        private String numericMemberPrefix;
        private boolean primitiveUnionMembers = true;
        private boolean setsOnlyInModels;
        private boolean containersCompareByContent;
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
        private boolean declaresInlineEnumsInOwner;
        private boolean nestedEnumsBareInOwner;
        private boolean reservedIgnoresCase;
        private String nestingSeparator = ".";
        private String packageDefault = "";
        private boolean followsReferencedDefaults;
        private final Map<TypeNode.ScalarKind, String> scalars = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String unformattedInteger;
        private String listPattern = "";
        private String mapPattern = "";
        private String nullableItemPattern = "{0}";
        @Nullable
        private String setPattern;
        private boolean uniqueDecimalsAreList;
        private boolean freeFormVariantsAreMaps;
        private final Map<String, String> extraTypes = new LinkedHashMap<>();
        private final Map<String, String> formats = new HashMap<>();
        @Nullable
        private String freeFormObject;
        private boolean typesInlineEnumArrays;
        private Boxing boxing = Boxing.NONE;
        @Nullable
        private String boxingPattern;
        private final Map<Presence, FieldCell> fieldCells = new EnumMap<>(Presence.class);
        private final Map<Presence, FieldCell> defaultedFieldCells = new EnumMap<>(Presence.class);
        @Nullable
        private FieldCell threeStateFieldCell;
        private String threeStateValue = "{0}";
        private final Map<Presence, String> ifNilableContainer = new EnumMap<>(Presence.class);
        private final Map<Literal.Kind, String> literals = new EnumMap<>(Literal.Kind.class);
        private final Set<Literal.Kind> decimalPoint = EnumSet.noneOf(Literal.Kind.class);
        private String dir = "";
        private String apiDir = "{sourceFolder}/{apiPackagePath}";
        @Nullable private String folderDir;
        private String file = "{Name}";
        private final Map<String, String> importFor = new HashMap<>();
        private String importLine = "{0}";
        @javax.annotation.Nullable
        private String generatedImportLine;
        private boolean generatedImportsByName;
        private final Set<String> builtinTypes = new HashSet<>();
        private final Map<Container, String> containerNames = new EnumMap<>(Container.class);
        private final Map<Container, String> instantiations = new EnumMap<>(Container.class);
        private final Map<Container, String> copyClasses = new EnumMap<>(Container.class);
        private final Map<AnnotationRole, String> annotations = new EnumMap<>(AnnotationRole.class);
        private final Set<String> primitives = new HashSet<>();
        private final Set<String> comparedByIdentity = new HashSet<>();
        private final Map<ImportRole, List<String>> roleImports = new EnumMap<>(ImportRole.class);
        private boolean referencesNameTheModel;
        private ParentForm parentForm = ParentForm.COMPOSITION;
        private boolean discriminatorOnVariant;
        private boolean discriminatorDefaultOptional;
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private final Map<String, String> stringFormatDefaults = new java.util.HashMap<>();
        private String defaultSeparator = ", ";
        private String modelFieldSeparator = "";
        private boolean inclusiveUnionDefaultNeedsModelVariant;
        private StringEscape stringEscape = StringEscape.QUOTE_AND_BACKSLASH;
        @Nullable
        private String tuplePattern;
        @Nullable
        private String singleTuplePattern;
        private boolean guardsRequiredReferences;
        private boolean obsoleteSkipsRequired;
        private boolean redactsSecrets;
        private int smallestGenericTuple = 1;
        private int largestGenericTuple;
        private String constantPrefix = "";
        private final Set<TypeNode.ScalarKind> defaultlessKinds = new HashSet<>();
        private boolean bodyAssignsRuntimeDefaults;
        private Set<String> runtimeCalls = Collections.emptySet();
        private final Map<TypeNode.ScalarKind, String> sampleLiterals = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String sampleDefault;
        private boolean tuplesHaveNoModelFile;
        private boolean unionOwnsVariants;
        private boolean inclusiveUnionsStandAlone;
        private boolean anyIsNullable;
        private boolean stringEscapesDollar;
        private final Map<String, String> stringReplacements = new LinkedHashMap<>();
        @Nullable
        private String annotationReference;
        private String annotationNestedReference = "{0}";
        private String annotationEnumMember = "{0}";
        private String annotationEnumSeparator = " | ";
        private final Map<TypeNode.ScalarKind, String> runtimeScalars = new LinkedHashMap<>();
        private boolean stringEscapesInvisible;
        @Nullable
        private String inlineEnumName;
        private boolean qualifiesOwnNestedTypes;
        @Nullable
        private String controlStringPattern;
        private boolean freeFormObjectInContainers;
        private boolean defaultedTakeRequiredCell;
        private String docNullSuffix = "";
        private String copyKept = "";
        private String copyReplaced = "";
        @Nullable
        private Set<String> backedEnumTypes;
        private final Map<TypeNode.ScalarKind, String[]> variantTests = new EnumMap<>(TypeNode.ScalarKind.class);
        @Nullable
        private String variantModelTest;
        private String controlCharacterForm = "\\u%04X";
        private boolean controlEscapesDollar;
        private int groupMinDigits;
        private String groupSeparator = "_";
        private final Map<Literal.Kind, String> enumRawTypes = new EnumMap<>(Literal.Kind.class);
        private boolean enumDefaultIsMember;
        private boolean refSiblingEnumDefaultIsMember;
        private boolean skipsImplicitContainerDefaults;
        private boolean decidedDefaults;
        private boolean inlineEnumArrays;
        private boolean typedEnumLiterals;
        private boolean enumValuesQuotedByTemplate;
        @Nullable
        private String zeroFloat;
        private EnumMemberSpelling enumMemberSpelling = EnumMemberSpelling.NAME;
        private boolean letterTypeNames;
        private Equality equality = Equality.NONE;
        private Hashing hashing = Hashing.NONE;
        private final Map<TypeNode.ScalarKind, ContentEquality> contentEquality =
                new EnumMap<>(TypeNode.ScalarKind.class);
        private final Map<EqualityRole, String> equalityPatterns = new EnumMap<>(EqualityRole.class);
        private final Map<String, String> fieldAnnotations = new HashMap<>();
        private final Map<String, String> builderAnnotations = new HashMap<>();
        private final Map<String, String> itemAnnotations = new HashMap<>();
        private final Map<TypeNode.ScalarKind, String> elementAnnotations = new EnumMap<>(TypeNode.ScalarKind.class);
        private final Map<TypeNode.ScalarKind, String> fieldTypeAnnotations = new EnumMap<>(TypeNode.ScalarKind.class);
        private ObjectForm objectForm = ObjectForm.CLASS;
        private EnumForm enumForm = EnumForm.NATIVE_ENUM;
        private UnionForm unionForm = UnionForm.SEALED_INTERFACE;
        private final Set<String> inheritedMembers = new HashSet<>();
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
        private final Map<String, TypeNode.ScalarKind> formatScalars = new HashMap<>();
        private final Map<String, TypeNode.ScalarKind> modelFormatScalars = new HashMap<>();
        private final Map<TypeNode.ScalarKind, String> variantScalars = new java.util.EnumMap<>(TypeNode.ScalarKind.class);
        private boolean inlineEnumVariantsAsScalars;
        @Nullable
        private String uniqueItemsField;
        private boolean requiredArgumentsFirst;
        private boolean rawEnumDefaults;
        private boolean inlineEnumsInModel;
        private final Set<String> suffixedTypeNames = new HashSet<>();
        private String variantListSuffix = "";
        private boolean variantContainersSuffixed;
        private boolean unionsBreakRecursion;
        private String variantMapSuffix = "";
        private boolean boxesUnionVariants;
        private final Set<String> escapeFallbackWords = new java.util.HashSet<>();
        private String escapeFallbackPrefix = "";
        private final Set<TypeNode.ScalarKind> unhashableScalars = new java.util.HashSet<>();
        private final Set<Container> unhashableContainers = new java.util.HashSet<>();
        private final Set<TypeNode.ScalarKind> scalarsWithoutZeroValue = new java.util.HashSet<>();
        private boolean aliasesUnionsOfValues;
        @Nullable
        private String inlineEnumTypeSuffix;
        private boolean decimalElementDefaults = true;
        private boolean wordedInlineEnumLocations;
        private boolean deprecatedByReference;

        private NamingConvention operationCasing = NamingConvention.CAMEL_CASE;
        @Nullable
        private NamingConvention parameterCasing;
        @Nullable
        private String operationPrefix;
        @Nullable
        private String operationEscapeSuffix;
        private final Set<String> reservedOperationNames = new HashSet<>();
        private final Set<String> injectedArguments = new HashSet<>();
        private String injectedArgumentSuffix = "Param";
        private boolean escapesReservedParameters;
        private @Nullable String argumentSuffix;
        private boolean keepsVariableNames;
        private final Map<String, String> statusClassNames = new LinkedHashMap<>();
        private final Set<String> reservedFileSuffixes = new HashSet<>();
        private String reservedFileSuffixEscape = "";
        private final Set<String> reservedFileNames = new HashSet<>();
        private String reservedFileNameEscape = "";
        private String docCommentPrefix = "// ";
        private DocText.Escape docLineEscape = DocText.Escape.NONE;
        private DocText.Unescape docProseUnescape = DocText.Unescape.DOUBLE_QUOTED;
        private DocText.Escape docSingleLineEscape = DocText.Escape.NONE;
        private DocText.TagValue docTagValueSpelling = DocText.TagValue.PLAIN;
        private boolean docLineKeepsEdges;
        private ShapeCodec shapeCodec = ShapeCodec.none();

        /** How the language writes the expressions that read and write a value of each shape. */
        public Builder shapeCodec(ShapeCodec codec) {
            this.shapeCodec = codec;
            return this;
        }

        /** A text folded onto one doc comment line keeps the space at its two ends. */
        public Builder docLineKeepsEdges() {
            this.docLineKeepsEdges = true;
            return this;
        }

        /** The continuation marker of a doc comment and how one line of prose is escaped inside it. */
        public Builder docComment(String prefix, DocText.Escape lineEscape) {
            this.docCommentPrefix = prefix;
            this.docLineEscape = lineEscape;
            return this;
        }

        /** How the string-literal escaping of a description is reversed, where it is not the shared way. */
        public Builder docProseUnescape(DocText.Unescape unescape) {
            this.docProseUnescape = unescape;
            return this;
        }

        /** What is escaped in a text folded onto one line. */
        public Builder docSingleLineEscape(DocText.Escape escape) {
            this.docSingleLineEscape = escape;
            return this;
        }

        /** How the value of a doc tag is spelled for the tag parser. */
        public Builder docTagValueSpelling(DocText.TagValue spelling) {
            this.docTagValueSpelling = spelling;
            return this;
        }
        @Nullable
        private NamingConvention clientPropertyCasing;
        private final Set<String> clientPropertySuffixedWords = new HashSet<>();

        /** Cases the client's property for an API group this way instead of in the variable casing. */
        public Builder clientPropertyCasing(NamingConvention convention) {
            this.clientPropertyCasing = convention;
            return this;
        }

        /** Gives the {@code Api} suffix to a client property whose lower-case spelling is one of these words. */
        public Builder clientPropertySuffixedWords(Set<String> words) {
            clientPropertySuffixedWords.addAll(words);
            return this;
        }

        public Builder operationCasing(NamingConvention convention) {
            this.operationCasing = convention;
            return this;
        }

        public Builder parameterCasing(NamingConvention convention) {
            this.parameterCasing = convention;
            return this;
        }

        public Builder operationPrefix(String prefix) {
            this.operationPrefix = prefix;
            return this;
        }

        public Builder operationEscapeSuffix(String suffix) {
            this.operationEscapeSuffix = suffix;
            return this;
        }

        public Builder reservedOperationNames(Set<String> names) {
            reservedOperationNames.addAll(names);
            return this;
        }

        public Builder injectedArguments(String suffix, String... names) {
            this.injectedArgumentSuffix = suffix;
            Collections.addAll(injectedArguments, names);
            return this;
        }

        public Builder statusClassName(String stem, String name) {
            statusClassNames.put(stem, name);
            return this;
        }

        /** The file-name suffixes the build tool gives a meaning to, and what such a name takes. */
        public Builder reservedFileSuffixes(String escape, String... suffixes) {
            this.reservedFileSuffixEscape = Objects.requireNonNull(escape, "escape");
            Collections.addAll(reservedFileSuffixes, suffixes);
            return this;
        }

        public Builder reservedFileNames(String escape, String... names) {
            this.reservedFileNameEscape = Objects.requireNonNull(escape, "escape");
            Collections.addAll(reservedFileNames, names);
            return this;
        }

        public Builder keepsVariableNames() {
            this.keepsVariableNames = true;
            return this;
        }

        /**
         * The suffix a method argument takes in place of a leading underscore, for a language in
         * which a leading underscore marks a variable as unused.
         */
        public Builder argumentSuffix(String suffix) {
            this.argumentSuffix = suffix;
            return this;
        }

        public Builder escapesReservedParameters() {
            this.escapesReservedParameters = true;
            return this;
        }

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

        /**
         * Declares the reserved words of one identifier kind with an escape of its own, in place of
         * the language-wide {@link #escape(EscapeRule, String)}.
         */
        public Builder reservedFor(CasingKind kind, Set<String> words, EscapeRule rule, String text) {
            reservedByKind.put(kind, new HashSet<>(words));
            escapeByKind.put(kind, rule);
            escapeTextByKind.put(kind, Objects.requireNonNull(text, "text"));
            return this;
        }

        /** Declares the names the generated declaration of one kind already holds. */
        public Builder taken(CasingKind kind, Set<String> names) {
            takenByKind.put(kind, new HashSet<>(names));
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
        public Builder fieldNameSanitizer(String regex, String replacement) {
            fieldNameSanitizers.put(regex, replacement);
            return this;
        }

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

        /** Declares that an enum-typed discriminator keeps the quoted wire value as its default. */
        public Builder discriminatorDefaultIsLiteral(boolean literal) {
            this.discriminatorDefaultIsLiteral = literal;
            return this;
        }

        /** Declares that a union default wraps only a branch whose printed type is one bare name. */
        public Builder unionDefaultBareNames(boolean bare) {
            this.unionDefaultBareNames = bare;
            return this;
        }

        /** Declares the scalar kinds whose variant default a union default may wrap. */
        public Builder unionDefaultScalars(Set<TypeNode.ScalarKind> kinds) {
            unionDefaultScalars.addAll(kinds);
            return this;
        }

        /** Declares the order of an object's fields. */
        public Builder fieldOrder(FieldOrder order) {
            this.fieldOrder = Objects.requireNonNull(order, "order");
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

        /** Declares the word a {@code []} in a variant's type text becomes in its name. */
        public Builder variantArrayWord(String word) {
            this.variantArrayWord = Objects.requireNonNull(word, "word");
            return this;
        }

        /** An invented integer format is a 64-bit integer (see {@link ModelDescriptor#inventedIntegerFormatIsInt64()}). */
        public Builder inventedIntegerFormatIsInt64(boolean int64) {
            this.inventedIntegerFormatIsInt64 = int64;
            return this;
        }

        /** Declares that a free-form object is the any type rather than a map of any. */
        public Builder freeFormObjectIsAny(boolean any) {
            this.freeFormObjectIsAny = any;
            return this;
        }

        /** Declares that a free-form component stays a map of any (see {@link ModelDescriptor#freeFormAliasIsMap}). */
        public Builder freeFormAliasIsMap(boolean map) {
            this.freeFormAliasIsMap = map;
            return this;
        }

        /** Declares that a variant of the any type has its own accessors, tested by a null check. */
        public Builder anyVariantTestable(boolean testable) {
            this.anyVariantTestable = testable;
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

        /** Gives a reserved type or file name a prefix of its own, apart from the escape of the other names. */
        public Builder typeEscapePrefix(String prefix) {
            this.typeEscapePrefix = prefix;
            return this;
        }

        /** Declares that a reserved word of {@code kind} is used as it is, without the escape. */
        public Builder unescaped(CasingKind kind) {
            unescaped.add(kind);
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

        public Builder qualifiedBuiltin(String name, String qualified) {
            qualifiedBuiltins.put(name, qualified);
            return this;
        }

        /** Declares that a field name loses its leading underscores. */
        public Builder fieldsDropLeadingUnderscore() {
            this.fieldsDropLeadingUnderscore = true;
            return this;
        }

        /** Declares that the words a model takes for its allOf members do not claim a property's name. */
        public Builder composedNamesDoNotClaimFields() {
            this.composedNamesClaimFields = false;
            return this;
        }

        /** Declares that a property may not take the name of its own model. */
        public Builder forbidsMemberNamedLikeType() {
            this.memberMayShareTypeName = false;
            return this;
        }

        /** An enum member is declared beside the models, its name behind the name of the enum. */
        public Builder enumMembersShareTypeScope() {
            this.enumMembersShareTypeScope = true;
            return this;
        }

        public Builder unreservedFields(Set<String> names) {
            unreservedFields.addAll(names);
            return this;
        }

        public Builder alwaysQualifyBuiltins(boolean always) {
            this.alwaysQualifyBuiltins = always;
            return this;
        }

        public Builder enumMemberClashes(Set<String> names, String suffix) {
            enumMemberClashes.addAll(names);
            this.enumMemberClashSuffix = suffix;
            return this;
        }

        public Builder reservedEnumMembers(Set<String> names) {
            reservedEnumMembers.addAll(names);
            return this;
        }

        public Builder numericMemberPrefix(String prefix) {
            this.numericMemberPrefix = prefix;
            return this;
        }

        public Builder containersCompareByContent(boolean compare) {
            this.containersCompareByContent = compare;
            return this;
        }

        public Builder setsOnlyInModels(boolean only) {
            this.setsOnlyInModels = only;
            return this;
        }

        public Builder primitiveUnionMembers(boolean listed) {
            this.primitiveUnionMembers = listed;
            return this;
        }

        public Builder unionMembers(Set<String> names) {
            unionMembers.addAll(names);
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

        /** Reserved words match whatever the case of the name (see {@link ModelDescriptor#reservedIgnoresCase()}). */
        public Builder reservedIgnoresCase(boolean ignores) {
            this.reservedIgnoresCase = ignores;
            return this;
        }

        public Builder nestedEnumsBareInOwner(boolean bare) {
            this.nestedEnumsBareInOwner = bare;
            return this;
        }

        /**
         * Declares that a model's file declares its own inline enums under their owner-prefixed
         * names, without nesting them in the owner's scope.
         */
        public Builder declaresInlineEnumsInOwner(boolean declared) {
            this.declaresInlineEnumsInOwner = declared;
            return this;
        }

        public Builder nestsInlineEnums(boolean nested) {
            this.nestsInlineEnums = nested;
            return this;
        }

        /** Declares the text between a model's name and a type nested in it. */
        public Builder nestingSeparator(String separator) {
            this.nestingSeparator = Objects.requireNonNull(separator, "separator");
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

        /** Declares how a list item or map value that may be null is written; the default writes it as is. */
        public Builder nullableItem(String pattern) {
            this.nullableItemPattern = pattern;
            return this;
        }

        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        /** A free-form object that is a union variant is the map of the any type, not the declared free-form type. */
        public Builder freeFormVariantsAreMaps(boolean value) {
            this.freeFormVariantsAreMaps = value;
            return this;
        }

        public Builder uniqueDecimalsAreList(boolean value) {
            this.uniqueDecimalsAreList = value;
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

        /**
         * Declares the cell of a field of a presence that has a schema default (D289), such as Go's three-state
         * {@code Nullable[T]} for an optional nullable field. Optional: a language that declares none prints the
         * presence cell for every field.
         */
        public Builder defaultedFieldCell(Presence presence, FieldCell cell) {
            defaultedFieldCells.put(presence, cell);
            return this;
        }

        /**
         * Declares the cell of an optional nullable property of a JSON PATCH body, which holds absent, null and
         * a value apart (D460). Optional: a language that tells the three apart without a type of its own
         * declares none.
         *
         * @param value the expression that reads the value of such a field, or null when it has none, with the
         *     name of the field as its hole
         */
        public Builder threeStateFieldCell(FieldCell cell, String value) {
            threeStateFieldCell = cell;
            threeStateValue = value;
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
         * Declares how defaults are written: a discriminator default on each variant, and an enum field's default as the member.
         */
        public Builder defaultRules(boolean onVariant, boolean enumAsMember) {
            this.discriminatorOnVariant = onVariant;
            this.enumDefaultIsMember = enumAsMember;
            return this;
        }

        public Builder layout(String dir, String file) {
            this.dir = dir;
            this.file = file;
            return this;
        }

        public Builder folderLayout(String dir) {
            this.folderDir = dir;
            return this;
        }

        public Builder apiLayout(String dir) {
            this.apiDir = dir;
            return this;
        }

        public Builder importFor(String identifier, String importName) {
            importFor.put(identifier, importName);
            return this;
        }

        /** Declares the form of one library import line, with {@code {0}} for the import name. */
        public Builder importLine(String pattern) {
            this.importLine = pattern;
            return this;
        }

        /** Declares the form of an import of a generated type; {@code {name}} and {@code {file}} are its name and file. */
        public Builder generatedImportLine(String pattern) {
            this.generatedImportLine = pattern;
            return this;
        }

        /** Orders the import lines of generated types by the name they import, as the language sorts its imports. */
        public Builder generatedImportsByName() {
            this.generatedImportsByName = true;
            return this;
        }

        /** Declares identifiers the language provides with no import line. */
        public Builder builtinTypes(Collection<String> names) {
            builtinTypes.addAll(names);
            return this;
        }

        /** Declares the class a collection of {@code container} is copied into, where it differs from its instantiation. */
        public Builder copyClass(Container container, String copy) {
            copyClasses.put(container, copy);
            return this;
        }

        /** Declares the annotation of a role. */
        public Builder annotation(AnnotationRole role, String pattern) {
            annotations.put(role, pattern);
            return this;
        }

        /** Declares the bare name of a container type that has no instantiation class of its own. */
        public Builder container(Container container, String name) {
            containerNames.put(container, name);
            return this;
        }

        /** Declares the bare name of a container type and the class it is created with. */
        public Builder container(Container container, String name, @Nullable String instantiation) {
            containerNames.put(container, name);
            if (instantiation != null) {
                instantiations.put(container, instantiation);
            }
            return this;
        }

        public Builder zeroFloat(String literal) {
            this.zeroFloat = literal;
            return this;
        }

        public Builder letterTypeNames(boolean value) {
            this.letterTypeNames = value;
            return this;
        }

        public Builder enumMemberSpelling(EnumMemberSpelling spelling) {
            this.enumMemberSpelling = spelling;
            return this;
        }

        public Builder comparedByIdentity(Set<String> names) {
            comparedByIdentity.addAll(names);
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

        /**
         * The default of a string schema of one {@code format}, for a language whose type of that format is
         * not a string ({@code {0}} is the escaped text): {@code '{0}' as UUID}, {@code new Decimal('{0}')}.
         */
        public Builder stringFormatDefault(String format, String pattern) {
            stringFormatDefaults.put(format, pattern);
            return this;
        }

        public Builder defaultSeparator(String separator) {
            this.defaultSeparator = separator;
            return this;
        }

        /**
         * Only an {@code anyOf} with an object or composed variant takes the inclusive union default; an
         * {@code anyOf} of scalars is built as a {@code oneOf} is.
         */
        public Builder inclusiveUnionDefaultNeedsModelVariant(boolean needs) {
            this.inclusiveUnionDefaultNeedsModelVariant = needs;
            return this;
        }

        public Builder modelFieldSeparator(String separator) {
            this.modelFieldSeparator = separator;
            return this;
        }

        /** Declares the type text of one OpenAPI string format the scalar kinds do not name. */
        public Builder format(String format, String text) {
            formats.put(format, text);
            return this;
        }

        /** Declares the type text of a free-form object; without it the object is a map of any. */
        public Builder freeFormObject(String text) {
            this.freeFormObject = text;
            return this;
        }

        /** Declares that an array of an inline enum is a list of that enum, named after its owner. */
        public Builder typesInlineEnumArrays(boolean types) {
            this.typesInlineEnumArrays = types;
            return this;
        }

        /**
         * Declares the pattern a string value that holds a control character is written in, with its
         * control characters escaped: the ordinary pattern cannot spell them (a Ruby single-quoted
         * string has no escape).
         */
        public Builder controlStringPattern(String pattern) {
            this.controlStringPattern = Objects.requireNonNull(pattern, "pattern");
            return this;
        }

        /** Declares that a free-form object inside a container keeps the declared free-form type. */
        public Builder freeFormObjectInContainers(boolean value) {
            this.freeFormObjectInContainers = value;
            return this;
        }

        /** Declares that a defaulted optional field that is not nullable is declared like a required one. */
        public Builder defaultedTakeRequiredCell(boolean take) {
            this.defaultedTakeRequiredCell = take;
            return this;
        }

        /** Declares the text that marks a documentation type as nullable ({@code |null}). */
        public Builder docNullSuffix(String suffix) {
            this.docNullSuffix = Objects.requireNonNull(suffix, "suffix");
            return this;
        }

        /**
         * Declares the argument of a copy for a field it keeps and for the field it replaces; {@code {0}}
         * is the field's name.
         */
        public Builder copyArgumentForms(String kept, String replaced) {
            this.copyKept = Objects.requireNonNull(kept, "kept");
            this.copyReplaced = Objects.requireNonNull(replaced, "replaced");
            return this;
        }

        /** Declares the raw types an enum is backed with; the others are pure enums. Every type is backed by default. */
        public Builder backedEnumTypes(Set<String> types) {
            this.backedEnumTypes = new LinkedHashSet<>(types);
            return this;
        }

        /**
         * Declares the label of a union variant of a scalar kind (the suffix of its factory) and the
         * expression that is true when {@code $value} is one.
         */
        public Builder variantTest(TypeNode.ScalarKind kind, String label, String test) {
            this.variantTests.put(kind, new String[] {label, test});
            return this;
        }

        /** Declares the expression that is true when a value is a union variant that is a model; {@code {0}} is its type. */
        public Builder variantModelTest(String test) {
            this.variantModelTest = Objects.requireNonNull(test, "test");
            return this;
        }

        /**
         * Declares how a control character with no short escape is written in a control string: a
         * {@link String#format} pattern of the character code. The default is {@code \\u%04X}; PHP
         * writes {@code \\x%02X}.
         */
        public Builder controlCharacterForm(String form) {
            this.controlCharacterForm = Objects.requireNonNull(form, "form");
            return this;
        }

        /**
         * Declares that a control string escapes a dollar sign ({@code \$}), the character a PHP
         * double-quoted string interpolates on. It replaces the Ruby rule that escapes a {@code #}
         * before an interpolation opener, which PHP would print as a literal backslash.
         */
        public Builder controlEscapesDollar(boolean escapes) {
            this.controlEscapesDollar = escapes;
            return this;
        }

        /** Declares that a whole number of at least {@code minDigits} digits is grouped by thousands. */
        public Builder digitGrouping(int minDigits, String separator) {
            this.groupMinDigits = minDigits;
            this.groupSeparator = Objects.requireNonNull(separator, "separator");
            return this;
        }

        /** Declares that a string literal escapes an invisible format character (a byte order mark) as a unicode escape. */
        public Builder stringEscapesInvisible(boolean value) {
            this.stringEscapesInvisible = value;
            return this;
        }

        /** Replaces {@code from} with {@code to} in every escaped string body, after the other escapes. */
        public Builder stringReplacement(String from, String to) {
            this.stringReplacements.put(from, to);
            return this;
        }

        /**
         * Declares how a type annotation is written apart from the printed type: a model by
         * {@code reference} ({@code {0}} its name, {@code {module}} the SDK's module), an inline enum held
         * directly by {@code nested}, and one held in a container by its members, each by {@code member},
         * joined with {@code separator}.
         */
        public Builder annotations(String reference, String nested, String member, String separator) {
            this.annotationReference = reference;
            this.annotationNestedReference = nested;
            this.annotationEnumMember = member;
            this.annotationEnumSeparator = separator;
            return this;
        }

        /**
         * Declares the name a runtime codec resolves a scalar field of {@code kind} by, when the printed
         * type does not tell it apart.
         */
        public Builder runtimeScalar(TypeNode.ScalarKind kind, String name) {
            this.runtimeScalars.put(kind, name);
            return this;
        }

        /** Declares that a string literal escapes the dollar sign, as a language with string templates needs. */
        public Builder stringEscapesDollar(boolean value) {
            this.stringEscapesDollar = value;
            return this;
        }

        public Builder stringEscape(StringEscape escape) {
            this.stringEscape = escape;
            return this;
        }

        /** Declares the tuple syntax: {@code multi} for two or more items and {@code single} for one. */
        public Builder tuple(String multi, String single) {
            this.tuplePattern = multi;
            this.singleTuplePattern = single;
            return this;
        }

        /** A required, non-null reference-typed field is checked for an explicit null at decode. */
        public Builder guardsRequiredReferences(boolean value) {
            this.guardsRequiredReferences = value;
            return this;
        }

        /** Declares the sample literal of a scalar kind, for the test fixture of a tuple. */
        public Builder sampleLiteral(TypeNode.ScalarKind kind, String literal) {
            this.sampleLiterals.put(kind, literal);
            return this;
        }

        /** Declares the sample of an item with no sample literal ({@code {0}} is the item's type). */
        public Builder sampleDefault(String pattern) {
            this.sampleDefault = pattern;
            return this;
        }

        /** An anyOf is never the parent of its variants: the language writes it as a type that holds them. */
        public Builder inclusiveUnionsStandAlone(boolean alone) {
            this.inclusiveUnionsStandAlone = alone;
            return this;
        }

        /** A discriminated union is the parent of its variants only when it can claim all of them. */
        public Builder unionOwnsVariants(boolean owns) {
            this.unionOwnsVariants = owns;
            return this;
        }

        /** A tuple component has no model file of its own. */
        public Builder tuplesHaveNoModelFile(boolean none) {
            this.tuplesHaveNoModelFile = none;
            return this;
        }

        /** Declares the scalar kinds whose values a payload cannot carry. */
        public Builder defaultlessKinds(TypeNode.ScalarKind... kinds) {
            defaultlessKinds.addAll(Arrays.asList(kinds));
            return this;
        }

        /**
         * Declares that a constructor takes null for a default computed at run time and assigns the
         * default in its body.
         */
        public Builder bodyAssignsRuntimeDefaults(boolean assigns) {
            this.bodyAssignsRuntimeDefaults = assigns;
            return this;
        }

        /**
         * Declares how a default is written as a constant: {@code prefix} goes before a container or
         * model default, and a default holding one of {@code calls} is not a constant.
         */
        public Builder constantDefaults(String prefix, Set<String> calls) {
            this.constantPrefix = Objects.requireNonNull(prefix, "prefix");
            this.runtimeCalls = new LinkedHashSet<>(calls);
            return this;
        }

        /** The numbers of elements the language's generic tuple types cover; none unless declared. */
        public Builder genericTuples(int smallest, int largest) {
            this.smallestGenericTuple = smallest;
            this.largestGenericTuple = largest;
            return this;
        }

        /** Declares that the string form of a model hides its secret fields. */
        public Builder redactsSecrets(boolean redacts) {
            this.redactsSecrets = redacts;
            return this;
        }

        /** A deprecated field that must be given a value at construction carries no deprecation marker. */
        public Builder obsoleteSkipsRequired(boolean value) {
            this.obsoleteSkipsRequired = value;
            return this;
        }

        public Builder anyIsNullable(boolean value) {
            this.anyIsNullable = value;
            return this;
        }

        /**
         * A nested type is written with its owner's name even inside the owner, for a language that reads type names
         * at run time from outside the class (Ruby's {@code 'Pet::StatusEnum'}).
         */
        public Builder qualifiesOwnNestedTypes(boolean value) {
            this.qualifiesOwnNestedTypes = value;
            return this;
        }

        /** Names an inline enum by its field: the pattern's {@code {0}} is the cased field name. */
        public Builder inlineEnumName(String pattern) {
            this.inlineEnumName = pattern;
            return this;
        }

        public Builder enumRawType(Literal.Kind kind, String text) {
            enumRawTypes.put(kind, text);
            return this;
        }

        public Builder inlineEnumArrays(boolean value) {
            this.inlineEnumArrays = value;
            return this;
        }

        public Builder decidedDefaults(boolean value) {
            this.decidedDefaults = value;
            return this;
        }

        public Builder refSiblingEnumDefaultIsMember(boolean value) {
            this.refSiblingEnumDefaultIsMember = value;
            return this;
        }

        public Builder skipsImplicitContainerDefaults(boolean value) {
            this.skipsImplicitContainerDefaults = value;
            return this;
        }

        public Builder enumDefaultIsMember(boolean value) {
            this.enumDefaultIsMember = value;
            return this;
        }

        /** A template writes the quotes around a string enum value (see {@link ModelDescriptor#enumValuesQuotedByTemplate()}). */
        public Builder enumValuesQuotedByTemplate(boolean value) {
            this.enumValuesQuotedByTemplate = value;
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

        /** Declares the annotation line of a builder setter whose field is a scalar of {@code kind} on {@code wire}. */
        public Builder builderAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire, String line) {
            builderAnnotations.put(kind + "/" + wire, line);
            return this;
        }

        /** Declares the annotation a scalar field of {@code kind} carries in its type. */
        public Builder fieldTypeAnnotation(TypeNode.ScalarKind kind, String annotation) {
            fieldTypeAnnotations.put(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(annotation, "annotation"));
            return this;
        }

        /**
         * Declares the annotation a scalar of {@code kind} carries in the type of a list item, a set item or
         * a map value (see {@link ModelDescriptor#elementAnnotation}).
         */
        public Builder elementAnnotation(TypeNode.ScalarKind kind, String annotation) {
            elementAnnotations.put(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(annotation, "annotation"));
            return this;
        }

        /** Declares the annotation line of a builder setter whose field is a list of scalars of {@code kind} on {@code wire}. */
        public Builder itemAnnotation(TypeNode.ScalarKind kind, TypeNode.Wire wire, String line) {
            itemAnnotations.put(kind + "/" + wire, line);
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

        public Builder inheritedMembers(Set<String> names) {
            inheritedMembers.addAll(names);
            return this;
        }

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

        public Builder forms(ObjectForm object, EnumForm enumeration, UnionForm union) {
            this.objectForm = object;
            this.enumForm = enumeration;
            this.unionForm = union;
            return this;
        }

        /** Declares that a schema of {@code typeKey} with {@code format} is a {@code kind}. */
        public Builder formatScalar(String typeKey, String format, TypeNode.ScalarKind kind) {
            formatScalars.put(typeKey + "/" + format, kind);
            return this;
        }

        /** Declares that a model field of {@code typeKey} with {@code format} is a {@code kind}; operations keep their text. */
        public Builder modelFormatScalar(String typeKey, String format, TypeNode.ScalarKind kind) {
            modelFormatScalars.put(typeKey + "/" + format, kind);
            return this;
        }

        /**
         * Declares the text a union variant of scalar {@code kind} prints, when it differs from the
         * text of a field of that kind (the runtime resolves a variant by its type name).
         */
        public Builder variantScalar(TypeNode.ScalarKind kind, String text) {
            variantScalars.put(kind, text);
            return this;
        }

        public Builder inlineEnumVariantsAsScalars(boolean value) {
            this.inlineEnumVariantsAsScalars = value;
            return this;
        }

        public Builder uniqueItemsField(String pattern) {
            this.uniqueItemsField = pattern;
            return this;
        }

        public Builder requiredArgumentsFirst(boolean first) {
            this.requiredArgumentsFirst = first;
            return this;
        }

        public Builder rawEnumDefaults(boolean raw) {
            this.rawEnumDefaults = raw;
            return this;
        }

        public Builder inlineEnumsInModel(boolean nested) {
            this.inlineEnumsInModel = nested;
            return this;
        }

        public Builder suffixedTypeNames(Set<String> names) {
            suffixedTypeNames.addAll(names);
            return this;
        }

        /** A union holds its value behind an indirection, so no edge into or out of it is boxed. */
        public Builder unionsBreakRecursion() {
            this.unionsBreakRecursion = true;
            return this;
        }

        /**
         * A list type ({@code []T}) or a map type ({@code map[K]V}) is named for its item or value
         * with the list or map suffix after it.
         */
        public Builder variantContainersSuffixed() {
            this.variantContainersSuffixed = true;
            return this;
        }

        /** Declares the suffix a list variant and a map variant add to their union variant name. */
        public Builder variantContainerSuffixes(String list, String map) {
            this.variantListSuffix = list;
            this.variantMapSuffix = map;
            return this;
        }

        public Builder decimalElementDefaults(boolean written) {
            this.decimalElementDefaults = written;
            return this;
        }

        /** Names an inline enum of a capitals location as a word; see {@link #wordedInlineEnumLocations()}. */
        public Builder wordedInlineEnumLocations(boolean worded) {
            this.wordedInlineEnumLocations = worded;
            return this;
        }

        /** Reads deprecation through a reference; see {@link #deprecatedByReference()}. */
        public Builder deprecatedByReference(boolean followed) {
            this.deprecatedByReference = followed;
            return this;
        }

        public Builder inlineEnumTypeSuffix(String suffix) {
            this.inlineEnumTypeSuffix = suffix;
            return this;
        }

        /**
         * A oneOf with no discriminator and a variant that is not a class is a type alias, with no
         * class of its own.
         */
        public Builder aliasesUnionsOfValues(boolean value) {
            this.aliasesUnionsOfValues = value;
            return this;
        }

        /** Declares the words the escape rule cannot spell, and the prefix they take instead. */
        public Builder escapeFallback(Set<String> words, String prefix) {
            escapeFallbackWords.addAll(words);
            this.escapeFallbackPrefix = Objects.requireNonNull(prefix, "prefix");
            return this;
        }

        /** Declares the scalar kinds and containers whose types cannot be hashed. */
        public Builder unhashable(Set<TypeNode.ScalarKind> kinds, Set<Container> containers) {
            unhashableScalars.addAll(kinds);
            unhashableContainers.addAll(containers);
            return this;
        }

        /** Declares the scalar kinds that have no default value. */
        public Builder scalarsWithoutZeroValue(Set<TypeNode.ScalarKind> kinds) {
            scalarsWithoutZeroValue.addAll(kinds);
            return this;
        }

        public Builder boxesUnionVariants(boolean boxes) {
            this.boxesUnionVariants = boxes;
            return this;
        }

        /** Ends every model summary in sentence punctuation. */
        public Builder summaryEndsWithPeriod() {
            this.summaryEndsWithPeriod = true;
            return this;
        }

        /** Declares that a composition is flattened into the model's properties. */
        public Builder flattensComposition() {
            this.flattensComposition = true;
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
            for (Map.Entry<CasingKind, String> e : escapeTextByKind.entrySet()) {
                requireText(e.getValue(), "escapeText of " + e.getKey());
            }
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                if (kind.fallback() == null && !kind.optional()) {
                    requireText(scalars.get(kind), "scalar " + kind);
                }
            }
            if (equalityPatterns.containsKey(EqualityRole.FIELD_EQUALS)) {
                for (EqualityRole role : new EqualityRole[] {EqualityRole.FIELD_EQUALS, EqualityRole.FIELD_HASH,
                        EqualityRole.STRUCTURAL_EQUALS, EqualityRole.STRUCTURAL_HASH}) {
                    requireText(equalityPatterns.get(role), "equality pattern " + role);
                }
                if (contentEquality.containsValue(ContentEquality.IDENTITY)) {
                    requireText(equalityPatterns.get(EqualityRole.CONTENT_EQUALS), "equality pattern CONTENT_EQUALS");
                    requireText(equalityPatterns.get(EqualityRole.CONTENT_HASH), "equality pattern CONTENT_HASH");
                }
            } else if (contentEquality.containsValue(ContentEquality.IDENTITY)) {
                for (EqualityRole role : EqualityRole.values()) {
                    if (role != EqualityRole.FIELD_EQUALS && role != EqualityRole.FIELD_HASH
                            && role != EqualityRole.SHADOWED_FIELD
                            && role != EqualityRole.STRUCTURAL_EQUALS && role != EqualityRole.STRUCTURAL_HASH) {
                        requireText(equalityPatterns.get(role), "equality pattern " + role);
                    }
                }
            }
            for (Map.Entry<String, String> e : formats.entrySet()) {
                requireText(e.getValue(), "format " + e.getKey());
            }
            if (freeFormObject != null) {
                requireText(freeFormObject, "freeFormObject");
            }
            requireHole(listPattern, "list");
            requireHole(mapPattern, "map");
            requireHole(nullableItemPattern, "nullable item");
            if (qualifiedReference != null) {
                requireHole(qualifiedReference, "qualified reference");
            }
            requireText(emptyEnumMember, "emptyEnumMember");
            if (setPattern != null) {
                requireHole(setPattern, "set");
            }
            if (tuplePattern != null) {
                requireHole(tuplePattern, "tuple");
            }
            if (singleTuplePattern != null) {
                requireHole(singleTuplePattern, "single tuple");
            }
            if (inlineEnumName != null) {
                requireHole(inlineEnumName, "inline enum name");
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
            for (FieldCell cell : defaultedFieldCells.values()) {
                requireHole(cell.type(), "defaulted field cell");
            }
            if (threeStateFieldCell != null) {
                requireHole(threeStateFieldCell.type(), "three-state field cell");
                requireHole(threeStateValue, "three-state value");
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
            if (!unionDefaultScalars.isEmpty() && !defaultForms.containsKey(DefaultForm.UNION)) {
                throw new IllegalStateException(language + ": unionDefaultScalars needs the UNION default form");
            }
            for (Map.Entry<Literal.Kind, String> e : literals.entrySet()) {
                requireHole(e.getValue(), "literal " + e.getKey());
            }
            for (Map.Entry<DefaultForm, String> e : defaultForms.entrySet()) {
                if (e.getKey() != DefaultForm.NULL && e.getKey() != DefaultForm.EMPTY_SET
                        && e.getKey() != DefaultForm.EMPTY_MAP && !isDatePartForm(e.getKey(), e.getValue())) {
                    // A form takes its numbered parts in order and may leave the first out: an Elixir
                    // enum member is ":{1}" because the atom does not name its enum.
                    requireAnyHole(e.getValue(), "default form " + e.getKey());
                }
            }
            requireHole(enumClause, "enum clause");
            if (!modelImport.isEmpty() && !modelImport.contains("{Name}")) {
                throw new IllegalStateException(language + ": model import pattern must contain {Name}");
        }
            if (uniqueItemsField != null) {
                requireHole(uniqueItemsField, "unique items field");
            }
            if (!enumMemberClashes.isEmpty()) {
                requireText(enumMemberClashSuffix, "enumMemberClashSuffix");
            }
            if (!file.contains("{Name}")) {
                throw new IllegalStateException(language + ": file pattern must contain {Name}");
            }
            return new ModelDescriptor(this);
        }

        /**
         * True when a date pattern names its parts instead of the ISO text: {@code {1}}, {@code {2}}
         * and {@code {3}} are the year, month and day of a {@code DATE}, and {@code {1}} the epoch
         * seconds of a {@code DATE_TIME}.
         */
        private static boolean isDatePartForm(DefaultForm form, String pattern) {
            return (form == DefaultForm.DATE || form == DefaultForm.DATE_TIME) && pattern.contains("{1}");
        }

        private void requireText(@Nullable String value, String what) {
            if (value == null || value.isEmpty()) {
                throw new IllegalStateException(language + ": " + what + " is missing");
            }
        }

        private void requireAnyHole(@Nullable String pattern, String what) {
            if (pattern == null || !NUMBERED_HOLE.matcher(pattern).matches()) {
                throw new IllegalStateException(language + ": " + what + " pattern must contain a numbered hole");
            }
        }

        private void requireHole(@Nullable String pattern, String what) {
            if (pattern == null || !pattern.contains("{0}")) {
                throw new IllegalStateException(language + ": " + what + " pattern must contain {0}");
            }
        }
    }
}
