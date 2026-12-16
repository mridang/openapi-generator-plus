package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/** Decides what kind of values an enum or a const holds, and writes its numeric values in one spelling. */
public final class EnumKinds {

    private EnumKinds() {
    }

    /**
     * Decides the kind of an enum or a const from the schema's {@code type} and its values. A string
     * schema is always a string enum. An integer, number or boolean schema keeps its kind unless a value
     * contradicts it: a fraction under {@code integer} makes the enum a number enum. Without a type the
     * values decide: all booleans, all whole numbers, all numbers, otherwise strings. A type with no
     * values takes its kind from the type alone, and an enum with neither type nor values is a string.
     *
     * @param openApiType the schema type ({@code string}, {@code integer}, {@code number},
     *     {@code boolean}), or {@code null} when the schema has none
     * @param values the enum or const values in schema order; {@code null} entries are ignored
     * @return the resolved kind
     */
    public static EnumValueKind resolve(@Nullable String openApiType, @Nullable List<?> values) {
        final List<Object> present = new ArrayList<>();
        if (values != null) {
            for (final Object value : values) {
                if (value != null) {
                    present.add(value);
                }
            }
        }
        final String type = openApiType == null ? "" : openApiType;
        if ("string".equals(type)) {
            return EnumValueKind.STRING;
        }
        final boolean allBoolean = present.stream().allMatch(Boolean.class::isInstance);
        if ("boolean".equals(type)) {
            return allBoolean ? EnumValueKind.BOOLEAN : EnumValueKind.STRING;
        }
        final boolean allNumbers = present.stream().allMatch(Number.class::isInstance);
        final boolean allWhole =
                allNumbers && present.stream().allMatch(v -> isWholeNumber((Number) v));
        if ("integer".equals(type)) {
            if (!allNumbers) {
                return EnumValueKind.STRING;
            }
            return allWhole ? EnumValueKind.INTEGER : EnumValueKind.NUMBER;
        }
        if ("number".equals(type)) {
            return allNumbers ? EnumValueKind.NUMBER : EnumValueKind.STRING;
        }
        if (present.isEmpty()) {
            return EnumValueKind.STRING;
        }
        if (allBoolean) {
            return EnumValueKind.BOOLEAN;
        }
        if (allWhole) {
            return EnumValueKind.INTEGER;
        }
        return allNumbers ? EnumValueKind.NUMBER : EnumValueKind.STRING;
    }

    /** Whether a parsed JSON number has no fraction: {@code 1}, {@code -1}, {@code 2.0}. */
    private static boolean isWholeNumber(final Number number) {
        if (number instanceof Integer || number instanceof Long || number instanceof Short
                || number instanceof Byte || number instanceof BigInteger) {
            return true;
        }
        try {
            return new BigDecimal(number.toString()).stripTrailingZeros().scale() <= 0;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    public static String wholeNumberLiteral(final String value) {
        try {
            return new BigDecimal(value).toBigIntegerExact().toString();
        } catch (final NumberFormatException | ArithmeticException e) {
            return value;
        }
    }

    public static String decimalLiteral(final String value) {
        try {
            final String plain = new BigDecimal(value).stripTrailingZeros().toPlainString();
            return plain.contains(".") ? plain : plain + ".0";
        } catch (final NumberFormatException e) {
            return value;
        }
    }

    /**
     * The one member of an {@code anyOf} or {@code oneOf} that is not the null type, so a nullable
     * enum reference ({@code anyOf: [{$ref: Phase}, {type: 'null'}]}) is read as the enum it
     * references (RC-5). Any other schema is returned as it is.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Schema nullableSingleMember(final Schema schema) {
        final List<Schema> members = schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()
                ? (List<Schema>) schema.getAnyOf() : (List<Schema>) schema.getOneOf();
        if (schema.get$ref() != null || members == null || members.isEmpty() || schema.getType() != null) {
            return schema;
        }
        Schema only = null;
        for (final Schema member : members) {
            final Set<String> types = (Set<String>) member.getTypes();
            final boolean isNull = member.get$ref() == null
                    && ("null".equals(member.getType())
                            || (types != null && types.size() == 1 && types.contains("null")));
            if (isNull) {
                continue;
            }
            if (only != null) {
                return schema;
            }
            only = member;
        }
        return only == null ? schema : only;
    }

    /**
     * The schema type a schema names, read from its class or its {@code type}, so an integer, number,
     * boolean or string schema is recognised however the parser stored it. Null when it names none.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public static String openApiTypeOf(@Nullable final Schema schema) {
        if (schema == null) {
            return null;
        }
        if (ModelUtils.isBooleanSchema(schema)) {
            return "boolean";
        }
        if (ModelUtils.isIntegerSchema(schema)) {
            return "integer";
        }
        if (ModelUtils.isNumberSchema(schema)) {
            return "number";
        }
        if (ModelUtils.isStringSchema(schema)) {
            return "string";
        }
        return schema.getType();
    }
}
