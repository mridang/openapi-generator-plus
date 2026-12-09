package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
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
     * The forms of a default value that is not a plain literal. Each is a pattern: ENUM_MEMBER takes
     * the enum reference {@code {0}} and the member {@code {1}}; DATE and DATE_TIME the ISO text
     * {@code {0}}; LIST, SET and MAP the joined elements {@code {0}}; MAP_ENTRY the key {@code {0}}
     * and the value {@code {1}}; MODEL the model reference {@code {0}} and the joined arguments
     * {@code {1}}; MODEL_ARGUMENT the field name {@code {0}} and the value {@code {1}}; UNION the
     * union type {@code {0}} and the variant's literal {@code {1}}.
     */
    public enum DefaultForm {
        ENUM_MEMBER,
        DATE,
        DATE_TIME,
        LIST,
        SET,
        MAP,
        MAP_ENTRY,
        MODEL,
        MODEL_ARGUMENT,
        UNION,
        /** The default of a discriminator on a variant: {@code {0}} is the mapping value. */
        DISCRIMINATOR
    }

    /** The order of an object's fields (catalogue row 25). */
    public enum FieldOrder {
        DECLARED,
        DEFAULT_VALUE_LAST,
        STRUCT_DEFAULT_LAST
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
    private final Map<String, String> extraTypes;
    private final String listName;
    private final String setName;
    private final String mapName;
    private final Set<String> primitiveKeywords;
    private final boolean declaresTypes;
    private final Map<DefaultForm, String> defaultForms;
    private final Set<TypeNode.ScalarKind> unionDefaultScalars;
    private final boolean inlineEnumDefaults;
    private final FieldOrder fieldOrder;
    private final boolean discriminatorOnVariant;
    private final boolean discriminatorDefaultOptional;
    private final boolean inlineEnumsNamedByOwner;
    private final boolean erasesContainerItems;
    private final String modelReference;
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
        this.extraTypes = Collections.unmodifiableMap(new LinkedHashMap<>(b.extraTypes));
        this.listName = b.listName;
        this.setName = b.setName;
        this.mapName = b.mapName;
        this.primitiveKeywords = Collections.unmodifiableSet(new HashSet<>(b.primitiveKeywords));
        this.declaresTypes = b.declaresTypes;
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.unionDefaultScalars = Collections.unmodifiableSet(b.unionDefaultScalars.isEmpty()
                ? EnumSet.noneOf(TypeNode.ScalarKind.class) : EnumSet.copyOf(b.unionDefaultScalars));
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.fieldOrder = b.fieldOrder;
        this.discriminatorOnVariant = b.discriminatorOnVariant;
        this.discriminatorDefaultOptional = b.discriminatorDefaultOptional;
        this.inlineEnumsNamedByOwner = b.inlineEnumsNamedByOwner;
        this.erasesContainerItems = b.erasesContainerItems;
        this.modelReference = b.modelReference;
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

    /**
     * The text of each source type that has no {@link TypeNode.ScalarKind} (a time of day, a
     * duration, a file, a free-form object), keyed by the source type name.
     */
    public Map<String, String> extraTypes() {
        return extraTypes;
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

    /** The pattern of a default form, or null when the language writes no such default. */
    @Nullable
    public String defaultForm(DefaultForm form) {
        return defaultForms.get(form);
    }

    /** The scalar kinds whose variant default a union default may wrap with {@link DefaultForm#UNION}. */
    public Set<TypeNode.ScalarKind> unionDefaultScalars() {
        return unionDefaultScalars;
    }

    /** True when an element default of an inline enum is written as a member of the enum. */
    public boolean inlineEnumDefaults() {
        return inlineEnumDefaults;
    }

    /** The order of an object's fields. */
    public FieldOrder fieldOrder() {
        return fieldOrder;
    }

    /** True when each variant of a discriminated union carries its mapping value as the discriminator default. */
    public boolean discriminatorOnVariant() {
        return discriminatorOnVariant;
    }

    /**
     * True when a discriminator that has a default is not a required parameter, so it follows the
     * required parameters of a constructor.
     */
    public boolean discriminatorDefaultOptional() {
        return discriminatorDefaultOptional;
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
        private final Map<String, String> extraTypes = new LinkedHashMap<>();
        private String listName = "";
        private String setName = "";
        private String mapName = "";
        private final Set<String> primitiveKeywords = new HashSet<>();
        private boolean declaresTypes;
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private final Set<TypeNode.ScalarKind> unionDefaultScalars = new HashSet<>();
        private boolean inlineEnumDefaults;
        private FieldOrder fieldOrder = FieldOrder.DECLARED;
        private boolean discriminatorOnVariant;
        private boolean discriminatorDefaultOptional;
        private boolean inlineEnumsNamedByOwner;
        private boolean erasesContainerItems;
        private String modelReference = "{0}";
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

        /** Declares the text of a source type that has no scalar kind. */
        public Builder extraType(String sourceType, String text) {
            extraTypes.put(sourceType, text);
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

        /** Declares the pattern of a default form. */
        public Builder defaultForm(DefaultForm form, String pattern) {
            defaultForms.put(form, pattern);
            return this;
        }

        /** Declares the scalar kinds whose variant default a union default may wrap. */
        public Builder unionDefaultScalars(Set<TypeNode.ScalarKind> kinds) {
            unionDefaultScalars.addAll(kinds);
            return this;
        }

        /** Declares that an element default of an inline enum is written as a member of the enum. */
        public Builder inlineEnumDefaults(boolean enabled) {
            this.inlineEnumDefaults = enabled;
            return this;
        }

        /** Declares the order of an object's fields. */
        public Builder fieldOrder(FieldOrder order) {
            this.fieldOrder = Objects.requireNonNull(order, "order");
            return this;
        }

        /**
         * Declares how a discriminator is spelled on a variant: whether it carries the mapping value
         * as its default, and whether a defaulted discriminator is an optional parameter.
         */
        public Builder discriminator(boolean onVariant, boolean defaultOptional) {
            this.discriminatorOnVariant = onVariant;
            this.discriminatorDefaultOptional = defaultOptional;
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
            requireHole(modelReference, "modelReference");
            if (erasesContainerItems) {
                requireText(listName, "listName");
                requireText(setName, "setName");
                requireText(mapName, "mapName");
            }
            for (Map.Entry<DefaultForm, String> e : defaultForms.entrySet()) {
                requireHole(e.getValue(), "default form " + e.getKey());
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
