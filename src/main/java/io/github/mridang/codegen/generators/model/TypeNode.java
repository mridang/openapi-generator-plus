package io.github.mridang.codegen.generators.model;

import java.util.Objects;

/**
 * An immutable type of a field, an item, a variant or an additional-properties value. The kinds
 * are closed (the constructor is private), and no node carries a schema. A reference to a model is
 * a {@link Ref} to its id, so a dangling reference is a graph error (invariant I1), not a string.
 */
public abstract class TypeNode {

    /** The scalar kinds a language maps to its own type text. */
    public enum ScalarKind {
        STRING,
        BOOL,
        INT32,
        INT64,
        FLOAT32,
        FLOAT64,
        DECIMAL,
        DATE,
        DATE_TIME,
        UUID,
        URI,
        BYTES,
        ANY,
        NULL,
        /** A 16-bit integer; a language that declares no text for it writes its {@code INT32}. */
        INT16,
        /** A number with no format; a language that declares no text for it writes its {@code FLOAT64}. */
        NUMBER,
        /** A time of day; a language that declares no text for it writes its {@code STRING}. */
        TIME,
        /** A duration; a language that declares no text for it writes its {@code STRING}. */
        DURATION,
        /** An uploaded or downloaded binary body; a language that declares no text writes its {@code BYTES}. */
        BINARY,
        /** An IPv4 address ({@code format: ipv4}); optional, see {@link #optional()}. */
        IPV4,
        /** An IPv6 address ({@code format: ipv6}); optional, see {@link #optional()}. */
        IPV6,
        /** A password ({@code format: password}); a language that declares no text writes its {@code STRING}. */
        PASSWORD,
        /**
         * A free-form object ({@code type: object} with no properties); a language that declares no
         * text writes its {@code ANY}.
         */
        OBJECT;

        /**
         * The kind whose text a descriptor uses when it declares none for this one, or null for a
         * kind every descriptor must declare. The kinds with a fallback were added after the first
         * descriptors, so a descriptor that predates them stays complete.
         */
        @javax.annotation.Nullable
        public ScalarKind fallback() {
            switch (this) {
                case INT16:
                    return INT32;
                case NUMBER:
                    return FLOAT64;
                case TIME:
                case DURATION:
                case IPV4:
                case IPV6:
                case PASSWORD:
                    return STRING;
                case BINARY:
                    return BYTES;
                case OBJECT:
                    return ANY;
                default:
                    return null;
            }
        }

        /**
         * True for a kind a descriptor may leave out with no fallback: openapi-generator's type key
         * for it then stays unmapped, as it was before the kind existed, so a descriptor that
         * predates it keeps its output.
         */
        public boolean optional() {
            return this == IPV4 || this == IPV6;
        }

        /** True for the integer and number kinds. */
        public boolean isNumeric() {
            switch (this) {
                case INT16:
                case INT32:
                case INT64:
                case FLOAT32:
                case FLOAT64:
                case DECIMAL:
                case NUMBER:
                    return true;
                default:
                    return false;
            }
        }
    }

    /**
     * Where a scalar came from: a declared type, an integer the normalizer widened (#270), or a
     * number declared with no format, which a language may spell apart from a declared double.
     */
    public enum Origin {
        DECLARED,
        UNFORMATTED_INTEGER,
        UNFORMATTED_NUMBER
    }

    /** How a scalar appears on the wire. */
    public enum Wire {
        JSON_STRING,
        JSON_NUMBER
    }

    private TypeNode() {
    }

    /** A scalar. Its value-type flag is a property of its kind, so no caller sets it. */
    public static final class Scalar extends TypeNode {
        private final ScalarKind kind;
        private final Origin origin;
        private final Wire wire;
        @javax.annotation.Nullable
        private final String format;

        private Scalar(ScalarKind kind, Origin origin, Wire wire, @javax.annotation.Nullable String format) {
            this.format = format;
            this.kind = Objects.requireNonNull(kind, "kind");
            this.origin = Objects.requireNonNull(origin, "origin");
            this.wire = Objects.requireNonNull(wire, "wire");
            if (origin == Origin.UNFORMATTED_INTEGER && kind != ScalarKind.INT64) {
                throw new IllegalArgumentException(
                        "an unformatted integer is only an INT64 scalar, not " + kind);
            }
        }

        /** Returns a declared scalar of {@code kind} on the JSON wire as {@code wire}. */
        public static Scalar of(ScalarKind kind, Wire wire) {
            return new Scalar(kind, Origin.DECLARED, wire, null);
        }

        /** Returns a scalar with an explicit origin. */
        public static Scalar of(ScalarKind kind, Origin origin, Wire wire) {
            return new Scalar(kind, origin, wire, null);
        }

        /**
         * Returns a string scalar that keeps the declared {@code format} no scalar kind names (such as
         * {@code email}), so a descriptor can give that format its own type text.
         */
        public static Scalar ofFormat(ScalarKind kind, Origin origin, Wire wire, String format) {
            return new Scalar(kind, origin, wire, format);
        }

        /** The declared format no scalar kind names, or null. */
        @javax.annotation.Nullable
        public String format() {
            return format;
        }

        public ScalarKind kind() {
            return kind;
        }

        public Origin origin() {
            return origin;
        }

        public Wire wire() {
            return wire;
        }

        /** True for kinds a language holds by value (a null guard is needed for them). */
        public boolean valueType() {
            switch (kind) {
                case BOOL:
                case INT32:
                case INT64:
                case FLOAT32:
                case FLOAT64:
                case DECIMAL:
                case DATE:
                case DATE_TIME:
                case TIME:
                case DURATION:
                case UUID:
                    return true;
                default:
                    return false;
            }
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Scalar)) {
                return false;
            }
            Scalar s = (Scalar) o;
            return s.kind == kind && s.origin == origin && s.wire == wire && Objects.equals(s.format, format);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, origin, wire, format);
        }

        @Override
        public String toString() {
            return "Scalar(" + kind + "," + origin + "," + wire + ")";
        }
    }

    /** A list of items. Items keep their declared order; {@code unique} records uniqueItems. */
    public static final class ListOf extends TypeNode {
        private final TypeNode item;
        private final boolean unique;
        private final boolean nullableItem;

        public ListOf(TypeNode item, boolean unique) {
            this(item, unique, false);
        }

        /** @param nullableItem true when an item may be null */
        public ListOf(TypeNode item, boolean unique, boolean nullableItem) {
            this.item = Objects.requireNonNull(item, "item");
            this.unique = unique;
            this.nullableItem = nullableItem;
        }

        /** True when an item may be null. */
        public boolean nullableItem() {
            return nullableItem;
        }

        public TypeNode item() {
            return item;
        }

        public boolean unique() {
            return unique;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof ListOf)) {
                return false;
            }
            ListOf l = (ListOf) o;
            return l.unique == unique && l.nullableItem == nullableItem && l.item.equals(item);
        }

        @Override
        public int hashCode() {
            return Objects.hash(item, unique, nullableItem);
        }

        @Override
        public String toString() {
            return "ListOf(" + item + (unique ? ",unique" : "") + ")";
        }
    }

    /** A map from strings to values. A free-form object is a map, not a reference to a model. */
    public static final class MapOf extends TypeNode {
        private final TypeNode value;
        private final boolean freeForm;
        private final boolean nullableValue;

        public MapOf(TypeNode value) {
            this(value, false);
        }

        /** A map; {@code freeForm} is true for an object that declares neither properties nor additionalProperties. */
        public MapOf(TypeNode value, boolean freeForm) {
            this(value, freeForm, false);
        }

        /** @param nullableValue true when a value may be null */
        public MapOf(TypeNode value, boolean freeForm, boolean nullableValue) {
            this.value = Objects.requireNonNull(value, "value");
            this.freeForm = freeForm;
            this.nullableValue = nullableValue;
        }

        /** True when a value may be null. */
        public boolean nullableValue() {
            return nullableValue;
        }

        public TypeNode value() {
            return value;
        }

        /** True for an object that declares neither properties nor additionalProperties. */
        public boolean freeForm() {
            return freeForm;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof MapOf && ((MapOf) o).value.equals(value) && ((MapOf) o).freeForm == freeForm
                    && ((MapOf) o).nullableValue == nullableValue;
        }

        @Override
        public int hashCode() {
            return Objects.hash("map", value, freeForm, nullableValue);
        }

        @Override
        public String toString() {
            return "MapOf(" + value + ")";
        }
    }

    /** A fixed-length positional tuple (a {@code prefixItems} schema), written in the language's tuple syntax. */
    public static final class Tuple extends TypeNode {
        private final java.util.List<TypeNode> items;

        public Tuple(java.util.List<TypeNode> items) {
            if (Objects.requireNonNull(items, "items").isEmpty()) {
                throw new IllegalArgumentException("a tuple has at least one item");
            }
            this.items = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
        }

        public java.util.List<TypeNode> items() {
            return items;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Tuple && ((Tuple) o).items.equals(items);
        }

        @Override
        public int hashCode() {
            return Objects.hash("tuple", items);
        }

        @Override
        public String toString() {
            return "Tuple" + items;
        }
    }

    /** A reference to a declared model. */
    public static final class Ref extends TypeNode {
        private final ModelId target;

        public Ref(ModelId target) {
            this.target = Objects.requireNonNull(target, "target");
        }

        public ModelId target() {
            return target;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Ref && ((Ref) o).target.equals(target);
        }

        @Override
        public int hashCode() {
            return Objects.hash("ref", target);
        }

        @Override
        public String toString() {
            return "Ref(" + target + ")";
        }
    }
}
