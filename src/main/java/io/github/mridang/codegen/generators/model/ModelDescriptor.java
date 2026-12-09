package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
     * The spelling of a default that is built from parts: a container, a model or union constructor,
     * or an enum member. A language that declares no pattern for a form writes no default of it.
     */
    public enum DefaultForm {
        /** A list; {@code {0}} is the elements joined by the separator. */
        LIST,
        /** A non-empty {@code uniqueItems} list; {@code {0}} is the elements joined by the separator. */
        SET,
        /** An empty {@code uniqueItems} list, printed as it is. */
        EMPTY_SET,
        /** A map; {@code {0}} is the entries joined by the separator. */
        MAP,
        /** One map entry; {@code {0}} is the key literal and {@code {1}} the value literal. */
        MAP_ENTRY,
        /** A model built from some of its fields; {@code {0}} is the type, {@code {1}} the arguments. */
        OBJECT,
        /** One argument of an object default; {@code {0}} is the field name, {@code {1}} its literal. */
        ARGUMENT,
        /** A member of an enum; {@code {0}} is the enum type, {@code {1}} the member name. */
        ENUM_MEMBER,
        /** A union holding one variant; {@code {0}} is the union type, {@code {1}} the variant literal. */
        UNION,
        /** The text between two elements, entries or arguments, printed as it is. */
        SEPARATOR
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
    private final Set<String> inheritedMembers;
    private final Set<String> classScopeNames;
    private final Set<String> ownTypeNames;
    private final Map<String, String> typeMappings;
    private final Set<String> primitives;
    private final Set<String> numericTypes;
    private final String setPattern;
    private final String nullLiteral;
    private final String trueLiteral;
    private final String falseLiteral;
    private final String modelImport;
    private final Map<Literal.Kind, String> enumRawTypes;
    private final String enumClause;
    private final String enumClauseWithoutRawType;
    private final boolean inlineEnumsNamedByOwner;
    private final Map<DefaultForm, String> defaultForms;
    private final boolean discriminatorOnVariant;
    private final Map<String, String> modelFormatSources;
    private final Map<String, String> modelFormatTypes;
    private final Map<String, ModelFormatRule> modelFormatRules;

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
        this.inheritedMembers = Collections.unmodifiableSet(new HashSet<>(b.inheritedMembers));
        this.classScopeNames = Collections.unmodifiableSet(new HashSet<>(b.classScopeNames));
        this.ownTypeNames = Collections.unmodifiableSet(new HashSet<>(b.ownTypeNames));
        this.typeMappings = Collections.unmodifiableMap(new LinkedHashMap<>(b.typeMappings));
        this.primitives = Collections.unmodifiableSet(new HashSet<>(b.primitives));
        this.numericTypes = Collections.unmodifiableSet(new HashSet<>(b.numericTypes));
        this.setPattern = b.setPattern;
        this.nullLiteral = b.nullLiteral;
        this.trueLiteral = b.trueLiteral;
        this.falseLiteral = b.falseLiteral;
        this.modelImport = b.modelImport;
        this.enumRawTypes = Collections.unmodifiableMap(new EnumMap<>(b.enumRawTypes));
        this.enumClause = b.enumClause;
        this.enumClauseWithoutRawType = b.enumClauseWithoutRawType;
        this.inlineEnumsNamedByOwner = b.inlineEnumsNamedByOwner;
        this.defaultForms = Collections.unmodifiableMap(new EnumMap<>(b.defaultForms));
        this.discriminatorOnVariant = b.discriminatorOnVariant;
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

    /**
     * The type text of each openapi-generator type key (a type such as {@code string} or a format
     * such as {@code date-time}), in declared order. It is finer than the scalar kinds: it is the text
     * an operation and a model property print for the key, before any model-only refinement.
     */
    public Map<String, String> typeMappings() {
        return typeMappings;
    }

    /** The type names that are the language's own and never a generated model. */
    public Set<String> primitives() {
        return primitives;
    }

    /** The type names that hold a number, so an enum of one of them prints bare literals. */
    public Set<String> numericTypes() {
        return numericTypes;
    }

    /** The pattern of a {@code uniqueItems} list, or the list pattern when the language declares none. */
    public String setPattern() {
        return setPattern.isEmpty() ? listPattern : setPattern;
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

    /** The raw type an enum of a literal kind declares, or the empty string when it takes none. */
    public String enumRawType(Literal.Kind kind) {
        String text = enumRawTypes.get(kind);
        return text == null ? "" : text;
    }

    /**
     * The base clause of an enum declaration: the {@code enumClause} pattern with the raw type as
     * {@code {0}}, or the clause without a raw type when the kind declares none.
     */
    public String enumClause(Literal.Kind kind) {
        String raw = enumRawType(kind);
        return raw.isEmpty() ? enumClauseWithoutRawType : enumClause.replace("{0}", raw);
    }

    /**
     * True when an inline enum is named after its owning model as well as its field ({@code
     * <Model><Field>Enum}), so an element default names that class.
     */
    public boolean inlineEnumsNamedByOwner() {
        return inlineEnumsNamedByOwner;
    }

    /** The pattern of a default form, or null when the language writes no default of that form. */
    @Nullable
    public String defaultForm(DefaultForm form) {
        return defaultForms.get(form);
    }

    /**
     * True when each variant of a discriminated union carries the discriminator as a field whose
     * default is its own mapping value, so a caller need not set the tag.
     */
    public boolean discriminatorOnVariant() {
        return discriminatorOnVariant;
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
        private final Set<String> inheritedMembers = new HashSet<>();
        private final Set<String> classScopeNames = new HashSet<>();
        private final Set<String> ownTypeNames = new HashSet<>();
        private final Map<String, String> typeMappings = new LinkedHashMap<>();
        private final Set<String> primitives = new HashSet<>();
        private final Set<String> numericTypes = new HashSet<>();
        private String setPattern = "";
        private String nullLiteral = "null";
        private String trueLiteral = "true";
        private String falseLiteral = "false";
        private String modelImport = "";
        private final Map<Literal.Kind, String> enumRawTypes = new EnumMap<>(Literal.Kind.class);
        private String enumClause = "{0}";
        private String enumClauseWithoutRawType = "";
        private boolean inlineEnumsNamedByOwner;
        private final Map<DefaultForm, String> defaultForms = new EnumMap<>(DefaultForm.class);
        private boolean discriminatorOnVariant;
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

        /** Declares the type text of one openapi-generator type key; later keys keep their order. */
        public Builder typeMapping(String key, String text) {
            typeMappings.put(key, text);
            return this;
        }

        /** Declares the type names that are the language's own and never a model. */
        public Builder primitives(Set<String> names) {
            primitives.addAll(names);
            return this;
        }

        /** Declares the type names that hold a number. */
        public Builder numericTypes(Set<String> names) {
            numericTypes.addAll(names);
            return this;
        }

        /** Declares the pattern of a {@code uniqueItems} list. */
        public Builder set(String pattern) {
            this.setPattern = pattern;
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

        /** Declares the raw type of an enum of a literal kind. */
        public Builder enumRawType(Literal.Kind kind, String text) {
            enumRawTypes.put(kind, text);
            return this;
        }

        /** Declares the enum base clause, with ({@code {0}} the raw type) and without a raw type. */
        public Builder enumClause(String withRawType, String withoutRawType) {
            this.enumClause = withRawType;
            this.enumClauseWithoutRawType = withoutRawType;
            return this;
        }

        /** Declares that an inline enum is named after its owning model and its field. */
        public Builder inlineEnumsNamedByOwner(boolean named) {
            this.inlineEnumsNamedByOwner = named;
            return this;
        }

        /** Declares the pattern of one default form. */
        public Builder defaultForm(DefaultForm form, String pattern) {
            defaultForms.put(form, pattern);
            return this;
        }

        /** Declares that each variant of a discriminated union carries its own tag as a default. */
        public Builder discriminatorOnVariant(boolean onVariant) {
            this.discriminatorOnVariant = onVariant;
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
            requireText(escapeText, "escapeText");
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                requireText(scalars.get(kind), "scalar " + kind);
            }
            requireHole(listPattern, "list");
            requireHole(mapPattern, "map");
            if (!setPattern.isEmpty()) {
                requireHole(setPattern, "set");
            }
            requireText(nullLiteral, "nullLiteral");
            requireText(trueLiteral, "trueLiteral");
            requireText(falseLiteral, "falseLiteral");
            requireHole(enumClause, "enum clause");
            for (Map.Entry<DefaultForm, String> e : defaultForms.entrySet()) {
                DefaultForm form = e.getKey();
                if (form != DefaultForm.EMPTY_SET && form != DefaultForm.SEPARATOR) {
                    requireHole(e.getValue(), "default " + form);
                }
            }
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
