package io.github.mridang.codegen.generators;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.util.RawValue;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Holds the sample values of the round-trip test and builds the JSON documents of every model from
 * them (D220, D1132).
 *
 * <p>The lists below are the only place where the values are written. The generator fills every
 * model from them and hands the same JSON texts to the test of each language, so no SDK needs a
 * library that makes test data and no two SDKs can test different values. The lists hold the values
 * that go wrong: empty text, text outside ASCII and outside the basic plane, characters JSON
 * escapes, the largest and the smallest numbers, and dates and times at their edges.
 *
 * <p>A model gets one document with only its required properties and empty collections, one with
 * every property where each value that may be null is null, and as many full documents as it takes
 * to use every value of every list its own properties draw from. A value takes the next entry of
 * its list, so the same schema always gives the same documents.
 */
final class RoundTripSamples {

    private static final List<String> TEXTS = List.of(
            "lorem",
            "",
            "a",
            " two  words ",
            "Gr\u00fc\u00dfe, \u65e5\u672c\u8a9e",
            "\ud83d\ude00\ud835\udcb3 e\u0301",
            "line\nbreak\ttab",
            "\"quoted\" back\\slash /",
            "<a href='#'>&amp;</a>",
            "null");

    /** Texts for a length or a pattern the values above do not meet. */
    private static final List<String> WORDS = List.of("lorem", "ipsum", "dolor", "sit", "amet", "quis", "vel");

    private static final Map<String, List<String>> FORMATS = Map.ofEntries(
            Map.entry("date", List.of("2024-02-29", "0001-01-01", "1970-01-01", "1999-12-31", "9999-12-31")),
            Map.entry("date-time", List.of(
                    "2024-02-29T12:30:45.123Z",
                    "0001-01-01T00:00:00.000Z",
                    "1970-01-01T00:00:00.000Z",
                    "1969-12-31T23:59:59.999Z",
                    "2024-06-30T23:59:59.500+05:30",
                    "9999-12-31T23:59:59.999Z")),
            Map.entry("time", List.of("12:30:45", "00:00:00", "23:59:59")),
            Map.entry("duration", List.of("3600s", "0s", "1s", "0.001s", "-5s", "9223372036s")),
            Map.entry("uuid", List.of(
                    "123e4567-e89b-42d3-a456-426614174000",
                    "00000000-0000-0000-0000-000000000000",
                    "ffffffff-ffff-ffff-ffff-ffffffffffff")),
            Map.entry("uri", List.of("https://example.com/lorem", "https://example.com/a%20b?q=1&r=%C3%A9#end")),
            Map.entry("uri-reference", List.of("/lorem", "../a?b=c#d")),
            Map.entry("uri-template", List.of("https://example.com/lorem/{id}", "https://example.com/{a}{?b,c}")),
            Map.entry("email", List.of("lorem@example.com", "a.b+c@mail.example.com")),
            Map.entry("hostname", List.of("lorem.example.com", "a")),
            Map.entry("ipv4", List.of("192.0.2.1", "0.0.0.0", "255.255.255.255")),
            Map.entry("ipv6", List.of("2001:db8::1f", "::", "::1", "2001:db8:1:2:3:4:5:6")),
            Map.entry("byte", List.of("bG9yZW0=", "", "AA==", "+/8=", "AAECA/3+/w==")),
            Map.entry("decimal", List.of("12.50", "0.00", "-0.01", "99999.99", "12345678901234567890.12")));

    /** Every whole number stays within 2^53, the largest range every language of the SDKs holds exactly. */
    private static final List<String> INT64 = List.of(
            "7", "0", "-1", "2147483648", "-2147483649", "9007199254740991", "-9007199254740991");

    private static final List<String> INT32 = List.of("7", "0", "-1", "2147483647", "-2147483648");

    /** No number is whole: a whole one is an integer to a union that also takes an integer. */
    private static final List<String> NUMBERS =
            List.of("1.5", "0.25", "-0.25", "1234567.75", "-98765.5", "0.0001220703125");

    private static final List<String> DOUBLES = List.of(
            "1.5", "0.25", "-0.25", "0.1", "1234567.75", "2.2250738585072014e-308", "-1.7976931348623157e308");

    private static final List<String> FLOATS = List.of("1.5", "0.25", "-0.25", "1234567.75");

    private static final List<String> DECIMALS = List.of("12.5", "0.25", "-0.01", "99999.99", "12345678901234567890.12");

    private static final List<Object> FREE = List.of("lorem", "", "\ud83d\ude00", true);

    /** The full documents of a model stop here, so that a large document does not run away. */
    private static final int MAX_FULL = 12;

    /** Below this depth an object holds only its required properties and a list its fewest items. */
    private static final int MAX_DEPTH = 2;

    private static final ObjectMapper WRITER = new ObjectMapper();

    private final Map<String, Object> schemas;
    /** The next entry of each list, by the name of the list. It starts again with every model. */
    private final Map<String, Integer> next = new HashMap<>();
    /** The lists the properties of the model itself draw from, with how many entries each has. */
    private final Map<String, Integer> own = new HashMap<>();

    private Shape shape = Shape.FULL;

    private enum Shape {
        SMALLEST,
        NULLS,
        FULL
    }

    private RoundTripSamples(final Map<String, Object> schemas) {
        this.schemas = schemas;
    }

    /**
     * Builds the documents of every model.
     *
     * @param schemas the descriptor of each model by class name, from {@link RoundTripSchemas}
     * @return the JSON texts of each model by class name, in the order of the descriptors
     */
    static Map<String, List<String>> of(final Map<String, Object> schemas) {
        final RoundTripSamples samples = new RoundTripSamples(schemas);
        final Map<String, List<String>> documents = new LinkedHashMap<>();
        for (final String name : schemas.keySet()) {
            documents.put(name, samples.documentsOf(name));
        }
        return documents;
    }

    private List<String> documentsOf(final String name) {
        next.clear();
        own.clear();
        final Map<String, Object> schema = node(schemas.get(name));
        final Set<String> documents = new LinkedHashSet<>();
        for (int full = 0; full < MAX_FULL && (full == 0 || !drawnOut()); full++) {
            documents.add(text(value(Shape.FULL, schema)));
        }
        documents.add(text(value(Shape.SMALLEST, schema)));
        documents.add(text(value(Shape.NULLS, schema)));
        return new ArrayList<>(documents);
    }

    /** Whether every entry of every list the model itself draws from was used. */
    private boolean drawnOut() {
        return own.entrySet().stream().allMatch(list -> next.getOrDefault(list.getKey(), 0) >= list.getValue());
    }

    @Nullable
    private Object value(final Shape wanted, final Map<String, Object> schema) {
        shape = wanted;
        return value(schema, 0);
    }

    @Nullable
    private Object value(final Map<String, Object> schema, final int depth) {
        if (shape == Shape.NULLS && Boolean.TRUE.equals(schema.get("nullable"))) {
            return null;
        }
        final Object kind = schema.get("t");
        if ("ref".equals(kind)) {
            return value(node(schemas.get(String.valueOf(schema.get("name")))), depth);
        } else if ("null".equals(kind)) {
            return null;
        } else if ("bool".equals(kind)) {
            return take("bool", List.of(true, false), depth);
        } else if ("enum".equals(kind)) {
            return take("enum " + schema.get("values"), items(schema.get("values")), depth);
        } else if ("int".equals(kind) || "num".equals(kind)) {
            return new RawValue(String.valueOf(take(schema.toString(), numbers(schema), depth)));
        } else if ("str".equals(kind)) {
            return take(schema.toString(), strings(schema), depth);
        } else if ("array".equals(kind)) {
            return array(schema, depth);
        } else if ("map".equals(kind)) {
            return map(schema, depth);
        } else if ("union".equals(kind)) {
            return value(node(take("union " + schema.get("variants"), items(schema.get("variants")), depth)), depth);
        } else if ("object".equals(kind)) {
            return object(schema, depth);
        }
        return take("free", FREE, depth);
    }

    /** The next entry of a list, which goes back to the start after its last one. */
    private Object take(final String list, final List<?> entries, final int depth) {
        final int index = next.merge(list, 1, Integer::sum) - 1;
        if (depth <= 1) {
            own.put(list, entries.size());
        }
        return entries.get(index % entries.size());
    }

    /**
     * The texts a schema takes: the choices of its pattern, or the values of its format that are as long as it
     * allows. A schema that takes none of them gets a word of the right length.
     */
    static List<String> strings(final Map<String, Object> schema) {
        final List<?> choices = items(schema.get("choices"));
        if (!choices.isEmpty()) {
            return choices.stream().map(String::valueOf).toList();
        }
        final int shortest = schema.get("minLen") instanceof Integer length ? length : 0;
        final int longest = schema.get("maxLen") instanceof Integer length ? length : Integer.MAX_VALUE;
        final List<String> formatted = FORMATS.get(String.valueOf(schema.get("fmt")));
        final List<String> all = formatted == null ? TEXTS : formatted;
        if (formatted == null && Boolean.TRUE.equals(schema.get("words"))) {
            return WORDS.stream().map(word -> RoundTripSchemas.fit(word, shortest, longest)).distinct().toList();
        }
        final List<String> fitting = all.stream()
                .filter(text -> text.codePointCount(0, text.length()) >= shortest && text.length() <= longest)
                .toList();
        return fitting.isEmpty() ? List.of(RoundTripSchemas.fit(all.getFirst(), shortest, longest)) : fitting;
    }

    /**
     * The numbers a schema takes: the values of its format within its bounds, and the bounds themselves. A number
     * that is not an integer is never whole.
     */
    static List<String> numbers(final Map<String, Object> schema) {
        if (schema.get("only") != null) {
            return List.of(String.valueOf(schema.get("only")));
        }
        final boolean integer = "int".equals(schema.get("t"));
        final Object format = schema.get("fmt");
        final BigDecimal low = bound(schema, "min");
        final BigDecimal high = bound(schema, "max");
        final BigDecimal step = bound(schema, "mult");
        final List<String> all;
        if (integer) {
            all = "int32".equals(format) ? INT32 : INT64;
        } else if ("double".equals(format)) {
            all = DOUBLES;
        } else if ("float".equals(format)) {
            all = FLOATS;
        } else {
            all = "decimal".equals(format) ? DECIMALS : NUMBERS;
        }
        final List<String> candidates = new ArrayList<>(all);
        if (step != null) {
            candidates.add(step.toPlainString());
        }
        final Set<String> found = new LinkedHashSet<>();
        for (final String text : candidates) {
            final BigDecimal number = new BigDecimal(text);
            if ((low == null || number.compareTo(low) >= 0) && (high == null || number.compareTo(high) <= 0)
                    && (step == null || number.remainder(step).signum() == 0)) {
                found.add(text);
            }
        }
        for (final BigDecimal edge : edges(low, high, step, integer)) {
            if (found.stream().noneMatch(text -> new BigDecimal(text).compareTo(edge) == 0)) {
                found.add(edge.toPlainString());
            }
        }
        return List.copyOf(found);
    }

    /** The first and the last number between two bounds, on the step of the schema and, for a number, not whole. */
    private static List<BigDecimal> edges(
            @Nullable final BigDecimal low, @Nullable final BigDecimal high, @Nullable final BigDecimal step,
            final boolean integer) {
        final List<BigDecimal> edges = new ArrayList<>();
        final BigDecimal unit = step != null ? step : integer ? BigDecimal.ONE : new BigDecimal("0.25");
        if (low != null) {
            final BigDecimal first = low.divide(unit, 0, RoundingMode.CEILING).multiply(unit);
            edges.add(notWhole(first, unit, integer || step != null, high));
        }
        if (high != null) {
            final BigDecimal last = high.divide(unit, 0, RoundingMode.FLOOR).multiply(unit);
            edges.add(notWhole(last, unit.negate(), integer || step != null, low));
        }
        return edges;
    }

    private static BigDecimal notWhole(
            final BigDecimal edge, final BigDecimal towards, final boolean keep, @Nullable final BigDecimal limit) {
        final BigDecimal moved = edge.add(towards);
        final boolean whole = edge.stripTrailingZeros().scale() <= 0;
        final boolean past = limit != null && (moved.compareTo(limit) > 0) == (towards.signum() > 0)
                && moved.compareTo(limit) != 0;
        return keep || !whole || past ? edge : moved;
    }

    @Nullable
    private static BigDecimal bound(final Map<String, Object> schema, final String key) {
        final Object bound = schema.get(key);
        return bound == null ? null : new BigDecimal(String.valueOf(bound));
    }

    /** A count the descriptor always holds; none reads as zero. */
    private static int whole(final Map<String, Object> schema, final String key) {
        return schema.get(key) instanceof Number count ? count.intValue() : 0;
    }

    private List<Object> array(final Map<String, Object> schema, final int depth) {
        final int fewest = whole(schema, "minItems");
        final int most = whole(schema, "maxItems");
        final int count = count(fewest, most, depth);
        final List<Object> values = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (int attempt = 0; values.size() < count && attempt < count * 10; attempt++) {
            final Object item = value(node(schema.get("items")), depth + 1);
            if (!Boolean.TRUE.equals(schema.get("unique")) || seen.add(text(item))) {
                values.add(item);
            }
        }
        return values;
    }

    /** Two entries more than the fewest at the top, one below it and none further down or in the smallest shape. */
    private int count(final int fewest, final int most, final int depth) {
        if (shape == Shape.SMALLEST || depth > MAX_DEPTH) {
            return fewest;
        }
        return Math.min(most, fewest + (depth <= 1 ? 2 : 1));
    }

    private Map<String, Object> map(final Map<String, Object> schema, final int depth) {
        final int count = count(whole(schema, "minProps"), whole(schema, "maxProps"), depth);
        final Map<String, Object> entries = new LinkedHashMap<>();
        for (int index = 0; index < count; index++) {
            entries.put("s" + (100 + index), value(node(schema.get("values")), depth + 1));
        }
        return entries;
    }

    private Map<String, Object> object(final Map<String, Object> schema, final int depth) {
        final boolean optional = shape != Shape.SMALLEST && depth < MAX_DEPTH;
        final Map<String, Object> object = new LinkedHashMap<>();
        for (final Object entry : items(schema.get("props"))) {
            final Map<String, Object> property = node(entry);
            if (optional || Boolean.TRUE.equals(property.get("required"))) {
                object.put(String.valueOf(property.get("name")), value(node(property.get("schema")), depth + 1));
            }
        }
        if (optional && schema.get("extra") != null) {
            for (final String key : List.of("s100", "s101")) {
                if (!object.containsKey(key)) {
                    object.put(key, value(node(schema.get("extra")), depth + 1));
                }
            }
        }
        return object;
    }

    static String text(@Nullable final Object value) {
        try {
            return WRITER.writeValueAsString(value);
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException("A round-trip sample could not be written", e);
        }
    }

    private static List<?> items(@Nullable final Object list) {
        return list instanceof List<?> values ? values : List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> node(@Nullable final Object schema) {
        return schema instanceof Map ? (Map<String, Object>) schema : Map.of("t", "any");
    }
}
