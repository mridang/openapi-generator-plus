package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.MergedSchemas;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * An example JSON value for a schema, as plain Java values. The value is the one the document declares
 * when it fits the schema, and otherwise the smallest one the schema admits: a model holds its required
 * properties only. A schema no value can be made up for (a pattern, a file, a free-form object) has none.
 */
public final class ExampleValues {

    private static final int DEEPEST = 8;
    private static final Map<String, String> BY_FORMAT = Map.ofEntries(
            Map.entry("date", "2026-01-31"),
            Map.entry("date-time", "2026-01-31T12:30:45Z"),
            Map.entry("time", "12:00:00"),
            Map.entry("duration", "PT1H"),
            Map.entry("uuid", "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"),
            Map.entry("uri", "https://example.com"),
            Map.entry("url", "https://example.com"),
            Map.entry("email", "user@example.com"),
            Map.entry("hostname", "example.com"),
            Map.entry("ipv4", "192.0.2.1"),
            Map.entry("ipv6", "2001:db8::1"),
            Map.entry("byte", "ZXhhbXBsZQ=="));

    @Nullable
    private final OpenAPI document;

    /**
     * Creates the examples of a document.
     *
     * @param document the document the references of a schema are looked up in
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the document is only read")
    public ExampleValues(@Nullable OpenAPI document) {
        this.document = document;
    }

    /**
     * The example value of a schema.
     *
     * @param schema the schema
     * @param declared the examples written beside the schema (on its parameter), the preferred one first
     * @return the value, or null when none can be made up
     */
    @Nullable
    public Object of(@Nullable Schema<?> schema, List<?> declared) {
        if (schema == null) {
            return null;
        }
        final Schema<?> resolved = resolve(schema);
        for (final Object each : declared) {
            final Object given = plain(each, resolved);
            if (given != null && fits(resolved, given)) {
                return given;
            }
        }
        return value(schema, 0, new HashSet<>());
    }

    @Nullable
    private Object value(Schema<?> written, int depth, Set<String> open) {
        final String name = written.get$ref() == null ? null : ModelUtils.getSimpleRef(written.get$ref());
        if (depth > DEEPEST || (name != null && open.contains(name))) {
            return null;
        }
        final Set<String> inside = new HashSet<>(open);
        if (name != null) {
            inside.add(name);
        }
        final Schema<?> schema = resolve(written);
        if (isScalar(schema)) {
            final List<Object> declaredHere = new ArrayList<>();
            declaredHere.add(schema.getExample());
            declaredHere.addAll(schema.getExamples() == null ? List.of() : schema.getExamples());
            for (final Object each : declaredHere) {
                final Object declared = plain(each, schema);
                if (declared != null && fits(schema, declared)) {
                    return declared;
                }
            }
        }
        final List<Schema<?>> branches = branches(schema);
        if (!branches.isEmpty()) {
            return union(schema, branches, depth, inside);
        }
        if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
            return schema.getEnum().stream().filter(each -> each != null).findFirst()
                    .map(each -> plain(each, schema)).orElse(null);
        }
        if (ModelUtils.isArraySchema(schema)) {
            return list(schema, depth, inside);
        }
        if (isObject(schema)) {
            return object(schema, depth, inside);
        }
        if (ModelUtils.isBooleanSchema(schema)) {
            return true;
        }
        if (ModelUtils.isIntegerSchema(schema)) {
            final BigDecimal number = number(schema, BigDecimal.ONE, BigDecimal.ONE);
            return number == null ? null : (Object) number.longValue();
        }
        if (ModelUtils.isNumberSchema(schema)) {
            return number(schema, new BigDecimal("1.5"), new BigDecimal("0.5"));
        }
        return ModelUtils.isStringSchema(schema) ? text(schema) : null;
    }

    private static boolean isScalar(Schema<?> schema) {
        return !ModelUtils.isArraySchema(schema) && !isObject(schema);
    }

    private static boolean isObject(Schema<?> schema) {
        return ModelUtils.isMapSchema(schema) || ModelUtils.isObjectSchema(schema)
                || (schema.getProperties() != null && !schema.getProperties().isEmpty());
    }

    @Nullable
    private Object union(Schema<?> union, List<Schema<?>> branches, int depth, Set<String> open) {
        final Discriminator discriminator = union.getDiscriminator();
        for (final Schema<?> branch : branches) {
            final Object value = value(branch, depth + 1, open);
            if (value == null) {
                continue;
            }
            if (discriminator == null || discriminator.getPropertyName() == null) {
                return value;
            }
            if (value instanceof Map<?, ?> object && branch.get$ref() != null) {
                final Map<String, Object> tagged = new LinkedHashMap<>();
                object.forEach((key, each) -> tagged.put(String.valueOf(key), each));
                tagged.put(discriminator.getPropertyName(), tag(discriminator, ModelUtils.getSimpleRef(branch.get$ref())));
                return tagged;
            }
        }
        return null;
    }

    private static String tag(Discriminator discriminator, String name) {
        if (discriminator.getMapping() != null) {
            for (final Map.Entry<String, String> entry : discriminator.getMapping().entrySet()) {
                if (name.equals(ModelUtils.getSimpleRef(entry.getValue()))) {
                    return entry.getKey();
                }
            }
        }
        return name;
    }

    @Nullable
    private List<Object> list(Schema<?> schema, int depth, Set<String> open) {
        final int least = schema.getMinItems() == null ? 0 : schema.getMinItems();
        final Schema<?> items = ModelUtils.getSchemaItems(schema);
        final Object item = items == null ? null : value(items, depth + 1, open);
        if (item == null) {
            return least == 0 && items != null && !isScalar(resolve(items)) ? List.of() : null;
        }
        if (schema.getMaxItems() != null && schema.getMaxItems() == 0) {
            return List.of();
        }
        if (least > 1 && Boolean.TRUE.equals(schema.getUniqueItems())) {
            return null;
        }
        return Collections.nCopies(Math.max(1, least), item);
    }

    @Nullable
    private Map<String, Object> object(Schema<?> schema, int depth, Set<String> open) {
        final Map<String, Object> value = new LinkedHashMap<>();
        if (schema.getProperties() == null || schema.getProperties().isEmpty()) {
            if (!(schema.getAdditionalProperties() instanceof Schema<?> values)) {
                return null;
            }
            final Object entry = value(values, depth + 1, open);
            if (entry == null) {
                return null;
            }
            value.put("key", entry);
            return value;
        }
        final List<String> required = schema.getRequired() == null ? List.of() : schema.getRequired();
        for (final Map.Entry<?, ?> property : schema.getProperties().entrySet()) {
            final String name = String.valueOf(property.getKey());
            if (required.contains(name)) {
                final Object each = value((Schema<?>) property.getValue(), depth + 1, open);
                if (each == null) {
                    return null;
                }
                value.put(name, each);
            }
        }
        return value.size() < required.stream().distinct().count() ? null : value;
    }

    /** The number nearest to the usual one that the bounds of the schema admit, or null when none is found. */
    @Nullable
    private static BigDecimal number(Schema<?> schema, BigDecimal usual, BigDecimal step) {
        final BigDecimal least = schema.getExclusiveMinimumValue() != null
                ? schema.getExclusiveMinimumValue().add(step)
                : schema.getMinimum() != null && Boolean.TRUE.equals(schema.getExclusiveMinimum())
                        ? schema.getMinimum().add(step) : schema.getMinimum();
        final BigDecimal most = schema.getExclusiveMaximumValue() != null
                ? schema.getExclusiveMaximumValue().subtract(step)
                : schema.getMaximum() != null && Boolean.TRUE.equals(schema.getExclusiveMaximum())
                        ? schema.getMaximum().subtract(step) : schema.getMaximum();
        BigDecimal number = usual;
        if (least != null && number.compareTo(least) < 0) {
            number = least;
        }
        if (most != null && number.compareTo(most) > 0) {
            number = most;
        }
        if (schema.getMultipleOf() != null && schema.getMultipleOf().signum() != 0) {
            final BigDecimal unit = schema.getMultipleOf();
            number = number.divide(unit, 0, java.math.RoundingMode.CEILING).multiply(unit);
        }
        final boolean outside = (least != null && number.compareTo(least) < 0)
                || (most != null && number.compareTo(most) > 0);
        return outside ? null : number;
    }

    @Nullable
    private static String text(Schema<?> schema) {
        final String format = schema.getFormat();
        if ("binary".equals(format) || "password".equals(format)) {
            return null;
        }
        final String formatted = format == null ? null : BY_FORMAT.get(format);
        String text = formatted == null ? "example" : formatted;
        if (formatted == null && schema.getMinLength() != null && text.length() < schema.getMinLength()) {
            text = text + "x".repeat(schema.getMinLength() - text.length());
        }
        if (formatted == null && schema.getMaxLength() != null && text.length() > schema.getMaxLength()) {
            text = text.substring(0, schema.getMaxLength());
        }
        return fits(schema, text) ? text : null;
    }

    /** Whether a value has the type, the enum and the text rules of a scalar schema. */
    static boolean fits(Schema<?> schema, Object value) {
        if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
            return schema.getEnum().stream().anyMatch(each -> value.equals(plain(each, schema)));
        }
        if (ModelUtils.isBooleanSchema(schema)) {
            return value instanceof Boolean;
        }
        if (ModelUtils.isIntegerSchema(schema)) {
            return (value instanceof Integer || value instanceof Long) && inside(schema, value);
        }
        if (ModelUtils.isNumberSchema(schema)) {
            return value instanceof Number && inside(schema, value);
        }
        if (!ModelUtils.isStringSchema(schema) || !(value instanceof String text) || "binary".equals(schema.getFormat())
                || "password".equals(schema.getFormat())) {
            return false;
        }
        if ((schema.getMinLength() != null && text.length() < schema.getMinLength())
                || (schema.getMaxLength() != null && text.length() > schema.getMaxLength())) {
            return false;
        }
        return hasFormat(schema.getFormat(), text) && (schema.getPattern() == null || matches(schema.getPattern(), text));
    }

    /** Whether a number is what the bounds and the unit of its schema leave unchanged. */
    private static boolean inside(Schema<?> schema, Object value) {
        final BigDecimal given = new BigDecimal(String.valueOf(value));
        final BigDecimal nearest = number(schema, given, BigDecimal.ONE.movePointLeft(9));
        return nearest != null && nearest.compareTo(given) == 0;
    }

    /** Whether a text can be read as the type its format names; a format with no type of its own admits any. */
    private static boolean hasFormat(@Nullable String format, String text) {
        try {
            switch (format == null ? "" : format) {
                case "date" -> java.time.LocalDate.parse(text);
                case "date-time" -> java.time.OffsetDateTime.parse(text);
                case "time" -> java.time.LocalTime.parse(text);
                case "duration" -> java.time.Duration.parse(text);
                case "uuid" -> java.util.UUID.fromString(text);
                default -> {
                    return true;
                }
            }
            return true;
        } catch (java.time.DateTimeException | IllegalArgumentException misshapen) {
            return false;
        }
    }

    private static boolean matches(String pattern, String text) {
        try {
            return Pattern.compile(pattern).matcher(text).find();
        } catch (PatternSyntaxException unsupported) {
            return false;
        }
    }

    @Nullable
    private static Object plain(@Nullable Object value, Schema<?> schema) {
        if (value instanceof java.util.Date date) {
            final String instant = date.toInstant().toString();
            return "date".equals(schema.getFormat()) ? instant.substring(0, 10) : instant;
        }
        if (value instanceof java.time.OffsetDateTime || value instanceof java.util.UUID) {
            return value.toString();
        }
        if (value instanceof com.fasterxml.jackson.databind.JsonNode node) {
            return node.isTextual() ? node.textValue() : node.isBoolean() ? (Object) node.booleanValue()
                    : node.isIntegralNumber() ? (Object) node.longValue()
                    : node.isNumber() ? node.decimalValue() : null;
        }
        return value;
    }

    private Schema<?> resolve(Schema<?> schema) {
        return MergedSchemas.of(document, schema);
    }

    /** The branches of a union, or none when the schema is no union. */
    private static List<Schema<?>> branches(Schema<?> schema) {
        final List<Schema<?>> found = new ArrayList<>();
        final List<?> written = schema.getOneOf() != null && !schema.getOneOf().isEmpty()
                ? schema.getOneOf() : schema.getAnyOf();
        for (final Object each : written == null ? List.of() : written) {
            found.add((Schema<?>) each);
        }
        return found;
    }
}
