package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;

/**
 * What a value is, as a template that encodes, decodes or checks it needs to know: a scalar of one
 * kind, a list or a map of another shape, or a reference to a model of one kind. The shared
 * generator decides it; a template only branches on the flags and prints the names.
 */
public final class Shape {

    /** The structural kind of a value. */
    public enum Kind {
        SCALAR,
        LIST,
        MAP,
        TUPLE,
        OBJECT,
        ENUM,
        UNION
    }

    private final Kind kind;
    @Nullable
    private final TypeNode.Scalar scalar;
    @Nullable
    private final Shape item;
    @Nullable
    private final String refName;
    private final String typeText;
    private final boolean nullable;
    private final boolean unique;
    private final boolean freeForm;
    private final boolean classBacked;
    private boolean uniqueAsList;
    private boolean secret;
    @Nullable
    private String rawText;
    private final java.util.List<String> variantTypes;

    private Shape(Kind kind, @Nullable TypeNode.Scalar scalar, @Nullable Shape item, @Nullable String refName,
            String typeText, boolean nullable, boolean unique, boolean freeForm, boolean classBacked,
            java.util.List<String> variantTypes) {
        this.kind = kind;
        this.scalar = scalar;
        this.item = item;
        this.refName = refName;
        this.typeText = typeText;
        this.nullable = nullable;
        this.unique = unique;
        this.freeForm = freeForm;
        this.classBacked = classBacked;
        this.variantTypes = java.util.Collections.unmodifiableList(variantTypes);
    }

    private ShapeCodec codec = ShapeCodec.none();

    /** Gives the shape, and every shape inside it, the rules that write its read and write expressions. */
    Shape coded(ShapeCodec rules) {
        this.codec = rules;
        if (item != null) {
            item.coded(rules);
        }
        return this;
    }

    /** The expressions of the language's codec for a value of this shape, by the name of their rule set. */
    public java.util.Map<String, String> coded() {
        return codedAs("", "");
    }

    /** The expressions of the language's codec for a field of this shape, by the name of their rule set. */
    java.util.Map<String, String> codedAs(String name, String wire) {
        return ShapeCodec.view(codec, this, name, wire);
    }

    static Shape scalar(TypeNode.Scalar scalar, String typeText, boolean nullable) {
        return new Shape(Kind.SCALAR, scalar, null, null, typeText, nullable, false, false, false,
                java.util.Collections.<String>emptyList());
    }

    static Shape list(Shape item, boolean unique, String typeText, boolean nullable) {
        return new Shape(Kind.LIST, null, item, null, typeText, nullable, unique, false, false,
                java.util.Collections.<String>emptyList());
    }

    /** A list whose schema asks for unique items that the language cannot hold in a set. */
    static Shape uniqueAsList(Shape item, String typeText, boolean nullable) {
        Shape shape = list(item, false, typeText, nullable);
        shape.uniqueAsList = true;
        return shape;
    }

    static Shape map(Shape value, boolean freeForm, String typeText, boolean nullable) {
        return new Shape(Kind.MAP, null, value, null, typeText, nullable, false, freeForm, false,
                java.util.Collections.<String>emptyList());
    }

    /** A reference to a tuple model of {@code arity} elements. */
    static Shape tuple(String typeText, boolean nullable, int arity) {
        Shape shape = tuple(typeText, nullable);
        shape.arity = arity;
        return shape;
    }

    private int arity;

    /** The number of elements of a tuple, or 0 for any other shape. */
    public int arity() {
        return arity;
    }

    static Shape tuple(String typeText, boolean nullable) {
        return new Shape(Kind.TUPLE, null, null, null, typeText, nullable, false, false, false,
                java.util.Collections.<String>emptyList());
    }

    static Shape reference(Kind kind, String refName, boolean nullable, boolean classBacked,
            java.util.List<String> variantTypes) {
        return new Shape(kind, null, null, refName, refName, nullable, false, false, classBacked, variantTypes);
    }

    /** A reference to an enum whose values are written as {@code raw}. */
    Shape backedBy(@Nullable String raw) {
        this.rawText = raw;
        return this;
    }

    /** The type of the wire values of the enum a reference names, or null for any other shape. */
    @Nullable
    public String rawText() {
        return rawText;
    }

    private boolean floatBacked;

    Shape backedByFloat(boolean floating) {
        this.floatBacked = floating;
        return this;
    }

    /**
     * True for an enum whose wire values are floating-point numbers. JSON writes a whole one of
     * them without a fraction, so a reader takes any number token for it, not only a fractional one.
     */
    public boolean floatBacked() {
        return floatBacked;
    }

    /**
     * Marks a password scalar the language holds as its secret type (D288), so a codec wraps it when it
     * reads and unwraps it when it writes, instead of casting it or writing it as it is.
     */
    Shape asSecret() {
        this.secret = kind == Kind.SCALAR && is(TypeNode.ScalarKind.PASSWORD);
        return this;
    }

    /** True for a scalar held as the secret type: its JSON value is a string the codec wraps and unwraps. */
    public boolean secret() {
        return secret;
    }

    /** True for a scalar a decoder takes over by a cast: its JSON value already is the value. */
    public boolean castable() {
        return kind == Kind.SCALAR && !secret && (bool() || any() || time()
                || is(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.URI, TypeNode.ScalarKind.PASSWORD,
                        TypeNode.ScalarKind.NULL, TypeNode.ScalarKind.BINARY));
    }

    /** True for a scalar an encoder writes unchanged: the JSON encoder takes the value itself. */
    public boolean writtenAsIs() {
        return kind == Kind.SCALAR && !secret && !date() && !dateTime() && !uuid() && !duration() && !bytes()
                && !decimalString();
    }

    /** True for a value an encoder must convert before the JSON encoder takes it. */
    public boolean projected() {
        return kind == Kind.TUPLE || (kind == Kind.SCALAR && !writtenAsIs());
    }

    /** True for a reference to a model. */
    public boolean named() {
        return refName != null;
    }

    public Kind kind() {
        return kind;
    }

    /** The item of a list or the value of a map, or null. */
    @Nullable
    public Shape item() {
        return item;
    }

    /** The innermost value of nested lists and maps: the shape itself when it holds none. */
    public Shape leaf() {
        return item == null ? this : item.leaf();
    }

    /** The type name of the referenced model, or null for anything but a reference. */
    @Nullable
    public String refName() {
        return refName;
    }

    /**
     * The name of the enum this shape holds below its first level: in the values of a map, or in
     * the items of a list of lists or of maps, at any depth. Null for an enum itself and for a
     * plain list of an enum, which a reader checks where it reads them, and for any other shape.
     */
    @Nullable
    public String nestedEnumName() {
        if (item == null) {
            return null;
        }
        final Shape leaf = leaf();
        final boolean plainList = kind == Kind.LIST && item.kind == Kind.ENUM;
        return leaf.kind == Kind.ENUM && !plainList ? leaf.refName : null;
    }

    /** The printed type, without a presence or null wrapper. */
    public String typeText() {
        return typeText;
    }

    /** True when an item of a list, or a value of a map, may be null. Always false for a field itself. */
    public boolean nullable() {
        return nullable;
    }

    /** True for a list whose items are unique. */
    public boolean unique() {
        return unique;
    }

    /** True for a list of unique items that is printed as a list, so its wire order is still a set's. */
    public boolean uniqueAsList() {
        return uniqueAsList;
    }

    /** True for a map that is a free-form object. */
    public boolean freeForm() {
        return freeForm;
    }

    /** The variant types of a referenced union, in declared order. */
    public java.util.List<String> variantTypes() {
        return variantTypes;
    }

    /** What a list, or a list of lists, holds at the bottom; this shape itself when it is no list. */
    public Shape element() {
        return kind == Kind.LIST && item != null ? item.element() : this;
    }

    public boolean list() {
        return kind == Kind.LIST;
    }

    public boolean map() {
        return kind == Kind.MAP;
    }

    public boolean tuple() {
        return kind == Kind.TUPLE;
    }

    public boolean object() {
        return kind == Kind.OBJECT;
    }

    public boolean enumeration() {
        return kind == Kind.ENUM;
    }

    public boolean union() {
        return kind == Kind.UNION;
    }

    /** True for a union that has no class of its own, so it is decoded from its variants. */
    public boolean unionAlias() {
        return kind == Kind.UNION && !classBacked;
    }

    private boolean is(TypeNode.ScalarKind... kinds) {
        if (scalar != null) {
            for (TypeNode.ScalarKind k : kinds) {
                if (scalar.kind() == k) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasFormat(String format) {
        return scalar != null && format.equals(scalar.format());
    }

    public boolean int32() {
        return is(TypeNode.ScalarKind.INT32, TypeNode.ScalarKind.INT16);
    }

    /** An integer the author declared {@code format: int64}. */
    public boolean int64() {
        return is(TypeNode.ScalarKind.INT64) && scalar != null
                && scalar.origin() != TypeNode.Origin.UNFORMATTED_INTEGER;
    }

    /** An integer with no format. */
    public boolean unformattedInteger() {
        return is(TypeNode.ScalarKind.INT64) && scalar != null
                && scalar.origin() == TypeNode.Origin.UNFORMATTED_INTEGER;
    }

    /** A binary floating point number. */
    public boolean floating() {
        return is(TypeNode.ScalarKind.FLOAT32, TypeNode.ScalarKind.FLOAT64, TypeNode.ScalarKind.NUMBER);
    }

    public boolean decimal() {
        return is(TypeNode.ScalarKind.DECIMAL);
    }

    /** A decimal the schema asks for, not a number with no format that the language prints as a float. */
    public boolean declaredDecimal() {
        return decimal() && scalar != null && scalar.origin() != TypeNode.Origin.UNFORMATTED_NUMBER;
    }

    /** A number read as a binary float: a float, or a number with no format a language prints as one. */
    public boolean floatLike() {
        return floating() || (decimal() && !declaredDecimal());
    }

    /** A {@link #declaredDecimal()} written as a JSON number. */
    public boolean declaredDecimalNumber() {
        return declaredDecimal() && decimalNumber();
    }

    /** A decimal written as a JSON number. */
    public boolean decimalNumber() {
        return decimal() && scalar != null && scalar.wire() == TypeNode.Wire.JSON_NUMBER;
    }

    /** A decimal written as a JSON string. */
    public boolean decimalString() {
        return decimal() && scalar != null && scalar.wire() == TypeNode.Wire.JSON_STRING;
    }

    public boolean bool() {
        return is(TypeNode.ScalarKind.BOOL);
    }

    /** A value held as its text: a string, a URI, an IP address or a password. */
    public boolean text() {
        return is(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.URI, TypeNode.ScalarKind.IPV4,
                TypeNode.ScalarKind.IPV6, TypeNode.ScalarKind.PASSWORD);
    }

    public boolean uri() {
        return is(TypeNode.ScalarKind.URI);
    }

    public boolean ipv4() {
        return is(TypeNode.ScalarKind.IPV4);
    }

    public boolean ipv6() {
        return is(TypeNode.ScalarKind.IPV6);
    }

    public boolean password() {
        return is(TypeNode.ScalarKind.PASSWORD) || hasFormat("password");
    }

    public boolean uuid() {
        return is(TypeNode.ScalarKind.UUID);
    }

    public boolean date() {
        return is(TypeNode.ScalarKind.DATE);
    }

    public boolean dateTime() {
        return is(TypeNode.ScalarKind.DATE_TIME);
    }

    public boolean time() {
        return is(TypeNode.ScalarKind.TIME);
    }

    public boolean duration() {
        return is(TypeNode.ScalarKind.DURATION);
    }

    /** A value of any type: the language's free-form value. */
    public boolean any() {
        return is(TypeNode.ScalarKind.ANY);
    }

    /** Bytes that travel as base64 text ({@code format: byte}). */
    public boolean bytes() {
        return is(TypeNode.ScalarKind.BYTES);
    }

    /** A string that declares no format of its own. */
    public boolean plainText() {
        return is(TypeNode.ScalarKind.STRING) && scalar != null && scalar.format() == null;
    }

    /** A value a decoder takes as it is: no check of its own applies to it. */
    public boolean asIs() {
        return kind == Kind.TUPLE || (kind == Kind.SCALAR && !decimal() && !bytes() && !dateTime() && !date()
                && !int32() && !int64() && !unformattedInteger() && !bool() && !floating() && !text());
    }

    /** True when the value is, or a list or map in it holds, a declared 64-bit integer. */
    public boolean holdsInt64() {
        return int64() || (item != null && item.holdsInt64());
    }

    /** True for an integer of any width, and for a container at any depth whose innermost value is one. */
    public boolean holdsInteger() {
        return int32() || int64() || unformattedInteger() || (item != null && item.holdsInteger());
    }

    @Override
    public String toString() {
        return "Shape(" + kind + "," + typeText + ")";
    }
}
