package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
     * type and the joined {@code MODEL_FIELD}s, each of which takes a field name and its value;
     * {@code NULL} is the null literal.
     */
    public enum DefaultForm {
        NULL,
        ENUM_MEMBER,
        DATE,
        DATE_TIME,
        EMPTY_CONTAINER,
        LIST,
        SET,
        MAP,
        MAP_ENTRY,
        MODEL,
        MODEL_FIELD,
        /**
         * A union default: {@code {0}} is the union type, {@code {1}} the index of the matched
         * branch, {@code {2}} the branch type and {@code {3}} the branch's own literal.
         */
        UNION
    }

    /** The order of an object's fields (catalogue row 25). */
    public enum FieldOrder {
        /** The declared order. */
        DECLARED,
        /** The declared order, with every field that has a default moved last. */
        DEFAULT_VALUE_LAST,
        /**
         * As {@code DEFAULT_VALUE_LAST}, and a field whose {@code $ref} carries a sibling enum
         * default (F866) also counts as defaulted, applied once more after the discriminator
         * children are defaulted, so it is the final order (an Elixir {@code defstruct} takes its
         * plain atoms first and its {@code key: default} pairs last).
         */
        STRUCT_DEFAULT_LAST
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

    /** How an enum declaration spells a member's identifier. */
    public enum EnumMemberSpelling {
        /** The member name as the name pipeline made it. */
        NAME,
        /** The member name in lower case (an Elixir atom). */
        LOWER_CASE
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
    private final UppercaseNames uppercaseNames;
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
    private final Map<Container, String> containerNames;
    private final Map<Container, String> instantiations;
    private final Set<String> primitives;
    private final Map<ImportRole, List<String>> roleImports;
    private final boolean referencesNameTheModel;
    private final ParentForm parentForm;
    private final boolean discriminatorOnVariant;
    private final Map<DefaultForm, String> defaultForms;
    private final String defaultSeparator;
    private final StringEscape stringEscape;
    private final Map<Literal.Kind, String> enumRawTypes;
    private final boolean inlineEnumDefaults;
    private final boolean enumDefaultIsMember;
    private final Set<String> reservedEnumMembers;
    @Nullable
    private final String setPattern;
    private final FieldOrder fieldOrder;
    @Nullable
    private final String zeroFloat;
    private final boolean discriminatorDefaultOnVariant;
    private final EnumMemberSpelling enumMemberSpelling;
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
        this.uppercaseNames = b.uppercaseNames;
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
        this.containerNames = Collections.unmodifiableMap(new EnumMap<>(b.containerNames));
        this.instantiations = Collections.unmodifiableMap(new EnumMap<>(b.instantiations));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.roleImports = Collections.unmodifiableMap(new EnumMap<>(b.roleImports));
        this.referencesNameTheModel = b.referencesNameTheModel;
        this.parentForm = b.parentForm;
        this.discriminatorOnVariant = b.discriminatorOnVariant;
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.defaultSeparator = b.defaultSeparator;
        this.stringEscape = b.stringEscape;
        this.enumRawTypes = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTypes));
        this.inlineEnumDefaults = b.inlineEnumDefaults;
        this.enumDefaultIsMember = b.enumDefaultIsMember;
        this.reservedEnumMembers = Collections.unmodifiableSet(new HashSet<>(b.reservedEnumMembers));
        this.setPattern = b.setPattern;
        this.fieldOrder = b.fieldOrder;
        this.zeroFloat = b.zeroFloat;
        this.discriminatorDefaultOnVariant = b.discriminatorDefaultOnVariant;
        this.enumMemberSpelling = b.enumMemberSpelling;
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

    /** How a field name written only in capitals is cased. */
    public UppercaseNames uppercaseNames() {
        return uppercaseNames;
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

    /** The text of a scalar kind, or the text of its fallback when the descriptor declares none. */
    public String scalarText(TypeNode.ScalarKind kind) {
        String text = scalars.get(kind);
        if (text == null && kind.fallback() != null) {
            return scalarText(kind.fallback());
        }
        return Objects.requireNonNull(text, "no text for " + kind);
    }

    /** True when the descriptor declares a text for {@code kind} itself, without a fallback. */
    public boolean declaresScalar(TypeNode.ScalarKind kind) {
        return scalars.containsKey(kind);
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

    /** The text between the elements of a list, set or map default. */
    public String defaultSeparator() {
        return defaultSeparator;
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
     * The names an enum type declares itself (an all-values function, a values constant), which a
     * member may not take; a member that would is numbered like a duplicate.
     */
    public Set<String> reservedEnumMembers() {
        return reservedEnumMembers;
    }

    /**
     * The pattern of a {@code uniqueItems} array ({@code {0}} is the item), or null when the
     * language writes it as its list.
     */
    @Nullable
    public String setPattern() {
        return setPattern;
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

    /** The order of an object's fields; {@code DECLARED} unless declared. */
    public FieldOrder fieldOrder() {
        return fieldOrder;
    }

    /**
     * True when each variant of a discriminated union defaults its discriminator property to its
     * own value, and the property stays as required as the schema says. {@link
     * #discriminatorOnVariant()} implies the default as well.
     */
    public boolean discriminatorDefaultOnVariant() {
        return discriminatorDefaultOnVariant;
    }

    /** How an enum declaration spells a member's identifier; {@code NAME} unless declared. */
    public EnumMemberSpelling enumMemberSpelling() {
        return enumMemberSpelling;
    }

    /** Escapes a string for a double-quoted literal by the descriptor's rule. */
    public String escapeString(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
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
     * variant's discriminator property defaults to that value and is not a required argument.
     */
    public boolean discriminatorOnVariant() {
        return discriminatorOnVariant;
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
        private UppercaseNames uppercaseNames = UppercaseNames.APPLY_CASING;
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
        private final Map<Container, String> containerNames = new EnumMap<>(Container.class);
        private final Map<Container, String> instantiations = new EnumMap<>(Container.class);
        private final Set<String> primitives = new HashSet<>();
        private final Map<ImportRole, List<String>> roleImports = new EnumMap<>(ImportRole.class);
        private boolean referencesNameTheModel;
        private ParentForm parentForm = ParentForm.COMPOSITION;
        private boolean discriminatorOnVariant;
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private String defaultSeparator = ", ";
        private StringEscape stringEscape = StringEscape.QUOTE_AND_BACKSLASH;
        private final Map<Literal.Kind, String> enumRawTypes = new EnumMap<>(Literal.Kind.class);
        private boolean inlineEnumDefaults;
        private boolean enumDefaultIsMember;
        private final Set<String> reservedEnumMembers = new HashSet<>();
        private EnumMemberSpelling enumMemberSpelling = EnumMemberSpelling.NAME;
        @Nullable
        private String setPattern;
        private FieldOrder fieldOrder = FieldOrder.DECLARED;
        @Nullable
        private String zeroFloat;
        private boolean discriminatorDefaultOnVariant;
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

        public Builder uppercaseNames(UppercaseNames rule) {
            this.uppercaseNames = rule;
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

        /** Declares the bare name of a container type that has no instantiation class of its own. */
        public Builder container(Container container, String name) {
            containerNames.put(container, name);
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

        public Builder parentForm(ParentForm form) {
            this.parentForm = form;
            return this;
        }

        public Builder discriminatorOnVariant(boolean value) {
            this.discriminatorOnVariant = value;
            return this;
        }

        public Builder reservedEnumMembers(Set<String> names) {
            reservedEnumMembers.addAll(names);
            return this;
        }

        public Builder zeroFloat(String literal) {
            this.zeroFloat = literal;
            return this;
        }

        public Builder fieldOrder(FieldOrder order) {
            this.fieldOrder = order;
            return this;
        }

        public Builder discriminatorDefaultOnVariant(boolean value) {
            this.discriminatorDefaultOnVariant = value;
            return this;
        }

        /** Declares the pattern of a {@code uniqueItems} array; {@code {0}} is the item. */
        public Builder set(String pattern) {
            this.setPattern = pattern;
            return this;
        }

        public Builder enumMemberSpelling(EnumMemberSpelling spelling) {
            this.enumMemberSpelling = spelling;
            return this;
        }

        public Builder referencesNameTheModel(boolean value) {
            this.referencesNameTheModel = value;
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
                if (kind.fallback() == null && !kind.optional()) {
                    requireText(scalars.get(kind), "scalar " + kind);
                }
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
