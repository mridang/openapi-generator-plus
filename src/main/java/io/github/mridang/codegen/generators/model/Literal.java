package io.github.mridang.codegen.generators.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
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
        /** A single-precision float; a field of that scalar retypes a FLOAT64 default to it. */
        FLOAT32,
        FLOAT64,
        DECIMAL,
        /** A date default, its value the ISO-8601 date. */
        DATE,
        /** A date-time default, its value the RFC 3339 date-time with milliseconds and a numeric offset. */
        DATE_TIME,
        /** A list of literals. */
        LIST,
        /** A set of literals (a {@code uniqueItems} list). */
        SET,
        /** A map of string keys to literals. */
        MAP,
        /** The JSON null. */
        NULL,
        /** A union built from one branch: the value is the branch index, the one item its literal. */
        UNION,
        /** A model built from field values: its entries by wire name. */
        MODEL
    }

    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    private final Kind kind;
    private final String value;
    private final List<Literal> items;
    private final Map<String, Literal> entries;

    private Literal(Kind kind, String value) {
        this(kind, value, List.of(), Map.of());
    }

    private Literal(Kind kind, String value, List<Literal> items, Map<String, Literal> entries) {
        this.kind = kind;
        this.value = value;
        this.items = items;
        this.entries = entries;
    }

    /** A list literal ({@code set} for a unique list) of the given items. */
    public static Literal list(boolean set, List<Literal> items) {
        return new Literal(set ? Kind.SET : Kind.LIST, "", List.copyOf(items), Map.of());
    }

    /** A map literal of the given entries, in order. */
    public static Literal map(Map<String, Literal> entries) {
        return new Literal(Kind.MAP, "", List.of(), java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(entries)));
    }

    /** A union built from the branch at {@code branch}, holding {@code inner}. */
    public static Literal union(int branch, Literal inner) {
        return new Literal(Kind.UNION, String.valueOf(branch), List.of(inner), Map.of());
    }

    /** A model built from the given field literals, by wire name and in order. */
    public static Literal model(Map<String, Literal> fields) {
        return new Literal(Kind.MODEL, "", List.of(),
                java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(fields)));
    }

    /** The JSON null. */
    public static Literal nullValue() {
        return new Literal(Kind.NULL, "");
    }

    /** The items of a list or set literal. */
    public List<Literal> items() {
        return items;
    }

    /** The entries of a map literal. */
    public Map<String, Literal> entries() {
        return entries;
    }

    /** Returns a literal of {@code kind} with the given text. */
    public static Literal of(Kind kind, String value) {
        return new Literal(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(value, "value"));
    }

    /** Returns the literal kind that a scalar of {@code scalar} may carry as a default, if any. */
    public static Optional<Kind> forScalar(TypeNode.ScalarKind scalar) {
        switch (scalar) {
            case STRING:
            case DATE:
            case DATE_TIME:
            case TIME:
            case DURATION:
            case UUID:
            case URI:
            case BYTES:
                return Optional.of(Kind.STRING);
            case BOOL:
                return Optional.of(Kind.BOOL);
            case INT32:
                return Optional.of(Kind.INT32);
            case INT64:
                return Optional.of(Kind.INT64);
            case FLOAT32:
            case FLOAT64:
                return Optional.of(Kind.FLOAT64);
            case DECIMAL:
                return Optional.of(Kind.DECIMAL);
            default:
                return Optional.empty();
        }
    }

    /** Returns true when {@code text} is a valid literal of {@code kind}. */
    public static boolean fits(Kind kind, String text) {
        switch (kind) {
            case BOOL:
                return "true".equals(text) || "false".equals(text);
            case INT32:
                return INTEGER.matcher(text).matches() && fitsInt(text);
            case INT64:
                return INTEGER.matcher(text).matches();
            case FLOAT32:
            case FLOAT64:
            case DECIMAL:
                return isDecimal(text);
            default:
                return true;
        }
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
        if (!(o instanceof Literal)) {
            return false;
        }
        Literal other = (Literal) o;
        return other.kind == kind && other.value.equals(value) && other.items.equals(items)
                && other.entries.equals(entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, value, items, entries);
    }

    @Override
    public String toString() {
        return kind + ":" + value + (items.isEmpty() ? "" : items) + (entries.isEmpty() ? "" : entries);
    }
}
