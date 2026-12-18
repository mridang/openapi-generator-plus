package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An enum. Its raw kind follows its schema's type and values ({@link #rawKindOf(String, List)}):
 * a {@code type: string} enum of digits is still text. Its member names are numbered like numbers
 * only when the schema says the values are numbers.
 */
public final class EnumModel extends Model {

    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    private final List<Model.Member> members;
    @Nullable
    private final Literal defaultValue;
    private final Literal.Kind rawKind;
    private final boolean numeric;

    /** An enum whose raw kind is inferred from its members, as for a schema with no type. */
    public EnumModel(ModelId id, @Nullable String doc, List<Model.Member> members, @Nullable Literal defaultValue) {
        this(id, doc, members, defaultValue, rawKindOf(members), false);
    }

    /**
     * @param rawKind the kind of the wire values, which every member must fit
     * @param numeric whether the schema types the values as numbers, which names them as numbers
     */
    public EnumModel(ModelId id, @Nullable String doc, List<Model.Member> members, @Nullable Literal defaultValue,
            Literal.Kind rawKind, boolean numeric) {
        super(id, doc);
        this.members = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(members, "members")));
        this.defaultValue = defaultValue;
        this.rawKind = Objects.requireNonNull(rawKind, "rawKind");
        this.numeric = numeric;
    }

    /**
     * Returns the raw kind of an enum's schema type and values: a {@code string} type is STRING, a
     * {@code boolean} type is BOOL when every value is a boolean, an {@code integer} type is INT32 or
     * INT64 when every value is a whole number and FLOAT64 for other numbers, a {@code number} type
     * is FLOAT64 when every value is a number (INT32 or INT64 when all are whole), and a schema with
     * no type is inferred from its values the same way. Anything else is STRING.
     *
     * @param type the schema type, or null
     * @param values the non-null values, in declared order
     */
    public static Literal.Kind rawKindOf(@Nullable String type, List<?> values) {
        boolean allBoolean = values.stream().allMatch(Boolean.class::isInstance);
        boolean allNumbers = values.stream().allMatch(Number.class::isInstance);
        boolean allWhole = allNumbers && values.stream().allMatch(v -> isWhole((Number) v));
        String t = type == null ? "" : type;
        switch (t) {
            case "string":
                return Literal.Kind.STRING;
            case "boolean":
                return allBoolean ? Literal.Kind.BOOL : Literal.Kind.STRING;
            case "integer":
                if (!allNumbers) {
                    return Literal.Kind.STRING;
                }
                return allWhole ? wholeKind(values) : Literal.Kind.FLOAT64;
            case "number":
                if (!allNumbers) {
                    return Literal.Kind.STRING;
                }
                return Literal.Kind.FLOAT64;
            default:
                if (values.isEmpty()) {
                    return Literal.Kind.STRING;
                }
                if (allBoolean) {
                    return Literal.Kind.BOOL;
                }
                if (allWhole) {
                    return wholeKind(values);
                }
                return allNumbers ? Literal.Kind.FLOAT64 : Literal.Kind.STRING;
        }
    }

    private static Literal.Kind wholeKind(List<?> values) {
        for (Object v : values) {
            if (!Literal.fits(Literal.Kind.INT32, v.toString())) {
                return Literal.Kind.INT64;
            }
        }
        return Literal.Kind.INT32;
    }

    private static boolean isWhole(Number number) {
        if (number instanceof Integer || number instanceof Long || number instanceof Short
                || number instanceof Byte || number instanceof java.math.BigInteger) {
            return true;
        }
        try {
            return new java.math.BigDecimal(number.toString()).stripTrailingZeros().scale() <= 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Returns the raw kind of a set of members: BOOL when every value is {@code true} or {@code
     * false}, INT32 or INT64 when every value is an integer, and STRING otherwise.
     */
    public static Literal.Kind rawKindOf(List<Model.Member> members) {
        boolean allBool = !members.isEmpty();
        boolean allInt = !members.isEmpty();
        boolean allInt32 = !members.isEmpty();
        for (Model.Member m : members) {
            String v = m.wireValue();
            allBool &= "true".equals(v) || "false".equals(v);
            allInt &= INTEGER.matcher(v).matches();
            allInt32 &= allInt && Literal.fits(Literal.Kind.INT32, v);
        }
        if (allBool) {
            return Literal.Kind.BOOL;
        }
        if (allInt32) {
            return Literal.Kind.INT32;
        }
        if (allInt) {
            return Literal.Kind.INT64;
        }
        return Literal.Kind.STRING;
    }

    public List<Model.Member> members() {
        return members;
    }

    /** The default value, or null. */
    @Nullable
    public Literal defaultValue() {
        return defaultValue;
    }

    public Literal.Kind rawKind() {
        return rawKind;
    }

    /** Whether the schema types the values as numbers, so the members are named as numbers. */
    public boolean numeric() {
        return numeric;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof EnumModel)) {
            return false;
        }
        EnumModel m = (EnumModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.members.equals(members)
                && Objects.equals(m.defaultValue, defaultValue) && m.rawKind == rawKind
                && m.numeric == numeric;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), members, defaultValue);
    }
}
