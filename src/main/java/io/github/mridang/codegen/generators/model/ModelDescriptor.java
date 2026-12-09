package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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

    /** How an object names its parent (S4, catalogue row 17). */
    public enum ParentForm {
        NONE,
        EXTENDS,
        SEALED_SUBTYPE,
        COMPOSITION
    }

    /**
     * The default literals that are not a scalar {@link Literal.Kind}: a native date, a member of a
     * referenced enum, a model built from its fields, and the array and map containers (D225). Each
     * pattern names its parts {@code {0}} and {@code {1}}; see {@link ModelDescriptor#defaultLiteral}.
     */
    public enum DefaultForm {
        /** {@code {0}} is the ISO date. */
        DATE,
        /** {@code {0}} is the ISO date-time with its offset. */
        DATE_TIME,
        /** {@code {0}} is the enum type, {@code {1}} the member name. */
        ENUM_MEMBER,
        /** {@code {0}} is the model type, {@code {1}} the joined {@link #MODEL_FIELD} parts. */
        MODEL,
        /** {@code {0}} is the field name, {@code {1}} its literal. */
        MODEL_FIELD,
        /** {@code {0}} is the joined element literals. */
        ARRAY,
        /** {@code {0}} is the joined {@link #MAP_ENTRY} parts. */
        MAP,
        /** {@code {0}} is the key literal, {@code {1}} the value literal. */
        MAP_ENTRY,
        /** {@code {0}} is the escaped text of a {@code format: uri} string. */
        URI,
        /** {@code {0}} is the plain digits of a {@code format: float} number. */
        FLOAT32,
        /**
         * {@code {0}} is the enum type of a discriminator field, {@code {1}} the member whose wire
         * value is the child's mapping name; without it the discriminator default stays a string.
         */
        DISCRIMINATOR_MEMBER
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
    private final String mapPattern;
    private final Boxing boxing;
    @Nullable
    private final String boxingPattern;
    private final Map<Presence, FieldCell> fieldCells;
    private final Map<Presence, String> ifNilableContainer;
    private final Map<Literal.Kind, String> literals;
    private final String dir;
    private final String file;
    private final Map<String, String> importFor;
    private final Equality equality;
    private final Hashing hashing;
    private final ObjectForm objectForm;
    private final EnumForm enumForm;
    private final UnionForm unionForm;
    private final boolean fieldsEscapeReserved;
    private final boolean memberMayShareTypeName;
    private final Set<String> reservedMembers;
    private final String emptyEnumMember;
    private final boolean casesNumericMembers;
    @Nullable
    private final String qualifiedReference;
    private final Map<String, String> generatorTypes;
    private final Set<String> primitives;
    private final Map<String, String> instantiation;
    @Nullable
    private final String setPattern;
    @Nullable
    private final String arrayTemplate;
    @Nullable
    private final String mapTemplate;
    @Nullable
    private final String mapKey;
    @Nullable
    private final String mapDefaultValue;
    private final Set<String> numericTypes;
    private final ParentForm parent;
    private final Map<DefaultForm, String> defaultPatterns;
    private final String defaultSeparator;
    private final boolean inlineEnumDefaults;
    private final boolean discriminatorDefaults;
    private final boolean discriminatorOptional;
    private final boolean keepsEnumMemberDefaults;
    private final boolean nestsInlineEnums;
    private final String packageDefault;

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
        this.mapPattern = b.mapPattern;
        this.boxing = b.boxing;
        this.boxingPattern = b.boxingPattern;
        this.fieldCells = Collections.unmodifiableMap(new EnumMap<>(b.fieldCells));
        this.ifNilableContainer = Collections.unmodifiableMap(new EnumMap<>(b.ifNilableContainer));
        this.literals = Collections.unmodifiableMap(new EnumMap<>(b.literals));
        this.dir = b.dir;
        this.file = b.file;
        this.importFor = Collections.unmodifiableMap(new HashMap<>(b.importFor));
        this.equality = b.equality;
        this.hashing = b.hashing;
        this.objectForm = b.objectForm;
        this.enumForm = b.enumForm;
        this.unionForm = b.unionForm;
        this.fieldsEscapeReserved = b.fieldsEscapeReserved;
        this.memberMayShareTypeName = b.memberMayShareTypeName;
        this.reservedMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedMembers));
        this.emptyEnumMember = b.emptyEnumMember;
        this.casesNumericMembers = b.casesNumericMembers;
        this.qualifiedReference = b.qualifiedReference;
        this.generatorTypes = Collections.unmodifiableMap(new LinkedHashMap<>(b.generatorTypes));
        this.primitives = Collections.unmodifiableSet(new LinkedHashSet<>(b.primitives));
        this.instantiation = Collections.unmodifiableMap(new LinkedHashMap<>(b.instantiation));
        this.setPattern = b.setPattern;
        this.arrayTemplate = b.arrayTemplate;
        this.mapTemplate = b.mapTemplate;
        this.mapKey = b.mapKey;
        this.mapDefaultValue = b.mapDefaultValue;
        this.numericTypes = Collections.unmodifiableSet(new HashSet<>(b.numericTypes));
        this.parent = b.parent;
        this.defaultPatterns = Collections.unmodifiableMap(new EnumMap<>(b.defaultPatterns));
        this.defaultSeparator = b.defaultSeparator;
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.discriminatorDefaults = b.discriminatorDefaults;
        this.discriminatorOptional = b.discriminatorOptional;
        this.keepsEnumMemberDefaults = b.keepsEnumMemberDefaults;
        this.nestsInlineEnums = b.nestsInlineEnums;
        this.packageDefault = b.packageDefault;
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

    public String mapPattern() {
        return mapPattern;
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

    /** False when a field name that is a reserved word is kept as it is (its casing makes it legal). */
    public boolean fieldsEscapeReserved() {
        return fieldsEscapeReserved;
    }

    /** False when a field may not take the name of the model that holds it (C# CS0542). */
    public boolean memberMayShareTypeName() {
        return memberMayShareTypeName;
    }

    /** Member names every model already has, which a field takes only with a numeric suffix. */
    public Set<String> reservedMembers() {
        return reservedMembers;
    }

    /** The name of the enum member whose wire value is the empty string. */
    public String emptyEnumMember() {
        return emptyEnumMember;
    }

    /** True when a numeric enum member name ({@code NUMBER_1}) takes the enum-member casing too. */
    public boolean casesNumericMembers() {
        return casesNumericMembers;
    }

    /**
     * The spelling of a reference to a model named like a shadowed built-in, {@code {0}} the model
     * name, or null when a reference keeps the plain name. Layout placeholders such as
     * {@code {package}} are filled by the generator.
     */
    @Nullable
    public String qualifiedReference() {
        return qualifiedReference;
    }

    /** The type text of each openapi-generator type and format key ({@code integer}, {@code date-time}). */
    public Map<String, String> generatorTypes() {
        return generatorTypes;
    }

    /** The type texts that are primitives of the language and need no import. */
    public Set<String> primitives() {
        return primitives;
    }

    /** The concrete type a container key ({@code array}, {@code map}) is instantiated as. */
    public Map<String, String> instantiation() {
        return instantiation;
    }

    /** The pattern of a {@code uniqueItems} array, {@code {0}} the item, or null when it is a list. */
    @Nullable
    public String setPattern() {
        return setPattern;
    }

    /** The {@link String#format} template of an array declaration: container, then item. */
    @Nullable
    public String arrayTemplate() {
        return arrayTemplate;
    }

    /** The {@link String#format} template of a map declaration: container, key, then value. */
    @Nullable
    public String mapTemplate() {
        return mapTemplate;
    }

    /** The key type text of a map, or null when the generator default applies. */
    @Nullable
    public String mapKey() {
        return mapKey;
    }

    /** The value type text of a map with no declared values, or null when the default applies. */
    @Nullable
    public String mapDefaultValue() {
        return mapDefaultValue;
    }

    /** The type texts of the numeric types, whose enum members are bare literals. */
    public Set<String> numericTypes() {
        return numericTypes;
    }

    /** How an object names its discriminator parent. */
    public ParentForm parent() {
        return parent;
    }

    /** The pattern of a default form, or null when the language writes no such default. */
    @Nullable
    public String defaultPattern(DefaultForm form) {
        return defaultPatterns.get(form);
    }

    /**
     * The default literal of a form with its parts filled in, or null when the language declares
     * no pattern for it. The parts are filled in one pass, so a part that contains a placeholder is
     * printed as it is.
     */
    @Nullable
    public String defaultLiteral(DefaultForm form, String... parts) {
        String pattern = defaultPatterns.get(form);
        return pattern == null ? null : fill(pattern, parts);
    }

    /** The text that joins the elements, entries and fields of a container or model default. */
    public String defaultSeparator() {
        return defaultSeparator;
    }

    /** True when an array of an inline enum is typed as a list of it, so an element default is written. */
    public boolean inlineEnumDefaults() {
        return inlineEnumDefaults;
    }

    /** True when a discriminator child sets its discriminator field to its mapping name by default. */
    public boolean discriminatorDefaults() {
        return discriminatorDefaults;
    }

    /** True when a defaulted discriminator field is taken out of the required fields. */
    public boolean discriminatorOptional() {
        return discriminatorOptional;
    }

    /** True when an enum field default stays the member reference ({@code StatusEnum.Placed}). */
    public boolean keepsEnumMemberDefaults() {
        return keepsEnumMemberDefaults;
    }

    /** True when an inline enum is declared inside its model, so it is named through the model. */
    public boolean nestsInlineEnums() {
        return nestsInlineEnums;
    }

    /** The package the {@code {package}} placeholder names when none is configured. */
    public String packageDefault() {
        return packageDefault;
    }

    /** Replaces {@code {0}}, {@code {1}} and so on in one pass; any other text is kept. */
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
        private String mapPattern = "";
        private Boxing boxing = Boxing.NONE;
        @Nullable
        private String boxingPattern;
        private final Map<Presence, FieldCell> fieldCells = new EnumMap<>(Presence.class);
        private final Map<Presence, String> ifNilableContainer = new EnumMap<>(Presence.class);
        private final Map<Literal.Kind, String> literals = new EnumMap<>(Literal.Kind.class);
        private String dir = "";
        private String file = "{Name}";
        private final Map<String, String> importFor = new HashMap<>();
        private Equality equality = Equality.NONE;
        private Hashing hashing = Hashing.NONE;
        private ObjectForm objectForm = ObjectForm.CLASS;
        private EnumForm enumForm = EnumForm.NATIVE_ENUM;
        private UnionForm unionForm = UnionForm.SEALED_INTERFACE;
        private boolean fieldsEscapeReserved = true;
        private boolean memberMayShareTypeName = true;
        private final Set<String> reservedMembers = new HashSet<>();
        private String emptyEnumMember = "EMPTY";
        private boolean casesNumericMembers;
        @Nullable
        private String qualifiedReference;
        private final Map<String, String> generatorTypes = new LinkedHashMap<>();
        private final Set<String> primitives = new LinkedHashSet<>();
        private final Map<String, String> instantiation = new LinkedHashMap<>();
        @Nullable
        private String setPattern;
        @Nullable
        private String arrayTemplate;
        @Nullable
        private String mapTemplate;
        @Nullable
        private String mapKey;
        @Nullable
        private String mapDefaultValue;
        private final Set<String> numericTypes = new HashSet<>();
        private ParentForm parent = ParentForm.NONE;
        private final Map<DefaultForm, String> defaultPatterns = new EnumMap<>(DefaultForm.class);
        private String defaultSeparator = ", ";
        private boolean inlineEnumDefaults;
        private boolean discriminatorDefaults;
        private boolean discriminatorOptional;
        private boolean keepsEnumMemberDefaults;
        private boolean nestsInlineEnums;
        private String packageDefault = "";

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

        /** Keeps a field name that is a reserved word, for a casing that makes every keyword legal. */
        public Builder keepsReservedFieldNames() {
            this.fieldsEscapeReserved = false;
            return this;
        }

        /** Forbids a field named like the model that holds it; such a field takes a suffix. */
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

        /** Gives a numeric enum member name the enum-member casing too ({@code NUMBER_1} is {@code Number1}). */
        public Builder casesNumericMembers() {
            this.casesNumericMembers = true;
            return this;
        }

        public Builder qualifiedReference(String pattern) {
            this.qualifiedReference = pattern;
            return this;
        }

        public Builder generatorType(String key, String text) {
            generatorTypes.put(key, text);
            return this;
        }

        public Builder primitives(Set<String> texts) {
            primitives.addAll(texts);
            return this;
        }

        public Builder instantiation(String key, String text) {
            instantiation.put(key, text);
            return this;
        }

        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        /** The {@link String#format} templates of array and map declarations, with the map key and fallback value. */
        public Builder generatorContainers(String array, String map, String key, String defaultValue) {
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

        public Builder parent(ParentForm form) {
            this.parent = form;
            return this;
        }

        public Builder defaultPattern(DefaultForm form, String pattern) {
            defaultPatterns.put(form, pattern);
            return this;
        }

        public Builder defaultSeparator(String separator) {
            this.defaultSeparator = separator;
            return this;
        }

        /** Writes an element default of an array of an inline enum (D225). */
        public Builder inlineEnumDefaults() {
            this.inlineEnumDefaults = true;
            return this;
        }

        /** Sets a discriminator child's discriminator field to its mapping name, out of the required fields. */
        public Builder discriminatorDefaults(boolean optional) {
            this.discriminatorDefaults = true;
            this.discriminatorOptional = optional;
            return this;
        }

        public Builder packageDefault(String name) {
            this.packageDefault = name;
            return this;
        }

        /** Declares an inline enum inside its model, so a reference names it through the model. */
        public Builder nestsInlineEnums() {
            this.nestsInlineEnums = true;
            return this;
        }

        /** Keeps an enum field default as the member reference. */
        public Builder keepsEnumMemberDefaults() {
            this.keepsEnumMemberDefaults = true;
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
            if (!file.contains("{Name}")) {
                throw new IllegalStateException(language + ": file pattern must contain {Name}");
            }
            if (setPattern != null) {
                requireHole(setPattern, "set");
            }
            if (qualifiedReference != null) {
                requireHole(qualifiedReference, "qualified reference");
            }
            for (Map.Entry<DefaultForm, String> e : defaultPatterns.entrySet()) {
                requireHole(e.getValue(), "default " + e.getKey());
            }
            requireText(emptyEnumMember, "emptyEnumMember");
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
