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
     * The forms of a default value the language writes with a pattern. The placeholders are
     * {@code {0}} and {@code {1}}; a list of elements, entries or arguments is joined with
     * {@code ", "} before it fills its placeholder.
     */
    public enum DefaultForm {
        /** {@code {0}} the enum type, {@code {1}} the member. */
        ENUM_MEMBER,
        /** {@code {0}} the ISO date. */
        DATE,
        /** {@code {0}} the ISO date-time with its offset. */
        DATE_TIME,
        /** {@code {0}} the plain decimal digits. */
        DECIMAL,
        /** {@code {0}} the item type, {@code {1}} the elements. */
        LIST,
        /** {@code {0}} the item type, {@code {1}} the elements of a {@code uniqueItems} array. */
        SET,
        /** {@code {0}} the value type, {@code {1}} the entries. */
        MAP,
        /** {@code {0}} the key literal, {@code {1}} the value literal. */
        MAP_ENTRY,
        /** {@code {0}} the model type, {@code {1}} the arguments. */
        OBJECT,
        /** {@code {0}} the field name, {@code {1}} the value literal. */
        OBJECT_ARGUMENT,
        /** {@code {0}} the discriminator value a child model defaults to. */
        DISCRIMINATOR,
        /**
         * {@code {0}} the union type, {@code {1}} the matched scalar branch's type in field casing (its
         * constructor), {@code {2}} the branch's literal. Only a branch of a JSON scalar (a string,
         * an integer, a number or a boolean) has such a constructor.
         */
        UNION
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
    private final Set<String> reservedMembers;
    private final Set<String> unreservedFields;
    private final boolean memberMayShareTypeName;
    private final boolean alwaysQualifyBuiltins;
    private final String typeClashPrefix;
    private final Set<String> typeClashes;
    private final Set<String> enumMemberClashes;
    private final String enumMemberClashSuffix;
    private final Set<String> reservedEnumMembers;
    @Nullable
    private final String numericMemberPrefix;
    private final String setPattern;
    private final Map<String, String> typeKeys;
    private final Set<String> primitives;
    private final Set<String> numericTypes;
    private final Map<DefaultForm, String> defaultForms;
    private final boolean discriminatorDefaultOnChildren;
    private final boolean inlineEnumDefaults;
    private final boolean primitiveUnionMembers;
    private final boolean inlineEnumsNamedByModel;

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
        this.reservedMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedMembers));
        this.unreservedFields = Collections.unmodifiableSet(new HashSet<>(b.unreservedFields));
        this.memberMayShareTypeName = b.memberMayShareTypeName;
        this.alwaysQualifyBuiltins = b.alwaysQualifyBuiltins;
        this.typeClashPrefix = b.typeClashPrefix;
        this.typeClashes = Collections.unmodifiableSet(new HashSet<>(b.typeClashes));
        this.enumMemberClashes = Collections.unmodifiableSet(new HashSet<>(b.enumMemberClashes));
        this.enumMemberClashSuffix = b.enumMemberClashSuffix;
        this.reservedEnumMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedEnumMembers));
        this.numericMemberPrefix = b.numericMemberPrefix;
        this.setPattern = b.setPattern;
        this.typeKeys = Collections.unmodifiableMap(new HashMap<>(b.typeKeys));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.numericTypes = Collections.unmodifiableSet(new HashSet<>(b.numericTypes));
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.discriminatorDefaultOnChildren = b.discriminatorDefaultOnChildren;
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.primitiveUnionMembers = b.primitiveUnionMembers;
        this.inlineEnumsNamedByModel = b.inlineEnumsNamedByModel;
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

    /**
     * The member names a model's own body declares (a method, an annotation, a built-in type it
     * names), so a field of the same name takes the next numeric suffix.
     */
    public Set<String> reservedMembers() {
        return reservedMembers;
    }

    /** Reserved words a field may still take unescaped, because the language allows them there. */
    public Set<String> unreservedFields() {
        return unreservedFields;
    }

    /** False when a member may not carry the name of its enclosing type, so it takes a suffix. */
    public boolean memberMayShareTypeName() {
        return memberMayShareTypeName;
    }

    /** True when a shadowed built-in is always written qualified, not only when a model shadows it. */
    public boolean alwaysQualifyBuiltins() {
        return alwaysQualifyBuiltins;
    }

    /** The prefix a model takes when its name is one of {@link #typeClashes()}. */
    public String typeClashPrefix() {
        return typeClashPrefix;
    }

    /** The core type names a model may not take, so it takes {@link #typeClashPrefix()}. */
    public Set<String> typeClashes() {
        return typeClashes;
    }

    /** Enum member names every enum inherits, so a member of that name takes a suffix. */
    public Set<String> enumMemberClashes() {
        return enumMemberClashes;
    }

    /** The suffix a member named like an inherited enum member takes. */
    public String enumMemberClashSuffix() {
        return enumMemberClashSuffix;
    }

    /** Names the generated enum declares itself, so a member of that name takes the next number. */
    public Set<String> reservedEnumMembers() {
        return reservedEnumMembers;
    }

    /**
     * The prefix of a numeric enum member, written before the lowercased value, or null for the
     * shared upper-case spelling ({@code NUMBER_1}).
     */
    @Nullable
    public String numericMemberPrefix() {
        return numericMemberPrefix;
    }

    /**
     * The pattern of a {@code uniqueItems} array, {@code {0}} the item, or empty when the language
     * writes it as a list.
     */
    public String setPattern() {
        return setPattern;
    }

    /**
     * The text of each openapi-generator type key that is not a scalar kind (for example
     * {@code time}, {@code duration} and the container names {@code array} and {@code map}).
     */
    public Map<String, String> typeKeys() {
        return typeKeys;
    }

    /** The type names the language treats as primitives, not as models. */
    public Set<String> primitives() {
        return primitives;
    }

    /** The type names of numbers, whose enum values are written as bare literals. */
    public Set<String> numericTypes() {
        return numericTypes;
    }

    /** The pattern of a default form, or null when the language writes no default of that form. */
    @Nullable
    public String defaultForm(DefaultForm form) {
        return defaultForms.get(form);
    }

    /**
     * Fills a default form's pattern: each {@code {n}} is replaced by argument {@code n} in one pass,
     * so a brace that is not a placeholder (a Dart set literal's {@code {}}) is printed as it is.
     *
     * @return the filled pattern, or null when the language declares no pattern for the form
     */
    @Nullable
    public String fillDefault(DefaultForm form, String... arguments) {
        String pattern = defaultForms.get(form);
        if (pattern == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(pattern.length());
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            int close = pattern.indexOf('}', i);
            if (c == '{' && close == i + 2 && Character.isDigit(pattern.charAt(i + 1))) {
                out.append(arguments[pattern.charAt(i + 1) - '0']);
                i = close + 1;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** True when a child of a discriminated parent defaults its discriminator to its own value. */
    public boolean discriminatorDefaultOnChildren() {
        return discriminatorDefaultOnChildren;
    }

    /** True when an element of a container default may name a member of an inline enum. */
    public boolean inlineEnumDefaults() {
        return inlineEnumDefaults;
    }

    /**
     * False when a union's list of model members leaves out its primitive members, because the
     * language declares no model for them (Dart decodes a scalar variant from its JSON value).
     */
    public boolean primitiveUnionMembers() {
        return primitiveUnionMembers;
    }

    /**
     * True when an inline enum's type is named after the model that declares it as well as its
     * property ({@code PetStatusEnum}), so two models' inline enums never share one name (#309).
     */
    public boolean inlineEnumsNamedByModel() {
        return inlineEnumsNamedByModel;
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
        private final Set<String> reservedMembers = new HashSet<>();
        private final Set<String> unreservedFields = new HashSet<>();
        private boolean memberMayShareTypeName = true;
        private boolean alwaysQualifyBuiltins;
        private String typeClashPrefix = "";
        private final Set<String> typeClashes = new HashSet<>();
        private final Set<String> enumMemberClashes = new HashSet<>();
        private String enumMemberClashSuffix = "";
        private final Set<String> reservedEnumMembers = new HashSet<>();
        @Nullable
        private String numericMemberPrefix;
        private String setPattern = "";
        private final Map<String, String> typeKeys = new HashMap<>();
        private final Set<String> primitives = new HashSet<>();
        private final Set<String> numericTypes = new HashSet<>();
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private boolean discriminatorDefaultOnChildren;
        private boolean inlineEnumDefaults;
        private boolean primitiveUnionMembers = true;
        private boolean inlineEnumsNamedByModel;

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

        public Builder reservedMembers(Set<String> names) {
            reservedMembers.addAll(names);
            return this;
        }

        public Builder unreservedFields(Set<String> names) {
            unreservedFields.addAll(names);
            return this;
        }

        public Builder memberMayShareTypeName(boolean may) {
            this.memberMayShareTypeName = may;
            return this;
        }

        public Builder alwaysQualifyBuiltins(boolean always) {
            this.alwaysQualifyBuiltins = always;
            return this;
        }

        public Builder typeClashes(String prefix, Set<String> names) {
            this.typeClashPrefix = prefix;
            typeClashes.addAll(names);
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

        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        public Builder typeKey(String key, String text) {
            typeKeys.put(key, text);
            return this;
        }

        public Builder primitives(Set<String> names) {
            primitives.addAll(names);
            return this;
        }

        public Builder numericTypes(Set<String> names) {
            numericTypes.addAll(names);
            return this;
        }

        public Builder defaultForm(DefaultForm form, String pattern) {
            defaultForms.put(form, pattern);
            return this;
        }

        public Builder discriminatorDefaultOnChildren(boolean onChildren) {
            this.discriminatorDefaultOnChildren = onChildren;
            return this;
        }

        public Builder inlineEnumDefaults(boolean rendered) {
            this.inlineEnumDefaults = rendered;
            return this;
        }

        public Builder primitiveUnionMembers(boolean listed) {
            this.primitiveUnionMembers = listed;
            return this;
        }

        public Builder inlineEnumsNamedByModel(boolean named) {
            this.inlineEnumsNamedByModel = named;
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
            if (!setPattern.isEmpty()) {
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
            if (!typeClashes.isEmpty()) {
                requireText(typeClashPrefix, "typeClashPrefix");
            }
            if (!enumMemberClashes.isEmpty()) {
                requireText(enumMemberClashSuffix, "enumMemberClashSuffix");
            }
            for (Map.Entry<DefaultForm, String> e : defaultForms.entrySet()) {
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
