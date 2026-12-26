package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The view a model template prints. Every string and flag in it was decided by the shared
 * generator, so a template prints it and branches only on {@link #kind()}.
 */
public final class DecidedModel {

    /** A run of white space. */
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");

    /** True when the shape's item has the property: a list's element or a map's value. */
    private static boolean itemIs(Shape shape, java.util.function.Predicate<Shape> property) {
        Shape item = shape.item();
        return item != null && property.test(item);
    }

    /** The kind of node a view describes. */
    public enum Kind {
        OBJECT,
        ENUM,
        UNION
    }

    /**
     * How a field is compared and hashed where the language's derived equality fails its type (see
     * {@link ModelDescriptor.ContentEquality}). A template branches on the mode and prints the
     * expressions, which the generator has already written.
     */
    public static final class Equality {

        /** The comparison a field needs. */
        public enum Mode {
            /** The derived comparison is right. */
            DEFAULT,
            /** An {@code IDENTITY} scalar, compared by content. */
            CONTENT,
            /** A list of an {@code IDENTITY} scalar, compared item by item. */
            LIST_CONTENT,
            /** A map of an {@code IDENTITY} scalar, compared value by value. */
            MAP_CONTENT,
            /** Any other container that holds an {@code IDENTITY} scalar, compared by the expressions. */
            DEEP,
            /** A {@code NUMERIC} scalar, compared by value. */
            NUMERIC,
            /** A {@code VALUE_BASED} scalar that may be null, compared with {@code equals}. */
            VALUE_BASED
        }

        static final Equality DEFAULT = new Equality(Mode.DEFAULT, "", "", "");

        private final Mode mode;
        private final String deepEquals;
        private final String deepHash;
        private final String deepHashIt;
        private final String equalsText;
        private final String hashText;

        Equality(Mode mode, String deepEquals, String deepHash, String deepHashIt) {
            this(mode, deepEquals, deepHash, deepHashIt, "", "");
        }

        Equality(Mode mode, String deepEquals, String deepHash, String deepHashIt, String equalsText,
                String hashText) {
            this.mode = mode;
            this.deepEquals = deepEquals;
            this.deepHash = deepHash;
            this.deepHashIt = deepHashIt;
            this.equalsText = equalsText;
            this.hashText = hashText;
        }

        /** The same decision with the whole comparison and hash written as expressions. */
        Equality written(String equalsText, String hashText) {
            return new Equality(mode, deepEquals, deepHash, deepHashIt, equalsText, hashText);
        }

        /** The comparison of the field with the other instance's, for a language that writes one expression. */
        public String equalsText() {
            return equalsText;
        }

        /** The hash of the field, for a language that writes one expression. */
        public String hashText() {
            return hashText;
        }

        public Mode mode() {
            return mode;
        }

        /** True when the field needs a written comparison and hash: every mode but the two plain ones. */
        public boolean custom() {
            return mode != Mode.DEFAULT && mode != Mode.VALUE_BASED;
        }

        public boolean content() {
            return mode == Mode.CONTENT;
        }

        public boolean listContent() {
            return mode == Mode.LIST_CONTENT;
        }

        public boolean mapContent() {
            return mode == Mode.MAP_CONTENT;
        }

        public boolean deep() {
            return mode == Mode.DEEP;
        }

        public boolean numeric() {
            return mode == Mode.NUMERIC;
        }

        public boolean valueBased() {
            return mode == Mode.VALUE_BASED;
        }

        /** The {@code DEEP} comparison of the field with the other instance's field, or empty. */
        public String deepEquals() {
            return deepEquals;
        }

        /** The {@code DEEP} hash of the field, or empty. */
        public String deepHash() {
            return deepHash;
        }

        /** The {@code DEEP} hash of the field's value bound to the language's implicit name, or empty. */
        public String deepHashIt() {
            return deepHashIt;
        }
    }

    /**
     * The decisions a field carries beyond its name, type and default: how its presence is marked,
     * whether it writes an explicit null, which annotations it takes and how a collection is copied.
     */
    public static final class Marks {
        static final Marks NONE = new Marks("", false, false, false, false, null, null,
                Collections.<String, String>emptyMap(), null);
        @Nullable
        private final Shape shape;

        private final String bareType;
        private final boolean writesNull;
        private final boolean container;
        @Nullable
        private final String copyKind;
        @Nullable
        private final String copyImpl;
        private final Map<String, String> annotations;
        @Nullable
        private final Declarer declarer;

        Marks(String bareType, boolean required, boolean nullable, boolean writesNull, boolean container,
                @Nullable String copyKind, @Nullable String copyImpl, Map<String, String> annotations,
                @Nullable Shape shape, @Nullable Declarer declarer) {
            this.shape = shape;
            this.bareType = bareType;
            this.writesNull = writesNull;
            this.container = container;
            this.copyKind = copyKind;
            this.copyImpl = copyImpl;
            this.annotations = Collections.unmodifiableMap(annotations);
            this.declarer = declarer;
        }

        Marks(String bareType, boolean required, boolean nullable, boolean writesNull, boolean container,
                @Nullable String copyKind, @Nullable String copyImpl, Map<String, String> annotations,
                @Nullable Shape shape) {
            this.shape = shape;
            this.bareType = bareType;
            this.writesNull = writesNull;
            this.container = container;
            this.copyKind = copyKind;
            this.copyImpl = copyImpl;
            this.annotations = Collections.unmodifiableMap(annotations);
            this.declarer = null;
        }
    }

    /**
     * Writes the declared types and the documentation types of a field from its default: they depend on
     * whether the field has one, which the codegen may spell after the field was decided.
     */
    interface Declarer {
        Declared declare(@Nullable String defaultText);
    }

    /** The types a language that declares them writes for a field: of the property and the parameter, and in prose. */
    record Declared(
            String propertyType,
            String parameterType,
            String varDoc,
            String paramDoc,
            boolean admitsNull,
            boolean collection) {}

    /** How a field is annotated and how a runtime codec names its type. */
    record Annotation(
            String typespec,
            String runtimeType,
            String runtimeOpen,
            String runtimeClose,
            @Nullable DecidedModel inlineEnum) {}

    /** A decided field: its name, its wire name, its printed type and its presence marker. */
    public static final class Field {
        private final String name;
        private final String argName;
        private final String camelName;
        private final String wireName;
        private final String typeText;
        private final String valueTypeText;
        private final String marker;
        @Nullable
        private final String defaultText;
        private final boolean boxed;
        private final boolean readOnly;
        private final boolean writeOnly;
        private final String doc;
        private final Equality equality;
        private final List<String> annotationLines;
        private final boolean required;
        private final boolean nullable;
        private final boolean absentable;
        private final boolean obsolete;
        private final boolean guarded;
        private final boolean deprecated;
        private boolean notedDeprecated;
        private boolean notedReadOnly;
        private boolean notedWriteOnly;
        private boolean inherited;
        private boolean threeState;
        private boolean undefaulted;
        @Nullable
        private String valueAccess;
        private final boolean redacted;
        @Nullable
        private final ModelId enumModel;

        Field(String name, String argName, String camelName, String wireName, String typeText, String valueTypeText, String marker,
                @Nullable String defaultText,
                boolean boxed, boolean readOnly, boolean writeOnly, String doc, Equality equality,
                List<String> annotationLines, boolean required, boolean nullable, boolean absentable,
                boolean obsolete, boolean guarded, boolean deprecated, boolean redacted, @Nullable ModelId enumModel) {
            this.redacted = redacted;
            this.name = name;
            this.argName = argName;
            this.camelName = camelName;
            this.wireName = wireName;
            this.typeText = typeText;
            this.valueTypeText = valueTypeText;
            this.marker = marker;
            this.defaultText = defaultText;
            this.boxed = boxed;
            this.readOnly = readOnly;
            this.writeOnly = writeOnly;
            this.doc = doc;
            this.equality = equality;
            this.annotationLines = Collections.unmodifiableList(annotationLines);
            this.required = required;
            this.nullable = nullable;
            this.absentable = absentable;
            this.obsolete = obsolete;
            this.guarded = guarded;
            this.deprecated = deprecated;
            this.enumModel = enumModel;
        }

        /**
         * This field with a default the codegen spelled outside the shared tree (a container, a model or
         * a discriminator default): the field is then absentable, is never guarded and, when deprecated,
         * carries the deprecation marker.
         */
        public Field withDefault(String text) {
            return new Field(name, argName, camelName, wireName, typeText, valueTypeText, marker, text, boxed, readOnly, writeOnly, doc, equality,
                    annotationLines, required, nullable, true, deprecated, false, deprecated, redacted, enumModel)
                    .inheritedIf(inherited).marked(marks).partially(threeState, undefaulted, valueAccess).copying(copyArguments).wireLiteral(wireLiteral).index(index).stored(storedTypeText)
                    .annotated(annotation).discriminating(discriminator).constantly(constant).deferring(buildsDefault).constantAs(this).spelledAs(this);
        }

        /** This field marked as one the model takes from its parent. */
        public Field withInherited() {
            return new Field(name, argName, camelName, wireName, typeText, valueTypeText, marker, defaultText, boxed, readOnly, writeOnly, doc,
                    equality, annotationLines, required, nullable, absentable, obsolete, guarded, deprecated,
                    redacted, enumModel).inheritedIf(true).marked(marks).partially(threeState, undefaulted, valueAccess).copying(copyArguments).wireLiteral(wireLiteral).index(index).stored(storedTypeText)
                    .annotated(annotation).discriminating(discriminator).constantly(constant).deferring(buildsDefault).constantAs(this).spelledAs(this);
        }

        private Field inheritedIf(boolean value) {
            this.inherited = value;
            return this;
        }

        /** True when the model takes the field from its parent, so the parent owns its decode check. */
        public boolean inherited() {
            return inherited;
        }

        private List<String> copyArguments = Collections.emptyList();

        /**
         * The arguments of the copy that replaces this field, one for each field of the model in order: the
         * replaced field takes the parameter, every other keeps the model's value (and the additional
         * properties follow). Set once, when the model's fields are known.
         */
        public List<String> copyArguments() {
            return copyArguments;
        }

        Field copying(List<String> arguments) {
            this.copyArguments = Collections.unmodifiableList(arguments);
            return this;
        }

        private Declared declared() {
            return marks.declarer == null ? new Declared(typeText, typeText, valueTypeText, valueTypeText, false, marks.container)
                    : marks.declarer.declare(defaultText);
        }

        /** The type the language declares for the property: the presence cell applied, a container bare. */
        public String propertyType() {
            return declared().propertyType;
        }

        /** The type the constructor and copy parameter declares; a container with a default takes a null. */
        public String parameterType() {
            return declared().parameterType;
        }

        /** True when the declared type of the property accepts null: its cell added the nullable marker. */
        public boolean admitsNull() {
            return declared().admitsNull;
        }

        /**
         * True when the field is a list, a set or a map whose items the language writes in its
         * documentation type: a free-form object is a container to the codec but not here.
         */
        public boolean collection() {
            return declared().collection;
        }

        private boolean bodyAssigns;

        Field bodyAssigns(boolean value) {
            this.bodyAssigns = value;
            return this;
        }

        /**
         * True when the constructor assigns the default in its body and the parameter takes null: a
         * collection, or a default computed at run time in a language that does so.
         */
        public boolean assignedInBody() {
            return collection() || (bodyAssigns && runtimeDefault);
        }

        /** The documentation type of the property. */
        public String varDoc() {
            return declared().varDoc;
        }

        /** The documentation type of the constructor and copy parameter. */
        public String paramDoc() {
            return declared().paramDoc;
        }

        /** The name with its first letter in upper case: what a copy method's name is appended with. */
        public String pascalName() {
            return name.isEmpty() ? name : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
        }

        /** The kind of bytes the field holds: {@code scalar}, {@code list} or {@code map}; null when it holds none. */
        @Nullable
        public String bytesKind() {
            Shape shape = marks.shape;
            if (shape == null) {
                return null;
            }
            if (shape.bytes()) {
                return "scalar";
            }
            if (itemIs(shape, Shape::bytes) && shape.list()) {
                return "list";
            }
            return shape.map() && itemIs(shape, Shape::bytes) ? "map" : null;
        }

        /** True when the field holds raw bytes itself. */
        public boolean bytesScalar() {
            return "scalar".equals(bytesKind());
        }

        /** True when the field holds a list of raw bytes. */
        public boolean bytesList() {
            return "list".equals(bytesKind());
        }

        /** True for a scalar 32-bit integer that is neither a container nor an enum. */
        public boolean int32Scalar() {
            Shape shape = marks.shape;
            return shape != null && shape.int32() && !marks.container && enumModel == null;
        }

        private boolean int32InlineEnum() {
            DecidedModel inline = inlineEnum();
            return inline != null && !marks.container && inline.rawKind == Literal.Kind.INT32;
        }

        private boolean discriminator;

        /**
         * This field marked as the one that holds the discriminator value of the model: a constructor
         * must still be given it, although its default names the variant.
         */
        public Field asDiscriminator() {
            Field copy = duplicate();
            copy.discriminator = true;
            copy.copyArguments = copyArguments;
            return copy;
        }

        public boolean dateOrDates() {
            Shape shape = marks.shape;
            return shape != null && (shape.date() || (shape.list() && itemIs(shape, Shape::date)));
        }

        public boolean dateTimeItems() {
            Shape shape = marks.shape;
            return shape != null && shape.list() && itemIs(shape, Shape::dateTime);
        }

        public boolean writesNullTyped() {
            Shape shape = marks.shape;
            return marks.writesNull && (shape == null || !shape.any());
        }

        /** A copy that shares nothing mutable with this field. */
        Field duplicate() {
            return new Field(name, argName, camelName, wireName, typeText, valueTypeText, marker, defaultText,
                    boxed, readOnly, writeOnly, doc, equality, annotationLines, required, nullable, absentable,
                    obsolete, guarded, deprecated, redacted, enumModel)
                    .inheritedIf(inherited).marked(marks).partially(threeState, undefaulted, valueAccess).stored(storedTypeText).wireLiteral(wireLiteral).index(index).annotated(annotation).discriminating(discriminator).constantly(constant).deferring(buildsDefault).spelledAs(this);
        }

        private Field spelledAs(Field other) {
            this.bareName = other.bareName;
            this.optionalDefault = other.optionalDefault;
            this.docSpelling = other.docSpelling;
            this.syntax = other.syntax;
            return this;
        }

        private Field discriminating(boolean value) {
            this.discriminator = value;
            return this;
        }

        private boolean constant;

        private boolean buildsDefault;

        /** Records that a default of this field's type is an expression evaluated for each instance. */
        Field deferring(boolean value) {
            this.buildsDefault = value;
            return this;
        }

        /**
         * True when the default is built when the model is created: a container, a model, a union, a
         * date or a member of an enum declared in another module.
         */
        public boolean deferredDefault() {
            return buildsDefault && defaultText != null;
        }

        /** Records that the default is the one legal value of the field; called before the view is published. */
        Field constantly(boolean value) {
            this.constant = value;
            return this;
        }

        @Nullable
        private Annotation annotation;

        /** Records the type annotation and the runtime type of the field; called once, before the view is published. */
        Field annotated(@Nullable Annotation value) {
            this.annotation = value;
            return this;
        }

        /**
         * The type written in a type annotation, with the presence cell applied and every model named as
         * an annotation names it; empty when the language declares no annotation form.
         */
        public String typespec() {
            return annotation == null ? "" : annotation.typespec;
        }

        /**
         * The text before the enum descriptor of a field that holds an inline enum, inside its containers;
         * empty otherwise.
         */
        public String runtimeOpen() {
            return annotation == null ? "" : annotation.runtimeOpen;
        }

        /** The text after the enum descriptor, closing the containers {@link #runtimeOpen()} opened. */
        public String runtimeClose() {
            return annotation == null ? "" : annotation.runtimeClose;
        }

        /**
         * The name a runtime codec resolves the field's type by, for a type that is not an inline enum: the
         * printed type, or the descriptor's name for a scalar the printed type does not tell apart.
         */
        public String runtimeType() {
            return annotation == null ? typeText : annotation.runtimeType;
        }

        /** The inline enum the field holds, directly or in containers; null when it holds none. */
        @Nullable
        public DecidedModel inlineEnum() {
            return annotation == null ? null : annotation.inlineEnum;
        }

        /** The wire name written in the body of a string literal of the language. */
        public String wireLiteral() {
            return wireLiteral;
        }

        private String wireLiteral = "";

        private int index;

        /** Sets the position of the field in its model; called once, before the view is published. */
        Field index(int position) {
            this.index = position;
            return this;
        }

        /** The zero-based position of the field among the fields of its model: the index of a tuple element. */
        public int index() {
            return index;
        }

        Field wireLiteral(String escaped) {
            this.wireLiteral = escaped;
            return this;
        }

        /** True for a field that always holds a value: required and not nullable. */
        public boolean strict() {
            return required && !nullable;
        }

        /** The place of the field in the model, counted from one, as a positional record names it. */
        public int position() {
            return index + 1;
        }

        private boolean runtimeDefault;

        Field runtimeDefault(boolean value) {
            this.runtimeDefault = value;
            return this;
        }

        /**
         * This field with a default the code generator spelled. A container literal takes the
         * descriptor's constant prefix, and a default that holds a runtime call is not a constant.
         */
        public Field withSpelledDefault(String literal, boolean container, @Nullable ModelDescriptor descriptor) {
            if (descriptor == null) {
                return withDefault(literal);
            }
            boolean runtime = descriptor.runtimeCalls().stream().anyMatch(literal::contains);
            boolean builds = container || (shape() != null && shape().union());
            String text = builds && !runtime && !literal.startsWith(descriptor.constantPrefix())
                    ? descriptor.constantPrefix() + literal : literal;
            return withDefault(text).runtimeDefault(runtime);
        }

        private Field constantAs(Field other) {
            this.runtimeDefault = other.runtimeDefault;
            this.bodyAssigns = other.bodyAssigns;
            return this;
        }

        /**
         * The default a constant declaration may write, or null when the field has none or its default
         * is computed at run time (a parsed date or decimal), which only a decoder can apply.
         */
        @Nullable
        public String constantDefault() {
            return runtimeDefault ? null : defaultText;
        }

        @Nullable
        private String storedTypeText;

        /** Records the type of a field that holds enums, with each enum read as the value it stores. */
        Field stored(@Nullable String text) {
            this.storedTypeText = text;
            return this;
        }

        /** The stored type as an RBS signature writes it. */
        public String storedSignatureType() {
            return RbsSpelling.of(storedTypeText());
        }

        /** The default without its freezing calls, for a value that is frozen as a whole. */
        @Nullable
        public String unfrozenDefaultText() {
            final String text = defaultText();
            return text == null ? null : text.replace(".freeze", "");
        }

        /**
         * The printed type of the value the field holds, for a language whose enum is a set of constants
         * and whose field therefore holds the raw value: {@link #typeText()} with each enum the type
         * names replaced by its raw type.
         */
        public String storedTypeText() {
            return storedTypeText == null ? typeText : storedTypeText;
        }

        private boolean emptyDefault;

        /** Records whether the default is an empty collection literal, which some type checkers must be told the type of. */
        public Field emptyDefault(boolean value) {
            this.emptyDefault = value;
            return this;
        }

        public boolean emptyDefault() {
            return emptyDefault;
        }

        public boolean redacted() {
            return redacted;
        }

        /** True when the field's type is an enum the schema declares inline, so the model declares it. */
        public boolean declaresEnum() {
            return enumModel != null && enumModel.key().indexOf('#') >= 0;
        }

        /** True when the field holds the discriminator value of its model and has that value as its default. */
        public boolean holdsDiscriminator() {
            return discriminator && defaultText != null;
        }

        /** True when the key must be present on the wire. */
        public boolean required() {
            return required;
        }

        /** True when the value may be an explicit null. */
        public boolean nullable() {
            return nullable;
        }

        /**
         * Records what the documentation of the property states, as openapi-generator read it: it
         * counts the flags of a referenced schema, which the decisions about code do not.
         */
        public void note(boolean deprecated, boolean readOnly, boolean writeOnly) {
            this.notedDeprecated = deprecated;
            this.notedReadOnly = readOnly;
            this.notedWriteOnly = writeOnly;
        }

        /** True when the property's documentation says it is deprecated. */
        public boolean notedDeprecated() {
            return notedDeprecated;
        }

        /** True when the property's documentation says it is read-only. */
        public boolean notedReadOnly() {
            return notedReadOnly;
        }

        /** True when the property's documentation says it is write-only. */
        public boolean notedWriteOnly() {
            return notedWriteOnly;
        }

        /** True when the schema marks the field {@code deprecated}. */
        public boolean deprecated() {
            return deprecated;
        }

        /** True when the field is printed with the language's deprecation marker. */
        public boolean obsolete() {
            return obsolete;
        }

        /**
         * True when an explicit null in a payload is refused at decode: the field is required, not
         * nullable, has no default and holds a reference type the language does not guard itself.
         */
        public boolean guarded() {
            return guarded;
        }

        /** The enum model the field's type names, or null when the type is not a reference to an enum. */
        @Nullable
        public ModelId enumModel() {
            return enumModel;
        }

        private Marks marks = Marks.NONE;

        /** Sets the marks the renderer decided; called once, before the view is published. */
        Field marked(Marks decided) {
            this.marks = decided;
            return this;
        }

        public String name() {
            return name;
        }

        /**
         * The name as a parameter or a backing member: the field name in camel case, escaped when the
         * language reserves it.
         */
        public String argName() {
            return argName;
        }

        /** The name in camel case, as it stands before an escape (a private backing member is named by it). */
        public String camelName() {
            return camelName;
        }

        public String wireName() {
            return wireName;
        }

        public String typeText() {
            return typeText;
        }

        /** The expressions that read and write the bare value where it is held under the name of the field. */
        public java.util.Map<String, String> codedByName() {
            final Shape value = shape();
            return value == null ? java.util.Map.of() : value.codedAs(name(), String.valueOf(wireLiteral()));
        }

        /** The expressions that read and write the field, by the name of their rule set. */
        public java.util.Map<String, String> coded() {
            final Shape value = shape();
            return value == null ? java.util.Map.of() : value.codedAs(valueAccess(), String.valueOf(wireLiteral()));
        }

        /** What the field's value is: the scalar, container or referenced kind a codec branches on. */
        @Nullable
        public Shape shape() {
            return marks.shape;
        }

        /** The field holds a duration, alone or in lists and maps. */
        public boolean holdsDuration() {
            Shape shape = shape();
            return shape != null && shape.leaf().duration();
        }

        /** The field holds a calendar date, a time of day or a duration, alone or in lists and maps (not in sets). */
        public boolean holdsTemporal() {
            Shape shape = shape();
            if (shape == null || shape.unique()) {
                return false;
            }
            Shape leaf = shape.leaf();
            return leaf.date() || leaf.time() || leaf.duration();
        }

        /**
         * The number of elements of a field that is a tuple of 2 to 8 elements, the arities a tuple has
         * codec helpers for, or null.
         */
        @Nullable
        public Integer tupleArity() {
            Shape shape = shape();
            int arity = shape == null ? 0 : shape.arity();
            return arity >= 2 && arity <= 8 ? arity : null;
        }

        /** The element indexes of a field {@link #tupleArity()} counts; empty for any other field. */
        public List<String> tupleSlots() {
            Integer arity = tupleArity();
            List<String> slots = new java.util.ArrayList<>();
            for (int i = 0; arity != null && i < arity; i++) {
                slots.add(Integer.toString(i));
            }
            return slots;
        }

        /**
         * The reader of a number that is stored wider than the wire allows: {@code Int32} for an integer
         * of no more than 32 bits, {@code DecimalNumber} for a decimal written
         * as a JSON number; null for any other field.
         */
        @Nullable
        public String checkedNumber() {
            Shape shape = shape();
            if (shape == null || declaresEnum()) {
                return null;
            }
            if (shape.declaredDecimalNumber()) {
                return "DecimalNumber";
            }
            return shape.int32() ? "Int32" : null;
        }

        /** The field holds a decimal, alone or in lists and maps. */
        public boolean holdsDecimal() {
            Shape shape = shape();
            return shape != null && shape.leaf().declaredDecimal();
        }

        /** The field holds a secret, alone or in lists and maps. */
        public boolean holdsSecret() {
            Shape shape = shape();
            return shape != null && shape.leaf().secret();
        }

        /** The field holds a decimal written as a JSON string, alone or in lists and maps. */
        public boolean holdsDecimalString() {
            Shape shape = shape();
            return shape != null && shape.leaf().decimalString();
        }

        /**
         * The check a strict decoder runs on the wire value before it reads it, or null when the
         * value needs none: {@code DecimalString}, {@code DecimalNumber} and {@code Base64} apply
         * through lists and maps, the others to the value itself.
         */
        @Nullable
        public String wireCheck() {
            Shape shape = shape();
            if (shape == null) {
                return null;
            }
            if (holdsDecimal()) {
                return holdsDecimalString() ? "DecimalString" : "DecimalNumber";
            }
            if (shape.uri()) {
                return "AbsoluteURI";
            }
            if (shape.ipv4()) {
                return "IPv4";
            }
            if (shape.ipv6()) {
                return "IPv6";
            }
            if (shape.uuid()) {
                return "Uuid";
            }
            return shape.leaf().bytes() ? "Base64" : null;
        }

        /**
         * True unless the parent's declaration of the field is enough: an inherited field is declared
         * again only to take a default of its own.
         */
        public boolean redeclared() {
            return !inherited || defaultText != null;
        }

        /** True when the field is named differently from its wire name. */
        public boolean renamed() {
            return !name.equals(wireName);
        }

        /** The printed type without the presence cell: the type of the stored value. */
        public String bareType() {
            return marks.bareType;
        }

        /** This field as a property of a partial update (D460): whether its states are apart, and it takes no default. */
        Field partially(boolean statesApart, boolean noDefault, @Nullable String access) {
            this.valueAccess = access;
            this.threeState = statesApart;
            this.undefaulted = noDefault;
            return this;
        }

        /**
         * The expression that reads the value of the field, null when it has none: its name, or what the
         * language reads a three-state field by (D460).
         */
        public String valueAccess() {
            return valueAccess == null ? name() : valueAccess;
        }

        /** True for a property of a partial update, whose schema default is never sent for the caller (D460). */
        public boolean undefaulted() {
            return undefaulted;
        }

        /**
         * True for an optional nullable property of a JSON PATCH body, when the run asks for it (D460): an
         * absent key, an explicit null and a value are three states, read and written as what they are.
         */
        public boolean threeState() {
            return threeState;
        }

        /** True when a null of this field is written as an explicit JSON null (D222). */
        public boolean writesNull() {
            return marks.writesNull;
        }

        /** True when the field's type is a list, a set or a map. */
        public boolean container() {
            return marks.container;
        }

        /** The name of the collection kind a copy of the field is made with, or null for a non-collection. */
        @Nullable
        public String copyKind() {
            return marks.copyKind;
        }

        /** The mutable class the copy of a collection is made with, or null for a non-collection. */
        @Nullable
        public String copyImpl() {
            return marks.copyImpl;
        }

        /** The annotation lines of the field by role: {@code wireName}, {@code nullable}, {@code writesNull}. */
        public Map<String, String> annotations() {
            return marks.annotations;
        }

        /** The printed type without the presence wrapper: what the field holds when it is set. */
        public String valueTypeText() {
            return valueTypeText;
        }

        public String marker() {
            return marker;
        }

        /** The printed default, or null. */
        private java.util.function.UnaryOperator<String> bareName = java.util.function.UnaryOperator.identity();
        private java.util.function.UnaryOperator<String> optionalDefault =
                java.util.function.UnaryOperator.identity();

        /** The name of the field without the mark that lets it be a keyword, for names built from it. */
        public String fieldBareName() {
            return bareName.apply(name);
        }

        /** The default of the field as the language writes it for a field that may be absent. */
        @Nullable
        public String fieldOptionalDefault() {
            final String text = defaultText();
            return text == null ? null : optionalDefault.apply(text);
        }

        @Nullable
        public String defaultText() {
            return defaultText;
        }

        public boolean boxed() {
            return boxed;
        }

        public boolean readOnly() {
            return readOnly;
        }

        public boolean writeOnly() {
            return writeOnly;
        }

        public String doc() {
            return doc;
        }

        private java.util.function.UnaryOperator<String> docSpelling = java.util.function.UnaryOperator.identity();
        private io.github.mridang.codegen.generators.PresenceSyntax syntax =
                new io.github.mridang.codegen.generators.PresenceSyntax();

        /** Each form as a block of one line, or none when the form is empty. */
        public Map<String, List<String>> fieldLines() {
            return OptionalBlock.lines(fieldText());
        }

        /** The field in each form the language declares by presence, by form name. */
        public Map<String, String> fieldText() {
            final java.util.function.Function<String, Object> placeholders = key -> {
                        return switch (key) {
                            case "name" -> name;
                            case "type" -> typeText;
                            case "value" -> valueTypeText;
                            case "default" ->
                                    // A form that prints the default is read only for a field that
                                    // has one; the text of
                                    // another field is printed and not used, so an empty
                                    // placeholder keeps it printable.
                                    defaultText == null ? "" : defaultText;
                            case "wire" -> wireName;
                            default -> null;
                        };
                    };
            return threeState ? syntax.writeThreeState(placeholders)
                    : syntax.write(required, nullable, defaultText != null, false, placeholders);
        }

        /** The description of the field as the language writes it in one line of documentation. */
        @Nullable
        public String docLine() {
            return doc == null ? null : docSpelling.apply(doc);
        }

        public Equality equality() {
            return equality;
        }

        /** The annotation lines printed before the field, in order. */
        public List<String> annotationLines() {
            return annotationLines;
        }
    }

    /** A decided enum member: its name and its printed wire value. */
    public static final class Member {
        private final String name;
        private final String literal;
        private final String wire;
        @Nullable
        private final String doc;

        Member(String name, String literal, String wire, @Nullable String doc) {
            this.name = name;
            this.literal = literal;
            this.wire = wire;
            this.doc = doc;
        }

        /** The wire value as the schema wrote it, with no quotes and no suffix. */
        public String wire() {
            return wire;
        }

        /** The author's description of the member, or null. */
        @Nullable
        public String doc() {
            return doc;
        }

        private java.util.function.UnaryOperator<String> docSpelling = java.util.function.UnaryOperator.identity();

        /** The description of the member as the language writes it in one line of documentation. */
        @Nullable
        public String docLine() {
            return doc == null ? null : docSpelling.apply(doc);
        }

        public String name() {
            return name;
        }

        private java.util.function.UnaryOperator<String> wireToken = java.util.function.UnaryOperator.identity();

        /** The member's literal as it is written inside a runtime type name. */
        public String memberWireToken() {
            return wireToken.apply(literal());
        }

        public String literal() {
            return literal;
        }
    }

    /** A decided union variant: its name, its wire name, its discriminator value and its printed type. */
    public static final class Variant {
        private final String name;
        private final String wireName;
        @Nullable
        private final String discriminatorValue;
        private final String typeText;
        private final boolean reference;
        private final boolean derived;
        private final boolean testable;
        private final boolean anyType;
        private boolean classBacked;
        private boolean tupleReference;
        private boolean rawBytes;
        private boolean untyped;
        @Nullable
        private String anyText;

        @Nullable
        private String localName;

        /**
         * Sets the name of a local variable that holds a value of this variant.
         *
         * @param name the name
         */
        public void localName(String name) {
            this.localName = name;
        }

        /** The name of a local variable that holds a value of this variant. */
        @Nullable
        public String localName() {
            return localName;
        }

        /** Records that the variant refers to a tuple, which a language may write as an alias with no class. */
        Variant tupleReference(boolean tuple) {
            this.tupleReference = tuple;
            return this;
        }

        /** True when the variant is a model reference whose name a class check accepts. */
        public boolean instanceCheckable() {
            return reference && !tupleReference;
        }

        /** Records that the variant is a free-form object, listed to a decoder as the any type. */
        @Nullable
        private Shape shape;
        @Nullable
        private String declaredText;
        @Nullable
        private String label;
        @Nullable
        private String nativeType;
        @Nullable
        private String test;

        /** Sets what a language that declares a test for each variant decided about this one. */
        Variant checked(@Nullable Shape shape, @Nullable String declaredText, @Nullable String label,
                @Nullable String nativeType, @Nullable String test) {
            this.shape = shape;
            this.declaredText = declaredText;
            this.label = label;
            this.nativeType = nativeType;
            this.test = test;
            return this;
        }

        /** What the variant's value is, as a codec branches on it. */
        @Nullable
        public Shape shape() {
            return shape;
        }

        /** The variant's type as the language declares it: a collection bare, without its items. */
        public String declaredText() {
            return declaredText != null ? declaredText : typeText;
        }

        /** The suffix of the variant's factory and accessors ({@code Note}, {@code String}), or null with no test. */
        @Nullable
        public String label() {
            return label;
        }

        /** The type of the variant's factory parameter and accessor result, or null with no test. */
        @Nullable
        public String nativeType() {
            return nativeType;
        }

        /** The expression that is true when {@code $value} is this variant; null when none can tell. */
        @Nullable
        public String test() {
            return test;
        }

        /** The kind of bytes the variant holds: {@code scalar} or {@code list}; null when it holds none. */
        @Nullable
        public String bytesKind() {
            if (shape == null) {
                return null;
            }
            if (shape.bytes()) {
                return "scalar";
            }
            return itemIs(shape, Shape::bytes) && shape.list() ? "list" : null;
        }

        /** True when the variant holds raw bytes itself. */
        public boolean bytesScalar() {
            return "scalar".equals(bytesKind());
        }

        /** True when the variant holds a list of raw bytes. */
        public boolean bytesList() {
            return "list".equals(bytesKind());
        }

        /** True when the variant is a free-form object, which takes any JSON value. */
        public boolean freeForm() {
            return anyText != null;
        }

        /** True when the variant is any value, or a map of any value: nothing to decode into. */
        public boolean untyped() {
            return untyped;
        }

        Variant holdingAnyValue(boolean value) {
            this.untyped = value;
            return this;
        }

        /** True when the variant is raw bytes, which travel as base64 text. */
        public boolean rawBytes() {
            return rawBytes;
        }

        Variant holdingRawBytes(boolean value) {
            this.rawBytes = value;
            return this;
        }

        Variant freeForm(@Nullable String any) {
            this.anyText = any;
            return this;
        }

        /**
         * The type a decoder lists the variant as: its type, or the any type for a free-form object,
         * which has nothing to decode into.
         */
        public String schemaText() {
            return anyText != null ? anyText : typeText;
        }

        /**
         * The type as a type pattern names it. A parenthesised C# tuple after {@code is} reads as a
         * positional pattern, so it is named by its {@code ValueTuple} form there.
         */
        public String patternText() {
            return typeText.startsWith("(") && typeText.endsWith(")")
                    ? "System.ValueTuple<" + typeText.substring(1, typeText.length() - 1) + ">"
                    : typeText;
        }

        Variant classBacked(boolean value) {
            this.classBacked = value;
            return this;
        }

        /** True when the variant is a model that compiles to a class, so a value can be tested for it. */
        public boolean hasClass() {
            return classBacked;
        }

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText,
                boolean reference) {
            this(name, wireName, discriminatorValue, typeText, reference, false, false, false);
        }

        Variant(String name, String wireName, @Nullable String discriminatorValue, String typeText,
                boolean reference, boolean derived, boolean testable, boolean anyType) {
            this.derived = derived;
            this.name = name;
            this.wireName = wireName;
            this.discriminatorValue = discriminatorValue;
            this.typeText = typeText;
            this.reference = reference;
            this.testable = testable;
            this.anyType = anyType;
        }

        private String discriminatorValueLiteral = "";

        Variant discriminatorValueLiteral(String literal) {
            this.discriminatorValueLiteral = literal;
            return this;
        }

        /** The discriminator value as the inside of a string literal of the language, empty when there is none. */
        public String discriminatorValueLiteral() {
            return discriminatorValueLiteral;
        }

        /**
         * True when the variant extends the union (the union is the parent the variant takes), so a
         * value of the variant is a value of the union. A variant that has another parent is not.
         */
        public boolean derived() {
            return derived;
        }

        /** True when the variant is a reference to a tuple, a type that cannot take a conformance. */
        public boolean tuple() {
            return tupleReference;
        }

        /** True when the variant is a reference to a model of the document, so it names a class. */
        public boolean reference() {
            return reference;
        }

        /** True when a value can be tested for this variant by its type (a bare named type). */
        public boolean testable() {
            return testable;
        }

        /** True when the variant's type is the any type, which every non-null value is. */
        public boolean anyType() {
            return anyType;
        }

        public String name() {
            return name;
        }

        public String wireName() {
            return wireName;
        }

        /** The discriminator value, or null. */
        @Nullable
        public String discriminatorValue() {
            return discriminatorValue;
        }

        private String distinctTypeText = "";
        /** The variant's name in snake case. */
        public String snakeName() {
            return NamingConvention.SNAKE_CASE.apply(name);
        }

        /** The type text with no whitespace. */
        public String compactTypeText() {
            return WHITE_SPACE.matcher(typeText).replaceAll("");
        }

        void distinct(String text) {
            this.distinctTypeText = text;
        }

        /** The type text, numbered when an earlier variant of the union has the same type. */
        public String distinctTypeText() {
            return distinctTypeText;
        }

        public String typeText() {
            return typeText;
        }
    }

    /**
     * One discriminator value and the type it selects.
     *
     * @param last true for the last entry, so a template can separate the entries
     * @param variantName the name of the union variant that holds the selected type
     * @param variantType the type the variant holds: the selected type, boxed where the variant is
     * @param fileName the file name of the selected model
     * @param plain true when the value selects a variant that is no model: a free-form object, which a
     *     language decodes as its plain object type and not through a model class
     * @param valueLiteral the value as the inside of a string literal of the language
     */
    public record Mapping(
            String value,
            String typeName,
            boolean last,
            String variantName,
            String variantType,
            String fileName,
            boolean plain,
            String valueLiteral) {
        Mapping(String value, String typeName, boolean last, String variantName, String variantType,
                String fileName) {
            this(value, typeName, last, variantName, variantType, fileName, false, "");
        }

        /** The entry with its value also as the inside of a string literal of the language. */
        Mapping valueLiteral(String literal) {
            return new Mapping(value, typeName, last, variantName, variantType, fileName, plain, literal);
        }
    }

    private List<Mapping> discriminatorMapping = Collections.emptyList();
    @Nullable
    private Shape additionalShape;
    private boolean aliasUnion;
    private boolean positional;

    DecidedModel positional(boolean value) {
        this.positional = value;
        return this;
    }

    /**
     * True when the model is a tuple that the language declares as a named type of its own; a
     * language with a tuple pattern in its descriptor has no model for it.
     */
    public boolean positional() {
        return positional;
    }
    private List<String> aliasTypes = Collections.emptyList();

    /** Records what a codec needs beyond the declaration; called once, before the view is published. */
    DecidedModel codec(List<Mapping> mapping, @Nullable Shape additional, boolean alias, List<String> types) {
        this.discriminatorMapping = Collections.unmodifiableList(mapping);
        this.additionalShape = additional;
        this.aliasUnion = alias;
        this.aliasTypes = Collections.unmodifiableList(types);
        return this;
    }

    /** The discriminator values and the types they select, ordered by value. */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<Mapping> discriminatorMapping() {
        return discriminatorMapping;
    }

    private List<Dispatch> dispatches = Collections.emptyList();

    /** Records the discriminator of a union that wraps its variants instead of being their base. */
    void dispatching(String property, List<Mapping> mapping, @Nullable String defaultType) {
        this.dispatches = List.of(new Dispatch(property, mapping, defaultType));
    }

    /**
     * How a union that wraps its variants reads its discriminator: one item when the document declares one and a
     * variant belongs to another union too, so the language cannot make this union its base; empty for every other
     * model.
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<Dispatch> dispatches() {
        return dispatches;
    }

    /** The discriminator of a wrapping union: its property, the type each value selects and the default type. */
    public static final class Dispatch {
        private final String property;
        private final List<Mapping> mapping;
        @Nullable
        private final String defaultType;

        Dispatch(String property, List<Mapping> mapping, @Nullable String defaultType) {
            this.property = property;
            this.mapping = Collections.unmodifiableList(mapping);
            this.defaultType = defaultType;
        }

        /** The property on the wire. */
        public String property() {
            return property;
        }

        /** The types the values select, in order of value. */
        public List<Mapping> mapping() {
            return mapping;
        }

        /** The type of a payload whose property is missing or has another value, or null when it is an error. */
        @Nullable
        public String defaultType() {
            return defaultType;
        }
    }

    private List<Mapping> plainMapping = Collections.emptyList();

    /** Records the mapped values that select a variant which is no model (a free-form object). */
    DecidedModel plainMapping(List<Mapping> mapping) {
        this.plainMapping = Collections.unmodifiableList(mapping);
        return this;
    }

    /**
     * The discriminator values the document maps to a variant that is no generated model, such as an
     * empty closed object, each with the variant's type text. {@link #discriminatorMapping()} omits
     * them, because no model file or class backs them; a language that selects the variant by name
     * adds them to what it reads, so the value still decodes.
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<Mapping> plainMapping() {
        return plainMapping;
    }

    /**
     * Every mapped value, in order of value: the models of {@link #discriminatorMapping()} and the
     * plain variants of {@link #plainMapping()}, with the last entry flagged.
     */
    public List<Mapping> allMapping() {
        return merged(discriminatorMapping, plainMapping);
    }

    /** The values of both lists in order of value, with the last entry flagged; the first list wins a tie. */
    static List<Mapping> merged(List<Mapping> models, List<Mapping> plain) {
        final java.util.TreeMap<String, Mapping> byValue = new java.util.TreeMap<>();
        for (Mapping entry : models) {
            byValue.put(entry.value(), entry);
        }
        for (Mapping entry : plain) {
            byValue.putIfAbsent(entry.value(), entry);
        }
        final List<Mapping> out = new ArrayList<>();
        for (Mapping entry : byValue.values()) {
            out.add(new Mapping(entry.value(), entry.typeName(), out.size() == byValue.size() - 1,
                    entry.variantName(), entry.variantType(), entry.fileName(), entry.plain(), entry.valueLiteral()));
        }
        return out;
    }

    /** The shape of the values of additional properties, or null when the schema declares no value type. */
    @Nullable
    public Shape additionalShape() {
        return additionalShape;
    }

    /** True for a union the language writes as a type alias, with no class of its own. */
    public boolean aliasUnion() {
        return aliasUnion;
    }

    /**
     * The members of a union alias: its variant types, less those that only lead back to the alias
     * through other aliases, or the any type when nothing is left.
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<String> aliasTypes() {
        return aliasTypes;
    }

    /** True when a field is named differently from its wire name. */
    private boolean backedEnum = true;
    @Nullable
    private String discriminatorDefault;
    private boolean closed;
    private boolean notedDeprecated;
    private List<Field> notedRequired = List.of();
    private String copyKept = "";
    private String copyReplaced = "";

    DecidedModel aliasedAs(@Nullable String name) {
        this.aliasSuffix = name;
        return this;
    }

    /** The suffix of the type alias a union declares after its class name, or null when the model is not a union. */
    @Nullable
    public String aliasSuffix() {
        return aliasSuffix;
    }

    /** What the renderer decided about the model beyond its codec: set once, before the view is published. */
    DecidedModel extras(boolean backed, @Nullable String defaultVariant, boolean isClosed, String kept,
            String replaced) {
        this.backedEnum = backed;
        this.discriminatorDefault = defaultVariant;
        this.closed = isClosed;
        this.copyKept = kept;
        this.copyReplaced = replaced;
        copiesOfFields();
        return this;
    }

    private boolean defaultable = true;
    private boolean namesModels;

    /** Records facts about the whole model; called once, before the view is published. */
    DecidedModel facts(boolean hasDefault, boolean names) {
        this.defaultable = hasDefault;
        this.namesModels = names;
        return this;
    }

    /** True when the model has a default value: it is not a union and requires no value that lacks one. */
    public boolean defaultable() {
        return defaultable;
    }

    /** True when a declaration of the model names a model declared in a file of its own. */
    public boolean namesModels() {
        return namesModels;
    }

    /** True when a new value starts some field from a value of its own: a default or a discriminator. */
    public boolean seedsDefaults() {
        return fields.stream().anyMatch(f -> f.holdsDiscriminator() || (!f.required() && f.defaultText() != null));
    }

    /** True when the enum's raw type is one the language backs its cases with: it writes {@code case X = 'x'}. */
    public boolean backedEnum() {
        return backedEnum;
    }

    /** The type name of the variant the discriminator falls back to when no mapping value matches, or null. */
    @Nullable
    public String discriminatorDefault() {
        return discriminatorDefault;
    }

    /** True when a discriminator value picks the variant: a mapping lists a value, or a default variant exists. */
    public boolean discriminatedByMapping() {
        return !discriminatorMapping.isEmpty() || discriminatorDefault != null;
    }

    /** True when at least one discriminator value maps to a model. */
    public boolean mapped() {
        return !discriminatorMapping.isEmpty();
    }

    /**
     * Records what the model takes from openapi-generator once the models are processed: the
     * deprecation its documentation states, and the fields of the all-required-values constructor.
     * Called once.
     */
    public void note(boolean deprecated, List<Field> required) {
        this.notedDeprecated = deprecated;
        this.notedRequired = List.copyOf(required);
    }

    /** True when the model's documentation says the schema is deprecated. */
    public boolean notedDeprecated() {
        return notedDeprecated;
    }

    /** The fields of the constructor that takes every required value, in its argument order. */
    public List<Field> notedRequired() {
        return notedRequired;
    }

    /** True when there is such a constructor to write. */
    public boolean hasNotedRequired() {
        return !notedRequired.isEmpty();
    }

    /** True when the schema rejects a property it does not declare ({@code unevaluatedProperties: false}). */
    public boolean closed() {
        return closed;
    }

    /** The number of fields: the length of a tuple. */
    public int arity() {
        return fields.size();
    }

    /** The fields the constructor takes first: the required ones, those without a default before those with one. */
    public List<Field> requiredFields() {
        List<Field> withoutDefault = new java.util.ArrayList<>();
        List<Field> withDefault = new java.util.ArrayList<>();
        for (Field f : fields) {
            if (f.required()) {
                (f.defaultText() == null ? withoutDefault : withDefault).add(f);
            }
        }
        withoutDefault.addAll(withDefault);
        return withoutDefault;
    }

    /** The fields the model takes from its parent, in declared order: the arguments of the call to the parent's constructor. */
    public List<Field> inheritedFields() {
        List<Field> taken = new java.util.ArrayList<>();
        for (Field f : fields) {
            if (f.inherited()) {
                taken.add(f);
            }
        }
        return taken;
    }

    /** The fields that follow the required ones in the constructor, in declared order. */
    public List<Field> optionalFields() {
        List<Field> optional = new java.util.ArrayList<>();
        for (Field f : fields) {
            if (!f.required()) {
                optional.add(f);
            }
        }
        return optional;
    }

    private List<String> defaultedTypes = List.of();

    /** The names of the files that declare the models the field defaults name. */
    public List<String> defaultedFiles() {
        return defaultedTypes.stream().map(NamingConvention.SNAKE_CASE::apply)
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * The other models a field default names, sorted, as {@link #resolveDefaultedTypes} found them.
     *
     * @return the named models other than this one
     */
    public List<String> defaultedTypes() {
        return defaultedTypes;
    }

    /**
     * Finds the other models a field default names, sorted: a language that evaluates defaults when the class loads must load
     * them first. The names are read from the default text itself, outside its string literals, because a default names
     * more than the type of its field: the enum branch of a union (D235), or a model inside a model literal. A nested
     * type ({@code Model::Enum}) is part of its model and is listed only through that model.
     *
     * @param modelNames the type name of every model of the document
     */
    public void resolveDefaultedTypes(final java.util.Collection<String> modelNames) {
        final java.util.SortedSet<String> names = new java.util.TreeSet<>();
        for (final Field field : fields) {
            final String text = field.defaultText();
            if (text == null) {
                continue;
            }
            final java.util.regex.Matcher constant = CONSTANT_RECEIVER.matcher(STRING_LITERAL.matcher(text).replaceAll("''"));
            while (constant.find()) {
                final String name = constant.group(1);
                if (modelNames.contains(name) && !name.equals(typeName)) {
                    names.add(name);
                }
            }
        }
        defaultedTypes = List.copyOf(names);
    }

    private static final java.util.regex.Pattern STRING_LITERAL =
            java.util.regex.Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'");

    private static final java.util.regex.Pattern CONSTANT_RECEIVER =
            java.util.regex.Pattern.compile("(?<!\\w)([A-Z]\\w*)(?=::|\\.)");

    /** True when a field holds raw bytes, or a list or map of them. */
    public boolean hasBytes() {
        return fields.stream().anyMatch(f -> f.bytesKind() != null);
    }

    /** True when a field is a scalar 32-bit integer: a decoded value outside that range is refused. */
    public boolean hasInt32() {
        return fields.stream().anyMatch(Field::int32Scalar);
    }

    /** True when a field is a calendar date, or a list of them. */
    public boolean hasDates() {
        return fields.stream().anyMatch(Field::dateOrDates);
    }

    /** True when a field is a list of date-times. */
    public boolean hasDateTimeItems() {
        return fields.stream().anyMatch(Field::dateTimeItems);
    }

    /** True when the model has a field whose absent, null and set states are apart (D460). */
    public boolean hasThreeState() {
        return fields.stream().anyMatch(Field::threeState);
    }

    /** True when a null of a field is written as a JSON null and the field is not the any type. */
    public boolean hasWritesNull() {
        return fields.stream().anyMatch(Field::writesNullTyped);
    }

    /**
     * Takes the fields of the models this one merges (an allOf that wraps a union declares none of its
     * own): each is copied so the model it came from keeps its own copy arguments.
     */
    public void adoptFields(List<Field> adopted) {
        List<Field> own = new java.util.ArrayList<>();
        for (Field f : adopted) {
            own.add(f.duplicate());
        }
        this.fields = Collections.unmodifiableList(own);
        copiesOfFields();
    }

    /** Gives each field the arguments of the copy that replaces it. */
    private void copiesOfFields() {
        if (copyKept.isEmpty()) {
            return;
        }
        for (int replaced = 0; replaced < fields.size(); replaced++) {
            List<String> arguments = new java.util.ArrayList<>();
            for (int i = 0; i < fields.size(); i++) {
                String name = fields.get(i).name();
                arguments.add((i == replaced ? copyReplaced : copyKept).replace("{0}", name));
            }
            fields.get(replaced).copying(arguments);
        }
    }

    public boolean renamesAny() {
        return fields.stream().anyMatch(Field::renamed);
    }

    /**
     * True when a struct writes its own initializer and coding: it declares a field or takes
     * additional properties.
     */
    public boolean coded() {
        return !fields.isEmpty() || openProperties();
    }

    /** The required fields and then the others, each in declared order: a required field with a default keeps its place. */
    public List<Field> requiredThenOptional() {
        List<Field> ordered = new java.util.ArrayList<>();
        fields.stream().filter(Field::required).forEach(ordered::add);
        fields.stream().filter(f -> !f.required()).forEach(ordered::add);
        return ordered;
    }

    /** True when a field is a tuple {@link Field#tupleArity()} counts. */
    public boolean hasTupleField() {
        return fields.stream().anyMatch(f -> f.tupleArity() != null);
    }

    /** True when a field holds a password. */
    public boolean hasPassword() {
        return fields.stream().anyMatch(f -> f.shape() != null && f.shape().password());
    }

    private final ModelId id;
    private final Kind kind;
    @Nullable
    private String aliasSuffix;
    private final String typeName;
    private final String fileName;
    private final String path;
    private final String form;
    private final String doc;
    @Nullable
    private final String parent;
    @Nullable
    private final String discriminator;
    @Nullable
    private final String additionalPropertiesType;
    @Nullable
    private final String defaultText;
    private final boolean equatable;
    private final boolean hashable;
    private final Set<String> imports;
    private List<Field> fields;
    private final List<Member> members;
    private final List<Variant> variants;
    @Nullable
    private final String rawType;
    @Nullable
    private final String enumClause;
    private final boolean composesBase;
    @Nullable
    private final String additionalPropertiesMapType;
    private final boolean typedAdditionalProperties;
    private final boolean inclusiveUnion;
    private final boolean integerEnum;
    private List<DecidedModel> nestedEnums;
    private boolean rawPrimitive;
    @Nullable
    private String declaringField;

    DecidedModel(ModelId id, Kind kind, String typeName, String fileName, String path, String form,
            String doc, @Nullable String parent, @Nullable String discriminator,
            @Nullable String additionalPropertiesType, @Nullable String defaultText, boolean equatable,
            boolean hashable, Set<String> imports, List<Field> fields, List<Member> members,
            List<Variant> variants, @Nullable String rawType, @Nullable String enumClause, boolean composesBase,
            boolean integerEnum, List<DecidedModel> nestedEnums, @Nullable String additionalPropertiesMapType,
            boolean typedAdditionalProperties, boolean inclusiveUnion) {
        this.enumClause = enumClause;
        this.inclusiveUnion = inclusiveUnion;
        this.typedAdditionalProperties = typedAdditionalProperties;
        this.additionalPropertiesMapType = additionalPropertiesMapType;
        this.composesBase = composesBase;
        this.integerEnum = integerEnum;
        this.nestedEnums = Collections.unmodifiableList(nestedEnums);
        this.id = Objects.requireNonNull(id, "id");
        this.kind = kind;
        this.typeName = typeName;
        this.fileName = fileName;
        this.path = path;
        this.form = form;
        this.doc = doc;
        this.parent = parent;
        this.discriminator = discriminator;
        this.additionalPropertiesType = additionalPropertiesType;
        this.defaultText = defaultText;
        this.equatable = equatable;
        this.hashable = hashable;
        this.imports = Collections.unmodifiableSet(imports);
        this.fields = Collections.unmodifiableList(fields);
        this.members = Collections.unmodifiableList(members);
        this.variants = Collections.unmodifiableList(variants);
        this.rawType = rawType;
    }

    /**
     * The base clause of an enum's declaration, from the descriptor's enum clause pattern and the
     * raw type of its values ({@code str, Enum}); null for an object or a union.
     */
    @Nullable
    public String enumClause() {
        return enumClause;
    }

    /**
     * The type text of an enum's wire values ({@code String}, {@code Integer}, {@code bool}), read
     * from the descriptor's enum raw vocabulary; null for an object or a union.
     */
    @Nullable
    public String rawType() {
        return rawType;
    }

    private List<String> declaredEnumNames = List.of();

    /**
     * Records what openapi-generator and the shared passes state about the model this view is printed
     * for.
     *
     * @param model the processed model
     */
    public void noteModel(org.openapitools.codegen.CodegenModel model) {
        List<String> names = new java.util.ArrayList<>();
        for (org.openapitools.codegen.CodegenProperty property : model.vars) {
            if (property.isEnum) {
                names.add(String.valueOf(property.enumName));
            }
        }
        this.declaredEnumNames = List.copyOf(names);
    }

    /** The names of the enum types declared inside the model, in property order. */
    public List<String> declaredEnumNames() {
        return declaredEnumNames;
    }

    /** True when the values of the additional properties end in a duration. */
    public boolean additionalDurations() {
        return additionalShape != null && additionalShape.leaf().duration();
    }

    /** True when the additional properties hold bytes. */
    public boolean additionalBytes() {
        return additionalShape != null && additionalShape.bytes();
    }

    /** The name of the type as the name of a local declaration. */
    public String variableName() {
        return io.github.mridang.codegen.generators.NamingConvention.CAMEL_CASE.apply(typeName());
    }

    public ModelId id() {
        return id;
    }

    /** True for an enum. */
    public boolean enumeration() {
        return kind == Kind.ENUM;
    }

    /** True for an object. */
    public boolean object() {
        return kind == Kind.OBJECT;
    }

    /** True for a union of exactly one matching variant (a {@code oneOf}). */
    public boolean exclusiveUnion() {
        return kind == Kind.UNION && !inclusiveUnion;
    }

    /** True for a union a value may match in several variants at once (an {@code anyOf}). */
    public boolean inclusiveUnion() {
        return kind == Kind.UNION && inclusiveUnion;
    }

    public Kind kind() {
        return kind;
    }

    public String typeName() {
        return typeName;
    }

    public String fileName() {
        return fileName;
    }

    /** The path of the file the model is written to, relative to the SDK root. */
    public String path() {
        return path;
    }

    /** The name of the syntactic form the descriptor declares for this kind. */
    public String form() {
        return form;
    }

    public String doc() {
        return doc;
    }

    private java.util.function.UnaryOperator<String> docSpelling = java.util.function.UnaryOperator.identity();

    /** The description of the model as the language writes it in one line of documentation. */
    @Nullable
    public String docLine() {
        return doc == null ? null : docSpelling.apply(doc);
    }

    /**
     * Gives the fields and members of the model and of its nested enums the way the language spells
     * what is derived from their names and values.
     *
     * @param bareName how a field name is written without the mark that lets it be a keyword
     * @param optionalDefault how the default of a field that may be absent is written
     * @param wireToken how a member's literal is written inside a runtime type name
     */
    public void spellNames(java.util.function.UnaryOperator<String> bareName,
            java.util.function.UnaryOperator<String> optionalDefault,
            java.util.function.UnaryOperator<String> wireToken) {
        for (final Field field : fields()) {
            field.bareName = bareName;
            field.optionalDefault = optionalDefault;
            if (field.inlineEnum() != null) {
                field.inlineEnum().spellNames(bareName, optionalDefault, wireToken);
            }
        }
        members().forEach(member -> member.wireToken = wireToken);
        nestedEnums().forEach(nested -> nested.spellNames(bareName, optionalDefault, wireToken));
    }

    /**
     * Gives the model, its fields, members and nested enums the way the language writes a description
     * in one line of documentation.
     *
     * @param spelling how a description is written
     */
    public void spellDocs(java.util.function.UnaryOperator<String> spelling) {
        this.docSpelling = spelling;
        for (final Field field : fields()) {
            field.docSpelling = spelling;
            if (field.inlineEnum() != null) {
                field.inlineEnum().spellDocs(spelling);
            }
        }
        members().forEach(member -> member.docSpelling = spelling);
        nestedEnums().forEach(nested -> nested.spellDocs(spelling));
    }

    /**
     * Gives the fields of the model and of its nested enums the forms the language writes by presence.
     *
     * @param forms the language's presence syntax
     */
    public void spellPresence(io.github.mridang.codegen.generators.PresenceSyntax forms) {
        for (final Field field : fields()) {
            field.syntax = forms;
            if (field.inlineEnum() != null) {
                field.inlineEnum().spellPresence(forms);
            }
        }
        nestedEnums().forEach(nested -> nested.spellPresence(forms));
    }

    @Nullable
    private String parentDiscriminator;
    @Nullable
    private String parentFile;
    @Nullable
    private Integer genericArity;
    @Nullable
    private String additionalValueType;

    DecidedModel additionalValueType(@Nullable String text) {
        this.additionalValueType = text;
        return this;
    }

    /**
     * The printed type of the values of additional properties, with no null wrapper, or null when the
     * schema takes no additional properties. The any type is its printed text.
     */
    @Nullable
    public String additionalValueType() {
        return additionalValueType;
    }

    DecidedModel parentFile(@Nullable String file) {
        this.parentFile = file;
        return this;
    }

    /** The file name of the parent model, or null when the model has no parent. */
    @Nullable
    public String parentFile() {
        return parentFile;
    }

    /** True for a union that accepts null itself. */
    public boolean nullableUnion() {
        return nullableUnion;
    }

    private boolean nullableUnion;

    DecidedModel nullableUnion(boolean value) {
        this.nullableUnion = value;
        return this;
    }

    DecidedModel parentDiscriminator(@Nullable String property) {
        this.parentDiscriminator = property;
        return this;
    }

    /**
     * The discriminator property of the parent this model composes with allOf, or null when the model
     * has no parent or the parent declares no discriminator: the model is then a subtype of that base.
     */
    @Nullable
    public String parentDiscriminator() {
        return parentDiscriminator;
    }

    private String parentDiscriminatorLiteral = "";

    /** The discriminator property name of the parent as the inside of a string literal, empty when there is none. */
    public String parentDiscriminatorLiteral() {
        return parentDiscriminatorLiteral;
    }

    /** True for an object with a discriminator, no parent and subtypes (its variants): the base of a discriminated family. */
    public boolean discriminatedBase() {
        return kind == Kind.OBJECT && discriminator != null && parent == null && !variants.isEmpty();
    }

    /** The printed parent type, or null. */
    @Nullable
    public String parent() {
        return parent;
    }

    /** The discriminator property name on the wire, or null. */
    @Nullable
    public String discriminator() {
        return discriminator;
    }

    private String discriminatorLiteral = "";
    private String discriminatorLiteralDouble = "";

    /** Records the discriminator property name as the language writes it inside its string literals. */
    DecidedModel discriminatorSpelled(ModelDescriptor descriptor) {
        this.parentDiscriminatorLiteral = descriptor.stringBody(parentDiscriminator);
        this.discriminatorLiteral = descriptor.stringBody(discriminator);
        this.discriminatorLiteralDouble = discriminator == null ? "" : descriptor.stringBody(discriminator, '"');
        return this;
    }

    /** The discriminator property name as the inside of a string literal of the language, empty when there is none. */
    public String discriminatorLiteral() {
        return discriminatorLiteral;
    }

    /** The discriminator property name as the inside of a double-quoted literal, empty when there is none. */
    public String discriminatorLiteralDouble() {
        return discriminatorLiteralDouble;
    }

    /** The stem of the names of the functions that read and write the model when it is a tuple. */
    public String functionStem() {
        return ShapeCodec.functionStem(typeName());
    }

    /** The type of the additional properties as an RBS signature writes it. */
    public String additionalSignatureType() {
        return RbsSpelling.of(additionalPropertiesType);
    }

    /** The printed type of additional properties, or null. */
    @Nullable
    public String additionalPropertiesType() {
        return additionalPropertiesType;
    }

    /** True when the schema declares a value type for additional properties other than the any type. */
    public boolean typedAdditionalProperties() {
        return typedAdditionalProperties;
    }

    /**
     * The printed map type of additional properties, of the declared value type or of the any type, or
     * null for a model that is not an object.
     */
    @Nullable
    public String additionalPropertiesMapType() {
        return additionalPropertiesMapType;
    }

    /** The printed default of an enum, or null. */
    @Nullable
    public String defaultText() {
        return defaultText;
    }

    public boolean hashable() {
        return hashable;
    }

    /** The imports the file needs, in sorted order. */
    public Set<String> imports() {
        return imports;
    }

    public List<Field> fields() {
        return fields;
    }

    /** This view with the given fields in place of its own, in the same order. */
    public DecidedModel withFields(List<Field> replaced) {
        return new DecidedModel(id, kind, typeName, fileName, path, form, doc, parent, discriminator,
                additionalPropertiesType, defaultText, equatable, hashable, imports, new java.util.ArrayList<>(replaced),
                members, variants, rawType, enumClause, composesBase, integerEnum, nestedEnums, additionalPropertiesMapType, typedAdditionalProperties, inclusiveUnion)
                .marksOf(this);
    }

    /** This view with the given inline enums, the ones its fields declare, in the order its fields use them. */
    public DecidedModel withNestedEnums(List<DecidedModel> nested) {
        return new DecidedModel(id, kind, typeName, fileName, path, form, doc, parent, discriminator,
                additionalPropertiesType, defaultText, equatable, hashable, imports, fields, members, variants,
                rawType, enumClause, composesBase, integerEnum, new java.util.ArrayList<>(nested), additionalPropertiesMapType, typedAdditionalProperties, inclusiveUnion)
                .marksOf(this);
    }

    /** Copies the marks the renderer sets after a view is built onto this view. */
    private DecidedModel marksOf(DecidedModel from) {
        this.rawPrimitive = from.rawPrimitive;
        this.rawKind = from.rawKind;
        this.declaringField = from.declaringField;
        this.discriminatorMapping = from.discriminatorMapping;
        this.plainMapping = from.plainMapping;
        this.dispatches = from.dispatches;
        this.additionalShape = from.additionalShape;
        this.modelFiles = from.modelFiles;
        this.typeRefs = from.typeRefs;
        this.aliasSuffix = from.aliasSuffix;
        this.composed = from.composed;
        this.aliasUnion = from.aliasUnion;
        this.positional = from.positional;
        this.parentDiscriminator = from.parentDiscriminator;
        this.discriminatorLiteral = from.discriminatorLiteral;
        this.parentDiscriminatorLiteral = from.parentDiscriminatorLiteral;
        this.discriminatorLiteralDouble = from.discriminatorLiteralDouble;
        this.parentFile = from.parentFile;
        this.nullableUnion = from.nullableUnion;
        this.genericArity = from.genericArity;
        this.additionalValueType = from.additionalValueType;
        this.aliasTypes = from.aliasTypes;
        this.backedEnum = from.backedEnum;
        this.discriminatorDefault = from.discriminatorDefault;
        this.defaultable = from.defaultable;
        this.namesModels = from.namesModels;
        this.closed = from.closed;
        this.copyKept = from.copyKept;
        this.copyReplaced = from.copyReplaced;
        this.additionalTypespec = from.additionalTypespec;
        return this;
    }

    /**
     * True when the model extends the object it composes with allOf (a discriminated base), so the
     * parent declares the fields it repeats and owns their decode check. A subtype of a union is not
     * one: the union holds no fields.
     */
    public boolean composesBase() {
        return composesBase;
    }

    /** True for an enum whose wire values are whole numbers. */
    public boolean integerEnum() {
        return integerEnum;
    }

    /** The enums the model's fields declare inline, nested in the model, in the order the fields use them. */
    public List<DecidedModel> nestedEnums() {
        return nestedEnums;
    }

    /**
     * Adds inline enums of another model to those this model declares: a model that merges the
     * properties of its composed variants prints the types of the variant's fields, so it declares the
     * enums they name. An enum whose name this model already declares is not added twice.
     */
    public void adoptNested(List<DecidedModel> enums) {
        List<DecidedModel> merged = new java.util.ArrayList<>(nestedEnums);
        for (DecidedModel candidate : enums) {
            boolean named = false;
            for (DecidedModel held : merged) {
                named |= held.typeName().equals(candidate.typeName());
            }
            if (!named) {
                merged.add(candidate);
            }
        }
        this.nestedEnums = Collections.unmodifiableList(merged);
    }

    /**
     * True when this union is the base class of its variants: the language makes a discriminated union
     * the parent of the variants it can claim, and this one claimed them. A union that is not is decoded
     * from its variants instead.
     */
    public boolean variantsExtendIt() {
        return kind == Kind.UNION && discriminator != null && variants.stream().anyMatch(Variant::derived);
    }

    /**
     * True when a union can hand its value to one handler per variant (D1103): every variant is a class
     * derived from the union or a type a value can be tested for. Two list variants, for example, are
     * one type at run time, so a union that holds them has no such method.
     */
    public boolean matchable() {
        return kind == Kind.UNION
                && !variants.isEmpty()
                && (variantsExtendIt() || variants.stream().allMatch(Variant::testable));
    }

    /** Records the field of the owning model that declares this nested enum. */
    DecidedModel declaredBy(String fieldName) {
        this.declaringField = fieldName;
        return this;
    }

    /** The name of the field that declares this nested enum, or null when the enum is not nested. */
    @Nullable
    public String declaringField() {
        return declaringField;
    }

    /**
     * True when the wire value of an enum has a primitive type, so a lookup compares it with
     * {@code ==} where an object is compared with {@code equals}.
     */
    public boolean rawPrimitive() {
        return rawPrimitive;
    }

    @Nullable
    private Literal.Kind rawKind;

    /** Records the kind of the wire values of an enum; called once, before the view is published. */
    DecidedModel rawKind(@Nullable Literal.Kind kind) {
        this.rawKind = kind;
        return this;
    }

    private List<String> modelFiles = Collections.emptyList();
    private List<TypeRef> typeRefs = Collections.emptyList();

    DecidedModel referencing(List<String> files) {
        this.modelFiles = Collections.unmodifiableList(files);
        return this;
    }

    /** The files of the other models this one names, in the order of the model names. */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<String> modelFiles() {
        return modelFiles;
    }

    DecidedModel printing(List<TypeRef> types) {
        this.typeRefs = Collections.unmodifiableList(new ArrayList<>(types));
        return this;
    }

    /** The types the file of this model prints, its nested enums included, each with the models it names. */
    public List<TypeRef> typeRefs() {
        List<TypeRef> all = new ArrayList<>(typeRefs);
        nestedEnums.forEach(nested -> all.addAll(nested.typeRefs()));
        return Collections.unmodifiableList(all);
    }

    private List<Mapping> composed = Collections.emptyList();

    DecidedModel composedBy(List<Mapping> mappings) {
        this.composed = Collections.unmodifiableList(mappings);
        return this;
    }

    /** The discriminator values that select a model composing this one; empty when nothing extends it. */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "the list is stored unmodifiable, or is the empty list")
    public List<Mapping> composed() {
        return composed;
    }

    /** True for a positional model of one item, which a tuple syntax writes with a trailing comma. */
    public boolean single() {
        return fields.size() == 1;
    }

    /** True when another model composes this one, so it is declared abstract. */
    public boolean extended() {
        return !composed.isEmpty();
    }

    /** True for a union none of whose variants is a model, so it is matched by the shape of its values. */
    public boolean valueUnion() {
        return kind == Kind.UNION && variants.stream()
                .allMatch(v -> v.shape() != null && v.shape().refName() == null);
    }

    /** True when the union maps discriminator values; with none, its variants are told apart by shape. */
    public boolean mapsDiscriminator() {
        return discriminator != null && !discriminatorMapping.isEmpty();
    }

    /** True for an enum whose wire values are strings. */
    public boolean stringValued() {
        return rawKind == Literal.Kind.STRING;
    }

    /** True for an enum whose wire values are 32-bit whole numbers. */
    public boolean int32Valued() {
        return rawKind == Literal.Kind.INT32;
    }

    /** True for an enum whose wire values are 64-bit whole numbers. */
    public boolean int64Valued() {
        return rawKind == Literal.Kind.INT64;
    }

    /** Records whether the wire value of this enum is compared by identity. */
    DecidedModel rawPrimitive(boolean primitive) {
        this.rawPrimitive = primitive;
        return this;
    }

    /** True when a field the model declares itself has its null refused at decode (see {@link Field#guarded()}). */
    public boolean guardsAny() {
        for (Field f : fields) {
            if (f.guarded() && !f.inherited()) {
                return true;
            }
        }
        return false;
    }

    /** The fields in the order a struct declares them: those with no default first, then the defaulted ones. */
    public List<Field> structFields() {
        List<Field> ordered = new java.util.ArrayList<>(fields);
        ordered.sort(java.util.Comparator.comparingInt(f -> f.defaultText() == null ? 0 : 1));
        return ordered;
    }

    /**
     * The fields a constructor must be given: required with no default, plus the required discriminator
     * and the required constant, whose default only names the one value they accept.
     */
    public List<Field> enforcedFields() {
        return select(fields, f -> f.required()
                && (f.defaultText() == null || f.discriminator || f.constant));
    }

    /** The fields held back from the string form of the model. */
    public List<Field> secretFields() {
        return select(structFields(), Field::redacted);
    }

    /** The required fields that must be present and not null. */
    public List<Field> requiredValueFields() {
        return select(structFields(), f -> f.required() && !f.nullable() && f.defaultText() == null);
    }

    /** The required fields whose key must be present but whose value may be null. */
    public List<Field> requiredNullableFields() {
        return select(structFields(), f -> f.required() && f.nullable() && f.defaultText() == null);
    }

    /** The fields whose null is written as an explicit null. */
    public List<Field> nullWrittenFields() {
        return select(structFields(), field -> field.writesNull() || field.threeState());
    }

    /** The fields that are a 32-bit integer, which a decoder range checks. */
    public List<Field> int32Fields() {
        return select(fields, f -> f.int32Scalar() || f.int32InlineEnum());
    }

    private static List<Field> select(List<Field> from, java.util.function.Predicate<Field> keep) {
        return from.stream().filter(keep).collect(java.util.stream.Collectors.toList());
    }

    private String additionalTypespec = "";

    /** Records the annotation of the additional values; called once, before the view is published. */
    DecidedModel annotations(String additional) {
        this.additionalTypespec = additional;
        return this;
    }

    /** True when a field is required, whether or not it has a default. */
    public boolean hasRequired() {
        return fields.stream().anyMatch(Field::required);
    }

    public boolean hasFields() {
        return !fields.isEmpty();
    }

    public boolean hasDurations() {
        return fields.stream().anyMatch(Field::holdsDuration);
    }

    public boolean hasDecimals() {
        return fields.stream().anyMatch(Field::holdsDecimal);
    }

    /** True when a field holds a secret, alone or in a list or map, which an encoder must write as its value. */
    public boolean hasSecretFields() {
        return fields.stream().anyMatch(Field::holdsSecret);
    }

    /** True when an encoder must rewrite what the standard one writes for a duration, a decimal or a secret. */
    public boolean rewritesFields() {
        return hasDurations() || hasDecimals() || hasSecretFields();
    }

    /** True when a field that may be absent takes its default while the model is read. */
    public boolean defaultsOptionalFields() {
        return !openProperties() && !closed
                && fields.stream().anyMatch(f -> !f.required() && f.defaultText() != null);
    }

    /** The number of elements of a tuple the language has a generic type for, or null. */
    @Nullable
    public Integer genericArity() {
        return genericArity;
    }

    DecidedModel genericArity(@Nullable Integer arity) {
        this.genericArity = arity;
        return this;
    }

    /**
     * The fields a constructor takes, in declared order: every required field, apart from a
     * discriminator that has its default.
     */
    public List<Field> constructorFields() {
        return fields.stream()
                .filter(f -> f.required() && !(f.holdsDiscriminator() && f.defaultText() != null))
                .collect(java.util.stream.Collectors.toList());
    }

    /** The fields a constructor sets from their default, in declared order. */
    public List<Field> presetFields() {
        List<Field> taken = constructorFields();
        return fields.stream()
                .filter(f -> f.defaultText() != null && !taken.contains(f))
                .collect(java.util.stream.Collectors.toList());
    }

    /** The printed types of the variants, each once, in declared order. */
    public List<String> distinctVariantTypes() {
        return variants.stream().map(Variant::typeText).distinct().collect(java.util.stream.Collectors.toList());
    }

    public boolean hasSecrets() {
        return fields.stream().anyMatch(Field::redacted);
    }

    /**
     * True when the model needs a written equality and string form in place of the derived ones: a
     * field's derived comparison is wrong, a field is a secret, or the model takes additional
     * properties, which the derived forms of a language leave out.
     */
    public boolean writtenEquality() {
        return openProperties() || hasSecrets() || fields.stream().anyMatch(f -> f.equality().custom());
    }

    /** True when the schema takes additional properties. */
    public boolean additionalNullable() {
        return additionalPropertiesType != null && !additionalPropertiesType.equals(additionalValueType);
    }

    public boolean openProperties() {
        return additionalValueType != null || additionalPropertiesType != null;
    }

    /** True for an enum whose wire values are booleans. */
    public boolean booleanValued() {
        return rawKind == Literal.Kind.BOOL;
    }

    /** The annotation of the values of additional properties; empty when the language declares no annotation form. */
    public String additionalTypespec() {
        return additionalTypespec;
    }

    public List<Member> members() {
        return members;
    }

    /** True when a variant of this union is a tuple. */
    public boolean hasTupleVariant() {
        return variants.stream().anyMatch(Variant::tuple);
    }

    public List<Variant> variants() {
        return variants;
    }

    /** True when a union variant is the top type, so every value is a variant of the union. */
    public boolean holdsAnyValue() {
        return variants.stream().anyMatch(variant -> "Object".equals(variant.typeText()));
    }

    /** The flags of this view by name, each a block printed when the flag is set. */
    public java.util.Map<String, java.util.List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }
}
