package io.github.mridang.codegen.generators.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** A default value, held as its kind and its unformatted text. */
public final class Literal {

    /** The kind of a literal, which the descriptor prints with its own pattern. */
    public enum Kind {
        STRING,
        BOOL,
        INT32,
        INT64,
        /**
         * A whole number of an unformatted integer, which is 64-bit by the rules of the shared
         * model but is printed with the language's own integer literal, and never with a suffix
         * that only the 64-bit type takes. A language that declares no pattern of its own for it
         * prints the {@link #INT64} pattern, so only a language that types the field apart changes.
         */
        UNFORMATTED_INTEGER,
        /** A single-precision float; a field of that scalar retypes a FLOAT64 default to it. */
        FLOAT32,
        FLOAT64,
        DECIMAL,
        /** A date default, its value the ISO-8601 date. */
        DATE,
        /** A date-time default, its value the RFC 3339 date-time with milliseconds and a numeric offset. */
        DATE_TIME
    }

    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    private final Kind kind;
    private final String value;

    private Literal(Kind kind, String value) {
        this.kind = kind;
        this.value = value;
    }

    /** Returns a literal of {@code kind} with the given text. */
    public static Literal of(Kind kind, String value) {
        return new Literal(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(value, "value"));
    }

    /** Returns the literal kind that a scalar of {@code scalar} may carry as a default, if any. */
    public static Optional<Kind> forScalar(TypeNode.ScalarKind scalar) {
        return switch (scalar) {
            case STRING,
                    DATE,
                    DATE_TIME,
                    TIME,
                    DURATION,
                    UUID,
                    URI,
                    BYTES,
                    BINARY,
                    PASSWORD,
                    IPV4,
                    IPV6 ->
                    Optional.of(Kind.STRING);
            case BOOL -> Optional.of(Kind.BOOL);
            case INT32 -> Optional.of(Kind.INT32);
            case INT64 -> Optional.of(Kind.INT64);
            case FLOAT32, FLOAT64 -> Optional.of(Kind.FLOAT64);
            case DECIMAL, NUMBER -> Optional.of(Kind.DECIMAL);
            default -> Optional.empty();
        };
    }

    /**
     * Returns the literal kind that a default of {@code scalar} carries: the unformatted kind for an
     * unformatted integer, otherwise the kind of its scalar kind.
     */
    public static Optional<Kind> forScalar(TypeNode.Scalar scalar) {
        if (scalar.origin() == TypeNode.Origin.UNFORMATTED_INTEGER) {
            return Optional.of(Kind.UNFORMATTED_INTEGER);
        }
        return forScalar(scalar.kind());
    }

    /** Returns true when {@code text} is a valid literal of {@code kind}. */
    public static boolean fits(Kind kind, String text) {
        return switch (kind) {
            case BOOL -> "true".equals(text) || "false".equals(text);
            case INT32 -> INTEGER.matcher(text).matches() && fitsInt(text);
            case INT64, UNFORMATTED_INTEGER -> INTEGER.matcher(text).matches();
            case FLOAT32, FLOAT64, DECIMAL -> isDecimal(text);
            default -> true;
        };
    }

    private static boolean fitsInt(String text) {
        try {
            Integer.parseInt(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isDecimal(String text) {
        try {
            new BigDecimal(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public Kind kind() {
        return kind;
    }

    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Literal other)) {
            return false;
        }
        return other.kind == kind && other.value.equals(value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, value);
    }

    @Override
    public String toString() {
        return kind + ":" + value;
    }
}
