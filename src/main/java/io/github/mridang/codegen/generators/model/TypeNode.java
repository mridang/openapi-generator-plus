package io.github.mridang.codegen.generators.model;

import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * An immutable type of a field, an item, a variant or an additional-properties value. The kinds
 * are closed (the interface is sealed), and no node carries a schema. A reference to a model is
 * a {@link Ref} to its id, so a dangling reference is a graph error (invariant I1), not a string.
 */
public sealed interface TypeNode {

    /** The scalar kinds a language maps to its own type text. */
    enum ScalarKind {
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
        @Nullable
        public ScalarKind fallback() {
            return switch (this) {
                case INT16 -> INT32;
                case NUMBER -> FLOAT64;
                case TIME, DURATION, IPV4, IPV6, PASSWORD -> STRING;
                case BINARY -> BYTES;
                case OBJECT -> ANY;
                default -> null;
            };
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
            return switch (this) {
                case INT16, INT32, INT64, FLOAT32, FLOAT64, DECIMAL, NUMBER -> true;
                default -> false;
            };
        }
    }

    /**
     * Where a scalar came from: a declared type, an integer the normalizer widened (#270), or a
     * number declared with no format, which a language may spell apart from a declared double.
     */
    enum Origin {
        DECLARED,
        UNFORMATTED_INTEGER,
        UNFORMATTED_NUMBER
    }

    /** How a scalar appears on the wire. */
    enum Wire {
        JSON_STRING,
        JSON_NUMBER
    }

    /**
     * A scalar. Its value-type flag is a property of its kind, so no caller sets it.
     *
     * @param format the declared format no scalar kind names, or null
     */
    record Scalar(ScalarKind kind, Origin origin, Wire wire, @Nullable String format) implements TypeNode {

        public Scalar {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(wire, "wire");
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

        /** True for kinds a language holds by value (a null guard is needed for them). */
        public boolean valueType() {
            return switch (kind) {
                case BOOL, INT32, INT64, FLOAT32, FLOAT64, DECIMAL, DATE, DATE_TIME, TIME, DURATION, UUID -> true;
                default -> false;
            };
        }

        @Override
        public String toString() {
            return "Scalar(" + kind + "," + origin + "," + wire + ")";
        }
    }

    /**
     * A list of items. Items keep their declared order.
     *
     * @param unique records uniqueItems
     * @param nullableItem true when an item may be null
     */
    record ListOf(TypeNode item, boolean unique, boolean nullableItem) implements TypeNode {

        public ListOf {
            Objects.requireNonNull(item, "item");
        }

        public ListOf(TypeNode item, boolean unique) {
            this(item, unique, false);
        }

        @Override
        public String toString() {
            return "ListOf(" + item + (unique ? ",unique" : "") + ")";
        }
    }

    /**
     * A map from strings to values. A free-form object is a map, not a reference to a model.
     *
     * @param freeForm true for an object that declares neither properties nor additionalProperties
     * @param nullableValue true when a value may be null
     */
    record MapOf(TypeNode value, boolean freeForm, boolean nullableValue) implements TypeNode {

        public MapOf {
            Objects.requireNonNull(value, "value");
        }

        public MapOf(TypeNode value) {
            this(value, false);
        }

        public MapOf(TypeNode value, boolean freeForm) {
            this(value, freeForm, false);
        }

        @Override
        public String toString() {
            return "MapOf(" + value + ")";
        }
    }

    /** A fixed-length positional tuple (a {@code prefixItems} schema), written in the language's tuple syntax. */
    record Tuple(List<TypeNode> items) implements TypeNode {

        public Tuple {
            if (Objects.requireNonNull(items, "items").isEmpty()) {
                throw new IllegalArgumentException("a tuple has at least one item");
            }
            items = List.copyOf(items);
        }

        @Override
        public String toString() {
            return "Tuple" + items;
        }
    }

    /** A reference to a declared model. */
    record Ref(ModelId target) implements TypeNode {

        public Ref {
            Objects.requireNonNull(target, "target");
        }

        @Override
        public String toString() {
            return "Ref(" + target + ")";
        }
    }
}
