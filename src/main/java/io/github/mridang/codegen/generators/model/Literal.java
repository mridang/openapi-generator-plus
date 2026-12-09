package io.github.mridang.codegen.generators.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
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
        /** An empty array default; its value is empty. */
        EMPTY_LIST,
        /** An empty object default of a map; its value is empty. */
        EMPTY_MAP,
        /** A list default; its items are the element literals. */
        LIST,
        /** A map default; its entries are the value literals by key. */
        MAP,
        /** A model default; its entries are the field literals by wire name. */
        OBJECT,
        /** A union default; it holds the literal of the one variant that took it, and that variant's index. */
        UNION
    }

    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    private final Kind kind;
    private final String value;
    private final List<Literal> items;
    private final Map<String, Literal> entries;
    private final int branch;

    private Literal(Kind kind, String value) {
        this(kind, value, List.of(), Map.of(), -1);
    }

    private Literal(Kind kind, String value, List<Literal> items, Map<String, Literal> entries, int branch) {
        this.kind = kind;
        this.value = value;
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        this.branch = branch;
    }

    /** A list default of {@code items}. */
    public static Literal list(List<Literal> items) {
        return new Literal(Kind.LIST, "", items, Map.of(), -1);
    }

    /** A map default of {@code entries}, by key, in the order given. */
    public static Literal map(Map<String, Literal> entries) {
        return new Literal(Kind.MAP, "", List.of(), entries, -1);
    }

    /** A model default of {@code fields}, by wire name, in the order given. */
    public static Literal object(Map<String, Literal> fields) {
        return new Literal(Kind.OBJECT, "", List.of(), fields, -1);
    }

    /** A union default: {@code inner} is the literal of the variant at index {@code branch}. */
    public static Literal union(int branch, Literal inner) {
        return new Literal(Kind.UNION, "", List.of(inner), Map.of(), branch);
    }

    /** The element literals of a list, or the one literal of a union; empty for any other kind. */
    public List<Literal> items() {
        return items;
    }

    /** The value literals of a map by key, or the field literals of a model by wire name. */
    public Map<String, Literal> entries() {
        return entries;
    }

    /** The index of the variant a union default took, or -1. */
    public int branch() {
        return branch;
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
                && other.entries.equals(entries) && other.branch == branch;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, value, items, entries, branch);
    }

    @Override
    public String toString() {
        return kind + ":" + value + items + entries;
    }
}
